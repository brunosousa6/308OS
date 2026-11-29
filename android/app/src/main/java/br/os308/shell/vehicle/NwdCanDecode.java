package br.os308.shell.vehicle;

/**
 * Validação/conversão dos campos brutos do CarInfo da NWD para as unidades do VehicleSnapshot. Funções puras.
 * Valor fora de faixa ou sentinela de "não preenchido" => null (INDISPONÍVEL); nunca inventa valor.
 *
 * Estado de verificação (nada abaixo foi observado em hardware; só código descompilado):
 *  - Faixas: escolhidas pelo 308 OS como filtro de plausibilidade (suposição de engenharia, não vem do jadx).
 *  - Unidades: velocidade em km/h e rotação em rpm são PROVÁVEIS (o SDK trata velocidade > 200 como inválida em
 *    RemoteProtocalPack.packCarInfo; peugeot/binary monta rpm de 16 bits), mas cada fornecedor de caixa CAN tem sua
 *    escala e o carcase configurado na central NÃO foi identificado. Temperatura do líquido (float, mCoolantTemp):
 *    escala/unidade NÃO VERIFICADAS (assumida °C). Tensão (float): volts, PROVÁVEL. A velocidade pode ser
 *    substituída por GPS dentro do serviço NWD (AbsSender.java:546-552; CanConfigUtil.getSpeedSource): NÃO VERIFICADO.
 *  - Freio de mão e setas: 1 = ativo, 0 = inativo é PROVÁVEL (DoorInfo4VolkswagenView compara com 1); outros valores
 *    (inclusive -1 = não preenchido) viram null.
 *  - ACC: 1 = ligado é o que todos os carcases com atribuição fazem ("& 1"); 0 é ambíguo (desligado OU nunca
 *    preenchido) e por isso NÃO é tratado como "ACC desligado".
 *  - Ré (mGear) e portas (mDoorOpen) NÃO são decodificados: codificação de marcha por fornecedor e flag de porta sem
 *    posição; nenhum carcase Peugeot do jadx atribui esses campos.
 */
public final class NwdCanDecode {
    private NwdCanDecode() {}

    public static final float SPEED_MAX_KMH = 300f;
    public static final float RPM_MAX = 10000f;
    public static final float COOLANT_MIN_C = -40f, COOLANT_MAX_C = 215f;
    public static final float BATTERY_MIN_V = 6f, BATTERY_MAX_V = 20f;
    public static final float OUTSIDE_MIN_C = -60f, OUTSIDE_MAX_C = 80f;

    public static Float speedKmh(int raw) { return raw >= 0 && raw <= SPEED_MAX_KMH ? Float.valueOf(raw) : null; }

    public static Float rpm(int raw) { return raw >= 0 && raw <= RPM_MAX ? Float.valueOf(raw) : null; }

    /**
     * 0.0f exato = padrão de campo não inicializado (ambíguo com 0 °C real): indisponível. -40.0f exato = byte 0 do quadro
     * (RaiseCommonCanProtocalUtil.java:324-326 faz byte-40): "sem dado" do carro, não -40 °C reais (STATUS: clt=-40 com
     * 90 °C no painel): indisponível. Faixa válida: (-40, 215].
     */
    public static Float coolantC(float raw) {
        if (Float.isNaN(raw) || raw == 0f || raw <= COOLANT_MIN_C) return null;
        return raw <= COOLANT_MAX_C ? Float.valueOf(raw) : null;
    }

    public static Float batteryV(float raw) {
        if (Float.isNaN(raw)) return null;
        return raw >= BATTERY_MIN_V && raw <= BATTERY_MAX_V ? Float.valueOf(raw) : null;
    }

    /** 1 = ativo, 0 = inativo, qualquer outro (inclusive -1) = sem evidência. */
    public static Boolean flag01(byte raw) { return raw == 1 ? Boolean.TRUE : raw == 0 ? Boolean.FALSE : null; }

    /** Somente 1 prova ACC ligado; 0 é ambíguo e devolve null. */
    public static Boolean accOn(byte raw) { return raw == 1 ? Boolean.TRUE : null; }

    /**
     * Temperatura externa a partir do texto do CarInfo ("25℃", "-3.5℃", "77℉"). Aceita sinal e decimal, depois a
     * unidade (℃/°C/C ou ℉/°F/F; sem unidade = °C). Texto não numérico ("Low", "--") ou fora da faixa => null.
     */
    public static Float outsideC(String text) {
        if (text == null) return null;
        String t = text.trim();
        int i = 0, n = t.length();
        if (i < n && (t.charAt(i) == '-' || t.charAt(i) == '+')) i++;
        int digits = 0;
        while (i < n && Character.isDigit(t.charAt(i))) { i++; digits++; }
        if (i < n && t.charAt(i) == '.') {
            i++;
            while (i < n && Character.isDigit(t.charAt(i))) { i++; digits++; }
        }
        if (digits == 0) return null;
        float v;
        try { v = Float.parseFloat(t.substring(0, i)); } catch (NumberFormatException e) { return null; }
        String unit = t.substring(i).trim();
        // ℉ = ℉, ℃ = ℃, ° = ° (escapes: independe da codificação do compilador)
        boolean fahrenheit = unit.equals("℉") || unit.equalsIgnoreCase("°F") || unit.equalsIgnoreCase("F");
        boolean celsius = unit.isEmpty() || unit.equals("℃") || unit.equalsIgnoreCase("°C") || unit.equalsIgnoreCase("C");
        if (!fahrenheit && !celsius) return null;
        if (fahrenheit) v = (v - 32f) * 5f / 9f;
        return v >= OUTSIDE_MIN_C && v <= OUTSIDE_MAX_C ? Float.valueOf(v) : null;
    }
}
