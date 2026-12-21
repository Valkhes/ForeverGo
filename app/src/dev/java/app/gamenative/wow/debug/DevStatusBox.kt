package app.gamenative.wow.debug

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.Bundle
import android.text.TextPaint
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.core.view.updateLayoutParams
import app.gamenative.R
import app.gamenative.wow.debug.DevStatus.Light
import app.gamenative.wow.ui.theme.Fw

/**
 * The box with the traffic light over every screen of a Dev build, from [DevStatus]. A plain view on each activity's
 * window, so the game screen needs no change. Its size never changes: a new status only draws it again, and between two
 * statuses it draws once a minute, for the age. The square on its right is [DevTest]'s play/pause; every other touch goes
 * through to the screen below, as before.
 */
@SuppressLint("ViewConstructor")
internal class DevStatusBox(context: Context) : View(context) {
    // Read each time: a foldable's two screens differ, and the activity stays.
    private val dp get() = resources.displayMetrics.density
    private val sp get() = resources.displayMetrics.scaledDensity
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Fw.Rule.toArgb()
    }
    private val words = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = ResourcesCompat.getFont(context, R.font.fw_manrope)
        fontVariationSettings = "'wght' 600"
        fontFeatureSettings = "tnum"
    }
    private val tick = Runnable(::refresh)
    private val glyph = Path()
    private var status: DevStatus? = null
    private var test = DevTest(DevTest.State.RUNNING)

    init {
        isFocusable = false
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val gap = (4 * dp).toInt()
            updateLayoutParams<FrameLayout.LayoutParams> { setMargins(bars.left + gap, bars.top + gap, bars.right + gap, 0) }
            insets
        }
    }

    fun refresh() {
        removeCallbacks(tick)
        test = DevTest.load(context)
        status = test.shown(DevStatus.load(context))
        visibility = if (status == null) GONE else VISIBLE
        val now = System.currentTimeMillis()
        contentDescription = status?.let { if (isStale(it, now)) STALE else "${it.light.name.lowercase()}: ${it.text}" }
        val action = if (test.isRunning) "Pause tests" else "Play tests"
        ViewCompat.replaceAccessibilityAction(this, AccessibilityActionCompat.ACTION_CLICK, action) { _, _ -> performClick() }
        invalidate()
        status?.takeUnless { isStale(it, now) }?.let { postDelayed(tick, 60_000 - (now - it.atMs).coerceAtLeast(0) % 60_000) }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        refresh()
        ViewCompat.requestApplyInsets(this)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(tick)
        super.onDetachedFromWindow()
    }

    /** The owner's pause or a wait for their go is never stale. */
    private fun isStale(status: DevStatus, nowMs: Long) = test.isRunning && status.isStale(nowMs)

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val inButton = event.x >= width - BUTTON * dp && event.y <= BUTTON * dp
        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> inButton
            MotionEvent.ACTION_UP -> true.also { if (inButton) performClick() }
            else -> true
        }
    }

    override fun performClick(): Boolean {
        super.performClick()
        val test = DevTest.press(context, System.currentTimeMillis())
        // Scripts read this to tell the owner's one allowed touch from the owner taking the phone.
        val line = "Status box ${if (test.isRunning) "▶" else "⏸"} pressed by the owner, tests ${test.state.key}"
        DevLog.session(line)
        DebugParts.session.log { line }
        refreshAll()
        return true
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val width = ((WIDTH + GAP + BUTTON) * dp).toInt().coerceAtMost(MeasureSpec.getSize(widthSpec))
        setMeasuredDimension(width, (2 * ROW * dp + BAR * dp).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val status = status ?: return
        val (light, text, _, step, steps) = status
        val now = System.currentTimeMillis()
        val stale = isStale(status, now)
        val width = width - (GAP + BUTTON) * dp
        button(canvas, width + GAP * dp)
        val before = status.before?.takeUnless { stale || light == Light.GREEN }
        val bar = steps > 0 && !stale
        val rows = (if (before == null) ROW else ROW * 1.8f) * dp
        val height = rows + if (bar) BAR * dp else 0f

        fill.color = Fw.Ground.copy(alpha = 0.8f).toArgb()
        canvas.drawRoundRect(0f, 0f, width, height, 8 * dp, 8 * dp, fill)
        edge.strokeWidth = dp
        canvas.drawRoundRect(dp / 2, dp / 2, width - dp / 2, height - dp / 2, 8 * dp, 8 * dp, edge)

        Light.entries.forEachIndexed { at, each ->
            fill.color = (if (each == light && !stale) each.colour else each.colour.copy(alpha = 0.22f)).toArgb()
            canvas.drawCircle((14 + at * 13) * dp, ROW / 2 * dp, 4.5f * dp, fill)
        }

        val start = 52 * dp
        var end = width - 10 * dp
        if (!stale) end = right(canvas, status.minutes(now).let { if (it == 0L) "now" else "$it min" }, end, Fw.Ash)
        if (bar) end = right(canvas, "$step/$steps", end, Fw.Bone)
        line(canvas, if (stale) STALE else text.cut(), start, end, ROW / 2, if (stale) Fw.Ash else Fw.Bone)
        before?.let { line(canvas, "✓ ${it.cut()}", start, width - 10 * dp, ROW * 1.3f, Fw.Muted) }

        if (!bar) return
        fill.color = Fw.Control.toArgb()
        canvas.drawRoundRect(10 * dp, rows - dp, width - 10 * dp, rows + dp, dp, dp, fill)
        fill.color = light.colour.toArgb()
        canvas.drawRoundRect(10 * dp, rows - dp, 10 * dp + (width - 20 * dp) * step / steps, rows + dp, dp, dp, fill)
    }

    /** ⏸ while a test runs, ▶ while it waits for the owner. */
    private fun button(canvas: Canvas, left: Float) {
        val size = BUTTON * dp
        fill.color = Fw.Ground.copy(alpha = 0.8f).toArgb()
        canvas.drawRoundRect(left, 0f, left + size, size, 8 * dp, 8 * dp, fill)
        edge.strokeWidth = dp
        canvas.drawRoundRect(left + dp / 2, dp / 2, left + size - dp / 2, size - dp / 2, 8 * dp, 8 * dp, edge)
        fill.color = (if (test.isRunning) Fw.Bone else Fw.Warn).toArgb()
        val x = left + size / 2
        val y = size / 2
        val r = 9 * dp
        glyph.reset()
        if (test.isRunning) {
            glyph.addRect(x - r * 0.8f, y - r, x - r * 0.25f, y + r, Path.Direction.CW)
            glyph.addRect(x + r * 0.25f, y - r, x + r * 0.8f, y + r, Path.Direction.CW)
        } else {
            glyph.moveTo(x - r * 0.7f, y - r)
            glyph.lineTo(x + r, y)
            glyph.lineTo(x - r * 0.7f, y + r)
            glyph.close()
        }
        canvas.drawPath(glyph, fill)
    }

    private fun line(canvas: Canvas, text: String, start: Float, end: Float, middleDp: Float, colour: Color) {
        words.textSize = 12 * sp
        words.color = colour.toArgb()
        val fitted = TextUtils.ellipsize(text, words, end - start, TextUtils.TruncateAt.END).toString()
        canvas.drawText(fitted, start, middleDp * dp - (words.ascent() + words.descent()) / 2, words)
    }

    /** Draws [text] ending at [end] and returns where the next one to its left ends. */
    private fun right(canvas: Canvas, text: String, end: Float, colour: Color): Float {
        words.textSize = 12 * sp
        val start = end - words.measureText(text)
        line(canvas, text, start, end + dp, ROW / 2, colour)
        return start - 8 * dp
    }

    private fun String.cut() = if (length > MAX_TEXT) take(MAX_TEXT - 1).trimEnd() + "…" else this

    private val Light.colour get() = when (this) {
        Light.RED -> Fw.Danger
        Light.YELLOW -> Fw.Warn
        Light.GREEN -> Fw.Ok
    }

    companion object {
        private const val WIDTH = 340
        private const val GAP = 4
        private const val BUTTON = 48
        private const val ROW = 24f
        private const val BAR = 5f
        private const val MAX_TEXT = 40
        private const val STALE = "No update for ${DevStatus.STALE_MINUTES} min"

        private val shown = mutableListOf<DevStatusBox>()

        /** Main thread. */
        fun refreshAll() = shown.forEach { it.refresh() }

        fun install(app: Application) = app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                if (shown.any { it.context === activity }) return
                val box = DevStatusBox(activity).also(shown::add)
                (activity.window.decorView as ViewGroup).addView(
                    box,
                    FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL),
                )
            }

            override fun onActivityDestroyed(activity: Activity) {
                shown.removeAll { it.context === activity }
            }

            override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
        })
    }
}
