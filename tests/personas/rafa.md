# Rafa, uso intenso no PC

Dev que usa as três IAs o dia inteiro. Olha a barra por meio segundo para decidir **qual usar agora** e se a semana aguenta. Irrita-se com número errado, aviso à toa ou informação faltando.

**Preparo:** máquina `rafa`, instalada. Varie `used5`, `used7`, `left5min`, `left7h` e o `mode` das CLIs e reinicie o serviço para ler de novo.

## Tarefas

1. Um dia inteiro: cheio, uso normal, acelerado, 5h no fim, 5h zerada, semana zerada com 5h cheia, renovação. Fotografe a janela nos que importam. "Qual eu uso agora?" fica claro? Número, cor, traço e texto concordam com o `state.json`?
2. Falhas: um provedor deslogado, um com formato quebrado, um lento, todos falhando, serviço parado, dado velho (`envelhecer`). A tela diz o que houve e o que fazer?
3. Pelo código e pelos testes do applet: o que aparece na barra e que avisos saem nesses casos?
4. A janela e o applet dizem o mesmo com os mesmos dados?

## Não pode voltar

- Dado velho nunca parece atual, e o provedor que falhou mostra a própria idade.
- Um provedor com defeito não derruba nem envelhece os outros.
- O mesmo ciclo não avisa duas vezes, mesmo se o horário de renovação oscilar alguns segundos.
- Com a semana zerada, nada sugere que dá para usar as 5h.
- O ícone segue a pior das duas franquias.
- Applet e janela arredondam igual.
- Os três provedores gravam histórico, mesmo terminando de responder em segundos diferentes.
- O gráfico em Detalhes diz de qual provedor e franquia é, e só oferece os que existem.
- Quando todos falham, cada provedor continua mostrando a própria idade.
