package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.vehicle.BtPreflight;

/**
 * Checagens antes do connect() RFCOMM. Na K2001N o Bluetooth real é a pilha GOC (gocsdk_xr829) e o framework
 * encaminha o RFCOMM para ela (TouchScan conectou em 2026-12-01), mas isEnabled()/getBondState() vêm de uma camada
 * que pode discordar: só "sem adaptador" bloqueia; o resto vira aviso e o connect() é tentado.
 */
public class BtPreflightTest {

    @Test
    public void noAdapterIsFatal() {
        BtPreflight.Result r = BtPreflight.evaluate(false, false, false, false);
        assertEquals("este aparelho nao tem Bluetooth", r.fatal);
    }

    @Test
    public void allGoodHasNoWarnings() {
        BtPreflight.Result r = BtPreflight.evaluate(true, true, true, true);
        assertNull(r.fatal);
        assertTrue(r.warnings.isEmpty());
        assertEquals("", r.summary());
    }

    @Test
    public void disabledAdapterOnlyWarnsAndStillTries() {
        BtPreflight.Result r = BtPreflight.evaluate(true, false, true, true);
        assertNull(r.fatal);
        assertEquals(1, r.warnings.size());
        assertTrue(r.warnings.get(0).contains("desligado"));
    }

    @Test
    public void bondStateDisagreeingWithBondedListOnlyWarns() {
        // getBondedDevices() lista o aparelho (veio da GOC), getBondState() diz que não: não bloquear
        BtPreflight.Result r = BtPreflight.evaluate(true, true, false, true);
        assertNull(r.fatal);
        assertEquals(1, r.warnings.size());
        assertTrue(r.warnings.get(0).contains("getBondState"));
    }

    @Test
    public void notBondedAnywhereWarnsWithPairingHint() {
        BtPreflight.Result r = BtPreflight.evaluate(true, true, false, false);
        assertNull(r.fatal);
        assertTrue(r.summary().contains("parear"));
    }

    @Test
    public void summaryJoinsWarnings() {
        BtPreflight.Result r = BtPreflight.evaluate(true, false, false, false);
        assertFalse(r.warnings.isEmpty());
        assertTrue(r.summary().startsWith("avisos: "));
        assertTrue(r.summary().contains("; "));
    }
}
