package io.github.ejl191.mines

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Tic Tac Drop, from the fourth Windows Entertainment Pack. */
class DropActivity : TableActivity(R.string.tictacdrop, "tictacdrop"), DropView.Host {
    override lateinit var game: TicTacDrop
    internal lateinit var board: DropView
    private lateinit var undo: TextView
    private lateinit var status: TextView
    private var thinking = false

    private var skill
        get() = p.getInt("skill", 0).coerceIn(0, 2)
        set(v) = put { putInt("skill", v) }
    /** The easiest skill used in this game, which is the one a win counts for. */
    private val easiest get() = min(skill, p.getInt("easiest", skill))
    /** Whether two people are playing, and which of the balls are the player's if not. */
    override val both get() = p.getBoolean("both", false)
    override val mine get() = p.getInt("mine", 1)
    override val yours get() = !game.over && (both || game.turn == mine) && !thinking

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        game = TicTacDrop.load(p.getString("game", null)) ?: TicTacDrop(TicTacDrop.Shape.RECTANGLE, 6, 7, 4)
        board = DropView(k, this).apply { contentDescription = "Tic Tac Drop board" }
        footButton("New") { fresh() }
        undo = footButton("Undo") { undo() }
        status = footText().apply { maxLines = 2; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        open(board, Bar("Game", gameMenu), Bar("Skill", TicTacDrop.SKILLS.mapIndexed { n, s -> Item(s, { skill == n && !both }, { !both }) { choose(n) } }), Bar("Options", optionsMenu), Bar("Help", helpMenu))
        refresh()
    }
    override fun save() = put { putString("game", game.save()) }
    private fun choose(s: Int) = put { putInt("skill", s); putInt("easiest", if (game.started) min(easiest, s) else s) }

    private fun fresh(g: TicTacDrop = game.fresh()) {
        if (game.started && !game.over && !both && !game.counted) record(false, "$easiest")
        start(g)
    }
    private fun start(g: TicTacDrop) {
        val first = when (p.getInt("first", 0)) { 0 -> 1; 1 -> 2; else -> 3 - mine }
        game = g
        put { putInt("mine", first); putInt("easiest", skill) }
        board.fresh(); refresh(); save(); syncClock()
    }

    private val next = Runnable { step() }
    override fun syncClock() { later.removeCallbacks(next); if (free) later.postDelayed(next, max(0, board.restsAt - SystemClock.uptimeMillis()) + 300) }
    private fun step() {
        if (!free || thinking) return
        val g = game
        if (g.over) { finished(); return }
        if (both || g.turn == mine) { refresh(); return }
        thinking = true
        refresh()
        val at = g.save(); val s = skill
        aside({ TicTacDrop.load(at)!!.best(s) }) { best ->
            thinking = false
            if (game === g && g.save() == at && free) best.getOrNull()?.let(::play) else syncClock()
        }
    }
    private fun play(column: Int) {
        val at = game.play(column)
        if (at < 0) return
        board.dropped(at)
        refresh(); save(); syncClock()
    }
    override fun tapped(column: Int) { if (yours && !board.moving) play(column) }
    private val canUndo get() = !game.over && !thinking && game.moves.size > (if (!both && mine == 2) 1 else 0)
    private fun undo() {
        if (!canUndo) return
        game.undo()
        // The phone's ball goes back too.
        if (!both && game.turn != mine && game.started) game.undo()
        board.fresh(); refresh(); save(); syncClock()
    }
    private fun name(who: Int) = if (both) (if (who == 1) "Red" else "Yellow") else if (who == mine) "You" else "The phone"
    private fun refresh() {
        val g = game
        undo.isEnabled = canUndo
        status.text = when {
            g.winner != 0 -> "${name(g.winner)} won"
            g.over -> "A tie"
            both -> "${name(g.turn)}'s turn"
            g.turn == mine -> "Your turn: ${g.need} in a line wins"
            else -> "The phone's turn"
        }
        board.invalidate()
    }
    private fun finished() {
        refresh()
        val g = game
        if (g.counted) return
        g.counted = true
        if (!both) { val kind = "$easiest"; if (g.winner == 0) put { add("draws", kind) } else record(g.winner == mine, kind) }
        save()
        later.postDelayed({
            if (game === g && free) ask("Tic Tac Drop", (if (g.winner == 0) "The board is full, so it's a tie." else "${name(g.winner)} won, with ${g.need} in a line.") + "\n\nPlay another game?") { fresh() }
        }, 700)
    }

    /** A number with buttons to make it smaller and larger. */
    private fun stepper(label: String, range: IntRange, now: Int, change: (Int) -> Unit) = k.row().apply {
        gravity = Gravity.CENTER_VERTICAL; isBaselineAligned = false
        var n = now
        val shown = k.text("$n", 17f, scaled = true).apply { gravity = Gravity.CENTER }
        fun by(d: Int) { if (n + d in range) { n += d; shown.text = "$n"; change(n) } }
        addView(k.text(label, 15f, scaled = true), LinearLayout.LayoutParams(0, WRAP, 1f))
        addView(k.button("−", 18f, "Fewer: $label") { by(-1) }, k.dp(48), k.dp(44)); addView(shown, k.dp(48), WRAP); addView(k.button("+", 18f, "More: $label") { by(1) }, k.dp(48), k.dp(44))
        setPadding(0, k.dp(3), 0, k.dp(3))
    }
    private fun grid() {
        var shape = game.shape; var rows = game.rows; var columns = game.columns; var need = game.need
        val body = k.column(
            pick("Shape", TicTacDrop.Shape.entries.map { it.label to it }, shape) { shape = it },
            stepper("Rows", TicTacDrop.SIZES, rows) { rows = it }, stepper("Columns", TicTacDrop.SIZES, columns) { columns = it }, stepper("How many in a line wins", 3..5, need) { need = it },
        )
        for (n in 0 until body.childCount) body.getChildAt(n).layoutParams = LinearLayout.LayoutParams(MATCH, WRAP)
        val good = k.button("OK") {}
        show("Grid", body, good to {
            val g = TicTacDrop(shape, rows, columns, need)
            if (g.possible) { if (g.shape != game.shape || rows != game.rows || columns != game.columns || need != game.need) fresh(g) } else tell("Grid", "$need in a line won't fit on that grid. Make it bigger, or ask for fewer.")
            g.possible
        }, cancel())
    }
    private fun players() {
        val was = both; var two = was; var first = p.getInt("first", 0)
        show("Players", k.column(
            pick("Play against", listOf("The phone" to false, "Someone beside you" to true), two) { two = it },
            pick("Who goes first against the phone", listOf("You" to 0, "The phone" to 1, "Take turns" to 2), first) { first = it },
        ), ok {
            val new = two != was || first != p.getInt("first", 0)
            if (new) { if (game.started && !game.over && !was && !game.counted) record(false, "$easiest"); put { putBoolean("both", two); putInt("first", first) }; start(game.fresh()) }
        }, cancel())
    }

    private val gameMenu = listOf(
        Item("New") { fresh() }, Item("Undo", can = { canUndo }) { undo() }, null,
        Item("Statistics...") { showStatistics(listOf(wins, losses, line("Ties", "draws"), rate) + streaks, TicTacDrop.SKILLS.indices.map { "$it" to TicTacDrop.SKILLS[it] }, "$GIVEN_UP Only games against the phone count, for the easiest skill you used.") }, null,
        Item("Exit") { finish() },
    )
    private val optionsMenu = listOf(Item("Grid...") { grid() }, Item("Players...") { players() })
    private val helpMenu = listOf(
        Item("How to play") {
            guide("Be the first to get enough balls in a straight line: across, down or cornerwise. It takes four, unless you change it.",
                "Tap" to "Drops a ball down that column. You can slide along the columns first, and let go over the one you want.",
                "Skill" to "How well the phone plays.",
                "Options" to "Choose the shape and size of the grid and how many in a line win. You can also play against someone beside you, or let the phone go first.",
                end = "Balls near the middle are part of more lines. Watch for a place where two lines could be finished at once.")
        }, null,
        Item("About Tic Tac Drop...") { about("Tic Tac Drop", Program.TICTACDROP, "A phone-sized tribute to the Tic Tac Drop that came in a Windows Entertainment Pack. Unofficial, and not connected with Microsoft.") },
    )
}

@SuppressLint("ViewConstructor")
class DropView(k: Kit, private val host: Host) : Scene(k) {
    interface Host { val game: TicTacDrop; val both: Boolean; val mine: Int; val yours: Boolean; fun tapped(column: Int) }
    private val game get() = host.game
    private val cell get() = min(min((width - k.dp(20)).toFloat() / game.columns, (height - k.dp(24)) / (game.rows + 1.1f)), k.dp(84).toFloat()).coerceAtLeast(1f)
    private val gridX get() = (width - cell * game.columns) / 2
    private val gridY get() = (height - cell * (game.rows + 1.1f)) / 2 + cell * 1.1f
    fun middle(cellAt: Int) = gridX + (cellAt % game.columns + .5f) * cell to gridY + (cellAt / game.columns + .5f) * cell

    private var falling = -1
    private var began = 0L
    var restsAt = 0L; private set
    val moving get() = SystemClock.uptimeMillis() < restsAt
    private fun time(at: Int) = (sqrt((at / game.columns + 1f) / game.rows) * 420).toLong()
    fun dropped(at: Int) { falling = at; began = SystemClock.uptimeMillis(); restsAt = began + time(at); invalidate() }
    fun fresh() { falling = -1; restsAt = 0; finger = -1; invalidate() }

    private var finger = -1
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = Math.floor(((e.x - gridX) / cell).toDouble()).toInt()
        val at = if (x in 0 until game.columns) x else -1
        finger = when (e.actionMasked) { MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> at; else -> -1 }
        if (e.actionMasked == MotionEvent.ACTION_UP && at >= 0) host.tapped(at)
        invalidate()
        return true
    }

    private fun Canvas.ball(x: Float, y: Float, r: Float, who: Int, faint: Boolean = false) {
        val red = who == 1
        paint.style = Paint.Style.FILL
        paint.color = Color.BLACK; drawCircle(x, y, r, paint)
        paint.color = if (red) 0xFFC00000.toInt() else 0xFFD8A000.toInt(); drawCircle(x, y, r - k.line, paint)
        paint.color = if (red) 0xFFFF3030.toInt() else 0xFFFFE840.toInt(); drawCircle(x - r * .1f, y - r * .1f, r * .74f, paint)
        paint.color = 0xB0FFFFFF.toInt(); drawCircle(x - r * .35f, y - r * .38f, r * .18f, paint)
        if (faint) { paint.color = 0x80008080.toInt(); drawCircle(x, y, r + 1, paint) }
    }
    private val holes = Path()
    override fun onDraw(c: Canvas) {
        c.drawColor(0xFF008080.toInt())
        val g = game; val s = cell; val now = SystemClock.uptimeMillis(); val x0 = gridX; val y0 = gridY; val r = s * .41f
        // The ball about to be dropped.
        if (!g.over && !moving) {
            val col = if (finger >= 0) finger else (g.columns - 1) / 2
            if (host.yours && (finger < 0 || g.can(finger))) c.ball(x0 + (col + .5f) * s, y0 - s * .55f, r, g.turn, finger < 0)
            if (finger >= 0 && host.yours && g.can(finger)) c.fill(x0 + finger * s, y0, x0 + (finger + 1) * s, y0 + g.rows * s, 0x30FFFFFF)
        }
        // Balls fall behind the front of the grid.
        val win = if (moving) null else g.line
        for (n in g.cells.indices) if (g.inside(n)) {
            val (x, y) = middle(n)
            paint.color = 0xFF003838.toInt(); c.drawCircle(x, y, s * .46f, paint)
        }
        for (n in g.cells.indices) if (g.cells[n] != 0) {
            val (x, y) = middle(n)
            val t = if (n == falling && moving) ((now - began).toFloat() / time(n)).coerceIn(0f, 1f) else 1f
            c.ball(x, y0 - s * .55f + (y - y0 + s * .55f) * t * t, r, g.cells[n])
        }
        holes.rewind(); holes.fillType = Path.FillType.EVEN_ODD
        val line = k.line.toFloat()
        for (n in g.cells.indices) if (g.inside(n)) {
            val (x, y) = middle(n)
            holes.addRect(x - s / 2, y - s / 2, x + s / 2, y + s / 2, Path.Direction.CW); holes.addCircle(x, y, s * .43f, Path.Direction.CW)
        }
        paint.style = Paint.Style.FILL; paint.color = 0xFF2850C0.toInt(); c.drawPath(holes, paint)
        for (n in g.cells.indices) if (g.inside(n)) {
            val (x, y) = middle(n); val h = s / 2
            paint.style = Paint.Style.STROKE; paint.strokeWidth = line; paint.color = 0xFF102870.toInt(); c.drawCircle(x, y, s * .43f, paint)
            paint.style = Paint.Style.FILL
            // An edge wherever the grid stops.
            fun gone(m: Int, ok: Boolean) = !ok || !g.inside(m)
            val e = k.dp(3).toFloat(); val col = n % g.columns; val row = n / g.columns
            if (gone(n - g.columns, row > 0)) c.fill(x - h, y - h, x + h, y - h + e, 0xFF80A8FF.toInt()); if (gone(n - 1, col > 0)) c.fill(x - h, y - h, x - h + e, y + h, 0xFF80A8FF.toInt())
            if (gone(n + g.columns, row < g.rows - 1)) c.fill(x - h, y + h - e, x + h, y + h, 0xFF102870.toInt()); if (gone(n + 1, col < g.columns - 1)) c.fill(x + h - e, y - h, x + h, y + h, 0xFF102870.toInt())
        }
        if (win != null) {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = k.dp(4).toFloat(); paint.color = if (now / 300 % 2 == 0L) Color.WHITE else Color.BLACK
            for (n in win) middle(n).let { (x, y) -> c.drawCircle(x, y, r * .8f, paint) }
            paint.style = Paint.Style.FILL
            postInvalidateDelayed(300)
        } else if (falling >= 0 && !moving) { middle(falling).let { (x, y) -> paint.color = Color.WHITE; c.drawCircle(x, y, s * .06f, paint) } }
        if (moving) postInvalidateOnAnimation()
    }
}
