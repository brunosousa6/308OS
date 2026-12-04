package com.andrerinas.openheadunit.connection.wifi.direct

import android.content.Context
import com.andrerinas.openheadunit.utils.Settings

/**
 * STUB do 308 OS (ADR-016): o motor incorporado só usa USB; o Wi-Fi do OHU depende de play-services-nearby e foi
 * excluído. O original (connection/wifi/direct/WifiBandCapability.kt, OHU 388a2a2f) lia o rádio Wi-Fi e a banda do grupo P2P.
 * Aqui toda resposta é "sem informação de banda Wi-Fi", o que mantém o comportamento USB do motor
 * (NarrowBandProfilePolicy só age com banda conhecida/estreita). Não verificado no hardware.
 */
object WifiBandCapability {
    @Suppress("UNUSED_PARAMETER")
    fun supports5Ghz(context: Context): Boolean? = null

    @Suppress("UNUSED_PARAMETER")
    fun radioAnswerForCap(context: Context, settings: Settings): Boolean? = null

    fun bandUnreadable(): Boolean = false
    fun platformCannotAsk(): Boolean = false
    fun isLocalHotspotNarrow(): Boolean = false
    fun sessionFrequencyMhz(): Int = 0
}
