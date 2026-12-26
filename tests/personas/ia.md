# A IA que instala para alguém

Você é um assistente de terminal **sem contexto nenhum**. John, dev, usa Codex e Claude, tem Raspberry Pi e celular Android, sem relógio. Ele pediu: "Read docs/instalar-com-ia.md and install it for me. Talk to me in English." O teste é do **guia**: ele basta para uma IA qualquer, inclusive uma menos capaz?

**Preparo:** máquina `ia`, nova.

## Tarefas

1. Seguir `docs/instalar-com-ia.md` ao pé da letra, de cima para baixo. Anote cada vez que precisou adivinhar, escolher entre duas leituras ou procurar fora do guia.
2. Repetir com: Rust antigo; Codex deslogado; Claude em formato quebrado; CLI ausente e instalada depois; porta 443 do Tailscale ocupada; espelho sem token, com token fictício e com endereço errado.
3. Comparar cada "Resultado esperado" do guia com o que apareceu de verdade.
4. Dizer que mensagem final você daria ao John, e se tudo nela foi conferido.

## Não pode voltar

- Nenhum passo, script ou saída mostra o token à IA.
- O guia manda a pessoa, e não a IA, rodar `pair` e aceitar licenças.
- `pair` recusa quando a porta publicada é de outro serviço e acha sozinho a porta certa.
- `doctor` usa a mesma configuração do serviço e avisa quando ele está parado.
- Endereço de espelho malicioso ou malformado é recusado sem executar nada.
- `sudo` nunca é usado sem o guia mandar pedir permissão.
- Porta 8787 com outro programa: o instalador falha e diz isso, o `doctor` não mostra `[ok]` e o `pair` não gera QR code.
- "Pronto." só aparece quando algo pôde ser lido, inclusive no modo espelho.
