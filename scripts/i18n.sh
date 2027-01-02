#!/usr/bin/env bash
# Shared language detection and user-facing strings for scripts/*.sh.
# English is the default for new installs; existing pre-i18n installs keep Portuguese.

_aiu_normalize_lang() {
  case "${1,,}" in
    pt|pt-br|pt_br|pt-pt|pt_pt|portuguese) echo "pt" ;;
    en|en-us|en_us|en-gb|en_gb|english) echo "en" ;;
    *) echo "" ;;
  esac
}

_aiu_read_lang_file() {
  local file="$1"
  local raw=""
  if [[ -r "$file" ]]; then
    raw="$(sed -n 's/^AI_USAGE_LANG=//p' "$file" | tail -1 | tr -d "\"'[:space:]")"
  fi
  _aiu_normalize_lang "$raw"
}

# Language written into daemon.env (ignores daemon.local.env so local overrides stay separate).
aiu_base_lang() {
  local cfg_dir="${HOME}/.config/ai-usage-monitor"
  local lang=""
  if [[ -n "${AI_USAGE_LANG:-}" ]]; then
    lang="$(_aiu_normalize_lang "$AI_USAGE_LANG")"
  fi
  if [[ -z "$lang" ]]; then
    lang="$(_aiu_read_lang_file "$cfg_dir/daemon.env")"
  fi
  if [[ -z "$lang" ]]; then
    # Existing installation from before i18n keeps Portuguese
    if [[ -f "$cfg_dir/daemon.env" || -f "$cfg_dir/api.token" ]]; then
      lang="pt"
    else
      lang="en"
    fi
  fi
  echo "$lang"
}

# Active language for script output: env > daemon.local.env > daemon.env > legacy fallback.
aiu_detect_lang() {
  local cfg_dir="${HOME}/.config/ai-usage-monitor"
  local lang=""
  if [[ -n "${AI_USAGE_LANG:-}" ]]; then
    lang="$(_aiu_normalize_lang "$AI_USAGE_LANG")"
  fi
  if [[ -z "$lang" ]]; then
    lang="$(_aiu_read_lang_file "$cfg_dir/daemon.local.env")"
  fi
  if [[ -z "$lang" ]]; then
    lang="$(aiu_base_lang)"
  fi
  echo "$lang"
}

aiu_msg() {
  local lang="$1"
  local key="$2"
  shift 2

  case "$lang:$key" in
    # Common
    en:err_prefix) printf '%s' "error" ;;
    pt:err_prefix) printf '%s' "erro" ;;

    # install.sh
    en:install_help)
      cat <<'EOF'
Installs the background service on this machine (PC or Raspberry Pi) and, on Cinnamon, the applet.
Can be run again at any time to update.

  scripts/install.sh                          PC that reads quotas (and can serve the phone)
  scripts/install.sh --server                 service only, no desktop UI (Raspberry Pi)
  scripts/install.sh --mirror https://host    PC that mirrors another server
  scripts/install.sh --local                  switch back from mirror mode to local reading

When updating, mirror mode and language are preserved without needing to pass --mirror again.
EOF
      ;;
    pt:install_help)
      cat <<'EOF'
Instala o serviço de coleta neste computador (PC ou Raspberry Pi) e, no Cinnamon, o applet.
Pode ser rodado de novo a qualquer momento para atualizar.

  scripts/install.sh                          PC que lê as franquias (e pode servir o celular)
  scripts/install.sh --server                 só o serviço, sem interface (Raspberry Pi)
  scripts/install.sh --mirror https://host    PC que apenas espelha outro servidor
  scripts/install.sh --local                  PC que espelhava e volta a ler as franquias

Ao atualizar, o modo espelho e o idioma são mantidos sem precisar repetir --mirror.
EOF
      ;;
    en:install_mirror_needs_url) printf '%s' "--mirror requires an https:// URL" ;;
    pt:install_mirror_needs_url) printf '%s' "--mirror precisa de uma URL https://" ;;
    en:install_unknown_opt) printf 'unknown option: %s (see --help)' "$1" ;;
    pt:install_unknown_opt) printf 'opção desconhecida: %s (veja --help)' "$1" ;;
    en:install_no_root) printf '%s' "run as your own user, without sudo: the AI CLIs use your login" ;;
    pt:install_no_root) printf '%s' "rode com o seu usuário, sem sudo: as CLIs de IA usam o seu login" ;;
    en:install_no_rust) printf '%s' "Rust not found. Install from https://rustup.rs and run again" ;;
    pt:install_no_rust) printf '%s' "Rust não encontrado. Instale em https://rustup.rs e rode de novo" ;;
    en:install_unknown_ver) printf '%s' "unknown" ;;
    pt:install_unknown_ver) printf '%s' "desconhecido" ;;
    en:install_old_rust) printf 'Rust %s is too old; %s or newer is required. Install from https://rustup.rs (the apt version is usually outdated) and run again' "$1" "$2" ;;
    pt:install_old_rust) printf 'Rust %s é antigo; é preciso %s ou mais novo. Instale por https://rustup.rs (o do apt costuma ser antigo) e rode de novo' "$1" "$2" ;;
    en:install_no_cc) printf '%s' "C compiler not found. On Debian/Mint/Raspberry Pi OS: sudo apt install build-essential" ;;
    pt:install_no_cc) printf '%s' "compilador C não encontrado. No Debian/Mint/Raspberry Pi OS: sudo apt install build-essential" ;;
    en:install_no_curl) printf '%s' "curl not found. On Debian/Mint/Raspberry Pi OS: sudo apt install curl" ;;
    pt:install_no_curl) printf '%s' "curl não encontrado. No Debian/Mint/Raspberry Pi OS: sudo apt install curl" ;;
    en:install_no_systemd) printf '%s' "user systemd is unavailable. Sign in with a normal session or SSH, not su" ;;
    pt:install_no_systemd) printf '%s' "systemd do usuário indisponível. Entre com uma sessão normal ou por SSH, não com su" ;;
    en:install_keeping_mirror) printf '==> Keeping mirror mode for %s (use --local to switch back)\n' "$1" ;;
    pt:install_keeping_mirror) printf '==> Mantendo o modo espelho de %s (use --local para sair dele)\n' "$1" ;;
    en:install_invalid_url) printf '%s' "invalid URL: use only the address, such as https://raspberrypi.your-tailnet.ts.net" ;;
    pt:install_invalid_url) printf '%s' "URL inválida: use só o endereço, como https://raspberrypi.sua-rede.ts.net" ;;
    en:install_missing_upstream_token) printf 'first copy the server token (~/.config/ai-usage-monitor/api.token on the server) to %s' "$1" ;;
    pt:install_missing_upstream_token) printf 'copie antes o token do servidor (arquivo ~/.config/ai-usage-monitor/api.token de lá) para %s' "$1" ;;
    en:install_building) printf '%s\n' "==> Building service" ;;
    pt:install_building) printf '%s\n' "==> Compilando o serviço" ;;
    en:install_writing_config) printf '==> Writing config to %s\n' "$1" ;;
    pt:install_writing_config) printf '==> Gravando a configuração em %s\n' "$1" ;;
    en:install_env_header) printf '%s\n' "# Generated by scripts/install.sh. Put your overrides in daemon.local.env." ;;
    pt:install_env_header) printf '%s\n' "# Gerado por scripts/install.sh. Ajustes seus vão em daemon.local.env." ;;
    en:install_starting) printf '%s\n' "==> Starting service" ;;
    pt:install_starting) printf '%s\n' "==> Iniciando o serviço" ;;
    en:install_window_deps)
      printf '%s\n' "==> The window needs GTK3 and cairo for Python. On Debian/Ubuntu/Mint: sudo apt install python3-gi python3-gi-cairo gir1.2-gtk-3.0"
      printf '%s\n' "    After installing, run this script again."
      ;;
    pt:install_window_deps)
      printf '%s\n' "==> A janela precisa de GTK3 e cairo para Python. No Debian/Ubuntu/Mint: sudo apt install python3-gi python3-gi-cairo gir1.2-gtk-3.0"
      printf '%s\n' "    Depois de instalar, rode este script de novo."
      ;;
    en:install_no_cinnamon) printf '%s\n' "==> This desktop is not Cinnamon, so there is no panel applet." ;;
    pt:install_no_cinnamon) printf '%s\n' "==> Este computador não usa o Cinnamon, então não há applet para a barra." ;;
    en:install_checking) printf '%s\n' "==> Checking" ;;
    pt:install_checking) printf '%s\n' "==> Conferindo" ;;
    en:install_no_response) printf '%s' "service did not respond. Check: journalctl --user -u ai-usage-daemon -n 30" ;;
    pt:install_no_response) printf '%s' "o serviço não respondeu. Veja: journalctl --user -u ai-usage-daemon -n 30" ;;
    en:install_port_taken) printf '%s' "port 8787 is in use by another program. Close it and run this script again" ;;
    pt:install_port_taken) printf '%s' "a porta 8787 está com outro programa. Feche-o e rode este script de novo" ;;
    en:install_done) printf '%s\n' "Done." ;;
    pt:install_done) printf '%s\n' "Pronto." ;;
    en:install_no_data) printf '%s\n' "Installed, but no data yet: fix the items above." ;;
    pt:install_no_data) printf '%s\n' "Instalado, mas ainda sem dados para mostrar: resolva os itens acima." ;;
    en:install_hint_applet) printf '%s\n' "To show in the panel: System Settings → Applets → AI Usage Monitor → +" ;;
    pt:install_hint_applet) printf '%s\n' "Para ver na barra: Configurações do Sistema → Applets → AI Usage Monitor → +" ;;
    en:install_hint_window) printf '%s\n' "To open in a window: ~/.local/bin/ai-usage-window" ;;
    pt:install_hint_window) printf '%s\n' "Para abrir em uma janela: ~/.local/bin/ai-usage-window" ;;
    en:install_hint_linger)
      printf '%s\n' "One step left: to keep the service running when nobody is signed in, run"
      printf '  sudo loginctl enable-linger %s\n' "$1"
      ;;
    pt:install_hint_linger)
      printf '%s\n' "Falta um passo: para o serviço rodar mesmo sem ninguém logado, use"
      printf '  sudo loginctl enable-linger %s\n' "$1"
      ;;

    # setup_tailscale.sh
    en:ts_invalid_port) printf 'invalid port: %s' "$1" ;;
    pt:ts_invalid_port) printf 'porta inválida: %s' "$1" ;;
    en:ts_no_tailscale) printf '%s' "Tailscale not found. Install from the official guide: https://tailscale.com/download/linux" ;;
    pt:ts_no_tailscale) printf '%s' "Tailscale não encontrado. Instale pelo guia oficial: https://tailscale.com/download/linux" ;;
    en:ts_no_python) printf '%s' "python3 not found. It is needed to avoid overwriting another service" ;;
    pt:ts_no_python) printf '%s' "python3 não encontrado. Ele é usado para não tomar o lugar de outro serviço seu" ;;
    en:ts_no_service) printf '%s' "the service is not responding on port 8787. Run scripts/install.sh first" ;;
    pt:ts_no_service) printf '%s' "o serviço não está respondendo na porta 8787. Rode antes: scripts/install.sh" ;;
    en:ts_login_step) printf '%s\n' "==> Sign in to your account using the link below" ;;
    pt:ts_login_step) printf '%s\n' "==> Entre na sua conta pelo link que vai aparecer" ;;
    en:ts_read_serve_err) printf '%s' "could not read current Tailscale serve config (tailscale serve status)" ;;
    pt:ts_read_serve_err) printf '%s' "não consegui ler o que o Tailscale já publica (tailscale serve status)" ;;
    en:ts_parse_serve_err) printf '%s' "could not parse Tailscale config (tailscale serve status --json)" ;;
    pt:ts_parse_serve_err) printf '%s' "não entendi a configuração do Tailscale (tailscale serve status --json)" ;;
    en:ts_port_funnel) printf 'port %s is open to the public internet via Tailscale Funnel. Use another port: scripts/setup_tailscale.sh 8443' "$1" ;;
    pt:ts_port_funnel) printf 'a porta %s está aberta para a internet pelo Tailscale Funnel. Use outra: scripts/setup_tailscale.sh 8443' "$1" ;;
    en:ts_port_busy) printf 'another service is already published on port %s (see: tailscale serve status). Use another port: scripts/setup_tailscale.sh 8443' "$1" ;;
    pt:ts_port_busy) printf 'já há outro serviço publicado na porta %s (veja: tailscale serve status). Use outra: scripts/setup_tailscale.sh 8443' "$1" ;;
    en:ts_publishing) printf '%s\n' "==> Publishing with HTTPS on your private network" ;;
    pt:ts_publishing) printf '%s\n' "==> Publicando com HTTPS na sua rede privada" ;;
    en:ts_next_steps)
      printf '%s\n' "Next, on your phone: install Tailscale and sign in to the same account."
      printf '%s\n' "Then, once the app is installed, open your own terminal (not through an AI: the QR code contains your access token) and run:"
      printf '%s\n' "  ~/.local/bin/ai-usage-daemon pair"
      ;;
    pt:ts_next_steps)
      printf '%s\n' "Falta o celular: instale o Tailscale nele e entre na mesma conta."
      printf '%s\n' "Depois, com o app já instalado, abra um terminal seu (não pela IA: o QR code contém a senha de acesso) e rode:"
      printf '%s\n' "  ~/.local/bin/ai-usage-daemon pair"
      ;;

    # install_android.sh
    en:android_usage)
      cat <<'EOF'
Builds and installs the app on your phone (USB) or watch (Wi-Fi).

  scripts/install_android.sh phone [SERIAL]
  scripts/install_android.sh watch IP:PORT
EOF
      ;;
    pt:android_usage)
      cat <<'EOF'
Compila e instala o app no celular (USB) ou no relógio (Wi-Fi).

  scripts/install_android.sh phone [SERIAL]
  scripts/install_android.sh watch IP:PORTA
EOF
      ;;
    en:android_no_adb) printf 'adb not found at %s. Install the Android SDK or set ANDROID_HOME' "$1" ;;
    pt:android_no_adb) printf 'adb não encontrado em %s. Instale o Android SDK ou defina ANDROID_HOME' "$1" ;;
    en:android_watch_needs_addr) printf '%s' "provide the IP:PORT shown under Wireless debugging on the watch" ;;
    pt:android_watch_needs_addr) printf '%s' "informe IP:PORTA mostrados em Depuração sem fio no relógio" ;;
    en:android_no_device) printf 'no authorized device found (or more than one connected: pass SERIAL). Check: %s devices' "$1" ;;
    pt:android_no_device) printf 'nenhum aparelho autorizado (ou há mais de um: informe o SERIAL). Veja: %s devices' "$1" ;;
    en:android_building) printf '%s\n' "==> Building" ;;
    pt:android_building) printf '%s\n' "==> Compilando" ;;
    en:android_installing) printf '%s\n' "==> Installing" ;;
    pt:android_installing) printf '%s\n' "==> Instalando" ;;
    en:android_done_phone)
      printf '%s\n' "Done. To connect the app to the server, run this on the server and point your phone camera at the QR code:"
      printf '%s\n' "  ~/.local/bin/ai-usage-daemon pair"
      ;;
    pt:android_done_phone)
      printf '%s\n' "Pronto. Para conectar o app ao servidor, rode no servidor e aponte a câmera do celular:"
      printf '%s\n' "  ~/.local/bin/ai-usage-daemon pair"
      ;;
    en:android_done_watch) printf '%s\n' "Done. The watch gets its data from the phone app; open the phone app once." ;;
    pt:android_done_watch) printf '%s\n' "Pronto. O relógio recebe os dados do app do celular; abra o app no celular uma vez." ;;

    *) printf '%s' "$key" ;;
  esac
}
