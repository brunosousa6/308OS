package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.Test;

/** P2-10: backup por campos (parte pura), esquema vc27 e regras do repositório em memória. SQLite real: androidTest/API 25. */
public class TripBackupTest {
    private static final String OK = "aa=prepared;hold=on;session=ended;usb=released;audio=released;ms=410;obd=released;"
            + "trip_backup=ok;trip_integrity=ok;trip_queue=drained;trip_coherent=true;trip_sha256=ab";

    @Test public void camposEmQualquerOrdemConfirmam() {
        assertTrue(TripBackup.confirmed(TripBackup.parse(OK)));
        String[] p = OK.split(";");
        java.util.List<String> l = Arrays.asList(p);
        java.util.Collections.reverse(l);
        assertTrue("ordem inversa também confirma", TripBackup.confirmed(TripBackup.parse(String.join(";", l))));
        assertTrue("invólucro do am broadcast", TripBackup.confirmed(
                TripBackup.parse("Broadcast completed: result=0, data=\"" + OK + "\"")));
    }

    @Test public void pendenteTimeoutEAusenteNaoConfirmam() {
        assertFalse(TripBackup.confirmed(TripBackup.parse(OK.replace("trip_backup=ok", "trip_backup=timeout"))));
        assertFalse(TripBackup.confirmed(TripBackup.parse(OK.replace("usb=released", "usb=pending"))));
        assertFalse(TripBackup.confirmed(TripBackup.parse(OK.replace("obd=released", "obd=timeout(liberando)"))));
        assertFalse(TripBackup.confirmed(TripBackup.parse(OK.replace(";trip_queue=drained", ""))));
        assertFalse(TripBackup.confirmed(TripBackup.parse(OK.replace("trip_coherent=true", "trip_coherent=false"))));
        assertFalse(TripBackup.confirmed(TripBackup.parse(null)));
        assertTrue(TripBackup.missing(TripBackup.parse("aa=timeout")).contains("aa=timeout"));
        // substring enganosa: "prepared" dentro de outro campo não vale
        assertFalse(TripBackup.confirmed(TripBackup.parse("note=aa=prepared;usb=released")));
    }

    @Test public void primeiraOcorrenciaVenceSemSobrescrita() {
        Map<String, String> m = TripBackup.parse("aa=timeout;aa=prepared");
        assertEquals("timeout", m.get("aa"));
    }

    @Test public void manifestoEHashRoundTrip() throws Exception {
        File d = Files.createTempDirectory("a4").toFile();
        File src = new File(d, "s.db");
        Files.write(src.toPath(), "conteudo".getBytes(StandardCharsets.UTF_8));
        File dst = new File(d, "d.db");
        TripBackup.copyDurable(src, dst);
        assertEquals(TripBackup.sha256(src), TripBackup.sha256(dst));
        assertFalse(new File(d, "d.db.part").exists());
        TripBackup.copyDurable(src, dst);   // sobrescreve sem erro
        Map<String, String> f = new LinkedHashMap<>();
        f.put("trip_sha256", TripBackup.sha256(dst));
        f.put("x", "a;b=c\nd");
        File mf = new File(d, "m");
        TripBackup.writeText(mf, TripBackup.manifest(f));
        String txt = new String(Files.readAllBytes(mf.toPath()), StandardCharsets.UTF_8);
        assertTrue(txt.contains("trip_sha256=" + TripBackup.sha256(dst) + "\n"));
        assertFalse("separadores neutralizados", txt.contains("a;b"));
    }

    @Test public void hashDeIdsDependeDosIdsNaoDaOrdem() {
        assertEquals(TripBackup.idsHash(Arrays.asList("b", "a")), TripBackup.idsHash(Arrays.asList("a", "b")));
        assertFalse(TripBackup.idsHash(Arrays.asList("a", "b")).equals(TripBackup.idsHash(Arrays.asList("a", "c"))));
    }

    @Test public void ddlV1CorrespondeAoBancoDaVc27() throws Exception {
        File f = new File("src/androidTest/assets/vc27_schema.sql");
        assertTrue("fixture ausente: " + f.getAbsolutePath(), f.isFile());
        String[] l = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).split("\n");
        assertEquals("DDL de trips da vc27 == DDL_TRIPS_V1 (base do ensaio de retorno)", l[0].trim(), TripDbSchema.DDL_TRIPS_V1);
        assertEquals(l[1].trim(), TripDbSchema.DDL_SEGS);
        assertEquals(l[2].trim(), TripDbSchema.DDL_INDEX);
    }

    @Test public void fechamentoNaoEhReabertoPorCheckpointAntigoNaMemoria() {
        MemoryTripRepository r = new MemoryTripRepository();
        MyTrip t = new MyTrip();
        t.id = "x"; t.startMs = 1; t.closed = false; t.checkpointMs = 10;
        assertTrue(r.commit(t, null));
        MyTrip c = t.copy(); c.closed = true; c.endMs = 20; c.reason = MyTrip.CloseReason.IGNITION;
        assertTrue(r.commit(c, null));
        MyTrip old = t.copy(); old.checkpointMs = 15;   // checkpoint atrasado chegando depois do fechamento
        assertTrue(r.commit(old, null));
        assertTrue(r.get("x").closed);
        assertEquals(20, r.get("x").endMs);
        assertEquals(1, r.listClosed().size());
        assertTrue(r.listOpen().isEmpty());
    }

    @Test public void erroDeLeituraNaoEhHistoricoVazioNaMemoria() {
        MemoryTripRepository r = new MemoryTripRepository();
        assertNull(r.readError());
        r.failReads = true;
        assertTrue(r.listClosed().isEmpty());
        assertNotNull("lista vazia + readError != null = ilegível, não 'sem viagens'", r.readError());
        r.failWrites = true;
        assertFalse(r.commit(new MyTrip(), null));
        assertNotNull(r.writeError());
        assertFalse(r.healthy());
    }
}
