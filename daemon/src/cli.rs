//! `doctor` and `pair`: the commands a person (or their AI assistant) runs during setup.

use std::net::SocketAddr;
use std::process::Stdio;
use std::time::Duration;

use qrcode::render::unicode::Dense1x2;
use qrcode::QrCode;
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::process::Command;

use crate::adapters::AdapterError;
use crate::collector::LocalProviders;
use crate::config::Config;
use crate::i18n::{self, Lang};

/// Prints one line per check. Returns false when no quota can be read.
pub async fn doctor(cfg: &Config, lang: Lang) -> bool {
    let (h_api, h_state, h_hist) = i18n::doctor_headers(lang);
    println!("{h_api} {}", cfg.bind_addr);
    println!("{h_state} {}", cfg.state_path.display());
    println!("{h_hist} {}", cfg.db_path.display());
    match who_answers(cfg.bind_addr).await {
        Answer::Us => println!("{} {}", i18n::tag_ok(lang), i18n::doctor_service_running(lang)),
        Answer::Nobody => {
            println!("{} {}", i18n::tag_error(lang), i18n::doctor_service_stopped(lang));
        }
        Answer::Other => {
            println!("{} {}", i18n::tag_error(lang), i18n::port_taken(lang, cfg.bind_addr));
        }
    }

    if let Some(client) = &cfg.upstream {
        return match client.fetch().await {
            Ok(p) => {
                let n = p.snapshot.providers.len();
                let mark = if n > 0 { i18n::tag_ok(lang) } else { i18n::tag_error(lang) };
                println!("{mark} {}", i18n::doctor_server_ok(lang, client.base_url(), n));
                if let Some(reason) = p.snapshot.error_message {
                    let indent = " ".repeat(mark.len() + 1);
                    println!("{indent}{reason}");
                }
                n > 0
            }
            Err(AdapterError::AuthExpired(action)) => {
                println!(
                    "{} {}",
                    i18n::tag_error(lang),
                    i18n::doctor_server_err(lang, client.base_url(), &action.message(lang))
                );
                false
            }
            Err(e) => {
                println!(
                    "{} {}",
                    i18n::tag_error(lang),
                    i18n::doctor_server_err(lang, client.base_url(), &e)
                );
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
                    .map(|w| i18n::doctor_window_left(lang, &w.id, w.remaining_percent))
                    .collect();
                (i18n::tag_ok(lang), windows.join(", "))
            }
            Err(AdapterError::BinaryNotFound(bin)) => (
                i18n::tag_missing(lang),
                if bin.contains('/') {
                    i18n::doctor_cli_moved(lang, bin)
                } else {
                    i18n::doctor_cli_missing(lang, bin)
                },
            ),
            Err(AdapterError::AuthExpired(action)) => {
                (i18n::tag_login(lang), action.message(lang).to_string())
            }
            Err(e) => (i18n::tag_error(lang), e.to_string()),
        };
        println!("{mark} {}: {detail}", reading.label);
    }
    if !any_ok {
        println!("{}", i18n::doctor_none_read(lang));
    }
    any_ok
}

#[derive(Debug, PartialEq)]
enum Answer {
    Us,
    Other,
    Nobody,
}

/// Another program may own the port. It would look like a running service and, once published,
/// receive the access token from the phone.
async fn who_answers(addr: SocketAddr) -> Answer {
    let ask = async {
        let mut stream = tokio::net::TcpStream::connect(addr).await.ok()?;
        let request = "GET /v1/health HTTP/1.0\r\nHost: localhost\r\nConnection: close\r\n\r\n";
        stream.write_all(request.as_bytes()).await.ok()?;
        let mut reply = Vec::new();
        let _ = stream.take(4_096).read_to_end(&mut reply).await;
        Some(reply)
    };
    match tokio::time::timeout(Duration::from_secs(2), ask).await {
        Ok(None) => Answer::Nobody,
        Ok(Some(reply)) if String::from_utf8_lossy(&reply).contains("schemaVersion") => Answer::Us,
        _ => Answer::Other,
    }
}

/// Shows a QR code that opens the phone app with URL and token already filled in.
pub async fn pair(
    url: Option<String>,
    token: &str,
    addr: SocketAddr,
    lang: Lang,
) -> Result<(), String> {
    match who_answers(addr).await {
        Answer::Us => {}
        Answer::Other => return Err(i18n::port_taken(lang, addr)),
        Answer::Nobody => return Err(i18n::pair_service_stopped(lang).into()),
    }
    let url = match url {
        Some(u) => u,
        None => published_url(&tailscale_serve_config().await, addr.port())
            .ok_or_else(|| i18n::pair_not_published(lang).to_string())?,
    };
    if !url.starts_with("https://") {
        return Err(i18n::pair_url_must_be_https(lang).into());
    }
    let link = setup_link(&url, token);
    let code = QrCode::new(&link).map_err(|e| e.to_string())?;
    println!("{}", code.render::<Dense1x2>().quiet_zone(true).build());
    for line in i18n::pair_footer(lang, &url) {
        println!("{line}");
    }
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

async fn tailscale_serve_config() -> serde_json::Value {
    let out = Command::new("tailscale")
        .args(["serve", "status", "--json"])
        .stderr(Stdio::null())
        .output()
        .await;
    out.ok()
        .and_then(|o| serde_json::from_slice(&o.stdout).ok())
        .unwrap_or_default()
}

/// The address whose root leads to this service. Another program may own the default port, and
/// the phone would send the access token to it.
fn published_url(serve: &serde_json::Value, port: u16) -> Option<String> {
    let targets = [format!("http://127.0.0.1:{port}"), format!("http://localhost:{port}")];
    serve["Web"].as_object()?.iter().find_map(|(host, site)| {
        let proxy = site["Handlers"]["/"]["Proxy"].as_str()?.trim_end_matches('/');
        let ours = targets.iter().any(|t| t == proxy);
        ours.then(|| format!("https://{}", host.strip_suffix(":443").unwrap_or(host)))
    })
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

    #[tokio::test]
    async fn another_program_on_the_port_is_not_mistaken_for_this_service() {
        async fn answering(body: &'static str) -> Answer {
            let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
            let addr = listener.local_addr().unwrap();
            tokio::spawn(async move {
                let (mut stream, _) = listener.accept().await.unwrap();
                let _ = stream.read(&mut [0; 512]).await;
                let _ = stream.write_all(format!("HTTP/1.0 200 OK\r\n\r\n{body}").as_bytes()).await;
            });
            who_answers(addr).await
        }
        assert_eq!(answering(r#"{"status":"ok","schemaVersion":1}"#).await, Answer::Us);
        assert_eq!(answering("Hello World").await, Answer::Other);
    }

    #[test]
    fn pairs_only_with_the_address_that_leads_to_this_service() {
        let root = |target: &str| serde_json::json!({ "Handlers": { "/": { "Proxy": target } } });
        let other = root("http://127.0.0.1:3000");
        let ours = root("http://127.0.0.1:8787");

        let both = serde_json::json!({ "Web": { "pc.x.ts.net:443": other, "pc.x.ts.net:8443": ours } });
        assert_eq!(published_url(&both, 8787).as_deref(), Some("https://pc.x.ts.net:8443"));

        let default_port = serde_json::json!({ "Web": { "pc.x.ts.net:443": ours } });
        assert_eq!(published_url(&default_port, 8787).as_deref(), Some("https://pc.x.ts.net"));

        let only_other = serde_json::json!({ "Web": { "pc.x.ts.net:443": other } });
        assert_eq!(published_url(&only_other, 8787), None);
        assert_eq!(published_url(&serde_json::Value::Null, 8787), None);
    }
}
