pub mod anthropic_claude;
pub mod antigravity_gemini;
pub mod openai_codex;

use thiserror::Error;

#[derive(Debug, Error)]
pub enum AdapterError {
    #[error("provider binary not found: {0}")]
    BinaryNotFound(String),
    #[error("authentication expired or required: {0}")]
    AuthExpired(String),
    #[error("unsupported auth mode (API key mode does not expose subscription quotas)")]
    ApiKeyUnsupported,
    #[error("rpc timeout after {0}s")]
    Timeout(u64),
    #[error("protocol or io error: {0}")]
    Protocol(String),
}
