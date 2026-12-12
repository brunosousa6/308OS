# 05 — RECEITA DE BOLO: perfil de som nativo restaurado ao ligar

**Implementar em ordem. Nenhum passo autoriza tocar automaticamente o carro antes do Gate A7.**

## PASSO A1 — teste de falha RED antes do código

Na JVM, usar `NativeAudioStateRepositoryTest.FakeCentral` e reproduzir:

1. NWD publica EQ desejado, usuário `capture()`, depois confirma que o som foi testado.
2. Simular reboot NWD: `mcu_eq`, `mcu_bass`, `mcu_treble`, `mcu_tenor`, `mcu_state_equal` voltam aos valores de default.
3. Sem `apply()` explícito, observar que o app atual **não repõe** o perfil.
4. Testar idempotência: `onCreate` duas vezes na mesma inicialização não pode gerar dois envios.
5. Testar tela Som sem efeito confirmado: ligar auto-restore não deve ser possível.

Registrar `A1_RED.md`, sem inventar resultado de hardware.

## PASSO A2 — nova política pura (sem Android)

Criar `android/app/src/main/java/br/os308/shell/media/NativeAudioBootPolicy.java`:

**Entradas:**

- `enabled` (configuração explícita do usuário);
- `profilePresent`, `profileBuildMatches`, `effectConfirmedForProfile`;
- identificador confiável do boot atual e `alreadyAttemptedThisBoot`;
- `mcu_state`, `arm_ctrl_ic`;
- `reverseKnownInactive`, `callKnownIdle`;
- `snapshotValid`, `stableSamples`;
- `elapsedRealtimeMs`;
- `serviceHealthy`, `recordedManualOverrideSinceBoot`.

**Decisão:** `WAIT / READY / SKIP` + motivo controlado. Regras recomendadas:

- OFF → SKIP sem writes;
- sem perfil/sem confirmação/rom diferente → SKIP;
- init antes de 15s → WAIT;
- `mcu_state != 1`, `arm_ctrl_ic != 1`, ré, chamada ou dados desconhecidos → WAIT;
- menos de 3 snapshots consecutivos iguais (intervalo ≥2s) → WAIT;
- já tentou neste boot ou houve intervenção manual após boot → SKIP;
- READY somente com todos os gates completos.

Usar como referência `CODIGO_REFERENCIA/.../NativeAudioBootPolicy.java`, que compila isoladamente; adaptação aos tipos reais é responsabilidade do agente A.

## PASSO A3 — store de configuração próprio

Criar `NativeAudioBootPrefs.java` utilizando `SharedPreferences` privado (arquivo exclusivo, não sobrescrever `nwd_native_mine/prev/effect`):

```text
native_audio_auto_enabled=false
native_audio_autorestore_confirmed_fingerprint=<fingerprint-ou-hash>
last_boot_token=<identificador>
last_attempt_result=<status>
last_attempt_wall_ms=<timestamp>
last_requested_profile_hash=<SHA do perfil salvo>
last_applied_profile_hash=<SHA>
retry_count=0
```

Persistência crítica com `.commit()` no worker antes de qualquer envio. Não registrar nome do usuário, conteúdo de chamadas, contatos ou localizações.

**IDENTIFICAÇÃO BOOT:** preferir `Settings.Global.BOOT_COUNT` se confirmado disponível na NWD Android 7.1; se ausente, usar um detector de reinício baseado em uptime persistido + ação `BOOT_COMPLETED` (quando disponível). Se não conseguir distinguir novo boot de simples recriação da Activity, falhar fechado: não reaplicar automaticamente. Não implementar token aleatório gerado a cada `onCreate`.

## PASSO A4 — duas formas de confirmação explícita

A UI `EqScreen.java` tem `onMineCapture()` e `onMineConfirm()`, mas `confirmEffect()` só confirma controles que o 308OS acabou de aplicar. Criar também um caminho para o cenário real do usuário:

**Fluxo usuário configurou no app NWD:**
1. Abrir `Som da central (NWD)` e regular ao gosto.
2. Voltar ao 308OS e tocar `Capturar o som atual`.
3. Mostrar todos os valores lidos e quaisquer controles sem suporte.
4. Oferecer botão **`Ouvi e confirmei este perfil`** (não envia nada) que grava atestado EXPLÍCITO, somente se re-leitura confirma que os valores ainda são os capturados.
5. Confirmar versão do firmware e hash do perfil, com timestamp. Alterar/recapturar perfil invalida aprovação anterior.
6. Só então liberar a escolha `Restaurar automaticamente ao ligar` (default OFF).

**Fluxo 308OS aplicou manualmente:** usar `onMineApply()` e `onMineConfirm()` já existentes para a confirmação; o novo store recebe o hash do perfil vigente.

A confirmação de audição nunca é deduzida de `Settings.System`. Permitir revogação explícita da confirmação.

## PASSO A5 — coordenador único, sem duplicar serviço

Criar `NativeAudioBootCoordinator.java` com:

- `ExecutorService` serial único;
- `AtomicBoolean` impedindo disparos concorrentes;
- porta `AudioStateReader` via `NwdMediaControl.readSnapshot()`/`readBaseline()`;
- porta `SoundApplicator` via o **mesmo** `NwdMediaControl.nativeAudio()`;
- `BootTokenProvider` injetável;
- resultados `DISABLED`, `WAIT_NWD`, `BLOCKED_REVERSE`, `BLOCKED_CALL`, `BLOCKED_UNSUPPORTED`, `ALREADY_APPLIED`, `APPLIED_PUBLISHED`, `PARTIAL`, `FAILED`;
- callbacks de status para a UI no main thread;
- logs compactos com nome/tag `308os.audio.boot`.

**Gatilho:** chamar `coordinator.onLauncherReady()` de `MainActivity.onCreate`/`onStart` no contexto correto. Registrar evento de BOOT_COMPLETED somente se a Activity não cobre o ciclo real; não duplicar triggers. No Android 7.1/ROM NWD, o launcher é iniciado no boot, mas o serviço de áudio pode ainda não estar pronto.

**Timer:** espera limitada por evento/sonda (máx. 90s a partir do início do monitor). Preferir `ContentObserver` de `mcu_state`, `arm_ctrl_ic`, `mcu_eq`, `mcu_bass`/etc. e amostragem lenta; no máximo 3 retentativas de leitura, sem polling pesado na main. O `onLauncherReady()` não envia nada sozinho se `enabled=false`.

**Reentrância/O-08:** usar uma trava interprocesso ou liderança segura compartilhada com `ObdOwnership`; confirmar que só o processo dono inicia. Se a trava falhar, **sem writes**. Registrar o 2º processo como erro, sem criar um novo writer.

## PASSO A6 — auto-apply SEM corromper o som anterior manual

**PONTO DE CÓDIGO CRÍTICO**: `NativeAudioStateRepository.run(false)` atualmente GRAVA `prevStore` a cada aplicação manual. Chamá-lo diretamente no boot sobrescreveria a última cópia manual com os padrões do reboot, destruindo uma restauração útil.

Portanto, **NÃO chamar simplesmente `nativeAudio.apply()` no onCreate**.

Alterar a API do repositório para uma origem explícita:

```java
public enum ApplyOrigin { USER, AUTO_BOOT }
public Report apply() { return run(false, ApplyOrigin.USER); }
public Report applyAfterBoot() { return run(false, ApplyOrigin.AUTO_BOOT); }
public Report restorePrevious() { return run(true, ApplyOrigin.USER); }
```

Dentro de `run()`:
- conservar `run(false, USER)` exatamente como antes: cópia manual em `prevStore` ANTES de escrever;
- `AUTO_BOOT`: **não gravar `prevStore` manual**; gravar snapshot anterior ao boot em store **separado** `nwd_native_boot_before` (com `commit()` + readback). Se cópia falhar, não escrever;
- para ambos, usar `buildPlan`, `Sender`, `eqSendAndWait`, `NwdMediaGuard`, `GAP_MS=150` e `READBACK_MS=1500` sem atalhos;
- contabilizar por controle solicitado/aceito/publicado; efeito físico continua “pendente de audição” até validação posterior;
- marcar `attemptedThisBoot` de maneira durável **antes do primeiro tx6** para impedir 2 execuções simultâneas no mesmo boot;
- se plano vazio porque já igual, resultado `NO_CHANGE`, sem escrita e sem gravar outro backup;
- se ocorrer falha, parar os próximos envios, **não começar re-aplicação sem limite**;
- a opção `Restaurar som anterior` MANUAL não deve virar o backup do boot.

## PASSO A7 — política de mute/ré/chamada

Condições mínimas para AUTO_BOOT:
- `mcu_state` igual a 1 confirmado;
- `arm_ctrl_ic` igual a 1 confirmado;
- ausência de ré confirmada (`mcu_backcar_state == 0` e política de sinal pertinente);
- chamada **IDLE confirmada** via `CallStateHub` (nunca interpretar UNKNOWN como IDLE);
- não enviar em meio a troca de fonte ou à tela de NWD áudio sendo ajustada manualmente;
- sessão de áudio sem intervenção manual recente;
- todos os valores devem passar por `NwdMediaGuard` na hora do envio.

Se a ré ou chamada começar entre pré-checagem e um comando, abortar os comandos restantes e reportar `PARTIAL/BLOCKED`. Não enviar comandos para regular volume ou mudo como 'precaução'.

## PASSO A8 — UX da tela Som

Dentro de `EqScreen.java`, sob `Meu som — Peugeot 308`:

- status `Perfil capturado em dd/mm`, `Efeito confirmado pelo usuário / pendente`;
- toggle `Restaurar meu som ao ligar`: OFF padrão, somente habilitável se perfil confirmado/compatível;
- chip `Última inicialização: aplicado/aguardando/bloqueado/sem necessidade`;
- ação `Revalidar agora` (somente leitura);
- botões atuais `Capturar`, `Aplicar meu som`, `Restaurar som anterior`, `Confirmei no som` mantidos;
- `Desativar restauração automática` sempre visível/acessível em Configurações de Som (sem depender de hardware pronto);
- ajuda curta: `A central pode redefinir ajustes no boot; o 308OS espera a NWD estabilizar e só reaplica o perfil confirmado`.

Se a camada nativa for indisponível, manter `Som da central (NWD)` como botão principal e explicar por que auto-restore está indisponível. Não dizer '32 bandas aplicadas' quando só os tipos 0,1,2,5,7,12,13,17 foram enviados.

## PASSO A9 — testes pós-reboot / OBD / AA

Reproduzir pelo menos:

1. OFF + boot: **zero** comandos.
2. Sem perfil, sem user confirm, firmware diferente: zero comandos.
3. NWD indisponível ou `arm_ctrl_ic` desconhecido: zero comandos.
4. Ré ativa, chamada ativa, chamada UNKNOWN: zero comandos.
5. 3 snapshots iguais + perfil válido + habilitado + boot distinto: 1 tentativa por boot.
6. Duas Activities/2 processos: no máximo 1 tentativa global.
7. Perfil já coincide: zero envios.
8. Aplicação parcial: status correto e sem loop.
9. Backup manual preservado após auto boot (verificar store bytes antes/depois).
10. Reinício só do app: não re-aplica o mesmo perfil à força.
11. Regulação manual posterior: não desfazer intervenção do usuário no mesmo boot.
12. Corrida com a NWD que reinicializa `Settings`: comparar antes/depois do serviço e não marcar sucesso se os valores voltarem a divergir logo depois.
13. FM/BT/AA, ré, chamada: sem estouros ou alterações de volume indevidas.

## PASSO A10 — gates de campo

A implementação **não autoriza auto-restore no veículo** por si. Após teste manual no carro parado:

- ouvir e confirmar perfil capturado;
- confirmar mudança real em som e readback;
- ligar opção em UI com consentimento;
- fazer 1 reboot normal acompanhado com log A-B;
- se falhar, desligar toggle e restaurar manual;
- repetir depois em fonte AA, FM e BT e com ACC, sem afirmar que simulações bastam.

Somente após esses ensaios classificar `A7=PASSOU_CAMPO`.
