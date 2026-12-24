"""Copie lisible de l'historique Édit dans un coffre Obsidian (fichiers Markdown).

Chaque événement (journal, voix, OCR, scène, brief) arrive déjà par /memory/upsert. On l'ajoute
au fichier du jour avec un marqueur invisible par événement pour rester idempotent.
"""

from __future__ import annotations

import threading
import time
from datetime import datetime
from pathlib import Path
from typing import Any

KIND_LABELS = {
    "journal": "Journal",
    "voice": "Voix",
    "ocr": "OCR",
    "scene": "Description photo",
    "brief": "Brief",
    "journal_summary": "Résumé du journal",
    "person": "Personne",
}

_LOCK = threading.Lock()


def _entry_key(record: dict[str, Any]) -> str:
    value = record.get("client_id") or record.get("id")
    if value:
        return str(value)
    text = str(record.get("text", ""))
    stamp = record.get("updated_at") or record.get("created_at") or 0
    return f"{stamp}-{text[:80]}"


def append_records(directory: str, records: list[dict[str, Any]]) -> int:
    """Append records to daily Markdown notes under directory. Returns the number appended."""
    if not directory or not records:
        return 0
    root = Path(directory).expanduser()
    root.mkdir(parents=True, exist_ok=True)
    appended = 0
    with _LOCK:
        for record in records:
            text = str(record.get("text") or "").strip()
            if not text:
                continue
            timestamp = float(record.get("updated_at") or record.get("created_at") or time.time())
            moment = datetime.fromtimestamp(timestamp)
            day = moment.strftime("%Y-%m-%d")
            key = _entry_key(record)
            marker = f"<!-- edit:{key} -->"
            path = root / f"{day}.md"
            existing = path.read_text(encoding="utf-8") if path.exists() else ""
            if marker in existing:
                continue
            if not existing:
                existing = f"# Édit — {day}\n\n"
            kind = str(record.get("kind") or "note")
            label = KIND_LABELS.get(kind, kind)
            source = str(record.get("source") or "")
            heading = f"## {moment.strftime('%H:%M:%S')} — {label}"
            if source:
                heading += f" ({source})"
            entry = f"{heading}\n\n{text}\n\n{marker}\n\n"
            path.write_text(existing + entry, encoding="utf-8")
            appended += 1
    return appended
