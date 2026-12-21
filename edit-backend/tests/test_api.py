import os
import tempfile

os.environ.setdefault("EDIT_QDRANT_PATH", tempfile.mkdtemp(prefix="edit-test-qdrant-"))

from fastapi.testclient import TestClient  # noqa: E402
from qdrant_client import QdrantClient  # noqa: E402

from app.config import Settings  # noqa: E402
from app.main import create_app  # noqa: E402
from app.memory import MemoryStore  # noqa: E402


class FakeLlm:
    def __init__(self) -> None:
        self.calls: list[dict] = []

    async def embed(self, texts: list[str]) -> list[list[float]]:
        return [[1.0 if "chat" in text.lower() else 0.0, 1.0] for text in texts]

    async def chat(self, payload: dict) -> dict:
        self.calls.append(payload)
        return {"choices": [{"message": {"role": "assistant", "content": "Réponse de test"}}]}

    async def stream_chat(self, payload: dict):
        yield 'data: {"choices":[{"delta":{"content":"Réponse"}}]}\n\n'
        yield "data: [DONE]\n\n"

    async def reachable(self) -> bool:
        return True


def client_and_llm(token: str = "") -> tuple[TestClient, FakeLlm]:
    llm = FakeLlm()
    memory = MemoryStore(QdrantClient(":memory:"), "api_test", llm.embed)
    settings = Settings(
        llm_base_url="http://fake/v1",
        llm_model="fake",
        embed_model="fake",
        qdrant_path=":memory:",
        collection="api_test",
        api_token=token,
    )
    app = create_app(settings, llm, memory)
    return TestClient(app), llm


def test_health_and_memory_api() -> None:
    client, _ = client_and_llm()
    assert client.get("/health").json()["status"] == "ok"

    payload = {"items": [{"text": "Le chat s'appelle Isis", "kind": "fact", "client_id": "c1"}]}
    # L'endpoint accepte aussi une liste directe.
    response = client.post("/memory/upsert", json=payload)
    assert response.status_code == 200
    assert response.json()["count"] == 1

    response = client.post("/memory/search", json={"query": "mon chat", "top_k": 3})
    assert response.status_code == 200
    assert response.json()["results"][0]["text"] == "Le chat s'appelle Isis"


def test_chat_injects_memory_into_system_prompt() -> None:
    client, llm = client_and_llm()
    client.post("/memory/upsert", json={"text": "Le chat s'appelle Isis", "kind": "fact", "client_id": "c1"})
    response = client.post(
        "/v1/chat/completions",
        json={
            "messages": [
                {"role": "system", "content": "Tu es un assistant."},
                {"role": "user", "content": "Comment s'appelle mon chat ?"},
            ],
            "stream": False,
        },
    )
    assert response.status_code == 200
    assert response.json()["choices"][0]["message"]["content"] == "Réponse de test"
    system_message = llm.calls[-1]["messages"][0]["content"]
    assert "Isis" in system_message
    assert "Tu es un assistant." in system_message


def test_api_token_is_enforced() -> None:
    client, _ = client_and_llm(token="secret")
    assert client.get("/health").status_code == 200
    assert client.get("/persona").status_code == 401
    assert client.get("/persona", headers={"Authorization": "Bearer secret"}).status_code == 200
