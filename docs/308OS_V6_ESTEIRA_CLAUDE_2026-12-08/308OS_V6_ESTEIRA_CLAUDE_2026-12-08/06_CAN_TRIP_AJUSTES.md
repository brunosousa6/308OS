# C1/C2/C3 | CAN NWD/Raise, Trip A-B e comandos de ajuste

## Arquitetura verificada

O 308OS NÃO lê a rede CAN PSA bruta. Seu caminho de produção é:
`Rede Peugeot -> caixa Raise -> UART /dev/ttyS4 (propriedade do com.nwd.can.setting) -> Binder de CarInfo / broadcasts / logcat CAN -> NwdCanProvider / NwdTripLog -> BoardModel e MyTrip`.

**Não confundir IDs**: um frame `0x305` do PSA-RE representa ângulo do volante numa arquitetura, NÃO código de botão multimídia nem um quadro Raise. A porta UART não pode ter um segundo leitor/escritor competindo com o CanService da NWD.

Interfaces reais:
- Binder `NwdCanBinderLink`: inscrições de leitura via `NwdTxGuard` allowlist `{11,12,17,18,27,28}`, CarInfo e DoorInfo.
- Broadcasts `ACTION_BACKCAR_STATE_CHANGE`, `ILL_STATE_CHANGE`, `ACTION_KEY_VALUE`, portas.
- Logcat `CAN` (quando logs da NWD emitem): tramas Raise `FD 0x33/0x34/0x35`, não CAN PSA bruto.
- OBD ELM separado para RPM, temperatura e outros PIDs.

## C1 — Idade de sinais e CAN/OBD

Problema: CarInfo pode ser uma cópia de cache. Repetir objeto não comprova amostra nova. Velocidade NWD pode refletir GPS interno; nem toda informação é CAN original.

**Implementação preferida: manter e testar `NwdCarMerger` existente**:
- A idade por sinal usa relógio monotônico `SystemClock.elapsedRealtime()` incluindo sono; não usar hora do relógio civil.
- Renovar carimbo só quando a assinatura do grupo de velocidade e a sequência de observações realmente apoiam nova leitura; critérios já presentes não podem ser removidos.
- Limite provisório `SPEED_LIMIT_MS=3000`; **não elevar sem medir**. Ao vencer: buscar OBD `010D` válido e recente; se ambos falham, `UNKNOWN`, sem integrar distância.
- Registrar eventos T0 origem, T1 merge, T2 provider, T3 interface com `CanLatencyProbe`; separar latência de UI de ausência de mensagem na origem.
- Simulação/replay nunca altera a validade de dados reais. Portas sem primeiro callback = desconhecidas; farol ILL não prova farol baixo/alto.
- RPM CAN e temperatura líquida do CarInfo foram observados como ausentes/inválidos; preferir OBD se confiável, sem preencher zero.

**Provas:** quadros idênticos pós-sono, rebind, fora de ordem, mudanças de portas que não refrescam velocidade, constância real da velocidade, fallback de OBD, perda das duas fontes. Criar fixtures a partir dos logs físicos *apenas após sanitização*.

## C2 — Trip A/B, consumo, autonomia e Minha Viagem

A NWD só consulta continuamente? **Não comprovado.** O relatório de engenharia reversa identificou que a UI da NWD envia um trio quando sua aba de viagem abre; há 0x34 esporádico fora de consultas, sem cadência robusta.

Leituras do quadro `FD`:
- `0x34`: Trip A — consumo médio (u16 / 10 em L/100km), velocidade média e distância.
- `0x35`: Trip B — mesmas categorias, confiança geralmente inferior devido a amostra reduzida.
- `0x33`: instantâneo, autonomia e distância; sentinelas (`0xFFFF`, `0x1999`) devem permanecer inválidas.
- Para conversão de consumo em km/L, com `raw` representando `L/100km x 10`, usar `1000/raw` se `raw>0` e unidade validada. Não dividir por zero, não tratar sentinela como valor.
- Exemplo real em documento: `0x34` raw `0x0062=98` => 9,8 L/100km; o painel pode mostrar outra unidade. Não escrever “9,8 km/L”.

**Solução que não precisa TX:** exibir estado `atual/vencido/indisponível`, idade, proveniência e grau (`CONFIRMADO/PROVAVEL/NAO_VERIFICADO`) POR MÉTRICA, não rótulo genérico de Trip. Permitir acesso MANUAL ao painel original NWD via `NativeSettings.CAR`; se o usuário navegar na UI original e isso disparar consultas, o Shell apenas recebe os quadros passivamente.

**Resolução da divergência 92,1 vs 68 km:** medir em um mesmo intervalo físico de viagem:
1. Foto/anotação antes: hodômetro original, Trip A, relógio e estado do app; se houve reset de Trip A, registrar.
2. Iniciar um **novo** MyTrip conhecido; telemetria 1–5 Hz com marcas por origem, não depender de cache.
3. Foto/anotação depois, sem reset intermediário; comparar delta hodômetro original com MyTrip e Trip A; calcular cobertura temporal em que a velocidade foi válida, e distância não integrada por falta de fonte.
4. Separar Trip A **acumulado** do MyTrip **apenas da sessão atual**; não comparar totais com bases diferentes.
5. Critério de confirmação Raise: mínimo de duas amostras distintas sincronizadas por campo, equações e unidades coerentes, usando `RaiseConfidence` e `RAISE_CAPTURE_ANALYSIS`. Sem confirmação, exibir provável.

**Teste de retenção:** simular 20 min de sleep, ausência de 0x34, quadros repetidos, mudança só de temperatura. Não deixar o app “fabricar” consumo instantâneo, velocidade média ou quilômetros.

## C3 — Pesquisa de comandos do carro SEM autorizar escrita

Três superfícies:
1. **Funções Android/NWD não veiculares**, já autorizadas por `NwdMediaGuard`: áudio, fonte 0 Android/BT ou 4 FM, sintonia, ajustes do chip somente com `arm_ctrl_ic==1` e referência persistida. Elas podem causar efeito indireto no MCU da central; exigem guardas e teste de ouvido.
2. **Abrir menu original** via `NativeSettings`: hora do Android, ajustes da central NWD e menu Peugeot. A tela superior pequena do carro não é comprovadamente controlável por essa abertura.
3. **Escrita na caixa Raise / configuração da BSI/ECU / display original**: NÃO implementada nem aprovada. `NwdTxGuard` continua recusar tx 5. `ADR-018` (trio de consulta `0x33–0x35` via pedido 0x8F) continua apenas PROPOSTA; nem essa consulta é liberada.

### Pesquisa prática OFFLINE antes de pedir decisão
- Inventariar **função específica** (ex.: hora do visor superior, unidade consumo, iluminação interna, volume NWD, idioma original).
- Em `com.nwd.can.setting` analisado, correlacionar controles de UI -> `CanSettingController` -> `CanManager` -> protocolo Raise. Registrar versão/hash do APK, método, transação, campo, verificação de faixa, confirmação e reversão.
- Distinguir “a UI da NWD mostra um ajuste” de “o carro aceitou ajuste e houve efeito real”. Não extrapolar a variante Peugeot `no_keep` para a `keep` ativa.
- Produzir `V6_CAN_CATALOGO_AJUSTES.md` com: nome, evidência estática, read/write, rota, pacote NWD, risco, confirmação, retorno, dependência de autorização. Sem executáveis de envio.
- Testes de contrato garantem ausência de `transact(5)` no código e `NwdTxGuard.isAllowed(5)==false`.
- Não gravar testes de emissão de CAN no carro; só codificadores **puros** com fakes, e apenas para exame técnico. Não converter proposta ADR-018 em implementação operacional.

**Qualquer função com efeito em BSI/ECU/freios/airbag/segurança ou comportamento em movimento: fora do escopo.** Não fazer “experimentos” no carro para achar bytes desconhecidos. Não permitir interface genérica de bytes em nenhuma hipótese.

## Riscos de logs NWD
`canapp_debug=1` pode ativar logs detalhados da NWD com retenção e upload próprios (pesquisa em `NWD_CANSETTING_RE_2.md` encontrou domínio externo e HTTP). Não ativar por padrão nem armazenar em Git. Se houver decisão futura de coleta, limitar janela e sanitizar MAC, telefone, VIN, CID, SSID, localização e IP; preservar hash do original local privado.

## Arquivos críticos
`NwdCanProvider`, `NwdCarMerger`, `NwdTripFrame`, `NwdTripLog`, `NwdTripStore`, `RaiseConfidence`, `BoardModel`, `TripRaiseDelta`, `MyTripRecorder`, `HeroProvenance`, `CanLatencyProbe`, `NwdTxGuard`, `NwdMediaGuard`, `NwdCanBinderLink`.

## Fundamentação
- `docs/research/CAN01_MATRIZ_LATENCIA.md`, `NWD_CANSETTING_RE_2.md`, `RAISE_CAPTURE_ANALYSIS.md`, `P2_14_PAINEL_VOLANTE.md`, `P2_15_TX5_ALTERNATIVAS.md`, ADR-004/006/018.
- PSA-RE é referência de arquitetura **não prova da caixa Raise**: https://github.com/prototux/PSA-RE
- Relógio Android: https://developer.android.com/reference/android/os/SystemClock
