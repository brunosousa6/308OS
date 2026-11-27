# NWD_REVERSE_ENGINEERING — serviços e apps NWD

Estado: **pré-coleta.** Nenhum APK NWD foi obtido ainda, e nenhum protocolo foi presumido.
✅ confirmado · 🟡 provável · ⚪ não verificado

## Fontes
- Pacotes listados na central: `docs/diagnostico_inicial.md` §4 ✅
- Raise PSA (protocolo reverso para unidades MTK, **não** NWD): https://github.com/morcibacsi/JunsunPSARemote (GPL-3.0)
- Segurança de centrais aftermarket (padrão MCU separado, `userdebug`, SELinux permissivo): https://nccgroup.com/uk/research-blog/the-sorry-state-of-aftermarket-head-unit-security

## Pacotes de interesse
| Pacote | Função presumida | Classe | Prioridade de análise |
|---|---|---|---|
| com.nwd.kernel | serviço central NWD (ponte MCU?) | 🟡 | 1 |
| com.nwd.setting.service | serviço de ajustes/estado | 🟡 | 1 |
| com.nwd.can.setting / com.nwd.can.help | configuração e dados da caixa CAN | 🟡 | 1 |
| com.nwd.mycar | informações do veículo | 🟡 | 1 |
| com.nwd.backcar | câmera de ré | 🟡 | 2 |
| com.nwd.audioset | EQ/fader do amplificador via MCU | 🟡 | 2 |
| com.nwd.radio / .service | sintonizador | 🟡 | 3 |
| com.nwd.bt.music / com.nwd.android.phone / com.bt.bc03 | Bluetooth | 🟡 | 3 |
| com.nwd.factory.setting | ajustes de fábrica (tipo de CAN, tela, etc.) | 🟡 | 2 (somente leitura!) |
| com.nwd.whole.machine | estado geral/energia | ⚪ | 2 |
| com.android.car.setting | ajustes do carro | ⚪ | 2 |

## Hipóteses a verificar (ordem)
1. O MCU fala com o Android por uma UART (`/dev/ttyS1..4`) aberta por um processo `com.nwd.*` (🟡 padrão do setor). Verificar com `ls -l /proc/<pid>/fd`.
2. Os dados do carro chegam aos apps por broadcasts `com.nwd.*` ou por Binder/AIDL de `com.nwd.kernel` (⚪).
3. Os botões do volante viram `KeyEvent` injetados ou broadcasts (⚪).
4. A ré é sinalizada por GPIO/MCU, e a câmera é ativada por `com.nwd.backcar` (⚪).

## Ferramentas prontas
- `python -m toolkit apk <apk>`: manifest, componentes exportados, intents, strings DEX.
- `python -m toolkit nwd-re <dir_apks> --jadx`: relatório em lote com jadx e busca de padrões (broadcasts, Binder, serial, JNI, SystemProperties, KeyEvent, ré, áudio, energia), sempre com arquivo:linha.
- jadx 1.5.7 e apktool 3.0.3 em `tools/bin`.

## Regras
- Análise **local**: nada é instalado nem enviado à central.
- Nenhuma mensagem para MCU/CAN será enviada até existirem protocolo documentado com evidência, revisão e um modo somente leitura validado.
- A 308 Vehicle API ganha um `NwdVehicleProvider` real **somente leitura** a partir dessas evidências.

## Conclusões
Nenhuma ainda (aguardando NEXT_CONNECTION §2 e §4).
