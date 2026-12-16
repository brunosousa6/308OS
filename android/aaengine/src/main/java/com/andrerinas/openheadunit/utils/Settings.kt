package com.andrerinas.openheadunit.utils

import com.andrerinas.openheadunit.connection.usb.UsbAutoStartPolicy
import com.andrerinas.openheadunit.connection.usb.UsbPlugInPolicy
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.util.Log
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.hardware.usb.UsbDevice
import android.location.Location
import android.media.AudioManager
import android.os.Build
import com.andrerinas.openheadunit.aap.DimPolicy
import com.andrerinas.openheadunit.input.InputAction
import com.andrerinas.openheadunit.input.InputActionCodec
import com.andrerinas.openheadunit.input.KeyBindingPolicy
import com.andrerinas.openheadunit.input.KeyCode
import com.andrerinas.openheadunit.input.toInputAction
import com.andrerinas.openheadunit.input.MediaKeyRoutingPolicy
import com.andrerinas.openheadunit.location.SpeedVolumePolicy
import com.andrerinas.openheadunit.decoder.video.VideoFaultInjector
import com.andrerinas.openheadunit.decoder.video.AuxDisplayProfilePolicy
import com.andrerinas.openheadunit.decoder.video.DeviceMemoryProfile
import com.andrerinas.openheadunit.decoder.audio.PlaybackFocusPolicy
import com.andrerinas.openheadunit.aap.VehicleTypePolicy
import com.andrerinas.openheadunit.aap.protocol.proto.Control
import com.andrerinas.openheadunit.connection.usb.UsbBlacklistPolicy
import com.andrerinas.openheadunit.connection.usb.UsbDeviceCompat

class Settings(private val context: Context) {

    private val _prefs: SharedPreferences? by lazy {
        try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        } catch (e: Exception) {
            null
        }
    }

    private val prefs: SharedPreferences
        get() = _prefs ?: throw IllegalStateException("SharedPreferences in credential encrypted storage are not available until after user is unlocked")

    var bluetoothAddress: String
        get() = prefs.getString("bt-address", "")!!
            .let { if (BluetoothAddressSeedPolicy.isLegacyDefault(it)) "" else it }
        set(value) = prefs.edit().putString("bt-address", value).apply()

    var bluetoothAnnounceMode: String?
        get() = prefs.getString("bt-announce", null)
        set(value) = prefs.edit().putString("bt-announce", value).apply()

    var lastKnownLocation: Location
        get() {
            val latitudeBits = prefs.getLong("last-loc-latitude", (32.0864169).toRawBits())
            val longitudeBits = prefs.getLong("last-loc-longitude", (34.7557871).toRawBits())

            val location = Location("")
            location.latitude = java.lang.Double.longBitsToDouble(latitudeBits)
            location.longitude = java.lang.Double.longBitsToDouble(longitudeBits)
            return location
        }
        set(location) {
            prefs.edit()
                .putLong("last-loc-latitude", location.latitude.toRawBits())
                .putLong("last-loc-longitude", location.longitude.toRawBits())
                .apply()
        }

    var resolutionId: Int
        get() = prefs.getInt("resolutionId", 0)
        set(value) = prefs.edit().putInt("resolutionId", value).apply()

    // How the video is fitted into the panel, in CSS object-fit terms: FILL stretches,
    // CONTAIN letterboxes, COVER crops. Migrated from the old "stretch_to_fill" boolean,
    // which the legacy forcedScale/SurfaceView path read inverted (true = bars), so the
    // migration has to branch on forced_scale rather than map the boolean straight across.
    var videoFitMode: VideoFitMode
        get() = VideoFitPolicy.resolve(
            storedFitMode = if (prefs.contains("video-fit-mode")) prefs.getInt("video-fit-mode", VideoFitMode.FILL.value) else null,
            legacyStretch = if (prefs.contains("stretch_to_fill")) prefs.getBoolean("stretch_to_fill", true) else null,
            legacyForcedScale = prefs.getBoolean("forced_scale", false),
            legacyViewMode = prefs.getInt("view-mode", 1)
        )
        set(value) { prefs.edit().putInt("video-fit-mode", value.value).apply() }

    enum class VideoFitMode(val value: Int) {
        FILL(0),
        CONTAIN(1),
        COVER(2);

        companion object {
            private val map = values().associateBy(VideoFitMode::value)
            fun fromInt(value: Int) = map[value]
        }
    }

    // Car Launcher / Home App mode
    var enableCarLauncher: Boolean
        get() = prefs.getBoolean(KEY_ENABLE_CAR_LAUNCHER, false)
        set(value) { prefs.edit().putBoolean(KEY_ENABLE_CAR_LAUNCHER, value).apply() }

    val isCarLauncherActive: Boolean
        get() = enableCarLauncher

    // Action when tapping "Exit" inside Android Auto
    var aaExitAction: ExitAction
        get() {
            if (isCarLauncherActive) {
                val action = rawAaExitAction
                return if (action == ExitAction.OEM_LAUNCHER) ExitAction.APP_HOME else action
            }
            return rawAaExitAction
        }
        set(action) { rawAaExitAction = action }

    var rawAaExitAction: ExitAction
        get() {
            val value = prefs.getInt("aa-exit-action", ExitAction.DISCONNECT.value)
            return ExitAction.fromInt(value)
        }
        set(action) {
            prefs.edit().putInt("aa-exit-action", action.value).apply()
        }

    enum class ExitAction(val value: Int) {
        OEM_LAUNCHER(0),
        APP_HOME(1),
        DISCONNECT(2);

        companion object {
            private val map = values().associateBy(ExitAction::value)
            fun fromInt(value: Int) = map[value] ?: DISCONNECT
        }
    }

    // Forced scale for older devices (SurfaceView fix)
    // `forced_scale` was removed as a live setting (the normal SurfaceView layout path handles
    // Android < 7 cleanly without it). The old preference key is still read once above when
    // migrating legacy `stretch_to_fill` users into `video-fit-mode`.

    // HUD Mode (Horizontal flip for windshield reflection)
    var hudMirroring: Boolean
        get() = prefs.getBoolean("hud_mirroring", false)
        set(value) { prefs.edit().putBoolean("hud_mirroring", value).apply() }

    /**
     * The rate the microphone hardware is opened at when 16 kHz cannot be opened. Not what the phone
     * receives: that is always 16 kHz mono, because Android Auto validates the announced config and
     * rejects anything outside {16000, 48000} Hz.
     *
     * The list used to run 8000 to 48000 and the announcement was hardcoded at 16000, so every other
     * choice sent the phone PCM at a rate it had never been told about. A stored value from then is
     * migrated here rather than in a one-shot, since only the two remaining rates convert cleanly.
     */
    var micSampleRate: Int
        get() {
            val stored = prefs.getInt("mic-sample-rate", MicSampleRates.first())
            return if (stored in MicSampleRates) stored else MicSampleRates.first()
        }
        set(sampleRate) {
            prefs.edit().putInt("mic-sample-rate", sampleRate).apply()
        }

    var useGpsForNavigation: Boolean
        get() = prefs.getBoolean("gps-navigation", true)
        set(value) {
            prefs.edit().putBoolean("gps-navigation", value).apply()
        }

    var showNavigationNotifications: Boolean
        get() = prefs.getBoolean("show-navigation-notifications", false)
        set(value) {
            prefs.edit().putBoolean("show-navigation-notifications", value).apply()
        }

    /**
     * Apps the user named to get their own copy of the navigation update broadcast, addressed with
     * `setPackage()`. Empty by default, which keeps the broadcast to the signature permission only.
     * See [com.andrerinas.openheadunit.aap.NavigationUpdateSharePolicy] for who actually gets it.
     *
     * Inert on the Play Store flavor: [NavigationShareControl.isAvailable] is false there, so the
     * row is never rendered and nothing is sent to these packages.
     *
     * Not in backups and not writable through external configuration (see
     * [SettingsBackupManager]): naming an app is a data-sharing grant, so only the user makes it,
     * on this unit. A settings reset still clears it.
     */
    var navigationUpdateSharePackages: Set<String>
        get() = prefs.getStringSet(KEY_NAVIGATION_UPDATE_SHARE_PACKAGES, null)?.toSet() ?: emptySet()
        set(value) { prefs.edit().putStringSet(KEY_NAVIGATION_UPDATE_SHARE_PACKAGES, value).apply() }

    /**
     * Show the projection over the lock screen. While the unit is locked nothing reaches the phone:
     * touches, keys and scroll are held back (see [com.andrerinas.openheadunit.input.LockedInputPolicy]),
     * so the map and directions can be read but nothing can be opened. Off by default.
     */
    var showOverLockScreen: Boolean
        get() = prefs.getBoolean("show-over-lock-screen", false)
        set(value) {
            prefs.edit().putBoolean("show-over-lock-screen", value).apply()
        }

    var nightMode: NightMode
        get() {
            val value = prefs.getInt("night-mode", 0)
            return NightMode.fromInt(value) ?: NightMode.AUTO
        }
        set(nightMode) {
            prefs.edit().putInt("night-mode", nightMode.value).apply()
        }

    var nightModeThresholdLux: Int
        get() = prefs.getInt("night-mode-threshold-lux", 100)
        set(value) {
            prefs.edit().putInt("night-mode-threshold-lux", value).apply()
        }

    var nightModeThresholdBrightness: Int
        get() = prefs.getInt("night-mode-threshold-brightness", 100)
        set(value) {
            prefs.edit().putInt("night-mode-threshold-brightness", value).apply()
        }

    /**
     * Inverts interpretation of Settings.System.car_mode for ILL+ mode.
     * Default mapping: 0 = day, non-zero = night.
     */
    var carSignalInvert: Boolean
        get() = prefs.getBoolean("car-signal-invert", false)
        set(value) {
            prefs.edit().putBoolean("car-signal-invert", value).apply()
        }

    fun resolveCarSignalNight(carMode: Int): Boolean {
        val defaultNight = carMode != 0
        return if (carSignalInvert) !defaultNight else defaultNight
    }

    var keyCodes: MutableMap<Int, Int>
        get() {
            val set = prefs.getStringSet("key-codes", mutableSetOf())!!
            val map = mutableMapOf<Int, Int>()
            set.forEach {
                val codes = it.split("-")
                map[codes[0].toInt()] = codes[1].toInt()
            }
            val migrated = KeyCode.migrateLegacyNightKey(map)
            if (migrated != map) keyCodes = migrated.toMutableMap()
            return migrated.toMutableMap()
        }
        set(codesMap) {
            val list: List<String> = codesMap.map { "${it.key}-${it.value}" }
            prefs.edit().putStringSet("key-codes", list.toSet()).apply()
        }

    /**
     * What each physical key does (physical key code → action), stored as `"<physical>=<action>"`
     * with [InputActionCodec]. Until it is first written, it is read from the older [keyCodes] map,
     * so mappings learned before bindings existed keep working.
     */
    var keyBindings: Map<Int, InputAction>
        get() {
            val stored = prefs.getStringSet(KEY_BINDINGS, null)
            if (stored == null) {
                if (!prefs.contains("key-codes")) return emptyMap()
                val migrated = KeyBindingPolicy.fromLegacy(keyCodes)
                keyBindings = migrated
                return migrated
            }
            val map = mutableMapOf<Int, InputAction>()
            for (entry in stored) {
                val separator = entry.indexOf('=')
                if (separator <= 0) continue
                val physical = entry.substring(0, separator).toIntOrNull() ?: continue
                val action = InputActionCodec.decode(entry.substring(separator + 1))
                if (action != InputAction.None) map[physical] = action
            }
            return map
        }
        set(bindings) {
            val set = bindings.filterValues { it != InputAction.None }
                .map { (physical, action) -> "$physical=${InputActionCodec.encode(action)}" }.toSet()
            prefs.edit().putStringSet(KEY_BINDINGS, set).apply()
        }


    enum class LogSource {
        LOGCAT,
        APPLOG_FILE
    }

    enum class LogLocation {
        DEFAULT,
        DOWNLOADS
    }

    /**
     * Where captured logs come from. Read on every [com.andrerinas.openheadunit.utils.AppLog.init],
     * including the one in `App.onCreate`, so this getter must not do any work.
     *
     * It used to resolve its default by spawning `logcat` to see whether the ROM allows it. That ran
     * on the main thread at every process start, even when the preference below already answered the
     * question, and on Android 13+ each spawn raises the system log-access consent dialog. A
     * restricted ROM is now detected from the capture that actually runs, in [LogExporter]'s
     * zero-byte branch.
     */
    var logSource: LogSource
        get() = LogSource.entries.getOrElse(prefs.getInt(KEY_LOG_SOURCE, LogSource.LOGCAT.ordinal)) { LogSource.LOGCAT }
        set(value) { prefs.edit().putInt(KEY_LOG_SOURCE, value.ordinal).apply() }

    var logLocation: LogLocation
        get() = LogLocation.entries.getOrElse(prefs.getInt(KEY_LOG_LOCATION, LogLocation.DEFAULT.ordinal)) { LogLocation.DEFAULT }
        set(value) { prefs.edit().putInt(KEY_LOG_LOCATION, value.ordinal).apply() }

    /** Whether log capture should be active across restarts. Default: false (disabled). */
    var exporterCaptureEnabled: Boolean
        get() = prefs.getBoolean(KEY_LOG_CAPTURE_ENABLED, false)
        set(value) { prefs.edit().putBoolean(KEY_LOG_CAPTURE_ENABLED, value).apply() }
    var logLevel: Int
        get() = prefs.getInt(KEY_LOG_LEVEL, Log.INFO)
        set(value) { prefs.edit().putInt(KEY_LOG_LEVEL, value).apply() }

    var viewMode: ViewMode
        get() {
            val value = prefs.getInt("view-mode", 1)
            return ViewMode.fromInt(value)!!
        }
        set(viewMode) {
            prefs.edit().putInt("view-mode", viewMode.value).apply()
        }

    var screenOrientation: ScreenOrientation
        get() {
            val value = prefs.getInt(KEY_SCREEN_ORIENTATION, 0)
            return ScreenOrientation.fromInt(value) ?: ScreenOrientation.SYSTEM
        }
        set(orientation) {
            prefs.edit().putInt(KEY_SCREEN_ORIENTATION, orientation.value).apply()
        }

    var dpiPixelDensity: Int
        get() = prefs.getInt("dpi-pixel-density", 0) // Default 0 for Auto
        set(value) {
            prefs.edit().putInt("dpi-pixel-density", value).apply()
        }

    /** The layout Auto works inside, a [DisplayLayoutPolicy.Pane] name; empty is the plain Automatic. */
    var dpiAutoLayout: String
        get() = prefs.getString("dpi-auto-layout", "") ?: ""
        set(value) { prefs.edit().putString("dpi-auto-layout", value).apply() }

    /** The DPI screen's "Use anyway": send a stored DPI above the canvas floor (HUIG or portrait) as is. */
    var dpiFloorOverride: Boolean
        get() = prefs.getBoolean("dpi-floor-override", false)
        set(value) { prefs.edit().putBoolean("dpi-floor-override", value).apply() }

    /** The wizard's screen size, a [SystemOptimizer.DisplaySizePreset] name; null until picked. */
    var displaySizePreset: String?
        get() = prefs.getString("display-size-preset", null)
        set(value) { prefs.edit().putString("display-size-preset", value).apply() }

    var pixelAspectRatioE4: Int
        get() = prefs.getInt("pixel-aspect-ratio-e4", 10000) // Default 10000 = 1.0 (square pixels)
        set(value) {
            prefs.edit().putInt("pixel-aspect-ratio-e4", value).apply()
        }

    // Custom Insets (Screen Margins)
    var insetLeft: Int
        get() = prefs.getInt("inset-left", 0)
        set(value) { prefs.edit().putInt("inset-left", value).apply() }

    var insetTop: Int
        get() = prefs.getInt("inset-top", 0)
        set(value) { prefs.edit().putInt("inset-top", value).apply() }

    var insetRight: Int
        get() = prefs.getInt("inset-right", 0)
        set(value) { prefs.edit().putInt("inset-right", value).apply() }

    var insetBottom: Int
        get() = prefs.getInt("inset-bottom", 0)
        set(value) { prefs.edit().putInt("inset-bottom", value).apply() }

    // Cached Surface Dimensions (used to avoid mismatch flicker on next start)
    var cachedSurfaceWidth: Int
        get() = prefs.getInt("cached-surface-width", 0)
        set(value) { prefs.edit().putInt("cached-surface-width", value).apply() }

    var cachedSurfaceHeight: Int
        get() = prefs.getInt("cached-surface-height", 0)
        set(value) { prefs.edit().putInt("cached-surface-height", value).apply() }

    var cachedSurfaceSettingsHash: Int
        get() = prefs.getInt("cached-surface-settings-hash", 0)
        set(value) { prefs.edit().putInt("cached-surface-settings-hash", value).apply() }

    var fullscreenMode: FullscreenMode
        get() {
            // Migration logic
            if (!prefs.contains("fullscreen-mode") && prefs.contains("start-in-fullscreen-mode")) {
                val old = prefs.getBoolean("start-in-fullscreen-mode", true)
                val migrated = if (old) FullscreenMode.IMMERSIVE else FullscreenMode.NONE
                prefs.edit().putInt("fullscreen-mode", migrated.value).apply()
                return migrated
            }
            val value = prefs.getInt("fullscreen-mode", FullscreenMode.IMMERSIVE.value)
            return FullscreenMode.fromInt(value) ?: FullscreenMode.IMMERSIVE
        }
        set(value) { prefs.edit().putInt("fullscreen-mode", value.value).apply() }

    var forceSoftwareDecoding: Boolean
        get() = prefs.getBoolean("force-software-decoding", false)
        set(value) { prefs.edit().putBoolean("force-software-decoding", value).apply() }

    var softwareVideoDecoder: SoftwareVideoDecoder
        get() {
            val value = prefs.getInt("software-video-decoder", SoftwareVideoDecoder.BUNDLED_FFMPEG.value)
            return SoftwareVideoDecoder.fromInt(value) ?: SoftwareVideoDecoder.BUNDLED_FFMPEG
        }
        set(value) { prefs.edit().putInt("software-video-decoder", value.value).apply() }

    /**
     * Deliberately corrupts the projected video stream, for testing the reassembler's failure paths.
     *
     * Off, and meant to stay off. The artifact reports this exists for come from units we do not
     * have, and a healthy rig never produces the conditions that cause them - so without this there
     * is no way to show a fix works except to wait for a reporter's next drive. Every injected fault
     * is logged, so a log captured with this left on cannot be mistaken for a log of a real fault.
     */
    var debugVideoFaultInjection: VideoFaultInjector.Mode
        get() {
            val value = prefs.getInt("debug-video-fault-injection", VideoFaultInjector.Mode.OFF.value)
            return VideoFaultInjector.Mode.fromInt(value) ?: VideoFaultInjector.Mode.OFF
        }
        set(value) { prefs.edit().putInt("debug-video-fault-injection", value.value).apply() }

    /**
     * Overrides how much memory the video pipeline believes this device has.
     *
     * Null means measure it. Set, it lets a well-provisioned rig run the constrained path, which is
     * otherwise only reachable on hardware we do not have. Stored by name rather than by ordinal so
     * reordering the enum cannot silently change what a stored value means.
     */
    var debugForceMemoryProfile: DeviceMemoryProfile?
        get() = DeviceMemoryProfile.fromName(prefs.getString("debug-force-memory-profile", null))
        set(value) { prefs.edit().putString("debug-force-memory-profile", value?.name).apply() }

    /**
     * Keeps this app's dummy VPN up for the life of a Native AA session, not only offline Self Mode.
     *
     * Two reporters on different hardware describe the same periodic media outage going quiet while
     * the dummy VPN happened to be active. **The mechanism is unproven.** The setting's own
     * description tells the user it is so the chip stops looking for other networks, which is the
     * working theory and the right thing to tell somebody deciding whether to try it, but nothing
     * in this app has measured that and this comment must not be read as saying otherwise.
     *
     * Off by default. While it is up, every *other* app on the head unit loses IPv4: the tun routes
     * 0.0.0.0/0 into a descriptor nobody reads. This app is excluded from it, so the projection
     * link is unaffected.
     *
     * Inert on the Play Store flavor, which ships no VPN at all: [VpnControl.isVpnAvailable] is
     * false there, so the toggle is never rendered and nothing acts on this value.
     *
     * Only acted on for a Native AA wireless session; see
     * [com.andrerinas.openheadunit.utils.DummyVpnPolicy.shouldStartForSession], which explains why
     * the mode has to be re-tested at the point of use rather than trusted from this flag.
     */
    var keepDummyVpnDuringSession: Boolean
        get() = prefs.getBoolean("keep-dummy-vpn-during-session", false)
        set(value) { prefs.edit().putBoolean("keep-dummy-vpn-during-session", value).apply() }

    /** Opens a plugged-in CarPlay box instead of ignoring it. Off until a real box and iPhone pass. */
    var carPlayBoxEnabled: Boolean
        get() = prefs.getBoolean("carplay-box-enabled", false)
        set(value) { prefs.edit().putBoolean("carplay-box-enabled", value).apply() }

    /** Opens an iPhone itself, with no box. Off until an iPhone round passes. */
    var carPlayNativeEnabled: Boolean
        get() = prefs.getBoolean("carplay-native-enabled", false)
        set(value) { prefs.edit().putBoolean("carplay-native-enabled", value).apply() }

    /**
     * Set once three wireless sessions in a row on one link set up every channel and rendered nothing.
     *
     * The conclusion rather than the counter, the way `playback-focus-self-defeating` is: the
     * streak itself is [com.andrerinas.openheadunit.connection.VideoStarvationPolicy]'s and lives
     * in memory. Cleared only by the user changing the resolution or the frame rate, because the
     * cap is what makes the session render and clearing it on a rendering session would earn it
     * again every time. Read it through CommManager.linkProvedTooSlow, which applies it to the
     * session's link.
     */
    var videoProfileStarvationCapStored: Boolean
        get() = prefs.getBoolean("video-profile-starvation-cap", false)
        set(value) { prefs.edit().putBoolean("video-profile-starvation-cap", value).apply() }

    /** The links [videoProfileStarvationCapStored] covers, encoded by VideoStarvationPolicy. Empty means every link, which is how a cap stored before links were kept reads. */
    var videoProfileStarvationCapLinks: Set<String>
        get() = prefs.getStringSet("video-profile-starvation-cap-links", null)?.toSet() ?: emptySet()
        set(value) { prefs.edit().putStringSet("video-profile-starvation-cap-links", HashSet(value)).apply() }

    /**
     * Asks the decoder for low-latency mode, through whichever key its vendor understands.
     *
     * Off by default, and it stays off until a log from a real device shows the key changing the
     * decode latency on the throughput line - not merely being accepted, which a component can do
     * while ignoring it. The configure ladder is what makes turning it on cheap to try: a rejected
     * key costs one retry instead of the session. See
     * [com.andrerinas.openheadunit.decoder.video.DecoderConfigLadder].
     */
    var debugVideoLowLatency: Boolean
        get() = prefs.getBoolean("debug-video-low-latency", false)
        set(value) { prefs.edit().putBoolean("debug-video-low-latency", value).apply() }

    /**
     * Holds the feed thread for this many milliseconds after every frame it hands the codec,
     * simulating a decoder slower than the stream.
     *
     * Off at 0, and meant to stay off. The backpressure path only engages when a codec cannot
     * drain the negotiated rate, which a healthy rig never produces - so without this there is
     * no way to show the pacing works except to wait for a reporter's next drive. The hold sits
     * after the feed rather than inside the codec's own wait, so the codec stays healthy and
     * rendering while the queue fills: the same shape as a real decoder at its ceiling, which
     * keeps decoding all through the event. A session with this on announces it loudly at
     * feed-thread start, so a captured log can never be mistaken for a log of a real fault.
     * Capped so a forgotten setting slows a session to a crawl rather than reading as a dead
     * decoder.
     */
    var debugVideoFeedHoldMs: Int
        get() = prefs.getInt("debug-video-feed-hold-ms", 0)
        set(value) { prefs.edit().putInt("debug-video-feed-hold-ms", value.coerceIn(0, 250)).apply() }

    /** One-shot: the next USB bulk read is discarded as failed. Set only by the automation receiver. */
    var debugUsbReadFault: Boolean
        get() = prefs.getBoolean("debug-usb-read-fault", false)
        set(value) { prefs.edit().putBoolean("debug-usb-read-fault", value).apply() }

    /** One in this many of the targeted messages is faulted. See [debugVideoFaultInjection]. */
    var debugVideoFaultRate: Int
        get() = prefs.getInt("debug-video-fault-rate", VideoFaultInjector.DEFAULT_RATE)
        set(value) {
            prefs.edit()
                .putInt("debug-video-fault-rate", value.coerceIn(VideoFaultInjector.MIN_RATE, VideoFaultInjector.MAX_RATE))
                .apply()
        }

    /**
     * Stop injecting after this many faults, or 0 to keep going for the whole session.
     *
     * What a bounded run buys is the second half of the measurement: a stream that is still being
     * corrupted stays broken no matter what the recovery code does, so only a run that stops can
     * show whether the picture comes back. See [VideoFaultInjector.budget].
     */
    var debugVideoFaultBudget: Int
        get() = prefs.getInt("debug-video-fault-budget", VideoFaultInjector.UNLIMITED_BUDGET)
        set(value) {
            prefs.edit()
                .putInt("debug-video-fault-budget", value.coerceAtLeast(VideoFaultInjector.UNLIMITED_BUDGET))
                .apply()
        }

    var rightHandDrive: Boolean
        get() = prefs.getBoolean("right-hand-drive", false)
        set(value) { prefs.edit().putBoolean("right-hand-drive", value).apply() }

    // Vehicle info settings (sent to phone during Android Auto handshake)
    var vehicleDisplayName: String
        // Cosmetic: the phone shows this in its connection history and on the Android Auto
        // welcome screen. It is not the reported manufacturer, which stays "Google" unless
        // the user picks a real car brand — see the car step in OnboardingActivity.
        get() = prefs.getString("vehicle-display-name", "Open Headunit")!!
        set(value) { prefs.edit().putString("vehicle-display-name", value).apply() }

    var vehicleMake: String
        get() = prefs.getString("vehicle-make", "Google")!!
        set(value) { prefs.edit().putString("vehicle-make", value).apply() }

    var vehicleModel: String
        get() = prefs.getString("vehicle-model", "Desktop Head Unit")!!
        set(value) { prefs.edit().putString("vehicle-model", value).apply() }

    var vehicleYear: String
        get() = prefs.getString("vehicle-year", "2025")!!
        set(value) { prefs.edit().putString("vehicle-year", value).apply() }

    var vehicleId: String
        get() = prefs.getString("vehicle-id", "headlessunit-001")!!
        set(value) { prefs.edit().putString("vehicle-id", value).apply() }

    var vehicleType: Int
        get() = VehicleTypePolicy.sanitised(prefs.getInt("vehicle-type", VehicleTypePolicy.CAR))
        set(value) { prefs.edit().putInt("vehicle-type", value).apply() }

    var headUnitMake: String
        get() = prefs.getString("head-unit-make", "Google")!!
        set(value) { prefs.edit().putString("head-unit-make", value).apply() }

    var headUnitModel: String
        get() = prefs.getString("head-unit-model", "Desktop Head Unit")!!
        set(value) { prefs.edit().putString("head-unit-model", value).apply() }

    var hideBatteryLevel: Boolean
        get() = prefs.getBoolean("hide-battery-level", false)
        set(value) { prefs.edit().putBoolean("hide-battery-level", value).apply() }

    var hidePhoneSignal: Boolean
        get() = prefs.getBoolean("hide-phone-signal", false)
        set(value) { prefs.edit().putBoolean("hide-phone-signal", value).apply() }

    var hideClock: Boolean
        get() = prefs.getBoolean("hide-clock", false)
        set(value) { prefs.edit().putBoolean("hide-clock", value).apply() }

    var hideExitButton: Boolean
        get() = prefs.getBoolean("hide-exit-button", false)
        set(value) { prefs.edit().putBoolean("hide-exit-button", value).apply() }


    var videoCodec: String
        get() = prefs.getString("video-codec", "Auto")!!
        set(value) { prefs.edit().putString("video-codec", value).apply() }

    /** Requests only GAL 1.2, as releases before negotiation did. Applies at the next connection. */
    var galCompatibilityMode: Boolean
        get() = prefs.getBoolean("gal-compatibility-mode", false)
        set(value) { prefs.edit().putBoolean("gal-compatibility-mode", value).apply() }

    var fpsLimit: Int
        get() = prefs.getInt("fps-limit", 60)
        set(value) { prefs.edit().putInt("fps-limit", value).apply() }

    /**
     * Whether a wireless session on a radio with no 5 GHz band is asked for less than the settings
     * above say. On by default: measured on such a link, a full-rate stream carried no frame at all.
     */
    var narrowBandProfileCap: Boolean
        get() = prefs.getBoolean("narrow-band-profile-cap", true)
        set(value) { prefs.edit().putBoolean("narrow-band-profile-cap", value).apply() }

    /** Which Android display the projection uses, by [DisplayTargetPolicy.Mode] ordinal. */
    var preferredDisplayMode: Int
        get() = prefs.getInt("preferred-display-mode", DisplayTargetPolicy.Mode.DEFAULT.ordinal)
        set(value) { prefs.edit().putInt("preferred-display-mode", value).apply() }

    /** The display id the user picked, honoured only while [preferredDisplayMode] is SECONDARY. */
    var preferredDisplayId: Int
        get() = prefs.getInt("preferred-display-id", DisplayTargetPolicy.DEFAULT_DISPLAY_ID)
        set(value) { prefs.edit().putInt("preferred-display-id", value).apply() }

    /** Where the second stream goes: an Android display, the network, or a USB adapter. */

    /** Seconds between the RTP push's keyframe requests while none arrives; 0 is off. */
    var auxRtpRefreshSeconds: Int
        get() = prefs.getInt("aux-rtp-refresh-seconds", 10)
        set(value) { prefs.edit().putInt("aux-rtp-refresh-seconds", value).apply() }

    /** Whether the second sink is announced as an auxiliary display or as the instrument cluster. */
    var auxDisplayRole: AuxDisplayProfilePolicy.Role
        get() = AuxDisplayProfilePolicy.roleOrDefault(prefs.getString("aux-display-role", null))
        set(value) { prefs.edit().putString("aux-display-role", value.name).apply() }

    /** What the auxiliary display opens with: the navigation map, or the turn card. */
    var auxDisplayContent: Int
        get() = prefs.getInt("aux-display-content", AuxDisplayProfilePolicy.KEYCODE_NAVIGATION)
        set(value) { prefs.edit().putInt("aux-display-content", value).apply() }

    // How the user primarily connects. Drives which options are surfaced in the Basic tab
    // (e.g. cable users do not see the Wireless Connection group there). UNSET shows everything.
    var primaryConnection: ConnectionKind
        get() = ConnectionKind.fromInt(prefs.getInt("primary-connection", ConnectionKind.UNSET.value))
        set(value) { prefs.edit().putInt("primary-connection", value.value).apply() }

    /**
     * The connection types the user actually uses (multi-select). Drives which settings are shown.
     * Empty = nothing chosen yet, so everything is shown. Migrated once from the legacy
     * single-choice [primaryConnection].
     */
    var connectionModes: Set<ConnectionMode>
        get() {
            val stored = prefs.getStringSet("connection-modes", null)
            if (stored != null) return stored.mapNotNull { ConnectionMode.fromKey(it) }.toSet()
            val migrated = migrateLegacyConnectionModes()
            connectionModes = migrated
            return migrated
        }
        set(value) {
            prefs.edit().putStringSet("connection-modes", value.map { it.key }.toSet()).apply()
        }

    private fun migrateLegacyConnectionModes(): Set<ConnectionMode> = when (primaryConnection) {
        ConnectionKind.USB_CABLE, ConnectionKind.USB_WIRELESS_ADAPTER -> setOf(ConnectionMode.USB)
        ConnectionKind.WIFI, ConnectionKind.NATIVE_AA -> setOf(ConnectionMode.WIFI)
        ConnectionKind.SELF_MODE -> setOf(ConnectionMode.SELF)
        ConnectionKind.ALL -> setOf(ConnectionMode.USB, ConnectionMode.WIFI)
        ConnectionKind.UNSET -> emptySet()
    }

    /** Whether USB-related settings should be shown (empty selection shows everything). */
    fun showsUsb(): Boolean = connectionModes.isEmpty() || ConnectionMode.USB in connectionModes
    /** Whether WiFi/wireless settings should be shown (empty selection shows everything). */
    fun showsWifi(): Boolean = connectionModes.isEmpty() || ConnectionMode.WIFI in connectionModes
    /** The external-GPS choice only applies when a phone is connected; false only for Self-only. */
    fun showsExternalGps(): Boolean = showsAndroidAuto() && (showsUsb() || showsWifi())

    /**
     * Which projection platform(s) the user uses. Drives which settings, wizard steps, and
     * background listeners are active. Migrated once: existing users with CarPlay already enabled
     * default to [ProjectionPlatform.BOTH], everyone else to [ProjectionPlatform.ANDROID_AUTO].
     */
    enum class ProjectionPlatform(val key: String) {
        ANDROID_AUTO("android_auto"),
        CARPLAY("carplay"),
        BOTH("both");

        val includesAndroidAuto: Boolean get() = this != CARPLAY
        val includesCarPlay: Boolean get() = this != ANDROID_AUTO

        companion object {
            fun fromKey(key: String?): ProjectionPlatform? = values().firstOrNull { it.key == key }
        }
    }

    var projectionPlatform: ProjectionPlatform
        get() {
            val stored = ProjectionPlatform.fromKey(prefs.getString("projection-platform", null))
            if (stored != null) return stored
            val migrated = if (carPlayNativeEnabled || carPlayBoxEnabled) {
                ProjectionPlatform.BOTH
            } else {
                ProjectionPlatform.ANDROID_AUTO
            }
            projectionPlatform = migrated
            return migrated
        }
        set(value) {
            prefs.edit().putString("projection-platform", value.key).apply()
        }

    fun showsAndroidAuto(): Boolean = projectionPlatform.includesAndroidAuto
    fun showsCarPlay(): Boolean = projectionPlatform.includesCarPlay

    var lastConnectionType: String
        get() = prefs.getString("last-connection-type", "")!!
        set(value) { prefs.edit().putString("last-connection-type", value).apply() }

    var lastConnectionIp: String
        get() = prefs.getString("last-connection-ip", "")!!
        set(value) { prefs.edit().putString("last-connection-ip", value).apply() }

    var lastConnectionUsbDevice: String
        get() = prefs.getString("last-connection-usb-device", "")!!
        set(value) { prefs.edit().putString("last-connection-usb-device", value).apply() }

    fun saveLastConnection(type: String, ip: String = "", usbDevice: String = "") {
        lastConnectionType = type
        lastConnectionIp = ip
        lastConnectionUsbDevice = usbDevice
    }

    /**
     * Whether the head unit records at all. Off leaves the microphone to the phone.
     *
     * Off does not omit the microphone service: Android Auto's required-service check refuses a
     * head unit that does not declare one. It declares it, declines every request, and sends
     * nothing, which is what frees the physical microphone for a Bluetooth headset or intercom.
     */
    var useHeadUnitMicrophone: Boolean
        get() = prefs.getBoolean("use-head-unit-microphone", true)
        set(value) {
            prefs.edit().putBoolean("use-head-unit-microphone", value).apply()
        }

    var enableAudioSink: Boolean
        get() = prefs.getBoolean("enable-audio-sink", true)
        set(value) { prefs.edit().putBoolean("enable-audio-sink", value).apply() }

    var staticAudioFocus: Boolean
        get() = prefs.getBoolean("static-audio-focus", false)
        set(value) { prefs.edit().putBoolean("static-audio-focus", value).apply() }

    // Whether AA playback takes system audio focus, so another local player (typically the car
    // radio) pauses while it runs. AUTO takes it until the phone is seen cutting its own audio in
    // response, which is what happens when this head unit is its Bluetooth A2DP sink. See
    // PlaybackFocusPolicy for the whole story; ALWAYS and NEVER are the manual overrides.
    var playbackFocusMode: PlaybackFocusPolicy.Mode
        get() = PlaybackFocusPolicy.Mode.fromInt(
            prefs.getInt("playback-focus-mode", PlaybackFocusPolicy.Mode.AUTO.value)
        )
        set(value) { prefs.edit().putInt("playback-focus-mode", value.value).apply() }

    // What AUTO learned: taking system audio focus stops the phone's own playback on this head
    // unit, so stop asking for it. Remembered because the trial that finds it out costs the user a
    // couple of interrupted tracks, and there is no reason to pay that at every connect. Re-picking
    // the focus mode clears it, which is the way back from a false positive.
    var playbackFocusSelfDefeating: Boolean
        get() = prefs.getBoolean("playback-focus-self-defeating", false)
        set(value) { prefs.edit().putBoolean("playback-focus-self-defeating", value).apply() }

    // Whether the physical media buttons reach Android Auto, or are left to the Bluetooth side that
    // may already act on the same press — two consumers of one button skip two tracks. See
    // MediaKeyRoutingPolicy. ALWAYS is the stored zero value so an unset preference keeps the
    // behaviour every existing install has.
    var mediaKeyRouting: MediaKeyRoutingPolicy.Mode
        get() = MediaKeyRoutingPolicy.Mode.fromInt(
            prefs.getInt("media-key-routing", MediaKeyRoutingPolicy.Mode.ALWAYS.value)
        )
        set(value) { prefs.edit().putInt("media-key-routing", value.value).apply() }

    // 308 OS T04 / UD-08s: 2 distinct wheel taps = 2 actions. ON (default since 2026-12-16): the Shell sends a unique
    // identity per gesture and KeyDebouncePolicy decides by identity. OFF = old time window (2 quick taps = 1 action).
    var wheelDoubleTapAsTwo: Boolean
        get() = prefs.getBoolean("wheel-double-tap-two", true)
        set(value) { prefs.edit().putBoolean("wheel-double-tap-two", value).apply() }

    // Whether the hardware volume buttons go to the phone through Android Auto instead of changing
    // this head unit's own volume. For a phone that keeps its audio (Audio Sink off, or playing to
    // the car over Bluetooth), where the local volume controls nothing Android Auto plays. Off is
    // the stored default, so an unset preference keeps the behaviour every existing install has.
    // Speed-dependent volume sends its steps the same way.
    var volumeKeysToPhone: Boolean
        get() = prefs.getBoolean("volume-keys-to-phone", false)
        set(value) { prefs.edit().putBoolean("volume-keys-to-phone", value).apply() }

    // Speed-dependent volume from this head unit's GPS; see SpeedVolumePolicy. OFF is the stored
    // zero value, so an unset preference leaves the volume alone.
    var speedVolumeMode: SpeedVolumePolicy.Mode
        get() = SpeedVolumePolicy.Mode.fromInt(
            prefs.getInt("speed-volume-mode", SpeedVolumePolicy.Mode.OFF.value)
        )
        set(value) { prefs.edit().putInt("speed-volume-mode", value.value).apply() }

    var separateAudioStreams: Boolean
        get() = prefs.getBoolean("separate-audio-streams", false)
        set(value) { prefs.edit().putBoolean("separate-audio-streams", value).apply() }

    // Which system stream each Android Auto audio channel is played on, stored as the
    // AudioManager.STREAM_* constant. Named after the AudioStreamType the channel is declared as
    // in ServiceDiscoveryResponse - MEDIA on ID_AUD, SPEECH on ID_AU1, SYSTEM on ID_AU2 - because
    // the Android stream a channel is pointed at is exactly what these choose, and naming them
    // after the streams instead made the two impossible to talk about apart.
    //
    // The defaults reproduce the mapping that separate streams always used, so an install that
    // never opens the screen behaves exactly as before; the pickers exist because head units route
    // the streams differently (a unit whose amplifier only unmutes on STREAM_MUSIC needs the
    // guidance channel moved off STREAM_VOICE_CALL to be heard at all).
    //
    // Only the media stream applies while separateAudioStreams is off: every channel then shares
    // it, which is what "a single multimedia stream" means.
    var mediaAudioStream: Int
        get() = prefs.getInt("media-audio-stream", AudioManager.STREAM_MUSIC)
        set(value) { prefs.edit().putInt("media-audio-stream", value).apply() }

    var guidanceAudioStream: Int
        get() = prefs.getInt("guidance-audio-stream", AudioManager.STREAM_VOICE_CALL)
        set(value) { prefs.edit().putInt("guidance-audio-stream", value).apply() }

    var systemAudioStream: Int
        get() = prefs.getInt("system-audio-stream", AudioManager.STREAM_NOTIFICATION)
        set(value) { prefs.edit().putInt("system-audio-stream", value).apply() }

    var micInputSource: Int
        get() = prefs.getInt("mic-input-source", 0) // Default: DEFAULT
        set(value) { prefs.edit().putInt("mic-input-source", value).apply() }

    // Keep the existing default when this key is absent. Explicit low-latency choices
    // still use the adaptive sink, and saved values are never migrated implicitly.
    var audioLatencyMultiplier: Int
        get() = prefs.getInt("audio-latency-multiplier", com.andrerinas.openheadunit.decoder.audio.AudioJitterBufferPolicy.DEFAULT_MULTIPLIER)
        set(value) { prefs.edit().putInt("audio-latency-multiplier", value).apply() }

    // Chunks the audio thread may hold before it starts dropping, or 0 for no limit. Bounded by
    // default: with no limit a link that stalls for a few hundred milliseconds hands over the
    // backlog in one burst and every chunk of it is played, so audio ends up running that far
    // behind the picture and never catches up. Dropping instead costs a moment of sound and keeps
    // the two together. 0 remains selectable for anyone who prefers the gap-free audio.
    //
    // The bound has to clear the window we hand the phone, or we drop sound the protocol told it
    // to send: AapControl advertises max_unacked 30 for wireless audio, so a burst that size is
    // legal and must fit. A chunk is one AAP message and its duration follows the channel's
    // config: around 20ms on 48kHz stereo media, several times that on the 16kHz mono guidance
    // channel, so this cannot be stated in milliseconds from here.
    var audioQueueCapacity: Int
        get() = prefs.getInt("audio-queue-capacity", 50)
        set(value) { prefs.edit().putInt("audio-queue-capacity", value).apply() }

    var audioMatchingMode: com.andrerinas.openheadunit.decoder.audio.AudioTimeCorrectionMode
        get() = com.andrerinas.openheadunit.decoder.audio.AudioTimeCorrectionMode.fromPreference(
            prefs.getString("audio-matching-mode", null))
        set(value) { prefs.edit().putString("audio-matching-mode", value.preferenceValue).apply() }

    var useAacAudio: Boolean
        get() = prefs.getBoolean("use-aac-audio", false)
        set(value) { prefs.edit().putBoolean("use-aac-audio", value).apply() }

    // Experimental backend: keep AudioTrack unless the user explicitly opts in.
    var useAAudioOutput: Boolean
        get() = prefs.getBoolean("use-aaudio-output", false)
        set(value) { prefs.edit().putBoolean("use-aaudio-output", value).apply() }

    var micEchoCanceler: Boolean
        get() = prefs.getBoolean("mic-echo-canceler", false)
        set(value) { prefs.edit().putBoolean("mic-echo-canceler", value).apply() }

    // Attach dummy Equalizer effect to AudioTrack/AudioMixer session to force HW DSP hardware routing
    var attachHwDspEqualizer: Boolean
        get() = prefs.getBoolean("attach_hw_dsp_equalizer", false)
        set(value) { prefs.edit().putBoolean("attach_hw_dsp_equalizer", value).apply() }

    var micNoiseSuppressor: Boolean
        get() = prefs.getBoolean("mic-noise-suppressor", false)
        set(value) { prefs.edit().putBoolean("mic-noise-suppressor", value).apply() }

    var micAutoGainControl: Boolean
        get() = prefs.getBoolean("mic-auto-gain-control", false)
        set(value) { prefs.edit().putBoolean("mic-auto-gain-control", value).apply() }

    var autoStartOnUsb: Boolean
        get() = prefs.getBoolean("auto-start-on-usb", false)
        set(value) { prefs.edit().putBoolean("auto-start-on-usb", value).apply() }

    var listenForUsbDevices: Boolean
        get() = prefs.getBoolean("listen-for-usb-devices", true)
        set(value) { prefs.edit().putBoolean("listen-for-usb-devices", value).apply() }

    var usbBlacklist: Set<String>
        @Synchronized get() = prefs.getStringSet(KEY_USB_BLACKLIST, null)?.toSet() ?: emptySet()
        @Synchronized set(value) { storeUsbBlacklist(UsbBlacklistPolicy.normalise(value)) }

    @Synchronized
    fun isUsbDeviceBlacklisted(device: UsbDevice): Boolean = UsbBlacklistPolicy.isBlacklisted(
        usbBlacklist, UsbDeviceCompat.blacklistKey(device), device.vendorId, device.productId
    )

    /**
     * Every write goes through here so the device-protected mirror can never fall behind. The
     * mirror is what [isUsbDeviceBlacklisted] reads on a locked boot, where credential storage
     * is unavailable and the check used to be skipped entirely.
     */
    private fun storeUsbBlacklist(value: Set<String>) {
        prefs.edit().putStringSet(KEY_USB_BLACKLIST, value).apply()
        syncUsbBlacklistToDeviceStorage(context, value)
    }

    var showToastMessages: Boolean
        get() = prefs.getBoolean("show-toast-messages", true)
        set(value) { prefs.edit().putBoolean("show-toast-messages", value).apply() }

    // Per-channel playback gain, as a percentage offset applied by AudioDecoder.setGain. Named
    // after the channel each one drives - MEDIA on ID_AUD, guidance on ID_AU1, system sounds on
    // ID_AU2 - which is not what the stored keys say: "assistant" and "navigation" were the old
    // names for the last two, and ID_AU2 was never the navigation channel (spoken directions
    // arrive on ID_AU1 with the assistant). The keys keep the old spelling because they are
    // shipped data and renaming them would reset every existing user's offsets.
    var mediaVolumeOffset: Int
        get() = prefs.getInt("media-volume-offset", 0)
        set(value) { prefs.edit().putInt("media-volume-offset", value).apply() }

    var guidanceVolumeOffset: Int
        get() = prefs.getInt("assistant-volume-offset", 0)
        set(value) { prefs.edit().putInt("assistant-volume-offset", value).apply() }

    var systemVolumeOffset: Int
        get() = prefs.getInt("navigation-volume-offset", 0)
        set(value) { prefs.edit().putInt("navigation-volume-offset", value).apply() }

    @SuppressLint("ApplySharedPref")
    fun commit() {
        prefs.edit().commit()
    }

    @SuppressLint("ApplySharedPref")
    fun reset() {
        prefs.edit().clear().commit()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            syncAutoStartOnBootToDeviceStorage(context, false)
            syncAutoStartOnScreenOnToDeviceStorage(context, false)
            syncAutoStartOnUsbToDeviceStorage(context, false)
            syncUsbConnectOnPlugInToDeviceStorage(context, UsbPlugInPolicy.DEFAULT_CONNECT_ON_PLUG_IN)
            syncAutoStartOnWifiToDeviceStorage(context, false)
            syncListenForUsbDevicesToDeviceStorage(context, true)
            syncAutoStartBtMacToDeviceStorage(context, "")
            // The legacy key alone left the set AutoStartReceiver actually reads intact, so a
            // reset kept auto-starting on the old phone.
            syncAutoStartBtMacsToDeviceStorage(context, emptySet())
            syncUsbBlacklistToDeviceStorage(context, emptySet())
        }
    }

    enum class Resolution(val id: Int, val resName: String, val width: Int, val height: Int, val codec: Control.Service.MediaSinkService.VideoConfiguration.VideoCodecResolutionType?) {
        AUTO(0, "Auto",0, 0, null),
        _800x480(1, "480p", 800, 480, Control.Service.MediaSinkService.VideoConfiguration.VideoCodecResolutionType._800x480),
        _1280x720(2, "720p", 1280, 720, Control.Service.MediaSinkService.VideoConfiguration.VideoCodecResolutionType._1280x720),
        _1920x1080(3, "1080p", 1920, 1080, Control.Service.MediaSinkService.VideoConfiguration.VideoCodecResolutionType._1920x1080),
        _2560x1440(4, "1440p (2K)", 2560, 1440, Control.Service.MediaSinkService.VideoConfiguration.VideoCodecResolutionType._2560x1440),
        _3840x2160(5, "2160p (4K)", 3840, 2160, Control.Service.MediaSinkService.VideoConfiguration.VideoCodecResolutionType._3840x2160);

        companion object {
            private val map = values().associateBy(Resolution::id)
            fun fromId(id: Int) = map[id]
            val allRes: Array<String>
                get() = values().map { it.resName }.toTypedArray()
            val allResolutions: Array<Resolution>
                get() = values()
        }
    }

    enum class SoftwareVideoDecoder(val value: Int) {
        DEVICE_MEDIACODEC(0),
        BUNDLED_FFMPEG(1);

        companion object {
            private val map = values().associateBy(SoftwareVideoDecoder::value)
            fun fromInt(value: Int) = map[value]
        }
    }

    enum class ConnectionKind(val value: Int) {
        UNSET(-1),
        USB_CABLE(0),
        USB_WIRELESS_ADAPTER(1),
        WIFI(2),
        NATIVE_AA(3),
        SELF_MODE(4),
        ALL(5);

        val isWireless: Boolean
            get() = this == USB_WIRELESS_ADAPTER || this == WIFI || this == NATIVE_AA

        /** Whether USB-only settings should be hidden for this connection choice. */
        fun hidesUsb(): Boolean = this == WIFI || this == NATIVE_AA || this == SELF_MODE

        /** Whether WiFi/Bluetooth settings should be hidden for this connection choice.
         * (Bluetooth is used to bridge WiFi, so it counts as WiFi scope.) */
        fun hidesWifi(): Boolean = this == USB_CABLE || this == USB_WIRELESS_ADAPTER || this == SELF_MODE

        companion object {
            private val map = values().associateBy(ConnectionKind::value)
            fun fromInt(value: Int) = map[value] ?: UNSET
        }
    }

    /** A connection type the user can pick in the multi-select (USB, WiFi or Self Mode). */
    enum class ConnectionMode(val key: String) {
        USB("usb"), WIFI("wifi"), SELF("self");

        companion object {
            fun fromKey(k: String) = values().firstOrNull { it.key == k }
        }
    }

    enum class NightMode(val value: Int) {
        AUTO(0),
        DAY(1),
        NIGHT(2),
        MANUAL_TIME(3),
        LIGHT_SENSOR(4),
        SCREEN_BRIGHTNESS(5),
        CAR_SIGNAL(6),
        LOCATION(7),
        SYSTEM(8);

        companion object {
            private val map = NightMode.values().associateBy(NightMode::value)
            fun fromInt(value: Int) = map[value]
        }
    }

    var nightModeManualStart: Int
        get() = prefs.getInt("night-mode-manual-start", 1140) // Default 19:00 (19 * 60)
        set(value) {
            prefs.edit().putInt("night-mode-manual-start", value).apply()
        }

    var nightModeManualEnd: Int
        get() = prefs.getInt("night-mode-manual-end", 420) // Default 07:00 (7 * 60)
        set(value) {
            prefs.edit().putInt("night-mode-manual-end", value).apply()
        }

    // Shared fixed point used as the sunrise/sunset reference when [useFixedSunriseLocation]
    // is on. Used by BOTH the app theme (AppTheme.AUTO_SUNRISE) and the Android Auto night
    // mode (NightMode.AUTO) so head units without GPS still compute correct day/night.
    // Defaults mirror lastKnownLocation.
    var useFixedSunriseLocation: Boolean
        get() = prefs.getBoolean("use-fixed-sun-location", false)
        set(value) { prefs.edit().putBoolean("use-fixed-sun-location", value).apply() }

    var fixedSunriseLatitude: Double
        get() = java.lang.Double.longBitsToDouble(
            prefs.getLong("fixed-sun-latitude", (32.0864169).toRawBits())
        )
        set(value) {
            prefs.edit().putLong("fixed-sun-latitude", value.toRawBits()).apply()
        }

    var fixedSunriseLongitude: Double
        get() = java.lang.Double.longBitsToDouble(
            prefs.getLong("fixed-sun-longitude", (34.7557871).toRawBits())
        )
        set(value) {
            prefs.edit().putLong("fixed-sun-longitude", value.toRawBits()).apply()
        }


    // User-defined places (Home, Garage, ...) for the "Location (by area)" theme mode.
    var geofenceLocations: List<com.andrerinas.openheadunit.location.GeofenceLocation>
        get() = com.andrerinas.openheadunit.location.GeofenceLocation.listFromJson(
            prefs.getString("geofence-locations", "[]")
        )
        set(value) {
            val json = com.andrerinas.openheadunit.location.GeofenceLocation.listToJson(value)
            prefs.edit().putString("geofence-locations", json).apply()
        }

    // Appearance to use in "Location (by area)" mode when outside every saved place.
    var locationOutsideNight: Boolean
        get() = prefs.getBoolean("location-outside-night", false)
        set(value) { prefs.edit().putBoolean("location-outside-night", value).apply() }

    companion object {
        const val PREFS_NAME = "settings"

        const val KEY_BINDINGS = "key-bindings"

        const val CONNECTION_TYPE_WIFI = "wifi"
        const val CONNECTION_TYPE_USB = "usb"
        /** SharedPreferences key; also used by [com.andrerinas.openheadunit.aap.AapService] for change listener. */
        const val KEY_LOG_LEVEL = "log-level"
        const val KEY_NAVIGATION_UPDATE_SHARE_PACKAGES = "navigation-update-share-packages"
        const val KEY_LOG_SOURCE = "log-source"
        const val KEY_LOG_LOCATION = "log-location"
        /** Persist whether log capture should be active across restarts. */
        const val KEY_LOG_CAPTURE_ENABLED = "log-capture-enabled"

        const val KEY_ENABLE_CAR_LAUNCHER = "enable-car-launcher"
        private const val DEVICE_PREFS_NAME = "settings_device_protected"
        const val KEY_USB_BLACKLIST = "usb-blacklist"

        /**
         * Reads the USB blacklist from device-protected storage, so a blacklisted device is
         * refused during a locked boot too. Falls back to regular prefs below API 24.
         */
        fun isUsbDeviceBlacklisted(context: Context, device: UsbDevice): Boolean {
            val prefs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                context.createDeviceProtectedStorageContext()
                    .getSharedPreferences(DEVICE_PREFS_NAME, Context.MODE_PRIVATE)
            } else {
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            }
            val blacklist = prefs.getStringSet(KEY_USB_BLACKLIST, null) ?: return false
            return UsbBlacklistPolicy.isBlacklisted(
                blacklist, UsbDeviceCompat.blacklistKey(device), device.vendorId, device.productId
            )
        }

        fun syncUsbBlacklistToDeviceStorage(context: Context, blacklist: Set<String>) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                context.createDeviceProtectedStorageContext()
                    .getSharedPreferences(DEVICE_PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putStringSet(KEY_USB_BLACKLIST, blacklist)
                    .apply()
            }
        }

        private const val KEY_AUTO_START_ON_BOOT = "auto-start-on-boot"

        /**
         * Syncs the auto-start-on-boot value to device-protected storage.
         * Call this whenever the user saves settings.
         */
        fun syncAutoStartOnBootToDeviceStorage(context: Context, enabled: Boolean) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val deviceContext = context.createDeviceProtectedStorageContext()
                deviceContext.getSharedPreferences(DEVICE_PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_AUTO_START_ON_BOOT, enabled)
                    .apply()
            }
        }

        private const val KEY_AUTO_START_ON_SCREEN_ON = "auto-start-on-screen-on"

        fun syncAutoStartOnScreenOnToDeviceStorage(context: Context, enabled: Boolean) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val deviceContext = context.createDeviceProtectedStorageContext()
                deviceContext.getSharedPreferences(DEVICE_PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_AUTO_START_ON_SCREEN_ON, enabled)
                    .apply()
            }
        }

        private const val KEY_AUTO_START_ON_USB = "auto-start-on-usb"
        const val KEY_SCREEN_ORIENTATION = "screen-orientation"
        private const val KEY_LISTEN_FOR_USB_DEVICES = "listen-for-usb-devices"
        private const val KEY_AUTO_START_BT_MAC = "auto-start-bt-mac"
        private const val KEY_AUTO_START_BT_MACS = "auto-start-bt-macs"

        fun syncAutoStartOnUsbToDeviceStorage(context: Context, enabled: Boolean) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val deviceContext = context.createDeviceProtectedStorageContext()
                deviceContext.getSharedPreferences(DEVICE_PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_AUTO_START_ON_USB, enabled)
                    .apply()
            }
        }

        private const val KEY_USB_CONNECT_ON_PLUG_IN = "usb-connect-on-plug-in"

        fun syncUsbConnectOnPlugInToDeviceStorage(context: Context, enabled: Boolean) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val deviceContext = context.createDeviceProtectedStorageContext()
                deviceContext.getSharedPreferences(DEVICE_PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_USB_CONNECT_ON_PLUG_IN, enabled)
                    .apply()
            }
        }

        private const val KEY_AUTO_START_ON_WIFI = "auto-start-on-wifi"
        fun syncAutoStartOnWifiToDeviceStorage(context: Context, enabled: Boolean) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val deviceContext = context.createDeviceProtectedStorageContext()
                deviceContext.getSharedPreferences(DEVICE_PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_AUTO_START_ON_WIFI, enabled)
                    .apply()
            }
        }

        fun syncListenForUsbDevicesToDeviceStorage(context: Context, enabled: Boolean) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val deviceContext = context.createDeviceProtectedStorageContext()
                deviceContext.getSharedPreferences(DEVICE_PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_LISTEN_FOR_USB_DEVICES, enabled)
                    .apply()
            }
        }


        fun syncAutoStartBtMacToDeviceStorage(context: Context, mac: String) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val deviceContext = context.createDeviceProtectedStorageContext()
                deviceContext.getSharedPreferences(DEVICE_PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_AUTO_START_BT_MAC, mac)
                    .apply()
            }
        }

        fun syncAutoStartBtMacsToDeviceStorage(context: Context, macs: Set<String>) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val deviceContext = context.createDeviceProtectedStorageContext()
                deviceContext.getSharedPreferences(DEVICE_PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putStringSet(KEY_AUTO_START_BT_MACS, macs)
                    .apply()
            }
        }

        /**
         * The two rates Android Auto accepts. 48000 is the fallback because it is a whole multiple
         * of 16000, so converting it needs no filter; 44100 and the rest were never usable.
         */
        val MicSampleRates = listOf(16000, 48000)

    }

    enum class ViewMode(val value: Int) {
        SURFACE(0),
        TEXTURE(1),
        GLES(2);

        companion object {
            private val map = values().associateBy(ViewMode::value)
            fun fromInt(value: Int) = map[value]
        }
    }

    enum class ScreenOrientation(val value: Int, val androidOrientation: Int) {
        SYSTEM(0, android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER),
        AUTO(1, android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR),
        LANDSCAPE(2, android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE),
        LANDSCAPE_REVERSE(3, android.content.pm.ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE),
        PORTRAIT(4, android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT),
        PORTRAIT_REVERSE(5, android.content.pm.ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT);

        companion object {
            private val map = values().associateBy(ScreenOrientation::value)
            fun fromInt(value: Int) = map[value]
        }
    }

    enum class FullscreenMode(val value: Int) {
        NONE(0),
        IMMERSIVE(1),
        STATUS_ONLY(2),
        IMMERSIVE_WITH_NOTCH(3);

        companion object {
            private val map = values().associateBy(FullscreenMode::value)
            fun fromInt(value: Int) = map[value]
        }
    }

    enum class GestureAction(val value: Int) {
        DISABLED(0),
        EXIT_DIALOG(1),
        TOGGLE_FULLSCREEN(2),
        NIGHT_OVERLAY(3),
        DIM_SCREEN(4);

        companion object {
            private val map = values().associateBy(GestureAction::value)
            fun fromInt(value: Int) = map[value]
        }
    }

    enum class NightOverlayTextSize(val value: Int) {
        SMALL(0),
        NORMAL(1),
        LARGE(2);

        companion object {
            private val map = values().associateBy(NightOverlayTextSize::value)
            fun fromInt(value: Int) = map[value]
        }
    }

    enum class NightOverlayBackground(val value: Int) {
        BLACK(0),
        DARK_GRAY(1);

        companion object {
            private val map = values().associateBy(NightOverlayBackground::value)
            fun fromInt(value: Int) = map[value]
        }
    }

    enum class AppTheme(val value: Int) {
        AUTOMATIC(0),
        CLEAR(1),
        DARK(2),
        EXTREME_DARK(3),
        AUTO_SUNRISE(4),
        MANUAL_TIME(5),
        LIGHT_SENSOR(6),
        SCREEN_BRIGHTNESS(7),
        CAR_SIGNAL(8),
        LOCATION(9);

        companion object {
            private val map = values().associateBy(AppTheme::value)
            fun fromInt(value: Int) = map[value] ?: AUTOMATIC
        }
    }

    var enableRotary: Boolean
        get() = prefs.getBoolean("enable-rotary", false)
        set(value) { prefs.edit().putBoolean("enable-rotary", value).apply() }

    var killOnDisconnect: Boolean
        get() {
            if (isCarLauncherActive) return false
            return rawKillOnDisconnect
        }
        set(value) { rawKillOnDisconnect = value }

    var rawKillOnDisconnect: Boolean
        get() = prefs.getBoolean("kill-on-disconnect", false)
        set(value) { prefs.edit().putBoolean("kill-on-disconnect", value).apply() }

    var bluetoothManagerServiceName: String
        get() = prefs.getString("bluetooth-manager-service-name", "bluetooth_manager")!!
        set(value) = prefs.edit().putString("bluetooth-manager-service-name", value).apply()

    // ---------------------------------------------------------------------------------------------
    // Standing connection failures.
    //
    // A record of observation rather than a preference, so these follow different rules from
    // everything else in this file: nothing in a manager's stop()/start(), a mode change or a user
    // exit clears them. Each is cleared only by the condition itself ceasing to be true, at the one
    // site that can know that. See utils/ConnectionIssues.
    //
    // Wall clock, not SystemClock.elapsedRealtime(): the banner renders a time and these outlive a
    // reboot, which an elapsed-realtime stamp does not survive. Every other stamp on this route is
    // elapsed realtime, so the AtEpochMs suffix is the reminder that these are not.
    //
    // 0 means "not standing" in all five.
    // ---------------------------------------------------------------------------------------------

    /** The phone connected over Bluetooth, we wrote, and nothing ever came back. */
    var connectionIssueBluetoothSilentAtEpochMs: Long
        get() = prefs.getLong("connection-issue-bt-silent", 0L)
        set(value) = prefs.edit().putLong("connection-issue-bt-silent", value).apply()

    /** No usable BSSID, which the WiFi Direct route aborts on rather than sending. */
    var connectionIssueBssidAtEpochMs: Long
        get() = prefs.getLong("connection-issue-bssid", 0L)
        set(value) = prefs.edit().putLong("connection-issue-bssid", value).apply()

    /** The device will not name its own access point, so the phone had nothing to join. */
    var connectionIssueHotspotConfigAtEpochMs: Long
        get() = prefs.getLong("connection-issue-hotspot-config", 0L)
        set(value) = prefs.edit().putLong("connection-issue-hotspot-config", value).apply()

    /** No access point was up at all, so there was no network to send the phone to. */
    var connectionIssueHotspotOffAtEpochMs: Long
        get() = prefs.getLong("connection-issue-hotspot-off", 0L)
        set(value) = prefs.edit().putLong("connection-issue-hotspot-off", value).apply()

    /** The platform refused to create a WiFi Direct group, so there was no network to hand over. */
    var connectionIssueWifiDirectRefusedAtEpochMs: Long
        get() = prefs.getLong("connection-issue-p2p-refused", 0L)
        set(value) = prefs.edit().putLong("connection-issue-p2p-refused", value).apply()

    /** Something else on this unit kept switching WiFi Direct off and on, so no group could form. */
    var connectionIssueWifiDirectCycledAtEpochMs: Long
        get() = prefs.getLong("connection-issue-p2p-cycled", 0L)
        set(value) = prefs.edit().putLong("connection-issue-p2p-cycled", value).apply()

    var connectionIssueWifiDirectStuckAtEpochMs: Long
        get() = prefs.getLong("connection-issue-p2p-stuck", 0L)
        set(value) = prefs.edit().putLong("connection-issue-p2p-stuck", value).apply()

    /** This unit's WiFi was off and this Android would not let the app switch it on. */
    var connectionIssueWifiRadioOffAtEpochMs: Long
        get() = prefs.getLong("connection-issue-wifi-radio-off", 0L)
        set(value) = prefs.edit().putLong("connection-issue-wifi-radio-off", value).apply()

    /** Sessions kept starting and ending without a single video frame, so the link cannot carry it. */
    var connectionIssueVideoLinkTooSlowAtEpochMs: Long
        get() = prefs.getLong("connection-issue-video-starved", 0L)
        set(value) = prefs.edit().putLong("connection-issue-video-starved", value).apply()

    /** Every 5 GHz channel the pinned one was walked across was refused a group owner. */
    var connectionIssueFiveGhzChannelRefusedAtEpochMs: Long
        get() = prefs.getLong("connection-issue-5ghz-channel-refused", 0L)
        set(value) = prefs.edit().putLong("connection-issue-5ghz-channel-refused", value).apply()

    var connectionIssueHeadUnitServerDeafAtEpochMs: Long
        get() = prefs.getLong("connection-issue-headunit-server-deaf", 0L)
        set(value) = prefs.edit().putLong("connection-issue-headunit-server-deaf", value).apply()

    /** Another device held this unit's hands-free link, so the woken phone could not have it. */
    var connectionIssueHandsFreeHeldAtEpochMs: Long
        get() = prefs.getLong("connection-issue-hands-free-held", 0L)
        set(value) = prefs.edit().putLong("connection-issue-hands-free-held", value).apply()

    /** This unit's Bluetooth would not publish a hands-free record to stand in with. */
    var connectionIssueHandsFreeRecordRefusedAtEpochMs: Long
        get() = prefs.getLong("connection-issue-hands-free-record-refused", 0L)
        set(value) = prefs.edit().putLong("connection-issue-hands-free-record-refused", value).apply()

    /** The phone took this unit's hands-free connection and dropped it: no audio-device place left. */
    var connectionIssuePhoneRefusedHandsFreeAtEpochMs: Long
        get() = prefs.getLong("connection-issue-phone-refused-hands-free", 0L)
        set(value) = prefs.edit().putLong("connection-issue-phone-refused-hands-free", value).apply()

    /** The phone kept dialling a TCP endpoint this unit no longer honours. */
    var connectionIssueStaleEndpointAtEpochMs: Long
        get() = prefs.getLong("connection-issue-stale-endpoint", 0L)
        set(value) = prefs.edit().putLong("connection-issue-stale-endpoint", value).apply()

    /** The platform kept rejoining this unit's WiFi beside the group and the stand-down gave up. */
    var connectionIssueHomeWifiRejoinedAtEpochMs: Long
        get() = prefs.getLong("connection-issue-home-wifi-rejoined", 0L)
        set(value) = prefs.edit().putLong("connection-issue-home-wifi-rejoined", value).apply()

    var connectionIssueLocalHotspotAtEpochMs: Long
        get() = prefs.getLong("connection-issue-local-hotspot-at", 0L)
        set(value) = prefs.edit().putLong("connection-issue-local-hotspot-at", value).apply()

    var connectionIssueStaleUsbAccessoryAtEpochMs: Long
        get() = prefs.getLong("connection-issue-stale-usb-accessory", 0L)
        set(value) = prefs.edit().putLong("connection-issue-stale-usb-accessory", value).apply()

    // Set once the radio ran above 4 GHz on any network. Some units deny a 5 GHz band they have, and
    // the hotspot's own band cannot be read. A property of the hardware, so it is never exported.
    var radioSeenAbove24Ghz: Boolean
        get() = prefs.getBoolean("radio-seen-above-24ghz", false)
        set(value) = prefs.edit().putBoolean("radio-seen-above-24ghz", value).apply()

    var useLibusb: Boolean
        get() = prefs.getBoolean("use-libusb", false)
        set(value) = prefs.edit().putBoolean("use-libusb", value).apply()

}
