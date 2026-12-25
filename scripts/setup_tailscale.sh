#!/usr/bin/env bash
# Publica o serviço com HTTPS só para os seus aparelhos, pela rede privada do Tailscale.
set -euo pipefail

if ! command -v tailscale >/dev/null; then
  echo "erro: Tailscale não encontrado. Instale pelo guia oficial: https://tailscale.com/download/linux" >&2
  exit 1
fi
curl -fsS -m 3 http://127.0.0.1:8787/v1/health >/dev/null || {
  echo "erro: o serviço não está respondendo. Rode antes: scripts/install.sh" >&2
  exit 1
}
tailscale status >/dev/null 2>&1 || {
  echo "==> Entre na sua conta pelo link que vai aparecer"
  sudo tailscale up
}

echo "==> Publicando com HTTPS na sua rede privada"
sudo tailscale serve --bg http://127.0.0.1:8787
tailscale serve status

echo
echo "Falta o celular: instale o Tailscale nele, entre na mesma conta e rode aqui:"
echo "  ~/.local/bin/ai-usage-daemon pair"
