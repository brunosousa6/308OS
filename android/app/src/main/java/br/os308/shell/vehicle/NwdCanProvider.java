package br.os308.shell.vehicle;

/**
 * Provedor "nwd_can": dados do carro vindos do serviço CAN da NWD (com.nwd.can.setting), SOMENTE POR LEITURA
 * (callbacks; ver ADR-004 e ADR-006). Origem {@code nwd_can}, nunca simulado. Ligado apenas quando o usuário
 * seleciona a fonte em Ajustes. Lógica pura (sem android.*): o transporte fica em {@link NwdCanLink}.
 *
 * Honestidade: serviço ausente / falha de ligação / serviço caído => todos os sinais INDISPONÍVEIS (nenhum valor);
 * ligado mas sem nenhum quadro => null ("sem dados"); sem quadro novo há {@link #STALE_MS} => DESATUALIZADO;
 * campo com sentinela/fora de faixa => INDISPONÍVEL. Nenhum alerta é derivado destes sinais enquanto as escalas não
 * forem validadas em hardware (Alerts.evaluate não é chamado).
 *
 * O serviço só publica quando o CarInfo MUDA (CarInfo.isEquals em AbsSender); por isso a janela de "desatualizado"
 * é generosa: com tudo constante (carro parado, motor desligado) o sinal pode aparecer como desatualizado — honesto
 * ("sem atualização no prazo"), não um valor falso. Prazo escolhido sem medição em hardware: NÃO VERIFICADO.
 */
public final class NwdCanProvider implements VehicleProvider, ManagedProvider, NwdCanLink.Sink {
    public static final String ID = "nwd_can";
    public static final String SOURCE = "nwd_can";
    public static final long STALE_MS = 30_000;

    static final String[] DECODED = {"speed_kmh", "rpm", "coolant_temp_c", "outside_temp_c", "battery_v", "parking_brake",
            "lights.turn_left", "lights.turn_right", "acc_on"};
    /** Existem no CarInfo mas NÃO são decodificados (codificação por fornecedor / sem posição): sempre indisponíveis. */
    static final String[] NOT_DECODED = {"reverse", "doors.front_left", "doors.front_right", "doors.rear_left",
            "doors.rear_right", "doors.trunk", "doors.hood", "fuel_level_pct"};

    private volatile NwdCanLink link;
    private volatile NwdCarInfo last;
    private volatile int frames;
    private volatile int layoutErrors;
    private volatile int legacyFrames;
    private volatile String lastLayoutError = "";

    public NwdCanProvider() {}

    public NwdCanProvider(NwdCanLink link) { this.link = link; }

    /** Liga o canal (Android). Chamado uma vez pela VehicleApi quando há Context. */
    public void attach(NwdCanLink l) { this.link = l; }

    @Override public String id() { return ID; }

    @Override public String description() {
        NwdCanLink l = link;
        if (l == null) return "NWD CAN (somente leitura) — indisponível: sem contexto";
        return "NWD CAN (somente leitura) — " + stateText(l);
    }

    private String stateText(NwdCanLink l) {
        switch (l.state()) {
            case ABSENT: return "serviço da NWD não encontrado";
            case IDLE: return l.servicePresent() ? "pronto (toque para ligar)" : "serviço da NWD não encontrado";
            case BINDING: return "ligando ao serviço...";
            case FAILED: return "falha ao ligar (" + l.stateDetail() + ")";
            case DISCONNECTED: return "serviço desconectado";
            case CONNECTED:
            default: return frames == 0 ? "ligado, aguardando dados" : "ligado, " + frames + " quadro(s)";
        }
    }

    @Override public Status status() {
        NwdCanLink l = link;
        return l != null && l.servicePresent() ? Status.AVAILABLE : Status.UNAVAILABLE;
    }

    @Override public boolean isSimulated() { return false; }

    @Override public void activate() {
        NwdCanLink l = link;
        last = null;                                         // quadro tardio de uma sessão anterior nunca vale como novo
        if (l != null) l.start(this);
    }

    @Override public void deactivate() {
        NwdCanLink l = link;
        if (l != null) l.stop();
        last = null;
    }

    // ---- NwdCanLink.Sink (chamado em thread de Binder)
    @Override public void onCarInfo(NwdCarInfo info) {
        last = info;
        frames++;
    }

    @Override public void onLayoutError(String why, long nowMs) {
        layoutErrors++;
        lastLayoutError = why == null ? "" : why;
    }

    @Override public void onLegacyBytes(int length, long nowMs) { legacyFrames++; }

    public int frames() { return frames; }

    public int layoutErrors() { return layoutErrors; }

    public int legacyFrames() { return legacyFrames; }

    @Override public VehicleSnapshot read(long nowMs) {
        NwdCanLink l = link;
        if (l == null) return null;
        NwdCanLink.State st = l.state();
        if (st == NwdCanLink.State.ABSENT || st == NwdCanLink.State.FAILED || st == NwdCanLink.State.DISCONNECTED) {
            last = null;                                     // serviço fora: quadro antigo não pode reaparecer ao reconectar
            VehicleSnapshot s = blank(nowMs);
            for (String id : DECODED) s.unavailable.add(id);
            for (String id : NOT_DECODED) s.unavailable.add(id);
            return s;
        }
        NwdCarInfo c = last;
        if (c == null) return null;                          // ligado/ligando sem nenhum quadro: "sem dados"
        VehicleSnapshot s = blank(nowMs);
        for (String id : NOT_DECODED) s.unavailable.add(id);
        if (nowMs - c.receivedAtMs > STALE_MS) {
            for (String id : DECODED) s.stale.add(id);       // valores antigos NUNCA são republicados
            return s;
        }
        s.speedKmh = NwdCanDecode.speedKmh(c.instantanSpeed);
        s.rpm = NwdCanDecode.rpm(c.engineSpeed);
        s.coolantTempC = NwdCanDecode.coolantC(c.coolantTemp);
        s.outsideTempC = NwdCanDecode.outsideC(c.outTempText);
        s.batteryV = NwdCanDecode.batteryV(c.batteryVoltage);
        s.parkingBrake = NwdCanDecode.flag01(c.handbrake);
        s.lights.turnLeft = NwdCanDecode.flag01(c.leftTurnSignal);
        s.lights.turnRight = NwdCanDecode.flag01(c.rightTurnSignal);
        s.accOn = NwdCanDecode.accOn(c.accStatus);
        mark(s, "speed_kmh", s.speedKmh != null);
        mark(s, "rpm", s.rpm != null);
        mark(s, "coolant_temp_c", s.coolantTempC != null);
        mark(s, "outside_temp_c", s.outsideTempC != null);
        mark(s, "battery_v", s.batteryV != null);
        mark(s, "parking_brake", s.parkingBrake != null);
        mark(s, "lights.turn_left", s.lights.turnLeft != null);
        mark(s, "lights.turn_right", s.lights.turnRight != null);
        mark(s, "acc_on", s.accOn != null);
        return s;
    }

    private static VehicleSnapshot blank(long nowMs) {
        VehicleSnapshot s = new VehicleSnapshot();
        s.timestampMs = nowMs;
        s.source = SOURCE;
        s.simulated = false;
        return s;
    }

    private static void mark(VehicleSnapshot s, String id, boolean has) { if (!has) s.unavailable.add(id); }

    /** Texto multilinha para o Diagnóstico: estado do canal, contadores, e os campos brutos não decodificados. */
    public String detail(long nowMs) {
        NwdCanLink l = link;
        StringBuilder b = new StringBuilder("NWD CAN: ");
        if (l == null) return b.append("sem canal").toString();
        b.append(l.state()).append(" — ").append(l.stateDetail());
        b.append("\nquadros CarInfo: ").append(frames).append(" · layout rejeitado: ").append(layoutErrors)
                .append(" · bytes legados ignorados: ").append(legacyFrames);
        if (!lastLayoutError.isEmpty()) b.append("\núltimo erro de layout: ").append(lastLayoutError);
        NwdCarInfo c = last;
        if (c != null) {
            b.append("\núltimo quadro há ").append(Math.max(0, (nowMs - c.receivedAtMs) / 1000)).append(" s");
            b.append("\nbruto (NÃO verificado): marcha=").append(c.gear).append(" porta=").append(c.doorOpen)
                    .append(" acc=").append(c.accStatus);
        }
        b.append("\nvelocidade pode vir do GPS do serviço NWD (não verificado)");
        return b.toString();
    }
}
