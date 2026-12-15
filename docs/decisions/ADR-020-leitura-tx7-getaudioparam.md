# ADR-020 — Leitura `getAudioParam` (SettingFeature tx 7), somente leitura

Data: 2026-12-15 · Estado: ACEITA (autorizada pelo pacote ROM09 NATIVEEXP, AU-04) · Relacionadas: ADR-004, ADR-008, ADR-019

## Contexto

O 308 Audio mostra o valor gravado (`Settings.System`), que pode não ser o som ativo. O serviço NWD
`com.nwd.setting.service` expõe `SettingFeature.getAudioParam(int type)` como Binder tx 7
(CONFIRMADO_EM_FONTE: `diagnostics/nwd_re/session_20261127_121524_full/jadx/com.nwd.setting.service/sources/com/nwd/setting/service/SettingFeature.java:91`,
stub `:188-193`: `enforceInterface`, `readInt`, `writeNoException`, `writeInt`). Semântica em `audio/McuAudioManager.java:274-334`:
com `arm_ctrl_ic`, tipos 0/1/2 devolvem a tabela do preset ativo; os demais devolvem a memória do serviço, não o chip.

## Decisão

1. `NwdMediaGuard` passa a aceitar a tx 7 de `DESC_SETTING` SOMENTE com 1 argumento int na allowlist {0,1,2,5,12,13,17},
   layout `I`, sem alterar `lastEq`, e com o mesmo gate de estado das escritas (mcu/ré/chamada lidos; nega em ré e chamada).
2. `NwdMediaBinderLink` lê `reply.readInt()` só quando `dataAvail() >= 4`; senão erro explícito.
3. `NwdMediaControl.LINK_READS_SETTING_INT` vira `true`. A UI mostra "Ativo (NWD)" ao lado de "Gravado".
4. Nada escreve em `Settings` para simular leitura. A leitura não prova efeito acústico: tipos fora de 0/1/2 refletem a memória
   do serviço (rótulo "memória do serviço NWD").

## Consequências

- `media/NwdMediaGuard.java` é caminho congelado (`tests/test_fe_frozen_paths.py`): BASE movida com registro UD-08m.
- Prova de campo pendente: resposta real da tx 7 na central (presets 1..5) — classificação PROVAVEL até lá.
- Reversão: voltar `LINK_READS_SETTING_INT=false` (a UI cai em "ativo não confirmado").
