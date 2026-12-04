package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import org.junit.Test;

/** Migração única 1600 (botão "1.6" genérico) -> 1587 (perfil do veículo). */
public class EngineMigrationTest {
    @Test public void sessentaECemViraMilQuinhentosEOitentaESete() {
        MapStore s = new MapStore();
        s.putInt(BoardFeed.KEY_ENGINE_CC, 1600);
        assertTrue(BoardFeed.migrateEngineCc(s));
        assertEquals(1587, s.getInt(BoardFeed.KEY_ENGINE_CC, -1));
        assertTrue(s.getBool(BoardFeed.KEY_MIGR_CC_1587, false));
    }

    @Test public void soUmaVez() {
        MapStore s = new MapStore();
        s.putInt(BoardFeed.KEY_ENGINE_CC, 1600);
        BoardFeed.migrateEngineCc(s);
        s.putInt(BoardFeed.KEY_ENGINE_CC, 1600);      // gravado de novo depois (ex.: importação): não converte outra vez
        assertFalse(BoardFeed.migrateEngineCc(s));
        assertEquals(1600, s.getInt(BoardFeed.KEY_ENGINE_CC, -1));
    }

    @Test public void duasMilEPersonalizadosFicamIntactos() {
        for (int cc : new int[] {2000, 1998, 1587, 1400, 0}) {
            MapStore s = new MapStore();
            s.putInt(BoardFeed.KEY_ENGINE_CC, cc);
            assertFalse("cc=" + cc, BoardFeed.migrateEngineCc(s));
            assertEquals(cc, s.getInt(BoardFeed.KEY_ENGINE_CC, -1));
            assertTrue(s.getBool(BoardFeed.KEY_MIGR_CC_1587, false));   // marcador gravado mesmo sem conversão
        }
    }

    @Test public void semValorSalvoNaoGravaCilindradaEOPadraoEOdoPerfil() {
        MapStore s = new MapStore();
        assertFalse(BoardFeed.migrateEngineCc(s));
        assertFalse(s.m.containsKey(BoardFeed.KEY_ENGINE_CC));
        assertEquals(1.587, BoardFeed.displacementL(s), 1e-9);
    }

    @Test public void fatorDaVeInvalidoVoltaAUm() {
        MapStore s = new MapStore();
        assertEquals(1.0, BoardFeed.veFactor(s), 0);
        s.putString(BoardFeed.KEY_VE_FACTOR, "1.123");
        assertEquals(1.123, BoardFeed.veFactor(s), 1e-9);
        for (String bad : new String[] {"abc", "9", "0.1", "NaN", ""}) {
            s.putString(BoardFeed.KEY_VE_FACTOR, bad);
            assertEquals(bad, 1.0, BoardFeed.veFactor(s), 0);
        }
    }
}
