package br.os308.shell.vehicle;

import java.util.List;
import java.util.Locale;

/**
 * Exportação LIMITADA do diagnóstico OBD (P2-06, schema {@code obd_export/1}), lida por {@code tools/obd_goals.py}. Pura (JVM).
 *
 * <p>O anel de {@link ObdRequestLog#CAP} comandos NÃO é histórico completo: {@code coverage} declara total, retidos, descartados
 * pelo teto e apagados; {@code complete=false} sempre que houve perda. A janela longa (30 min) vem da captura de logcat
 * (308os.obdraw / 308os.obd com os marcadores {@code obd_conn} e {@code obd_speed}), não daqui.
 *
 * <p>Privacidade no ponto de saída: a resposta bruta (mesmo mascarada) NÃO é exportada; o transporte sai só como tipo (sem MAC/host);
 * identificadores de modo 09 nunca entram (o anel já os omite e aqui só saem cmd/classe/tempos). Tempos em relógio MONOTÔNICO
 * (robustos a troca de horário); o epoch é só informativo. A proveniência é "replay" para transporte simulado e "desconhecida"
 * caso contrário: o app NUNCA se declara "campo" (isso é decisão humana na análise).
 */
public final class ObdExport {
    public static final String SCHEMA = "obd_export/1";

    private ObdExport() {}

    /** Metadados da exportação. {@code provenance}: replay | sintetico | desconhecida. */
    public static final class Meta {
        final String apk, commit, profile, sessionId, provenance, transportKind;
        final boolean simulated;
        final int connectionId, reinitSeq;
        final long epochNowMs, monoNowMs;

        public Meta(String apk, String commit, String profile, String sessionId, String provenance, boolean simulated,
                    String transportKind, String ignoredTransportId, int connectionId, int reinitSeq, long epochNowMs, long monoNowMs) {
            this.apk = apk;
            this.commit = commit;
            this.profile = profile;
            this.sessionId = sessionId;
            this.provenance = provenance;
            this.simulated = simulated;
            this.transportKind = transportKind;     // o identificador do transporte (MAC/host) é descartado de propósito
            this.connectionId = connectionId;
            this.reinitSeq = reinitSeq;
            this.epochNowMs = epochNowMs;
            this.monoNowMs = monoNowMs;
        }
    }

    public static String toJson(Meta m, List<ObdRequestLog.Entry> tx, long total, long dropped, long cleared, ObdLayers layers,
                                List<ObdScheduler.SpeedEdge> edges, long edgesDropped) {
        StringBuilder b = new StringBuilder(2048 + tx.size() * 110);
        long w0 = tx.isEmpty() ? m.monoNowMs : tx.get(0).startMs;
        long w1 = tx.isEmpty() ? m.monoNowMs : tx.get(tx.size() - 1).endMs;
        b.append("{\n");
        kv(b, "schema", SCHEMA).append(",\n");
        kv(b, "apk", m.apk).append(",\n");
        kv(b, "commit", m.commit).append(",\n");
        kv(b, "profile", m.profile).append(",\n");
        kv(b, "session_id", m.sessionId).append(",\n");
        b.append("\"connection_id\":").append(m.connectionId).append(",\n");
        b.append("\"reinit_seq\":").append(m.reinitSeq).append(",\n");
        kv(b, "provenance", m.provenance).append(",\n");
        b.append("\"simulated\":").append(m.simulated).append(",\n");
        b.append("\"transport\":{");
        kv(b, "kind", m.transportKind == null ? "none" : m.transportKind).append("},\n");
        b.append("\"window\":{\"start_mono_ms\":").append(w0).append(",\"end_mono_ms\":").append(w1)
                .append(",\"export_mono_ms\":").append(m.monoNowMs)
                .append(",\"start_epoch_ms\":").append(m.epochNowMs - (m.monoNowMs - w0))
                .append(",\"end_epoch_ms\":").append(m.epochNowMs - (m.monoNowMs - w1))
                .append(",\"export_epoch_ms\":").append(m.epochNowMs).append("},\n");
        boolean complete = dropped == 0 && cleared == 0;
        b.append("\"coverage\":{\"ring_cap\":").append(ObdRequestLog.CAP).append(",\"retained\":").append(tx.size())
                .append(",\"total\":").append(total).append(",\"dropped\":").append(dropped).append(",\"cleared\":").append(cleared)
                .append(",\"complete\":").append(complete).append(",");
        kv(b, "note", "anel de " + ObdRequestLog.CAP + " comandos, nao e historico completo; janela longa = logcat").append("},\n");
        b.append("\"layers\":{");
        kv(b, "level", layers.level()).append(",\"transport_open\":").append(layers.transportOpen)
                .append(",\"elm_responding\":").append(layers.elmResponding)
                .append(",\"protocol_confirmed\":").append(layers.protocolConfirmed)
                .append(",\"live\":").append(layers.live).append(",\"valid_pids\":").append(layers.validPids)
                .append(",\"last_valid_age_ms\":").append(layers.lastValidAgeMs).append("},\n");
        b.append("\"transactions\":[");
        for (int i = 0; i < tx.size(); i++) {
            ObdRequestLog.Entry e = tx.get(i);
            b.append(i == 0 ? "\n" : ",\n").append("{\"seq\":").append(e.seq).append(",\"t_mono\":").append(e.startMs)
                    .append(",\"conn\":").append(e.conn).append(",\"reinit\":").append(e.reinit).append(',');
            kv(b, "cmd", clean(e.cmd)).append(',');
            kv(b, "cls", clean(e.cls)).append(",\"ms\":").append(e.durationMs());
            if (e.recovery != null) {
                b.append(',');
                kv(b, "rec", clean(e.recovery));
            }
            b.append('}');
        }
        b.append("],\n");
        b.append("\"speed\":{");
        kv(b, "profile", m.profile).append(",\"edges_dropped\":").append(edgesDropped).append(",\"edges\":[");
        for (int i = 0; i < edges.size(); i++) {
            ObdScheduler.SpeedEdge e = edges.get(i);
            b.append(i == 0 ? "" : ",").append("{\"t_mono\":").append(e.tMs).append(",\"covered\":").append(e.covered)
                    .append(",\"age_ms\":").append(e.ageMs).append(',');
            kv(b, "reason", clean(e.reason)).append('}');
        }
        b.append("]},\n");
        kv(b, "masking", "sem resposta bruta; transporte so tipo; sem MAC/host/VIN").append("\n}\n");
        return b.toString();
    }

    private static StringBuilder kv(StringBuilder b, String k, String v) {
        b.append('"').append(k).append("\":");
        if (v == null) return b.append("null");
        return b.append('"').append(esc(v)).append('"');
    }

    /** Só ASCII imprimível sem separadores perigosos, com teto (cmd/classe/motivo são vocabulário fechado; isto é defesa). */
    static String clean(String s) {
        if (s == null) return "";
        StringBuilder o = new StringBuilder(Math.min(s.length(), 40));
        for (int i = 0; i < s.length() && o.length() < 40; i++) {
            char c = s.charAt(i);
            o.append(c >= 32 && c < 127 ? c : '?');
        }
        return o.toString();
    }

    static String esc(String s) {
        StringBuilder o = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') o.append('\\').append(c);
            else if (c < 32) o.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
            else o.append(c);
        }
        return o.toString();
    }
}
