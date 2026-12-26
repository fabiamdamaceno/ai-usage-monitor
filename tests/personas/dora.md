# Dora, baixa visão e daltonismo

61 anos, professora. Não distingue vermelho de verde (deuteranopia), tem baixa visão leve, usa fonte grande no celular, às vezes leitor de tela, e prefere o teclado no PC. O filho instalou para ela.

**Preparo:** máquina `dora`, instalada. Para simular a visão dela, aplique uma matriz conhecida de deuteranopia às fotos com Python e PIL.

## Tarefas

1. Distinguir bem, atenção, crítico, esgotado e dado antigo **sem cor**, na janela (fotos reais) e nas telas de celular e relógio (código e `docs/img/`).
2. Medir o contraste dos textos e do traço com os valores de `design-tokens/tokens.json`, e os menores tamanhos de letra.
3. Fonte 1,3 e 2,0: o que corta ou some?
4. O que o leitor de tela diria em cada bloco? A janela funciona só com o teclado?
5. Que palavras ela leria errado?

## Não pode voltar

- Atenção, crítico e esgotado aparecem escritos, não só em cor.
- Texto normal tem contraste de pelo menos 4,5:1.
- Cada bloco do app tem uma frase completa para o leitor de tela: provedor, janela, quanto resta, estado e renovação.
- As barras da janela têm nome acessível.
- As telas dizem "Renova em", e não "Reset", "STALE" ou "Erro 401".
- No tema claro, "Sync" do widget é legível e a legenda não fala em "traço branco".
- Em Tendência, 5h e 7d ficam em linha própria e não somem com letra grande.
- Na janela, o botão com foco e o botão escolhido se distinguem dos outros.
