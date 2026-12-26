package io.github.ejl191.mines

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.StateListDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.TextView
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val PRESSED = android.R.attr.state_pressed
private const val SELECTED = android.R.attr.state_selected
private const val ENABLED = android.R.attr.state_enabled
const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

/** Sizes, colours and small parts shared by every piece of the window. */
class Kit(val context: Context, val pal: Palette) {
    private val density = context.resources.displayMetrics.density
    fun dp(v: Number) = (v.toFloat() * density).roundToInt()
    val line = max(1, dp(1))

    fun raised(edge: Number = 2) = Bevel(pal, dp(edge).toFloat(), line.toFloat())
    fun sunken(edge: Number = 2, fill: Int = pal.face) = Bevel(pal, dp(edge).toFloat(), line.toFloat(), true, fill)

    /** Text in the window is sized in dp so the window always fits; [scaled] text follows the phone's font size. */
    fun text(s: String, size: Float, scaled: Boolean = false, bold: Boolean = true) = TextView(context).apply {
        text = s
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        setTextSize(if (scaled) TypedValue.COMPLEX_UNIT_SP else TypedValue.COMPLEX_UNIT_DIP, size)
        setTextColor(Color.BLACK)
        gravity = Gravity.CENTER_VERTICAL
        includeFontPadding = false
    }

    fun button(s: String, size: Float = 16f, describe: String? = null, onClick: () -> Unit) = text(s, size).apply {
        gravity = Gravity.CENTER
        background = raised()
        contentDescription = describe
        setTextColor(ColorStateList(arrayOf(intArrayOf(-ENABLED), intArrayOf()), intArrayOf(if (pal.mono) 0xFFAAAAAA.toInt() else pal.dark, Color.BLACK)))
        setOnClickListener { onClick() }
    }

    /** White until touched, then the title bar's blue with white text, like a menu. */
    fun highlight(v: TextView) {
        v.background = StateListDrawable().apply {
            addState(intArrayOf(PRESSED), ColorDrawable(pal.title))
            addState(intArrayOf(SELECTED), ColorDrawable(pal.title))
            addState(intArrayOf(), ColorDrawable(Color.WHITE))
        }
        v.setTextColor(ColorStateList(
            arrayOf(intArrayOf(-ENABLED), intArrayOf(PRESSED), intArrayOf(SELECTED), intArrayOf()),
            intArrayOf(0xFF808080.toInt(), Color.WHITE, Color.WHITE, Color.BLACK),
        ))
    }

    fun picture(b: Bitmap) = ImageView(context).apply { setImageBitmap(b); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }

    fun row(vararg views: View) = LinearLayout(context).apply { views.forEach { addView(it) } }
    fun column(vararg views: View) = row(*views).apply { orientation = LinearLayout.VERTICAL }
    /** A dividing line as wide as what it divides; it never widens a menu by itself. */
    fun rule() = object : View(context) {
        override fun onMeasure(w: Int, h: Int) =
            setMeasuredDimension(if (MeasureSpec.getMode(w) == MeasureSpec.EXACTLY) MeasureSpec.getSize(w) else 0, line)
    }.apply { setBackgroundColor(Color.BLACK); layoutParams = LayoutParams(MATCH, WRAP) }

    /** A hand-drawn mark. [draw] is told whether it is in the state [key], usually pressed. */
    inner class Mark(private val w: Number, private val h: Number, private val key: Int = PRESSED, private val draw: Canvas.(Rect, Paint, Boolean) -> Unit) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun draw(c: Canvas) = c.draw(bounds, p, key in state)
        override fun getIntrinsicWidth() = dp(w)
        override fun getIntrinsicHeight() = dp(h)
        override fun isStateful() = true
        override fun onStateChange(s: IntArray): Boolean { invalidateSelf(); return true }
        override fun setAlpha(a: Int) = Unit
        override fun setColorFilter(f: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    val controlBox get() = Mark(20, 7) { b, p, _ ->
        p.color = pal.dark; drawRect(b.left + 1f * line, b.top + 1f * line, b.right + 1f * line, b.bottom + 1f * line, p)
        p.color = Color.BLACK; drawRect(b, p)
        p.color = Color.WHITE; drawRect(b.left + 1f * line, b.top + 1f * line, b.right - 1f * line, b.bottom - 1f * line, p)
    }
    val downArrow get() = Mark(16, 8) { b, p, _ ->
        p.color = Color.BLACK
        drawPath(android.graphics.Path().apply { moveTo(b.left + 0f, b.top + 0f); lineTo(b.right + 0f, b.top + 0f); lineTo(b.exactCenterX(), b.bottom + 0f); close() }, p)
    }
    val tick get() = Mark(16, 14) { b, p, down ->
        p.color = if (down) Color.WHITE else Color.BLACK
        p.strokeWidth = dp(3).toFloat()
        val w = b.width(); val h = b.height()
        drawLine(b.left + w * .1f, b.top + h * .55f, b.left + w * .4f, b.top + h * .85f, p)
        drawLine(b.left + w * .34f, b.top + h * .87f, b.left + w * .92f, b.top + h * .12f, p)
    }
    /** An option's round button, or its box, which is crossed when on. */
    fun box(round: Boolean) = Mark(20, 20, SELECTED) { b, p, on ->
        val s = dp(2).toFloat()
        p.color = Color.BLACK
        p.strokeWidth = s
        if (round) {
            val r = b.width() / 2f
            drawCircle(b.exactCenterX(), b.exactCenterY(), r, p)
            p.color = Color.WHITE; drawCircle(b.exactCenterX(), b.exactCenterY(), r - s, p)
            if (on) { p.color = Color.BLACK; drawCircle(b.exactCenterX(), b.exactCenterY(), r / 2, p) }
        } else {
            drawRect(b, p)
            p.color = Color.WHITE; drawRect(b.left + s, b.top + s, b.right - s, b.bottom - s, p)
            p.color = Color.BLACK
            if (on) { drawLine(b.left + s, b.top + s, b.right - s, b.bottom - s, p); drawLine(b.right - s, b.top + s, b.left + s, b.bottom - s, p) }
        }
    }
}

/** Control box, title and minimize button. */
@SuppressLint("ViewConstructor")
class TitleBar(private val k: Kit, name: String, onControl: (View) -> Unit, onMinimize: () -> Unit) : LinearLayout(k.context) {
    private val label = k.text(name, 17f).apply { gravity = Gravity.CENTER; setTextColor(Color.WHITE); maxLines = 1 }
    var name: String
        get() = label.text.toString()
        set(v) { label.text = v }

    init {
        setBackgroundColor(k.pal.title)
        fun box(mark: Drawable, describe: String, back: Drawable, act: (View) -> Unit) = ImageView(context).apply {
            setImageDrawable(mark)
            scaleType = ImageView.ScaleType.CENTER
            background = back
            contentDescription = describe
            setOnClickListener(act)
        }
        addView(box(k.controlBox, "Window menu", ColorDrawable(k.pal.face), onControl), k.dp(44), MATCH)
        addView(View(context).apply { setBackgroundColor(Color.BLACK) }, k.line, MATCH)
        addView(label, LayoutParams(0, MATCH, 1f))
        addView(box(k.downArrow, "Minimize", k.raised()) { onMinimize() }, k.dp(44), MATCH)
    }

    /** Blink three times, to warn of something. */
    fun flash() { for (n in 0..5) postDelayed({ label.setBackgroundColor(if (n % 2 == 0) k.pal.dark else k.pal.title) }, 180L * n) }
}

/** A red three-digit counter. */
@SuppressLint("ViewConstructor")
class Led(private val k: Kit, private val what: String) : View(k.context) {
    var value = 0
        set(v) { field = v; contentDescription = "$v $what"; invalidate() }

    init { background = k.sunken(1, k.pal.ledBack) }
    override fun onDraw(c: Canvas) {
        val e = k.dp(1).toFloat()
        Art.led(c, value, e, e, width - 2 * e, height - 2 * e, k.pal)
    }
}

/** Mines left, the face, and the time. Stands upright when the phone is on its side. */
@SuppressLint("ViewConstructor")
class StatusPanel(private val k: Kit, onFace: () -> Unit) : LinearLayout(k.context) {
    val left = Led(k, "mines left")
    val time = Led(k, "seconds")
    private val face = ImageView(context).apply {
        background = k.raised(3)
        scaleType = ImageView.ScaleType.CENTER
        contentDescription = "New game"
        setOnClickListener { onFace() }
    }
    var mood: Mood? = null
        set(v) { if (v != null && v != field) { field = v; face.setImageBitmap(Art.face(v, k.dp(34), k.pal)) } }

    var upright: Boolean
        get() = orientation == VERTICAL
        set(v) {
            orientation = if (v) VERTICAL else HORIZONTAL
            if (v) setPadding(0, k.dp(8), 0, k.dp(8)) else setPadding(k.dp(8), 0, k.dp(8), 0)
        }

    init {
        background = k.sunken()
        gravity = Gravity.CENTER
        val gap = { View(context) }
        addView(left, k.dp(80), k.dp(47)); addView(gap(), LayoutParams(0, 0, 1f))
        addView(face, k.dp(50), k.dp(50)); addView(gap(), LayoutParams(0, 0, 1f))
        addView(time, k.dp(80), k.dp(47))
        upright = false
    }
}

/** The thumb controls: what a tap does, or the result and New game; then zoom. */
@SuppressLint("ViewConstructor")
class ToolsPanel(private val k: Kit, private val onMode: (Boolean) -> Unit, onAgain: () -> Unit, onZoom: (Float) -> Unit) : LinearLayout(k.context) {
    private inner class ModeButton(name: String, p: Picture, flag: Boolean) : LinearLayout(context) {
        val icon = k.picture(Art.picture(p, k.dp(30), k.pal)).apply { setPadding(k.dp(1), k.dp(1), k.dp(1), k.dp(1)) }
        val label = k.text(name, 18f)
        init {
            gravity = Gravity.CENTER
            isFocusable = true
            contentDescription = name
            addView(icon, k.dp(32), k.dp(32))
            addView(label)
            setOnClickListener { onMode(flag) }
        }
        override fun setSelected(on: Boolean) {
            super.setSelected(on)
            background = if (on) ColorDrawable(k.pal.title) else k.raised()
            icon.setBackgroundColor(if (on) k.pal.face else 0)
            label.setTextColor(if (on) Color.WHITE else Color.BLACK)
        }
    }

    private val dig = ModeButton("Dig", Picture.SHOVEL, false)
    private val flag = ModeButton("Flag", Picture.FLAG, true)
    private val modes = k.row(dig, flag)
    private val result = k.text("", 16f).apply { accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE }
    internal val again = k.button("New game") { onAgain() }
    private val over = k.row(result, again)
    private val less = k.button("\u2212", 24f, "Zoom out") { onZoom(.8f) }
    private val more = k.button("+", 24f, "Zoom in") { onZoom(1.25f) }
    private val zoom = k.row(less, more)

    var upright = false
        set(v) {
            field = v
            val gap = k.dp(8)
            orientation = if (v) VERTICAL else HORIZONTAL
            fun share(weight: Float = 1f) = if (v) LayoutParams(MATCH, 0, weight) else LayoutParams(0, MATCH, weight)
            modes.layoutParams = share(); over.layoutParams = share()
            zoom.layoutParams = if (v) LayoutParams(MATCH, k.dp(46)).apply { topMargin = gap } else LayoutParams(WRAP, MATCH).apply { leftMargin = gap }
            for (l in listOf(modes, over)) l.orientation = orientation
            over.gravity = Gravity.CENTER
            for (b in listOf(dig, flag)) {
                b.layoutParams = share()
                b.orientation = orientation
                b.label.setPadding(if (v) 0 else gap, if (v) k.dp(2) else 0, 0, 0)
            }
            result.gravity = if (v) Gravity.CENTER else Gravity.CENTER_VERTICAL
            result.layoutParams = if (v) LayoutParams(MATCH, WRAP).apply { bottomMargin = gap } else share()
            again.layoutParams = if (v) LayoutParams(MATCH, k.dp(54)) else share(1.15f)
            for (b in listOf(less, more)) b.layoutParams = if (v) LayoutParams(0, MATCH, 1f) else LayoutParams(k.dp(46), MATCH)
        }

    fun show(flagMode: Boolean, message: String?) {
        dig.isSelected = !flagMode; flag.isSelected = flagMode
        modes.visibility = if (message == null) VISIBLE else GONE
        over.visibility = if (message == null) GONE else VISIBLE
        result.text = message ?: ""
    }
    fun canZoom(out: Boolean, into: Boolean) { less.isEnabled = out; more.isEnabled = into }

    init { addView(modes); addView(over); addView(zoom); upright = false }
}

/** Lays the window out around the field, and hugs the field when the screen has room to spare. */
@SuppressLint("ViewConstructor")
class GameWindow(
    private val k: Kit, private val title: View, private val menus: View,
    private val status: StatusPanel, private val board: BoardView, private val tools: ToolsPanel,
) : ViewGroup(k.context) {
    private val gut = k.dp(8)
    private val line = k.line
    private val titleH = k.dp(40)
    private val menuH = k.dp(42)
    private val statusH = k.dp(62)
    private val toolsH = k.dp(54)
    private val sideW = k.dp(90)
    private var side = false
    private val p = Paint()

    init {
        setWillNotDraw(false)
        listOf(title, menus, status, board, tools).forEach { addView(it) }
    }

    private fun View.exactly(w: Int, h: Int) =
        measure(MeasureSpec.makeMeasureSpec(max(0, w), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(max(0, h), MeasureSpec.EXACTLY))

    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws)
        val h = MeasureSpec.getSize(hs)
        side = w > h && h < k.dp(520)
        if (status.upright != side) status.upright = side
        if (tools.upright != side) tools.upright = side
        menus.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(if (side) titleH else menuH, MeasureSpec.EXACTLY))
        if (side) {
            val chrome = 2 * (sideW + gut) + 2 * line
            val boardH = h - titleH - 3 * line
            val want = board.plan(w - chrome, boardH)
            val all = want.width + chrome
            title.exactly(all - 3 * line - menus.measuredWidth, titleH)
            status.exactly(sideW, boardH - 2 * gut)
            tools.exactly(sideW, boardH - 2 * gut)
            board.exactly(want.width, boardH)
            setMeasuredDimension(all, h)
        } else {
            val margin = if (w >= k.dp(640)) k.dp(48) else 0
            val chrome = titleH + menuH + statusH + toolsH + 2 * gut + 4 * line
            val want = board.plan(w - margin - 2 * line, h - margin - chrome)
            val inner = max(want.width, min(w, k.dp(344)) - 2 * line)
            title.exactly(inner, titleH)
            menus.exactly(inner, menuH)
            status.exactly(inner - 2 * gut, statusH)
            tools.exactly(inner - 2 * gut, toolsH)
            board.exactly(inner, want.height)
            setMeasuredDimension(inner + 2 * line, chrome + want.height)
        }
    }

    private fun View.at(x: Int, y: Int) = layout(x, y, x + measuredWidth, y + measuredHeight)

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        if (side) {
            menus.at(line, line)
            title.at(menus.right + line, line)
            val top = line + titleH + line
            status.at(line + gut, top + gut)
            board.at(status.right, top)
            tools.at(board.right, top + gut)
        } else {
            title.at(line, line)
            menus.at(line, title.bottom + line)
            status.at(line + gut, menus.bottom + line + gut)
            board.at(line, status.bottom)
            tools.at(line + gut, board.bottom)
        }
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(Color.BLACK)
        p.color = k.pal.face
        c.drawRect(line.toFloat(), (if (side) title.bottom else menus.bottom) + line.toFloat(), width - line.toFloat(), height - line.toFloat(), p)
    }
}

/** A card game's window: it fills the screen, and joins the title and menu bars when the phone is on its side. */
@SuppressLint("ViewConstructor")
class TableWindow(
    private val k: Kit, private val title: View, private val menus: View, private val table: View,
    private val foot: LinearLayout, private val footRows: Int = 1,
) : ViewGroup(k.context) {
    private val line = k.line
    private val barH = k.dp(40)
    private val rowH = k.dp(50)
    private var side = false

    init { setBackgroundColor(Color.BLACK); listOf(title, menus, table, foot).forEach { addView(it) } }

    private fun View.exactly(w: Int, h: Int) =
        measure(MeasureSpec.makeMeasureSpec(max(0, w), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(max(0, h), MeasureSpec.EXACTLY))

    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws)
        val h = MeasureSpec.getSize(hs)
        val inner = w - 2 * line
        side = w > h && h < k.dp(520)
        if (footRows > 1) foot.orientation = if (side) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        val footH = if (foot.visibility == GONE) 0 else rowH * (if (side) 1 else footRows)
        menus.measure(MeasureSpec.makeMeasureSpec(inner, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(barH, MeasureSpec.EXACTLY))
        if (side) title.exactly(inner - menus.measuredWidth - line, barH) else { title.exactly(inner, barH); menus.exactly(inner, barH) }
        val bars = if (side) barH + 2 * line else 2 * barH + 3 * line
        foot.exactly(inner, footH)
        table.exactly(inner, h - bars - footH - line - if (footH > 0) line else 0)
        setMeasuredDimension(w, h)
    }
    private fun View.at(x: Int, y: Int) = layout(x, y, x + measuredWidth, y + measuredHeight)
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        if (side) { menus.at(line, line); title.at(menus.right + line, line) } else { title.at(line, line); menus.at(line, title.bottom + line) }
        table.at(line, menus.bottom + line)
        foot.at(line, table.bottom + line)
    }
}

/** A dialog box: blue frame, blue title, white inside. */
fun Kit.frame(title: String, body: View, vararg buttons: View): View {
    val bar = text(title, 17f).apply {
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        setBackgroundColor(pal.title)
    }
    val scroll = android.widget.ScrollView(context).apply {
        addView(FrameLayout(context).apply { setPadding(dp(18), dp(16), dp(18), dp(4)); addView(body) })
    }
    val row = LinearLayout(context).apply {
        gravity = Gravity.CENTER
        setPadding(dp(12), dp(8), dp(12), dp(16))
        for (b in buttons) addView(b, LayoutParams(0, dp(48), 1f).apply { leftMargin = dp(6); rightMargin = dp(6) })
        if (buttons.size == 1) { weightSum = 2f }
    }
    val inside = column().apply {
        setBackgroundColor(Color.WHITE)
        addView(bar, MATCH, dp(38))
        addView(rule())
        addView(scroll, LayoutParams(MATCH, WRAP, 1f))
        addView(row, MATCH, WRAP)
    }
    return FrameLayout(context).apply {
        setBackgroundColor(Color.BLACK)
        setPadding(line, line, line, line)
        addView(FrameLayout(context).apply {
            setBackgroundColor(pal.title)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            addView(inside)
        })
    }
}
