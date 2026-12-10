package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import br.os308.shell.vehicle.NwdTxGuard;

/**
 * Lista de permissões de transações do CanService da NWD (ADR-004/ADR-006). Os códigos vêm do jadx de
 * ICanRemote4OuterFeature.Stub (TRANSACTION_*; com.nwd.can.setting v.26.01.27A_3.0[2600]).
 */
public class NwdTxGuardTest {
    // Códigos reais extraídos do jadx. Estes nomes existem SÓ aqui (testes negativos); o app não os contém.
    private static final int SEND_CAN_DATA = 1;
    private static final int INIT_SDK_CFG = 2;
    private static final int ADD_CALLBACK_4_OUTERFACE = 3;
    private static final int REMOVE_CALLBACK_4_OUTERFACE = 4;
    private static final int DO_CHECKSUM_AND_WRITE_DATA_2_UART_4_CAN_BOX = 5;
    private static final int GENERATE_NULL_PROTOCAL = 6;
    private static final int GET_PROTOCAL_START_OFFSET = 7;
    private static final int GET_DATA_TYPE = 8;

    private static void refused(int code) {
        assertFalse("deveria recusar " + code, NwdTxGuard.isAllowed(code));
        try {
            NwdTxGuard.require(code);
            fail("require(" + code + ") deveria lançar");
        } catch (NwdTxGuard.Refused e) {
            assertEquals(code, e.code);
        }
    }

    @Test
    public void escritaNaCaixaCanERecusada() {
        refused(SEND_CAN_DATA);
        refused(DO_CHECKSUM_AND_WRITE_DATA_2_UART_4_CAN_BOX);
    }

    @Test
    public void metodosNaoNecessariosTambemSaoRecusados() {
        refused(INIT_SDK_CFG);
        refused(ADD_CALLBACK_4_OUTERFACE);
        refused(REMOVE_CALLBACK_4_OUTERFACE);
        refused(GENERATE_NULL_PROTOCAL);
        refused(GET_PROTOCAL_START_OFFSET);
        refused(GET_DATA_TYPE);
    }

    @Test
    public void somenteInscricoesDeLeituraDeCarInfoEPortasPassam() {
        assertEquals(17, NwdTxGuard.TX_ADD_CAR_INFO_CALLBACK);        // addCarInfoCallBack
        assertEquals(18, NwdTxGuard.TX_REMOVE_CAR_INFO_CALLBACK);     // removeCarInfoCallBack
        assertEquals(27, NwdTxGuard.TX_ADD_CAN_CAR_INFO_CALLBACK);    // addCanCarInfoCallBack
        assertEquals(28, NwdTxGuard.TX_REMOVE_CAN_CAR_INFO_CALLBACK); // removeCanCarInfoCallBack
        NwdTxGuard.require(17);
        NwdTxGuard.require(18);
        NwdTxGuard.require(27);
        NwdTxGuard.require(28);
        assertEquals(11, NwdTxGuard.TX_ADD_DOOR_CALLBACK);            // addDoorCallBack (ADR-007)
        assertEquals(12, NwdTxGuard.TX_REMOVE_DOOR_CALLBACK);         // removeDoorCallBack
        NwdTxGuard.require(11);
        NwdTxGuard.require(12);
        assertEquals(6, NwdTxGuard.allowedCodes().length);
        assertEquals("addDoorCallBack", NwdTxGuard.nameOf(11));
        assertEquals("removeDoorCallBack", NwdTxGuard.nameOf(12));
    }

    @Test
    public void portasNaoAbremEscritaSendCanDataEUartContinuamRecusados() {
        refused(1);    // sendCanData
        refused(5);    // doCheckSumAndWriteData2Uart4CanBox
        refused(10);   // vizinhos de 11/12 (outros add*CallBack/remove*) não entram
        refused(13);
        refused(14);
    }

    @Test
    public void varreduraCompletaSoSeisCodigosPassam() {
        List<Integer> ok = new ArrayList<>();
        for (int c = -5; c <= 100; c++) if (NwdTxGuard.isAllowed(c)) ok.add(c);
        assertEquals(java.util.Arrays.asList(11, 12, 17, 18, 27, 28), ok);
        refused(Integer.MAX_VALUE);
        refused(Integer.MIN_VALUE);
        refused(1598968902);   // INTERFACE_TRANSACTION não é enviado ao serviço
    }

    @Test
    public void listaDevolvidaEhCopia() {
        int[] a = NwdTxGuard.allowedCodes();
        a[0] = SEND_CAN_DATA;
        assertFalse(NwdTxGuard.isAllowed(SEND_CAN_DATA));
    }

    @Test
    public void descritorEoDoServicoNwd() {
        assertEquals("com.nwd.can.sdk.outer.adil.ICanRemote4OuterFeature", NwdTxGuard.DESCRIPTOR);
    }

    // ---- varredura estática do código-fonte do app: nenhum caminho de envio fora do ponto único

    private static File mainSrc() {
        File f = new File("src/main/java");
        if (!f.isDirectory()) f = new File("app/src/main/java");
        assertTrue("fontes do app não encontradas a partir de " + new File(".").getAbsolutePath(), f.isDirectory());
        return f;
    }

    private static List<File> javaFiles(File root) throws IOException {
        List<File> out = new ArrayList<>();
        try (Stream<java.nio.file.Path> s = Files.walk(root.toPath())) {
            s.filter(p -> p.toString().endsWith(".java")).forEach(p -> out.add(p.toFile()));
        }
        return out;
    }

    /** Emenda 2026-12-10: a escrita tx 5 existe; o código dela só pode aparecer na guarda e no transporte únicos (não por nome). */
    @Test
    public void codigoDaTx5SoNaGuardaENoTransporteDaConsultaRaise() throws IOException {
        java.util.List<String> users = new java.util.ArrayList<>();
        for (File f : javaFiles(mainSrc())) {
            String src = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            if (src.contains("TX_WRITE_CHECKSUM_DATA")) users.add(f.getName());
        }
        java.util.Collections.sort(users);
        assertEquals(java.util.Arrays.asList("NwdQueryGuard.java", "NwdTripQueryTransport.java", "SimulatorTransport.java"), users);   // o simulador só valida na guarda; transact só no transporte (teste abaixo)
    }

    @Test
    public void transactSoExisteNoPontoUnicoENaoHaNomesDeEscritaNoApp() throws IOException {
        Pattern tx = Pattern.compile("\\.transact\\(");
        int total = 0;
        String where = "";
        for (File f : javaFiles(mainSrc())) {
            String src = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            Matcher m = tx.matcher(src);
            while (m.find()) { total++; where += f.getName() + ";"; }
            assertFalse(f.getName() + " menciona método de escrita da NWD", src.contains("sendCanData"));
            assertFalse(f.getName() + " menciona método de escrita da NWD", src.contains("doCheckSumAndWriteData2Uart4CanBox"));
            assertFalse(f.getName() + " usa escrita na UART", src.contains("writeData2Uart"));
        }
        // ADR-008: um segundo ponto único (mídia), cada um com exatamente um transact (ordem de varredura não garantida)
        // Emenda 2026-12-10 (consulta ativa Raise, ADR-018): terceiro ponto, único para a tx 5, atrás de NwdQueryGuard e desarmado por
        // padrão (vehicle/command/NwdTripQueryTransport.java). NwdTxGuard não mudou e segue recusando a tx 5.
        assertEquals("transact() deve existir uma vez em cada ponto único: " + where, 3, total);
        assertTrue(where, where.contains("NwdCanBinderLink.java;") && where.contains("NwdMediaBinderLink.java;")
                && where.contains("NwdTripQueryTransport.java;"));
    }

    @Test
    public void callEhOUnicoCaminhoEExigeOGuardAntesDoTransact() throws IOException {
        File f = new File(mainSrc(), "br/os308/shell/vehicle/NwdCanBinderLink.java");
        String src = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        int req = src.indexOf("NwdTxGuard.require(code)");
        int tr = src.indexOf(".transact(");
        assertTrue(req > 0 && tr > req);
        // só chamadas com as constantes permitidas; nenhum literal numérico passado a call(...)
        Matcher m = Pattern.compile("call\\(\\w+, ([^,]+),").matcher(src);
        int n = 0;
        while (m.find()) {
            n++;
            assertTrue(m.group(1), m.group(1).startsWith("NwdTxGuard.TX_"));
        }
        assertEquals(6, n);   // 11, 12, 17, 18, 27, 28
        for (String c : new String[] {"TX_ADD_DOOR_CALLBACK", "TX_REMOVE_DOOR_CALLBACK"}) {
            Matcher mc = Pattern.compile("call\\(\\w+, NwdTxGuard\\." + c + ",").matcher(src);
            int k = 0;
            while (mc.find()) k++;
            assertEquals(c, 1, k);
        }
    }
}
