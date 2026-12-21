package app.gamenative.wow

import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import com.winlator.core.GPUInformation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** Runs the existing AdrenoTools Vulkan instance/device enumeration in a private process.
 * A native crash or driver hang must not take the launcher down with it. */
class PanVkProbeService : Service() {
    private val worker = HandlerThread("PanVK probe")

    override fun onBind(intent: Intent): IBinder {
        worker.start()
        return Messenger(Handler(worker.looper) { request ->
            val renderer = runCatching { GPUInformation.getRenderer(request.data.getString("driver"), this) }.getOrNull()
            val response = Message.obtain().apply { data.putString("renderer", renderer) }
            runCatching { request.replyTo.send(response) }
            true
        }).binder
    }

    override fun onDestroy() {
        super.onDestroy()
        // A driver can stay loaded after its check, so the next one needs a new process.
        Process.killProcess(Process.myPid())
    }
}

internal suspend fun probePanVk(context: Context, driver: String): String? {
    val app = context.applicationContext
    val result = CompletableDeferred<String?>()
    val reply = Messenger(Handler(Looper.getMainLooper()) {
        result.complete(it.data.getString("renderer"))
        true
    })
    val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            if (!result.isActive) return
            runCatching { Messenger(binder).send(Message.obtain().apply { replyTo = reply; data.putString("driver", driver) }) }
                .onFailure { result.complete(null) }
        }

        override fun onServiceDisconnected(name: ComponentName) { result.complete(null) }
        override fun onBindingDied(name: ComponentName) { result.complete(null) }
        override fun onNullBinding(name: ComponentName) { result.complete(null) }
    }
    return try {
        val intent = Intent(app, PanVkProbeService::class.java)
        if (app.bindService(intent, connection, Context.BIND_AUTO_CREATE)) {
            withTimeoutOrNull(10_000L) { result.await() }
        } else null
    } catch (_: SecurityException) {
        null
    } finally {
        result.cancel()
        runCatching { app.unbindService(connection) }
    }
}
