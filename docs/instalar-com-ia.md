# Instalar com ajuda de uma IA

Este guia é para um assistente de IA com acesso ao terminal instalar o AI Usage Monitor na máquina de alguém. Uma pessoa também consegue segui-lo sozinha.

## Regras para o assistente

1. **Não leia, imprima nem cole o token** (`~/.config/ai-usage-monitor/api.token`) nem as credenciais das CLIs. Nenhum passo precisa disso.
2. **Não rode `ai-usage-daemon pair`**: o QR code contém o token. Peça que a pessoa rode em um terminal dela.
3. **Logins são da pessoa.** Diga o comando e espere.
4. Antes de usar `sudo` ou instalar pacotes, diga o que será feito e peça permissão.
5. Não mude `AI_USAGE_BIND` para `0.0.0.0` nem abra portas no roteador. O acesso de fora é pelo Tailscale.
6. Confira cada passo pelo resultado indicado antes de seguir.

## 1. Perguntar

- Quais usa: Codex, Gemini (Antigravity), Claude? Basta um.
- Onde o serviço vai rodar?
  - **No PC**: mais simples. Celular e relógio só atualizam com o PC ligado.
  - **Em um Raspberry Pi**: fica sempre ligado. Exige Pi OS de 64 bits e as CLIs instaladas e logadas nele.
- Vai usar no celular Android? E em um relógio Wear OS?

## 2. Conferir a máquina

```bash
uname -sm; systemctl --user is-system-running; command -v cargo cc curl codex agy claude
```

- Precisa ser Linux com systemd. Windows e macOS não são suportados.
- Falta `cargo`: instalar pelo https://rustup.rs. Falta `cc` ou `curl`: `sudo apt install build-essential curl`.
- Falta a CLI de um provedor que a pessoa usa: instalar pela documentação oficial dele e pedir que ela faça login (`codex login`, `agy`, `claude auth login`).
- É preciso ter **assinatura**. Uso por chave de API não tem franquia para mostrar.

## 3. Instalar o serviço

```bash
scripts/install.sh            # PC
scripts/install.sh --server   # Raspberry Pi, sem interface
```

**Resultado esperado:** ao fim, `[ok]` em cada provedor que a pessoa usa. Para repetir o teste: `~/.local/bin/ai-usage-daemon doctor`.

| Aparece | O que fazer |
|---|---|
| `[falta]` | A CLI não está instalada, ou foi instalada depois. Instale e rode `scripts/install.sh` de novo |
| `[login]` | A pessoa precisa entrar na conta daquela CLI |
| `[erro]` com `timeout` | Máquina ocupada ou sem internet. Repita |
| `[erro]` com `protocol` | O formato da CLI pode ter mudado. Rode o comando dela à mão e abra uma issue |

Se o instalador sugerir `loginctl enable-linger`, peça permissão e rode. Sem isso, o Pi só coleta com alguém logado.

**No Cinnamon:** Configurações do Sistema → Applets → AI Usage Monitor → adicionar. Outros ambientes não têm applet. A janela `desktop-cinnamon/window/ai_usage_window.py` pode funcionar neles, com GTK3 e PyGObject, mas não foi testada.

## 4. Celular

1. No servidor e no celular, entrar na **mesma conta** do Tailscale (https://tailscale.com/download).
2. No servidor: `scripts/setup_tailscale.sh`. Usa `sudo`. Se o Tailscale pedir para ativar HTTPS, a pessoa aceita no link mostrado.
3. Em uma máquina com JDK 17 ou mais novo e o Android SDK (plataforma 36), com o celular no cabo e a depuração USB autorizada: `scripts/install_android.sh phone`.
4. **A pessoa** roda `~/.local/bin/ai-usage-daemon pair` no servidor, aponta a câmera para o QR code, abre o app e toca em **Salvar e testar**. Se a câmera não abrir o app, ela pode digitar endereço e token em Ajustes.

**Resultado esperado:** "Conectado · N provedores". Depois disso, o cabo não é mais necessário.

Para o widget: segurar a tela inicial → Widgets → AI Usage Monitor. Se ele parar de atualizar, seguir "Libere a bateria" em Ajustes.

## 5. Relógio

Instale a partir da **mesma máquina** que compilou o app do celular: os dois precisam da mesma assinatura para conversar.

1. No relógio: Configurações → Sobre → Software → tocar 7 vezes na versão. Depois, em Opções do desenvolvedor, ligar Depuração ADB e Depuração sem fio.
2. Parear uma vez, com o código mostrado no relógio: `~/Android/Sdk/platform-tools/adb pair IP:PORTA_DO_PAREAMENTO`
3. `scripts/install_android.sh watch IP:PORTA`. A porta é a da tela principal de Depuração sem fio, diferente da usada no pareamento.
4. Abrir o app no celular uma vez.

**Resultado esperado:** o app do relógio mostra as faixas. Ao terminar, desligue a depuração sem fio para poupar bateria.

Para pôr no mostrador: segurar a tela → Personalizar → Complicações → AI Usage. A cor pode ser a do tema do mostrador, porque alguns ignoram a que o app envia.

## 6. PC espelhando o Raspberry Pi

Com o serviço no Pi, o PC pode mostrar os mesmos dados sem consultar as CLIs. **A pessoa** copia o token do Pi, sem exibi-lo:

```bash
mkdir -p ~/.config/ai-usage-monitor
scp pi@raspberrypi:.config/ai-usage-monitor/api.token ~/.config/ai-usage-monitor/upstream.token
scripts/install.sh --mirror https://raspberrypi.sua-rede.ts.net
```

**Resultado esperado:** `[ok] Servidor https://…: N provedores`. Para voltar ao modo normal, rode `scripts/install.sh` sem opções.

## Problemas comuns

| Sintoma | Causa provável |
|---|---|
| "Endereço não encontrado" no app | Tailscale desligado no celular ou em outra conta |
| "O servidor não respondeu" | PC ou Pi desligado, suspenso ou sem internet |
| "Senha de acesso recusada" | O token mudou. Refaça o `pair` |
| Tudo cinza com ⊘ | Sem leitura há mais de 10 minutos. Rode o `doctor` no servidor |
| O serviço não inicia | `journalctl --user -u ai-usage-daemon -n 30` |

## Ajustes

Crie `~/.config/ai-usage-monitor/daemon.local.env` e reinicie com `systemctl --user restart ai-usage-daemon`:

| Variável | Padrão | Uso |
|---|---|---|
| `AI_USAGE_POLL_SECS` | `120` | Intervalo entre leituras (mínimo 30) |
| `CODEX_BIN`, `AGY_BIN`, `CLAUDE_BIN` | detectado | Caminho de cada CLI |

## Desinstalar

```bash
systemctl --user disable --now ai-usage-daemon
rm ~/.config/systemd/user/ai-usage-daemon.service ~/.local/bin/ai-usage-daemon
rm -f ~/.local/bin/ai-usage-window ~/.local/share/cinnamon/applets/ai-usage-monitor@local
```

Token e histórico ficam em `~/.config/ai-usage-monitor` e `~/.local/share/ai-usage-monitor`. Apague essas pastas se não for reinstalar. Para tirar o acesso do celular: `sudo tailscale serve reset`, que remove **tudo** o que o Tailscale publica nessa máquina.
