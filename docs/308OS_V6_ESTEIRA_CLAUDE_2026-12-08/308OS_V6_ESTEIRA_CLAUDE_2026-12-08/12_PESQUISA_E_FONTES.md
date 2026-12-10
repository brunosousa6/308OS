# V6 — Pesquisa externa + evidências do próprio projeto

**Método:** consultas a fontes primárias públicas de Android/SQLite/ELM e leitura do GitHub do usuário no HEAD auditado `1b72f55`. Uma fonte oficial comprova comportamento *genérico* de API, não que a central NWD siga aquele comportamento. Relatórios internos são histórico de medições, não garantia de resultado futuro.

## 1. O que a pesquisa realmente solucionou

| Questão | Resposta suportada | Nível | Aplicação à V6 |
|---|---|---|---|
| OBD: deve-se fixar CAN `ATSP6`? | Não; captura interna após DATA encontrou `ATDPN=A5`, KWP fast init. Protocolo fixo requer experimentação separada e 3 sessões. | Campo específico em relatório interno | O1, O2: rejeitar a hipótese antiga |
| O que significa `ATSTC8`? | Em chip ELM, `ATST` usa unidades ~4ms; `C8` nominal 800ms. Clones podem ignorar. Fabricante recomenda adaptação de tempo por padrão. | Datasheet primário | Medir tempo real, não interpretar `NO DATA` como resposta de ECU |
| Posso copiar SQLite com WAL vivo? | Não há garantia de cópia consistente. WAL é parte persistente e online backup é mecanismo seguro. | SQLite oficial | B1/B2: verificador, snapshot isolado, abortar se alteração |
| `run-as corrupt installation` significa APK corrompido? | Não necessariamente; `run-as` verifica caminho, owner/UID e modo de diretórios de dados. | Fonte AOSP | B2: inspeção somente leitura, não apagar app |
| Posso atualizar com APK assinado pelo CI? | Android exige mesmo certificado para atualização do pacote. CI pode usar outra debug key. | Android oficial | B3: verificação apksigner antes de qualquer instalador |
| Equalizer session 0 é solução universal? | Android desaconselha insert effects no mix global session 0 (depreciado). | Android oficial | S1: manter desabilitado, por sessão DSP/route |
| O `AudioTrack` mede xruns? | `getUnderrunCount` disponível desde API24, compatível com API25. | Android oficial | S1/S3: telemetria física |
| `BluetoothSocket.close` pode cancelar connect? | API documenta close a partir de outra thread, mas a NWD/GOC pode não obedecer imediatamente. | Android oficial + testes internos | O2: abort sticky, single flight, não bloquear UI |
| O Android pode receber botão de mídia pela MediaSession? | `MediaSession.Callback.onMediaButtonEvent()` (API21). Não é prova de que a NWD o encaminha; pode duplicar. | Android oficial | V1: rota alternativa experimental, não simultânea |
| Relógio confiável entre ACC/sleep? | `elapsedRealtime()` inclui deep sleep; tempo de parede não é monotônico. | Android oficial | C1, O1: validade por sinal |
| Um frame PSA-RE `0x305` vale para botão de volante? | Exemplo `0x305` documenta ÂNGULO do volante; não é código de mídia. | Repositório público de engenharia reversa | V1/C3: proibir inferência por semelhança |

## 2. Referências públicas — oficiais/primárias

1. **ELM Electronics ELM327L datasheet**, seção “Setting Timeouts - AT ST and AT AT Commands”, PDF, p. 54/96 (página indexada 53). https://www.elmelectronics.com/wp-content/uploads/2017/04/ELM327L_DSB.pdf — suporte à temporização e protocolos automáticos. Observação: adaptador comprado pode ser clone, portanto não se presume fidelidade elétrica/protocolo.
2. **SQLite WAL**, https://www.sqlite.org/wal.html — `-wal` integra o estado do banco e não pode ser separado arbitrariamente.
3. **SQLite Online Backup API**, https://www.sqlite.org/backup.html — backup consistente de banco com conexões.
4. **SQLite How To Corrupt**, https://www.sqlite.org/howtocorrupt.html — riscos de copiar banco enquanto escrituras ocorrem.
5. **AOSP `run-as` (código de referência)**, https://android.googlesource.com/platform/system/core/+/dfa1d5f/run-as/run-as.cpp — `check_data_path`, owner/mode e mensagem “corrupt installation”; não prova exatamente o binário OEM do dispositivo.
6. **Android - app signing**, https://developer.android.com/studio/publish/app-signing — certificado igual para update.
7. **Android BluetoothSocket**, https://developer.android.com/reference/android/bluetooth/BluetoothSocket — `connect` bloqueante, `close` cancela em thread separada.
8. **Android Bluetooth connections**, https://developer.android.com/develop/connectivity/bluetooth/connect-bluetooth-devices — single-thread e `cancelDiscovery` antes de conectar; avaliar interferência em NWD.
9. **Android AudioEffect**, https://developer.android.com/reference/android/media/audiofx/AudioEffect — efeitos por ID de sessão, session 0 deprecated.
10. **Android AudioTrack**, https://developer.android.com/reference/android/media/AudioTrack — `getUnderrunCount` API24, `setBufferSizeInFrames`.
11. **Android MediaSession.Callback**, https://developer.android.com/reference/android/media/session/MediaSession.Callback — `onMediaButtonEvent` API21 (não garante NWD).
12. **Android SystemClock**, https://developer.android.com/reference/android/os/SystemClock — `elapsedRealtime` inclui sono.
13. **Android ANRs**, https://developer.android.com/topic/performance/issues/anr — input dispatch ~5s e main thread.
14. **PSA-RE**, https://github.com/prototux/PSA-RE — documentação aberta de arquitetura/frames, não valida comandos Raise.

## 3. Evidência interna que antecede a pesquisa pública

| Tema | Arquivo do GitHub main | Estado relatado |
|---|---|---|
| Baseline/CI | `docs/plans/v4/V5_RELATORIO_FINAL.md` | vc32 candidato OFFLINE, CI verde, físico não tocado |
| Candidato/guardas | `docs/testing/VISITA_0.8.2_V5.md` | HOME vc27, Eval vc31 no último campo; snapshot bloqueado |
| Snapshot | `docs/plans/v4/V5_BACKUP_DIAGNOSTICO.md` | 40/40 AVD positivos, NWD toybox/SELinux sem prova |
| Relaunch e OBD | `docs/reviews/V5_A5_LOGS_DIAGNOSTICO.md` | processo antigo duplicado, OBD baseline reprovado |
| ELM protocolo | `docs/research/ELM_STABILITY_ANALYSIS.md` | A5 após DATA, A6 superado |
| Matriz CAN | `docs/research/CAN01_MATRIZ_LATENCIA.md` | Binder/broadcast/logcat; trip dependente da NWD |
| Raise | `docs/research/NWD_CANSETTING_RE_2.md` | consulta NWD 0x8F por UI nativa, 0x34 espontâneo às vezes |
| TX5 | `docs/research/P2_15_TX5_ALTERNATIVAS.md` | formato de buffer para pesquisa, TX não autorizado |
| Ajustes originais | `docs/research/P2_14_PAINEL_VOLANTE.md` | hora da tela superior não demonstrada no perfil keep |
| Volante | `keys/SteeringKeyMap.java` e `keys/KeyEventReceiver.java` | mapping produção vazio |
| Áudio | `docs/research/AUDIO_DSP.md` + `screens/audio/SourceStatus.java` | DSP apenas fontes próprias, NWD fora |
| UI V5 | `docs/plans/v4/V5_UI_CAPTURAS.md` | proveniência ainda parcial AA/Dividido |
| ADR de limites | `docs/decisions/ADR-004`, `ADR-006`, `ADR-008`, `ADR-009`, `ADR-014`, `ADR-018` | leitura CAN e exceções de mídia governadas; 018 não aprovada |

## 4. Ordem de confiança dos argumentos

- **CONFIRMADO_EM_CODIGO**: leitura do código versionado. Não prova efeito no carro.
- **CONFIRMADO_EM_CAMPO**: log/sinal físico com data, versão e proveniência legíveis. Não garante versão nova.
- **FONTE_PUBLICA_PRIMARIA**: mecanismo Android/ELM/SQLite, não NWD específica.
- **PROVAVEL**: causa lógica com evidência, mas ainda sem medição discriminante.
- **NAO_VERIFICADO**: recurso sem observação. Não promover.
- **PROPOSTA**: solução desenhada e gated. Não usar “implementado” para ela.

## 5. Pontos que a pesquisa NÃO resolve sozinha

A qualidade do adaptador ELM, latência da caixa Raise em movimento, dinâmica do gocsdk, bytes e sentido das teclas NWD, comportamento da tela superior original, efeito audível do chip de áudio, compatibilidade dos codecs/USB do T3, SELinux/timing do snapshot real e restauração física continuam exigindo medição. O pacote não autoriza preencher isso com inferências.
