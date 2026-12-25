#!/usr/bin/env bash
# Instala o serviço de coleta neste computador (PC ou Raspberry Pi) e, no Cinnamon, o applet.
# Pode ser rodado de novo a qualquer momento para atualizar.
#
#   scripts/install.sh                          PC que lê as franquias (e pode servir o celular)
#   scripts/install.sh --server                 só o serviço, sem interface (Raspberry Pi)
#   scripts/install.sh --mirror https://host    PC que apenas espelha outro servidor
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CONFIG_DIR="$HOME/.config/ai-usage-monitor"
ENV_FILE="$CONFIG_DIR/daemon.env"
DESKTOP=auto
MIRROR_URL=""

die() { echo "erro: $*" >&2; exit 1; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --server) DESKTOP=no ;;
    --mirror) MIRROR_URL="${2:-}"; [[ "$MIRROR_URL" == https://* ]] || die "--mirror precisa de uma URL https://"; shift ;;
    -h|--help) sed -n '2,8p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) die "opção desconhecida: $1 (veja --help)" ;;
  esac
  shift
done

[[ $EUID -ne 0 ]] || die "rode com o seu usuário, sem sudo: as CLIs de IA usam o seu login"
export PATH="$HOME/.local/bin:$HOME/.cargo/bin:$PATH"
command -v cargo >/dev/null || die "Rust não encontrado. Instale em https://rustup.rs e rode de novo"
command -v cc >/dev/null || die "compilador C não encontrado. No Debian/Mint/Raspberry Pi OS: sudo apt install build-essential"
command -v curl >/dev/null || die "curl não encontrado. No Debian/Mint/Raspberry Pi OS: sudo apt install curl"
systemctl --user show-environment >/dev/null 2>&1 || die "systemd do usuário indisponível. Entre com uma sessão normal ou por SSH, não com su"

echo "==> Compilando o serviço"
cargo build --release --locked --manifest-path "$ROOT/daemon/Cargo.toml"
install -Dm755 "$ROOT/daemon/target/release/ai-usage-daemon" "$HOME/.local/bin/ai-usage-daemon"

echo "==> Gravando a configuração em $ENV_FILE"
mkdir -p "$CONFIG_DIR"
chmod 700 "$CONFIG_DIR"
if [[ -n "$MIRROR_URL" && ! -s "$CONFIG_DIR/upstream.token" ]]; then
  die "copie antes o token do servidor (arquivo ~/.config/ai-usage-monitor/api.token de lá) para $CONFIG_DIR/upstream.token"
fi
{
  echo "# Gerado por scripts/install.sh. Ajustes seus vão em daemon.local.env."
  # O systemd não conhece o PATH do terminal, e CLIs instaladas por npm precisam achar o node
  echo "PATH=\"$PATH\""
  for pair in CODEX_BIN:codex AGY_BIN:agy CLAUDE_BIN:claude; do
    if bin="$(command -v "${pair#*:}" 2>/dev/null)"; then echo "${pair%%:*}=$bin"; fi
  done
  if [[ -n "$MIRROR_URL" ]]; then echo "AI_USAGE_UPSTREAM_URL=$MIRROR_URL"; fi
} > "$ENV_FILE"
chmod 600 "$ENV_FILE"

echo "==> Iniciando o serviço"
install -Dm644 "$ROOT/daemon/deploy/ai-usage-daemon.service" "$HOME/.config/systemd/user/ai-usage-daemon.service"
systemctl --user daemon-reload
systemctl --user enable --quiet ai-usage-daemon.service
systemctl --user restart ai-usage-daemon.service

if [[ "$DESKTOP" == auto ]] && command -v cinnamon >/dev/null; then
  echo "==> Instalando o applet do Cinnamon e a janela"
  install -Dm755 "$ROOT/desktop-cinnamon/window/ai_usage_window.py" "$HOME/.local/bin/ai-usage-window"
  mkdir -p "$HOME/.local/share/cinnamon/applets"
  ln -sfn "$ROOT/desktop-cinnamon/applet/ai-usage-monitor@local" "$HOME/.local/share/cinnamon/applets/ai-usage-monitor@local"
  echo "    Ative em: Configurações do Sistema → Applets → AI Usage Monitor"
fi

echo "==> Conferindo"
for _ in $(seq 30); do
  curl -fsS -m 2 http://127.0.0.1:8787/v1/health >/dev/null 2>&1 && break
  sleep 1
done
curl -fsS -m 2 http://127.0.0.1:8787/v1/health >/dev/null || die "o serviço não respondeu. Veja: journalctl --user -u ai-usage-daemon -n 30"
set -a
# shellcheck disable=SC1090
source "$ENV_FILE"
set +a
"$HOME/.local/bin/ai-usage-daemon" doctor || true

if [[ "$(loginctl show-user "$USER" -p Linger --value 2>/dev/null)" != yes ]]; then
  echo
  echo "Para o serviço rodar mesmo sem ninguém logado (necessário no Raspberry Pi):"
  echo "  sudo loginctl enable-linger $USER"
fi
