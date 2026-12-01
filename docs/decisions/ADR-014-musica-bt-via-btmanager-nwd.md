# ADR-014 — Música Bluetooth pelo BTManager da NWD

**Data:** 2026-12-01 · **Status:** aceita (campo) · **Relaciona:** ADR-007, ADR-008, ADR-009, ADR-013

## Contexto
Em campo (2026-12-01), o botão "Bluetooth" do 308 OS pedia só a fonte 0 (`ACTION_REQUEST_CHANGE_SOURCE`, ADR-009) e o som do celular não saía.
A NWD deixa o A2DP **mudo** ao sair do app de música BT (`BaseInterface.onBackPressed` → `setBtMusicMute(true)`; log `sbc_process_decode mute(1)`).
O app da NWD volta a tocar pelo broadcast `com.nwd.ACTION_A2DP_CONTROL_COMMAND` (`extra_command`), tratado em
`com.bt.bc03` `BTManager.java:295-308`. Esse caminho pede a fonte 0 se ela não for a atual, tira o mudo do A2DP (`com.bt.ACTION_A2DP_UNMUTE`) e chama `playControl`.

O ADR-007/008/009 proibiam esse broadcast porque ele troca a fonte (escrita indireta no MCU). Com o ADR-009, a troca de fonte passou a ser permitida, o `playControl` já é permitido pelo ADR-008 (Binder tx 23), e o ADR-013 deu autonomia ao Claude.

## Decisão
- Permitir **só** `com.nwd.ACTION_A2DP_CONTROL_COMMAND` com `extra_command = 0` (tocar), dirigido ao pacote `com.bt.bc03`.
- Ele passa pelo `NwdMediaGuard` (central ligada, sem ré, sem chamada, ≥ 2 s entre trocas de fonte) e sai pelo ponto único `NwdRadioCommands`.
- Usado nos botões "Bluetooth" (Música) e "Música BT" (Telefone e Bluetooth).
- A varredura `NwdReadOnlySweepTest` aceita o termo apenas no guarda, com uma única menção, e exige o pacote fixo.

## Evidência
- **[K2001N]** `am broadcast -a com.nwd.ACTION_A2DP_CONTROL_COMMAND -p com.bt.bc03 --ei extra_command 0` (18:03:09):
  `ACTION_A2DP_CONTROL_COMMAND=0` → `changeSource#type = 3` → `a2dp_setBtMusicMute false`; `mcu_current_source` = 0.
- O botão do app (APK `ADR-014`) foi instalado, mas não chegou a ser testado: a central caiu da rede logo depois. **Pendente:** validar de ouvido.

## Reversão
Voltar os dois botões para `selectSource(SOURCE_ANDROID)` e devolver o termo à lista proibida da varredura.
