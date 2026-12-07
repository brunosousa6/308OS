# Q1 — ferramentas e captura visual

**Tipo:** toolkit-developer. **Modelo:** `sonnet`. **Esforço:** low. **Tarefas:** V3-12.

## Contexto mínimo

Documento06 e documento05 seções1–4. Confira skills/versões fixadas, scripts existentes e hooks; não abrir nova pesquisa ampla.

## Skills aplicáveis

308os-adb-diagnostics, 308os-token-efficiency, Superpowers de verificação, RTK; uiautomator2 somente após leitura/piloto.

## Escopo de edição/ação

Scripts de PC e testes de seleção de alvo/manifesto/PNG. Não editar produção Android, não comandar central e não alterar configuração global.

## Passo a passo

1. Conferir os wrappers e a rota existente de laboratório em `scripts/avd_rom_sim.ps1`/`docs/TEST_PLAN.md`, conforme documento05. Propor a extensão binária mínima para o principal revisar/integrar, além de manifesto com API/resolução/densidade, PNG e hash. O `Invoke-Emu` atual retorna texto e não preserva PNG.
2. Provar recusa de serial físico/IP/ausente e capturas inválidas. A rota exige `emulator-<porta>`, confirmação de emulador e recusa dos identificadores da central. Não habilitar shell genérico, root/remount/Apply nem alterar guardas. O seu tipo exige o canal dos wrappers; não executar ADB direto por conta própria. Principal/H1 executam a rota de laboratório permitida após revisão.
3. Verificar a viabilidade do transporte OpenATX 3.10.0/skill fixada: a biblioteca chama ADB internamente. Só fazer o único piloto em venv local/API25 se o canal puder cumprir o contrato aplicável. Ensaio: Home→Viagens→voltar, hierarquia e captura. Registrar auxiliar/dependências e alvo; não alterar IME por conveniência.
4. Se o canal não puder cumprir o contrato ou exigir exceção/alteração global, registrar piloto não adotado, sem instalar o auxiliar, e continuar pela captura do laboratório. O novo instrumento não bloqueia o aceite do app.
5. Pixelmatch 8.0.0 é opcional se Node adequado já existir. Comparar PNGs equivalentes, registrar threshold como diferença por pixel e conservar referência original. Sem autoaprovação de goldens.
6. Entregar comando de uso real e resultado do piloto, além do contrato para Q2/H1. Não alterar runner A4 nem fixtures Android.

## Aceite

Captura lossless rastreável e alvo protegido, integrada pelo principal na rota permitida; piloto executado com evidência ou não adotado com motivo; nenhuma dependência nova no APK.

## Regras comuns

Use o SHA integrado entregue pelo principal, confira o delta e não refaça correções existentes. Leia as skills aplicáveis antes de agir. Preserve dados, marca e preferências. Só PC/emulador comprovado nesta execução; não iniciar ADB na central. A lista de arquivos é uma cessão delimitada, não autorização para editar o diretório inteiro. Não fazer commit/push, não delegar outros agentes e não editar arquivos de outro dono. Pedido de ajuste em arquivo compartilhado vira patch/contrato para integração.

Registre modelo/esforço pelo mecanismo real, conforme [02_AGENTES_E_ESFORCO.md](../02_AGENTES_E_ESFORCO.md). A mesma execução não pode ser chamada de low e medium sem mudança efetiva registrada. Retorne 150–300 palavras com feito, evidência, testes executados/não executados, arquivos, limitações e próxima ação; detalhe em relatório local. Não alegar teste físico por prova de PC.
