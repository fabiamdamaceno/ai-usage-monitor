#!/usr/bin/env bash
# Installs the collection service on this machine (PC or Raspberry Pi) and, on Cinnamon, the applet.
# Can be run again at any time to update.
#
#   scripts/install.sh                          PC that reads quotas (and can serve the phone)
#   scripts/install.sh --server                 service only, no desktop UI (Raspberry Pi)
#   scripts/install.sh --mirror https://host    PC that mirrors another server
#   scripts/install.sh --local                  switch back from mirror mode to local reading
#
# When updating, mirror mode and language are preserved without needing to pass --mirror again.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=scripts/i18n.sh
source "$ROOT/scripts/i18n.sh"

CONFIG_DIR="$HOME/.config/ai-usage-monitor"
ENV_FILE="$CONFIG_DIR/daemon.env"
DESKTOP=auto
MIRROR_URL=""
LOCAL=no
MIN_RUST=1.85

BASE_LANG="$(aiu_base_lang)"
UI_LANG="$(aiu_detect_lang)"

msg() { aiu_msg "$UI_LANG" "$@"; }
die() { printf '%s: %s\n' "$(msg err_prefix)" "$*" >&2; exit 1; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --server) DESKTOP=no ;;
    --mirror) MIRROR_URL="${2:-}"; [[ -n "$MIRROR_URL" ]] || die "$(msg install_mirror_needs_url)"; shift ;;
    --local) LOCAL=yes ;;
    -h|--help) msg install_help; exit 0 ;;
    *) die "$(msg install_unknown_opt "$1")" ;;
  esac
  shift
done

[[ $EUID -ne 0 ]] || die "$(msg install_no_root)"
export PATH="$HOME/.local/bin:$HOME/.cargo/bin:$PATH"
command -v cargo >/dev/null || die "$(msg install_no_rust)"
RUST_VERSION="$(rustc --version 2>/dev/null | cut -d' ' -f2 || true)"
[[ "$(printf '%s\n' "$MIN_RUST" "${RUST_VERSION:-0}" | sort -V | head -1)" == "$MIN_RUST" ]] ||
  die "$(msg install_old_rust "${RUST_VERSION:-$(msg install_unknown_ver)}" "$MIN_RUST")"
command -v cc >/dev/null || die "$(msg install_no_cc)"
command -v curl >/dev/null || die "$(msg install_no_curl)"
systemctl --user show-environment >/dev/null 2>&1 || die "$(msg install_no_systemd)"

if [[ -z "$MIRROR_URL" && "$LOCAL" == no && -r "$ENV_FILE" ]]; then
  MIRROR_URL="$(sed -n 's/^AI_USAGE_UPSTREAM_URL=//p' "$ENV_FILE" | tail -1)"
  if [[ -n "$MIRROR_URL" ]]; then msg install_keeping_mirror "$MIRROR_URL"; fi
fi
if [[ -n "$MIRROR_URL" ]]; then
  [[ "$MIRROR_URL" =~ ^https://[A-Za-z0-9.-]+(:[0-9]{1,5})?/?$ ]] || die "$(msg install_invalid_url)"
  [[ -s "$CONFIG_DIR/upstream.token" ]] || die "$(msg install_missing_upstream_token "$CONFIG_DIR/upstream.token")"
fi

msg install_building
cargo build --release --locked --manifest-path "$ROOT/daemon/Cargo.toml"
install -Dm755 "$ROOT/daemon/target/release/ai-usage-daemon" "$HOME/.local/bin/ai-usage-daemon"

msg install_writing_config "$ENV_FILE"
mkdir -p "$CONFIG_DIR"
chmod 700 "$CONFIG_DIR"
BINS=()
for pair in CODEX_BIN:codex AGY_BIN:agy CLAUDE_BIN:claude; do
  var="${pair%%:*}"
  bin="$(command -v "${pair#*:}" 2>/dev/null || true)"
  if [[ -z "$bin" && -r "$ENV_FILE" ]]; then
    # This terminal may not see a CLI that already worked (e.g. nvm not loaded)
    old="$(sed -n "s/^$var=//p" "$ENV_FILE" | tail -1)"
    if [[ -x "$old" ]]; then bin="$old"; PATH="$PATH:$(dirname "$old")"; fi
  fi
  if [[ -n "$bin" ]]; then BINS+=("$var=$bin"); fi
done
ENV_VARS=("PATH=$PATH" "AI_USAGE_LANG=$BASE_LANG" "${BINS[@]}")
if [[ -n "$MIRROR_URL" ]]; then ENV_VARS+=("AI_USAGE_UPSTREAM_URL=$MIRROR_URL"); fi
{
  msg install_env_header
  # systemd does not know the terminal's PATH, and npm-installed CLIs need to find node
  printf '%s\n' "${ENV_VARS[@]}"
} > "$ENV_FILE"
chmod 600 "$ENV_FILE"

msg install_starting
install -Dm644 "$ROOT/daemon/deploy/ai-usage-daemon.service" "$HOME/.config/systemd/user/ai-usage-daemon.service"
systemctl --user daemon-reload
systemctl --user enable --quiet ai-usage-daemon.service
systemctl --user restart ai-usage-daemon.service

WINDOW=no
APPLET=no
if [[ "$DESKTOP" == auto ]]; then
  if python3 -c 'import cairo, gi; gi.require_version("Gtk", "3.0")' 2>/dev/null; then
    WINDOW=yes
    install -Dm755 "$ROOT/desktop-cinnamon/window/ai_usage_window.py" "$HOME/.local/bin/ai-usage-window"
  else
    msg install_window_deps
  fi
  if command -v cinnamon >/dev/null; then
    APPLET=yes
    mkdir -p "$HOME/.local/share/cinnamon/applets"
    ln -sfn "$ROOT/desktop-cinnamon/applet/ai-usage-monitor@local" "$HOME/.local/share/cinnamon/applets/ai-usage-monitor@local"
  else
    msg install_no_cinnamon
  fi
fi

msg install_checking
ANSWER=""
for _ in $(seq 30); do
  if ANSWER="$(curl -sS -m 2 http://127.0.0.1:8787/v1/health 2>/dev/null)"; then break; fi
  sleep 1
done
[[ -n "$ANSWER" ]] || die "$(msg install_no_response)"
# Only this service answers like this; another program would receive the phone's access token
[[ "$ANSWER" == *schemaVersion* ]] || die "$(msg install_port_taken)"

echo
if env "${ENV_VARS[@]}" "AI_USAGE_LANG=$UI_LANG" "$HOME/.local/bin/ai-usage-daemon" doctor; then
  echo
  msg install_done
else
  echo
  msg install_no_data
fi
if [[ $APPLET == yes ]]; then msg install_hint_applet; fi
if [[ $WINDOW == yes ]]; then msg install_hint_window; fi

# On a PC the service follows the session; only a server needs it with nobody logged in
if [[ "$DESKTOP" == no && "$(loginctl show-user "$USER" -p Linger --value 2>/dev/null)" != yes ]]; then
  echo
  msg install_hint_linger "$USER"
fi
