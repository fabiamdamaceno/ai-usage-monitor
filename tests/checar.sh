#!/usr/bin/env bash
# Regressão rápida, sem IA: repete no laboratório os problemas que as personas já encontraram.
#
#   tests/checar.sh

# Os comandos entre aspas simples são interpretados dentro do laboratório, não aqui
# shellcheck disable=SC2016
set -uo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/.." || exit 1
LAB=tests/lab/lab.sh
mkdir -p "${XDG_CACHE_HOME:-$HOME/.cache}"
exec 9> "${XDG_CACHE_HOME:-$HOME/.cache}/ai-usage-monitor-checar.lock"
flock -n 9 || { echo "Já há uma verificação rodando: as duas usariam as mesmas máquinas." >&2; exit 1; }
RESULTS="$(mktemp -d)"
trap 'rm -rf "$RESULTS"' EXIT

# check PERSONA "o que garante" TEXTO_ESPERADO SAIDA   (com ! na frente, o texto não pode aparecer)
check() {
  local ok=1
  if [[ "$3" == !* ]]; then grep -qF -- "${3#!}" <<<"$4" && ok=0; else grep -qF -- "$3" <<<"$4" || ok=0; fi
  if [[ $ok == 1 ]]; then echo "  ok     $1: $2"; return; fi
  echo "  FALHOU $1: $2"
  echo "         esperado: $3"
  tail -6 <<<"$4" | sed 's/^/         | /'
}

snapshot='python3 -c "import json; s=json.load(open(\"/run/user/1000/ai-usage-monitor/state.json\"))[\"snapshot\"]; print(s[\"syncState\"], len(s[\"providers\"]), s[\"errorMessage\"])"'

history='python3 -c "import sqlite3, glob, os; db=glob.glob(os.path.expanduser(\"~/.local/share/ai-usage-monitor/*.db\"))[0]; print(\"histórico de\", sqlite3.connect(db).execute(\"select count(distinct provider_id) from window_samples\").fetchone()[0], \"provedores\")"'

instalar() {
  local out
  out="$($LAB --nova checar-instalar 'echo 1.75.0 > ~/.fake/rust; scripts/install.sh; rm ~/.fake/rust' 2>&1)"
  check Bia "Rust antigo é recusado com o que fazer" "https://rustup.rs" "$out"
  out="$($LAB checar-instalar 'mv ~/.local/bin/codex ~/.local/bin/agy /tmp; echo logout > ~/.fake/claude.mode
    scripts/install.sh; mv /tmp/codex /tmp/agy ~/.local/bin; rm ~/.fake/claude.mode' 2>&1)"
  check Bia "quem não assina um provedor sabe que pode ignorar" "ignore if you don't use it" "$out"
  check Bia "sem login, aparece o comando exato" "claude auth login" "$out"
  check Bia "o instalador diz como ver o resultado" "ai-usage-window" "$out"
  out="$($LAB checar-instalar 'token() { tr -d "[:space:]" < ~/.config/ai-usage-monitor/api.token; }; before=$(token)
    (scripts/install.sh; scripts/setup_tailscale.sh; ai-usage-daemon doctor; journalctl) > /tmp/all 2>&1
    grep -qF "$before" /tmp/all && echo TOKEN-VAZOU; [ "$before" = "$(token)" ] && echo token-mantido' 2>&1)"
  check IA "o token não aparece em nenhuma saída" "!TOKEN-VAZOU" "$out"
  check Maria "atualizar mantém o token" "token-mantido" "$out"
}

outro_ambiente() {
  local out
  out="$(LAB_SEM=cinnamon $LAB --nova checar-gnome 'scripts/install.sh' 2>&1)"
  check João "sem Cinnamon, instala e explica" "not Cinnamon" "$out"
  check João "sem Cinnamon, o serviço funciona" "[ok]      Service running" "$out"
  check João "sem Cinnamon, a janela é instalada e oferecida" "/.local/bin/ai-usage-window" "$out"
  out="$($LAB checar-gnome '[ -x ~/.local/bin/ai-usage-window ] && echo tem-janela' 2>&1)"
  check João "o comando oferecido existe" "tem-janela" "$out"
}

celular() {
  local out
  out="$($LAB --nova checar-celular 'scripts/install.sh >/dev/null 2>&1
    echo "{\"TCP\":{\"443\":{\"HTTPS\":true}},\"Web\":{\"pc.exemplo.ts.net:443\":{\"Handlers\":{\"/\":{\"Proxy\":\"http://127.0.0.1:3000\"}}}}}" > ~/.fake/serve.json
    ai-usage-daemon pair; scripts/setup_tailscale.sh; scripts/setup_tailscale.sh 8443 >/dev/null; ai-usage-daemon pair | grep Server:' 2>&1)"
  check IA "o QR code nunca leva a outro serviço" "not published on Tailscale yet" "$out"
  check IA "a porta ocupada não é tomada" "another service is already published" "$out"
  check IA "a porta alternativa é achada sozinha" ":8443" "$(grep Server: <<<"$out")"
  out="$($LAB checar-celular 'echo "{\"Web\":{\"pc.exemplo.ts.net:443\":{\"Handlers\":{\"/blog\":{\"Proxy\":\"http://127.0.0.1:3000\"}}}}}" > ~/.fake/serve.json
    scripts/setup_tailscale.sh; echo "{\"AllowFunnel\":{\"pc.exemplo.ts.net:443\":true}}" > ~/.fake/serve.json; scripts/setup_tailscale.sh' 2>&1)"
  check Lucas "um serviço em subendereço também ocupa a porta" "another service is already published" "$out"
  check Lucas "nada é publicado em porta aberta à internet" "open to the public internet" "$out"
  out="$(LAB_SEM=python3 $LAB checar-celular 'scripts/setup_tailscale.sh' 2>&1)"
  check Lucas "sem Python, o Tailscale fica como está" "python3 not found" "$out"
}

porta_ocupada() {
  local out
  out="$($LAB --nova checar-porta 'mkdir /tmp/www; echo ola > /tmp/www/index.html; mkdir -p /tmp/www/v1; echo ola > /tmp/www/v1/health
    (cd /tmp/www && exec python3 -m http.server 8787 --bind 127.0.0.1) >/dev/null 2>&1 & sleep 1
    scripts/install.sh; echo "saída $?"; ~/.local/bin/ai-usage-daemon doctor; scripts/setup_tailscale.sh; ~/.local/bin/ai-usage-daemon pair' 2>&1)"
  check IA "porta ocupada não vira instalação pronta" "saída 1" "$out"
  check IA "a mensagem diz que é outro programa" "error: port 8787 is in use by another program" "$out"
  check IA "o doctor não confunde outro programa com o serviço" "![ok]      Service running" "$out"
  check IA "o QR code não é gerado para outro programa" "!Server:" "$out"
}

falhas() {
  local out
  out="$($LAB --nova checar-falhas 'scripts/install.sh >/dev/null 2>&1; own=~/.config/ai-usage-monitor/daemon.local.env
    echo "CODEX_BIN=/nao/existe" > $own; ai-usage-daemon doctor; rm $own; systemctl --user stop x; ai-usage-daemon doctor' 2>&1)"
  check IA "o doctor vê a mesma configuração do serviço" "[missing] Codex" "$out"
  check IA "o doctor percebe o serviço parado" "Service stopped" "$out"
  out="$($LAB checar-falhas "echo broken > ~/.fake/agy.mode; systemctl --user restart x; sleep 2; $snapshot" 2>&1)"
  check Rafa "um provedor com defeito não derruba os outros" "fresh 3 Gemini:" "$out"
  out="$($LAB checar-falhas "rm -f ~/.fake/agy.mode ~/.local/share/ai-usage-monitor/history.db*; echo 1.2 > ~/.fake/agy.delay; echo 2.4 > ~/.fake/claude.delay
    systemctl --user restart x; sleep 6; $history" 2>&1)"
  check Rafa "os três gravam histórico, mesmo terminando em segundos diferentes" "histórico de 3 provedores" "$out"
}

cli_mudou() {
  local out
  out="$($LAB --nova checar-cli 'mkdir -p ~/.nvm/v22/bin; mv ~/.local/bin/codex ~/.nvm/v22/bin/; PATH=~/.nvm/v22/bin:$PATH scripts/install.sh >/dev/null 2>&1; scripts/install.sh' 2>&1)"
  check Maria "atualizar em um terminal sem o nvm não perde a CLI" "[ok]      Codex" "$out"
  out="$($LAB checar-cli "mv ~/.nvm/v22 ~/.nvm/v24; rm -rf /run/user/1000/ai-usage-monitor; systemctl --user restart x; sleep 2; $snapshot; ai-usage-daemon doctor" 2>&1)"
  check Maria "CLI que mudou de pasta não some calada depois de reiniciar" "fresh 2 Codex: CLI not found" "$out"
  check Maria "o doctor diz que ela mudou de pasta" "no longer at" "$out"
}

login() {
  local out
  out="$($LAB --nova checar-login "for c in codex agy claude; do echo logout > ~/.fake/\$c.mode; done
    scripts/install.sh >/dev/null 2>&1; echo AI_USAGE_POLL_SECS=30 > ~/.config/ai-usage-monitor/daemon.local.env
    systemctl --user restart x; sleep 2; $snapshot; rm ~/.fake/*.mode; sleep 47; $snapshot" 2>&1)"
  check Bia "sem login nenhum, a tela fala em login" "auth_expired 0" "$out"
  check Bia "depois do login, volta sozinho" "fresh 3 None" "$out"
}

espelho() {
  local out
  out="$($LAB --nova checar-espelho 'scripts/install.sh --mirror "https://a.b;touch ~/invadido"; [ -e ~/invadido ] && echo EXECUTOU
    mkdir -p ~/.config/ai-usage-monitor; echo abc123 > ~/.config/ai-usage-monitor/upstream.token
    scripts/install.sh --mirror https://pi.exemplo.ts.net >/dev/null; scripts/install.sh; scripts/install.sh --local' 2>&1)"
  check IA "endereço malicioso é recusado" "invalid URL" "$out"
  check IA "endereço malicioso não executa nada" "!EXECUTOU" "$out"
  check Maria "atualizar mantém o modo espelho" "Keeping mirror mode" "$out"
  check IA "servidor inalcançável não termina em Pronto" "Installed, but no data yet" "$out"
  check IA "--local volta a ler no PC" "[ok]      Codex" "$out"
}

idiomas() {
  local out
  # Instalação nova começa em inglês (mesmo com LANG=pt_BR.UTF-8 no ambiente)
  out="$($LAB --nova checar-idioma-novo 'scripts/install.sh && grep "^AI_USAGE_LANG=" ~/.config/ai-usage-monitor/daemon.env' 2>&1)"
  check Bia "instalação nova começa em inglês" "Done." "$out"
  check Bia "instalação nova grava AI_USAGE_LANG=en" "AI_USAGE_LANG=en" "$out"
  # Troca para português em daemon.local.env muda doctor e scripts
  out="$($LAB checar-idioma-novo 'echo AI_USAGE_LANG=pt > ~/.config/ai-usage-monitor/daemon.local.env && ai-usage-daemon doctor' 2>&1)"
  check Bia "ajuste em daemon.local.env muda o idioma para português" "[ok]    Serviço em execução" "$out"
  # Atualização de instalação antiga (daemon.env sem AI_USAGE_LANG) mantém português
  out="$($LAB --nova checar-idioma-antigo 'mkdir -p ~/.config/ai-usage-monitor
    printf "PATH=%s\n" "$PATH" > ~/.config/ai-usage-monitor/daemon.env
    scripts/install.sh && grep "^AI_USAGE_LANG=" ~/.config/ai-usage-monitor/daemon.env' 2>&1)"
  check Maria "atualização de instalação antiga mantém português" "Pronto." "$out"
  check Maria "atualização antiga fixa AI_USAGE_LANG=pt" "AI_USAGE_LANG=pt" "$out"
}

barra() {
  check Rafa "avisos, cores e textos do applet" "# fail 0" "$(node --test --test-reporter=tap desktop-cinnamon/tests/applet.test.js 2>&1)"
}

# Compila uma vez só; depois, cada grupo usa a própria máquina e roda junto com os outros
cargo build --quiet --release --locked --manifest-path daemon/Cargo.toml || exit 1
CHECKS=(instalar outro_ambiente celular porta_ocupada falhas cli_mudou login espelho idiomas barra)
for group in "${CHECKS[@]}"; do "$group" > "$RESULTS/$group" & done
wait
for group in "${CHECKS[@]}"; do echo "==> ${group//_/ }"; cat "$RESULTS/$group"; done

echo
if grep -q FALHOU "$RESULTS"/*; then echo "Há falhas acima."; exit 1; fi
echo "Tudo certo: $(cat "$RESULTS"/* | grep -c '^  ok') verificações."
