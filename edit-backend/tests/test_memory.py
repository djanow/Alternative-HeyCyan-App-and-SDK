import asyncio

from qdrant_client import QdrantClient

from app.memory import MemoryStore


def fake_embed(texts: list[str]) -> list[list[float]]:
    vectors = []
    for text in texts:
        lowered = text.lower()
        vectors.append(
            [
                1.0 if "chat" in lowered or "chatte" in lowered else 0.0,
                1.0 if "voiture" in lowered else 0.0,
                1.0 if "maison" in lowered else 0.0,
            ]
        )
    return vectors


async def embed(texts: list[str]) -> list[list[float]]:
    return fake_embed(texts)


def store() -> MemoryStore:
    return MemoryStore(QdrantClient(":memory:"), "test_memory", embed)


def test_upsert_is_idempotent_and_searchable() -> None:
    memory = store()

    async def scenario() -> None:
        ids = await memory.upsert(
            [
                {"text": "Le chat s'appelle Isis", "kind": "fact", "client_id": "note-1"},
                {"text": "La voiture est au garage", "kind": "note", "client_id": "note-2"},
            ]
        )
        assert len(ids) == 2
        await memory.upsert([{"text": "Le chat s'appelle Isis", "kind": "fact", "client_id": "note-1"}])
        assert memory.stats()["points"] == 2

        hits = await memory.search("Comment s'appelle mon chat ?", top_k=2)
        assert hits
        assert hits[0]["text"] == "Le chat s'appelle Isis"
        assert hits[0]["kind"] == "fact"

        exported = await memory.export()
        assert {item["client_id"] for item in exported} == {"note-1", "note-2"}

    asyncio.run(scenario())


def test_export_since_filters_old_items() -> None:
    memory = store()

    async def scenario() -> None:
        await memory.upsert([{"text": "ancien", "client_id": "old", "updated_at": 10.0}])
        await memory.upsert([{"text": "récent", "client_id": "new", "updated_at": 200.0}])
        exported = await memory.export(since=100.0)
        assert [item["text"] for item in exported] == ["récent"]

    asyncio.run(scenario())
