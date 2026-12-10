# 04 — Claude é arquiteto E executor: agentes, modelos, esforço e economia

## Decisão obrigatória deste ambiente

**Não usar Codex.** A sessão principal do **Claude Code planeja, implementa, integra e decide**. Subagentes são **somente do Claude**, e apenas quando reduzem trabalho total. Máximo **2 subagentes simultâneos** além da sessão principal. `CLAUDE.md` e skill antiga podem citar 3, mas esta ordem mais restritiva prevalece para esta execução.

## Distribuição inicial

| Função | Responsável | Modelo | Esforço | Tarefas |
|---|---|---|---|---|
| Arquitetura + integração + implementação central | Claude Code principal | Sonnet, se a sessão permitir; Opus só para decisões críticas | médio padrão | N00, N03, N05, N07, N09, N10, N12–N17 |
| Pesquisa de código decompilado, catálogo OEM | subagente `reverse-engineer` | Haiku para grep/índice; Sonnet para análise Binder | baixo → médio se necessário | N02, N04, N06 |
| Testes, triagem, relatórios e fixtures | subagente `test-runner`/`log-analyzer` | Haiku | baixo | N00, N03, N10, N17 |
| Firmware/assinatura/receita, somente lote independente | subagente `firmware-engineer` | Sonnet | médio | N13/N15 quando principal estiver em outro módulo |
| Revisão final de riscos e diffs | subagente `code-reviewer` | Sonnet | médio; alto apenas com justificativa | N11, N16 |

**Prioridades de escalonamento:** primeiro script determinístico → Haiku baixo → Sonnet baixo/médio → Opus apenas em disputa de assinatura OTA, recuperação, arquitetura impossível, segurança ou prova contraditória. Se o CLI não permitir escolher esforço/modelo por agente, registrar no relatório e aplicar a menor alternativa disponível. Nunca inventar métricas de custo/tokens.

## Alocação por ondas, sem conflitos

- **Onda A:** principal faz N00/estado; agente 1 investiga N02; agente 2 cataloga comparação GitHub/licenças N02 ou N11 sem editar código compartilhado. Depois principal reconcilia.
- **Onda B1:** principal faz N03 OBD; agente 1 faz N04 GOC/pairing em arquivos próprios; agente 2 cria testes/fixtures N03. Nunca dois editam `BluetoothTransport.java` ao mesmo tempo.
- **Onda B2:** principal faz N05 Raise; agente 1 N06 CAN config read-only; agente 2 N07 pesquisa APIs de áudio NWD, sem editar NwdMediaGuard no mesmo ciclo.
- **Onda B3:** principal integra N07/N08/N09; agente 1 faz teste `test-runner`, agente 2 revisa licenças e riscos.
- **Onda C:** principal gera imagem e OTA; um agente valida hashes/testes em arquivos disjuntos, outro faz revisão de segurança de fontes. Não paralelizar gravação dos mesmos `.img` nem builds Gradle que disputem memória.

## Skills **do próprio repositório** (usar e respeitar entrypoints)

1. `.claude/skills/308os-session-recovery/SKILL.md` — executar `state.py` no começo e no fechamento; preparar SESSION_HANDOFF.
2. `.claude/skills/308os-agent-orchestration/SKILL.md` — menor modelo suficiente, contratos mínimos de delegação. Sobrescrever limite 3 por **máx. 2** nesta ordem.
3. `.claude/skills/308os-token-efficiency/SKILL.md` — RTK antes dos testes, Graphify para rastrear dependências.
4. `.claude/skills/308os-nwd-reverse-engineering/SKILL.md` — mapa de APK NWD, Jadx por pontos selecionados.
5. `.claude/skills/308os-android-legacy/SKILL.md` — builds, API25, compatibilidade Java e Android.
6. `.claude/skills/308os-firmware-analysis/SKILL.md` — `toolkit fw`, imagens, hashes, comparação sem gravar dispositivo.
7. `.claude/skills/308os-backup-validation/SKILL.md` — R0, verificação de cópias e boot regions.
8. `.claude/skills/308os-adb-diagnostics/SKILL.md` — apenas planejamento; NÃO usar Live nesta sessão.
9. Superpowers — aplicar brainstorming/planos curtos, execução estruturada, debugging sistemático, revisão e verificação; utilizar o workflow instalado que realmente existir.
10. RTK (`rtk`), Graphify (`graphify`), Caveman e Context Mode — se disponíveis, aplicar realmente. Caveman pode não estar exposto como skill; nesse caso adotar output conciso sem alegar uso. `graphify label` **proibido** (gasto de API/LLM); usar `graphify query`/`affected` e `graphify update . --no-cluster` local.

## Contrato mínimo para cada subagente

```yaml
id: Nxx-subtask
objetivo: resultado observável em arquivos específicos
modelo: haiku | sonnet
esforco: baixo | medio
contexto: no máximo ~5 arquivos e um trecho de evidência
arquivos_editaveis: [caminhos EXATOS e exclusivos]
nao_editar: [outros arquivos, STATUS, commits, ROM base]
restricoes: [offline, sem ADB live, sem CAN TX, sem I2C, sem dados pessoais]
testes: [nomes de testes direcionados]
aceite: [resultados mensuráveis]
retorno: {arquivos: [], testes: [], evidencias: [], bloqueios: [], tokens_reais: opcional}
```

## Regras para uso noturno e economia

- Não fazer leitura integral de JADX, logcat ou arquivos binários em prompt. `grep -n`, `sed`, `Read offset/limit`, `graphify affected` e relatórios curtos.
- Scripts primeiro para hashes, versões, grep, JVM e PowerShell. Use `rtk test ...` quando suportado (sem esconder falhas).
- **Sem cron de autoprivilegio**: o Claude trabalha enquanto a sessão está ativa no PC. Se uma ferramenta travar ou um recurso acabar, registrar checkpoint e prosseguir com próxima tarefa local segura. Não prometer continuação automática se a sessão encerrar.
- Testes unitários direcionados na implementação; lote completo apenas em marcos. Repetir só quando o código/cenário mudou.
- Claude principal é dono do Git: commits pequenos, `git add` explicitando arquivos permitidos, `git status` antes de push; nunca subir binários proprietários, dump do carro ou keystore.
- Segurança prevalece sobre prazo e custo.
