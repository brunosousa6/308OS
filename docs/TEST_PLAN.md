# TEST_PLAN

## Automatizados (rodar antes de cada commit)
| Suíte | Comando | Cobertura | Último resultado |
|---|---|---|---|
| Scripts PowerShell | `pwsh tests/test_scripts.ps1` | guarda (30 casos), redação, parser de partições, fallback `partitions=` do cmdline, MapHash, **preservação binária e timeout**, fluxo simulado completo, autorização do backup, exclusão de dados pessoais, detecção de corrupção e `.part`, dry-run | 55/55 ✅ |
| Toolkit Python | `python -m unittest discover -s tests -v` | guarda, device simulado, inspetor, props (versão adulterada), sparse ida e volta, boot.img v0–v2 byte-idêntico, IMAGEWTY sintética/cifrada, ext4, backup (retomada/negação/corrupção), Firmware Explorer (compare, zip-slip), recovery, ROM builder, Vehicle API (contrato, OBD, paridade com Java), OBD-II ELM327 (guarda, transcrições simuladas, TCP loopback), APK inspector no APK próprio (flavor eval sem HOME), API HTTP | 55 ✅ |
| App Android (JVM) | `cd android; gradlew testEvalDebugUnitTest` | modelo simulado × contrato, paridade com Python, alertas, OBD, provider NWD bloqueado, presets de EQ, balance/fader | 7/7 ✅ |

## Emulador (interface)
### AVD da ROM: `os308_t3_71` (Android 7.1.1 / API 25 x86_64, 1024×600, 160 dpi, 2 GB), criado em 2026-11-30
Simula o que a ROM muda: `pwsh scripts/avd_rom_sim.ps1 -Create | -Start | -Apply | -Check` aplica a **mesma receita** (`rom/*.json`) no `/system` do emulador.
- Resultado em 2026-11-30: Shell em `/system/priv-app/Os308Shell`, `pkgFlags=[SYSTEM]`, `privateFlags=[PRIVILEGED]`, `ro.308os.rom=7.1-alpha`; HOME = `br.os308.shell/.MainActivity` (no emulador o launcher do Google foi desativado com `pm disable-user`, porque o 7.1 não tem `set-home-activity`). 1º início em 13,8 s (dex2oat). Captura: `diagnostics/avd71_home.png`.
- **Porta 5676** (adb `emulator-5676`): depois da instalação do WSL, o Windows reserva 5476–5675 (`netsh interface ipv4 show excludedportrange protocol=tcp`), o que dava "too many emulator instances". **Sem janela** (`-no-window`, GPU `swiftshader_indirect`): a sessão do agente não tem área de trabalho. Para ver a tela: captura por `adb exec-out screencap -p` ou rodar o emulador à mão sem `-no-window`.
- Não simula: MCU/CAN reais, áudio do rádio/BT, a lentidão do GPS da NWD, a Mali-400, nem o boot da ROM real (o kernel 3.10 do T3 não roda em emulador). Os serviços NWD ficam a cargo do simulador NWD (`docs/testing/NWD_SIMULATOR.md`).
- **De ponta a ponta (2026-11-30):** Shell launcher (atualização por cima da priv-app, mesma chave) + 4 pacotes do simulador; fonte "NWD CAN" escolhida em Ajustes; replay `trajeto_curto.json` → Início com 3 km/h, motor 50 °C, externa 22 °C, portas fechadas e o selo **SIMULAÇÃO** (regra 3: `core/Emulator` marca o snapshot NWD como simulado só em emulador). Captura: `diagnostics/avd71_nwdsim_home.png`.

AVD `os308_t3`: API 36 x86_64, **1024×600, 160 dpi, 2 GB** (a única imagem disponível; API 25 x86 é opt-in no setup, ~1 GB).
Executado em 2026-11-27: instalação, abertura como launcher, todas as telas do trilho, EQ, Diagnóstico, painéis e modo noite,
sem crashes (`logcat -b crash` vazio); PSS 53 MB. Capturas em `docs/architecture/screenshots/`.

> **Limitação:** o emulador é x86_64/API 36 e não comprova compatibilidade com os drivers reais do T3, com o Android 7.1 NWD nem com o comportamento de HOME/ré.
> A compatibilidade com API 25 é garantida em tempo de compilação (`minSdk 25`) e pelas APIs usadas (todas ≤ 24), mas falta validar no 7.1 real.

## Na central (NEXT_CONNECTION §5)
1. Instalação como app comum; abrir sem ser HOME.
2. Escala/legibilidade ao sol; modo noite à noite.
3. Engatar a ré com o 308 OS aberto: a câmera precisa aparecer.
4. Botões do volante e volume continuam funcionando.
5. `dumpsys meminfo`/`gfxinfo` (PERFORMANCE.md).
6. Só depois: definir como HOME, reiniciar e conferir rádio/BT/GPS.

## Pendentes
- Teste do APK em imagem API 25 (opt-in de download).
- Testes com imagens reais (IMAGEWTY, boot.img da central) assim que houver backup.
