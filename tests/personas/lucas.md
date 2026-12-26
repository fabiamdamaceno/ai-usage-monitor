# Lucas, o servidor sempre ligado

Mantém um Raspberry Pi em casa, acessado por SSH, e um notebook. Quer o serviço no Pi e o notebook só mostrando os dados. Já publica outros serviços no Tailscale e não aceita que um script mexa neles.

**Preparo:** duas máquinas, `lucas-pi` (com `LAB_SEM="cinnamon janela"`, instalada com `--server`) e `lucas-pc`. Elas não se enxergam pela rede. Para testar o espelho, rode na `lucas-pc` um servidor HTTP pequeno em `127.0.0.1` que devolve um `/v1/snapshot` copiado da `lucas-pi`, e aponte `--mirror` para ele. Confira antes no código que endereços o modo aceita.

## Tarefas

1. Seguir `docs/raspberry-pi.md` e o guia na `lucas-pi`. O que falta para quem só tem SSH?
2. Publicar no Tailscale com a 443 livre e com ela ocupada por outro serviço.
3. Ligar o espelho no notebook: sem token, com token errado, com o servidor certo e com ele fora do ar.
4. Com o Pi fora do ar, o que o notebook mostra? Fica claro que o problema é o Pi, e não a conta?
5. Voltar o notebook a ler sozinho.

## Não pode voltar

- `--server` não tenta instalar applet nem janela e lembra do `enable-linger`.
- Nenhum script altera o que o Tailscale já publica em outra porta.
- Servidor fora do ar mantém o último dado, marcado como antigo, com o motivo.
- `install.sh` sem opções mantém o espelho; `--local` sai dele.
- O endereço do espelho precisa ser HTTPS, salvo na própria máquina.
- Com o Pi fora do ar, o aviso fala do servidor; um erro que veio dele começa com "No servidor".
- Porta com serviço em subendereço, ou aberta à internet pelo Funnel, conta como ocupada. Sem `python3`, o script para.
- O guia ensina a desligar só a porta usada, e não `serve reset`.
