#!/usr/bin/env bash
# Roda comandos em uma máquina de mentira: sem internet e sem acesso à sua pasta pessoal.
#
#   tests/lab/lab.sh NOME 'comandos'    usa (ou cria) a máquina NOME
#   tests/lab/lab.sh --nova NOME        recria a máquina NOME com o código atual
#   LAB_SEM="cinnamon tailscale" tests/lab/lab.sh NOME '…'    sem esses programas

# Os comandos entre aspas simples são interpretados dentro do laboratório, não aqui
# shellcheck disable=SC2016
set -euo pipefail

LAB="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$LAB/../.." && pwd)"
HOMES="${XDG_CACHE_HOME:-$HOME/.cache}/ai-usage-monitor-lab"
BIN="$ROOT/daemon/target/release/ai-usage-daemon"

die() { echo "erro: $*" >&2; exit 1; }
command -v bwrap >/dev/null || die "falta o bubblewrap: sudo apt install bubblewrap"

NEW=no
if [[ "${1:-}" == --nova ]]; then NEW=yes; shift; fi
NAME="${1:-}"
[[ "$NAME" =~ ^[a-z0-9-]+$ ]] || die "informe um nome só com letras minúsculas, números e hífen"
shift
MACHINE="$HOMES/$NAME"

if [[ $NEW == yes ]]; then rm -rf -- "$MACHINE"; fi
if [[ ! -d "$MACHINE" ]]; then
  cargo build --quiet --release --locked --manifest-path "$ROOT/daemon/Cargo.toml"
  mkdir -p "$MACHINE"/{.fake,.local/bin,out,ai-usage-monitor}
  git -C "$ROOT" ls-files -co --exclude-standard -z | (cd "$ROOT" && xargs -0 cp --parents -t "$MACHINE/ai-usage-monitor")
  for cli in codex agy claude; do install -m755 "$LAB/cli_simulada.py" "$MACHINE/.local/bin/$cli"; done
fi
[[ $# -gt 0 ]] || exit 0

ARGS=()
SETUP=""
if [[ -n "${LAB_SEM:-}" ]]; then
  # Só dá para esconder um programa do sistema montando outra pasta /usr/bin
  ARGS+=(--ro-bind /usr/bin /orig-bin --tmpfs /usr/bin)
  SETUP='/orig-bin/cp -as /orig-bin/. /usr/bin/; for p in $LAB_SEM; do rm -f "/usr/bin/$p"; done; '
fi
for tool in "$LAB"/stubs/*; do
  name="$(basename "$tool")"
  if [[ " ${LAB_SEM:-} " != *" $name "* ]]; then ARGS+=(--ro-bind "$tool" "/lab-bin/$name"); fi
done
NODE="$(command -v node || true)"
if [[ -n "$NODE" ]]; then ARGS+=(--ro-bind "$(readlink -f "$NODE")" /lab-bin/node); fi

exec bwrap --ro-bind /usr /usr --ro-bind /etc /etc \
  --symlink usr/bin /bin --symlink usr/sbin /sbin --symlink usr/lib /lib --symlink usr/lib64 /lib64 \
  --ro-bind-try /opt /opt --ro-bind-try /var/lib /var/lib --ro-bind-try /var/cache/fontconfig /var/cache/fontconfig \
  --proc /proc --dev /dev --tmpfs /tmp --tmpfs /run --dir /run/user/1000 --dir /run/lab \
  --bind "$MACHINE" /home/ana --ro-bind "$BIN" /lab-bin/ai-usage-daemon "${ARGS[@]}" \
  --unshare-net --unshare-pid --unshare-ipc --die-with-parent --clearenv \
  --setenv HOME /home/ana --setenv USER ana --setenv LANG pt_BR.UTF-8 --setenv TERM xterm \
  --setenv XDG_RUNTIME_DIR /run/user/1000 --setenv PATH /home/ana/.local/bin:/lab-bin:/usr/local/bin:/usr/bin:/bin \
  --setenv LAB_SEM "${LAB_SEM:-}" --chdir /home/ana/ai-usage-monitor \
  "$([[ -n "$SETUP" ]] && echo /orig-bin/bash || echo /usr/bin/bash)" -c "$SETUP"'if [ -f ~/.fake/enabled ]; then systemctl --user start x; sleep 1.5; fi; '"$*"
