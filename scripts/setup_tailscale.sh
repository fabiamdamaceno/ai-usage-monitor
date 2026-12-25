#!/usr/bin/env bash
# Publica o serviço com HTTPS só para os seus aparelhos, pela rede privada do Tailscale.
# Pede a senha do sudo e, na primeira vez, o login no navegador: rode em um terminal seu.
#
#   scripts/setup_tailscale.sh          publica na porta padrão (443)
#   scripts/setup_tailscale.sh 8443     usa outra porta (443, 8443 ou 10000 são as usuais)
set -euo pipefail

PORT="${1:-443}"
TARGET=http://127.0.0.1:8787

die() { echo "erro: $*" >&2; exit 1; }

[[ "$PORT" =~ ^[0-9]{2,5}$ ]] || die "porta inválida: $PORT"
command -v tailscale >/dev/null || die "Tailscale não encontrado. Instale pelo guia oficial: https://tailscale.com/download/linux"
curl -fsS -m 3 "$TARGET/v1/health" >/dev/null || die "o serviço não está respondendo. Rode antes: scripts/install.sh"
tailscale status >/dev/null 2>&1 || {
  echo "==> Entre na sua conta pelo link que vai aparecer"
  sudo tailscale up
}

# Não toma o lugar de outra coisa que a pessoa já publique nessa porta
port_is_taken() {
  tailscale serve status --json 2>/dev/null | python3 -c '
import json, sys
port, target = sys.argv[1:]
config = json.loads(sys.stdin.read() or "{}")
hosts = [h for name, h in (config.get("Web") or {}).items() if name.endswith(":" + port)]
if hosts:
    root = [(h.get("Handlers") or {}).get("/") for h in hosts]
    taken = any(r and r.get("Proxy") != target for r in root)
else:
    taken = port in (config.get("TCP") or {})
sys.exit(0 if taken else 1)' "$PORT" "$TARGET"
}
if port_is_taken; then
  die "já há outro serviço publicado na porta $PORT (veja: tailscale serve status). Use outra: scripts/setup_tailscale.sh 8443"
fi

echo "==> Publicando com HTTPS na sua rede privada"
sudo tailscale serve --bg --https="$PORT" "$TARGET"
tailscale serve status

SUFFIX=""
if [[ "$PORT" != 443 ]]; then SUFFIX=" https://NOME-DESTA-MAQUINA.sua-rede.ts.net:$PORT"; fi
echo
echo "Falta o celular: instale o Tailscale nele, entre na mesma conta e rode aqui:"
echo "  ~/.local/bin/ai-usage-daemon pair$SUFFIX"
