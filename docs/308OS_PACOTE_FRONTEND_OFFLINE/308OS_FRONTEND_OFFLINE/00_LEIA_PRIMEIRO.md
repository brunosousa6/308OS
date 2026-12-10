# 308 OS — Pacote de evolução do frontend OFFLINE

**Data-base:** 2026-12-08  
**Repositório:** `brunosousa6/308OS` — branch observada `main`, último commit auditado `3ee5c861`  
**Código candidato observado:** 0.8.3-alpha, versionCode 33 (`05e3063`), **não homologado no carro**.  
**Objetivo:** entregar um Shell automotivo consistente, agradável e legível em **1024×600**, com todas as melhorias verificáveis **sem acessar a central**.

## Decisão de produto

Não iniciar uma nova interface do zero. Manter o Android nativo programático em Java (`Ui`, `Palette`, `ThemeSpec`, `Screen`), API 25 e ARMv7. Evoluir a experiência com mudanças controladas. Não introduzir Compose, Flutter, React Native, AndroidX pesado nem migrar o target por causa da aparência.

### Resultado final esperado

- Home limpa, informações e ações prioritárias fáceis de localizar.
- Navegação principal e secundária sem duplicidade ou perda de contexto.
- Linguagem visual única: tipografia, botões, cartões, estados, animação e ícones.
- Telas Carro/Viagens, Música/Rádio/Player, Android Auto/Dividido e Ajustes com layouts uniformes.
- Estados explícitos de carregamento, sem dados, dados simulados, leitura vencida e função indisponível.
- Provas visuais reproduzíveis no emulador API 25: captura **antes/depois**, testes funcionais e geometria.
- Nenhuma alteração comportamental em CAN, OBD, MCU, AA engine, EQ, áudio NWD, backup de viagens ou ROM.

## Limites invioláveis

1. **100% offline:** sem IP, `adb connect` à central, flash, atualização de firmware, root, comandos de veículo, gravações no CAN/BSI ou testes de rua.
2. Preservar prioridade da câmera de ré, chamadas, suspensão do Android Auto, fechamento de painéis e modo condução.
3. `eval` pode usar fixtures/manipulação simulada claramente identificada; `launcher` não deve ganhar dados nem controles falsos.
4. Respeitar identidade e marca já existentes (`BrandPack`, leão, tema). Não inventar imagens oficiais ou substituir assets locais sem aprovação.
5. **Não alterar o fluxo de atualização e assinatura**, versão, chave debug ou banco de dados neste pacote, salvo necessidade formalmente documentada e autorizada.
6. Não suprimir testes para obter CI verde nem relaxar proteções de segurança.
7. Nenhuma remodelação visual deve exigir mudanças em `NwdTxGuard`, `ObdGuard`, `VehicleApi`, `BoardFeed`, `AudioPolicy`, `:aaengine` ou `:audiodsp`.

## Ordem de execução

| Fase | Meta | Itens | Portão de aceite |
|---|---|---|---|
| 0 | Baseline e inventário | FE-00, FE-01 | Capturas antes + mapa de telas + suíte atual aprovada |
| 1 | Design system e navegação | FE-02 a FE-06 | Componentes consistentes, roteamento preservado |
| 2 | Telas prioritárias | FE-07 a FE-15 | Home, Carro, AA, Música, Rádio, Ajustes e Apps revisados |
| 3 | Confiabilidade visual | FE-16 a FE-21 | Estados, acessibilidade, desempenho, testes e relatório |
| Futuro | Backlog opcional | FE-22 a FE-24 | Apenas com P0/P1 encerrados |

**Começar por `01_DIAGNOSTICO_E_DECISOES.md`, executar `02_BACKLOG_PRIORIZADO.md` e entregar conforme `04_TESTES_E_GATES.md`.** Um prompt pronto para o Claude Code está em `05_PROMPT_CLAUDE_CODE.md`.

## Fora do escopo — não aproveitar a reforma visual para mexer

- Kernel, bootloader, recovery, ROM 7.1 ou 10+, firmware e drivers.
- Alteração do protocolo CAN, consultas ativas `tx5`, escrita na BSI, UART ou volante.
- Motor de projeção Android Auto, codecs, superfícies nativas, reconexão USB, áudio DSP ou mixer.
- ELM327, scheduler OBD, dados de combustível, cálculo de viagens e migrações SQLite.
- Funcionalidades online ou contratação de serviços.

## Fontes primárias conferidas

- `android/app/src/main/java/br/os308/shell/MainActivity.java` (barras, telas, painel, ré, AA).
- `screens/HomeScreen.java`, `SettingsScreen.java`, `AutoScreen.java`, `MusicScreen.java`, `RadioScreen.java`, `AppsScreen.java`, `BordoScreen.java`, `QuickSettingsPanel.java`.
- `core/Ui.java`, `Palette.java`, `ThemeSpec.java`, `widget/SegmentBar.java`.
- `docs/STATE_MATRIX.md`, `docs/plans/v6/V6_RELATORIO_FINAL.md`, `docs/testing/VISITA_0.8.3_V6.md`.

**Nota:** análise estática e de documentação, não uma sessão de renderização física. Cada suspeita de UX deve ser verificada por captura, medição e teste antes de ser classificada como defeito.
