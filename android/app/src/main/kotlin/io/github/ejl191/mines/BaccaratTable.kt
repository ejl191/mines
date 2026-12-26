package io.github.ejl191.mines

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import io.github.ejl191.mines.Baccarat.Side
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** What the table needs to know from the screen it is on. */
interface BaccaratHost {
    val game: Baccarat
    /** Whether the other people at the table are shown. */
    val company: Boolean
    /** How long after each other the first cards leave the shoe. */
    val gap: Long
    fun touched(side: Side)
}

/** A casino chip lying flat. */
private fun Canvas.chip(p: Paint, x: Float, y: Float, r: Float, amount: Int) {
    fun ring(size: Float, colour: Int) { p.color = colour; drawCircle(x, y, size, p) }
    p.style = Paint.Style.FILL
    val main = if (amount >= 500) 0xFF800080.toInt() else if (amount >= 100) Color.BLACK else 0xFFC00000.toInt()
    ring(r, Color.WHITE); ring(r * .92f, main)
    p.color = Color.WHITE; p.strokeWidth = r * .28f
    for (n in 0..5) { val a = n * Math.PI / 3; val c = cos(a).toFloat(); val s = sin(a).toFloat(); drawLine(x + c * r * .68f, y + s * r * .68f, x + c * r * .95f, y + s * r * .95f, p) }
    ring(r * .6f, Color.WHITE); ring(r * .5f, main)
}

/** The cards, how they add up, who won before, and how everyone is doing. The boxes to bet in are laid over it. */
@SuppressLint("ViewConstructor")
class BaccaratStage(k: Kit, look: Look, private val host: BaccaratHost) : Stage(k, look) {
    private val g get() = host.game
    private val m = k.dp(6).toFloat()
    val boxes = Array(3) { RectF() }
    private val board = RectF()
    private val scores = RectF()
    private var cardsTop = 0f
    private var cardsBottom = 0f
    /** The line under the cards that adds them up. */
    private val sumRoom = k.dp(24)
    private val head = k.dp(14)

    override val fanned get() = true
    /** Decide where everything goes. On a phone lying down, what is above and below the cards stands between them. */
    private fun plan(w: Int, h: Int): Float {
        val right = w - m; val low = h - m
        if (w <= h * 1.4f) {
            val top = m + head + (h * .17f).coerceIn(k.dp(48).toFloat(), k.dp(96).toFloat())
            val tie = low - (h * .11f).coerceIn(k.dp(35).toFloat(), k.dp(60).toFloat())
            val box = tie - m - (h * .25f).coerceIn(k.dp(74).toFloat(), k.dp(136).toFloat())
            boxes[2].set(m, tie, right, low)
            boxes[0].set(m, box, (w - m) / 2, tie - m); boxes[1].set((w + m) / 2, box, right, tie - m)
            board.set(m, m + head, w * .62f - m, top); scores.set(w * .62f + m, m + head, right, top)
            cardsTop = top + m; cardsBottom = box - sumRoom
        } else {
            val mid = (w * .3f).coerceIn(k.dp(150).toFloat(), k.dp(270).toFloat())
            val l = (w - mid) / 2; val r = (w + mid) / 2
            val box = low - (h * .42f).coerceIn(k.dp(78).toFloat(), k.dp(136).toFloat())
            val tie = low - (h * .22f).coerceIn(k.dp(38).toFloat(), k.dp(60).toFloat())
            boxes[0].set(m, box, l - m, low); boxes[1].set(r + m, box, right, low); boxes[2].set(l, tie, r, low)
            val split = m + head + (tie - 2 * m - 2 * head) * .54f
            board.set(l, m + head, r, split); scores.set(l, split + head, r, tie - m)
            cardsTop = m; cardsBottom = box - sumRoom
        }
        return boxes[0].width()
    }
    override fun cardWidth(w: Int, h: Int): Int {
        val room = plan(w, h)
        return min(min((room - m) / 2.1f, (cardsBottom - cardsTop) * 71 / 96f), k.dp(130).toFloat()).toInt()
    }
    private val cardY get() = (cardsTop + cardsBottom - art.h) / 2
    private val sumY get() = cardY + art.h + k.dp(18)

    /** Sweep the last round away. */
    fun clear() { gone = true; arrange(0); gone = false }
    private var gone = false

    override fun lay(): List<Spot> = buildList {
        if (gone) return@buildList
        val first = g.player.take(2).zip(g.banker.take(2)).flatMap { listOf(it.first, it.second) }.filterNot(::known)
        for ((n, hand) in listOf(g.player, g.banker).withIndex()) {
            val step = art.w * .55f
            val left = boxes[n].centerX() - (art.w + step * (hand.size - 1)) / 2
            hand.forEachIndexed { i, c -> add(Spot(c, left + i * step, cardY, n, i, max(0, first.indexOf(c)) * host.gap, width.toFloat(), -art.h.toFloat())) }
        }
    }

    override fun under(c: Canvas) {
        // Where the cards will lie.
        if (spots.isEmpty()) for (n in 0..1) for (i in 0..1) c.slot(boxes[n].centerX() - art.w * 1.05f + i * art.w * 1.1f, cardY)
        // The latest winners, down and then along, as casinos show them.
        c.words("Winners so far", board.left, board.top - k.dp(4), 11f, Paint.Align.LEFT)
        val cell = board.height() / 6
        val across = (board.width() / cell).toInt()
        val right = board.left + across * cell
        paint.color = Color.WHITE; c.drawRect(board.left, board.top, right, board.bottom, paint)
        paint.color = 0xFFC0C0C0.toInt(); paint.strokeWidth = k.line.toFloat()
        for (x in 0..across) c.drawLine(board.left + x * cell, board.top, board.left + x * cell, board.bottom, paint)
        for (y in 0..6) c.drawLine(board.left, board.top + y * cell, right, board.top + y * cell, paint)
        val past = g.history.size
        val skip = max(0, (past + 5) / 6 - across) * 6
        for (n in skip until past) {
            val side = g.history[n]
            val x = board.left + ((n - skip) / 6 + .5f) * cell; val y = board.top + ((n - skip) % 6 + .5f) * cell
            paint.color = COLOURS[side.ordinal]; c.drawCircle(x, y, cell * .43f, paint)
            paint.color = Color.WHITE; paint.textAlign = Paint.Align.CENTER; paint.textSize = cell * .66f; paint.typeface = android.graphics.Typeface.DEFAULT_BOLD
            c.drawText(side.label.take(1), x, y + cell * .24f, paint)
        }
        // How far ahead or behind everyone is.
        c.words("Won or lost", scores.left, scores.top - k.dp(4), 11f, Paint.Align.LEFT)
        val all = listOf("You" to host.game.let { it.money + if (it.phase == Baccarat.Phase.PLAY) it.stake.sum() else 0 } - Baccarat.STAKE) + if (host.company) g.guests.map { it.name to it.net } else emptyList()
        val row = scores.height() / 4
        val size = min(row / k.dp(1) * .82f, 14f)
        all.forEachIndexed { n, (name, net) ->
            val y = scores.top + row * (n + .76f); val colour = if (n == 0) YELLOW else Color.WHITE
            c.words(name, scores.left, y, size, Paint.Align.LEFT, colour); c.words(money(net), scores.right, y, size, Paint.Align.RIGHT, colour)
        }
    }

    override fun over(c: Canvas) {
        if (g.player.isEmpty() || moving) return
        for ((n, hand) in listOf(g.player, g.banker).withIndex()) {
            paint.textSize = k.dp(17).toFloat(); paint.typeface = android.graphics.Typeface.DEFAULT_BOLD
            val s = Baccarat.shown(hand)
            val size = min(17f, 17f * (boxes[n].width() - m) / paint.measureText(s))
            c.words(s, boxes[n].centerX(), sumY, size, colour = if (g.winner?.ordinal == n) YELLOW else Color.WHITE)
        }
    }

    companion object {
        const val YELLOW = 0xFFFFFF00.toInt()
        val COLOURS = intArrayOf(0xFF0000C0.toInt(), 0xFFD00000.toInt(), 0xFF008000.toInt())
        fun money(n: Int) = (if (n > 0) "+" else if (n < 0) "\u2212" else "") + "\$${kotlin.math.abs(n)}"
    }
}

/** A place on the table to bet on one side. A touch puts a chip there. */
@SuppressLint("ViewConstructor")
class BetBox(private val k: Kit, val side: Side, private val host: BaccaratHost) : View(k.context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = android.graphics.Typeface.DEFAULT_BOLD }
    private val g get() = host.game
    private val mine get() = if (g.phase == Baccarat.Phase.BET) g.bets[side.ordinal] else g.stake[side.ordinal]
    private val guests get() = if (host.company) g.guests.filter { it.on == side } else emptyList()
    private val pays get() = when (side) { Side.PLAYER -> "$1 for every $1"; Side.BANKER -> "95\u00A2 for every $1"; Side.TIE -> "$${g.rules.tie} for every $1" }
    private val won get() = g.winner == side

    init { isClickable = true; isFocusable = true; setOnClickListener { host.touched(side) } }
    override fun drawableStateChanged() { super.drawableStateChanged(); invalidate() }
    fun refresh() {
        contentDescription = "${side.label} box. ${said().ifEmpty { "You have no bet here" }}. " + guests.joinToString("") { "${it.name} bets $${it.bet}. " } + if (won) "${side.label} wins." else ""
        invalidate()
    }
    /** What to say about the person's own bet. */
    private fun said(): String {
        if (mine == 0) return ""
        val n = g.winner?.let { g.gain(side, mine, it) } ?: return "You bet $$mine"
        return if (n > 0) "You win $$n" else if (n < 0) "You lose $$mine" else "$$mine comes back"
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val edge = k.dp(if (won) 3 else 1.5f).toFloat()
        val u = k.dp(1).toFloat()
        p.style = Paint.Style.FILL; p.color = if (isPressed) 0xFF00A000.toInt() else 0xFF006000.toInt(); c.drawRect(0f, 0f, w, h, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = edge; p.color = if (won) BaccaratStage.YELLOW else Color.WHITE
        c.drawRect(edge / 2, edge / 2, w - edge / 2, h - edge / 2, p); p.style = Paint.Style.FILL
        fun put(s: String, x: Float, y: Float, size: Float, align: Paint.Align, colour: Int = Color.WHITE, most: Float = w - 12 * u) {
            p.textSize = size * u; p.measureText(s).let { if (it > most) p.textSize *= most / it }
            p.textAlign = align; p.color = colour; c.drawText(s, x, y, p)
        }
        val title = side.label.uppercase() + if (won) " WINS" else ""
        val yellow = if (won) BaccaratStage.YELLOW else Color.WHITE
        val mid = Paint.Align.CENTER
        fun bet(x: Float, y: Float, room: Float) {
            var s = said(); if (s.isEmpty()) return
            p.textSize = 15 * u; val r = 10 * u
            // Only the sum where the words would be too small to read.
            if (p.measureText(s) * .75f > room - 2 * r - 6 * u) s = g.winner?.let { BaccaratStage.money(g.gain(side, mine, it)) } ?: "$$mine"
            val wide = min(p.measureText(s), room - 2 * r - 6 * u); val left = x - (wide + 2 * r + 5 * u) / 2
            c.chip(p, left + r, y - 5 * u, r, mine); put(s, left + 2 * r + 5 * u, y, 15f, Paint.Align.LEFT, BaccaratStage.YELLOW, wide)
        }
        if (h < 66 * u) {
            // Low and wide: the bet stands beside the name.
            val half = if (mine > 0) w / 2 else w
            put(title, half / 2, h / 2 - 2 * u, 16f, mid, yellow, half - 8 * u); put(pays, half / 2, h / 2 + 13 * u, 12f, mid, most = half - 8 * u)
            bet(w * .75f, h / 2 + 5 * u, w / 2 - 8 * u)
            return
        }
        put(title, w / 2, 19 * u, 17f, mid, yellow); put(pays, w / 2, 33 * u, 12f, mid)
        bet(w / 2, (if (h < 96 * u) 53 else 56) * u, w - 8 * u)
        // The others' bets below, a line each if there is room, or run together.
        val top = (if (h < 96 * u) 58 else 62) * u; val room = h - top - 4 * u
        val all = guests.map { "${it.name} $${it.bet}" }
        if (all.isEmpty()) return
        val lines = if (room >= all.size * 13 * u) all else if (room >= 26 * u || all.size == 2 && room >= 20 * u) all.chunked(2).map { it.joinToString(", ") } else listOf(all.joinToString(", "))
        val step = min(room / lines.size, 15 * u)
        lines.forEachIndexed { n, s -> put(s, w / 2, top + step * (n + .8f), min(12.5f, step / u * .9f), mid) }
    }
}

/** The table with the boxes on it, and a strip of tips along the bottom. */
@SuppressLint("ViewConstructor")
class BaccaratDesk(k: Kit, private val stage: BaccaratStage, host: BaccaratHost) : ViewGroup(k.context) {
    val boxes = Side.entries.map { BetBox(k, it, host) }
    internal val strip = TipStrip(k)
    init { addView(stage); boxes.forEach { addView(it) }; addView(strip) }
    fun refresh() { boxes.forEach { it.refresh() }; stage.invalidate() }

    private fun View.exactly(w: Int, h: Int) = measure(MeasureSpec.makeMeasureSpec(max(0, w), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(max(0, h), MeasureSpec.EXACTLY))
    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws); val all = MeasureSpec.getSize(hs)
        val h = all - strip.room(w, all)
        strip.exactly(w, all - h); stage.exactly(w, h)
        setMeasuredDimension(w, all)
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val h = stage.measuredHeight
        stage.layout(0, 0, r - l, h); strip.layout(0, h, r - l, b - t)
        boxes.forEachIndexed { n, v -> stage.boxes[n].let { v.exactly(it.width().toInt(), it.height().toInt()); v.layout(it.left.toInt(), it.top.toInt(), it.left.toInt() + v.measuredWidth, it.top.toInt() + v.measuredHeight) } }
    }
}
