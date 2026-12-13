package app.gamenative.wow.input

import android.content.Context
import android.view.KeyEvent

import com.winlator.inputcontrols.ExternalController.IDX_BUTTON_A
import com.winlator.inputcontrols.ExternalController.IDX_BUTTON_B
import com.winlator.inputcontrols.ExternalController.IDX_BUTTON_L1
import com.winlator.inputcontrols.ExternalController.IDX_BUTTON_L3
import com.winlator.inputcontrols.ExternalController.IDX_BUTTON_R1
import com.winlator.inputcontrols.ExternalController.IDX_BUTTON_R3
import com.winlator.inputcontrols.ExternalController.IDX_BUTTON_SELECT
import com.winlator.inputcontrols.ExternalController.IDX_BUTTON_START
import com.winlator.inputcontrols.ExternalController.IDX_BUTTON_X
import com.winlator.inputcontrols.ExternalController.IDX_BUTTON_Y

/** Back paddles report as C and Z. Each copies a pad button; L2/R2 stay out because they carry analog trigger state. */
object ControllerPaddles {
    private const val PREFS = "wow_settings"
    private const val LEFT = "paddle_left"
    private const val RIGHT = "paddle_right"

    // -1 = off, else an ExternalController.IDX_BUTTON_* value.
    val CHOICES = listOf(
        -1,
        IDX_BUTTON_A.toInt(),
        IDX_BUTTON_B.toInt(),
        IDX_BUTTON_X.toInt(),
        IDX_BUTTON_Y.toInt(),
        IDX_BUTTON_L1.toInt(),
        IDX_BUTTON_R1.toInt(),
        IDX_BUTTON_L3.toInt(),
        IDX_BUTTON_R3.toInt(),
        IDX_BUTTON_SELECT.toInt(),
        IDX_BUTTON_START.toInt(),
    )

    @Volatile private var left = -1 // KEYCODE_BUTTON_C
    @Volatile private var right = -1 // KEYCODE_BUTTON_Z

    fun load(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        left = choice(prefs.getInt(LEFT, -1))
        right = choice(prefs.getInt(RIGHT, -1))
    }

    fun get(context: Context, rightPaddle: Boolean): Int {
        load(context)
        if (rightPaddle) return right
        return left
    }

    fun set(context: Context, rightPaddle: Boolean, idx: Int) {
        if (idx !in CHOICES) return
        if (rightPaddle) right = idx else left = idx
        val key = if (rightPaddle) RIGHT else LEFT
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(key, idx).apply()
    }

    @JvmStatic
    fun buttonFor(keyCode: Int): Int {
        if (keyCode == KeyEvent.KEYCODE_BUTTON_C) return left
        if (keyCode == KeyEvent.KEYCODE_BUTTON_Z) return right
        return -1
    }

    private fun choice(idx: Int) = if (idx in CHOICES) idx else -1
}
