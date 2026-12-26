# Léo, na rua

Fora de casa, com um Galaxy M35 e um Galaxy Watch8 de 40 mm. Programa pelo celular e quer saber quanto resta sem digitar um comando. Olha de relance, no sol, com uma mão. O PC de casa às vezes suspende e o Tailscale às vezes cai.

**Preparo:** nenhum laboratório. Leia o código em `android-wear/` e as capturas em `docs/img/`, e diga exatamente que textos apareceriam. Não compile.

## Tarefas

1. Primeira abertura sem nada configurado, QR code lido, endereço ou token errado. Ele sabe o próximo passo?
2. Widget: entender os três de relance, saber se é velho, o que cada toque faz, tamanhos menores.
3. PC suspenso, Tailscale caído, token trocado, um provedor falhando: o que dizem app, widget e relógio?
4. Relógio: app, bloco e mostrador; sem dados, com dado velho, 5h cheia com semana zerada; tamanho do toque.
5. Avisos: quais chegam, quando e com que texto?
6. Com o mesmo dado, app, widget e relógio mostram o mesmo número e a mesma cor?

## Não pode voltar

- Dado velho aparece com ⊘ e cinza em todas as telas e tamanhos de widget, e a idade anda com o app aberto.
- Duas atualizações seguidas chegam ao widget: os dados são lidos dentro da composição do Glance.
- Se a semana zera, a tela destaca a semana, e não as 5h.
- O pedido de notificações aparece logo depois de conectar.
- Nenhuma mensagem de erro mostra o token ou texto técnico cru.
- O app recusa `http://` fora do próprio aparelho.
- Com a semana zerada, o mostrador do relógio também mostra 0%, e não as 5h em 100%.
- O widget mostra a hora da leitura, que continua verdadeira parada, e não "há 4s".
- O widget 1×1 mostra a mesma franquia dos outros tamanhos.
- Depois de o servidor voltar, abrir o app ou tocar em Sync retoma o intervalo normal.
