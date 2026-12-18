package br.os308.shell.widget;

import br.os308.shell.vehicle.CallState;

/**
 * C19: o que o cartão de chamada da Home desenha — fusão do PhoneStatus do Android Auto (canal do C18) com o estado
 * Bluetooth do carro ({@code CallStateHub}, entregue ao AA embutido) em UMA chamada. Puro, sem android.*: testável na
 * JVM; {@link CallCard} só desenha. Prioridade no espaço do mini-player: ré &gt; chamada &gt; mensagem &gt; viagem — com
 * ré nada aparece (a câmera é dona da tela); com chamada, o cartão toma o espaço do mini-player (a mensagem/mídia e a
 * linha de viagem saem junto com ele); sem chamada, mídia e viagem seguem como hoje.
 *
 * <p>Fusão (aceite: duas fontes discordando nunca mostram duas chamadas): o BLUETOOTH confirmado (leitura nova/recente
 * de {@code key_bt_state}) manda no TIPO — é o estado do carro, o mais acionável para atender/recusar; o AA manda na
 * IDENTIDADE (nome, número, foto) e, sem confirmação do Bluetooth, no tipo. Bluetooth sem confirmação só prova que há
 * (ou houve) uma chamada: nada habilita. Sem confirmação nenhuma, o cartão mostra {@link #ANSWER_IN_AA}. Com
 * {@code EngineState.PHONE_STATUS_ENABLED} desligada (padrão de fábrica do C18) os dados do AA são ignorados: o cartão
 * usa só o estado Bluetooth que já existe.
 *
 * <p>Nome, número e foto existem SÓ aqui (e na view): nunca vão para log, caixa-preta ou exportação.
 */
public final class CallCardModel {
    /** Espelham br.os308.aaengine.EngineState.PHONE_* (constantes inlinadas; o teste confere o espelho). */
    public static final int AA_NONE = -1, AA_UNKNOWN = 0, AA_IN_CALL = 1, AA_ON_HOLD = 2, AA_INACTIVE = 3,
            AA_INCOMING = 4, AA_CONFERENCED = 5, AA_MUTED = 6;

    /** Texto prescrito quando o Bluetooth não confirma a chamada: o controle fica na tela do Android Auto. */
    public static final String ANSWER_IN_AA = "atenda no Android Auto";

    public enum Kind { HIDDEN, INCOMING, OUTGOING, ACTIVE, HELD }

    /** A chamada (ou a ausência dela) já fundida; imutável. */
    public static final class Ui {
        public static final Ui HIDDEN = new Ui(Kind.HIDDEN, "", "", "", 0, false);

        public final Kind kind;
        /** Nome do AA; "" sem canal ou sem nome. */
        public final String name;
        /** Número do AA; "" sem canal ou sem número. */
        public final String number;
        /** Foto do contato: caminho no cache privado aa_phone do :aa; "" = sem foto. */
        public final String photoPath;
        /** Duração (s) informada pelo AA; 0 = desconhecida. */
        public final int seconds;
        /** Atender/Recusar habilitados: o Bluetooth CONFIRMA a chamada (leitura nova/recente). */
        public final boolean commands;

        private Ui(Kind kind, String name, String number, String photoPath, int seconds, boolean commands) {
            this.kind = kind;
            this.name = name;
            this.number = number;
            this.photoPath = photoPath;
            this.seconds = seconds;
            this.commands = commands;
        }

        public boolean visible() { return kind != Kind.HIDDEN; }

        public boolean incoming() { return kind == Kind.INCOMING; }

        /** Nome; sem nome, o número; sem ambos, o rótulo do estado (nunca um "desconhecido" inventado). */
        public String title() {
            if (!name.isEmpty()) return name;
            if (!number.isEmpty()) return number;
            return statusText();
        }

        /** Linha secundária: o número, quando o título é o nome. */
        public String line2() { return name.isEmpty() || number.isEmpty() ? "" : number; }

        /** Rótulo do estado em pt-BR ("" oculto). */
        public String statusText() {
            switch (kind) {
                case INCOMING: return "Chamada entrando";
                case OUTGOING: return "Chamando…";
                case ACTIVE: return "Em chamada";
                case HELD: return "Chamada em espera";
                default: return "";
            }
        }

        /** "Recusar" na entrante; "Encerrar" nas demais. */
        public String hangupLabel() { return incoming() ? "Recusar" : "Encerrar"; }

        /** Dica prescrita: só quando há chamada e o Bluetooth não confirma. */
        public String hint() { return visible() && !commands ? ANSWER_IN_AA : ""; }

        /** Acessibilidade: estado, nome e a dica; os botões têm rótulo próprio. */
        public String contentDescription() {
            if (!visible()) return "";
            StringBuilder b = new StringBuilder(statusText());
            if (!name.isEmpty()) b.append(", ").append(name);
            if (!commands) b.append(". ").append(ANSWER_IN_AA);
            return b.toString();
        }

        @Override public boolean equals(Object o) {
            if (!(o instanceof Ui)) return false;
            Ui u = (Ui) o;
            return kind == u.kind && commands == u.commands && seconds == u.seconds
                    && name.equals(u.name) && number.equals(u.number) && photoPath.equals(u.photoPath);
        }

        @Override public int hashCode() {
            int h = kind.ordinal() * 31 + (commands ? 1 : 0);
            h = h * 31 + seconds;
            h = h * 31 + name.hashCode();
            h = h * 31 + number.hashCode();
            return h * 31 + photoPath.hashCode();
        }
    }

    private CallCardModel() { }

    /**
     * Funde as duas fontes em UMA chamada.
     *
     * @param reverse     ré confirmada: nada aparece (ré &gt; chamada).
     * @param aaEnabled   {@code EngineState.PHONE_STATUS_ENABLED} (C18): desligada =&gt; só o estado Bluetooth.
     * @param aaState     {@code EngineState.PHONE_*} do snapshot do C18 (PHONE_CALL_NONE = nenhuma).
     * @param bt          estado Bluetooth do carro (CallStateHub); null = UNKNOWN.
     * @param btConfirmed leitura nova/recente ({@code CallStateHub.Snapshot.fresh()}).
     */
    public static Ui merge(boolean reverse, boolean aaEnabled, int aaState, int aaSeconds,
                           String aaName, String aaNumber, String aaPhotoPath, CallState bt, boolean btConfirmed) {
        if (reverse) return Ui.HIDDEN;
        if (bt == null) bt = CallState.UNKNOWN;
        boolean btCall = bt.isCall();
        boolean aaCall = aaEnabled && aaCall(aaState);
        if (!btCall && !aaCall) return Ui.HIDDEN;
        // TIPO: Bluetooth confirmado (o carro) > AA (o telefone) > Bluetooth sem confirmação (último estado conhecido).
        Kind k = btConfirmed && btCall ? btKind(bt) : aaCall ? aaKind(aaState) : btKind(bt);
        String name = "", number = "", photo = "";
        int seconds = 0;
        if (aaCall) {   // identidade e duração são do AA; sem canal/sem chamada de AA não há nome, número nem foto
            name = safe(aaName);
            number = safe(aaNumber);
            photo = safe(aaPhotoPath);
            seconds = Math.max(0, aaSeconds);
        }
        return new Ui(k, name, number, photo, seconds, btCall && btConfirmed);
    }

    /** Estados do AA que são chamada de verdade (mesma noção de AaPhoneStatus.Call.live(); UNKNOWN e INACTIVE não são). */
    private static boolean aaCall(int s) {
        return s == AA_IN_CALL || s == AA_ON_HOLD || s == AA_INCOMING || s == AA_CONFERENCED || s == AA_MUTED;
    }

    private static Kind aaKind(int s) {
        if (s == AA_INCOMING) return Kind.INCOMING;
        if (s == AA_ON_HOLD) return Kind.HELD;
        return Kind.ACTIVE;   // IN_CALL, CONFERENCED, MUTED
    }

    private static Kind btKind(CallState bt) {
        if (bt == CallState.RINGING) return Kind.INCOMING;
        if (bt == CallState.DIALING) return Kind.OUTGOING;
        return Kind.ACTIVE;
    }

    private static String safe(String s) { return s == null ? "" : s; }
}
