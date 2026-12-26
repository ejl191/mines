package io.github.ejl191.mines

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import kotlin.math.min

/** What the games with a board of their own share: writing, and a line of numbers above the board or beside it. */
abstract class Scene(protected val k: Kit) : View(k.context) {
    protected val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    /** Lying down, with the board in the middle and the numbers on either side. */
    protected val side get() = width > height

    protected fun Canvas.words(s: String, x: Float, y: Float, size: Number, colour: Int = Color.WHITE, align: Paint.Align = Paint.Align.CENTER) {
        paint.style = Paint.Style.FILL; paint.typeface = Typeface.DEFAULT_BOLD
        paint.textAlign = align; paint.textSize = k.dp(size).toFloat(); paint.color = colour
        drawText(s, x, y, paint)
    }
    protected fun Canvas.fill(l: Float, t: Float, r: Float, b: Float, colour: Int) { paint.style = Paint.Style.FILL; paint.color = colour; drawRect(l, t, r, b, paint) }
    /** A square that stands out, or is sunk in if [edge] is less than nothing. */
    protected fun Canvas.raised(l: Float, t: Float, r: Float, b: Float, edge: Float, face: Int, light: Int = Color.WHITE, dark: Int = 0xFF808080.toInt()) {
        val e = kotlin.math.abs(edge)
        fill(l, t, r, b, if (edge > 0) dark else light)
        paint.color = if (edge > 0) light else dark
        val p = android.graphics.Path().apply { moveTo(l, t); lineTo(r, t); lineTo(r - e, t + e); lineTo(l + e, t + e); lineTo(l + e, b - e); lineTo(l, b); close() }
        drawPath(p, paint)
        fill(l + e, t + e, r - e, b - e, face)
    }
    /** What is counted and how much, in a line whose top is at [y], or in the space between [left] and [right] and the edges if lying down. Says where each number is. */
    protected fun Canvas.numbers(all: List<Pair<String, String>>, left: Float, right: Float, y: Float, warn: Int = -1, allLeft: Boolean = false): List<Pair<Float, Float>> = all.mapIndexed { n, (what, much) ->
        val first = if (allLeft) all.size else (all.size + 1) / 2
        val x = if (side) (if (n < first) left / 2 else (this@Scene.width + right) / 2) else left + (right - left) * (n + .5f) / all.size
        val at = if (side) this@Scene.height * (if (n < first) (n + .5f) / first else (n - first + .5f) / (all.size - first)) - k.dp(8) else y + k.dp(14)
        words(what, x, at, 13, 0xFFE0E0E0.toInt())
        words(much, x, at + k.dp(22), 20, if (n == warn) 0xFFFFFF00.toInt() else Color.WHITE)
        x to at + k.dp(22)
    }
}

/** A board where things go on by themselves, a [step] every [tick] seconds, for as long as the host says. */
abstract class LiveScene(k: Kit, private val host: Host, private val tick: Double) : Scene(k) {
    interface Host {
        val running: Boolean
        /** What to show over a board that is standing still, in two lines. */
        val message: String?
        /** The board was touched while it stood still. */
        fun touched()
    }
    private var last = 0L
    private var owed = 0.0
    open fun wake() { last = SystemClock.uptimeMillis(); owed = 0.0; invalidate() }
    /** Another level, or another game. */
    open fun fresh() = wake()
    protected abstract fun step()
    /** Catch up with the time. After a hiccup things go on from where they were, instead of jumping. */
    protected fun advance() {
        if (!host.running) return
        val now = SystemClock.uptimeMillis()
        owed += min(now - last, 60) / 1000.0
        last = now
        while (owed >= tick && host.running) { owed -= tick; step() }
    }
    protected fun Canvas.message(x: Float, y: Float, wide: Float) {
        val lines = (host.message ?: return).split('\n')
        val w = min(k.dp(250).toFloat(), wide - 2 * k.dp(8)) / 2; val h = k.dp(46).toFloat()
        fill(x - w - k.line, y - h - k.line, x + w + k.line, y + h + k.line, Color.BLACK)
        fill(x - w, y - h, x + w, y + h, 0xFF000080.toInt())
        // A long name gets smaller letters.
        words(lines[0], x, y - k.dp(6), if (lines[0].length > 14) 19 else 24)
        words(lines[1], x, y + k.dp(24), 16)
    }
}
