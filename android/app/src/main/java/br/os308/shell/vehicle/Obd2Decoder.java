package br.os308.shell.vehicle;

/**
 * Decodifica respostas ELM327 do modo 01 (fórmulas públicas SAE J1979).
 * Base do futuro Obd2VehicleProvider (adaptador Bluetooth/Wi-Fi, independente da central).
 */
public final class Obd2Decoder {
    private Obd2Decoder() {}

    public static final class Value {
        public final String signal;
        public final float value;
        Value(String s, float v) { signal = s; value = v; }
    }

    public static Value decode(String response) {
        if (response == null) return null;
        String[] raw = response.replace('>', ' ').replace('\r', ' ').replace('\n', ' ').trim().split("\\s+");
        int[] b = new int[raw.length];
        int n = 0;
        for (String t : raw) {
            if (t.length() != 2) continue;
            try { b[n++] = Integer.parseInt(t, 16); } catch (NumberFormatException e) { return null; }
        }
        for (int i = 0; i + 2 < n; i++) {
            if (b[i] != 0x41) continue;
            int pid = b[i + 1];
            int a = b[i + 2];
            int c = i + 3 < n ? b[i + 3] : 0;
            switch (pid) {
                case 0x04: return new Value("engine_load_pct", a * 100f / 255f);
                case 0x05: return new Value("coolant_temp_c", a - 40);
                case 0x0C: return new Value("rpm", (256 * a + c) / 4f);
                case 0x0D: return new Value("speed_kmh", a);
                case 0x0F: return new Value("intake_temp_c", a - 40);
                case 0x10: return new Value("maf_gs", (256 * a + c) / 100f);
                case 0x11: return new Value("throttle_pct", a * 100f / 255f);
                case 0x2F: return new Value("fuel_level_pct", a * 100f / 255f);
                case 0x42: return new Value("battery_v", (256 * a + c) / 1000f);
                case 0x46: return new Value("outside_temp_c", a - 40);
                default: return null;
            }
        }
        return null;
    }
}
