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
    obsidian_dir: str = ""
    gemini_api_key: str = ""
    gemini_model: str = "gemini-2.5-flash"
    gemini_base_url: str = "https://generativelanguage.googleapis.com/v1beta/openai"
    vision_model: str = "huihui_ai/qwen2.5-vl-abliterated:7b"
    whisper_bin: str = "/home/jeanm/.conda/envs/wan2gp/bin/whisper"
    stt_model: str = "small"
    stt_device: str = "cpu"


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
        obsidian_dir=_path(os.getenv("EDIT_OBSIDIAN_DIR", "")),
        gemini_api_key=os.getenv("EDIT_GEMINI_API_KEY", "").strip(),
        gemini_model=os.getenv("EDIT_GEMINI_MODEL", "gemini-2.5-flash").strip(),
        gemini_base_url=os.getenv("EDIT_GEMINI_BASE_URL", "https://generativelanguage.googleapis.com/v1beta/openai").rstrip("/"),
        vision_model=os.getenv("EDIT_VISION_MODEL", "huihui_ai/qwen2.5-vl-abliterated:7b").strip(),
        whisper_bin=os.getenv("EDIT_WHISPER_BIN", "/home/jeanm/.conda/envs/wan2gp/bin/whisper").strip(),
        stt_model=os.getenv("EDIT_STT_MODEL", "small").strip(),
        stt_device=os.getenv("EDIT_STT_DEVICE", "cpu").strip(),
    )
