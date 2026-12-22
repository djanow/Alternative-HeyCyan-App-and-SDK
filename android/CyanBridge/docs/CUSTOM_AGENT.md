# Édit — agent embarqué (couche `com.custom.agent.*`)

La conception produit/stack complète (backend PC, mémoire, journal, gestes, suite) est
dans [docs/EDIT.md](../../../docs/EDIT.md). Cette fourche de CyanBridge ajoute un agent autonome et embarqué sans modifier les
gestionnaires BLE/Wi-Fi, la synchronisation média, l'OTA ni les écrans d'origine. Tout le
code nouveau vit sous `app/src/main/java/com/custom/agent/`, avec un seul point d'entrée
dans le manifeste (activité `AgentActivity` + service `AgentWakeService`).

## Ce qui est intégré

| Brique | Implémentation | Package |
| --- | --- | --- |
| VLM local | LiteRT-LM via le moteur CyanBridge existant, modèle `.litertlm` importé par l'utilisateur | `vision` |
| VLM distant | Endpoint OpenAI-compatible (`/v1/chat/completions`), image en base64 | `vision` |
| Déchargement | Minuteur d'inactivité (180 s par défaut, réglable) + bouton Décharger | `vision` |
| OCR auto | ML Kit Text Recognition (modèle latin embarqué, hors-ligne) | `vision` |
| Wake word | Vosk hors-ligne, grammaire limitée au mot-clé, service de premier plan ; enregistrement d'une phrase et transcription locale | `voice` |
| VAD / fin de phrase | Détecteur d'énergie local, 1,2 s de silence | `voice` |
| STT | Reconnaissance Vosk plein vocabulaire après le mot-clé | `voice` |
| TTS | Pile TTS existante de CyanBridge (`AssistantSpeaker`), donc route A2DP/SCO des lunettes | `voice` |
| Outils | Registre JSON + validation de schéma + parsing tolérant | `core`, `tools` |
| Stockage | Room : `agent_notes` (transcriptions nommées) et `agent_ocr` | `storage` |
| UI | Compose Material 3 dans le thème CyanBridge | `ui` |

Le moteur vocal utilise le modèle français `vosk-model-small-fr-0.22` embarqué dans
`assets/custom_agent/vosk-model-small-fr-0.22.zip` (41 Mo compressés, 68 Mo extraits une
fois dans `files/agent_models/vosk-model-small-fr-0.22/`). La langue de dictée est donc le
français ; le TTS est verrouillé sur le français.

## Écran d'accueil

Le premier onglet **Accueil** résume l'usage quotidien : bouton **Parler** (une question sans
mot-clé, via `AgentWakeService.ACTION_ASK`), état des lunettes, du PC et du téléphone,
journal, résumé du jour, derniers souvenirs et carte « conseil d'Astérix » (mode démo si
aucun VLM n'est chargé) et une carte **Mise en route** qui vérifie micro, wake word, PC,
lunettes et VLM. Le lanceur `.custom.agent.ui.AgentActivity` est un garde natif ; l'écran
Compose réel est `AgentComposeActivity`. En cas de crash au démarrage, le lancement suivant
affiche la pile dans une vue Android simple (rapports antérieurs à la mise à jour ignorés). La mémoire PC est exportée vers un cache Room local pour une recherche
hors ligne de secours. Les 6 derniers échanges sont conservés en mémoire du processus et injectés
dans le prompt pour les relances. Le bouton **Brief du jour** agrège agenda, notifications et souvenirs récents
dans une note `BRIEF` lue à voix haute. L'onglet **Lunettes** regroupe le diagnostic (BLE, batterie,
température, firmware) et les actions photo/scène ; il renvoie vers CyanBridge classique pour
le live, la synchro et l'OTA. Les onglets suivants restent **Wake**, **Contrôles**, **Modèles**,
**Historique** et **Debug**. Dans la variante coinstallable, seul le lanceur **Édit** est
exposé ; CyanBridge classique s'ouvre depuis l'accueil.

## Outils exposés au VLM

Le registre public contient onze outils :

1. `capture_photo()` — photo via `GlassesAiPhotoCapture` (transport natif de la famille de
   lunettes sélectionnée), enregistrée dans `files/agent_photos/`.
2. `run_ocr(image_path)` — OCR ML Kit ; seules les images possédées par l'agent (dossier
   photos ou cache de l'application) sont acceptées.
3. `save_named_note(title, content, tags)` — note nommée Room avec type et tags dérivés.
4. `get_glasses_status()` — modèle sélectionné, BLE, batterie des lunettes, Wi-Fi, batterie
   du téléphone, RAM libre.
5. `speak_to_user(text)` — lecture TTS courte.
6. `list_calendar_events(days, limit)` et `create_calendar_event(title, start, ...)` —
   lecture et création de rendez-vous Android avec rappel optionnel.
7. `read_notifications(limit)` — dernières notifications du téléphone (lecture seule, via
   l'accès notifications de CyanBridge).
8. `list_people(limit)` et `name_person(face_id, name)` — liste des personnes enrôlées et
   nommage/oubli d'un prénom.
9. `trigger_webhook(action, payload)` — POST JSON vers l'URL configurée, jeton Bearer
   optionnel.

Le modèle doit répondre par un JSON unique, par exemple
`{"tool":"capture_photo","args":{}}` ou `{"answer":"Texte lu."}`. Le parseur accepte aussi
`tool_calls`, la forme OpenAI `function`, les blocs Markdown et les arguments encodés en
chaîne. Toute réponse invalide est signalée au modèle pour un nouvel essai ; les appels
sont limités à quatre tours et six outils par tour. En l'absence de VLM, un mode
déterministe français conduit quand même `capture_photo`, `run_ocr`, `get_glasses_status`,
`save_named_note` et `trigger_webhook` pour les commandes simples.

## Cycle de vie et batterie

- Le service `AgentWakeService` est un `ForegroundService` de type `microphone` (le
  manifeste autorise aussi `connectedDevice`). Il n'est démarré que par l'interrupteur de
  l'UI, après permission microphone.
- Le détecteur de mot-clé ne consomme que les trames contenant de la parole ; le
  reconnaisseur plein vocabulaire n'est créé qu'après la détection de « hey cyan ».
- Pendant la lecture de la réponse, la capture est mise en pause pour éviter que le TTS
  redéclenche le mot-clé.
- Le VLM local est déchargé après le délai d'inactivité configuré (180 s par défaut) et
  rechargé paresseusement à la commande suivante. L'UI affiche l'état et permet de forcer
  le déchargement.
- La capture et la lecture passent par les routes audio existantes de CyanBridge ; quand un
  appareil Bluetooth SCO est disponible, l'entrée micro est routée vers celui-ci
  (`AgentAudioRoute`).

## Permissions

Déjà déclarées par CyanBridge et utilisées par la couche :

- `RECORD_AUDIO` (wake word et dictée) ;
- `POST_NOTIFICATIONS` (notification du service, Android 13+) ;
- `BLUETOOTH_CONNECT` (lunettes, Android 12+) ;
- `INTERNET` (VLM distant et webhook) ;
- `FOREGROUND_SERVICE` et `FOREGROUND_SERVICE_MICROPHONE` (service d'écoute).

L'UI demande ces permissions au moment d'activer le wake word. Le refus du microphone
désactive proprement l'interrupteur et l'écrit dans le journal.

## Installer un VLM local

Dans l'onglet **Wake**, le bouton **Enregistrer un wake word** coupe le service d'écoute le temps de la
capture, enregistre 2,5 s, transcrit la phrase avec Vosk et la propose comme mot-clé
(modifiable). C'est un mot-clé textuel personnalisé, pas un modèle acoustique entraîné.

L'OCR auto est aussi branché sur les photos du flux de questions lunettes d'origine par
`AgentPhotoHooks.onPhotoReady` : l'image est copiée dans `files/agent_photos/` et océrisée
en arrière-plan, sans retarder la question. Un bouton **Dicter une note maintenant**
demande au service de capturer la prochaine phrase sans mot-clé, de l'enregistrer comme note
nommée puis de rendre la main (au wake word s'il était actif, sinon le service s'arrête).

L'APK ne contient aucun poids de VLM (pour ne pas dépasser plusieurs centaines de Mo).
Sur le téléphone :

1. Copier un fichier `.litertlm` compatible LiteRT-LM (par exemple SmolVLM, PaliGemma,
   Qwen2-VL ou Gemma 3n exporté en `.litertlm`) dans le stockage du téléphone.
2. Ouvrir **Édit** (icône Édit) → onglet **Modèles** → **Choisir un modèle** et sélectionner le
   fichier. Il est copié en flux dans le stockage privé de l'application
   (`files/agent_models/`).
3. Appuyer sur **Charger**. L'état et la mémoire libre sont visibles en haut de l'écran.
4. Pour le remote, activer **Utiliser le serveur distant** et renseigner une URL de base
   OpenAI-compatible (ex. `http://192.168.1.20:11434/v1`), le modèle et éventuellement la
   clé API.

Le moteur local est le moteur LiteRT-LM de CyanBridge, avec un contexte de 4096 tokens,
quatre threads CPU et le backend CPU (choix conservateur pour la consommation). Pour un
téléphone compatible, les mêmes poids peuvent être utilisés par le sélecteur de modèles
d'origine de CyanBridge, qui garde ses propres réglages GPU/NPU.

## Compiler

Prérequis : JDK 21, SDK Android 37.1, NDK 27.2.12479018, CMake 3.22.1 (le build Gradle
installe/ télécharge le reste). Le sous-module `myvu-upstream` doit être présent.

```bash
cd android/CyanBridge
export JAVA_HOME=/home/jeanm/android-build/jdk21
export ANDROID_HOME=/home/jeanm/android-build/android-sdk
git submodule update --init --depth 1   # depuis la racine de la fourche
./gradlew :app:assembleDebug -PtestAbi=arm64-v8a
./gradlew :app:assembleRelease -PtestAbi=arm64-v8a
```

`-PforkApplicationIdSuffix=.edit` produit une variante coinstallable
(`com.fersaiyan.cyanbridge.edit`) qui s'installe à côté de CyanBridge officiel malgré la
signature différente ; sans cette option, le package reste `com.fersaiyan.cyanbridge` et
remplace l'application officielle. `-PtestAbi=arm64-v8a` n'est pas obligatoire mais accélère
fortement le build et produit un APK téléphone. Sur une machine chargée, limiter la mémoire :

```bash
./gradlew --no-daemon --no-parallel :app:assembleDebug -PtestAbi=arm64-v8a \
  --max-workers=2 -Dorg.gradle.jvmargs='-Xmx4g -XX:+UseParallelGC' \
  -Pkotlin.compiler.execution.strategy=in-process
```

La release fournie dans `artifacts/` est construite avec `-PreleaseWithoutNpu=true` : le
runtime NPU Qualcomm/QAIRT n'était pas disponible sur la machine de build, donc seuls les
chemins CPU/GPU sont embarqués. Le build de release utilise `keystore.properties` à la racine de `android/CyanBridge` :

```properties
storeFile=fork-release.jks
storePassword=...
keyAlias=cyanbridge-fork
keyPassword=...
```

Ne jamais committer ce fichier ni le keystore. Sans lui, l'APK release n'est pas signé.
L'APK de debug est signé avec la clé de debug standard (ou la clé de release si
`keystore.properties` existe, comportement d'origine de CyanBridge).

## Vérifier

```bash
./gradlew :app:testDebugUnitTest --tests 'com.custom.agent.*'
aapt2 dump badging app/build/outputs/apk/debug/app-debug.apk | grep -E 'package:|launchable-activity|native-code'
```

Les 14 tests ajoutés couvrent le parseur d'appels d'outils (direct, OpenAI, fences,
JSON invalide), le nommage automatique des notes, la validation du registre, la liste exacte
des outils, la géométrie des gestes de la main et le contrat HTTP du VLM distant
OpenAI-compatible (serveur local de test).

Limites connues de cette première fourche : la dictée Vosk est française ; la release
livrée n'a pas le runtime NPU ; le VLM local
n'est pas un modèle de tool-calling spécialisé et peut produire des appels imparfaits (le
parseur tolérant et le mode déterministe atténuent ce point) ; l'application n'a pas été
testée sur lunettes physiques dans cet environnement (aucun appareil ADB connecté) ; la
capture photo dépend du transport natif de la famille sélectionnée par CyanBridge.
