package br.os308.shell.vehicle;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;

import br.os308.shell.fuel.BsiMeasures;

/**
 * Leitor da BSI (C38, ADR-026, D5 = SÓ CÓDIGO). Máquina de estados sobre um {@link Link} abstrato; todo pedido passa pela
 * {@link BsiGuard} (lista fechada) antes de sair. Regras:
 * <ul>
 * <li>chave de Ajustes desligada: nada é enviado (estado OFF);</li>
 * <li>sem cabo/adaptador PSA DIAG detectado pelo {@link Link}: nada é enviado, estado "aguarda cabo PSA DIAG";</li>
 * <li>só com o carro PARADO (velocidade real e ao vivo conhecida e ~0); desconhecida = tratada como andando; reavaliado antes de
 *     CADA pedido; andando no meio = aborta;</li>
 * <li>no máximo uma leitura ao ligar e uma ao abrir a tela, por viagem ({@link #newTrip});</li>
 * <li>sempre devolve o ELM ao protocolo do motor e confere o OBD ({@link Link#restoreEngine}); se não voltar, o leitor trava;</li>
 * <li>nível pela tabela que a BSI informa; sem tabela, tamanho diferente ou valores que brigam: sem leitura (BsiMeasures);</li>
 * <li>a tabela vem em blocos ({@code n} = contador desde 01); qualquer bloco ruim ou falta de fim = sem tabela, nunca parcial.</li>
 * </ul>
 * NÃO VERIFICADO neste carro: endereços, formato das respostas (61 LID dados / 75 tabela), larguras do bloco C0, unidades de
 * óleo e revisão. Depende de F20/C37. Nome/número/texto nunca existem aqui; nada é registrado em log.
 */
public final class BsiReader {
    /** Enlace com a tomada de diagnóstico. A implementação real só existe depois de F20/C37 (cabo PSA DIAG). */
    public interface Link {
        /** Cabo/adaptador PSA DIAG detectado agora. */
        boolean cablePresent();
        /** Envia UM pedido JÁ validado pela guarda e devolve a resposta em hexadecimal (com ou sem espaços); null/vazio = sem resposta. */
        String exchange(String guardedRequest);
        /** Devolve o ELM ao protocolo do motor e confere que o OBD voltou (prazo 10 s). false = não voltou. */
        boolean restoreEngine();
    }

    /** Sem cabo: nunca presente, nunca envia. */
    public static final Link NO_CABLE = new Link() {
        @Override public boolean cablePresent() { return false; }
        @Override public String exchange(String guardedRequest) { return null; }
        @Override public boolean restoreEngine() { return true; }
    };

    public enum State { OFF, AWAITING_CABLE, WAITING_PARKED, READY, DONE, FAILED, ENGINE_NOT_RESTORED }

    public enum Trigger { POWER_ON, SCREEN_OPEN }

    /** Texto fixo do estado sem cabo (pedido do usuário). */
    public static final String TEXT_AWAITING_CABLE = "aguarda cabo PSA DIAG";

    /** Leitura decodificada (null em cada campo = sem leitura confiável). Valores BRUTOS onde a unidade não é verificada. */
    public static final class Reading {
        public final Double fuelLiters;       // litros exibidos no painel (centésimos de litro na BSI)
        public final Integer oilLevelRaw;     // índice 27, bruto (unidade NÃO VERIFICADA)
        public final Double batteryVolts;     // C0 índice 21, 0,1 V (largura NÃO VERIFICADA)
        public final Integer serviceKmRaw;    // índice 46, bruto
        public final Integer serviceDaysRaw;  // índice 65, bruto
        Reading(Double fuelLiters, Integer oil, Double battery, Integer km, Integer days) {
            this.fuelLiters = fuelLiters; this.oilLevelRaw = oil; this.batteryVolts = battery; this.serviceKmRaw = km; this.serviceDaysRaw = days;
        }
        public boolean any() { return fuelLiters != null || oilLevelRaw != null || batteryVolts != null || serviceKmRaw != null || serviceDaysRaw != null; }
    }

    private final Link link;
    private final double tankCapacityL;
    private State state = State.OFF;
    private Reading last;
    private boolean powerOnDone, screenDone, locked, inSession;
    private int sent, refused, abortedMoving, notParked;

    public BsiReader(Link link, double tankCapacityL) {
        this.link = link == null ? NO_CABLE : link;
        this.tankCapacityL = tankCapacityL;
    }

    private boolean fresh;

    public synchronized State state() { return state; }

    /** Cabo PSA DIAG detectado agora (sem cabo o leitor nunca faz I/O). */
    public synchronized boolean hasCable() { return link.cablePresent(); }

    /** Ainda há cota para este gatilho e o leitor não está travado. */
    public synchronized boolean canAttempt(Trigger t) { return !locked && !(t == Trigger.POWER_ON ? powerOnDone : screenDone); }

    /** Entrega a leitura nova UMA vez (null = nada novo desde a última entrega). */
    public synchronized Reading takeFreshReading() {
        if (!fresh) return null;
        fresh = false;
        return last;
    }
    public synchronized Reading reading() { return last; }
    /** Pedidos enviados à BSI desde que o objeto existe. */
    public synchronized int sentCount() { return sent; }
    /** Pedidos recusados pela guarda (fora da lista ou fora de sessão). */
    public synchronized int refusedCount() { return refused; }
    /** Tentativas recusadas porque o carro não estava parado (nada foi enviado). */
    public synchronized int notParkedCount() { return notParked; }
    public synchronized int abortedMovingCount() { return abortedMoving; }

    /** Nova viagem (ligou): devolve as duas cotas. Não destrava um leitor travado por OBD que não voltou. */
    public synchronized void newTrip() { powerOnDone = false; screenDone = false; }

    /** "Carro parado" = velocidade REAL, ao vivo e conhecida, até 1 km/h. Desconhecida ou simulada = NÃO parado (falha para o lado seguro). */
    public static boolean isParked(boolean live, boolean simulated, Double speedKmh) {
        return live && !simulated && speedKmh != null && !speedKmh.isNaN() && speedKmh <= 1.0;
    }

    /** Texto curto para Ajustes/telas. */
    public synchronized String statusText() {
        switch (state) {
            case OFF: return "desligado";
            case AWAITING_CABLE: return TEXT_AWAITING_CABLE;
            case WAITING_PARKED: return "aguarda o carro parado";
            case READY: return "pronto";
            case DONE: return last != null && last.any() ? "lido" : "sem leitura";
            case FAILED: return "sem leitura";
            case ENGINE_NOT_RESTORED: return "OBD do motor não voltou: leitor travado";
            default: return "";
        }
    }

    /**
     * Uma tentativa. Chamar fora da thread principal quando o enlace for real. {@code enabled} = chave de Ajustes;
     * {@code parked} avaliado antes de cada pedido. Devolve o estado final; nunca lança.
     */
    public synchronized State attempt(Trigger t, boolean enabled, BooleanSupplier parked) {
        if (locked) return state;
        if (!enabled) return state = State.OFF;
        if (!link.cablePresent()) return state = State.AWAITING_CABLE;
        if (t == Trigger.POWER_ON ? powerOnDone : screenDone) return state;   // cota usada: nada novo, mantém o último estado
        if (parked == null || !parked.getAsBoolean()) { notParked++; return state = State.WAITING_PARKED; }
        if (t == Trigger.POWER_ON) powerOnDone = true; else screenDone = true;
        inSession = true;
        boolean restored;
        try {
            last = readAll(parked);
            state = last != null && last.any() ? State.DONE : State.FAILED;
            fresh = last != null && last.any();
        } catch (RuntimeException e) {
            last = null;
            state = State.FAILED;   // qualquer erro do enlace = sem leitura (nada de palpite)
        } finally {
            inSession = false;
            try { restored = link.restoreEngine(); } catch (RuntimeException e) { restored = false; }
        }
        if (!restored) { locked = true; state = State.ENGINE_NOT_RESTORED; }
        return state;
    }

    /**
     * Canal guardado: única saída para o {@link Link}. Fora de uma sessão ou fora da lista fechada, recusa e conta;
     * nada é enviado. Público para que os testes tentem pedidos proibidos.
     */
    public synchronized String send(String raw) {
        if (!inSession) { refused++; return null; }
        String ok;
        try {
            ok = BsiGuard.check(raw);
        } catch (ObdException.Blocked b) {
            refused++;
            return null;
        }
        sent++;
        return link.exchange(ok);
    }

    /** Teto de blocos da tabela (o mesmo da guarda e do MAX_TABLE de tools/c37_bsi_leitura.py). */
    static final int TABLE_MAX_BLOCKS = BsiGuard.TABLE_N_MAX;
    /** Bytes de cabeçalho em cada bloco, depois do 75 (suposto: eco da raiz C0). NÃO VERIFICADO: o log do C37 decide. */
    static final int TABLE_BLOCK_HEADER = 1;

    private Reading readAll(BooleanSupplier parked) {
        byte[] id = body(send(BsiGuard.IDENT), "6180");
        if (id == null || id.length == 0) return null;
        byte[] table = readTable(parked);
        if (table == null) return null;   // sem tabela inteira da BSI: sem leitura
        if (!stillParked(parked)) return null;
        byte[] c9 = body(send(BsiGuard.MEASURES), "61C9");
        if (!stillParked(parked)) return null;
        byte[] c0 = body(send(BsiGuard.ELECTRIC), "61C0");
        Double fuel = null;
        Integer oil = null, km = null, days = null;
        Map<Integer, Long> m = c9 == null ? null : BsiMeasures.decode(BsiMeasures.indexesOf(BsiMeasures.LID, table), c9);
        if (m != null) {
            fuel = BsiMeasures.displayedLiters(m, tankCapacityL);
            oil = asInt(m.get(BsiMeasures.OIL_LEVEL_PCT));
            km = asInt(m.get(BsiMeasures.SERVICE_KM));
            days = asInt(m.get(BsiMeasures.SERVICE_DAYS));
        }
        return new Reading(fuel, oil, c0 == null ? null : battery(BsiMeasures.indexesOf(0xC0, table), c0), km, days);
    }

    /**
     * Pede os blocos n = 01, 02... até o bloco final (PSA-RE: "n from 01 until the answer byte 3 is FF"). O carro é
     * conferido antes de CADA bloco. null = andou, resposta ausente/negativa, bloco sem dados, teto sem bloco final ou
     * tabela vazia.
     */
    private byte[] readTable(BooleanSupplier parked) {
        ByteArrayOutputStream table = new ByteArrayOutputStream();
        for (int n = 1; n <= TABLE_MAX_BLOCKS; n++) {
            if (!stillParked(parked)) return null;
            byte[] block = body(send(BsiGuard.tableRequest(n)), "75");
            if (block == null || block.length <= TABLE_BLOCK_HEADER) return null;
            if (isLastBlock(block)) return table.size() == 0 ? null : table.toByteArray();
            byte[] chunk = tableChunk(block);
            table.write(chunk, 0, chunk.length);
        }
        return null;
    }

    /**
     * Dados de um bloco da tabela ({@code block} = resposta sem o 75). O formato do bloco é NÃO VERIFICADO: aqui se supõe
     * {@link #TABLE_BLOCK_HEADER} byte de cabeçalho e o resto como continuação da tabela. O log do carro (C37) decide.
     */
    static byte[] tableChunk(byte[] block) {
        return Arrays.copyOfRange(block, TABLE_BLOCK_HEADER, block.length);
    }

    /**
     * Bloco final: o byte 3 da resposta (contando o 75) é FF, a mesma leitura de tools/c37_bsi_leitura.py. Os dados do
     * bloco final NÃO entram na tabela. NÃO VERIFICADO: com o cabeçalho suposto, um separador FF que caia no começo de
     * um bloco não se distingue do fim; o último registro fica então sem FF e é recusado. O log do carro (C37) decide.
     */
    static boolean isLastBlock(byte[] block) {
        return block.length > 1 && (block[1] & 0xFF) == 0xFF;
    }

    private boolean stillParked(BooleanSupplier parked) {
        if (parked.getAsBoolean()) return true;
        abortedMoving++;   // andou no meio da leitura: para, sem mais nenhum pedido
        return false;
    }

    /**
     * Tensão da bateria: só quando a tabela do bloco C0 traz EXCLUSIVAMENTE o índice 21 e o bloco tem 1 byte (0,1 V). A largura
     * dos demais índices do C0 NÃO está verificada: qualquer outra forma = sem leitura (nada de palpite). F20/C37 confirma.
     */
    static Double battery(int[] idx, byte[] data) {
        if (idx == null || data == null || idx.length != 1 || idx[0] != 21 || data.length != 1) return null;
        double v = (data[0] & 0xFF) * 0.1;
        return v >= 6.0 && v <= 18.0 ? v : null;
    }

    private static Integer asInt(Long v) { return v == null || v < 0 || v > Integer.MAX_VALUE ? null : (int) (long) v; }

    /** Resposta positiva: começa com o prefixo esperado (hex, sem espaços); devolve os bytes seguintes. null = ausente, não hex, curta. */
    static byte[] body(String reply, String prefix) {
        if (reply == null) return null;
        String h = reply.replace(" ", "").replace("\r", "").replace("\n", "").toUpperCase(Locale.ROOT);
        if (h.length() < prefix.length() || (h.length() & 1) != 0 || !h.startsWith(prefix)) return null;
        byte[] o = new byte[(h.length() - prefix.length()) / 2];
        for (int i = 0; i < o.length; i++) {
            int hi = Character.digit(h.charAt(prefix.length() + 2 * i), 16), lo = Character.digit(h.charAt(prefix.length() + 2 * i + 1), 16);
            if (hi < 0 || lo < 0) return null;
            o[i] = (byte) (hi << 4 | lo);
        }
        return o;
    }
}
