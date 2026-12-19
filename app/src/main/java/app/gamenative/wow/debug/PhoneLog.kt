package app.gamenative.wow.debug

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.app.GameManager
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.StatFs
import android.system.Os
import android.view.Display
import java.io.File
import java.util.Locale

/** What the phone is and what happens to it while Debug Log is on. Nothing here names a person, a network or another app. */
internal object PhoneLog {
    private const val MB = 1024 * 1024L

    /** The makers' own Android versions, which decide how hard background work is limited. */
    private val MAKER_VERSIONS = mapOf(
        "One UI" to "ro.build.version.oneui", "HyperOS" to "ro.mi.os.version.name", "MIUI" to "ro.miui.ui.version.name",
        "ColorOS" to "ro.build.version.oplusrom", "OriginOS" to "ro.vivo.os.version", "Magic UI" to "ro.build.version.magic",
        "EMUI" to "ro.build.version.emui",
    )

    private var worker: HandlerThread? = null
    private var network: ConnectivityManager.NetworkCallback? = null
    private var lastDisplay = ""

    fun start(context: Context) {
        stop(context)
        val app = context as Application
        val thread = HandlerThread("debug-phone", Thread.MIN_PRIORITY).also { it.start(); worker = it }
        val handler = Handler(thread.looper)
        app.registerActivityLifecycleCallbacks(Activities)
        app.registerComponentCallbacks(Components)
        app.registerReceiver(Power, IntentFilter().apply { POWER_EVENTS.forEach(::addAction) }, null, handler)
        app.getSystemService(DisplayManager::class.java).registerDisplayListener(Displays(app), handler)
        val sensors = app.getSystemService(SensorManager::class.java)
        if (Build.VERSION.SDK_INT >= 30) sensors.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE)?.let { sensors.registerListener(Hinge, it, SensorManager.SENSOR_DELAY_NORMAL, handler) }
        network = Net().also { runCatching { app.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(it, handler) } }
        handler.post { runCatching { describe(app) }.onFailure { DebugParts.phone.warn { "not all of the phone could be read: $it" } } }
    }

    fun stop(context: Context) {
        val thread = worker ?: return
        worker = null
        val app = context as Application
        app.unregisterActivityLifecycleCallbacks(Activities)
        app.unregisterComponentCallbacks(Components)
        app.getSystemService(SensorManager::class.java).unregisterListener(Hinge)
        runCatching { app.unregisterReceiver(Power) }
        displays?.let { app.getSystemService(DisplayManager::class.java).unregisterDisplayListener(it) }
        network?.let { runCatching { app.getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) } }
        thread.quitSafely()
    }

    private fun describe(context: Context) {
        facts(context).forEach { (name, value) -> DebugParts.phone.log { "$name: $value" } }
    }

    /** Also for the report's summary. */
    fun facts(context: Context): Map<String, String> = buildMap {
        fun fact(name: String, value: () -> Any?) = runCatching(value).getOrNull()?.toString()?.takeIf { it.isNotBlank() }?.let { put(name, it) }
        fact("model") { "${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})" }
        fact("chip") { "${DebugReport.soc}, ${Build.HARDWARE}, board ${Build.BOARD}" }
        fact("android") { "${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT}, patch ${Build.VERSION.SECURITY_PATCH}" }
        fact("build") { Build.DISPLAY }
        fact("maker") { MAKER_VERSIONS.mapNotNull { (name, key) -> property(key)?.let { "$name $it" } }.joinToString() }
        fact("kernel") { Os.uname().run { "$sysname $release $machine" } }
        fact("page size") { GameConfigSnapshot.memoryPageSize() }
        fact("abi") { Build.SUPPORTED_ABIS.joinToString() }
        fact("memory") { memory() }
        fact("cpu") { cpus() }
        fact("storage") { storage(context) }
        fact("display") { display(context) }
        fact("power") { power(context) }
        fact("background") { background(context) }
        fact("game mode") { if (Build.VERSION.SDK_INT >= 31) gameMode(context.getSystemService(GameManager::class.java).gameMode) else null }
        fact("vulkan") { GameConfigSnapshot.vulkanHardwareSummary(context) }
    }

    private fun property(key: String) = runCatching {
        ProcessBuilder("getprop", key).start().inputStream.bufferedReader().use { it.readText().trim() }.takeIf { it.isNotEmpty() }
    }.getOrNull()

    private fun memory(): String {
        val info = File("/proc/meminfo").readLines().associate { it.substringBefore(':') to (it.substringAfter(':').trim().substringBefore(' ').toLongOrNull() ?: 0) / 1024 }
        return "${info["MemTotal"]} MB, ${info["MemAvailable"]} MB available, swap ${info["SwapTotal"]} MB, ${info["SwapFree"]} MB free"
    }

    private fun cpus() = File("/sys/devices/system/cpu/cpufreq").listFiles { f -> f.name.startsWith("policy") }.orEmpty().sortedBy { it.name.drop(6).toIntOrNull() }
        .joinToString { policy -> "cores ${read(File(policy, "related_cpus"))} up to ${read(File(policy, "cpuinfo_max_freq"))?.toLongOrNull()?.div(1000)} MHz" }

    private fun read(file: File) = runCatching { file.readText().trim() }.getOrNull()

    private fun storage(context: Context): String {
        val data = StatFs(context.filesDir.path)
        val game = DebugReport.gameFolder(context)
        val place = when {
            game == null -> "no game folder"
            !game.path.startsWith("/storage/") || game.path.startsWith("/storage/emulated/") -> "game on the phone"
            else -> "game on a card or drive"
        }
        val free = game?.let { runCatching { StatFs(it.path).availableBytes / MB }.getOrNull() }
        val type = mounts().firstOrNull { it.getOrNull(1) == "/data" }?.let { "/data is ${it[2]}" }.orEmpty()
        val all = if (Environment.isExternalStorageManager()) "all files allowed" else "all files not allowed"
        return listOfNotNull("${data.availableBytes / MB} of ${data.totalBytes / MB} MB free", type, place, free?.let { "$it MB free there" }, all).filter { it.isNotEmpty() }.joinToString()
    }

    private fun mounts() = runCatching { File("/proc/mounts").readLines().map { it.split(' ') } }.getOrDefault(emptyList())

    private fun display(context: Context): String {
        val config = context.resources.configuration
        val screens = context.getSystemService(DisplayManager::class.java).displays.joinToString("; ") { display ->
            val mode = display.mode
            val modes = display.supportedModes.joinToString(" ") { "${it.physicalWidth}x${it.physicalHeight}@%.0f".format(Locale.US, it.refreshRate) }
            val cutout = if (Build.VERSION.SDK_INT >= 29) display.cutout?.run { "cutout $safeInsetLeft,$safeInsetTop,$safeInsetRight,$safeInsetBottom" } else null
            "${display.displayId}: ${mode.physicalWidth}x${mode.physicalHeight}@%.1f rotation ${display.rotation * 90} ${state(display.state)} ${cutout ?: "no cutout"} modes [$modes]".format(Locale.US, mode.refreshRate)
        }
        return "$screens; ${config.densityDpi} dpi, font ${config.fontScale}, ${config.screenWidthDp}x${config.screenHeightDp} dp"
    }

    private fun state(state: Int) = when (state) {
        Display.STATE_ON -> "on"
        Display.STATE_OFF -> "off"
        else -> "state $state"
    }

    private fun power(context: Context): String {
        val power = context.getSystemService(PowerManager::class.java)
        return listOf(
            "battery saver ${on(power.isPowerSaveMode)}", "doze ${on(power.isDeviceIdleMode)}", "sustained performance ${on(power.isSustainedPerformanceModeSupported)}",
            "thermal ${SessionTelemetry.thermalName(power.currentThermalStatus)}",
        ).joinToString()
    }

    private fun background(context: Context): String {
        val activity = context.getSystemService(ActivityManager::class.java)
        val power = context.getSystemService(PowerManager::class.java)
        val bucket = context.getSystemService(UsageStatsManager::class.java).appStandbyBucket
        return "restricted ${on(activity.isBackgroundRestricted)}, battery optimised ${on(!power.isIgnoringBatteryOptimizations(context.packageName))}, standby bucket $bucket"
    }

    private fun on(value: Boolean) = if (value) "on" else "off"

    private fun gameMode(mode: Int) = mapOf(0 to "unsupported", 1 to "standard", 2 to "performance", 3 to "battery", 4 to "custom")[mode] ?: "$mode"

    private object Activities : Application.ActivityLifecycleCallbacks {
        private fun log(activity: Activity, what: String) = DebugParts.phone.log { "${activity.javaClass.simpleName} $what" }
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = log(activity, if (savedInstanceState == null) "created" else "created again")
        override fun onActivityStarted(activity: Activity) = log(activity, "started")
        override fun onActivityResumed(activity: Activity) = log(activity, "resumed")
        override fun onActivityPaused(activity: Activity) = log(activity, "paused")
        override fun onActivityStopped(activity: Activity) = log(activity, "stopped")
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = log(activity, if (activity.isFinishing) "destroyed" else "destroyed by Android")
    }

    private object Components : ComponentCallbacks2 {
        override fun onConfigurationChanged(config: Configuration) = DebugParts.phone.log {
            "screen now ${config.screenWidthDp}x${config.screenHeightDp} dp, ${config.densityDpi} dpi, ${if (config.orientation == Configuration.ORIENTATION_LANDSCAPE) "landscape" else "portrait"}"
        }

        override fun onLowMemory() = DebugParts.phone.warn { "Android is out of memory" }
        override fun onTrimMemory(level: Int) = DebugParts.phone.log { "Android asks for memory back, level $level" }
    }

    /** A foldable's hinge: closed, half open or open. The display's new size comes from [Displays]. */
    private object Hinge : SensorEventListener {
        private var last = ""

        override fun onSensorChanged(event: SensorEvent) {
            val angle = event.values[0].toInt()
            val now = if (angle < 15) "closed" else if (angle < 165) "half open" else "open"
            if (now == last) return
            last = now
            DebugParts.phone.log { "fold $now, $angle degrees" }
        }

        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
    }

    private val POWER_EVENTS = listOf(
        Intent.ACTION_SCREEN_ON, Intent.ACTION_SCREEN_OFF, Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED, Intent.ACTION_BATTERY_LOW,
        PowerManager.ACTION_POWER_SAVE_MODE_CHANGED, PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED,
    )

    private object Power : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = DebugParts.phone.log {
            val what = intent.action.orEmpty().substringAfterLast('.')
            if (what.endsWith("_CHANGED")) "$what: ${power(context)}" else what
        }
    }

    private var displays: DisplayManager.DisplayListener? = null

    private class Displays(private val context: Context) : DisplayManager.DisplayListener {
        init { displays = this }

        override fun onDisplayAdded(id: Int) = changed("added")
        override fun onDisplayRemoved(id: Int) = changed("removed")
        override fun onDisplayChanged(id: Int) = changed("changed")

        // Android calls this for brightness too.
        private fun changed(what: String) {
            val now = runCatching { display(context) }.getOrDefault("?")
            if (now == lastDisplay) return
            lastDisplay = now
            DebugParts.phone.log { "display $what: $now" }
        }
    }

    private class Net : ConnectivityManager.NetworkCallback() {
        private var last = ""

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            val kinds = mapOf(NetworkCapabilities.TRANSPORT_WIFI to "Wi-Fi", NetworkCapabilities.TRANSPORT_CELLULAR to "mobile", NetworkCapabilities.TRANSPORT_ETHERNET to "cable", NetworkCapabilities.TRANSPORT_VPN to "VPN")
            val now = kinds.filter { capabilities.hasTransport(it.key) }.values.joinToString("+") +
                (if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) ", internet" else ", no internet")
            if (now == last) return
            last = now
            DebugParts.phone.log { "network: $now" }
        }

        override fun onLost(network: Network) {
            last = ""
            DebugParts.phone.warn { "network lost" }
        }
    }
}
