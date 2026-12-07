# Interface e fechamento — V3 (pacote 2026-12-07)

Pacote: `docs/308OS_PACOTE_CLAUDE_V3_INTERFACE_E_FECHAMENTO_2026-12-07/` (`VALIDAR_PACOTE.py`: íntegro, 33 hashes). Etapa anterior: `docs/plans/CONFIABILIDADE_APP_ETAPA2_2026-12-07.md`.
Estados finais: software corrigido offline · interface conferida no emulador · candidato gerado · instalação apta/bloqueada · campo pendente.

## V3-00 — estado inicial (2026-12-07, inventário mecânico pelo principal)
| Item | Valor |
|---|---|
| HEAD | `c3c0155ec207bb8475184ba84f7733df869a63a0` = base do pacote; `main` = `origin/main`; sem mudanças locais além do pacote |
| CI | `47883051690` success em `c3c0155`; `47882437277` failure em `3e8b163` (RaiseFdTest, relógio real) |
| Candidatos | vc28 0.7.0 e vc29 0.7.1 arquivados, não instalados; instalada esperada vc27 (confirmar no aparelho) |
| Claude Code | 2.1.337; `effort` por invocação disponível; `CLAUDE_CODE_EFFORT_LEVEL` não definido |
| AVDs | `os308_t3_71` (API 25, evidência principal), `os308_t3` e `CALC_Expenses_Android` (API 36, complementares); nenhum dispositivo conectado |
| Tipos de agente | android-developer, code-reviewer, test-runner, toolkit-developer, log-analyzer, research-assistant, reverse-engineer, firmware-engineer |
| H0 | inventário feito pelo principal por script (base = HEAD, sem delta a interpretar); H0/Haiku dispensado por não haver o que interpretar |
| Versão proposta | 0.8.0-alpha vc30 (livre: maior arquivado é vc29) |

## Donos (cessões registradas)
Conforme `02_AGENTES_E_ESFORCO.md` §4. Cessões: C1 recebe `PrepareUpdateReceiver`, `MyTripService` (só backup), `tools/prepare_check.py` e docs de atualização; C2b recebe `BoardModel`/`BoardFeed`/`VehicleApi` só se o consumidor da velocidade exigir; U0 recebe `MainActivity`/`Prefs` na onda 2 e devolve.

## Estado por tarefa
| ID | Estado | Evidência |
|---|---|---|
| V3-00 | concluída | este documento |
| V3-01 | concluída (JVM) | C2a sonnet/low (parâmetro de invocação); só teste alterado; `RaiseFdTest` 9/9 verde 3× seguidas (`--rerun-tasks`) pelo principal — `docs/plans/v3/V3-01_C2a.md` |
| V3-04 | concluída (JVM) | C3a sonnet/medium; defeito por leitura: `onEnded` abria o portão PCM antes da reafirmação do Shell; correção em `:aaengine` (`SuspendReasons.kt`); `SuspendReasonsTest` 6/6, `SuspendablePcmIngressTest` 7/7, `AaSuspendReasonsTest` 12/12, `EmbeddedAaProjectionTest` 16/16 — `docs/plans/v3/V3-04_C3a.md`; sem prova no T3 |
| V3-02 | engenharia offline concluída; **instalação BLOQUEADA** | C1 sonnet/medium; `tools/prepare_check.py gate` (backup só conta após verificação no PC numa cópia; timeout PC 30 s > 20 s do receiver; transferência com timeout próprio); `tests/test_prepare_gate.py` + `test_prepare_check` 19 OK; suíte Python 594 OK. Condição: vc27 não devolve `trip_*` e não há caminho conforme para parar os escritores — libera com (A) ensaio da "janela estável" no emulador aceito como snapshot coerente, ou (B) autorização específica do usuário para `am force-stop br.os308.shell` (hoje negado por `Adb308.psm1`). Ensaios 5.1–5.3 no emulador pendentes — `docs/plans/v3/V3-02_C1.md` |
| V3-03 | concluída (JVM dirigida) | `docs/plans/v3/V3-03_C2b.md`; cache de velocidade sem renovação por repetição idêntica |
| V3-05 | concluída (JVM dirigida) | `docs/plans/v3/V3-05_C3b.md`; EQ nativo bloqueado sem referência persistida suficiente |
| V3-06 | concluída (JVM dirigida) | `docs/plans/v3/V3-06_U0.md`; navegação, abas, tema e proteções de condução |
| V3-07/08 | concluída (JVM dirigida) | `docs/plans/v3/V3-07_08_U1.md`; Home, histórico, painel e Trip A/B |
| V3-09 | concluída (JVM dirigida) | `docs/plans/v3/V3-09_U2.md`; apresentação Android Auto |
| V3-10/11 | concluída (JVM dirigida) | `docs/plans/v3/V3-10_11_U3.md`; Ajustes e Som |
| V3-12 | ferramenta pronta; testes PS pendentes | `docs/plans/v3/V3-12_Q1.md`; captura exige serial/porta e API25, PNG validado |
| V3-13 | runner compilado; evidência bloqueada por fixture | `docs/plans/v3/V3-13_Q2.md`; runner isolado existe, nenhum cenário UI-01…20 aprovado |
| V3-14 | revisão de código aprovada | `docs/plans/v3/V3-14_R_review.md`; 2 importantes e 1 menor corrigidos; sem evidência API25 |
| V3-15…V3-17 | pendentes | capturas/gates, artefatos e fechamento |

Limitação registrada: o hook context-mode nega gradle no Bash dos subagentes; o principal executa os testes por `ctx_execute`.

## Decisão do principal — composição única de rotas (V3-06, antes de U0 editar)
| ID (inalterado) | Nome de UI | Aba-mãe (`tabFor`) | Observação |
|---|---|---|---|
| `home` | Início | home | Home mantém atalho direto para Minhas viagens |
| `history` | Minhas viagens (aba: **Viagens**) | `history` se existir; senão `trip` | subnavegação única Atual \| Histórico \| Resumos; `requestCurrent()` preservado |
| `tripab` (**novo**) | Computador original (Trip A / Trip B) | `trip` | apresentação extraída do painel atual de `HistoryScreen` (U1); somente leitura; mesma fonte Raise |
| `trip` | Carro (aba) / Veículo (título) | trip | entradas: Painel (`bordo`), Veículo, Computador original (`tripab`), Mais |
| `bordo` | Painel | trip | "Zerar viagem" → opções secundárias "Reiniciar percurso do painel" (mesmo efeito: `BoardFeed.resetTrip()`) |
| `obd`, `charts`, `maint`, `diag`, `bordoraw`, `parking` | Motor, Gráficos, Manutenção, Diagnóstico, Dados brutos, Estacionar | trip | em Carro → Mais; IDs antigos continuam abrindo |
| `nav` | Mapa | nav | |
| `auto` | Android Auto | aba `auto` se explicitamente configurada; senão `nav`; senão `home` | seleção de aba não muda a regra de levantar a projeção |
| `navapps`, `splitmedia` | Apps de navegação, Tela dividida antiga | nav | |
| `music` | Mídia | music | |
| `player`, `bluetooth`, `radio` | Arquivos, Telefone, Rádio | music | |
| `eq` | Som | music | resumo primeiro; Audio Studio em "Ajustes avançados de som" |
| `apps` | Apps | apps se existir; senão nenhuma | sai do padrão; continua no editor e em atalho |
| `settings` | Ajustes | (engrenagem) | categorias são **subpáginas internas** de `SettingsScreen` (sem IDs novos) → herdam `DriveMode.screenBlocked("settings")` |
| `theme`, `profiles` | Tema, Perfis | home | `theme` continua bloqueado dirigindo |

- Barra padrão **sem `theme_json` salvo**: `home, history, nav, music, trip` (Início \| Viagens \| Mapa \| Mídia \| Carro). `ThemeSpec.TAB_IDS` ganha `history`; `MAX_TABS` continua 6.
- **Tema salvo**: lista e ordem preservadas, sem regravar; editor passa a oferecer Viagens.
- `ThemeSpec.defaults()`: destaque noturno `#2EA8FF` com texto `#0B1220`; cores salvas pelo usuário não migram.
- Única rota nova: `tripab`. Ela é só leitura, por isso não entra em `DriveMode`.
