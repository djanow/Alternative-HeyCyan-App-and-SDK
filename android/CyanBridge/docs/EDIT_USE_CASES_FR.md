# Édit — cas d'usage et démarrage (décembre 2026)

Ce document décrit ce que tu peux faire avec Édit, les commandes déclencheuses et les prérequis.
Il distingue ce qui est validé sur émulateur, ce qui demande le téléphone et ce qui demande les lunettes.

## Démarrage en 60 secondes

1. Installe l'APK `Édit .39` (application `com.fersaiyan.cyanbridge.edit`).
2. Ouvre l'icône **Édit .39**. C'est le seul lanceur : CyanBridge classique n'a plus d'icône
   et ne s'ouvre que depuis Édit. L'accueil s'appelle **Assistant** et affiche directement :
   **Parler**, **Gemini Live**, **Discussion**, **Lunettes**, **Historique**, **Brief du jour**,
   **Configurer le wake word** et **Réglages**.
3. Les onglets visibles sont **Accueil**, **Lunettes**, **Discussion**, **Historique**.
   Les réglages (Mot-clé, Contrôles, Modèles, Tasker, Debug) sont dans le bouton **Réglages**.
4. Le wake word par défaut est **« ok édit »**.
5. Le cerveau PC est activé par défaut (backend `http://100.111.33.89:8787`). Le PC doit être allumé
   et le téléphone sur Tailscale.
6. Pour la transcription STT, le téléphone envoie l'audio au PC (Whisper). Si le PC ne répond pas,
   Vosk prend le relais.

## Gemini Live derrière les lunettes

Gemini Live est la fonction Live de **CyanBridge classique**, pas du moteur de commandes Édit.
Elle passe par le relais CyanBridge et le micro/caméra des lunettes.

1. Ouvre l'icône **CyanBridge (plugins)**, ou depuis Édit `.32` : **Accueil → Gemini Live**
   (cela ouvre l'écran Gemini Live de CyanBridge).
2. Se connecter à CyanBridge est nécessaire pour obtenir un jeton Live.
3. Connecte les lunettes HeyCyan (Bluetooth, autorisations micro/caméra).
4. Lance Live :
   - bouton **Lancer Gemini Live maintenant** dans CyanBridge ;
   - ou dis **« Lancer le Live »** / **« Hey Cyan, lance le mode live »** si les lunettes sont connectées.
5. Le forfait gratuit donne **25 minutes par jour** ; le forfait Pro donne plus de quota.
   Il faut une connexion internet. Live utilise le micro et la caméra des lunettes ; la diode
   s'allume quand la caméra est utilisée.
6. Sans modèle local installé, CyanBridge propose Live au lieu des réponses locales.

Gemini Live et le reste ne sont pas la même chose : Live est une session vocale/vision continue
avec Google ; Édit gère le wake, les commandes, le journal, la mémoire et l'historique.

## Voix naturelle et STT

- **STT** : le backend utilise `faster-whisper` (`medium`, CPU, mono-tâche) au lieu de l'ancien
  `whisper small` par processus. Test : « Bonjour Jean-Marc, peux-tu me donner la météo de demain
  s'il te plaît ? » transcrit exactement en ~3 s. Les requêtes simultanées reçoivent 429 et le
  téléphone retombe sur Vosk.
- **TTS** : la voix neuronale française **Pocket TTS `estelle`** est servie par
  `edit-tts.service` sur `127.0.0.1:8795`, puis proxifiée par le backend `/tts` (~1,3 s). L'app
  la joue avant le TTS Android ; si le PC est indisponible, elle revient au TTS Android.
- **Réglage** : **Réglages → Contrôles → Voix naturelle PC (Pocket TTS)** ; **Debug → Tester TTS PC**.
- **Intonation** : la voix neuronale apporte une prosodie naturelle ; la personnalité et la
  ponctuation (points, virgules, exclamations) sont demandées au LLM. Il n'y a pas encore de
  contrôle émotionnel explicite par étiquette (joie/colère/tristesse) : l'émotion passe par le
  texte et le rythme. Pour les échanges les plus expressifs, Gemini Live reste la meilleure option.
- **Prérequis PC** : `edit-backend.service` et `edit-tts.service` actifs ; le téléphone doit
  joindre le backend Tailscale. Le premier chargement du modèle medium prend quelques dizaines de
  secondes.

## Gemini comme réponse aux questions

Deux chemins sont disponibles :

- **App Gemini / web** : après « ok édit », une question générale ouvre l'app Gemini si elle est
  installée, sinon `gemini.google.com` dans le navigateur. Le handoff n'ouvre plus Google Search
  (`TEXT_ASSIST` a été retiré). La question est passée dans l'URL mais Android ne fournit pas
  d'API officielle pour l'envoyer automatiquement ; il peut falloir appuyer sur Envoyer.
  Les commandes locales (photo, OCR, note, journal, batterie, lunettes, rappel, brief) restent sur Édit.
  Ce handoff ne fait pas d'appel au modèle Gemini API : sans clé valide, les réponses intégrées à
  Édit restent assurées par le modèle local 3B.
- **Gemini API (fiable)** : ajouter une clé Google AI Studio valide dans
  `~/.config/edit-backend/env` :

  ```bash
  EDIT_GEMINI_API_KEY=...
  ```

  puis `systemctl --user restart edit-backend`. Le backend envoie les questions texte à Gemini
  (`gemini-2.5-flash`) et garde les images sur le VLM local. Sans clé valide, le fallback local est
  `huihui_ai/qwen2.5-coder-abliterate:3b` (texte) et `huihui_ai/qwen2.5-vl-abliterated:7b` (images).

La clé Gemini trouvée sur le PC le 24/12/2026 était refusée (HTTP 401) ; elle n'est pas utilisée.

## Cas d'usage

### 1. Assistant vocal et wake word

| Cas d'usage | Déclencheur | Prérequis / état |
|---|---|---|
| Réveiller l'assistant | dire « ok édit » | service d'écoute actif, micro autorisé |
| Poser une question générale | « ok édit » + question | app Gemini/Google installée (repli PC) |
| Parler sans le wake | bouton **Parler** | micro |
| Arrêter l'écoute | couper **Écoute du wake word** | — |
| Changer le mot-clé | Mot-clé → préréglage ou texte → **Appliquer** | — |
| Enregistrer un mot-clé | **Enregistrer un wake word** (2,5 s) | Vosk local |
| Demander une commande | « ok édit, prends une photo », « … lis le panneau », « … batterie » | outils locaux |

### 2. Transcription, journal et voix

| Cas d'usage | Déclencheur | Prérequis / état |
|---|---|---|
| Journal continu | **Journal de journée** (Accueil) ou « arrête le journal » | micro ; transcrit tout ce qui est entendu |
| Note vocale | **Dicter une note** ou « dicte … » | micro |
| Transcription PC | automatique après le wake | backend PC + Whisper ; repli Vosk |
| Résumé de journée | **Résumer la journée** | journal du jour non vide + PC |
| Chercher un souvenir | question à Édit | mémoire PC ou cache local |
| Lire la réponse | TTS auto | **Lire la réponse (TTS)** |
| Voix française | TTS `fr` par défaut | moteur TTS Android |

Le mode Journal transcrit réellement tout ce que le micro entend, y compris une vidéo ou une
conversation de fond. C'est le comportement voulu, mais il faut le couper si tu ne veux que les
commandes. La transcription Whisper passe par le PC ; si le PC est occupé, le téléphone utilise Vosk.

### 3. Mémoire et historique

| Cas d'usage | Déclencheur | Prérequis / état |
|---|---|---|
| Mémoire longue | notes, OCR, journal, scènes envoyés au PC | Qdrant + bge-m3 sur le PC |
| Rappel sur le PC | recherche vectorielle avant réponse | PC en ligne |
| Cache hors ligne | **Synchroniser la mémoire PC** | Room v3 locale |
| Historique texte Obsidian | automatique à chaque souvenir | `EDIT_OBSIDIAN_DIR` |
| Copier l'ancien historique | endpoint `/obsidian/sync` | fait : 118 entrées |
| Conversation texte | **Discussion** | saisie + envoi |
| Contexte des relances | 6 derniers échanges en mémoire | — |

Fichier Obsidian actif : `/home/jeanm/Documents/mon-coffre/Édit/AAAA-MM-JJ.md`.
Chaque entrée est datée, typée et marquée pour éviter les doublons.

### 4. Vision, OCR et scènes

| Cas d'usage | Déclencheur | Prérequis / état |
|---|---|---|
| Prendre une photo | « prends une photo » | lunettes connectées |
| Lire un texte (OCR) | « lis le panneau » | photo + ML Kit OCR |
| Décrire une scène | « décris ce que je vois » | VLM local ou PC |
| Mémoire des scènes | Mémoire des scènes (Contrôles) | photo toutes les 60 s, caméra active |
| Mémoire des personnes | Mémoire des personnes (Contrôles) | caméra + empreinte locale |
| Gestes des mains | Gestes des mains (Contrôles) | caméra + MediaPipe |
| Aide à la Marche | plugin Walking Aid | caméra, traitement local |
| Journal visuel | plugin Visual Diary + profil Tasker | Tasker + AutoInput |

La description de scène automatique et la mémoire des personnes gardent la caméra ouverte : la
diode bleue s'allume. Le bouton **Tout couper (caméra)** arrête gestes, visages et scènes.
La LED ne peut pas être éteinte logiciellement tant que la caméra des lunettes travaille.

### 5. Réunions, sous-titres et traduction

- **Meeting Spark Notes** : résumé de réunion avec actions (micro, PC/local).
- **Live Caption Relay** : sous-titres de la parole, traduction optionnelle.
- **Hands-Free Translator** : traduction mains libres.
- **Auto Audio** : capture audio automatique (selon réglage).
- Ces fonctions utilisent le micro et non la caméra ; elles peuvent aussi capter une vidéo de fond.

### 6. Notes, agenda et notifications

- **Dicter une note** → note nommée, résumé, tags.
- **Brief du jour** : agenda + notifications + souvenirs, synthèse et enregistrement `BRIEF`.
- **Autoriser l'agenda** : lecture/création d'événements.
- **Autoriser l'accès aux notifications** : lecture des dernières notifications par l'outil dédié.
- **Rappelle-moi** : plugin natif de rappels/agenda.
- **Webhook** : envoi d'une action vers une URL configurée.

### 7. Automatisation, plugins et Tasker

- **Tasker** : agent local, AutoDiary, Visual Diary, assistant d'images Gemini/ChatGPT.
- **AutoInput** : nécessaire pour les profils qui agissent sur l'écran.
- **Plugins** : écran **CyanBridge (plugins)** ; certains sont natifs, d'autres dépendent de Tasker.
- **Préparation des assets** : les modèles des plugins activés sont téléchargés au démarrage.
- **Local Agent** : contrôle du téléphone via Tasker (installation et profils requis).
- **Boutons disponibles** : **Open Édit (wake word)**, **Tasker setup**, installations Play Store.

Tasker et AutoInput ne sont pas installés automatiquement par Édit.

### 8. Lunettes et personnalisation

- **Lunettes** : état, batterie, température, modèle sélectionné, bouton Gérer.
- **Gérer les lunettes (CyanBridge)** : appairage/reconnexion.
- **Tester la voix dans les lunettes** : message TTS.
- **Personnalisation des lunettes** (tons, LED, obturateur, phrase de réveil, firmware) :
  fonction de CyanBridge, selon le modèle et le forfait.
- **Méta / autres marques** : fonctions dépendant du SDK et du profil sélectionné.

### 9. Réglages et diagnostic

- **Mot-clé et écoute** : phrase, service, test vocal.
- **Contrôles** : journal, gestes, visages, scènes, OCR, TTS, backend PC, webhook, Tasker.
- **Modèles** : import LiteRT-LM, URL/modèle distant, déchargement automatique.
- **Réglages** : accès central depuis l'accueil.
- **Debug** : commande texte, appel d'outil brut, journal, **Tester l'app Gemini**.
- **Backend** : `/health`, `/stt`, `/memory/*`, `/journal/summarize`, `/obsidian/sync`,
  `/v1/chat/completions`.

## État de validation

Validé sur émulateur :

- lancement, accueil simplifié, réglages, Lunettes, wake `ok édit`, Vosk ;
- Brief, synchronisation mémoire, bloc caméra, Plugins/Tasker ;
- Whisper PC (échantillon) et garde-fou mono-tâche (200/429) ;
- ouverture de l'app Google avec question préremplie (`TEXT_ASSIST`) ;
- historique Obsidian et copie des anciens souvenirs ;
- tests unitaires du wake, du tri Gemini/commande et de la migration Room v1→v3.

Non validé ou dépendant du matériel :

- micro réel du téléphone → Whisper medium, et latence perçue (mesurée ~3 s sur le PC) ;
- version réelle de l'app Gemini sur ton téléphone (préremplissage/confirmation) ;
- lunettes HeyCyan : SCO, caméra, LED, gestes, visages, photos/OCR ;
- Tasker/AutoInput (installation et accessibilité) ;
- clé Gemini API valide.

## Limites connues

- Le mode Journal capture aussi le son des vidéos et de l'arrière-plan.
- Whisper medium sur CPU prend ~3 s par phrase ; les requêtes simultanées reçoivent 429 et
  retombent sur Vosk. Le modèle reste chargé en mémoire après le premier appel.
- La diode des lunettes ne peut pas être désactivée logiciellement pendant une capture caméra.
- L'ouverture de l'app Gemini ne garantit pas l'envoi automatique de la question.
- Les réponses de Gemini app ne sont pas récupérées par Édit ; seule la question est historisée.
- Le fact-checker n'est pas encore branché.
- La voix neuronale n'a pas de contrôle émotionnel explicite ; l'intonation vient du modèle et
  du texte.
