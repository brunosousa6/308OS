package com.andrerinas.openheadunit

import android.app.NotificationManager
import android.content.Context
import com.andrerinas.openheadunit.aap.NightOverlayState
import com.andrerinas.openheadunit.connection.CommManager
import com.andrerinas.openheadunit.decoder.audio.AudioDecoder
import com.andrerinas.openheadunit.decoder.video.DeviceMemoryProfile
import com.andrerinas.openheadunit.decoder.video.VideoDecoder
import com.andrerinas.openheadunit.utils.Settings

/**
 * Grafo de objetos do motor. Derivado de AppComponent do OHU 388a2a2f, sem SUExecutor (root), CarKeysManager, WifiManager e
 * sem a dependência de `Application` (ver [App]). Modificado: ver NOTICE.
 */
class AppComponent(private val context: Context) {

    val settings = Settings(context)
    // Uma função, não uma leitura: o decoder é singleton do processo.
    val videoDecoder = VideoDecoder(settings) {
        DeviceMemoryProfile.readWithOverride(context, settings.debugForceMemoryProfile)
    }
    val audioDecoder = AudioDecoder()
    val nightOverlayState = NightOverlayState()

    @Volatile
    var auxVideoDecoder: VideoDecoder? = null
        private set

    @Synchronized
    fun requireAuxVideoDecoder(): VideoDecoder =
        auxVideoDecoder ?: VideoDecoder(settings) {
            DeviceMemoryProfile.readWithOverride(context, settings.debugForceMemoryProfile)
        }.also { auxVideoDecoder = it }

    val notificationManager: NotificationManager
        get() = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    val commManager = CommManager(context, settings, audioDecoder, videoDecoder)
}
