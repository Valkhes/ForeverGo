package app.gamenative.wow.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.Executor
import kotlin.concurrent.thread

/** Storage that comes, goes or is mounted anew while Debug Log is on. Android stops every process that uses a volume it takes away. */
internal object StorageLog {
    private const val MOUNTS = "/proc/self/mountinfo"
    private const val POLL_MS = 1_000
    private val EVENTS = listOf(
        Intent.ACTION_MEDIA_MOUNTED, Intent.ACTION_MEDIA_UNMOUNTED, Intent.ACTION_MEDIA_EJECT, Intent.ACTION_MEDIA_REMOVED,
        Intent.ACTION_MEDIA_BAD_REMOVAL, Intent.ACTION_MEDIA_SHARED,
    )
    private val APP_FOLDER = Regex("""(/Android/(?:data|obb|media)/)([^/]+)""")
    private val VOLUME_ID = Regex("""[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}|[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}""")

    private var volumes: Any? = null
    @Volatile private var run = 0

    fun start(context: Context, handler: Handler) {
        context.registerReceiver(Events, IntentFilter().apply { EVENTS.forEach(::addAction); addDataScheme("file") }, null, handler)
        val manager = context.getSystemService(StorageManager::class.java)
        handler.post { runCatching { manager.storageVolumes.forEach { DebugParts.storage.log { describe(it) } } } }
        if (Build.VERSION.SDK_INT < 30) return
        val callback = object : StorageManager.StorageVolumeCallback() {
            override fun onStateChanged(volume: StorageVolume) = DebugParts.storage.warn { "changed: ${describe(volume)}" }
        }
        runCatching { manager.registerStorageVolumeCallback(Executor(handler::post), callback) }.onSuccess { volumes = callback }
    }

    fun stop(context: Context) {
        stopMounts()
        runCatching { context.unregisterReceiver(Events) }
        if (Build.VERSION.SDK_INT < 30) return
        (volumes as? StorageManager.StorageVolumeCallback)?.let { context.getSystemService(StorageManager::class.java).unregisterStorageVolumeCallback(it) }
        volumes = null
    }

    /** From the start of a game until [stopMounts]. The kernel wakes this thread when a mount changes, so waiting costs nothing. */
    fun watchMounts(context: Context) {
        val mine = ++run
        val me = context.packageName
        thread(isDaemon = true, name = "debug-mounts", priority = Thread.MIN_PRIORITY) {
            runCatching {
                var known = mounts(File(MOUNTS).readText(), me)
                FileInputStream(MOUNTS).use { file ->
                    val wait = StructPollfd().apply { fd = file.fd; events = OsConstants.POLLPRI.toShort() }
                    while (mine == run && DebugTimeline.on) {
                        if (Os.poll(arrayOf(wait), POLL_MS) == 0) continue
                        val next = mounts(File(MOUNTS).readText(), me)
                        changes(known, next).forEach { DebugParts.storage.warn { it } }
                        known = next
                    }
                }
            }.onFailure { DebugParts.storage.warn { "mounts can't be watched: $it" } }
        }
    }

    fun stopMounts() {
        run++
    }

    /** Pure: the mounts under /storage and /mnt by their number, from [text] of mountinfo. Only [me] of the apps is named. */
    internal fun mounts(text: String, me: String): Map<String, String> = text.lineSequence().mapNotNull { line ->
        val fields = line.split(' ')
        val point = fields.getOrNull(4)?.takeIf { it.startsWith("/storage") || it.startsWith("/mnt") } ?: return@mapNotNull null
        val type = fields.getOrNull(fields.indexOf("-") + 1).orEmpty()
        fields[0] to "${masked(point, me)} ($type, ${fields[5].substringBefore(',')})"
    }.toMap()

    /** Pure. A place mounted anew has the same name and another number. */
    internal fun changes(before: Map<String, String>, now: Map<String, String>): List<String> {
        val gone = (before - now.keys).map { (id, place) -> "unmounted: $place, mount $id" }
        val new = (now - before.keys).map { (id, place) -> "mounted: $place, mount $id" }
        val other = now.filter { (id, place) -> before[id]?.let { it != place } == true }.map { (id, place) -> "mount changed: ${before[id]} to $place, mount $id" }
        return gone + new + other
    }

    internal fun masked(path: String, me: String) = APP_FOLDER.replace(path) { it.groupValues[1] + if (it.groupValues[2] == me) "[this app]" else "[an app]" }.replace(VOLUME_ID, "[sd card]")

    /** Without the volume's name, which the player may have chosen. */
    private fun describe(volume: StorageVolume) = "${if (volume.isPrimary) "main storage" else if (volume.isRemovable) "SD card or drive" else "other storage"} ${volume.state}"

    private object Events : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            DebugParts.storage.warn { "Android says ${intent.action?.substringAfterLast('.')}: ${masked(intent.data?.path.orEmpty(), context.packageName)}" }
        }
    }
}
