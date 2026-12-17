package br.os308.shell.screens;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Palette;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.BoardFeed;
import br.os308.shell.vehicle.CalibrationLedger;
import br.os308.shell.vehicle.NwdTripFrame;
import br.os308.shell.vehicle.NwdTripStore;
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.TripCalibrationMath;
import br.os308.shell.vehicle.TripRaiseDelta;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleProvider;

/**
 * Painel de calibração do consumo ao vivo (C07): referência OEM Trip A. Monta uma vez ({@link #build()}) e religa os
 * textos a cada {@link #refresh()} no ritmo de {@link #REFRESH_MS}; toda linha "—" traz o motivo. Os snapshots do
 * antes/depois são estáticos: as duas telas que embutem este painel (Calibração e Diagnóstico) compartilham o par.
 */
public final class CalibrationPanel {
    /** Ritmo máximo de refresh pedido pelas telas (o onVehicle do Screen chega ~1 Hz só com a tela visível). */
    public static final long REFRESH_MS = 2_000;
    static final String AUTO_RESET_DISABLED = "RESET_CAN_PENDENTE: comando real ainda não capturado";
    private static String beforeSnapshot = "Antes: —";
    private static String afterSnapshot = "Depois: —";

    private final MainActivity host;
    private final Ui ui;
    private TextView kmLine, l100Line, litersLine, windowLine, barLine, baseLine, factorNowLine, candidateLine, stateLine, before, after;
    private final View[] cells = new View[Model.JANELAS_NECESSARIAS];

    public CalibrationPanel(MainActivity host, Ui ui) {
        this.host = host;
        this.ui = ui;
    }

    /** Monta as linhas uma vez e guarda os TextViews; o painel já sai preenchido. */
    public View build() {
        LinearLayout root = ui.col();
        root.addView(ui.title("Calibração do consumo"));
        root.addView(ui.label("Fonte: OEM Trip A (referência do painel, não medição)"));
        kmLine = ui.label("");
        l100Line = ui.label("");
        litersLine = ui.label("");
        windowLine = ui.label("");
        barLine = ui.label("");
        root.addView(kmLine);
        root.addView(l100Line);
        root.addView(litersLine);
        root.addView(windowLine);
        root.addView(barLine);
        LinearLayout cellsRow = ui.row();
        for (int i = 0; i < cells.length; i++) {
            View cell = new View(ui.ctx());
            LinearLayout.LayoutParams lp = Ui.weight(1);
            lp.height = ui.dp(10);
            if (i > 0) lp.setMargins(ui.dp(3), 0, 0, 0);   // 3 dp entre células
            cellsRow.addView(cell, lp);
            cells[i] = cell;
        }
        root.addView(cellsRow, ui.matchW());
        baseLine = ui.label("");
        factorNowLine = ui.label("");
        candidateLine = ui.label("");
        stateLine = ui.label("");
        root.addView(baseLine);
        root.addView(factorNowLine);
        root.addView(candidateLine);
        root.addView(stateLine);

        TextView autoZero = ui.button("Autozerar Trip A\n" + AUTO_RESET_DISABLED, false, null);
        autoZero.setEnabled(false);
        autoZero.setAlpha(0.65f);
        root.addView(autoZero);

        before = ui.label(beforeSnapshot);
        after = ui.label(afterSnapshot);
        root.addView(ui.button("Reset manual assistido", true, v -> {
            beforeSnapshot = "Antes: " + snapshot();
            before.setText(beforeSnapshot);
            afterSnapshot = "Depois: —";
            after.setText(afterSnapshot);
        }));
        root.addView(ui.label("Roteiro: com o veículo parado, segure a haste por mais de 2 s com Trip A selecionada. O app não envia comando."));
        root.addView(ui.button("Registrar snapshot depois", false, v -> {
            afterSnapshot = "Depois: " + snapshot();
            after.setText(afterSnapshot);
        }));
        root.addView(before);
        root.addView(after);
        refresh();
        return root;
    }

    /** Recalcula o modelo e religa os textos: nada de "—" sem motivo visível, nada de redesenho sem mudança. */
    public void refresh() {
        Model m = model();
        Ui.setTextIfChanged(kmLine, m.linhaKm());
        Ui.setTextIfChanged(l100Line, m.linhaL100());
        Ui.setTextIfChanged(litersLine, m.linhaLitros());
        Ui.setTextIfChanged(windowLine, m.linhaJanela());
        Ui.setTextIfChanged(barLine, m.linhaBarra());
        Ui.setTextIfChanged(baseLine, m.linhaBase());
        Ui.setTextIfChanged(factorNowLine, "Fator atual: " + Model.f3(BoardFeed.veFactor(host.prefs())));
        Ui.setTextIfChanged(candidateLine, m.linhaFator());
        int version = CalibrationLedger.version(host.prefs());
        Ui.setTextIfChanged(stateLine, version == 0 ? "Estado: ainda não calibrado" : "Estado: aplicado v" + version);
        Ui.setTextIfChanged(before, beforeSnapshot);   // snapshots compartilhados com a outra tela que embute o painel
        Ui.setTextIfChanged(after, afterSnapshot);
        int filled = Math.min(m.janelasValidas, Model.JANELAS_NECESSARIAS);
        for (int i = 0; i < cells.length; i++)
            cells[i].setBackground(ui.round(i < filled ? ui.p.ok : Palette.withAlpha(ui.p.text, 40), 8));
    }

    /** Fatos crus do instante (quadro Trip A + calibração agregada) viram o modelo de exibição. */
    private Model model() {
        NwdTripStore store = NwdTripStore.get();
        NwdTripStore.Stamped s = store.latest(NwdTripFrame.TRIP_A);
        Model.Quadro q = s == null ? null : new Model.Quadro(s.restored, s.simulated, store.nowMs() - s.atMs,
                s.frame.third == null ? null : s.frame.third.doubleValue(),
                !s.frame.fd || s.frame.oil == null ? null : s.frame.oil.doubleValue());
        TripCalibrationMath.Result r = BoardFeed.get().model().tripCalibration();
        return Model.of(q, baseAoVivoAgora(), r == null ? 0 : r.n,
                r != null && r.status == TripCalibrationMath.Status.CANDIDATO ? Double.valueOf(r.factor) : null);
    }

    /** Base SpeedDensity ao vivo: método "map_sd" no modelo e adaptador OBD não simulado. */
    private static boolean baseAoVivoAgora() {
        boolean aoVivo = "map_sd".equals(BoardFeed.get().model().fuelMethodTag());
        // emulador: dado simulado nunca acumula no FuelMeter real, então a base não está ao vivo
        if (aoVivo) for (VehicleProvider vp : VehicleApi.get().providers())
            if (vp instanceof Obd2VehicleProvider && ((Obd2VehicleProvider) vp).isSimulated()) aoVivo = false;
        return aoVivo;
    }

    private static String snapshot() {
        return frame(NwdTripFrame.TRIP_A) + " / " + frame(NwdTripFrame.TRIP_B);
    }

    private static String frame(int type) {
        NwdTripStore.Stamped s = NwdTripStore.get().latest(type);
        if (s == null || s.restored || s.simulated) return "0x" + Integer.toHexString(type) + " indisponível";
        long age = NwdTripStore.get().nowMs() - s.atMs;
        if (age < 0 || age > NwdTripStore.TTL_MS) return "0x" + Integer.toHexString(type) + " vencido";
        return "0x" + Integer.toHexString(type) + " " + s.frame.hex;
    }

    /**
     * Modelo puro do painel (C07), separado das telas (sem tipo Android). Dado restaurado ou simulado nunca vira
     * medição; os quatro motivos de {@link Motivo} explicam os "—" das linhas.
     */
    public static final class Model {
        /** Janelas válidas para um fator candidato (mesmo valor do mínimo de amostras da calibração). */
        public static final int JANELAS_NECESSARIAS = 3;
        /** Distância mínima de uma janela válida (km). */
        public static final double MIN_KM_JANELA = TripRaiseDelta.MIN_KM;

        /** Por que uma linha está "—". */
        public enum Motivo {
            SEM_QUADRO("sem quadro da Trip A"), VENCIDO("quadro vencido"), JANELA_CURTA("janela curta"), OBD_DESLIGADO("OBD desligado");
            private final String texto;
            Motivo(String texto) { this.texto = texto; }
            /** Frase exibida na linha do painel. */
            public String texto() { return texto; }
        }

        /** Último quadro da Trip A como o painel usa: km/l100 já filtrados pelo chamador; o modelo decide o que é medição. */
        public static final class Quadro {
            public final boolean restaurado, simulado;
            /** Idade na base do store; negativa ou acima do TTL = vencido. */
            public final long idadeMs;
            public final Double km, l100;

            public Quadro(boolean restaurado, boolean simulado, long idadeMs, Double km, Double l100) {
                this.restaurado = restaurado;
                this.simulado = simulado;
                this.idadeMs = idadeMs;
                this.km = km;
                this.l100 = l100;
            }
        }

        public final Double km, l100, litrosOem;
        /** null = quadro ao vivo. */
        public final Motivo motivo;
        public final boolean janelaCurta;
        /** Quanto falta (km) para a janela atual atingir {@link #MIN_KM_JANELA}. */
        public final double kmFaltam;
        public final int janelasValidas;
        public final Double fatorCandidato;
        /** Base SpeedDensity: null = acumulando ao vivo. */
        public final Motivo motivoBase;
        public final boolean obdAoVivo;

        private Model(Double km, Double l100, Double litrosOem, Motivo motivo, boolean janelaCurta, double kmFaltam,
                      int janelasValidas, Double fatorCandidato, Motivo motivoBase, boolean obdAoVivo) {
            this.km = km;
            this.l100 = l100;
            this.litrosOem = litrosOem;
            this.motivo = motivo;
            this.janelaCurta = janelaCurta;
            this.kmFaltam = kmFaltam;
            this.janelasValidas = janelasValidas;
            this.fatorCandidato = fatorCandidato;
            this.motivoBase = motivoBase;
            this.obdAoVivo = obdAoVivo;
        }

        /** Classifica o quadro: restaurado/simulado NUNCA é medição; idade fora do TTL vence o quadro. */
        public static Model of(Quadro tripA, boolean obdAoVivo, int janelasValidas, Double fatorCandidato) {
            Motivo motivo = null;
            if (tripA == null || tripA.restaurado || tripA.simulado) motivo = Motivo.SEM_QUADRO;
            else if (tripA.idadeMs < 0 || tripA.idadeMs > NwdTripStore.TTL_MS) motivo = Motivo.VENCIDO;
            Double km = motivo == null ? tripA.km : null;
            Double l100 = motivo == null ? tripA.l100 : null;
            Double litrosOem = km != null && l100 != null ? Double.valueOf(km * l100 / 100.0) : null;
            boolean janelaCurta = km != null && km < MIN_KM_JANELA;
            double kmFaltam = km == null ? 0.0 : Math.max(0.0, MIN_KM_JANELA - km);
            return new Model(km, l100, litrosOem, motivo, janelaCurta, kmFaltam, janelasValidas, fatorCandidato,
                    obdAoVivo ? null : Motivo.OBD_DESLIGADO, obdAoVivo);
        }

        /** Por que o km está "—" (null = tem km). */
        public String motivoKm() { return km != null ? null : motivo != null ? motivo.texto() : "quadro sem km válido"; }

        /** Por que o consumo está "—" (null = tem consumo). */
        public String motivoL100() { return l100 != null ? null : motivo != null ? motivo.texto() : "quadro sem consumo válido"; }

        public String linhaKm() { return "Km válidos: " + (km != null ? f1(km) : "— · " + motivoKm()); }

        public String linhaL100() { return "L/100 OEM: " + (l100 != null ? f1(l100) : "— · " + motivoL100()); }

        public String linhaLitros() { return "Litros OEM: " + (litrosOem != null ? f1(litrosOem) : "— · " + (km == null ? motivoKm() : motivoL100())); }

        public String linhaJanela() {
            if (km == null) return "Janela atual: — · " + motivoKm();
            if (janelaCurta) return "Janela atual: " + f1(km) + " km · janela curta: faltam " + f1(kmFaltam) + " km para o mínimo de 5 km";
            return "Janela atual: " + f1(km) + " km · mínimo de 5 km atingido";
        }

        public String linhaBarra() { return "Janelas válidas: " + janelasValidas + " de " + JANELAS_NECESSARIAS; }

        public String linhaBase() {
            return motivoBase == null
                    ? "Litros SpeedDensity base: acumulando ao vivo (OBD)"
                    : "Litros SpeedDensity base: — · OBD desligado (sem estimativa ao vivo agora)";
        }

        public String linhaFator() {
            return fatorCandidato != null ? "Fator candidato: " + f3(fatorCandidato)
                    : "Fator candidato: — · aguardando " + JANELAS_NECESSARIAS + " janelas válidas";
        }

        private static String f1(double v) { return String.format(java.util.Locale.forLanguageTag("pt-BR"), "%.1f", v); }

        private static String f3(double v) { return String.format(java.util.Locale.forLanguageTag("pt-BR"), "%.3f", v); }
    }
}
