package io.github.ejl191.mines

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.InputFilter
import android.text.SpannableString
import android.text.style.UnderlineSpan
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.min

/** A line in a menu; null is a dividing rule. */
class Item(val text: String, val on: (() -> Boolean)? = null, val can: () -> Boolean = { true }, val run: () -> Unit)
/** A word on the menu bar: a menu, or something that happens at once. */
class Bar(val name: String, val items: List<Item?>? = null, val run: () -> Unit = {})

/** Seconds as minutes and seconds. */
fun clock(s: Int) = "${s / 60}:${"%02d".format(s % 60)}"

/** What every window has: the desktop behind it, title bar, menus and dialogs. */
abstract class WindowActivity : Activity() {
    protected lateinit var k: Kit
    internal lateinit var root: FrameLayout
    protected val later = Handler(Looper.getMainLooper())
    /** On screen, and how many dialogs are over the window. */
    protected var awake = false; private set
    protected var dialogs = 0; private set
    protected val free get() = awake && dialogs == 0

    /** Called whenever [free] may have changed. */
    protected open fun syncClock() = Unit

    override fun onResume() { super.onResume(); awake = true; syncClock() }
    override fun onPause() { awake = false; syncClock(); super.onPause() }
    override fun onDestroy() { later.removeCallbacksAndMessages(null); super.onDestroy() }

    protected fun titleBar(name: String) = TitleBar(k, name, { menu(it, windowMenu) }, { moveTaskToBack(true) })

    protected fun menuBar(vararg bars: Bar) = k.row().apply {
        setBackgroundColor(Color.WHITE)
        for (b in bars) addView(k.text(b.name, 16f).apply {
            text = SpannableString(b.name).apply { setSpan(UnderlineSpan(), 0, 1, 0) }
            setPadding(k.dp(16), 0, k.dp(16), 0)
            k.highlight(this)
            setOnClickListener { if (b.items == null) b.run() else menu(it, b.items) }
        }, WRAP, MATCH)
    }

    /** Put the window on the desktop. The wallpaper runs under the system bars; the window keeps clear of them and of the camera. */
    protected fun desk(content: View, hug: Boolean) {
        root = FrameLayout(this).apply {
            background = BitmapDrawable(resources, Art.wallpaper(k.dp(3), k.pal)).apply { setTileModeXY(Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }
            addView(content, if (hug) FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER) else FrameLayout.LayoutParams(MATCH, MATCH))
        }
        window.setBackgroundDrawable(ColorDrawable(k.pal.desk))
        setContentView(root)
        val lightBars = k.pal.mono
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.isNavigationBarContrastEnforced = false
            val bars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (lightBars) bars else 0, bars)
            root.setOnApplyWindowInsetsListener { v, all ->
                val i = all.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(i.left, i.top, i.right, i.bottom)
                all
            }
            root.requestApplyInsets()
        } else @Suppress("DEPRECATION") {
            window.decorView.systemUiVisibility = if (lightBars) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0
        }
    }

    protected fun buzz(on: Boolean, vararg pattern: Long) {
        if (!on) return
        @Suppress("DEPRECATION") val v = getSystemService(VIBRATOR_SERVICE) as? Vibrator ?: return
        if (v.hasVibrator()) v.vibrate(VibrationEffect.createWaveform(pattern, -1))
    }

    /** Do something slow off the screen's thread, then come back with how it went, unless the window has closed. */
    protected fun <T> aside(work: () -> T, then: (Result<T>) -> Unit) = Thread { val r = runCatching(work); later.post { then(r) } }.start()

    /* ---------- Menus ---------- */

    private val windowMenu = listOf(
        Item("Minimize") { moveTaskToBack(true) },
        Item("Close") { finish() },
    )

    private fun menu(anchor: View, items: List<Item?>) {
        val at = IntArray(2).also { anchor.getLocationInWindow(it) }
        val room = root.height - root.paddingBottom - at[1] - anchor.height
        val lineH = k.dp(46)
        // On a phone lying down a long menu goes into two columns.
        val count = items.count { it != null }
        val perColumn = if (count * lineH > room && root.width > root.height) (count + 1) / 2 else items.size
        val popup = PopupWindow(this)
        val columns = k.row().apply {
            background = GradientDrawable().apply { setColor(Color.WHITE); setStroke(k.line, Color.BLACK) }
            setPadding(k.line, k.line, k.line, k.line)
        }
        var column: LinearLayout? = null
        var n = 0
        for (it in items) {
            if (column == null || (it != null && n == perColumn)) { column = k.column(); columns.addView(column, WRAP, WRAP); n = 0 }
            if (it == null) { if (n in 1 until perColumn) column.addView(k.rule()); continue }
            n++
            column.addView(k.text(it.text, 16f, scaled = true).apply {
                k.highlight(this)
                minimumHeight = lineH
                minimumWidth = k.dp(if (perColumn < items.size) 160 else 220)
                isEnabled = it.can()
                val ticked = it.on?.invoke() == true
                setPadding(k.dp(if (ticked) 12 else 38), 0, k.dp(20), 0)
                if (ticked) { compoundDrawablePadding = k.dp(10); setCompoundDrawablesWithIntrinsicBounds(k.tick, null, null, null) }
                if (it.on != null) say(if (ticked) "On" else "Off")
                setOnClickListener { _ -> popup.dismiss(); it.run() }
            }, MATCH, WRAP)
        }
        anchor.isSelected = true
        popup.apply {
            contentView = ScrollView(this@WindowActivity).apply { addView(columns) }
            columns.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
            width = columns.measuredWidth
            height = min(room, columns.measuredHeight) // and scroll if there is more
            isFocusable = true // Back and a tap elsewhere close it
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            elevation = 0f
            animationStyle = 0
            setOnDismissListener { anchor.isSelected = false }
            showAsDropDown(anchor)
        }
    }

    /* ---------- Dialogs ---------- */

    /** Each button says whether the dialog should close. */
    protected fun show(
        title: String, body: View, vararg buttons: Pair<TextView, () -> Boolean>,
        width: Int = 360, closed: () -> Unit = {}, setup: Dialog.() -> Unit = {},
    ) {
        if (isFinishing || isDestroyed) return
        val d = Dialog(this, R.style.Retro)
        for ((b, act) in buttons) b.setOnClickListener { if (act()) d.dismiss() }
        d.setContentView(k.frame(title, body, *buttons.map { it.first }.toTypedArray()))
        d.setOnDismissListener { dialogs--; closed(); syncClock() }
        d.setCanceledOnTouchOutside(false)
        d.window?.setLayout(min(k.dp(width), resources.displayMetrics.widthPixels - k.dp(24)), WRAP)
        d.setup()
        dialogs++
        syncClock()
        d.show()
    }
    protected fun ok(act: () -> Unit = {}) = k.button("OK") {} to { act(); true }
    protected fun cancel() = k.button("Cancel") {} to { true }
    protected fun words(s: String) = k.text(s, 16f, scaled = true, bold = false).apply { setPadding(0, 0, 0, k.dp(10)) }

    protected fun tell(title: String, text: String, then: () -> Unit = {}) = show(title, words(text), ok(), closed = then)
    protected fun ask(title: String, text: String, yes: String = "Yes", no: String = "No", onNo: () -> Unit = {}, onYes: () -> Unit) {
        var agreed = false
        show(title, words(text), k.button(yes) {} to { agreed = true; true }, k.button(no) {} to { true }, closed = { if (agreed) onYes() else onNo() })
    }

    /** How to play, as pairs of what to do and what it does. */
    protected fun guide(intro: String, vararg lines: Pair<String, String>, end: String? = null, signs: Boolean = false, title: String = "How to play") {
        fun mark(s: String) = if (signs) Sign.of(s) else s
        fun para(s: String) = k.text("", 15f, scaled = true, bold = false).apply { text = mark(s); setPadding(0, 0, 0, k.dp(12)) }
        val body = k.column(para(intro))
        for ((what, does) in lines) body.addView(k.row().apply {
            isBaselineAligned = true
            addView(k.text("", 15f, scaled = true).apply { text = mark(what); setPadding(0, 0, k.dp(8), 0) }, k.dp(104), WRAP)
            addView(para(does).apply { setPadding(0, 0, 0, k.dp(9)) }, LinearLayout.LayoutParams(0, WRAP, 1f))
        })
        end?.let { body.addView(para(it)) }
        show(title, body, ok())
    }

    protected fun about(name: String, icon: Program, text: String) {
        val body = k.row(k.picture(icon.draw(k.dp(56))), words(text).apply { setPadding(k.dp(14), 0, 0, k.dp(8)) })
        body.getChildAt(0).layoutParams = LinearLayout.LayoutParams(k.dp(56), k.dp(56))
        body.getChildAt(1).layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        show("About $name", body, ok())
    }

    protected fun input(value: String, type: Int, length: Int) = EditText(ContextThemeWrapper(this, R.style.Retro)).apply {
        setText(value)
        inputType = type
        filters = arrayOf(InputFilter.LengthFilter(length))
        imeOptions = EditorInfo.IME_ACTION_DONE
        typeface = Typeface.DEFAULT_BOLD
        textSize = 18f
        setTextColor(Color.BLACK)
        setSingleLine()
        setSelectAllOnFocus(true)
        setPadding(k.dp(10), 0, k.dp(10), 0)
        background = GradientDrawable().apply { setColor(Color.WHITE); setStroke(k.line, Color.BLACK) }
    }

    /* ---------- Option boxes ---------- */

    private fun TextView.say(state: String) { if (Build.VERSION.SDK_INT >= 30) stateDescription = state }

    /** A box to cross, as Windows 3.1 has them. */
    protected fun check(label: String, on: Boolean, change: (Boolean) -> Unit) = mark(label, false).apply {
        isSelected = on; say(if (on) "On" else "Off")
        setOnClickListener { isSelected = !isSelected; say(if (isSelected) "On" else "Off"); change(isSelected) }
    }
    /** A heading and round buttons, of which one is always chosen. */
    protected fun <T> pick(title: String?, options: List<Pair<String, T>>, now: T, change: (T) -> Unit) = k.column().apply {
        title?.let { addView(k.text(it, 15f, scaled = true).apply { setPadding(0, k.dp(4), 0, k.dp(2)) }) }
        val all = options.map { (name, v) -> mark(name, true).apply { isSelected = v == now } }
        all.forEachIndexed { n, b ->
            b.setOnClickListener { all.forEach { it.isSelected = it == b; it.say(if (it == b) "On" else "Off") }; change(options[n].second) }
            addView(b, MATCH, WRAP)
        }
        setPadding(0, 0, 0, k.dp(6))
    }
    private fun mark(label: String, round: Boolean) = k.text(label, 16f, scaled = true, bold = false).apply {
        minimumHeight = k.dp(42)
        compoundDrawablePadding = k.dp(10)
        setCompoundDrawablesWithIntrinsicBounds(k.box(round), null, null, null)
    }
}
