# AI Usage Monitor

[English](README.md) · [Español](README.es.md) · **Português**

[![CI](https://github.com/fabiamdamaceno/ai-usage-monitor/actions/workflows/ci.yml/badge.svg)](https://github.com/fabiamdamaceno/ai-usage-monitor/actions/workflows/ci.yml) [![Licença MIT](https://img.shields.io/badge/licen%C3%A7a-MIT-blue)](LICENSE)

Quanto resta das suas franquias do **Codex**, **Gemini** e **Claude**, quando cada uma renova e se o seu ritmo cabe até lá. Aparece na barra do Linux, na tela inicial do Android e no relógio.

![AI Usage Monitor na barra do Linux, no widget do celular e no relógio](docs/img/aparelhos.jpg)

O número é o que **resta**. O traço branco marca o tempo que falta para renovar: barra além do traço significa ritmo tranquilo. Verde está bem, amarelo pede atenção, vermelho está no limite e cinza é dado antigo.

![Barra além do traço: dá para seguir. Barra antes do traço: melhor segurar](docs/img/como-ler.jpg)

<sub>Cena em 3D dos aparelhos em que uso o projeto. As telas são capturas reais, do mesmo instante.</sub>

## Como funciona

```text
codex · agy · claude   (CLIs oficiais, com o seu login)
          │
   ai-usage-daemon     PC ou Raspberry Pi · só escuta na própria máquina
          │
          ├── applet do Cinnamon e janela   (arquivo local)
          └── Tailscale, HTTPS privado ──► celular ──► relógio
```

Um serviço em Rust pergunta às CLIs oficiais, a cada 2 minutos, quanto resta da sua assinatura. Se todas falham, ele espaça as tentativas. Consultar não gasta franquia. Os dados ficam entre os seus aparelhos.

## Instalar

```bash
git clone https://github.com/fabiamdamaceno/ai-usage-monitor.git
cd ai-usage-monitor
```

**Com ajuda de uma IA (mais fácil):** abra o Claude Code, Codex ou outra IA de terminal nesta pasta e peça:

> Leia docs/instalar-com-ia.md e instale para mim.

**Por conta própria**, em um Linux com systemd, Rust 1.85 ou mais novo, compilador C, curl e ao menos uma das CLIs já logada em uma conta com **assinatura** (chave de API não tem franquia para mostrar):

#### 1. No PC

```bash
scripts/install.sh
```

Ao fim, cada provedor que você assina deve aparecer com `[ok]`. Se aparecer `[login]`, entre na conta com o comando indicado; a tela se atualiza em até 2 minutos. Ignore os que você não usa.

**Para ver o resultado:**

- **Na barra, só no Cinnamon:** Configurações do Sistema → Applets → AI Usage Monitor → +
- **Em uma janela:** `~/.local/bin/ai-usage-window`. É o caminho no GNOME e em outros ambientes, onde ainda não foi testada.

Algo não apareceu? `~/.local/bin/ai-usage-daemon doctor` diz o que falta.

#### 2. No celular (opcional)

Precisa de uma conta no [Tailscale](https://tailscale.com/download), a mesma no PC e no celular, e do [Android SDK com JDK 17 a 21](docs/instalar-com-ia.md#4-celular) para compilar o app. Um comando de cada vez:

```bash
scripts/setup_tailscale.sh              # publica o serviço só para os seus aparelhos
scripts/install_android.sh phone        # com o celular no cabo USB
~/.local/bin/ai-usage-daemon pair       # QR code que configura o app
```

Relógio, Raspberry Pi e problemas comuns estão no [guia completo](docs/instalar-com-ia.md).

### Idioma

A interface tem **English** (padrão em instalações novas) e **Português**. Quem atualiza uma instalação antiga continua em português.

- **No PC:** troque na aba **Sistema** do applet, nos ajustes do applet no Cinnamon (**Language / Idioma**) ou com `AI_USAGE_LANG=pt` (ou `en`) em `~/.config/ai-usage-monitor/daemon.local.env`. A janela, o serviço e os comandos do terminal seguem esse ajuste. Para instalar já em português: `AI_USAGE_LANG=pt scripts/install.sh`.
- **No celular e no relógio:** abra **Ajustes → Idioma** (**Settings → Language**) no app do celular. O relógio acompanha automaticamente.

### Atualizar

```bash
git pull
scripts/install.sh                      # mantém token, histórico, idioma e modo espelho
scripts/install_android.sh phone        # se o app mudou; o relógio, com watch IP:PORTA
```

Não mova nem apague esta pasta: o applet é lido daqui. Depois de atualizar, recarregue o applet ou entre de novo na sessão.

### Desinstalar

Os comandos estão no [guia](docs/instalar-com-ia.md#desinstalar).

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

- As CLIs podem mudar o formato da resposta. Se ela vier incompleta ou diferente, o app mantém o último dado, marca como antigo e diz qual provedor falhou, em vez de inventar um número.
- Limites semanais de um único modelo do Claude não aparecem, só o de todos os modelos.
- Para poupar bateria, com a tela apagada o widget atualiza a cada 15 minutos ou mais. Com relógio pareado, a cada 8.
- Alguns mostradores de relógio ignoram a cor enviada pelo app e usam a do próprio tema.

## Desenvolver

| Pasta | Conteúdo |
|---|---|
| `daemon/` | Serviço em Rust: `adapters/` (uma CLI por arquivo), `collector.rs` (ciclo de coleta), `storage.rs` (SQLite), `api.rs` (HTTP) |
| `desktop-cinnamon/` | Applet (GJS) e janela (Python, GTK3) |
| `android-wear/` | `:shared` (modelos e regras), `:app` (celular), `:wear` (relógio) |
| `design-tokens/` | Cores em `tokens.json`; `generate.py` cria o Kotlin e o CSS |
| `tests/` | Laboratório, regressão rápida e personas que testam o uso ([como rodar](tests/README.md)) |

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
cargo test --manifest-path daemon/Cargo.toml
node --test desktop-cinnamon/tests/applet.test.js
cd android-wear && ./gradlew :shared:test
```

O que cada CLI devolve e como a cor é decidida está em [docs/formatos-das-clis.md](docs/formatos-das-clis.md). Para incluir outro provedor, crie um arquivo em `daemon/src/adapters/` e registre-o em `LocalProviders`: ele já aparece nas telas com nome próprio e ícone neutro. Ícone, filtros e complicações do relógio são acrescentados em cada cliente.

## Licença

[MIT](LICENSE) © 2026 Fábiam Damaceno.

Projeto independente, sem vínculo com OpenAI, Google, Anthropic ou Samsung. Os nomes pertencem às respectivas empresas.
