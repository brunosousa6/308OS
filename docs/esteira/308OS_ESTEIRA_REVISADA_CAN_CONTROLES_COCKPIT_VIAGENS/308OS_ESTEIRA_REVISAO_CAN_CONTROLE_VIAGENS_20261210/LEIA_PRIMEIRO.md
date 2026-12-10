> **REVISAO DE ESCOPO:** leia `00_LEIA_PRIMEIRO_REVISAO.md` e `12_PROMPT_MESTRE_REVISAO.md` antes deste documento. Restricoes genericas antigas de pesquisa/implementacao de controle estao substituidas; permanecem os gates de transmissao real.

# 308 OS — Esteira de evolução CAN ativo + Cockpit V2

**Data de referência:** 2026-12-10 (America/Sao_Paulo). **Repositório:** `brunosousa6/308OS`, `main` encontrada no SHA `1d3c3bb7ddd8f164cfca25588b7a53cd1972bdfe` no momento da elaboração. **Área de trabalho típica:** `C:\308OS`.

## Missão

Evoluir a central **NWD K2001N / Allwinner T3-R40 / Android 7.1.1 API25**, do Peugeot **308 Active 2015 EC5 Flex** identificado no perfil do projeto, com **(1) consultas informativas ativas à Raise, (2) investigação real do nível do tanque e da mistura, (3) Cockpit V2 visualmente novo e (4) uma NOVA ROM**, sem cair na estratégia de instalar APKs repetidamente no carro.

**Claude é arquiteto e executor neste ambiente. Não usar Codex.** Claude poderá delegar trabalhos independentes a subagentes Claude, conforme `08_AGENTES_SKILLS_E_ECONOMIA.md`.

## O que já está pronto; não repetir

- ROM 0.4 vc33 **instalada e inicializada** na central. Isso não comprova recuperação quando Android falha.
- ROM **0.5 / app 0.9.0-alpha vc35** já **gerada e aprovada offline**, SHA-256 `95571a49130c951862dbb45493fe05ebb9b1fb8891c49fd2a8ea818de39bae1c`. Pacotes teste, instalar e restaurar preparados. **Não alterar nem sobrescrever.** `ENTREGA_ROM_05/gates.json`: **G13 pendente, G14 bloqueado**.
- OBD com adaptador novo estável em captura de campo; ECU em ISO 14230-4 KWP (ATDPN=A5). PIDs SAE `012F` (nível) e `0152` (etanol) **não anunciados** nos bitmaps reais `4100BE3EB811`, `412080000001`, `414002000400`. Isso vale para **modo 01**; não conclui sobre BSI/diagnóstico proprietário.
- Correção do relógio de viagem (499126 h) e PidCapability estão **na 0.5**. Não reabrir como defeitos não corrigidos.
- Raise 0x33, 0x34 e 0x35, assim como seus pedidos TX 0x8F, foram observados na central e documentados na `ADR-018`.
- Existe a especificação **original integral** de Cockpit V2 na pasta `FONTES_ORIGINAIS/`. Ela é **normativa para o visual**; não substituir por um novo conceito genérico.

## Ordem de leitura e execução

1. `00_PROMPT_MESTRE_CLAUDE.md` — cole no Claude Code e execute.
2. `01_BASE_E_DECISOES.md` — estado real, limites e o que mudou em relação à conservadora.
3. `02_RAISE_CONSULTA_ATIVA.md` — contrato exato do TX e testes.
4. `03_TANQUE_BSI.md` e `04_ETANOL_ECU.md` — pesquisa de tanque e etanol, **não confundir com Trip A/B**.
5. `05_CONSUMO_E_CONFIANCA.md` — fórmulas, medição, abastecimento.
6. `06_COCKPIT_V2_EXECUCAO.md` + `FONTES_ORIGINAIS/308OS_PROMPT_COCKPIT_V2_CLAUDE_ORIGINAL.md` — especificação da UI.
7. `07_ROM_06_E_OTA.md` — construir nova ROM, preservando 0.4 e 0.5.
8. `08_AGENTES_SKILLS_E_ECONOMIA.md`, `09_ENSAIO_CAMPO_ATIVO.md`, `10_TESTES_GATES_ENTREGA.md` — execução, evidência e gates.
9. `TAREFAS.csv` — backlog e ordem de dependências; `modelos/` — relatórios, matrizes e evidências.

## Entregáveis prioritários

- Branch de trabalho e novo ADR com exceção de **consulta informativa**, não liberação de escrita CAN genérica.
- Código/testes do caminho **NWD Binder tx 5** para 0x8F 33/34/35 exclusivamente, com RX observável e tratamento de falhas.
- Matriz de fontes de tanque e etanol, com evidência, não estimativas promovidas a sensores.
- **Cockpit V2 real** no Android Java API25, com capturas ANTES/DEPOIS verificáveis em AVD 1024×600 e modo Clássico preservado.
- **Nova candidata ROM 0.6 (vc36 ou superior)** incluindo a implementação e o tema novo; `system.img` assinado/verificado, pacote OTA de teste, instalação, restauração, manifesto e hashes. **Nenhum pacote da 0.6 pronto está incluído neste ZIP**; devem ser gerados no PC onde está a imagem original.
- Relatório `PRONTO_OFFLINE`, `TESTADO_CARRO` e `NAO_LIBERADO_FLASH` separados.

## Como iniciar

Extraia este ZIP em `C:\308OS\docs\esteira\308OS_ESTEIRA_CAN_ATIVO_COCKPIT_V2_20261210\` e abra Claude Code em `C:\308OS`. Entregue `00_PROMPT_MESTRE_CLAUDE.md`. Não copie artefatos binários da ROM para Git. O script `scripts/check_package.py` verifica se os arquivos deste pacote estão completos; não testa firmware.
