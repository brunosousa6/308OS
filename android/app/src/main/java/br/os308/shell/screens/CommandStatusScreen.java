package br.os308.shell.screens;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.MonoClock;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.vehicle.command.CommandCapability;
import br.os308.shell.vehicle.command.CommandContract;
import br.os308.shell.vehicle.command.CommandPreconditions;
import br.os308.shell.vehicle.command.CommandStatusFactory;
import br.os308.shell.vehicle.command.QueryReport;
import br.os308.shell.vehicle.command.Tri;
import br.os308.shell.vehicle.command.VehicleCommandCatalog;
import br.os308.shell.vehicle.command.VehicleFacts;
import br.os308.shell.vehicle.command.VehicleFactsReadOnlyAdapter;

/**
 * Status técnico do catálogo de comandos (CMD02). SOMENTE SIMULADO: o botão aciona só a simulação da fábrica
 * ({@link CommandStatusFactory}), que não tem transporte real; nada é transmitido ao carro nem à NWD. Os fatos do carro vêm do
 * último snapshot que o app já recebeu (sem leitura nova); desconhecido aparece como "desconhecido", nunca como seguro.
 */
public final class CommandStatusScreen extends Screen {
    private final VehicleFactsReadOnlyAdapter facts = new VehicleFactsReadOnlyAdapter(MonoClock.SYSTEM);
    private final CommandStatusFactory commands = CommandStatusFactory.simulatedOnly(facts, MonoClock.SYSTEM);
    private TextView mode, factsView, result, catalogView;

    public CommandStatusScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Comandos (simulado)"; }

    private TextView section(LinearLayout to, String name, int size) {
        TextView t = ui.title(name);
        t.setTextSize(20);
        to.addView(t);
        TextView body = ui.label("");
        body.setTextSize(size);
        to.addView(body, ui.margins(ui.matchW(), 0, 6, 0, 16));
        return body;
    }

    private static View column(LinearLayout content, Ui ui) {
        ScrollView sv = new ScrollView(ui.ctx());
        sv.addView(content);
        return br.os308.shell.widget.ScrollHint.wrap(ui, sv);   // texto técnico longo: barra + degradê + "mais" enquanto houver conteúdo abaixo
    }

    @Override
    protected View build() {
        LinearLayout root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);
        LinearLayout left = ui.card();
        TextView banner = ui.chip("SIMULADO: nada é transmitido ao carro", ui.p.bg, ui.p.warn);
        left.addView(banner, ui.margins(ui.matchW(), 0, 0, 0, 12));
        mode = section(left, "Modo", 16);
        factsView = section(left, "Estado do carro (só leitura)", 16);
        left.addView(ui.button("Simular consulta (trio)", true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                commands.simulateTrio();
                refresh();
            }
        }), ui.margins(ui.matchW(), 0, 0, 0, 10));
        result = section(left, "Última simulação", 16);
        root.addView(column(left, ui), ui.margins(Ui.weight(1), 0, 0, 12, 0));
        LinearLayout right = ui.card();
        catalogView = section(right, "Catálogo fechado", 15);
        root.addView(column(right, ui), Ui.weight(1));
        refresh();
        return root;
    }

    @Override public void onShow() { refresh(); }

    @Override public void onVehicle(VehicleSnapshot s) {
        facts.observe(s);
        refresh();
    }

    private void refresh() {
        if (mode == null) return;
        set(mode, modeText());
        set(factsView, factsText());
        set(result, resultText());
        set(catalogView, catalogText());
    }

    private String modeText() {
        return "Modo: " + commands.modeLabel() + ". Transmissão real: não existe nesta versão (base ROM 0.8; flag de build do modo real = "
                + (commands.realBuildFlag() ? "ligada" : "desligada") + ").\n"
                + "A simulação só registra quadros em memória; o botão nunca abre canal com a NWD.";
    }

    private static String tri(Tri t) {
        return t == Tri.TRUE ? "sim" : t == Tri.FALSE ? "não" : "desconhecido";
    }

    private String factsText() {
        VehicleFacts f = facts;
        StringBuilder b = new StringBuilder();
        b.append("ACC ligado e recente: ").append(tri(f.accOnFresh())).append('\n');
        b.append("Carro parado (velocidade válida): ").append(tri(f.stationary())).append('\n');
        b.append("Marcha à ré: ").append(tri(f.reverseGear())).append('\n');
        b.append("Chamada em andamento: ").append(tri(f.phoneCallActive())).append('\n');
        b.append("Binder do CanService: ").append(tri(f.binderConnected())).append('\n');
        b.append("APK da NWD verificado: ").append(tri(f.nwdApkIdentityVerified())).append('\n');
        b.append("Dados simulados: ").append(tri(f.simulatedMode())).append('\n');
        b.append("Desconhecido bloqueia; este quadro é informativo e não libera nada.");
        return b.toString();
    }

    private String resultText() {
        QueryReport r = commands.last();
        if (r == null) return "Nenhuma simulação feita nesta sessão.";
        StringBuilder b = new StringBuilder();
        b.append("Resultado: ").append(r.status()).append(r.simulated() ? " (SIMULADO)" : "").append('\n');
        b.append("Quadros simulados registrados: ").append(commands.simulatedFrameCount()).append('\n');
        for (String why : r.reasons()) b.append("- ").append(why).append('\n');
        return b.toString().trim();
    }

    private String catalogText() {
        VehicleCommandCatalog cat = commands.catalog();
        StringBuilder b = new StringBuilder();
        for (CommandCapability cap : cat.all()) {
            CommandContract c = cap.contract();
            b.append(c.id).append('\n');
            b.append("  ").append(c.descricao).append('\n');
            b.append("  Maturidade: ").append(cap.maturity())
                    .append(" | simular: ").append(cap.canSimulate() ? "sim" : "não")
                    .append(" | real: ").append(cap.canRunReal() ? "habilitável" : "não").append('\n');
            b.append("  Execução: ").append(c.modoExecucao).append('\n');
            if (c.payloadExatoHex == null) b.append("  Sem payload: não executável.\n");
            b.append("  Risco: ").append(c.riscos).append('\n');
            List<CommandPreconditions.Block> blocks = commands.blockersIfReal(c.id);
            b.append("  Bloqueios se fosse real agora: ").append(blocks.size()).append('\n');
            for (CommandPreconditions.Block k : blocks) b.append("    - ").append(k).append('\n');
            b.append('\n');
        }
        return b.toString().trim();
    }

    /** Só repinta quando muda: o texto é longo. */
    private static void set(TextView t, String s) {
        if (!s.contentEquals(t.getText())) t.setText(s);
    }
}
