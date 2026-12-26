package io.github.ejl191.mines

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.TextView
import kotlin.math.hypot
import kotlin.math.min

/** Pegged, from the first Windows Entertainment Pack. */
class PeggedActivity : TableActivity(R.string.pegged, "pegged"), PeggedView.Host {
    override lateinit var game: Pegged
    internal lateinit var board: PeggedView
    private lateinit var undo: TextView
    private lateinit var status: TextView

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        game = Pegged.load(p.getString("game", null)) ?: Pegged(Pegged.Pattern.CROSS)
        board = PeggedView(k, this).apply { contentDescription = "Pegged board" }
        footButton("New") { fresh(game.pattern) }
        undo = footButton("Undo") { undo() }
        status = footText().apply { maxLines = 2; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        open(board, Bar("Game", gameMenu), Bar("Pattern", Pegged.Pattern.entries.map { w -> Item(w.label, { game.pattern == w }) { fresh(w) } }), Bar("Help", helpMenu))
        refresh()
    }
    override fun save() = put { putString("game", game.save()) }
    private fun refresh() {
        undo.isEnabled = game.started
        status.text = if (game.perfect) "Perfect!" else if (game.over) "No more jumps: ${game.left} left" else "Pegs left: ${game.left}"
        board.invalidate()
    }
    private fun fresh(w: Pegged.Pattern) {
        // One that was begun and left counts as it stands, but can only count once.
        if (game.started) count()
        game = Pegged(w)
        board.fresh(); refresh(); save()
    }
    private fun count() {
        if (game.counted) return
        game.counted = true
        val kind = game.pattern.name
        put { add("games", kind); least("fewest", kind, game.left); if (game.won) add("solved", kind); if (game.perfect) add("perfect", kind) }
        save()
    }
    override fun moved() {
        refresh(); save()
        if (!game.over) return
        val g = game
        if (g.won) count() else put { least("fewest", g.pattern.name, g.left) }
        later.postDelayed({
            if (game !== g || !g.over) return@postDelayed
            val next = Pegged.Pattern.entries.getOrNull(g.pattern.ordinal + 1)
            if (g.perfect && next != null) ask("Pegged", "Perfect! One peg left, right in the middle.\n\nTry the next pattern, ${next.label}?") { fresh(next) }
            else tell("Pegged", if (g.perfect) "Perfect! One peg left, right in the middle." else if (g.won) "Only one peg left. Well done! It's perfect if it ends in the middle." else "There are no more jumps, with ${g.left} pegs left. Use Undo to go back, or New to start again.")
        }, 700)
    }
    private fun undo() { game.undo()?.let { (from, to) -> board.back(from, to); refresh(); save() } }

    private val gameMenu = listOf(
        Item("New") { fresh(game.pattern) },
        Item("Undo", can = { game.started }) { undo() }, null,
        Item("Statistics...") {
            showBest("Statistics", {
                listOf(listOf("", "", "Solved", "Perfect", "Fewest")) + Pegged.Pattern.entries.map { w -> listOf("", w.label, "${got("solved", w.name)}", "${got("perfect", w.name)}", if (p.contains("fewest.${w.name}")) "${got("fewest", w.name)}" else "-") }
            }) { put { for (w in Pegged.Pattern.entries) for (what in listOf("games", "solved", "perfect", "fewest")) remove("$what.${w.name}") } }
        }, null,
        Item("Exit") { finish() },
    )
    private val helpMenu = listOf(
        Item("How to play") {
            guide("Take pegs away by jumping over them, until only one is left.",
                "Jump" to "Drag a peg over the one next to it, into an empty hole just beyond. The peg it jumped is taken away.",
                "Tap, tap" to "Or tap a peg, then the hole it should go to. The holes it can reach light up.",
                "Undo" to "Goes back as far as you like.",
                end = "It's perfect if the last peg ends up in the middle. The patterns get harder down the menu, from Cross to Solitaire. All of them can be done.")
        }, null,
        Item("About Pegged...") { about("Pegged", Program.PEGGED, "A phone-sized tribute to the Pegged that Mike Blaylock wrote for a Windows Entertainment Pack. Unofficial, and not connected with Microsoft.") },
    )
}

@SuppressLint("ViewConstructor")
class PeggedView(k: Kit, private val host: Host) : Scene(k) {
    interface Host { val game: Pegged; fun moved() }
    private val game get() = host.game
    private val cell get() = min(min(width, height) - k.dp(28), k.dp(560)) / 7f
    fun middle(hole: Int) = width / 2f + (hole % 7 - 3) * cell to height / 2f + (hole / 7 - 3) * cell
    private fun near(x: Float, y: Float, reach: Float) = Pegged.HOLES.map { it to middle(it).let { (mx, my) -> hypot(mx - x, my - y) } }.filter { it.second < cell * reach }.minByOrNull { it.second }?.first ?: -1

    private var chosen = -1
    private var held = -1
    private var dragging = false
    private var downX = 0f; private var downY = 0f; private var atX = 0f; private var atY = 0f
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    /** A peg on its way, and the one it jumped. */
    private class Hop(val x: Float, val y: Float, val to: Int, val over: Int, val at: Long)
    private var hop: Hop? = null
    fun fresh() { chosen = -1; held = -1; dragging = false; hop = null; invalidate() }
    fun back(from: Int, to: Int) { chosen = -1; middle(to).let { (x, y) -> hop = Hop(x, y, from, -1, SystemClock.uptimeMillis()) }; invalidate() }

    private fun jump(from: Int, to: Int, x: Float, y: Float) {
        if (game.move(from, to)) { hop = Hop(x, y, to, (from + to) / 2, SystemClock.uptimeMillis()); chosen = -1; host.moved() }
        else hop = Hop(x, y, from, -1, SystemClock.uptimeMillis())
    }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        atX = e.x; atY = e.y
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; dragging = false; held = near(e.x, e.y, .7f) }
            MotionEvent.ACTION_MOVE -> if (!dragging && held >= 0 && game.has(held) && hypot(e.x - downX, e.y - downY) > slop) { dragging = true; chosen = held }
            MotionEvent.ACTION_UP -> {
                if (dragging) {
                    val (x, y) = middle(held)
                    // The nearest of the holes it can go to.
                    val to = game.jumps(held).map { it to middle(it).let { (mx, my) -> hypot(mx - x - e.x + downX, my - y - e.y + downY) } }.filter { it.second < cell * .9f }.minByOrNull { it.second }?.first ?: held
                    chosen = -1
                    jump(held, to, x + e.x - downX, y + e.y - downY)
                } else if (held >= 0) {
                    if (chosen >= 0 && held in game.jumps(chosen)) middle(chosen).let { (x, y) -> jump(chosen, held, x, y) }
                    else chosen = if (held != chosen && game.has(held)) held else -1
                }
                held = -1; dragging = false
            }
            MotionEvent.ACTION_CANCEL -> { held = -1; dragging = false; chosen = -1 }
        }
        invalidate()
        return true
    }

    private fun Canvas.peg(x: Float, y: Float, r: Float, lit: Boolean) {
        paint.style = android.graphics.Paint.Style.FILL
        paint.color = 0x50000000; drawCircle(x + r * .16f, y + r * .2f, r, paint)
        paint.color = 0xFF101040.toInt(); drawCircle(x, y, r, paint)
        paint.color = if (lit) 0xFFE8B000.toInt() else 0xFF2038C8.toInt(); drawCircle(x, y, r - k.line * 1.5f, paint)
        paint.color = if (lit) 0xFFFFE060.toInt() else 0xFF5878FF.toInt(); drawCircle(x - r * .16f, y - r * .18f, r * .62f, paint)
        paint.color = 0xD0FFFFFF.toInt(); drawCircle(x - r * .32f, y - r * .36f, r * .2f, paint)
    }
    override fun onDraw(c: Canvas) {
        c.drawColor(0xFF008080.toInt())
        val g = game; val now = SystemClock.uptimeMillis(); val s = cell
        // The board, in the shape of a cross, a little thick.
        val x = width / 2f; val y = height / 2f; val far = 3.5f * s + k.dp(6); val near = 1.5f * s + k.dp(6); val deep = k.dp(5)
        for ((d, colour) in listOf(deep to 0xFF502808.toInt(), 0 to 0xFFC08040.toInt())) {
            c.fill(x - far + d, y - near + d, x + far + d, y + near + d, colour); c.fill(x - near + d, y - far + d, x + near + d, y + far + d, colour)
        }
        val goes = if (chosen >= 0) g.jumps(chosen) else emptyList()
        val h = hop?.takeIf { now - it.at < HOP } ?: null.also { hop = null }
        for (hole in Pegged.HOLES) {
            val (hx, hy) = middle(hole)
            paint.color = 0xFFE0A868.toInt(); c.drawCircle(hx + k.line, hy + k.line, s * .2f, paint)
            paint.color = if (hole in goes) 0xFFFFE060.toInt() else 0xFF603010.toInt(); c.drawCircle(hx, hy, s * if (hole in goes) .26f else .2f, paint)
        }
        for (hole in Pegged.HOLES) {
            if (!g.has(hole) || h?.to == hole || dragging && hole == held) continue
            val (hx, hy) = middle(hole)
            c.peg(hx, hy, s * .36f, hole == chosen)
        }
        if (h != null) {
            val t = (now - h.at).toFloat() / HOP; val (hx, hy) = middle(h.to)
            if (h.over >= 0) middle(h.over).let { (ox, oy) -> c.peg(ox, oy, s * .36f * (1 - t), false) }
            // Up and over.
            c.peg(h.x + (hx - h.x) * t, h.y + (hy - h.y) * t, s * (.36f + .1f * 4 * t * (1 - t)), false)
            postInvalidateOnAnimation()
        }
        if (dragging) middle(held).let { (hx, hy) -> c.peg(hx + atX - downX, hy + atY - downY, s * .44f, true) }
    }
    private companion object { const val HOP = 200L }
}
