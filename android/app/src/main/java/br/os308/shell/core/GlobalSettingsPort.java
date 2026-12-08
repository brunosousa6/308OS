package br.os308.shell.core;

/**
 * Porta dos controles que mudam estado GLOBAL da central (Wi-Fi, Bluetooth, volume, brilho do sistema). Sem Android:
 * a implementação real fica na tela; os testes injetam um falso. A variante Eval só enxerga {@link Gated} fechado.
 */
public interface GlobalSettingsPort {
    void setWifi(boolean on);
    void setBluetooth(boolean on);
    void setMusicVolume(int v);
    void setBrightness(int v);

    /** Motivo mostrado ao lado dos controles bloqueados. */
    String EVAL_REASON = "Bloqueado na Eval: altera estado GLOBAL da central (desligar o Wi-Fi derruba o ADB). Use a variante Launcher.";

    /** Eval (IS_LAUNCHER=false) = bloqueado; Launcher preserva o comportamento atual. */
    static boolean allowed(boolean isLauncher) { return isLauncher; }

    /** Decorador: com {@code allowed=false} NENHUMA chamada chega ao delegado (gate puro, testável na JVM). */
    final class Gated implements GlobalSettingsPort {
        private final GlobalSettingsPort delegate;
        private final boolean allowed;

        public Gated(GlobalSettingsPort delegate, boolean allowed) { this.delegate = delegate; this.allowed = allowed; }

        public boolean allowed() { return allowed; }
        @Override public void setWifi(boolean on) { if (allowed) delegate.setWifi(on); }
        @Override public void setBluetooth(boolean on) { if (allowed) delegate.setBluetooth(on); }
        @Override public void setMusicVolume(int v) { if (allowed) delegate.setMusicVolume(v); }
        @Override public void setBrightness(int v) { if (allowed) delegate.setBrightness(v); }
    }
}
