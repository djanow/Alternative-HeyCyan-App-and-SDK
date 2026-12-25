#!/usr/bin/env bash
# E2E smoke test for the Édit agent on a booted emulator.
#
# Usage (from android/CyanBridge):
#   ADB=/path/to/adb scripts/e2e_agent_emulator.sh /path/to/app-release.apk
#
# Validates: activity launch, Mot-clé default, wake service, Brief du jour, Plugins bridge and
# Tasker setup screen. Glasses-only behaviour (SCO audio, camera LED) needs real hardware.
set -euo pipefail

APK="${1:?usage: e2e_agent_emulator.sh APK}"
ADB="${ADB:-adb}"
PKG="com.fersaiyan.cyanbridge.edit"
ACTIVITY="com.custom.agent.ui.AgentActivity"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

pass() { printf 'PASS  %s\n' "$1"; }
fail() { printf 'FAIL  %s\n' "$1" >&2; exit 1; }
wait_for() {
    local what="$1" deadline=$((SECONDS + 30))
    shift
    until "$@" >/dev/null 2>&1; do
        [ "$SECONDS" -lt "$deadline" ] || fail "timeout waiting for $what"
        sleep 1
    done
    pass "$what"
}
dump_ui() {
    "$ADB" shell uiautomator dump /sdcard/e2e_window.xml >/dev/null
    "$ADB" exec-out cat /sdcard/e2e_window.xml > "$TMP/window.xml"
}
assert_text() {
    dump_ui
    grep -qF -- "$1" "$TMP/window.xml" || fail "missing UI text: $1"
    pass "UI text: $1"
}
tap_text() {
    dump_ui
    local coords
    coords="$(python3 - "$TMP/window.xml" "$1" <<'PY'
import sys, xml.etree.ElementTree as ET
target = sys.argv[2]
for node in ET.parse(sys.argv[1]).getroot().iter("node"):
    if node.attrib.get("text") == target or node.attrib.get("content-desc") == target:
        x1, y1, x2, y2 = map(int, node.attrib["bounds"].strip("[]").replace("][", ",").split(","))
        if x2 <= x1 or y2 <= y1:
            continue
        print((x1 + x2) // 2, (y1 + y2) // 2)
        raise SystemExit
raise SystemExit(1)
PY
)" || fail "button not found: $1"
    "$ADB" shell input tap $coords
}
no_crash() {
    if "$ADB" logcat -d -t 1000 2>/dev/null | grep -qE 'FATAL EXCEPTION|ClassNotFoundException'; then
        "$ADB" logcat -d -t 300 | grep -A15 'FATAL EXCEPTION' >&2 || true
        fail "$1: app crash in logcat"
    fi
    pass "$1: no crash"
}

if "$ADB" shell getprop persist.sys.locale 2>/dev/null | grep -qi '^fr'; then
    OPEN_EDIT="Ouvrir Édit (mot-clé)"
    TASKER_SETUP="Configurer Tasker"
else
    OPEN_EDIT="Open Édit (wake word)"
    TASKER_SETUP="Tasker setup"
fi

"$ADB" get-state >/dev/null 2>&1 || fail "no adb device/emulator"
"$ADB" shell getprop sys.boot_completed | tr -d '\r' | grep -qx 1 || fail "emulator is not booted"
"$ADB" install -r "$APK" >/dev/null
pass "APK installed"
# Start from a clean app state so the default wake phrase and the wake-off path are tested.
"$ADB" shell pm clear "$PKG" >/dev/null
pass "app data cleared"
"$ADB" shell pm grant "$PKG" android.permission.RECORD_AUDIO >/dev/null 2>&1 || true
"$ADB" shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER "$PKG" | grep -q 'AgentActivity' || fail "Édit n'est pas le lanceur"
pass "Édit is the only launcher"

"$ADB" logcat -c
"$ADB" shell am force-stop "$PKG"
"$ADB" shell am start -n "$PKG/$ACTIVITY" >/dev/null
sleep 3
"$ADB" shell dumpsys activity activities | grep -q "$ACTIVITY" || fail "Édit activity did not start"
pass "Édit activity starts"
no_crash "launch"
assert_text "Parler"
assert_text "Gemini Live"
assert_text "Cerveau : PC"
tap_text "Configurer le wake word"
sleep 2
assert_text "Mot-clé de réveil d’Édit"
assert_text "Mot-clé actuel : « ok édit »"

# Wake switch is the clickable control on the right of the "Écoute du wake word" row.
dump_ui
switch="$(python3 - "$TMP/window.xml" <<'PY'
import sys, xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
row = None
for node in root.iter("node"):
    if node.attrib.get("text") == "Écoute du wake word":
        row = node.attrib["bounds"]
        break
if not row:
    raise SystemExit(1)
y1, y2 = map(int, row.strip("[]").replace("][", ",").split(",")[1::2])
for node in root.iter("node"):
    if node.attrib.get("clickable") != "true":
        continue
    x1, ny1, x2, ny2 = map(int, node.attrib["bounds"].strip("[]").replace("][", ",").split(","))
    if x1 > 500 and min(ny2, y2) - max(ny1, y1) > 0:
        print((x1 + x2) // 2, (ny1 + ny2) // 2)
        raise SystemExit
raise SystemExit(1)
PY
)" || fail "wake switch not found"
if "$ADB" shell dumpsys activity services "$PKG" | grep -q 'AgentWakeService'; then
    pass "wake service starts"
else
    "$ADB" shell input tap $switch
    sleep 5
    "$ADB" shell dumpsys activity services "$PKG" | grep -q 'AgentWakeService' || fail "wake service not running"
    pass "wake service starts"
fi
assert_text "Service d’écoute actif"
# Vosk needs an emulator-native library; an arm64-only test APK on an x86_64 emulator logs a JNA
# link error, so require the loaded grammar only when the APK ships x86_64 Vosk.
if unzip -Z1 "$APK" | grep -q 'lib/x86_64/libvosk.so'; then
    "$ADB" logcat -d -t 1000 | grep -q 'VoskAPI.*UpdateGrammarFst' || fail "Vosk grammar not loaded"
    pass "Vosk model/grammar loaded"
fi
no_crash "wake"
tap_text "← Retour"
sleep 2

# Lunettes tab (no glasses on the emulator, so it must show the disconnected state).
tap_text "Lunettes"
sleep 2
assert_text "Déconnectées"
assert_text "Gérer les lunettes (CyanBridge)"

# Brief du jour from Accueil.
tap_text "Accueil"
sleep 2
"$ADB" shell input swipe 540 1800 540 700 300
sleep 2
tap_text "Brief du jour"
# With the PC brain enabled, a cold model plus the phone's journal STT can delay the brief.
sleep 180
"$ADB" logcat -d -t 3000 | grep -q '\[BRIEF\]' || fail "Brief did not run"
pass "Brief du jour generated"
no_crash "Brief"
"$ADB" shell input swipe 540 1800 540 700 300
sleep 2
assert_text "Synchroniser la mémoire PC"
# The PC brain is enabled by the one-time fork configuration; no manual switch is needed.

# Camera safety controls: visible state and stop-all action (now under Réglages).
tap_text "Réglages"
sleep 2
tap_text "Contrôles"
sleep 2
assert_text "Caméra inactive"
assert_text "Tout couper (caméra)"
no_crash "Camera controls"

# Plugins screen and its bridge buttons.
"$ADB" shell am start -n "$PKG/com.fersaiyan.cyanbridge.MainActivity" \
    -a com.fersaiyan.cyanbridge.nav.OPEN_COMMUNITY_PLUGINS \
    --es com.fersaiyan.cyanbridge.nav.ROUTE COMMUNITY_PLUGINS >/dev/null
sleep 3
assert_text "$OPEN_EDIT"
assert_text "$TASKER_SETUP"
tap_text "$TASKER_SETUP"
sleep 3
assert_text "Installer Tasker (Play Store)"
assert_text "Installer AutoInput (Play Store)"
no_crash "Tasker setup"

printf '\nALL E2E CHECKS PASSED\n'
