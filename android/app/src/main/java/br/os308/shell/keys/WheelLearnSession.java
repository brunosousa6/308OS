package br.os308.shell.keys;

import br.os308.shell.media.MediaCommand;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Assistente passo a passo de aprendizado de teclas do volante (WH-18).
 * Máquina de estados explícita, pura (sem {@code android.*}) e com relógio injetado:
 * para cada botão da lista, aguarda captura NWD ({@code rawCode}/{@code keyType}),
 * exige repetição idêntica para confirmar ({@link State#CONFIRMED}), trata timeout de 10 s
 * ({@link State#TIMEOUT} com opção {@link #skip()}) e conflito de {@code rawCode} já usado
 * por outro botão ({@link State#CONFLICT}). {@link #cancel()} descarta tudo; {@link #commit()}
 * devolve o {@link SteeringKeyMap} e os aliases aprendidos.
 */
public final class WheelLearnSession {

    public interface Clock {
        long nowMs();
    }

    public static final long STEP_TIMEOUT_MS = 10_000L;

    public enum State {
        WAIT_FIRST_PRESS,
        WAIT_CONFIRM_PRESS,
        CONFIRMED,
        TIMEOUT,
        CONFLICT,
        COMPLETED,
        CANCELLED
    }

    /** Código NWD capturado para um botão lógico. */
    public static final class CapturedCode {
        public final int rawCode;
        public final Integer keyType;

        public CapturedCode(int rawCode, Integer keyType) {
            this.rawCode = rawCode;
            this.keyType = keyType;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof CapturedCode)) return false;
            CapturedCode that = (CapturedCode) o;
            return rawCode == that.rawCode && Objects.equals(keyType, that.keyType);
        }

        @Override
        public int hashCode() {
            return Objects.hash(rawCode, keyType);
        }

        @Override
        public String toString() {
            return rawCode + "/" + (keyType == null ? "-" : keyType);
        }
    }

    /** Resultado imutável devolvido por {@link #commit()}. */
    public static final class CommitResult {
        public final SteeringKeyMap steeringKeyMap;
        public final Map<WheelEvent.LogicalKey, CapturedCode> aliases;

        public CommitResult(SteeringKeyMap steeringKeyMap, Map<WheelEvent.LogicalKey, CapturedCode> aliases) {
            this.steeringKeyMap = steeringKeyMap;
            this.aliases = Collections.unmodifiableMap(new LinkedHashMap<>(aliases));
        }
    }

    private final List<WheelEvent.LogicalKey> buttons;
    private final Clock clock;
    private final Map<WheelEvent.LogicalKey, CapturedCode> learned = new LinkedHashMap<>();
    private final Set<WheelEvent.LogicalKey> skipped = new LinkedHashSet<>();

    private State state;
    private int index;
    private long stepStartedAtMs;
    private Integer firstRawCode;
    private Integer firstKeyType;
    private WheelEvent.LogicalKey conflictOwner;
    private Integer conflictRawCode;
    private boolean lastCaptureMismatched;

    public WheelLearnSession(List<WheelEvent.LogicalKey> buttons, Clock clock) {
        Objects.requireNonNull(buttons, "buttons");
        this.clock = Objects.requireNonNull(clock, "clock");
        if (buttons.isEmpty()) {
            throw new IllegalArgumentException("Lista de botões não pode ser vazia");
        }
        Set<WheelEvent.LogicalKey> unique = new LinkedHashSet<>();
        for (WheelEvent.LogicalKey key : buttons) {
            if (key == null) {
                throw new IllegalArgumentException("Botão nulo na lista");
            }
            if (WheelProfileStore.isProtectedKey(key)) {
                throw new IllegalArgumentException("Tecla protegida não pode ser aprendida: " + key);
            }
            if (!unique.add(key)) {
                throw new IllegalArgumentException("Botão duplicado na lista: " + key);
            }
        }
        this.buttons = Collections.unmodifiableList(new ArrayList<>(unique));
        this.index = 0;
        this.state = State.WAIT_FIRST_PRESS;
        this.stepStartedAtMs = clock.nowMs();
    }

    public State state() {
        return state;
    }

    public int currentIndex() {
        return index;
    }

    public int totalButtons() {
        return buttons.size();
    }

    /** Botão atual em aprendizado, ou {@code null} se sessão concluída ou cancelada. */
    public WheelEvent.LogicalKey currentButton() {
        if (state == State.COMPLETED || state == State.CANCELLED || index >= buttons.size()) {
            return null;
        }
        return buttons.get(index);
    }

    public WheelEvent.LogicalKey conflictOwner() {
        return conflictOwner;
    }

    public Integer conflictRawCode() {
        return conflictRawCode;
    }

    public boolean lastCaptureMismatched() {
        return lastCaptureMismatched;
    }

    public Map<WheelEvent.LogicalKey, CapturedCode> learnedSnapshot() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(learned));
    }

    public Set<WheelEvent.LogicalKey> skippedSnapshot() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(skipped));
    }

    /** Verifica e aplica timeout de 10 s se estiver aguardando captura. */
    public State checkTimeout() {
        if ((state == State.WAIT_FIRST_PRESS || state == State.WAIT_CONFIRM_PRESS)
                && clock.nowMs() - stepStartedAtMs >= STEP_TIMEOUT_MS) {
            state = State.TIMEOUT;
        }
        return state;
    }

    /** Processa um evento NWD capturado durante o passo atual. */
    public State onNwdEvent(int rawCode, Integer keyType) {
        checkTimeout();
        if (state != State.WAIT_FIRST_PRESS && state != State.WAIT_CONFIRM_PRESS) {
            return state;
        }

        WheelEvent.LogicalKey current = currentButton();
        WheelEvent.LogicalKey existingOwner = findOwnerByRawCode(rawCode, current);
        if (existingOwner != null) {
            conflictOwner = existingOwner;
            conflictRawCode = rawCode;
            firstRawCode = null;
            firstKeyType = null;
            lastCaptureMismatched = false;
            state = State.CONFLICT;
            return state;
        }

        if (state == State.WAIT_FIRST_PRESS) {
            firstRawCode = rawCode;
            firstKeyType = keyType;
            lastCaptureMismatched = false;
            stepStartedAtMs = clock.nowMs();
            state = State.WAIT_CONFIRM_PRESS;
            return state;
        }

        // WAIT_CONFIRM_PRESS
        if (firstRawCode != null && firstRawCode == rawCode && Objects.equals(firstKeyType, keyType)) {
            learned.put(current, new CapturedCode(rawCode, keyType));
            lastCaptureMismatched = false;
            state = State.CONFIRMED;
            return state;
        }

        // Segunda captura diferente da primeira: reinicia captura do botão atual
        firstRawCode = null;
        firstKeyType = null;
        lastCaptureMismatched = true;
        stepStartedAtMs = clock.nowMs();
        state = State.WAIT_FIRST_PRESS;
        return state;
    }

    /** Avança para o próximo botão após {@link State#CONFIRMED}. */
    public State next() {
        if (state != State.CONFIRMED) {
            throw new IllegalStateException("next() só pode ser chamado no estado CONFIRMED; atual=" + state);
        }
        advanceStep();
        return state;
    }

    /** Pula o botão atual (usado após TIMEOUT, CONFLICT ou decisão do usuário). */
    public State skip() {
        if (state == State.CANCELLED || state == State.COMPLETED) {
            return state;
        }
        WheelEvent.LogicalKey current = currentButton();
        if (current != null) {
            learned.remove(current);
            skipped.add(current);
        }
        advanceStep();
        return state;
    }

    /** Reinicia a captura do botão atual (ex.: após TIMEOUT ou CONFLICT). */
    public State retry() {
        if (state == State.CANCELLED || state == State.COMPLETED) {
            return state;
        }
        resetCurrentCapture();
        state = State.WAIT_FIRST_PRESS;
        stepStartedAtMs = clock.nowMs();
        return state;
    }

    /** Cancela a sessão sem alterar nada. */
    public void cancel() {
        learned.clear();
        skipped.clear();
        resetCurrentCapture();
        state = State.CANCELLED;
    }

    /**
     * Finaliza e devolve o {@link SteeringKeyMap} e os aliases aprendidos para salvar.
     * Só pode ser chamado após concluir todos os botões ({@link State#COMPLETED} ou último botão {@link State#CONFIRMED}).
     */
    public CommitResult commit() {
        if (state == State.CANCELLED) {
            throw new IllegalStateException("Sessão cancelada não pode ser confirmada");
        }
        if (state == State.CONFIRMED && index == buttons.size() - 1) {
            state = State.COMPLETED;
        }
        if (state != State.COMPLETED) {
            throw new IllegalStateException("Sessão ainda não concluída; estado=" + state);
        }

        SteeringKeyMap map = SteeringKeyMap.disabled();
        for (Map.Entry<WheelEvent.LogicalKey, CapturedCode> e : learned.entrySet()) {
            MediaCommand.Action action = toMediaAction(e.getKey());
            if (action != null) {
                CapturedCode code = e.getValue();
                map.validated(code.rawCode, code.keyType, action, null, true);
            }
        }
        return new CommitResult(map, learned);
    }

    private void advanceStep() {
        resetCurrentCapture();
        index++;
        if (index >= buttons.size()) {
            state = State.COMPLETED;
        } else {
            state = State.WAIT_FIRST_PRESS;
            stepStartedAtMs = clock.nowMs();
        }
    }

    private void resetCurrentCapture() {
        firstRawCode = null;
        firstKeyType = null;
        conflictOwner = null;
        conflictRawCode = null;
        lastCaptureMismatched = false;
    }

    private WheelEvent.LogicalKey findOwnerByRawCode(int rawCode, WheelEvent.LogicalKey current) {
        for (Map.Entry<WheelEvent.LogicalKey, CapturedCode> e : learned.entrySet()) {
            if (e.getKey() != current && e.getValue().rawCode == rawCode) {
                return e.getKey();
            }
        }
        return null;
    }

    private static MediaCommand.Action toMediaAction(WheelEvent.LogicalKey key) {
        switch (key) {
            case NEXT: return MediaCommand.Action.NEXT;
            case PREVIOUS: return MediaCommand.Action.PREVIOUS;
            case PLAY_PAUSE: return MediaCommand.Action.PLAY_PAUSE;
            case PLAY: return MediaCommand.Action.PLAY;
            case PAUSE: return MediaCommand.Action.PAUSE;
            default: return null;
        }
    }
}
