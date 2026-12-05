package br.os308.shell.projection;

/**
 * Lógica pura (sem Android) do estado PASSIVO do atalho "Android Auto": o que dá para afirmar olhando só a lista de
 * dispositivos USB do host. Nada aqui abre, pede permissão ou fala com o dispositivo.
 *
 * Base (docs/architecture/ANDROID_AUTO.md §1, §8.2): a central é host USB; o aparelho aparece como {@code 18d1:4ee1}
 * (VID do Google; antes da troca) e depois {@code 18d1:2d00} (modo acessório, provável AA ativo). Só esses IDs estão
 * documentados; nenhum outro VID/PID é assumido. Classe: PROVÁVEL (heurística por fabricante). Um adaptador sem fio
 * (o "VehiConn" do Mini Ultra) também pode se apresentar assim, então o texto fala de "celular conectado (USB)", não de
 * "projeção ativa". Se o telefone usar outro VID, NÃO é detectado (silêncio, nunca falso positivo).
 */
public final class UsbPhone {
    public static final int VID_GOOGLE = 0x18d1;
    public static final int PID_BEFORE_SWITCH = 0x4ee1;   // observado antes da troca para acessório
    public static final int PID_ACCESSORY = 0x2d00;       // observado após a troca (modo acessório)
    public static final int CLASS_HUB = 9;                // classe USB padrão: hub nunca é celular

    /** NONE = nada reconhecido; PHONE = aparelho Google-VID presente; ACCESSORY = o mesmo em 2d00 (modo acessório). */
    public enum Mode { NONE, PHONE, ACCESSORY }

    public static final String TXT_CONNECTED = "Celular conectado (USB)";
    public static final String TXT_TAP = "Toque para abrir o Android Auto";
    public static final String TXT_NOT_INSTALLED = "Headunit Reloaded não instalado";
    public static final String TXT_NO_PHONE = "Nenhum celular detectado por USB";

    private UsbPhone() {}

    public static Mode classify(int vendorId, int productId, int deviceClass) {
        if (deviceClass == CLASS_HUB || vendorId != VID_GOOGLE) return Mode.NONE;
        return productId == PID_ACCESSORY ? Mode.ACCESSORY : Mode.PHONE;
    }

    /** Melhor modo entre vários dispositivos (ACCESSORY > PHONE > NONE). Arrays de mesmo tamanho; null = vazio. */
    public static Mode best(int[] vendors, int[] products, int[] classes) {
        Mode best = Mode.NONE;
        if (vendors == null || products == null || classes == null) return best;
        int n = Math.min(vendors.length, Math.min(products.length, classes.length));
        for (int i = 0; i < n; i++) {
            Mode m = classify(vendors[i], products[i], classes[i]);
            if (m.ordinal() > best.ordinal()) best = m;
        }
        return best;
    }

    public static boolean connected(Mode m) { return m != null && m != Mode.NONE; }

    /** Subtítulo do cartão/atalho (até 2 linhas). Nunca afirma "em execução": o Shell não lê o estado do HUR. */
    public static String subtitle(boolean hurInstalled, Mode m) {
        if (!hurInstalled) return TXT_NOT_INSTALLED;
        return connected(m) ? TXT_CONNECTED + "\n" + TXT_TAP : TXT_TAP;
    }

    /** Cartão da Home com o motor embutido ativo, sem o texto do motor (ver a sobrecarga com detail). */
    public static String embeddedSubtitle(ProjectionBackend.State s, Mode m) { return embeddedSubtitle(s, "", m); }

    /**
     * Cartão da Home com o motor embutido ativo: acompanha cada mudança de estado do motor (conectando/handshake/rodando/
     * encerrado/erro). {@code detail} é o texto do motor (ex.: "Handshake com o telefone"); vazio = só o estado.
     */
    public static String embeddedSubtitle(ProjectionBackend.State s, String detail, Mode m) {
        String d = shortDetail(detail);
        switch (s) {
            case CONNECTED: return "Projetando";
            case CONNECTING:
                if (!d.isEmpty()) return "Conectando · " + d;
                return "Conectando" + (connected(m) ? "" : " · " + TXT_NO_PHONE.toLowerCase());
            case FAILED: return d.isEmpty() ? "Erro no motor Android Auto" : "Erro · " + d;
            case DISCONNECTED: return "Sessão encerrada · " + (connected(m) ? TXT_CONNECTED : TXT_NO_PHONE);
            case UNAVAILABLE: return "Motor embutido indisponível";
            default: return connected(m) ? "Pronto · " + TXT_CONNECTED : "Pronto · " + TXT_NO_PHONE;
        }
    }

    private static final int DETAIL_MAX = 56;

    /** Texto do motor para 1-2 linhas do cartão: sem reticências finais, sem quebras, truncado. */
    static String shortDetail(String detail) {
        if (detail == null) return "";
        String d = detail.replace('\n', ' ').trim();
        while (d.endsWith(".")) d = d.substring(0, d.length() - 1).trim();
        if (d.length() > DETAIL_MAX) d = d.substring(0, DETAIL_MAX - 1).trim() + "…";
        return d;
    }

    /** Linha curta para telas de detalhe (sem o convite ao toque). */
    public static String status(Mode m) {
        if (m == Mode.ACCESSORY) return TXT_CONNECTED + " · modo acessório (provável Android Auto ativo)";
        return connected(m) ? TXT_CONNECTED : TXT_NO_PHONE;
    }
}
