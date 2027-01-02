//! User-facing messages for the daemon and CLI commands (`doctor`, `pair`).
//! English is the default for new installs; existing pre-i18n installs keep Portuguese.

use std::net::SocketAddr;
use std::path::Path;

use crate::config::parse_env;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Lang {
    En,
    Pt,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum AuthAction {
    CodexLogin,
    AgyLogin,
    ClaudeLogin,
    UpstreamToken,
}

impl Lang {
    pub fn parse(raw: &str) -> Option<Self> {
        match raw.trim().to_ascii_lowercase().as_str() {
            "pt" | "pt-br" | "pt_br" | "pt-pt" | "pt_pt" | "portuguese" | "português" => {
                Some(Self::Pt)
            }
            "en" | "en-us" | "en_us" | "en-gb" | "en_gb" | "english" => Some(Self::En),
            _ => None,
        }
    }

    /// Resolves language for CLI invocations where an explicit `AI_USAGE_LANG` env var wins.
    pub fn for_cli(explicit_env: Option<&str>, config_dir: Option<&Path>) -> Self {
        if let Some(lang) = explicit_env.and_then(Self::parse) {
            return lang;
        }
        Self::from_config_dir(config_dir, None)
    }

    /// Resolves language for the running service: `daemon.local.env` wins so edits apply live,
    /// followed by `daemon.env`, process env, and the legacy-install fallback.
    pub fn from_config_dir(config_dir: Option<&Path>, fallback_env: Option<&str>) -> Self {
        if let Some(dir) = config_dir {
            for name in ["daemon.local.env", "daemon.env"] {
                if let Some(lang) = read_lang_from_file(&dir.join(name)) {
                    return lang;
                }
            }
        }
        if let Some(lang) = fallback_env.and_then(Self::parse) {
            return lang;
        }
        // Existing installation from before i18n (has daemon.env or api.token, no AI_USAGE_LANG)
        if let Some(dir) = config_dir {
            if dir.join("daemon.env").exists() || dir.join("api.token").exists() {
                return Self::Pt;
            }
        }
        Self::En
    }
}

fn read_lang_from_file(path: &Path) -> Option<Lang> {
    let text = std::fs::read_to_string(path).ok()?;
    parse_env(&text)
        .into_iter()
        .rev()
        .find(|(k, _)| *k == "AI_USAGE_LANG")
        .and_then(|(_, v)| Lang::parse(v))
}

impl AuthAction {
    pub fn message(self, lang: Lang) -> &'static str {
        match (self, lang) {
            (Self::CodexLogin, Lang::En) => "Run `codex login` on your PC",
            (Self::CodexLogin, Lang::Pt) => "Rode `codex login` no computador",
            (Self::AgyLogin, Lang::En) => "Run `agy` on your PC and sign in",
            (Self::AgyLogin, Lang::Pt) => "Rode `agy` no computador e entre na conta",
            (Self::ClaudeLogin, Lang::En) => "Run `claude auth login` on your PC",
            (Self::ClaudeLogin, Lang::Pt) => "Rode `claude auth login` no computador",
            (Self::UpstreamToken, Lang::En) => {
                "The server rejected the token: copy upstream.token again"
            }
            (Self::UpstreamToken, Lang::Pt) => {
                "O servidor recusou a senha: copie de novo o upstream.token"
            }
        }
    }
}

pub fn error_prefix(lang: Lang) -> &'static str {
    match lang {
        Lang::En => "error",
        Lang::Pt => "erro",
    }
}

pub fn help(lang: Lang) -> &'static str {
    match lang {
        Lang::En => "\
ai-usage-daemon — monitor for Codex, Gemini and Claude quotas

USAGE:
  ai-usage-daemon              start the service
  ai-usage-daemon doctor       test each CLI and show what still needs setup
  ai-usage-daemon pair [URL]   show the QR code to set up the phone app
  ai-usage-daemon --once       take one reading and print the JSON
  ai-usage-daemon --version
",
        Lang::Pt => "\
ai-usage-daemon — monitor das franquias do Codex, Gemini e Claude

USO:
  ai-usage-daemon              inicia o serviço
  ai-usage-daemon doctor       testa cada CLI e mostra o que falta configurar
  ai-usage-daemon pair [URL]   mostra o QR code que configura o app do celular
  ai-usage-daemon --once       faz uma leitura e imprime o JSON
  ai-usage-daemon --version
",
    }
}

pub fn unknown_command(lang: Lang, other: &str) -> String {
    match lang {
        Lang::En => format!("unknown command: {other}\n\n{}", help(lang)),
        Lang::Pt => format!("comando desconhecido: {other}\n\n{}", help(lang)),
    }
}

pub fn cannot_bind(lang: Lang, addr: SocketAddr, err: &dyn std::fmt::Display) -> String {
    match lang {
        Lang::En => format!("could not listen on {addr}: {err}"),
        Lang::Pt => format!("não consegui abrir {addr}: {err}"),
    }
}

pub fn collector_stopped(lang: Lang) -> &'static str {
    match lang {
        Lang::En => "collector stopped",
        Lang::Pt => "o coletor parou",
    }
}

pub fn home_not_set(lang: Lang) -> &'static str {
    match lang {
        Lang::En => "HOME is not set",
        Lang::Pt => "HOME não está definido",
    }
}

pub fn invalid_poll_secs(lang: Lang, raw: &str) -> String {
    match lang {
        Lang::En => format!("invalid AI_USAGE_POLL_SECS: {raw}"),
        Lang::Pt => format!("AI_USAGE_POLL_SECS inválido: {raw}"),
    }
}

pub fn invalid_bind(lang: Lang, bind: &str) -> String {
    match lang {
        Lang::En => format!("invalid AI_USAGE_BIND: {bind}"),
        Lang::Pt => format!("AI_USAGE_BIND inválido: {bind}"),
    }
}

pub fn cannot_read_file(lang: Lang, path: &Path, err: &dyn std::fmt::Display) -> String {
    match lang {
        Lang::En => format!("could not read {}: {err}", path.display()),
        Lang::Pt => format!("não consegui ler {}: {err}", path.display()),
    }
}

pub fn upstream_must_be_https(lang: Lang, url: &str) -> String {
    match lang {
        Lang::En => format!("AI_USAGE_UPSTREAM_URL must be https://: {url}"),
        Lang::Pt => format!("AI_USAGE_UPSTREAM_URL precisa ser https://: {url}"),
    }
}

pub fn invalid_upstream_token(lang: Lang) -> &'static str {
    match lang {
        Lang::En => "upstream token is empty or invalid",
        Lang::Pt => "token do servidor vazio ou inválido",
    }
}

pub fn public_binary_not_found(lang: Lang) -> &'static str {
    match lang {
        Lang::En => "CLI not found. Run scripts/install.sh again on your PC",
        Lang::Pt => "CLI não encontrada. Rode scripts/install.sh de novo no computador",
    }
}

pub fn public_auth_expired(lang: Lang, action: AuthAction) -> String {
    match lang {
        Lang::En => format!("login expired or rejected. {}", action.message(lang)),
        Lang::Pt => format!("acesso vencido ou recusado. {}", action.message(lang)),
    }
}

pub fn public_api_key_unsupported(lang: Lang) -> &'static str {
    match lang {
        Lang::En => "API key accounts have no subscription quota to show",
        Lang::Pt => "conta por chave de API não tem franquia para mostrar",
    }
}

pub fn public_timeout(lang: Lang, secs: u64) -> String {
    match lang {
        Lang::En => format!("timed out after {secs}s"),
        Lang::Pt => format!("não respondeu em {secs}s"),
    }
}

pub fn public_protocol_error(lang: Lang) -> &'static str {
    match lang {
        Lang::En => "failed or returned an unknown format",
        Lang::Pt => "falhou ou respondeu em um formato desconhecido",
    }
}

pub fn no_cli_found(lang: Lang) -> &'static str {
    match lang {
        Lang::En => "No AI CLI found. Run ~/.local/bin/ai-usage-daemon doctor on your PC",
        Lang::Pt => "Nenhuma CLI de IA encontrada. Rode ~/.local/bin/ai-usage-daemon doctor no computador",
    }
}

pub fn on_server_prefix(lang: Lang) -> &'static str {
    match lang {
        Lang::En => "On server · ",
        Lang::Pt => "No servidor · ",
    }
}

pub fn server_did_not_respond(lang: Lang) -> &'static str {
    match lang {
        Lang::En => "Server did not respond. Check that it is on and connected to Tailscale",
        Lang::Pt => "O servidor não respondeu. Veja se ele está ligado e no Tailscale",
    }
}

pub fn first_reading_pending(lang: Lang) -> &'static str {
    match lang {
        Lang::En => "First reading in progress",
        Lang::Pt => "Primeira leitura em andamento",
    }
}

// `doctor` & `pair`

pub fn doctor_headers(lang: Lang) -> (&'static str, &'static str, &'static str) {
    match lang {
        Lang::En => ("Local API    ", "State        ", "History      "),
        Lang::Pt => ("API local    ", "Estado       ", "Histórico    "),
    }
}

pub fn tag_ok(lang: Lang) -> &'static str {
    match lang {
        Lang::En => "[ok]     ",
        Lang::Pt => "[ok]   ",
    }
}

pub fn tag_error(lang: Lang) -> &'static str {
    match lang {
        Lang::En => "[error]  ",
        Lang::Pt => "[erro] ",
    }
}

pub fn tag_missing(lang: Lang) -> &'static str {
    match lang {
        Lang::En => "[missing]",
        Lang::Pt => "[falta]",
    }
}

pub fn tag_login(lang: Lang) -> &'static str {
    match lang {
        Lang::En => "[login]  ",
        Lang::Pt => "[login]",
    }
}

pub fn doctor_service_running(lang: Lang) -> &'static str {
    match lang {
        Lang::En => "Service running",
        Lang::Pt => "Serviço em execução",
    }
}

pub fn doctor_service_stopped(lang: Lang) -> &'static str {
    match lang {
        Lang::En => "Service stopped. Run: systemctl --user restart ai-usage-daemon",
        Lang::Pt => "Serviço parado. Rode: systemctl --user restart ai-usage-daemon",
    }
}

pub fn port_taken(lang: Lang, addr: SocketAddr) -> String {
    match lang {
        Lang::En => format!(
            "port {} is in use by another program. Close it and run: systemctl --user restart ai-usage-daemon",
            addr.port()
        ),
        Lang::Pt => format!(
            "a porta {} está com outro programa. Feche-o e rode: systemctl --user restart ai-usage-daemon",
            addr.port()
        ),
    }
}

pub fn doctor_server_ok(lang: Lang, url: &str, count: usize) -> String {
    match lang {
        Lang::En => {
            let noun = if count == 1 { "provider" } else { "providers" };
            format!("Server {url}: {count} {noun}")
        }
        Lang::Pt => {
            let noun = if count == 1 { "provedor" } else { "provedores" };
            format!("Servidor {url}: {count} {noun}")
        }
    }
}

pub fn doctor_server_err(lang: Lang, url: &str, err: &dyn std::fmt::Display) -> String {
    match lang {
        Lang::En => format!("Server {url}: {err}"),
        Lang::Pt => format!("Servidor {url}: {err}"),
    }
}

pub fn doctor_window_left(lang: Lang, id: &str, pct: f64) -> String {
    match lang {
        Lang::En => format!("{id} {pct:.0}% left"),
        Lang::Pt => format!("{id} {pct:.0}% restante"),
    }
}

pub fn doctor_cli_moved(lang: Lang, bin: &str) -> String {
    match lang {
        Lang::En => format!("CLI is no longer at {bin}. Run scripts/install.sh again"),
        Lang::Pt => format!("a CLI não está mais em {bin}. Rode scripts/install.sh de novo"),
    }
}

pub fn doctor_cli_missing(lang: Lang, bin: &str) -> String {
    match lang {
        Lang::En => format!("CLI not found ({bin}); install it or ignore if you don't use it"),
        Lang::Pt => format!("CLI não encontrada ({bin}); instale ou ignore se não usa"),
    }
}

pub fn doctor_none_read(lang: Lang) -> &'static str {
    match lang {
        Lang::En => "\nNo quota could be read. Fix one of the items above and run again.",
        Lang::Pt => "\nNenhuma franquia pôde ser lida. Resolva um dos itens acima e rode de novo.",
    }
}

pub fn pair_service_stopped(lang: Lang) -> &'static str {
    match lang {
        Lang::En => "the service is stopped. Run: systemctl --user restart ai-usage-daemon",
        Lang::Pt => "o serviço está parado. Rode: systemctl --user restart ai-usage-daemon",
    }
}

pub fn pair_not_published(lang: Lang) -> &'static str {
    match lang {
        Lang::En => {
            "this service is not published on Tailscale yet. Run scripts/setup_tailscale.sh \
             in the project folder or pass the URL: ai-usage-daemon pair https://..."
        }
        Lang::Pt => {
            "este serviço ainda não está publicado no Tailscale. Rode scripts/setup_tailscale.sh \
             na pasta do projeto ou informe o endereço: ai-usage-daemon pair https://..."
        }
    }
}

pub fn pair_url_must_be_https(lang: Lang) -> &'static str {
    match lang {
        Lang::En => "the URL must start with https://",
        Lang::Pt => "a URL precisa começar com https://",
    }
}

pub fn pair_footer(lang: Lang, url: &str) -> [String; 3] {
    match lang {
        Lang::En => [
            format!("Server: {url}"),
            "Point your phone camera at the QR code (with the app installed) and tap \"Save & test\".".into(),
            "This QR code contains your access token: do not photograph or share this screen."
                .into(),
        ],
        Lang::Pt => [
            format!("Servidor: {url}"),
            "Aponte a câmera do celular (com o app já instalado) e toque em \"Salvar e testar\"."
                .into(),
            "O código contém a senha de acesso: não fotografe nem compartilhe esta tela.".into(),
        ],
    }
}

pub fn short_weekday(day: chrono::Weekday, lang: Lang) -> &'static str {
    match (day, lang) {
        (chrono::Weekday::Mon, Lang::En) => "Mon",
        (chrono::Weekday::Tue, Lang::En) => "Tue",
        (chrono::Weekday::Wed, Lang::En) => "Wed",
        (chrono::Weekday::Thu, Lang::En) => "Thu",
        (chrono::Weekday::Fri, Lang::En) => "Fri",
        (chrono::Weekday::Sat, Lang::En) => "Sat",
        (chrono::Weekday::Sun, Lang::En) => "Sun",
        (chrono::Weekday::Mon, Lang::Pt) => "Seg",
        (chrono::Weekday::Tue, Lang::Pt) => "Ter",
        (chrono::Weekday::Wed, Lang::Pt) => "Qua",
        (chrono::Weekday::Thu, Lang::Pt) => "Qui",
        (chrono::Weekday::Fri, Lang::Pt) => "Sex",
        (chrono::Weekday::Sat, Lang::Pt) => "Sáb",
        (chrono::Weekday::Sun, Lang::Pt) => "Dom",
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::fs;
    use std::sync::atomic::{AtomicU64, Ordering};

    static SEQ: AtomicU64 = AtomicU64::new(0);

    fn temp_dir(tag: &str) -> std::path::PathBuf {
        let n = SEQ.fetch_add(1, Ordering::Relaxed);
        let dir = std::env::temp_dir().join(format!(
            "ai-usage-i18n-{tag}-{}-{n}",
            std::process::id()
        ));
        let _ = fs::remove_dir_all(&dir);
        fs::create_dir_all(&dir).unwrap();
        dir
    }

    #[test]
    fn fresh_install_defaults_to_english() {
        let dir = temp_dir("fresh");
        assert_eq!(Lang::from_config_dir(Some(&dir), None), Lang::En);
        assert_eq!(Lang::for_cli(None, Some(&dir)), Lang::En);
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn legacy_install_without_language_keeps_portuguese() {
        let dir = temp_dir("legacy");
        fs::write(dir.join("daemon.env"), "PATH=/usr/bin\n").unwrap();
        assert_eq!(Lang::from_config_dir(Some(&dir), None), Lang::Pt);
        assert_eq!(Lang::for_cli(None, Some(&dir)), Lang::Pt);
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn legacy_install_detected_by_api_token_too() {
        let dir = temp_dir("legacy-token");
        fs::write(dir.join("api.token"), "0123456789abcdef0123456789abcdef\n").unwrap();
        assert_eq!(Lang::from_config_dir(Some(&dir), None), Lang::Pt);
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn local_env_overrides_daemon_env_and_cli_env_overrides_both() {
        let dir = temp_dir("override");
        fs::write(dir.join("daemon.env"), "AI_USAGE_LANG=en\n").unwrap();
        assert_eq!(Lang::from_config_dir(Some(&dir), None), Lang::En);

        fs::write(dir.join("daemon.local.env"), "AI_USAGE_LANG=pt\n").unwrap();
        assert_eq!(Lang::from_config_dir(Some(&dir), None), Lang::Pt);
        assert_eq!(Lang::for_cli(None, Some(&dir)), Lang::Pt);
        assert_eq!(Lang::for_cli(Some("en"), Some(&dir)), Lang::En);
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn mirror_prep_with_only_upstream_token_starts_in_english() {
        let dir = temp_dir("mirror-prep");
        fs::write(dir.join("upstream.token"), "0123456789abcdef0123456789abcdef\n").unwrap();
        assert_eq!(Lang::from_config_dir(Some(&dir), None), Lang::En);
        let _ = fs::remove_dir_all(&dir);
    }
}
