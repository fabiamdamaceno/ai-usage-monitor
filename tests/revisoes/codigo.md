# Arquitetura e código limpo

**Frameworks:** Clean Architecture, SOLID, Clean Code e os *code smells* do Fowler, com bom senso.

O projeto é pequeno e mantido por uma pessoa com ajuda de IA. Cerimônia, camada a mais e abstração sem segundo uso são **defeito**. A pergunta útil: se alguém pedir uma mudança comum, quantos lugares precisa tocar e qual a chance de esquecer um?

Olhe:

- regras que existem em mais de uma linguagem (idade, avisos, palavras de estado): já divergiram? Há teste que perceberia?
- o custo real de um quarto provedor e de uma mudança de formato em uma CLI;
- código morto, opção sem uso, comentário que mente (busque os usos antes);
- funções longas em que é fácil errar, com destaque para `applet.js` e `ai_usage_window.py`;
- erro engolido em silêncio;
- se `AGENTS.md` e o README descrevem o código como ele é;
- `tests/checar.sh` e `tests/lab/`: simples o bastante para outra pessoa mexer?
