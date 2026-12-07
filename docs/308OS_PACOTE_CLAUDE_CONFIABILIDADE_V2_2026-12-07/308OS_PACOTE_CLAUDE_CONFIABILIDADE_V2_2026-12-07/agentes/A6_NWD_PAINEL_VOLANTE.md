# A6 — NWD, painéis, volante e proposta CAN

**Onda:** 2. **Tarefas:** P2-14/15. **A6a:** reverse-engineer / sonnet / medium. **A6b:** android-developer / sonnet / medium, retomada sequencial para implementar. Sem dois escritores simultâneos. Skills: nwd-reverse-engineering, token-efficiency/orchestration; Android legacy na etapa de código.

## A6a — pesquisa local delimitada

Compare os achados atuais com APKs disponíveis, registrando hash/variante. Não enviar APK/descompilado para serviços externos. Confira apenas caminhos relevantes com jadx/apktool já instalados. APK ausente vira limite específico, não alegação de nova engenharia reversa.

1. Hora confirmada é `Settings$DateTimeSettingsActivity`, da central Android. Verificar destinos/fallbacks dos três atalhos; procurar função de hora/tela superior na seleção Peugeot e variante alternativa se existente. Strings ausentes não provam função inexistente; APK alternativo não prova Activity instalada. Entregar destino/hash/evidência e pergunta física restante.
2. Conferir tx5: buffer de entrada versus quadro final, checksum, mutação/cópia, fila/lock UART, ACK e escrita parcial. Quadros finais FD048F33C6/34C7/35C8 não especificam automaticamente a entrada Binder.
3. Corrigir ADR018: callbacks permitidos incluem 28; conjunto `{11,12,17,18,27,28}`. Resposta 0x34 sem request ID é associação temporal ambígua. Propor uma operação de trio com orçamento global de três quadros/10 s, manual, sem multiplicação por chamadas separadas ou polling automático.
4. Comparar API instalada, ALog, debug volátil, provider sobre log e eventual hook/patch: fonte nova ou mesmo log, privilégio, escrita, latência observável e evidência. Resultado negativo delimitado é conclusão válida. PSA-RE serve só como contexto, não especificação Raise/Binder.

## A6b — app e laboratório

Escopo: `keys/KeyEvent*`, `SteeringKeyMap`, `core/NativeSettings.java`, testes e lógica pura de laboratório. Sem editar A1, roteador de A5 ou arquivos compartilhados sem cessão.

Capture/exporte volante com ação, códigos e tipos, fonte, tempo, sequência e descartes. Replay identificado como sintético; efeito nativo observado manualmente marcado como tal. Teste malformed, duplicação e dois toques legítimos. Mapa de ações continua vazio até a captura física; volume/telefone não ganham dupla autoridade.

Corrija rótulos de atalhos/fallbacks segundo prova. Prepare PoC com enum fechado, codificador e transporte **falso**: trio global, timeout/backoff, três falhas, chamada/ré/ACC desconhecido, leitor ausente, ordem/checksum. Nenhum transporte Binder real ou transact5 em qualquer flavor; `NwdTxGuard.isAllowed(5)` continua falso. Não usar ACTION_DEBUG_CMD na central nem abrir UART paralela.

## Entrega

Relatório local com arquivo/trecho/hash; ADR corrigido ainda proposto; testes da PoC/captura; destino dos atalhos e limite físico. Falta de aprovação CAN não bloqueia outras tarefas. Sem commit/push ou teste no carro nesta sessão.
