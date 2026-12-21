"""Configuration du backend Édit (lue dans l'environnement)."""

from __future__ import annotations

import os
from dataclasses import dataclass
from pathlib import Path


def _path(value: str) -> str:
    return str(Path(value).expanduser())


@dataclass(frozen=True)
class Settings:
    llm_base_url: str = "http://127.0.0.1:11434/v1"
    llm_model: str = "huihui_ai/qwen2.5-vl-abliterated:7b"
    embed_model: str = "bge-m3"
    qdrant_path: str = "~/.local/share/edit/qdrant"
    collection: str = "edit_memory"
    top_k: int = 5
    api_token: str = ""
    request_timeout_s: float = 180.0
    memory_enabled: bool = True


def load_settings() -> Settings:
    return Settings(
        llm_base_url=os.getenv("EDIT_LLM_BASE_URL", "http://127.0.0.1:11434/v1").rstrip("/"),
        llm_model=os.getenv("EDIT_LLM_MODEL", "huihui_ai/qwen2.5-vl-abliterated:7b"),
        embed_model=os.getenv("EDIT_EMBED_MODEL", "bge-m3"),
        qdrant_path=_path(os.getenv("EDIT_QDRANT_PATH", "~/.local/share/edit/qdrant")),
        collection=os.getenv("EDIT_COLLECTION", "edit_memory"),
        top_k=int(os.getenv("EDIT_TOP_K", "5")),
        api_token=os.getenv("EDIT_API_TOKEN", ""),
        request_timeout_s=float(os.getenv("EDIT_REQUEST_TIMEOUT_S", "180")),
        memory_enabled=os.getenv("EDIT_MEMORY_ENABLED", "1") not in {"0", "false", "False"},
    )
