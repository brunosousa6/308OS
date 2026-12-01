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

    /** Chamado na thread principal. */
    public void onVehicle(VehicleSnapshot s) {
        VehicleSnapshot obd = VehicleApi.get().lastObd();
        model.update(System.currentTimeMillis(), s, obd == s ? null : obd);   // OBD em paralelo como fonte secundária
    }

    /** Reavalia com o último snapshot conhecido (retomada de tela): o que ficou velho aparece "vencido". */
    public void refresh() { onVehicle(VehicleApi.get().last()); }
}
