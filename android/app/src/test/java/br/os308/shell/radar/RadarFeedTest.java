package br.os308.shell.radar;

import static org.junit.Assert.*;

import java.io.File;
import java.io.PrintWriter;
import java.security.MessageDigest;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** C23: parte pura do aviso de radar. Base SIMULADA (um ponto fictício gerado no teste; nada da base Pardal real). */
public class RadarFeedTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private static final String H = "lat,lng,kind,limit_kmh,source,active,end_lat,end_lng,direction_deg\n";
    private static double south(double m) { return -25.4 - Math.toDegrees(m / 6371000); }

    /** SIMULADO: radar fictício de 60 km/h em (-25.40,-49.20), sentido norte; sha256 e meta corretos. */
    private RadarStore.Base base(String row) throws Exception {
        String csv = H + row + "\n";
        File dir = tmp.newFolder();
        try (PrintWriter w = new PrintWriter(new File(dir, RadarStore.CSV), "UTF-8")) { w.print(csv); }
        StringBuilder hex = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(csv.getBytes("UTF-8"))) hex.append(String.format("%02x", b));
        try (PrintWriter w = new PrintWriter(new File(dir, RadarStore.META), "UTF-8")) {
            w.print("sha256=" + hex + "\nbase_date=2026-12-13\ncount=1\norigin_commit=SIMULADO\n");
        }
        return RadarStore.load(dir, System.currentTimeMillis());
    }

    @Test public void ligadoComBaseAvisaComLimiteEDistancia() throws Exception {
        RadarStore.Base b = base("-25.400000,-49.200000,FIXED,60,SIMULADO,1,,,0");
        assertTrue(b.usable());
        RadarAlertPolicy.Alert a = new RadarFeed().onFix(true, b, south(190), -49.2, 0, 55, 5, 500);
        assertEquals(RadarAlertPolicy.Level.INFO, a.level);
        assertTrue(a.beep);
        assertEquals("Radar 60 km/h \u00B7 190 m", RadarFeed.chipText(a));
    }

    @Test public void acimaDoLimiteReduzComUmBipeAMais() throws Exception {
        RadarStore.Base b = base("-25.400000,-49.200000,FIXED,60,SIMULADO,1,,,0");
        RadarFeed f = new RadarFeed();
        assertTrue(f.onFix(true, b, south(195), -49.2, 0, 55, 5, 0).beep);
        RadarAlertPolicy.Alert s = f.onFix(true, b, south(150), -49.2, 0, 75, 5, 0);
        assertEquals(RadarAlertPolicy.Level.SLOW_DOWN, s.level);
        assertTrue(s.beep);
        assertFalse(f.onFix(true, b, south(120), -49.2, 0, 76, 5, 0).beep);
        assertTrue(RadarFeed.chipText(s).startsWith("REDUZA"));
    }

    @Test public void chaveDesligadaNaoAvisaNada() throws Exception {
        RadarStore.Base b = base("-25.400000,-49.200000,FIXED,60,SIMULADO,1,,,0");
        RadarAlertPolicy.Alert a = new RadarFeed().onFix(false, b, south(150), -49.2, 0, 70, 5, 0);
        assertEquals(RadarAlertPolicy.Level.NONE, a.level);
        assertFalse(a.beep);
        assertEquals("", RadarFeed.chipText(a));
    }

    @Test public void semBaseOuBaseRecusadaNaoAvisaNada() throws Exception {
        RadarFeed f = new RadarFeed();
        assertEquals(RadarAlertPolicy.Level.NONE, f.onFix(true, null, south(150), -49.2, 0, 70, 5, 0).level);
        RadarStore.Base absent = RadarStore.load(tmp.newFolder(), 0);   // pasta sem radares.csv
        assertFalse(absent.usable());
        assertEquals(RadarAlertPolicy.Level.NONE, f.onFix(true, absent, south(150), -49.2, 0, 70, 5, 0).level);
    }

    @Test public void fixVelhoOuSemIdadeOuSemRumoOuDevagarFicaEmSilencio() throws Exception {
        RadarStore.Base b = base("-25.400000,-49.200000,FIXED,60,SIMULADO,1,,,0");
        assertEquals(RadarAlertPolicy.Level.NONE, new RadarFeed().onFix(true, b, south(150), -49.2, 0, 70, 5, 3500).level);
        assertEquals(RadarAlertPolicy.Level.NONE, new RadarFeed().onFix(true, b, south(150), -49.2, 0, 70, 5, -1).level);
        assertEquals(RadarAlertPolicy.Level.NONE, new RadarFeed().onFix(true, b, south(150), -49.2, -1, 70, 5, 0).level);
        assertEquals(RadarAlertPolicy.Level.NONE, new RadarFeed().onFix(true, b, south(150), -49.2, 0, Double.NaN, 5, 0).level);
        assertEquals(RadarAlertPolicy.Level.NONE, new RadarFeed().onFix(true, b, south(150), -49.2, 0, 12, 5, 0).level);
        assertEquals(RadarAlertPolicy.Level.NONE, new RadarFeed().onFix(true, b, south(150), -49.2, 0, 70, 120, 0).level);
    }

    @Test public void limiteDesconhecidoNuncaAcusaExcessoNemEscreveLimite() throws Exception {
        RadarStore.Base b = base("-25.400000,-49.200000,FIXED,,OSM,1,,,0");
        RadarAlertPolicy.Alert a = new RadarFeed().onFix(true, b, south(250), -49.2, 0, 150, 5, 0);
        assertEquals(RadarAlertPolicy.Level.INFO, a.level);
        assertEquals("Radar \u00B7 250 m", RadarFeed.chipText(a));
    }

    @Test public void expirarZeraEPermiteBipeNoProximoRadar() throws Exception {
        RadarStore.Base b = base("-25.400000,-49.200000,FIXED,60,SIMULADO,1,,,0");
        RadarFeed f = new RadarFeed();
        assertTrue(f.onFix(true, b, south(190), -49.2, 0, 55, 5, 0).beep);
        assertEquals(RadarAlertPolicy.Level.NONE, f.expire().level);
        assertTrue(f.onFix(true, b, south(190), -49.2, 0, 55, 5, 0).beep);
    }

    @Test public void gpsSoComFuncaoLigadaBaseVisivelECarroNaoParado() {
        assertFalse(RadarFeed.gpsWanted(false, true, true, 80f));
        assertFalse(RadarFeed.gpsWanted(true, false, true, 80f));
        assertFalse(RadarFeed.gpsWanted(true, true, false, 80f));
        assertFalse("parado confirmado pelo CAN", RadarFeed.gpsWanted(true, true, true, 0f));
        assertFalse(RadarFeed.gpsWanted(true, true, true, 3f));
        assertTrue(RadarFeed.gpsWanted(true, true, true, 40f));
        assertTrue("velocidade desconhecida nao prova parada", RadarFeed.gpsWanted(true, true, true, null));
    }

    @Test public void textoDeUmaLinhaDistanciaLegivel() {
        assertEquals("30 m", RadarFeed.distanceText(31));
        assertEquals("350 m", RadarFeed.distanceText(347));
        assertEquals("1,2 km", RadarFeed.distanceText(1234));
        assertEquals("Radar m\u00F3vel", RadarFeed.kindLabel("MOBILE"));
        assertEquals("Radar", RadarFeed.kindLabel("QUALQUER"));
        assertEquals("", RadarFeed.chipText(RadarAlertPolicy.NONE));
        assertEquals("", RadarFeed.chipText(null));
    }
}
