# Plano de campo — ensaio de consulta ativa, combustível e UX

**Esta é uma programação de ensaio supervisionado, não autorização para executar remotamente, em movimento ou automaticamente.** Carro imobilizado, condutor fora de atividade de direção, usuário responsável presente. Não alterar cabos/ECU/BSI nem gravar nova ROM durante uma sessão de diagnóstico de CAN. Se houver qualquer comportamento anormal de ré, áudio, instrumentos, volante ou chamada, interromper o TX e voltar ao comportamento da 0.4.

## Preparação no PC (sem central)

- Verificar SHA do `system.img` da 0.4 instalada e da 0.5 candidata; preservar arquivos e backups em mídia independente; `git status` sem mudanças não previstas.
- Em AVD: testes de codificador, guard, Binder falso com Parcel e UI manual; confirmar que a flag de query está **desativada** por padrão e que `NwdTxGuard` geral continua sem tx5.
- Criar pasta fora do Git `diagnostics/field_raise_active_YYYYMMDD/` com log sanitizado + CSV das medições e `modelos/RAISE_ENSAIO.csv`. Preparar desligamento imediato do modo piloto na UI.
- NWD CAN APK hash conhecido `351d63fc...` + configuração Raise FD a 38400; qualquer divergência de firmware/caixa deve recusar modo ativo até nova verificação do decompilado.

## Etapa A — observação primeiro (sem TX nosso)

1. Com o firmware atual 0.4 e ELM novo pareado, verificar ao vivo OBD A5, RPM, MAP, coolant e estabilidade por uma sessão contínua. **Não usar PID 2F/52 como prova de ausência de BSI**.
2. Abrir OEM Info Car manualmente e observar Trip A/Trip B/autonomia e sua atualização; comparar com painel do Peugeot e `NwdTripStore`.
3. Conferir `READ_LOGS`, `canapp_debug`, serviço CAN, ACC, telefone, câmera de ré, rádio. **Ler** valor da chave não comprova que logging esteja ativo (lido na inicialização).
4. Se o piloto exigir `canapp_debug=1` para obter RX, este ajuste só deve ocorrer em ensaio temporário supervisionado, **sem acesso à internet para não enviar logs**. Não deixar a opção ligada em produção; a NWD pode armazenar logs e tentar upload mesmo após captura.

## Etapa B — transmissão controlada 0x8F

1. Confirmar no app: `NWD_CONNECTADO`, ACC real e recente, veículo imobilizado, ré inativa, chamada inexistente, fornecedor/hash compatíveis, observador de RX ativo. Desabilitar Android Auto/tela dividida se conflitar na primeira medição.
2. Ativar modo piloto por usuário; **uma** consulta informativa interna 0x33 (ou outra das 3 se pesquisa fundamentar), usando Binder tx5 da NWD. Nunca abrir `/dev/ttyS4` por fora. Comparar log TX exato e RX checksum/len correto; log TX sozinho só prova enfileiramento.
3. Se passou, executar UM trio 0x33+0x34+0x35; checar limite 3 quadros/10s, resposta temporal, sem duplicações, nenhum outro tx5. Conferir valor Trip A/B e autonomia contra OEM. `0x34` dentro da janela pode ser espontâneo; status deve registrar AMBÍGUO.
4. Cessar modo piloto após medições. Fazer testes regressão: rádio FM, música Bluetooth, Android Auto, mudo/volume, chamada curta e câmera de ré **depois** do piloto, sempre parado. Nenhuma falha ou alteração funcional tolerada sem diagnóstico.
5. Registrar latência, tentativas, validades, checksum, bytes do TX, compatibilidade e problema. Após três falhas, kill switch automático; somente usuário pode reativar.

## Etapa C — tanque e mistura, sem injeção aleatória

1. Fotografar o marcador original de combustível e autonomia na mesma hora do log, armazenando privado e anotando **sem placa/VIN** no relatório público.
2. Se existir ferramenta PSA OEM ou captura disponível, abrir **leitura de parâmetros BSI/ECU** e listar nomes/valores/unidades; nada de telecodificação, reset, adaptação ou programação. Comparar frames apenas após identificar ECU e variante.
3. Após abastecimento real, coletar volume da bomba e indicador do painel. Repetir em diferentes níveis quando houver oportunidade. Não concluir que `0x6FA/21 51` ou `0x0E6` de outro Peugeot funcionam nesta plataforma.
4. Para Flex: procurar parâmetro adaptação combustível na ferramenta OEM. Se não existir, marcar `SEM_DADO_DIRETO` e estimar por abastecimento com incerteza explícita; não inferir % de etanol só por correção lambda.

## Etapa D — Cockpit V2 no hardware, somente quando versão estiver aprovada para instalação

Depois de cumprir gates de ROM e autorização presencial, validar legibilidade com brilho real (dia/noite), toque, escala, fluidez, leitura de origem, AA/rádio/telefone, início de viagem, modo Clássico e respeito à ré. Comparar screenshot do AVD ao hardware; não redesenhar motor de projeção para ajustar UI.

## Campos a preencher no relatório

Data e hora (civil+monotônica), SHA ROM/app, versão NWD/caixa, estado ACC, velocidade 0/indisponível, modo de fonte, estado READ_LOGS/canapp_debug, tipo da consulta, TX completo, timestamp, RX/ACK, checksum, dados exibidos no painel, erro ou abort, passos de recuperação e confirmação de que nada foi enviado a outros subsistemas. Anexar capturas sanitizadas fora do Git; no Git só resumos sem PII.
