# Análise da captura dos quadros Raise 0x33/0x34/0x35 (frente A4)

Classificação: **C** = confirmado, **P** = provável, **N** = não verificado. Este documento NÃO altera o roteiro de campo
(`docs/RUNBOOK_CENTRAL.md`, passo 7 / 3f): só diz o que fazer com o log que o roteiro produz.

## O que se sabe e o que falta

- **C (código):** quadro `2E tipo 06 d0..d5 chk`, big-endian, `chk = (soma(tipo..d5) & 0xFF) ^ 0xFF`, tipos 0x33/0x34/0x35
  (`NwdTripFrame.java:36-59`; origem estática em `docs/research/NWD_TRIPINFO_RE.md`). A NWD imprime o hex de **todo** quadro da
  caixa em `DataHandler.distribution` (`CanLog.print`) só com `canapp_debug=1` lido no `init` do processo.
- **C (código):** valores inválidos pela regra da NWD: consumo/10 > 300; 0x33: autonomia > 2000 e distância > 6000; 0x34/0x35:
  velocidade média > 250 e distância > 9999 (`NwdTripFrame.java:57-58`). Consumo 0 = sem valor (`RaiseTrip.java:163`).
- **N:** a caixa Raise do 308 envia esses quadros espontaneamente? Só sob pedido (tela de viagem da NWD aberta)? O consumo é
  L/100 km ou km/L? Distância/autonomia/velocidade são km e km/h? Tudo isso só a captura responde.
- Os quadros são da caixa CAN **Raise via UART** para a NWD. **Não** são IDs CAN PSA brutos; nada aqui decodifica CAN do carro.

## Fluxo

1. **Capturar** (campo, central sem internet, ver runbook): `canapp_debug=1` → reiniciar → gravar o logcat **no PC** em segundo
   plano com **hora**: `adb logcat -v time > diagnostics/session_<data>_raise/logcat.txt` (ou `-v threadtime`). Sem hora
   (`-v brief`, o formato de `NwdTripLog.java:36`) não há correlação temporal: a ferramenta recusa correlacionar e avisa.
   Duas rodadas: (1) sem abrir a tela de viagem da NWD; (2) com ela aberta. Depois `settings delete system canapp_debug`.
2. **Anotar o painel** no mesmo minuto em que os valores estão **parados** (carro parado ou valor estável; o painel muda
   devagar, o quadro chega a cada poucos segundos). Anotar com a resolução que o painel mostra (`5,2`, não `5`): a tolerância do
   ajuste é a meia resolução do que foi escrito. Pelo menos **2 leituras com valores diferentes** por campo (ex.: Trip A 125 e,
   depois de rodar, 126 km). Anotar também a tela da NWD (origem `tela NWD`): ajuda a separar erro de decodificação de erro de
   unidade, mas **não** confirma unidade física.
3. **Rodar:**

   ```
   python -m toolkit raise-correlate logcat.txt --annotations painel.csv [--offset SEG] [--window SEG] [--year AAAA]
   ```

   Saída em `diagnostics/raise_correlate/<nome>/raise_correlate.{md,json}` (pasta ignorada pelo Git; o guarda de saída recusa
   dispositivos, `..`, links para fora e a própria entrada). `--json` imprime o JSON no stdout. O relógio da central sem rede pode
   estar errado: se o relatório mostrar "sem quadro em ±15 s", ajuste `--offset` (segundos somados à hora do painel).
4. **Ler o relatório** (abaixo) e, se o grau permitir, aplicar os critérios de promoção.

### Modelo de planilha (CSV, `;` ou `,`; `#` = comentário; JSON equivalente: lista ou `{"anotacoes": [...]}`)

```
timestamp,campo,valor,unidade,origem,nota
2026-12-05 14:00:10,Trip A distância,125,km,painel,parado
2026-12-05 14:00:10,Trip A consumo médio,"5,2",L/100km,painel,
2026-12-05 14:00:10,Trip A velocidade média,17,km/h,painel,
2026-12-05 14:00:10,Trip B distância,1444,km,painel,
2026-12-05 14:00:10,Autonomia,125,km,painel,
2026-12-05 14:00:10,Hodômetro,127324,km,painel,sem slot nos quadros: só para registro
2026-12-05 14:00:10,Trip A distância,125,km,tela NWD,
```

- `campo`: texto livre reconhecido por palavras (`Trip A|B` + `distância|km`, `consumo|média`, `velocidade`; `Autonomia`;
  `Consumo instantâneo`; `Hodômetro`). Exploratório: `0x34.third` (ou `0x33 oil`…) testa um slot explícito. Campo não
  reconhecido vira "não verificado" com o motivo.
- `valor`: aceita `5,2`, `5.2`, `127.324`. `unidade` é **obrigatória para consumo** (`L/100km` ou `km/L`): sem ela o consumo não
  passa de provável.
- `origem`: `painel` (instrumentos do carro) é a única que confirma; `tela NWD`/`outro` só prova paridade de decodificação.
- `timestamp`: `AAAA-MM-DD hh:mm:ss`, `MM-DD hh:mm:ss`, `hh:mm:ss` (usa o dia do log). Notas e origens passam por sanitização.

## O que a ferramenta faz

- **Extração:** porte fiel de `NwdTripFrame.fromLog/parse` (marcador `distribution--`, `------`, `DataHandler.java`, exatamente 20
  hex, `2E`, tipo 33–35, tamanho 6, checksum). Aceita `-v time`, `-v threadtime`, `-v year` e `-v brief` (sem hora), UTF-8 e
  UTF-16 (PowerShell 5). Rejeições são contadas por motivo: `checksum`, `truncado`, `longo`, `hex_invalido`, `outro_quadro`
  (outros quadros CAN que a NWD também imprime: normal), `outro_comprimento`.
- **Duplicata:** mesma hora + tipo + hex (captura sobreposta) é removida e contada. Mesmo estado em horas diferentes é o caso
  normal e é só contado.
- **Perda de sequência:** o quadro **não tem contador**. A ferramenta infere por lacunas de tempo por tipo (> 5× a mediana e
  ≥ 10 s) e por linhas `chatty` do logd (`expire N lines`), que elidem linhas do buffer e não indicam falha da caixa.
- **Sentinelas:** `0xFFFF` e valores acima da regra da NWD são contados por slot; amostra em `0xFFFF` ou consumo 0 é excluída do
  ajuste com o motivo.
- **Ajuste por campo** (mapa fixo campo→slot; sem busca cega em todos os slots): `valor = u16 × k` com k ∈ {1, 0.1, 0.5, 0.01,
  0.05, 0.2, 0.25, 2, 10, 0.001}, big-endian e little-endian; para consumo também `valor = 100/(u16 × k)` (distingue L/100 km
  de km/L, o `Unit` de `RaiseTrip.java:23`). O quadro mais próximo no tempo dentro de `--window` é o usado.
- **Sanitização:** o relatório e o JSON nunca contêm linhas cruas do log; só hex dos quadros, hora e contadores. MAC, IPv4, SSID e
  telefone (e o que `device.redact` já cobre) são removidos de qualquer texto livre; o caminho de entrada sai só como nome de
  arquivo. Entrada com `SINTÉTICO` no nome ou nas 20 primeiras linhas gera `simulated: true` e faixa SIMULADO.

## Graus (o que o relatório afirma)

| grau | condição (todas) |
|---|---|
| **confirmado** | ≥ 2 amostras `painel` com valores anotados **e** u16 distintos; todas dentro da meia resolução; **uma única** hipótese encaixa; endian = big-endian (o do Java); consumo: unidade do painel informada; sem amostra fora da regra NWD |
| **provável** | encaixa em tudo, mas falta algo acima (1 valor só ou valor constante, empate de hipóteses, só `tela NWD`, melhor ajuste LE, sem unidade no consumo) |
| **não verificado** | nenhuma hipótese encaixa em todas, sem amostra casada, log sem hora, sem quadros, ou campo sem slot (ex.: hodômetro > 65535) |

Cuidado: com poucas amostras alguma escala encaixa por acaso (10 escalas × 2 endians × forma). Por isso o relatório lista
`hipoteses_testadas`, rebaixa empates e exige valores distintos. Um `confirmado` de 2 amostras ainda é a evidência mínima:
prefira 3 ou mais, em tipos de condução diferentes (parado, andando).

## Critérios para promover de EXPERIMENTAL para validado

Hoje (`peugeot_308_t71_ec5_flex_br_2015.json`, `signals.raise_trip.*`): `validated=false` (tudo EXPERIMENTAL) e
`consumption_unit=unknown` (consumo só como valor bruto). A promoção é uma decisão do arquiteto, com o relatório anexado a
`docs/research/` (sanitizado) e a captura classificada **C**:

1. **A caixa envia os quadros** (premissa): há quadros íntegros 0x33/0x34/0x35 no log, sem a tela de viagem aberta **ou** com ela
   aberta; registrar qual rodada (se só a 2ª, a caixa responde a pedido e o Shell não pode contar com envio espontâneo).
2. **Distância (Trip A/B), autonomia e velocidade média** viram "validados" só com **confirmado** no relatório, em **duas
   sessões** (ou ≥ 3 amostras distintas na mesma), escala e endian iguais às do Java (k=1, BE). Escala diferente (ex.: ×0.1) não
   promove: exige mudança do decodificador (`NwdTripFrame`) e novo teste antes.
3. **Consumo:** `consumption_unit` = `l100` ou `kmpl` só quando `trip_a_consumo`/`trip_b_consumo`/`consumo_instantaneo`
   estiver **confirmado** com unidade do painel informada; a unidade do quadro vem de `unidade_do_quadro` (forma `linear` = mesma
   unidade do painel; `reciproca` = a outra). Escala diferente de 0.1 (o `/10` do Java) pede revisão do decodificador.
4. **Dado de cada campo é independente:** o perfil tem um único `validated`; promover o conjunto só quando **todos** os campos
   exibidos tiverem grau confirmado, ou propor flag por campo (decisão do arquiteto, abaixo).
5. **Não promovem:** hodômetro (sem slot), campo `provável`/`não verificado`, qualquer evidência `simulated: true`, amostras só
   da tela da NWD, ajuste LE.
6. Depois de promover: registrar em `docs/STATE_MATRIX.md` (fora deste entregável), manter a faixa EXPERIMENTAL até o
   Shell exibir o valor igual ao painel numa volta real, e repetir a conferência em outro dia.

## Limites e riscos

- Unidades e disponibilidade reais **seguem não confirmadas** até esta captura; a ferramenta é preparação, não evidência.
- Nenhum log real com quadros Raise existe hoje em `diagnostics/` (a captura de 2026-11-29 ligou `canapp_debug` com o processo
  já iniciado). Os testes usam apenas fixtures **SINTÉTICAS** (`tests/fixtures/raise/raise_SINTETICO_*`).
- O painel pode **truncar** em vez de arredondar (ex.: real 125,9 mostrado 125): com k=1 a tolerância de ±0,5 pode reprovar um ajuste
  correto; se um campo falhar por ~1 unidade, comparar com a tendência (sempre abaixo) antes de descartar a hipótese.
- `isAutoUpload` da NWD é true por padrão: capturar sem internet e apagar o log gerado pela NWD depois.

## Resultado de campo — 2026-12-06 10:33 (carro parado, motor ligado, `canapp_debug=1`)
Linha no logcat (`-v time`): `D/CAN (<pid de com.nwd.can.setting>): SourceFile--distribution--1------FD<len><tipo><6 bytes><cksum>`.
Pedido do host ao abrir a tela de viagem: `nwdapp_UartCommunication: FD048F33C6 / FD048F34C7 / FD048F35C8` (+ `FD048F38CB`).
O 0x34 também chega **sem pedido** quando o valor muda (10:33:23 e 10:33:25, antes do pedido de 10:33:32).

| Painel (usuário) | Quadro | Bruto | Decodificação | Grau |
|---|---|---|---|---|
| Autonomia 140 km | 0x33 u16[1] | 140 | km | confirmado (1 amostra) |
| Consumo instantâneo "--" | 0x33 u16[0] | 0xFFFF | inválido | confirmado (sentinela) |
| Distância "--" | 0x33 u16[2] | 0x1999 (6553) | inválido | provável (sentinela) |
| Trip A 61 km | 0x34 u16[2] | 61 | km | confirmado |
| Trip A 10,3 km/L | 0x34 u16[0] | 97 → 98 | **km/L = 1000 / bruto** (bruto = L/100 km × 10) | confirmado (2 valores) |
| Trip A 52 → **49 km/h** (releitura do usuário) | 0x34 u16[1] | 50 | km/h (média cai com o carro parado) | provável (diferença de 1 km/h no tempo) |
| Trip B 1521 km | 0x35 u16[2] | 1521 | km | confirmado |
| Trip B 6,2 km/L | 0x35 u16[0] | 161 | 1000/161 = 6,21 km/L | confirmado |
| Trip B 21 km/h | 0x35 u16[1] | 21 | km/h | confirmado |

- Big-endian, 3 × u16 por quadro. Hodômetro não está nestes quadros.
- **Correção histórica:** os consumos de 2026-12-04 (Trip A 5,2 / Trip B 6,0) eram **km/L**, não L/100 km.
- Lacuna da ferramenta (Tipo A): `raise-correlate` não reconhece o formato `SourceFile--distribution`; adaptar o parser e reprocessar `diagnostics/session_20261206_101445/raise_logcat.txt` (fora do Git).
- Caminho para o app (a decidir em ADR): os quadros só saem do processo `com.nwd.can.setting` pelo log com `canapp_debug=1`, que faz a NWD gravar log no armazenamento. A chave foi **apagada** às 10:35 e a central reiniciada.
