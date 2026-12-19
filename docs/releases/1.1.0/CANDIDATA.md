# Candidata 1.1.0 (APK): medir e congelar — card C27

Estado: **CONGELADA SÓ COMO CANDIDATA A APK, NÃO A ROM.** Nenhum gate de gravação (G1 a G7) foi cumprido.
Tudo que veio do emulador está marcado EMULADOR e não é prova de campo. Nenhum item abaixo é "FEITO_CAMPO".

## 1. Identidade da candidata

| Item | Valor |
|---|---|
| Commit medido (HEAD no momento) | `94bddc4b4c819b1e1f24ad28b23bdcaf83208326` (`feat(C23): aviso de radar na Home e sobre o Android Auto embutido`) |
| Como foi construído | `git archive 94bddc4` para uma pasta descartável (árvore limpa, sem alterações locais de outros agentes), `JAVA 17`, mesma chave debug deste PC |
| `version.properties` neste commit | `VERSION_CODE=106`, sufixo `-onda2`. **O bump para vc107 ainda não está no commit medido.** A candidata não tem versionCode próprio até o bump. |
| APK launcher (normal, build limpo) | 11.630.140 bytes, SHA-256 `28162c5b4bb3bbc1751f1364bead849316183e3c7f024df60025a549587b59a9` |
| APK eval (build incremental, só para os testes) | SHA-256 `8de1df75918dffc36f279945bbb21a1bf643320445ac12c05ee2f032f668efcf` |
| Build intermediário medido antes | `e30c0a9` (C41): launcher 11.613.756 bytes, SHA-256 `a176a0b7a7874644d7177d45635bcab24c6ad875c9786da2dbb536a08912e181` |
| Base da 1.0 usada nas comparações | `backups/apk/103_launcher_d74d5edf9e0c.apk` (vc103, 11.466.108 bytes, SHA-256 `d74d5edf9e0c481ab4c5df46b16a8ae1ec86a6951465fbe1fba8626d911d207e`), rebuild do commit `59ffe51` para o emulador |
| O APK TESTE (`-Pteste308=true`) | Não foi gerado aqui. Só foi rodada a suíte JVM nesse modo (ver 2.4). |

Os APK acima ficam fora do Git. O SHA-256 do APK que for para o carro deve ser regravado no fechamento, depois do bump e do último card.

## 2. Portões offline (commit `94bddc4`)

| Portão | Resultado | Observação |
|---|---|---|
| `python -m unittest discover -s tests` | **VERMELHO: 1159 testes, 6 falhas, 8 pulados** (saída em `diagnostics/c27_emu_20261219/medidas/python_unittest_94bddc4.txt`) | Confirmado de novo com a árvore limpa: `python -m unittest tests.test_fe_frozen_paths tests.test_rom06_commands` falha nos mesmos 6. Detalhe em 2.1. |
| `pwsh tests/test_scripts.ps1` | **VERDE: 264 passaram, 0 falharam** | 1 SKIP: APKs reais ausentes em `backups/apk` (fora do Git). |
| `gradlew :app:testEvalDebugUnitTest` | **VERDE: 3001 testes, 0 falhas, 0 erros, 1 pulado** | O pulado é `NavigationDemoScenariosTest.cenariosDoPacoteConcordamComOJson` (o JSON fica em `docs/esteira/`, que a minha cópia descartável não tinha; no repositório ele é rastreado, então no checkout completo não pula). Não é teste novo pulado. |
| `gradlew :app:lintEvalDebug` | **VERDE: 0 erros, 162 avisos** (mais 2 erros e 71 avisos filtrados pela baseline existente) | Sem novo erro fora da baseline. |
| `assembleLauncherDebug` / `assembleEvalDebug` | verde | Gradle: `BUILD SUCCESSFUL`, `EXIT=0`. |

### 2.1 As 6 falhas do Python (o portão não está verde)

1. `test_fe_frozen_paths.test_caminhos_congelados_sem_alteracao`: 8 caminhos congelados mudaram desde a BASE `059ccf9` (`aaengine/build.gradle`, `EngineState.kt`, `EngineLogicTest.kt`, `AndroidManifest.xml`, `Prefs.java`, `BoardFeed.java`, `ObdGuard.java`, `VehicleApi.java`). Esperado: o Bruno atualiza a BASE no fechamento. Não mexi.
2. `test_fe_frozen_paths.test_gradle_assinatura_e_versao`: a linha nova `// acrescenta "-teste" ao versionName ...` no `build.gradle` (interruptor `-Pteste308`). Mesmo tratamento: a regra de congelamento precisa conhecer a mudança. Não mexi.
3. `test_rom06_commands.Encoder.test_catalogo_nao_tem_payload_para_ideias`: o catálogo agora usa `CommandMaturity.PARKED_PILOT_APPROVED` (C41), que o teste proíbe.
4. `test_rom06_commands.Encoder.test_nenhum_outro_literal_de_quadro_fora_do_encoder_e_da_guarda`: `NwdApkIdentity.java` tem um literal hexadecimal longo (identidade do APK da NWD por certificado) que a regex de "literal de quadro" confunde com payload.
5. `test_rom06_commands.Fronteiras.test_nenhum_byte_array_publico`: `NwdApkIdentity.Info(int versionCode, byte[] ...)` tem `byte[]` público.
6. `test_rom06_commands.Fronteiras.test_rx_so_le_do_store_e_nao_instala_tap`: o arquivo da Trip no pacote `vehicle.command` agora referencia `NwdTripStore`, que o teste proíbe.

Os itens 3 a 6 vêm do C41 (`e30c0a9`) e não são regressão de comportamento: são guardas de teste que ficaram desatualizadas em relação à decisão D6. Ou a guarda é atualizada com a exceção nominal (trio FD 04 8F 33/34/35 e identidade NWD), ou o código muda. Decisão do arquiteto (ver relatório). Enquanto isso o contrato "suítes verdes" **não** está cumprido.

### 2.2 Suíte JVM no modo TESTE (extra)

`gradlew -Pteste308=true :app:testEvalDebugUnitTest`: 3001 testes, **14 falhas** (BsiReaderGuardTest, CarDiaryHomeSwitchTest, FeatureSwitchesTest, RadarSwitchTest, LinkControllerTest, PhoneScreenModelTest, entre outros). São testes que afirmam "nasce desligado" sem o desvio `if (TESTE) return` que o `FactoryDefaultsTest` já tem. O CI roda o modo normal, então não bloqueia, mas o APK TESTE não tem a suíte verde como prova. Não corrigi (fora do escopo deste card).

## 3. Medidas no emulador (EMULADOR, não é a central)

Ambiente: AVD `os308_t3_71` (API 25, Android 7.1.1, x86_64, 1024x600, 160 dpi, 2 GB), `emulator-5676`, `-no-window`, gpu swiftshader. **x86_64 com swiftshader não equivale ao Allwinner T3 ARMv7.** Só a diferença 1.0 contra 1.1 no mesmo AVD e no mesmo roteiro tem valor. Para instalar no AVD, os dois APK foram reconstruídos com `-Pemu` (sem as `.so` ARMv7 do motor AA); o tamanho do APK abaixo é o de build normal.

Roteiro: `install -r -d`, `pm clear`, 3 partidas frias (`am start -W -S`, tempo pelo evento `am_activity_launch_time`), 30 s parado, `dumpsys meminfo br.os308.shell` (TOTAL PSS, KB), `dumpsys gfxinfo`. Dois ciclos completos (c e d) por variante; o ciclo c rodou com o PC carregado (suíte Python em paralelo), por isso é mais lento. Logs brutos em `diagnostics/c27_emu_20261219/medidas/` (fora do Git, a pasta `diagnostics/` é ignorada).

| Medida | 1.0 (vc103) | Candidata `94bddc4`, funções desligadas | Candidata, ponte do celular ligada | Aceite do card |
|---|---|---|---|---|
| PSS TOTAL, 30 s parado (KB, 2 ciclos) | 25.243 e 25.524 (média 25.384 ) | 26.197 e 26.410 (média 26.304) | 26.780 e 25.925 (média 26.353) | **PSS até 8 MB acima da 1.0** |
| Delta de PSS contra a média da 1.0 | referência | +920 KB | +969 KB (pior amostra isolada: +1,5 MB) | cumpre **no emulador**, parado, sem celular pareado |
| Partida fria, mediana de 6 eventos (ms, ciclo d, ciclo c) | 417 e 847 | 407 e 794 | 415 e 422 | sem piora visível |
| Tamanho do APK launcher (bytes) | 11.466.108 | 11.630.140 (+164.032, +1,43%) | igual | só comparar |
| gfxinfo parado (quadros lentos, p99) | 0 lentos, p99 6 a 7 ms | 0 lentos, p99 7 a 8 ms | 0 lentos, p99 7 a 8 ms | indicativo |

Medições anteriores no commit `e30c0a9` (só C11 a C13, C38, C41, C44, C46 dentro): PSS 25.691 e 25.853 (desligada), 25.788 e 25.284 (ponte ligada), contra 25.271 e 25.450 da 1.0 no mesmo AVD. Mesma conclusão.

Limites honestos dessas medidas:
- **Ponte ligada** aqui significa o serviço `PhoneLinkService` de pé (confirmado por `dumpsys activity services`), **sem celular pareado, sem mensagem e sem tráfego**. O aceite "PSS até 8 MB com a ponte ligada" está **cumprido só para o serviço ocioso, no emulador**. Com celular real, mensagens e voz ele fica **NÃO VERIFICADO** (F05, F06, F07, F08, F16).
- **CPU não foi medida** (o `top` do emulador não dá amostra útil e o x86 não representa o T3). Fica NÃO MEDIDO.
- **Troca de abas e jank** no emulador não foram medidos. O único número de jank que existe é o do carro, e é **REPROVADO** (F18, ver seção 5).
- **60 minutos de projeção** não foram feitos: exigem Android Auto com celular real. Fica como pendência de campo (F10, F16).
- A primeira partida após cada instalação é outlier (1,1 a 5,6 s); a mediana de 6 eventos já a absorve.

### 3.1 Capturas 1024x600 (EMULADOR)

Pasta `diagnostics/c27_emu_20261219/` (18 PNG, fora do Git): início, Carro, Ajustes (aparência, conexões, avançado em 5 rolagens, viagens, originais, som), Carro > Caixa CAN, Carro > Mais.
**Cobertura incompleta, não escrever como pronto.** A tela Caixa CAN saiu em "Desligada. Ligue em Ajustes > Caixa CAN.", ou seja, o estado de fábrica. A injeção das chaves ligadas por `shared_prefs` não apareceu nessa tela, então as telas Celular, Caixa CAN ligada, Radares e o botão de Trip **não têm captura válida**. O contrato pede captura de cada tela nova: **NÃO CUMPRIDO**. As capturas do build anterior (`e30c0a9`) e as do carro (`diagnostics/drive_20261218_1711/c30/`, F18) são as únicas evidências de tela.

## 4. O que entrou e o estado de fábrica

Lido do código em `94bddc4` (`Prefs.java`, `PhoneScreenModel.java`, `PhoneStatusModel.java`, `EngineState.kt`, `FactoryDefaultsTest`). No APK normal (`TESTE_308=false`) todas nascem desligadas; no APK TESTE nascem ligadas, e o valor que o usuário gravar sempre vence o padrão.

| Função (card) | Chave | APK normal | APK TESTE | Git | Teste automático | Campo | Reversão testada |
|---|---|---|---|---|---|---|---|
| Ponte com o celular (C11, C12, C13) | `phonelink_enabled` | desligada | ligada | sim | sim (JVM) | NAO_EXECUTADO (F05, F06, F16) | desligar a chave; só em emulador |
| Cartão de mensagem na Home, texto só parado (C14) | dentro da ponte; `phonelink_text_parked` padrão ligado | desligada (depende da ponte) | ligada | sim | sim | NAO_EXECUTADO (F07) | desligar a ponte |
| Ouvir (C15) | `phonelink_voice` | desligada | ligada | sim | sim | NAO_EXECUTADO (F08) | desligar a chave |
| Respostas prontas e voz pelo AA (C16) | `phonelink_replies` | desligada (depende da ponte) | ligada | sim | sim | NAO_EXECUTADO (F07, F08) | desligar a ponte |
| Bateria do celular e celular esquecido (C17) | `phonelink_forgotten_alert`; `ACC_OFF_PROVEN` | desligada, e **travada**: `ACC_OFF_PROVEN=false` | ligada; `ACC_OFF_PROVEN=true` só no TESTE | sim | sim | NAO_EXECUTADO (F08); ACC=0 **não provado** | voltar `ACC_OFF_PROVEN` a false |
| Chamadas pelo PhoneStatus (C18, C19) | `EngineState.PHONE_STATUS_ENABLED` | false | true | sim | sim | NAO_EXECUTADO (F09) | constante em false |
| Radares Pardal (C22, C23) | `radar_enabled` | desligada; sem a base no cartão nada aparece | ligada | sim (a base nunca vai ao Git) | sim | NAO_EXECUTADO (F11) | apagar a base do cartão; desligar |
| Caixa CAN ao vivo e eventos da tecla 0x20 (C39, C46) | `canbox_enabled` | desligada | ligada | sim | sim | NAO_EXECUTADO (F21) | desligar a chave |
| Botão Atualizar Trip e autonomia (C41) | `trip_query_enabled` | desligada | ligada | sim | sim (mas ver 2.1, itens 3 a 6) | NAO_EXECUTADO (F21) | desligar; `RealModeGate.tripButtonPermission` |
| Leitura da BSI (C38) | `bsi_enabled` | desligada | ligada, mas **sem cabo PSA DIAG a função diz "aguarda cabo PSA DIAG" e não envia nada** | sim | sim | NAO_EXECUTADO (F20) | desligar |
| Tanque calculado (C36) | `tank_enabled` | desligada | ligada | sim | sim | NAO_EXECUTADO (F19) | desligar |
| Diário na Home (C24) | `diary_home_enabled` | desligada | ligada | sim | sim | NAO_EXECUTADO (F12) | desligar |
| Apagar histórico de consumo (C29) | sem chave | ativa na tela de viagens (contrato da onda 1) | igual | sim | sim | NAO_EXECUTADO (F17) | APK anterior |
| Receita 1.1 com CanAllInOne original (C44b) | não é do APK; guarda na receita | n/a | n/a | sim (guarda e testes negativos; o APK da NWD fica fora do Git) | sim (Python) | NAO_EXECUTADO (F23, ver 6) | tirar a entrada da receita |
| Open Headunit (C21) | n/a | sem porte | sem porte | n/a | n/a | n/a | n/a |
| Aprender comando (C40) | n/a | **não feito**: depende da sessão no carro | idem | não | não | NAO_EXECUTADO (F21) | n/a |

"Pronto" no contrato é Git + teste + campo + reversão testada. **Nenhuma função acima está pronta**: todas falham no campo e a reversão só foi exercitada em teste. Não afirmar "pronto" para nenhuma.

Atenção ao contrato "com tudo desligado igual à 1.0" (F15): o manifesto do APK normal já traz a permissão `INTERNET` (decisão D1), e `PHONE_STATUS_ENABLED=false` e `ACC_OFF_PROVEN=false` são constantes de build, não chaves em Ajustes. A igualdade de comportamento só será provada pelo F15 no carro.

## 5. Estado do campo e gates da ROM

| Gate | Exigência | Estado | Quem destrava |
|---|---|---|---|
| G1 Volta garantida | F01 | Não feito | F01 |
| G2 Bluetooth | F03: 20 de 20 partidas | Não feito | F03 (C05) |
| G3 Testes de ROM no CI | C03 verde | Não feito (neste PC os testes de ROM do Python rodam, mas 4 testes de guarda estão vermelhos, ver 2.1) | CI verde no commit final |
| G4 Volume | C04 e F02 | Não feito | F02 |
| G5 Ondas | campo aprovado das funções ligadas | Não feito | F04 a F12, F15 a F17, F19 a F23 conforme o que ligar |
| G6 Imagem | diferença para a 1.0 só em APK, nome e recursos | Não feito | C28 (Bruno) |
| G7 Desempenho | PSS até 8 MB acima; AA sem piora em F10 | PSS: cumprido só no emulador, ocioso. F10: Não feito | F10 |

**F18 está REPROVADO (não é pendência):** 2026-12-18, 20 trocas de tela, 642 quadros, 51 lentos, p99 61 ms contra o limite de 32 ms (`diagnostics/drive_20261218_1711/c30/gfx.txt`), ligado ao C31. Nenhuma medida do emulador substitui esse número.

## 6. Pendências de campo (MATRIZ_CAMPO.csv, todas NAO_EXECUTADO)

F01 volta ao original e recovery; F02 volume inteligente 5 vezes; F03 20 partidas a frio; F04 calibração (3 janelas de 5 km); F05 prova de mesa com celular real (continua com o Bruno); F06 parear e 10 partidas com hotspot; F07 cartão de mensagem (individual, grupo, foto, áudio, figurinha, resposta); F08 Ouvir, chamada e ré durante a fala, bateria, esquecido; F09 chamadas e navegação pelo PhoneStatus; F10 30 min de Android Auto, CPU e travadas contra a 1.0 (e os 60 min de projeção do card); F11 30 km de radares conhecidos; F12 diário com hodômetro real por 2 semanas; F13 troca de assinatura (adiada pela D4); F14 gravação, releitura e 3 partidas; F15 ponte desligada por 1 dia; F16 internet do celular com a ponte ligada, 60 min sem queda; F17 apagar marcadas, mês, tudo e desfazer; F19 tanque do cheio ao cheio, 2 tanques; F20 nível real da BSI (precisa do cabo PSA DIAG); F21 Caixa CAN e botão da Trip, comando aprendido só depois do C40; F22 escuta do CAN de conforto; F23 ver abaixo.
Reprovado: F18.

Lacuna de rastreio: o card C44 aponta o campo **F23**, mas `TESTES/MATRIZ_CAMPO.csv` não tem a linha F23 (a matriz vai até F22). Incluir a linha antes do campo.

## 7. O que não foi testado e não deve ser escrito como pronto

- CPU (não medida); troca de abas e jank no emulador (não medidos); 60 min de projeção (não feitos).
- Capturas de Celular, Caixa CAN ligada, Radares e botão da Trip (sem captura válida).
- Ponte com celular real, mensagens, voz, ré durante a fala (emulador só testou o serviço ocioso).
- Aceite de PSS com a ponte ligada **sob mensagens reais** (só ocioso).
- Suíte JVM no modo TESTE (14 falhas esperadas por testes que não conhecem o interruptor).
- Assinatura do APK candidato: o build usa a chave debug deste PC, mas a comparação com a assinatura instalada (`7b38b249…eb681`) não foi refeita aqui.
- Reversão (voltar ao vc105/vc103): só pelo roteiro de `docs/RELEASE.md`; nenhuma reversão foi exercitada na central.

## 8. Divergência de escopo do card

O card lista `android/version.properties`, `CHANGELOG.md`, `STATUS.md`, `SESSION_HANDOFF.md` e `docs/releases/1.1.0/RC1.md`. Por instrução do coordenador, esta rodada produziu **só este arquivo** (e as evidências em `diagnostics/`). Nenhum dos cinco foi alterado, nenhum teste de caminhos congelados foi tocado e nenhuma imagem de ROM ou pendrive foi gerado (C28 é do Bruno).
