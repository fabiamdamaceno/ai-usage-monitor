pub mod anthropic_claude;
pub mod antigravity_gemini;
pub mod openai_codex;

use thiserror::Error;

use crate::i18n::{self, AuthAction, Lang};

/// The `Display` text carries technical detail and is only for the local log and `doctor`.
/// Everything that reaches a screen or another device uses [`AdapterError::public_message`].
#[derive(Debug, Error)]
pub enum AdapterError {
    #[error("provider binary not found: {0}")]
    BinaryNotFound(String),
    /// Holds what the person should do about it.
    #[error("authentication expired or rejected: {}", .0.message(Lang::En))]
    AuthExpired(AuthAction),
    #[error("API key mode has no subscription quota")]
    ApiKeyUnsupported,
    #[error("timeout after {0}s")]
    Timeout(u64),
    #[error("protocol or io error: {0}")]
    Protocol(String),
}

impl AdapterError {
    /// Plain sentence for the person, without raw output from the CLI, which may hold private data.
    pub fn public_message(&self, lang: Lang) -> String {
        match self {
            Self::BinaryNotFound(_) => i18n::public_binary_not_found(lang).into(),
            Self::AuthExpired(action) => i18n::public_auth_expired(lang, *action),
            Self::ApiKeyUnsupported => i18n::public_api_key_unsupported(lang).into(),
            Self::Timeout(secs) => i18n::public_timeout(lang, *secs),
            Self::Protocol(_) => i18n::public_protocol_error(lang).into(),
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
