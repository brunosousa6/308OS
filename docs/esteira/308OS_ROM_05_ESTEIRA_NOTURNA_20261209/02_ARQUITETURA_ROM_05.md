# 02 — Arquitetura da ROM 0.5 realmente integrada

## Topologia pretendida

```text
                         308 OS — UI 1024×600
                                  |
        -------------------------------------------------------
        |                  |                 |                  |
     OBD/ECU        Dados Raise         Media Hub          Diagnóstico
        |                  |                 |                  |
   OBD Coordinator    Vehicle Bridge   Nwd Media Guard   Health snapshots
   fail-closed        only-read         + source policy    + logs redigidos
        |                  |                 |                  |
   Bluetooth RFCOMM   log parser NWD    Binder/Broadcast  Config Info Car
        |             (sem 2ª UART)     canais aprovados    observação
        |                  |                 |                  |
   GOC XR829        com.nwd.can.setting    NWD radio/BT/kernel/setting
        |                  |                 |                  |
     ELM327            Raise CAN box    QN8035/PT2313/GOC/MCU

                 boot.img/recovery/carconfig/MCU: INTACTOS
                     ROM 0.5 modifica SOMENTE /system
```

## O que muda em `/system` (mínimo necessário para ser ROM nova)

1. `system/app/Os308Shell/Os308Shell.apk`: versão nova 0.5 integrada; módulo interno e/ou service do 308 OS com ponte observacional, telemetria, lógica de controle e feature flags; não apenas UI. Caso o código do app precise de serviço em processo próprio, provar ciclo de vida em API25/AVD e chamadas autenticadas antes de incluí-lo.
2. `system/etc/308os/rom_features.json` ou localização equivalente **somente leitura**: mapa explícito das funcionalidades e dos flags de integração. Ex.: `obd_transport=nwd_routed_rfcomm` (se compatível), `raise_mode=observe`, `can_config=read_only`, `audio_pt2313=disabled`, `bluetooth_pairing=not_validated`. A estrutura exata deve ser definida em código e validada por testes; **não colocar MAC, PIN, telefone ou segredos**.
3. `build.prop`: preservar os valores originais e colocar `ro.308os.rom=7.1-0.5-integrado` e `persist.nwd.launcher.default=br.os308.shell` somente se o injetor permitir com segurança. Nenhuma outra propriedade sem justificativa, diff e teste.
4. Opcional apenas com prova: um pequeno serviço auxiliar próprio sem UID `android.uid.system`, integrado via manifesto/boot receiver e com limites de recursos. **Evitar** adicionar scripts `init.rc` ou `priv-app` no 0.5 sem necessidade real; privilegiar o código no app de sistema já suportado. Se precisarmos de permissão específica do sistema, documentar mecanismo real e obter prova em laboratório; não “resolver” com `sharedUserId=android.uid.system`, assinatura falsa, root permanente ou desativando SELinux.

**Ser ROM nova não significa substituir kernel ou reescrever a pilha Bluetooth.** É nova imagem do sistema com comportamento integrado, componentes e verificação próprios. O serviço GOC, a Raise e o MCU permanecem como camada OEM até a compatibilidade de uma substituição ser comprovada.

## NWD: que serviços controlar e até onde

| Pilar | Integração já implementada | A evoluir offline | Proibido nesta fase |
|---|---|---|---|
| OBD2 | `BluetoothTransport`, `BtPreflight`, `ObdOwnership`, `Obd2VehicleProvider` | telemetria GOC/SPP/KWP, classificação de falha, política de retry/lease, testes de interleaving com HFP | manipular ECU por comandos proprietários, PIDs de atuação, limpar DTC, alterar firmware Bluetooth |
| Telefone | `NwdMediaControl.btConnect/btDisconnect/btDial/btAnswer/btHangup`, `NwdMediaBinderLink` | diagnóstico de estado, handover consciente de HFP/SPP, tela de status sem dados pessoais | gravar números, SMS, agenda, PBAP sem consentimento, trocar módulo GOC |
| Info Car | `NwdTripFrame`, `VehicleBridge`, `RaiseObservation` | replay de 0x33/34/35, frescor, unidades, confiança, UI read-only e fallback OEM | leitura concorrente `/dev/ttyS4`, TX `FD048F...`, alterar perfil CAN |
| Config Info Car | `com.nwd.can.setting` e fragments no código decompilado | inventário das telas reais, exibir **perfil CAN ativo** em nosso diagnóstico, salvar snapshot local | escrita de fábrica, trocar protocolo CAN ou configurar Raise no automático |
| Rádio | `NwdMediaGuard`, `NwdMediaBinderLink` + `NwdRadioCommands` | controlar estado com ACK real, teste Binder mock, layout robusto | acesso direto QN8035 I²C, ajustes não validados no tuning |
| Áudio | DSP do 308 OS para AA, NWD `SettingFeature` para EQ do carro | observador de volume/fonte, ações guardadas, baseline/restore, teste de transições | escrever PT2313 I²C, presumir `isArmDsp=true`, alterar volume de chamada sem medir |
| Volante | `KeyEventReceiver`, `SteeringKeyMap` | telemetria de key down/up e mapeamento guiado | interceptar broadcast de ré, duplicar ação ou bloquear teclas sem campo |
| Ré/MCU/ACC | original NWD | observar estado, logging e ensaios de AVD | substituir módulos, desativar handlers, mudar energia |

## 0.5: alcance realista e gates

**Must-have**: OBD monitorável com falha tipada e retomada fail-closed; GOC/BT status observável sem expor privacidade; Raise em diagnóstico por capturas reais e replay sem TX; telefone/rádio/fonte com integração atual sem regressão; nova imagem e novo OTA verificáveis.

**Target condicionais**: tela de pareamento nativa (só depois de mapear comandos GOC); volume NWD via broadcasts (só se receptor existe na versão da central); Trip A/B promovido ao cockpit (só se sinais e unidades conferirem em captura real e houver origem fresca); áudio PT2313 por API OEM (só se documentada e reversível). Sem comprovação, implementados **atrás de flag OFF** e com status `PENDENTE_CAMPO`.

**Out of scope**: ROM Android 10, kernel 6.x, novo bootloader, custom recovery, substituição da GOC, trocar 28 APKs NWD, enviar mensagens arbitrárias ao CAN/MCU, reprogramar ECU do Peugeot.

## Política de controle de fontes de áudio

- Fonte OEM é dona da seleção e prioridade de ré/chamada; o 308 OS é coordenador de pedido com confirmação de estado, não segundo controle de hardware.
- Estados: `SOURCE_UNKNOWN`, `ANDROID_AA`, `FM`, `BT_MEDIA`, `CALL`, `REVERSE`; diferenciar pedido `SENT` de mudança observada `CONFIRMED`.
- Só enviar comandos já presentes na allowlist `NwdMediaGuard` e com pré-condições satisfeitas. Evitar mudança de fonte se chamada/ré, conservar último estado e informar “aguardando confirmação”.
- Separar DSP software de AA e processamento analógico PT2313; `isArmDsp=false` não autoriza I²C direto. Para FM/BT, usar somente API NWD comprovada e restaurável; inicialmente observação apenas.

## Política de dados Raise e OBD

- Todo sinal carrega `origem`, `validade`, `idadeMs monotônica`, `unidade`, `grau de confiança`, `simulated=false|true`, `último erro`. Sem dado = **indisponível**, não 0.
- `0x33`, `0x34` e `0x35` referem-se ao **protocolo de quadros entre NWD e Raise**, não aos IDs CAN internos do Peugeot.
- No campo, a NWD manda perguntas `0x8F` quando a tela Info Car abre. O 308 OS **não deve** duplicar essas perguntas enquanto não houver autorização e contrato. Offline, somente replay de logs reais.
- Para OBD, nenhuma mudança automática em `ATSP` ou sequência de fast init sem prova do adaptador/ECU. Experimentar em replay e testes com conectores falsos, preservando leitura somente de PIDs permitidos.

## Compatibilidade com `carconfig`

`com.nwd.can.setting` usa `android.uid.system` e fica em `carconfig`. Nossa `system.img` não substitui sua assinatura nem sua partição. NÃO assumir que `priv-app`, `READ_LOGS` ou uma imagem com root nos dá acesso a `TripInfo` via Binder. Qualquer comunicação com o serviço OEM deve ser mapeada e comprovada com manifests/jadx. Diagnóstico de Trip A/B pode depender da tela OEM estar aberta; expor status “aguardando dados do Info Car” em vez de valores fictícios.

## Segurança e modo de falha

Todas as pontes são não intrusivas por padrão. Exceções: controles de rádio/áudio/telefone **só** após clique do usuário e pelas APIs OEM permitidas, com proteção de ré e chamada. Se uma ponte falhar, a UI mostra limitação, mas serviços originais continuam. Se a trava do OBD falhar, **não conectar** nem escrever viagem. Logs redigem MAC completo, nome e número de telefone.
