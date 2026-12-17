package br.os308.shell.radar;

import static br.os308.shell.radar.RadarAlertPolicy.Level.*;
import static org.junit.Assert.*;

import java.io.StringReader;

import org.junit.Test;

public class RadarAlertPolicyTest {
    private static final String H = "lat,lng,kind,limit_kmh,source,active,end_lat,end_lng,direction_deg\n";
    /** Radar 60 km/h em (-25.40,-49.20) para quem vai ao norte; carro a m metros ao sul. */
    private static RadarIndex idx(String dir) throws Exception { return RadarIndex.read(new StringReader(H + "-25.400000,-49.200000,FIXED,60,DNIT,1,,," + dir + "\n")); }
    private static double south(double m) { return -25.4 - Math.toDegrees(m / 6371000); }

    @Test public void avisaUmaVezEPioraSoUmaVez() throws Exception {
        RadarIndex x = idx("0");
        RadarAlertPolicy p = new RadarAlertPolicy();
        assertEquals(NONE, p.update(x, south(900), -49.2, 0, 55, 5).level);
        RadarAlertPolicy.Alert a = p.update(x, south(190), -49.2, 0, 55, 5);
        assertEquals(INFO, a.level); assertTrue(a.beep); assertEquals(190, a.meters, 2);
        assertFalse(p.update(x, south(170), -49.2, 0, 55, 5).beep);
        assertTrue(p.update(x, south(150), -49.2, 0, 70, 5).beep);
        assertFalse("oscilar no limite não repete o bip", p.update(x, south(120), -49.2, 0, 58, 5).beep || p.update(x, south(100), -49.2, 0, 62, 5).beep);
        assertEquals("depois de passar, some", NONE, p.update(x, south(-60), -49.2, 0, 55, 5).level);
    }

    @Test public void ignoraSentidoContrarioRuaLateralESemGps() throws Exception {
        assertEquals(NONE, new RadarAlertPolicy().update(idx("180"), south(150), -49.2, 0, 70, 5).level);
        assertEquals(NONE, new RadarAlertPolicy().update(idx(""), south(150), -49.2, 90, 70, 5).level);
        assertEquals(NONE, new RadarAlertPolicy().update(idx(""), south(150), -49.2, -1, 70, 5).level);
        assertEquals(NONE, new RadarAlertPolicy().update(idx(""), south(150), -49.2, 0, 70, 90).level);
        assertEquals(NONE, new RadarAlertPolicy().update(idx(""), south(150), -49.2, 0, 10, 5).level);
    }

    @Test public void limiteDesconhecidoNuncaAcusaExcesso() throws Exception {
        RadarIndex x = RadarIndex.read(new StringReader(H + "-25.400000,-49.200000,FIXED,,OSM,1,,,\nlixo\n-25.4,-49.2,FIXED,60,OSM,0,,,\n99,0,FIXED,60,OSM,1,,,\n"));
        assertEquals(1, x.size()); assertEquals(2, x.rejected());
        assertEquals(INFO, new RadarAlertPolicy().update(x, south(150), -49.2, 0, 200, 5).level);
    }

    @Test(expected = java.io.IOException.class) public void cabecalhoDiferenteERecusado() throws Exception { RadarIndex.read(new StringReader("a,b\n")); }
}
