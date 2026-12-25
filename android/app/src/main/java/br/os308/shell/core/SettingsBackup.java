package br.os308.shell.core;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import br.os308.shell.vehicle.FuelLog;
import br.os308.shell.vehicle.TwinJson;

/**
 * Exportação/importação das configurações (todas as Prefs + o registro de abastecimentos) em JSON, pré-requisito para
 * qualquer troca futura da chave de assinatura (que apagaria os dados do app). A parte pura (JSON, validação) é testada na
 * JVM; {@link #exportTo}/{@link #importFrom} fazem o arquivo. O arquivo fica em getExternalFilesDir (legível por adb e
 * apagado ao desinstalar) e CONTÉM dados pessoais (endereços, MAC do celular/adaptador): não enviar a serviços externos.
 *
 * <p>Formato "308os.settings-backup/1": {@code prefs} = {chave: {"t":"s|i|l|f|b","v":valor}}; {@code fuel_log} = lista.
 * Importação valida schema/versão, nomes de chave, tipos e limites; qualquer erro rejeita o arquivo INTEIRO (nada é
 * gravado). Mescla: chaves presentes sobrescrevem, as demais ficam. Tipos não suportados (ex.: conjuntos) e nomes de
 * chave fora de [A-Za-z0-9_.-] são omitidos na exportação.
 */
public final class SettingsBackup {
    public static final String SCHEMA_PREFIX = "308os.settings-backup/";
    public static final int VERSION = 1;
    public static final String SCHEMA = SCHEMA_PREFIX + VERSION;
    public static final String FILE_PREFIX = "308os_settings_";
    public static final int MAX_KEYS = 2000, MAX_STRING = 20_000;

    private SettingsBackup() {}

    /** Resultado da leitura validada. */
    public static final class Parsed {
        public final Map<String, Object> prefs = new LinkedHashMap<>();
        public final List<FuelLog.Entry> fuelLog = new ArrayList<>();
        public long createdMs;
    }

    private static boolean validKey(String k) {
        if (k == null || k.isEmpty() || k.length() > 100) return false;
        for (int i = 0; i < k.length(); i++) {
            char c = k.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_' || c == '.' || c == '-')) return false;
        }
        return true;
    }

    private static void quote(StringBuilder sb, String s) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c)); else sb.append(c);
            }
        }
        sb.append('"');
    }

    /** JSON do backup. {@code prefs}: valores crus do SharedPreferences. A chave do registro de abastecimentos é omitida (vai em fuel_log). */
    public static String toJson(Map<String, ?> prefs, List<FuelLog.Entry> fuel, long nowMs, String appVersion) {
        StringBuilder sb = new StringBuilder(4096);
        sb.append("{\n  \"schema\": ");
        quote(sb, SCHEMA);
        sb.append(",\n  \"created_ms\": ").append(nowMs).append(",\n  \"app_version\": ");
        quote(sb, appVersion == null ? "" : appVersion);
        sb.append(",\n  \"contains_personal_data\": true,\n  \"prefs\": {");
        boolean first = true;
        List<String> keys = new ArrayList<>(prefs.keySet());
        java.util.Collections.sort(keys);
        for (String k : keys) {
            Object v = prefs.get(k);
            if (FuelLog.KEY.equals(k)) continue;
            String t;
            String lit;
            if (!validKey(k)) continue;
            if (v instanceof String && ((String) v).length() <= MAX_STRING) { t = "s"; StringBuilder q = new StringBuilder(); quote(q, (String) v); lit = q.toString(); }
            else if (v instanceof Integer) { t = "i"; lit = v.toString(); }
            else if (v instanceof Long) { t = "l"; lit = v.toString(); }
            else if (v instanceof Float && !((Float) v).isNaN() && !((Float) v).isInfinite()) { t = "f"; lit = v.toString(); }
            else if (v instanceof Boolean) { t = "b"; lit = v.toString(); }
            else continue;
            sb.append(first ? "\n    " : ",\n    ");
            first = false;
            quote(sb, k);
            sb.append(": {\"t\": \"").append(t).append("\", \"v\": ").append(lit).append('}');
        }
        sb.append(first ? "},\n" : "\n  },\n").append("  \"fuel_log\": [");
        boolean f2 = true;
        for (FuelLog.Entry e : fuel) {
            sb.append(f2 ? "\n    " : ",\n    ");
            f2 = false;
            sb.append("{\"at_ms\": ").append(e.atMs).append(", \"liters\": ").append(e.liters).append(", \"odometer_km\": ")
                    .append(e.odometerKm).append(", \"full\": ").append(e.full).append(", \"price_per_l\": ")
                    .append(e.pricePerL == null ? "null" : e.pricePerL.toString()).append(", \"ethanol_pct\": ").append(e.ethanolPct)
                    .append(", \"meter_fuel_l\": ").append(e.meterFuelL == null ? "null" : e.meterFuelL.toString())
                    .append(", \"meter_km\": ").append(e.meterKm == null ? "null" : e.meterKm.toString()).append('}');
        }
        sb.append(f2 ? "]\n}\n" : "\n  ]\n}\n");
        return sb.toString();
    }

    private static Double num(Object o) {
        if (o instanceof Long) return ((Long) o).doubleValue();
        if (o instanceof Double && !((Double) o).isNaN() && !((Double) o).isInfinite()) return (Double) o;
        return null;
    }

    /** Valida e lê; IllegalArgumentException com o motivo (em português) se qualquer coisa estiver fora do formato. */
    @SuppressWarnings("unchecked")
    public static Parsed parse(String json) {
        Object root;
        try {
            root = TwinJson.parse(json);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("arquivo não é um JSON válido");
        }
        if (!(root instanceof Map)) throw new IllegalArgumentException("formato inesperado");
        Map<String, Object> m = (Map<String, Object>) root;
        Object schema = m.get("schema");
        if (!(schema instanceof String) || !((String) schema).startsWith(SCHEMA_PREFIX)) throw new IllegalArgumentException("não é um backup do 308 OS");
        if (!SCHEMA.equals(schema)) throw new IllegalArgumentException("versão do backup não suportada: " + schema);
        Parsed out = new Parsed();
        Object created = m.get("created_ms");
        out.createdMs = created instanceof Long ? (Long) created : 0;
        Object prefs = m.get("prefs");
        if (!(prefs instanceof Map)) throw new IllegalArgumentException("prefs ausente");
        Map<String, Object> pm = (Map<String, Object>) prefs;
        if (pm.size() > MAX_KEYS) throw new IllegalArgumentException("chaves demais");
        for (Map.Entry<String, Object> e : pm.entrySet()) {
            String k = e.getKey();
            if (!validKey(k)) throw new IllegalArgumentException("nome de chave inválido");
            if (!(e.getValue() instanceof Map)) throw new IllegalArgumentException("valor inválido: " + k);
            Map<String, Object> cell = (Map<String, Object>) e.getValue();
            Object t = cell.get("t"), v = cell.get("v");
            if (FuelLog.KEY.equals(k)) continue;   // o registro vem estruturado em fuel_log
            if ("s".equals(t) && v instanceof String && ((String) v).length() <= MAX_STRING) out.prefs.put(k, v);
            else if ("i".equals(t) && v instanceof Long && (Long) v >= Integer.MIN_VALUE && (Long) v <= Integer.MAX_VALUE) out.prefs.put(k, Integer.valueOf(((Long) v).intValue()));
            else if ("l".equals(t) && v instanceof Long) out.prefs.put(k, v);
            else if ("f".equals(t) && num(v) != null && Math.abs(num(v)) <= Float.MAX_VALUE) out.prefs.put(k, Float.valueOf(num(v).floatValue()));
            else if ("b".equals(t) && v instanceof Boolean) out.prefs.put(k, v);
            else throw new IllegalArgumentException("tipo/valor inválido: " + k);
        }
        Object fl = m.get("fuel_log");
        if (fl != null) {
            if (!(fl instanceof List)) throw new IllegalArgumentException("fuel_log inválido");
            List<Object> list = (List<Object>) fl;
            if (list.size() > FuelLog.MAX_ENTRIES) throw new IllegalArgumentException("abastecimentos demais");
            for (Object o : list) {
                if (!(o instanceof Map)) throw new IllegalArgumentException("abastecimento inválido");
                Map<String, Object> e = (Map<String, Object>) o;
                Double at = num(e.get("at_ms")), li = num(e.get("liters")), od = num(e.get("odometer_km")), et = num(e.get("ethanol_pct"));
                Object full = e.get("full"), price = e.get("price_per_l"), mf = e.get("meter_fuel_l"), mk = e.get("meter_km");
                if (at == null || li == null || od == null || et == null || !(full instanceof Boolean))
                    throw new IllegalArgumentException("abastecimento incompleto");
                if ((price != null && num(price) == null) || (mf != null && num(mf) == null) || (mk != null && num(mk) == null))
                    throw new IllegalArgumentException("abastecimento com número inválido");
                FuelLog.Entry en = new FuelLog.Entry(at.longValue(), li, od, (Boolean) full, num(price), et.intValue(), num(mf), num(mk));
                String bad = en.validate();
                if (bad != null) throw new IllegalArgumentException("abastecimento rejeitado: " + bad);
                out.fuelLog.add(en);
            }
        }
        return out;
    }

    // ---- arquivo (Android)

    /** Pasta do backup (legível por adb); null se o armazenamento externo não está disponível. */
    public static File dir(android.content.Context c) {
        File d = c.getExternalFilesDir(null);
        return d == null ? null : new File(d, "backup");
    }

    /** Exporta e devolve o arquivo; IllegalStateException se não houver armazenamento. */
    public static File exportTo(android.content.Context c, Prefs prefs, FuelLog log, String appVersion) {
        File d = dir(c);
        if (d == null || (!d.isDirectory() && !d.mkdirs())) throw new IllegalStateException("armazenamento externo indisponível");
        long now = System.currentTimeMillis();
        String ts = new java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(new java.util.Date(now));
        File f = new File(d, FILE_PREFIX + ts + ".json");
        String json = toJson(prefs.snapshotAll(), log == null ? new ArrayList<FuelLog.Entry>() : log.entries(), now, appVersion);
        File tmp = new File(d, f.getName() + ".tmp");   // só ganha o nome final depois de estar inteiro no disco
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(tmp)) {
            out.write(json.getBytes("UTF-8"));
            out.getFD().sync();
        } catch (java.io.IOException e) {
            tmp.delete();
            throw new IllegalStateException("falha ao gravar: " + e.getMessage());
        }
        if (!tmp.renameTo(f)) { tmp.delete(); throw new IllegalStateException("falha ao concluir o arquivo"); }
        return f;
    }

    /** Backups da pasta, do mais recente para o mais antigo. */
    public static List<File> all(android.content.Context c) {
        File d = dir(c);
        File[] fs = d == null ? null : d.listFiles();
        List<File> out = new ArrayList<>();
        if (fs != null) {
            for (File f : fs) {
                if (f.isFile() && f.getName().startsWith(FILE_PREFIX) && f.getName().endsWith(".json") && f.length() <= 4_000_000) out.add(f);
            }
        }
        // o nome traz data e hora; lastModified muda se o arquivo for copiado
        java.util.Collections.sort(out, (a, b) -> b.getName().compareTo(a.getName()));
        return out;
    }

    /** O primeiro da lista que passa na validação; se nenhum passa, lança o motivo do primeiro. */
    public static File firstValid(List<File> files) {
        IllegalArgumentException why = null;
        for (File f : files) {
            try {
                parse(read(f));
                return f;
            } catch (IllegalArgumentException e) {
                if (why == null) why = e;
            }
        }
        throw why == null ? new IllegalArgumentException("nenhum backup") : why;
    }

    private static String read(File f) {
        try (java.io.InputStream in = new java.io.FileInputStream(f)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > 4_000_000) throw new IllegalArgumentException("arquivo grande demais");
            }
            return new String(out.toByteArray(), "UTF-8");
        } catch (java.io.IOException e) {
            throw new IllegalArgumentException("não foi possível ler o arquivo");
        }
    }

    /** Valida o arquivo e, só se tudo estiver certo, grava as chaves e o registro. @return nº de chaves gravadas. */
    public static int importFrom(File f, Prefs prefs, FuelLog log) {
        Parsed p = parse(read(f));
        prefs.putAllRaw(p.prefs);
        if (log != null && !p.fuelLog.isEmpty()) log.replaceAll(p.fuelLog);
        return p.prefs.size();
    }
}
