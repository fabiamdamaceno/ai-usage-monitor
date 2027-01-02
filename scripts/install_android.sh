#!/usr/bin/env bash
# Builds and installs the app on your phone (USB) or watch (Wi-Fi).
#
#   scripts/install_android.sh phone [SERIAL]
#   scripts/install_android.sh watch IP:PORT
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=scripts/i18n.sh
source "$ROOT/scripts/i18n.sh"

UI_LANG="$(aiu_detect_lang)"
msg() { aiu_msg "$UI_LANG" "$@"; }
die() { printf '%s: %s\n' "$(msg err_prefix)" "$*" >&2; exit 1; }

SDK="${ANDROID_HOME:-$HOME/Android/Sdk}"
ADB="$SDK/platform-tools/adb"
PACKAGE=com.aiusagemonitor.app
TARGET="${1:-}"
SERIAL="${2:-}"

[[ "$TARGET" == phone || "$TARGET" == watch ]] || { msg android_usage; exit 1; }
[[ -x "$ADB" ]] || die "$(msg android_no_adb "$ADB")"

if [[ "$TARGET" == watch ]]; then
  [[ -n "$SERIAL" ]] || die "$(msg android_watch_needs_addr)"
  "$ADB" connect "$SERIAL"
  MODULE=wear
else
  MODULE=app
fi
DEVICE=("$ADB")
if [[ -n "$SERIAL" ]]; then DEVICE+=(-s "$SERIAL"); fi
"${DEVICE[@]}" get-state >/dev/null 2>&1 || die "$(msg android_no_device "$ADB")"

msg android_building
ANDROID_HOME="$SDK" "$ROOT/android-wear/gradlew" -p "$ROOT/android-wear" ":$MODULE:assembleRelease"

msg android_installing
"${DEVICE[@]}" install -r "$ROOT/android-wear/$MODULE/build/outputs/apk/release/$MODULE-release.apk"
# Compile to native code right away so the app starts faster
"${DEVICE[@]}" shell cmd package compile -m speed -f "$PACKAGE" >/dev/null

echo
if [[ "$TARGET" == phone ]]; then
  msg android_done_phone
else
  msg android_done_watch
fi
