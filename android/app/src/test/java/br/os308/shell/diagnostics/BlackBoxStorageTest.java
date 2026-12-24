package br.os308.shell.diagnostics;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class BlackBoxStorageTest {
    private static final int MIB = 1024 * 1024;

    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    @Test public void removeSegmentosMaisAntigosAoPassarDeDezMiB() throws Exception {
        File root = temporary.newFolder();
        File normal = new File(root, "normal");
        BlackBoxStorage storage = new BlackBoxStorage(root);
        String segment = jsonlOfSize(MIB);
        for (int i = 0; i < 10; i++) assertTrue(storage.writeNormalSegment(segment));

        assertEquals(10L * MIB, bytesIn(normal));
        assertTrue(new File(normal, "seg-1.jsonl").isFile());
        storage = new BlackBoxStorage(root);
        assertTrue(storage.recoverOnBoot());
        assertTrue(storage.writeNormalSegment(segment));

        assertEquals(10L * MIB, bytesIn(normal));
        assertFalse(new File(normal, "seg-1.jsonl").exists());
        assertTrue(new File(normal, "seg-2.jsonl").isFile());
        assertTrue(new File(normal, "seg-11.jsonl").isFile());
        assertEquals(10, children(normal).length);
    }

    @Test public void removeIncidenteInteiroAoPassarDeTrintaMiB() throws Exception {
        File root = temporary.newFolder();
        File incidents = new File(root, "incidents");
        BlackBoxStorage storage = new BlackBoxStorage(root);
        String window = jsonlOfSize(5 * MIB);
        assertTrue(storage.writeIncident("z-primeiro", window, window));
        assertTrue(storage.writeIncident("a-segundo", window, window));
        assertTrue(storage.writeIncident("terceiro", window, window));

        assertFalse(new File(incidents, "z-primeiro").exists());
        assertEquals(2, children(incidents).length);
        assertTrue(bytesIn(incidents) > 20L * MIB);
        assertTrue(bytesIn(incidents) <= 30L * MIB);
        assertTrue(new File(incidents, "a-segundo/meta.json").isFile());
        assertTrue(new File(incidents, "terceiro/meta.json").isFile());
    }

    @Test public void decimoPrimeiroIncidenteRemoveOPrimeiroMesmoAposBoot() throws Exception {
        File root = temporary.newFolder();
        BlackBoxStorage storage = new BlackBoxStorage(root);
        for (int i = 1; i <= 10; i++) assertTrue(storage.writeIncident("caso-" + i, "{}", "{}"));

        storage = new BlackBoxStorage(root);
        assertTrue(storage.recoverOnBoot());
        assertTrue(storage.writeIncident("caso-11", "{}", "{}"));
        File incidents = new File(root, "incidents");
        assertEquals(10, children(incidents).length);
        assertFalse(new File(incidents, "caso-1").exists());
        assertTrue(new File(incidents, "caso-2/meta.json").isFile());
        assertTrue(new File(incidents, "caso-11/meta.json").isFile());
    }

    @Test public void quatroThreadsGravamQuinhentosSegmentosCadaSemPerda() throws Exception {
        File root = temporary.newFolder();
        BlackBoxStorage storage = new BlackBoxStorage(root);
        ExecutorService pool = Executors.newFixedThreadPool(4);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> tasks = new ArrayList<Future<?>>();
        try {
            for (int i = 0; i < 4; i++) {
                final int thread = i;
                tasks.add(pool.submit(() -> {
                    start.await();
                    for (int event = 0; event < 500; event++) {
                        assertTrue(storage.writeNormalSegment(event(thread, event)));
                    }
                    return null;
                }));
            }
            start.countDown();
            // 2000 fsync: com o disco do PC ocupado são ~58 ms cada (medido em 24/12/2026). O teste cobra perda, não velocidade.
            for (Future<?> task : tasks) task.get(300, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(45, TimeUnit.SECONDS));
        }

        assertEquals(0, storage.failureCount());
        assertTrue(new BlackBoxStorage(root).recoverOnBoot());
        File[] files = children(new File(root, "normal"));
        assertEquals(2000, files.length);
        Set<String> expected = new HashSet<String>();
        for (int thread = 0; thread < 4; thread++) {
            for (int event = 0; event < 500; event++) expected.add(event(thread, event) + "\n");
        }
        for (File file : files) {
            assertTrue(file.getName().matches("seg-[0-9]+\\.jsonl"));
            assertTrue(expected.remove(read(file)));
        }
        assertTrue(expected.isEmpty());
    }

    @Test public void recuperaParciaisDeSegmentoEIncidenteSemDuplicarNoProximoBoot() throws Exception {
        File root = temporary.newFolder();
        File normal = new File(root, "normal");
        File interrupted = new File(root, "incidents/coleta");
        File evicting = new File(root, "incidents/.evicting-teste");
        assertTrue(normal.mkdir());
        assertTrue(interrupted.mkdirs());
        assertTrue(evicting.mkdir());
        File segmentPart = new File(normal, "seg-7.jsonl.part");
        File emptyPart = new File(normal, "seg-8.jsonl.part");
        write(segmentPart, "{\"segmento\":7}\n{\"parcial");
        write(emptyPart, "");
        write(new File(interrupted, "pre.jsonl"), "{\"pre\":true}\n");
        write(new File(interrupted, "post.jsonl.part"), "{\"post");
        write(new File(interrupted, "meta.json.part"), "{\"createdAt\":");
        write(new File(evicting, "post.jsonl"), "{\"removido\":true}\n");

        BlackBoxStorage storage = new BlackBoxStorage(root);
        assertTrue(storage.recoverOnBoot());
        assertFalse(segmentPart.exists());
        assertFalse(emptyPart.exists());
        assertFalse(evicting.exists());
        assertInterrupted(interrupted, "{\"pre\":true}\n", "{\"post");
        File[] recovered = children(new File(root, "incidents"));
        assertEquals(2, recovered.length);
        for (File incident : recovered) {
            if (!incident.equals(interrupted)) assertInterrupted(incident, "{\"segmento\":7}\n{\"parcial", "");
        }
        assertTrue(new BlackBoxStorage(root).recoverOnBoot());
        assertEquals(2, children(new File(root, "incidents")).length);
        assertInterrupted(interrupted, "{\"pre\":true}\n", "{\"post");
    }

    @Test public void hashDivergenteMarcaCorrompidoEPreservaDadosEHashesOriginais() throws Exception {
        File root = temporary.newFolder();
        BlackBoxStorage storage = new BlackBoxStorage(root);
        assertTrue(storage.writeIncident("corrompido", "{}", "{\"ok\":true}"));
        File dir = new File(root, "incidents/corrompido");
        File post = new File(dir, "post.jsonl");
        File meta = new File(dir, "meta.json");
        String original = read(meta);
        assertContainsHash(original, "pre.jsonl", "{}\n");
        assertContainsHash(original, "post.jsonl", "{\"ok\":true}\n");
        write(post, "{\"ok\":false}\n");

        assertTrue(storage.recoverOnBoot());
        assertEquals("{\"ok\":false}\n", read(post));
        assertEquals(original.replace("\"corrupt\":false", "\"corrupt\":true"), read(meta));
        assertTrue(new BlackBoxStorage(root).recoverOnBoot());
        assertEquals(original.replace("\"corrupt\":false", "\"corrupt\":true"), read(meta));
    }

    @Test public void contaIOExceptionSemPropagarNemPublicarEscritaIncompleta() throws Exception {
        File root = temporary.newFolder();
        BlackBoxStorage failing = new BlackBoxStorage(root) {
            @Override protected FileOutputStream openForWrite(File part) throws IOException {
                if (part.getName().startsWith("seg-") || part.getName().equals("post.jsonl.part")) {
                    throw new IOException("Disco cheio");
                }
                return super.openForWrite(part);
            }
        };
        assertFalse(failing.writeNormalSegment("{}"));
        assertFalse(failing.writeIncident("caso", "{\"pre\":1}", "{}"));
        assertEquals(2, failing.failureCount());
        assertFalse(new File(root, "normal/seg-1.jsonl").exists());
        assertFalse(new File(root, "incidents/caso/meta.json").exists());

        BlackBoxStorage reopened = new BlackBoxStorage(root);
        assertTrue(reopened.recoverOnBoot());
        assertEquals(0, children(new File(root, "normal")).length);
        assertInterrupted(new File(root, "incidents/caso"), "{\"pre\":1}\n", "");
    }

    @Test public void respeitaLimitesMenoresEPreservaDadosQuandoEntradaExcedeOteto() throws Exception {
        File root = temporary.newFolder();
        BlackBoxStorage storage = new BlackBoxStorage(root, 6, 512, 1);
        assertTrue(storage.writeNormalSegment("{}"));
        assertTrue(storage.writeNormalSegment("{}"));
        assertTrue(storage.writeNormalSegment("{}"));
        assertFalse(storage.writeNormalSegment(jsonlOfSize(7)));
        assertEquals(6, bytesIn(new File(root, "normal")));
        assertFalse(new File(root, "normal/seg-1.jsonl").exists());
        assertTrue(storage.writeIncident("a", "", ""));
        assertFalse(storage.writeIncident("b", jsonlOfSize(512), ""));
        assertTrue(new File(root, "incidents/a/meta.json").isFile());
        assertTrue(storage.writeIncident("b", "", ""));
        assertFalse(new File(root, "incidents/a").exists());
        assertTrue(new File(root, "incidents/b/meta.json").isFile());
    }

    private static void assertInterrupted(File dir, String pre, String post) throws Exception {
        assertEquals(pre, read(new File(dir, "pre.jsonl")));
        assertEquals(post, read(new File(dir, "post.jsonl")));
        String meta = read(new File(dir, "meta.json"));
        assertTrue(meta.contains("\"status\":\"INTERRUPTED\""));
        assertTrue(meta.contains("\"interrupted\":true"));
        assertTrue(meta.contains("\"corrupt\":false"));
        assertContainsHash(meta, "pre.jsonl", pre);
        assertContainsHash(meta, "post.jsonl", post);
        assertEquals(3, children(dir).length);
    }

    private static void assertContainsHash(String meta, String file, String contents) throws Exception {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(contents.getBytes(StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder();
        for (byte value : hash) hex.append(String.format("%02x", value & 0xff));
        assertTrue(meta.contains("\"" + file + "\":\"" + hex + "\""));
    }

    private static String event(int thread, int event) {
        return "{\"thread\":" + thread + ",\"event\":" + event + "}";
    }

    private static String jsonlOfSize(int size) {
        char[] value = new char[size - 3];
        Arrays.fill(value, 'a');
        return "\"" + new String(value) + "\"\n";
    }

    private static void write(File file, String text) throws IOException {
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private static String read(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    private static File[] children(File dir) {
        File[] files = dir.listFiles();
        assertNotNull(files);
        return files;
    }

    private static long bytesIn(File file) {
        if (file.isFile()) return file.length();
        long total = 0;
        for (File child : children(file)) total += bytesIn(child);
        return total;
    }
}
