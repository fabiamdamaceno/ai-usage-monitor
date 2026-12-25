pub mod anthropic_claude;
pub mod antigravity_gemini;
pub mod openai_codex;

use thiserror::Error;

/// The `Display` text carries technical detail and is only for the local log and `doctor`.
/// Everything that reaches a screen or another device uses [`AdapterError::public_message`].
#[derive(Debug, Error)]
pub enum AdapterError {
    #[error("provider binary not found: {0}")]
    BinaryNotFound(String),
    /// Holds what the person should do about it.
    #[error("authentication expired or refused: {0}")]
    AuthExpired(String),
    #[error("API key mode has no subscription quota")]
    ApiKeyUnsupported,
    #[error("timeout after {0}s")]
    Timeout(u64),
    #[error("protocol or io error: {0}")]
    Protocol(String),
}

impl AdapterError {
    /// Plain sentence for the person, without raw output from the CLI, which may hold private data.
    pub fn public_message(&self) -> String {
        match self {
            Self::BinaryNotFound(_) => {
                "CLI não encontrada. Rode scripts/install.sh de novo no computador".into()
            }
            Self::AuthExpired(what_to_do) => format!("acesso vencido ou recusado. {what_to_do}"),
            Self::ApiKeyUnsupported => "conta por chave de API não tem franquia para mostrar".into(),
            Self::Timeout(secs) => format!("não respondeu em {secs}s"),
            Self::Protocol(_) => "falhou ou respondeu em um formato desconhecido".into(),
        }
    }
}

/// Keeps logs readable when a CLI prints a whole page as its error.
pub(crate) fn shorten(text: &str) -> String {
    const MAX_CHARS: usize = 300;
    let text = text.trim();
    match text.char_indices().nth(MAX_CHARS) {
        Some((end, _)) => format!("{}…", &text[..end]),
        None => text.to_string(),
    }
}
