package br.os308.shell.media;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Leitura tipada, SOMENTE LEITURA, do ajuste de áudio ATIVO segundo a NWD: {@code SettingFeature.getAudioParam(type)} (Binder tx 7).
 * Puro (sem android.*): a porta {@link Port} faz a transação; aqui ficam a allowlist, o prazo, os erros explícitos e a comparação
 * "ativo x gravado".
 *
 * <p>Fonte (CONFIRMADO_EM_FONTE): {@code com.nwd.setting.service SettingFeature.java:91} ({@code TRANSACTION_getAudioParam = 7}),
 * stub {@code :188-193} ({@code enforceInterface; getAudioParam(readInt); writeNoException; writeInt}), proxy {@code :491-503}.
 * Semântica em {@code McuAudioManager.java:274-334}: com {@code arm_ctrl_ic == 1}, os tipos 0/1/2 devolvem o valor da TABELA do
 * preset ativo ({@link #presetTone}); os demais tipos devolvem a memória do serviço ({@code mAudioParam[type]}). Não é leitura do
 * chip: a NWD só reflete o que ela mesma gravou (NAO_VERIFICADO no hardware).
 *
 * <p>Nunca escreve Settings nem simula leitura: sem canal/permissão/guarda liberado o resultado é "ativo não confirmado".
 */
public final class NativeAudioActiveRead {
    /** Tipos que podem ser lidos (nunca 7/14/31...). */
    public static final int[] ALLOWED = {0, 1, 2, 5, 12, 13, 17};
    /** Prazo total de uma rodada de leituras (a conexão ao serviço já espera até 2 s). */
    public static final long TIMEOUT_MS = 3000;

    private NativeAudioActiveRead() { }

    public static boolean allowed(int type) {
        for (int t : ALLOWED) if (t == type) return true;
        return false;
    }

    /** Por que uma leitura não trouxe valor. */
    public enum Status { OK, GUARD_REFUSED, UNAVAILABLE, TIMEOUT, ERROR, NOT_ALLOWED }

    /** Uma leitura. {@code value} só existe com {@link Status#OK}. */
    public static final class Reading {
        public final int type;
        public final Status status;
        public final Integer value;
        public final String detail;

        private Reading(int type, Status status, Integer value, String detail) {
            this.type = type;
            this.status = status;
            this.value = value;
            this.detail = detail == null ? "" : detail;
        }

        public static Reading ok(int type, int value) { return new Reading(type, Status.OK, Integer.valueOf(value), ""); }

        public static Reading fail(int type, Status s, String detail) { return new Reading(type, s == Status.OK ? Status.ERROR : s, null, detail); }
    }

    /** Porta da transação (produção: guarda + link do {@code NwdMediaControl}). Nunca lança; bloqueante; fora da main. */
    public interface Port {
        Reading read(int type);

        /** Relógio monotônico em ms. */
        long now();
    }

    /** Resultado de uma rodada. */
    public static final class Result {
        /** Valores lidos (só os OK), ordenados por tipo. */
        public final Map<Integer, Integer> values;
        public final List<Reading> failures;
        /** Resumo do que impediu a leitura completa (vazio = tudo lido). */
        public final String detail;

        Result(Map<Integer, Integer> values, List<Reading> failures, String detail) {
            this.values = Collections.unmodifiableMap(values);
            this.failures = Collections.unmodifiableList(failures);
            this.detail = detail;
        }

        /** Todos os tipos da allowlist lidos. */
        public boolean complete() { return values.size() == ALLOWED.length; }

        public boolean any() { return !values.isEmpty(); }

        public Integer get(int type) { return values.get(Integer.valueOf(type)); }

        public static Result unconfirmed(String why) {
            return new Result(new TreeMap<Integer, Integer>(), new ArrayList<Reading>(), why == null ? "" : why);
        }
    }

    /**
     * Lê toda a allowlist em ordem. Para na primeira recusa do guarda ou indisponibilidade (não insiste) e respeita {@link #TIMEOUT_MS}
     * (os tipos restantes viram TIMEOUT). Tipo fora da allowlist nunca chega à porta.
     */
    public static Result readAll(Port port) { return read(port, ALLOWED, TIMEOUT_MS); }

    public static Result read(Port port, int[] types, long timeoutMs) {
        TreeMap<Integer, Integer> values = new TreeMap<>();
        List<Reading> fails = new ArrayList<>();
        if (port == null) return Result.unconfirmed("sem canal de leitura");
        long end = port.now() + timeoutMs;
        String stop = "";
        for (int t : types) {
            if (!allowed(t)) { fails.add(Reading.fail(t, Status.NOT_ALLOWED, "tipo " + t + " fora da lista de leitura")); continue; }
            if (!stop.isEmpty()) continue;
            if (port.now() > end) { fails.add(Reading.fail(t, Status.TIMEOUT, "prazo de " + timeoutMs + " ms esgotado")); stop = "prazo esgotado"; continue; }
            Reading r;
            try {
                r = port.read(t);
            } catch (RuntimeException e) {
                r = Reading.fail(t, Status.ERROR, e.getClass().getSimpleName());
            }
            if (r == null) r = Reading.fail(t, Status.ERROR, "sem resposta");
            if (r.status == Status.OK && r.value != null) values.put(Integer.valueOf(t), r.value);
            else {
                fails.add(r);
                if (r.status == Status.GUARD_REFUSED || r.status == Status.UNAVAILABLE || r.status == Status.TIMEOUT) stop = r.detail.isEmpty() ? r.status.name() : r.detail;
            }
        }
        String detail = values.size() == types.length ? "" : stop.isEmpty() && !fails.isEmpty() ? fails.get(0).detail : stop;
        return new Result(values, fails, detail);
    }

    /**
     * Valor da TABELA do preset (1..5) para um tipo de tom (0 agudos, 1 médios, 2 graves), como a NWD o devolve com arm_ctrl_ic == 1
     * ({@code McuAudioManager.getAudioParamArm}, {@code :285-334}); -1 = preset 0 (vale a memória) ou tipo fora de 0..2.
     */
    public static int presetTone(int preset, int type) {
        if (preset < 1 || preset > 5) return -1;
        switch (type) {
            case 0: return new int[] {7, 5, 11, 10, 9}[preset - 1];
            case 1: return new int[] {7, 11, 6, 6, 5}[preset - 1];
            case 2: return new int[] {7, 5, 11, 5, 8}[preset - 1];
            default: return -1;
        }
    }

    /**
     * Compara o ativo com um perfil gravado. Preset, fader, balanço e loudness comparam direto. Tons (0/1/2): com preset gravado 0
     * comparam com a memória gravada; com preset 1..5 o ativo esperado é o da tabela do preset (e só se o ativo também está nele).
     * @return chaves legíveis que diferem (vazio = confere); só os tipos efetivamente lidos e gravados entram.
     */
    public static List<String> diff(Result active, NwdEqBaseline rec) {
        List<String> d = new ArrayList<>();
        if (active == null || rec == null) return d;
        cmp(d, "preset", active.get(5), rec.eq);
        cmp(d, "fader", active.get(12), rec.fader);
        cmp(d, "balanço", active.get(13), rec.balance);
        cmp(d, "loudness", active.get(17), rec.loudness);
        Integer p = rec.eq;
        boolean activeInPreset = p != null && p.intValue() != 0 && active.get(5) != null && active.get(5).equals(p);
        String[] names = {"agudos", "médios", "graves"};
        Integer[] recTone = {rec.treble, rec.tenor, rec.bass};
        for (int t = 0; t < 3; t++) {
            Integer av = active.get(t);
            if (av == null) continue;
            if (p != null && p.intValue() == 0) cmp(d, names[t], av, recTone[t]);
            else if (activeInPreset && presetTone(p.intValue(), t) >= 0) cmp(d, names[t], av, Integer.valueOf(presetTone(p.intValue(), t)));
        }
        return d;
    }

    private static void cmp(List<String> out, String name, Integer active, Integer rec) {
        if (active == null || rec == null) return;
        if (!active.equals(rec)) out.add(name + " " + active + "≠" + rec);
    }

    /**
     * Frase curta para a tela: ativo (o que a NWD reporta) x gravado (o perfil confirmado), ou "ativo não confirmado" com o motivo.
     * Nunca afirma efeito sonoro.
     */
    public static String summary(Result active, NwdEqBaseline recorded) {
        if (active == null) return "Ativo: não consultado ainda.";
        if (!active.any()) {
            String why = active.detail.isEmpty() ? "" : " (" + (active.detail.length() > 40 ? active.detail.substring(0, 39) + "…" : active.detail) + ")";
            return "Gravado: " + recordedLabel(recorded) + ". Ativo (NWD): não confirmado" + why + ".";
        }
        StringBuilder b = new StringBuilder("Ativo (NWD, não é o chip): ");
        String[] lbl = {"ag", "méd", "gr"};
        for (int t = 0; t < 3; t++) if (active.get(t) != null) b.append(lbl[t]).append(' ').append(active.get(t)).append(" · ");
        if (active.get(5) != null) b.append("preset ").append(active.get(5)).append(" · ");
        if (active.get(17) != null) b.append("loud ").append(active.get(17));
        if (!active.complete()) b.append(" (parcial: ").append(active.detail.isEmpty() ? "leitura incompleta" : active.detail).append(')');
        if (recorded == null) return b.append(". Sem Meu Som gravado.").toString();
        List<String> diff = diff(active, recorded);
        return b.append(diff.isEmpty() ? ". Confere com o gravado." : ". Difere do gravado: " + join(diff) + ".").toString();
    }

    /** Perfil gravado em poucas palavras ("preset 0 · ag 9 · gr 4 · fader 7 · bal 7 · loud 1"); "nenhum Meu Som" se não há. */
    public static String recordedLabel(NwdEqBaseline r) {
        if (r == null) return "nenhum Meu Som";
        StringBuilder b = new StringBuilder();
        if (r.eq != null) b.append("preset ").append(r.eq);
        if (r.treble != null) b.append(b.length() == 0 ? "" : " · ").append("ag ").append(r.treble);
        if (r.bass != null) b.append(b.length() == 0 ? "" : " · ").append("gr ").append(r.bass);
        if (r.fader != null) b.append(b.length() == 0 ? "" : " · ").append("fader ").append(r.fader);
        if (r.balance != null) b.append(b.length() == 0 ? "" : " · ").append("bal ").append(r.balance);
        if (r.loudness != null) b.append(b.length() == 0 ? "" : " · ").append("loud ").append(r.loudness);
        return b.toString();
    }

    private static String join(List<String> l) {
        StringBuilder b = new StringBuilder();
        for (String s : l) b.append(b.length() == 0 ? "" : ", ").append(s);
        return b.toString();
    }
}
