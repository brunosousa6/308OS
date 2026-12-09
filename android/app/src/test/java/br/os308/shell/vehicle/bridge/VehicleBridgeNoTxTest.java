package br.os308.shell.vehicle.bridge;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * ZERO TX da Vehicle Bridge v1 (O-07): varre o código-fonte de TODO o pacote {@code vehicle/bridge} (arquivo novo entra sozinho) e
 * falha se alguma classe referenciar escrita em serial/ttyS4, E/S de arquivo/rede/processo, o transporte OBD, o leitor de logcat,
 * ou construir bytes do pedido de viagem do host (a sequência FD 04 8F ..., em texto ou como bytes soltos).
 */
public class VehicleBridgeNoTxTest {
    private static final String[] FORBIDDEN_LITERALS = {
            "FD048F", "ttyS4", "/dev/tty", "/dev/", "SerialPort", "OutputStream", "FileOutputStream", "RandomAccessFile", "FileWriter",
            "PrintWriter", "Runtime.getRuntime", "ProcessBuilder", ".exec(", "writeRaw", "sendLine", "NwdTripLog", "ElmTransport",
            "BluetoothTransport", "import java.io.", "import java.net.", "import java.nio.file", "import java.nio.channels",
            "import android.hardware", "import android.os.ParcelFileDescriptor", "FileDescriptor", "LocalSocket", "SocketChannel"
    };
    /** FD, 04, 8F em qualquer forma (0xFD, 0x04, (byte) 0x8F / "FD 04 8F" / "FD,04,8F"), a poucos caracteres uma da outra. */
    private static final Pattern REQUEST_BYTES = Pattern.compile("(?is)(0x)?FD\\W{0,12}(0x)?04.{0,24}?(0x)?8F");

    static List<String> violations(String name, String src) {
        List<String> out = new ArrayList<>();
        for (String lit : FORBIDDEN_LITERALS) if (src.contains(lit)) out.add(name + ": referencia '" + lit + "'");
        if (REQUEST_BYTES.matcher(src).find()) out.add(name + ": monta/menciona os bytes do pedido de viagem do host");
        return out;
    }

    private static File bridgeDir() {
        File d = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for (int i = 0; i < 6 && d != null; i++, d = d.getParentFile()) {
            File c = new File(d, "src/main/java/br/os308/shell/vehicle/bridge");
            if (c.isDirectory()) return c;
            c = new File(d, "app/src/main/java/br/os308/shell/vehicle/bridge");
            if (c.isDirectory()) return c;
        }
        throw new AssertionError("pacote bridge nao encontrado a partir de " + System.getProperty("user.dir"));
    }

    @Test public void nenhumaClasseDaBridgeTemCaminhoDeEscrita() throws Exception {
        File[] files = bridgeDir().listFiles((dir, n) -> n.endsWith(".java"));
        assertTrue("o pacote precisa ter fontes (varredura não pode ser vazia)", files != null && files.length >= 2);
        List<String> all = new ArrayList<>();
        for (File f : files) all.addAll(violations(f.getName(), new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)));
        assertEquals(all.toString(), 0, all.size());
    }

    @Test public void oVarredorPegaOsCaminhosProibidos() {
        assertFalse(violations("x", "String s = \"FD048F33C6\";").isEmpty());
        assertFalse(violations("x", "byte[] b = {(byte) 0xFD, 0x04, (byte) 0x8F, 0x33};").isEmpty());
        assertFalse(violations("x", "// FD 04 8F 33").isEmpty());
        assertFalse(violations("x", "new FileOutputStream(\"/dev/ttyS4\")").isEmpty());
        assertFalse(violations("x", "import java.io.File;").isEmpty());
        assertFalse(violations("x", "NwdTripLog.apply(c, true);").isEmpty());
        assertFalse(violations("x", "Runtime.getRuntime().exec(\"logcat\")").isEmpty());
        assertTrue(violations("x", "int a = 0xFD; int b = 0x33; // tipo 0x34").isEmpty());
    }
}
