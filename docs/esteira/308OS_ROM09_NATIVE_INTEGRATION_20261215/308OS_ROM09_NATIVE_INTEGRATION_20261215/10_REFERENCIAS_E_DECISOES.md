# Referencias e decisoes tecnicas

## Sources do projeto (consultadas no HEAD 6530044747)

- https://github.com/brunosousa6/308OS/blob/main/docs/research/OBD_SPP_CELULAR_20261215.md — timeline e provavel falha de indices/socket GOC.
- https://github.com/brunosousa6/308OS/blob/main/docs/research/NWD_BT_SPP_OBD.md — ponte GOC/Android Bluetooth e SPP.
- https://github.com/brunosousa6/308OS/blob/main/docs/firmware/XR829_BT_BLUEZ.md — estado da alternativa HCI/Fluoride, so simulada.
- https://github.com/brunosousa6/308OS/blob/main/docs/research/AUDIO_NATIVE_PATH.md — 10 bandas tx31, ARM-IC, PT2313, fontes.
- https://github.com/brunosousa6/308OS/blob/main/docs/research/AUDIO_DSP.md — rotas AA/BT/FM, DSP digital e limites.
- https://github.com/brunosousa6/308OS/blob/main/docs/firmware/NWD_DEPENDENCY_GRAPH.md — inventario de pacotes protegidos.
- https://github.com/brunosousa6/308OS/blob/main/docs/firmware/K2001N_HARDWARE_MATRIX.md — DTB, XR829, PT2313, QN8035, UARTs, video.
- https://github.com/brunosousa6/308OS/blob/main/docs/recovery/RECOVERY_READINESS.md — ROM flash gates e rollback.
- https://github.com/brunosousa6/308OS/blob/main/rom/308os-7.1-0.8-integrado.json — receita instalada.
- https://github.com/brunosousa6/308OS/blob/main/rom/inject_plan.py — allowlist de alteracoes na imagem.
- https://github.com/brunosousa6/308OS/blob/main/STATUS.md — vc49 e vc50, testes de campo e regressao.
- https://github.com/brunosousa6/308OS/actions/runs/49527653056 — Python vermelho no HEAD, Android e PowerShell verdes.

## Pesquisas externas

- Fabricante Princeton PT2313E: https://www.princeton.com.tw/en-us/Products/Multi-Media-Audio/Analog-Audio-Processor-for-Home-Audio/PT2313E — bass/treble +/-14 dB, loudness, volume e fader, NAO 32 bandas.
- AOSP Bluetooth vendor interface: https://source.android.com/reference/hal/structbt__vendor__interface__t — contrato `bt_vendor_interface_t`; nao implica driver pronto XR829.
- Exemplo XR829 para BlueZ: https://github.com/Sakura-Pi/Xradio-XR829-Bluetooth — reporta H3/Armbian 5.15.93, nao homologado na K2001N.
- Audio Effects AOSP: https://source.android.com/docs/core/audio/audio-effects — controle de efeitos de rotas abaixo da HAL foi ampliado para Android 11; NAO presumir em Android 7.1.
- Audio BassBoost: https://developer.android.com/reference/android/media/audiofx/BassBoost — efeito associado a AudioSession.
- LoudnessEnhancer: https://developer.android.com/reference/android/media/audiofx/LoudnessEnhancer — efeito associado a AudioSession.
- Permissoes privilegiadas: https://source.android.com/docs/core/permissions/perms-allowlist — `/system/priv-app` e regras variam com versao Android; nao assuma que toda permissao pode ser obtida por XML.

## Decisoes

D01: ROM 0.9 permanece Android 7.1 original, nao AOSP moderno.
D02: `com.nwd.audioset` nao sera removido de primeira; 308 Audio assume a UI.
D03: corrigir GOC antes de migrar toda a stack Bluetooth XR829.
D04: nenhuma leitura `Settings` vale como prova isolada de efeito sonoro.
D05: BassBoost fica limitado a midia com DSP/sessao real; `heavy_bass` tem tratamento separado.
D06: patch de binario exige SHA exato, diff, testes de abort, e rollback independente.
D07: sem suporte a recuperação da ROM 0.8, sem flash de 0.9.
D08: novas funcionalidades CAN TX e ECU ficam fora desta ROM; foco em radio, BT, audio e interface.
D09: cada fluxo deve informar estado e fonte; nao esconder pendencias sob badge verde.
D10: nao usar daemon restart para mascarar defeito em usuario ao volante; apenas recuperacao de bancada com decisao separada.
