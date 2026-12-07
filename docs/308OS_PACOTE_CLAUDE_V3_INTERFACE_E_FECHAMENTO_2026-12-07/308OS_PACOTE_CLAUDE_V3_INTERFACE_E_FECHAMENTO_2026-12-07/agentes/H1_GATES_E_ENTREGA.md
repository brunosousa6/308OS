# H1 — execução e registro de gates

**Tipo executor:** test-runner. **Modelo:** `haiku`. **Esforço:** low, se suportado. **Tarefas:** Execução V3-13 e V3-15; apoio ao principal em V3-16/17. `log-analyzer` é somente uma opção para leitura posterior dos resultados, sem execução de comandos.

## Contexto mínimo

Documento05 comandos e manifestos; roteiro/artefatos entregues pelos autores; definições dos agentes. Não reimplementar testes.

## Skills aplicáveis

308os-token-efficiency, 308os-session-recovery, 308os-adb-diagnostics/backup-validation conforme o comando, RTK.

## Escopo de edição/ação

Executar comandos nomeados e registrar saídas. Sem alterar produção, testes, tolerância, referência ou guardas; sem escolher aparelho automaticamente.

## Passo a passo

1. Confirmar SHA, árvore, JDK17 e diretório antes de cada marco. Conferir que a identidade final já está gravada em `android/version.properties` antes das capturas/revisão/gates; não incrementar depois. Não rodar gates em cópia antiga e atribuí-los ao candidato novo.
2. Executar testes dirigidos definidos, depois a suíte final, lint/build; preservar falha exata, contagens e logs. Sem retry até verde nem supressão.
3. Executar capturas/API25 apenas com o runner visual correto e o emulador cedido; não disputar AVD ou cache/build de outro agente.
4. Calcular hashes reais dos APKs/PNGs e inspecionar variante, ABI, assinatura e assets com ferramentas existentes. Distinguir APK -Pemu, debugCI e candidato local.
5. Entregar ao principal resultados e limitações. O principal registra docs, faz commit/push e congela release; H1 não escreve uma conclusão de campo que não observou.

## Aceite

Logs/manifestos verificáveis no SHA correto; falhas não ocultadas; artefatos identificados e limites explícitos.

## Regras comuns

Use o SHA integrado entregue pelo principal, confira o delta e não refaça correções existentes. Leia as skills aplicáveis antes de agir. Preserve dados, marca e preferências. Só PC/emulador comprovado nesta execução; não iniciar ADB na central. A lista de arquivos é uma cessão delimitada, não autorização para editar o diretório inteiro. Não fazer commit/push, não delegar outros agentes e não editar arquivos de outro dono. Pedido de ajuste em arquivo compartilhado vira patch/contrato para integração.

Registre modelo/esforço pelo mecanismo real, conforme [02_AGENTES_E_ESFORCO.md](../02_AGENTES_E_ESFORCO.md). A mesma execução não pode ser chamada de low e medium sem mudança efetiva registrada. Retorne 150–300 palavras com feito, evidência, testes executados/não executados, arquivos, limitações e próxima ação; detalhe em relatório local. Não alegar teste físico por prova de PC.
