package br.os308.shell.vehicle;

/**
 * Ponto único que alimenta o {@link BoardModel} do app: a MainActivity chama {@link #onVehicle} a cada snapshot da
 * Vehicle API (~1 Hz, antes das telas), então a viagem local e a memória de "vencido" não dependem de qual tela está
 * aberta. Só leitura; não liga nem desliga nenhum provider.
 *
 * <p>Fontes: hoje a VehicleApi mantém UM provider ativo, então o modelo recebe esse snapshot (CAN, OBD-II ou simulado,
 * classificado pelo campo {@code source}). Quando a VehicleApi puder manter CAN e OBD ativos juntos, basta passar os
 * dois snapshots a {@link BoardModel#update}: a seleção por métrica já trata os dois (testes em BoardModelTest).
 */
public final class BoardFeed {
    private static BoardFeed instance;
    private final BoardModel model = new BoardModel();

    private BoardFeed() {}

    public static synchronized BoardFeed get() {
        if (instance == null) instance = new BoardFeed();
        return instance;
    }

    public BoardModel model() { return model; }

    /** Cilindrada do motor em cm³, informada em Ajustes (0 = não informada; padrão: o 1.6 aspirado do usuário). Vale para o carro, não por perfil. */
    public static final String KEY_ENGINE_CC = "engine_cc";

    public static Double displacementL(br.os308.shell.core.Prefs p) {
        int cc = p.getInt(KEY_ENGINE_CC, DEFAULT_CC);
        return cc <= 0 ? null : cc / 1000.0;
    }

    public static final int DEFAULT_CC = 1600;
    /** Etanol (%) do combustível no tanque: gasolina comum brasileira (E30) por padrão. Premissa, não leitura. */
    public static final String KEY_FUEL = "fuel_ethanol_pct";
    public static final int FUEL_GASOLINE = 30, FUEL_MIX = 65, FUEL_ETHANOL = 100;

    public void applyEngine(br.os308.shell.core.Prefs p) {
        model.setDisplacementL(displacementL(p));
        model.setFuelEthanolPct((double) p.getInt(KEY_FUEL, FUEL_GASOLINE));
    }

    private static final String KEY_TRIP = "local_trip";
    private static final long SAVE_MS = 30_000;
    private br.os308.shell.core.Prefs store;
    private long savedAt;

    /** Liga a persistência da viagem local (uma vez por processo); restaura a viagem anterior. */
    public void persistTo(br.os308.shell.core.Prefs p) {
        boolean first = store == null;
        store = p;
        if (first) model.localTrip().restore(p.getString(KEY_TRIP, null));
    }

    /** Grava agora (pausa da tela / a cada 30 s). Viagem com dado simulado não é gravada. */
    public void saveTrip() {
        if (store == null) return;
        String s = model.localTrip().save();
        if (s != null && !s.equals(store.getString(KEY_TRIP, ""))) store.putString(KEY_TRIP, s);
        savedAt = System.currentTimeMillis();
    }

    public void resetTrip() {
        model.resetLocalTrip();
        if (store != null) store.putString(KEY_TRIP, "");
    }

    /** Chamado na thread principal. */
    public void onVehicle(VehicleSnapshot s) {
        VehicleSnapshot obd = VehicleApi.get().lastObd();
        long now = System.currentTimeMillis();
        if (Math.abs(now - savedAt) >= SAVE_MS) saveTrip();
        model.update(now, s, obd == s ? null : obd);   // OBD em paralelo como fonte secundária
    }

    /** Reavalia com o último snapshot conhecido (retomada de tela): o que ficou velho aparece "vencido". */
    public void refresh() { onVehicle(VehicleApi.get().last()); }
}
