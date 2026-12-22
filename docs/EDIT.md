# Édit — assistante visuelle live pour lunettes intelligentes

Document de conception de la fourche. Le socle CyanBridge (BLE, Wi‑Fi Direct, capture, synchro,
bouton, batterie, OTA) reste intact ; Édit est la couche agent/voix/mémoire ajoutée.

## Stack retenue

- **Téléphone** : Honor Magic 8 (12 Go), Android. Petit VLM local `Gemma 4 E2B abliterated`
  (LiteRT‑LM, déjà utilisé par la couche agent), Vosk pour le wake word/STT, MediaPipe Hand
  Landmarker pour les gestes, ML Kit pour l'OCR. Voix TTS via la pile CyanBridge (Android TTS)
  pour l'instant ; Kokoro/Sherpa‑ONNX est le candidat suivant pour une voix plus naturelle.
- **PC** : Fedora + RTX 4060 Ti 16 Go, presque toujours allumé. Ollama sert
  `huihui_ai/qwen2.5-vl-abliterated:7b` (cerveau plus grand, abliterated) et `bge-m3`
  (embeddings multilingues 1024 d). Mémoire vectorielle Qdrant embarquée (pas de serveur
  Qdrant séparé). API FastAPI sur `100.111.33.89:8787`, lancée par systemd utilisateur.
- **Lien** : Tailscale + réseau local. Si le PC n'est pas joignable, le téléphone reprend avec
  son petit LLM et ses notes locales ; la synchronisation reprend ensuite.
- **Confidentialité** : 100 % local par défaut (téléphone + PC). Aucun cloud n'est appelé par
  le backend. Un jeton Bearer optionnel protège l'API ; `/health` reste public.
- **Modèles** : abliterated strict côté téléphone et PC, comme demandé. La qualité de tool
  calling est surveillée par des tests de parseur et un mode déterministe de repli.

## Ce qui est implémenté

### Backend PC (`edit-backend/`)

- `POST /v1/chat/completions` : proxy OpenAI-compatible. Injecte la persona Édit et les
  souvenirs vectoriels pertinents dans le prompt système, puis appelle Ollama. `stream`
  est relayé.
- `POST /memory/upsert`, `/memory/search`, `/memory/export`, `/memory/stats` : mémoire
  vectorielle Qdrant (idempotence via `client_id`).
- `POST /journal/summarize` : résumé de journée et enregistrement en mémoire.
- `GET /health`, `/persona`.
- Unité systemd `edit-backend.service` (démarrage à l'ouverture de session).
- Tests pytest : mémoire, API, injection de souvenirs, jeton.

### Téléphone (`com.custom.agent.*`)

- **Accueil** : premier onglet, orienté usage quotidien. Bouton **Parler** (demande directe sans
  mot-clé), état lunettes/PC/téléphone, journal, résumé du jour, derniers souvenirs, accès
  rapide aux réglages, **Mise en route** (micro, wake word, PC, lunettes, VLM) et carte
  « conseil d’Astérix » (avec un mode démo si aucun VLM n’est chargé). Le bouton **Tester la
  voix dans les lunettes** de l’onglet Lunettes permet de vérifier la sortie audio.
- **Diagnostic de crash** : le lanceur Édit est un garde natif minimal. Il ouvre l’écran Compose
  normal ou, si le lancement précédent s’est arrêté, affiche la pile dans une vue Android
  simple (sans Compose, Room ni AgentCore) avec Réessayer / CyanBridge classique. Les rapports
  antérieurs à la dernière mise à jour APK sont ignorés.
- **Mémoire hors ligne** : export Qdrant (`/memory/export`) vers un cache Room local, synchronisé
  à la connexion PC et consultable sans réseau par recherche textuelle de secours.
- **Conversation** : le téléphone garde les 6 derniers échanges et les injecte dans le prompt
  pour que les relances (« et demain ? », « et pour Claire ? ») restent contextuelles.
- **Brief du jour** : bouton sur l’accueil ; agenda du jour, notifications et derniers souvenirs
  sont synthétisés en français par le cerveau PC (repli local si aucun VLM), enregistrés en note
  `BRIEF` et lus à voix haute.
- **Lunettes** : onglet dédié au diagnostic (modèle, BLE, batterie, charge, température, Wi-Fi),
  conseils conditionnels (batterie faible, lunettes chaudes, déconnexion), actions photo /
  lecture de scène / lecture firmware, et accès direct à CyanBridge classique pour le live, la
  synchro média et l’OTA. Le TTS de l’agent utilise la route `STREAM_VOICE_CALL` et la session
  de lecture de CyanBridge pour sortir dans les lunettes.
- **Persona** : le prompt système d'Édit est chaleureux, motivant, avec humour absurde/noir
  dosé ; « mode sérieux » coupe l'humour.
- **Cerveau PC** : préférences `edit_backend_*`, bouton « Tester le PC », bouton « Utiliser le
  PC comme LLM » (configure le VLM distant OpenAI-compatible vers `http://…:8787/v1`, modèle
  `edit`). Repli local automatique si le PC est indisponible.
- **Mémoire** : notes nommées, OCR et transcriptions poussés vers `/memory/upsert` (asynchrone,
  sans bloquer la réponse) ; les souvenirs pertinents sont recherchés via `/memory/search`
  avant une commande et injectés dans le prompt.
- **Journal de journée** : interrupteur UI ; chaque phrase détectée est transcrite localement
  en note `JOURNAL`, poussée vers la mémoire PC, sans TTS pendant le journal. Le
  reconnaisseur de mot-clé continue de tourner en parallèle : une phrase contenant le wake
  word est routée vers l'assistant (réponse TTS), le reste va au journal. Arrêt par
  « arrête le journal » ou par l'interrupteur. Le bouton **Résumer la journée** envoie les
  notes `JOURNAL` du jour au PC, enregistre le résumé en note `JOURNAL_SUMMARY` et le lit.
- **Dictée à la demande** : « Dicter une note maintenant » capture la phrase suivante sans
  mot-clé et l'enregistre comme note nommée.
- **Agenda** : outils `list_calendar_events` et `create_calendar_event` (calendrier Android,
  rappel optionnel) ; bouton « Autoriser l’agenda ». Les rendez-vous restent dans le calendrier
  local, aucune donnée n'est envoyée au cloud.
- **Notifications** : l'outil `read_notifications` lit les dernières notifications via le
  listener déjà présent dans CyanBridge ; un bouton ouvre les réglages Android d'accès aux
  notifications. Lecture seule pour l'instant (pas de réponse automatique).
- **Gestes des mains** (lunettes HeyCyan sélectionnées) : service caméra sur le flux headless
  `LivePreviewManager`, MediaPipe Hand Landmarker, classifieur de gestes :
  - paume ouverte : dicter une note ;
  - pincement : valider ;
  - poing : annuler ;
  - balayage gauche : statut des lunettes ;
  - balayage droit : « lis ce que je vois » (photo + OCR).
- **OCR auto** : branché sur les photos du flux d'origine et sur `capture_photo`, avec note
  nommée associée.
- **Mémoire des scènes** : quand le service vision tourne et qu'un VLM est configuré, une image
  est décrite toutes les 60 s par le VLM (local ou PC) puis enregistrée comme note `SCENE`
  avec l'image, et poussée dans la mémoire PC.
- **Mémoire des personnes** : quand la caméra des lunettes tourne, MediaPipe Face Detector
  repère les visages et MobileNetV3 les transforme en embeddings locaux ; une personne
  inconnue est enrôlée automatiquement, son résumé (`vue N fois, dernière apparition…`) est
  poussé vers la mémoire PC, et elle est oubliée après 30 jours si elle n'est pas nommée.
  Les vignettes et embeddings restent dans `files/agent_faces/` sur le téléphone.
- **Wake word** : Vosk hors-ligne ; le service de premier plan `AgentWakeService` gère aussi
  la dictée et le journal. L'UI permet d'enregistrer une phrase (2,5 s), de la transcrire
  localement et de l'utiliser comme mot-clé textuel personnalisé. Ce n'est pas encore un
  modèle acoustique entraîné sur la voix de l'utilisateur.

## Parcours d'une commande

1. Le micro du téléphone (ou le wake word) détecte une phrase ; Vosk la transcrit.
2. Le téléphone interroge la mémoire PC (si joignable) et prépare la commande.
3. Si le PC est actif, le LLM 7B abliterated décide d'appeler un outil ou de répondre ; le
   téléphone exécute les outils localement (photo, OCR, agenda, note, TTS, webhook).
4. La réponse courte est lue par le TTS ; notes et transcriptions sont poussées vers la
   mémoire PC en arrière-plan.
5. Si le PC dort, le petit Gemma local ou le mode déterministe prend le relais.

## Limites connues / suite

- **Voix** : la voix actuelle est Android TTS via `AssistantSpeaker`, avec sélection
  automatique de la meilleure voix hors-ligne et préférence pour une voix féminine quand le
  moteur Android en expose une. L'objectif « très naturelle, émotion et accent
  franco-espagnol » demande encore Kokoro/Sherpa‑ONNX (ou un fine‑tuning de voix) sur le
  téléphone ; non intégré dans ce lot. Le clin d'œil Astérix est dans le prompt téléphone et
  dans la persona PC.
- **Mémoire visuelle et visages** : l'enrôlement local automatique et l'oubli à 30 jours sont
  câblés, mais l'embedding de visage est un MobileNetV3 générique (qualité d'identité
  inférieure à ArcFace/FaceNet) ; le nommage manuel est disponible via les outils
  `list_people` et `name_person`. Aucune image de visage n'est envoyée au PC, seul le résumé
  textuel l'est ; les images de scène, elles, partent au VLM PC si le mode distant est actif.
- **Contrôle des apps/notifications** : la lecture des notifications est là ; répondre aux
  notifications et piloter les apps via l'accessibilité existante de CyanBridge restent à
  relier à Édit.
- **OpenCV** : les gestes utilisent MediaPipe Hand Landmarker et de la géométrie Kotlin,
  jugés plus fiables que OpenCV seul pour les landmarks. OpenCV pourra servir au
  prétraitement d'image si nécessaire.
- **Validation matérielle** : aucun téléphone ADB n'était connecté ; l'émulateur local se
  ferme au démarrage sur cet hôte. Les builds et tests unitaires passent, mais les gestes, le
  wake word, Vosk et le TTS restent à valider sur le Honor Magic 8 et les lunettes.
- **NPU** : la release est construite avec `-PreleaseWithoutNpu=true` (QAIRT absent).
