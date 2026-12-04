package com.andrerinas.openheadunit

import android.content.Context
import android.os.SystemClock

/**
 * Substitui a classe `App` (Application) do Open Headunit. No 308 OS o processo `:aa` NÃO tem Application própria: o grafo de
 * objetos do motor (Settings, decoders, CommManager) vive neste singleton, criado por AaEngineService. Mesma superfície
 * pública que o código copiado do OHU usa (`App.provide(context)`), para não alterar os arquivos originais.
 * (Modificado em relação ao OHU 388a2a2f; ver NOTICE.)
 */
object App {
    const val defaultChannel = "headunit_service_v2"
    val appStartTime: Long = SystemClock.elapsedRealtime()

    /** O 308 OS não usa o modo PiP do OHU. */
    @JvmStatic var isPiPActive = false

    /** A Activity do Shell fica fora deste processo; o motor não depende desse sinal (sempre permitido). */
    @Volatile @JvmStatic var hasStartedActivity = true

    @Volatile private var component: AppComponent? = null

    @JvmStatic
    fun provide(context: Context): AppComponent {
        component?.let { return it }
        synchronized(this) {
            return component ?: AppComponent(context.applicationContext).also { component = it }
        }
    }

    /** Variante sem contexto (o grafo já deve existir; só serviços do motor a usam). */
    @JvmStatic
    fun provide(): AppComponent = component ?: error("App.provide() antes do AaEngineService.onCreate")
}
