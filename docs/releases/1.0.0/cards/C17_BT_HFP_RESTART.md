REGRAS FIXAS (todo cartão):
- Repositório C:\308OS. Responda e comente em pt-BR.
- Altere SOMENTE os arquivos listados em "Arquivos". Não crie outros, salvo os listados.
- Proibido: git add/commit/push, adb, gradle, rede, apagar arquivos não listados, mudar constantes de hash.
- Android: Java 8, API 25, sem libs novas. Testes JVM em android/app/src/test/java (JUnit 4).
- Não invente protocolos NWD/MCU/CAN. Simulado nunca é real.
- Ao fim, responda só: arquivos alterados, o que fez (5 linhas), pendências.

CARTÃO C17 — Bluetooth: 2ª causa de queda do OBD (falha de reconexão HFP reinicia nwdbt_main)
Somente análise local; não altere binários nem código. Pode criar scripts de análise em tools/bt_hfp/ (python stdlib).
Leia: docs/field/CAMPO_20261215_ROM09_NATIVEEXP.md, docs/research/NWD_BT_SPP_OBD.md, docs/research/XR829_BT_INIT.md, docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/DOMINIOS/11_BLUETOOTH_GOC_PATCH.md e 12_CONEXOES_BT_OBD_AA.md, logs em diagnostics/session_20261215_nativeexp_campo/ e diagnostics/session_20261215_18*/ (procure "nwdbt_main", "exit,restarting", "HFP", "hfp", "gocsdk", "SPP", "rfcomm"), o patch atual (rom/nativeexp_approval.py, rom/ e o gocsdk/patch dualpass em docs/esteira/308OS_ROM_1_0_0_REV02_GIT_SYNC_CLAUDE_CODEX_20261215/308OS_ROM_1_0_0_MASTER_20261215/CODIGO_REFERENCIA/scripts/apply_gocsdk_dualpass.py) e binários/decompilados já extraídos (firmware/extracted/*/system/bin/gocsdk, nwdbt*, libs; diagnostics/nwd_re/*).
Responder com evidência arquivo:linha / offset / trecho de log:
1. Sequência exata que leva ao "nwdbt_main exit,restarting" após falha de reconexão HFP (quem detecta, quem sai, quem reinicia — init.rc/serviço/watchdog).
2. Por que o reinício derruba SPP/OBD e A2DP existentes.
3. Alternativas de correção, ordenadas por risco: (a) mitigação no app (detectar o reinício e reconectar OBD rápido + evento BlackBox "BT_STACK_RESTART"); (b) evitar a tentativa de reconexão HFP automática quando o telefone recusa (configuração/propriedade já existente? só se comprovada); (c) patch binário candidato no gocsdk/nwdbt — descreva bytes/offsets candidatos SOMENTE se o desmonte comprovar, com o teste de laboratório necessário. Não proponha setprop/remount.
4. Ensaios físicos necessários (passo a passo curto, com o que capturar).
Saída: docs/research/BT_HFP_RESTART_20261216.md (classificar confirmado/provável/não verificado).
Arquivos: docs/research/BT_HFP_RESTART_20261216.md, tools/bt_hfp/* (opcional)
