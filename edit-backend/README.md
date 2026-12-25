# Édit backend (PC)

Cerveau PC d'Édit : personnalité, mémoire vectorielle locale (Qdrant embarqué) et proxy
OpenAI-compatible vers Ollama. Le PC apporte le LLM plus grand, la mémoire longue durée, la
synthèse du journal, le STT `faster-whisper` et une voix TTS neuronale française ; le téléphone
garde un repli TTS Android et le wake local Vosk.

## Composants

- **LLM** : Ollama, modèle par défaut `huihui_ai/qwen2.5-vl-abliterated:7b` (multimodal, abliterated).
- **Embeddings** : `bge-m3` (multilingue, 1024 dimensions) via `/api/embed` d'Ollama.
- **Mémoire** : Qdrant en mode embarqué (`QdrantClient(path=...)`), aucun serveur Qdrant à lancer.
- **API** : FastAPI/Uvicorn, port `8787`, écoute sur l'adresse Tailscale (`100.111.33.89` par défaut dans l'unit systemd).
- **STT** : `faster-whisper` (modèle `medium`, CPU par défaut, mono-tâche avec 429 et repli Vosk).
- **TTS** : Pocket TTS (Kyutai, voix française `estelle`) sur `127.0.0.1:8795`, proxifié par
  `/tts` ; repli Piper si le service neuronal est indisponible.
- **Démarrage** : unités systemd utilisateur, activées au démarrage de la session PC.

## Démarrage rapide

```bash
cd edit-backend
uv venv --python 3.12 .venv
uv pip install --python .venv/bin/python -e '.[dev]'
.venv/bin/python -m pytest -q
EDIT_HOST=127.0.0.1 EDIT_PORT=8787 .venv/bin/uvicorn app.main:app
```

Le TTS neuronal se lance avec `edit-tts.service` (voir ci-dessous) et le paquet `pocket-tts`
dans l'environnement qui fournit Torch. Modèles nécessaires dans Ollama :

```bash
ollama pull huihui_ai/qwen2.5-vl-abliterated:7b
ollama pull bge-m3
```

Si `bge-m3` n'est pas disponible, utiliser `nomic-embed-text` (768 dimensions) **et** changer
`EDIT_COLLECTION=edit_memory_nomic` : une collection Qdrant a une dimension fixe.

## Configuration

Copier `systemd/edit-backend.env.example` vers `~/.config/edit-backend/env`, puis adapter :

| Variable | Défaut | Rôle |
| --- | --- | --- |
| `EDIT_LLM_BASE_URL` | `http://127.0.0.1:11434/v1` | Endpoint OpenAI-compatible d'Ollama |
| `EDIT_LLM_MODEL` | `huihui_ai/qwen2.5-vl-abliterated:7b` | Modèle de chat |
| `EDIT_EMBED_MODEL` | `bge-m3` | Modèle d'embedding Ollama |
| `EDIT_QDRANT_PATH` | `~/.local/share/edit/qdrant` | Données Qdrant embarquées |
| `EDIT_COLLECTION` | `edit_memory` | Collection Qdrant |
| `EDIT_TOP_K` | `5` | Souvenirs injectés par requête |
| `EDIT_API_TOKEN` | vide | Jeton Bearer exigé (sauf `/health`) |
| `EDIT_MEMORY_ENABLED` | `1` | Active l'injection automatique de souvenirs |

## Voix naturelle et STT

Installer le paquet STT dans le venv du backend (déjà dans `pyproject.toml`) :

```bash
uv pip install --python .venv/bin/python faster-whisper 'av==16.1.0'
```

Installer le service TTS (paquet `pocket-tts` dans l'environnement qui a Torch, copié dans
`~/.local/share/edit-tts`, voix française `estelle`) :

```bash
mkdir -p ~/.local/share/edit-tts
cp -r ~/.cache/uv/archive-v0/xj8DiZ7FqWMiLYuQ/pocket_tts ~/.local/share/edit-tts/
ln -sf "$PWD/systemd/edit-tts.service" ~/.config/systemd/user/edit-tts.service
systemctl --user daemon-reload
systemctl --user enable --now edit-tts.service
```

Le chemin `~/.cache/uv/archive-v0/...` est propre à l'installation locale ; adapter si le cache
uv diffère. Vérification :

```bash
curl -sS -o /tmp/voice.wav -F 'text=Bonjour Jean-Marc, je suis Édit.'   -F 'voice_url=estelle' http://127.0.0.1:8795/tts
curl -sS 'http://100.111.33.89:8787/tts?text=Bonjour%20Jean-Marc&voice=estelle'
```

## Installer le démarrage automatique

```bash
mkdir -p ~/.config/edit-backend
cp systemd/edit-backend.env.example ~/.config/edit-backend/env
# éditer le jeton et, si besoin, les chemins
systemctl --user daemon-reload
ln -sf "$PWD/systemd/edit-backend.service" ~/.config/systemd/user/edit-backend.service
systemctl --user enable --now edit-backend.service
systemctl --user status edit-backend.service
```

L'unité fournie écoute sur `100.111.33.89:8787`. Adapter `--host` si l'adresse Tailscale change.
Le pare-feu peut rester fermé : le tailnet donne déjà l'accès privé.

## Endpoints

| Méthode | Route | Usage |
| --- | --- | --- |
| GET | `/health` | État du LLM, de l'embedding et de la mémoire |
| GET | `/persona` | Prompt de personnalité |
| POST | `/memory/upsert` | Ajoute un souvenir (objet, liste, ou `{"items": [...]}`), idempotent via `client_id` |
| POST | `/memory/search` | Recherche vectorielle `{query, top_k, kind?}` |
| GET | `/memory/export?since=&limit=` | Export incrémental pour synchroniser le téléphone |
| GET | `/memory/stats` | Nombre de points |
| POST | `/stt` | WAV base64 → texte (faster-whisper, mono-tâche) |
| GET | `/tts?text=&voice=` | Synthèse neuronale française (WAV), repli Piper |
| POST | `/obsidian/sync` | Recopie les souvenirs dans le coffre Obsidian |
| POST | `/journal/summarize` | Résume une transcription de journée et l'enregistre |
| POST | `/v1/chat/completions` | Proxy OpenAI-compatible avec injection des souvenirs ; `stream` supporté |

## Intégration téléphone

Dans CyanBridge/Édit, le VLM distant peut pointer sur `http://100.111.33.89:8787/v1` avec le
modèle `edit` : le backend ajoute la persona et les souvenirs pertinents avant de transmettre
à Ollama. Les notes, transcriptions vocales et OCR sont poussés vers `/memory/upsert` par le
client `EditBackendClient`.
