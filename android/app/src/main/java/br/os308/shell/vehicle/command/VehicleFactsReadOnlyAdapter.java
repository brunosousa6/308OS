package br.os308.shell.vehicle.command;

import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.MonoClock;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * {@link VehicleFacts} SOMENTE OBSERVACIONAL (CMD02). Deriva os fatos do último {@link VehicleSnapshot} que o app já recebeu
 * (nenhuma leitura nova de CAN/MCU/Binder, sem polling, sem thread, sem escrita). Serve para MOSTRAR estado técnico na tela de
 * status dos comandos; não autoriza nenhuma transmissão (o modo real segue fechado por {@code RealModeGate}).
 *
 * <p>Regra geral: só devolve TRUE/FALSE com leitura válida e recente; ausente, vencida, contraditória ou SIMULADA vira
 * {@link Tri#UNKNOWN}. "Velocidade 0" sem carimbo de validade nunca vira "parado". Identidade do APK da NWD não é verificável
 * sem efeito colateral (exigiria ler o pacote/hash em tempo de execução): sempre UNKNOWN. Binder e chamada só têm valor se o
 * chamador informar explicitamente ({@link #observeBinder}, {@link #observePhoneCall}) e a informação ainda for recente.
 */
public final class VehicleFactsReadOnlyAdapter implements VehicleFacts {
    /** Idade máxima do snapshot recebido pelo app (mesmo limite do BoardModel). */
    public static final long SNAPSHOT_MAX_AGE_MS = BoardModel.SNAPSHOT_MAX_AGE_MS;
    /** Idade máxima de ré/ACC vindos sem a marca "mantido" (relógio de parede só serve a ACC; folga larga). */
    public static final long REVERSE_MAX_AGE_MS = 3_000L, ACC_MAX_AGE_MS = 30_000L;
    /** Idade máxima de Binder/chamada informados pelo chamador. */
    public static final long EXTERNAL_MAX_AGE_MS = 5_000L;
    /** Abaixo disto (km/h) o carro conta como parado; a partir disto, em movimento. */
    public static final float STATIONARY_BELOW_KMH = 1.0f;
    private static final String SPEED = "speed_kmh";

    private final MonoClock clock;
    private VehicleSnapshot snap, obdSnap;
    private long snapAtMs;
    private Boolean binder, phone;
    private long binderAtMs, phoneAtMs;

    public VehicleFactsReadOnlyAdapter(MonoClock clock) { this.clock = clock; }

    /** Guarda o último snapshot e o instante (monotônico) em que o app o recebeu. */
    public synchronized void observe(VehicleSnapshot s) { observe(s, null); }

    /** Idem, com o snapshot do OBD-II lido em paralelo (usado só para a velocidade em {@link #stationary()}). */
    public synchronized void observe(VehicleSnapshot s, VehicleSnapshot obd) {
        snap = s;
        obdSnap = obd;
        snapAtMs = clock.nowMs();
    }

    /** Estado do Binder do CanService informado por quem já o conhece (null = não sei). Nunca é inferido aqui. */
    public synchronized void observeBinder(Boolean connected) {
        binder = connected;
        binderAtMs = clock.nowMs();
    }

    /** Chamada ativa informada por quem já a conhece (null = não sei). */
    public synchronized void observePhoneCall(Boolean active) {
        phone = active;
        phoneAtMs = clock.nowMs();
    }

    private boolean fresh(long atMs, long maxMs) {
        long age = clock.nowMs() - atMs;
        return age >= 0 && age <= maxMs;
    }

    /** Snapshot utilizável como evidência de carro REAL: existe, recente, não simulado e com algum dado. */
    private VehicleSnapshot realFresh() {
        VehicleSnapshot s = snap;
        if (s == null || s.simulated || !fresh(snapAtMs, SNAPSHOT_MAX_AGE_MS)) return null;
        if (s.noData.contains(VehicleSnapshot.ALL_SIGNALS)) return null;
        return s;
    }

    private static boolean absent(VehicleSnapshot s, String... ids) {
        for (String id : ids) if (s.stale.contains(id) || s.unavailable.contains(id) || s.noData.contains(id)) return true;
        return false;
    }

    /** Evidência de um sinal de carroceria: existe e (mantida enquanto o serviço vive OU idade conhecida dentro do limite). */
    private static boolean evidenceOk(VehicleSnapshot s, String id, long maxAgeMs) {
        VehicleSnapshot.Evidence e = s.evidence.get(id);
        if (e == null) return false;
        return e.held || (e.ageMs >= 0 && e.ageMs <= maxAgeMs);
    }

    /** Fonte da identidade do APK da NWD (C41/D6). Sem fonte: UNKNOWN (falha fechada), como antes. */
    public interface IdentitySource {
        Tri identity();
    }

    private static final long IDENTITY_CACHE_MS = 30_000L;
    private volatile IdentitySource identitySource;
    private Tri identityCached = Tri.UNKNOWN;
    private long identityAtMs = Long.MIN_VALUE;

    public void setIdentitySource(IdentitySource s) {
        identitySource = s;
        synchronized (this) { identityAtMs = Long.MIN_VALUE; }
    }

    /** Leitura do PackageManager com cache curto (só leitura); erro ou ausência de fonte = UNKNOWN, nunca TRUE. */
    @Override public Tri nwdApkIdentityVerified() {
        IdentitySource s = identitySource;
        if (s == null) return Tri.UNKNOWN;
        synchronized (this) {
            long now = clock.nowMs();
            if (identityAtMs != Long.MIN_VALUE && now - identityAtMs >= 0 && now - identityAtMs < IDENTITY_CACHE_MS) return identityCached;
            Tri v;
            try {
                v = s.identity();
            } catch (RuntimeException e) {
                v = Tri.UNKNOWN;
            }
            identityCached = v == null ? Tri.UNKNOWN : v;
            identityAtMs = now;
            return identityCached;
        }
    }

    @Override public synchronized Tri binderConnected() {
        if (binder == null || !fresh(binderAtMs, EXTERNAL_MAX_AGE_MS)) return Tri.UNKNOWN;
        return binder ? Tri.TRUE : Tri.FALSE;
    }

    @Override public synchronized Tri accOnFresh() {
        VehicleSnapshot s = realFresh();
        if (s == null) return Tri.UNKNOWN;
        if (s.accHeld != null) return s.accHeld ? Tri.TRUE : Tri.FALSE;   // estado por evento, fonte viva
        if (s.accOn == null || absent(s, "acc_on")) return Tri.UNKNOWN;
        if (!evidenceOk(s, "acc_on", ACC_MAX_AGE_MS)) return Tri.UNKNOWN;
        return s.accOn ? Tri.TRUE : Tri.FALSE;
    }

    /** Parado só com velocidade LIVE e dentro do limite do próprio sinal; fontes LIVE que discordam = UNKNOWN. */
    @Override public synchronized Tri stationary() {
        VehicleSnapshot s = realFresh();
        if (s == null) return Tri.UNKNOWN;
        Tri can = Tri.UNKNOWN, obd = Tri.UNKNOWN;
        if (!absent(s, SPEED)) {
            can = speedOf(s.carSignals.get(SPEED));
            obd = speedOf(s.signals.get(SPEED));
        }
        // fonte ativa = CAN: o OBD vem à parte; parado, a velocidade do CAN vence em 3 s porque só muda por evento
        VehicleSnapshot o = obdSnap;
        if (obd == Tri.UNKNOWN && o != null && !o.simulated && !absent(o, SPEED)) obd = speedOf(o.signals.get(SPEED));
        if (can == Tri.UNKNOWN) return obd;
        if (obd == Tri.UNKNOWN || obd == can) return can;
        return Tri.UNKNOWN;
    }

    private static Tri speedOf(VehicleSnapshot.Signal g) {
        if (g == null || g.state != br.os308.shell.vehicle.SignalBank.State.LIVE || g.value == null) return Tri.UNKNOWN;
        if (g.limitMs > 0 && g.ageMs > g.limitMs) return Tri.UNKNOWN;
        if (g.ageMs < 0) return Tri.UNKNOWN;
        if (g.value.isNaN() || g.value < 0f) return Tri.UNKNOWN;
        return g.value < STATIONARY_BELOW_KMH ? Tri.TRUE : Tri.FALSE;
    }

    @Override public synchronized Tri reverseGear() {
        VehicleSnapshot s = realFresh();
        if (s == null || s.reverse == null || absent(s, "reverse")) return Tri.UNKNOWN;
        if (!evidenceOk(s, "reverse", REVERSE_MAX_AGE_MS)) return Tri.UNKNOWN;
        String g = s.gear == null ? "" : s.gear.trim().toUpperCase(java.util.Locale.ROOT);
        boolean known = !g.isEmpty() && !"?".equals(g);
        boolean gearR = "R".equals(g);
        if (s.reverse && known && !gearR) return Tri.UNKNOWN;      // contraditório: ré sem marcha R
        if (!s.reverse && gearR) return Tri.UNKNOWN;               // contraditório: marcha R sem ré
        return s.reverse ? Tri.TRUE : Tri.FALSE;
    }

    @Override public synchronized Tri phoneCallActive() {
        if (phone == null || !fresh(phoneAtMs, EXTERNAL_MAX_AGE_MS)) return Tri.UNKNOWN;
        return phone ? Tri.TRUE : Tri.FALSE;
    }

    @Override public synchronized Tri simulatedMode() {
        VehicleSnapshot s = snap;
        if (s == null) return Tri.UNKNOWN;
        if (s.simulated) return Tri.TRUE;       // TRUE bloqueia o modo real: vale mesmo vencido
        return fresh(snapAtMs, SNAPSHOT_MAX_AGE_MS) ? Tri.FALSE : Tri.UNKNOWN;
    }
}
