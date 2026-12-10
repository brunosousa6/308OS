# C07 — Trip A/B (Raise 0x33/0x34/0x35): o que está provado, hipóteses e roteiro passivo (2026-12-10)

Escopo: somente leitura, offline, sem TX. Nenhuma ação na central. Testes: `RaiseReplayC07Test` (14), `CanProfileTest` (26, ver C08), mais os já existentes
(`RaiseFdTest`, `RaiseLifecycleTest`, `RaiseTripTest`, `NwdTripFrameCapTest`, `RaiseSentinelV6Test`).

## 1. Fotografia de 10/12: "sem quadro Raise" nos três cards

`RaiseTrip.compute` sem quadro devolve `MISSING`, `value == null`, `display() == "—"`, rótulo `sem quadro Raise`
(`RaiseTrip.java:117,196,208`; `TripAbScreen.refresh` usa só `RaiseTrip`, nunca OBD). **Isso não prova que a caixa não emite.**
A tela só mostra o que o app leu no logcat da NWD. Duas pré-condições do leitor (`NwdTripLog.java:18-20,53`):

| Pré-condição | Como saber, sem agir | Estado em 10/12 |
|---|---|---|
| `READ_LOGS` concedida ao app (`pm grant`) | `checkPermission` no próprio app | não verificado |
| log CAN da NWD (`Settings.System canapp_debug=1`, lido **uma vez** quando o processo de `com.nwd.can.setting` inicia; `NWD_CANSETTING_RE_2.md:76`) | `CanProfile` (C08) mostra o valor LITERAL da chave, somente leitura. **O valor não prova log ativo:** em 29/11 a chave foi ligada com o processo já em execução e não saiu quadro (`RAISE_CAPTURE_ANALYSIS.md:115`) | não verificado; em 06/12 a chave foi **apagada** às 10:35 e a central reiniciada (`RAISE_CAPTURE_ANALYSIS.md:141`); ausente no dump de Settings das 13:27 de 29/11 (`settings_motor.json`), embora a análise registre que foi ligada no mesmo dia |

## 2. Provado (captura real de campo 06/12 + código)

Fonte dos valores: `android/app/src/test/resources/raise/fd_frames_20261206.txt` (21 quadros FD, carro parado, motor ligado, `canapp_debug=1`, sem PII).
O recorte bruto privado (`diagnostics/session_20261206_101445/`, fora do Git) tem mais quadros e outros tipos (0x02, 0x36, 0x38, 0x7D) que **não** foram decodificados nem testados aqui.

| Item | Classe | Evidência |
|---|---|---|
| Formato `FD len tipo 3×u16 ck`, `len` = bytes após o FD, `ck` = soma(len..payload) & 0xFF | confirmado | os 21 quadros fecham (`composicaoExataDaCapturaReal`: `Reject.NONE`, `checksumOk`) |
| Composição da fixture: 17×0x34, 2×0x33, 2×0x35 | confirmado | teste com contagem exata |
| 0x34 chega também sem pedido (ao mudar o valor); 0x33/0x35 aparecem depois do pedido do host ao abrir a tela de viagem (`FD048F33C6/34C7/35C8`) | confirmado (06/12) | `RAISE_CAPTURE_ANALYSIS.md:121-124`; a fixture reproduz a assimetria 17:2:2 |
| Consumo médio A/B = L/100 km × 10 (km/L = 1000/bruto) | confirmado (2 valores no painel) | `RAISE_CAPTURE_ANALYSIS.md:126-136`; teste `unidadeDoConsumoEL100kmEKmPorLEOInverso` |
| Trip A na captura: distância constante 61 km; velocidade média só cai (50→35); consumo médio só sobe (9,7→10,6) | confirmado como fato da série; coerente com marcha lenta | teste `valoresDecodificadosDaCapturaRealSemInventarNada` |
| Trip B: 16,1→16,2 L/100 km, 21 km/h, 1521 km; autonomia 0x33: 140 e 135 km | confirmado (painel casou em 06/12) | idem |
| Duplicado idêntico renova a chegada sem mudar o valor (1 caso na fixture, 0x34 em t=1,6 s e t=9,4 s) | confirmado (comportamento do store) | `replayPeloLeitorAceitaTudoEContaUmDuplicado`, `duplicadoRenovaAChegada...` |
| Quadro com soma errada, truncado, com sobra, nibble solto, não hexadecimal ou tipo fora de 0x33..0x35 nunca entra e nunca apaga/rejuvenece o último bom | confirmado (teste, derivado das 21 linhas reais) | `corrompidoDerivadoDeLinhasReais...`, `quadroCorrompidoNoMeio...` |
| Linha antiga do buffer, sessão antiga do leitor, relógio civil que salta: nunca viram "ao vivo" | confirmado (teste) | `RaiseLifecycleTest` (27 casos) + `sessaoNovaRecusaGravacaoDeLeitorAntigo` |
| Ausência prolongada: LIVE ≤ 60 s → STALE com idade → some após 24 h (`HOLD_FD_MS`); nunca vira "0" | confirmado (teste) | `ausenciaProlongadaVenceDepoisSomeENuncaViraZero` |
| Sem quadro: `—` + `sem quadro Raise` nos 8 itens; OBD vivo não preenche o original; nenhuma leitura do modelo tem origem RAISE | confirmado (teste) | `semQuadroTodosOsOitoItens...`, `obdRealNuncaEntraNoLugarDoOriginal...` |

### Lacunas da captura (não inventadas)

- **Consumo instantâneo (0x33 u16[0]):** as 2 amostras reais são `0xFFFF` (inválido, carro parado). Nunca vimos um valor válido; a unidade segue **não verificada** (a regra L/100 km × 10 só foi provada em 0x34/0x35).
- **Terceiro campo de 0x33:** as 2 amostras são `0x1999`; sentinela **provável** (inferida).
- **Zeragem de viagem (reset do painel):** não há quadro real. O teste usa vetor **SINTÉTICO** rotulado (`zeragemDeViagemSintetica...`); o comportamento do painel/da caixa ao zerar é hipótese.
- **Velocidade média arredondada ou truncada:** não verificado (`RAISE_CAPTURE_ANALYSIS.md:117`).
- **Formato 2E antigo:** sem captura real; segue experimental e separado.

## 3. Hipóteses (nenhuma verificada)

1. **(mais provável para a foto de 10/12)** O app não recebe linhas porque o log da NWD não está ativo (chave `canapp_debug` ausente/0, ou ligada depois do início do processo da NWD) e/ou `READ_LOGS` não está concedida. Sem o log, `CanLog.print` não escreve `distribution--` no logcat, então "sem quadro Raise" é o esperado. *Teste passivo:* ver §4 (ler a chave, não alterá-la).
2. **O OEM só solicita 0x33/0x35 ao abrir a aba Info Car** (código: `queryInfo` → `requestHostSetting(...,51/52/53)`, `NWD_TRIPINFO_RE.md:70`; a fixture tem 17×0x34 contra 2×0x33 e 2×0x35). Se ninguém abre essa aba, 0x33/0x35 podem não existir no barramento ao vivo. Consequência de produto: Trip B pode ficar "restaurado/vencido" por longos períodos sem que haja falha.
3. O 0x34 não periódico sugere emissão por mudança de valor; a taxa real (por quadro) só se mede com captura longa com hora (item 4 do roteiro).
4. Existem quadros além de 0x33..0x35 no mesmo log (0x02, 0x36, 0x38, 0x7D); não há prova de que interfiram.

## 4. Roteiro de captura PASSIVA para a próxima visita (sem TX)

Pré-requisitos fora do escopo de agentes: ligar a central é decisão do usuário. Nada aqui envia comando à caixa.

1. **Antes de qualquer ação**, com o app 308 OS já instalado, abrir a aba "ROM e serviços": a seção "Perfil CAN do Info Car (somente leitura)" mostra a linha `Chave canapp_debug = 1 | 0 | ausente | não lido` e o perfil real. Anotar o valor literal; ele só indica o PEDIDO de log (a NWD lê a chave ao iniciar o processo), não que o log esteja ativo. (`READ_LOGS`: `dumpsys package <pkg>` mostra se está concedida; só leitura.)
2. Se a chave estiver ausente/0, **não ligar sem decisão do usuário**; registrar apenas o valor lido ("sem pedido de log ⇒ sem quadros é o esperado"). Ligar `canapp_debug` exige reinício do processo da NWD e foi tratado como ação supervisionada em 06/12 (`RAISE_CAPTURE_ANALYSIS.md`). Proibido nesta frente: 0x8F, abrir a UART da caixa, UART paralela, broadcast `DEBUG_DOOR`, elevar `canapp_debug` em produção, alterar `com.nwd.can.setting`/`carconfig`.
3. Com o log já ligado pelo usuário (se for o caso): gravar o logcat no PC com hora (`-v time`), **filtrando a tag CAN**, em duas rodadas: (a) sem abrir a tela de viagem da NWD por ≥ 10 min, carro parado; (b) abrindo a aba, mantendo-a aberta 2 min. Contar quadros por tipo e por rodada. Resultado esperado pela hipótese 2: (a) só 0x34 (se mudar), (b) 0x33/0x34/0x35.
4. Anotar com hora o valor do painel (Trip A/B, autonomia) a cada mudança, para casar com `python -m toolkit raise-correlate` (lacuna Tipo A ainda aberta: ele não reconhece o formato `SourceFile--distribution`, `RAISE_CAPTURE_ANALYSIS.md:140`; usar `NwdTripFrame.fromLog` como referência).
5. Para fechar as lacunas: (i) uma leitura com consumo instantâneo válido (carro em movimento, **não** durante teste; passageiro anota); (ii) uma zeragem de Trip por parte do usuário no painel (registrar a hora; sem ela, reset segue hipótese); (iii) uma captura de 30+ min para taxa de 0x34.
6. Apagar/não anexar o log da NWD (`isAutoUpload` verdadeiro por padrão) e manter capturas fora do Git.
