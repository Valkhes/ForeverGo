package app.gamenative

import android.app.Activity
import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File

/**
 * The report of a crash, to copy or share. It runs in a process of its own (":crash") and uses plain views only, so it also
 * opens when the app crashes while it starts. [CrashHandler] decides when it's shown.
 */
class CrashReportActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // After a crash during start Android keeps the app's own screen waiting below this one. Closing this one would start the
        // app again, and the next crash would open the next report.
        if (savedInstanceState == null) runCatching {
            getSystemService(ActivityManager::class.java).appTasks.filter { it.taskInfo.taskId != taskId }.forEach { it.finishAndRemoveTask() }
        }

        val report = loadReport(this, intent)
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.setOnApplyWindowInsetsListener { view, insets ->
            val padH = dp(21)
            val padV = dp(14)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                view.setPadding(padH + bars.left, padV + bars.top, padH + bars.right, padV + bars.bottom)
            } else {
                @Suppress("DEPRECATION")
                view.setPadding(
                    padH + insets.systemWindowInsetLeft,
                    padV + insets.systemWindowInsetTop,
                    padH + insets.systemWindowInsetRight,
                    padV + insets.systemWindowInsetBottom,
                )
            }
            insets
        }

        root.addView(label(getString(R.string.fw_crash_title), COLOR_TITLE, 21f, 750))
        root.addView(label(getString(R.string.fw_crash_subtitle), COLOR_SECONDARY, 13f, 500).apply { setPadding(0, dp(4), 0, dp(12)) })

        val body = TextView(this).apply {
            text = report
            setTextColor(COLOR_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        val log = ReportBox(this, least = dp(120)).apply {
            background = box(COLOR_SURFACE, COLOR_BORDER, dp(1), dp(8))
            // Keeps the text off the line around it.
            setPadding(dp(1), dp(1), dp(1), dp(1))
            isNestedScrollingEnabled = true
            isFocusable = false
            addView(body)
        }
        body.defaultFocusHighlightEnabled = false
        body.setOnFocusChangeListener { _, focused -> log.background = box(COLOR_SURFACE, if (focused) COLOR_FOCUS else COLOR_BORDER, dp(if (focused) 2 else 1), dp(8)) }
        root.addView(log, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val actions = ButtonRow(this, gap = dp(8))
        actions.addView(actionButton(getString(R.string.fw_close), COLOR_QUIET, Color.TRANSPARENT, Color.TRANSPARENT, ::dp) { finish() })
        lateinit var copyBtn: Button
        copyBtn = actionButton(getString(R.string.fw_crash_copy), COLOR_TITLE, Color.TRANSPARENT, COLOR_LINE, ::dp) {
            val clipboard = getSystemService(ClipboardManager::class.java)
            clipboard?.setPrimaryClip(ClipData.newPlainText("ForeverGo crash report", report))
            copyBtn.text = getString(R.string.fw_crash_copied)
        }
        actions.addView(copyBtn)
        val share = actionButton(getString(R.string.fw_crash_share), COLOR_TITLE, COLOR_ACTION, COLOR_ACTION_LINE, ::dp) {
            val shareText = if (report.length > MAX_SHARE_CHARS) report.take(MAX_SHARE_CHARS) + "\n... (truncated)" else report
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "ForeverGo crash report")
                putExtra(Intent.EXTRA_TEXT, shareText)
            }
            runCatching { startActivity(Intent.createChooser(send, getString(R.string.fw_crash_share))) }
        }
        actions.addView(share)
        root.addView(actions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })

        // The report scrolls in its box. On a short screen with a large font the rest alone can fill it, and then everything scrolls.
        val scroll = ScrollView(this).apply {
            setBackgroundColor(COLOR_BG)
            isFillViewport = true
            isFocusable = false
            addView(root)
        }
        // A controller starts at the buttons, not in the report's text.
        share.isFocusedByDefault = true
        setContentView(scroll)
    }

    private fun label(text: String, color: Int, size: Float, weight: Int) = TextView(this).apply {
        this.text = text
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setAppFont(weight)
    }

    /** The app's own font. Without it, as after a crash that left the resources unusable, Android's. */
    private fun TextView.setAppFont(weight: Int) {
        runCatching {
            typeface = resources.getFont(R.font.fw_manrope)
            fontVariationSettings = "'wght' $weight"
        }
    }

    private fun box(fill: Int, line: Int, stroke: Int, corner: Int) = GradientDrawable().apply {
        setColor(fill)
        setStroke(stroke, line)
        cornerRadius = corner.toFloat()
    }

    private fun actionButton(label: String, ink: Int, fill: Int, line: Int, dp: (Int) -> Int, onClick: () -> Unit): Button {
        // The ring of a controller is around the button, so the button is drawn a little smaller than it is.
        val ring = dp(4)
        fun face(over: Drawable? = null) = InsetDrawable(box(fill, line, dp(1), dp(6)), ring).let { if (over == null) it else LayerDrawable(arrayOf(it, over)) }
        val look = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), face(InsetDrawable(box(COLOR_PRESSED, Color.TRANSPARENT, 0, dp(6)), ring)))
            addState(intArrayOf(android.R.attr.state_focused), face(box(Color.TRANSPARENT, COLOR_FOCUS, dp(2), dp(9))))
            addState(intArrayOf(), face())
        }
        return Button(this).apply {
            text = label
            isAllCaps = false
            setTextColor(ink)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setAppFont(680)
            background = look
            stateListAnimator = null
            minimumHeight = dp(48) + 2 * ring
            minHeight = dp(48) + 2 * ring
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(18) + ring, dp(8), dp(18) + ring, dp(8))
            setOnClickListener { onClick() }
        }
    }

    /** The report's own scroll. Asked for its height without a limit it takes [least], so what is left of the screen decides. */
    private class ReportBox(context: Context, private val least: Int) : ScrollView(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val open = MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED
            super.onMeasure(widthMeasureSpec, if (open) MeasureSpec.makeMeasureSpec(least, MeasureSpec.EXACTLY) else heightMeasureSpec)
        }
    }

    /** The first button at the start and the others at the end, or all below each other when their labels don't fit the width. */
    private class ButtonRow(context: Context, private val gap: Int) : LinearLayout(context) {
        init {
            showDividers = SHOW_DIVIDER_MIDDLE
            dividerDrawable = GradientDrawable().apply { setSize(gap, gap) }
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            measureChildren(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED)
            val buttons = (0 until childCount).map(::getChildAt)
            val spare = MeasureSpec.getSize(widthMeasureSpec) - buttons.sumOf { it.measuredWidth } - gap * (childCount - 1)
            val fits = spare >= 0
            orientation = if (fits) HORIZONTAL else VERTICAL
            buttons.forEachIndexed { index, button ->
                val params = button.layoutParams as LayoutParams
                params.width = if (fits) LayoutParams.WRAP_CONTENT else LayoutParams.MATCH_PARENT
                params.rightMargin = if (fits && index == 0) spare else 0
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }

    companion object {
        const val EXTRA_REPORT_FILE = "report_file"
        const val EXTRA_REPORT_FALLBACK = "report_fallback"
        private const val MAX_REPORT_BYTES = 128 * 1024
        private const val MAX_SHARE_CHARS = 60_000

        // The app's own colours (Fw), which are Compose's and out of reach here.
        private const val COLOR_BG = 0xFF101C25.toInt()
        private const val COLOR_SURFACE = 0xFF172833.toInt()
        private const val COLOR_BORDER = 0xFF2D414F.toInt()
        private const val COLOR_LINE = 0xFF374E5C.toInt()
        private const val COLOR_ACTION = 0xFF007A99.toInt()
        private const val COLOR_ACTION_LINE = 0xFF32ABC3.toInt()
        private const val COLOR_FOCUS = 0xFFE1C392.toInt()
        private const val COLOR_PRESSED = 0x14FFF4E3
        private const val COLOR_TITLE = 0xFFFFF4E3.toInt()
        private const val COLOR_QUIET = 0xFFE3D2B6.toInt()
        private const val COLOR_SECONDARY = 0xFFB1BFC6.toInt()

        internal fun allowedCrashDir(context: Context): File =
            File(context.getExternalFilesDir(null) ?: context.filesDir, "crash_logs")

        internal fun loadReport(context: Context, intent: Intent?): String {
            val filePath = intent?.getStringExtra(EXTRA_REPORT_FILE)
            if (!filePath.isNullOrBlank()) {
                val fromFile = runCatching {
                    val base = allowedCrashDir(context).canonicalFile
                    val target = File(filePath).canonicalFile
                    if (target.isFile && target.path.startsWith(base.path + File.separator)) {
                        target.inputStream().use { input ->
                            val buf = ByteArray(MAX_REPORT_BYTES)
                            val n = input.read(buf)
                            if (n > 0) String(buf, 0, n, Charsets.UTF_8) else null
                        }
                    } else null
                }.getOrNull()
                if (!fromFile.isNullOrBlank()) return fromFile
            }
            return intent?.getStringExtra(EXTRA_REPORT_FALLBACK)?.takeIf { it.isNotBlank() }
                ?: "No crash report details available."
        }

        fun buildIntent(context: Context, reportFile: File?, fallbackText: String): Intent =
            Intent(context, CrashReportActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                if (reportFile != null) putExtra(EXTRA_REPORT_FILE, reportFile.absolutePath)
                putExtra(EXTRA_REPORT_FALLBACK, fallbackText.take(16_384))
            }
    }
}
