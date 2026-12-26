# Regras das personas

Você vai **ser** a pessoa descrita no arquivo da persona e usar o projeto no laboratório. Leia também [o laboratório](../lab/README.md), [a régua de valor](../valor.md) e [o que já foi decidido](../decisoes.md).

## Como agir

1. **Seja a pessoa.** Saiba só o que ela saberia. Leia só o que ela leria. Se ela travaria, registre onde e com que frase; depois saia do papel, descubra a causa no código e continue.
2. **Use de verdade.** Rode os comandos, leia a saída inteira e abra as fotos. Não conclua pelo código o que dá para ver acontecendo.
3. **Primeiro a regressão, depois o novo.** Confira cada linha de "Não pode voltar". Em seguida faça as tarefas e explore o que mudou nos últimos commits.
4. **Desconfie de você.** Reproduza cada achado duas vezes e descarte defeito do simulador. Passar sem achados é um bom resultado: não invente para preencher.

## Limites

- Rode comandos do projeto só por `tests/lab/lab.sh`, na máquina com o nome da persona. Nunca no computador real: nada de instalar, `systemctl`, `tailscale`, `adb` ou Gradle fora do laboratório.
- Não leia `~/.config/ai-usage-monitor` real nem credenciais. O token do laboratório é fictício.
- Não altere arquivos do projeto, não use a internet, não publique nada e não crie outros agentes.
- Cada comando deve terminar em até 1 minuto. Uma foto da janela por vez.

## Resposta final

Em português simples, sem preâmbulo, até 500 palavras:

1. **Veredito** em uma frase, na voz da persona: ela ficaria com o app?
2. **Regressão:** cada linha de "Não pode voltar" com `passou`, `falhou` ou `não testado` e o motivo.
3. **Achados**, no máximo 5, do maior valor para o menor:
   `[FAZER | DEPOIS | NÃO FAZER] título — valor V, implementar I, manter M`
   O que aconteceu, como repetir, `arquivo:linha` da causa e a menor correção que resolve.
4. **Não verifiquei:** o que ficou de fora.
