# V5-U01/U02/U03/U04 — correções da Eval comprovadas em campo

## Prioridade P0 — proveniência por métrica

**Evidência:** Home Eval vc31 exibiu velocidade SIMULADA junto a autonomia Raise/NWD (40 km, classificada como provável) e faixa de mídia real, mostrando somente selo geral de Simulação. Em Carro/Painel já há indicador por cartão.

**Exigência:** cada métrica deixa explícito **fonte** e **estado** (`SIMULADO`, `NWD/RAISE — PROVÁVEL`, `OBD`, `sem dados`, `vencido`, quando aplicável). Não transformar valor provável em real confirmado; não inventar leitura. Se origem mista não couber, reduzir informação sem perder a distinção. Fazer no componente correto e reutilizar `BoardFeed`, `VehicleApi` e rotulagem do Carro quando possível. Manter identificação visual clara em Home e AA quando a mesma métrica aparecer.

**Aceite:** teste JVM dirigido com fontes misturadas, ausência de fonte, dado envelhecido e simulação; screenshots Eval API25 dos cartões afetados, 1024×600@160 dpi; nenhuma alteração indevida na variante Launcher.

## Prioridade P0 — Rápidas e estado GLOBAL da central

**Evidência:** Rápidas da Eval expõe Wi-Fi, Bluetooth, brilho e volume — controles do sistema global, não isolados do pacote Eval. Desligar Wi-Fi poderia derrubar ADB do carro. O teste anterior NÃO acionou esses controles.

**Exigência:** para Eval de laboratório, tornar **seguros e não executáveis** os controles que alteram estado global ou exigir um modo de diagnóstico que seja estritamente informativo; não basta esconder risco no texto. Na variante Launcher, preservar comportamento atual salvo decisão fundamentada. Não colocar comandos reais de ajuste em fixtures; testar ações negativas.

**Aceite:** JVM/AVD demonstram que pressionar a UI Eval não chama mudança global para Wi-Fi/BT/brilho/volume; não depende de Android >25 e não modifica `Settings.System`/`WifiManager` no teste.

## P1 — moldura vazia em Ajustes › Aparência

**Evidência:** painel fino vazio na área aproximada x=518–1010, y=147–175 px em tela física 1024×600. Corrigir distribuição e estado sem destruir layouts válidos do AVD. Verificar categoria sem opções, modo dia/noite e fonte 1,2.

## P1 — popup Opções e barras do Android

**Evidência:** popup provoca sobreposição da barra de status/navegação sobre o topo do Shell. Inspecionar flags `Window`, foco, diálogo e restauração do estado após fechar. Testar abrir/fechar, voltar, navegação de telas, modo noturno, retorno de ré simulado e orientação paisagem.

## Regressões obrigatórias da UI

- Não remover temas, abas, atalhos ou editor.
- Não repetir 20/20 por hábito: **executar os casos afetados e variantes necessárias**. Repetir matriz ampla somente se mudança transversal real.
- Os resultados físicos anteriores eram vc31. Se modificar código de produção, documentar a nova versão de candidato; uma captura no AVD não valida o carro.
- Evitar adicionar AndroidX, Compose, permissões amplas ou novos frameworks; o projeto é Java/Views, API25/ARMv7/1024×600.
