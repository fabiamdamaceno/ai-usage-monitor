# De onde vêm os números

O serviço executa as CLIs oficiais e interpreta a resposta. Se um formato mudar ou faltar um número, o adaptador retorna erro e o último dado é mantido, marcado como antigo após 10 minutos. Uma leitura parcial nunca é aceita como completa.

| Provedor | Comando | Conferido em |
|---|---|---|
| Codex | `codex app-server --listen stdio://`, métodos `account/read` e `account/rateLimits/read` | dezembro de 2026, 0.179.0 |
| Gemini | `agy usage --json` | dezembro de 2026 |
| Claude | `claude -p "/usage" --output-format json` | dezembro de 2026, 2.1.358 |

## Codex

JSON-RPC pela entrada e saída padrão. `rateLimits.primary` é a janela de 5 horas e `secondary`, a de 7 dias, ambas com `usedPercent`, `windowDurationMins` e `resetsAt` (epoch). O saldo de créditos pode vir como texto ou número. Cada janela é identificada pela duração, não pela posição. Se `rateLimitsByLimitId` trouxer outros limites, vale o do plano, indicado em `rateLimits`.

## Gemini

`command.data.groups` traz grupos de modelos com franquias independentes. O app mostra o grupo do Gemini, reconhecido pelo nome ou pelo `id` das janelas. Com a franquia cheia, `reset_time` não vem na resposta; com uso, a falta dele é erro.

## Claude

O envelope é JSON, mas as franquias vêm como texto:

```text
Current session: 4% used · 48m of 5h · resets Dec 25, 2:30am (UTC)
Current week (all models): 0% used · day 1 of 7 · resets Dec 31, 4pm (UTC)
```

Linhas de um só modelo, como `Current week (Opus)`, são ignoradas. Qualquer outra linha com `% used` que não seja reconhecida é erro. O ano não é informado, então vale a próxima ocorrência da data. `/usage` é um comando local: não chama o modelo nem gasta franquia. O serviço o executa sem salvar sessão, sem servidores MCP e em UTC.

## Quando a cor muda

O serviço compara o que resta da franquia com o que resta do tempo:

- **Esgotado:** 0%.
- **Crítico:** até 15% com bem mais tempo que franquia pela frente, ou até 35% com 35 pontos de atraso.
- **Atenção:** menos de 80% e mais de 8 pontos atrás do tempo.
- **Bem:** o resto. Por isso 18% faltando 25 minutos aparece em verde.
