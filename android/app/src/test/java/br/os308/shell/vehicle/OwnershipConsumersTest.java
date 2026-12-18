package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Varredura de fontes (sem Android): (1) só OBD/viagem/receivers de atualização/diagnóstico consultam {@code ObdOwnership} (UI de
 * cockpit, rádio, AA, mapa e NWD CAN seguem ativos com a trava bloqueada); (2) a Vehicle Bridge em modo observação só é referenciada
 * pelo pacote bridge, pelo adaptador, pela tela de Diagnóstico e pela instalação em MainActivity: BoardModel/cockpit/Trip A/B nunca.
 */
public class OwnershipConsumersTest {
    static File mainJava() {
        File d = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for (int i = 0; i < 6 && d != null; i++, d = d.getParentFile()) {
            File c = new File(d, "src/main/java");
            if (c.isDirectory()) return c;
            c = new File(d, "app/src/main/java");
            if (c.isDirectory()) return c;
        }
        throw new AssertionError("src/main/java nao encontrado a partir de " + System.getProperty("user.dir"));
    }

    static File srcRoot() { return mainJava().getParentFile().getParentFile(); }

    static void walk(File d, List<File> out) {
        File[] fs = d.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.isDirectory()) walk(f, out);
            else if (f.getName().endsWith(".java")) out.add(f);
        }
    }

    static List<File> sources(File dir) {
        List<File> l = new ArrayList<>();
        walk(dir, l);
        return l;
    }

    static String read(File f) {
        try { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }
        catch (IOException e) { throw new AssertionError(e); }
    }

    /** Arquivos (nome simples, relativo a main/java) cujo código contém algum dos tokens. */
    static Set<String> referencing(String... tokens) {
        Set<String> out = new HashSet<>();
        File root = mainJava();
        for (File f : sources(root)) {
            String s = read(f);
            for (String t : tokens) if (s.contains(t)) out.add(root.toPath().relativize(f.toPath()).toString().replace('\\', '/'));
        }
        return out;
    }

    @Test public void soOsConsumidoresPrevistosReferenciamATrava() {
        Set<String> got = referencing("ObdOwnership", "LegacyProcessDetector");
        Set<String> ok = new HashSet<>(Arrays.asList(
                "br/os308/shell/vehicle/ObdOwnership.java", "br/os308/shell/vehicle/LegacyProcessDetector.java",
                "br/os308/shell/vehicle/Obd2VehicleProvider.java", "br/os308/shell/vehicle/OwnerGuardedTripRepository.java",
                "br/os308/shell/vehicle/MyTripService.java", "br/os308/shell/vehicle/ObdCause.java", "br/os308/shell/vehicle/ObdLinkState.java",
                "br/os308/shell/PrepareUpdateReceiver.java", "br/os308/shell/ObdReleaseReceiver.java",
                "br/os308/shell/screens/ObdPause.java", "br/os308/shell/screens/DiagScreen.java", "br/os308/shell/MainActivity.java"));
        Set<String> extra = new HashSet<>(got);
        extra.removeAll(ok);
        assertTrue("consumidor inesperado da trava (NWD CAN/rádio/AA/mapa/cockpit não podem depender dela): " + extra, extra.isEmpty());
    }

    @Test public void bridgeObservacaoNaoAlimentaCockpitNemTripNemBoardModel() {
        Set<String> got = referencing("vehicle.bridge", "VehicleBridge", "BridgeSignal", "RaiseObservation");
        Set<String> ok = new HashSet<>(Arrays.asList(
                "br/os308/shell/vehicle/bridge/VehicleBridge.java", "br/os308/shell/vehicle/bridge/BridgeSignal.java",
                "br/os308/shell/vehicle/RaiseObservation.java", "br/os308/shell/screens/DiagScreen.java", "br/os308/shell/MainActivity.java",
                // C39: Caixa CAN só mostra o que a observação já vê (somente leitura, nada promovido ao cockpit)
                "br/os308/shell/vehicle/RaiseFrameBook.java", "br/os308/shell/screens/CanBoxScreen.java"));
        Set<String> extra = new HashSet<>(got);
        extra.removeAll(ok);
        assertTrue("sem promoção automática: so Diagnostico/adaptador usam a ponte: " + extra, extra.isEmpty());
        for (String forbidden : new String[]{"BoardModel.java", "BoardFeed.java", "BordoScreen.java", "BoardScreen.java", "TripAbScreen.java",
                "TripScreen.java", "HomeScreen.java", "MyTripRecorder.java", "MyTripService.java", "TripEstimator.java", "RaiseTrip.java"}) {
            for (String g : got) assertFalse(forbidden + " referencia a ponte", g.endsWith("/" + forbidden));
        }
    }

    @Test public void adaptadorFicaForaDoPacoteBridgeEPacoteSegueSemES() {
        File bridge = new File(mainJava(), "br/os308/shell/vehicle/bridge");
        for (File f : sources(bridge)) {
            assertFalse(f.getName(), read(f).contains("RaiseObservation"));
            assertFalse(f.getName(), read(f).contains("NwdTripLog"));
        }
        assertTrue(new File(mainJava(), "br/os308/shell/vehicle/RaiseObservation.java").isFile());
    }

    @Test public void replayExisteSoNoFlavorEval() {
        File src = srcRoot();
        // main e launcher: nenhuma classe/ação/asset de replay
        for (String flavor : new String[]{"main", "launcher"}) {
            for (File f : sources(new File(src, flavor))) {
                assertFalse(f.getPath(), read(f).contains("BridgeReplayReceiver"));
                assertFalse(f.getPath(), read(f).contains("BRIDGE_REPLAY"));
            }
            File m = new File(src, flavor + "/AndroidManifest.xml");
            assertFalse(m.getPath(), read2(m).contains("BridgeReplay"));
            assertFalse(flavor + " não tem assets de replay", new File(src, flavor + "/assets/bridge").exists());
        }
        // eval: tem o receiver, o manifest o declara não exportado e sem intent-filter
        assertTrue(new File(src, "eval/java/br/os308/shell/BridgeReplayReceiver.java").isFile());
        String em = read2(new File(src, "eval/AndroidManifest.xml"));
        assertTrue(em.contains(".BridgeReplayReceiver"));
        assertTrue(em.contains("android:exported=\"false\""));
        assertFalse(em.contains("<intent-filter"));
        for (String n : new String[]{"basic", "sentinel", "mixed"}) assertTrue(new File(src, "eval/assets/bridge/replay_" + n + ".txt").isFile());
        // zero TX também no receiver de replay
        String rcv = read(new File(src, "eval/java/br/os308/shell/BridgeReplayReceiver.java"));
        for (String bad : new String[]{"FD048F", "ttyS4", "/dev/", "FileOutputStream", "LocalSocket", "Runtime.getRuntime", "ProcessBuilder"})
            assertFalse(bad, rcv.contains(bad));
    }

    @Test public void replayRecusadoEmBuildLauncher() {
        RaiseObservation ro = new RaiseObservation(new br.os308.shell.vehicle.bridge.VehicleBridge(MonoClock.ELAPSED));
        RaiseObservation.ReplayResult r = ro.replayFor("FD093400620032003D0E\n", true);
        assertTrue(r.refused);
        assertEquals(0, r.accepted);
        assertFalse(ro.bridge().everReceived());
    }

    private static String read2(File f) { return f.isFile() ? read(f) : ""; }
}
