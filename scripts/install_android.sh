#!/usr/bin/env bash
# Compila e instala o app no celular (USB) ou no relógio (Wi-Fi).
#
#   scripts/install_android.sh phone [SERIAL]
#   scripts/install_android.sh watch IP:PORTA
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SDK="${ANDROID_HOME:-$HOME/Android/Sdk}"
ADB="$SDK/platform-tools/adb"
PACKAGE=com.aiusagemonitor.app
TARGET="${1:-}"
SERIAL="${2:-}"

die() { echo "erro: $*" >&2; exit 1; }

[[ "$TARGET" == phone || "$TARGET" == watch ]] || { sed -n '2,5p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'; exit 1; }
[[ -x "$ADB" ]] || die "adb não encontrado em $ADB. Instale o Android SDK ou defina ANDROID_HOME"

if [[ "$TARGET" == watch ]]; then
  [[ -n "$SERIAL" ]] || die "informe IP:PORTA mostrados em Depuração sem fio no relógio"
  "$ADB" connect "$SERIAL"
  MODULE=wear
else
  MODULE=app
fi
DEVICE=("$ADB")
if [[ -n "$SERIAL" ]]; then DEVICE+=(-s "$SERIAL"); fi
"${DEVICE[@]}" get-state >/dev/null 2>&1 || die "nenhum aparelho autorizado (ou há mais de um: informe o SERIAL). Veja: $ADB devices"

echo "==> Compilando"
ANDROID_HOME="$SDK" "$ROOT/android-wear/gradlew" -p "$ROOT/android-wear" ":$MODULE:assembleRelease"

echo "==> Instalando"
"${DEVICE[@]}" install -r "$ROOT/android-wear/$MODULE/build/outputs/apk/release/$MODULE-release.apk"
# Compila para código nativo já na instalação: o app abre mais rápido
"${DEVICE[@]}" shell cmd package compile -m speed -f "$PACKAGE" >/dev/null

if [[ "$TARGET" == phone ]]; then
  echo
  echo "Pronto. Para conectar o app ao servidor, rode no servidor e aponte a câmera do celular:"
  echo "  ~/.local/bin/ai-usage-daemon pair"
else
  echo
  echo "Pronto. O relógio recebe os dados do app do celular; abra o app no celular uma vez."
fi
