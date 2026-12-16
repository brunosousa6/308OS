package br.os308.aaengine;

/** Serializa a troca de dono com os ajustes feitos no processo do Android Auto. */
public final class SpeedVolumeOwnership {
    private boolean shellOwner;
    private long generation;

    public SpeedVolumeOwnership(boolean shellOwner) { this.shellOwner = shellOwner; }

    /** Quando o Smart Audio do Shell está ativo, o SpeedVolume do AA fica efetivamente OFF. */
    public synchronized void setShellOwner(boolean owns) {
        if (shellOwner != owns) generation++;
        shellOwner = owns;
    }

    public interface Action { void run(long generation); }

    public synchronized void runIfAaOwns(Action action) {
        if (!shellOwner) action.run(generation);
    }
}
