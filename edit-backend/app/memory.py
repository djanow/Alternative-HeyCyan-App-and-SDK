"""Mémoire vectorielle locale (Qdrant embarqué, sans serveur séparé)."""

from __future__ import annotations

import time
import uuid
from collections.abc import Awaitable, Callable
from pathlib import Path
from typing import Any

from qdrant_client import QdrantClient
from qdrant_client.models import (
    Distance,
    FieldCondition,
    Filter,
    MatchValue,
    PointStruct,
    Range,
    VectorParams,
)

Embedder = Callable[[list[str]], Awaitable[list[list[float]]]]


class MemoryStore:
    def __init__(self, client: QdrantClient, collection: str, embedder: Embedder) -> None:
        self.client = client
        self.collection = collection
        self.embedder = embedder

    @classmethod
    def local(cls, path: str, collection: str, embedder: Embedder) -> "MemoryStore":
        Path(path).expanduser().mkdir(parents=True, exist_ok=True)
        return cls(QdrantClient(path=str(Path(path).expanduser())), collection, embedder)

    def _ensure_collection(self, vector_size: int) -> None:
        if self.client.collection_exists(self.collection):
            info = self.client.get_collection(self.collection)
            vectors = info.config.params.vectors
            existing = getattr(vectors, "size", None)
            if existing is not None and int(existing) != vector_size:
                raise ValueError(
                    f"La collection {self.collection} utilise {existing} dimensions, "
                    f"le modèle d'embedding en produit {vector_size}. Change le nom de collection "
                    "ou réindexe la mémoire."
                )
            return
        self.client.create_collection(
            collection_name=self.collection,
            vectors_config=VectorParams(size=vector_size, distance=Distance.COSINE),
        )

    async def upsert(self, items: list[dict[str, Any]]) -> list[str]:
        if not items:
            return []
        vectors = await self.embedder([str(item.get("text", "")) for item in items])
        if len(vectors) != len(items):
            raise ValueError("Le nombre de vecteurs ne correspond pas au nombre de souvenirs")
        now = time.time()
        ids: list[str] = []
        points: list[PointStruct] = []
        for item, vector in zip(items, vectors, strict=True):
            if not vector:
                continue
            self._ensure_collection(len(vector))
            point_id = self._point_id(item)
            payload = {
                "text": str(item.get("text", "")).strip(),
                "kind": str(item.get("kind") or "note"),
                "source": str(item.get("source") or "unknown"),
                "client_id": item.get("client_id"),
                "metadata": item.get("metadata") or {},
                "created_at": float(item.get("created_at") or now),
                "updated_at": float(item.get("updated_at") or now),
            }
            points.append(PointStruct(id=point_id, vector=vector, payload=payload))
            ids.append(point_id)
        if points:
            self.client.upsert(collection_name=self.collection, points=points, wait=True)
        return ids

    async def search(self, query: str, top_k: int = 5, kind: str | None = None) -> list[dict[str, Any]]:
        if not query.strip() or not self.client.collection_exists(self.collection):
            return []
        vector = (await self.embedder([query]))[0]
        if not vector:
            return []
        query_filter = None
        if kind:
            query_filter = Filter(must=[FieldCondition(key="kind", match=MatchValue(value=kind))])
        try:
            response = self.client.query_points(
                collection_name=self.collection,
                query=vector,
                limit=top_k,
                query_filter=query_filter,
                with_payload=True,
            )
            points = response.points
        except AttributeError:  # qdrant-client plus ancien
            points = self.client.search(
                collection_name=self.collection,
                query_vector=vector,
                limit=top_k,
                query_filter=query_filter,
                with_payload=True,
            )
        return [self._result(point) for point in points]

    async def export(self, since: float = 0.0, limit: int = 500) -> list[dict[str, Any]]:
        if not self.client.collection_exists(self.collection):
            return []
        scroll_filter = None
        if since > 0:
            scroll_filter = Filter(must=[FieldCondition(key="updated_at", range=Range(gt=since))])
        results: list[dict[str, Any]] = []
        offset = None
        while len(results) < limit:
            points, next_offset = self.client.scroll(
                collection_name=self.collection,
                scroll_filter=scroll_filter,
                limit=min(256, limit - len(results)),
                offset=offset,
                with_payload=True,
                with_vectors=False,
            )
            for point in points:
                payload = point.payload or {}
                results.append({"id": str(point.id), **payload})
            if next_offset is None:
                break
            offset = next_offset
        return results

    def stats(self) -> dict[str, Any]:
        if not self.client.collection_exists(self.collection):
            return {"collection": self.collection, "points": 0, "exists": False}
        return {
            "collection": self.collection,
            "points": int(self.client.count(collection_name=self.collection, exact=True).count),
            "exists": True,
        }

    def delete(self, point_ids: list[str]) -> None:
        if not point_ids or not self.client.collection_exists(self.collection):
            return
        self.client.delete(collection_name=self.collection, points_selector=point_ids, wait=True)

    @staticmethod
    def _result(point: Any) -> dict[str, Any]:
        payload = point.payload or {}
        return {"id": str(point.id), "score": float(getattr(point, "score", 0.0)), **payload}

    @staticmethod
    def _point_id(item: dict[str, Any]) -> str:
        raw_id = item.get("id")
        if raw_id:
            try:
                return str(uuid.UUID(str(raw_id)))
            except ValueError:
                return str(uuid.uuid5(uuid.NAMESPACE_URL, f"edit-id:{raw_id}"))
        client_id = item.get("client_id")
        if client_id:
            return str(uuid.uuid5(uuid.NAMESPACE_URL, f"edit-client:{client_id}"))
        return str(uuid.uuid4())
