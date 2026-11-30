@echo off
rem 308 OS - abre o emulador Android 7.1 da ROM (AVD os308_t3_71) COM janela, para teste manual.
rem Porta 5676: as portas padrao 5554-5585 ficam nas faixas reservadas pelo WSL/Hyper-V.
rem -writable-system: mantem a receita da ROM aplicada no /system (Shell em /system/priv-app).
rem Painel do simulador NWD:  adb -s emulator-5676 shell am start -n com.nwd.can.setting/br.os308.nwdsim.can.PanelActivity
title 308 OS - emulador Android 7.1 (os308_t3_71)
"%LOCALAPPDATA%\Android\Sdk\emulator\emulator.exe" -avd os308_t3_71 -port 5676 -writable-system -no-snapshot -no-boot-anim -no-audio -gpu swiftshader_indirect
