# Raspberry Pi como servidor

Vale a pena se o PC não fica ligado o dia todo. O Pi lê as franquias, e celular, relógio e PC consultam o Pi.

**Situação:** o caminho está implementado, mas ainda não foi testado em um Raspberry Pi. A parte do PC (espelhar outro servidor) foi testada com o serviço local publicado pelo Tailscale.

O que confirmar antes de começar:

- Sistema de **64 bits** (`uname -m` mostra `aarch64`).
- As CLIs que você usa têm versão para Linux ARM64. Se alguma não tiver, ela aparece como `[falta]` e as outras continuam funcionando.
- As CLIs precisam ser logadas no Pi. A franquia é da conta, então o uso feito em qualquer aparelho aparece.

Os passos são os do [guia de instalação](instalar-com-ia.md): seção 3 com `--server`, seção 4 no Pi e seção 6 no PC.

## Quando algo falha

| Situação | O que você vê |
|---|---|
| Servidor desligado | O último dado, em cinza, com a idade |
| Celular longe de casa | Funciona pelo Tailscale, em qualquer rede |
| Relógio sem o celular por perto | O último dado. O botão Atualizar avisa que falhou |
| Uma CLI falha | O motivo aparece nas telas; aquele provedor fica com o último dado, em cinza após 10 minutos |
| Todas falham | As tentativas se espaçam até 10 minutos. "Sync" tenta na hora |
| Login expirado em todas | "Falta login", com o comando a rodar. Depois do login, os dados voltam em até 2 minutos |
| Franquia de 7 dias esgotada | O relógio abre a faixa nos 7 dias, em vermelho |
