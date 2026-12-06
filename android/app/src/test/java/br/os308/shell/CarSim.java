package br.os308.shell;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import br.os308.shell.vehicle.ElmTransport;

/**
 * ELM327 falso dos testes de campo (SINTÉTICO, não é captura): cada comando consome {@code latencyMs} do relógio falso
 * (campo 2026-12-04: ~420 ms de mediana, também no NO DATA), responde por tabela e pode falhar de forma determinística:
 * NO DATA intermitente (semente fixa), mudo total, timeout (sem prompt) e queda de socket.
 */
class CarSim extends ElmTransport {
    final FakeMono clk;
    long latencyMs = 420;
    long timeoutCostMs = 2000;
    final Map<String, String> answers = new HashMap<>();
    final Set<String> timeoutCmds = new HashSet<>();
    final List<String> sent = new ArrayList<>();
    /** Probabilidade de NO DATA nos PIDs que respondem (0 = nunca). */
    double noDataRate;
    /** Tudo NO DATA (ELM/ECU mudo); ATZ restaura se {@link #atzRestores}. */
    volatile boolean allNoData;
    boolean atzRestores = true;
    /** Resposta enquanto {@link #allNoData}: "NO DATA" ou, p.ex., "SEARCHING...\rUNABLE TO CONNECT" (campo 2026-12-05). */
    String muteReply = "NO DATA";
    /** Próximas aberturas/envios lançam erro de transporte enquanto true. */
    volatile boolean linkDown;
    /** Mensagem do erro de escrita enquanto {@link #linkDown} (campo: "Broken pipe" = a GOC fechou o socket). */
    volatile String linkDownMsg = "socket caiu (teste)";
    volatile int closes, opens;
    private final Random rnd = new Random(308);
    private final Deque<byte[]> out = new ArrayDeque<>();
    private final Deque<byte[]> late = new ArrayDeque<>();
    private boolean lateGate;

    // ---- modelo de protocolo do ELM (Digital Twin; desligado por padrão: ATDPN = "A0", AT* = "OK" como antes)
    /** Liga o modelo: ATDPN = A0 até o 1º DATA, depois "A"+realProto (automático) ou o dígito (ATSPn fixo). */
    boolean dpnModel;
    /** Protocolo real da ECU (só fixture de teste; o código de produção nunca presume um). */
    String realProto = "6";
    /** Protocolo do ELM: "0" = automático; "1".."9" = fixo (ATSPn). Volta a "0" no ATZ. */
    String curProto = "0";
    boolean dataServed;
    /** Eco ligado mesmo depois do ATE0 (clone ruim): a resposta repete o comando. */
    boolean echo;
    /** Busca de protocolo: o 1º DATA em modo automático custa isto (SEARCHING...). 0 = sem busca. */
    long firstDataSearchMs;
    /** Resposta de PID quando o protocolo fixo não é o real. */
    String wrongProtoReply = "UNABLE TO CONNECT";

    CarSim(FakeMono clk) { this.clk = clk; }

    @Override public boolean isSimulated() { return false; }
    @Override public String kind() { return "carsim"; }
    /** Se não-nulo, open() lança Transport com esta mensagem (ex.: vaga SPP presa, operação pendente). */
    volatile String openFail;
    /** Com openFail: a falha é "prazo esgotou e deixou a thread do socket viva" (BLOCKED até nova geração). */
    volatile boolean openFailAbandoned;
    volatile int openAttempts;

    @Override public void open() {
        openAttempts++;
        if (openFail != null) {
            br.os308.shell.vehicle.ObdException.Transport e = new br.os308.shell.vehicle.ObdException.Transport(openFail);
            throw openFailAbandoned ? e.abandoned() : e;
        }
        if (linkDown) throw new br.os308.shell.vehicle.ObdException.Transport("socket fechado (teste)");
        opens++;
    }
    @Override public void close() { closes++; }

    @Override protected void writeRaw(byte[] data) {
        if (linkDown) throw new br.os308.shell.vehicle.ObdException.Transport(linkDownMsg);
        if (muted()) { clk.advance(timeoutCostMs); return; }   // adaptador sem resposta nenhuma (nem prompt)
        String cmd = new String(data, StandardCharsets.US_ASCII).trim();
        sent.add(cmd);
        if (timeoutCmds.contains(cmd)) {
            // ELM lento: nada dentro do prazo (a 1ª leitura volta vazia); a resposta e o '>' chegam depois, e é isso que a
            // ressincronização drena. Sem o '>' o ELM não aceita comando novo (regra do ElmSession, 2026-12-05).
            clk.advance(timeoutCostMs);
            lateGate = true;
            late.add("NO DATA\r\r>".getBytes(StandardCharsets.US_ASCII));
            return;
        }
        clk.advance(latency());
        String a;
        if (cmd.startsWith("AT")) {
            a = cmd.equals("ATZ") ? "ELM327 v1.5" : cmd.equals("ATDPN") ? "A0" : "OK";
            if (cmd.equals("ATZ") && atzRestores) allNoData = false;
            if (dpnModel) {
                if (cmd.equals("ATZ")) { curProto = "0"; dataServed = false; }
                else if (cmd.startsWith("ATSP") && cmd.length() == 5) curProto = cmd.substring(4);
                else if (cmd.equals("ATDPN")) a = curProto.equals("0") ? (dataServed ? "A" + realProto : "A0") : curProto;
            }
        } else if (dpnModel && !curProto.equals("0") && !curProto.equals(realProto)) {
            a = wrongProtoReply;                                    // protocolo fixo errado: a ECU não entende
        } else if (allNoData) {
            a = muteReply;
        } else {
            a = answers.get(cmd);
            if (a == null || (noDataRate > 0 && !cmd.startsWith("0100") && !cmd.startsWith("0120") && !cmd.startsWith("0140")
                    && rnd.nextDouble() < noDataRate)) a = "NO DATA";
        }
        if (dpnModel && !cmd.startsWith("AT") && a.startsWith("41")) {
            if (curProto.equals("0") && !dataServed && firstDataSearchMs > 0) {
                clk.advance(firstDataSearchMs);
                a = "SEARCHING..."+"\r" + a;
            }
            dataServed = true;
        }
        out.add(((echo ? cmd + "\r" : "") + a + "\r\r>").getBytes(StandardCharsets.US_ASCII));
    }

    @Override protected byte[] readRaw(long timeoutMs) {
        if (lateGate) { lateGate = false; return new byte[0]; }
        if (!out.isEmpty()) return out.poll();
        return late.isEmpty() ? new byte[0] : late.poll();
    }

    /** Latência do próximo comando (ms); subclasses de perfil variam. */
    protected long latency() { return latencyMs; }

    /** true = o adaptador não responde nada (silêncio total, sem prompt). */
    protected boolean muted() { return false; }

    int count(String c) { int n = 0; for (String s : sent) if (s.equals(c)) n++; return n; }

    /** O carro do 308 como medido: responde 0C 0D 0B 0F 04 11 05 06 07 0E 01 21 (e o bitmap); nunca 10 2F 42 46. */
    static CarSim car308(FakeMono clk) {
        CarSim f = new CarSim(clk);
        f.answers.put("0100", "41 00 9E 3E 80 01");        // 01 04 05 | 0B 0C 0D 0E 0F | 11 | 20 (sem 10)
        f.answers.put("0120", "41 20 80 00 00 01");        // 21 | 40
        f.answers.put("0140", "41 40 00 00 00 00");
        f.answers.put("010C", "41 0C 0C 80");              // 800 rpm
        f.answers.put("010D", "41 0D 28");                 // 40 km/h
        f.answers.put("010B", "41 0B 23");                 // 35 kPa
        f.answers.put("010F", "41 0F 3C");                 // 20 C
        f.answers.put("0104", "41 04 33");                 // ~20 %
        f.answers.put("0111", "41 11 26");                 // ~15 %
        f.answers.put("0105", "41 05 82");                 // 90 C
        f.answers.put("0106", "41 06 80");
        f.answers.put("0107", "41 07 80");
        f.answers.put("010E", "41 0E 90");
        f.answers.put("0101", "41 01 00 07 65 04");        // MIL apagada, sem códigos
        f.answers.put("0121", "41 21 00 0A");
        return f;
    }
}
