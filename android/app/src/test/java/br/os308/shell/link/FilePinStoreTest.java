package br.os308.shell.link;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.FileOutputStream;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** C12: arquivos privados da ponte (identidade, pino, nome). Sem rede. */
public class FilePinStoreTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private static final String PHONE = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";

    @Test public void identidadeNasceUmaVezEVoltaIgualDoDisco() throws Exception {
        File dir = new File(tmp.getRoot(), "link");
        FilePinStore a = new FilePinStore(dir);
        LinkIdentity first = a.identity(System.currentTimeMillis());
        assertTrue(first.deviceId.matches("[0-9a-f]{32}"));
        assertSame("em memória, a mesma", first, a.identity(System.currentTimeMillis()));
        LinkIdentity again = new FilePinStore(dir).identity(System.currentTimeMillis());   // outro processo: lê do disco
        assertEquals(first.deviceId, again.deviceId);
        assertArrayEquals(first.certificate.getEncoded(), again.certificate.getEncoded());
        assertArrayEquals(first.key.getEncoded(), again.key.getEncoded());
        File[] left = dir.listFiles();
        for (File f : left) assertFalse("sem sobra de arquivo temporário", f.getName().endsWith(".tmp"));
    }

    @Test public void relogioInvalidoNaoCriaNada() throws Exception {
        File dir = new File(tmp.getRoot(), "link");
        FilePinStore s = new FilePinStore(dir);
        try {
            s.identity(1_262_304_000_000L);   // 2010: a central pode ligar assim
            org.junit.Assert.fail("devia recusar");
        } catch (IllegalStateException esperado) { /* ok */ }
        String[] names = dir.list();
        assertTrue("nenhum arquivo de chave", names == null || names.length == 0);
        assertEquals(LinkFailure.RELOGIO, LinkFailure.of(new IllegalStateException("relógio da central sem hora válida")));
    }

    @Test public void arquivoDeIdentidadeCorrompidoGeraOutraEApagaOPar() throws Exception {
        File dir = new File(tmp.getRoot(), "link");
        FilePinStore a = new FilePinStore(dir);
        LinkIdentity first = a.identity(System.currentTimeMillis());
        a.pin(PHONE, new byte[] {1, 2, 3});
        try (FileOutputStream o = new FileOutputStream(new File(dir, "key.pk8"))) { o.write(new byte[] {9, 9, 9}); }
        LinkIdentity second = new FilePinStore(dir).identity(System.currentTimeMillis());
        assertFalse("outra identidade", first.deviceId.equals(second.deviceId));
        assertFalse("o par antigo não vale mais", new FilePinStore(dir).hasPaired());
    }

    @Test public void pinoGravaLeEEsquece() {
        FilePinStore s = new FilePinStore(new File(tmp.getRoot(), "link"));
        assertNull(s.pinned(PHONE));
        assertFalse(s.hasPaired());
        s.pin(PHONE, new byte[] {1, 2, 3, 4});
        assertArrayEquals(new byte[] {1, 2, 3, 4}, s.pinned(PHONE));
        assertTrue(s.hasPaired());
        s.pin(PHONE, new byte[] {5, 6});
        assertArrayEquals("regravar substitui", new byte[] {5, 6}, s.pinned(PHONE));
        s.forget(PHONE);
        assertNull(s.pinned(PHONE));
        assertFalse(s.hasPaired());
    }

    @Test public void idDeCelularMalFormadoNuncaViraCaminho() {
        FilePinStore s = new FilePinStore(new File(tmp.getRoot(), "link"));
        s.pin("../fora", new byte[] {1});
        s.pin("a/b", new byte[] {1});
        s.pin("", new byte[] {1});
        assertNull(s.pinned("../fora"));
        assertFalse(s.hasPaired());
        assertFalse(new File(tmp.getRoot(), "fora.der").exists());
    }

    @Test public void esquecerTudoApagaPinosENomeMasFicaComAIdentidade() throws Exception {
        File dir = new File(tmp.getRoot(), "link");
        FilePinStore s = new FilePinStore(dir);
        String id = s.identity(System.currentTimeMillis()).deviceId;
        s.pin(PHONE, new byte[] {1});
        s.pin("cccccccccccccccccccccccccccccccc", new byte[] {2});
        s.setPhoneName("Celular SIM");
        assertEquals("Celular SIM", s.phoneName());
        s.forgetAll();
        assertFalse(s.hasPaired());
        assertEquals("", s.phoneName());
        assertEquals("a identidade da central fica", id, new FilePinStore(dir).identity(System.currentTimeMillis()).deviceId);
    }
}
