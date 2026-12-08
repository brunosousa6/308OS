# V6-00 — Baseline G0 (2026-12-08)

## Git e CI

| | |
|---|---|
| Branch | `main` |
| HEAD local | `1b72f5530fc6b9f692daf0fd37cafb4eaaa3601b` |
| origin/main | o mesmo HEAD, sem delta desde o HEAD auditado pelo pacote |
| CI do HEAD | [48074179648](https://github.com/brunosousa6/308OS/actions/runs/48074179648): python, powershell e android **success** (observado nesta sessão) |
| Worktree | limpa. Só os pacotes de instrução não versionados `docs/308OS_CLAUDE_V5_OFFLINE_2026-12-08/` e `docs/308OS_V6_ESTEIRA_CLAUDE_2026-12-08/`, mantidos fora do Git |

## Estado físico (último registro, NÃO telemetria atual)

- HOME `br.os308.shell` vc27 (0.6.6-alpha).
- Eval `br.os308.shell.eval` vc31 (0.8.1-alpha).
- Candidato local vc32 (`backups/apk/32_*`, `GIT_SHA=4ba07e4`, assinante `7b38b249…eb681`) **não instalado**.
- Nenhuma operação na central nesta esteira: sem IP, sem ADB físico, sem instalação.

## Capacidades locais verificadas

| Ferramenta | Estado | Uso nesta esteira |
|---|---|---|
| git / gh (conta dona via token) | ok | commits pequenos; push sem force |
| JDK 17 (Adoptium) + Gradle wrapper | ok | JVM, lint, APK |
| Android SDK, AVD `os308_t3_71` (API25 x86_64, 1024×600@160) | ok | apenas `emulator-5554`, via `adb kill-server` e `tools/avd_adb.py` |
| WSL Ubuntu | ok | testes Linux do snapshot |
| Python 3.14 / PowerShell 7 | ok | suítes `tests/`, `tests/test_scripts.ps1` |
| RTK | ok (hook global) | filtra a saída de comandos |
| Context Mode | ok (plugin) | `ctx_execute` para saídas grandes |
| Graphify | binário em `%APPDATA%\Python\Python314\Scripts`; `graphify-out/` existe | usar só `query`, se necessário; nunca `label` |
| Codex CLI 0.174.0 | instalado, logado (ChatGPT) | executor de 1 tarefa delimitada (teste estático de segurança + auditoria de lacunas); créditos não medidos |
| Caveman | **ausente** | concisão própria |
| Superpowers | não exposto como skill nesta instalação | — |

## Modelos e agentes

- **Sessão coordenadora: Opus 5.5.** O pacote pede Sonnet, mas o modelo da sessão principal não é trocável de dentro dela.
- **Executores:** Codex (1 tarefa) e Sonnet `android-developer` / `toolkit-developer`, esforço medium.
- **Revisor independente:** Sonnet `code-reviewer`, somente leitura.
- Máximo de 2 subalternos simultâneos.

## Matriz inicial (estado de partida do pacote; a coluna "observado" é atualizada na esteira)

| ID | Prio | Lab (pacote) | Campo | Observação G0 |
|---|---|---|---|---|
| B1 | P0 | PASSOU_AVD | BLOQUEADO_CAMPO | Snapshot V5: 40/40 no AVD, 69 testes; falta restore + nova inserção com DDL real (verificar) |
| B2 | P0 | BLOQUEADO_CAMPO | BLOQUEADO_CAMPO | Hipótese B (processo órfão) com evidência de log; A (owner/mode) não verificável offline |
| B3 | P0 | PASSOU_OFFLINE | BLOQUEADO_CAMPO | Assinante vc32 = vc31 conferido localmente |
| O1–O3 | P0/P1 | PASSOU_OFFLINE | BLOQUEADO_CAMPO | Verificar provas negativas específicas (A0→DATA→A5 por sessão etc.) |
| C1–C2 | P0/P1 | PASSOU_OFFLINE | BLOQUEADO_CAMPO | Verificar sentinelas/unidade |
| C3 | P2 | BLOQUEADO_DECISAO | BLOQUEADO_DECISAO | tx5 proibido; produzir catálogo read-only |
| S1–S3 | P1 | PASSOU_OFFLINE | BLOQUEADO_CAMPO | Verificar negativos (sem baseline ⇒ 0 writes; ré+chamada latched) |
| V1 | P1 | PASSOU_OFFLINE | BLOQUEADO_CAMPO | Mapa de produção `disabled()` |
| V2 | P1 | BLOQUEADO_CAMPO | BLOQUEADO_CAMPO | Exige captura física |
| U1 | P1 | EM_ANDAMENTO | BLOQUEADO_CAMPO | Lacuna conhecida da V5 (AA/Dividido sem fonte Raise) |
| U2 | P1 | PASSOU_AVD | BLOQUEADO_CAMPO | Menu+ré e menu AA não testados no AVD |
| F1 | P0 | PASSOU_OFFLINE | — | Gate e manifesto por HEAD |

## Riscos e decisões em aberto (não decidíveis offline)

- tx5 / ADR-018, `/dev/ttyS4`, escrita CAN/BSI: **BLOQUEADO_DECISAO** (nada será implementado).
- Snapshot SIGSTOP na central e troca de HOME: **BLOQUEADO_CAMPO**, que exige autorização específica.
- `ATSP5` fixo: só como hipótese futura, depois de 3 sessões reais. `ATSP6` proibido.
- Mapa do volante: só depois de captura FIELD.

## Plano

1. **G1–G3 (onda 1):**
   - U1, pelo executor Android;
   - auditoria de lacunas de prova + teste estático de segurança, pelo Codex.
2. **Onda 2:** fechar as provas faltantes viáveis offline, priorizadas pela auditoria, com executor e revisor em domínios disjuntos.
3. **G4:** revisão independente; gate único (Python, pwsh7, JVM 2 variantes, lint, APKs); AVD só nos cenários afetados.
4. **G5:** vc33 se houver código de produção, com o mesmo assinante, manifesto e CI.
5. **G6:** roteiro de visita, NÃO executado.
