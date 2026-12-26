package io.github.ejl191.mines

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Bundle
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.TextView
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** InkBall, which came with Windows Vista. Lines drawn with a finger turn the balls. */
class InkActivity : LiveActivity(R.string.inkball, "inkball"), InkView.Host {
    override lateinit var game: InkBall
    override lateinit var scene: InkView
    private lateinit var status: TextView
    override val going get() = game.state == InkBall.State.PLAY
    override val title get() = game.room.name
    private var skill
        get() = p.getInt("skill", 0).coerceIn(InkBall.SKILLS.indices)
        set(v) = put { putInt("skill", v) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        game = InkBall.load(p.getString("game", null)) ?: InkBall.begin(skill)
        scene = InkView(k, this).apply { contentDescription = "InkBall board" }
        holdButton()
        status = footText()
        open(scene, Bar("Game", gameMenu), Bar("Difficulty", InkBall.SKILLS.mapIndexed { n, s -> Item(s, { skill == n }) { choose(n) } }), Bar("Phone", listOf(shakeItem)), Bar("Help", helpMenu))
        ready = true
        refresh()
    }
    override fun save() = put { putString("game", game.save()) }
    override fun refresh() { status.text = "${game.board + 1}. ${game.room.name}"; super.refresh() }
    private fun begin(g: InkBall) { game = g; begin() }
    private fun choose(n: Int) {
        if (!begun && game.score == 0) { skill = n; begin(InkBall.begin(n)) }
        else ask("InkBall", "Do you want to give up this game and start a new one? Difficulty: ${InkBall.SKILLS[n]}.") { over("You gave up.") { skill = n } }
    }

    override fun heard(all: List<InkBall.Event>) {
        for (e in all) when (e) {
            InkBall.Event.BOUNCE, InkBall.Event.BALL -> Unit
            InkBall.Event.INK, InkBall.Event.PAINT, InkBall.Event.BREAK -> sound.tick()
            InkBall.Event.HOLE -> { sound.tick(); buzz(shakes, 0, 20) }
            InkBall.Event.WRONG -> buzz(shakes, 0, 90)
            InkBall.Event.PASSED -> { sound.win(); endSoon(600) }
            InkBall.Event.OVER -> { sound.lose(); endSoon(900) }
        }
    }
    override fun placed() { sound.tick(); buzz(shakes, 0, 20); refresh() }
    override fun ended() {
        val g = game
        if (g.state == InkBall.State.PASSED) tell(g.room.name, "Every ball is home!\n\nBonus for time left: ${g.bonus}\nScore: ${g.score}") { begin(g.next()) }
        else over(if (g.seconds == 0) "You ran out of time." else "A ball went into a hole of the wrong colour.")
    }
    private fun over(why: String, first: () -> Unit = {}) = over(why, game.score, game.board + 1) { first(); begin(InkBall.begin(skill)) }

    private val gameMenu = listOf(
        Item("New") {
            if (!begun && game.score == 0) begin(InkBall.begin(skill))
            else ask("InkBall", "Do you want to give up this game?") { over("You gave up.") }
        },
        pauseItem, null, scoresItem, soundItem, null,
        Item("Exit") { finish() },
    )
    private val helpMenu = listOf(
        Item("How to play") {
            guide("Get every ball into a hole of its own colour before the time runs out.",
                "Draw" to "Draw a line with your finger. A ball that hits it bounces off, and the line is gone.",
                "Wrong hole" to "If a ball goes into a hole of another colour, the game is over.",
                "Grey" to "Grey balls may go into any hole, and any ball may go into a grey hole. Neither scores.",
                "Walls" to "A coloured wall paints the balls that hit it.",
                "Bricks" to "They break when a ball hits them, and then they're yours. To put one somewhere, hold your finger still on an empty square.",
                "Points" to "Red 200, blue 400, green 800, gold 1600. Each second left is worth 10, and so is each brick.",
                end = "Holes pull in balls that pass close by. A short line right beside a ball works better than a long one far away.")
        }, null,
        Item("About InkBall...") { about("InkBall", Program.INKBALL, "A phone-sized tribute to the InkBall that came with Windows Vista, with boards of its own. Unofficial, and not connected with Microsoft.") },
    )
}

@SuppressLint("ViewConstructor")
class InkView(k: Kit, private val host: Host) : LiveScene(k, host, InkBall.TICK) {
    interface Host : LiveScene.Host { val game: InkBall; fun heard(all: List<InkBall.Event>); fun placed() }
    private val game get() = host.game
    private val n = InkBall.N
    private val cell get() = (if (side) min((height - k.dp(8)) / n, (width - k.dp(200)) / n) else min((width - k.dp(6)) / n, (height - k.dp(62)) / n)).coerceIn(1, k.dp(44))
    private val size get() = cell * n
    private val roomX get() = (width - size) / 2
    private val roomY get() = if (side) (height - size) / 2 else (height - size + k.dp(50)) / 2
    /** A place in the room, as it is on the screen. */
    fun point(x: Double, y: Double) = (roomX + x * cell).toFloat() to (roomY + y * cell).toFloat()

    override fun fresh() { line = null; picture = null; super.fresh() }
    override fun step() { val heard = game.tick(); if (heard.isNotEmpty()) host.heard(heard.toList()) }

    /* ---------- Touch ---------- */

    private val slop = ViewConfiguration.get(context).scaledTouchSlop * .6f
    private var line: InkBall.Ink? = null
    private var downX = 0f; private var downY = 0f
    private var pressed = false
    private fun place(v: Float, from: Int) = ((v - from) / cell).toDouble().coerceIn(.05, n - .05)
    private val hold = Runnable {
        if (pressed && line == null && host.running && game.put(place(downX, roomX).toInt(), place(downY, roomY).toInt())) { pressed = false; host.placed(); invalidate() }
    }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val near = k.dp(24)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; line = null
                pressed = host.running && e.x > roomX - near && e.x < roomX + size + near && e.y > roomY - near && e.y < roomY + size + near
                if (pressed && game.blocks > 0) postDelayed(hold, 450)
            }
            MotionEvent.ACTION_MOVE -> if (pressed && host.running) {
                if (line == null && hypot(e.x - downX, e.y - downY) > slop) { removeCallbacks(hold); line = game.draw(place(downX, roomX), place(downY, roomY)) }
                line?.let { l ->
                    var on = true
                    for (h in 0 until e.historySize) on = on && game.go(l, place(e.getHistoricalX(h), roomX), place(e.getHistoricalY(h), roomY))
                    // Once a ball has hit it, the finger has to come up before drawing another.
                    if (!on || !game.go(l, place(e.x, roomX), place(e.y, roomY))) { pressed = false; line = null }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(hold)
                line?.let(game::lift); line = null; pressed = false
                if (e.actionMasked == MotionEvent.ACTION_UP && !host.running && hypot(e.x - downX, e.y - downY) < slop * 4) host.touched()
            }
        }
        invalidate()
        return true
    }

    /* ---------- Drawing ---------- */

    private var picture: Bitmap? = null
    private var drawn = -1
    private fun picture(): Bitmap {
        picture?.takeIf { drawn == game.changes && it.width == size }?.let { return it }
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); val s = cell.toFloat(); val e = max(1f, s * .1f)
        paint.style = Paint.Style.FILL
        for (y in 0 until n) for (x in 0 until n) {
            val l = x * s; val t = y * s
            c.fill(l, t, l + s, t + s, if ((x + y) % 2 == 0) 0xFFF4EAD0.toInt() else 0xFFEFE3C4.toInt())
        }
        for (y in 0 until n) for (x in 0 until n) {
            val l = x * s; val t = y * s
            when (val what = game.tile(x, y)) {
                '#' -> c.raised(l, t, l + s, t + s, e, 0xFF8890A0.toInt(), 0xFFC8D0E0.toInt(), 0xFF485060.toInt())
                in 'A'..'D' -> COLOURS[what - 'A' + 1].let { col -> c.raised(l, t, l + s, t + s, e * 1.6f, col, 0xFFFFFFFF.toInt(), 0xFF303030.toInt()) }
                'x' -> {
                    c.fill(l, t, l + s, t + s, 0xFF602010.toInt())
                    val g = max(1f, s * .06f); val h = s / 3
                    for (r in 0..2) { val shift = if (r % 2 == 0) .5f else .25f; c.fill(l + g, t + r * h + g / 2, l + s * shift - g / 2, t + (r + 1) * h - g / 2, 0xFFC86040.toInt()); c.fill(l + s * shift + g / 2, t + r * h + g / 2, l + s - g, t + (r + 1) * h - g / 2, 0xFFD87050.toInt()) }
                }
                's' -> { paint.color = 0xFF909090.toInt(); c.drawCircle(l + s / 2, t + s / 2, s * .48f, paint); paint.color = 0xFF505050.toInt(); c.drawCircle(l + s / 2, t + s / 2, s * .38f, paint); for (a in 1..3) c.fill(l + s * (.12f + a * .19f - .04f), t + s * .2f, l + s * (.12f + a * .19f + .04f), t + s * .8f, 0xFF909090.toInt()) }
            }
        }
        for ((x, y, colour) in game.holes) {
            val px = (x * s).toFloat(); val py = (y * s).toFloat()
            paint.color = 0xFF303030.toInt(); c.drawCircle(px, py, s * .98f, paint)
            paint.color = COLOURS[colour]; c.drawCircle(px, py, s * .94f, paint)
            paint.color = 0xFF303030.toInt(); c.drawCircle(px, py, s * .64f, paint)
            paint.color = Color.BLACK; c.drawCircle(px, py + s * .04f, s * .56f, paint)
        }
        picture = b; drawn = game.changes
        return b
    }
    private fun Canvas.ball(x: Float, y: Float, r: Float, colour: Int) {
        paint.style = Paint.Style.FILL
        paint.color = Color.BLACK; drawCircle(x, y, r, paint)
        paint.color = COLOURS[colour]; drawCircle(x, y, r - max(1f, r * .1f), paint)
        paint.color = 0xB0FFFFFF.toInt(); drawCircle(x - r * .32f, y - r * .35f, r * .24f, paint)
    }
    private val path = Path()
    override fun onDraw(c: Canvas) {
        advance()
        val g = game
        c.drawColor(0xFF485878.toInt())
        c.fill((roomX - k.line).toFloat(), (roomY - k.line).toFloat(), (roomX + size + k.line).toFloat(), (roomY + size + k.line).toFloat(), Color.BLACK)
        c.drawBitmap(picture(), roomX.toFloat(), roomY.toFloat(), null)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = cell * 2 * InkBall.THICK.toFloat(); paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND; paint.color = 0xFF101040.toInt()
        for (l in g.ink) {
            path.rewind()
            for (i in 0 until l.points.size / 2) point(l.points[2 * i], l.points[2 * i + 1]).let { (x, y) -> if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
            if (l.points.size > 2) c.drawPath(path, paint)
        }
        paint.strokeCap = Paint.Cap.BUTT; paint.strokeJoin = Paint.Join.MITER; paint.style = Paint.Style.FILL
        for (b in g.balls) point(b.x, b.y).let { (x, y) -> c.ball(x, y, cell * InkBall.SIZE.toFloat(), b.colour) }
        val places = c.numbers(listOf("Time" to clock(g.seconds), "To come" to if (g.waiting.isEmpty()) "None" else "", "Bricks" to "${g.blocks}", "Score" to "${g.score}"), roomX.toFloat(), (roomX + size).toFloat(), (roomY - k.dp(46)).toFloat(), if (g.seconds <= 15) 0 else -1)
        places[1].let { (x, y) ->
            val many = g.waiting.size; val apart = min(k.dp(15).toFloat(), (if (side) roomX - k.dp(8) else size / 4 - k.dp(4)).toFloat() / max(1, many))
            g.waiting.forEachIndexed { i, col -> c.ball(x + (i - (many - 1) / 2f) * apart, y - k.dp(7), min(k.dp(8).toFloat(), apart * .62f), col) }
        }
        // Below the room if there is space, so that it can be looked at first.
        val below = height - roomY - size
        c.message(roomX + size / 2f, if (below > k.dp(104)) roomY + size + below / 2f else roomY + size / 2f, size.toFloat())
        if (host.running) postInvalidateOnAnimation()
    }
    companion object {
        /** Grey, red, blue, green and gold. */
        val COLOURS = intArrayOf(0xFFA8A8A8.toInt(), 0xFFE02828.toInt(), 0xFF2848D8.toInt(), 0xFF20A848.toInt(), 0xFFFFC818.toInt())
    }
}
