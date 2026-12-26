package io.github.ejl191.mines

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/** JezzBall, from the fourth Windows Entertainment Pack. Swipe where a wall should go. */
class JezzActivity : LiveActivity(R.string.jezzball, "jezzball"), JezzView.Host {
    override lateinit var game: JezzBall
    override lateinit var scene: JezzView
    private lateinit var turn: TextView
    override val going get() = game.state == JezzBall.State.PLAY
    override val title get() = "Level ${game.level}"
    /** Which way a tapped wall goes. */
    override val upright get() = p.getBoolean("upright", true)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        game = JezzBall.load(p.getString("game", null)) ?: JezzBall.begin()
        scene = JezzView(k, this).apply { contentDescription = "JezzBall room" }
        holdButton()
        turn = footButton("") { put { putBoolean("upright", !upright) }; refresh() }
        turn.minWidth = k.dp(150)
        open(scene, Bar("Game", gameMenu), Bar("Phone", listOf(shakeItem)), Bar("Help", helpMenu))
        ready = true
        refresh()
    }
    override fun save() = put { putString("game", game.save()) }
    override fun refresh() { turn.text = if (upright) "Walls: up, down" else "Walls: across"; super.refresh() }
    private fun begin(g: JezzBall) { game = g; begin() }

    override fun heard(all: List<JezzBall.Event>) {
        for (e in all) when (e) {
            JezzBall.Event.ANCHORED, JezzBall.Event.CLEARED -> { sound.tick(); buzz(shakes, 0, 15) }
            JezzBall.Event.HIT -> { sound.lose(); buzz(shakes, 0, 90) }
            JezzBall.Event.PASSED -> { sound.win(); endSoon(500) }
            JezzBall.Event.OVER -> endSoon(700)
        }
    }
    override fun ended() {
        val g = game
        if (g.state == JezzBall.State.PASSED) tell("Level ${g.level}", "You shut off ${g.cleared}% of the room." +
            (if (g.bonus > 0) "\n\nBonus for going over 80%: ${g.bonus}" else "") + "\nScore: ${g.score}\n\nNext: ${min(g.level + 2, JezzBall.MOST)} atoms.") { begin(g.next()) }
        else over(if (g.seconds == 0) "You ran out of time." else "You have no lives left.")
    }
    private fun over(why: String) = over(why, game.score, game.level) { begin(JezzBall.begin()) }

    private val gameMenu = listOf(
        Item("New") {
            if (!begun && game.level == 1) begin(JezzBall.begin())
            else ask("JezzBall", "Do you want to give up this game?") { over("You gave up.") }
        },
        pauseItem, null, scoresItem, soundItem, null,
        Item("Exit") { finish() },
    )
    private val helpMenu = listOf(
        Item("How to play") {
            guide("Build walls to shut the atoms into less and less of the room. Shut off 75% to pass the level.",
                "Swipe" to "Build a wall through the place you touched, up and down or across, whichever way you swipe.",
                "Tap" to "Or tap to build one. The button under the room says which way it goes.",
                "Red and blue" to "A wall grows both ways. If an atom hits one half before it reaches the far side, that half is lost, and so is a life. The other half can still get there.",
                "Shut off" to "Any part of the room with no atom in it is closed.",
                end = "Each level has one more atom, one more life and more time. You get extra points for every percent over 80, and more again over 90.")
        }, null,
        Item("About JezzBall...") { about("JezzBall", Program.JEZZBALL, "A phone-sized tribute to the JezzBall that came in a Windows Entertainment Pack. Unofficial, and not connected with Microsoft.") },
    )
}

/** The room, with what matters most written over it. On a phone lying down the room lies down too. */
@SuppressLint("ViewConstructor")
class JezzView(k: Kit, private val host: Host) : LiveScene(k, host, JezzBall.TICK) {
    interface Host : LiveScene.Host {
        val game: JezzBall; val upright: Boolean
        fun heard(all: List<JezzBall.Event>)
    }
    private val game get() = host.game
    private val across get() = if (side) JezzBall.H else JezzBall.W
    private val down get() = if (side) JezzBall.W else JezzBall.H
    private val cell get() = min((width - k.dp(if (side) 216 else 12)) / across, (height - k.dp(if (side) 12 else 64)) / down).coerceAtLeast(1)
    private val roomX get() = (width - cell * across) / 2
    private val roomY get() = if (side) (height - cell * down) / 2 else (height - cell * down + k.dp(52)) / 2

    /** A place in the room, as it is on the screen. */
    fun point(x: Double, y: Double) = if (side) (roomX + y * cell).toFloat() to (roomY + x * cell).toFloat() else (roomX + x * cell).toFloat() to (roomY + y * cell).toFloat()

    /* ---------- Time ---------- */

    override fun fresh() { picture = null; sparks.clear(); super.fresh() }
    override fun step() {
        val was = game.halves
        val heard = game.tick()
        if (heard.isEmpty()) return
        for (h in was) if (h !in game.halves && h.cells.any { !game.solid[it] }) for (c in h.cells) sparks += Spark(c, h.red, SystemClock.uptimeMillis())
        host.heard(heard.toList())
    }
    /** What is left of a wall that was hit. */
    private class Spark(val cell: Int, val red: Boolean, val from: Long)
    private val sparks = mutableListOf<Spark>()

    /* ---------- Touch ---------- */

    private val slop = ViewConfiguration.get(context).scaledTouchSlop * 1.5f
    private var downX = 0f
    private var downY = 0f
    private var pressed = false
    private fun build(up: Boolean) {
        val a = ((downX - roomX) / cell); val b = ((downY - roomY) / cell)
        // A little outside the room is meant for its edge.
        if (a < -1.5 || b < -1.5 || a > across + 1.5 || b > down + 1.5) return
        val x = a.toInt().coerceIn(0, across - 1); val y = b.toInt().coerceIn(0, down - 1)
        if (side) game.build(y, x, !up) else game.build(x, y, up)
        invalidate()
    }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; pressed = host.running }
            MotionEvent.ACTION_MOVE -> if (pressed && hypot(e.x - downX, e.y - downY) > slop) { pressed = false; build(abs(e.y - downY) > abs(e.x - downX)) }
            MotionEvent.ACTION_UP -> if (pressed) { pressed = false; build(host.upright) } else if (!host.running && hypot(e.x - downX, e.y - downY) < slop * 2) host.touched()
            MotionEvent.ACTION_CANCEL -> pressed = false
        }
        invalidate()
        return true
    }

    /* ---------- Drawing ---------- */

    private var picture: Bitmap? = null
    private var drawn = -1
    /** The room without anything that moves. */
    private fun picture(): Bitmap {
        picture?.takeIf { drawn == game.changes && it.width == cell * across && it.height == cell * down }?.let { return it }
        val b = Bitmap.createBitmap(cell * across, cell * down, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint()
        c.drawColor(Color.BLACK)
        for (y in 0 until down) for (x in 0 until across) {
            if (game.solid[if (side) x * JezzBall.W + y else y * JezzBall.W + x]) continue
            val l = (x * cell).toFloat(); val t = (y * cell).toFloat()
            p.color = 0xFF909090.toInt(); c.drawRect(l, t, l + cell, t + cell, p)
            p.color = Color.WHITE; c.drawRect(l, t, l + cell - k.line, t + cell - k.line, p)
            p.color = 0xFFC8C8C8.toInt(); c.drawRect(l + k.line, t + k.line, l + cell - k.line, t + cell - k.line, p)
        }
        picture = b; drawn = game.changes
        return b
    }

    override fun onDraw(c: Canvas) {
        advance()
        val g = game
        val now = SystemClock.uptimeMillis()
        c.drawColor(0xFF808080.toInt())
        val e = k.dp(2).toFloat()
        paint.color = Color.BLACK; c.drawRect(roomX - e, roomY - e, roomX + cell * across + e, roomY + cell * down + e, paint)
        c.drawBitmap(picture(), roomX.toFloat(), roomY.toFloat(), null)
        fun square(at: Int, inset: Float = 0f) { val (x, y) = point((at % JezzBall.W).toDouble(), (at / JezzBall.W).toDouble()); c.drawRect(x + inset, y + inset, x + cell - inset, y + cell - inset, paint) }
        for (h in g.halves) { paint.color = if (h.red) RED else BLUE; h.cells.forEach { square(it) } }
        sparks.removeAll { now - it.from > 300 }
        for (s in sparks) { paint.color = if (s.red) RED else BLUE; square(s.cell, cell * .5f * (now - s.from) / 300) }
        // Where a wall will go, while the finger is still down.
        if (pressed) {
            paint.color = 0x500000FF; val x = (downX - roomX).toInt().floorDiv(cell); val y = (downY - roomY).toInt().floorDiv(cell)
            if (x in 0 until across && y in 0 until down) {
                if (host.upright) c.drawRect((roomX + x * cell).toFloat(), roomY.toFloat(), (roomX + (x + 1) * cell).toFloat(), (roomY + down * cell).toFloat(), paint)
                else c.drawRect(roomX.toFloat(), (roomY + y * cell).toFloat(), (roomX + across * cell).toFloat(), (roomY + (y + 1) * cell).toFloat(), paint)
            }
        }
        val r = cell * JezzBall.SIZE.toFloat()
        for ((n, a) in g.atoms.withIndex()) {
            val (x, y) = point(a.x, a.y)
            val spin = (g.left * 260 * (if (n % 2 == 0) 1 else -1) + n * 50).toFloat() % 360
            paint.color = Color.BLACK; c.drawCircle(x, y, r, paint)
            val b = RectF(x - r + k.line, y - r + k.line, x + r - k.line, y + r - k.line)
            paint.color = Color.WHITE; c.drawArc(b, spin, 180f, true, paint)
            paint.color = RED; c.drawArc(b, spin + 180, 180f, true, paint)
        }
        val right = roomX + cell * across
        c.numbers(listOf("Lives" to "${g.lives}", "Cleared" to "${g.cleared}%", "Time" to clock(g.seconds), "Score" to "${g.score}"), roomX.toFloat(), right.toFloat(), (roomY - k.dp(44)).toFloat(),
            if (g.lives == 1) 0 else if (g.seconds <= 10) 2 else -1)
        c.message((roomX + right) / 2f, roomY + cell * down / 2f, (cell * across).toFloat())
        if (host.running || sparks.isNotEmpty()) postInvalidateOnAnimation()
    }

    private companion object { const val RED = 0xFFE00000.toInt(); const val BLUE = 0xFF0000E0.toInt() }
}
