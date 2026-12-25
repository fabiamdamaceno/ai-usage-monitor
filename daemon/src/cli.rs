//! `doctor` and `pair`: the commands a person (or their AI assistant) runs during setup.

use std::process::Stdio;

use qrcode::render::unicode::Dense1x2;
use qrcode::QrCode;
use tokio::process::Command;

use crate::adapters::AdapterError;
use crate::collector::LocalProviders;
use crate::config::Config;

pub const HELP: &str = "\
ai-usage-daemon — monitor das franquias do Codex, Gemini e Claude

USO:
  ai-usage-daemon              inicia o serviço
  ai-usage-daemon doctor       testa cada CLI e mostra o que falta configurar
  ai-usage-daemon pair [URL]   mostra o QR code que configura o app do celular
  ai-usage-daemon --once       faz uma leitura e imprime o JSON
  ai-usage-daemon --version
";

/// Prints one line per check. Returns false when no quota can be read.
pub async fn doctor(cfg: &Config) -> bool {
    println!("API local     {}", cfg.bind_addr);
    println!("Estado        {}", cfg.state_path.display());
    println!("Histórico     {}", cfg.db_path.display());

    if let Some(client) = &cfg.upstream {
        return match client.fetch().await {
            Ok(p) => {
                let n = p.snapshot.providers.len();
                let mark = if n > 0 { "[ok]   " } else { "[erro] " };
                println!("{mark} Servidor {}: {n} provedores", client.base_url());
                if let Some(reason) = p.snapshot.error_message {
                    println!("        {reason}");
                }
                n > 0
            }
            Err(e) => {
                println!("[erro]  Servidor {}: {e}", client.base_url());
                false
            }
        };
    }

    let mut any_ok = false;
    for reading in LocalProviders::new(cfg).read_all(true).await {
        let (mark, detail) = match &reading.result {
            Ok(p) => {
                any_ok = true;
                let windows: Vec<String> = p
                    .buckets
                    .first()
                    .into_iter()
                    .flat_map(|b| &b.windows)
                    .map(|w| format!("{} {:.0}% restante", w.id, w.remaining_percent))
                    .collect();
                ("[ok]   ", windows.join(", "))
            }
            Err(AdapterError::BinaryNotFound(bin)) => (
                "[falta]",
                format!("CLI não encontrada ({bin}); instale ou ignore se não usa"),
            ),
            Err(AdapterError::AuthExpired(msg)) => ("[login]", msg.clone()),
            Err(e) => ("[erro] ", e.to_string()),
        };
        println!("{mark} {}: {detail}", reading.label);
    }
    if !any_ok {
        println!("\nNenhuma franquia pôde ser lida. Resolva um dos itens acima e rode de novo.");
    }
    any_ok
}

/// Shows a QR code that opens the phone app with URL and token already filled in.
pub async fn pair(url: Option<String>, token: &str) -> Result<(), String> {
    let url = match url {
        Some(u) => u,
        None => tailscale_url()
            .await
            .ok_or("não achei a URL do Tailscale; informe-a: ai-usage-daemon pair https://...")?,
    };
    if !url.starts_with("https://") {
        return Err("a URL precisa começar com https://".into());
    }
    let link = setup_link(&url, token);
    let code = QrCode::new(&link).map_err(|e| e.to_string())?;
    println!("{}", code.render::<Dense1x2>().quiet_zone(true).build());
    println!("Servidor: {url}");
    println!("Aponte a câmera do celular (com o app já instalado) e toque em \"Salvar e testar\".");
    println!("O código contém a senha de acesso: não fotografe nem compartilhe esta tela.");
    Ok(())
}

fn setup_link(url: &str, token: &str) -> String {
    format!("aiusage://setup?url={}&token={}", encode(url), encode(token))
}

fn encode(raw: &str) -> String {
    raw.bytes()
        .map(|b| match b {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'.' | b'_' | b'~' => {
                char::from(b).to_string()
            }
            _ => format!("%{b:02X}"),
        })
        .collect()
}

async fn tailscale_url() -> Option<String> {
    let out = Command::new("tailscale")
        .args(["status", "--json"])
        .stderr(Stdio::null())
        .output()
        .await
        .ok()?;
    let status: serde_json::Value = serde_json::from_slice(&out.stdout).ok()?;
    let name = status["Self"]["DNSName"].as_str()?.trim_end_matches('.');
    (!name.is_empty()).then(|| format!("https://{name}"))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn setup_link_escapes_the_url() {
        assert_eq!(
            setup_link("https://pi.example.ts.net:8443", "ab12"),
            "aiusage://setup?url=https%3A%2F%2Fpi.example.ts.net%3A8443&token=ab12"
        );
    }
}
