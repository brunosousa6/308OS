package br.os308.shell;

import br.os308.shell.vehicle.MonoClock;

/** Relógio monotônico falso dos testes: só anda quando o teste (ou o transporte falso) manda. Origem arbitrária. */
public final class FakeMono implements MonoClock {
    private long t;

    public FakeMono(long start) { t = start; }

    public FakeMono() { this(1_000_000L); }

    @Override public long nowMs() { return t; }

    public void advance(long ms) { t += ms; }
}
