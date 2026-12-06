package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

/** Abas Motor (EngineInfo) e Veículo (BodyInfo): origem, estado, não suportado x não verificado, desconhecido nunca vira "fechada". */
public class EngineBodyInfoTest {
    private static final long T0 = 1_000_000_000L;

    private static VehicleProfile profile() throws Exception {
        File f = new File("src/main/assets/vehicle/peugeot_308_t71_ec5_flex_br_2015.json");
        return VehicleProfile.parse(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
    }

    private static VehicleSnapshot obd(long t) {
        VehicleSnapshot s = new VehicleSnapshot();
        s.source = "obd2_elm327";
        s.timestampMs = t;
        s.rpm = 2000f;
        return s;
    }

    private static List<VehicleSnapshot> one(VehicleSnapshot s) { return new ArrayList<>(Arrays.asList(s)); }

    @Test public void ao_vivoTemOrigemObd() throws Exception {
        List<EngineInfo.Row> rows = EngineInfo.rows(one(obd(T0)), T0 + 500, profile());
        EngineInfo.Row rpm = rows.get(0);
        assertEquals(EngineInfo.State.LIVE, rpm.state);
        assertEquals("OBD-II", rpm.origin);
        assertTrue(rpm.status.contains("ao vivo"));
        assertNotEquals("—", rpm.value);
    }

    @Test public void vencidoNaoEhAtual() throws Exception {
        List<EngineInfo.Row> rows = EngineInfo.rows(one(obd(T0)), T0 + BoardModel.SNAPSHOT_MAX_AGE_MS + 2000, profile());
        assertEquals(EngineInfo.State.STALE, rows.get(0).state);
        assertTrue(rows.get(0).status.contains("vencido há"));
        List<EngineInfo.Row> gone = EngineInfo.rows(one(obd(T0)), T0 + BoardModel.HOLD_MS + 1000, profile());
        assertEquals("depois do prazo some: sem leitura", EngineInfo.State.MISSING, gone.get(0).state);
        assertEquals("—", gone.get(0).value);
    }

    @Test public void semFonteTudoSemLeituraENaoZero() throws Exception {
        List<EngineInfo.Row> rows = EngineInfo.rows(new ArrayList<VehicleSnapshot>(), T0, profile());
        assertEquals(19, rows.size());
        for (EngineInfo.Row r : rows) {
            assertEquals("—", r.value);
            assertTrue(r.state == EngineInfo.State.MISSING || r.state == EngineInfo.State.UNSUPPORTED);
        }
        assertEquals("sem fonte", rows.get(0).status.startsWith("sem fonte") ? "sem fonte" : rows.get(0).status);
    }

    @Test public void pidDoPerfilNuncaRespondeEhNaoSuportadoENaoTestadoNaoEh() throws Exception {
        List<EngineInfo.Row> rows = EngineInfo.rows(one(obd(T0)), T0, profile());
        EngineInfo.Row maf = rows.get(6);   // 0x10 MAF: nunca_responde (confirmado em campo)
        assertEquals(EngineInfo.State.UNSUPPORTED, maf.state);
        assertEquals("não suportado pelo veículo", maf.status);
        for (EngineInfo.Row r : rows) {
            if (r.state == EngineInfo.State.MISSING) assertNotEquals("não suportado pelo veículo", r.status);
        }
        assertEquals("sem perfil: nunca afirma 'não suportado'", EngineInfo.State.MISSING,
                EngineInfo.rows(one(obd(T0)), T0, null).get(6).state);
        assertNull(EngineInfo.pidStatus(null, "0x10"));
        assertNull(EngineInfo.pidStatus(profile(), "0xFF"));
    }

    @Test public void simuladoLevaOSeloSimulado() throws Exception {
        VehicleSnapshot s = obd(T0);
        s.source = "obd2_elm327_replay";
        s.simulated = true;
        EngineInfo.Row r = EngineInfo.rows(one(s), T0, profile()).get(0);
        assertTrue(r.origin.startsWith("SIMULADO"));
        assertTrue(r.status.startsWith("SIMULADO"));
    }

    @Test public void snapshotNuloNaListaEhIgnorado() throws Exception {
        List<VehicleSnapshot> l = new ArrayList<>();
        l.add(null);
        l.add(obd(T0));
        assertEquals(EngineInfo.State.LIVE, EngineInfo.rows(l, T0, profile()).get(0).state);
    }

    // ---- BodyInfo

    @Test public void aberturaDesconhecidaNuncaViraFechada() {
        VehicleSnapshot s = new VehicleSnapshot();
        s.source = "nwd_can_binder";
        s.timestampMs = T0;
        s.doors.frontLeft = Boolean.FALSE;
        s.doors.frontRight = Boolean.TRUE;
        s.unavailable.add(VehicleBodyState.Opening.HOOD.signalId);   // a NWD declara o capô indisponível
        VehicleBodyState b = VehicleBodyState.fromSnapshot(s);
        assertEquals("fechada", BodyInfo.openingText(b, VehicleBodyState.Opening.FRONT_LEFT));
        assertEquals("ABERTA", BodyInfo.openingText(b, VehicleBodyState.Opening.FRONT_RIGHT));
        String rl = BodyInfo.openingText(b, VehicleBodyState.Opening.REAR_LEFT);
        assertTrue(rl, rl.startsWith("desconhecida"));
        assertEquals("não monitorado", BodyInfo.openingText(b, VehicleBodyState.Opening.HOOD));
        assertEquals(BodyInfo.Tone.WARN, BodyInfo.openingRow(s, b, VehicleBodyState.Opening.FRONT_RIGHT).tone);
        assertEquals(BodyInfo.Tone.NONE, BodyInfo.openingRow(s, b, VehicleBodyState.Opening.REAR_LEFT).tone);
        assertTrue(BodyInfo.openingRow(s, b, VehicleBodyState.Opening.HOOD).note.contains("indisponível"));
    }

    @Test public void luzesSemDadoFicamDesconhecidasEFreioDeMaoIndisponivel() {
        VehicleSnapshot s = new VehicleSnapshot();
        s.source = "nwd_can_binder";
        s.timestampMs = T0;
        List<BodyInfo.Row> rows = BodyInfo.lightRows(s, VehicleBodyState.fromSnapshot(s));
        for (BodyInfo.Row r : rows) {
            if (r.label.startsWith("Freio") || r.label.startsWith("Luz de freio")) assertEquals("indisponível", r.value);
            else if (r.label.startsWith("Ré")) assertEquals("desconhecida", r.value);
            else assertTrue(r.label + "=" + r.value, r.value.startsWith("desconhecid") || r.value.startsWith("sem aviso"));
            assertEquals(BodyInfo.Tone.NONE, r.tone);
        }
    }

    @Test public void luzesComDadoRealTemConfianca() {
        VehicleSnapshot s = new VehicleSnapshot();
        s.source = "nwd_can_binder";
        s.timestampMs = T0;
        s.lights.illumination = Boolean.TRUE;
        s.reverse = Boolean.TRUE;
        VehicleBodyState b = VehicleBodyState.fromSnapshot(s);
        String txt = BodyInfo.lightsText(s, b);
        assertTrue(txt.contains("Lanternas (iluminação): ligadas"));
        assertTrue(txt.contains("Ré: engatada"));
        BodyInfo.Row ill = BodyInfo.lightRows(s, b).get(0);
        assertTrue(ill.note.contains("confirmado"));
    }

    @Test public void freioDeMaoPublicadoVemComoNaoConfiavel() {
        VehicleSnapshot s = new VehicleSnapshot();
        s.source = "nwd_can_binder";
        s.timestampMs = T0;
        s.parkingBrake = Boolean.TRUE;
        BodyInfo.Row r = BodyInfo.lightRows(s, VehicleBodyState.fromSnapshot(s)).get(6);
        assertTrue(r.note.contains("NÃO CONFIÁVEL"));
        assertEquals(BodyInfo.Tone.NONE, r.tone);
    }
}
