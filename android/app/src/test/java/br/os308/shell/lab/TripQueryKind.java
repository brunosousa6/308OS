package br.os308.shell.lab;

/** PoC A6b (SOMENTE TESTE): enum FECHADO dos três tipos de consulta de viagem. Sem fábrica a partir de int/byte[]/String. */
public enum TripQueryKind {
    TRIP_INSTANT(0x33, 0xC6), TRIP_A(0x34, 0xC7), TRIP_B(0x35, 0xC8);

    final int wire, ck;

    TripQueryKind(int wire, int ck) { this.wire = wire; this.ck = ck; }
}
