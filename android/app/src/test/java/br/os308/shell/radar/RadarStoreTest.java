package br.os308.shell.radar;

import static org.junit.Assert.*;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** C22: leitura da base de radares do cartão. Dados FICTÍCIOS (SIMULADO): nenhuma base real entra no repositório. */
public class RadarStoreTest {
    private static final String H = "lat,lng,kind,limit_kmh,source,active,end_lat,end_lng,direction_deg\n";
    private static final Charset UTF8 = Charset.forName("UTF-8");
    /** 2026-12-19 00:00 UTC. */
    private static final long NOW = 20806L * 86400000L;
    private File tmp;

    @Before public void setUp() throws Exception {
        tmp = File.createTempFile("radarstore", "");
        assertTrue(tmp.delete());
        assertTrue(tmp.mkdirs());
    }

    @After public void tearDown() {
        deleteTree(tmp);
    }

    private static void deleteTree(File f) {
        File[] k = f.listFiles();
        if (k != null) for (File c : k) deleteTree(c);
        f.delete();
    }

    private static void write(File f, String text) throws Exception {
        f.getParentFile().mkdirs();
        FileOutputStream o = new FileOutputStream(f);
        try { o.write(text.getBytes(UTF8)); } finally { o.close(); }
    }

    private static final String CSV = H + "-15.000100,-47.000100,FIXED,60,SIMULADO,1,,,90\n-15.000200,-47.000200,FIXED,,SIMULADO,1,,,\n";

    private File pack(String sub, String csv, String baseDate, String sha, String count) throws Exception {
        File d = new File(tmp, sub);
        write(new File(d, "radares.csv"), csv);
        write(new File(d, "radares.meta"), "format=1\nbase_date=" + baseDate + "\ngenerated=2026-12-19\norigin_commit=abc123\ncount=" + count
                + "\nsha256=" + sha + "\nstates=XX\nlicense=ODbL-1.0\n");
        return d;
    }

    private File okPack(String sub, String baseDate) throws Exception {
        return pack(sub, CSV, baseDate, RadarStore.sha256(CSV.getBytes(UTF8)), "2");
    }

    @Test public void sha256ConhecidoDeAbc() throws Exception {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", RadarStore.sha256("abc".getBytes(UTF8)));
    }

    @Test public void arquivoAusenteAFuncaoSomeSemErro() {
        RadarStore.Base b = RadarStore.load(new File(tmp, "naoexiste"), NOW);
        assertEquals(RadarStore.Status.ABSENT, b.status);
        assertFalse(b.usable());
        assertEquals("", RadarStore.statusLine(b));
        assertEquals(RadarStore.Status.ABSENT, RadarStore.loadFirst(new ArrayList<File>(), NOW).status);
    }

    @Test public void baseBoaCarregaComDataEQuantidade() throws Exception {
        RadarStore.Base b = RadarStore.load(okPack("a", "2026-12-13"), NOW);
        assertEquals(RadarStore.Status.OK, b.status);
        assertTrue(b.usable());
        assertEquals(2, b.count);
        assertEquals(6, b.ageDays);
        assertFalse(b.stale());
        assertEquals("abc123", b.originCommit);
        assertEquals(1, b.index.near(-15.0001, -47.0001).size() > 0 ? 1 : 0);
        String l = RadarStore.statusLine(b);
        assertTrue(l, l.contains("13/12/2026") && l.contains("2 radares") && l.contains("Pardal") && l.contains("ODbL"));
        assertFalse(l, l.contains("ATENÇÃO"));
    }

    @Test public void hashErradoERecusado() throws Exception {
        File d = pack("h", CSV, "2026-12-13", RadarStore.sha256("outra coisa".getBytes(UTF8)), "2");
        RadarStore.Base b = RadarStore.load(d, NOW);
        assertEquals(RadarStore.Status.HASH_MISMATCH, b.status);
        assertNull(b.index);
        assertFalse(b.usable());
        assertTrue(RadarStore.statusLine(b).contains("recusada"));
    }

    @Test public void arquivoAdulteradoDepoisDaMetaERecusado() throws Exception {
        File d = okPack("adult", "2026-12-13");
        write(new File(d, "radares.csv"), CSV + "-15.5,-47.5,FIXED,60,SIMULADO,1,,,\n");
        assertEquals(RadarStore.Status.HASH_MISMATCH, RadarStore.load(d, NOW).status);
    }

    @Test public void semMetaOuMetaIncompletaOuQuantidadeErrada() throws Exception {
        File semMeta = new File(tmp, "sm");
        write(new File(semMeta, "radares.csv"), CSV);
        assertEquals(RadarStore.Status.INVALID, RadarStore.load(semMeta, NOW).status);
        assertEquals(RadarStore.Status.INVALID, RadarStore.load(pack("d", CSV, "13/12/2026", RadarStore.sha256(CSV.getBytes(UTF8)), "2"), NOW).status);
        assertEquals(RadarStore.Status.INVALID, RadarStore.load(pack("s", CSV, "2026-12-13", "123", "2"), NOW).status);
        assertEquals(RadarStore.Status.INVALID, RadarStore.load(pack("q", CSV, "2026-12-13", RadarStore.sha256(CSV.getBytes(UTF8)), "9"), NOW).status);
        String vazio = H;
        assertEquals(RadarStore.Status.INVALID, RadarStore.load(pack("v", vazio, "2026-12-13", RadarStore.sha256(vazio.getBytes(UTF8)), "0"), NOW).status);
    }

    @Test public void cabecalhoDiferenteComHashCertoEInvalido() throws Exception {
        String ruim = "a,b\n1,2\n";
        assertEquals(RadarStore.Status.INVALID, RadarStore.load(pack("c", ruim, "2026-12-13", RadarStore.sha256(ruim.getBytes(UTF8)), "1"), NOW).status);
    }

    @Test public void baseComMaisDe180DiasAvisa() throws Exception {
        assertFalse(RadarStore.load(okPack("e180", "2026-06-22"), NOW).stale());   // 180 dias: ainda vale
        RadarStore.Base b = RadarStore.load(okPack("e181", "2026-06-21"), NOW);    // 181 dias
        assertEquals(181, b.ageDays);
        assertTrue(b.stale());
        assertTrue(RadarStore.statusLine(b).startsWith("ATENÇÃO: base com 181 dias"));
        assertEquals(0, RadarStore.load(okPack("fut", "2027-01-01"), NOW).ageDays);   // relógio atrás da data da base: nunca negativo
    }

    @Test public void diasDesdeEpoca() {
        assertEquals(0, RadarStore.daysFromIso("1970-01-01"));
        assertEquals(11017, RadarStore.daysFromIso("2000-03-01"));
        assertEquals(20806, RadarStore.daysFromIso("2026-12-19"));
        assertEquals(Long.MIN_VALUE, RadarStore.daysFromIso("2026-13-01"));
        assertEquals(Long.MIN_VALUE, RadarStore.daysFromIso("19/12/2026"));
        assertEquals(Long.MIN_VALUE, RadarStore.daysFromIso(null));
    }

    @Test public void volumeRecusadoNaoEscondeVolumeBom() throws Exception {
        File ruim = pack("v1", CSV, "2026-12-13", "00", "2");
        File bom = okPack("v2", "2026-12-13");
        assertEquals(RadarStore.Status.OK, RadarStore.loadFirst(Arrays.asList(ruim, bom), NOW).status);
        assertEquals(RadarStore.Status.INVALID, RadarStore.loadFirst(Arrays.asList(new File(tmp, "nada"), ruim), NOW).status);
    }

    @Test public void pastasCandidatasPulamEmulatedESelf() {
        List<File> d = RadarStore.candidateDirs(new File("/sdcard"), new File[] {new File("/storage/emulated"), new File("/storage/self"), new File("/storage/ABCD-1234")});
        assertEquals(2, d.size());
        assertEquals(new File("/sdcard", "308os/radares"), d.get(0));
        assertEquals(new File("/storage/ABCD-1234", "308os/radares"), d.get(1));
        assertEquals(0, RadarStore.candidateDirs(null, null).size());
    }

    @Test public void cargaDeBaseDoTamanhoDoParanaEmMenosDe1s() throws Exception {
        StringBuilder sb = new StringBuilder(H);
        for (int i = 0; i < 1600; i++) sb.append(String.format(java.util.Locale.ROOT, "%.6f,%.6f,FIXED,60,SIMULADO,1,,,\n", -26.0 + i * 0.001, -49.0 + (i % 40) * 0.01));
        String big = sb.toString();
        File d = pack("pr", big, "2026-12-13", RadarStore.sha256(big.getBytes(UTF8)), "1600");
        long t0 = System.nanoTime();
        RadarStore.Base b = RadarStore.load(d, NOW);
        long ms = (System.nanoTime() - t0) / 1000000L;
        assertEquals(RadarStore.Status.OK, b.status);
        assertEquals(1600, b.count);
        assertTrue("carga " + ms + " ms (limite 1000; medido na JVM do PC, NAO na central)", ms < 1000);
    }

    @Test public void loadAsyncEntregaForaDaThreadDeQuemChama() throws Exception {
        final AtomicReference<RadarStore.Base> got = new AtomicReference<>();
        final AtomicReference<Thread> where = new AtomicReference<>();
        final CountDownLatch l = new CountDownLatch(1);
        RadarStore.loadAsync(Arrays.asList(okPack("as", "2026-12-13")), new RadarStore.Callback() {
            @Override public void onLoaded(RadarStore.Base b) { got.set(b); where.set(Thread.currentThread()); l.countDown(); }
        });
        assertTrue(l.await(5, TimeUnit.SECONDS));
        assertNotSame(Thread.currentThread(), where.get());
        assertEquals(RadarStore.Status.OK, got.get().status);
    }
}
