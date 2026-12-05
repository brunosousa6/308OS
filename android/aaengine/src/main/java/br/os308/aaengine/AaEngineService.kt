package br.os308.aaengine

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.hardware.usb.UsbDevice
import android.os.IBinder
import com.andrerinas.openheadunit.decoder.audio.MediaDsp
import android.os.RemoteCallbackList
import android.os.RemoteException
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import com.andrerinas.openheadunit.App
import com.andrerinas.openheadunit.AppComponent
import com.andrerinas.openheadunit.aap.AutomaticReconnect
import com.andrerinas.openheadunit.aap.protocol.messages.NightModeEvent
import com.andrerinas.openheadunit.aap.protocol.messages.TouchEvent
import com.andrerinas.openheadunit.aap.protocol.messages.VideoFocusEvent
import com.andrerinas.openheadunit.connection.CommManager
import com.andrerinas.openheadunit.connection.usb.UsbAccessoryMode
import com.andrerinas.openheadunit.connection.usb.UsbDeviceCompat
import com.andrerinas.openheadunit.connection.usb.UsbPermissionAsks
import com.andrerinas.openheadunit.connection.usb.UsbReceiver
import com.andrerinas.openheadunit.decoder.video.VideoSurfaceKind
import com.andrerinas.openheadunit.input.RemoteTouchPolicy
import com.andrerinas.openheadunit.input.TouchCoordinateMapper
import com.andrerinas.openheadunit.ssl.ConscryptInitializer
import com.andrerinas.openheadunit.utils.AppLog
import com.andrerinas.openheadunit.utils.HeadUnitScreenConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Serviço do motor Android Auto incorporado (ADR-016, Etapa B). Roda em android:process=":aa" (declarado no manifesto do módulo).
 * Substitui, de forma enxuta, o que no OHU era o AapService + UsbLauncherManager + AapProjectionActivity: liga o grafo do motor
 * ([App]), descobre o telefone USB (AOA), conduz o handshake de [CommManager], recebe a Surface do Shell e converte toque.
 * Só USB nesta etapa: nenhum Wi-Fi/Bluetooth/CarPlay. Nada aqui foi validado no carro (ver docs/decisions/ADR-016).
 *
 * Sequência derivada do OHU 388a2a2f: Connected -> startHandshake(); HandshakeComplete -> lockResolution() e startReading() SÓ com
 * a Surface pronta (setSurface precede o primeiro quadro); TransportStarted -> estado RUNNING.
 */
class AaEngineService : Service(), UsbReceiver.Listener {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val callbacks = RemoteCallbackList<IAaEngineCallback>()
    private lateinit var app: AppComponent
    private val comm: CommManager get() = app.commManager

    private val lock = Any()                 // ordena attach/detach/toque (chegam em threads Binder)
    private var surface: Surface? = null
    private var surfaceW = 0
    private var surfaceH = 0
    private val touch = RemoteTouchPolicy()

    @Volatile private var desired = false    // o Shell quer sessão: ligado => reconecta com backoff
    @Volatile private var destroyed = false
    @Volatile private var night = false
    @Volatile private var suspendMask = 0
    private val updateHold = UpdateHold()
    /** Durante prepareForUpdate o serviço NÃO pode dar stopSelf: um bind sem AUTO_CREATE não o mantém vivo e o onDestroy correria com o teardown. */
    @Volatile private var preparing = false
    @Volatile private var engineState = EngineState.IDLE
    @Volatile private var engineReason = ""
    private var attempt = 0
    private var usbReceiver: UsbReceiver? = null
    private var permReceiver: UsbReceiver? = null
    private lateinit var reconnect: AutomaticReconnect

    private val listener = object : AaSessionListener {
        override fun onMinimizeToHome() = broadcast { it.onHomeRequested(EngineState.HOME_LAUNCHER) }
        override fun onReturnToAppHome() = broadcast { it.onHomeRequested(EngineState.HOME_APP) }
        override fun onRequestNightModeUpdate() = sendNight()
        override fun onProjectionRequested() = broadcast { it.onProjectionRequested() }
        override fun onNavigationUpdate(actionText: String, distanceMeters: Int, road: String) =
            broadcast { it.onNavigation(actionText, distanceMeters, road) }
        override fun onNavigationEnded() = broadcast { it.onNavigationEnded() }
        // killOnDisconnect: o OHU matava o processo; aqui a decisão é do Shell (que religa sob demanda). Nada a fazer.
        override fun onKillOnDisconnectRequested(userExit: Boolean) { if (userExit) desired = false }
    }

    private val binder = object : IAaEngine.Stub() {
        override fun protocolVersion() = EngineState.PROTOCOL_VERSION

        override fun registerCallback(cb: IAaEngineCallback?) {
            cb ?: return
            callbacks.register(cb)
            try { cb.onState(engineState, engineReason); cb.onSuspended(suspendMask) } catch (_: RemoteException) {}
        }

        override fun unregisterCallback(cb: IAaEngineCallback?) { cb?.let { callbacks.unregister(it) } }

        override fun attachSurface(s: Surface?, width: Int, height: Int, dpi: Int) { if (s != null) doAttach(s, width, height) }

        override fun detachSurface() = doDetach()

        override fun sendTouch(action: Int, x: Float, y: Float, pointer: Int) =
            sendTouches(action, 0, intArrayOf(pointer), floatArrayOf(x), floatArrayOf(y))

        override fun sendTouches(action: Int, actionIndex: Int, ids: IntArray?, xs: FloatArray?, ys: FloatArray?) {
            if (ids == null || xs == null || ys == null) return
            doTouch(action, actionIndex, ids, xs, ys)
        }

        override fun sendKey(code: Int) = doKey(code)

        override fun setNightMode(mode: String?) { night = mode == "night"; sendNight() }

        override fun connectUsb() {
            scope.launch {
                // 308 OS: preparação para atualização ativa => nada reabre o USB (o Shell pode pedir connectUsb de novo)
                if (updateHold.isHeld(SystemClock.elapsedRealtime())) { AppLog.i("$TAG: connectUsb ignorado (preparação para atualização)"); return@launch }
                desired = true; attempt = 0; updateForeground(); scanUsb()
            }
        }

        override fun disconnect() { scope.launch { desired = false; reconnect.cancel(); endSessionPolitely(); updateForeground() } }

        override fun suspendForReverse(on: Boolean) = scope.launch { setSuspend(EngineState.SUSPEND_REVERSE, on) }.let { }

        override fun suspendForCall(on: Boolean) = scope.launch { setSuspend(EngineState.SUSPEND_CALL, on) }.let { }

        override fun isMicPermissionMissing() = micPermissionMissing()

        override fun setDspConfig(json: String?) {
            if (!MediaDsp.shared.setConfigJson(json)) AppLog.w("AaEngineService: setDspConfig ignorado (JSON vazio ou inválido)")
        }

        override fun getDspStats(): String = MediaDsp.shared.statsJson()

        override fun resetDspStats() = MediaDsp.shared.resetMeters()

        override fun prepareForUpdate(hold: Boolean, timeoutMs: Long): String = doPrepareForUpdate(hold, timeoutMs)
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onCreate() {
        super.onCreate()
        app = App.provide(this)
        if (ConscryptInitializer.isNeededForTls12()) ConscryptInitializer.initialize()
        AppLog.init(app.settings, this)
        AppLog.i("AaEngineService: criado (processo :aa)")
        AaHost.listener = listener
        reconnect = AutomaticReconnect(scope, { comm.connectionState.value }, { destroyed })
        try { UsbPermissionAsks.observeDetaches(this) } catch (e: Exception) { AppLog.w("observeDetaches: ${e.message}") }
        usbReceiver = UsbReceiver(this).also { registerReceiver(it, UsbReceiver.createFilter()) }
        permReceiver = UsbReceiver(this).also { registerReceiver(it, UsbReceiver.createPermissionFilter()) }
        observeConnection()
    }

    override fun onDestroy() {
        destroyed = true
        desired = false
        updateForeground()
        AaHost.listener = null
        reconnect.cancel()
        usbReceiver?.let { try { unregisterReceiver(it) } catch (_: Exception) {} }
        permReceiver?.let { try { unregisterReceiver(it) } catch (_: Exception) {} }
        synchronized(lock) { app.videoDecoder.setSurface(null); surface = null }
        // Campo 2026-12-04: sessão não encerrada deixa o celular despejando vídeo velho. ByeByeRequest primeiro (janela curta),
        // só então destroy(): ele cancela o escopo do CommManager e o processo :aa pode morrer logo após o onDestroy.
        // ANR (revisão): disconnect() entra no transportLifecycleLock do CommManager e destroy() faz doDisconnect síncrono
        // (transport.stop/awaitTermination/videoDecoder.stop). Tudo isso vai para a thread "aa-shutdown"; a main espera
        // no máximo ByeByePolicy.MAIN_WAIT_MS pelo ByeBye e segue. O destroy() roda logo depois, na mesma thread.
        GracefulShutdown.start(
            ByeByePolicy.MAIN_WAIT_MS,
            polite = { endSessionPolitely(); awaitByeBye() },
            heavy = {
                try { comm.destroy() } catch (e: Exception) { AppLog.w("AaEngineService: destroy: ${e.message}") }
            },
        )
        callbacks.kill()
        scope.cancel()
        super.onDestroy()
    }

    // ---- encerramento (ByeByeRequest do AAP) ------------------------------------------------------------------------------

    /**
     * Encerra a sessão pedindo ao telefone que feche o lado dele: CommManager.disconnect(sendByeBye = true) manda o
     * ByeByeRequest (USER_SELECTION, o único motivo que o código do OHU usa aqui; ~150 ms de espera na AapTransport.stop).
     * Sem sessão não faz nada. Queda física (USB removido) NÃO passa por aqui: não há por onde enviar.
     */
    private fun endSessionPolitely() {
        try { comm.disconnect(sendByeBye = true, isUserExit = true, honorKillOnDisconnect = false) }
        catch (e: Exception) { AppLog.w("AaEngineService: encerrar sessão: ${e.message}") }
    }

    /** Espera curta e LIMITADA (<= ByeByePolicy.WAIT_MS) pelo ByeBye antes de destruir o CommManager (thread aa-shutdown). */
    private fun awaitByeBye() {
        try {
            kotlinx.coroutines.runBlocking {
                kotlinx.coroutines.withTimeoutOrNull(ByeByePolicy.WAIT_MS) { comm.awaitDisconnectComplete() }
            }
        } catch (e: Exception) { AppLog.w("AaEngineService: espera do ByeBye: ${e.message}") }
    }

    // ---- preparação para atualização (308 OS) ------------------------------------------------------------------------------

    /**
     * Binder (thread do pool, nunca a main do Shell). hold=true: ver [UpdatePrepare]. Não depende de onDestroy: a atualização
     * mata o processo :aa sem passar por ele. Quem chama é o [br.os308.shell.PrepareUpdateReceiver] (não exportado: só o próprio
     * app e root pelo `am broadcast -n`); o serviço em si não é exportado, então nenhum app de terceiros alcança este método.
     */
    private fun doPrepareForUpdate(hold: Boolean, timeoutMs: Long): String {
        if (!hold) {
            updateHold.release()
            val line = "aa=resumed;hold=off"
            android.util.Log.i(DIAG_TAG, "prepareForUpdate: $line")
            AppLog.i("$TAG: $line")
            return line
        }
        preparing = true
        val report = try {
            UpdatePrepare.prepare(
                timeoutMs = timeoutMs,
                now = SystemClock::elapsedRealtime,
                wasActive = { comm.connectionState.value !is CommManager.ConnectionState.Disconnected || connectPending },
                holdAutoConnect = {
                    updateHold.hold(SystemClock.elapsedRealtime())
                    // desired/reconnect são da thread principal (como no resto do serviço); espera curta e limitada.
                    // SEM updateForeground aqui: ele daria stopSelf no meio da preparação.
                    runOnMain(500) { desired = false; reconnect.cancel() }
                },
                endSession = { endSessionPolitely() },
                awaitEnded = { ms -> awaitTeardown(ms) },
                isDisconnected = { !connectPending && comm.connectionState.value is CommManager.ConnectionState.Disconnected },
                stateName = { comm.connectionState.value.javaClass.simpleName + "/" + stateLabel(engineState) },
            )
        } finally {
            preparing = false
            // devolve ao serviço a decisão normal de primeiro plano/stopSelf (suprimida durante a preparação)
            runOnMain(500) { updateForeground(); if (!foreground && !destroyed) try { stopSelf() } catch (_: Exception) {} }
        }
        val line = report.line()
        android.util.Log.i(DIAG_TAG, "prepareForUpdate: $line")
        AppLog.i("$TAG: $line")
        return line
    }

    /**
     * Espera LIMITADA ([ms]) o teardown do CommManager. Uma conexão USB em andamento ([connectPending], iniciada antes da
     * retenção) ainda não aparece no estado e o disconnect() inicial seria no-op: espera ela assentar e encerra de novo.
     * true só se terminou dentro do prazo (o estado final é conferido por UpdatePrepare via isDisconnected).
     */
    private fun awaitTeardown(ms: Long): Boolean {
        val end = SystemClock.elapsedRealtime() + ms
        fun left() = (end - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        fun awaitJob(): Boolean = try {
            kotlinx.coroutines.runBlocking {
                kotlinx.coroutines.withTimeoutOrNull(left()) { comm.awaitDisconnectComplete(); true }
            } == true
        } catch (e: Exception) { AppLog.w("$TAG: espera do teardown: ${e.message}"); false }
        var ok = awaitJob()
        while (ok && left() > 0L) {
            val disconnected = comm.connectionState.value is CommManager.ConnectionState.Disconnected
            if (!connectPending && disconnected) break
            if (!connectPending) { endSessionPolitely(); ok = awaitJob() } else SystemClock.sleep(50)
        }
        return ok
    }

    private fun runOnMain(timeoutMs: Long, block: () -> Unit) {
        val done = java.util.concurrent.CountDownLatch(1)
        android.os.Handler(android.os.Looper.getMainLooper()).post { try { block() } finally { done.countDown() } }
        try { done.await(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
    }

    private fun stateLabel(state: Int) = when (state) {
        EngineState.IDLE -> "IDLE"
        EngineState.CONNECTING -> "CONNECTING"
        EngineState.RUNNING -> "RUNNING"
        EngineState.ERROR -> "ERROR"
        else -> "UNKNOWN($state)"
    }

    // ---- estado ----------------------------------------------------------------------------------------------------------

    private fun setState(state: Int, reason: String) {
        if (state == engineState && reason == engineReason) return
        engineState = state
        engineReason = reason
        broadcast { it.onState(state, reason) }
        updateForeground()
    }

    // ---- primeiro plano / microfone ---------------------------------------------------------------------------------------

    private var foreground = false

    /** Primeiro plano só com sessão ativa ([ForegroundPolicy]); sempre na thread principal (scope Main / callbacks do serviço). */
    private fun updateForeground() {
        val want = ForegroundPolicy.shouldRun(desired && !destroyed, engineState)
        if (want == foreground) return
        foreground = want
        try {
            if (want) {
                // startService mantém o serviço "iniciado" além do bind do Shell; stopSelf ao sair devolve ao modo só-bind
                try { startService(Intent(this, AaEngineService::class.java)) } catch (e: Exception) { AppLog.w("startService: ${e.message}") }
                startForeground(NOTIF_ID, buildNotification())
            } else {
                stopForeground(true)
                if (!preparing) stopSelf()
            }
        } catch (e: Exception) {
            // ex.: ROM que recuse startForeground; a sessão segue sem proteção contra o LMK
            foreground = false
            AppLog.w("AaEngineService: foreground ${if (want) "on" else "off"} falhou: ${e.message}")
        }
    }

    @Suppress("DEPRECATION")
    private fun buildNotification(): Notification {
        val b = if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Android Auto", NotificationManager.IMPORTANCE_MIN))
            }
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this).setPriority(Notification.PRIORITY_MIN)   // API 25: sem canal
        }
        return b.setSmallIcon(applicationInfo.icon).setContentTitle("Android Auto").setContentText("Sessão ativa")
            .setOngoing(true).build()
    }

    /** RECORD_AUDIO é perigosa (runtime) desde a API 23; o Shell precisa pedi-la. O motor segue sem microfone se faltar. */
    private fun micPermissionMissing(): Boolean {
        val granted = if (Build.VERSION.SDK_INT >= 23) checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            else checkCallingOrSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        return MicPermission.isMissing(granted)
    }

    private inline fun broadcast(crossinline call: (IAaEngineCallback) -> Unit) {
        val n = callbacks.beginBroadcast()
        try {
            for (i in 0 until n) try { call(callbacks.getBroadcastItem(i)) } catch (_: RemoteException) {}
        } finally { callbacks.finishBroadcast() }
    }

    private fun observeConnection() {
        // CommManager sobrevive ao serviço: ignora o terminal já presente na assinatura
        val initial = comm.connectionState.value as? CommManager.ConnectionState.Disconnected
        scope.launch {
            comm.connectionState.collect { st ->
                reconnect.onStateChanged()
                if (st === initial) return@collect
                when (st) {
                    is CommManager.ConnectionState.Connecting -> setState(EngineState.CONNECTING, "Abrindo o telefone (USB)")
                    is CommManager.ConnectionState.Connected -> {
                        setState(EngineState.CONNECTING, "Handshake com o telefone")
                        launchIo { comm.startHandshake() }
                    }
                    is CommManager.ConnectionState.StartingTransport -> setState(EngineState.CONNECTING, "Handshake com o telefone")
                    is CommManager.ConnectionState.HandshakeComplete -> {
                        HeadUnitScreenConfig.lockResolution()
                        val ready = synchronized(lock) { surface != null }
                        if (ready) launchIo { comm.startReading() }
                        else {
                            setState(EngineState.CONNECTING, "Aguardando a tela do Shell")
                            broadcast { it.onProjectionRequested() }   // o Shell mostra a AutoScreen e entrega a Surface
                        }
                    }
                    is CommManager.ConnectionState.TransportStarted -> {
                        attempt = 0
                        if (micPermissionMissing()) AppLog.w("AaEngineService: sem RECORD_AUDIO; sessão segue sem microfone")
                        setState(EngineState.RUNNING, "")
                        sendNight()
                        requestVideoOnSurface()
                    }
                    is CommManager.ConnectionState.Error -> setState(EngineState.ERROR, st.message)
                    is CommManager.ConnectionState.Disconnected -> onEnded(st)
                }
            }
        }
    }

    private fun launchIo(block: suspend () -> Unit) {
        scope.launch(Dispatchers.IO) { try { block() } catch (e: Exception) { AppLog.e("AaEngineService: ${e.message}", e) } }
    }

    private fun onEnded(st: CommManager.ConnectionState.Disconnected) {
        synchronized(lock) { touch.recognise() }
        if (st.isUserExit) desired = false
        if (suspendMask != 0) { suspendMask = 0; broadcast { it.onSuspended(0) } }
        setState(EngineState.IDLE, if (st.isUserExit) "Sessão encerrada" else "Sessão terminou")
        if (desired && !destroyed) scheduleRetry(st)
    }

    /** Backoff 2, 3, 5, 8 e 10 s (teto); o ATTACHED do USB antecipa a tentativa. */
    private fun scheduleRetry(ended: Any) {
        val d = ReconnectBackoff.delayMs(attempt)
        attempt++
        reconnect.schedule(ended, d, ownsCheck = { desired && comm.connectionState.value === ended }) { scanUsb() }
    }

    // ---- USB -------------------------------------------------------------------------------------------------------------

    /** Acessório (AOA) com permissão => connect; telefone comum => troca para AOA e espera o ATTACHED; sem aparelho => tenta de novo. */
    @Volatile private var connectPending = false

    private fun scanUsb() {
        if (!desired || destroyed || updateHold.isHeld(SystemClock.elapsedRealtime())) return
        val st = comm.connectionState.value
        if (st !is CommManager.ConnectionState.Disconnected && st !is CommManager.ConnectionState.Error) return
        // campo 2026-12-04: onResume + ATTACHED quase juntos abriam dois handshakes no mesmo USB (Invalid cleartext header)
        if (connectPending) { AppLog.i("AaEngineService: scanUsb ignorado (conexão já em andamento)"); return }
        val um = UsbDeviceCompat.usbManager(this) ?: run { setState(EngineState.ERROR, "USB indisponível"); return }
        val devices = try { um.deviceList.values.toList() } catch (e: Exception) { emptyList() }
        val acc = devices.firstOrNull { UsbDeviceCompat.isInAccessoryMode(it) && UsbDeviceCompat.isConnectable(this, it) }
        if (acc != null) {
            if (um.hasPermission(acc)) { connectPending = true; launchIo { try { comm.connect(acc) } finally { connectPending = false } } }
            else askPermission(um, acc)
            return
        }
        val phone = devices.firstOrNull { UsbDeviceCompat.isConnectable(this, it) }
        if (phone == null) {
            setState(EngineState.IDLE, "Nenhum telefone USB encontrado")
            scheduleRetry(comm.connectionState.value)
            return
        }
        if (!um.hasPermission(phone)) { askPermission(um, phone); return }
        setState(EngineState.CONNECTING, "Pedindo modo acessório ao telefone")
        connectPending = true
        launchIo {
            val ok = try { UsbAccessoryMode(um).connectAndSwitch(phone, app.settings.useLibusb) } finally { connectPending = false }
            if (!ok) scope.launch { setState(EngineState.ERROR, "O telefone recusou o modo acessório"); scheduleRetry(comm.connectionState.value) }
            // sucesso: o telefone reenumera e o ATTACHED (onUsbAttach) chama scanUsb() de novo
        }
    }

    private fun askPermission(um: android.hardware.usb.UsbManager, device: UsbDevice) {
        setState(EngineState.CONNECTING, "Aguardando permissão USB (confirme na tela da central)")
        try {
            um.requestPermission(device, UsbReceiver.createPermissionPendingIntent(this, UsbPermissionAsks.newToken()))
        } catch (e: Exception) { setState(EngineState.ERROR, "Permissão USB falhou: ${e.message}") }
    }

    override fun onUsbAttach(device: UsbDevice) {
        if (desired) scope.launch { delay(500); scanUsb() }
    }

    override fun onUsbDetach(device: UsbDevice) {
        if (comm.isConnectedToUsbDevice(device)) {
            comm.disconnect(sendByeBye = false, isUserExit = false, honorKillOnDisconnect = false,
                endedBy = CommManager.EndCause.DETACHED)
        }
    }

    override fun onUsbAccessoryDetach() { AppLog.i("AaEngineService: ACCESSORY_DETACHED") }

    override fun onUsbPermission(granted: Boolean, connect: Boolean, device: UsbDevice) {
        if (granted && desired) scope.launch { scanUsb() }
        else if (!granted) setState(EngineState.ERROR, "Permissão USB negada")
    }

    // ---- vídeo -----------------------------------------------------------------------------------------------------------

    private fun doAttach(s: Surface, w: Int, h: Int) = synchronized(lock) {
        surface = s; surfaceW = w; surfaceH = h
        val dec = app.videoDecoder
        if (!HeadUnitScreenConfig.isResolutionLocked) HeadUnitScreenConfig.init(this, resources.displayMetrics, app.settings)
        val moved = HeadUnitScreenConfig.updateSurfaceDimensions(w, h)
        dec.setSurface(s, VideoSurfaceKind.DIRECT_DISPLAY)
        when (comm.connectionState.value) {
            is CommManager.ConnectionState.HandshakeComplete -> launchIo { comm.startReading() }
            is CommManager.ConnectionState.TransportStarted -> {
                if (suspendMask == 0) {
                    if (moved) reannounceMargins()
                    comm.send(VideoFocusEvent(gain = true, unsolicited = true))   // novo alvo => pede quadro-chave
                }
            }
            else -> {}
        }
        dec.notifyVideoDimensions()
    }

    /**
     * Campo 2026-12-04 (T3): com a Surface entregue ANTES do handshake, o service discovery recalcula a geometria para a
     * tela inteira e ninguém reaplica a área real nem pede vídeo -> o telefone manda só áudio (vídeo 0 kB/s, tela preta).
     * Ao entrar em TransportStarted, repete o que o doAttach faz numa Surface nova: área real, margens e foco de vídeo.
     */
    private fun requestVideoOnSurface() = synchronized(lock) {
        val s = surface ?: return@synchronized
        if (suspendMask != 0) return@synchronized
        val moved = HeadUnitScreenConfig.updateSurfaceDimensions(surfaceW, surfaceH)
        reannounceMargins()   // no-op até o service discovery anunciar a geometria real
        comm.send(VideoFocusEvent(gain = true, unsolicited = true))
        app.videoDecoder.notifyVideoDimensions()
        AppLog.i("AaEngineService: vídeo pedido ao entrar em RUNNING (surface ${surfaceW}x$surfaceH, moved=$moved, s=${s.isValid})")
    }

    private fun reannounceMargins() {
        if (!MarginSendPolicy.shouldSend(HeadUnitScreenConfig.hasAnnouncement(), HeadUnitScreenConfig.marginsMatchAnnounced())) return
        comm.sendUpdateUiConfigRequest(HeadUnitScreenConfig.getLeftMargin(), HeadUnitScreenConfig.getTopMargin(),
            HeadUnitScreenConfig.getRightMargin(), HeadUnitScreenConfig.getBottomMargin())
        HeadUnitScreenConfig.recordAnnouncedMargins(HeadUnitScreenConfig.getWidthMargin(), HeadUnitScreenConfig.getHeightMargin())
    }

    /** Síncrono: o Shell chama dentro de surfaceDestroyed; a Surface não pode ser tocada depois de retornar. */
    private fun doDetach() {
        // Seção síncrona mínima: o Shell está BLOQUEADO na thread principal (surfaceDestroyed) até aqui retornar. O que o contrato da
        // Surface exige é soltá-la do decodificador e do `surface`. O aviso de perda de foco de vídeo ao telefone sai FORA do `lock`
        // (que doTouch segura enquanto monta e envia o toque), mas ainda ANTES de retornar: o attachSurface seguinte (oneway) só
        // existe depois deste retorno, então um ganho de foco nunca é ultrapassado por uma perda atrasada (tela preta).
        val sendFocusLoss = synchronized(lock) {
            val s = surface ?: return
            val wasStreaming = comm.connectionState.value is CommManager.ConnectionState.TransportStarted
            app.videoDecoder.detachSurfaceIfCurrent(s, "shell-surface-destroyed")
            surface = null
            wasStreaming
        }
        if (sendFocusLoss) comm.send(VideoFocusEvent(gain = false, unsolicited = false))
    }

    // ---- entrada ---------------------------------------------------------------------------------------------------------

    private fun doTouch(action: Int, actionIndex: Int, ids: IntArray, xs: FloatArray, ys: FloatArray) {
        val local = when (action) {
            MotionEvent.ACTION_DOWN -> RemoteTouchPolicy.Local.DOWN
            MotionEvent.ACTION_POINTER_DOWN -> RemoteTouchPolicy.Local.POINTER_DOWN
            MotionEvent.ACTION_MOVE -> RemoteTouchPolicy.Local.MOVE
            MotionEvent.ACTION_POINTER_UP -> RemoteTouchPolicy.Local.POINTER_UP
            MotionEvent.ACTION_UP -> RemoteTouchPolicy.Local.UP
            MotionEvent.ACTION_CANCEL -> RemoteTouchPolicy.Local.CANCEL
            else -> return
        }
        if (suspendMask != 0) return                      // ré/chamada: nada vai ao telefone
        val n = minOf(ids.size, xs.size, ys.size)
        val pointers = List(n) { RemoteTouchPolicy.Pointer(ids[it], xs[it], ys[it]) }
        val vw = HeadUnitScreenConfig.getNegotiatedWidth()
        val vh = HeadUnitScreenConfig.getNegotiatedHeight()
        synchronized(lock) {
            if (vw <= 0 || vh <= 0 || surfaceW <= 0 || surfaceH <= 0) return
            val sends = touch.onEvent(local, actionIndex, pointers, false, false, 8f)
            val ts = SystemClock.elapsedRealtime()
            for (send in sends) {
                val data = send.pointers.map { p ->
                    val c = TouchCoordinateMapper.map(p.x, p.y, surfaceW.toFloat(), surfaceH.toFloat(), vw, vh,
                        HeadUnitScreenConfig.getWidthMargin().toFloat(), HeadUnitScreenConfig.getHeightMargin().toFloat(),
                        app.settings.videoFitMode, app.settings.hudMirroring)
                    Triple(p.id, c.x, c.y)
                }
                comm.send(TouchEvent(ts, TouchEvent.pointerAction(send.action), send.actionIndex, data))
            }
        }
    }

    private fun doKey(code: Int) {
        if (suspendMask != 0) return
        if (code == KeyEvent.KEYCODE_VOICE_ASSIST || code == KeyEvent.KEYCODE_SEARCH) { comm.sendToggleVoiceAssistant(); return }
        comm.sendKey(code, true, null, "shell")
        comm.sendKey(code, false, null, "shell")
    }

    private fun sendNight() { comm.send(NightModeEvent(night)) }

    // ---- ré / chamada ----------------------------------------------------------------------------------------------------

    /** Pausa/retoma vídeo e áudio sem derrubar a sessão, com o mesmo par que o OHU usa em tela apagada/despertar. */
    private fun setSuspend(bit: Int, on: Boolean) {
        val before = suspendMask
        suspendMask = if (on) before or bit else before and bit.inv()
        if (suspendMask == before) return
        broadcast { it.onSuspended(suspendMask) }
        if (comm.connectionState.value !is CommManager.ConnectionState.TransportStarted) return
        if (before == 0) comm.pauseForSleep()
        else if (suspendMask == 0) synchronized(lock) {
            surface?.let { s -> app.videoDecoder.setSurface(null); app.videoDecoder.setSurface(s, VideoSurfaceKind.DIRECT_DISPLAY) }
            comm.retakeVideoFocusForKeyframe()
        }
    }

    private companion object {
        const val TAG = "AaEngineService"
        const val DIAG_TAG = "308os.aa"
        const val NOTIF_ID = 3081
        const val CHANNEL_ID = "aa_engine"
    }
}
