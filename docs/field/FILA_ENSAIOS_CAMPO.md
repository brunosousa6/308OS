# FILA_ENSAIOS_CAMPO — fila curta de ensaios na próxima visita (plano; nada foi executado)

> Fase offline: tudo abaixo só vale com "central ligada" e autorização do proprietário. Nenhum ensaio grava partição, usa `remount`, `setprop`, fastboot, OTA ou MCU.
> Comandos na central só por `scripts/lib/Adb308.psm1` (`Invoke-308Shell`, com guarda), `scripts/14_deploy_apk.ps1` (único caminho de `install`) e `scripts/15_field_logger.ps1`. Medições detalhadas (CPU, memória, boot, ACC): `MEDICAO_PROXIMA_VISITA.md`.
> Classes: **[C]** confirmado · **[P]** provável · **[N]** não verificado. Resultado de campo nunca é misturado com simulação/replay.
> Limiares marcados **(proposta)** não vêm do repositório: são do autor deste plano e precisam de validação do arquiteto antes de virar critério.

> **Atualização 2026-12-09 (noite):** a central já está na ROM 0.4-minimo. O proprietário não quer mais instalar APK na central: E-01 e E-05 (instalar/reverter vc34)
> estão **SUSPENSOS**; a próxima entrega de campo é a ROM 0.5 ([roteiro](../../ENTREGA_ROM_05/PLANO_VISITA.md)). O vc34 existe (`PACOTE_APP_VC34.md`), ao contrário do item 1.1 abaixo.

## 0. Ordem e orçamento (≤ 90 min na central)

Prioridade pedida: OBD → Raise → áudio → recuperação. A instalação vem antes por ser pré-requisito do OBD (dono único é código novo); o rollback vem **antes** da recuperação para o app ficar num estado conhecido antes do ensaio mais arriscado.

| Ordem | ID | Ensaio | Min | Acum. | Corte se faltar tempo |
|---|---|---|---|---|---|
| 0 | E-00 | Conexão e pré-leitura comum | 5 | 5 | não cortar |
| 1 | E-01 | Instalar vc34 (eval + launcher) | 6 | 11 | não cortar |
| 2 | E-02 | OBD: dono único e 3 conexões | 30 | 41 | reduz para janelas de 180 s (mín. do `obd_goals`) |
| 3 | E-03 | Raise 0x33/0x34/0x35 (só observação) | 10 | 51 | pode sobrepor E-04a (−10 min) |
| 4 | E-04 | Áudio AA → FM → BT → FM → AA | 20 | 71 | cortar o ciclo para AA → BT → AA |
| 5 | E-05 | Rollback vc34 → vc33 | 7 | 78 | só cortar se o proprietário aceitar vc34 como estado final |
| 6 | E-06 | Recuperação R2: entrada/saída sem escrita (Q1/Q2) | 12 | **90** | **primeiro a cortar** |

Folga: E-03 e o trecho de 10 min tocando do E-04 são ambos passivos e podem rodar juntos (−10 min). Parar tudo ao atingir 90 min.

## 1. Pré-condições gerais (verificar em casa, antes da visita)

1. **APK vc34 não existe hoje [C]:** `android/version.properties` está em `VERSION_CODE=33` e `backups/apk/` termina em `33_*`. Bloqueante de E-01/E-02: a sessão principal gera o vc34 (`assembleEvalDebug` e `assembleLauncherDebug`), arquiva em `backups/apk/34_{eval,launcher}_<sha12>.apk` + `34_SHA256SUMS.txt` e roda `tools/apk_candidate_check.py`. Sem isso, E-01/E-02 não acontecem e a fila começa em E-03.
2. **Rollback disponível [C]:** `backups/apk/33_eval_bd1b8c05b9da.apk` (SHA-256 `bd1b8c05b9dac44bc316df0ace0ffa10c71d302781c2f7fb5433cae41fc100ff`) e `33_launcher_1ab4e749d71c.apk` (SHA-256 `1ab4e749d71c44c0414a81fa86ed1b900198bb8ba1979b9a1e4c715ea03e7fe6`), conferir com `33_SHA256SUMS.txt`. Mesma chave de assinatura (`7b38b249…b681`, padrão do script 14); `-d` só em APK debuggable (`docs/RELEASE.md` §4).
3. **Cópia independente do backup feita antes de qualquer ensaio de recuperação:** `docs/recovery/COPIA_INDEPENDENTE.md` (`scripts/16_backup_copy.ps1 -Verify` rc 0 em duas mídias). Sem isso E-06 não é feito.
4. Notebook com `pwsh` 7, `adb`, `python`; pasta de sessão `diagnostics/session_campo_AAAAMMDD/` (ignorada pelo Git); relógio do PC como referência (carimbar com `Get-Date -Format o`).
5. Segundo adaptador OBD confiável **só se** o proprietário decidir usar (`docs/308OS_AUDITORIA_PROFUNDA_ROM_E_ROTEIRO_OFFLINE_2026-12-09.md`, linha "Adaptador OBD novo"); registrar modelo do adaptador usado.
6. Para E-06: pendrive FAT32 **vazio** com apenas o arquivo vazio `recovery_wait_to_debug` (opcional; só se a janela curta do recovery não bastar); câmera/celular para filmar a tela; cabo de dados USB-A↔micro/USB-C (**nunca** A–A).

## E-00 — Conexão e pré-leitura comum (5 min)

- **Pré-condição:** ACC ligado, Wi-Fi/ADB da central acessível; proprietário presente.
- **Passos (leitura):** `pwsh scripts/01_connect.ps1 -Ip <ip>` (ou `Initialize-308Session -Mode Live -Serial <ip:porta>`); `getprop ro.product.device` = `t3-k2001-nwd`; `get-state` = `device`. Pré-leitura de recuperação de `RECOVERY_READINESS.md` §8, **agora** (linha de base): `ls -la /cache`, `ls -la /cache/recovery`, `cat /cache/recovery/command`, `sha1sum /dev/block/by-name/misc`, `cat /proc/cmdline`, `cat /sys/kernel/nwd_config/nwd_boot_mode`, `logcat -d -b main -v time` (procurar "Recovery image already installed").
- **PASSOU:** modelo e estado conferem **e** `misc` SHA-1 = `3b4417fc421cee30a9ad0fd9319220a8dae32da2` (16 MiB de zero) **e** `command` ausente **e** `nwd_boot_mode` ≠ `recovery_boot` **e** sem `boot_mode=` na cmdline. Registrar o resultado mesmo se algo diferir.
- **REPROVADO / aborto:** modelo diferente (parar a visita inteira); ADB cai 2× e `Restore-308Connection` falha (seguir só com observação física); pré-leitura de recuperação fora do esperado → **cancelar só E-06** (os demais ensaios seguem).
- **Evidência:** `E00_preleitura_<HHmmss>.txt` (saída redigida da guarda) e anotação do SHA-1 de `misc`.

## E-01 — Instalar vc34 (eval + launcher) com rollback preparado (6 min)

- **Pré-condição:** pré-condições gerais 1 e 2; E-00 PASSOU.
- **Passos:** (1) `pwsh scripts/14_deploy_apk.ps1 -Package br.os308.shell.eval -Apk backups/apk/34_eval_<sha12>.apk -Serial <ip:porta> -DryRun`, depois sem `-DryRun`; (2) idem `-Package br.os308.shell -Apk backups/apk/34_launcher_<sha12>.apk`. O script valida APK, assinante, ABI, minSdk, política de versão (vc34 > vc33) e relê o `versionCode`. Sem retentativa e sem ação compensatória.
- **PASSOU:** os dois com **exit 0** e `post_check` = `versionCode 34` lido da central; entrada no `<SessionDir>\deploy.jsonl` por tentativa; HOME ainda abre o launcher (observação do proprietário, ≤ 10 s após o botão HOME).
- **REPROVADO:** exit ≠ 0 de qualquer um (2 recusa local, 3 dispositivo, 5 checker/APK, 6 política de versão, 7 install, 8 pós-verificação, 9 inesperado). Não retentar: registrar o código e seguir sem vc34 (pular E-02; E-03 a E-06 independem).
- **Aborto:** HOME travado/tela preta >60 s após instalar → E-05 (rollback) **imediato**; se o ADB sumir, R1 sem ADB é **não verificado** (`RECOVERY_CHECKLIST` R1): parar a visita e chamar o proprietário.
- **Evidência:** `deploy.jsonl`, saída dos dois comandos, foto da tela de versão.

## E-02 — OBD: dono único e estabilidade (30 min)

- **Pré-condição:** E-01 PASSOU (vc34 em eval **e** launcher, para exercitar o cruzamento de processos); adaptador OBD pareado; veículo parado em local seguro (motor ligado só em local ventilado; RPM exige motor ligado); `15_field_logger.ps1` rodando em segundo plano: `pwsh scripts/15_field_logger.ps1 -Serial <ip:porta> -SessionDir <dir>` (logcat contínuo, threadtime).
- **Fonte dos números [C]:** `tools/obd_goals.py` (metas OBD-01, fixadas antes de observar dados) lendo as tags `308os.obdraw`/`308os.obd` e `308os.owner` (dono, `ObdOwnership.java:46`), marcadores `obd_conn id= session= profile=`.
- **Passos (só leitura; o app já faz o polling permitido pela allowlist `ObdGuard`):**
  1. Ainda sem OBD: `ps` (via guarda) → anotar processos `br.os308.shell*`.
  2. Abrir o app e conectar o OBD; rodar **3 conexões RFCOMM independentes**, cada uma com janela ≥ 180 s (plano 300 s). Independente = conexão aberta **depois** do marcador `released`/`spp_closed` (desconectar pelo app ou retirar e recolocar o adaptador; `ATZ` dentro da mesma conexão é reinit, não conta).
  3. Durante a 2ª conexão: abrir o outro flavor (eval ↔ launcher) e tentar usar OBD/viagem nele; `ps` de novo.
  4. No PC: `python tools/obd_goals.py <logcat_do_logger> --provenance campo --json` (`--provenance campo` só porque é medição real) e, se o proprietário exportar, também o `obd_export/1` do Diagnóstico (não misturar os dois no mesmo comando).
- **PASSOU (todos):**
  - **Dono único [C que o código existe; N em campo]:** em cada instante só um processo com `308os.owner … OWNER`; o outro em `OTHER_INSTANCE` **sem** abrir socket; **0** linhas `UNAVAILABLE`/`LEGACY_PROCESS` persistentes (> 60 s); `ps` com **no máximo 1 processo por flavor** e nenhum órfão (o vc27 já foi encerrado em 2026-12-08).
  - **`obd_goals.py` exit 0 (APROVADO)** com as metas fixadas: 1º DATA ≤ 20 s; maior gap de RPM `010C` ≤ 30 s; ≤ 1 reinit por conexão; taxa DATA `010C` e `010D` ≥ 0,5/s e `010B` ≥ 0,4/s; gap ECT `0105` ≤ 15 s; 3 conexões elegíveis e independentes.
  - **% DATA de RPM:** registrar (DATA ÷ tentativas de `010C`). Não é meta do `obd_goals`; **linha de base vc27 [C]: ~38% DATA, maior gap 79,2 s, 5–6 reinits em 5 min, 1º DATA 23,2 s** — qualquer valor deve ser comparado com ela.
- **REPROVADO:** `obd_goals.py` exit 1 (qualquer meta estourada em janela completa); 2 processos com `OWNER` ao mesmo tempo; outro processo abrindo RFCOMM com o dono ativo. **INCONCLUSIVO:** exit 2 (menos de 3 conexões independentes/janelas curtas) — não vale como aprovação.
- **Aborto:** ADB cai 2×; app exibir `UNAVAILABLE` por > 60 s em ambos os flavors (parar, salvar logcat); adaptador aquecendo ou queda de tensão da bateria; qualquer transmissão fora da allowlist (nenhum comando `04`, `ATSP` etc.) → parar e salvar. Não trocar `ATSP`, não ativar perfil reduzido.
- **Evidência:** logcat do logger (`logcat\*.txt`), JSON do `obd_goals`, saídas de `ps` (antes/durante/depois), `obd_export/1`, foto do adaptador (modelo/clone).

## E-03 — Raise 0x33/0x34/0x35 (só observação passiva, 10 min)

- **Pré-condição:** o logger de E-02 gravando com hora (`threadtime`). **Não** ativar `canapp_debug` nem qualquer chave (pode ligar telemetria NWD e exige autorização separada); se a NWD já loga, os quadros aparecem; se não, o resultado é INCONCLUSIVO.
- **Origem dos IDs [C]:** `toolkit/raisecorr.py`, `NwdTripFrame` e `docs/research/RAISE_CAPTURE_ANALYSIS.md`: quadros FD, `0x33` instantâneo/autonomia, `0x34` Trip A, `0x35` Trip B (não são IDs CAN PSA); a NWD consulta `FD048F33C6/34C7/35C8` ao abrir a tela de viagens; `0x34` já foi visto espontâneo, `0x33/0x35` só sob pedido **[P]**. O app **não transmite**; não abrir `/dev/ttyS4` (exclusiva do serviço NWD).
- **Passos:** o proprietário abre no painel original a tela de computador de bordo/viagens e percorre instantâneo → Trip A → Trip B; a cada leitura lê **em voz alta ou fotografa** (hora do PC): consumo instantâneo, autonomia, Trip A, Trip B (consumo médio, distância, velocidade média). Montar `painel.csv` com `timestamp,campo,valor,unidade,origem[,nota]`. No PC: `python -m toolkit raise-correlate <logcat.txt> --annotations painel.csv --json`.
- **PASSOU (observação confirmada):** ≥ 1 quadro íntegro (checksum válido) de **cada** tipo 0x33, 0x34 e 0x35 na janela **e** ≥ 3 anotações do painel por tipo casadas dentro da janela padrão de ±15 s. Passou **não** significa "valor/unidade validado": campos e unidades seguem **[N]** até a correlação ser analisada.
- **INCONCLUSIVO (não é reprovação):** nenhum quadro 0x33/0x34/0x35 íntegro (a chave `canapp_debug` só vale no init do processo, ou o buffer de 1 MB estourou); registrar e **não** forçar nada.
- **REPROVADO:** quadros presentes, mas ≥ 20% **(proposta)** com checksum inválido, ou anotações contraditórias em todas as janelas.
- **Aborto:** qualquer pedido para ativar chave, abrir serial ou transmitir quadro.
- **Evidência:** `logcat.txt`, `painel.csv`, fotos do painel, relatório de `raise-correlate` (em `diagnostics/raise_correlate/`).

## E-04 — Áudio AA → FM → BT → FM → AA (20 min)

- **Pré-condição:** E-00 PASSOU; carro **parado**; celular com Android Auto, BT e uma música; volume moderado. Base: `MEDICAO_PROXIMA_VISITA.md` M5/M6 e `AUDIO_BORDO_2026-12-08.md` §4.
- **Passos:** (a) **AA 10 min tocando:** `pwsh scripts/15_field_logger.ps1 -Serial <ip:porta> -Snapshot aa_T0` no início e `-Snapshot aa_T1` aos 10 min (`dumpsys media.audio_flinger` etc. já vão no snapshot); (b) em cada transição do ciclo (`aa_para_fm`, `fm_para_bt`, `bt_para_fm`, `fm_para_aa`): `-Snapshot pre_<t>`, `-Snapshot pos0_<t>` (assim que o som mudar), `-Snapshot pos30_<t>` (+30 s). O proprietário só aciona a fonte e anota por cronômetro o tempo até som audível e estalos.
- **PASSOU (todos):** **0 underruns novos** em 10 min de AA (delta T1−T0 de `underrun`/`Delayed writes`/`Blocked in write` = 0; nomes exatos no 7.1: **[N]**, conferir no 1º snapshot); por transição: delta de underrun = 0; após 30 s **nenhuma track ativa nem foco pendurado** da fonte anterior em `dumpsys audio`/`media.audio_flinger`; HOME e navegação continuam respondendo (observação); tempo até som audível ≤ 3 s **(proposta)** e sem estalo audível.
- **REPROVADO:** qualquer delta de underrun > 0 correlacionado com estalo; track/foco pendurado após 30 s; mudo > 10 s; app travado.
- **Aborto:** som alto/instável (reduzir volume e parar), o proprietário perceber risco, ADB cair 2× (continuar só com cronômetro/vídeo).
- **Evidência:** `…\audio\<HHmmss>_<rotulo>_*.txt` do logger, cronômetro/vídeo, planilha de tempos por transição.

## E-05 — Rollback vc34 → vc33 (7 min)

- **Pré-condição:** E-01 instalou vc34; E-02 a E-04 concluídos ou cortados; APKs vc33 conferidos (pré-condição 2).
- **Passos:** `pwsh scripts/14_deploy_apk.ps1 -Package br.os308.shell.eval -Apk backups/apk/33_eval_bd1b8c05b9da.apk -Serial <ip:porta> -Rollback -DryRun`, depois sem `-DryRun`; idem launcher com `33_launcher_1ab4e749d71c.apk`. O script exige vc33 < vc instalado (34) e usa `install -r -d`. **Sem** desinstalar nem limpar dados.
- **PASSOU:** dois exit 0; `versionCode 33` relido; HOME abre; **dados do app preservados** (configurações/histórico ainda presentes: observação do proprietário). Depois, o proprietário decide se reinstala vc34 (+4 min, fora do orçamento).
- **REPROVADO:** exit 5/6/7/8 (ex.: `INSTALL_FAILED_VERSION_DOWNGRADE`, assinatura diferente), perda de dados ou HOME inoperante. **Não** improvisar com `uninstall`: perde configurações (`RELEASE.md` §4) — parar, deixar vc34 e registrar.
- **Evidência:** `deploy.jsonl`, saídas, foto da versão.

## E-06 — Recuperação R2: verificação de entrada e saída, SEM escrita (12 min; só com autorização expressa)

Responde Q1 e Q2 de `RECOVERY_READINESS.md` §8 (detalhes e critérios completos lá; nada abaixo grava).

- **Pré-condição:** E-00 com pré-leitura **limpa**; cópia independente do backup verificada (pré-condição geral 3); vc33 restabelecido (E-05) ou decisão consciente de manter vc34; cabo de dados no PC; filmagem; sem pendrive no carro (exceto o `recovery_wait_to_debug` opcional). **UART ligada, se possível** (risco residual `boot_mode=255` **[N]**).
- **Passos (Q1):** **entrada por tecla**, nunca por `adb reboot recovery` (isso faz o Android gravar `boot-recovery` no BCB de `misc`: escrita, **excluído**). ACC desligado; segurar **uma** tecla do painel por vez, ligar ACC e soltar ~1 s após o logo; filmar. Esperado **[P]**: mensagem "no command" por ~5 s e reinício no Android. Máx. **3 tentativas** (3 teclas diferentes), 2 min cada.
- **Passos (Q2):** com o cabo de dados no PC e o carro em recovery: `adb devices` (só listar) e `Get-PnpDevice -PresentOnly | Where-Object InstanceId -match 'VID_18D1&PID_D001'`. Registrar o estado: `recovery` / `unauthorized` / ausente. Nenhum `adb shell`, `push`, `sideload`. Se a janela de ~8 s não bastar, o pendrive `recovery_wait_to_debug` alonga (mas faz o recovery ficar em loop até cortar a energia).
- **Saída obrigatória:** retirar o pendrive, ACC desligado → ligado; já no Android repetir `sha1sum /dev/block/by-name/misc` e `ls /cache/recovery/command`.
- **PASSOU:** (i) pelo menos uma tecla leva ao recovery **e** volta ao Android em ≤ 60 s sem intervenção; (ii) estado do ADB registrado de forma inequívoca (qualquer um dos três vale como **dado**; `unauthorized`/ausente = resultado "R2 sem canal"); (iii) após a saída `misc` SHA-1 = `3b4417fc…2da2` e `/cache/recovery/command` ausente; (iv) **zero** texto "Wiping/Installing/Formatting" na filmagem.
- **REPROVADO (e parar o ensaio, sem repetir):** qualquer texto de wipe/install/format; `misc` ≠ zeros depois de **um** reinício normal; tela preta > 60 s (desligar ACC e religar uma vez); `command` aparecendo. **Nada de recuperar por conta própria:** registrar e pedir decisão.
- **Aborto antes de começar:** pré-leitura fora do esperado, pendrive com qualquer outro arquivo, cabo A–A, ou ausência de autorização.
- **Evidência:** vídeo da tela, `adb devices -l`, saída do `Get-PnpDevice`, `sha1sum` de `misc` antes/depois, fotos do conector usado. Q3 (qual conector é OTG): só fotos com a central **desligada**; Q4/Q5 (FEL, aceitação do pacote assinado) **não** entram: exigem 2ª unidade/ADR.
- **O que NÃO conclui:** passar em E-06 **não** libera instalar `system.img` (método segue **BLOQUEADO**; aceitação de pacote, `sign_ota` e ADR continuam pendentes).

## 2. Resultado e registro

Ao fim, preencher por ensaio: `PASSOU` / `REPROVADO` / `INCONCLUSIVO` / `NÃO EXECUTADO` (motivo), com data, versão do APK e caminho das evidências, e atualizar `STATUS.md` e `docs/STATE_MATRIX.md`. Tudo que vier do carro entra como **medição de campo**; replay e simulação continuam rotulados como tais. Qualquer decisão sobre R2/R3 ou sobre gravar algo volta ao arquiteto.
