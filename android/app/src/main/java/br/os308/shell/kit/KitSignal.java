package br.os308.shell.kit;

import java.util.HashMap;
import java.util.Map;

/**
 * Catálogo fechado do que o kit do carro (ESP32) pode informar. A chave é a mesma do JSON (contrato v4). Sinal fora daqui é
 * ignorado e contado. Faixa = limite físico para recusar leitura absurda, não limite de alerta. {@code target} = id do sinal
 * equivalente em vehicle_api.json (null = o app ainda não tinha esse dado). Decodificação do CAN: PSA-RE, NÃO provada neste carro.
 */
public enum KitSignal {
    // rede A: conforto. Freio de mão sem comparação: a caixa CAN informa 0 com ele puxado (campo 2026-12-01)
    KMH("kmh", "Velocidade", "km/h", 0, 260, Net.A, "speed_kmh", 2, true),
    RPM("rpm", "Rotação", "rpm", 0, 8000, Net.A, "rpm", 80, true),
    RE("re", "Marcha a ré", "", 0, 1, Net.A, "reverse", 0, true),
    TANQUE_PCT("tanque_pct", "Tanque", "%", 0, 100, Net.A, "fuel_level_pct", 0, false),
    RESERVA("reserva", "Reserva", "", 0, 1, Net.A, null, 0, false),
    AUTONOMIA("autonomia_km", "Autonomia do painel", "km", 0, 1500, Net.A, "range_km", 5, false),
    ODOMETRO("odometro_km", "Odômetro", "km", 0, 1_500_000, Net.A, "odometer_km", 1, false),
    EXTERNA("externa_c", "Temperatura externa", "°C", -40, 60, Net.A, "outside_temp_c", 1.5, false),
    AGUA("agua_c", "Água do motor", "°C", -40, 150, Net.A, "coolant_temp_c", 3, false),
    OLEO("oleo_c", "Óleo do motor", "°C", -40, 180, Net.A, null, 0, false),
    INST("l100_inst", "Consumo instantâneo", "L/100 km", 0, 100, Net.A, "instant_consumption_l100", 0, false),
    T1_KM("trip1_km", "Trip 1 distância", "km", 0, 9999, Net.A, null, 0, false),
    T1_L100("trip1_l100", "Trip 1 consumo", "L/100 km", 0, 100, Net.A, null, 0, false),
    T1_KMH("trip1_kmh", "Trip 1 média", "km/h", 0, 250, Net.A, null, 0, false),
    T2_KM("trip2_km", "Trip 2 distância", "km", 0, 9999, Net.A, null, 0, false),
    T2_L100("trip2_l100", "Trip 2 consumo", "L/100 km", 0, 100, Net.A, null, 0, false),
    T2_KMH("trip2_kmh", "Trip 2 média", "km/h", 0, 250, Net.A, null, 0, false),
    PORTA_DE("porta_de", "Porta dianteira esquerda", "", 0, 1, Net.A, "doors.front_left", 0, false),
    PORTA_DD("porta_dd", "Porta dianteira direita", "", 0, 1, Net.A, "doors.front_right", 0, false),
    PORTA_TE("porta_te", "Porta traseira esquerda", "", 0, 1, Net.A, "doors.rear_left", 0, false),
    PORTA_TD("porta_td", "Porta traseira direita", "", 0, 1, Net.A, "doors.rear_right", 0, false),
    MALA("mala", "Porta-malas", "", 0, 1, Net.A, "doors.trunk", 0, false),
    FREIO_MAO("freio_mao", "Freio de mão", "", 0, 1, Net.A, null, 0, false),
    ABS_FALHA("abs_falha", "Falha no ABS", "", 0, 1, Net.A, null, 0, false),
    RODA_TE("sensor_roda_te", "Sensor da roda traseira esquerda", "", 0, 1, Net.A, null, 0, false),
    RODA_TD("sensor_roda_td", "Sensor da roda traseira direita", "", 0, 1, Net.A, null, 0, false),
    FLUIDO("fluido_freio", "Fluido de freio baixo", "", 0, 1, Net.A, null, 0, false),
    PASTILHA("pastilha", "Pastilha gasta", "", 0, 1, Net.A, null, 0, false),
    // rede B: motor, só se os pinos 6 e 14 responderem
    TANQUE_L("tanque_l", "Tanque", "L", 0, 80, Net.B, null, 0, false),
    BATERIA("bateria_v", "Bateria", "V", 5, 18, Net.B, "battery_v", 0, false),
    AR("ar_c", "Ar de admissão", "°C", -40, 120, Net.B, "intake_temp_c", 5, false),
    // linha K: só para a tela do kit. Os dados do motor entram no app pelo OBD de sempre (ver ObdRoute), nunca por aqui
    K_RPM("k_rpm", "Rotação (OBD)", "rpm", 0, 8000, Net.K, "rpm", 0, false),
    K_CARGA("k_carga_pct", "Carga do motor", "%", 0, 100, Net.K, "engine_load_pct", 0, false),
    K_CURTA("k_curta_pct", "Correção curta", "%", -100, 100, Net.K, "fuel_trim_short_pct", 0, false),
    K_LONGA("k_longa_pct", "Correção longa", "%", -100, 100, Net.K, "fuel_trim_long_pct", 0, false),
    K_MAP("k_map_kpa", "Pressão no coletor", "kPa", 0, 255, Net.K, "map_kpa", 0, false),
    K_AVANCO("k_avanco", "Avanço da ignição", "°", -64, 64, Net.K, "timing_advance_deg", 0, false),
    K_AR("k_ar_c", "Ar de admissão (OBD)", "°C", -40, 215, Net.K, "intake_temp_c", 0, false),
    K_BORBOLETA("k_borboleta_pct", "Borboleta", "%", 0, 100, Net.K, "throttle_pct", 0, false),
    K_AGUA("k_agua_c", "Água (OBD)", "°C", -40, 215, Net.K, "coolant_temp_c", 0, false),
    K_KMH("k_kmh", "Velocidade (OBD)", "km/h", 0, 255, Net.K, "speed_kmh", 0, false),
    // kit de estacionamento já instalado no carro: distância por sensor, da esquerda para a direita. 255 cm = nada à frente
    RE_1("re_1_cm", "Sensor de ré 1", "cm", 0, 255, Net.RE, null, 0, true),
    RE_2("re_2_cm", "Sensor de ré 2", "cm", 0, 255, Net.RE, null, 0, true),
    RE_3("re_3_cm", "Sensor de ré 3", "cm", 0, 255, Net.RE, null, 0, true),
    RE_4("re_4_cm", "Sensor de ré 4", "cm", 0, 255, Net.RE, null, 0, true),
    // ar-condicionado, etapa 1: só medir
    CABINE_C("cabine_c", "Cabine", "°C", -40, 85, Net.AR, null, 0, false),
    CABINE_UR("cabine_ur", "Umidade da cabine", "%", 0, 100, Net.AR, null, 0, false),
    SAIDA_1("saida_1_c", "Saída de ar 1", "°C", -40, 90, Net.AR, null, 0, false),
    SAIDA_2("saida_2_c", "Saída de ar 2", "°C", -40, 90, Net.AR, null, 0, false);

    /** De onde o dado vem. Prazo de validade por rede: passou disso, não é mais "agora". */
    public enum Net {
        A("Rede de conforto", 2000), B("Rede do motor", 2000), K("Linha K (OBD)", 12_000), RE("Sensores de ré", 700), AR("Ar-condicionado", 15_000);
        public final String label;
        public final long ttlMs;
        Net(String label, long ttlMs) { this.label = label; this.ttlMs = ttlMs; }
    }

    public final String key, label, unit, target;
    public final double min, max;
    /** Diferença aceita na comparação com a fonte atual; 0 em sinal numérico = não há com o que comparar. */
    public final double tolerance;
    public final Net net;
    /** Vai no pacote rápido (5 por segundo): prazo menor. */
    public final boolean fast;

    KitSignal(String key, String label, String unit, double min, double max, Net net, String target, double tolerance, boolean fast) {
        this.key = key;
        this.label = label;
        this.unit = unit;
        this.min = min;
        this.max = max;
        this.net = net;
        this.target = target;
        this.tolerance = tolerance;
        this.fast = fast;
    }

    public long ttlMs() { return fast ? Math.min(net.ttlMs, 1000) : net.ttlMs; }

    /** Sim/não (0 ou 1). */
    public boolean bool() { return unit.isEmpty(); }

    private static final Map<String, KitSignal> BY_KEY = new HashMap<>();
    static { for (KitSignal s : values()) BY_KEY.put(s.key, s); }

    public static KitSignal byKey(String key) { return BY_KEY.get(key); }
}
