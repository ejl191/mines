package io.github.ejl191.mines

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Rodent's Revenge, from the second Windows Entertainment Pack. */
class RodentActivity : LiveActivity(R.string.rodent, "rodent"), RodentView.Host {
    override lateinit var game: Rodent
    override lateinit var scene: RodentView
    private lateinit var status: TextView
    override val going get() = game.state == Rodent.State.PLAY || game.state == Rodent.State.CAUGHT
    override val title get() = "Level ${game.level}"
    private var speed
        get() = Rodent.Speed.entries.find { it.name == p.getString("speed", null) } ?: Rodent.Speed.SLOW
        set(v) = put { putString("speed", v.name) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        game = Rodent.load(p.getString("game", null)) ?: Rodent.begin(1, speed)
        scene = RodentView(k, this).apply { contentDescription = "Room with a mouse, cats and blocks" }
        holdButton()
        status = footText()
        open(scene, Bar("Game", gameMenu), Bar("Speed", Rodent.Speed.entries.map { s -> Item(s.label, { speed == s }) { speed = s; game.speed = s; refresh(); save() } }), Bar("Phone", listOf(shakeItem)), Bar("Help", helpMenu))
        ready = true
        refresh()
    }
    override fun save() = put { putString("game", game.save()) }
    override fun refresh() { status.text = "Level ${game.level}"; super.refresh() }
    private fun begin(g: Rodent) { game = g; begin() }

    override fun heard(all: List<Rodent.Event>) {
        for (e in all) when (e) {
            Rodent.Event.STEP -> Unit
            Rodent.Event.PUSH, Rodent.Event.ATE, Rodent.Event.CATS -> sound.tick()
            Rodent.Event.STUCK -> buzz(shakes, 0, 30)
            Rodent.Event.CAUGHT -> { sound.lose(); buzz(shakes, 0, 90) }
            Rodent.Event.CHEESE -> { if (game.state == Rodent.State.PLAY) sound.tick(); buzz(shakes, 0, 20) }
            Rodent.Event.PASSED -> { sound.win(); endSoon(900) }
            Rodent.Event.OVER -> endSoon(900)
        }
    }
    override fun ended() {
        val g = game
        if (g.state == Rodent.State.PASSED) tell("Level ${g.level}", "All the cats have turned to cheese!\n\nScore: ${g.score}" + if (g.level == Rodent.LAST) "\n\nThat was the last level. You can play it again for more points." else "") { begin(g.next()) }
        else over("The cats caught all your mice.")
    }
    private fun over(why: String, next: Int = 1) = over(why, game.score, game.level) { begin(Rodent.begin(next, speed)) }

    private fun start() {
        var level = game.level
        val shown = k.text("$level", 24f, scaled = true).apply { gravity = Gravity.CENTER }
        fun by(d: Int) { level = (level + d).coerceIn(1, Rodent.LAST); shown.text = "$level" }
        val row = k.row().apply {
            isBaselineAligned = false
            for (d in listOf(-10, -1)) addView(k.button("$d".replace('-', '−'), 16f) { by(d) }, LinearLayout.LayoutParams(0, k.dp(46), 1f))
            addView(shown, LinearLayout.LayoutParams(0, k.dp(46), 1.2f))
            for (d in listOf(1, 10)) addView(k.button("+$d", 16f) { by(d) }, LinearLayout.LayoutParams(0, k.dp(46), 1f))
        }
        val body = k.column(words("Start a new game at which level?"), row)
        row.layoutParams = LinearLayout.LayoutParams(MATCH, WRAP)
        show("Rodent's Revenge", body, ok { if (game.score > 0) over("You gave up that game.", level) else begin(Rodent.begin(level, speed)) }, cancel())
    }
    private val gameMenu = listOf(
        Item("New") {
            if (!begun && game.score == 0) begin(Rodent.begin(1, speed))
            else ask("Rodent's Revenge", "Do you want to give up this game?") { over("You gave up.") }
        },
        Item("Start at level...") { start() }, pauseItem, null, scoresItem, soundItem, null,
        Item("Exit") { finish() },
    )
    private val helpMenu = listOf(
        Item("How to play") {
            guide("You are the mouse. Shut the cats in by pushing blocks round them. When none of them can move, they all turn to cheese.",
                "Swipe" to "Swipe anywhere in the room to move one square. Keep your finger down to keep going, and slide it to turn.",
                "Arrows" to "Or use the eight keys. You can move cornerwise, but only push straight.",
                "Blocks" to "You can push a whole row of the lighter ones, if there's room at the end. The dark ones never move.",
                "Cheese" to "Eat it for 100 points. Pushing a block over it squashes it.",
                "Clock" to "Each time the hand gets to the top, more cats come. The number beside it is how many more times.",
                "Watch out" to "Later levels have sinkholes, which hold you for a while, and mousetraps and balls of yarn, which cost you a mouse.",
                end = "You have three mice. The level is over when the last cats are cheese. If the cats are too quick or too slow, try the Speed menu.")
        }, null,
        Item("About Rodent's Revenge...") { about("Rodent's Revenge", Program.RODENT, "A phone-sized tribute to the Rodent's Revenge that Christopher Lee Fraley wrote for a Windows Entertainment Pack, with levels of its own. Unofficial, and not connected with Microsoft.") },
    )
}

/** The room, what matters most above it, and eight keys below. On a phone lying down they stand to the sides. */
@SuppressLint("ViewConstructor")
class RodentView(k: Kit, private val host: Host) : LiveScene(k, host, .05) {
    interface Host : LiveScene.Host { val game: Rodent; fun heard(all: List<Rodent.Event>) }
    private val game get() = host.game
    private val n = Rodent.N
    private val strip get() = k.dp(50)
    private val cell get() = (if (side) min((height - k.dp(6)) / n, (width - k.dp(290)) / n) else min((width - k.dp(4)) / n, (height - strip - k.dp(140)) / n)).coerceAtLeast(1)
    private val size get() = cell * n
    /** The room keeps to the top, to leave space for the keys. */
    private val spare get() = max(0, height - strip - size - k.dp(224))
    private val roomX get() = (width - size) / 2
    private val roomY get() = if (side) (height - size) / 2 else strip + spare / 3
    private val pad get() = (if (side) min((width - size) / 2 - k.dp(16), height - k.dp(12)) else min(height - roomY - size - k.dp(12), width - k.dp(20))).coerceAtMost(k.dp(216)).coerceAtLeast(3).toFloat()
    private val padX get() = if (side) (roomX + size + width - pad) / 2 else (width - pad) / 2
    private val padY get() = if (side) (height - pad) / 2 else (roomY + size + height - pad) / 2
    /** The middle of a square of the room, and of a key. */
    fun middle(at: Int) = roomX + (at % n + .5f) * cell to roomY + (at / n + .5f) * cell
    fun key(dx: Int, dy: Int) = padX + (dx + 1.5f) * pad / 3 to padY + (dy + 1.5f) * pad / 3

    /* ---------- Time ---------- */

    private var beaten = 0
    /** When the mouse turned up somewhere new, to show where. */
    private var found = 0L
    override fun wake() { found = SystemClock.uptimeMillis(); super.wake() }
    override fun fresh() { heading = null; beaten = 0; super.fresh() }
    override fun step() {
        if (game.state == Rodent.State.CAUGHT) { if (++beaten > 20) { beaten = 0; game.again(); found = SystemClock.uptimeMillis() }; return }
        heading?.let { (x, y) -> if (SystemClock.uptimeMillis() >= due) { due = SystemClock.uptimeMillis() + EACH; move(x, y) } }
        if (host.running) tell(game.tick())
    }

    private fun tell(heard: List<Rodent.Event>) { if (heard.isNotEmpty()) host.heard(heard) }
    /** The move may end the level, after which time stands still, so say so at once. */
    private fun move(x: Int, y: Int) { game.move(x, y); tell(game.news()) }

    /* ---------- Touch ---------- */

    private var heading: Pair<Int, Int>? = null
    private var due = 0L
    private var onPad = false
    private var baseX = 0f; private var baseY = 0f
    private var still = true
    private fun go(way: Pair<Int, Int>?) {
        if (way == heading) return
        val first = heading == null
        heading = way
        if (way == null || !host.running) return
        move(way.first, way.second)
        // A quick swipe is one step. Turning a corner goes on without a wait.
        due = SystemClock.uptimeMillis() + if (first) FIRST else EACH
        invalidate()
    }
    private fun keyAt(x: Float, y: Float): Pair<Int, Int>? {
        val dx = Math.floor(((x - padX) / pad * 3).toDouble()).toInt() - 1; val dy = Math.floor(((y - padY) / pad * 3).toDouble()).toInt() - 1
        return if (dx in -1..1 && dy in -1..1) dx to dy else null
    }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                baseX = e.x; baseY = e.y; still = true; heading = null
                val key = keyAt(e.x, e.y)
                onPad = key != null
                if (onPad && host.running) go(key.takeIf { it != 0 to 0 })
            }
            MotionEvent.ACTION_MOVE -> if (host.running) {
                if (onPad) keyAt(e.x, e.y)?.takeIf { it != 0 to 0 }?.let(::go)
                else {
                    val x = e.x - baseX; val y = e.y - baseY; val far = hypot(x, y)
                    if (far > k.dp(18)) {
                        still = false
                        // Straight is likelier to be meant than cornerwise.
                        val a = abs(x); val b = abs(y)
                        val way = (if (a > b * .5f) (if (x > 0) 1 else -1) else 0) to (if (b > a * .5f) (if (y > 0) 1 else -1) else 0)
                        go(way)
                        // The place it is measured from comes along, so that turning back takes no more than a short slide.
                        val most = k.dp(34)
                        if (far > most) { baseX += x * (1 - most / far); baseY += y * (1 - most / far) }
                    }
                }
            }
            MotionEvent.ACTION_UP -> { if (!host.running && still) host.touched(); heading = null }
            MotionEvent.ACTION_CANCEL -> heading = null
        }
        invalidate()
        return true
    }

    /* ---------- Drawing ---------- */

    private val shown = arrayOfNulls<Rodent.Kind>(n * n)
    private var picture: Bitmap? = null
    /** The room without anything that moves by itself. */
    private fun picture(): Bitmap {
        val old = picture?.takeIf { it.width == size }
        val b = old ?: Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); val s = cell.toFloat()
        for (at in shown.indices) {
            val kind = game.room[at]
            if (old != null && shown[at] == kind) continue
            shown[at] = kind
            val x = at % n * s; val y = at / n * s
            c.fill(x, y, x + s, y + s, FLOOR)
            when (kind) {
                Rodent.Kind.EMPTY -> Unit
                Rodent.Kind.BLOCK -> c.raised(x, y, x + s, y + s, max(1f, s * .12f), 0xFFA8B8A0.toInt(), 0xFFF0F8E8.toInt(), 0xFF586850.toInt())
                Rodent.Kind.WALL -> c.raised(x, y, x + s, y + s, max(1f, s * .12f), 0xFF505058.toInt(), 0xFF808088.toInt(), 0xFF202028.toInt())
                Rodent.Kind.HOLE -> { paint.color = 0xFF806040.toInt(); c.drawOval(x + s * .04f, y + s * .1f, x + s * .96f, y + s * .92f, paint); paint.color = Color.BLACK; c.drawOval(x + s * .14f, y + s * .2f, x + s * .86f, y + s * .84f, paint) }
                Rodent.Kind.TRAP -> {
                    c.fill(x + s * .08f, y + s * .22f, x + s * .92f, y + s * .8f, 0xFFB07030.toInt())
                    paint.color = 0xFF303030.toInt(); paint.strokeWidth = max(1f, s * .09f); paint.style = Paint.Style.STROKE
                    c.drawRect(x + s * .2f, y + s * .32f, x + s * .56f, y + s * .7f, paint); c.drawLine(x + s * .56f, y + s * .22f, x + s * .56f, y + s * .8f, paint)
                    c.fill(x + s * .68f, y + s * .42f, x + s * .84f, y + s * .6f, 0xFFFFE030.toInt())
                }
                Rodent.Kind.CHEESE -> {
                    paint.color = 0xFFB08000.toInt(); c.drawPath(Path().apply { moveTo(x + s * .04f, y + s * .56f); lineTo(x + s * .8f, y + s * .14f); lineTo(x + s * .96f, y + s * .5f); lineTo(x + s * .96f, y + s * .88f); lineTo(x + s * .04f, y + s * .88f); close() }, paint)
                    paint.color = 0xFFFFD820.toInt(); c.drawRect(x + s * .1f, y + s * .56f, x + s * .9f, y + s * .82f, paint)
                    paint.color = 0xFFFFF090.toInt(); c.drawPath(Path().apply { moveTo(x + s * .12f, y + s * .52f); lineTo(x + s * .78f, y + s * .2f); lineTo(x + s * .9f, y + s * .5f); close() }, paint)
                    paint.color = 0xFFB08000.toInt(); c.drawCircle(x + s * .34f, y + s * .7f, s * .08f, paint); c.drawCircle(x + s * .68f, y + s * .66f, s * .1f, paint)
                }
            }
        }
        picture = b
        return b
    }
    private fun Canvas.oval(x: Float, y: Float, l: Float, t: Float, r: Float, b: Float, colour: Int) { paint.style = Paint.Style.FILL; paint.color = colour; val s = cell; drawOval(x + l * s, y + t * s, x + r * s, y + b * s, paint) }
    private fun Canvas.mouse(x: Float, y: Float, beaten: Boolean) {
        val s = cell; val grey = if (beaten) 0xFFFF6060.toInt() else 0xFF7080A8.toInt(); val dark = 0xFF202848.toInt()
        paint.style = Paint.Style.STROKE; paint.strokeWidth = max(1f, s * .08f); paint.color = dark
        drawPath(Path().apply { moveTo(x + s * .5f, y + s * .82f); quadTo(x + s * .5f, y + s * 1.02f, x + s * .86f, y + s * .92f) }, paint)
        oval(x, y, -.02f, .02f, .44f, .46f, dark); oval(x, y, .56f, .02f, 1.02f, .46f, dark)
        oval(x, y, .06f, .1f, .36f, .4f, 0xFFFFB0C0.toInt()); oval(x, y, .64f, .1f, .94f, .4f, 0xFFFFB0C0.toInt())
        oval(x, y, .12f, .16f, .88f, .94f, dark); oval(x, y, .18f, .22f, .82f, .88f, grey)
        oval(x, y, .28f, .4f, .42f, .56f, Color.BLACK); oval(x, y, .58f, .4f, .72f, .56f, Color.BLACK)
        oval(x, y, .43f, .68f, .57f, .8f, 0xFFFF80A0.toInt())
    }
    private fun Canvas.cat(x: Float, y: Float, stuck: Boolean) {
        val s = cell; val dark = 0xFF502000.toInt()
        for ((colour, inset) in listOf(dark to 0f, 0xFFFF9020.toInt() to .07f)) {
            paint.style = Paint.Style.FILL; paint.color = colour
            for (m in listOf(1, -1)) { val mid = x + s / 2; drawPath(Path().apply { moveTo(mid - m * s * (.5f - inset), y + s * (0f + inset * 1.6f)); lineTo(mid - m * s * .08f, y + s * .26f); lineTo(mid - m * s * (.46f - inset), y + s * .6f); close() }, paint) }
            oval(x, y, .03f + inset, .16f + inset, .97f - inset, .98f - inset, colour)
        }
        if (stuck) { fill(x + s * .2f, y + s * .48f, x + s * .42f, y + s * .55f, dark); fill(x + s * .58f, y + s * .48f, x + s * .8f, y + s * .55f, dark) }
        else for (l in listOf(.2f, .56f)) { oval(x, y, l, .36f, l + .24f, .62f, 0xFFE8FF60.toInt()); oval(x, y, l + .07f, .38f, l + .17f, .6f, Color.BLACK) }
        oval(x, y, .42f, .64f, .58f, .75f, 0xFF802040.toInt())
    }
    private fun Canvas.yarn(x: Float, y: Float, turn: Int) {
        val s = cell
        oval(x, y, .06f, .06f, .94f, .94f, 0xFF600060.toInt()); oval(x, y, .12f, .12f, .88f, .88f, 0xFFD040D0.toInt())
        paint.style = Paint.Style.STROKE; paint.strokeWidth = max(1f, s * .06f); paint.color = 0xFFFFB0FF.toInt()
        for (a in 0..2) drawArc(RectF(x + s * (.12f + a * .12f), y + s * .16f, x + s * (.88f - a * .06f), y + s * .84f), turn * 40f + a * 60, 150f, false, paint)
        paint.style = Paint.Style.FILL
    }

    override fun onDraw(c: Canvas) {
        advance()
        val g = game; val now = SystemClock.uptimeMillis()
        c.drawColor(0xFF808080.toInt())
        val e = k.dp(2).toFloat()
        c.fill(roomX - e, roomY - e, roomX + size + e, roomY + size + e, Color.BLACK)
        c.drawBitmap(picture(), roomX.toFloat(), roomY.toFloat(), null)
        fun corner(at: Int) = (roomX + at % n * cell).toFloat() to (roomY + at / n * cell).toFloat()
        for (b in g.yarn) corner(b.at).let { (x, y) -> c.yarn(x, y, b.at) }
        for (cat in g.cats) corner(cat.at).let { (x, y) -> c.cat(x, y, cat.stuck) }
        val beaten = g.state == Rodent.State.CAUGHT || g.state == Rodent.State.OVER
        corner(g.mouse).let { (x, y) ->
            if (!beaten || now / 120 % 2 == 0L) c.mouse(x, y, beaten)
            // Where to look for it at first.
            val since = now - found
            if (!beaten && since < 900) { paint.style = Paint.Style.STROKE; paint.strokeWidth = k.dp(2).toFloat(); paint.color = 0xFFFF0000.toInt(); c.drawCircle(x + cell / 2f, y + cell / 2f, cell * (.8f + 2.4f * (1 - since / 900f)), paint); paint.style = Paint.Style.FILL }
        }
        val places = c.numbers(listOf("Mice" to "${g.lives}", (if (g.waves > 0) "More cats" else "Last cats") to "", "Score" to "${g.score}"), roomX.toFloat(), (roomX + size).toFloat(), (roomY - k.dp(44)).toFloat(), if (g.lives == 1) 0 else -1, side)
        places[1].let { (x, y) -> clockFace(c, x - if (g.waves > 0) k.dp(12) else 0, y - k.dp(7), k.dp(13).toFloat()); if (g.waves > 0) c.words("${g.waves}", x + k.dp(16), y, 20) }
        keys(c)
        // Over the keys, so that the room can be looked at first.
        c.message(padX + pad / 2, padY + pad / 2, if (side) (width - size) / 2f else width.toFloat())
        if (host.running || !beaten && now - found < 900) postInvalidateOnAnimation()
    }
    private fun clockFace(c: Canvas, x: Float, y: Float, r: Float) {
        paint.style = Paint.Style.FILL
        paint.color = Color.BLACK; c.drawCircle(x, y, r, paint); paint.color = Color.WHITE; c.drawCircle(x, y, r - k.line * 1.5f, paint)
        paint.color = 0xFFE00000.toInt(); c.drawCircle(x, y - r * .72f, r * .16f, paint)
        paint.color = Color.BLACK; paint.strokeWidth = k.dp(2).toFloat()
        val a = 2 * PI * min(game.clock, Rodent.WAVE) / Rodent.WAVE
        c.drawLine(x, y, x + (sin(a) * r * .74).toFloat(), y - (cos(a) * r * .74).toFloat(), paint)
    }
    private fun keys(c: Canvas) {
        val s = pad / 3; val gap = k.dp(2)
        for (dy in -1..1) for (dx in -1..1) {
            if (dx == 0 && dy == 0) continue
            val (x, y) = key(dx, dy); val h = s / 2 - gap; val down = onPad && heading == dx to dy
            c.raised(x - h, y - h, x + h, y + h, if (down) -k.dp(2).toFloat() else k.dp(2).toFloat(), 0xFFC0C0C0.toInt())
            // An arrow, turned to point the right way.
            val turn = Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble())).toFloat(); val r = s * .24f
            c.save(); c.rotate(turn, x, y)
            paint.color = Color.BLACK; c.drawPath(Path().apply { moveTo(x + r, y); lineTo(x - r * .6f, y - r * .85f); lineTo(x - r * .6f, y + r * .85f); close() }, paint)
            c.restore()
        }
    }

    private companion object { const val FLOOR = 0xFFE8E0B8.toInt(); const val FIRST = 260L; const val EACH = 110L }
}
