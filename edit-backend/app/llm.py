"""Client minimal pour Ollama (API OpenAI-compatible pour le chat + API embeddings)."""

from __future__ import annotations

import json
from collections.abc import AsyncIterator
from typing import Any

import httpx


class LlmError(RuntimeError):
    pass


class OllamaClient:
    def __init__(self, base_url: str, model: str, embed_model: str, timeout_s: float = 180.0) -> None:
        self.base_url = base_url.rstrip("/")
        self.model = model
        self.embed_model = embed_model
        self.timeout_s = timeout_s

    async def embed(self, texts: list[str]) -> list[list[float]]:
        if not texts:
            return []
        url = f"{self._root()}/api/embed"
        try:
            async with httpx.AsyncClient(timeout=60.0) as client:
                response = await client.post(url, json={"model": self.embed_model, "input": texts})
                response.raise_for_status()
                payload = response.json()
            embeddings = payload.get("embeddings")
            if isinstance(embeddings, list) and len(embeddings) == len(texts):
                return embeddings
            if isinstance(payload.get("embedding"), list) and len(texts) == 1:
                return [payload["embedding"]]
            raise LlmError("Réponse d'embedding inattendue")
        except httpx.HTTPError as error:
            raise LlmError(f"Embedding indisponible : {error}") from error

    async def chat(self, payload: dict[str, Any], model_override: str | None = None) -> dict[str, Any]:
        url = f"{self.base_url}/chat/completions"
        body = dict(payload)
        body["model"] = model_override or self.model
        body["stream"] = False
        body.setdefault("keep_alive", "30m")
        try:
            async with httpx.AsyncClient(timeout=self.timeout_s) as client:
                response = await client.post(url, json=body)
                response.raise_for_status()
                return response.json()
        except httpx.HTTPError as error:
            raise LlmError(f"LLM indisponible : {error}") from error

    async def stream_chat(self, payload: dict[str, Any], model_override: str | None = None) -> AsyncIterator[str]:
        url = f"{self.base_url}/chat/completions"
        body = dict(payload)
        body["model"] = model_override or self.model
        body["stream"] = True
        body.setdefault("keep_alive", "30m")
        try:
            async with httpx.AsyncClient(timeout=self.timeout_s) as client:
                async with client.stream("POST", url, json=body) as response:
                    response.raise_for_status()
                    async for line in response.aiter_lines():
                        if line:
                            yield line + "\n\n"
        except httpx.HTTPError as error:
            yield "data: " + json.dumps({"error": str(error)}) + "\n\n"
            yield "data: [DONE]\n\n"

    async def reachable(self) -> bool:
        try:
            async with httpx.AsyncClient(timeout=4.0) as client:
                response = await client.get(f"{self._root()}/api/tags")
                response.raise_for_status()
                models = {item.get("name") for item in response.json().get("models", [])}
                return self.model in models or any(str(name).startswith(self.model + ":") for name in models)
        except httpx.HTTPError:
            return False

    def _root(self) -> str:
        base = self.base_url
        if base.endswith("/v1"):
            return base[: -len("/v1")]
        return base


class GeminiClient:
    """OpenAI-compatible Google Gemini endpoint (text only; images stay on the local VLM)."""

    def __init__(self, api_key: str, model: str, base_url: str, timeout_s: float = 120.0) -> None:
        self.api_key = api_key
        self.model = model
        self.base_url = base_url.rstrip("/")
        self.timeout_s = timeout_s

    def _body(self, payload: dict[str, Any], stream: bool) -> dict[str, Any]:
        body = dict(payload)
        body["model"] = self.model
        body["stream"] = stream
        body.pop("keep_alive", None)
        return body

    def _headers(self) -> dict[str, str]:
        return {
            "Authorization": f"Bearer {self.api_key}",
            "Content-Type": "application/json",
            "Accept": "application/json",
        }

    async def chat(self, payload: dict[str, Any]) -> dict[str, Any]:
        url = f"{self.base_url}/chat/completions"
        try:
            async with httpx.AsyncClient(timeout=self.timeout_s) as client:
                response = await client.post(url, json=self._body(payload, False), headers=self._headers())
                response.raise_for_status()
                return response.json()
        except httpx.HTTPError as error:
            raise LlmError(f"Gemini indisponible : {error}") from error

    async def stream_chat(self, payload: dict[str, Any]) -> AsyncIterator[str]:
        url = f"{self.base_url}/chat/completions"
        try:
            async with httpx.AsyncClient(timeout=self.timeout_s) as client:
                async with client.stream("POST", url, json=self._body(payload, True), headers=self._headers()) as response:
                    response.raise_for_status()
                    async for line in response.aiter_lines():
                        if line:
                            yield line + "\n\n"
        except httpx.HTTPError as error:
            raise LlmError(f"Gemini indisponible : {error}") from error


def _contains_image(payload: dict[str, Any]) -> bool:
    messages = payload.get("messages")
    if not isinstance(messages, list):
        return False
    for message in messages:
        content = message.get("content") if isinstance(message, dict) else None
        if not isinstance(content, list):
            continue
        for part in content:
            if isinstance(part, dict) and part.get("type") in {"image_url", "input_image", "image"}:
                return True
    return False


class ChatRouter:
    """Gemini for text questions; local VLM for images; Ollama fallback when Gemini fails."""

    def __init__(
        self,
        ollama: OllamaClient,
        gemini: GeminiClient | None = None,
        vision_model: str | None = None,
    ) -> None:
        self.ollama = ollama
        self.gemini = gemini
        self.vision_model = vision_model or ollama.model

    async def embed(self, texts: list[str]) -> list[list[float]]:
        return await self.ollama.embed(texts)

    async def reachable(self) -> bool:
        return await self.ollama.reachable()

    async def chat(self, payload: dict[str, Any]) -> dict[str, Any]:
        image = _contains_image(payload)
        if self.gemini is not None and not image:
            try:
                return await self.gemini.chat(payload)
            except LlmError as error:
                print(f"Édit Gemini indisponible, repli local : {error}", flush=True)
        return await self.ollama.chat(payload, model_override=self.vision_model if image else None)

    async def stream_chat(self, payload: dict[str, Any]) -> AsyncIterator[str]:
        image = _contains_image(payload)
        if self.gemini is not None and not image:
            try:
                async for chunk in self.gemini.stream_chat(payload):
                    yield chunk
                return
            except LlmError as error:
                print(f"Édit Gemini indisponible, repli local : {error}", flush=True)
        async for chunk in self.ollama.stream_chat(payload, model_override=self.vision_model if image else None):
            yield chunk
