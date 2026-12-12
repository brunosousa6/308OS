# 13 — EXECUTE ASSIM: roteiro para a sessão Claude Opus

Este é o arquivo que o usuário pode colocar na conversa com Claude: **Opus executa o plano, sem rediscutir o produto**. O pacote completo foi construído por auditoria do GitHub (HEAD vc47); nunca concluir que testes físicos passaram só porque relatórios antigos dizem isso.

## Passo 0 — preparar

1. Abrir `00_LEIA_PRIMEIRO.md` e `01_ESTADO_GIT_PROVAS_E_LACUNAS.md`.
2. `git fetch; git status; git rev-parse HEAD`, confirmar base `0d70d5f` ou HEAD mais recente, nunca perder diffs.
3. Verificar `.claude/skills/*` e usar skills instaladas pertinentes sem gastar tokens buscando tudo.
4. Abrir `03_MAPA_CODIGO_E_ARQUIVOS.md` e conferir cada caminho na árvore atual. Se mudou, localizar o equivalente e registrar, sem inventar.
5. Criar branch `feat/vc48-native-audio-boot-mini-navigation`; manter `main` intacta até revisão.
6. Criar relatório `RELATORIOS/BASELINE_CHECADO.md`: HEAD SHA, CI atual, versão, comandos de testes e risco.

## Passo 1 — contratos e agentes

1. Ler `11_AGENTES_BRANCHES_ESFORCOS.md`.
2. Inicializar no máximo 2 agentes. Definir posse exclusiva de arquivos e branches/worktrees.
3. Estabilizar interfaces `NativeAudioBootPolicy` e `NavigationSnapshot` ANTES das alterações nas telas e AIDL.
4. Usar `CODIGO_REFERENCIA/*` como exemplos compiláveis, **não copiar sem conferir dependências da main**.
5. Exigir testes RED para bug de reboot e manipulação de nav velha.

## Passo 2 — som (P0)

1. Auditar caminho NWD e registrar hipótese de reset pós-boot versus perda de perfil em usuário.
2. Implementar perfil explicitamente confirmado por quem ouviu o som nativo.
3. Implementar política pura + stores separadas + coordenação de boot NWD sem envios automáticos por default.
4. Modificar `NativeAudioStateRepository` de forma que auto-boot não apague `nwd_native_prev`.
5. Adicionar tela de status e opt-in OFF por padrão.
6. Executar todos os testes de 24 casos A descritos em `10_TESTES_AVD_CI_RELEASE.md`.
7. Guardar resultado de campo PENDENTE se sem hardware. Não tratar FakeCentral como prova de áudio físico.

## Passo 3 — navegação (P1)

1. Mapear `AapNavigation`, `AapNavigationHelper`, AIDL, EmbeddedAaProjection e `CockpitVehicleStage`.
2. Criar snapshot NAV tipado + política de TTL/estado com testes.
3. Aproveitar `NightOverlayState.Navigation` se possível em vez de duplicar parser.
4. Enriquecer evento AA tipado de forma aditiva se necessário (não substituir v6), testar geracao binder.
5. Implementar seta vetorial pequena **acima do Peugeot** com transições suaves, sem cortar o veículo.
6. Usar em Home apenas quando há navegação REAL, e esconder imediatamente em término de rota, ré e chamada.
7. Validar AVD sem/rota com esquerda/direita/reto/rotatória e reconexão AA.

## Passo 4 — integração Waze com limites reais (P1)

1. Confirmar modo minimizado AA e eventos de navegação com Waze no telefone.
2. Preservar alertas sonoros que o telefone oferece, sem mexer em áudio/foco que cause mudo.
3. Descobrir se existe algum evento EXPLÍCITO de câmera/limite na versão de protocolo e no telefone; se não existir, **não implementar ícone de radar**.
4. O atalho `Apps.WAZE` no HU é distinto de abrir Waze no telefone via AA. Não enviar deep link local esperando que abra Waze do telefone.
5. Documentar limitações com nomes de origem reais, sem afirmar detectar radar.

## Passo 5 — UX e QA

1. Preservar Cockpit V3 já construído, não refazer.
2. Validar toda a UI 1024x600 e o mini-player com capa.
3. `pwsh scripts/avd_clickable.ps1 -Build` com janela; usuário clica, livro opcional.
4. Executar suites e CI, rechecando corte/sobreposição e QA de ré/AA/trip.
5. `RELATORIOS/RELATORIO_FINAL_VC48.md` com fatos e pendências.

## Passo 6 — entrega

Entregar:
- commit(s) na branch + instrução de revisão;
- APK eval e launcher compilados e identificados com SHA-256 e assinatura correta;
- AVD clicável com cenários simulados, se houver sessão gráfica;
- registros de todos gates e casos falhos/pendentes;
- nenhum flash/instalação na central sem pedido do usuário;
- relatório de áudio com distinção entre leitura, pedido, valor refletido e ouvido pelo usuário;
- análise ROM0.9 separada se necessária.

## Situações em que Claude DEVE parar uma etapa de escrita

- `arm_ctrl_ic` ou `mcu_state` desconhecidos.
- Ré ou chamada ativa/incerta durante envio EQ.
- Segurança de exclusividade de processo O-08 incerta.
- Snapshot boot-before não salvo de forma síncrona.
- Fingerprint do perfil mudou desde confirmação do usuário.
- App não dispõe do callback NAV tipado; nesse caso esconder seta ou mostrar texto neutro e reportar, jamais adivinhar esquerda/direita de palavras soltas.
- Necessidade de mexer em kernel/HAL para áudio: gerar proposta separada, não incluir patch na vc48 sem validação física.

**Não entregar só plano ou book**. O trabalho termina com código, testes, candidatos APK e emulador clicável.
