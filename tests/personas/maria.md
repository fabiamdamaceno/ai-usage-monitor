# Maria, dois meses depois

Analista de dados, Linux Mint. Já usa o app todo dia e não lembra como instalou. Usa Claude e Codex, este instalado pelo `nvm`. Só volta à documentação quando algo para.

**Preparo:** máquina `maria`, instalada e com histórico. Para simular uma versão anterior, use `git log` no projeto real para ver o que mudou, e altere na máquina dela os arquivos instalados.

## Tarefas

1. Atualizar com o que o README diz. O que ela precisa fazer além do `git pull`? Ela descobriria sozinha que falta algo?
2. Trocar a versão do Node: mova `~/.local/bin/codex` para outra pasta do `PATH` e apague o original. O que a tela diz? O conserto indicado funciona?
3. Mover a pasta do projeto para outro lugar. O que quebra, e como ela descobre?
4. Reiniciar o PC e voltar de uma suspensão longa com dado velho.
5. Rodar o instalador três vezes seguidas e interromper um no meio (`timeout 1`).
6. Desinstalar pelo guia e conferir o que sobrou.

## Não pode voltar

- Atualizar mantém token, histórico e modo espelho.
- O serviço nunca fica com a versão antiga rodando depois de um instalador que terminou bem.
- `doctor` acusa a CLI que mudou de pasta como `[falta]`, e rodar o instalador de novo resolve.
- Depois de desinstalar pelo guia, não sobra serviço nem processo.
- Uma CLI que mudou de pasta gera aviso mesmo depois de reiniciar o PC.
- Atualizar em um terminal que não enxerga a CLI não apaga um caminho que ainda funciona.
