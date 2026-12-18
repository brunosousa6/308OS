package br.os308.shell.vehicle;

import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Relógio do painel (C42, campo F21) — lógica PURA, sem Android: a hora civil entra por um relógio INJETADO
 * ({@link WallClock}); a lógica nunca lê {@code System.currentTimeMillis} direto (a JVM de teste enxergaria isso).
 *
 * <p>Fato de campo que motiva o cartão: com o perfil atual ({@code …_all_m}), a PRÓPRIA NWD envia a hora do Android à
 * caixa Raise no quadro 0xA6 quando a hora muda (TIME_SET) e no tique de cada minuto — confirmado em 15/12/2026
 * (logcat_part11.txt: 67 envios coerentes, minuto a minuto, com o carimbo de hora da própria linha;
 * docs/research/CAN_TRIPA_RELOGIO_TENSAO_20261216.md §D). O 308 OS NÃO envia quadro nenhum (Vehicle API somente leitura,
 * ADR-004): o trabalho é a hora do ANDROID estar certa. O efeito do 0xA6 no visor superior segue NÃO CONFIRMADO — por
 * isso a tela pede a conferência no visor (aceite do C42).
 *
 * <p>Regras do aceite (C42), todas testáveis na JVM:
 * <ul>
 *   <li>SEM referência confiável (GPS fix ou hora do celular) o resultado é NÃO VERIFICADO — nunca "hora certa".</li>
 *   <li>Central que ligou com DATA ANTIGA (antes de {@code EARLIEST_PLAUSIBLE_MS} = 2024-01-01 UTC, piso do contrato)
 *       nunca vira "hora certa": AVISO para ajustar — o 0xA6 levaria essa data ao visor. (Piso "antes do build" exigiria
 *       carimbo de build fora dos arquivos do cartão: fica como pendência documentada.)</li>
 *   <li>Diferença ACIMA de 1 min da referência: AVISO para ajustar (tela nativa do Android, Settings.ACTION_DATE_SETTINGS).</li>
 * </ul>
 *
 * <p>O app ainda NÃO tem fonte de hora confiável (VehicleApi: "GPS: sem fonte compartilhada ainda"; sem hora do celular):
 * a tela passa {@code null} e o resultado honesto é "não verificado". A {@link Reference} entra por parâmetro para a
 * fonte que vier (GPS fix ou celular), com hora DA AMOSTRA e idade da amostra — a comparação projeta a amostra para agora
 * ({@code epoch + idade}); amostra velha demais não é confiável.
 *
 * <p>Decodificação do quadro 0xA6 ({@link #decodeA6}): moldura FD confirmada em campo 2026-12-06 ({@link NwdTripFrame},
 * idêntica no 0x7D), payload do 0xA6 confirmado em 15/12/2026 — {@code FD 08 A6 aa mm dd hh mi ck} com ano = 2000+aa,
 * mês, dia, hora e minuto (hora LOCAL do carro) e ck = soma(len..payload) &amp; 0xFF. Amostras reais: {@code FD08A61A0C0F131C12}
 * = 15/12/2026 19:28 (linha 96870, logo após TIME_SET 19:28:20) e {@code FD08A61A0C0F131D13} = 19:29 (linha 98024).
 * Quadro com moldura, soma ou valores impossíveis NÃO decodifica (null) — nada é inventado.
 */
public final class PanelClockCheck {

    /** Diferença acima da qual o resultado avisa e pede o ajuste (cartão C42: "acima de 1 min"). */
    public static final long TOLERANCE_MS = 60_000L;

    /** Piso plausível de hora civil: antes disto (2024-01-01T00:00:00Z) é data antiga de boot — nunca "hora certa". */
    public static final long EARLIEST_PLAUSIBLE_MS = 1_704_067_200_000L;

    /** Idade máxima aceitável da amostra de referência; acima disso a projeção fica incerta e a referência não é usada. */
    public static final long REF_MAX_AGE_MS = 30 * 60_000L;

    /** Relógio de parede (hora civil, ms) injetável — mesma forma do {@code NwdTripLog.WallClock}, público para tela e testes. */
    public interface WallClock { long nowMs(); }

    /** Produção: hora civil do Android. A LÓGICA nunca lê o sistema direto — só esta borda. */
    public static final WallClock SYSTEM_WALL = new WallClock() {
        @Override public long nowMs() { return System.currentTimeMillis(); }
    };

    /** Referência de hora confiável (GPS fix ou hora do celular): hora civil NO INSTANTE DA AMOSTRA e idade da amostra. */
    public static final class Reference {
        /** Rótulo curto para exibir ("GPS", "celular"); nulo/vazio vira "referência". */
        public final String origin;
        /** Hora civil (ms) da amostra — não a hora "de agora". */
        public final long epochMs;
        /** Idade da amostra (ms, ≥ 0): quanto tempo atrás a referência foi obtida. */
        public final long ageMs;

        public Reference(String origin, long epochMs, long ageMs) {
            this.origin = origin;
            this.epochMs = epochMs;
            this.ageMs = ageMs;
        }
    }

    /** Situação do relógio do Android frente ao que o 0xA6 enviaria ao painel. */
    public enum Status {
        /** Confere com a referência dentro de 1 min (único caminho que afirma "confere"). */
        MATCHES_REFERENCE,
        /** Diferença acima de 1 min: avisar e abrir o ajuste de hora. */
        OFF_MORE_THAN_TOLERANCE,
        /** Data antiga (boot sem GPS, antes de 2024): avisar e abrir o ajuste — nunca "hora certa" (aceite do C42). */
        STALE_BOOT_DATE,
        /** Sem referência confiável: NÃO verificado — nunca "hora certa" (aceite do C42). */
        UNVERIFIED_NO_REFERENCE
    }

    /** Fotografia imutável da verificação (texto pronto para a tela; nada disto vai para log ou caixa-preta). */
    public static final class Result {
        public final Status status;
        /** Android − referência projetada para agora (ms); {@link Long#MIN_VALUE} quando não houve comparação. */
        public final long diffMs;
        /** true = avisar e abrir o ajuste de hora do Android (a tela usa Settings.ACTION_DATE_SETTINGS). */
        public final boolean openTimeSettings;
        /** Linha pronta para a tela (pt-BR). */
        public final String text;

        Result(Status status, long diffMs, boolean openTimeSettings, String text) {
            this.status = status;
            this.diffMs = diffMs;
            this.openTimeSettings = openTimeSettings;
            this.text = text;
        }
    }

    private final WallClock wall;

    /** A tela injeta {@link #SYSTEM_WALL}; os testes injetam o relógio falso — a lógica nunca lê o sistema direto. */
    public PanelClockCheck(WallClock wall) { this.wall = wall; }

    /** Hora civil do relógio injetado (para exibir "agora" sem ler o sistema na view). */
    public long nowWallMs() { return wall.nowMs(); }

    /** Verificação completa com a hora do relógio injetado; {@code ref} null = sem fonte no app hoje. */
    public Result check(Reference ref) { return evaluate(wall.nowMs(), ref); }

    /**
     * Lógica PURA (a hora entra por parâmetro): decide a situação do relógio do Android. Data antiga tem PRIORIDADE sobre a
     * comparação (o fato acionável é o boot sem GPS — com ou sem referência, nunca vira "confere"). Sem transmissão, sem
     * leitura — quem chama é a tela (CanBoxScreen), que mostra o resultado e o último 0xA6 VISTO no log.
     */
    public static Result evaluate(long androidWallMs, Reference ref) {
        if (androidWallMs < EARLIEST_PLAUSIBLE_MS) {
            return new Result(Status.STALE_BOOT_DATE, Long.MIN_VALUE, true,
                    "Aviso: data antiga (antes de 2024 — provável boot sem GPS). O quadro 0xA6 enviaria essa data ao "
                            + "visor. Ajuste a hora do Android.");
        }
        if (!trustworthy(ref)) {
            return new Result(Status.UNVERIFIED_NO_REFERENCE, Long.MIN_VALUE, false,
                    "Não verificado: sem referência de hora confiável (GPS ou celular) — o app NÃO afirma que a hora "
                            + "está certa.");
        }
        long expectedNow = ref.epochMs + ref.ageMs;   // amostra projetada para agora
        long diff = androidWallMs - expectedNow;
        String origin = ref.origin == null || ref.origin.isEmpty() ? "referência" : ref.origin;
        if (Math.abs(diff) > TOLERANCE_MS) {
            return new Result(Status.OFF_MORE_THAN_TOLERANCE, diff, true,
                    "Aviso: a hora do Android está " + (diff > 0 ? "adiantada" : "atrasada") + " em " + durText(diff)
                            + " frente à referência (" + origin + "). O quadro 0xA6 levaria essa hora ao visor. "
                            + "Ajuste a hora do Android.");
        }
        return new Result(Status.MATCHES_REFERENCE, diff, false,
                "Confere com a referência (" + origin + "): diferença de " + durText(diff) + ".");
    }

    /** Referência usável: existe, idade não negativa e dentro do prazo, hora plausível (piso 2024-01-01 UTC). */
    static boolean trustworthy(Reference ref) {
        if (ref == null) return false;
        if (ref.ageMs < 0 || ref.ageMs > REF_MAX_AGE_MS) return false;
        return ref.epochMs >= EARLIEST_PLAUSIBLE_MS;
    }

    /** Duração para texto: "45 s", "5 min 03 s" (valor absoluto; a direção vai no texto do resultado). */
    public static String durText(long ms) {
        long s = Math.abs(ms) / 1000L;
        if (s < 60) return s + " s";
        return String.format(Locale.ROOT, "%d min %02d s", s / 60, s % 60);
    }

    // ------------------------------------------------------------------ quadro 0xA6 (envio NWD → caixa; confirmado em campo)

    /** Quadro 0xA6 decodificado: data e hora LOCAL do carro que a NWD enviou à caixa. */
    public static final class A6 {
        public final int year, month, day, hour, minute;

        A6(int year, int month, int day, int hour, int minute) {
            this.year = year;
            this.month = month;
            this.day = day;
            this.hour = hour;
            this.minute = minute;
        }

        /** Data/hora civil (ms) no fuso dado; null em data impossível (ex.: 31/02 — o byte permite, o calendário não). */
        public Long epochMs(TimeZone tz) {
            try {
                Calendar c = Calendar.getInstance(tz);
                c.setLenient(false);
                c.clear();
                c.set(year, month - 1, day, hour, minute, 0);
                return c.getTimeInMillis();
            } catch (RuntimeException e) {
                return null;
            }
        }

        /** "dd/mm/aaaa hh:mm" (hora local do painel que o quadro carrega). */
        public String text() {
            return String.format(Locale.ROOT, "%02d/%02d/%04d %02d:%02d", day, month, year, hour, minute);
        }
    }

    /**
     * Decodifica um quadro 0xA6 íntegro ({@code FD 08 A6 aa mm dd hh mi ck}, 9 bytes; ck = soma(len..payload) &amp; 0xFF,
     * mesma moldura confirmada em campo). Ano = 2000+aa. Valida moldura, soma e faixas (mês 1–12, dia 1–31, hora 0–23,
     * minuto 0–59); qualquer coisa fora disso NÃO decodifica (null). Data antiga DENTRO da faixa decodifica normal —
     * ver a hora errada que foi enviada é exatamente o objetivo do cartão.
     */
    public static A6 decodeA6(String hex) {
        int[] b = bytes(hex);
        if (b == null || b.length != 9 || b[0] != 0xFD || b[1] != 0x08 || b[2] != 0xA6) return null;
        int sum = 0;
        for (int i = 1; i < 8; i++) sum += b[i];
        if ((sum & 0xFF) != b[8]) return null;   // soma errada nunca é valor (mesma regra do livro C39)
        int month = b[4], day = b[5], hour = b[6], minute = b[7];
        if (month < 1 || month > 12 || day < 1 || day > 31 || hour > 23 || minute > 59) return null;
        return new A6(2000 + b[3], month, day, hour, minute);
    }

    /** Hex → bytes (mesma regra do livro; null em hex nulo, comprimento ímpar ou dígito inválido). */
    private static int[] bytes(String hex) {
        if (hex == null) return null;
        String h = hex.trim();
        if ((h.length() & 1) != 0) return null;
        int n = h.length() / 2;
        int[] b = new int[n];
        for (int i = 0; i < n; i++) {
            int hi = Character.digit(h.charAt(i * 2), 16), lo = Character.digit(h.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) return null;
            b[i] = hi << 4 | lo;
        }
        return b;
    }
}
