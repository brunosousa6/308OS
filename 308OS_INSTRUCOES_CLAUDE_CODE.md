# 308 OS — Instruções de desenvolvimento multiagente

**Projeto:** 308 OS  
**Ambiente:** Windows 11 · `C:\308OS` · Claude Code  
**Fase:** desenvolvimento offline, otimização de contexto e preparação de Custom ROM  
**Status da central:** indisponível para conexão nesta fase

## 1. Objetivo e instruções permanentes

Construir um sistema Android automotivo personalizado para o Peugeot 308 2015, com possibilidade de gerar uma Custom ROM instalável e recuperável, preferencialmente baseada na versão real mais recente de Android compatível com o hardware.

Organizar o desenvolvimento em uma esteira multiagente autônoma e econômica. O modelo mais capaz será o arquiteto e supervisor, modelos intermediários executarão engenharia especializada e modelos econômicos executarão atividades operacionais. Sempre que possível, substituir chamadas de IA por scripts determinísticos.

Estas instruções complementam os requisitos anteriores do projeto. Antes de executar qualquer atividade, ler `diagnostico_inicial.md`, `CLAUDE.md`, `TASKS.md` e `SESSION_HANDOFF.md`, quando existentes. Preservar trabalho anterior e evitar duplicação.

### Contexto técnico confirmado no diagnóstico

| Item | Informação |
|---|---|
| Plataforma | Allwinner T3 / sun8iw11p1 |
| Modelo | K2001-NWD |
| Arquitetura | ARMv7, 32 bits |
| RAM | 2 GB |
| Armazenamento | Aproximadamente 32 GB |
| Android original | 7.1.1 / API 25 |
| Firmware | K2001N_LTDZ_S212101.20230220.092923 |
| Tela | 1024 × 600 / 160 dpi |
| Wi-Fi | XRadio XR829 |
| Acesso ADB | Root confirmado; conexão por Wi-Fi intermitente |
| Build | test-keys; ro.debuggable=1 |
| Integrações | Serviços proprietários NWD, MCU, CAN, áudio, rádio e câmera |

O firmware original recuperável, o mapa completo de partições e o método de restauração ainda não estão validados. A disponibilidade de root não garante a instalação de uma ROM modificada.

## 2. Skills, plugins e ferramentas

Inventariar as instalações existentes antes de adicionar dependências. Verificar as instruções oficiais atuais, a procedência, licença, compatibilidade com Windows/WSL2 e Claude Code, permissões, hooks e telemetria. Fixar versões quando possível. Preferir escopo do projeto e evitar modificações globais desnecessárias.

As ferramentas abaixo são recomendações de adoção, não uma afirmação de que já estejam instaladas ou testadas nesta máquina. Alguns itens são CLIs ou servidores MCP, e não skills propriamente ditas.

### 2.1 Prioritárias

| Ferramenta | Repositório | Aplicação |
|---|---|---|
| Superpowers | https://github.com/obra/superpowers | Planejamento, TDD, depuração, revisão e delegação; carregar fluxos proporcionais à complexidade da tarefa. |
| Find Skills | https://github.com/vercel-labs/skills | Descobrir skills sob demanda, sem instalar catálogos completos. |
| RTK — Rust Token Killer | https://github.com/rtk-ai/rtk | Filtrar saídas repetitivas de terminal preservando informações relevantes. |
| Context Mode | https://github.com/mksglu/context-mode | Processar grandes resultados localmente e recuperar trechos relevantes. |
| Graphify | https://github.com/graphify-labs/graphify | Construir e consultar grafo de conhecimento do projeto. |
| Planning with Files | https://github.com/OthmanAdi/planning-with-files | Planejamento persistente e retomada de sessões; reutilizar arquivos existentes. |
| Skill Creator | https://github.com/anthropics/skills/tree/main/skills/skill-creator | Criar e avaliar skills específicas do 308 OS. |

### 2.2 Complementares, sob demanda

| Ferramenta | Repositório candidato | Aplicação |
|---|---|---|
| Serena MCP | https://github.com/oraios/serena | Navegação e edição semântica por símbolos. |
| Android Reverse Engineering | https://github.com/SimoneAvogadro/android-reverse-engineering-skill | Análise estática de APKs e serviços Android autorizados. |
| Reverse Engineering Skill | https://github.com/EncidXVII/claude-reverse-engineering-skill | Engenharia reversa de bibliotecas e executáveis. |
| Frontend Design | https://github.com/anthropics/skills/tree/main/skills/frontend-design | Interface do Toolkit e protótipos visuais. |
| Caveman | https://github.com/JuliusBrussee/caveman | Reduzir verbosidade em tarefas não críticas. |
| Headroom | https://github.com/headroomlabs-ai/headroom | Compressão experimental de contexto; não habilitar proxies ou alterar autenticação automaticamente. |

Validar existência, manutenção e adequação de cada repositório candidato antes de instalar. Se um endereço ou comando estiver desatualizado, localizar a fonte oficial correspondente, registrar a correção e não instalar alternativas desconhecidas automaticamente.

### 2.3 Referências de instalação

Os comandos abaixo são candidatos provenientes do planejamento anterior. Conferir a documentação oficial e a versão instalada antes de executar; não são um script para execução cega.

```text
# Dentro do Claude Code, quando suportado:
/plugin install superpowers@claude-plugins-official

# Find Skills:
npx skills add vercel-labs/skills --skill find-skills -a claude-code

# Graphify:
uv tool install graphifyy
graphify install --platform windows

# RTK:
winget install rtk-ai.rtk
rtk init -g

# Context Mode:
claude plugin marketplace add mksglu/context-mode
claude plugin install context-mode@context-mode
```

`rtk init -g` pode alterar a configuração global: procurar primeiro uma opção de escopo de projeto. Fazer backup e inspecionar alterações antes de qualquer configuração global. Não executar scripts remotos desconhecidos nem conceder permissões amplas para contornar instalação.

Para cada ferramenta: verificar → instalar → testar isoladamente → medir → registrar → habilitar apenas se útil. Caso seja necessário reiniciar a sessão, documentar o procedimento e seguir com tarefas independentes. Não configurar endpoints alternativos, proxies, credenciais ou serviços pagos sem autorização.

## 3. Hierarquia de modelos

Usar a autenticação oficial e os modelos disponíveis na assinatura do Claude Code. Verificar a versão instalada e os aliases suportados (`opus`, `sonnet`, `haiku`). Não contratar APIs adicionais nem alterar autenticação.

| Nível | Executor | Responsabilidade |
|---|---|---|
| 0 | Scripts e ferramentas determinísticas | Checksums, cópias, inventários, parsing, comparação, testes repetitivos. |
| 1 | Haiku | Pesquisa inicial, triagem, logs simples, documentação e execução de procedimentos conhecidos. |
| 2 | Sonnet | Programação, engenharia reversa, depuração, integração e revisão técnica. |
| 3 | Opus ou modelo mais capaz disponível | Arquitetura, compatibilidade de firmware, segurança, decisões críticas e resolução de conflitos. |

Meta inicial de distribuição das tarefas que requerem IA: 55% Haiku, 35% Sonnet, 10% Opus. Trata-se de uma meta operacional ajustável, não de uma previsão de economia de tokens, custo ou franquia.

A sessão principal deve usar Opus, se disponível, como arquiteto. O agente `chief-architect` serve como revisão especializada quando necessário; não criar uma segunda camada de Opus para repetir o mesmo trabalho. A seleção do modelo principal deve usar o mecanismo oficial da versão instalada, não uma variável que force todos os subagentes a herdar o mesmo modelo.

## 4. Agentes reais do Claude Code

Criar definições de subagentes em `.claude/agents/`, com front matter YAML conforme a documentação da versão instalada. Não limitar esta etapa a descrições em arquivos de planejamento.

### Catálogo de agentes

| Agente | Modelo | Função |
|---|---|---|
| chief-architect | opus | Arquitetura e decisões excepcionais. |
| critical-reviewer | opus | Revisão de riscos críticos e compatibilidade. |
| firmware-engineer | sonnet | Formatos de firmware, ROM e recuperação. |
| android-developer | sonnet | Desenvolvimento Android compatível com API 25. |
| reverse-engineer | sonnet | Análise estática de APKs e bibliotecas NWD. |
| kernel-engineer | sonnet | Kernel, BSP, Device Tree e HALs. |
| vehicle-api-engineer | sonnet | Interfaces e adaptadores simulados do veículo. |
| toolkit-developer | sonnet | Ferramentas locais de engenharia. |
| ui-ux-developer | sonnet | Interface automotiva e Toolkit. |
| audio-engineer | sonnet | Áudio, equalização e integração DSP/MCU. |
| android-auto-engineer | sonnet | Investigação de projeção com fio e sem fio. |
| code-reviewer | sonnet | Revisão de código, regressões e testes. |
| security-engineer | sonnet | Segurança, integridade e privacidade. |
| research-assistant | haiku | Pesquisa e coleta de referências. |
| file-inspector | haiku | Inventário e classificação de arquivos. |
| log-analyzer | haiku | Triagem de logs e falhas. |
| documentation-writer | haiku | Documentação baseada em evidências. |
| test-runner | haiku | Execução e registro de testes locais. |
| git-manager | haiku | Status, diffs e commits locais autorizados. |
| dependency-manager | haiku | Inventário e verificação de dependências. |
| firmware-cataloger | haiku | Catalogação de firmwares sem declarar compatibilidade. |

Criar inicialmente somente `firmware-engineer`, `android-developer`, `reverse-engineer`, `toolkit-developer`, `code-reviewer`, `research-assistant`, `log-analyzer` e `test-runner`. Os demais são criados sob demanda, para reduzir o contexto de inicialização.

### Exemplo de definição: `.claude/agents/log-analyzer.md`

```markdown
---
name: log-analyzer
description: Analisa logs locais, identifica erros relevantes e retorna evidências concisas.
model: haiku
tools: Read, Grep, Glob
---
Você é um agente de triagem de logs do 308 OS.

- Consulte apenas arquivos e intervalos relevantes à tarefa.
- Não modifique arquivos nem execute comandos.
- Identifique erro principal, causa provável e evidência com arquivo e linha.
- Diferencie fatos de hipóteses.
- Retorne no máximo 150–300 palavras, salvo necessidade técnica.
- Escale ao engenheiro Sonnet quando a causa exigir investigação complexa.
- Preserve integralmente mensagens críticas, checksums e endereços.
```

Cada definição deve conter descrição de acionamento, modelo explícito, ferramentas mínimas, escopo, critérios de aceitação, formato de saída e escalonamento. Agentes de pesquisa e revisão devem ser somente leitura quando possível. Não usar `model: inherit` nos agentes econômicos. Validar em tarefas reais se a configuração foi aplicada; registrar quando a versão ou assinatura impedir a verificação.

## 5. Roteamento e execução em esteira

1. O arquiteto lê o estado resumido do projeto e seleciona tarefas do backlog.
2. Classifica cada tarefa pelo menor nível de execução adequado.
3. Define arquivos relevantes, restrições, entregáveis e critérios de aceitação.
4. Delega atividades independentes, inicialmente com até três subagentes simultâneos.
5. Os agentes implementam, testam e retornam resultados compactos.
6. O arquiteto revisa somente decisões, interfaces e evidências necessárias.
7. Atualiza o backlog, registra decisões e avança para a próxima tarefa.

Não delegar comandos triviais que custariam menos executados diretamente. Agrupar pequenas tarefas relacionadas para evitar overhead de agentes. Após duas tentativas malsucedidas, reavaliar estratégia e escalar se necessário. Não presumir que subagentes possam iniciar outros agentes; centralizar a orquestração na sessão principal conforme os recursos disponíveis.

Para alterações simultâneas, usar módulos distintos ou Git Worktrees, com integração controlada. Não permitir alterações concorrentes descoordenadas no mesmo arquivo. Preferir subagentes nativos; não usar Agent Teams ou frameworks externos sem benefício mensurável.

### Contrato de delegação

```yaml
id: TASK-000
objetivo: resultado verificável
modelo: haiku | sonnet | opus
contexto_minimo: fatos estritamente necessários
arquivos: caminhos relevantes
restricoes: limites técnicos e de segurança
criterios_aceitacao: testes e requisitos objetivos
entregaveis: arquivos e resultados esperados
```

### Contrato de retorno

```yaml
status: concluido | parcial | bloqueado | falhou
conclusao: resumo objetivo
arquivos_alterados: []
evidencias: []
testes: []
bloqueios: []
decisoes_para_arquiteto: []
proxima_acao: ação recomendada
```

Limitar relatórios a aproximadamente 150–300 palavras quando suficiente. Resultados extensos devem ser persistidos em arquivos, com referências e síntese para o arquiteto. Não ocultar evidências críticas para cumprir o limite.

## 6. Política de economia de tokens

- Consultar o grafo do projeto antes de navegar por grandes conjuntos de arquivos, confirmando decisões críticas no código original.
- Ler apenas trechos relevantes; evitar releitura de arquivos inalterados e histórico integral.
- Usar RTK para saídas repetitivas e Context Mode para resultados extensos, sem compressão redundante.
- Preferir busca por símbolos, grep, scripts de parsing e processamento local.
- Não enviar logs completos, APKs descompilados ou dumps de firmware ao modelo.
- Carregar skills e servidores MCP somente quando necessários.
- Não reproduzir código já salvo nem repetir planejamentos aprovados.
- Manter relatórios objetivos e documentação sem duplicação.
- Usar mecanismos oficiais de compactação e cache quando disponíveis.
- Não criar subagentes para tarefas triviais e não manter agentes ociosos.
- Registrar estado antes de compactação ou encerramento de sessão.

Nunca compactar de forma destrutiva endereços de partições, tamanhos de imagens, checksums, erros críticos, mensagens CAN, evidências de compatibilidade, instruções de recuperação e informações de segurança. Manter acesso ao resultado bruto local quando necessário.

### Graphify e indexação

Excluir imagens de firmware, backups, dumps, credenciais, dados pessoais, binários, dependências de terceiros e diretórios de build. Criar índices separados e limitados para código descompilado apenas se necessário. Confirmar que a indexação não envia conteúdo proprietário a serviços externos sem autorização. Atualizar o grafo incrementalmente quando suportado; não reconstruir tudo após mudanças pequenas.

## 7. Memória persistente e retomada

Manter uma única fonte de verdade para cada tipo de informação:

| Arquivo ou pasta | Finalidade |
|---|---|
| `CLAUDE.md` | Regras essenciais, roteamento e referência a estas instruções. |
| `TASKS.md` | Backlog, responsáveis, estado e critérios de aceitação. |
| `ROADMAP.md` | Etapas e dependências do projeto. |
| `SESSION_HANDOFF.md` | Estado da sessão, bloqueios e próxima ação. |
| `docs/decisions/` | ADRs e decisões de arquitetura. |
| `docs/research/` | Fontes, hipóteses e evidências. |
| `docs/knowledge/` | Conhecimento técnico consolidado. |
| `docs/AI_EFFICIENCY.md` | Ferramentas, versões, benchmarks e limitações. |

Manter `CLAUDE.md` conciso; não importar automaticamente todos os documentos. Utilizar hooks oficiais quando úteis, sem duplicar funcionalidades de plugins existentes. Antes de compactar ou encerrar sessão, registrar tarefa atual, concluídas, arquivos modificados, decisões, testes, bloqueios e próxima ação.

## 8. Skills próprias do 308 OS

Criar em `.claude/skills/<nome>/SKILL.md`, com metadados e estrutura suportados pela versão instalada. Cada skill deve ter instruções curtas, scripts reutilizáveis e referências carregadas sob demanda.

| Skill | Responsabilidade |
|---|---|
| 308os-agent-orchestration | Roteamento de modelos, contratos e escalonamento. |
| 308os-token-efficiency | Uso de RTK, Context Mode, Graphify e benchmarks. |
| 308os-session-recovery | Retomada e persistência de contexto. |
| 308os-firmware-analysis | Identificação e comparação de imagens e formatos. |
| 308os-android-legacy | API 25, ARMv7, 2 GB RAM e tela 1024 × 600. |
| 308os-nwd-reverse-engineering | Análise estática de APKs e interfaces NWD. |
| 308os-adb-diagnostics | Diagnóstico de leitura e simulação. |
| 308os-backup-validation | Integridade, tamanho e SHA-256 de backups. |
| 308os-vehicle-api | Interfaces somente leitura e adaptadores simulados. |
| 308os-android-auto | Investigação de compatibilidade e projeção. |
| 308os-audio-system | Áudio, equalização e integração proprietária. |
| 308os-rom-builder | Construção offline, manifesto e validações. |
| 308os-ui-design | Interface automotiva leve e consistente. |
| 308os-security-review | Segurança de firmware, ferramentas e dados. |

Criar primeiro as três skills de metodologia e as necessárias para a fase atual. Não inventar protocolos NWD, mensagens CAN, APIs ou formatos de firmware. Diferenciar conhecimento confirmado, hipótese e pendência.

## 9. Medição de eficiência

Registrar em `docs/AI_EFFICIENCY.md`: ferramentas e versões, escopo, modelos utilizados, tarefas por modelo, consumo disponível, benchmarks, impacto na qualidade, falhas e incompatibilidades.

Usar `/context`, `/usage`, `/stats`, `/cost` e `rtk gain` apenas quando disponíveis e aplicáveis à versão e ao plano. Não presumir que todos os comandos existam ou reportem tokens por agente.

Comparar antes e depois com tarefas representativas: triagem de log extenso, localização de código, resumo de documentação, execução de testes e pequena implementação. Manter entradas e critérios de qualidade equivalentes. Medir tokens quando possível, bytes de saída, tempo, erros e retrabalho. Diferenciar economia de bytes, tokens, custo financeiro e franquia da assinatura. Não somar percentuais de ferramentas sobrepostas. Remover ferramentas sem benefício demonstrável ou com perda de informação relevante.

## 10. Estrutura de referência

Adaptar a estrutura existente, sem apagar arquivos importantes.

```text
C:\308OS\
├── CLAUDE.md
├── 308OS_INSTRUCOES_CLAUDE_CODE.md
├── TASKS.md
├── ROADMAP.md
├── SESSION_HANDOFF.md
├── .gitignore
├── .claude/
│   ├── settings.json
│   ├── agents/
│   ├── skills/
│   └── hooks/
├── graphify-out/
├── docs/
│   ├── AI_EFFICIENCY.md
│   ├── decisions/
│   ├── knowledge/
│   └── research/
├── android/
├── firmware/
├── toolkit/
├── vehicle-api/
├── scripts/
├── tools/
├── diagnostics/
├── backups/
├── simulation/
├── recovery/
└── tests/
```

Usar os caminhos efetivamente suportados pelos plugins e pela instalação, especialmente para configurações, hooks e saída do grafo. Excluir backups, imagens proprietárias, segredos, dados pessoais e binários volumosos do Git antes de qualquer commit.

## 11. Segurança e limites de autonomia

Nesta fase, trabalhar exclusivamente no ambiente local, sem tentar conectar à central. Todos os agentes devem respeitar as restrições, inclusive os agentes especializados em firmware.

- Não executar ADB contra a central indisponível, flash, erase, format, remount, desbloqueio de bootloader ou atualização de MCU.
- Não gravar partições reais, instalar firmware de terceiros ou desabilitar mecanismos de segurança.
- Não executar comandos destrutivos nem usar opções que ignorem indiscriminadamente permissões.
- Não expor credenciais, enviar backups ou código proprietário a serviços externos, publicar repositórios ou contratar serviços pagos.
- Não alterar autenticação ou endpoints do Claude Code sem autorização.
- Não tratar dados simulados como reais nem declarar compatibilidade sem evidência.
- Preservar câmera de ré, comandos do volante, CAN, áudio, rádio, Bluetooth, GPS e gerenciamento de energia.
- Computador de bordo e Vehicle API devem ser inicialmente somente leitura, sem comandos sobre sistemas críticos do veículo.

A autorização para instalar ferramentas locais confiáveis não é autorização para alterar o firmware físico, modificar configurações globais sensíveis ou divulgar dados. Qualquer operação irreversível requer aprovação explícita e plano de recuperação validado.

## 12. Ordem de execução e entregáveis

| Etapa | Entregável | Critério de conclusão |
|---|---|---|
| 1. Inventário | Relatório de ambiente e modelos disponíveis | Versões, escopo e limitações registrados. |
| 2. Otimização | Superpowers, Find Skills, RTK, Context Mode e Graphify avaliados | Instalação validada ou bloqueio documentado; testes isolados. |
| 3. Agentes | Definições reais em `.claude/agents/` | Modelos explícitos, ferramentas mínimas e tarefas de teste. |
| 4. Memória | CLAUDE.md, TASKS.md e SESSION_HANDOFF.md | Retomada possível sem histórico completo. |
| 5. Skills próprias | Skills metodológicas e especializadas prioritárias | Instruções e scripts testáveis. |
| 6. Benchmarks | `docs/AI_EFFICIENCY.md` | Comparação com baseline e registro de limitações. |
| 7. Desenvolvimento | Pesquisa de firmware, Toolkit, scripts e Android | Trabalho real implementado, testado e documentado. |
| 8. Consolidação | Commits locais, backlog e handoff | Alterações rastreáveis e próxima ação definida. |

## 13. Retomar o desenvolvimento do 308 OS

Após configurar a metodologia, continuar as tarefas offline do projeto: pesquisa de firmware e BSP, matriz de atualização real do Android, preparação de engenharia reversa, scripts de diagnóstico e backup, Toolkit em modo de simulação, arquitetura modular, Vehicle API simulada e protótipo Android compatível com API 25.

Priorizar a viabilidade de uma Custom ROM e a estratégia de recuperação. O primeiro APK serve como componente reutilizável e não substitui o objetivo de firmware próprio.

Não parar após elaborar planos ou instalar ferramentas. Implementar, testar, documentar e realizar commits locais conforme as etapas avançarem. Quando uma atividade depender da central, marcar o bloqueio em `TASKS.md`, registrar a ação necessária em `NEXT_CONNECTION.md` e continuar tarefas independentes.

**Diretriz final:** o arquiteto coordena e decide; agentes especializados executam; scripts resolvem tarefas determinísticas. O objetivo é maximizar progresso verificável por unidade de consumo, sem comprometer segurança, qualidade ou recuperabilidade.
