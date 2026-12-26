# Laboratório

Uma máquina de mentira para instalar e usar o projeto do zero, sem tocar no seu PC, nos seus logins nem no seu celular. Precisa de `bubblewrap` e, para fotografar a janela, de `broadwayd` (pacote `libgtk-3-bin`) e Google Chrome.

```bash
tests/lab/lab.sh --nova bia 'scripts/install.sh'                 # máquina nova, com o código atual
tests/lab/lab.sh bia 'ai-usage-daemon doctor; janela ~/out/a.png'
tests/lab/lab.sh bia 'TELA=700,768 janela ~/out/b.png claude 7d'    # em tela baixa, com Detalhes aberto
LAB_SEM="cinnamon" tests/lab/lab.sh --nova joao 'scripts/install.sh'
```

- **De verdade:** o serviço em Rust, a janela, os scripts e os textos.
- **De mentira:** `cargo`, `rustc`, `systemctl`, `journalctl`, `sudo`, `loginctl`, `tailscale`, `cinnamon` e as três CLIs. Defeito do simulador não é defeito do projeto.
- Os arquivos ficam de uma chamada para outra; os processos, não. Com o serviço instalado, ele sobe no início de cada chamada.
- A pasta de cada máquina fica em `~/.cache/ai-usage-monitor-lab/NOME`, com as fotos em `out/`.

| Ajuste, dentro da máquina | Efeito |
|---|---|
| `echo logout > ~/.fake/codex.mode` | `ok`, `logout`, `broken` (formato desconhecido), `crash` ou `slow`. Vale para `codex`, `agy` e `claude` |
| `echo 90 > ~/.fake/agy.used5` | Uso, de 0 a 100: `used5` e `used7`. Tempo para renovar: `left5min` e `left7h` |
| `echo 2 > ~/.fake/agy.delay` | Demora em segundos, como nas CLIs de verdade (1 a 4) |
| `mv ~/.local/bin/codex /tmp` | CLI ausente até o fim da chamada |
| `echo 1.75.0 > ~/.fake/rust` | Rust antigo |
| `~/.fake/serve.json` | O que o Tailscale já publica |
| `envelhecer todos 1500` | Para o serviço e deixa a leitura 25 minutos mais velha. Aceita também `codex`, `gemini` ou `claude` |

O applet da barra só é testado com `node --test desktop-cinnamon/tests/applet.test.js`. Celular e relógio ficam fora do laboratório.
