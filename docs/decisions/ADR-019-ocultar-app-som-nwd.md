# ADR-019 — Ocultar a tela de som da NWD (`com.nwd.audioset`) sem remover o app

- **Status:** ACEITA (decisão do usuário em 2026-12-15, opção "Sumir da tela")
- **Contexto:** ROM 0.9 (`docs/esteira/308OS_ROM09_NATIVE_INTEGRATION_20261215/`). A tela 308 Audio substitui a tela OEM de
  áudio. O `com.nwd.audioset` (`DspAdjust1_VP1.3.4.apk`, sha `707e04aa…8550`) tem o serviço exportado
  `com.nwd.dsp.utils.DspServices` (`com.nwd.ACTION_DSP_SERVICE`), que roda no boot e é iniciado pelo kernel da NWD
  (`docs/rom09/AUDIO_SOURCE_CAPABILITIES.md`). Remover o APK pode afetar a inicialização do som e só voltaria regravando a ROM.

## Decisão

1. **No 308 OS:** nenhum botão abre o app de som da NWD (Home, Ajustes e 308 Audio). O usuário ajusta o som só pela 308 Audio.
2. **Na central (passo de campo, com autorização no momento):** desativar somente a Activity da tela,
   `pm disable com.nwd.audioset/.home_horizontalActivity`. O pacote, o `DspServices`, o `StartLockService` e o
   `com.nwd.setting.service` continuam ativos.
3. **Na ROM 0.9:** o APK continua na imagem (`recipe_guard_09` segue recusando `remove_app`). A ROM não desativa nada por
   padrão: o estado "desativado" mora em `/data` (`package-restrictions.xml`) e é aplicado pelo passo 2.

## Reversão

`pm enable com.nwd.audioset/.home_horizontalActivity` (ADB root com o carro parado), ou limpar os dados do sistema/regravar a
ROM. Os botões do 308 OS voltam por reversão do commit.

## Riscos e verificações de campo

- A tecla TONE/EQ do volante, se abrir essa Activity, passa a não abrir nada: conferir no carro depois do `pm disable`.
- Conferir som ao ligar (5 boots), FM, Bluetooth e Android Auto depois do `pm disable`; qualquer perda → `pm enable`.
- O launcher NWD de contingência (`com.android.launcher`) deixa de mostrar o ícone: esperado.
