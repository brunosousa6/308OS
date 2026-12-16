package br.os308.shell.diagnostics;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Armazenamento de JSONL já redigido. Use uma instância por raiz, na thread de I/O. */
public class BlackBoxStorage {
    public static final long MAX_NORMAL_BYTES = 10L * 1024 * 1024;
    public static final long MAX_INCIDENT_BYTES = 30L * 1024 * 1024;
    public static final int MAX_INCIDENTS = 10;

    private static final String PRE = "pre.jsonl";
    private static final String POST = "post.jsonl";
    private static final String META = "meta.json";
    private static final String PART = ".part";
    private static final String META_BACKUP = "meta.json.bak";
    private static final String EVICTING = ".evicting-";
    private static final Pattern ID = Pattern.compile("[a-zA-Z0-9_-]{1,100}");
    private static final Pattern SEGMENT = Pattern.compile("seg-([0-9]+)\\.jsonl");
    private static final int MAX_META_BYTES = 1024;
    private static final String MANAGED_FIELDS = ",\"trigger\":";
    private static final String OPEN_STATUS = "\"status\":\"open\"";

    private final File root;
    private final File normal;
    private final File incidents;
    private final long maxNormalBytes;
    private final long maxIncidentBytes;
    private final int maxIncidents;
    private final ArrayDeque<File> segments = new ArrayDeque<File>();
    private long normalBytes;
    private long nextSequence;
    private boolean normalIndexed;
    private long failures;

    public BlackBoxStorage(File root) {
        this(root, MAX_NORMAL_BYTES, MAX_INCIDENT_BYTES, MAX_INCIDENTS);
    }

    public BlackBoxStorage(File root, long maxNormalBytes, long maxIncidentBytes, int maxIncidents) {
        if (root == null || maxNormalBytes < 1 || maxNormalBytes > MAX_NORMAL_BYTES
                || maxIncidentBytes < 1 || maxIncidentBytes > MAX_INCIDENT_BYTES
                || maxIncidents < 1 || maxIncidents > MAX_INCIDENTS) {
            throw new IllegalArgumentException("Raiz ou limites inválidos");
        }
        this.root = root;
        normal = new File(root, "normal");
        incidents = new File(root, "incidents");
        this.maxNormalBytes = maxNormalBytes;
        this.maxIncidentBytes = maxIncidentBytes;
        this.maxIncidents = maxIncidents;
    }

    /** Cada chamada grava um segmento UTF-8. Acrescenta a quebra final quando necessário. */
    public synchronized boolean writeNormalSegment(String jsonl) {
        if (jsonl == null || jsonl.isEmpty()) return false;
        byte[] data = jsonlBytes(jsonl);
        if (data.length > maxNormalBytes) return false;
        try {
            ensureDirectory(normal);
            indexNormal();
            if (nextSequence == Long.MAX_VALUE) throw new IOException("Sequência esgotada");
            File target = new File(normal, "seg-" + nextSequence++ + ".jsonl");
            writeNewFile(target, data);
            segments.addLast(target);
            normalBytes += data.length;
            trimNormal();
            return true;
        } catch (IOException failure) {
            failures++;
            return false;
        }
    }

    /** Grava um incidente com ID novo. Uma janela sem eventos pode ser uma string vazia. */
    public synchronized boolean writeIncident(String id, String preJsonl, String postJsonl) {
        if (id == null || !ID.matcher(id).matches() || preJsonl == null || postJsonl == null) {
            return false;
        }
        byte[] pre = jsonlBytes(preJsonl);
        byte[] post = jsonlBytes(postJsonl);
        if ((long) pre.length + post.length > maxIncidentBytes) return false;
        try {
            ensureDirectory(incidents);
            File dir = new File(incidents, id);
            if (dir.exists()) return false;
            List<RetainedIncident> retained = retainedIncidents();
            long createdAt = nextIncidentTime(retained);
            byte[] meta = new Metadata(createdAt, false, false, sha256(pre), sha256(post)).bytes();
            if ((long) pre.length + post.length + meta.length > maxIncidentBytes) return false;
            createIncidentDirectory(dir);
            writeNewFile(new File(dir, PRE), pre);
            writeNewFile(new File(dir, POST), post);
            writeNewFile(new File(dir, META), meta);
            retained.add(new RetainedIncident(dir, createdAt));
            trimIncidents(retained);
            return true;
        } catch (IOException failure) {
            failures++;
            return false;
        }
    }

    public synchronized boolean beginIncident(String id, String preJsonl) {
        return beginIncident(id, preJsonl, ",\"trigger\":null");
    }

    synchronized boolean beginIncident(String id, String preJsonl, String fields) {
        if (preJsonl == null) return false;
        File dir = incidentDirectory(id);
        if (dir == null || dir.exists()) return false;
        byte[] pre = jsonlBytes(preJsonl);
        if ((long) pre.length + MAX_META_BYTES > maxIncidentBytes) return false;
        try {
            ensureDirectory(incidents);
            List<RetainedIncident> retained = retainedIncidents();
            long createdAt = nextIncidentTime(retained);
            Metadata meta = new Metadata(createdAt, false, false, sha256(pre), null);
            byte[] manifest = managedBytes(meta, fields, true);
            createIncidentDirectory(dir);
            writeNewFile(new File(dir, PRE), pre);
            writeNewFile(new File(dir, META), manifest);
            syncPart(new File(dir, POST), new byte[0]);
            retained.add(new RetainedIncident(dir, createdAt));
            trimIncidents(retained);
            return true;
        } catch (IOException failure) {
            failures++;
            return false;
        }
    }

    public synchronized boolean appendPost(String id, String postJsonl) {
        File dir = incidentDirectory(id);
        if (dir == null || postJsonl == null) return false;
        byte[] data = jsonlBytes(postJsonl);
        try {
            File part = partOf(new File(dir, POST));
            if (!part.isFile() || new File(dir, POST).exists()) return false;
            if (new File(dir, PRE).length() + part.length() + data.length + MAX_META_BYTES
                    > maxIncidentBytes) return false;
            try (java.io.RandomAccessFile output = new java.io.RandomAccessFile(part, "rw")) {
                long originalLength = output.length();
                output.seek(originalLength);
                try {
                    output.write(data);
                    output.getFD().sync();
                } catch (IOException failure) {
                    output.setLength(originalLength);
                    throw failure;
                }
            }
            trimIncidents(retainedIncidents());
            return true;
        } catch (IOException failure) {
            failures++;
            return false;
        }
    }

    public synchronized boolean finishIncident(String id, String postJsonl) {
        File dir = incidentDirectory(id);
        if (dir == null || postJsonl == null) return false;
        if (!new File(dir, POST).exists() && !postJsonl.isEmpty() && !appendPost(id, postJsonl)) return false;
        return finishManagedIncident(id, null);
    }

    synchronized boolean finishManagedIncident(String id, String fields) {
        File dir = incidentDirectory(id);
        if (dir == null) return false;
        try {
            File manifest = new File(dir, META);
            String json = readManagedManifest(manifest);
            if (json == null) return false;
            if (!isOpen(json)) return json.contains("\"status\":\"COMPLETE\"");
            if (!closeManagedIncident(dir, manifest, json, fields, false)) return false;
            trimIncidents(retainedIncidents());
            return true;
        } catch (IOException failure) {
            failures++;
            return false;
        }
    }

    /** Retorna os IDs e estados persistidos, inclusive os recuperados no boot. */
    public synchronized List<IncidentSummary> listIncidents() {
        List<IncidentSummary> result = new ArrayList<IncidentSummary>();
        if (!incidents.isDirectory()) return result;
        try {
            List<RetainedIncident> retained = retainedIncidents();
            retained.sort(Comparator.comparingLong(entry -> entry.createdAt));
            for (RetainedIncident entry : retained) {
                File manifest = new File(entry.dir, META);
                Metadata meta = Metadata.read(manifest);
                if (meta == null) continue;
                String json = readManagedManifest(manifest);
                String status = meta.corrupt ? "CORRUPT" : meta.interrupted ? "INTERRUPTED"
                        : json != null && isOpen(json) ? "open" : "COMPLETE";
                result.add(new IncidentSummary(entry.dir.getName(), status));
            }
        } catch (IOException failure) {
            failures++;
        }
        return result;
    }

    public static final class IncidentSummary {
        public final String id;
        public final String status;

        IncidentSummary(String id, String status) {
            this.id = id;
            this.status = status;
        }
    }

    private File incidentDirectory(String id) {
        return id != null && ID.matcher(id).matches() ? new File(incidents, id) : null;
    }

    private static boolean isOpen(String json) {
        return json.substring(0, json.indexOf(MANAGED_FIELDS)).contains(OPEN_STATUS);
    }

    private static byte[] managedBytes(Metadata meta, String fields, boolean open) throws IOException {
        String base = new String(meta.bytes(), StandardCharsets.UTF_8);
        if (open) base = base.replace("\"status\":\"COMPLETE\"", OPEN_STATUS);
        byte[] bytes = (base.substring(0, base.length() - 2) + fields + "}\n")
                .getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_META_BYTES) throw new IOException("Manifesto excede o limite");
        return bytes;
    }

    private static String readManagedManifest(File file) throws IOException {
        if (!file.isFile() || file.length() > MAX_META_BYTES) return null;
        byte[] buffer = new byte[MAX_META_BYTES + 1];
        int size = 0;
        try (FileInputStream input = new FileInputStream(file)) {
            int count;
            while (size < buffer.length && (count = input.read(buffer, size, buffer.length - size)) > 0) {
                size += count;
            }
        }
        String json = new String(buffer, 0, size, StandardCharsets.UTF_8);
        return size <= MAX_META_BYTES && json.endsWith("}\n") && json.contains(MANAGED_FIELDS) ? json : null;
    }

    private static String managedFields(String json) {
        return json.substring(json.indexOf(MANAGED_FIELDS), json.length() - 2);
    }

    private boolean closeManagedIncident(File dir, File manifest, String json, String fields,
                                           boolean interrupted) throws IOException {
        Metadata open = Metadata.read(manifest);
        if (open == null) return false;
        File pre = new File(dir, PRE);
        File post = new File(dir, POST);
        File partialPost = partOf(post);
        if (!post.exists()) {
            if (partialPost.exists()) rename(partialPost, post);
            else writeNewFile(post, new byte[0]);
        }
        boolean corrupt = !matches(pre, open.preHash);
        Metadata closed = new Metadata(open.createdAt, interrupted, corrupt, open.preHash, sha256(post));
        replaceManagedManifest(manifest, managedBytes(closed, fields == null ? managedFields(json) : fields, false));
        return true;
    }

    private void replaceManagedManifest(File manifest, byte[] bytes) throws IOException {
        delete(partOf(manifest));
        File part = syncPart(manifest, bytes);
        if (part.renameTo(manifest)) return;
        File backup = new File(manifest.getParentFile(), META_BACKUP);
        rename(manifest, backup);
        rename(part, manifest);
        delete(backup);
    }

    private boolean recoverManagedIncident(File dir, File manifest) throws IOException {
        String json = readManagedManifest(manifest);
        if (json == null) return false;
        Metadata meta = Metadata.read(manifest);
        if (meta == null) return false;
        if (isOpen(json)) {
            closeManagedIncident(dir, manifest, json, null, true);
        } else if (!meta.corrupt && (!matches(new File(dir, PRE), meta.preHash)
                || !matches(new File(dir, POST), meta.postHash))) {
            Metadata corrupt = new Metadata(meta.createdAt, meta.interrupted, true, meta.preHash, meta.postHash);
            replaceManagedManifest(manifest, managedBytes(corrupt, managedFields(json), false));
        }
        return true;
    }

    /** Recupera gravações interrompidas e confere os hashes dos incidentes no disco. */
    public synchronized boolean recoverOnBoot() {
        normalIndexed = false;
        try {
            ensureDirectory(normal);
            ensureDirectory(incidents);
            for (File entry : list(incidents)) {
                if (entry.isDirectory() && entry.getName().startsWith(EVICTING)) {
                    deleteIncident(entry);
                } else if (entry.isDirectory() && ID.matcher(entry.getName()).matches()) {
                    recoverIncident(entry);
                } else {
                    recoverPart(entry);
                }
            }
            recoverParts(normal);
            recoverParts(root);
            indexNormal();
            trimNormal();
            trimIncidents(retainedIncidents());
            return true;
        } catch (IOException failure) {
            failures++;
            return false;
        }
    }

    public synchronized long failureCount() {
        return failures;
    }

    /** Ponto de injeção de falha para testes JVM. */
    protected FileOutputStream openForWrite(File part) throws IOException {
        return new FileOutputStream(part);
    }

    private void indexNormal() throws IOException {
        if (normalIndexed) return;
        List<File> files = new ArrayList<File>();
        nextSequence = 1;
        for (File file : list(normal)) {
            String name = file.getName();
            long sequence = sequence(name);
            if (name.endsWith(PART)) sequence = sequence(name.substring(0, name.length() - PART.length()));
            if (sequence < 0 || !file.isFile()) continue;
            nextSequence = Math.max(nextSequence, sequence == Long.MAX_VALUE ? sequence : sequence + 1);
            if (!name.endsWith(PART)) files.add(file);
        }
        files.sort(Comparator.comparingLong(file -> sequence(file.getName())));
        segments.clear();
        normalBytes = 0;
        for (File file : files) {
            segments.addLast(file);
            normalBytes += file.length();
        }
        normalIndexed = true;
    }

    private void trimNormal() throws IOException {
        while (normalBytes > maxNormalBytes) {
            File oldest = segments.getFirst();
            long size = oldest.length();
            delete(oldest);
            segments.removeFirst();
            normalBytes -= size;
        }
    }

    private static long sequence(String name) {
        Matcher matcher = SEGMENT.matcher(name);
        if (!matcher.matches()) return -1;
        try {
            return Long.parseLong(matcher.group(1));
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    private void recoverIncident(File dir) throws IOException {
        File metaFile = new File(dir, META);
        File backup = new File(dir, META_BACKUP);
        if (backup.exists()) {
            if (metaFile.exists()) delete(backup);
            else rename(backup, metaFile);
        }
        if (recoverManagedIncident(dir, metaFile)) return;
        if (!metaFile.exists()) {
            promotePayload(dir, PRE);
            promotePayload(dir, POST);
            File pre = new File(dir, PRE);
            File post = new File(dir, POST);
            if (pre.length() > 0 || post.length() > 0) {
                // O manifesto parcial é regenerado a partir dos dados preservados.
                delete(partOf(metaFile));
                finishInterrupted(dir);
            }
            recoverParts(dir);
            if (!metaFile.exists()) deleteIncident(dir);
            return;
        }

        recoverParts(dir);
        Metadata meta = Metadata.read(metaFile);
        if (meta == null) {
            markCorrupt(metaFile, new Metadata(dir.lastModified(), false, true, null, null));
        } else if (!meta.corrupt && (!matches(new File(dir, PRE), meta.preHash)
                || !matches(new File(dir, POST), meta.postHash))) {
            markCorrupt(metaFile, new Metadata(meta.createdAt, meta.interrupted, true,
                    meta.preHash, meta.postHash));
        }
    }

    private void promotePayload(File dir, String name) throws IOException {
        File target = new File(dir, name);
        File part = partOf(target);
        if (part.isFile() && !target.exists()) {
            if (part.length() == 0) delete(part);
            else rename(part, target);
        }
    }

    private void recoverParts(File dir) throws IOException {
        for (File file : list(dir)) recoverPart(file);
    }

    private void recoverPart(File part) throws IOException {
        if (!part.isFile() || !part.getName().endsWith(PART)) return;
        if (part.length() == 0) {
            delete(part);
            return;
        }
        File dir = new File(incidents, "interrupted-" + UUID.randomUUID());
        createIncidentDirectory(dir);
        rename(part, new File(dir, PRE));
        finishInterrupted(dir);
    }

    private void finishInterrupted(File dir) throws IOException {
        File pre = new File(dir, PRE);
        File post = new File(dir, POST);
        if (!pre.exists()) writeNewFile(pre, new byte[0]);
        if (!post.exists()) writeNewFile(post, new byte[0]);
        Metadata meta = new Metadata(nextIncidentTime(retainedIncidents()), true, false,
                sha256(pre), sha256(post));
        writeNewFile(new File(dir, META), meta.bytes());
    }

    private List<RetainedIncident> retainedIncidents() throws IOException {
        List<RetainedIncident> retained = new ArrayList<RetainedIncident>();
        for (File dir : list(incidents)) {
            File metaFile = new File(dir, META);
            if (!dir.isDirectory() || !ID.matcher(dir.getName()).matches() || !metaFile.isFile()) continue;
            Metadata meta = Metadata.read(metaFile);
            retained.add(new RetainedIncident(dir, meta == null ? dir.lastModified() : meta.createdAt));
        }
        return retained;
    }

    private static long nextIncidentTime(List<RetainedIncident> retained) {
        long time = System.currentTimeMillis();
        for (RetainedIncident entry : retained) {
            if (entry.createdAt >= time && entry.createdAt < Long.MAX_VALUE) time = entry.createdAt + 1;
        }
        return time;
    }

    private void trimIncidents(List<RetainedIncident> retained) throws IOException {
        retained.sort(Comparator.comparingLong((RetainedIncident entry) -> entry.createdAt)
                .thenComparing(entry -> entry.dir.getName()));
        long bytes = 0;
        for (RetainedIncident entry : retained) {
            for (File file : list(entry.dir)) {
                if (file.isFile()) entry.bytes += file.length();
            }
            bytes += entry.bytes;
        }
        int first = 0;
        while (bytes > maxIncidentBytes || retained.size() - first > maxIncidents) {
            RetainedIncident oldest = retained.get(first++);
            // Retira o incidente inteiro antes de excluir os arquivos. O boot conclui a limpeza.
            File evicting = new File(incidents, EVICTING + UUID.randomUUID());
            rename(oldest.dir, evicting);
            deleteIncident(evicting);
            bytes -= oldest.bytes;
        }
    }

    private static void deleteIncident(File dir) throws IOException {
        // Os incidentes têm apenas arquivos. Preserva diretórios inesperados.
        File[] files = list(dir);
        for (File file : files) {
            if (file.isDirectory()) throw new IOException("Subdiretório inesperado: " + file);
        }
        for (File file : files) delete(file);
        delete(dir);
    }

    private static boolean matches(File file, String expected) throws IOException {
        return expected != null && file.isFile() && expected.equals(sha256(file));
    }

    private void writeNewFile(File target, byte[] data) throws IOException {
        if (target.exists()) throw new IOException("Arquivo já existe: " + target);
        File part = syncPart(target, data);
        rename(part, target);
    }

    private File syncPart(File target, byte[] data) throws IOException {
        File part = partOf(target);
        if (!part.createNewFile()) throw new IOException("Arquivo parcial já existe: " + part);
        try (FileOutputStream output = openForWrite(part)) {
            output.write(data);
            output.getFD().sync();
        }
        return part;
    }

    private void markCorrupt(File metaFile, Metadata meta) throws IOException {
        File part = syncPart(metaFile, meta.bytes());
        if (part.renameTo(metaFile)) return;
        // File.renameTo pode recusar a substituição no Windows. O boot restaura o backup.
        File backup = new File(metaFile.getParentFile(), META_BACKUP);
        rename(metaFile, backup);
        rename(part, metaFile);
        delete(backup);
    }

    private static void rename(File from, File to) throws IOException {
        if (to.exists() || !from.renameTo(to)) throw new IOException("Falha ao renomear: " + from);
    }

    private static File partOf(File target) {
        return new File(target.getParentFile(), target.getName() + PART);
    }

    private static void ensureDirectory(File dir) throws IOException {
        if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) {
            throw new IOException("Falha ao criar diretório: " + dir);
        }
    }

    private static void createIncidentDirectory(File dir) throws IOException {
        if (!dir.mkdir()) throw new IOException("Falha ao criar incidente: " + dir);
    }

    private static File[] list(File dir) throws IOException {
        File[] files = dir.listFiles();
        if (files == null) throw new IOException("Falha ao listar diretório: " + dir);
        Arrays.sort(files, Comparator.comparing(File::getName));
        return files;
    }

    private static void delete(File file) throws IOException {
        if (file.exists() && !file.delete()) throw new IOException("Falha ao excluir: " + file);
    }

    private static byte[] jsonlBytes(String jsonl) {
        if (!jsonl.isEmpty() && !jsonl.endsWith("\n")) jsonl += "\n";
        return jsonl.getBytes(StandardCharsets.UTF_8);
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String sha256(byte[] bytes) {
        return hex(digest().digest(bytes));
    }

    private static String sha256(File file) throws IOException {
        MessageDigest digest = digest();
        try (FileInputStream input = new FileInputStream(file)) {
            byte[] buffer = new byte[8192];
            int size;
            while ((size = input.read(buffer)) != -1) digest.update(buffer, 0, size);
        }
        return hex(digest.digest());
    }

    private static String hex(byte[] digest) {
        StringBuilder result = new StringBuilder(64);
        for (byte value : digest) {
            result.append(Character.forDigit((value & 0xff) >>> 4, 16));
            result.append(Character.forDigit(value & 0xf, 16));
        }
        return result.toString();
    }

    private static final class RetainedIncident {
        final File dir;
        final long createdAt;
        long bytes;

        RetainedIncident(File dir, long createdAt) {
            this.dir = dir;
            this.createdAt = createdAt;
        }
    }

    private static final class Metadata {
        // Formato fixo escrito exclusivamente por este armazenamento.
        private static final String HASH = "(null|\"[0-9a-f]{64}\")";
        private static final Pattern FORMAT = Pattern.compile(
                "\\{\"createdAt\":([0-9]{1,19}),\"status\":\"(COMPLETE|INTERRUPTED)\","
                + "\"interrupted\":(true|false),\"corrupt\":(true|false),"
                + "\"sha256\":\\{\"pre\\.jsonl\":" + HASH + ",\"post\\.jsonl\":" + HASH + "}}\n");

        final long createdAt;
        final boolean interrupted;
        final boolean corrupt;
        final String preHash;
        final String postHash;

        Metadata(long createdAt, boolean interrupted, boolean corrupt, String preHash, String postHash) {
            this.createdAt = createdAt;
            this.interrupted = interrupted;
            this.corrupt = corrupt;
            this.preHash = preHash;
            this.postHash = postHash;
        }

        byte[] bytes() {
            String status = interrupted ? "INTERRUPTED" : "COMPLETE";
            String json = "{\"createdAt\":" + createdAt + ",\"status\":\"" + status
                    + "\",\"interrupted\":" + interrupted + ",\"corrupt\":" + corrupt
                    + ",\"sha256\":{\"pre.jsonl\":" + hashJson(preHash)
                    + ",\"post.jsonl\":" + hashJson(postHash) + "}}\n";
            return json.getBytes(StandardCharsets.UTF_8);
        }

        static Metadata read(File file) throws IOException {
            if (file.length() > MAX_META_BYTES) return null;
            String json;
            try (FileInputStream input = new FileInputStream(file)) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[256];
                int size;
                while ((size = input.read(buffer)) != -1) {
                    if (bytes.size() + size > MAX_META_BYTES) return null;
                    bytes.write(buffer, 0, size);
                }
                json = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
            }
            int managed = json.indexOf(MANAGED_FIELDS);
            if (managed >= 0) {
                json = (json.substring(0, managed) + "}\n").replace(OPEN_STATUS, "\"status\":\"COMPLETE\"");
            }
            Matcher matcher = FORMAT.matcher(json);
            if (!matcher.matches()) return null;
            boolean interrupted = Boolean.parseBoolean(matcher.group(3));
            if (interrupted != "INTERRUPTED".equals(matcher.group(2))) return null;
            try {
                return new Metadata(Long.parseLong(matcher.group(1)), interrupted,
                        Boolean.parseBoolean(matcher.group(4)), parseHash(matcher.group(5)),
                        parseHash(matcher.group(6)));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }

        private static String hashJson(String hash) {
            return hash == null ? "null" : "\"" + hash + "\"";
        }

        private static String parseHash(String token) {
            return token.equals("null") ? null : token.substring(1, token.length() - 1);
        }
    }
}
