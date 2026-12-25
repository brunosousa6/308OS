# Causas-raiz das falhas de campo (central Peugeot 308, Android 7.1, NWD)

Escopo: entradas do Diário de 2026-12-01 a 2026-12-05 do `STATUS.md`, `SESSION_HANDOFF.md`, `docs/research/NWD_BT_SPP_OBD.md` e os diagnósticos fora do Git `session_20261204_field040`, `session_20261205_field050`, `session_20261205_field050b`. MACs, telefones e SSIDs substituídos por `<MAC>`/`<TEL>`/`<IP>`. Classificação: **confirmado** (log ou medição reproduzível), **provável** (um caso ou inferência forte), **não verificado**.

Cronologia do log: os horários são do próprio logcat (`MM-DD HH:MM:SS`).

---

## 1. Bluetooth/GOC: vaga SPP presa ("all clients are connected")

**Evidência**
- `field050/logcat_full.log`, 2026-12-05 09:47:34 a 10:44:06: 301 ocorrências de `nwdbt: on_spp_socket_connected error: spp_socket error:all clients are connected`.
- Causa de início (STATUS.md, entrada 10:10–10:45, ~linha 118): 10:06:02 ACC acorda (`mcu_state` 0→1) → 10:06:05 GOC reinicia → 10:06:10 app conecta → `connect_spp error: sppAppInst == NULL` (SPP só pronto 10:06:13) → daí em diante `all clients are connected`.
- `field050b/logcat_full.log`, 2026-12-05 14:42:32 a 15:04:34: 41 ocorrências, depois do crash (item 2).
- STATUS.md ~linha 118: fechamento limpo (`ObdReleaseReceiver`) **não** devolve a vaga (refutado 10:21).

**Hipótese**
- Confirmado: a vaga só volta com ciclo de ignição/BT; o app sozinho não a libera.
- Provável: o app conecta enquanto o SPP da GOC ainda não está pronto após o acordar (corrida).

**Experimento de campo**
- Com o carro parado, desligar e ligar a ignição, conferir no `308os.obd` estado "standby"/"waiting_goc" e ausência de `all clients` no logcat.
- Repetir 5 acordadas: contar aparições de `sppAppInst == NULL` e de `all clients`.

**Correção**
- Feito (0.5.1, vc 14): `GocSppGate` fecha com `mcu_state`≠1 e espera 20 s após acordar. Detector de vaga presa confirmado em campo às 10:43:36 (mensagem + backoff 30 s), STATUS.md ~linha 118.
- Pendente: validar a 0.5.1 em ciclos de ignição reais.

---

## 2. Crash nativo `gocsdk_xr829` durante ligação HFP com SPP aberto

**Evidência**
- `field050b/logcat_full.log` 2026-12-05 14:41:13.171: `handleHfPrim HF Link status: LINK_STATUS_CONNECTED`, depois `+CIEV: 2,2` e `AT+CLCC`.
- Mesmo log, 14:41:13.323: `F/libc Fatal signal 11 (SIGSEGV), code 1, fault addr 0x0 in tid 17648 (spp_socket_thre)`.
- `field050b/tombstone_04_gocsdk.txt`: `signal 11 (SIGSEGV), code 1 (SEGV_MAPERR), fault addr 0x0`; frames `#00 strlen+173` e `#01 __strlen_chk+4` em `libc.so`; processo `/system/bin/gocsdk_xr829`.
- Reinício do daemon e prontidão 8 s depois (STATUS.md, entrada 14:30–14:50, ~linha 109).

**Hipótese**
- Confirmado: SIGSEGV em `strlen(NULL)` na thread `spp_socket_thre` no instante da ligação HFP, com o SPP do OBD aberto.
- Provável (STATUS.md classifica assim): crash é da NWD, disparado pela combinação HFP + SPP ativos. Ocorrência única (1x) em campo; não reproduzido.

**Evidência de campo 2026-12-06 10:56-11:00 (reproduzido)**
- Durante chamadas telefônicas (HFP pela GOC da NWD) com o OBD (ELM327 por SPP da GOC) aberto, o `gocsdk_xr829` caiu 4 vezes em 4 min (SIGSEGV `strlen(NULL)`, mesma assinatura de 12-05 14:41; a de 11:00 na thread `spp_socket_thread`). Hipótese forte (provável, não verificada por experimento controlado): SPP aberto + HFP ativo derruba a GOC. Deixa de ser ocorrência única.

**Mitigação 0.5.6 (nosso lado, sem mexer na NWD)**
- Com chamada ativa (Settings.System `key_bt_state` 3/4/5, a mesma fonte do cartão "Em chamada" e do `btInCall`) o provedor OBD LIBERA o socket SPP: fecha de forma limpa, sem escrever no ELM, e não abre nem consulta. Nunca toca a chamada.
- Fim da chamada: reabre só após 10 s de assentamento (prazo em `ObdLink`, somado aos existentes: GocSppGate, graça pós-Broken pipe; vale o maior). Chamada que começa no meio de uma passada ou de um reinit interrompe as escritas seguintes.
- Chave em Ajustes "Pausar OBD durante chamadas" (padrão ligada, pref `obd_pause_on_call`). Logs `308os.obd`: "chamada ativa: OBD liberado" / "chamada encerrada: reabrindo em 10 s".
- Risco residual: o ATZ de um reinit já em curso quando a chamada começa termina antes de a liberação ocorrer (poucos segundos); `key_bt_state` precisa refletir a chamada antes do HFP conectar (a confirmar em campo: ver se o crash some).

**Atualização 2026-12-25**
- A chave estava desligada na central (`obd_pause_on_call=false`, prefs de 10/12, 22/12 e 23/12), então a mitigação não agia. Em 14/12 houve duas quedas na mesma chamada: 127 ms depois de `key_bt_state=5`, e 4 s depois de o OBD reconectar com a chamada em curso (`session_20261214_vc49/logcat_fim.txt`).
- A chave foi removida: a pausa vale sempre para OBD Bluetooth. Eficácia ainda não verificada em campo.
- **Causa fechada:** não é `strlen(NULL)`, é `strlen((char *) 2)`, por um formato inválido no log do daemon (`talking(%), skip obd data %s`). A pausa por `key_bt_state` chega 126 a 315 ms atrasada na chamada feita; `CallLogWatch` antecipa. Detalhe em `BT_CHAMADA_OBD_20261225.md`.

**Experimento de campo**
- Com o OBD conectado, fazer 5 ligações (recebida e originada) e contar `Fatal signal 11` em `logcat` por `spp_socket_thre`.
- Repetir com o OBD desconectado (mesmas 5 ligações): se zero crashes, a combinação é confirmada.

**Correção**
- Pendente na NWD (binário de terceiros; sem patch proposto).
- Mitigação do nosso lado: graça de 15 s após `Broken pipe` (0.5.2-alpha vc 15, **não instalada**, SESSION_HANDOFF.md linha 10) e reinit do ELM sem penalizar o PID.

---

## 3. Broken pipe no socket/SPP

**Evidência**
- `field050b/logcat_full.log`: `W/SocketClient write error (Broken pipe)` em 2026-12-04 17:21:49 e 17:33:08 (PID 2009); `W/308os.obd transport_error detail=falha de escrita` em 2026-12-05 14:31:57 e 14:41:15 (PID 6732).
- Contagens: 4 em `field050b`, 2 em `field050`, 23 em `field040/logcat_full_2.txt`.
- O erro do app em 14:41:15 aparece logo após o SIGSEGV de 14:41:13 (item 2).

**Hipótese**
- Confirmado: o app vê escrita falhar quando o daemon NWD cai.
- Provável: o `Broken pipe` é consequência do crash (item 2), não causa independente.

**Experimento de campo**
- Ao ver `Broken pipe`, registrar se há `Fatal signal` no mesmo segundo. Se não houver, o `Broken pipe` tem outra origem (não verificado).

**Correção**
- Feito (0.5.2, não instalada): graça de 15 s após `Broken pipe`.
- Pendente: validar em campo.

---

## 4. ELM327 (OBD por Bluetooth): NO DATA, timeouts e PIDs que nunca respondem

**Evidência**
- `field040/logcat_full_3.txt`, 2026-12-04 18:24–18:27: linhas `308os.obdraw: <PID> NO DATA <ms>ms 'NO DATA\r\r>'` para 010C, 010D, 010F, 0104, 0105, 0110, 012F, 0142, 0146.
- Volume: 1124 linhas para 0110, 1115 para 012F, 1112 para 0142, 1108 para 0146 (field040, todos os arquivos).
- Resposta válida (`41xx`) para 0110, 012F, 0142 ou 0146: **0 linhas**. Linhas `OTHER` e `TIMEOUT 2000ms` existem para esses PIDs (ex.: 0146 `OTHER` com payload `618EFF`, não é resposta 41 46): natureza não verificada.
- `field050b/logcat_full.log`: 547 linhas `NO DATA`; `TIMEOUT 2000ms` em 14:41:11 e 14:41:13 (antes e depois do crash do item 2).
- Latência medida por mim (field040, `obdraw` com `ms`, n=12577, inclui TIMEOUT/OTHER): média 319 ms, p90 414 ms. O STATUS.md (2026-12-04) cita ~420 ms/p90 ~580 ms com ATAT0+ATST7D. **Não conciliado**: a diferença pode ser do filtro (inclusão de TIMEOUT/OTHER) ou de outra sessão.
- STATUS.md, entrada 2026-12-05 10:10 (linha 124): ~420 ms/PID (p90 ~580), NO DATA ~25% intermitente.

**Hipótese**
- Confirmado: 0110, 012F, 0142 e 0146 não têm resposta válida no 308 neste adaptador/ECU (4 PIDs, 0 respostas válidas em ~4500 tentativas).
- Provável: após cada reinit o ELM responde 30–60 s e volta a NO DATA (STATUS.md linha 110, padrão observado, não verificado de forma formal).
- Não verificado: se a latência é do adaptador BT, do protocolo ou do app.

**Experimento de campo**
- Com motor ligado, rodar 100 consultas de 010C e 0110 no mesmo ciclo; comparar respostas e latência. Se 010C responde e 0110 não, é o PID (não o link).
- Contar `NO DATA` por minuto antes e depois de um reinit `ATZ`.
- Medir latência com o logger fora do app (ELM direto no terminal BT) para separar app de link.

**Correção**
- Feito (commits **bdd5dd6** e **de3bb07**): máquina de estados GOC/ELM (ObdLink, TimedConnect single-flight, CONNECTED só com adaptador verificado, ElmSession com parser incremental e ressincronização por drenagem, deadline por passada, ObdPidMetrics).
- Feito (de3bb07): BLOCKED sai por quarentena monotônica (30 s dobrando até 10 min, só com a pendente de volta); reabertura 15/30/60 s; sem fallback inseguro após timeout/EOF; EOF = PEER_CLOSED; timeout sem envio não penaliza PID.
- Feito (2026-12-01, SESSION_HANDOFF.md linha 57): remoção dos PIDs que nunca respondem do ciclo.
- Feito (0.5.1/0.5.2): `UNABLE TO CONNECT` (status `no_ecu`) conta como passada sem dado e dispara reinit (STATUS.md linha 108; 0.5.2 não instalada).
- Pendente: revisão final dos commits **bdd5dd6** e **de3bb07** em campo com o carro.

---

## 5. Android Auto: sessão antiga e handshake de ~50–55 s ("Invalid cleartext header")

**Evidência**
- `field050/logcat_full.log`: 8 ocorrências de `OPENHU: java.io.IOException: Invalid cleartext handshake header`, entre 2026-12-05 10:25:30 e 10:43:54 (quatro delas em 10:43:33–10:43:54).
- `field040/logcat_full_3.txt`: 10 ocorrências em 2026-12-04.
- STATUS.md, entrada 10:10–10:45 (linha 119): recuperação após reinstalação ≈55 s (4 handshakes, 6,5 MB de bytes velhos drenados); reinstalação mata o processo sem ByeBye.
- SESSION_HANDOFF.md linha 38: reiniciar o app no meio da sessão AA faz o telefone despejar vídeo velho e o handshake levar ~50 s.

**Hipótese**
- Confirmado: o telefone envia vídeo da sessão anterior antes do handshake novo, e o app descarta até o handshake certo (dados velhos na fila).
- Provável: o encerramento sem ByeBye deixa a sessão do telefone aberta; o drain atual não cobre o volume acumulado.

**Experimento de campo**
- Com o AA conectado, forçar fechamento (kill do `:aa`) e medir o tempo até primeiro frame válido, em 3 repetições. Esperado: ~55 s sem ByeBye.
- Repetir com ByeBye antes do kill (ou drain maior): medir se o tempo cai.

**Correção**
- Feito (0.4.x/0.5.0): ByeBye + drain estendido (STATUS.md linha 127).
- Pendente: medir o tempo com 0.5.2 em campo; avaliar drain maior (SESSION_HANDOFF.md linha 38).

**Botões do Android sobre a projeção**
- Evidência: observação visual, STATUS.md entrada 14:30–14:50 (linha 112): botões voltar/início/recentes pequenos no canto superior esquerdo sobre o AA. Não há log que a registre.
- Hipótese: a barra do Android não está escondida durante a projeção (imersão incompleta). Provável, não verificado.
- Experimento: captura de tela com o AA em tela cheia (`screencap`) e teste de imersão com `systemUiVisibility` na tela Auto.
- Correção: pendente; "conferir imersão" está na lista do SESSION_HANDOFF.md linha 12.

---

## 6. CAN/Raise: captura dos quadros 0x33–0x35 não feita

**Evidência**
- STATUS.md, entrada 14:30–14:50 (linha 120): "Raise 0x33–0x35" não feito (usuário dirigindo); próximo passo com carro parado.
- SESSION_HANDOFF.md linha 37: captura não feita porque a central usa o mesmo Wi-Fi do ADB; pedir ao usuário para desligar os dados móveis do celular-roteador antes de `canapp_debug`.
- Decodificação (fora da janela, 2026-12-02, STATUS.md linha 236): autonomia, instantâneo e Trip A/B chegam nos quadros 0x33/0x34/0x35 em `ttyS4`; formato e checksum confirmados **no código**; se a caixa envia sem a NWD pedir, **não verificado**.

**Hipótese**
- Confirmado: não há captura de 0x33–0x35 no período.
- Não verificado: se a caixa Raise envia os quadros sem pedido da tela da NWD.

**Experimento de campo**
- Com carro parado e dados móveis do celular desligados: `canapp_debug=1`, capturar logcat por 10 min e contar quadros 0x33/0x34/0x35.
- Comparar os valores do painel (hodômetro, autonomia, Trip A/B) com os quadros (STATUS.md linha 141 e SESSION_HANDOFF.md linha 40 têm os valores de referência).

**Correção**
- Pendente: passo 7 do runbook (3f) e `NwdTripFrame` já existe sem ligação à Vehicle API (STATUS.md linha 238).

---

## 7. Áudio: rotas FM e Bluetooth da NWD não mapeadas

**Evidência**
- STATUS.md, entrada 2026-12-05 offline (linha 126): `:audiodsp` ativo só na mídia do AA; "BT/FM: DSP indisponível" na tela Audio Studio.
- STATUS.md, entrada 2026-11-29 (linhas 439 e 454, fora da janela): `mcu_current_source=4` com FM tocando (**confirmado**); título e artista BT via `com.bt.ACTION_AVRCP_MUSIC_ID3`.
- STATUS.md linha 464 (2026-11-29): "Falta validar na central: bits por porta, uid do CanService, título BT, frequência FM, H5".

**Hipótese**
- Confirmado: o DSP próprio não atua em FM nem BT.
- Provável: falta mapear a rota de áudio (fonte → saída) da NWD para FM e BT. Não verificado no período 12-01 a 12-05, pois não há captura de áudio nesses dias.

**Experimento de campo**
- Com fonte FM e depois BT, registrar `mcu_current_source` e o ID de rota (dumpsys audio) em cada troca.
- Comparar a saída do equalizador (ou bypass) com a fonte.

**Correção**
- Pendente: mapear as rotas FM/BT e ligar o DSP a elas. Até lá, a tela informa "DSP indisponível" (honesto, STATUS.md linha 126).

---

## 8. GPS NATIVE THREAD com CPU alto no system_server

**Evidência**
- SESSION_HANDOFF.md linha 86: duas threads `GPS NATIVE THREAD` no `system_server`, ~200% de CPU (HAL de GPS da NWD); o 308 OS usa ~2%.
- STATUS.md 2026-11-29 (linhas 421–423): duas threads, ~200% de CPU; 10 pedidos de GPS ativos, todos da NWD; parar o launcher antigo não baixou a CPU.
- STATUS.md linha 295: `system_server` a 5,4% de CPU com o carro desligado (antes ~200% pelo laço do GPS da NWD).
- Busca nos diagnósticos de 2026-12-04 e 2026-12-05: **0 ocorrências** da string `GPS NATIVE`. Há `nwdapp_SourceMgr: check gps app start` e `com.nwd.gps` (logs de 12-04/12-05), sem medição de CPU.

**Hipótese**
- Provável: o driver GPS da NWD (`zkwAT6558R`, `/dev/ttyS2`, STATUS.md linha 409) roda em laço ocupado. Causa só sugerida pela leitura de código e pela queda de CPU com o carro desligado.
- Não verificado no período 12-01 a 12-05: a CPU atual do `system_server`.

**Experimento de campo**
- Com o carro ligado: `top -n 1 -m 5` ou `dumpsys cpuinfo` com a Localização ligada e desligada (Ajustes do Android). Registrar a diferença.
- Parar o app `com.nwd.gps` (se permitido) e medir a CPU da thread do GPS.

**Correção**
- Pendente: não há patch. Sugestão de teste ao usuário (STATUS.md linha 423): desligar a Localização. Não aplicado.
- Não confundir com o nosso consumo: o 308 OS usa ~2% (SESSION_HANDOFF.md linha 86).

---

## Resumo de correções já feitas (OBD)

| Commit | O que muda |
|---|---|
| bdd5dd6 | Máquina de estados GOC/ELM; CONNECTED só com adaptador verificado; parser incremental; deadline por passada |
| de3bb07 | Quarentena do BLOCKED (30 s dobrando até 10 min); reabertura 15/30/60 s; sem fallback inseguro após timeout/EOF |

Ambos os commits estão em `main`. Não foram validados no carro.

## Lacunas

- Não há captura de áudio nem de 0x33–0x35 em 2026-12-01 a 12-05.
- A latência do ELM (420 ms, p90 580 ms) não foi reproduzida com o mesmo filtro.
- A causa dos quadros `OTHER` nos PIDs 0110/012F/0142/0146 não foi identificada.
