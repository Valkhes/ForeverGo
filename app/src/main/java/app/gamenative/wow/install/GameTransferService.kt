package app.gamenative.wow.install

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.gamenative.PluviaApp
import app.gamenative.PrefManager
import app.gamenative.R
import app.gamenative.utils.LocaleHelper
import app.gamenative.utils.StorageUtils
import app.gamenative.wow.product.GameInstall
import app.gamenative.wow.product.InstallRegistry
import app.gamenative.wow.product.InstallScanner
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import timber.log.Timber

sealed interface TransferState {
    data object Idle : TransferState

    /** Lasts until the copy loop has stopped and its leftovers are gone, also after Cancel. */
    data class Running(val destination: File, val progress: InstallProgress? = null) : TransferState
    data class Failed(val message: String) : TransferState

    /** [oldCopy] is an old copy that should have been deleted but is still there. [claimed] once the launcher has switched. */
    data class Done(val install: GameInstall, val oldCopy: File? = null, val claimed: Boolean = false) : TransferState
}

/** Copies the game to another place and switches to the copy. The work runs in [GameTransferService] so it survives leaving the app. */
object GameTransferController {
    private val _state = MutableStateFlow<TransferState>(TransferState.Idle)
    val state: StateFlow<TransferState> = _state.asStateFlow()
    val isRunning get() = _state.value is TransferState.Running

    internal fun update(state: TransferState) {
        _state.value = state
    }

    fun start(context: Context, source: File, destination: File, deleteSource: Boolean) {
        if (isRunning) return
        // Set before the service starts, so nothing else can begin in between.
        update(TransferState.Running(destination))
        val intent = Intent(context, GameTransferService::class.java)
            .setAction(GameTransferService.ACTION_START)
            .putExtra(GameTransferService.EXTRA_SOURCE, source.path)
            .putExtra(GameTransferService.EXTRA_DESTINATION, destination.path)
            .putExtra(GameTransferService.EXTRA_DELETE_SOURCE, deleteSource)
        runCatching { ContextCompat.startForegroundService(context, intent) }.onFailure { update(TransferState.Failed(it.message.orEmpty())) }
    }

    fun cancel(context: Context) {
        if (isRunning) context.startService(Intent(context, GameTransferService::class.java).setAction(GameTransferService.ACTION_CANCEL))
    }

    /** True for the one caller that gets to switch to a finished copy, so a later choice is never overridden. */
    fun claim(done: TransferState.Done) = !done.claimed && _state.compareAndSet(done, done.copy(claimed = true))

    fun reset() {
        if (!isRunning) update(TransferState.Idle)
    }
}

class GameTransferService : Service() {
    override fun attachBaseContext(newBase: Context) {
        PrefManager.init(newBase)
        super.attachBaseContext(LocaleHelper.applyLanguage(newBase, PrefManager.appLanguage))
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastShown = 0L
    private var lastNotified = 0L
    private var started = false

    @Volatile private var cancelled = false

    /** Why it was stopped, when the player didn't do it. */
    @Volatile private var stopReason: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            cancelled = true
            if (!started) stopSelf()
            return START_NOT_STICKY
        }
        startForegroundCompat(notification(null))
        val source = intent?.getStringExtra(EXTRA_SOURCE)?.let(::File)
        val destination = intent?.getStringExtra(EXTRA_DESTINATION)?.let(::File)
        if (source == null || destination == null) {
            finish()
        } else if (!started) {
            begin(source, destination, intent.getBooleanExtra(EXTRA_DELETE_SOURCE, false))
        }
        return START_NOT_STICKY
    }

    private fun begin(source: File, destination: File, deleteSource: Boolean) {
        started = true
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "forevergo:transfer")
            .apply { acquire(WAKE_LOCK_MS) }
        scope.launch {
            // Nothing below suspends, so the outcome is reported even after Android has destroyed the service.
            val result = try {
                transfer(source, destination, deleteSource)
            } catch (_: CancellationException) {
                stopReason?.let { TransferState.Failed(it) } ?: TransferState.Idle
            } catch (e: Exception) {
                Timber.e(e, "Game copy failed")
                TransferState.Failed(describe(e))
            }
            // In this order: a new copy started right after the update must get a new service, not the one that's stopping.
            finish()
            GameTransferController.update(result)
        }
    }

    private fun transfer(source: File, destination: File, deleteSource: Boolean): TransferState.Done {
        val download = InstallController.state.value
        if (PluviaApp.xEnvironment != null) throw TransferException(R.string.fw_storage_blocked_game)
        if (download is InstallUiState.Running || download is InstallUiState.Paused) throw TransferException(R.string.fw_storage_blocked_download)
        if (listOf(source, destination).any { !StorageUtils.hasStoragePermission(this, it.path) }) throw TransferException(R.string.fw_storage_needs_access)
        if (installAt(source) == null) throw TransferException(R.string.fw_storage_error_not_a_game)

        val transfer = GameTransfer(InstallScanner.storageRoots(this) + InstallScanner.appRoots(this))
        val copied = transfer.run(source, destination, deleteSource, { show(destination, it) }, { cancelled })
        val install = installAt(destination) ?: throw TransferException(R.string.fw_storage_error_incomplete)
        val registry = InstallRegistry(this)
        registry.add(install)
        registry.setActive(install.root)
        val switched = registry.flush() && registry.active()?.root == install.root
        if (!deleteSource) return TransferState.Done(install)

        // The new copy is complete and in use from here on, whatever happens to the old one.
        show(destination, InstallProgress(InstallProgress.Phase.DONE, copied.bytes, copied.bytes, null))
        val deleted = switched && runCatching { transfer.deleteSource(source, destination, copied) }
            .onFailure { Timber.e(it, "Old copy not deleted") }
            .getOrDefault(false)
        if (!source.exists()) registry.remove(source.path)
        return TransferState.Done(install, listOf(source, GameTransfer.copyingFolder(source)).firstOrNull { !deleted && it.exists() })
    }

    private fun describe(e: Exception): String = when (e) {
        is TransferException -> getString(e.text)
        is InsufficientSpaceException ->
            getString(R.string.fw_storage_error_space, InstallProgress.bytesText(e.needed), InstallProgress.bytesText(e.available))
        else -> getString(R.string.fw_storage_error_stopped, e.message)
    }

    private fun installAt(folder: File) = InstallScanner.scan(listOf(folder), maxDepth = 0).firstOrNull()

    private fun show(destination: File, progress: InstallProgress) {
        val now = System.currentTimeMillis()
        if (now - lastShown < SHOW_EVERY_MS && progress.phase == InstallProgress.Phase.DOWNLOADING) return
        lastShown = now
        GameTransferController.update(TransferState.Running(destination, progress))
        if (now - lastNotified < NOTIFY_EVERY_MS) return
        lastNotified = now
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(progress))
    }

    /** Android 15+ stops data-sync services after about six hours a day in the background, and expects them gone within seconds. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        stopReason = getString(R.string.fw_storage_error_timeout)
        cancelled = true
        finish()
    }

    private fun finish() {
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        // The copy loop stops itself at the next buffer and cleans up.
        cancelled = true
        wakeLock?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun notification(progress: InstallProgress?): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.fw_storage_channel), NotificationManager.IMPORTANCE_LOW))
        }
        val open = packageManager.getLaunchIntentForPackage(packageName)?.let { PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE) }
        val cancel = Intent(this, GameTransferService::class.java).setAction(ACTION_CANCEL)
        val fraction = progress?.fraction
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.fw_ic_download)
            .setContentTitle(getString(R.string.fw_storage_copying))
            .setContentText(progress?.sizeText ?: getString(R.string.fw_storage_preparing))
            .setProgress(1000, ((fraction ?: 0f) * 1000).toInt(), fraction == null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, getString(R.string.fw_cancel), PendingIntent.getService(this, 0, cancel, PendingIntent.FLAG_IMMUTABLE))
            .build()
    }

    companion object {
        const val ACTION_START = "app.forevergo.transfer.START"
        const val ACTION_CANCEL = "app.forevergo.transfer.CANCEL"
        const val EXTRA_SOURCE = "source"
        const val EXTRA_DESTINATION = "destination"
        const val EXTRA_DELETE_SOURCE = "delete_source"
        private const val CHANNEL = "transfers"
        private const val NOTIFICATION_ID = 4102
        private const val SHOW_EVERY_MS = 250L
        private const val NOTIFY_EVERY_MS = 1000L

        /** A safety net only: the lock is released when the copy ends. */
        private const val WAKE_LOCK_MS = 6 * 60 * 60 * 1000L
    }
}
