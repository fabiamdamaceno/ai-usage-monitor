#!/usr/bin/env bash
# Publishes the service with HTTPS only for your own devices, on your private Tailscale network.
# Prompts for sudo and, on first run, browser sign-in: run in your own terminal.
#
#   scripts/setup_tailscale.sh          publishes on the default port (443)
#   scripts/setup_tailscale.sh 8443     uses another port (443, 8443 or 10000 are standard)
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=scripts/i18n.sh
source "$ROOT/scripts/i18n.sh"

UI_LANG="$(aiu_detect_lang)"
msg() { aiu_msg "$UI_LANG" "$@"; }
die() { printf '%s: %s\n' "$(msg err_prefix)" "$*" >&2; exit 1; }

PORT="${1:-443}"
TARGET=http://127.0.0.1:8787

[[ "$PORT" =~ ^[0-9]{2,5}$ ]] || die "$(msg ts_invalid_port "$PORT")"
command -v tailscale >/dev/null || die "$(msg ts_no_tailscale)"
command -v python3 >/dev/null || die "$(msg ts_no_python)"
[[ "$(curl -fsS -m 3 "$TARGET/v1/health" 2>/dev/null)" == *schemaVersion* ]] ||
  die "$(msg ts_no_service)"
tailscale status >/dev/null 2>&1 || {
  msg ts_login_step
  sudo tailscale up
}

# Never overwrite another service published on this port, nor use a port open to the internet
SERVE_CONFIG="$(tailscale serve status --json)" || die "$(msg ts_read_serve_err)"
SITUATION="$(python3 -c '
import json, sys
config, port, target = json.loads(sys.argv[1] or "{}") or {}, *sys.argv[2:]
def on_port(section):
    return [value for name, value in (config.get(section) or {}).items() if name.endswith(":" + port)]
sites = [site.get("Handlers") or {} for site in on_port("Web")]
ours = [s for s in sites if (s.get("/") or {}).get("Proxy") == target]
if any(on_port("AllowFunnel")):
    print("internet")
elif len(ours) < len(sites) or (not sites and port in (config.get("TCP") or {})):
    print("busy")
else:
    print("free")' "$SERVE_CONFIG" "$PORT" "$TARGET")" || die "$(msg ts_parse_serve_err)"
case "$SITUATION" in
  free) ;;
  internet) die "$(msg ts_port_funnel "$PORT")" ;;
  *) die "$(msg ts_port_busy "$PORT")" ;;
esac

msg ts_publishing
sudo tailscale serve --bg --https="$PORT" "$TARGET"
tailscale serve status

echo
msg ts_next_steps
