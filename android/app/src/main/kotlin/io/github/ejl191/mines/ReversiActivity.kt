package io.github.ejl191.mines

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/** Reversi against the computer, with the menus of the one in Windows 3.0. */
class ReversiActivity : TableActivity(R.string.reversi, "reversi"), ReversiBoard.Host {
    override lateinit var game: Reversi
    internal lateinit var board: ReversiBoard
    private lateinit var pass: TextView
    private lateinit var status: TextView
    private var thinking = false
    /** Something to say instead of whose turn it is. */
    private var note: String? = null

    private var skill: Skill
        get() = Skill.entries.find { it.name == p.getString("skill", null) } ?: Skill.BEGINNER
        set(v) = put { putString("skill", v.name) }
    /** The easiest skill used in this game, which is the one a win counts for. */
    private val easiest get() = min(skill.ordinal, p.getInt("easiest", skill.ordinal))
    override val crosses get() = p.getBoolean("crosses", true)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        game = Reversi.load(p.getString("game", null)) ?: Reversi()
        board = ReversiBoard(k, this).apply { contentDescription = "Reversi board" }
        footButton("Hint") { hint() }
        pass = footButton("Pass") { pass() }
        status = footText().apply { maxLines = 2; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        open(board, Bar("Game", gameMenu), Bar("Skill", Skill.entries.map { s -> Item(s.label, { skill == s }) { choose(s) } }), Bar("Phone", phoneMenu), Bar("Help", helpMenu))
        refresh()
    }
    override fun save() = put { putString("game", game.save()) }

    private fun choose(s: Skill) {
        put { putString("skill", s.name); putInt("easiest", if (game.started) min(easiest, s.ordinal) else s.ordinal) }
    }
    private fun fresh() {
        if (game.started && !game.over) record(false, "$easiest")
        game = Reversi()
        put { putInt("easiest", skill.ordinal); putBoolean("counted", false) }
        note = null
        board.changed(0, -1)
        refresh(); save(); syncClock()
    }

    /* ---------- Taking turns ---------- */

    private val next = Runnable { step() }
    override fun syncClock() { later.removeCallbacks(next); if (free) later.postDelayed(next, max(0, board.restsAt - SystemClock.uptimeMillis()) + 250) }

    private fun step() {
        if (!free || thinking) return
        val g = game
        if (g.over) { finished(); return }
        if (g.redTurn) { refresh(); return }
        if (g.legal == 0L) { g.pass(); note = "Blue can't move. Your turn again."; refresh(); save(); return }
        // The strongest skill can take a moment on a slow phone.
        thinking = true
        val at = g.save(); val s = skill
        aside({ Reversi.load(at)!!.best(s) }) { best ->
            thinking = false
            if (game === g && free) best.getOrNull()?.let(::play) else syncClock()
        }
    }
    private fun play(square: Int) {
        val turned = game.play(square) ?: return
        note = null
        board.changed(turned, square)
        refresh(); save(); syncClock()
    }
    override fun tapped(square: Int) {
        if (!game.redTurn || thinking || game.over || board.moving) return
        if (game.can(square)) play(square)
        else { note = if (game.legal == 0L) null else "You may only move to a square that has a cross."; refresh() }
    }
    private fun pass() {
        if (game.redTurn && game.pass()) { note = null; refresh(); save(); syncClock() }
        else tell("Reversi", "You may not pass. You can move to any square that has a cross.")
    }
    private fun hint() {
        if (!game.redTurn || game.over || board.moving) return
        if (game.legal == 0L) { tell("Reversi", "You can't move, so press Pass."); return }
        val g = game; val at = g.save(); val s = skill
        aside({ Reversi.load(at)!!.best(s) }) { best -> if (game === g && g.save() == at) best.getOrNull()?.let(board::suggest) }
    }

    private fun refresh() {
        val g = game
        pass.isEnabled = g.redTurn && g.canPass
        status.text = when {
            g.over -> result()
            note != null -> note
            !g.redTurn -> "Blue's turn"
            g.legal == 0L -> "You can't move. Press Pass."
            else -> "Your turn: you are red"
        }
        board.invalidate()
    }
    private fun result() = (game.reds - game.blues).let { if (it > 0) "You won by $it" else if (it < 0) "You lost by ${-it}" else "You tied" }
    private fun finished() {
        refresh()
        if (p.getBoolean("counted", false)) return
        val by = game.reds - game.blues; val kind = "$easiest"
        put { putBoolean("counted", true) }
        if (by == 0) put { add("draws", kind) } else record(by > 0, kind) { if (by > 0) most("widest", kind, by) }
        ask("Reversi", "${result()}, ${game.reds} to ${game.blues}.\n\nPlay another game?") { fresh() }
    }

    internal val gameMenu = listOf(
        Item("Hint") { hint() }, Item("Pass", can = { game.redTurn && game.canPass }) { pass() }, null,
        Item("New") { fresh() }, null, Item("Exit") { finish() },
    )
    private val phoneMenu = listOf(
        Item("Statistics...") {
            showStatistics(listOf(wins, losses, line("Ties", "draws"), rate, lineIfAny("Widest win", "widest")) + streaks,
                Skill.entries.map { "${it.ordinal}" to it.label }, "$GIVEN_UP A game counts for the easiest skill you used in it.")
        }, null,
        Item("Show where you can move", { crosses }) { put { putBoolean("crosses", !crosses) }; board.invalidate() },
    )
    private val helpMenu = listOf(
        Item("How to play") {
            guide("You are red and the computer is blue. Whoever has more discs at the end wins.",
                "Your move" to "Put a disc where it traps blue discs in a straight line between it and another red one. They all turn red.",
                "Crosses" to "These are the squares you can use. Tap one, or slide to it and let go.",
                "Pass" to "Only when you can't move, or at the very start to make blue go first.",
                "Hint" to "Shows a move the computer would make at the skill you chose.",
                end = "Corners can never be turned over, so they are worth having, and the squares beside them are worth leaving alone.")
        }, null,
        Item("About Reversi...") { about("Reversi", Program.REVERSI, "A phone-sized tribute to the Reversi that came with the first versions of Windows. Unofficial, and not connected with Microsoft.") },
    )
}

/** The board and the count of discs. Discs that change hands turn over, the nearest first. */
@SuppressLint("ViewConstructor")
class ReversiBoard(private val k: Kit, private val host: Host) : View(k.context) {
    interface Host { val game: Reversi; val crosses: Boolean; fun tapped(square: Int) }
    private val game get() = host.game
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val side get() = width > height
    private val cell get() = min(if (side) (width - k.dp(200)) / 8 else (width - k.dp(20)) / 8, (height - k.dp(if (side) 20 else 84)) / 8).coerceAtLeast(1).toFloat()
    private val left get() = (width - 8 * cell) / 2
    private val top get() = if (side) (height - 8 * cell) / 2 else (height - 8 * cell) / 2 + k.dp(28)
    /** The middle of a square. */
    fun middle(square: Int) = left + (square % 8 + .5f) * cell to top + (square / 8 + .5f) * cell
    private fun square(x: Float, y: Float): Int {
        val c = Math.floor(((x - left) / cell).toDouble()).toInt(); val r = Math.floor(((y - top) / cell).toDouble()).toInt()
        return if (c in 0..7 && r in 0..7) r * 8 + c else -1
    }

    private var turning = 0L
    private var last = -1
    private var began = 0L
    var restsAt = 0L; private set
    val moving get() = SystemClock.uptimeMillis() < restsAt
    private fun starts(s: Int) = began + 120 + 70L * max(abs(s % 8 - last % 8), abs(s / 8 - last / 8))

    /** A disc was put on [square], and those in [turned] changed hands. */
    fun changed(turned: Long, square: Int) {
        turning = turned; last = square
        began = SystemClock.uptimeMillis()
        restsAt = if (turned == 0L) began else (0..63).filter { turned and Reversi.at(it) != 0L }.maxOf(::starts) + TURN
        idea = -1
        invalidate()
    }

    private var idea = -1
    private var ideaAt = 0L
    fun suggest(square: Int) { idea = square; ideaAt = SystemClock.uptimeMillis(); invalidate() }

    private var finger = -1
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val at = square(e.x, e.y)
        finger = when (e.actionMasked) { MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> at; else -> -1 }
        if (e.actionMasked == MotionEvent.ACTION_UP && at >= 0) host.tapped(at)
        invalidate()
        return true
    }

    private fun Canvas.disc(x: Float, y: Float, r: Float, red: Boolean, flat: Float = 1f) {
        val w = r * flat
        paint.color = Color.BLACK; drawOval(x - w - k.line, y - r - k.line, x + w + k.line, y + r + k.line, paint)
        paint.color = if (red) 0xFFB00000.toInt() else 0xFF0000A0.toInt(); drawOval(x - w, y - r, x + w, y + r, paint)
        paint.color = if (red) 0xFFFF0000.toInt() else 0xFF2040FF.toInt(); drawOval(x - w, y - r, x + w * .86f, y + r * .86f, paint)
        paint.color = 0x99FFFFFF.toInt(); drawOval(x - w * .55f, y - r * .6f, x - w * .1f, y - r * .25f, paint)
    }
    private fun Canvas.cross(x: Float, y: Float, bold: Boolean) {
        val r = cell * if (bold) .32f else .16f
        paint.color = if (bold) Color.BLACK else 0xFF606060.toInt()
        paint.strokeWidth = k.line * if (bold) 2.5f else 1.5f
        drawLine(x - r, y, x + r, y, paint); drawLine(x, y - r, x, y + r, paint)
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(Stage.GREEN)
        val g = game
        val now = SystemClock.uptimeMillis()
        val size = 8 * cell
        // The board has some thickness.
        val deep = k.dp(5).toFloat(); val edge = k.dp(2).toFloat()
        paint.color = 0xFF003000.toInt(); c.drawRect(left - edge + deep, top - edge + deep, left + size + edge + deep, top + size + edge + deep, paint)
        paint.color = Color.BLACK; c.drawRect(left - edge, top - edge, left + size + edge, top + size + edge, paint)
        for (s in 0..63) {
            val l = left + s % 8 * cell; val t = top + s / 8 * cell
            paint.color = if (s == last && !moving) 0xFFE8E8C0.toInt() else 0xFFC0C0C0.toInt()
            c.drawRect(l + k.line / 2f, t + k.line / 2f, l + cell - k.line / 2f, t + cell - k.line / 2f, paint)
        }
        val r = cell * .4f
        val showing = host.crosses && g.redTurn && !moving
        for (s in 0..63) {
            val (x, y) = middle(s)
            val bit = Reversi.at(s)
            val red = g.red and bit != 0L
            if (red || g.blue and bit != 0L) {
                if (turning and bit != 0L && now < starts(s) + TURN) {
                    val part = ((now - starts(s)).toFloat() / TURN).coerceIn(0f, 1f)
                    c.disc(x, y, r, if (part < .5f) !red else red, max(.06f, abs(cos(part * Math.PI)).toFloat()))
                } else c.disc(x, y, r, red)
            } else if (s == idea && (now - ideaAt) % 500 < 300) c.disc(x, y, r, true)
            else if (g.can(s) && g.redTurn && s == finger) c.cross(x, y, true)
            else if (showing && g.can(s)) c.cross(x, y, false)
        }
        count(c, true, g.reds, if (g.redTurn && !g.over) 1 else 0)
        count(c, false, g.blues, if (!g.redTurn && !g.over) 1 else 0)
        if (idea >= 0 && now - ideaAt > 1800) idea = -1
        if (moving || idea >= 0) postInvalidateOnAnimation()
        else if (turning != 0L) { turning = 0; postInvalidateOnAnimation() }
    }
    /** How many discs a side has, with a frame round the side whose turn it is. */
    private fun count(c: Canvas, red: Boolean, n: Int, turn: Int) {
        val w = k.dp(if (side) 84 else 128).toFloat(); val h = k.dp(if (side) 96 else 46).toFloat()
        val x = if (side) (if (red) (left - w) / 2 else width - (left + w) / 2) else if (red) left else left + 8 * cell - w
        val y = if (side) (height - h) / 2 else top - h - k.dp(12)
        val box = RectF(x, y, x + w, y + h)
        paint.color = 0xFF005000.toInt(); c.drawRect(box, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = k.line * (1f + 2 * turn); paint.color = if (turn > 0) 0xFFFFFF00.toInt() else 0xFF40A040.toInt(); c.drawRect(box, paint)
        paint.style = Paint.Style.FILL
        val r = k.dp(14).toFloat()
        c.disc(if (side) box.centerX() else x + k.dp(24), if (side) y + k.dp(26) else box.centerY(), r, red)
        paint.color = Color.WHITE; paint.typeface = android.graphics.Typeface.DEFAULT_BOLD
        paint.textSize = k.dp(22).toFloat(); paint.textAlign = Paint.Align.CENTER
        c.drawText("$n", if (side) box.centerX() else x + k.dp(62), if (side) y + k.dp(66) else box.centerY() + k.dp(8), paint)
        paint.textSize = k.dp(13).toFloat()
        c.drawText(if (red) "You" else "Blue", if (side) box.centerX() else x + k.dp(102), if (side) y + k.dp(86) else box.centerY() + k.dp(5), paint)
    }

    private companion object { const val TURN = 260L }
}
