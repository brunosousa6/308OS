---
name: 308os-nwd-reverse-engineering
description: Análise estática dos APKs e bibliotecas NWD extraídos da central. Use quando houver APKs em diagnostics/session_*/apks.
---

# Engenharia reversa NWD — 308 OS

1. `python -m toolkit nwd-re diagnostics/<sessão>/apks --jadx` → NWD_APK_REPORT.md (componentes exportados, intents, Binder, serial, JNI, props, KeyEvent, ré, áudio, energia com arquivo:linha).
2. APK sem classes.dex → coletar `oat/arm/*.odex` (ver packages.json → dir_listing).
3. Investigar só os pontos do relatório (grep nos fontes do jadx); não carregar fontes inteiras no contexto.
4. Atualizar docs/research/NWD_REVERSE_ENGINEERING.md: cada interface com evidência e classificação.
5. Implementar no app **apenas leitura** (NwdVehicleProvider) e só após ADR. Proibido enviar comandos ao MCU.
