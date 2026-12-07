# V3-14 — revisão independente do código de produção

**Execução:** 2026-12-07 · **Modelo/esforço aplicado:** `gpt-6-luna` / `high` (revisão complexa delimitada; conforme ferramenta de colaboração).
**Escopo:** V3-03, V3-05, V3-06, V3-07/08, V3-09 e V3-10/11. Revisão estática dos diffs contra `HEAD`, sem acessar dispositivo.

## Achados

### Importante — resolvido durante a revisão

- `AaTripColumn`: a apresentação Motor originalmente rotulava os valores pelos índices sequenciais enquanto renderizava os índices 0/2/4 de `ObdEngineView.tcColumn`. Isso exibia Carga sobre a temperatura e Arrefecimento sobre a bateria. Corrigido com `motorRowForDisplay()` compartilhado por rótulos e valores, com teste em `AaPresentationModeTest`.
- `MainActivity.tabFor`: Som (`eq`) perdeu a aba principal Mídia e a direção de transição recebia índice `-1`. Corrigido para herdar `music`; o segmento interno Som continua selecionado.

### Menor — resolvido durante a revisão

- `SettingsScreen.CategoryLayout.addView()` não reconhecia o cabeçalho “Fonte de dados do veículo” e o bloco herdava a categoria Avançado. O principal incluiu esse prefixo em Conexões e removeu a classificação ampla que o deixava em Avançado. Conferido no código atualizado.

## Verificações

- Releitura dos trechos corrigidos e dos testes adicionados: coerência de rótulos/valores e herança da aba pai confirmadas.
- `git diff --check`: sem erros de whitespace. Avisos limitam-se a conversões CRLF/LF do Git.
- O principal executou o conjunto dirigido de testes JVM da interface, navegação, viagem, AA, EQ e idade/fusão CAN; a revisão não repetiu os testes.
- Sem AVD/capturas nesta revisão. Persistência de preferências e formato de viagens foram inspecionados nos caminhos alterados; nenhuma migração destrutiva foi identificada. Guardas de condução continuam bloqueando Configurações, Tema e Som quando habilitadas.

## Conclusão

Os dois achados importantes e o achado menor foram corrigidos e reavaliados. Não encontrei outro defeito impeditivo nos diffs cobertos. Revisão aprovada. Esta aprovação não cobre evidência em API25, hardware, USB/vídeo, áudio da central ou CAN de campo.

## Revisão do runner V3-13

Revisão delimitada de `androidTest`: o manifesto preserva o runner A4 e adiciona o visual separado; o runner limita o alvo a `.eval` API25/qemu/1024×600/160 dpi, restaura preferências alteradas e declara honestamente as fixtures ausentes. Achado: preferências não revertiam `VehicleApi`, `ProjectionHub` e `AaModeController` em memória. Corrigido na integração com restauração/reaplicação explícita desses singletons; o relatório Q2 exige reiniciar o processo `.eval` após cleanup para limpar estado volátil remanescente, sem limpar dados persistidos. Não executado em AVD e não aprova nenhum dos 20 casos.

## V3-13 — revisão delimitada do runner visual

**Execução:** 2026-12-07 · **Modelo/esforço aplicado:** `gpt-6-luna` / `medium` (revisão delimitada de teste/API25). Arquivos inspecionados: manifesto de androidTest, `Visual25Instrumentation.java` e `V3-13_Q2.md`; sem AVD/ADB.

### Importante — isolamento runtime incompleto

- O snapshot salva/restaura as chaves de tema e AA modificadas em SharedPreferences, e bloqueia novo cenário enquanto o snapshot estiver pendente. Porém `labIntent(sim=...)` seleciona `ManualSimSource` no singleton `VehicleApi`; os casos Auto podem selecionar/conectar o backend SIMULADO no singleton `ProjectionHub` e carregar o `AaModeController`. `case=cleanup` só restaura SharedPreferences: não reverte estes objetos em memória nem encerra/reinicia o processo alvo, que continua ativo ao fim da instrumentação. Reutilizar o emulador sem reinício pode, portanto, deixar a fonte/backend/runtime do app em estado de laboratório, mesmo com as preferências restauradas. Para declarar isolamento completo, cleanup deve reverter/resetar esses estados ou exigir encerramento do processo depois de salvar o snapshot restaurado; até isso, o roteiro deve exigir reinício do .eval após cleanup.

### Alegações e limites

- O manifesto mantém `A4Instrumentation` e registra um runner visual separado; o runner só aceita o pacote `.eval`, checa API25/QEMU/resolução antes de preparar a tela, e não acrescenta instrumentação ao APK de campo.
- O relatório Q2 é honesto: chama os 20 casos de preparados/limitados, não aprovados; explicita ausência de imagens, fixtures de dados e validação de hardware. A checagem de texto `SIMULADO` e contagem da hierarquia não constituem aceite visual, e o relatório não as apresenta como tal.
- O snapshot inclui as chaves alteradas de tema/JSON e AA em preferências, inclusive variantes scoped do tema ativo. Não encontrei mutação de outras preferências persistentes nos arquivos inspecionados.

**Veredito desta etapa:** alegações de teste corretas; runner utilizável somente com limpeza seguida de reinício do processo enquanto o estado runtime não for restaurado explicitamente. Sem mudança de código feita nesta revisão.
