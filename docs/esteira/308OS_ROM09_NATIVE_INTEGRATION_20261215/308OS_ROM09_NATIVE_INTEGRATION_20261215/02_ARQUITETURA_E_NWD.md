# Arquitetura ROM 0.9: desacoplamento progressivo da NWD

## Camadas propostas

```
308OS HOME / 308 Audio / Conexoes / Viagens / AA
                    |
               308 Core API
       AudioFacade | BtFacade | VehicleFacade
                    |
         308 System Bridge (minimo, futuro)
                    |
NWD setting.service | bt.bc03/GOC | kernel/MCU | radio.service
                    |
       PT2313 / XR829 / QN8035 / camera / Raise CAN
```

O `308 System Bridge` nao e uma autorizacao generica para root: deve ter interface pequena, tipada, validação de caller/args, log de auditoria, estado da marcha a re e da chamada, bloqueio a comandos perigosos e test suite. Implementar apenas operacoes que o app nao consiga realizar por interfaces existentes e depois de validar necessidade de privilegio.

## Matriz de migracao

| Componente | 0.9 primeira candidata | Independencia posterior | Regra |
|---|---|---|---|
| `br.os308.shell` | novo UI principal; preservar assinatura e migracao de dados | 308OS OS-level Shell | piso versionCode >= APK instalado, rollback sem wipe |
| `com.nwd.audioset` | manter instalado como fallback; ocultar **atalhos** e usar 308 Audio | possivel desativar **apenas Activity** isolada apos prova | NAO desinstalar pacote na ROM09 |
| `com.nwd.setting.service` | manter como controlador validado de volume/EQ/MCU | ponte nativa com contrato e testes de campo | necessario ao audio/re/power |
| `gocsdk_xr829`, `com.bt.bc03` | investigar e patch cirurgico versionado com hash | Fluoride + `libbt-vendor` em laboratorio | NUNCA duas stacks no ttyS1 simultaneamente |
| `com.nwd.android.phone`, `com.nwd.bt.music` | backends de telefone/midia preservados; UI nossa | substituir apos HFP/SCO/AVRCP provados | chamadas nao podem falhar |
| `com.nwd.radio.service` | preservar, 308OS Radio como UI | controle do QN8035 quando mapeado | manter FM e favoritos |
| `com.nwd.backcar`, `com.nwd.kernel`, `com.nwd.can.setting` | preservar intactos | manter ou substituir so com bancada + cobertura integral | re, MCU e CAN sao criticos |
| `com.android.launcher` | HOME de emergencia preservada | sempre fallback | nunca remover |
| Chrome/YouTube/DVD/TV | avaliacao por uso/dependencias | apenas desativacao reversivel provada | otimizacao nao e gate P0 |

## Estrategia D0-D3

- **D0 (ROM 0.9):** mudar ownership da UI, os backends NWD permanecem. Bluetooth corrigido no componente proprietario somente se o patch for demonstrado; caso contrario o diagnostico bloqueia o release 'BT corrigido'.
- **D1:** facades com estados tipados: `AVAILABLE`, `UNAVAILABLE`, `STALE`, `PENDING`, `FAILED`, `REQUIRES_NATIVE` e timestamps. Dados observados de NWD + dados efetivamente controlados.
- **D2:** bridge privilegiada com escopo estreito para necessidades comprovadas. Nada de root via app ou SELinux permissivo por padrao.
- **D3:** pilha independente de radio/BT/audio apenas onde existir substituto testado em hardware. Pesquisar Android moderno em branch separada.

## Fonte ativa de audio

Unificar a selecao de fonte: AA, FM, musica BT nativa, player local, chamada/voz de navegacao. `SourceOfTruth` deve priorizar telemetria real, no caso do FM via `NwdRadioCommands`, do BT via NWD, do AA via `EmbeddedAaProjection`. Nao exibir controle de DSP que nao tenha sessao de audio acessivel.

## Proibicoes

- Nao remover ou desativar o servico NWD de audio ao remover sua tela.
- Nao modificar CAN TX, freio, airbag, ECU, MPU/MCU ou comandos de marcha a re.
- Nao registrar claims de DSP completo, 32 bandas ou Bass Boost analogico sem prova.
- Nao tornar bootloader/recovery/systemui inacessiveis. Preservar `com.android.launcher` como HOME de retorno.
