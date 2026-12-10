package br.os308.shell.screens;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import br.os308.shell.vehicle.ObdEngineView;
import br.os308.shell.vehicle.ObdPidMetrics;
import br.os308.shell.vehicle.ObdScheduler;
import br.os308.shell.vehicle.PidCapability;

/**
 * C10: o cartão do adaptador (OBD, Mais) comporta, a 12 sp em 1024x600 mdpi, a linha "N válidas / M tentativas" e a linha de
 * capacidades (adCaps) sem cortar o estado. Modelo: a largura útil do cartão medida no AVD API 25 (~353 px) comporta ~60 caracteres a 12 sp
 * (linha 1 de adCaps na captura: 61 caracteres); aqui usa-se 54 por conservadorismo. Estimativa; a captura do AVD é a evidência.
 */
public class ObdScreenFitC10Test {
    private static final int CHARS_PER_LINE = 54;   // 12 sp em ~353 px, com folga
    private static final int CAPS_MAX_LINES = 6, RATE_MAX_LINES = 3, NOTE_MAX_LINES = 2, NOTE_CHARS_PER_LINE = 20;   // espelham ObdScreen
    private static final long NOW = 2_000_000L;

    static int lines(String text, int cpl) {
        int n = 0;
        for (String seg : text.split("\n", -1)) n += Math.max(1, (seg.length() + cpl - 1) / cpl);
        return n;
    }

    @Test public void capsPiorCasoNadaAnunciado_cabeEmAteSeisLinhas() {
        PidCapability.Bitmaps b = new PidCapability.Bitmaps();
        b.put(0x00, "410000000000");   // bitmap real mas sem nenhum PID anunciado: a lista "não anunciados" fica no máximo
        b.put(0x20, "412000000000");
        b.put(0x40, "414000000000");
        String t = "SIMULADO · " + ObdEngineView.capabilityText(PidCapability.build(b, new ArrayList<ObdPidMetrics.Row>(), new ObdScheduler(), NOW));
        int n = lines(t, CHARS_PER_LINE);
        assertTrue(n + " linhas: " + t, n <= CAPS_MAX_LINES);
        // o estado (contagens) vem na 1ª linha, antes da lista de PIDs: reticências só poderiam cortar a cauda da lista
        assertTrue(t, t.indexOf("anunciados") < t.indexOf("não anunciados pela ECU"));
    }

    @Test public void capsBitmapRealTipico_cabe() {
        PidCapability.Bitmaps b = new PidCapability.Bitmaps();
        b.put(0x00, "4100BE3EB811");
        b.put(0x20, "412080000001");
        b.put(0x40, "414002000400");
        ObdPidMetrics m = new ObdPidMetrics();
        m.record("010C", ObdPidMetrics.Outcome.DATA, 400, NOW - 500);
        for (int i = 0; i < 11; i++) m.record("0104", ObdPidMetrics.Outcome.NO_DATA, 400, NOW - 3000 + i);
        String t = ObdEngineView.capabilityText(PidCapability.build(b, m.rows(NOW), new ObdScheduler(), NOW));
        assertTrue(lines(t, CHARS_PER_LINE) + " linhas: " + t, lines(t, CHARS_PER_LINE) <= 5);
    }

    @Test public void linhaDeTaxaComContadoresGrandes_cabeEmTresLinhas() {
        ObdPidMetrics m = new ObdPidMetrics();
        for (int i = 0; i < 16; i++) {
            String pid = String.format("01%02X", i + 4);
            m.record(pid, ObdPidMetrics.Outcome.DATA, 400, NOW + i);
            m.record(pid, ObdPidMetrics.Outcome.NO_DATA, 400, NOW + i);
        }
        List<ObdPidMetrics.Row> rows = m.rows(NOW + 100);
        String t = "SIMULADO · " + ObdEngineView.rateLine(rows);
        assertTrue(t, t.contains(" válidas / ") && t.contains(" tentativas"));
        assertTrue(lines(t, CHARS_PER_LINE) + " linhas: " + t, lines(t, CHARS_PER_LINE) <= RATE_MAX_LINES);
    }

    @Test public void notasDaGrade_cabemEmDuasLinhasSemCortar() {
        // cartão da grade: ~130 px úteis, ~20 caracteres por linha a 12 sp
        String[] notas = {ObdEngineView.DECLARED_NOTE, "não suportado", "vencido", "sem leitura", "pausado (chamada)", "SIMULADO"};
        for (String n : notas) assertTrue(n, lines(n, NOTE_CHARS_PER_LINE) <= NOTE_MAX_LINES);
    }
}
