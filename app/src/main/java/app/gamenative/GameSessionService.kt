package app.gamenative

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import app.gamenative.events.AndroidEvent
import app.gamenative.utils.LocaleHelper
import app.gamenative.wow.GameCloser
import timber.log.Timber

/**
 * Keeps the app in the foreground state while WoW runs, so it keeps running when the player switches apps (#88).
 * Without it, Android treats the backgrounded app as cached: it freezes the process within seconds, which drops the
 * connection to Blizzard's servers, and may kill it outright for memory. Players often need to switch apps mid-login to
 * read an authenticator code. The notification is low priority and silent; if notifications are turned off, Android
 * hides it but the service still works.
 */
class GameSessionService : Service() {
    override fun attachBaseContext(newBase: Context) {
        PrefManager.init(newBase)
        super.attachBaseContext(LocaleHelper.applyLanguage(newBase, PrefManager.appLanguage))
    }

    override fun onCreate() {
        super.onCreate()
        service = this
    }

    override fun onDestroy() {
        service = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_EXIT) return exitGame()
        val notification = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Timber.w(e, "Couldn't keep the game session in the foreground")
            running = false
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun exitGame(): Int {
        GameCloser.close { PluviaApp.events.emit(AndroidEvent.ForceCloseApp) }
        if (!running) stopSelf()
        return START_NOT_STICKY
    }

    /** While the game closes it says so, without Exit. */
    private fun buildNotification(): Notification {
        val closing = GameCloser.closing
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, getString(R.string.fw_game_session_channel), NotificationManager.IMPORTANCE_LOW).apply {
                description = getString(R.string.fw_game_session_channel_description)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val exit = PendingIntent.getService(
            this,
            1,
            Intent(this, GameSessionService::class.java).setAction(ACTION_EXIT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL_ID) else @Suppress("DEPRECATION") Notification.Builder(this)
        if (!closing) builder.addAction(Notification.Action.Builder(null, getString(R.string.fw_game_session_exit), exit).build())
        return builder
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(if (closing) R.string.fw_closing_notification_title else R.string.app_name))
            .setContentText(getString(if (closing) R.string.fw_closing_notification_text else R.string.fw_game_session_text))
            .setContentIntent(openApp)
            .setOngoing(true)
            .setShowWhen(false)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "game_session"
        private const val NOTIFICATION_ID = 1001
        const val ACTION_EXIT = "app.gamenative.action.EXIT_GAME"
        private const val PREF_ASKED = "game_session_notifications_asked"

        private fun prefs(context: Context) = context.getSharedPreferences("wow_settings", Context.MODE_PRIVATE)

        /** Whether the next Play asks for notification access: once, on Android 13+. */
        fun notificationPromptPending(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
            if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return false
            return !prefs(context).getBoolean(PREF_ASKED, false)
        }

        /** True once, on the first Play on Android 13+ without notification access. The game starts whatever the answer. */
        fun claimNotificationPrompt(context: Context): Boolean {
            if (!notificationPromptPending(context)) return false
            prefs(context).edit().putBoolean(PREF_ASKED, true).apply()
            return true
        }

        @Volatile
        internal var running = false
            private set

        // Main thread only, like every service callback.
        @SuppressLint("StaticFieldLeak")
        private var service: GameSessionService? = null

        /** [GameCloser] started closing. Not startForeground: if Android refused it in the background, the game couldn't save. */
        fun showClosing() {
            if (running) service?.run { getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification()) }
        }

        /** Starts the service if it isn't running. Only works while the app is in the foreground; retried on resume. */
        fun ensureStarted(context: Context) {
            if (running) return
            try {
                val intent = Intent(context, GameSessionService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent) else context.startService(intent)
                running = true
            } catch (e: Exception) {
                // Android 12+ refuses to start a foreground service from the background; MainActivity.onResume retries.
                Timber.w(e, "Couldn't start the game session service")
            }
        }

        fun stop(context: Context) {
            if (!running) return
            running = false
            context.stopService(Intent(context, GameSessionService::class.java))
        }
    }
}
