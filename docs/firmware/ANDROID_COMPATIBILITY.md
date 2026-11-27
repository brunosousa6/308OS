# ANDROID_COMPATIBILITY — matriz de versões para T3 (ARMv7, 2 GB, Mali-400 MP2)

Classificação: ✅ confirmado · 🟡 provável · ⚪ não verificado · Escala: 🟢 viável · 🟠 difícil · 🔴 inviável na prática

Hipóteses de base: **Mali-400 = OpenGL ES 2.0 apenas, sem Vulkan** (✅, característica da GPU);
kernel BSP 3.10 (🟡); blobs Allwinner para 7.1 (🟡).

| Critério | 7.1.1 | 8.1 | 9 | 10 | 11 | 12 | 13 | 14+ |
|---|---|---|---|---|---|---|---|---|
| ARMv7 32 bits no AOSP | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | 🟡 (32-bit-only ainda compila; Google reduz suporte) |
| Kernel BSP 3.10 | ✅ atual | 🟠 | 🔴 | 🔴 | 🔴 | 🔴 | 🔴 | 🔴 |
| Kernel mainline (6.x) | — | 🟡 | 🟡 | 🟡 GloDroid | 🟡 | 🟡 | 🟡 | 🟠 |
| RAM 2 GB | 🟢 | 🟢 | 🟢 | 🟢 | 🟢 | 🟠 | 🟠 | 🟠 (perfil Go recomendado) |
| GPU / GLES 2.0 (blob) | ✅ | 🟠 | 🔴 | 🔴 | 🔴 | 🔴 | 🔴 | 🔴 |
| GPU / Mesa lima + HWUI GLES2 | — | 🟡 | 🟡 | 🟡 | 🟡 | 🟠 (HWUI/RenderEngine pressionam GLES3; Skia GL) | 🟠 | 🔴/⚪ (SwiftShader/ANGLE lentos) |
| Hardware Composer | blob HWC1 ✅ | 🟠 | drm_hwcomposer 🟡 | 🟡 | 🟡 | 🟡 | 🟡 | 🟠 |
| Vídeo HW | CedarX ✅ | 🟠 | Cedrus + codec2/v4l2 🟠 | 🟠 | 🟠 | 🟠 | 🟠 | 🟠 |
| Audio HAL | ✅ NWD | 🟠 reescrever | 🟠 | 🟠 | 🟠 | 🟠 | 🟠 | 🟠 |
| Bluetooth HAL (BC03) | ✅ NWD | ⚪ | ⚪ | ⚪ | ⚪ | ⚪ | ⚪ | ⚪ |
| Wi-Fi HAL (XR829) | ✅ | 🟠 | 🟠 | 🟠 | 🟠 | 🟠 | 🟠 | 🟠 |
| Libs/APKs NWD (MCU, CAN, rádio, ré) | ✅ | 🟠 APKs API 25 podem rodar; JNI/serviços de sistema exigem port | 🟠 | 🟠 | 🔴 (restrições de broadcast/serviço em background) | 🔴 | 🔴 | 🔴 |
| Comunicação MCU / CAN | ✅ | depende de reimplementar via 308 Vehicle API | ← | ← | ← | ← | ← | ← |
| Energia (ACC/standby rápido) | ✅ NWD | ⚪ (depende do MCU) | ⚪ | ⚪ | ⚪ | ⚪ | ⚪ | ⚪ |
| Armazenamento (/system 1,9 GB) | ✅ | 🟢 | 🟢 | 🟠 (system-as-root/dynamic partitions exigem reparticionar) | 🟠 | 🟠 | 🟠 | 🟠 |
| Compat. apps atuais (Spotify, Maps, Waze) | 🟠 já há apps exigindo 8+ | 🟢 | 🟢 | 🟢 | 🟢 | 🟢 | 🟢 | 🟢 |
| Segurança (patch) | 🔴 2017-03 | 🔴 EOL | 🔴 EOL | 🔴 EOL | 🔴 EOL | 🟠 EOL | 🟠 | 🟢 |
| **Avaliação geral** | **🟢 base** | 🟠 | 🟠 | 🟠 melhor alvo "novo" | 🟠 | 🟠/🔴 | 🔴 | 🔴 |

## Conclusões
1. **Confirmado:** a única versão que preserva hoje todas as funções automotivas é a 7.1.1 da NWD.
2. **Provável:** a única rota para Android real ≥ 9 passa por kernel mainline + Mesa lima (estratégia C),
   com reimplementação de áudio, BT, MCU/CAN e energia. O melhor alvo realista é **Android 10–11**
   (ecossistema GloDroid/lima maduro, sem as exigências de GLES3/RenderEngine das versões novas).
3. **Não verificado:** se o MCU/caixa CAN funcionam sem os serviços NWD — decide se B/C são aceitáveis.
4. Android 13/14 em Mali-400 sem GLES3 é considerado inviável até evidência em contrário.

## Evidências a coletar na central
`uname -r`, versão do blob Mali (`/system/lib/egl`, `dumpsys SurfaceFlinger`), HALs em `/system/lib/hw`,
dependências JNI dos APKs NWD → `05_collect_vendor_files.ps1`, `06_analyze_kernel.ps1`.
