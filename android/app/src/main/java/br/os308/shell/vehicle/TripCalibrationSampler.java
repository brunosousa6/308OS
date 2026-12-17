package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import br.os308.shell.core.KeyValueStore;

/** Coleta amostras de viagens consecutivas para calibrar a VE pelo Trip A. */
public final class TripCalibrationSampler {
    /** Chave única das Prefs com as amostras aceitas persistidas (C08). */
    public static final String SAMPLES_KEY = "calib_samples";
    /** Versão do formato das linhas gravadas em {@link #SAMPLES_KEY} (C08). */
    public static final int FORMAT_VERSION = 1;
    /** Máximo de amostras persistidas, as mais recentes (C08). */
    public static final int MAX_SAMPLES = 24;

    private final KeyValueStore.Writable ledger;
    private final Map<String, TripCalibrationMath.Sample> samples = new LinkedHashMap<>();
    private String activeTripId;
    private long lastMonoMs = -1;
    private double startFuelBaseL, startKm;
    private NwdTripStore.Stamped startTripA;
    /** Texto cru do fator VE vigente na coleta (C08): amostra de outro regime é inválida. */
    private String veRegime;
    /** tripId -> hora civil (wallMs) do quadro OEM que fechou a janela (C08); só data > 0 é gravável. */
    private final Map<String, Long> sampleDates = new LinkedHashMap<>();

    public TripCalibrationSampler(KeyValueStore.Writable ledger) {
        this.ledger = Objects.requireNonNull(ledger);
        this.veRegime = ledger.getString(BoardFeed.KEY_VE_FACTOR, "");
        restore(ledger.getString(SAMPLES_KEY, ""));   // C08: nunca lança; arquivo corrompido não quebra a abertura
    }

    /** Usa quadros novos da Trip A como limites de janelas consecutivas. */
    synchronized void observe(long monoMs, FuelMeter meter, NwdTripStore.Stamped tripA) {
        if (!liveTripA(tripA, monoMs) || (tripA.frame.third > 0 && rawL100(tripA.frame) == 0)) return;
        double liters = meter.fuelBaseL(), km = meter.km();
        if (startTripA != null) {
            if (tripA.atMs <= lastMonoMs) return;
            double deltaKm = tripA.frame.third - startTripA.frame.third;
            boolean sameSession = tripA.sessionId == startTripA.sessionId;
            if (sameSession && deltaKm >= 0 && liters >= startFuelBaseL && km >= startKm) {
                if (deltaKm < TripRaiseDelta.MIN_KM) return;
                if (startTripA.frame.third > 0) {
                    double startL100 = startTripA.frame.oil, endL100 = tripA.frame.oil;
                    double deltaLiters = (tripA.frame.third * endL100 - startTripA.frame.third * startL100) / 100;
                    double error = TripRaiseDelta.errorL(startTripA.frame.third, tripA.frame.third,
                            Math.max(startL100, endL100));
                    if (error > Math.max(0.1, 0.2 * deltaLiters)) return;
                }
                end(activeTripId, monoMs, liters, km, tripA);
            } else {
                activeTripId = null;
                startTripA = null;
            }
        }
        begin(Long.toString(tripA.atMs), monoMs, liters, km, tripA);
    }

    /**
     * Abre uma janela com os acumulados de {@link FuelMeter} e o relógio de {@link NwdTripStore}.
     * Para uma janela zerada, use a leitura real de 0 km junto dos acumulados do início.
     * Sem quadro no início, a janela fica sem referência OEM até ser encerrada.
     */
    public synchronized boolean begin(String tripId, long monoMs, double fuelBaseL, double km,
                                      NwdTripStore.Stamped tripA) {
        if (tripId == null || tripId.isEmpty() || activeTripId != null || samples.containsKey(tripId)
                || monoMs < 0 || monoMs < lastMonoMs || !validCounter(fuelBaseL) || !validCounter(km)
                || (tripA != null && !liveTripA(tripA, monoMs))) return false;

        activeTripId = tripId;
        lastMonoMs = monoMs;
        startFuelBaseL = fuelBaseL;
        startKm = km;
        startTripA = tripA;
        return true;
    }

    /**
     * Encerra a janela do ID informado. Retorna null se faltar uma janela ou uma referência utilizável.
     * Quando a referência pode ser avaliada, retorna a amostra com o resultado de TripCalibrationMath.
     */
    public synchronized TripCalibrationMath.Sample end(String tripId, long monoMs, double fuelBaseL,
                                                       double km, NwdTripStore.Stamped tripA) {
        if (activeTripId == null || !activeTripId.equals(tripId)) return null;
        activeTripId = null;
        NwdTripStore.Stamped start = startTripA;
        startTripA = null;
        if (monoMs <= lastMonoMs) return null;
        long startMonoMs = lastMonoMs;
        lastMonoMs = monoMs;
        if (!validCounter(fuelBaseL) || fuelBaseL < startFuelBaseL || !validCounter(km) || km < startKm
                || start == null || !liveTripA(tripA, monoMs) || tripA.atMs <= startMonoMs
                || (start.sessionId != 0 && tripA.sessionId != 0 && start.sessionId != tripA.sessionId)) return null;

        double baseLiters = fuelBaseL - startFuelBaseL;
        double coveredKm = km - startKm;
        int oemKm = tripA.frame.third.intValue();
        int rawL100 = rawL100(tripA.frame);
        if (start.frame.third > 0) {
            if (start.frame.oil == null || rawL100 == 0) return null;
            TripRaiseDelta delta = new TripRaiseDelta();
            delta.observe(start.frame.third, rawL100(start.frame) / 10.0, 0, 0, 0, 0);
            delta.observe(oemKm, rawL100 / 10.0, coveredKm, baseLiters, coveredKm, 0);
            TripRaiseDelta.Result window = delta.result();
            if (!window.any()) return null;
            oemKm = (int) window.km;
            // TripCalibrationMath recebe consumo em décimos de L/100 km, inclusive para o delta.
            rawL100 = (int) Math.round(window.liters * 1000 / window.km);
        } else if (coveredKm > oemKm + 1.0) {
            // Distância coberta maior que a referência zerada admite apenas o arredondamento do painel.
            return null;
        }

        double coverage = oemKm == 0 ? 0 : Math.min(1.0, coveredKm / oemKm);
        TripCalibrationMath.Sample sample = TripCalibrationMath.evaluate(oemKm, rawL100, baseLiters,
                coveredKm, coverage, TripCalibrationMath.Source.REAL);
        if (sample.accepted()) {
            samples.put(tripId, sample);
            sampleDates.put(tripId, tripA.wallMs);   // C08: hora civil do quadro OEM que fechou a janela
        }
        return sample;
    }

    /** Gera o relatório das amostras aceitas. */
    public synchronized TripCalibrationMath.Result aggregate() {
        return aggregate(false, 0);
    }

    /** Com apply explícito, registra um candidato como nova versão. atMs é a hora civil do registro. */
    public synchronized TripCalibrationMath.Result aggregate(boolean apply, long atMs) {
        TripCalibrationMath.Result result = TripCalibrationMath.aggregate(new ArrayList<>(samples.values()));
        if (apply && result.status == TripCalibrationMath.Status.CANDIDATO) {
            CalibrationLedger.append(ledger, atMs, result.factor, result.n);
        }
        return result;
    }

    /**
     * Grava as amostras aceitas com data civil (C08), no máximo {@link #MAX_SAMPLES} (as mais recentes), uma por linha
     * na ordem de inserção, para sobreviverem ao desligamento. Sem amostras graváveis escreve "" (limpa resto velho);
     * só escreve se o conteúdo mudou.
     */
    public synchronized void save() {
        List<String> lines = new ArrayList<>();
        for (Map.Entry<String, TripCalibrationMath.Sample> e : samples.entrySet()) {
            Long date = sampleDates.get(e.getKey());
            if (date == null || date <= 0) continue;   // sem hora civil não há como reconstruir a linha
            TripCalibrationMath.Sample s = e.getValue();
            lines.add(FORMAT_VERSION + ";" + s.km + ";" + String.format(Locale.ROOT, "%.4f", s.oemLiters) + ";"
                    + String.format(Locale.ROOT, "%.4f", s.factor) + ";" + date + ";" + veRegime);
        }
        StringBuilder b = new StringBuilder();
        for (int i = Math.max(0, lines.size() - MAX_SAMPLES); i < lines.size(); i++) {
            if (b.length() > 0) b.append('\n');
            b.append(lines.get(i));
        }
        String blob = b.toString();
        if (!blob.equals(ledger.getString(SAMPLES_KEY, ""))) ledger.putString(SAMPLES_KEY, blob);
    }

    /**
     * Rele as linhas gravadas (C08): linha inválida é descartada sem derrubar o resto. O regime (fator VE) da linha
     * precisa ser o vigente — amostra de outro regime não descreve o carro atual — e cada amostra volta revalidada
     * pela mesma matemática da coleta. Nunca lança exceção.
     */
    private void restore(String blob) {
        if (blob == null || blob.isEmpty()) return;
        int next = 0;
        for (String line : blob.split("\n")) {
            String[] f = line.split(";", -1);
            if (f.length != 6) continue;   // linha corrompida: ignorada, as demais continuam valendo
            try {
                int version = Integer.parseInt(f[0]);
                int km = Integer.parseInt(f[1]);
                double oem = Double.parseDouble(f[2]);
                double fator = Double.parseDouble(f[3]);
                long dateMs = Long.parseLong(f[4]);
                if (version != FORMAT_VERSION || !f[5].equals(veRegime) || km < TripRaiseDelta.MIN_KM || dateMs <= 0) {
                    continue;
                }
                // reconstrução exata: com oem = km*raw/1000 e base = oem/fator, evaluate devolve a mesma amostra aceita
                TripCalibrationMath.Sample s = TripCalibrationMath.evaluate(km, (int) Math.round(oem * 1000 / km),
                        oem / fator, km, 1.0, TripCalibrationMath.Source.REAL);
                if (!s.accepted()) continue;
                String id = "r" + next++;   // id sintético: nunca colide com o Long.toString(atMs) do observe
                samples.put(id, s);
                sampleDates.put(id, dateMs);
            } catch (NumberFormatException e) {
                // linha corrompida: ignorada, as demais continuam valendo
            }
        }
        while (samples.size() > MAX_SAMPLES) {   // no máximo MAX_SAMPLES válidas: ficam as últimas
            String oldest = samples.keySet().iterator().next();
            samples.remove(oldest);
            sampleDates.remove(oldest);
        }
    }

    /** Fator VE mudou => as amostras antigas não descrevem o regime atual (C08): descarta tudo e limpa o gravado. */
    public synchronized void invalidate() {
        veRegime = ledger.getString(BoardFeed.KEY_VE_FACTOR, "");   // o BoardFeed chama DEPOIS de gravar o fator novo
        samples.clear();
        sampleDates.clear();
        String blob = ledger.getString(SAMPLES_KEY, "");
        if (!blob.isEmpty()) ledger.putString(SAMPLES_KEY, "");
    }

    private static boolean validCounter(double value) {
        return Double.isFinite(value) && value >= 0;
    }

    private static boolean liveTripA(NwdTripStore.Stamped s, long monoMs) {
        if (s == null || s.restored || s.simulated || s.atMs > monoMs || s.atMs < monoMs - NwdTripStore.TTL_MS) {
            return false;
        }
        return s.frame.type == NwdTripFrame.TRIP_A && s.frame.fd && s.frame.third != null;
    }

    private static int rawL100(NwdTripFrame frame) {
        return frame.oil == null ? 0 : Math.round(frame.oil * 10f);
    }
}
