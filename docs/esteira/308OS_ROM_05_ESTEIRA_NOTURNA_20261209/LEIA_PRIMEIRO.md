# 308 OS — esteira noturna para ROM 0.5 integrada

**Base consultada:** `brunosousa6/308OS`, `main` em `ebe6d5aa9f6d1718400a10889400656bb82c8059`, 09/12/2026.  
**Objetivo:** o Claude Code, no PC que possui as imagens originais e chaves, atua como **arquiteto E executor**, com subagentes Claude opcionais, para produzir uma **nova ROM 0.5** baseada na NWD Android 7.1.1, acompanhada de OTA de verificação, OTA de instalação, pacote de restauração, relatórios e pendrive de preparação. Não entregar somente um APK.

> Esta pasta contém **INSTRUÇÕES E FERRAMENTAS DE CONFERÊNCIA**, não contém um `system.img` nem promete que a nova imagem já foi compilada. O binário depende das imagens/arquivos privados no computador do projeto.

## Para começar

1. Copiar/descompactar esta pasta em `C:\308OS\docs\esteira\308OS_ROM_05_ESTEIRA_NOTURNA_20261209\` (ou caminho equivalente, sem substituir documentos existentes).
2. Abrir Claude Code **na raiz `C:\308OS`**, com os arquivos originais, Android SDK, ferramentas e repositorio já presentes.
3. Colar o conteúdo de `00_PROMPT_CLAUDE_EXECUCAO.md` na sessão do Claude. Opcionalmente rodar `scripts/iniciar_claude_noite.ps1` para copiar o prompt ao clipboard e abrir o CLI interativo; consulte `11_OPERACAO_NOTURNA_CLAUDE.md`.
4. Não conectar a central nesta fase. No PC, são permitidos desenvolvimento, builds, emulação, análise offline, assinatura de ZIP com chaves já existentes e preparação **não destrutiva** de arquivos para USB.
5. Pela manhã, consultar o relatório `ENTREGA_ROM_05/RESUMO_EXECUTIVO.md` e `ENTREGA_ROM_05/gates.json`. **Não inserir o pendrive como atualizador automático**; o procedimento físico requer gate próprio e participação do proprietário.

## O que conta como uma ROM nova

Um `system.img` **novo** e verificável, contendo a próxima versão do 308 OS (ainda a construir), inicialização/integração NWD comprovada por testes offline e os arquivos de configuração de integração aprovados. Cada mudança em `/system` tem de estar explicitamente autorizada na receita/allowlist, constar no diff e ter teste. Não basta renomear a ROM 0.4 ou copiar o APK vc34.

A ROM 0.4 instalada (`SHA-256 4d3c356a…fdffc`) é um **marco imutável de retorno**. A ROM 0.5 deve se basear na imagem NWD original (SHA-256 `ed8562d8…bda49`) e nas operações aprovadas, não em mutações sucessivas da 0.4.

## Restrição de autonomia

- Claude pode trabalhar continuamente offline, salvar checkpoints, corrigir código, gerar imagem e pacotes de OTA e organizar a mídia.
- **Não** pode conectar à central, instalar aplicativo nela, reiniciá-la, executar OTA, gravar eMMC, modificar MCU, alterar a UART/ CAN ou fazer comandos I²C físicos sem decisão do usuário na visita.
- **Não** pode declarar `PRONTO_PARA_FLASH` sem evidência de **recuperação independente do Android**. A ROM 0.4 ter sido instalada com sucesso não prova que conseguimos recuperar a central após um bootloop.
- Se alguma meta não passar, **continuar as demais frentes seguras**, não esconder falhas nem forçar um release parcial. Preservar uma candidata de laboratório com status explícito.

## Mapa do pacote

| Arquivo | Função |
|---|---|
| `00_PROMPT_CLAUDE_EXECUCAO.md` | Prompt integral para copiar no Claude Code |
| `01_ESTADO_BASE_E_CONFLITOS.md` | Estado real, conflitos de documentação e fontes |
| `02_ARQUITETURA_ROM_05.md` | Contrato técnico da ROM e das pontes de hardware |
| `03_BACKLOG_EXECUCAO.md` | Ordem de 18 tarefas, dependências, critérios e entregas |
| `04_AGENTES_ESFORCO_SKILLS.md` | Roteamento Claude/Haiku/Sonnet/Opus e skills existentes |
| `05_REFERENCIAS_GITHUB.md` | Projetos externos, arquivos úteis, compatibilidade e licenças |
| `06_TESTES_GATES.md` | Portões funcionais, de segurança, de regressão e de ROM |
| `07_BUILD_OTA_USB.md` | Receita da nova imagem, assinatura OTA, pendrive e hashes |
| `08_INSTALACAO_SUPERVISIONADA.md` | Roteiro separado de visita à central e abortos |
| `09_ENTREGA_E_CONTINUIDADE.md` | Estrutura da entrega e continuidade sem deadline artificial |
| `10_MATRIZ_FUNCIONAL.md` | Critérios por OBD, Raise, Config Info Car, telefone, som |
| `11_OPERACAO_NOTURNA_CLAUDE.md` | Como iniciar/retomar Claude Code localmente sem bypass de permissões |
| `scripts/` | Verificação estática de repositório, manifesto SHA-256 e gates |
| `modelos/` | Modelos de resultados e gates; nenhum resultado pré-aprovado |

**Observação sobre os documentos antigos:** `STATUS.md`, `SESSION_HANDOFF.md`, `RECOVERY_READINESS.md`, `FILA_ENSAIOS_CAMPO.md` contêm trechos anteriores à instalação efetiva de 09/12. Confrontar sempre com o commit e o `ROM_INSTALL_PROCEDIMENTO_2026-12-09.md`; corrigir os registros no repositório, sem reescrever a história.
