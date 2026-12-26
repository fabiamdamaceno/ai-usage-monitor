# Confiabilidade e desempenho

**Frameworks:** FMEA (gravidade, frequência, dificuldade de perceber), pirâmide de testes, método USE e Android Vitals.

A falha mais grave é um **número errado que parece certo**. Procure defeitos com entrada concreta:

- respostas das CLIs: campos ausentes ou nulos, virada de ano e de dia, 12am e 12pm, fuso, formato novo;
- renovação com dado velho, relógio do sistema errado, suspensão do PC, coletas simultâneas;
- `state.json` e banco: gravação interrompida, corrompidos, versões diferentes entre serviço e telas;
- espelho e falta de login: a espera entre tentativas volta ao normal?
- avisos repetidos ou perdidos no applet e no celular;
- widget Glance e envio ao relógio: atualização que se perde;
- trabalho que cresce com o tempo ou trava a tela, em especial no applet, que roda dentro da barra do sistema;
- bateria: quantas vezes o celular acorda por hora, e para quê.

Pode rodar `cargo test --locked` com `CARGO_TARGET_DIR` em uma pasta temporária, `nice` e `-j2`, uma vez. Use a máquina `rev-confiabilidade` do laboratório para reproduzir.
