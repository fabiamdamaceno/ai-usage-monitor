#!/usr/bin/env bash
# Instala o serviço de coleta neste computador (PC ou Raspberry Pi) e, no Cinnamon, o applet.
# Pode ser rodado de novo a qualquer momento para atualizar.
#
#   scripts/install.sh                          PC que lê as franquias (e pode servir o celular)
#   scripts/install.sh --server                 só o serviço, sem interface (Raspberry Pi)
#   scripts/install.sh --mirror https://host    PC que apenas espelha outro servidor
#   scripts/install.sh --local                  PC que espelhava e volta a ler as franquias
#
# Ao atualizar, o modo espelho é mantido sem precisar repetir --mirror.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CONFIG_DIR="$HOME/.config/ai-usage-monitor"
ENV_FILE="$CONFIG_DIR/daemon.env"
DESKTOP=auto
MIRROR_URL=""
LOCAL=no
MIN_RUST=1.85

die() { echo "erro: $*" >&2; exit 1; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --server) DESKTOP=no ;;
    --mirror) MIRROR_URL="${2:-}"; [[ -n "$MIRROR_URL" ]] || die "--mirror precisa de uma URL https://"; shift ;;
    --local) LOCAL=yes ;;
    -h|--help) sed -n '2,10p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) die "opção desconhecida: $1 (veja --help)" ;;
  esac
  shift
done

[[ $EUID -ne 0 ]] || die "rode com o seu usuário, sem sudo: as CLIs de IA usam o seu login"
export PATH="$HOME/.local/bin:$HOME/.cargo/bin:$PATH"
command -v cargo >/dev/null || die "Rust não encontrado. Instale em https://rustup.rs e rode de novo"
RUST_VERSION="$(rustc --version 2>/dev/null | cut -d' ' -f2 || true)"
[[ "$(printf '%s\n' "$MIN_RUST" "${RUST_VERSION:-0}" | sort -V | head -1)" == "$MIN_RUST" ]] ||
  die "Rust ${RUST_VERSION:-desconhecido} é antigo; é preciso $MIN_RUST ou mais novo. Instale por https://rustup.rs (o do apt costuma ser antigo) e rode de novo"
command -v cc >/dev/null || die "compilador C não encontrado. No Debian/Mint/Raspberry Pi OS: sudo apt install build-essential"
command -v curl >/dev/null || die "curl não encontrado. No Debian/Mint/Raspberry Pi OS: sudo apt install curl"
systemctl --user show-environment >/dev/null 2>&1 || die "systemd do usuário indisponível. Entre com uma sessão normal ou por SSH, não com su"

if [[ -z "$MIRROR_URL" && "$LOCAL" == no && -r "$ENV_FILE" ]]; then
  MIRROR_URL="$(sed -n 's/^AI_USAGE_UPSTREAM_URL=//p' "$ENV_FILE" | tail -1)"
  if [[ -n "$MIRROR_URL" ]]; then echo "==> Mantendo o modo espelho de $MIRROR_URL (use --local para sair dele)"; fi
fi
if [[ -n "$MIRROR_URL" ]]; then
  [[ "$MIRROR_URL" =~ ^https://[A-Za-z0-9.-]+(:[0-9]{1,5})?/?$ ]] || die "URL inválida: use só o endereço, como https://raspberrypi.sua-rede.ts.net"
  [[ -s "$CONFIG_DIR/upstream.token" ]] ||
    die "copie antes o token do servidor (arquivo ~/.config/ai-usage-monitor/api.token de lá) para $CONFIG_DIR/upstream.token"
fi

echo "==> Compilando o serviço"
cargo build --release --locked --manifest-path "$ROOT/daemon/Cargo.toml"
install -Dm755 "$ROOT/daemon/target/release/ai-usage-daemon" "$HOME/.local/bin/ai-usage-daemon"

echo "==> Gravando a configuração em $ENV_FILE"
mkdir -p "$CONFIG_DIR"
chmod 700 "$CONFIG_DIR"
BINS=()
for pair in CODEX_BIN:codex AGY_BIN:agy CLAUDE_BIN:claude; do
  var="${pair%%:*}"
  bin="$(command -v "${pair#*:}" 2>/dev/null || true)"
  if [[ -z "$bin" && -r "$ENV_FILE" ]]; then
    # Este terminal pode não enxergar uma CLI que já funcionava (nvm não carregado, por exemplo)
    old="$(sed -n "s/^$var=//p" "$ENV_FILE" | tail -1)"
    if [[ -x "$old" ]]; then bin="$old"; PATH="$PATH:$(dirname "$old")"; fi
  fi
  if [[ -n "$bin" ]]; then BINS+=("$var=$bin"); fi
done
ENV_VARS=("PATH=$PATH" "${BINS[@]}")
if [[ -n "$MIRROR_URL" ]]; then ENV_VARS+=("AI_USAGE_UPSTREAM_URL=$MIRROR_URL"); fi
{
  echo "# Gerado por scripts/install.sh. Ajustes seus vão em daemon.local.env."
  # O systemd não conhece o PATH do terminal, e CLIs instaladas por npm precisam achar o node
  printf '%s\n' "${ENV_VARS[@]}"
} > "$ENV_FILE"
chmod 600 "$ENV_FILE"

echo "==> Iniciando o serviço"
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
    echo "==> A janela precisa de GTK3 e cairo para Python. No Debian/Ubuntu/Mint: sudo apt install python3-gi python3-gi-cairo gir1.2-gtk-3.0"
    echo "    Depois de instalar, rode este script de novo."
  fi
  if command -v cinnamon >/dev/null; then
    APPLET=yes
    mkdir -p "$HOME/.local/share/cinnamon/applets"
    ln -sfn "$ROOT/desktop-cinnamon/applet/ai-usage-monitor@local" "$HOME/.local/share/cinnamon/applets/ai-usage-monitor@local"
  else
    echo "==> Este computador não usa o Cinnamon, então não há applet para a barra."
  fi
fi

echo "==> Conferindo"
ANSWER=""
for _ in $(seq 30); do
  if ANSWER="$(curl -sS -m 2 http://127.0.0.1:8787/v1/health 2>/dev/null)"; then break; fi
  sleep 1
done
[[ -n "$ANSWER" ]] || die "o serviço não respondeu. Veja: journalctl --user -u ai-usage-daemon -n 30"
# Só este serviço responde assim; outro programa receberia a senha de acesso do celular
[[ "$ANSWER" == *schemaVersion* ]] || die "a porta 8787 está com outro programa. Feche-o e rode este script de novo"

echo
if env "${ENV_VARS[@]}" "$HOME/.local/bin/ai-usage-daemon" doctor; then
  echo
  echo "Pronto."
else
  echo
  echo "Instalado, mas ainda sem dados para mostrar: resolva os itens acima."
fi
if [[ $APPLET == yes ]]; then echo "Para ver na barra: Configurações do Sistema → Applets → AI Usage Monitor → +"; fi
if [[ $WINDOW == yes ]]; then echo "Para abrir em uma janela: ~/.local/bin/ai-usage-window"; fi

# Num PC o serviço acompanha a sessão; só um servidor precisa dele sem ninguém logado
if [[ "$DESKTOP" == no && "$(loginctl show-user "$USER" -p Linger --value 2>/dev/null)" != yes ]]; then
  echo
  echo "Falta um passo: para o serviço rodar mesmo sem ninguém logado, use"
  echo "  sudo loginctl enable-linger $USER"
fi
