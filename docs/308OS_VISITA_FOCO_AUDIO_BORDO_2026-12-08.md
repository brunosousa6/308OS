# 308 OS — Visita à central: SOM + COMPUTADOR DE BORDO (08/12/2026)

**Prompt executável para Claude Code.** Escopo de HOJE: sistema de áudio de qualidade e computador de bordo funcional. **Cockpit V2 fica para AMANHÃ; não implementar, redesenhar ou misturar essa frente na visita.**

## 0. Intenção e autonomia autorizada

O proprietário autoriza **instalar/atualizar in-place** os APKs Eval e Launcher do 308 OS na própria central e **dispensa um novo snapshot/backup obrigatório do banco de viagens** para esta visita. Ele aceita **perder o histórico e as viagens anteriores** se a atualização ou uma correção estritamente necessária o exigirem; a meta é que **a nova gravação de viagens, o computador de bordo e as informações ao vivo funcionem corretamente ao final**. Essa aceitação **não é autorização irrestrita** para apagar apps/sistema, limpar dados gerais, resetar dispositivos, modificar partições ou deixar o veículo sem rádio, ré e HOME. Sem uma intervenção pontual comprovadamente necessária, não apagar nem resetar dados; para uma limpeza de escopo maior que viagens, peça autorização específica.

**Não fazer hoje:** Cockpit V2, retrabalho amplo de frontend, ROM, flash, recovery, MCU, CAN/BSI TX, `tx5`, `0x8F`, protocolo OBD fixo por suposição, `pm clear`, `adb uninstall`, `rm -rf`, troca de firmware, hacks de audio HAL/I2C ou desabilitar proteções globalmente. Não instalar o APK de CI, cujo certificado difere do da máquina que assinou os APKs físicos. Não contornar bloqueio de segurança silenciosamente. Não fingir que DSP de software atua em FM/BT da NWD.

## 1. Contexto real e fontes antes de agir

- Repo: `brunosousa6/308OS`. Na última verificação da main (08/12), HEAD `27591398` e `android/version.properties` = **0.8.3-alpha vc33**. Nenhum Cockpit V2 implementado. Validar `git status`, commit local e candidato atual antes de usar.
- Último **estado físico documentado**: Launcher `br.os308.shell` = **0.6.6-alpha vc27** como HOME; Eval `br.os308.shell.eval` = **0.8.1-alpha vc31**. Na conexão, CONFIRMAR, nunca presumir que continuam iguais.
- Candidatos já arquivados: `backups/apk/33_eval_bd1b8c05b9da.apk` e `backups/apk/33_launcher_1ab4e749d71c.apk`. Ambos vc33, minSdk25, ARMv7, marca local e SHA/certificado registrados em `docs/plans/v6/V6_CANDIDATO_vc33_{eval,launcher}.json`. Verificar existência, hash integral e assinatura no PC; se o candidato atual for posterior, seguir o manifesto atualizado e garantir versionCode superior ao instalado.
- Assinante esperado (SHA-256): `7b38b249a5eca4351a00e3dd94ab6513a80bc0beae6cd6fec02b1d71239eb681`. Nunca trocar de chave para atualizar; preserve `~/.android/debug.keystore`.
- Fontes: `SESSION_HANDOFF.md`; `docs/testing/VISITA_0.8.3_V6.md`; `docs/plans/v6/V6_BKP_RESULTADO.md`; `docs/research/AUDIO_DSP.md`; `docs/STATE_MATRIX.md`; `docs/RELEASE.md`; `docs/research/ELM_STABILITY_ANALYSIS.md` e `docs/research/P2_14_PAINEL_VOLANTE.md`.
- **Atenção à documentação antiga:** `TASKS.md`, `ROADMAP.md`, `RUNBOOK_CENTRAL.md` possuem candidatos históricos. Não instalar vc28/vc29 nem confiar em IPs históricos.

## 2. Preparação TOTALMENTE offline — não consumir conexão com builds

1. Ler `CLAUDE.md`, `SESSION_HANDOFF.md` e as fontes acima. Identificar a árvore realmente pronta. Não criar uma versão nova sem motivo.
2. Conferir localmente o candidato Eval e Launcher com `python tools/apk_candidate_check.py <apk> --signer <SHA256 completo acima> --installed-vc <versão confirmada ou última versão conhecida>`. O script aceita argumento posicional antes de flags; para conferência offline prévia vc31 (Eval) e vc27 (Launcher) são BASE HISTÓRICA e devem ser revalidados no aparelho. Comparar SHA-256 aos manifestos e verificar assets/marca; APKs do CI NÃO servem. Se não houver APK pronto, compilar com o pacote de marca `assets_local/marca/derivados`, rodar suítes necessárias e assinar com o certificado local; armazenar como candidato com hash.
3. Disponibilizar o APK anterior vc27 e Eval anterior vc31 no PC para retorno, sem fazer novo backup de viagens. Verificar os hashes dos APKs antigos; confirmar que `adb install -r -d` é compatível com o build debug, mas não prometer reversão perfeita do SQLite.
4. Confirmar que scripts e logger de PC estão prontos: `scripts/01_connect.ps1`, `scripts/lib/Adb308.psm1`, `tools/obd_goals.py` e relatório local em `diagnostics/session_audio_bordo_<data>/`. O logger deve registrar em disco do PC, sem depender do buffer curto de logcat.
5. A guarda `Invoke-308Adb` não libera `install`; **não desabilitar a guarda inteira**. Preparar antecipadamente um procedimento dedicado de implantação (`adb install -r`) que aceite somente serial confirmado, um de dois package IDs permitidos, APK local verificado, versão ascendente, assinatura esperada, e registre comando/resultado. Os comandos normais de leitura continuam passando pela guarda. Se esse procedimento não estiver auditável/funcional, informar a limitação ao usuário em vez de improvisar desvio inseguro.
6. Planejar reprodução com música do usuário por AA, FM, BT e player local, em volume moderado. Deixar EQ nativo NWD conhecido e uma condição plana/bypass de referência. Sem volumes extremos e sem manipular I2C diretamente.
7. Preparar tabela rápida `fonte | toca? | volume estável? | ruído/estalo? | DSP aplicável? | latência/CPU | nota A/B | resultado` e outra `CAN/OBD/Viagem | fonte | valor | idade | comparado ao painel | resultado`.

## 3. Entrada no carro: instalação primeiro, segurança mínima mantida

**Somente carro parado, alimentação estável, usuário presente, ADB identificado.** Usuário já autorizou nesta conversa o update in-place sem exigir backup novo. Ainda assim, confirmar na tela qual aparelho real está conectado e o pacote/versão/certificado instalado, pois um erro de alvo ou assinante não é aceitável. Não inferir IP de documentação antiga.

1. `pwsh scripts/01_connect.ps1 -Ip <IP informado no momento>`; confirmar `t3-k2001-nwd`, API25, serial real, pacote, versionCode, HOME atual e estado da ré. Se conectado a AVD ou dispositivo desconhecido: parar.
2. Capturar log inicial breve, configuração de áudio e condições dos processos; não realizar varreduras longas. Se existir processo duplicado/orfão, registrar e reavaliar a viabilidade da instalação. Não apagar dados nem matar processos para encobrir.
3. **Eval primeiro:** liberar socket OBD via mecanismo já existente se aplicável; instalar o candidato aprovado **com `-r`, sem `-d`, sem `-t`, sem `-g`, sem uninstall**. Confirme package `br.os308.shell.eval`, versão e que abre. Validar 1 minuto: Home, Dados, Música/Som e ausência de crash; não usar simulação como se fosse valor real.
4. **Launcher em seguida:** depois de prova básica Eval e ausência de regressão óbvia, instalar `br.os308.shell` com o mesmo procedimento auditável. Confirmar que continua HOME, que volta do app rádio/BT/AA, que a imagem da câmera de ré tem prioridade e que ao sair da ré a tela retorna. Se falhar, usar configurações nativas NWD para retornar ao launcher original, ou APK antigo de mesma assinatura (atenção ao histórico). Sem `pm clear` nem desinstalação.
5. Se houver erro `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, `INSTALL_FAILED_VERSION_DOWNGRADE`, falha de identidade, UID, divergência de assinatura ou regressão crítica, interromper a implantação. **Não contornar com exclusão de dados.** A aceitação de perder viagens não autoriza apagar todas as preferências e dados sem decisão específica.

## 4. PRIORIDADE MÁXIMA — SOM DE QUALIDADE

### S0 — Diagnóstico das rotas e base de comparação

- Verificar que o veículo toca normalmente no aplicativo NWD original antes de ajustar qualquer coisa. Escolher volume moderado, mesmo trecho musical do usuário e posições de fader/balanço centralizadas; conferir se não há clipping, chiado, interrupção ou diferença grande entre fontes.
- Coletar `dumpsys media.audio_flinger`/`dumpsys audio` pela guarda de leitura em **FM**, **Bluetooth**, **Android Auto** e **player local**; identificar sessões/rotas reais, AudioTrack/uid e mudanças de fonte. Não assumir que FM/A2DP passam por AudioFlinger. **Na arquitetura atual `SourceStatus.java` marca FM e Bluetooth `SEM DSP`; isso não é defeito automático**.
- Validar `arm_ctrl_ic == 1` e outros pré-requisitos do `NwdMediaGuard`. Se não estiverem presentes, não enviar comandos EQ NWD; usar o painel nativo e registrar indisponibilidade.

### S1 — FM e Bluetooth (NWD)

- Verificar sintonia FM, troca de estação, estabilidade, estéreo quando possível, ausência de ruídos, retorno da fonte.
- Verificar conexão BT, A2DP e controles play/pause/next. Alternar FM -> BT -> FM pelo fluxo nativo autorizado e ouvir se som realmente retorna.
- Ajustar somente **controles NWD já suportados por ADR-008**, através do Audio Studio/comando guardado; antes do primeiro ajuste, capturar referência válida do EQ e verificar que `NwdEqReference` está persistida. Se o gate não liberar, **não o afrouxar**, usar o equalizador próprio da NWD.
- Começar Plano/Neutro, depois pequenos ajustes de graves/médios/agudos, mantendo loudness conservador. Testar balanço e fader em passos pequenos e retorno ao centro; nunca elevar tudo ao máximo nem mexer em ganho/limitador MCU.
- Testar que o ajuste resulta em diferença audível real; leitura de registro apenas não é prova de efeito. Não afirmar DSP de 10 bandas na rota FM/BT.

### S2 — Android Auto e player local (DSP próprio do 308 OS)

- Estabelecer AA USB real; confirmar vídeo, toque, música, voz de navegação e retorno da ré. Primeiro reproduzir música com **DSP em bypass**, conferir áudio estável. Depois habilitar DSP na **mídia apenas** e fazer comparação A/B com volume percebido igualado. Navegação, microfone e chamadas não devem ter DSP.
- Abrir Audio Studio: verificar telemetria de DSP (atividade de processamento, `streams`, `ageMs`, bypass, pico/clipping, underruns). Se a tela indicar `DSP PREPARADO` ou `NÃO VERIFICADO`, não inventar que está ativo. Conferir se os ajustes afetam somente o áudio correto.
- Verificar player local em faixa suportada; se cair em `MediaPlayer` fallback, declarar explicitamente que essa faixa está sem o pipeline DSP próprio.
- Começar com preset plano, pré-amplificação neutra/negativa se houver boosts, alterações leves e limitador conservador. Evitar equalização dupla entre DSP próprio, framework Equalizer e EQ NWD. Provar ausência de estalos ao alterar controles e de clipping/artefatos em graves fortes; não prometer alta fidelidade sem medição acústica.
- Medir CPU e memória na T3 real com bypass vs DSP e acompanhar underruns. Não usar AVD x86 como prova de desempenho físico. Se houver travamento, subalimentação, distorção ou interrupção, voltar a bypass/preset seguro.

### S3 — Sequência de regressão de áudio

1. Android Auto música -> FM -> Bluetooth música -> FM -> Android Auto.
2. Durante AA, instrução de navegação (ducking e recuperação) e retorno após a ré.
3. Se houver condições e autorização do usuário, uma chamada real curta com veículo parado para verificar microfone, áudio de chamada e restauração; não injetar chamadas falsas.
4. Suspender/retomar áudio ou reiniciar app apenas por caminho autorizado, sem comprometer HOME/câmera.
5. Para cada fonte: classificar `FUNCIONA / FUNCIONA COM LIMITAÇÃO / FALHOU / NÃO TESTADO` e registrar o som percebido por proprietário, mais métricas quando existirem.

**Critério de conclusão SOM:** FM, BT e AA audíveis e recuperáveis em transições; sem distorção evidente, sem mudo persistente, sem EQ irreversível, sem conflito com voz/ligação/ré; DSP AA comprovado por telemetria quando dito ativo; controles NWD somente se realmente audíveis e reversíveis. Se uma fonte falhar, não registrar `SOM APROVADO`.

## 5. PRIORIDADE SEGUINTE — COMPUTADOR DE BORDO REAL E VIAGENS NOVAS

### B0 — Estado anterior não é meta de preservação

- O usuário **não exige preservar histórico de viagens prévias**. Não ficar bloqueado repetindo snapshot WAL/`run-as`. Ainda assim, **não apagar nada preventivamente**; basta validar o banco novo e as sessões novas. Se a aplicação estiver com banco danificado, diagnosticar o motivo e propor **somente** reset pontual de dados de viagem por mecanismo do próprio app; não usar `pm clear` nem excluir o pacote por impulso. Não apagar preferências de carro/áudio/AA/BT.

### B1 — Coerência dos sinais

- Verificar no app CAN NWD: velocidade, hodômetro, temperatura externa, piscas e estado de portas quando realmente conhecidos; velocidade zero parado. Conferir origem e idade e distinguir `LIVE`, `STALE`, `HELD`, `MISSING` e `SIMULADO`.
- Conectar o ELM327 BT em uma única sessão SPP (sem dois clientes simultâneos); validar conexão, protocolo informado por `ATDPN` **após primeiro DATA**, RPM, temperatura de arrefecimento, MAP/IAT quando suportados, ausência de valores sem fonte. Não fixar `ATSP5` sem o procedimento/decisão específica.
- Verificar que não há sinal impossível (`0x1999` em consumo, 655,3 L/100km, ou valores negativos sem validade). Valores calculados devem ser chamados de **estimados**, com cobertura/qualidade visíveis. O veículo é Peugeot 308 T7/T71 EC5 Flex 2015, não assumir ECU ou IDs CAN como confirmados sem captura.

### B2 — Viagem nova e persistência

- Criar/iniciar **uma viagem real nova** com ignição, sem iniciar por fixture; verificar que `Minha viagem` aparece, soma distância apenas quando dados recentes e plausíveis existem, acumula tempo corretamente e persiste após voltar à Home, trocar para rádio/AA e retomar o app.
- Comparar no mesmo trajeto curto, com usuário condutor e Claude somente coleta passiva, distância/hodômetro e consumo médio do app contra Trip A do painel (registrar diferenças e fontes; não ajustar algoritmo só para coincidir). Uma diferença não prova defeito sem calibração; documentar critérios e tolerância experimental.
- Sem dirigibilidade/tempo suficiente, testar todos os estados PARADO e registrar trajeto como `NÃO TESTADO`, nunca declarar painel validado em movimento.
- Reinício de aplicativo/ACC apenas se carro parado e sem risco de perder câmera, áudio ou controle; conferir que a viagem retoma em vez de sumir/corromper. Pode ser uma viagem nova se o banco antigo foi perdido, mas tem de gravar e reabrir corretamente.

### B3 — Segurança de fontes

- Nenhum evento de portas/freio de mão não confirmado deve ser exibido como certeza; não ativar envio CAN (`tx5`, `0x8F`, UART/BSI) nem comandos de ajuste físico.
- Se consumo real não for legível, apresentar `ESTIMADO`, `INCONCLUSIVO` ou `SEM DADOS`, não gerar dados inventados. Sem dados do painel, comparar apenas velocidade/hodômetro e marcar consumo para calibração posterior.

**Critério de conclusão BORDO:** velocidade e dados CAN comprovados, RPM/ECT OBD quando presentes, fonte/idade correta, viagem nova gravada/retomada, distância plausível e atualização na UI sem dado falso. Se a leitura de consumo original ou a calibração faltarem, registrar a limitação — não prometer precisão sem prova.

## 6. Tempo de conexão curto: priorização adaptativa

Se a conexão for interrompida ou o proprietário tiver de sair, executar nesta ordem:
1. APK Eval/Launcher e ré/HOME.
2. FM + Bluetooth + AA com áudio e restauração da fonte.
3. A/B DSP no AA e EQ NWD conservador, com possibilidade de restauração.
4. CAN/OBD e viagem nova.
5. Ajustes finos e diagnóstico aprofundado de áudio, comparação Trip A, volante passivo, testes prolongados.

**Não sacrificar a câmera de ré ou o HOME por melhoria de áudio.** Não deixar EQ arriscado ativo após um teste inconclusivo.

## 7. Saída obrigatória

- No PC, dentro do repositório (documentação versionável, sem dados pessoais): `docs/field/AUDIO_BORDO_2026-12-08.md` ou arquivo datado da sessão real, com commit, APK/hash, versões antes/depois, estado da central, testes por fonte, conclusões e falhas.
- Logs brutos/identificáveis somente em `diagnostics/` (ignorado no Git), sem títulos de música, telefone, localização ou dados privados no commit.
- Matriz explícita com quatro rótulos: `PASSOU_CAMPO`, `PASSOU_COM_RESTRIÇÃO`, `FALHOU`, `NÃO_TESTADO`; não confundir AVD/CI com campo.
- Relatar as configurações de EQ aplicadas, sua fonte real e como restaurar; manter o baseline NWD se foi capturado.
- Registrar se o banco antigo permaneceu ou foi perdido, e **se uma nova viagem foi criada, gravada e retomada**.
- Atualizar `STATUS.md`, `SESSION_HANDOFF.md`, `docs/STATE_MATRIX.md` e o roteiro da próxima visita. Fazer commits pequenos após desconectar; não consumir tempo físico com documentação.

## 8. Mensagem final ao usuário — sem excesso de texto

Informe primeiro: 1) Launcher instalado (SIM/NÃO, versão); 2) FM/BT/AA som (OK/limitação/falhou); 3) DSP realmente comprovado onde atua; 4) computador de bordo real (CAN/OBD/viagem nova); 5) histórico antigo preservado/perdido; 6) falhas e próximos passos. Se a meta de som de qualidade não for alcançada, não mascarar o problema nem liberar mudanças de alto risco.
