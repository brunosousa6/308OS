package br.os308.shell.projection;

/**
 * Abre um receptor externo (Headunit Reloaded, gb.xxy.hr) SOMENTE pela intent pública de launcher
 * (PackageManager.getLaunchIntentForPackage). Não lê nem escreve estado interno do receptor, não pede permissão,
 * não promete vídeo em janela. Como o Shell não observa o receptor, este backend NUNCA chega a CONNECTED:
 * após abrir fica CONNECTING ("aberto no receptor, estado desconhecido") e volta a IDLE ao retornar ao Shell.
 * Pacote ausente → UNAVAILABLE.
 */
public final class ExternalReceiverProjection extends BaseProjection {
    public static final String ID = "external";
    public static final String HUR_PACKAGE = "gb.xxy.hr";

    /** Costura com o Android (PackageManager) para teste JVM. */
    public interface Launcher {
        boolean installed(String pkg);

        /** true se a intent de launcher foi aberta; false se não há intent ou o sistema recusou. */
        boolean launch(String pkg);
    }

    private final Launcher launcher;
    private final String pkg;

    public ExternalReceiverProjection(Launcher launcher, String pkg) {
        super(State.UNAVAILABLE, "");
        this.launcher = launcher;
        this.pkg = pkg;
        refresh();
    }

    public ExternalReceiverProjection(Launcher launcher) { this(launcher, HUR_PACKAGE); }

    @Override public String id() { return ID; }
    @Override public String label() { return "Receptor externo"; }
    @Override public boolean simulated() { return false; }

    private void refresh() {
        if (!launcher.installed(pkg)) {
            set(State.UNAVAILABLE, "Receptor " + pkg + " não instalado nesta central.");
        } else if (state() == State.UNAVAILABLE) {
            set(State.IDLE, "Receptor " + pkg + " instalado. O Shell só o abre; a projeção ocorre no app externo.");
        }
    }

    @Override
    public synchronized void connect() {
        refresh();
        if (state() == State.UNAVAILABLE) return;
        set(State.CONNECTING, "Abrindo " + pkg + "...");
        if (launcher.launch(pkg)) {
            set(State.CONNECTING, "Receptor aberto. A projeção e o estado dela são do app externo (o Shell não os lê nem mostra o vídeo).");
        } else {
            set(State.FAILED, "Não foi possível abrir " + pkg + " (sem intent de launcher ou recusada pelo sistema).");
        }
    }

    @Override
    public synchronized void disconnect() {
        if (state() == State.CONNECTING || state() == State.CONNECTED) {
            set(State.DISCONNECTED, "Encerrado do lado do Shell. O receptor externo continua com o próprio estado.");
        }
    }

    @Override
    public synchronized void onReturnedToShell() {
        if (state() == State.CONNECTING) set(State.IDLE, "De volta ao Shell. Estado do receptor desconhecido; toque em abrir para voltar a ele.");
    }
}
