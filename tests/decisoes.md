# O que decidimos não mudar

Para as revisões não repetirem a mesma sugestão. Só reabra com um fato novo.

| Assunto | Decisão | Por quê |
|---|---|---|
| Interface em outros idiomas | Inglês (padrão) e português; outros não por enquanto | Quatro interfaces em linguagens diferentes. Inglês e português cobrem o uso atual e a divulgação; manter mais idiomas multiplicaria o trabalho sem demanda comprovada |
| APK pronto para baixar | Não por enquanto | Exige guardar e proteger uma chave de assinatura |
| Cores, palavras de estado e regras de aviso copiadas entre applet, janela e Android | Fica | Gerar código comum custaria mais que manter as cópias, anotadas no `AGENTS.md`. Comparadas em dezembro de 2026, não tinham divergido |
| Windows, macOS e iPhone | Não | Fora do MVP |
| Funcionar sem Tailscale no celular | Não | É o que dá HTTPS e rede privada sem abrir portas |
| Autenticar o serviço local contra outra conta do mesmo PC | Não | Exige uma pessoa maliciosa já dentro do PC, que só ganharia percentuais |
| Porta configurável de ponta a ponta | Não | Mexe em scripts, applet e janela. A mensagem de porta ocupada resolve |
| Dividir `applet.js` em módulos, interface genérica para provedores | Não | São desenho em sequência e três chamadas explícitas, mais fáceis de ler assim |
| Refazer sozinho um banco corrompido | Não | Os percentuais continuam certos, e o log mostra o erro |
| Guardar a última leitura em disco para depois de reiniciar | Não | Volta sozinha em segundos. Só falta se o servidor espelhado também estiver fora |
| Trocar "[EST]", "sust." e outros termos de Detalhes | Não | Ficam atrás de um clique, e a tela principal basta |

# O que ficou para depois

Vale a pena, mas não sozinho. Faça quando for mexer no lugar indicado.

| Assunto | Quando |
|---|---|
| Remover `sparkline5h`, `daily7d`, `historySummary`, `/v1/history` e `credit_samples`, que nenhuma tela usa | Na próxima mudança de formato. Um espelho antigo recusa a resposta sem os três campos |
| O gráfico estende o último dado até "agora" mesmo quando ele é velho | Na próxima mudança no gráfico (`applet.js`, janela e `BurnDownChart.kt`) |
| Com a semana zerada, as 5h ainda aparecem em verde no cartão. A faixa vermelha e "esgotado" compensam | Na próxima mudança dos cartões |
| "Atenção" e "crítico" por escrito no widget e no relógio | Na próxima mudança de layout deles |
| Copiar o applet em vez de criar um link, para a pasta do projeto poder mudar de lugar | Na próxima mudança do instalador |
| Fonte 2,0 aperta o "Sync" do Início e corta "Dispositivos" no menu | Na próxima mudança dessas telas |
