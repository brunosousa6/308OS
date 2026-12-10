# 05 — Pesquisa GitHub: código, conceitos reutilizáveis e compatibilidade

Referências inspecionadas em 09/12/2026. **O que funciona em uma NWD Qualcomm/Android 13 NÃO é automaticamente compatível com a NWD K2001N Allwinner/Android 7.1.1 API25.** Consultar README/commit/license no momento de usar e registrar os pontos aproveitados no relatório; não copiar implementação de terceiros sem licença clara.

## R1 — openlauncher_custom, rádio NWD e volume

Repo: <https://github.com/limbo666/openlauncher_custom>  
Arquivos:
- `launcher-module/src/main/aidl/com/nwd/radio/service/RadioFeature.aidl`
- `launcher-module/src/main/java/org/nwdradio/launcher/NwdRadioController.kt`
- `app/src/main/java/com/openlauncher/app/util/NwdRadioBridge.kt`
- `app/src/main/java/com/openlauncher/app/util/HeadUnitInspector.kt`
- `app/src/main/java/com/openlauncher/app/util/VolumeProtocols.kt`
- `app/src/main/java/com/openlauncher/app/util/VolumeController.kt`

**Pista real:** o projeto conversa com `com.nwd.radio.service.ACTION_RADIO_SERVICE`, `RadioFeature` via Binder e callbacks, e usa broadcasts do serviço de configuração como `com.nwd.action.ACTION_REQUEST_SET_SYSTEM_VOLUME` e `com.nwd.action.ACTION_SET_MUTE`. `HeadUnitInspector` observa `Settings.System/Global` e broadcasts durante mudanças de volume.

**Compatibilidade:** `NwdRadioBridge` bloqueia uso real em dispositivos com SDK <33 e exige `com.nwd.radio.service` + `com.nwd.kernel` de sua família de rádio. A NWD do 308 usa API25 e interface rádio já mapeada em `NwdMediaGuard`/`NwdRadioCommands`. Não copiar `RadioFeature.aidl` ou o mesmo número de transação sem validar o JADX da nossa ROM. Os comandos de volume foram verificados pelo autor em outro hardware NWD (G5), **não validados** na K2001N.

**Licença:** metadados do repositório não indicaram uma licença explícita. **Usar apenas como referência técnica até checar licença.** Não copiar linhas/código diretamente.

## R2 — open-headunit: teclas de volante e mídia OEM

Repo: <https://github.com/andreknieriem/open-headunit>  
Arquivos:
- `app/src/main/java/com/andrerinas/openheadunit/connection/carkey/CarKeyBroadcastReceiver.kt`
- `app/src/main/java/com/andrerinas/openheadunit/connection/carkey/CarKeysManager.kt`

**Pista concreta:** observa `com.nwd.action.ACTION_KEY_VALUE` e lê `extra_key_value` para mapear teclas NWD. Usa recepção dinâmica, gerenciamento de ciclo de vida e modo de aprender teclas. No 308 OS já existem `KeyEventReceiver.java`/`SteeringKeyMap.java`, então aproveitar testes e política, não reimplementar broadcast. Não consumir/manipular eventos de ré/volume de forma destrutiva.

**Licença:** AGPL-3.0 no GitHub. Se importar código, analisar obrigações de licença/redistribuição e efeitos sobre o projeto; preferir implementação própria a partir do comportamento observado.

## R3 — TheCarLauncher: separação de adaptadores de hardware

Repo: <https://github.com/LazarC11/TheCarLauncher>  
Arquivos: `app/src/main/java/com/thecarlauncher/media/GocBluetooth.java`, `BluetoothSource.java`, `RadioController.java`, `K706Tuner.java`, `McuSniffer.java`.

**Pista concreta:** separar `BluetoothProvider`, `RadioProvider`, `HardwareBridge` por firmware (sem acoplar UI à serial). Mesmo aparelho T3 pode ter firmware **HZBHD** e protocolo totalmente diferente da NWD; nada de copiar offsets, comandos MCU ou valores de registro. GOC pode ser exposta de forma distinta entre firmwares.

**Licença:** não foi identificada no metadata do repositório. Usar como referência de organização e estratégia de diagnóstico, não copiar código sem permissão.

## R4 — KlikDash: launcher NWD e coexistência OEM

Repo: <https://github.com/ashafizullah/klikdash>  
Arquivo: `docs/DEVELOPMENT.md` (launcher default e retenção de serviços OEM).

**Pista concreta:** referência NWD para `persist.nwd.launcher.default` e necessidade de manter apps OEM mesmo usando HOME alternativo. K2401 de outro fabricante, não assumir compatibilidade completa.

**Licença:** MIT (manter atribuições caso haja reuso direto).

## R5 — CarRadio: rádio alternativo T3 com API diferente

Repo: <https://github.com/ivvlev/CarRadio>  
Arquivos: `twutil/src/main/java/android/tw/john/TWUtil.java`, módulos `mst768`.

**Pista:** modularização de driver/radio; **não usar protocolos TWUtil na NWD**. Licença GPL-3.0, atenção para reuso.

## R6 — AndrOBD: parser OBD genérico (referência limitada)

Repo: <https://github.com/fr3ts0n/AndrOBD>  
**Pista:** exemplos de tratamento de ELM327, variantes de adaptador, PIDs e transporte. **Não** considerar o parser como solução para falha de GOC no K2001N; o transporte Bluetooth real deve ser diagnosticado por camada. Licença GPL-3.0; não colar implementação sem avaliação jurídica/técnica.

## Confronto obrigatório com o código NWD e 308 OS existente

| Problema | Começar por | Pesquisa Github que ajuda |
|---|---|---|
| OBD2 falha antes de conectar | `BluetoothTransport.java`, `BtPreflight.java`, `docs/research/NWD_BT_SPP_OBD.md` | TheCarLauncher GOC e padrões de diagnóstico; AndrOBD parser |
| Ferramentas/pareamento Bluetooth | JADX `com.bt.bc03`, `com.nwd.factory.setting`; `BTFeature` (não presumir `SppConnect` real) | TheCarLauncher GOC, apenas estudo |
| Info Car Trip A/B | `NWD_CANSETTING_RE_2.md`, `NWD_TRIPINFO_RE.md`, `VehicleBridge.java` | não há repo comprovadamente drop-in — pesquisa própria NWD |
| Config Info Car | `com.nwd.can.setting` JADX, `FactoryConfig.ini`, `UartConfig.ini` | KlikDash convivência OEM, sem troca de perfil |
| Volume e equalizador | `NwdMediaGuard.java`, `NwdEqReference.java`, `K2001N_HARDWARE_MATRIX.md` | openlauncher_custom volume inspetor |
| Rádio FM | `NwdRadioCommands.java`, `NwdMediaBinderLink.java` | openlauncher_custom AIDL rádio, só após comparação |
| Volante | `KeyEventReceiver.java`, `SteeringKeyMap.java` | open-headunit `CarKeyBroadcastReceiver.kt` |
| HOME, boot e fallback | receita 0.4 e `persist.nwd.launcher.default` | KlikDash docs |

## Regras de importação de ideias

1. **Primeiro:** confirmar o código OEM real com manifest e JADX local, pacote/ação/descritor/Binder transaction, versão e assinatura.
2. **Depois:** confirmar legalmente se a licença permite reutilização e quais obrigações impõe. Sem licença explícita, nenhuma cópia de implementação.
3. **Em seguida:** implementar nosso wrapper em torno de interfaces NWD **já aprovadas** com validação de parâmetros, modo observação e testes.
4. **Por último:** provar em AVD/fixtures e marcar `AGUARDA_CAMPO` para tudo dependente de driver real. Não confundir o AVD com o XR829 ou a Raise.
5. Registrar decisões em `docs/decisions/ADR-xxx...` com fonte, licença, evidência e rollback.
