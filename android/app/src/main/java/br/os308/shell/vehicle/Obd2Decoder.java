package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Decodifica respostas ELM327 do modo 01 e do modo 03 (fórmulas públicas SAE J1979), somente leitura.
 * PIDs: carga, temperaturas (motor, admissão, óleo, externa), rotação, velocidade, MAF, MAP, borboleta, avanço,
 * correções de combustível, nível, tensão, tempo de motor, km com MIL / desde a limpeza, pressão atmosférica,
 * % de etanol (flex) e status do monitor (MIL + nº de DTC). Mais o mapa de PIDs suportados (0100/0120/0140).
 */
public final class Obd2Decoder {
    private Obd2Decoder() {}

    public static final class Value {
        public final String signal;
        public final float value;
        public Value(String s, float v) { signal = s; value = v; }
    }

    /** PIDs de mapa de suportados (modo 01): não são sinais, só descoberta. */
    public static final int[] SUPPORT_PIDS = {0x00, 0x20, 0x40};

    static int[] bytes(String response) {
        if (response == null) return new int[0];
        String[] raw = response.replace('>', ' ').replace('\r', ' ').replace('\n', ' ').trim().split("\\s+");
        int cap = 0;
        for (String t : raw) cap += Math.max(1, t.length() / 2);
        int[] b = new int[cap];
        int n = 0;
        for (String t : raw) {
            if (t.endsWith(":")) continue;                       // prefixo de quadro CAN ("0:", "1:")
            if (t.equalsIgnoreCase("OK")) continue;              // o clone emenda "OK" na busca de protocolo, antes do dado
            if (t.length() == 2) {
                try { b[n++] = Integer.parseInt(t, 16); } catch (NumberFormatException e) { return new int[0]; }
            } else if (t.length() > 2 && t.length() % 2 == 0 && t.matches("[0-9A-Fa-f]+")) {
                for (int k = 0; k < t.length(); k += 2) b[n++] = Integer.parseInt(t.substring(k, k + 2), 16);   // ATS0
            }
        }
        int[] out = new int[n];
        System.arraycopy(b, 0, out, 0, n);
        return out;
    }

    public static Value decode(String response) {
        int[] b = bytes(response);
        int n = b.length;
        for (int i = 0; i + 2 < n; i++) {
            if (b[i] != 0x41) continue;
            int pid = b[i + 1];
            int len = pidLen(pid);
            if (len == 0) return null;
            if (i + 2 + len > n) return null; // resposta truncada: não inventar valor
            int a = b[i + 2];
            int c = len >= 2 ? b[i + 3] : 0;
            switch (pid) {
                case 0x01: return new Value("monitor_status", a);
                case 0x04: return new Value("engine_load_pct", a * 100f / 255f);
                case 0x05: return new Value("coolant_temp_c", a - 40);
                case 0x06: return new Value("fuel_trim_short_pct", (a - 128) * 100f / 128f);
                case 0x07: return new Value("fuel_trim_long_pct", (a - 128) * 100f / 128f);
                case 0x0B: return new Value("map_kpa", a);
                case 0x0C: return new Value("rpm", (256 * a + c) / 4f);
                case 0x0D: return new Value("speed_kmh", a);
                case 0x0E: return new Value("timing_advance_deg", a / 2f - 64f);
                case 0x0F: return new Value("intake_temp_c", a - 40);
                case 0x10: return new Value("maf_gs", (256 * a + c) / 100f);
                case 0x11: return new Value("throttle_pct", a * 100f / 255f);
                case 0x1F: return new Value("engine_runtime_s", 256 * a + c);
                case 0x21: return new Value("mil_distance_km", 256 * a + c);
                case 0x2F: return new Value("fuel_level_pct", a * 100f / 255f);
                case 0x31: return new Value("clear_distance_km", 256 * a + c);
                case 0x33: return new Value("baro_kpa", a);
                case 0x42: return new Value("battery_v", (256 * a + c) / 1000f);
                case 0x46: return new Value("outside_temp_c", a - 40);
                case 0x52: return new Value("ethanol_pct", a * 100f / 255f);
                case 0x5C: return new Value("oil_temp_c", a - 40);
                default: return null;
            }
        }
        return null;
    }

    /** Id do sinal de um PID do modo 01 (mesmo id que {@link Value#signal}); null = PID não decodificado. */
    public static String signalId(int pid) {
        switch (pid) {
            case 0x01: return "monitor_status";
            case 0x04: return "engine_load_pct";
            case 0x05: return "coolant_temp_c";
            case 0x06: return "fuel_trim_short_pct";
            case 0x07: return "fuel_trim_long_pct";
            case 0x0B: return "map_kpa";
            case 0x0C: return "rpm";
            case 0x0D: return "speed_kmh";
            case 0x0E: return "timing_advance_deg";
            case 0x0F: return "intake_temp_c";
            case 0x10: return "maf_gs";
            case 0x11: return "throttle_pct";
            case 0x1F: return "engine_runtime_s";
            case 0x21: return "mil_distance_km";
            case 0x2F: return "fuel_level_pct";
            case 0x31: return "clear_distance_km";
            case 0x33: return "baro_kpa";
            case 0x42: return "battery_v";
            case 0x46: return "outside_temp_c";
            case 0x52: return "ethanol_pct";
            case 0x5C: return "oil_temp_c";
            default: return null;
        }
    }

    /** Bytes de dados por PID de SINAL (SAE J1979); 0 = não decodificado. Bitmaps de suporte ficam fora (ver SUPPORT_PIDS). */
    public static int pidLen(int pid) {
        switch (pid) {
            case 0x01: return 4;
            case 0x0C: case 0x10: case 0x1F: case 0x21: case 0x31: case 0x42: return 2;
            case 0x04: case 0x05: case 0x06: case 0x07: case 0x0B: case 0x0D: case 0x0E: case 0x0F: case 0x11:
            case 0x2F: case 0x33: case 0x46: case 0x52: case 0x5C: return 1;
            default: return 0;
        }
    }

    public static boolean milOn(int monitorA) { return (monitorA & 0x80) != 0; }

    public static int dtcCount(int monitorA) { return monitorA & 0x7F; }

    /** PIDs suportados a partir da resposta de 01{base} (4 bytes, bit mais alto = base+1). Vazio se não for DATA. */
    public static Set<Integer> supported(int base, String response) {
        int[] b = bytes(response);
        for (int i = 0; i + 6 <= b.length; i++) {
            if (b[i] != 0x41 || b[i + 1] != base) continue;
            Set<Integer> s = new LinkedHashSet<>();
            for (int k = 0; k < 32; k++) {
                if ((b[i + 2 + k / 8] >> (7 - k % 8) & 1) != 0) s.add(base + k + 1);
            }
            return s;
        }
        return Collections.emptySet();
    }

    /**
     * Códigos de falha da resposta do modo 03. Linhas com prefixo de quadro CAN ("0:", "1:") são unidas numa só
     * mensagem; as demais são tratadas uma a uma. Em cada mensagem, após o "43": nº ímpar de bytes = CAN (contagem +
     * pares); nº par = não-CAN (pares; 00 00 = vazio).
     */
    public static List<String> parseDtcs(List<String> lines) {
        List<String> out = new ArrayList<>();
        StringBuilder frames = new StringBuilder();
        for (String ln : lines) {
            if (ln == null) continue;
            if (ln.trim().matches("^[0-9A-Fa-f]:.*")) frames.append(' ').append(ln);
            else dtcsOf(bytes(ln), out);
        }
        if (frames.length() > 0) dtcsOf(bytes(frames.toString()), out);
        return out;
    }

    private static void dtcsOf(int[] b, List<String> out) {
        int start = -1;
        for (int i = 0; i < b.length; i++) if (b[i] == 0x43) { start = i; break; }
        if (start < 0) return;
        int i = start + 1, limit = b.length;
        if ((b.length - i) % 2 == 1) {          // CAN: contagem + pares
            int count = b[i++];
            limit = Math.min(b.length, i + count * 2);
        }
        for (; i + 1 < limit; i += 2) {
            if (b[i] == 0 && b[i + 1] == 0) continue;
            String c = dtc(b[i], b[i + 1]);
            if (!out.contains(c)) out.add(c);
        }
    }

    static String dtc(int hi, int lo) {
        char letter = "PCBU".charAt(hi >> 6 & 3);
        return String.format(Locale.ROOT, "%c%d%X%02X", letter, hi >> 4 & 3, hi & 0xF, lo);
    }
}
