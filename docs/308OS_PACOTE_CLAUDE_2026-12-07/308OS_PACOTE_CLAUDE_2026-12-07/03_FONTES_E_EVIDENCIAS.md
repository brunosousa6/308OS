# Fontes e evidências do pacote

Consulta realizada em 07/12/2026. A revisão do código foi fixada no SHA abaixo; o Claude deve reconciliar mudanças posteriores antes de implementar. Documentos de campo citados são registros do projeto. Os logs originais e APKs decompilados não foram integralmente revalidados para a criação deste pacote.

## 1. Repositório de produto

**308OS:** <https://github.com/brunosousa6/308OS>  
**Base:** `1f1526e54c1cdad97fee5f6414c7f965f618d9eb`.

| Evidência | Link na base examinada |
|---|---|
| Estado e pendências da última visita | [SESSION_HANDOFF.md](https://github.com/brunosousa6/308OS/blob/1f1526e54c1cdad97fee5f6414c7f965f618d9eb/SESSION_HANDOFF.md) |
| Diário e resultados registrados | [STATUS.md](https://github.com/brunosousa6/308OS/blob/1f1526e54c1cdad97fee5f6414c7f965f618d9eb/STATUS.md) |
| Regras da sessão | [CLAUDE.md](https://github.com/brunosousa6/308OS/blob/1f1526e54c1cdad97fee5f6414c7f965f618d9eb/CLAUDE.md) |
| Economia, modelos e ferramentas | [DIRETRIZES_EXECUCAO_ECONOMIA.md](https://github.com/brunosousa6/308OS/blob/1f1526e54c1cdad97fee5f6414c7f965f618d9eb/docs/DIRETRIZES_EXECUCAO_ECONOMIA.md), [AI_EFFICIENCY.md](https://github.com/brunosousa6/308OS/blob/1f1526e54c1cdad97fee5f6414c7f965f618d9eb/docs/AI_EFFICIENCY.md) |
| Consulta Trip no NWD | [NWD_TRIPINFO_RE.md](https://github.com/brunosousa6/308OS/blob/1f1526e54c1cdad97fee5f6414c7f965f618d9eb/docs/research/NWD_TRIPINFO_RE.md), [NWD_CANSETTING_RE_2.md](https://github.com/brunosousa6/308OS/blob/1f1526e54c1cdad97fee5f6414c7f965f618d9eb/docs/research/NWD_CANSETTING_RE_2.md) |
| Restrições específicas de CAN/TX | [DIRETRIZES_ESTEIRA.md](https://github.com/brunosousa6/308OS/blob/1f1526e54c1cdad97fee5f6414c7f965f618d9eb/docs/DIRETRIZES_ESTEIRA.md), [ADR-004](https://github.com/brunosousa6/308OS/blob/1f1526e54c1cdad97fee5f6414c7f965f618d9eb/docs/decisions/ADR-004-veiculo-somente-leitura.md), [ADR-006](https://github.com/brunosousa6/308OS/blob/1f1526e54c1cdad97fee5f6414c7f965f618d9eb/docs/decisions/ADR-006-nwd-can-leitura-por-callback.md) |
| Perfil OBD antigo que precisa de ressalva | [ELM_STABILITY_ANALYSIS.md](https://github.com/brunosousa6/308OS/blob/1f1526e54c1cdad97fee5f6414c7f965f618d9eb/docs/research/ELM_STABILITY_ANALYSIS.md) |
| Origem do motor AA | [NOTICE](https://github.com/brunosousa6/308OS/blob/1f1526e54c1cdad97fee5f6414c7f965f618d9eb/android/aaengine/NOTICE) |
| Gate completo real | [ci.yml](https://github.com/brunosousa6/308OS/blob/1f1526e54c1cdad97fee5f6414c7f965f618d9eb/.github/workflows/ci.yml) |

### Código focal da revisão

Prefixo dos arquivos de produção abaixo: `android/app/src/main/java/br/os308/shell/`.

| Achado | Arquivos e pontos de busca na base |
|---|---|
| CAN retido por até 30 s e idade individual | `vehicle/NwdCanProvider.java` (`STALE_MS`, construção do snapshot); `vehicle/NwdCarMerger.java` (timestamps, merge e `fresh`); `vehicle/BoardModel.java` (`Src.ageOf`, seleção de fonte e integração) |
| Combustível ausente durante parada | `vehicle/TripEstimator.java`; `vehicle/BoardFeed.java`; `vehicle/MyTripService.java`; `vehicle/MyTripRecorder.java`; `vehicle/MyTrip.java` (cobertura/incomplete/custo) |
| Cobertura não comprova precisão do consumo estimado | `vehicle/SpeedDensity.java`, constante `VE = 0.80` e comentário de calibração não comprovada no carro |
| Histórico e migração | `vehicle/SqliteTripRepository.java`; `screens/HistoryScreen.java`; `vehicle/TripRepository.java` |
| Escopo e vencimento no AA | `widget/AaTripColumn.java`; `vehicle/BoardModel.java` |
| Guarda de consultas | `vehicle/NwdTxGuard.java`; `NwdTxGuardTest.java` em testes |
| Referência nativa e UI do EQ | `media/NwdMediaControl.java`; `screens/EqScreen.java`; `screens/audio/SourceStatus.java` |
| Rota de mídia e chamada | `media/MediaHub.java`; `projection/EmbeddedAaProjection.java`; `vehicle/CallMonitor.java`; serviço em `android/aaengine/` |
| Configurações originais | `core/Apps.java`; `screens/SettingsScreen.java`; `screens/AppsScreen.java` |

Os intervalos de linha mudam quando o Claude integra correções; prefira símbolos e links fixados. Não use um número de linha da revisão como prova sobre um HEAD diferente.

## 2. Referências externas essenciais

### Open Headunit — a base já incorporada

- Repositório: <https://github.com/andreknieriem/open-headunit>.
- Revisão: `388a2a2f293ba55c98af425cad65dbc198062c99`, 4.2.0-beta1, igual ao NOTICE atual do 308OS.
- Licença consultada: [AGPL-3.0](https://github.com/andreknieriem/open-headunit/blob/388a2a2f293ba55c98af425cad65dbc198062c99/LICENSE). Preserve avisos e atribuições existentes; não trate como MIT/Apache.
- Entrada NWD: [CarKeyBroadcastReceiver.kt](https://github.com/andreknieriem/open-headunit/blob/388a2a2f293ba55c98af425cad65dbc198062c99/app/src/main/java/com/andrerinas/openheadunit/connection/carkey/CarKeyBroadcastReceiver.kt), caso `com.nwd.action.ACTION_KEY_VALUE`.
- Ciclo dos receptores: [CarKeysManager.kt](https://github.com/andreknieriem/open-headunit/blob/388a2a2f293ba55c98af425cad65dbc198062c99/app/src/main/java/com/andrerinas/openheadunit/connection/carkey/CarKeysManager.kt).
- Sessão de mídia: [AapService.kt](https://github.com/andreknieriem/open-headunit/blob/388a2a2f293ba55c98af425cad65dbc198062c99/app/src/main/java/com/andrerinas/openheadunit/aap/AapService.kt), `setupMediaSession`.

Uso: adaptar componentes mínimos após observar o evento NWD. O handler upstream lê `extra_key_value`, mas não resolve `extra_key_type` do carro. Não copiar serviço inteiro, UI, Bluetooth ou hacks de outros fabricantes. Suporte de plataforma no upstream não equivale a validação física da K2001N.

### PSA-RE — candidatos do barramento do veículo

- Repositório e revisão: <https://github.com/prototux/PSA-RE/tree/67f7581e7622410efdbb29c7eda3b86982b9b450>.
- Licença: [Apache-2.0](https://github.com/prototux/PSA-RE/blob/67f7581e7622410efdbb29c7eda3b86982b9b450/LICENCE).
- Entradas úteis: `cars/T7.yml`, `architectures.yml`, `buses/AEE2004.ev/` e herança de `AEE2004.full`.
- No 308OS: `tools/psa_re_extract.py`, `vehicle/psa` e `docs/research/PSA_AEE2004EV.md`.

Uso: unidades, sinais candidatos e arquiteturas. Não transforma um identificador do CAN do carro em comando UART Raise e não comprova que a caixa retransmite o sinal.

### AOSP Android 7.1.1 — APIs da plataforma exata

- Revisão: <https://github.com/aosp-mirror/platform_frameworks_base/tree/android-7.1.1_r1>.
- Arquivos: [MediaSession.java](https://github.com/aosp-mirror/platform_frameworks_base/blob/android-7.1.1_r1/media/java/android/media/session/MediaSession.java), [KeyEvent.java](https://github.com/aosp-mirror/platform_frameworks_base/blob/android-7.1.1_r1/core/java/android/view/KeyEvent.java), [AudioManager.java](https://github.com/aosp-mirror/platform_frameworks_base/blob/android-7.1.1_r1/media/java/android/media/AudioManager.java).
- Licença dos cabeçalhos consultados: Apache-2.0.

Uso: sessão de mídia, evento, repetição e foco compatíveis com API25. Não usar `AudioFocusRequest` de API26 como único caminho e não portar serviços do framework para o app.

### ELM Electronics — protocolo observado

- Documento: <https://www.elmelectronics.com/wp-content/uploads/2017/01/ELM327DS.pdf>.
- Revisão efetivamente consultada: **ELM327DSK**, 95 páginas. Não rotular esse PDF como “v2.3” apenas pelo site atual do produto.
- Referências: `ATDPN` na página impressa 17; protocolo 5 na 26; tempos e seleção de protocolo nas 27–28.

O prefixo A indica seleção automática; o protocolo 5 é ISO 14230-4 KWP fast init, 10,4 kbaud. `ATSP` e `ATTP` têm diferenças de persistência; memória habilitada pode salvar protocolo encontrado. Não vender `ATTP5` como garantia de zero persistência. Este é um documento técnico, não um repositório com licença de software livre.

## 3. Referências opcionais, somente se responderem a uma falha concreta

| Fonte | Revisão/licença consultada | Uso limitado |
|---|---|---|
| [python-OBD](https://github.com/brendan-w/python-OBD/tree/a378bdd81d58c67d08050e4244173a9a7dbda73d) | `a378bdd81d58c67d08050e4244173a9a7dbda73d`, 0.7.3; `pyproject.toml` declara GPL-2.0-only, alguns cabeçalhos dizem 2 ou posterior | Referência de `obd/elm327.py`, KWP e inicialização; sem runtime Python no Android e sem segundo cliente simultâneo |
| [W3C Audio EQ Cookbook](https://www.w3.org/TR/2021/NOTE-audio-eq-cookbook-20210608/) | Nota de 08/06/2021; W3C Software and Document License 2015 | Matemática de filtros, normalização e resposta; não é diagnóstico de roteamento/volume nativo |
| [DSPFilters](https://github.com/vinniefalco/DSPFilters/tree/acc49170e79a94fcb9c04b8a2116e9f8dffd1c7d) | `acc49170e79a94fcb9c04b8a2116e9f8dffd1c7d`; filtros MIT | Referência de suavização se houver estalo por parâmetro; não adicionar C++/JNI ou demo JUCE ao app |

O `status()` de uma biblioteca de referência não substitui validade contínua dos dados. A [documentação de conexões do python-OBD](https://python-obd.readthedocs.io/en/latest/Connections/) alerta para seu estado definido na conexão. Use esta observação para comparar arquitetura, sem presumir que a biblioteca resolve a pilha GOC.

Não há necessidade de introduzir firmware PSACANBridge/PSAVanCanBridge, trocar a Raise ou criar um projeto OpenAuto nesta entrega. As funções originais de hora/display devem ser recuperadas pela integração NWD existente.

## 4. Ferramentas/skills — origem, sem atualização obrigatória

As revisões abaixo foram consultadas para identificar os projetos, não testadas/instaladas nesta sessão. **A versão em uso no PC continua sendo a referência operacional** e deve ser registrada. Não faça upgrade geral para coincidir com esta tabela.

| Projeto | Revisão consultada em 07/12/2026 | Licença indicada pelo repositório |
|---|---|---|
| [RTK](https://github.com/rtk-ai/rtk) | `15bbde24ccd73d2c823edafad5037915133fed47` | Apache-2.0 |
| [Graphify](https://github.com/Graphify-Labs/graphify) | `da1245e367935c31d41d6ec99d9d9b6f6f213134` | Apache-2.0 |
| [Superpowers](https://github.com/obra/superpowers) | `22f0b463e7a5e579904dd6211a520321035526f7` | MIT |
| [Caveman](https://github.com/JuliusBrussee/caveman) | `c1b12c1771c2314a7f2ea0ec7d503f50e323f6c4` | Apache-2.0 |

`skills-lock.json` do 308OS registra `find-skills`, proveniente de `vercel-labs/skills` no commit `e7fd0e9e52f029fe87729d8185cb8caf7049f678`. Isso não é prova de que os quatro plugins acima estejam expostos na sessão atual. Inspecione as skills/ferramentas disponíveis antes de invocar.

### Configuração de modelo e esforço

Fontes oficiais consultadas: [subagentes do Claude Code](https://code.claude.com/docs/en/sub-agents) e [modelos/esforço](https://code.claude.com/docs/en/model-config). Os controles aceitos dependem do cliente/modelo. Verifique a versão instalada, os aliases resolvidos e o esforço efetivo. Não altere permissões globais nem suponha que a frase “use pouco esforço” configure a API. A divisão Opus/Sonnet/Haiku e o máximo de três subagentes neste pacote são a política de execução escolhida para o 308OS.
