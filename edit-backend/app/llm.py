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

    async def chat(self, payload: dict[str, Any]) -> dict[str, Any]:
        url = f"{self.base_url}/chat/completions"
        body = dict(payload)
        body["model"] = self.model
        body["stream"] = False
        body.setdefault("keep_alive", "30m")
        try:
            async with httpx.AsyncClient(timeout=self.timeout_s) as client:
                response = await client.post(url, json=body)
                response.raise_for_status()
                return response.json()
        except httpx.HTTPError as error:
            raise LlmError(f"LLM indisponible : {error}") from error

    async def stream_chat(self, payload: dict[str, Any]) -> AsyncIterator[str]:
        url = f"{self.base_url}/chat/completions"
        body = dict(payload)
        body["model"] = self.model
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
