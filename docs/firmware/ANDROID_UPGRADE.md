# ANDROID_UPGRADE — estratégias e matriz de decisão

## Estratégias

**A. Custom ROM baseada no firmware original (7.1.1)**: desmontar a imagem da central (backup próprio),
debloat, identidade visual (bootanimation, launcher 308 OS como app de sistema), otimizações de build.prop,
serviços 308 em `/system/priv-app`. O kernel e os blobs NWD são mantidos.

**B. Port de firmware mais recente de hardware comprovadamente compatível**: transplantar a build de
outra placa T3 (ex.: K2001N_NWD_S217953) caso ela exista com Android real mais novo. Hoje **não há
candidato verificado** (FIRMWARE_CATALOG F1/F2).

**C. AOSP personalizado**: AOSP 10/11 + kernel mainline (sun8i-r40) + Mesa lima + drm_hwcomposer + Cedrus,
DT próprio da placa K2001, HALs de áudio/BT/Wi-Fi novos e 308 Vehicle API falando direto com o MCU.

**D. Android original + substituição profunda da interface/serviços**: sem reflash. 308 OS Shell como
HOME, 308 Vehicle API como serviço, apps NWD ocultados (não removidos). Totalmente reversível.

## Matriz de decisão (peso × nota 1–5)

| Critério | Peso | A | B | C | D |
|---|---|---|---|---|---|
| Preserva funções automotivas | 5 | 5 | 2 | 2 | 5 |
| Android real mais recente | 4 | 1 | 2 (sem candidato) | 4 | 1 |
| Risco ao hardware | 5 | 3 | 1 | 2 (SD boot reduz) | 5 |
| Recuperabilidade | 4 | 4 (com backup) | 2 | 3 | 5 |
| Esforço | 3 | 4 | 3 | 1 | 5 |
| Requisitos do ambiente | 2 | 4 | 3 | **1** (AOSP exige Linux + ~400 GB; temos 17 GB livres no Windows) | 5 |
| Desempenho | 3 | 4 | 3 | 3 | 3 |
| **Total ponderado** (máx. 130) | | **92** | **55** | **62** | **108** |

## Decisão
1. **Agora → D** (sem risco): todo o desenvolvimento de UI e Vehicle API mira o Android 7.1.1 atual.
2. **Após backup + recuperação comprovada → A**: integrar D dentro de uma ROM 7.1.1 própria.
3. **Pesquisa paralela → C**, prova de conceito com kernel mainline em **cartão SD** (sem tocar a eMMC),
   bloqueada até: (a) ordem de boot SD verificada, (b) máquina Linux com espaço, (c) protocolo MCU entendido.
4. **B** só se surgir um firmware verificado (fingerprint/API/kernel coerentes) para K2001N NWD.

Os componentes (Shell, Vehicle API, Audio, Media) são escritos para API 25 e funcionam nas quatro
estratégias; somente os *adaptadores* da Vehicle API mudam (ver ARCHITECTURE.md).

## Bloqueios
| Bloqueio | Tipo | Ação |
|---|---|---|
| Sem backup da central | hardware | NEXT_CONNECTION.md |
| Recuperação não comprovada | hardware | RECOVERY_PLAN.md |
| AOSP build | ambiente | Máquina Linux / WSL2 com ≥ 400 GB livres — pedir decisão ao usuário |
