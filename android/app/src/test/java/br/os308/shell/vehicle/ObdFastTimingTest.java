package br.os308.shell.vehicle;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/** Espera curta do ELM: volta sozinha ao normal e não penaliza PID que o carro nunca respondeu. */
public class ObdFastTimingTest {
    private static ObdFastTiming started() {
        ObdFastTiming f = new ObdFastTiming();
        f.onResult("010C", true);
        assertTrue(f.mayStart());
        f.started();
        return f;
    }

    @Test public void tresFalhasDePidConhecidoVoltamAoNormalAteAProximaConexao() {
        ObdFastTiming f = started();
        assertFalse(f.onResult("010C", false));
        assertFalse(f.onResult("010C", true));
        assertFalse(f.onResult("010C", false));
        assertTrue(f.onResult("010C", false));
        assertFalse(f.on());
        assertFalse(f.mayStart());
        f.newConnection();
        assertTrue(f.mayStart());
    }

    @Test public void pidNuncaRespondidoNaoConta() {
        ObdFastTiming f = started();
        for (int i = 0; i < 20; i++) assertFalse(f.onResult("0142", false));
        assertTrue(f.on());
    }

    @Test public void falhasEspalhadasNaoDesligam() {
        ObdFastTiming f = started();
        for (int i = 0; i < 5 * ObdFastTiming.WINDOW; i++) assertFalse(f.onResult("010C", i % 60 != 0));
        assertTrue(f.on());
    }

    @Test public void reinicioDoAdaptadorDesligaSemBloquear() {
        ObdFastTiming f = started();
        f.adapterReset();
        assertFalse(f.on());
        assertTrue(f.mayStart());
    }

    @Test public void guardaSoAbreComAChave() {
        final StringBuilder sent = new StringBuilder();
        ElmTransport t = new ElmTransport() {
            @Override public boolean isSimulated() { return true; }
            @Override public String kind() { return "teste"; }
            @Override public void open() { }
            @Override public void close() { }
            @Override protected void writeRaw(byte[] d) { sent.append(new String(d, java.nio.charset.StandardCharsets.US_ASCII)); }
            @Override protected byte[] readRaw(long ms) { return new byte[0]; }
        };
        try { t.sendLine("ATST19"); fail("chave desligada"); } catch (ObdException.Blocked expected) { }
        t.setFastTiming(true);
        t.sendLine("ATST19");
        try { t.sendLine("ATST01"); fail("fora da lista"); } catch (ObdException.Blocked expected) { }
        assertEquals("ATST19\r", sent.toString());
    }
}
