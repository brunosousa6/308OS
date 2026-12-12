# 10 — Testes reais, AVD clicável, CI e entrega de APK vc48

## 10.1 — Primeiro teste = estado baseline congelado

**Antes de alterar arquivos:**

```powershell
git fetch origin
git checkout main
git pull --ff-only origin main
git rev-parse HEAD
git status --short
git switch -c feat/vc48-native-audio-boot-mini-navigation
```

- Se o HEAD for diferente de `0d70d5f38dad9d194a584a816e8d3113cc31c373`, verificar a diferença e ajustar apenas as partes ainda faltantes. Não fazer reset forçado nem cherry-pick cego.
- Guardar log do CI atual, lista de testes e artefatos aprovados.
- Ler os apontamentos da vc47: `SESSION_HANDOFF.md`, `STATUS.md`, `docs/field/VC43_CORTES_TEXTO_20261211.md`.
- Preservar a vc47 instalada, arquivos da ROM 0.8 e backups; **não instalar nada na central** para validar offline.

## 10.2 — Comandos de build existentes

Os caminhos são da raiz do repo no Windows (PowerShell). Verificar o contrato exato do Gradle wrapper antes de executar e respeitar `-Pemu` somente para AVD:

```powershell
cd android
.\gradlew.bat -Pemu :app:assembleEvalDebug
.\gradlew.bat -Pemu :app:testEvalDebugUnitTest
.\gradlew.bat :app:assembleLauncherDebug
.\gradlew.bat :app:lintEvalDebug :app:lintLauncherDebug
cd ..
```

Se um comando de build já é roteado por scripts do repo, use os scripts de produção equivalentes; **não** declarar que rodou todos se parte não executou. A variante `eval` contém dados simulados e é para emulador; `launcher` é a candidata para hardware **somente após gates e autorização**.

Testes complementares: descobrir o comando oficial no workflow `.github/workflows/ci.yml` (não inventar `pytest` se o pipeline usa unittest), rodar suite Python, PowerShell, JVM e testes estáticos AIDL/ABI. Anotar resultados e número de testes por fonte.

## 10.3 — Emulador clicável, não book como entrega

O script **já existe**: `scripts/avd_clickable.ps1`. Ele utiliza a configuração `os308_t3_71`, 1024×600, API25, 160dpi, porta 5676 e abre janela **visível**, sem `-no-window`.

```powershell
pwsh scripts/avd_clickable.ps1 -Build
```

Validação mínima:

1. O script recusa serial não emulador e nunca toca a central.
2. Build `eval` identificado por versionCode e commit.
3. Janela gráfica **continua aberta** após script terminar.
4. Usuário pode navegar pelo 308OS com mouse/cliques.
5. Menu Painel SIMULADO contém cenários de navegação AA e áudio pós-boot (somente simulado).
6. Os cenários simulados têm rótulo `SIMULADO` e jamais gravam em `nwd_native_mine`, viagens reais ou Settings.System.
7. Não encerrar o AVD até usuário terminar a inspeção visual, quando há ambiente gráfico.

Se o Claude estiver rodando sem desktop/sessão gráfica, registrar a limitação; não substituir a validação por PDF declarando que o emulador foi entregue aberto. Capturas e probe são complementares.

## 10.4 — Matriz A: áudio

| Teste | Situação | Resultado exato |
|---|---|---|
| A01 | Auto-restauração OFF no boot | Zero envios tx6 |
| A02 | Perfil inexistente | Zero envios, motivo perfil ausente |
| A03 | Perfil capturado sem confirmação audível | Toggle impedido; zero envios |
| A04 | Build fingerprint diverge | Zero envios; exige revisão/reconfirmação |
| A05 | Boot NWD instável: 0/1/2 snapshots | WAIT; zero envios |
| A06 | Boot estável 3 snapshots + opt-in | No máximo uma execução |
| A07 | ACC desligado/standby | WAIT; zero envios |
| A08 | Chamada ativa/UNKNOWN | WAIT; zero envios |
| A09 | Ré ativa/indisponível | WAIT; zero envios |
| A10 | Configuração já coincide | NO_CHANGE; zero envios |
| A11 | 2 `onCreate` na mesma inicialização | Uma execução global no máximo |
| A12 | 2 processos após install -r (O-08) | Nenhum segundo writer; reportar bloqueio |
| A13 | Processo/app reinicia, mesmo boot token | Não reaplicar automaticamente |
| A14 | Novo boot token verdadeiro | Pode liberar 1 nova tentativa |
| A15 | Intervenção manual durante espera | Interrompe auto-restore e não substitui usuário |
| A16 | Ré/chamada começa entre 2 tx6 | Aborta comandos restantes, preserva relatório parcial |
| A17 | Perda de Settings após readback inicial | Não marcar 'persistência confirmada'; reler após estabilização |
| A18 | Erro de persistência boot-before | Fail-closed; não envia |
| A19 | Auto-restore | Bytes de `nwd_native_prev` idênticos antes/depois |
| A20 | Perfil manual foi atualizado | Confirmação antiga inválida, não auto-aplica |
| A21 | Limites do IC indisponíveis | Não escrever e não extrapolar valor |
| A22 | Volume, mudo, fonte e loudness não incluídos explicitamente | Não alterar itens fora do perfil permitido |
| A23 | Captura manual pelo NWD + confirmação do usuário | Opt-in habilitável sem forçar envio prévio |
| A24 | Áudio indisponível em hardware | Estado honesto: pendente em campo |

Usar FakeCentral/FakeClock já existentes em `android/app/src/test/java/br/os308/shell/media/NativeAudioStateRepositoryTest.java`. Acrescentar novas suites separadas sem reescrever manual testadas.

## 10.5 — Matriz N: navegação minimizada

| Teste | Evento | Aceite |
|---|---|---|
| N01 | AA conectado, sem rota | Carro sem seta falsa |
| N02 | Esquerda 320m | Seta curva esquerda + 320m + rua quando disponível |
| N03 | Direita 150m | Seta direita, sem reaproveitar direção antiga |
| N04 | Siga em frente | Seta reta |
| N05 | Rotatória, saída conhecida | Símbolo com saída real/normalizada |
| N06 | Manobra não suportada | Texto, ícone neutro, nunca direção inventada |
| N07 | Distância -1 | '—' ou distância oculta, não `-1 m` |
| N08 | Evento de rota terminada | Seta some imediatamente |
| N09 | AA desconectou/morreu | Descartar posição/rua da sessão anterior |
| N10 | Callback antigo após novo bind | Não altera o novo snapshot |
| N11 | Mensagem NAV envelheceu > TTL | Seta removida; não congelar giro antigo |
| N12 | Ré ativa | Navegação oculta/sem interação; câmera intocada |
| N13 | Chamada ativa | Não competir com chamada, AA suspenso conforme política atual |
| N14 | AA minimizado | Mídia e próxima manobra aparecem sem Surface; sessão permanece |
| N15 | No telefone Waze ausente | Não afirmar Waze aberto/iniciado |
| N16 | Waze no telefone, sem campo de radar AA | Sem ícone falso de radar; alertas sonoros só se o telefone emitir |
| N17 | Waze native HU com notificações autorizadas | Apenas dados explícitos e verificados, nenhuma inferência de radar por texto |
| N18 | AA reconecta | Contexto anterior limpo, novo NAV chega corretamente |
| N19 | Touch seta no carro | Abre modo AA dividido ou navegação válida; bloqueado por ré |
| N20 | Modo leve/fora de primeiro plano | Nenhuma animação contínua/callback deixado registrado |

**Tipo real** é preferível a analisar frases portuguesas. Testes de texto `Vire à direita` em vários idiomas não aprovam iconografia tipada se ela não recebeu enum.

## 10.6 — UI / performance

- Avaliar Cockpit V3 nas três colunas: esquerda velocímetro/ECO, centro carro+seta, direita AA+Minha viagem. Não redesenhar V3.
- Conferir a área acima do carro: seta não encobre cumprimento, carro, portas/faróis e não empurra dock.
- `1024×600`, `160dpi`, modo noite/dia, 0, 82 e 120 km/h, AA com/sem capa, título curto/longo, ETA desconhecida, textos longos, ESCALA de fonte padrão do sistema.
- Em AA dividido 75/25, preservar correção vc47 da SurfaceView; testar voltar da ré, alternar divisão, modo minimizado, centro da tela não preto.
- Manter instrumentação `Visual25Instrumentation`, `tools/ui_probe_run.py`. O `probe_status` deve ser `OK` com contagens concretas; PNG sem probe não é gate aprovado.
- Evitar jank perceptível ou regressão de memória; registrar comparação com baseline se houver. Motion sem redraw quando dados não mudam.
- Corrigir de forma isolada os recortes documentados em `docs/field/VC43_CORTES_TEXTO_20261211.md` somente quando ainda reproduzíveis (sem mexer em telas não relacionadas).

## 10.7 — Regressão obrigatória

**Regredir explicitamente:**

- OBD2 e trava O-08 instância única (problema real após instalação vc45).
- CAN Raise 0x7D, Trip A/B, ausência de comandos TX ao veículo.
- Minha viagem, histórico SQLite, ECO, autonomia retida, custos e CSV.
- AA USB, reconexão, capa e progresso, ré, chamada, retorno à Home, split 75/25, modo minimizado e alterações de foco.
- Rádio FM, Bluetooth NWD, volume, fontes, equalização atual, sem DSP duplo não intencional.
- Tema/idioma, telas sem corte de texto e sem scroll inesperado.
- Comandos físicos do volante mantidos.

## 10.8 — Release e rollback

- Sugerir **vc48 0.14.6-alpha**, mas `android/version.properties` prevalece e a alteração deve usar o processo oficial (`bumpVersion`) se existir.
- Compilar e identificar dois artefatos: `eval` (AVD) e `launcher` (candidato a central).
- Conferir assinatura, ABI ARM e minSdk do launcher (não instalar `-Pemu` em hardware).
- Gerar SHA-256 e vínculo exato com HEAD commit.
- CI da branch deve concluir verde antes de candidatura.
- Reusar `PrepareUpdateReceiver` e `scripts/14_deploy_apk.ps1` para instalação, **somente após o usuário autorizar e com carro parado**.
- Preservar backup vc47, plano de rollback, sessões AA/OBD encerradas e guarda de processo único. Não dar `adb install` por fora do fluxo existente.
- Não gerar nova ROM para trocar layout/recursos de navegação. Somente separar proposta ROM 0.9 se a investigação provar necessidade de alteração no serviço/HAL/firmware.

## 10.9 — Entregáveis de teste

`RELATORIOS/RELATORIO_FINAL_VC48.md` com commit, versão, hashes, CI real, lista de casos, resultado de AVD, fontes de áudio testadas, ressalvas de campo, e *exatamente* quais gates estão aprovados. Não declarar persistência nativa física com testes FakeCentral.
