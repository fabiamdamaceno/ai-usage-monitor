# AI Usage Monitor

[![CI](https://github.com/fabiamdamaceno/ai-usage-monitor/actions/workflows/ci.yml/badge.svg)](https://github.com/fabiamdamaceno/ai-usage-monitor/actions/workflows/ci.yml) [![Licença MIT](https://img.shields.io/badge/licen%C3%A7a-MIT-blue)](LICENSE)

Quanto resta das suas franquias do **Codex**, **Gemini** e **Claude**, quando cada uma renova e se o seu ritmo cabe até lá. Aparece na barra do Linux, na tela inicial do Android e no relógio.

<p align="center">
  <img src="docs/img/desktop.png" width="280" alt="Janela no Linux com as barras de 5 horas e 7 dias de cada provedor">
  &nbsp;
  <img src="docs/img/celular.png" width="230" alt="App no celular com os três provedores e um aviso de franquia esgotada">
  &nbsp;
  <img src="docs/img/relogio.png" width="230" alt="App no relógio com três faixas: Codex esgotado, Gemini com 82% e Claude com 69%">
</p>

O número é o que **resta**. O traço branco marca o tempo que falta para renovar: barra além do traço significa ritmo tranquilo. Verde está bem, amarelo pede atenção, vermelho está no limite e cinza é dado antigo.

## Como funciona

```text
codex · agy · claude   (CLIs oficiais, com o seu login)
          │
   ai-usage-daemon     PC ou Raspberry Pi · só escuta na própria máquina
          │
          ├── applet do Cinnamon e janela   (arquivo local)
          └── Tailscale, HTTPS privado ──► celular ──► relógio
```

Um serviço em Rust pergunta às CLIs oficiais, a cada 2 minutos, quanto resta da sua assinatura. Consultar não gasta franquia. Não há servidor nosso nem telemetria: os dados ficam entre os seus aparelhos.

## Instalar

```bash
git clone https://github.com/fabiamdamaceno/ai-usage-monitor.git
cd ai-usage-monitor
```

**Com ajuda de uma IA (mais fácil):** abra o Claude Code, Codex ou outra IA de terminal nesta pasta e peça:

> Leia docs/instalar-com-ia.md e instale para mim.

**Por conta própria**, em um Linux com systemd, Rust, compilador C, curl e ao menos uma das CLIs já logada:

```bash
scripts/install.sh                      # serviço e, no Cinnamon, o applet
~/.local/bin/ai-usage-daemon doctor     # mostra o que está funcionando e o que falta
scripts/setup_tailscale.sh              # acesso pelo celular
scripts/install_android.sh phone        # celular no cabo USB
~/.local/bin/ai-usage-daemon pair       # QR code que configura o app
```

Relógio, Raspberry Pi e problemas comuns estão no [guia completo](docs/instalar-com-ia.md).

## O que foi testado

| Parte | Situação |
|---|---|
| Serviço, applet e janela | Em uso no Linux Mint 21 com Cinnamon |
| Celular | Em uso no Galaxy M35. Outros Android 9+ devem funcionar |
| Relógio | Em uso no Galaxy Watch8 40 mm. O desenho acompanha o tamanho da tela |
| Raspberry Pi | Ainda não testado no aparelho. O modo que faz o PC espelhar outro servidor foi testado |

## Segurança

- O serviço só escuta em `127.0.0.1`. Quem leva até o celular é o Tailscale, com HTTPS, dentro da sua rede privada.
- Toda leitura exige um token de 256 bits, criado na instalação e guardado em arquivo que só o seu usuário lê.
- Os apps recusam `http://` fora do próprio aparelho, para o token nunca trafegar aberto.
- O projeto não lê nem copia as credenciais das CLIs. Ele só executa os comandos delas.

Quem tem o token vê percentuais, plano e saldo de créditos, e pode pedir uma nova leitura. Não acessa as suas contas. Para trocá-lo, apague `~/.config/ai-usage-monitor/api.token`, reinicie o serviço e refaça o `pair`.

## Limites conhecidos

- As CLIs podem mudar o formato da resposta. Quando isso acontece, o app avisa que o dado está antigo em vez de inventar um número.
- O Android pode atrasar atualizações em segundo plano para poupar bateria.
- Alguns mostradores de relógio ignoram a cor enviada pelo app e usam a do próprio tema.
- A interface está só em português.

## Desenvolver

| Pasta | Conteúdo |
|---|---|
| `daemon/` | Serviço em Rust: `adapters/` (uma CLI por arquivo), `collector.rs` (ciclo de coleta), `storage.rs` (SQLite), `api.rs` (HTTP) |
| `desktop-cinnamon/` | Applet (GJS) e janela (Python, GTK3) |
| `android-wear/` | `:shared` (modelos e regras), `:app` (celular), `:wear` (relógio) |
| `design-tokens/` | Cores em `tokens.json`; `generate.py` cria o Kotlin e o CSS |

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
cargo test --manifest-path daemon/Cargo.toml
cd android-wear && ./gradlew :shared:test
```

O que cada CLI devolve e como a cor é decidida está em [docs/formatos-das-clis.md](docs/formatos-das-clis.md). Para incluir outro provedor, crie um arquivo em `daemon/src/adapters/` e registre-o em `LocalProviders`. No desktop e no Android, acrescente nome e ícone.

## Licença

[MIT](LICENSE) © 2026 Fábiam Damaceno.

Projeto independente, sem vínculo com OpenAI, Google, Anthropic ou Samsung. Os nomes pertencem às respectivas empresas.
