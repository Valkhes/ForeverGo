package app.gamenative.wow

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import app.gamenative.GameSessionService
import app.gamenative.PluviaApp
import app.gamenative.R
import app.gamenative.events.AndroidEvent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GameSessionServiceTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val shadow get() = shadowOf(app)

    @After
    fun tearDown() = GameSessionService.stop(app)

    @Test
    fun startsOnceAndStopsOnce() {
        GameSessionService.ensureStarted(app)
        assertEquals(GameSessionService::class.java.name, shadow.nextStartedService?.component?.className)
        GameSessionService.ensureStarted(app)
        assertNull("a running session must not start twice", shadow.nextStartedService)

        GameSessionService.stop(app)
        assertEquals(GameSessionService::class.java.name, shadow.nextStoppedService?.component?.className)
        GameSessionService.stop(app)
        assertNull("a stopped session must not stop twice", shadow.nextStoppedService)

        GameSessionService.ensureStarted(app)
        assertTrue("the next game must start it again", shadow.nextStartedService != null)
    }

    @Test
    fun runningNotificationHasExitAction() {
        val service = Robolectric.buildService(GameSessionService::class.java, Intent()).create().startCommand(0, 1).get()
        val notification = shadowOf(service).lastForegroundNotification
        assertTrue("ongoing", notification.flags and android.app.Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals(GameSessionService.ACTION_EXIT, shadowOf(notification.actions.single().actionIntent).savedIntent.action)
    }

    @Test
    fun theNotificationSaysTheGameIsClosingUntilTheServiceEnds() {
        val manager = shadowOf(app.getSystemService(NotificationManager::class.java))
        fun shown() = manager.allNotifications.single().run { extras.getString(Notification.EXTRA_TITLE) to (actions?.size ?: 0) }

        GameSessionService.ensureStarted(app)
        val service = Robolectric.buildService(GameSessionService::class.java, Intent()).create().startCommand(0, 1)
        PluviaApp.keepAlive = true
        try {
            assertEquals(app.getString(R.string.app_name) to 1, shown())

            GameCloser.close {}
            val closing = app.getString(R.string.fw_closing_notification_title) to 0
            assertEquals(closing, shown())
            service.startCommand(0, 2)
            assertEquals("a late start keeps the text", closing, shown())

            GameSessionService.stop(app)
            service.destroy()
            assertEquals("gone with the service", 0, manager.size())
            GameSessionService.showClosing()
            assertEquals("and not posted again", 0, manager.size())
        } finally {
            PluviaApp.keepAlive = false
            GameCloser.stopNow()
        }

        Robolectric.buildService(GameSessionService::class.java, Intent()).create().startCommand(0, 1)
        assertEquals("the next game", app.getString(R.string.app_name) to 1, shown())
    }

    @Test
    fun exitActionRunsTheCleanExit() {
        var closed = 0
        val listener: (AndroidEvent.ForceCloseApp) -> Unit = { closed++ }
        PluviaApp.events.on<AndroidEvent.ForceCloseApp, Unit>(listener)
        try {
            val intent = Intent(app, GameSessionService::class.java).setAction(GameSessionService.ACTION_EXIT)
            val service = Robolectric.buildService(GameSessionService::class.java, intent).create().startCommand(0, 1).get()
            assertEquals(1, closed)
            assertNull("exit must not post the notification", shadowOf(service).lastForegroundNotification)
        } finally {
            PluviaApp.events.off<AndroidEvent.ForceCloseApp, Unit>(listener)
        }
    }

    @Test
    fun asksForNotificationsOnlyOnce() {
        assertTrue(GameSessionService.claimNotificationPrompt(app))
        assertFalse(GameSessionService.claimNotificationPrompt(app))
    }

    @Test
    fun doesNotAskWhenAlreadyAllowed() {
        shadow.grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(GameSessionService.claimNotificationPrompt(app))
    }

    @Test
    @Config(sdk = [32])
    fun doesNotAskBeforeAndroid13() = assertFalse(GameSessionService.claimNotificationPrompt(app))
}
