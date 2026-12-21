package br.os308.shell.vehicle;

/**
 * Provedor "nwd_can": dados do carro vindos do serviço CAN da NWD (com.nwd.can.setting), SOMENTE POR LEITURA
 * (callbacks; ver ADR-004 e ADR-006). Origem {@code nwd_can}, nunca simulado. Ligado apenas quando o usuário
 * seleciona a fonte em Ajustes. Lógica pura (sem android.*): o transporte fica em {@link NwdCanLink} (CarInfo) e
 * {@link NwdBroadcastLink} (broadcasts).
 *
 * Honestidade: serviço ausente / falha de ligação / serviço caído => todos os sinais INDISPONÍVEIS (nenhum valor);
 * ligado mas sem nenhum quadro => null ("sem dados"); sem quadro novo há {@link #STALE_MS} => DESATUALIZADO;
 * campo com sentinela/fora de faixa => INDISPONÍVEL. Nenhum alerta é derivado destes sinais enquanto as escalas não
 * forem validadas em hardware (Alerts.evaluate não é chamado).
 *
 * O serviço só publica quando o CarInfo MUDA (CarInfo.isEquals em AbsSender); por isso a janela de "desatualizado"
 * é generosa: com tudo constante (carro parado, motor desligado) o sinal pode aparecer como desatualizado — honesto
 * ("sem atualização no prazo"), não um valor falso. Prazo escolhido sem medição em hardware: NÃO VERIFICADO.
 *
 * Broadcasts da NWD (somente leitura, independentes do CarInfo; classificação em {@link NwdBroadcastDecode}):
 * ré (CONFIRMADO) -> {@code reverse}; iluminação ILL -> {@code lights.illumination} (CONFIRMADO) e {@code lights.headlights}
 * (PROVÁVEL: não distingue lanterna/farol baixo/alto); aviso de portas -> {@code doors.nwdNotice} ("alguma abertura",
 * qual não identificada; evidência auxiliar). São sinais por evento: valem até o próximo evento (sem
 * prazo de "desatualizado"), são descartados ao desativar o provider e nunca vêm de evento de sessão anterior.
 *
 * Portas por abertura (ADR-007): callback addDoorCallBack (tx 11) do CanService; quadro {@code 6E 03 01 <bits> FF}
 * decodificado por {@link NwdDoorDecode} em {@link NwdDoorState} (FL/FR/BL/BR/porta-malas). Tem PRECEDÊNCIA sobre o
 * aviso {@code doors.nwdNotice}, que segue como evidência auxiliar. Só chega na MUDANÇA e sem snapshot ao inscrever:
 * até o 1º quadro as cinco aberturas são "sem dados" (nunca "fechado"); valem até o próximo evento (sem prazo de
 * "desatualizado") e são descartadas ao ativar/desativar ou se o serviço cair. O capô fica SEMPRE indisponível
 * ({@link NwdDoorDecode#HOOD_PROVIDED}). BL/BR/porta-malas: provável, não verificado (config de inversão/blindagem).
 */
public final class NwdCanProvider implements VehicleProvider, ManagedProvider, NwdCanLink.Sink {
    public static final String ID = "nwd_can";
    public static final String SOURCE = "nwd_can";
    public static final long STALE_MS = 30_000;
    private boolean canSeenFresh;
    private final br.os308.shell.diagnostics.AgeEdge canAgeEdge = new br.os308.shell.diagnostics.AgeEdge();   // gatilho CAN_AGE (blackbox)

    static final String[] DECODED = {"speed_kmh", "rpm", "coolant_temp_c", "outside_temp_c", "battery_v", "parking_brake",
            "lights.turn_left", "lights.turn_right", "acc_on", "odometer_km"};
    /**
     * Existem no CarInfo mas NÃO são decodificados (codificação por fornecedor / sem posição): sempre indisponíveis.
     * Ré, faróis e aviso de portas vêm dos broadcasts (ver {@link #applyBroadcastSignals}), não do CarInfo.
     */
    static final String[] NOT_DECODED = {"fuel_level_pct"};
    /** Cinco aberturas lidas do quadro DoorInfo; o capô é tratado à parte (sempre indisponível). */
    static final VehicleBodyState.Opening[] DOOR_OPENINGS = {VehicleBodyState.Opening.FRONT_LEFT,
            VehicleBodyState.Opening.FRONT_RIGHT, VehicleBodyState.Opening.REAR_LEFT, VehicleBodyState.Opening.REAR_RIGHT,
            VehicleBodyState.Opening.TRUNK};

    private volatile NwdCanLink link;
    private volatile NwdBroadcastLink blink;
    private final NwdBroadcastState body;
    private final NwdDoorState doors;
    private final MonoClock clock;
    private volatile int bGen;
    private volatile boolean bOn;
    private volatile NwdCarInfo last;
    private final NwdCarMerger merger;
    private volatile int frames;
    private volatile int layoutErrors;
    private volatile int legacyFrames;
    private volatile String lastLayoutError = "";

    public NwdCanProvider() { this(null, null, MonoClock.ELAPSED); }

    public NwdCanProvider(NwdCanLink link) { this(link, null, MonoClock.ELAPSED); }

    public NwdCanProvider(NwdCanLink link, NwdBroadcastLink broadcasts) { this(link, broadcasts, MonoClock.ELAPSED); }

    /** Relógio MONOTÔNICO injetável: idade da evidência de portas/ré/ILL (nunca de parede, que o GPS ajusta no boot). */
    public NwdCanProvider(NwdCanLink link, NwdBroadcastLink broadcasts, MonoClock clock) {
        this.link = link;
        this.blink = broadcasts;
        this.clock = clock == null ? MonoClock.ELAPSED : clock;
        this.merger = new NwdCarMerger(this.clock);
        this.body = new NwdBroadcastState(this.clock);
        this.doors = new NwdDoorState(this.clock);
    }

    /** Liga o canal (Android). Chamado uma vez pela VehicleApi quando há Context. */
    public void attach(NwdCanLink l) { this.link = l; }

    /** C41: Binder atual do CanService quando o elo é o real e está CONECTADO; senão null (nunca liga nada). */
    public android.os.IBinder serviceBinder() {
        NwdCanLink l = link;
        return l instanceof NwdCanBinderLink ? ((NwdCanBinderLink) l).serviceBinder() : null;
    }

    /** Liga o canal de broadcasts (Android): ré, faróis e aviso de portas, somente leitura. */
    public void attachBroadcast(NwdBroadcastLink b) { this.blink = b; }

    /** Estado de portas por abertura (DoorInfo; Diagnóstico e testes). */
    public NwdDoorState doorState() { return doors; }

    /** Mescla por campo dos CarInfo (computador de bordo, dump bruto, log de mudanças). */
    public NwdCarMerger merger() { return merger; }

    /** Estado dos sinais vindos de broadcast (Diagnóstico e testes). */
    public NwdBroadcastState broadcastState() { return body; }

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
        merger.clear();
        body.clear();
        doors.clear();
        startBroadcasts();
        if (l != null) l.start(this);
    }

    /**
     * Registra o receiver com um Sink novo por ativação: evento atrasado de uma sessão anterior (geração diferente) ou
     * recebido depois de {@link #deactivate} é descartado e nunca aparece como atual.
     */
    private void startBroadcasts() {
        NwdBroadcastLink b = blink;
        if (b == null) return;
        final int g = ++bGen;
        bOn = true;
        b.start(new NwdBroadcastLink.Sink() {
            @Override public void onBroadcast(String action, Object primary, Object checkFrom, long nowMs) {
                if (bOn && g == bGen) {
                    Boolean before = body.reverse();
                    body.onBroadcast(action, primary, checkFrom, nowMs);
                    reverseMaybeChanged(before);
                }
            }

            @Override public void onSetting(String key, int value, long nowMs) {
                if (bOn && g == bGen) {
                    Boolean before = body.reverse();
                    body.onSetting(key, value, nowMs);
                    reverseMaybeChanged(before);
                }
            }
        });
    }

    private volatile Runnable reverseListener;

    /**
     * Aviso IMEDIATO de mudança do sinal de ré (evento backcar/setting), na thread que entregou o evento: a VehicleApi o
     * leva à ponte de carroceria sem esperar o tick de 1 s. Só dispara quando o valor muda (evento repetido não conta) e
     * só para eventos da sessão atual (sessão antiga/desativada é descartada antes). Só leitura.
     */
    public void setReverseListener(Runnable l) { reverseListener = l; }

    private void reverseMaybeChanged(Boolean before) {
        Boolean after = body.reverse();
        Runnable l = reverseListener;
        if (l != null && (before == null ? after != null : !before.equals(after))) l.run();
    }

    @Override public void deactivate() {
        NwdCanLink l = link;
        bOn = false;
        bGen++;
        NwdBroadcastLink b = blink;
        if (b != null) b.stop();
        body.clear();
        if (l != null) l.stop();
        doors.clear();                                       // depois de stop(): quadro em voo não ressurge
        last = null;
        merger.clear();
    }

    // ---- NwdCanLink.Sink (chamado em thread de Binder)
    @Override public void onCarInfo(NwdCarInfo info) {
        last = info;
        frames++;
        merger.onCarInfo(info);
    }

    @Override public void onLayoutError(String why, long nowMs) {
        layoutErrors++;
        lastLayoutError = why == null ? "" : why;
    }

    @Override public void onLegacyBytes(int length, long nowMs) { legacyFrames++; }

    /** Quadro do callback de portas (já autenticado pelo uid da NWD): decodificação estrita em {@link NwdDoorState}. */
    @Override public void onDoorFrame(byte[] frame, long nowMs) { doors.onFrame(frame, nowMs); }

    /** Chamada recusada por uid (callback de portas ou de CarInfo): só diagnóstico, nunca altera dado de veículo. */
    @Override public void onUidRefused(boolean doorChannel, int callingUid, int expectedUid) {
        doors.onUidRefused(doorChannel, callingUid, expectedUid);
    }

    /**
     * Vínculo caiu (binder morreu / serviço desconectado): as mudanças de porta durante a queda foram perdidas, então o
     * estado antigo não vale mais, mesmo que o poll não pegue DISCONNECTED (o serviço pode reconectar antes do próximo
     * poll e o estado antigo nunca viraria "sem dados"). Também descarta o último CarInfo.
     */
    @Override public void onLinkLost() {
        doors.clearStates();
        last = null;
        merger.clear();
    }

    public int frames() { return frames; }

    public int layoutErrors() { return layoutErrors; }

    public int legacyFrames() { return legacyFrames; }

    /**
     * {@code nowMs} é o relógio de PAREDE do chamador (só carimba o snapshot). Frescor/idade do CarInfo usam o relógio
     * MONOTÔNICO do provedor: a hora de parede pode recuar (NTP/GPS) e congelaria o dado como "ao vivo".
     */
    @Override public VehicleSnapshot read(long nowMs) { return read(nowMs, clock.nowMs()); }

    /** {@code monoMs} na mesma linha do tempo de {@code NwdCarInfo.receivedAtMs} (MonoClock). */
    public VehicleSnapshot read(long nowMs, long monoMs) {
        if (CanLatencyProbe.on) CanLatencyProbe.get().onRead(monoMs);   // CAN-01 T2-A/T2b
        NwdCanLink l = link;
        if (l == null) return null;
        NwdCanLink.State st = l.state();
        if (st == NwdCanLink.State.ABSENT || st == NwdCanLink.State.FAILED || st == NwdCanLink.State.DISCONNECTED) {
            last = null;                                     // serviço fora: quadro antigo não pode reaparecer ao reconectar
            merger.clear();
            doors.clearStates();                             // mudanças durante a queda foram perdidas: nada de "fechado" antigo
            VehicleSnapshot s = blank(nowMs);
            for (String id : DECODED) s.unavailable.add(id);
            for (String id : NOT_DECODED) s.unavailable.add(id);
            applyDoors(s, false);
            applyBroadcastSignals(s, nowMs, st == NwdCanLink.State.ABSENT);   // broadcasts não dependem do binder do CAN
            applyEvidence(s, monoMs, false);
            return s;
        }
        merger.flushLog(monoMs);                             // 1 Hz: não perde a última mudança (log de campo, se ligado)
        NwdCarInfo c = last;
        if (c == null) {
            if (!body.anyKnown(nowMs) && !doors.anyKnown()) return null;   // ligado/ligando sem quadro/broadcast/porta: "sem dados"
            VehicleSnapshot s = blank(nowMs);                // só broadcasts/portas: o resto do CarInfo ainda não chegou
            for (String id : DECODED) s.noData.add(id);
            for (String id : NOT_DECODED) s.unavailable.add(id);
            applyDoors(s, true);
            applyBroadcastSignals(s, nowMs, false);
            applyEvidence(s, monoMs, true);
            return s;
        }
        VehicleSnapshot s = blank(nowMs);
        for (String id : NOT_DECODED) s.unavailable.add(id);
        applyDoors(s, true);                                 // por evento: valem até o próximo, sem prazo de "desatualizado"
        applyBroadcastSignals(s, nowMs, false);              // antes do ramo "desatualizado": são por evento, não por quadro
        boolean canStale = monoMs - c.receivedAtMs > STALE_MS;
        if (!canStale) canSeenFresh = true;                  // arma só depois de ver um quadro fresco (1º quadro já vencido não é "envelheceu")
        if (canAgeEdge.update(canStale && canSeenFresh))                     // blackbox: só a borda (fresco -> vencido), nunca repetido; rearma ao voltar
            br.os308.shell.diagnostics.DiagnosticsHub.trigger(br.os308.shell.diagnostics.IncidentTrigger.CAN_AGE, "vehicle",
                    "source=nwd_can ageMs=" + (monoMs - c.receivedAtMs) + " limitMs=" + STALE_MS);
        if (canStale) {
            for (String id : DECODED) s.stale.add(id);       // valores antigos NUNCA são republicados
            speedSignal(s, monoMs);
            applyBoard(s, monoMs);
            applyEvidence(s, monoMs, true);
            holdAcc(s, monoMs, st);
            return s;
        }
        // Valor POR CAMPO: último valor válido entre os dois objetos CarInfo alternados (NwdCarMerger), nunca só o último quadro
        final NwdCarMerger m = merger;
        s.speedKmh = m.freshFloatAt(NwdCarMerger.SPEED, monoMs);
        s.rpm = m.freshFloatAt(NwdCarMerger.RPM, monoMs);
        s.coolantTempC = m.freshFloatAt(NwdCarMerger.COOLANT, monoMs);
        s.outsideTempC = m.freshFloatAt(NwdCarMerger.OUTSIDE, monoMs);
        s.batteryV = m.freshFloatAt(NwdCarMerger.BATTERY, monoMs);
        // Freio de mão NÃO é publicado: em campo (2026-12-01 18:32) mHandbrake = 0 com o freio puxado. O bit bruto
        // continua só na tela de dados brutos (BoardScreen), marcado "não confiável".
        s.parkingBrake = null;
        s.lights.turnLeft = m.freshBoolAt(NwdCarMerger.TURN_L, monoMs);
        s.lights.turnRight = m.freshBoolAt(NwdCarMerger.TURN_R, monoMs);
        s.accOn = m.freshBoolAt(NwdCarMerger.ACC, monoMs);
        mark(s, "speed_kmh", NwdCarMerger.SPEED, s.speedKmh != null);
        mark(s, "rpm", NwdCarMerger.RPM, s.rpm != null);
        mark(s, "coolant_temp_c", NwdCarMerger.COOLANT, s.coolantTempC != null);
        mark(s, "outside_temp_c", NwdCarMerger.OUTSIDE, s.outsideTempC != null);
        mark(s, "battery_v", NwdCarMerger.BATTERY, s.batteryV != null);
        s.unavailable.add("parking_brake");
        speedSignal(s, monoMs);
        mark(s, "lights.turn_left", NwdCarMerger.TURN_L, s.lights.turnLeft != null);
        mark(s, "lights.turn_right", NwdCarMerger.TURN_R, s.lights.turnRight != null);
        mark(s, "acc_on", NwdCarMerger.ACC, s.accOn != null);
        applyBoard(s, monoMs);
        // Única promoção de campo de bordo para unidade física: mDrivingMile = km CONFIRMADO em campo
        // (2026-11-30: 127192 no CarInfo = 127192 km no painel do 308). 0/-1 = sem dado.
        Float odo = s.board.odometerRaw;
        if (odo != null && odo > 0f) s.odometerKm = odo;
        mark(s, "odometer_km", NwdCarMerger.ODO, s.odometerKm != null);
        applyEvidence(s, monoMs, true);
        holdAcc(s, monoMs, st);
        return s;
    }

    /**
     * Contrato do sinal de velocidade (DATA-01): valor (só o RETIDO fica em {@code Signal.value} quando vencido; o campo
     * {@code speedKmh} do snapshot só leva o valor atual), origem, idade da última OBSERVAÇÃO (monotônica; medição não é
     * informada pelo serviço, então não é inventada), limite de idade ({@link NwdCarMerger#SPEED_LIMIT_MS}, pendente de
     * calibração) e estado LIVE/STALE. O BoardModel usa a idade/limite daqui (não a do snapshot) e cai para o OBD quando vencido.
     */
    private void speedSignal(VehicleSnapshot s, long monoMs) {
        NwdCarMerger.Obs o = merger.observeAt(NwdCarMerger.SPEED, monoMs);
        if (o.state == NwdCarMerger.ST_ABSENT) return;
        boolean live = o.state == NwdCarMerger.ST_FRESH;
        long at = monoMs - o.ageMs;
        s.carSignals.put("speed_kmh", new VehicleSnapshot.Signal("speed_kmh", (Float) o.value, at, at, o.ageMs, o.limitMs,
                ORIGIN_CARINFO, live ? "observada" : o.unconfirmed ? "retida (aquisição não confirmada)" : "retida (sem nova observação)",
                live ? SignalBank.State.LIVE : SignalBank.State.STALE));
    }

    /**
     * Contrato C1 de velocidade para o scheduler OBD: imutável, sem tipos NWD. VALID = observada com evidência dentro de
     * {@link NwdCarMerger#SPEED_LIMIT_MS}; RETAINED = há valor mas sem prova atual (vencido ou aquisição não confirmada);
     * ABSENT = nunca houve valor nesta geração. {@code monoMs} na base do relógio do provider (ELAPSED em produção).
     */
    public SpeedSample speedSample(long monoMs) {
        int gen = merger.generation();
        NwdCarMerger.Obs o = merger.observeAt(NwdCarMerger.SPEED, monoMs);
        if (o.state == NwdCarMerger.ST_ABSENT) return new SpeedSample(null, false, ORIGIN_CARINFO, 0, SpeedSample.State.ABSENT, gen, monoMs);
        return new SpeedSample((Float) o.value, false, ORIGIN_CARINFO, o.ageMs,
                o.state == NwdCarMerger.ST_FRESH ? SpeedSample.State.VALID : SpeedSample.State.RETAINED, gen, monoMs);
    }

    static final String ORIGIN_DOORS = "NWD CAN · DoorInfo (só na mudança)";
    static final String ORIGIN_EVENT = "broadcast da NWD";
    static final String ORIGIN_SETTING = "Settings.System (leitura inicial)";
    static final String ORIGIN_CARINFO = "NWD CAN · CarInfo";

    /**
     * Origem e idade (monotônica) de cada sinal de carroceria que tem valor. Sinal sem valor não ganha evidência: a UI o
     * mostra DESCONHECIDO. {@code linked}=false: serviço fora; as portas já estão sem valor e nada é anexado a elas.
     */
    private void applyEvidence(VehicleSnapshot s, long monoMs, boolean linked) {
        if (linked) {
            long age = doors.ageMs();
            VehicleSnapshot.Doors d = s.doors;
            String[] ids = {"doors.front_left", "doors.front_right", "doors.rear_left", "doors.rear_right", "doors.trunk"};
            Boolean[] v = {d.frontLeft, d.frontRight, d.rearLeft, d.rearRight, d.trunk};
            for (int i = 0; i < ids.length; i++) if (v[i] != null) s.evidence.put(ids[i], new VehicleSnapshot.Evidence(ORIGIN_DOORS, age, true));
        }
        if (s.reverse != null) {
            s.evidence.put("reverse", new VehicleSnapshot.Evidence(body.reverseFromSetting() ? ORIGIN_SETTING : ORIGIN_EVENT,
                    body.reverseAgeMs(), true));
        }
        if (s.lights.illumination != null) {
            VehicleSnapshot.Evidence e = new VehicleSnapshot.Evidence(body.illuminationFromSetting() ? ORIGIN_SETTING : ORIGIN_EVENT,
                    body.illuminationAgeMs(), true);
            s.evidence.put("lights.illumination", e);
            s.evidence.put("lights.headlights", e);
        }
        evidenceOf(s, "lights.turn_left", s.lights.turnLeft != null, NwdCarMerger.TURN_L, monoMs);
        evidenceOf(s, "lights.turn_right", s.lights.turnRight != null, NwdCarMerger.TURN_R, monoMs);
        evidenceOf(s, "acc_on", s.accOn != null, NwdCarMerger.ACC, monoMs);
        evidenceOf(s, "outside_temp_c", s.outsideTempC != null, NwdCarMerger.OUTSIDE, monoMs);
        evidenceOf(s, "odometer_km", s.odometerKm != null, NwdCarMerger.ODO, monoMs);
    }

    private void evidenceOf(VehicleSnapshot s, String id, boolean has, int field, long monoMs) {
        if (!has) return;
        NwdCarMerger.Obs o = merger.observeAt(field, monoMs);
        s.evidence.put(id, new VehicleSnapshot.Evidence(ORIGIN_CARINFO, o.state == NwdCarMerger.ST_ABSENT ? -1 : o.ageMs, false));
    }

    /**
     * Computador de bordo bruto (Board): só valores atuais; com valor guardado porém antigo o id vai para
     * {@code board.stale}. Sem unidade declarada: nada daqui alimenta consumo/autonomia em unidade física
     * (o odômetro é a exceção, promovido em read() por evidência de campo).
     */
    private void applyBoard(VehicleSnapshot s, long monoMs) {
        final NwdCarMerger m = merger;
        VehicleSnapshot.Board b = s.board;
        b.instantOilRaw = m.freshFloatAt(NwdCarMerger.INST_OIL, monoMs);
        b.avgOilRaw = m.freshFloatAt(NwdCarMerger.AVG_OIL, monoMs);
        b.tripARaw = m.freshFloatAt(NwdCarMerger.TRIP_A, monoMs);
        b.tripBRaw = m.freshFloatAt(NwdCarMerger.TRIP_B, monoMs);
        b.odometerRaw = m.freshFloatAt(NwdCarMerger.ODO, monoMs);
        b.rangeRaw = m.freshFloatAt(NwdCarMerger.RANGE, monoMs);
        b.avgSpeedRaw = m.freshFloatAt(NwdCarMerger.AVG_SPEED, monoMs);
        b.fuelRaw = m.freshFloatAt(NwdCarMerger.FUEL, monoMs);
        b.waterTempC = m.freshFloatAt(NwdCarMerger.WATER, monoMs);
        b.oilUnitCode = m.freshIntAt(NwdCarMerger.OIL_UNIT, monoMs);
        b.speedUnitCode = m.freshIntAt(NwdCarMerger.SPEED_UNIT, monoMs);
        b.beltDriverRaw = m.freshIntAt(NwdCarMerger.BELT_D, monoMs);
        b.beltPassengerRaw = m.freshIntAt(NwdCarMerger.BELT_P, monoMs);
        for (int i = NwdCarMerger.INST_OIL; i < NwdCarMerger.COUNT; i++) {
            if (m.has(i) && m.freshAt(i, monoMs) == null) b.stale.add(NwdCarMerger.def(i).id);
        }
        if (m.has(NwdCarMerger.WATER) && m.freshAt(NwdCarMerger.WATER, monoMs) == null) b.stale.add(NwdCarMerger.def(NwdCarMerger.WATER).id);
    }

    /**
     * Ré, iluminação e aviso de portas a partir dos broadcasts. Desconhecido => campo null com o id em noData (ainda sem
     * evento/leitura inicial, ou evento inválido) ou em unavailable (serviço da NWD ausente, ou receiver não registrado).
     * O aviso de portas NÃO tem id em nenhum conjunto: null já significa "sem dado" e as aberturas seguem em unavailable.
     */
    private void applyBroadcastSignals(VehicleSnapshot s, long nowMs, boolean serviceAbsent) {
        NwdBroadcastLink b = blink;
        boolean dead = serviceAbsent || b == null || b.state() == NwdBroadcastLink.State.FAILED;
        Boolean rev = body.reverse();
        if (rev != null) s.reverse = rev;
        else (dead ? s.unavailable : s.noData).add("reverse");
        Boolean ill = body.illumination();
        if (ill != null) {
            s.lights.illumination = ill;             // CONFIRMADO: é exatamente o sinal ILL
            s.lights.headlights = ill;               // PROVÁVEL: ILL acende com os faróis; não distingue lanterna/baixo/alto
        } else {
            (dead ? s.unavailable : s.noData).add("lights.illumination");
            (dead ? s.unavailable : s.noData).add("lights.headlights");
        }
        s.doors.nwdNotice = body.doorNotice(nowMs);
    }

    /**
     * Aberturas do quadro DoorInfo. {@code linked}=false (serviço ausente/caído): as cinco ficam INDISPONÍVEIS; true: sem
     * quadro ainda (ou inválido) => SEM DADOS, nunca "fechado". O capô é sempre INDISPONÍVEL (ver NwdDoorDecode.HOOD_PROVIDED),
     * o que permite a {@code allClosedConfirmed} considerar só as cinco aberturas lidas.
     */
    private void applyDoors(VehicleSnapshot s, boolean linked) {
        VehicleSnapshot.Doors d = s.doors;
        Boolean[] v = new Boolean[DOOR_OPENINGS.length];
        for (int i = 0; i < DOOR_OPENINGS.length; i++) {
            VehicleBodyState.Status st = linked ? doors.status(DOOR_OPENINGS[i]) : VehicleBodyState.Status.UNKNOWN;
            v[i] = st == VehicleBodyState.Status.UNKNOWN ? null : Boolean.valueOf(st == VehicleBodyState.Status.OPEN);
            if (v[i] == null) (linked ? s.noData : s.unavailable).add(DOOR_OPENINGS[i].signalId);
        }
        d.frontLeft = v[0];
        d.frontRight = v[1];
        d.rearLeft = v[2];
        d.rearRight = v[3];
        d.trunk = v[4];
        if (NwdDoorDecode.HOOD_PROVIDED) {                   // ver NwdDoorDecode: hoje false (caixa HiWorld não preenche)
            VehicleBodyState.Status h = linked ? doors.status(VehicleBodyState.Opening.HOOD) : VehicleBodyState.Status.UNKNOWN;
            d.hood = h == VehicleBodyState.Status.UNKNOWN ? null : Boolean.valueOf(h == VehicleBodyState.Status.OPEN);
            if (d.hood == null) (linked ? s.noData : s.unavailable).add(VehicleBodyState.Opening.HOOD.signalId);
        } else {
            s.unavailable.add(VehicleBodyState.Opening.HOOD.signalId);
        }
    }

    private static VehicleSnapshot blank(long nowMs) {
        VehicleSnapshot s = new VehicleSnapshot();
        s.timestampMs = nowMs;
        s.source = SOURCE;
        // Regra 3: no emulador o "NWD" só pode ser o simulador android/nwdsim → selo SIMULADO. Na central: sempre false.
        s.simulated = br.os308.shell.core.Emulator.is();
        return s;
    }

    /** Sem valor atual: desatualizado se o campo já teve valor válido (agora antigo), senão indisponível (sentinela/nunca recebido). */
    /**
     * ACC é estado por evento: o serviço só publica na mudança, então com o carro parado pode não chegar quadro nenhum e o
     * último valor passaria de {@link #STALE_MS} (campo 2026-12-21: C41 recusado com o motor ligado). Vale enquanto o
     * vínculo com o serviço está CONECTADO (queda limpa o merger). Vai só em {@link VehicleSnapshot#accHeld} (pré-condição
     * do C41): {@code accOn}, {@code stale} e a viagem continuam como antes.
     */
    private void holdAcc(VehicleSnapshot s, long monoMs, NwdCanLink.State st) {
        if (st != NwdCanLink.State.CONNECTED) return;
        NwdCarMerger.Obs o = merger.observeAt(NwdCarMerger.ACC, monoMs);
        if (!(o.value instanceof Boolean) || o.unconfirmed) return;
        s.accHeld = (Boolean) o.value;
    }

    private void mark(VehicleSnapshot s, String id, int field, boolean has) {
        if (has) return;
        (merger.has(field) ? s.stale : s.unavailable).add(id);
    }

    /** Texto multilinha para o Diagnóstico: estado do canal, contadores, e os campos brutos não decodificados. */
    public String detail(long nowMs) { return detail(nowMs, clock.nowMs()); }

    /** {@code nowMs}: parede (broadcasts/portas); {@code monoMs}: idade do último quadro (mesma linha de receivedAtMs). */
    public String detail(long nowMs, long monoMs) {
        NwdCanLink l = link;
        StringBuilder b = new StringBuilder("NWD CAN: ");
        if (l == null) return b.append("sem canal").toString();
        b.append(l.state()).append(" — ").append(l.stateDetail());
        b.append("\nquadros CarInfo: ").append(frames).append(" · layout rejeitado: ").append(layoutErrors)
                .append(" · bytes legados ignorados: ").append(legacyFrames);
        if (!lastLayoutError.isEmpty()) b.append("\núltimo erro de layout: ").append(lastLayoutError);
        NwdCarInfo c = last;
        if (c != null) {
            b.append("\núltimo quadro há ").append(Math.max(0, (monoMs - c.receivedAtMs) / 1000)).append(" s");
            b.append("\nbruto (NÃO verificado): marcha=").append(c.gear).append(" porta=").append(c.doorOpen)
                    .append(" acc=").append(c.accStatus);
        }
        NwdBroadcastLink bl = blink;
        b.append("\nbroadcasts NWD (somente leitura): ")
                .append(bl == null ? "sem canal" : bl.state() + (bl.detail().isEmpty() ? "" : " — " + bl.detail()));
        b.append('\n').append(body.describe(nowMs));
        b.append('\n').append(doors.describe(nowMs));
        b.append("\nportas: FL/FR confirmadas em log; BL/BR/porta-malas PROVÁVEL, NÃO VERIFICADO (inversão/blindagem de traseiras"
                + " pela configuração do carro); capô: não fornecido pela caixa (UNKNOWN)");
        b.append("\naviso de porta ≠ porta aberta por abertura (NWD, só auxiliar; o quadro DoorInfo por abertura tem precedência); faróis = ILL (lanterna/baixo/alto não distinguidos)");
        b.append("\nvelocidade pode vir do GPS do serviço NWD (não verificado)");
        return b.toString();
    }
}
