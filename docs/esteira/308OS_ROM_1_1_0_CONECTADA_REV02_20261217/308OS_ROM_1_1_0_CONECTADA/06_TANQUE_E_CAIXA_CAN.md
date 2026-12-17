# Tanque e caixa CAN: o que já tentamos e o que mudou

## Nível do tanque

| Caminho | Situação anterior | Agora |
|---|---|---|
| PID 2F do motor | Nunca respondeu; o motor não anuncia | Encerrado |
| Campo `mOilSurplus` da NWD | O decodificador Peugeot não preenche | Encerrado |
| Autonomia × consumo | Recusado como "sensor", com razão | Usado só para **conferir** o cálculo |
| Tanque cheio menos consumo | Não existia | **C36**, pronto para entrar, sem peça |
| BSI, bloco C9 | "LID não lido" na R9 | **Achado**: três níveis em litros e a resistência da boia |
| BSI pelo ELM327 | Nunca tentado | Provavelmente exige cabo: diagnóstico nos pinos 3 e 8, ELM nos 6 e 14 |
| CAN de conforto, 0x161 | Só hipótese | Continua hipótese; opção C43 |

### O bloco C9

Valores de 16 bits, 0,01 L por unidade. A posição varia por carro; a BSI informa a tabela. O decodificador está em `CODIGO_REFERENCIA` e bloqueia em qualquer dúvida.

| Índice | Valor | Uso |
|---|---|---|
| 30 · 43 · 44 | Nível medido · médio · exibido | Tanque |
| 48 | Resistência da boia | Diagnóstico da boia |
| 27 · 38 | Nível e temperatura do óleo | Painel |
| 36 | Temperatura da água | Comparar com OBD |
| 46 · 65 | Km e dias até a revisão | Diário do carro |

No bloco C0 há **tensão da bateria** (índice 21, 0,1 V), outra medida que o projeto não tinha de onde tirar.

A descrição cobre as variantes T7 da BSI. As 110 larguras do meu decodificador batem com ela. **O teste usa exemplos montados por mim, não captura do seu carro.**

## Caixa CAN

A caixa envia bem mais do que o app mostra.

| Quadro | Conteúdo | No app |
|---|---|---|
| 0x33, 0x34, 0x35 | Instantâneo, autonomia, Trip A e B | Sim |
| 0x36, 0x38 | Temperatura externa, portas, capô | Parcial |
| 0x37 | Avisos do painel, possivelmente a reserva | **Não** |
| 0x3A | Diagnóstico PSA | **Não** |
| 0x3B, 0x3D, 0x3F | Piloto e limitador | **Não** |
| 0x7D | Comum: velocidade, setas, cintos | Parcial |

| Controle | Situação |
|---|---|
| Pedir Trip A, B e autonomia | Comando comprovado; falta o botão (C41) |
| Hora do painel | A NWD já envia 0xA6 quando a hora muda; falta ver no visor (C42) |
| Zerar Trip A | Pista nova: procurar em `peugeot.raise`, v26.10.30 (C40) |
| Ajustes do carro | Capturar pela tela da NWD (C40) |
