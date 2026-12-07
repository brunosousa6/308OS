# C1 — backup e primeira atualização

**Tipo:** android-developer; toolkit-developer sequencial para scripts após o contrato. **Modelo:** `sonnet`. **Esforço:** medium no ensaio/contrato; low no script mecânico delegado. **Tarefas:** V3-02.

## Contexto mínimo

Documento03, seçãoV3-02, e documento07. Sources: receiver legado27/28, receiver atual, MyTripService, TripBackup, SqliteTripRepository, prepare_check, Adb308.psm1, A4_NOTAS. Ler apenas métodos e limites necessários.

## Skills aplicáveis

308os-android-legacy, 308os-backup-validation, 308os-adb-diagnostics, Superpowers de depuração/verificação, RTK.

## Escopo de edição/ação

Ensaio de armazenamento e testes do app; proposta de alterações mínimas compartilhadas para o principal. Script/verificador no PC pertence ao toolkit-developer no mesmo slot lógico. Guardas não são afrouxadas.

## Passo a passo

1. Reproduzir no laboratório a resposta de PREPARE legado sem trip_*. Demonstrar que markPlannedRestart não drena SQLite.
2. Definir ramo legado sem capacidade e ramo de backup nativo comprovado. Campo ausente nunca significa seguro. Não instalar ponte/candidato para obter backup depois.
3. Preparar instalação legada com viagem aberta, fechada, trechos e commits WAL. Registrar se o APK foi repack de ensaio e qual diferença existe para o ARM original.
4. Desenvolver o procedimento concreto de snapshot antes da atualização: interrupção/coerência comprovada, arquivos, transporte, hashes, verificação em cópia, recuperação e cancelamento. Conferir permissões persistidas. Se faltar uma operação, ensaiar a proposta no laboratório e descrever o bloqueio exato, sem contorná-lo.
5. Cobrir escritor vivo, conjunto incompleto, WAL faltante, transferência interrompida, hash/IDs divergentes, falta de capacidade e timeout. integrity_check sozinho não demonstra snapshot coerente de cópia viva.
6. Ensaiar timeout do PC acima dos20s do receiver (ponto inicial30s) e timeout de transferência separado. Documentar retorno do app e perda possível de metadados por vc27.
7. Entregar roteiro executável e verificador real, se viável. Retornar instalação APTO ou BLOQUEADO com condição específica, mantendo as demais tarefas liberadas.

## Aceite

Backup precede qualquer instalação; método/restauração comprovados no escopo ensaiado; zero aprovação artificial; nenhuma promessa de salvar memória não durável ou voltar sem perda.

## Regras comuns

Use o SHA integrado entregue pelo principal, confira o delta e não refaça correções existentes. Leia as skills aplicáveis antes de agir. Preserve dados, marca e preferências. Só PC/emulador comprovado nesta execução; não iniciar ADB na central. A lista de arquivos é uma cessão delimitada, não autorização para editar o diretório inteiro. Não fazer commit/push, não delegar outros agentes e não editar arquivos de outro dono. Pedido de ajuste em arquivo compartilhado vira patch/contrato para integração.

Registre modelo/esforço pelo mecanismo real, conforme [02_AGENTES_E_ESFORCO.md](../02_AGENTES_E_ESFORCO.md). A mesma execução não pode ser chamada de low e medium sem mudança efetiva registrada. Retorne 150–300 palavras com feito, evidência, testes executados/não executados, arquivos, limitações e próxima ação; detalhe em relatório local. Não alegar teste físico por prova de PC.
