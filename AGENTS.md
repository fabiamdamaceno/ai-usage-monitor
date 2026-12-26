# Instruções para agentes de IA

## Instalar na máquina de alguém

Siga [docs/instalar-com-ia.md](docs/instalar-com-ia.md), incluindo as regras sobre o token.

## Desenvolver

- Nunca leia, imprima ou grave em commits o token (`api.token`, `upstream.token`) nem credenciais das CLIs.
- Um provedor que falha mantém a última leitura real, marcada como antiga. Nunca estime ou invente um percentual.
- O ritmo (ok, atenção, crítico, esgotado) é decidido só no serviço (`daemon/src/domain.rs`). As telas usam o `paceStatus` que recebem. Só os limites de idade do dado se repetem, em `PaceEngine.kt`.
- Resposta incompleta ou desconhecida de uma CLI é erro, não leitura parcial: uma janela que some pode ser a que esgotou. Inclua o caso nos testes do adaptador.
- `errorMessage` vai para outros aparelhos: use `AdapterError::public_message`, nunca a saída bruta da CLI.
- As regras de aviso (renovada, mesmo ciclo, semana esgotada) existem em `RenewalRule.kt` e no applet (`_checkDesktopAlert`).
- Estado nunca só por cor: as palavras estão em `QuotaText.kt`, no applet e na janela (`STATUS_WORDS`).
- As cores vêm de `design-tokens/tokens.json`. Rode `python3 design-tokens/generate.py` depois de mudá-las. O applet e a janela têm cópias próprias, a atualizar à mão.
- `state.json` e `/v1/snapshot` têm o mesmo formato, lido por todos os clientes. Campos novos precisam de valor padrão.
- O app do celular e o do relógio usam o mesmo `applicationId` e a mesma assinatura; sem isso, não se comunicam.

Antes de propor uma mudança (o build do Android precisa de `ANDROID_HOME`, em geral `~/Android/Sdk`):

```bash
cargo clippy --all-targets --manifest-path daemon/Cargo.toml -- -D warnings
cargo test --manifest-path daemon/Cargo.toml
node --test desktop-cinnamon/tests/applet.test.js
tests/checar.sh   # instala e usa em uma máquina de mentira
cd android-wear && ./gradlew :shared:test :app:assembleRelease :wear:assembleRelease
```

Mudou tela, texto, instalação ou guia? Rode também as personas afetadas: [tests/README.md](tests/README.md). Antes de sugerir uma melhoria, veja a [régua de valor](tests/valor.md) e o que [já foi recusado](tests/decisoes.md).
