---
name: 308os-android-legacy
description: Restrições de desenvolvimento Android para a central (API 25, ARMv7, 2 GB, 1024x600 mdpi). Use ao alterar android/.
---

# Android legado — 308 OS

- minSdk 25; APIs novas só com `Build.VERSION.SDK_INT` checado. Java 8, sem AndroidX/Compose.
- Views criadas em código via `core/Ui`; cores via `core/Palette` (dia/noite). Botões ≥ 64 dp. 1 dp = 1 px na central.
- Atualização a 1 Hz pela VehicleApi; sem animações contínuas; nada de alocação em `onDraw`.
- Build com JDK 17 (`JAVA_HOME`), AGP 8.12, Gradle 9.3.1. Testes JVM em `app/src/test`.
- Emulador `os308_t3` (API 36 x86_64, 1024x600, 160 dpi) valida layout, **não** drivers do T3.
