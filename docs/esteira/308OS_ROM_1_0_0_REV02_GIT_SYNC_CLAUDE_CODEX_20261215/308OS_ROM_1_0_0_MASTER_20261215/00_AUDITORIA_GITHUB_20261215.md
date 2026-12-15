# Auditoria de delta da `main` — 15/12/2026

## Fonte e recorte da auditoria
- Repo: `https://github.com/brunosousa6/308OS`; branch remota `main`; **HEAD observado** `dc2b3e36f48e4afa0b97939746c1b5f7712897bc`.
- Pacote anterior ancorado em `d27f55a9a6c869beb0a2c0d920f57d363f23fb20` (HEAD antigo). Os commits apos ele foram incorporados na classificacao; **nao assumir este SHA como atual se o Claude iniciar em outro momento**.
- Fontes: arvore do GitHub, commits de `7bec53428` a `dc2b3e36`, docs e classes a seguir. Evidencia de codigo nao e evidencia de execucao no carro.
- A auditoria nao executou Gradle, GitHub Actions, `debugfs`, firmware original, ADB ou hardware; bytes proprietarios so estao no PC do usuario.

## O que JA EXISTE no GitHub e NAO deve ser recriado
| Frente | Evidencia concreta no repo | Estado/limite |
|---|---|---|
| Patch SPP dual-pass | `tools/re/gocsdk/build_nativeexp_candidate.py`, `rom/nativeexp_approval.py`, `rom/rom09_nativeexp_approval.json`, `rom/inject.sh` (ultimo fix `dc2b3e36`) | Pipeline e verificacao de janela de 30 bytes implementados; o binario nao foi provado no carro. |
| ROM 0.9 nativeexp | `rom/308os-7.1-0.9-nativeexp.json`, `rom/build_09.sh`, `rom/ota/stage_09.py`, overlay | Receita e staging prontos para execucao offline; **imagem construida e instalacao nao comprovadas**. Reusar na 1.0, nao fazer builder alternativo. |
| 308 Audio transacional/Undo | `AudioUndoPlanner`, `AudioUndoRunner`, `SaveProfileCoordinator`, `AudioProfileStore`, `NativeAudioBootCoordinator` | Implementacao existente; testar falhas de transacao e leitura, nao criar segundos stores. |
| Leitura TX7 NWD | `NativeAudioActiveRead`, `NwdMediaGuard`, `NwdMediaBinderLink`, `NwdMediaControl`, `ADR-020` | Suportado no codigo de leitura; **nao confirmado na central**. |
| Calibracao Trip A | `TripCalibrationMath`, `TripCalibrationSampler`, `CalibrationLedger`, `CalibrationPanel` | Base implementada; painel ainda exibe literais `—` para litros SpeedDensity/candidato. Integrar, nao duplicar calculador. |
| Consulta Trip A ativa | `NwdTripQueryTransport`, `RealModeGate`, `TripQueryConsent`, overlay nativeexp | Piloto sob consentimento existe; nao declarar taxa/consumo reais sem campo. Consulta `0x34` nao zera trip. |
| Reset Trip A | `TripAResetCoordinator`, testes, `docs/rom09/TRIP_A_RESET_CAN.md` | **Apenas coordenador/estado; transporte de escrita ausente** (`RESET_CAN_PENDENTE`), sem comando/frame provado. |
| Conexoes | `ConnectionDashboardPresenter`, `ConnectionsViewModel`, `SafeActionGate`, tela Bluetooth existente | UI/diagnosticos existem; delta para diferenciar ACL/SPP, nao nova tela. |
| Cockpit/AA/Trip e input base | `HomeScreen`, `CockpitV3Layout`, `NwdTripFrame`, `TripRaiseDelta`, `SteeringKeyMap`, `MediaKeyRoutingPolicy` | Reuso obrigatorio, nao rewrites. |
| Infra QA | `.github/workflows/ci.yml`, testes Android/Python/PowerShell e `android/nwdsim` | CI definido; **status do novo HEAD ainda deve ser conferido**. |

## O que deve continuar como DESENVOLVIMENTO REAL
- **Wheel Control V2**: coordenador unico, evento tipado, garantia 2 cliques, tela Learn/Diagnostico. Reusar `KeyEventReceiver`, `KeyEventAdapter`, `SteeringKeyMap`, AA service/key policy e AIDL existente.
- **BlackBox**: recorder circular, incidentes, redacao de dados, ZIP e UI; ainda ausente como modulo de producao.
- **Smart Audio/volume por velocidade**: controlador com um owner e comportamento fisico/AA/FM bem delimitado; respeitar audio NWD global ja existente.
- **Trip A integracao**: ligar `TripCalibrationSampler` ao fluxo real, demonstrar criterio de qualidade e UI Raio-X. Nao inventar reset CAN.
- **ROM 1.0**: versionamento, receita/staging/manifesto sob camada estreita em cima do pipeline `nativeexp` 0.9. Sem duplicar o patch.
- **UX/ergonomia**: apenas telas realmente faltantes ou bugs medidos na Home/Cockpit/Audio/Conexoes.

## Provas que NAO existem nesta auditoria
- `BT_PATCH_PROVEN`, boot da ROM nativeexp, campo Android BT/OBD apos patch, validade de TX7 no aparelho.
- Reset por CAN da Trip A; identificacao validada de `0x33`; compatibilidade para escrita `0xA6` do relogio; tensao real validada.
- Recovery sem Android e restauracao real da imagem original, testes de 20 ciclos BT e 40 cliques duplos.
- Build 1.0 final, imagem `system.img`, OTA assinada, USB final. O pacote ZIP aqui **nao e ROM**.

## Mudanca no requisito original
O pacote antigo falava em **implementar 148 itens**. Isto foi RETIRADO. Agora o arquivo `06_BACKLOG_MASTER.csv` mantem as 148 entradas para rastreio e classifica a acao. Somente `06_BACKLOG_EXECUTAVEL.csv` orienta a fila; itens `REAPROVEITAR`, `CAMPO_PENDENTE` e `PROTOCOLO_PENDENTE` nao vao para executores como codigo novo. Em todos os casos, revalidar o estado ao iniciar contra `origin/main`.

**Fonte externa consultada**: `https://api.github.com/repos/brunosousa6/308OS/commits?sha=main&per_page=30` e arvore GitHub na data; os respectivos arquivos e commits sao as provas, nao suposicoes.
