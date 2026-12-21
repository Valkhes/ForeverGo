package app.gamenative.wow.debug

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.Bundle
import android.text.StaticLayout
import android.text.TextPaint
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
 * window, so the game screen needs no change. The text and the step before it wrap onto as many lines as they need, so
 * the box grows with them. Between two statuses it draws once a minute, for the age. The square on its right is [DevTest]'s play/pause; every other touch goes
 * through to the screen below, as before. The launcher moves its content below the box ([DevScreens.statusBoxBottom]); the game stays under it.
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
    private var labels = emptyList<Pair<String, Color>>()
    private var rows = 0f

    /** The status text and the step before it, wrapped to the box when it is measured. */
    internal var textLayout: StaticLayout? = null
        private set
    internal var beforeLayout: StaticLayout? = null
        private set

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
        if (status == null) DevScreens.statusBoxBottom = 0
        val now = System.currentTimeMillis()
        contentDescription = status?.let { if (isStale(it, now)) STALE else "${it.light.name.lowercase()}: ${it.text}" }
        val action = if (test.isRunning) "Pause tests" else "Play tests"
        ViewCompat.replaceAccessibilityAction(this, AccessibilityActionCompat.ACTION_CLICK, action) { _, _ -> performClick() }
        requestLayout()
        invalidate()
        status?.takeUnless { isStale(it, now) }?.let { postDelayed(tick, 60_000 - (now - it.atMs).coerceAtLeast(0) % 60_000) }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        refresh()
        ViewCompat.requestApplyInsets(this)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        DevScreens.statusBoxBottom = bottom + (GAP * dp).toInt()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(tick)
        DevScreens.statusBoxBottom = 0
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
        val height = status?.let { lay(it, width - (GAP + BUTTON) * dp, System.currentTimeMillis()) } ?: 0f
        setMeasuredDimension(width, maxOf(BUTTON * dp, height).toInt())
    }

    /** Wraps the text between the lights and the labels, the step before it under them; returns the box's height. */
    private fun lay(status: DevStatus, width: Float, now: Long): Float {
        val (light, text, _, step, steps) = status
        val stale = isStale(status, now)
        val bar = steps > 0 && !stale
        words.textSize = 12 * sp
        labels = listOfNotNull(
            if (stale) null else status.minutes(now).let { if (it == 0L) "now" else "$it min" } to Fw.Ash,
            if (bar) "$step/$steps" to Fw.Bone else null,
        )
        val end = width - 10 * dp - labels.sumOf { (label) -> (words.measureText(label) + 8 * dp).toDouble() }.toFloat()
        val main = wrap(if (stale) STALE else text, end - START * dp, if (stale) Fw.Ash else Fw.Bone)
        val before = status.before?.takeUnless { stale || light == Light.GREEN }
            ?.let { wrap("✓ $it", width - (START + 10) * dp, Fw.Muted) }
        textLayout = main
        beforeLayout = before
        val pad = (ROW * dp - main.getLineBottom(0)) / 2
        rows = pad + main.height + (before?.let { 3 * dp + it.height } ?: 0f) + pad
        return rows + if (bar) BAR * dp else 0f
    }

    private fun wrap(text: String, width: Float, colour: Color): StaticLayout {
        val paint = TextPaint(words).apply { color = colour.toArgb() }
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width.toInt().coerceAtLeast(1)).setIncludePad(false).build()
    }

    override fun onDraw(canvas: Canvas) {
        val status = status ?: return
        val main = textLayout ?: return
        val (light, _, _, step, steps) = status
        val stale = isStale(status, System.currentTimeMillis())
        val width = width - (GAP + BUTTON) * dp
        button(canvas, width + GAP * dp)
        val bar = steps > 0 && !stale
        val height = rows + if (bar) BAR * dp else 0f

        fill.color = Fw.Ground.copy(alpha = 0.8f).toArgb()
        canvas.drawRoundRect(0f, 0f, width, height, 8 * dp, 8 * dp, fill)
        edge.strokeWidth = dp
        canvas.drawRoundRect(dp / 2, dp / 2, width - dp / 2, height - dp / 2, 8 * dp, 8 * dp, edge)

        Light.entries.forEachIndexed { at, each ->
            fill.color = (if (each == light && !stale) each.colour else each.colour.copy(alpha = 0.22f)).toArgb()
            canvas.drawCircle((14 + at * 13) * dp, ROW / 2 * dp, 4.5f * dp, fill)
        }

        words.textSize = 12 * sp
        labels.fold(width - 10 * dp) { end, (label, colour) ->
            words.color = colour.toArgb()
            val start = end - words.measureText(label)
            canvas.drawText(label, start, ROW / 2 * dp - (words.ascent() + words.descent()) / 2, words)
            start - 8 * dp
        }
        val pad = (ROW * dp - main.getLineBottom(0)) / 2
        draw(canvas, main, pad)
        beforeLayout?.let { draw(canvas, it, pad + main.height + 3 * dp) }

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

    private fun draw(canvas: Canvas, layout: StaticLayout, top: Float) {
        canvas.save()
        canvas.translate(START * dp, top)
        layout.draw(canvas)
        canvas.restore()
    }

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
        private const val START = 52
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
