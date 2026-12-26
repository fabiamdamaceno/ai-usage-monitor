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
command -v python3 >/dev/null || die "python3 não encontrado. Ele é usado para não tomar o lugar de outro serviço seu"
[[ "$(curl -fsS -m 3 "$TARGET/v1/health" 2>/dev/null)" == *schemaVersion* ]] ||
  die "o serviço não está respondendo na porta 8787. Rode antes: scripts/install.sh"
tailscale status >/dev/null 2>&1 || {
  echo "==> Entre na sua conta pelo link que vai aparecer"
  sudo tailscale up
}

# Não toma o lugar de outra coisa que a pessoa já publique nessa porta, nem usa uma porta aberta à internet
SERVE_CONFIG="$(tailscale serve status --json)" || die "não consegui ler o que o Tailscale já publica (tailscale serve status)"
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
    print("ocupada")
else:
    print("livre")' "$SERVE_CONFIG" "$PORT" "$TARGET")" || die "não entendi a configuração do Tailscale (tailscale serve status --json)"
case "$SITUATION" in
  livre) ;;
  internet) die "a porta $PORT está aberta para a internet pelo Tailscale Funnel. Use outra: scripts/setup_tailscale.sh 8443" ;;
  *) die "já há outro serviço publicado na porta $PORT (veja: tailscale serve status). Use outra: scripts/setup_tailscale.sh 8443" ;;
esac

echo "==> Publicando com HTTPS na sua rede privada"
sudo tailscale serve --bg --https="$PORT" "$TARGET"
tailscale serve status

echo
echo "Falta o celular: instale o Tailscale nele e entre na mesma conta."
echo "Depois, com o app já instalado, abra um terminal seu (não pela IA: o QR code contém a senha de acesso) e rode:"
echo "  ~/.local/bin/ai-usage-daemon pair"
