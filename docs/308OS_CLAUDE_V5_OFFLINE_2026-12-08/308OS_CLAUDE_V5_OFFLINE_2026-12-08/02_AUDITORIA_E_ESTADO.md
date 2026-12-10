# Auditoria de fontes e estado do main

## Evidência verificável em 2026-12-08

- **HEAD main:** [`e5b49ae005980ea98bc7e3651c9d92ab52672974`](https://github.com/brunosousa6/308OS/commit/e5b49ae005980ea98bc7e3651c9d92ab52672974) (`wip(v4): partial legacy SQLite snapshot lab (SIGSTOP) and session handoff`). Mudou `SESSION_HANDOFF.md`, 2 documentos V4-13, 4 arquivos de laboratório/verificador/teste. **Nenhum fix de frontend neste commit.**
- **Workflow CI no HEAD:** [48053176631](https://github.com/brunosousa6/308OS/actions/runs/48053176631): Android, Python e PowerShell reportados **success**. Há artefato debug CI de aprox. 17,3 MB; isso **não prova compatibilidade de assinatura com o aparelho**, nem AVD V4-13, nem instalação.
- **Versão de código:** `android/version.properties` = `0.8.1-alpha`, `VERSION_CODE=31`. Nenhuma tag de GitHub Release publicada na consulta.
- **Campo anterior:** `br.os308.shell` vc27 permanece HOME, `br.os308.shell.eval` vc31 instalada e coexistente no último relatório de campo. A conexão caiu depois e a porta ADB Wi-Fi ficou fechada; agora o usuário está SEM bateria e a sessão é offline. Não inferir que o dispositivo ainda responde.
- **vc31 Eval — confirmado no relatório de campo:** splash, Home 1024x600, Carro, Viagens/Histórico, bloqueio de Ajustes com simulação, aparência e edição de tema. PSS 20–32 MB, cold start 1219ms, sem crash durante aquele teste. Sem ensaio de AA/OBD/rádio/áudio na Eval; sistema vc27 não foi substituído.
- **20/20 UI V4:** testes visuais com superfície e dados **SIMULADOS** no AVD. Não homologam hardware, touch real, ré, áudio, BT ou GPS.
- **Banco:** vc30 reproduziu `duplicate column name: calc_ver` na primeira abertura API25; vc31 corrigiu criação, migração de vc27 e reabertura no ensaio. `user_version` permaneceu 1.
- **V4-13 SIGSTOP:** no PC/Linux 20/20 snapshots positivos, pausa observada 50–90 ms, restore 119 linhas, negativos rejeitados conforme `V4-13_lab_resultado.json`. O autor classifica o trabalho **WIP / não revisado**; AVD com app real, revisão e validação de guardas pendentes. Windows pula um ensaio dependente de Linux/WSL (não é prova de execução nesse ambiente). Nenhuma operação no veículo está autorizada.

## Pendências reais, em vez de repetir o que está feito

| Área | Estado | Próximo gate |
|---|---|---|
| Home Eval, mistura real/simulado | Reprovado no campo | Corrigir rotulagem por valor, testes e PNGs dirigidos |
| Rápidas Eval: Wi-Fi/BT/brilho/volume globais | Risco funcional | Tornar ações seguras/indisponíveis na Eval; verificar testes |
| Aparência: faixa/card vazio | Defeito visual | Corrigir e fazer screenshot 1024x600 |
| Opções: barras do sistema invadem UI | Defeito visual | Corrigir configuração de janela/popup e regressão |
| `run-as` = `corrupt installation`, relaunch path antigo | Causa desconhecida | Inspeção offline do código/logs; não apagar ou reparar dados reais |
| OBD vc27 (23,2 s 1º DATA; 79,2 s maior gap RPM; 5 reinits) | Campo reprovado | Hipóteses/testes dirigidos, não atribuir à vc31 |
| AA/OBD/áudio no Eval vc31 | Não testado no carro | Planejar ensaio futuro sem disputa de recursos; não simular aprovação física |
| CAN/trip 92,1 km local × 68 km Trip A | Indeterminado | Protocolo de comparação sincronizada para próxima visita |
| Snapshot legado para trocar HOME | **BLOQUEADO** | Revisão A6, laboratório Android API25, guarda, autorização futura |
| Revisão V4-11 / A6 | Pendente | Auditar segurança e integração |
| Release candidato final com marca e assinatura | Pendente | Gates, revisão, arquivo local e hashes |

## Fontes primárias (não confundir datas)

- `docs/plans/v4/RELATORIO_FINAL.md` — última sessão física e tabela de achados.
- `SESSION_HANDOFF.md` — cabeçalho 2026-12-08; as entradas mais antigas são históricas.
- `docs/plans/v4/V4-13_SNAPSHOT_LEGADO.md` e `V4-13_lab_resultado.json` — estado do WIP SIGSTOP.
- `docs/plans/v4/V4-04_CAPTURAS.md`, `V4-05_FIXES_UI.md` — cobertura e limites de V4 visual.
- `docs/plans/v4/V4-08_CAN_VIAGEM.md`, `V4-09_AA_OBD_EQ.md`, `V4-10_GATES.md` — testes anteriores; o trecho "gates incompletos" refere-se à sessão local antiga, enquanto o CI atual ficou verde.
- `docs/testing/VISITA_0.8.X_V4.md` — portão de primeira atualização, **não executar agora**.

**Separação rigorosa:** GitHub fornece código e logs/relatórios versionados; `diagnostics/` e APKs locais podem estar ausentes da cópia. NUNCA inventar acesso aos bytes ausentes.
