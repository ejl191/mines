package io.github.ejl191.mines

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** TetraVex, from the third Windows Entertainment Pack. */
class TetraActivity : TableActivity(R.string.tetravex, "tetravex"), TetraView.Host {
    override lateinit var game: TetraVex
    internal lateinit var board: TetraView
    private lateinit var status: TextView
    private lateinit var time: TextView

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        game = TetraVex.load(p.getString("game", null)) ?: TetraVex.make(p.getInt("size", 3).coerceIn(TetraVex.SIZES))
        board = TetraView(k, this).apply { contentDescription = "TetraVex board" }
        footButton("New") { fresh(game.size) }
        time = k.text("", 16f).also { it.gravity = android.view.Gravity.CENTER; foot.addView(it, k.dp(64), MATCH) }
        status = footText().apply { maxLines = 2; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        open(board, Bar("Game", gameMenu), Bar("Phone", phoneMenu), Bar("Help", helpMenu))
        refresh()
    }
    override fun save() = put { putString("game", game.save()) }

    private val beat = object : Runnable { override fun run() { if (game.started && !game.won) { game.seconds++; refresh() }; later.postDelayed(this, 1000) } }
    override fun syncClock() { later.removeCallbacks(beat); if (free) later.postDelayed(beat, 1000) }
    private fun refresh(note: String = "") { time.text = clock(game.seconds); status.text = note }

    private fun fresh(size: Int) {
        put { putInt("size", size) }
        game = TetraVex.make(size)
        board.fresh(); refresh(); save(); syncClock()
    }
    override fun moved() { refresh(); save(); if (game.won) won() }
    override fun refused() = refresh("The numbers don't match")

    private fun won() {
        board.celebrate()
        val g = game; val n = g.size
        if (g.shown) return
        val best = !p.contains("quick.$n") || g.seconds < got("quick", "$n")
        put { add("solved", "$n"); add("time", "$n", g.seconds); least("quick", "$n", g.seconds) }
        later.postDelayed({
            if (game !== g) return@postDelayed
            val text = "You solved a $n by $n puzzle in ${clock(g.seconds)}."
            if (best) askName("Well done", "$text That's the best time yet. Please type your name.") { put { putString("who.$n", it) }; showTimes() }
            else ask("Well done", "$text\n\nPlay another?") { fresh(n) }
        }, 1500)
    }
    private fun showTimes() = showBest("Best times", {
        TetraVex.SIZES.map { n -> if (p.contains("quick.$n")) listOf("$n by $n", p.getString("who.$n", null) ?: "", clock(got("quick", "$n"))) else listOf("$n by $n", "Nobody yet", "") }
    }) { put { for (n in TetraVex.SIZES) { remove("quick.$n"); remove("who.$n") } } }

    private val gameMenu = listOf(Item("New") { fresh(game.size) }, null) +
        TetraVex.SIZES.map { n -> Item("$n by $n", { game.size == n }) { fresh(n) } } +
        listOf(null, Item("Best Times...") { showTimes() }, null, Item("Exit") { finish() })
    private val phoneMenu = listOf(
        Item("Statistics...") {
            showStatistics(listOf(
                line("Solved", "solved"), lineIfAny("Best time", "quick", ::clock),
                Line("Average", "time") { got("solved", it).let { n -> if (n == 0) "-" else clock(got("time", it) / n) } },
            ), TetraVex.SIZES.map { "$it" to "$it by $it" }, note = "Puzzles whose answer you looked at don't count.")
        },
        Item("Show the answer", can = { !game.won }) {
            ask("TetraVex", "Do you want to give up and see the answer?") { game.show(); board.fresh(); board.celebrate(); refresh("The answer"); save() }
        },
    )
    private val helpMenu = listOf(
        Item("How to play") {
            guide("Fill the empty board with the tiles, so that wherever two tiles touch, the numbers are the same.",
                "Drag" to "Move a tile onto the board, or off it again. One that doesn't match its neighbours goes back.",
                "Tap, tap" to "Or tap a tile, then where it should go.",
                "Slide" to "Drag an empty square of the board to move all the tiles on it together.",
                end = "Start with 2 by 2 or 3 by 3 from the Game menu. 6 by 6 is very hard. The clock starts with your first tile, and stops while you are away.")
        }, null,
        Item("About TetraVex...") { about("TetraVex", Program.TETRAVEX, "A phone-sized tribute to the TetraVex that Scott Ferguson wrote for a Windows Entertainment Pack. Unofficial, and not connected with Microsoft.") },
    )
}

/** The board and, below or beside it, the tray of tiles still to place. */
@SuppressLint("ViewConstructor")
class TetraView(private val k: Kit, private val host: Host) : View(k.context) {
    interface Host { val game: TetraVex; fun moved(); fun refused() }
    private val game get() = host.game
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val side get() = width > height
    private val gap get() = k.dp(18)
    private val cell get() = game.size.let { n -> if (side) min((width - 3 * gap) / (2 * n), (height - k.dp(16)) / n) else min((width - k.dp(16)) / n, (height - 3 * gap) / (2 * n)) }.coerceIn(1, k.dp(120))
    /** The corner of a place, on the board or in the tray. */
    fun corner(place: Int): Pair<Float, Float> {
        val n = game.size; val c = cell; val s = place % game.squares; val tray = !game.onBoard(place)
        val x0 = if (side) (width - 2 * n * c - gap) / 2 + (if (tray) n * c + gap else 0) else (width - n * c) / 2
        val y0 = if (side) (height - n * c) / 2 else (height - 2 * n * c - gap) / 2 + (if (tray) n * c + gap else 0)
        return (x0 + s % n * c).toFloat() to (y0 + s / n * c).toFloat()
    }
    private fun place(x: Float, y: Float) = (0 until 2 * game.squares).firstOrNull { p -> corner(p).let { (l, t) -> x >= l && x < l + cell && y >= t && y < t + cell } } ?: -1

    /* ---------- Touch ---------- */

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var from = -1
    private var chosen = -1
    private var downX = 0f
    private var downY = 0f
    private var dx = 0f
    private var dy = 0f
    private var dragging = false
    fun fresh() { from = -1; chosen = -1; dragging = false; party = 0; glides.clear(); invalidate() }

    /** Tiles on their way back or to a new place. */
    private class Glide(val x: Float, val y: Float, val start: Long)
    private val glides = mutableMapOf<Int, Glide>()

    private fun put(a: Int, b: Int, x: Float, y: Float) {
        val tile = game[a]
        val done = b >= 0 && b != a && game[b] < 0 && game.move(a, b)
        glides[tile] = Glide(x, y, SystemClock.uptimeMillis())
        if (done) host.moved() else if (b >= 0 && b != a && game[b] < 0) host.refused()
    }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; dx = 0f; dy = 0f; dragging = false; from = if (game.won) -1 else place(e.x, e.y) }
            MotionEvent.ACTION_MOVE -> if (from >= 0) {
                dx = e.x - downX; dy = e.y - downY
                if (!dragging && hypot(dx, dy) > slop) { dragging = true; chosen = -1 }
                if (dragging && game[from] < 0) {
                    // An empty square of the board pulls everything on it along.
                    val far = max(abs(dx), abs(dy)) > cell * .6f
                    if (!game.onBoard(from)) from = -1
                    else if (far) { if (if (abs(dx) > abs(dy)) game.slide(if (dx > 0) 1 else -1, 0) else game.slide(0, if (dy > 0) 1 else -1)) host.moved(); downX = e.x; downY = e.y }
                }
            }
            MotionEvent.ACTION_UP -> if (from >= 0) {
                if (!dragging) tap(from)
                else if (game[from] >= 0) corner(from).let { (x, y) -> put(from, place(x + dx + cell / 2f, y + dy + cell / 2f), x + dx, y + dy) }
                from = -1; dragging = false
            }
            MotionEvent.ACTION_CANCEL -> { from = -1; dragging = false }
        }
        invalidate()
        return true
    }
    private fun tap(p: Int) {
        if (game[p] >= 0) chosen = if (chosen == p) -1 else p
        else if (chosen >= 0) { val (x, y) = corner(chosen); val a = chosen; chosen = -1; put(a, p, x, y) }
    }

    /* ---------- Drawing ---------- */

    private var party = 0L
    fun celebrate() { party = SystemClock.uptimeMillis() + 150; invalidate() }

    private val path = Path()
    private fun Canvas.tile(t: Tetra, x: Float, y: Float, size: Float, lit: Boolean = false) {
        val m = size / 2; val e = k.line.toFloat()
        paint.style = Paint.Style.FILL
        paint.color = if (lit) Color.WHITE else Color.BLACK; drawRect(x, y, x + size, y + size, paint)
        val w = if (lit) k.dp(3).toFloat() else e
        val a = x + w; val b = y + w; val c = x + size - w; val d = y + size - w
        val sides = listOf(floatArrayOf(a, b, c, b, .5f, .2f), floatArrayOf(c, b, c, d, .8f, .5f), floatArrayOf(c, d, a, d, .5f, .8f), floatArrayOf(a, d, a, b, .2f, .5f))
        val numbers = intArrayOf(t.top, t.right, t.bottom, t.left)
        paint.textAlign = Paint.Align.CENTER; paint.typeface = Typeface.DEFAULT_BOLD; paint.textSize = size * .3f
        for ((n, s) in sides.withIndex()) {
            path.rewind(); path.moveTo(x + m, y + m); path.lineTo(s[0], s[1]); path.lineTo(s[2], s[3]); path.close()
            paint.color = COLOURS[numbers[n]]; drawPath(path, paint)
        }
        paint.color = Color.BLACK; paint.strokeWidth = max(e, size / 60); drawLine(a, b, c, d, paint); drawLine(c, b, a, d, paint)
        for ((n, s) in sides.withIndex()) {
            paint.color = if (numbers[n] in DARK) Color.WHITE else Color.BLACK
            drawText("${numbers[n]}", x + size * s[4], y + size * s[5] + paint.textSize * .36f, paint)
        }
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(0xFFC0C0C0.toInt())
        val g = game; val s = cell.toFloat()
        val now = SystemClock.uptimeMillis()
        val e = k.dp(3).toFloat()
        for (first in listOf(0, g.squares)) corner(first).let { (x, y) ->
            // Both are sunk into the table.
            val far = s * g.size
            paint.style = Paint.Style.FILL
            paint.color = 0xFF808080.toInt(); c.drawRect(x - e, y - e, x + far + e, y + far + e, paint)
            paint.color = Color.WHITE; c.drawRect(x, y, x + far + e, y + far + e, paint)
            paint.color = if (first == 0) 0xFF909090.toInt() else 0xFFB4B4B4.toInt(); c.drawRect(x, y, x + far, y + far, paint)
        }
        val aim = if (dragging && from >= 0 && g[from] >= 0) corner(from).let { (x, y) -> place(x + dx + s / 2, y + dy + s / 2) } else -1
        for (p in 0 until g.squares) {
            val (x, y) = corner(p)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = k.line.toFloat(); paint.color = 0xFF606060.toInt(); c.drawRect(x, y, x + s, y + s, paint)
            if (p == aim && g[p] < 0) { paint.style = Paint.Style.FILL; paint.color = 0x60FFFFFF; c.drawRect(x, y, x + s, y + s, paint) }
        }
        var busy = false
        val above = mutableListOf<() -> Unit>()
        for (p in 0 until 2 * g.squares) {
            val tile = g[p]
            if (tile < 0) continue
            val (x, y) = corner(p)
            val t = g.tiles[tile]
            val glide = glides[tile]?.takeIf { now - it.start < GLIDE } ?: null.also { glides.remove(tile) }
            if (dragging && p == from) above += { c.tile(t, x + dx, y + dy, s) }
            else if (glide != null) { busy = true; val left = (1 - (now - glide.start).toFloat() / GLIDE).let { it * it }; above += { c.tile(t, x + (glide.x - x) * left, y + (glide.y - y) * left, s) } }
            else {
                // A solved board ripples from its corner.
                val since = if (party == 0L || !g.won) -1f else (now - party - (p % g.size + p / g.size) * 80) / 420f
                val swell = if (since in 0f..1f) sin(since * PI).toFloat() * s * .14f else 0f
                if (party > 0 && now - party < 2000) busy = true
                if (swell > 0) above += { c.tile(t, x - swell, y - swell, s + 2 * swell) } else c.tile(t, x, y, s, p == chosen)
            }
        }
        above.forEach { it() }
        if (busy) postInvalidateOnAnimation()
    }

    private companion object {
        const val GLIDE = 140L
        /** One colour for each number, in the order used on electrical parts. */
        val COLOURS = intArrayOf(0xFF303030.toInt(), 0xFF905020.toInt(), 0xFFE02020.toInt(), 0xFFFF9020.toInt(), 0xFFFFE828.toInt(), 0xFF109030.toInt(), 0xFF2848F0.toInt(), 0xFFA040D0.toInt(), 0xFFA8A8A8.toInt(), Color.WHITE)
        val DARK = setOf(0, 1, 2, 5, 6, 7)
    }
}
