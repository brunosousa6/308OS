package br.os308.shell.diagnostics;

/** Detector de borda "fresco -> vencido": {@link #update} devolve true uma vez por transição; rearma ao voltar a ficar fresco. */
public final class AgeEdge {
    private boolean aged;

    public synchronized boolean update(boolean nowAged) {
        boolean rising = nowAged && !aged;
        aged = nowAged;
        return rising;
    }
}
