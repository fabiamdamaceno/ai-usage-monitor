# Testes com personas e revisões

Os testes de código dizem se a regra está certa. Estes dizem se uma **pessoa** consegue instalar, entender e confiar no que vê.

| Quando | O quê | Como |
|---|---|---|
| Toda mudança | Regressão rápida, sem IA, em cerca de 1 minuto | `tests/checar.sh` |
| Mudança de tela, texto, instalação ou guia | As personas afetadas | Prompt abaixo |
| Antes de uma versão | Todas as personas e revisões | Prompt abaixo |

## Rodar com uma IA

Peça à sua IA de terminal, na raiz do projeto:

> Leia tests/README.md e rode a persona **bia**.

> Leia tests/README.md e rode todas as personas e revisões, cada uma em um subagente. No máximo 4 por vez.

Cada subagente recebe só este texto, para não herdar o que você já sabe:

> Leia tests/personas/REGRAS.md e tests/personas/NOME.md e faça o que pedem. Na dúvida sobre o que mudou, veja `git log -10 --stat`.

Para uma revisão, troque por `tests/revisoes/REGRAS.md` e `tests/revisoes/NOME.md`.

## Quem testa

| Persona | O que ela garante |
|---|---|
| [bia](personas/bia.md) | Quem nunca viu um terminal consegue instalar e entender |
| [ia](personas/ia.md) | Uma IA instala só com o guia, sem inventar e sem ver o token |
| [rafa](personas/rafa.md) | Dá para decidir em meio segundo qual IA usar, sem número errado |
| [leo](personas/leo.md) | Celular e relógio funcionam na rua e assumem quando o dado é velho |
| [dora](personas/dora.md) | Dá para usar sem distinguir cores e com letra grande |
| [joao](personas/joao.md) | Funciona fora do Cinnamon, e quem desconfia encontra as respostas |
| [maria](personas/maria.md) | Atualizar, mudar de pasta, consertar e desinstalar não quebram nada |
| [lucas](personas/lucas.md) | O servidor sempre ligado e o PC espelhando se entendem |

| Revisão | Frameworks |
|---|---|
| [usabilidade](revisoes/usabilidade.md) | Nielsen, WCAG 2.2, Material e Wear OS |
| [seguranca](revisoes/seguranca.md) | OWASP ASVS, API, MASVS e LLM; STRIDE |
| [codigo](revisoes/codigo.md) | Clean Architecture, SOLID, Clean Code |
| [confiabilidade](revisoes/confiabilidade.md) | FMEA, método USE, Android Vitals |
| [instalacao](revisoes/instalacao.md) | Diátaxis e teste de mesa do guia |

## Depois da rodada

1. Confira cada achado no código antes de mudar algo. Subagentes erram.
2. Decida pela [régua de valor](valor.md). O que for recusado vai para [decisoes.md](decisoes.md), com o motivo, para não voltar na próxima rodada.
3. O que foi corrigido vira uma linha em **Não pode voltar** na persona e, se der para conferir sem IA, uma verificação em `checar.sh`.

**Persona nova:** crie quando aparecer um público ou um uso que nenhuma cobre. Copie o formato de uma existente: quem é, preparo, tarefas e o que não pode voltar.
