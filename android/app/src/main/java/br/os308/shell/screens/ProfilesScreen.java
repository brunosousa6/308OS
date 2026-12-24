package br.os308.shell.screens;

import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Palette;
import br.os308.shell.core.Greeting;
import br.os308.shell.core.Profiles;
import br.os308.shell.core.Screen;
import br.os308.shell.core.Ui;

/**
 * Perfis de usuário (ADR-013): escolher na mão quem está dirigindo, criar/renomear/apagar e vincular o celular da
 * pessoa (o perfil é escolhido sozinho quando esse celular conecta no Bluetooth da central). Cada perfil tem suas
 * próprias configurações pessoais (tema, endereços, equalizador, rádios favoritas) — ver {@link Profiles#scoped}.
 */
public final class ProfilesScreen extends Screen {
    /** Fornecedor do celular conectado agora (MAC + nome), ou null. Ligado pelo Bluetooth da central. */
    public interface PhoneSource { String[] connectedPhone(); }

    private static PhoneSource phoneSource;

    public static void setPhoneSource(PhoneSource s) { phoneSource = s; }

    private LinearLayout list;
    private EditText newName, editName;
    private TextView hello, phoneStatus, msg;

    public ProfilesScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Perfis"; }

    private Profiles profiles() { return host.prefs().profiles(); }

    @Override
    protected View build() {
        LinearLayout root = ui.row();
        root.setGravity(Gravity.NO_GRAVITY);

        LinearLayout left = ui.card();
        left.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        hello = ui.text("", 26, ui.p.text, true);
        left.addView(hello, ui.matchW());
        left.addView(ui.label("Quem está dirigindo? Toque para trocar."), ui.margins(ui.matchW(), 0, 2, 0, 8));
        ScrollView sv = new ScrollView(ui.ctx());
        list = ui.col();
        sv.addView(list);
        left.addView(sv, Ui.vweight(1));
        LinearLayout add = ui.row();
        add.setGravity(Gravity.CENTER_VERTICAL);
        newName = field("Nome do novo perfil");
        add.addView(newName, Ui.weight(1));
        add.addView(ui.button("+ Novo", true, v -> {
            Profiles.Profile p = profiles().create(newName.getText().toString());
            newName.setText("");
            activate(p.id);
        }), ui.margins(new LinearLayout.LayoutParams(ui.dp(120), ui.dp(56)), 8, 0, 0, 0));
        left.addView(add, ui.margins(ui.matchW(), 0, 8, 0, 0));
        root.addView(left, ui.margins(Ui.weight(1), 0, 0, 6, 0));

        LinearLayout right = ui.card();
        right.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        right.addView(ui.section("Perfil ativo"), ui.matchW());
        LinearLayout nameRow = ui.row();
        nameRow.setGravity(Gravity.CENTER_VERTICAL);
        editName = field("Nome");
        nameRow.addView(editName, Ui.weight(1));
        nameRow.addView(ui.button("Salvar", false, v -> {
            profiles().rename(profiles().active().id, editName.getText().toString());
            say("Nome salvo.");
            refresh();
        }), ui.margins(new LinearLayout.LayoutParams(ui.dp(120), ui.dp(56)), 8, 0, 0, 0));
        right.addView(nameRow, ui.margins(ui.matchW(), 0, 10, 0, 0));

        right.addView(ui.section("Celular"), ui.margins(ui.matchW(), 0, 14, 0, 0));
        phoneStatus = ui.label("");
        right.addView(phoneStatus, ui.margins(ui.matchW(), 0, 6, 0, 6));
        LinearLayout phoneRow = ui.row();
        phoneRow.addView(ui.button("Vincular celular conectado", false, v -> linkConnected()), ui.margins(Ui.weight(1), 0, 0, 4, 0));
        phoneRow.addView(ui.button("Desvincular", false, v -> {
            profiles().linkPhone(profiles().active().id, null, null);
            say("Celular desvinculado.");
            refresh();
        }), ui.margins(new LinearLayout.LayoutParams(ui.dp(170), ui.dp(56)), 4, 0, 0, 0));
        right.addView(phoneRow, ui.matchW());

        right.addView(ui.label("Configurações guardadas por perfil: tema, endereços de casa/trabalho, equalizador e rádios favoritas. "
                + "Fonte de dados do carro e adaptador OBD são do carro (iguais para todos)."), ui.margins(ui.matchW(), 0, 14, 0, 0));
        View fill = new View(ui.ctx());
        right.addView(fill, Ui.vweight(1));
        msg = ui.text("", 14, ui.p.accent, true);
        right.addView(msg, ui.matchW());
        TextView del = ui.button("Apagar este perfil (segure)", false, v -> say("Segure o botão para apagar o perfil."));
        del.setBackground(ui.round(Palette.withAlpha(ui.p.text, 0x0A), 8));   // menos peso que as demais ações
        del.setTextColor(ui.p.textDim);
        ui.scaleText(del, 15);
        del.setOnLongClickListener(v -> {
            if (profiles().delete(profiles().active().id)) { say("Perfil apagado."); afterSwitch(); }
            else say("O último perfil não pode ser apagado.");
            return true;
        });
        right.addView(del, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(56)), 0, 8, 0, 0));
        root.addView(right, ui.margins(Ui.weight(1), 6, 0, 0, 0));
        return root;
    }

    private EditText field(String hint) {
        EditText e = ui.field(hint);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        return e;
    }

    private void say(String s) { if (msg != null) msg.setText(s); }

    private void linkConnected() {
        String[] ph = phoneSource == null ? null : phoneSource.connectedPhone();
        if (ph == null || ph[0] == null) { say("Nenhum celular conectado no Bluetooth da central agora."); return; }
        profiles().linkPhone(profiles().active().id, ph[0], ph[1]);
        say("Celular vinculado: " + (ph[1] == null ? "sem nome" : ph[1]) + ".");
        refresh();
    }

    private void activate(String id) {
        profiles().setActive(id);
        afterSwitch();
    }

    /** Troca de perfil muda tema/configurações: reaplica o tema (recria as telas) e volta para cá. */
    private void afterSwitch() {
        host.applyTheme();
        refresh();
    }

    @Override public void onShow() { refresh(); }

    private void refresh() {
        if (list == null) return;
        Profiles ps = profiles();
        Profiles.Profile a = ps.active();
        hello.setText(Greeting.text(a.name, java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)));
        editName.setText(a.name);
        phoneStatus.setText(a.phone == null ? "Nenhum celular vinculado. Conecte o celular no Bluetooth da central e toque em Vincular."
                : "Vinculado: " + (a.phoneName == null ? "celular" : a.phoneName) + " (…" + a.phone.substring(Math.max(0, a.phone.length() - 5)) + ")");
        list.removeAllViews();
        for (Profiles.Profile p : ps.all()) {
            boolean on = p.id.equals(a.id);
            TextView b = ui.button((on ? "● " : "") + p.name + (p.phoneName != null ? "  ·  " + p.phoneName : ""), on, v -> activate(p.id));
            b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            b.setPadding(ui.dp(16), 0, ui.dp(16), 0);
            list.addView(b, ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(64)), 0, 0, 0, 8));
        }
    }
}
