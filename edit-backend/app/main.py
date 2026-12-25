"""API FastAPI du cerveau PC d'Édit : persona, mémoire vectorielle et proxy LLM."""

from __future__ import annotations

import asyncio
import base64
import os
import re
import subprocess
import tempfile
import threading
from pathlib import Path
from typing import Any

import httpx
from fastapi import Body, FastAPI, HTTPException, Request
from fastapi.responses import JSONResponse, Response, StreamingResponse
from pydantic import BaseModel, Field

from .config import Settings, load_settings
from .llm import ChatRouter, GeminiClient, LlmError, OllamaClient
from .memory import MemoryStore
from .obsidian import append_records
from .persona import DEFAULT_PERSONA, with_memory_system_prompt


class MemoryIn(BaseModel):
    text: str
    kind: str = "note"
    source: str = "phone"
    client_id: str | None = None
    id: str | None = None
    metadata: dict[str, Any] = Field(default_factory=dict)
    created_at: float | None = None
    updated_at: float | None = None


class MemorySearchRequest(BaseModel):
    query: str
    top_k: int = 5
    kind: str | None = None


class JournalRequest(BaseModel):
    text: str
    date: str | None = None


class SttRequest(BaseModel):
    audio_base64: str
    language: str = "fr"


# A single Whisper process loads ~2 GB; the phone can send journal/command audio continuously.
# Only one may run at a time; excess requests get 429 and the phone keeps its Vosk fallback.
_STT_BUSY = False
_STT_MODEL = None
_STT_MODEL_LOCK = threading.Lock()


def _faster_whisper_model(settings: Settings):
    """Load the faster-whisper model once and keep it warm for the phone's audio."""
    global _STT_MODEL
    if _STT_MODEL is None:
        with _STT_MODEL_LOCK:
            if _STT_MODEL is None:
                from faster_whisper import WhisperModel

                _STT_MODEL = WhisperModel(
                    settings.stt_model,
                    device=settings.stt_device,
                    compute_type=settings.stt_compute_type,
                    cpu_threads=settings.stt_cpu_threads,
                )
    return _STT_MODEL


def _piper_synthesize(text: str, settings: Settings) -> bytes:
    with tempfile.TemporaryDirectory() as folder:
        wav = Path(folder) / "tts.wav"
        command = [
            settings.piper_bin,
            "--model",
            settings.piper_voice,
            "--output_file",
            str(wav),
        ]
        result = subprocess.run(command, input=text, capture_output=True, text=True, timeout=30, check=False)
        if result.returncode != 0 or not wav.exists():
            raise RuntimeError((result.stderr or result.stdout or "Piper a échoué")[-300:])
        return wav.read_bytes()


def _last_user_text(messages: list[dict[str, Any]]) -> str:
    for message in reversed(messages):
        if message.get("role") != "user":
            continue
        content = message.get("content")
        if isinstance(content, str):
            return content.strip()
        if isinstance(content, list):
            parts = [
                str(part.get("text", ""))
                for part in content
                if isinstance(part, dict) and part.get("type") == "text"
            ]
            return " ".join(parts).strip()
    return ""


def _inject_memory(messages: list[dict[str, Any]], results: list[dict[str, Any]]) -> list[dict[str, Any]]:
    injected = list(messages)
    if injected and injected[0].get("role") == "system" and isinstance(injected[0].get("content"), str):
        injected[0] = {
            **injected[0],
            "content": with_memory_system_prompt(injected[0]["content"], results),
        }
    else:
        injected.insert(0, {"role": "system", "content": with_memory_system_prompt("", results)})
    return injected


def _summary_from_chat(response: dict[str, Any]) -> str:
    try:
        return str(response["choices"][0]["message"]["content"]).strip()
    except (KeyError, IndexError, TypeError) as error:
        raise LlmError("Réponse LLM sans contenu") from error


def create_app(settings: Settings, llm: OllamaClient, memory: MemoryStore) -> FastAPI:
    app = FastAPI(title="Édit backend", version="0.1.0", description="Persona, mémoire vectorielle et LLM local d'Édit")

    @app.middleware("http")
    async def token_guard(request: Request, call_next):
        if settings.api_token and request.url.path != "/health":
            expected = f"Bearer {settings.api_token}"
            if request.headers.get("authorization") != expected:
                return JSONResponse({"detail": "Jeton Édit invalide"}, status_code=401)
        return await call_next(request)

    @app.get("/health")
    async def health() -> dict[str, Any]:
        return {
            "status": "ok",
            "llm": {
                "base_url": settings.llm_base_url,
                "model": settings.llm_model,
                "reachable": await llm.reachable(),
            },
            "embed": {"model": settings.embed_model},
            "memory": memory.stats(),
            "memory_enabled": settings.memory_enabled,
            "gemini": {
                "configured": bool(settings.gemini_api_key),
                "model": settings.gemini_model,
            },
            "vision_model": settings.vision_model,
            "stt": {"engine": settings.stt_engine, "model": settings.stt_model, "device": settings.stt_device},
            "tts": {"url": settings.tts_url, "voice": settings.tts_voice},
        }

    @app.get("/persona")
    async def persona() -> dict[str, str]:
        return {"persona": DEFAULT_PERSONA}

    @app.post("/memory/upsert")
    async def memory_upsert(payload: Any = Body(...)) -> dict[str, Any]:
        if isinstance(payload, dict) and "items" in payload:
            raw_items = payload["items"]
        elif isinstance(payload, list):
            raw_items = payload
        else:
            raw_items = [payload]
        if not isinstance(raw_items, list):
            raise HTTPException(status_code=400, detail="items doit être une liste")
        try:
            items = [MemoryIn.model_validate(item) for item in raw_items]
        except Exception as error:  # noqa: BLE001 - validation lisible pour le client
            raise HTTPException(status_code=422, detail=f"Souvenir invalide : {error}") from error
        records = [item.model_dump() for item in items]
        try:
            ids = await memory.upsert(records)
        except Exception as error:  # noqa: BLE001 - l'API renvoie l'erreur au client
            raise HTTPException(status_code=400, detail=f"Mémoire refusée : {error}") from error
        if settings.obsidian_dir:
            try:
                append_records(settings.obsidian_dir, records)
            except Exception as error:  # noqa: BLE001 - l'historique Obsidian ne casse pas la mémoire
                print(f"Édit Obsidian ignoré : {error}", flush=True)
        return {"count": len(ids), "ids": ids}

    @app.post("/stt")
    async def stt(request: SttRequest) -> dict[str, str]:
        if not settings.whisper_bin or not Path(settings.whisper_bin).is_file():
            raise HTTPException(status_code=503, detail="Whisper PC non installé")
        try:
            audio = base64.b64decode(request.audio_base64, validate=True)
        except Exception as error:  # noqa: BLE001
            raise HTTPException(status_code=400, detail="Audio base64 invalide") from error
        if not audio or len(audio) > 4 * 1024 * 1024:
            raise HTTPException(status_code=400, detail="Audio vide ou trop long")
        language = request.language.strip().lower()[:8] or "fr"
        global _STT_BUSY
        if _STT_BUSY:
            raise HTTPException(status_code=429, detail="STT PC occupé")

        def transcribe() -> str:
            with tempfile.TemporaryDirectory() as folder:
                wav = Path(folder) / "audio.wav"
                wav.write_bytes(audio)
                if settings.stt_engine == "faster-whisper":
                    model = _faster_whisper_model(settings)
                    segments, _info = model.transcribe(
                        str(wav),
                        language=language,
                        beam_size=5,
                        vad_filter=True,
                        condition_on_previous_text=False,
                        temperature=0.0,
                        initial_prompt=settings.stt_prompt or None,
                    )
                    return " ".join(segment.text.strip() for segment in segments).strip()
                command = [
                    settings.whisper_bin,
                    str(wav),
                    "--model",
                    settings.stt_model,
                    "--language",
                    language,
                    "--device",
                    settings.stt_device,
                    "--output_format",
                    "txt",
                    "--output_dir",
                    folder,
                    "--verbose",
                    "False",
                ]
                result = subprocess.run(
                    command,
                    capture_output=True,
                    text=True,
                    timeout=120,
                    check=False,
                )
                if result.returncode != 0:
                    raise RuntimeError((result.stderr or result.stdout or "Whisper a échoué")[-500:])
                output = Path(folder) / "audio.txt"
                return output.read_text(encoding="utf-8").strip() if output.exists() else ""

        _STT_BUSY = True
        try:
            text = await asyncio.to_thread(transcribe)
        except Exception as error:  # noqa: BLE001
            raise HTTPException(status_code=502, detail=f"STT PC indisponible : {error}") from error
        finally:
            _STT_BUSY = False
        return {"text": text}

    @app.get("/tts")
    async def tts(text: str, voice: str | None = None) -> Response:
        clean = text.strip()
        if not clean:
            raise HTTPException(status_code=400, detail="Texte vide")
        if len(clean) > 1200:
            raise HTTPException(status_code=413, detail="Texte trop long pour la voix")
        chosen = (voice or settings.tts_voice).strip()
        if not re.fullmatch(r"[A-Za-z0-9_-]{1,40}", chosen):
            chosen = settings.tts_voice
        try:
            async with httpx.AsyncClient(timeout=settings.tts_timeout_s) as client:
                response = await client.post(settings.tts_url, data={"text": clean, "voice_url": chosen})
            if response.status_code == 200 and response.content[:4] == b"RIFF":
                return Response(content=response.content, media_type="audio/wav")
            raise RuntimeError(f"Pocket TTS HTTP {response.status_code}")
        except Exception as error:  # noqa: BLE001 - Piper reste un repli local
            print(f"Édit TTS neuronal indisponible, repli Piper : {error}", flush=True)
        try:
            audio = await asyncio.to_thread(_piper_synthesize, clean, settings)
        except Exception as error:  # noqa: BLE001
            raise HTTPException(status_code=503, detail=f"TTS PC indisponible : {error}") from error
        return Response(content=audio, media_type="audio/wav")

    @app.post("/obsidian/sync")
    async def obsidian_sync(since: float = 0.0, limit: int = 2000) -> dict[str, Any]:
        if not settings.obsidian_dir:
            raise HTTPException(status_code=400, detail="EDIT_OBSIDIAN_DIR non configuré")
        results = await memory.export(since=since, limit=max(1, min(limit, 2000)))
        count = append_records(settings.obsidian_dir, results)
        return {"count": count, "directory": settings.obsidian_dir}

    @app.post("/memory/search")
    async def memory_search(request: MemorySearchRequest) -> dict[str, Any]:
        top_k = max(1, min(request.top_k, 20))
        try:
            results = await memory.search(request.query, top_k=top_k, kind=request.kind)
        except LlmError as error:
            raise HTTPException(status_code=503, detail=str(error)) from error
        return {"query": request.query, "results": results}

    @app.get("/memory/export")
    async def memory_export(since: float = 0.0, limit: int = 500) -> dict[str, Any]:
        results = await memory.export(since=since, limit=max(1, min(limit, 2000)))
        return {"count": len(results), "items": results}

    @app.get("/memory/stats")
    async def memory_stats() -> dict[str, Any]:
        return memory.stats()

    @app.post("/journal/summarize")
    async def journal_summarize(request: JournalRequest) -> dict[str, Any]:
        text = request.text.strip()
        if not text:
            raise HTTPException(status_code=400, detail="Journal vide")
        date_label = request.date or "aujourd'hui"
        prompt = (
            "Résume la journée ci-dessous en français, en 5 à 8 phrases courtes. "
            "Distingue les faits, les personnes mentionnées et les tâches à retenir. "
            "Ne rajoute rien qui ne soit pas dans le texte.\n\n"
            f"Date : {date_label}\n\n{text[:80000]}"
        )
        try:
            response = await llm.chat(
                {
                    "messages": [
                        {"role": "system", "content": DEFAULT_PERSONA},
                        {"role": "user", "content": prompt},
                    ],
                    "temperature": 0.3,
                    "max_tokens": 900,
                }
            )
            summary = _summary_from_chat(response)
            ids = await memory.upsert(
                [
                    {
                        "text": summary,
                        "kind": "journal_summary",
                        "source": "pc",
                        "metadata": {"date": request.date},
                    }
                ]
            )
        except (LlmError, ValueError) as error:
            raise HTTPException(status_code=502, detail=str(error)) from error
        return {"summary": summary, "memory_id": ids[0] if ids else None}

    @app.post("/v1/chat/completions")
    async def chat_completions(request: Request):
        body = await request.json()
        messages = body.get("messages")
        if not isinstance(messages, list):
            raise HTTPException(status_code=400, detail="messages doit être une liste")
        results: list[dict[str, Any]] = []
        if settings.memory_enabled:
            query = _last_user_text(messages)
            if query:
                try:
                    results = await memory.search(query[:4000], top_k=settings.top_k)
                except LlmError:
                    results = []  # le chat reste utilisable si l'embedding est momentanément indisponible
        body["messages"] = _inject_memory(messages, results)
        if body.get("stream"):
            return StreamingResponse(
                llm.stream_chat(body),
                media_type="text/event-stream",
                headers={"Cache-Control": "no-cache", "X-Accel-Buffering": "no"},
            )
        try:
            response = await llm.chat(body)
        except LlmError as error:
            raise HTTPException(status_code=502, detail=str(error)) from error
        return JSONResponse(response)

    return app


def build_default_app() -> FastAPI:
    settings = load_settings()
    ollama = OllamaClient(settings.llm_base_url, settings.llm_model, settings.embed_model, settings.request_timeout_s)
    gemini = (
        GeminiClient(
            settings.gemini_api_key,
            settings.gemini_model,
            settings.gemini_base_url,
            settings.request_timeout_s,
        )
        if settings.gemini_api_key
        else None
    )
    llm = ChatRouter(ollama, gemini, settings.vision_model)
    memory = MemoryStore.local(settings.qdrant_path, settings.collection, ollama.embed)
    app = create_app(settings, llm, memory)

    @app.on_event("startup")
    async def warmup() -> None:
        # Keep the 7B model loaded so the first phone question is fast. The API is ready
        # immediately; the preload runs in the background and is harmless if Ollama is down.
        async def load() -> None:
            try:
                await llm.chat(
                    {
                        "messages": [{"role": "user", "content": "ping"}],
                        "max_tokens": 1,
                        "temperature": 0.0,
                    }
                )
            except Exception as error:  # noqa: BLE001 - warmup must never break startup
                print(f"Édit warmup ignoré : {error}", flush=True)

        asyncio.create_task(load())
        if settings.stt_engine == "faster-whisper":
            # Medium takes tens of seconds to load on CPU; do it while the phone is idle.
            threading.Thread(target=lambda: _faster_whisper_model(settings), daemon=True).start()

    return app


app = build_default_app()

if __name__ == "__main__":
    import uvicorn

    uvicorn.run(
        "app.main:app",
        host=os.getenv("EDIT_HOST", "127.0.0.1"),
        port=int(os.getenv("EDIT_PORT", "8787")),
    )
