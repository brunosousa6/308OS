package br.os308.shell.lab;

import java.util.ArrayList;
import java.util.List;

/** PoC A6b (SOMENTE TESTE): fila falsa. Jamais Binder/UART. Grava os quadros na ordem; pode recusar. */
public final class FakeTripTransport implements TripQueryController.Transport {
    public final List<byte[]> frames = new ArrayList<>();
    public boolean failEnqueue;

    @Override public boolean enqueue(byte[] frame) {
        if (failEnqueue) return false;
        frames.add(frame.clone());
        return true;
    }
}
