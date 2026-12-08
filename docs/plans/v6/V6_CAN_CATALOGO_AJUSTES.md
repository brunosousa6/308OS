# V6 · C3 — Catálogo de funções de ajuste CAN/NWD (somente leitura, análise estática)

Data: 2026-12-08. Agente: research-assistant. Offline: sem ADB, sem UART, sem rede, sem firmware baixado.

**Status declarados (topo obrigatório):**
- **tx5 (consulta ativa 0x33/0x34/0x35): PROPOSTA / PROIBIDO no app.** ADR-018 "PROPOSTA — não aprovada" (`docs/decisions/ADR-018-consulta-ativa-tripinfo-proposta.md:3`). Não há `transact(5)` no código; `NwdTxGuard.isAllowed(5)` = `false`.
- **ADR-018 (inteira): PROPOSTA / PROIBIDO no app** até autorização explícita do usuário (`ADR-018...:12`).
- **NwdTxGuard allowlist = {11, 12, 17, 18, 27, 28}** (`android/app/src/main/java/br/os308/shell/vehicle/NwdTxGuard.java:33-36`). Tudo o mais é recusado antes de qualquer `transact`.
- **Status C3 = BLOQUEADO_DECISAO** (informado pelo solicitante). **Não localizado nos documentos do repo** (busca por `BLOQUEADO_DECISAO` sem resultado em `docs/`). Tratado como dado do solicitante, não verificado.
- **Lacuna da spec:** `docs/308OS_V6_ESTEIRA_CLAUDE_2026-12-08/308OS_V6_ESTEIRA_CLAUDE_2026-12-08/06_CAN_TRIP_AJUSTES.md` retornou apenas 2 linhas úteis na leitura; a seção C3 completa não pôde ser conferida. Este catálogo se apoia nas fontes listadas abaixo.

**Classificação:** C = confirmado (código ou captura real citada) · P = provável · N = não verificado.
**Pacote NWD de referência:** `com.nwd.can.setting`, `versionName v.26.01.27A_3.0[2600]`, APK `carconfig` sha256 `351d63fc...bfc3` (`NWD_CANSETTING_RE_2.md` §0). APK de `system/app` (sha256 `a7f72eb8...`) **não analisado**. Firmware de referência: `K2001N_LTDZ_S212101.20230220.092923` (CLAUDE.md).

**Aviso geral:** "a UI mostra o ajuste" não significa "o carro aplicou". Todo efeito no veículo abaixo está **N (não verificado)**, salvo indicação de captura.

## Catálogo

| Função | Evidência estática (arquivo:seção) | Leitura/Escrita | Rota | Pacote/versão NWD | Risco | Confirmação/retorno conhecido | Dependência de autorização |
|---|---|---|---|---|---|---|---|
| Hora e data da central | `core/NativeSettings.java:39-42` (entry CLOCK: abre `DATE_SETTINGS` do Android) | Não é CAN. App só abre tela; escrita feita pelo Android (N) | NativeSettings | Não se aplica à NWD | Baixo para abrir; alterar hora = ajuste de sistema | N: não há relação documentada com o visor do carro | Abrir tela: nenhuma. Qualquer alteração de sistema: proibida na fase offline (CLAUDE.md regra 2) |
| Brilho, desligar tela, áudio e volante da central NWD | `core/NativeSettings.java:47-51` (entry HEADUNIT; "NÃO é o menu do carro") | Não documentado. App só abre `car_setting` (UI de terceiros) | NativeSettings | `car_setting` (versão N) | Médio (UI de outro app pode gravar config da central) | N | Abrir: nenhuma. Escrita via app: não documentada, exige ADR |
| Menu do carro (abas Viagem, Central, Velocidade) | `core/NativeSettings.java:43-46` (CAR); `NWD_CANSETTING_RE_2.md` §1.1, §1.3 | Abrir = nenhuma escrita. Aba Viagem dispara leitura por consulta (ver próxima linha) | NativeSettings → `com.nwd.can.setting.ui.MainActivity` (sem deep link de aba) | v.26.01.27A_3.0[2600] | Médio (UI NWD toma o foco) | C no código: `MainActivity` abre `SettingFragment` (`RE_2` §1.3); aba padrão N (P) | Abrir: nenhuma. Interação na aba Viagem: ver linha seguinte |
| Viagem: pedido de dados 0x33/0x34/0x35 (unidade de consumo, autonomia, velocidade média, distância) | `RE_2` §1.1: `TripFragment.java:4750-4756` → `CanSettingController.java:134-146,187` → `CanManager.java:328-331` → `CanProtocalUtil.java:560-567` (0x8F) e `:108-123,815-870` (resposta) | **Leitura de dados**, mas o pedido é **TX na UART** (escrita física à caixa; `ADR-018` §0) | UI NWD → CanSettingController → CanManager → Raise | v.26.01.27A_3.0[2600] | Alto (TX indireto; ADR-004) | C: três TX de pedido 0x8F (tipos 0x33, 0x34, 0x35) em `raise_logcat.txt:16339-16341` (2026-12-06), com respostas em `:16343,16347,16356`. Efeito no painel: N | Automação: proibida (tx5 PROIBIDO no app; ADR-018). Disparo pela UI do usuário: P, sem ADR |
| Unidade do consumo (L/100 km, km/L etc.) | `RE_2` §4 (`consumption_unit = 'UNKNOWN'`); `CanProtocalUtil.java:821-866` (limites) | Leitura | Resposta 0x33/0x34 → `responseTripInfo` → UI | v.26.01.27A_3.0[2600] | Baixo | **N**: unidade não verificada (declarado no próprio RE_2) | Nenhuma para leitura. Escrita de unidade: **não documentada**, proibida |
| Iluminação / luzes (configuração) | `ADR-018-...md` §3: recusa explícita de "tipos de configuração/escrita de ajuste (ex.: luzes, travas)" | Escrita (classificada como recusada) | **NÃO DOCUMENTADO** | N/A | Alto | N: nenhum quadro de luz em captura citada | Proibido; ADR própria obrigatória (ADR-004) |
| Travas e portas (0x38) | `NwdTxGuard.java:30-31` (tx 11/12 add/removeDoorCallBack, só leitura); `ADR-018...md` §3 (0x38 recusado); `RE_2` §1.2 (pedido 0x38 isolado, `raise_logcat.txt:16705`) | Callback = leitura (tx 11/12). Pedido 0x38 = TX à caixa (efeito N) | NwdTxGuard (tx 11/12); pedido 0x38 pela UI NWD | v.26.01.27A_3.0[2600] | Médio (informativo; `ADR-007` diz que broadcasts são forjáveis) | C: quadro de portas recebido via callback (`NwdTxGuard.java:27-29`, ADR-007); efeito físico N | Leitura: ADR-007 aceito (validação física pendente). Pedido 0x38: proibido |
| Inscrição em callback CarInfo (viagem tipada) | `NwdTxGuard.java:19-24` (tx 17, 18, 27, 28) | Leitura (inscrição, sem escrita) | CanManager ↔ serviço NWD (AIDL) | v.26.01.27A_3.0[2600] | Baixo | C no código; efeito no dado: N | ADR-006 aceito; ativação física condicionada ao gate D5 |
| Abrir tela de viagem por `FragmentActivity` (`fragmentclass=TripFragment`) | `NWD_CANSETTING_RE_2.md` §1.3 (`ui.FragmentActivity`, exportado) | Indireto: dispara `queryInfo(3)` → TX 0x8F (escrita à caixa) | Intent externo → FragmentActivity → TripFragment | v.26.01.27A_3.0[2600] | Alto (tira foco do Shell; ADR-018 §2 descarta) | C no código; **não executado** (RE_2 §1.3) | Rota descartada em ADR-018 §2; uso exige ADR (ADR-004) |
| Consulta ativa tx5 (3 consultas 0x33–0x35) | `ADR-018...md` §3 e §0; `NwdTxGuard.java:33-36` (5 ausente) | Escrita na UART (ADR-018 §0) | Guarda própria proposta `NwdQueryGuard` (inexistente no código) | N/A | Alto | P: ensaio físico previsto com 1 quadro (ADR-018, "Ensaio físico") | **PROPOSTA / PROIBIDO**: autorização explícita do usuário em ADR-018 |
| Idioma do sistema/NWD | Nenhuma ocorrência em `docs/research/` nem em `ADR-*` para idioma (busca N) | N/A | N/A | N/A | N/A | **NÃO ENCONTRADO nos documentos** | Não aplicável até haver evidência |
| Volume NWD (áudio) | Nenhuma ocorrência de volume de config CAN nas fontes pedidas. Há `audio/AudioPolicy.java` e `media/NwdMediaControl.java` no app (não auditados aqui) | N (não verificado) | N (não verificado) | N/A | N | N | Fora do escopo desta leitura; auditoria própria necessária |

## Lacunas e escalonamentos

- **Ajustes de hora, unidade, iluminação, idioma e volume como escrita CAN:** não há protocolo documentado nas fontes. Não inventar quadros (regra 4). Só consta a recusa genérica de "escrita de ajuste" em ADR-018 §3.
- **Pacotes além do `com.nwd.can.setting`:** não avaliados. `CanAllInOne.apk` do `system/app` tem outro hash e não foi analisado (`RE_2` §0).
- **Efeito real de qualquer item:** todos N. Captura mostra TX e RX na UART, não a aplicação no carro.
- **Escalonar ao arquiteto:** (1) decidir se C3 segue BLOQUEADO_DECISAO; (2) confirmar que o pedido 0x8F pela UI conta como escrita para ADR-004; (3) abrir ADR própria se qualquer função de escrita for desejada.
- **Escalonar ao firmware-engineer:** unidade do consumo, mapeamento 0x33–0x35 e efeito de 0x38 (todos N).

## Não feito nesta tarefa

- Nenhum comando de ADB, UART, flash ou escrita foi executado.
- Nenhum firmware, APK ou dump foi baixado ou aberto na íntegra.
- Nenhum byte de envio foi produzido; referências a quadros são apenas as capturas citadas por linha de log.
