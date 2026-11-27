# ADR-003 — App Android leve

**Contexto.** Cortex-A7 quad, 2 GB, Mali-400, tela 1024×600 mdpi e Android 7.1.1. O app deve servir como launcher, app de sistema ou componente de ROM.

**Decisão.** Java 8, `minSdk 25`, sem AndroidX, sem Compose, sem WebView. Uma única Activity HOME com telas (`Screen`) construídas em código (`Ui`, `Palette`). Ícones desenhados em Canvas. Atualização de dados a 1 Hz. Nenhum código nativo, então o APK independe de ABI.

**Consequências.** APK de 40–80 KB e PSS de cerca de 53 MB no emulador. Exige disciplina manual de layout (não há XML). O mesmo APK pode virar `priv-app` na ROM.

**Revisitar quando:** o profiling na central mostrar gargalos ou forem necessárias permissões privilegiadas.
