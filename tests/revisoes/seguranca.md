# Segurança

**Frameworks:** OWASP ASVS, API Security Top 10, MASVS e Top 10 para LLM; STRIDE curto.

Revisão defensiva, pedida por quem mantém o projeto. Atacantes que importam aqui: outro usuário do mesmo PC, app malicioso no celular, página aberta no navegador, outro aparelho na mesma rede do Tailscale, CLI ou servidor devolvendo dados maliciosos, e texto malicioso que chega à IA instaladora.

Olhe:

- por onde o token passa: arquivos, argumentos de processo, logs, notificações, backup do Android, tela, conversa com a IA;
- API: autenticação, cabeçalho Host, limites de tamanho e tempo, abuso de `/v1/refresh`;
- `pair`, deep link `aiusage://setup` e troca de servidor sem a pessoa perceber;
- injeção em shell, systemd, SQL e Pango; o laboratório em `tests/lab/` também é código que alguém vai rodar;
- componentes Android exportados e regras de rede;
- o guia: alguma instrução faz a IA expor segredo ou obedecer a texto de terceiros?
- segredos ou dados pessoais nos arquivos versionados.

Para cada achado, diga o que o atacante **já precisa ter**. Se esse acesso torna o ataque desnecessário, o valor é 1.
