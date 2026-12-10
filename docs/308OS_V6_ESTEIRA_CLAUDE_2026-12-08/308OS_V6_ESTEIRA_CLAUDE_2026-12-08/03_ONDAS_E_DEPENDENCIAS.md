# V6 — Esteira, prioridades, agentes e dependências

## A. Estratégia: estabilizar sem expandir

**Objetivo P0:** o projeto pode ter um candidato APK estável sem instalar o HOME. **Objetivo P1:** cada subsistema pode exibir diagnóstico confiável mesmo sem fonte real. **Objetivo P2:** submeter a homologação física quando houver tempo/energia/autorização. Não usar número de testes ou porcentagem inventados como substituto da validação.

### G0 — Congelar a linha-base (sem alterações)
- Executar `python .claude/skills/308os-session-recovery/state.py`, ler `CLAUDE.md` e `SESSION_HANDOFF.md`. Registrar HEAD, branch, `git status`, CI, versões no Git, tags, árvore de documentos e pacotes assinados locais com SHA.
- Classificar achados ainda ativos; resolver contradições entre cabeçalho do STATUS e seções V4/V5.
- Verificar licença do motor AA de terceiro e continuidade da atribuição existente; sem reescrever engine.
- Inventariar ferramentas de custo/token; usar RTK, Caveman, Graphify e Superpowers se disponíveis. Detectar `pwsh` versus Windows PowerShell 5.1, Java/Gradle/SDK/AVD.
- Abrir `docs/plans/v6/V6_00_BASELINE.md`. Gate G0: um único estado com evidência para cada tarefa.

### G1 — Integridade de dados e release (P0, sem central)
- B1: revisão de `legacy_snapshot.sh`, `legacy_snapshot_check.py`, `prepare_check.py` e host ADB; reforçar falhas negativas, mutex/processo duplicado, vigia e transação curta. Não enviar comandos `SIGSTOP` ao carro.
- B2: testar restauração em diretório isolado + migração vc27 -> esquema vigente, IDs, segmentos, campos novos, contagem e escrita posterior. Não testar em banco único do usuário.
- B3: verificar assinatura/certificado/APK local, gerar manifestos de release. `run-as` diagnosticar por fonte AOSP, não reparar proprietários sem prova.
- G1 passa OFFLINE ou AVD, mas **não remove o bloqueio de instalação HOME**.

### G2 — Aquisição OBD e CAN (P0/P1, offline)
- O1: simular ELM `ATDPN=A5` APÓS primeiro DATA, `A0` antes, bytes residuais/prompt tardio, NO DATA em rajada, ECU ausente, SPP vivo, ACC acorda, chamada, morte gocsdk.
- O2: comparar agendamento BASELINE sem alterar metas; não fixar protocolo por padrão. Telemetria por camada e export.
- C1: separar CarInfo (Binder), broadcasts e Raise (logcat); medir idade por sinal e rejeitar cache. Conservar fallback CAN/OBD.
- C2: Trip A/B e MyTrip comparáveis só em intervalos sincronizados; unidades e qualidade por campo.
- G2 passa com fixtures negativas, sem TX CAN e sem falsa confirmação física.

### G3 — Funcionalidades e interface (P1, offline)
- S1: testes de referência/restauração EQ NWD, sem múltiplos efeitos em cascata.
- S2: AA PCM/media/guia/voz/ré/chamada, prioridade e reconexão; sinks sem misturar fontes.
- V1: aperfeiçoar capturas/exports de volante, registro de origem/efeito nativo; mapa de produção continua vazio até prova.
- U1: proveniência Raise em AA/Dividido, UI 1024x600, fonte 1,2, temas e ciclo de vida de popups.
- G3 passa com testes de lógica/UI/AVD; não depende de receber códigos reais do volante.

### G4 — Revisão independente e gate completo
1. Revisor não implementador lê diffs, procura API >25, uso de `NwdTxGuard`/`transact(5)`, chamadas na main thread, resolução de prompts, escritos não previstos e vazamentos de dados.
2. JVM: testes dos dois flavors + módulo AA/DSP; Python stdlib; PS7; lint; montagens de Eval/Launcher ARMv7.
3. AVD Android 7.1.1 x86_64, 1024x600/160dpi: cenários antigos relevantes e novos; capturas guardadas em diagnósticos locais, rastreadas por manifesto.
4. Reexecutar suites após correção de review; se testar só casos selecionados, manter status PARCIAL até gate total.

### G5 — Empacotamento e entrega de código
- Qualquer alteração de código pós-vc32 requer **novo versionCode** (vc33 ou posterior, conferir o arquivo efetivo). Atualizar versionName conforme política do repo.
- Compilar APK Eval/Launcher ARMv7 e comparar `apksigner --print-certs` com assinatura da vc27. Assinatura CI pode ser diferente; NUNCA usá-la como upgrade do HOME.
- Manifesto SHA256, build SHA, tipo (Eval/Launcher), ABI, minSdk, recursos de marca e rollback. Proteger debug keystore.
- Commits coesos, sem `force-push`; GitHub Actions verde; docs `STATE_MATRIX`, changelog, status e handoff atualizados.
- Resultado: **CANDIDATO OFFLINE**, nunca `APROVADO_CARRO` sem campo.

### G6 — Visita física FUTURA
- Primeiro só leitura de identidade/logs/versão/processos. Avaliar bloqueios ativos antes de tocar.
- Depois, com aprovação individual: instalar Eval separada; diagnosticar OBD, som, volante e CAN com usuário e carro parado.
- Backup SIGSTOP e troca HOME exigem AUTORIZAÇÃO SEPARADA e gate específico. Ver `11_ROTEIRO_CAMPO.md`.
- Sem campo, emitir relatório `BLOQUEADO_CAMPO`, não manter agentes rodando indefinidamente.

## B. Dependências e paralelismo

```text
G0 ──> [ B1/B2 backup/verificador ] ──> G1 ──┐
  ├──> [ O1/O2 OBD + C1/C2 CAN ] ──> G2 ─────┼──> G4 ──> G5 ──> G6
  └──> [ S1/S2 áudio AA + V1 volante + U1 UI ] ─> G3 ─┘
```

- Agente A (executor): modifica um domínio por vez; sem mexer em proteção ADB/CAN.
- Agente B (revisor/testes): prepara fixtures e examina um domínio **não editado pelo A**; só após aceite do coordenador troca de domínio.
- Coordenador: cuida do estado, integra, executa gate e faz commits. Máximo 2 subagentes em paralelo.
- Quando bloqueado por campo, não criar “workaround” arriscado. Gerar evidência mínima reproduzível e avançar.
- Trabalhar com lista curta de arquivos. Logs extensos em arquivo, apresentar apenas causas, hashes e número de casos. Não instalar dependências novas se houver ferramenta já incluída no repo.

## C. Roteiro de execução econômica

1. `git status --short`, `git log -5 --oneline`, `git rev-parse HEAD`.
2. Ler arquivos previstos na matriz, não varrer 1.500 arquivos a cada iteração.
3. Um teste que falha ANTES da correção; em seguida patch mínimo; depois mesmo teste passa.
4. Teste negativo para impedir regressão (ex.: pacote Eval não escreve Wi-Fi; tx5 negado; volante desconhecido não aciona música).
5. Revisor independente e teste de integração só quando o domínio estabilizou.
6. Sem retrabalhar ROM, skins, novos codecs, AA wireless ou compra de peças enquanto as frentes P0 estiverem pendentes.

## D. Política de parada

Abortar a frente (não o projeto inteiro) quando houver conflito com alterações do usuário, ausência da prova do protocolo, dado real sem origem, teste que escreva no veículo, mudança de certificado, corrupção de snapshot, regressão de ré/voz/rádio ou duas instâncias concorrendo por SPP/DB. Registrar causa e seguir o que é seguro offline.
