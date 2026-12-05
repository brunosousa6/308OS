package br.os308.shell.projection;

/**
 * Política (pura, sem android.*) do pedido de RECORD_AUDIO para o microfone do Android Auto embutido (voz do Assistente).
 * A autoconexão (abrir o Shell / plugar o USB) não passa pela tela Auto, então o pedido sai dela, pela Activity em primeiro
 * plano. Regra: UMA vez por sessão do Shell (vida do processo); negado não repete sozinho (o motor já segue sem microfone).
 * O toque explícito em "Conectar" na tela Auto (ação do usuário) pode pedir de novo se ainda faltar a permissão.
 */
public final class AaMicPermission {
    /** requestCode do pedido (único no Shell). */
    public static final int REQ_CODE = 3082;
    /** RECORD_AUDIO é perigosa (runtime) desde a API 23. */
    private static final int FIRST_RUNTIME_SDK = 23;
    private static final AaMicPermission INSTANCE = new AaMicPermission();

    private boolean asked;

    /** Instância própria só para testes; o app usa {@link #get()}. */
    public AaMicPermission() {}

    public static AaMicPermission get() { return INSTANCE; }

    /** Autoconexão: true no máximo uma vez por sessão, e só se a permissão falta em API que exige pedido em runtime. */
    public synchronized boolean shouldRequestAuto(int sdk, boolean granted) {
        if (sdk < FIRST_RUNTIME_SDK || granted || asked) return false;
        asked = true;
        return true;
    }

    /** Toque do usuário em "Conectar": pede sempre que a permissão falta (e registra, para a autoconexão não repetir). */
    public synchronized boolean shouldRequestManual(int sdk, boolean granted) {
        if (sdk < FIRST_RUNTIME_SDK || granted) return false;
        asked = true;
        return true;
    }

    public synchronized boolean askedThisSession() { return asked; }
}
