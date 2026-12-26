package io.github.ejl191.mines

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** JezzBall, from the fourth Windows Entertainment Pack. Swipe where a wall should go. */
class JezzActivity : TableActivity(R.string.jezzball, "jezzball"), JezzView.Host {
    override lateinit var game: JezzBall
    internal lateinit var room: JezzView
    private lateinit var turn: TextView
    private lateinit var hold: TextView
    /** The game waits to be started, by a tap, whenever the player may not be ready. */
    private var waiting = true
    override val running get() = free && !waiting && game.state == JezzBall.State.PLAY
    override val message get() = when {
        !waiting || game.state != JezzBall.State.PLAY -> null
        begun -> "Paused\nTap to go on"
        else -> "Level ${game.level}\nTap to start"
    }
    private var begun
        get() = p.getBoolean("begun", false)
        set(v) = put { putBoolean("begun", v) }
    /** Which way a tapped wall goes. */
    override val upright get() = p.getBoolean("upright", true)
    private val sound = Sound { p.getBoolean("sound", false) }
    private val shakes get() = p.getBoolean("vibrate", true)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        game = JezzBall.load(p.getString("game", null)) ?: JezzBall.begin()
        room = JezzView(k, this).apply { contentDescription = "JezzBall room" }
        hold = footButton("Pause") { pause() }
        turn = footButton("") { put { putBoolean("upright", !upright) }; refresh() }
        turn.minWidth = k.dp(150)
        open(room, Bar("Game", gameMenu), Bar("Phone", phoneMenu), Bar("Help", helpMenu))
        refresh()
    }
    override fun onDestroy() { sound.release(); super.onDestroy() }
    override fun save() = put { putString("game", game.save()) }
    override fun syncClock() {
        if (!awake) waiting = true
        if (::room.isInitialized) { refresh(); room.wake() }
        // A level that ended just as the player left is still to be dealt with.
        if (free && game.state != JezzBall.State.PLAY && !telling) ended()
    }
    private fun refresh() {
        hold.text = if (waiting) "Go on" else "Pause"
        turn.text = if (upright) "Walls: up, down" else "Walls: across"
        room.invalidate()
    }
    private fun pause() { if (game.state != JezzBall.State.PLAY) return; waiting = !waiting; if (!waiting) begun = true; refresh(); room.wake(); if (waiting) save() }
    override fun touched() = if (waiting) { pause(); true } else false

    private fun begin(g: JezzBall) {
        game = g; waiting = true; begun = false
        room.fresh()
        refresh(); save()
    }

    override fun heard(all: List<JezzBall.Event>) {
        for (e in all) when (e) {
            JezzBall.Event.ANCHORED, JezzBall.Event.CLEARED -> { sound.tick(); buzz(shakes, 0, 15) }
            JezzBall.Event.HIT -> { sound.lose(); buzz(shakes, 0, 90) }
            JezzBall.Event.PASSED -> { sound.win(); save(); later.postDelayed({ if (free) ended() }, 500) }
            JezzBall.Event.OVER -> { save(); later.postDelayed({ if (free) ended() }, 700) }
        }
    }
    private var telling = false
    private fun ended() {
        val g = game
        if (telling || g.state == JezzBall.State.PLAY) return
        telling = true
        if (g.state == JezzBall.State.PASSED) tell("Level ${g.level}", "You shut off ${g.cleared}% of the room." +
            (if (g.bonus > 0) "\n\nBonus for going over 80%: ${g.bonus}" else "") + "\nScore: ${g.score}\n\nNext: ${min(g.level + 2, JezzBall.MOST)} atoms.") { telling = false; begin(g.next()) }
        else over(if (g.seconds == 0) "You ran out of time." else "You have no lives left.")
    }
    /** The game has ended, or been given up. */
    private fun over(why: String) {
        val g = game
        telling = true
        fun again() { telling = false; begin(JezzBall.begin()) }
        val place = best().count { it.score >= g.score }
        val text = "$why\n\nYou reached level ${g.level} and scored ${g.score}."
        if (g.score > 0 && place < PLACES) askName("Game over", "$text That is one of the best $PLACES. Please type your name.") { name ->
            setBest((best().take(place) + Best(g.score, g.level, name) + best().drop(place)).take(PLACES))
            again()
            showScores()
        } else tell("Game over", text) { again() }
    }

    private class Best(val score: Int, val level: Int, val name: String)
    private fun best() = (0 until PLACES).mapNotNull { n -> p.getInt("best.$n", 0).takeIf { it > 0 }?.let { Best(it, p.getInt("best.$n.level", 1), p.getString("best.$n.name", null) ?: "") } }
    private fun setBest(all: List<Best>) = put {
        for (n in 0 until PLACES) {
            val b = all.getOrNull(n)
            if (b == null) { remove("best.$n"); remove("best.$n.level"); remove("best.$n.name") }
            else { putInt("best.$n", b.score); putInt("best.$n.level", b.level); putString("best.$n.name", b.name) }
        }
    }
    private fun showScores() = showBest("High scores", {
        listOf(listOf("", "", "Level", "Score")) + best().mapIndexed { n, b -> listOf("${n + 1}", b.name, "${b.level}", "${b.score}") }.ifEmpty { listOf(listOf("", "Nobody yet", "", "")) }
    }) { setBest(emptyList()) }

    private val gameMenu = listOf(
        Item("New") {
            if (!begun && game.level == 1) begin(JezzBall.begin())
            else ask("JezzBall", "Do you want to give up this game?") { over("You gave up.") }
        },
        Item("Pause", { waiting && begun }) { pause() }, null,
        Item("High Scores...") { showScores() },
        Item("Sound", { p.getBoolean("sound", false) }) { put { putBoolean("sound", !p.getBoolean("sound", false)) }; sound.tick() }, null,
        Item("Exit") { finish() },
    )
    private val phoneMenu = listOf(Item("Vibrate", { shakes }) { put { putBoolean("vibrate", !shakes) }; buzz(shakes, 0, 25) })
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

    private companion object { const val PLACES = 5 }
}

/** The room, with what matters most written over it. On a phone lying down the room lies down too. */
@SuppressLint("ViewConstructor")
class JezzView(private val k: Kit, private val host: Host) : View(k.context) {
    interface Host {
        val game: JezzBall; val running: Boolean; val upright: Boolean
        /** What to show over a room that is standing still. */
        val message: String?
        /** The room was touched; true if that was all the touch was for. */
        fun touched(): Boolean
        fun heard(all: List<JezzBall.Event>)
    }
    private val game get() = host.game
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val side get() = width > height
    private val across get() = if (side) JezzBall.H else JezzBall.W
    private val down get() = if (side) JezzBall.W else JezzBall.H
    private val cell get() = min((width - k.dp(if (side) 216 else 12)) / across, (height - k.dp(if (side) 12 else 64)) / down).coerceAtLeast(1)
    private val roomX get() = (width - cell * across) / 2
    private val roomY get() = if (side) (height - cell * down) / 2 else (height - cell * down + k.dp(52)) / 2

    /** A place in the room, as it is on the screen. */
    fun point(x: Double, y: Double) = if (side) (roomX + y * cell).toFloat() to (roomY + x * cell).toFloat() else (roomX + x * cell).toFloat() to (roomY + y * cell).toFloat()

    /* ---------- Time ---------- */

    private var last = 0L
    private var owed = 0.0
    fun wake() { last = SystemClock.uptimeMillis(); owed = 0.0; invalidate() }
    fun fresh() { picture = null; sparks.clear(); wake() }
    private fun advance() {
        val now = SystemClock.uptimeMillis()
        // After a hiccup the atoms go on from where they were, instead of jumping.
        owed += min(now - last, 60) / 1000.0
        last = now
        while (owed >= JezzBall.TICK && host.running) {
            owed -= JezzBall.TICK
            val was = game.halves
            val heard = game.tick()
            if (heard.isEmpty()) continue
            for (h in was) if (h !in game.halves && h.cells.any { !game.solid[it] }) for (c in h.cells) sparks += Spark(c, h.red, now)
            host.heard(heard.toList())
        }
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
        if (host.running) advance()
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
        written(c)
        host.message?.let { message(c, it) }
        if (host.running || sparks.isNotEmpty()) postInvalidateOnAnimation()
    }

    private fun written(c: Canvas) {
        val g = game
        val all = listOf("Lives" to "${g.lives}", "Cleared" to "${g.cleared}%", "Time" to clock(g.seconds), "Score" to "${g.score}")
        paint.typeface = Typeface.DEFAULT_BOLD; paint.textAlign = Paint.Align.CENTER
        all.forEachIndexed { n, (what, much) ->
            // In a line above the room, or two on each side of it.
            val x = if (side) (if (n < 2) roomX / 2f else (width + roomX + cell * across) / 2f) else roomX + cell * across * (n + .5f) / 4
            val y = if (side) height * (if (n % 2 == 0) .3f else .7f) else (roomY - k.dp(30)).toFloat()
            paint.color = 0xFFE0E0E0.toInt(); paint.textSize = k.dp(13).toFloat(); c.drawText(what, x, y, paint)
            paint.color = if ((n == 0 && g.lives == 1) || (n == 2 && g.seconds <= 10)) 0xFFFFFF00.toInt() else Color.WHITE
            paint.textSize = k.dp(20).toFloat(); c.drawText(much, x, y + k.dp(21), paint)
        }
    }
    private fun message(c: Canvas, s: String) {
        val lines = s.split('\n')
        val x = roomX + cell * across / 2f; val y = roomY + cell * down / 2f
        val w = min(k.dp(230).toFloat(), cell * across - 2f * k.dp(8)); val h = k.dp(92).toFloat()
        paint.color = Color.BLACK; c.drawRect(x - w / 2 - k.line, y - h / 2 - k.line, x + w / 2 + k.line, y + h / 2 + k.line, paint)
        paint.color = 0xFF000080.toInt(); c.drawRect(x - w / 2, y - h / 2, x + w / 2, y + h / 2, paint)
        paint.color = Color.WHITE; paint.textAlign = Paint.Align.CENTER; paint.typeface = Typeface.DEFAULT_BOLD
        paint.textSize = k.dp(24).toFloat(); c.drawText(lines[0], x, y - k.dp(6), paint)
        paint.textSize = k.dp(16).toFloat(); c.drawText(lines[1], x, y + k.dp(24), paint)
    }

    private companion object { const val RED = 0xFFE00000.toInt(); const val BLUE = 0xFF0000E0.toInt() }
}
