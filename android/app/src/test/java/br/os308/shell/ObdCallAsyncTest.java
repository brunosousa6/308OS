package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import br.os308.shell.vehicle.CallGuard;
import br.os308.shell.vehicle.CallState;
import br.os308.shell.vehicle.McuStateSource;
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.ObdCause;
import br.os308.shell.vehicle.ObdException;
import br.os308.shell.vehicle.ObdLinkState;

/**
 * Cancelamento ASSÍNCRONO por chamada HFP (P0): o observer/polling avisa o {@link CallGuard} de OUTRA thread enquanto a coleta
 * está no meio de uma E/S. O socket é fechado na hora, a falha resultante não cobra penalidade e a reabertura sai exatamente
 * 10 s depois do IDLE confirmado (nunca 15/30/60 s). Relógio falso; sem tempo real, exceto o teste de leitura bloqueada.
 */
public class ObdCallAsyncTest {
    /** CarSim com socket de verdade (aberto/fechado) e ganchos que simulam o evento de chamada no meio da E/S. */
    private static final class Sim extends CarSim {
        volatile boolean isOpen;
        volatile boolean blockReads;          // leitura bloqueada até o socket fechar (GOC presa)
        Runnable onOpen;                      // dispara dentro do connect
        String hookCmd;                       // dispara depois de escrever este comando (a coleta vai ler a resposta)
        Runnable hook;
        int hookNth = 1, hookSeen;
        volatile int concurrentOpens, maxConcurrentOpens;
        volatile int opensWhilePaused;
        CallGuard watch;

        Sim(FakeMono clk) { super(clk); }

        @Override public void open() {
            concurrentOpens++;
            maxConcurrentOpens = Math.max(maxConcurrentOpens, concurrentOpens);
            try {
                if (watch != null && watch.paused(clk.nowMs())) opensWhilePaused++;
                if (onOpen != null) {
                    Runnable r = onOpen;
                    onOpen = null;
                    r.run();
                }
                super.open();
                while (super.readRaw(0).length > 0) { /* socket novo: descarta o que sobrou do anterior */ }
                isOpen = true;
            } finally {
                concurrentOpens--;
            }
        }

        @Override public void close() {
            isOpen = false;
            super.close();
        }

        @Override protected void writeRaw(byte[] data) {
            if (!isOpen) throw new ObdException.Transport("transporte Bluetooth fechado");
            super.writeRaw(data);
            String cmd = new String(data, java.nio.charset.StandardCharsets.US_ASCII).trim();
            if (hook != null && cmd.equals(hookCmd) && ++hookSeen == hookNth) {
                Runnable r = hook;
                hook = null;
                r.run();
            }
        }

        @Override protected byte[] readRaw(long timeoutMs) {
            if (blockReads) {
                long end = System.currentTimeMillis() + 5000;
                while (isOpen && System.currentTimeMillis() < end) {
                    try { Thread.sleep(2); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
                }
            }
            if (!isOpen) throw new ObdException.Transport("falha de leitura: Socket closed");
            return super.readRaw(timeoutMs);
        }
    }

    private static final class Src implements Obd2VehicleProvider.CallStateSource {
        volatile CallState state = CallState.IDLE;
        @Override public boolean inCall() { return state.isCall(); }
        @Override public CallState callState() { return state; }
    }

    private static final class Rig {
        final FakeMono clk = new FakeMono();
        final Sim car = new Sim(clk);
        final CallGuard guard = new CallGuard(clk);   // o teto de UNKNOWN lê o MESMO relógio que o teste avança
        final Src src = new Src();
        final Obd2VehicleProvider p;

        Rig() {
            CarSim t = CarSim.car308(clk);
            car.answers.putAll(t.answers);
            car.watch = guard;
            p = new Obd2VehicleProvider(car, 100, 0, clk);
            p.setCallGuard(guard);
            p.setCallStateSource(src);
        }

        /** O que o observer/polling faz: atualiza a fonte e avisa o guarda (de outra thread, sem o lock da coleta). */
        void event(CallState s) {
            src.state = s;
            guard.onState(s, clk.nowMs());
        }

        boolean ok() {
            String st = p.lastInfo().status;
            return st.equals("ok") || st.equals("partial");
        }

        void assertReopensExactlyAfter(long ms) {
            int opens = car.opens;
            clk.advance(ms - 1);
            p.snapshot(0);
            assertEquals("1 ms antes do prazo", opens, car.opens);
            clk.advance(1);
            p.snapshot(0);
            assertEquals("reabre no prazo", opens + 1, car.opens);
            assertTrue(p.lastInfo().status + " / " + p.lastInfo().detail + " / " + p.linkState(), ok());
        }
    }

    @Test public void chamadaDuranteLeituraDePidFechaSemPenalidadeEReabreEm10s() {
        Rig r = new Rig();
        r.p.snapshot(0);
        assertTrue(r.ok());
        assertEquals(1, r.car.opens);
        r.car.hookCmd = "010C";
        r.car.hook = new Runnable() { @Override public void run() { r.event(CallState.ACTIVE); } };
        r.p.snapshot(0);                                              // a chamada chega com a coleta esperando a resposta
        assertEquals("call_active", r.p.lastInfo().status);
        assertEquals(ObdCause.CALL_ACTIVE, r.p.lastInfo().cause);
        assertEquals(ObdLinkState.CALL_ACTIVE, r.p.linkState());
        assertEquals("sem penalidade de enlace: espera de 1 s, não o backoff de falha", 1000, r.p.nextWaitMs("call_active"));
        assertFalse(r.car.isOpen);
        int sent = r.car.sent.size();
        for (int i = 0; i < 5; i++) { r.clk.advance(20_000); r.p.snapshot(0); }
        assertEquals("nenhuma escrita durante a chamada", sent, r.car.sent.size());
        assertEquals(1, r.car.opens);
        r.event(CallState.IDLE);
        r.p.snapshot(0);
        r.assertReopensExactlyAfter(10_000);                          // 10 s, não 15/30/60
        assertEquals(0, r.car.opensWhilePaused);
    }

    @Test public void chamadaDuranteConnectNaoSegueParaOAtz() {
        Rig r = new Rig();
        r.car.onOpen = new Runnable() { @Override public void run() { r.event(CallState.RINGING); } };
        r.p.snapshot(0);
        assertEquals("call_active", r.p.lastInfo().status);
        assertTrue("nenhum ATZ nem PID escrito", r.car.sent.isEmpty());
        assertFalse("o socket do connect que acabou de voltar é fechado", r.car.isOpen);
        assertEquals(1, r.car.maxConcurrentOpens);
        r.event(CallState.IDLE);
        r.p.snapshot(0);
        r.assertReopensExactlyAfter(10_000);
    }

    @Test public void chamadaLogoAntesDoConnectNaoAbreSocket() {
        Rig r = new Rig();
        r.p.snapshot(0);
        r.event(CallState.ACTIVE);
        r.p.snapshot(0);
        assertEquals(1, r.car.opens);
        r.p.snapshot(0);
        assertEquals(0, r.car.opensWhilePaused);
        assertEquals("sem tentativa de connect durante a chamada", 1, r.car.openAttempts);
    }

    @Test public void chamadaDuranteInitDoElm() {
        Rig r = new Rig();
        r.car.hookCmd = "ATZ";
        r.car.hook = new Runnable() { @Override public void run() { r.event(CallState.DIALING); } };
        r.p.snapshot(0);
        assertEquals("call_active", r.p.lastInfo().status);
        assertEquals(ObdLinkState.CALL_ACTIVE, r.p.linkState());
        assertEquals("o init parou no ATZ: nada além dele", 1, r.car.count("ATZ"));
        assertEquals(0, r.car.count("0100"));
        r.event(CallState.IDLE);
        r.p.snapshot(0);
        r.assertReopensExactlyAfter(10_000);
    }

    @Test public void chamadaDuranteReinitNaoCobraAbertura() {
        Rig r = new Rig();
        r.car.hookCmd = "ATZ";
        r.car.hookNth = 2;                                            // o 2º ATZ é o do reinit (o 1º foi o init da conexão)
        r.car.hook = new Runnable() { @Override public void run() { r.event(CallState.ACTIVE); } };
        r.p.snapshot(0);
        assertTrue(r.ok());
        r.car.allNoData = true;
        r.car.atzRestores = false;
        int guard = 0;
        while (!"call_active".equals(r.p.lastInfo().status) && guard++ < 20) {
            r.clk.advance(1_000);
            r.p.snapshot(0);
        }
        assertEquals("call_active", r.p.lastInfo().status);
        assertEquals("o reinit chegou a escrever o ATZ", 2, r.car.count("ATZ"));
        assertEquals(ObdLinkState.CALL_ACTIVE, r.p.linkState());
        int sent = r.car.sent.size();
        r.p.snapshot(0);
        assertEquals("nada escrito depois do ATZ do reinit", sent, r.car.sent.size());
        r.car.allNoData = false;                                      // o carro voltou a responder
        r.event(CallState.IDLE);
        r.p.snapshot(0);
        r.assertReopensExactlyAfter(10_000);
    }

    @Test public void socketBloqueadoELiberadoPeloFechamentoAssincrono() throws Exception {
        final Rig r = new Rig();
        r.p.snapshot(0);
        assertTrue(r.ok());
        r.car.blockReads = true;                                      // a GOC não devolve nada: a coleta fica presa na leitura
        ExecutorService ex = Executors.newSingleThreadExecutor();
        try {
            Future<?> f = ex.submit(new Callable<Object>() {
                @Override public Object call() { return r.p.snapshot(0); }
            });
            Thread.sleep(150);
            assertFalse("a coleta está bloqueada", f.isDone());
            r.event(CallState.ACTIVE);                                // outra thread: observer
            f.get(3, TimeUnit.SECONDS);                               // o fechamento do socket desbloqueia a leitura
        } finally {
            ex.shutdownNow();
        }
        assertEquals("call_active", r.p.lastInfo().status);
        assertFalse(r.car.isOpen);
        r.car.blockReads = false;
        r.event(CallState.IDLE);
        r.p.snapshot(0);
        r.assertReopensExactlyAfter(10_000);
        assertEquals(1, r.car.maxConcurrentOpens);
    }

    @Test public void duasChamadasSeguidasCadaUmaReabreEm10sDoSeuFim() {
        Rig r = new Rig();
        r.p.snapshot(0);
        for (int i = 0; i < 2; i++) {
            r.car.hookCmd = "010C";
            r.car.hookSeen = 0;
            r.car.hook = new Runnable() { @Override public void run() { r.event(CallState.ACTIVE); } };
            r.p.snapshot(0);
            assertEquals("call_active", r.p.lastInfo().status);
            r.clk.advance(30_000);
            r.event(CallState.IDLE);
            r.p.snapshot(0);
            r.assertReopensExactlyAfter(10_000);
        }
        assertEquals(3, r.car.opens);
        assertEquals(0, r.car.opensWhilePaused);
        assertEquals(2, r.guard.episodes());
    }

    @Test public void chamadaCurtaSeguidaDeOutraPrazoContaDoFimDaUltima() {
        Rig r = new Rig();
        r.p.snapshot(0);
        r.event(CallState.ACTIVE);
        r.p.snapshot(0);
        r.clk.advance(2_000);
        r.event(CallState.IDLE);
        r.clk.advance(5_000);
        r.event(CallState.ACTIVE);                                    // 2ª chamada antes dos 10 s
        r.p.snapshot(0);
        r.clk.advance(1_000);
        r.event(CallState.IDLE);
        int opens = r.car.opens;
        r.clk.advance(9_999);
        r.p.snapshot(0);
        assertEquals(opens, r.car.opens);
        r.clk.advance(1);
        r.p.snapshot(0);
        assertEquals(opens + 1, r.car.opens);
    }

    private static final class FakeMcu implements McuStateSource {
        Integer state = 1;
        long uptime = 3_600_000L;
        @Override public Integer mcuState() { return state; }
        @Override public long uptimeMs() { return uptime; }
    }

    @Test public void acMudaDuranteChamadaAcordarNaoReabreAntesDosDoisPrazos() {
        Rig r = new Rig();
        FakeMcu mcu = new FakeMcu();
        r.p.setMcuStateSource(mcu);
        r.p.snapshot(0);
        assertEquals(1, r.car.opens);
        r.event(CallState.ACTIVE);
        r.p.snapshot(0);
        mcu.state = 0;                                                // ACC desliga no meio da chamada
        r.clk.advance(1_000);
        r.p.snapshot(0);
        mcu.state = 1;                                                // acorda; a GOC reinicia e a NWD grava key_bt_state = 0
        r.clk.advance(1_000);
        r.event(CallState.IDLE);
        for (int i = 0; i < 18; i++) { r.clk.advance(1_000); r.p.snapshot(0); }   // ~18 s: dentro da graça de 20 s da GOC
        assertEquals("nenhum connect antes da graça pós-ACC nem dos 10 s do IDLE", 1, r.car.opens);
        r.clk.advance(2_000);
        r.p.snapshot(0);
        r.clk.advance(2_000);
        r.p.snapshot(0);
        assertEquals(2, r.car.opens);
        assertEquals(0, r.car.opensWhilePaused);
    }

    @Test public void gocReiniciadaDuranteChamadaPrazoMaiorVence() {
        Rig r = new Rig();
        r.p.snapshot(0);
        r.event(CallState.ACTIVE);
        r.p.snapshot(0);
        r.p.link().holdConnectUntil(r.clk.nowMs() + 15_000, ObdCause.PEER_CLOSED);   // "Broken pipe": a GOC caiu
        r.clk.advance(1_000);
        r.event(CallState.IDLE);                                      // reinício da GOC grava 0
        r.p.snapshot(0);
        int opens = r.car.opens;
        r.clk.advance(13_999);
        r.p.snapshot(0);
        assertEquals("a graça de 15 s da GOC (maior que os 10 s) continua valendo", opens, r.car.opens);
        r.clk.advance(1);
        r.p.snapshot(0);
        assertEquals(opens + 1, r.car.opens);
    }

    @Test public void estadoDesconhecidoDepoisDeChamadaMantemPausaAteIdleOuTeto() {
        Rig r = new Rig();
        r.p.snapshot(0);
        r.event(CallState.ACTIVE);
        r.p.snapshot(0);
        r.clk.advance(1_000);
        r.event(CallState.UNKNOWN);                                   // leitura falhou/valor estranho
        for (int i = 0; i < 5; i++) { r.clk.advance(60_000); r.p.snapshot(0); }
        assertEquals("5 min em UNKNOWN: segue liberado", 1, r.car.opens);
        assertEquals(ObdLinkState.CALL_ACTIVE, r.p.linkState());
        r.clk.advance(5 * 60_000);                                    // chega ao teto de 10 min
        r.p.snapshot(0);
        r.clk.advance(10_000);
        r.p.snapshot(0);
        assertEquals("teto de segurança liberou", 2, r.car.opens);
    }

    @Test public void estadoDesconhecidoSemChamadaPreviaNaoBloqueiaOObd() {
        Rig r = new Rig();
        r.src.state = CallState.UNKNOWN;                              // chave nunca existiu nesta central
        for (int i = 0; i < 6; i++) { r.clk.advance(1_000); r.p.snapshot(0); }
        assertTrue(r.ok());
        assertEquals(1, r.car.opens);
        assertFalse(r.car.sent.isEmpty());
    }

    /**
     * Trade-off aceito (item 6 da revisão): uma leitura de CHAMADA só um pouco mais velha que o IDLE já aplicado (dentro de
     * LATE_CALL_WINDOW_MS) é aplicada, porque ignorá-la arriscaria tocar uma chamada real. Custo: um ACTIVE antigo que chega
     * atrasado re-pausa o OBD por pouco tempo. A recuperação é LIMITADA: o próximo IDLE confirmado libera e o OBD reabre
     * depois de SETTLE_MS. Fora da janela a leitura continua ignorada (ver CallGuardTest).
     */
    @Test public void eventoTardioDeChamadaDentroDaJanelaRepausaMasRecuperaNoProximoIdle() {
        Rig r = new Rig();
        r.p.snapshot(0);
        assertEquals(1, r.car.opens);
        long t0 = r.clk.nowMs();
        int closes = r.car.closes;
        r.clk.advance(100);
        r.guard.onState(CallState.IDLE, r.clk.nowMs());
        assertTrue("ACTIVE antigo (90 ms mais velho) chega atrasado e é aceito", r.guard.onState(CallState.ACTIVE, t0 + 10));
        assertEquals(1, r.guard.lateEvents());
        assertTrue("re-pausa conservadora", r.guard.paused(r.clk.nowMs()));
        r.p.snapshot(0);                                               // a passada vê a pausa: devolve o socket sem escrever
        r.event(CallState.IDLE);                                       // próximo IDLE confirmado
        assertFalse(r.guard.paused(r.clk.nowMs()));
        assertEquals("a re-pausa fechou o socket", closes + 1, r.car.closes);
        assertEquals(CallGuard.SETTLE_MS, r.guard.settleRemainingMs(r.clk.nowMs()));
        r.assertReopensExactlyAfter(CallGuard.SETTLE_MS);              // reabre exatamente no SETTLE_MS, não antes
    }

    @Test public void eventoTardioDeChamadaForaDaJanelaNaoReabreEstadoJaEncerrado() {
        Rig r = new Rig();
        r.p.snapshot(0);
        long t0 = r.clk.nowMs();
        r.clk.advance(CallGuard.LATE_CALL_WINDOW_MS + 500);
        r.guard.onState(CallState.IDLE, r.clk.nowMs());
        assertFalse(r.guard.onState(CallState.ACTIVE, t0 + 10));      // mais velha que a janela: ignorada
        assertEquals(1, r.guard.lateEvents());
        r.p.snapshot(0);
        assertTrue("sem pausa indevida", r.ok());
        assertEquals(1, r.car.opens);
        assertEquals(0, r.car.closes);
    }

    @Test public void providerRecriadoDuranteEDepoisDaChamadaHerdaOGuarda() {
        Rig r = new Rig();
        r.p.snapshot(0);
        r.event(CallState.ACTIVE);
        r.p.snapshot(0);
        // reloadObd no meio da chamada: provedor novo, mesmo guarda (singleton do processo)
        Sim car2 = new Sim(r.clk);
        car2.answers.putAll(r.car.answers);
        car2.watch = r.guard;
        Obd2VehicleProvider p2 = new Obd2VehicleProvider(car2, 100, 0, r.clk);
        p2.setCallGuard(r.guard);
        p2.setCallStateSource(r.src);
        p2.snapshot(0);
        assertEquals("call_active", p2.lastInfo().status);
        assertEquals("provedor recriado não abre durante a chamada", 0, car2.openAttempts);
        r.clk.advance(30_000);
        r.event(CallState.IDLE);
        r.clk.advance(4_000);
        Obd2VehicleProvider p3 = new Obd2VehicleProvider(car2, 100, 0, r.clk);   // criado 4 s depois do fim
        p3.setCallGuard(r.guard);
        p3.setCallStateSource(r.src);
        p3.snapshot(0);
        assertEquals("faltam 6 s do assentamento: ainda não abre", 0, car2.openAttempts);
        r.clk.advance(5_999);
        p3.snapshot(0);
        assertEquals(0, car2.openAttempts);
        r.clk.advance(1);
        p3.snapshot(0);
        assertEquals(1, car2.opens);
        assertEquals(1, car2.maxConcurrentOpens);
    }

    @Test public void providerAposretireNaoRecebeMaisCancelamento() {
        Rig r = new Rig();
        r.p.snapshot(0);
        r.p.retire();
        int closes = r.car.closes;
        r.event(CallState.ACTIVE);
        assertEquals("provedor aposentado não é mais notificado", closes, r.car.closes);
    }

    @Test public void chavedeAjustesDesligadaNaoCancelaNada() {
        Rig r = new Rig();
        r.p.setSuspendOnCall(false);
        r.p.snapshot(0);
        r.event(CallState.ACTIVE);
        assertEquals(0, r.car.closes);
        r.p.snapshot(0);
        assertTrue(r.ok());
    }

    /** Item 7: chave ON na chamada (cancela) -> OFF (conecta no meio da chamada) -> ON de novo, MESMO episódio: tem de fechar. */
    @Test public void religarAChaveNoMesmoEpisodioFechaOSocketQueSeAbriuComAChaveDesligada() {
        Rig r = new Rig();
        r.p.snapshot(0);
        assertEquals(1, r.car.opens);
        r.event(CallState.ACTIVE);                                    // chave ON: cancela
        assertEquals(1, r.car.closes);
        r.p.snapshot(0);
        assertEquals(ObdLinkState.CALL_ACTIVE, r.p.linkState());
        r.p.setSuspendOnCall(false);                                  // usuário desliga a chave: a coleta reconecta mesmo em chamada
        r.p.snapshot(0);
        assertEquals("conectou no meio da chamada porque o usuário pediu", 2, r.car.opens);
        assertTrue(r.ok());
        assertEquals(1, r.guard.episodes());
        int closes = r.car.closes;
        r.p.setSuspendOnCall(true);                                   // religa no MESMO episódio
        assertEquals("o socket aberto na chamada é fechado de novo", closes + 1, r.car.closes);
        r.p.snapshot(0);
        assertEquals(2, r.car.opens);
        assertEquals(ObdLinkState.CALL_ACTIVE, r.p.linkState());
    }

    /** Religar a chave sem ter desligado (mesmo episódio) continua deduplicado: um único cancelamento. */
    @Test public void religarSemTerDesligadoNaoRepeteOCancelamento() {
        Rig r = new Rig();
        r.p.snapshot(0);
        r.event(CallState.ACTIVE);
        int closes = r.car.closes;
        r.p.setSuspendOnCall(true);
        r.guard.renotify();
        assertEquals(closes, r.car.closes);
    }

    /** Item 3 da revisão: o fechamento (que pode bloquear na GOC) vai para o executor dedicado; a parte rápida (época/pausa) é inline. */
    @Test public void fechamentoPorChamadaVaiParaOExecutorDedicadoEAParteRapidaEInline() {
        Rig r = new Rig();
        final java.util.List<Runnable> fila = new java.util.ArrayList<>();
        r.p.setCancelExecutor(new Obd2VehicleProvider.CancelExecutor() {
            @Override public void execute(Runnable x) { fila.add(x); }
        });
        r.p.snapshot(0);
        r.event(CallState.ACTIVE);                                    // thread do observer: não fecha socket aqui
        assertEquals("fechamento adiado para o executor", 0, r.car.closes);
        assertEquals(1, fila.size());
        assertTrue(r.guard.paused(r.clk.nowMs()));
        fila.get(0).run();                                            // a thread curta dedicada
        assertEquals(1, r.car.closes);
        assertTrue(r.p.lastCancelMs() >= 0);
    }
}
