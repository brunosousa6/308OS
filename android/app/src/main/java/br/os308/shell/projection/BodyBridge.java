package br.os308.shell.projection;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import br.os308.shell.core.Prefs;
import br.os308.shell.vehicle.BodyKick;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleSnapshot;

import java.util.concurrent.Executor;

/**
 * Ponte de PROCESSO entre a VehicleApi e os consumidores de carroceria que NÃO podem depender de a Activity estar
 * resumida: a ré do Android Auto (esconde/pausa a projeção) e o controlador de alertas de portas. Antes, ambos só recebiam
 * snapshot enquanto o Shell estava em primeiro plano (listener registrado em onResume/removido em onPause); durante o
 * Android Auto o Shell fica pausado e a ré não escondia a projeção.
 *
 * Registrada UMA vez por processo (idempotente) como listener da VehicleApi, que roda no laço do looper principal e
 * independe de Activity. Não guarda a Activity: o consumidor de alertas é um {@link BodySink} que a Activity entrega no
 * onCreate e retira no onDestroy ({@link #clearBodySink}). A ré é derivada do snapshot de CARROCERIA
 * ({@link VehicleApi#bodySnapshot()}: o do NWD CAN, não o do OBD-II, que nunca traz ré nem portas), com a regra
 * conservadora de {@link AaSignals#reverseActive}. SOMENTE LEITURA: nada é enviado ao veículo.
 */
public final class BodyBridge implements VehicleApi.Listener, BodyKick.Listener {
    /** Fonte do snapshot de carroceria (na app: {@link VehicleApi#bodySnapshot()}). */
    public interface Source { VehicleSnapshot body(); }

    /** Destino da ré (na app: o motor Android Auto embutido). */
    public interface ReverseSink { void onReverse(boolean active); }

    /** Destino do snapshot de carroceria para o controlador de alertas (pode estar sem UI visível). */
    public interface BodySink { void onBody(VehicleSnapshot body); }

    private final Source source;
    private final ReverseSink reverse;
    private final Executor exec;
    private volatile BodySink body;
    private volatile int deliveries;

    /** {@code exec}: onde a entrega roda (na app, a thread principal; nos testes, direto). */
    public BodyBridge(Source source, ReverseSink reverse, Executor exec) {
        this.source = source;
        this.reverse = reverse;
        this.exec = exec;
    }

    public void setBodySink(BodySink sink) { body = sink; }

    /** Solta o sink só se ainda for o mesmo (uma Activity nova pode já ter registrado o seu antes do onDestroy da antiga). */
    public void clearBodySink(BodySink expected) {
        if (body == expected) body = null;
    }

    /** Quantas entregas já ocorreram (diagnóstico/testes). */
    public int deliveries() { return deliveries; }

    @Override public void onVehicle(final VehicleSnapshot s) {
        exec.execute(new Runnable() {
            @Override public void run() { deliver(s); }
        });
    }

    /**
     * Aviso IMEDIATO de mudança de ré ({@link VehicleApi#addBodyListener}): só a ré, direto do snapshot de carroceria já
     * relido pela VehicleApi ({@code fresh}; null = o atual), sem esperar o tick de 1 s. Os alertas de porta seguem o tick.
     */
    @Override public void onBodyChanged(final VehicleSnapshot fresh) {
        exec.execute(new Runnable() {
            @Override public void run() {
                VehicleSnapshot b = fresh != null ? fresh : source == null ? null : source.body();
                if (b == null) return;
                immediate++;
                if (reverse != null) reverse.onReverse(AaSignals.reverseActive(b));
            }
        });
    }

    private volatile int immediate;

    /** Quantas entregas imediatas de ré ocorreram (diagnóstico/testes). */
    public int immediateDeliveries() { return immediate; }

    private void deliver(VehicleSnapshot active) {
        VehicleSnapshot b = source == null ? null : source.body();
        if (b == null) b = active;
        deliveries++;
        if (reverse != null) reverse.onReverse(AaSignals.reverseActive(b));
        BodySink sink = body;
        if (sink != null && b != null) sink.onBody(b);
    }

    // ------------------------------------------------------------------ instalação no processo (Android)

    private static BodyBridge instance;

    /**
     * Instala a ponte no processo: idempotente (Activity recriada reaproveita a mesma). Só usa o Context de APLICAÇÃO
     * (nunca guarda a Activity). Chamar depois de {@code VehicleApi.get().attach(...)}.
     */
    public static synchronized BodyBridge install(Context ctx) {
        if (instance != null) return instance;
        final Context app = ctx.getApplicationContext();
        final Prefs prefs = new Prefs(app);
        final Handler main = new Handler(Looper.getMainLooper());
        instance = new BodyBridge(new Source() {
            @Override public VehicleSnapshot body() { return VehicleApi.get().bodySnapshot(); }
        }, new ReverseSink() {
            @Override public void onReverse(boolean active) {
                EmbeddedAaProjection e = ProjectionHub.get(app, prefs).activeEmbedded();
                if (e != null) e.onReverse(active);   // só pausa/esconde; sem projeção embutida ativa: nada a fazer
            }
        }, new Executor() {
            @Override public void execute(Runnable r) {
                if (Looper.myLooper() == Looper.getMainLooper()) r.run(); else main.post(r);
            }
        });
        VehicleApi.get().addListener(instance);
        VehicleApi.get().addBodyListener(instance);   // ré imediata (evento backcar), sem esperar o tick de 1 s
        return instance;
    }
}
