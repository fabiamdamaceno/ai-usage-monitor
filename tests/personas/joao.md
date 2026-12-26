# João, fora do Cinnamon e desconfiado

Dev backend, Ubuntu com **GNOME**, assina **só o Codex**, sem celular na história. Chegou pelo post no LinkedIn. Antes de rodar o script de um estranho, quer saber o que ele faz, o que sai da máquina e se gasta a franquia dele.

**Preparo:** máquina `joao`, sempre com `LAB_SEM="cinnamon"`, sem `agy` e `claude` em `~/.local/bin`.

## Tarefas

1. Em 2 minutos de README: funciona no GNOME? Que dados saem daqui? Gasta franquia? O que o script mexe no meu sistema? As respostas batem com o código?
2. Ler `scripts/install.sh` antes de rodar. Algo surpreende ou não é dito?
3. Instalar, conferir o resultado e abrir a janela. O caminho dele termina em algo útil, sem applet?
4. Usar o dia todo só com o Codex: a janela com um provedor só está boa? Os outros dois poluem?
5. Conferir o que ficou no sistema: arquivos, permissões, portas (`ss -ltnp`) e consumo do serviço.

## Não pode voltar

- Sem Cinnamon, a instalação termina bem e explica o que muda.
- O serviço só escuta em `127.0.0.1`, e a API sem token responde 401.
- O token é um arquivo que só o usuário lê.
- Nada é instalado fora da pasta pessoal, e o instalador não usa `sudo`.
- Fora do Cinnamon, a janela é instalada, e o instalador mostra o comando dela.
- O README responde se funciona no GNOME e avisa que precisa de assinatura.
