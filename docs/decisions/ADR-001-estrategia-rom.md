# ADR-001 — Estratégia de ROM

**Contexto.** O T3 (= R40) tem BSP Android oficial só até 7.1 (kernel 3.10, Mali-400 = GLES 2.0). Não foi encontrado firmware com Android real mais novo para a K2001N NWD. Ainda não há backup nem caminho de recuperação comprovado.
Matriz em docs/firmware/ANDROID_UPGRADE.md (D 108, A 92, C 62, B 55 de 130 pontos).

**Decisão.** Desenvolver primeiro no Android 7.1.1 existente, sem reflash (D). Depois de backup verificado e recuperação testada, gerar uma ROM 7.1 própria (A). Manter o AOSP 10/11 com kernel mainline (C) como pesquisa, com prova de conceito só via cartão SD.

**Consequências.** Todos os componentes miram API 25 e funcionam nas três estratégias, porque só os providers mudam. A estratégia C depende de uma máquina Linux com cerca de 400 GB livres (bloqueio de ambiente).

**Revisitar quando:** surgir firmware verificado mais novo para K2001N (B); o protocolo do MCU for entendido; ou a ordem de boot por SD for confirmada.
