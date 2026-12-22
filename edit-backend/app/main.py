"""API FastAPI du cerveau PC d'Édit : persona, mémoire vectorielle et proxy LLM."""

from __future__ import annotations

import asyncio
import json
import os
import time
from pathlib import Path
from typing import Any

from fastapi import Body, FastAPI, HTTPException, Request
from fastapi.responses import JSONResponse, StreamingResponse
from pydantic import BaseModel, Field

from .config import Settings, load_settings
from .llm import LlmError, OllamaClient
from .memory import MemoryStore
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
        }

    @app.post("/diag")
    async def diagnostic_report(request: Request) -> dict[str, Any]:
        payload = await request.json()
        path = Path(os.environ.get("EDIT_DIAG_LOG", str(Path.home() / ".local/share/edit/diag.log")))
        path.parent.mkdir(parents=True, exist_ok=True)
        with path.open("a", encoding="utf-8") as handle:
            handle.write(json.dumps({"received_at": time.time(), "payload": payload}, ensure_ascii=False) + "\n")
        return {"ok": True}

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
        return {"count": len(ids), "ids": ids}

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
    llm = OllamaClient(settings.llm_base_url, settings.llm_model, settings.embed_model, settings.request_timeout_s)
    memory = MemoryStore.local(settings.qdrant_path, settings.collection, llm.embed)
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

    return app


app = build_default_app()

if __name__ == "__main__":
    import uvicorn

    uvicorn.run(
        "app.main:app",
        host=os.getenv("EDIT_HOST", "127.0.0.1"),
        port=int(os.getenv("EDIT_PORT", "8787")),
    )
