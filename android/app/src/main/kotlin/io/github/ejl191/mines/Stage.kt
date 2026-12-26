package io.github.ejl191.mines

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** How the cards look, which every card game shares except for the size of print. */
class Look(var back: Back, var big: Boolean)

/** Where a card should be. Later cards lie on top. A new card slides in from ([fromX], [fromY]) if given. */
class Spot(
    val card: Card, val x: Float, val y: Float, val pile: Int = 0, val index: Int = 0,
    val wait: Long = 0, val fromX: Float = Float.NaN, val fromY: Float = Float.NaN,
)

/** A green table of cards. Say where they should all be with [lay], and they slide there. */
@SuppressLint("ViewConstructor")
abstract class Stage(protected val k: Kit, protected val look: Look) : View(k.context) {
    lateinit var art: CardArt; private set
    private class Sprite(val card: Card, val was: Card?, val ax: Float, val ay: Float, val x: Float, val y: Float, val start: Long, val ms: Long) {
        fun part(now: Long) = if (now <= start) 0f else if (ms == 0L || now >= start + ms) 1f else (now - start).toFloat() / ms
        fun moving(now: Long) = ms > 0 && now < start + ms
    }
    private var sprites = LinkedHashMap<Int, Sprite>()
    var spots = listOf<Spot>(); private set
    /** When everything will have come to rest. */
    var restsAt = 0L; private set
    val moving get() = SystemClock.uptimeMillis() < restsAt
    /** Cards shown in reverse colours, by id. */
    var marked = setOf<Int>()
        set(v) { field = v; invalidate() }

    protected val ready get() = width > 0 && ::art.isInitialized
    protected abstract fun cardWidth(w: Int, h: Int): Int
    /** Cards lie side by side in a hand, so the suit has to show at the left. */
    protected open val fanned get() = false
    protected abstract fun lay(): List<Spot>
    protected open fun under(c: Canvas) = Unit
    protected open fun over(c: Canvas) = Unit
    /** Cards being dragged, by id, and how far. */
    protected open fun carried(id: Int) = false
    protected var carryX = 0f
    protected var carryY = 0f
    protected fun known(c: Card) = c.id in sprites

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) = restyle()
    /** The size, the back or the print has changed. */
    fun restyle() {
        if (width == 0 || height == 0) return
        art = CardArt(cardWidth(width, height), look.big, look.back, fanned)
        arrange(0)
    }

    /** Send every card to its place, taking [ms] each. */
    fun arrange(ms: Long = 160) {
        if (!ready) return
        val now = SystemClock.uptimeMillis()
        spots = lay()
        val next = LinkedHashMap<Int, Sprite>()
        restsAt = now
        for (s in spots) {
            val old = sprites[s.card.id]
            val part = old?.part(now) ?: 0f
            val lift = if (carried(s.card.id)) 1 else 0
            val ax = if (old != null) old.ax + (old.x - old.ax) * part + lift * carryX else if (s.fromX.isNaN()) s.x else s.fromX
            val ay = if (old != null) old.ay + (old.y - old.ay) * part + lift * carryY else if (s.fromY.isNaN()) s.y else s.fromY
            val still = ms == 0L || (s.wait == 0L && hypot(ax - s.x, ay - s.y) < 1)
            next[s.card.id] = Sprite(s.card, old?.card, ax, ay, s.x, s.y, now + if (ms == 0L) 0 else s.wait, if (still) 0 else ms)
            if (!still) restsAt = max(restsAt, now + s.wait + ms)
        }
        sprites = next
        postInvalidateOnAnimation()
    }

    protected val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val inverted = Paint().apply { colorFilter = ColorMatrixColorFilter(ColorMatrix(floatArrayOf(-1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f))) }

    protected open fun picture(c: Card) = art.of(c)
    protected fun Canvas.card(c: Card, x: Float, y: Float, invert: Boolean = c.id in marked) =
        drawBitmap(picture(c), Math.round(x).toFloat(), Math.round(y).toFloat(), if (invert) inverted else null)

    protected fun Canvas.slot(x: Float, y: Float, marked: Boolean = false) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = k.line.toFloat() * if (marked) 3 else 1
        paint.color = if (marked) Color.WHITE else 0xFF004000.toInt()
        val r = k.dp(3).toFloat()
        drawRoundRect(x + 1, y + 1, x + art.w - 1, y + art.h - 1, r, r, paint)
        paint.style = Paint.Style.FILL
    }
    protected fun Canvas.words(s: String, x: Float, y: Float, size: Float, align: Paint.Align = Paint.Align.CENTER, colour: Int = Color.WHITE) {
        paint.textAlign = align; paint.textSize = k.dp(size).toFloat(); paint.typeface = android.graphics.Typeface.DEFAULT_BOLD; paint.color = colour
        s.split('\n').forEachIndexed { n, line -> drawText(line, x, y + n * paint.textSize * 1.25f, paint) }
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(GREEN)
        if (!ready) return
        val now = SystemClock.uptimeMillis()
        under(c)
        // Cards on the move go over the ones at rest.
        val (going, still) = sprites.values.partition { it.moving(now) && it.start <= now }
        for (s in still) {
            if (carried(s.card.id)) continue
            if (s.start > now && s.ms > 0) s.was?.let { c.card(it, s.ax, s.ay) } else c.card(s.card, s.x, s.y)
        }
        for (s in going) {
            val t = s.part(now).let { 1 - (1 - it) * (1 - it) }
            c.card(s.card, s.ax + (s.x - s.ax) * t, s.ay + (s.y - s.ay) * t)
        }
        drawCarried(c)
        over(c)
        if (now < restsAt) postInvalidateOnAnimation()
    }
    protected open fun drawCarried(c: Canvas) = Unit
    protected fun restingAt(id: Int) = sprites.getValue(id).let { it.x to it.y }

    companion object { const val GREEN = 0xFF008000.toInt() }
}

/** A table whose piles are dragged from and dropped on. */
@SuppressLint("ViewConstructor")
abstract class PileStage(k: Kit, look: Look) : Stage(k, look) {
    abstract val piles: List<List<Card>>
    /** Where a pile starts. */
    protected abstract fun corner(pile: Int): Pair<Float, Float>
    /** Piles whose cards are fanned downwards, and can be dropped on anywhere below. */
    protected abstract val columns: IntRange
    protected abstract fun lift(pile: Int, index: Int): Int
    protected abstract fun fits(from: Int, count: Int, to: Int): Boolean
    protected abstract fun drop(from: Int, count: Int, to: Int)
    /** [index] is -1 on an empty place. */
    protected abstract fun tap(pile: Int, index: Int)
    protected open fun tapTwice(pile: Int) = false
    /** Holding a finger on the table; the original's right click. */
    protected open fun hold() = Unit
    /** A touch that something else wants, such as one that ends the winning display. */
    protected open fun intercept(e: MotionEvent) = false
    /** Cards were let go on a pile that will not take them. */
    protected open fun refused(from: Int, count: Int, to: Int) = Unit
    /** Whether holding a finger on a covered card shows the whole of it. */
    protected open val peeks = false
    private var peek: Spot? = null
    /** Whether the empty table below a column counts as the column. */
    protected open val deep = false
    var outline = false

    protected fun fan(pile: Int, top: Float, room: Float, down: Float, out: MutableList<Spot>, x: Float, wait: (Int) -> Long = { 0 }, from: Pair<Float, Float>? = null, most: Float = art.show.toFloat()) {
        val p = piles[pile]
        // Show plenty of each card where there is room. Where there is not, the backs close up first.
        val ups = p.dropLast(1).count { it.up }
        val backs = max(0, p.size - 1 - ups)
        val free = max(0f, room - art.h)
        val back = ((free - ups * art.peek) / max(1, backs)).coerceIn(k.line.toFloat(), down)
        val up = ((free - backs * back) / max(1, ups)).coerceIn(0f, most)
        var y = top
        p.forEachIndexed { n, card ->
            out += Spot(card, x, y, pile, n, wait(n), from?.first ?: Float.NaN, from?.second ?: Float.NaN)
            y += if (card.up) up else back
        }
    }

    /** On a phone lying down, the deck and the finished suits stand beside the rows instead of above or below. */
    protected val side get() = width > height && height < k.dp(480)
    /** The left edge of place [n] of [of] across the table. */
    protected fun across(n: Int, of: Int, most: Float): Float {
        val pitch = art.w + min((width - of * art.w) / (of + 1f), art.w * most)
        return (width - (of - 1) * pitch - art.w) / 2 + n * pitch
    }

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var pile = -1
    private var index = -1
    private var count = 0
    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    private var carriedIds = setOf<Int>()
    private var target = -1
    private var tapAt = 0L
    private var tapPile = -1
    private val holding = Runnable {
        if (index >= 0) { peek = spots.firstOrNull { it.pile == pile && it.index == index }; count = 0; invalidate() } else if (!dragging) hold()
        pile = -1
    }

    override fun carried(id: Int) = dragging && !outline && id in carriedIds

    /** What is under a finger. */
    private fun find(x: Float, y: Float) {
        val hit = spots.lastOrNull { x >= it.x && x < it.x + art.w && y >= it.y && y < it.y + art.h }
        pile = hit?.pile ?: piles.indices.firstOrNull { p -> piles[p].isEmpty() && corner(p).let { (l, t) -> x >= l && x < l + art.w && y >= t && y < t + art.h } }
            ?: columns.firstOrNull { p -> deep && corner(p).let { (l, t) -> x >= l && x < l + art.w && y >= t } } ?: -1
        index = hit?.index ?: -1
        count = if (hit == null) 0 else lift(pile, index)
        if (hit != null && count == 0 && pile in columns && piles[pile][index].up) {
            // A finger is wide: if the card just below can be lifted, take that.
            val near = spots.firstOrNull { it.pile == pile && it.index > index && lift(pile, it.index) > 0 && it.y - y < k.dp(12) }
            if (near != null) { index = near.index; count = lift(pile, index) }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (intercept(e)) return true
        if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) unpeek()
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; dragging = false
                find(e.x, e.y)
                val covered = index >= 0 && pile in columns && index < piles[pile].lastIndex && piles[pile][index].up
                if (index < 0 || (peeks && covered)) postDelayed(holding, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && hypot(e.x - downX, e.y - downY) > slop) {
                    removeCallbacks(holding)
                    if (count > 0) { dragging = true; carriedIds = piles[pile].takeLast(count).map { it.id }.toSet() } else if (index < 0) pile = -1
                }
                if (dragging) { carryX = e.x - downX; carryY = e.y - downY; target = if (outline) aim() else -1; invalidate() }
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(holding)
                if (dragging) {
                    val to = aim()
                    val near = if (to < 0) aim { it != pile } else -1
                    if (to >= 0) drop(pile, count, to) else arrange()
                    letGo()
                    if (near >= 0) refused(pile, count, near)
                } else if (pile >= 0) {
                    val again = pile == tapPile && e.eventTime - tapAt < ViewConfiguration.getDoubleTapTimeout()
                    tapPile = if (again) -1 else pile; tapAt = e.eventTime
                    if (!(again && tapTwice(pile))) tap(pile, index)
                }
            }
            MotionEvent.ACTION_CANCEL -> { removeCallbacks(holding); if (dragging) { arrange(); letGo() } }
        }
        return true
    }
    private fun unpeek() { if (peek != null) { peek = null; invalidate() } }
    private fun letGo() { dragging = false; carryX = 0f; carryY = 0f; target = -1; invalidate() }

    /** The allowed pile that the dragged card covers most, or -1. */
    private fun aim(takes: (Int) -> Boolean = { fits(pile, count, it) }): Int {
        val (x, y) = restingAt(piles[pile][piles[pile].size - count].id)
        val held = RectF(x + carryX, y + carryY, x + carryX + art.w, y + carryY + art.h)
        return piles.indices.filter(takes).map { p ->
            val (l, t) = corner(p)
            val r = RectF(l, t, l + art.w, if (p in columns) height.toFloat() else t + art.h)
            p to if (r.intersect(held)) r.width() * r.height() else 0f
        }.filter { it.second > 0 }.maxByOrNull { it.second }?.first ?: -1
    }

    override fun drawCarried(c: Canvas) {
        peek?.let { c.card(it.card, it.x, it.y) }
        if (!dragging) return
        val held = spots.filter { it.card.id in carriedIds }
        if (outline) {
            val a = held.first(); val b = held.last()
            paint.style = Paint.Style.STROKE; paint.strokeWidth = k.dp(2).toFloat(); paint.color = Color.WHITE
            c.drawRect(a.x + carryX, a.y + carryY, a.x + carryX + art.w, b.y + carryY + art.h, paint)
            paint.style = Paint.Style.FILL
            if (target >= 0) {
                val top = spots.lastOrNull { it.pile == target }
                if (top == null) corner(target).let { (x, y) -> c.slot(x, y, true) }
                else c.card(top.card, top.x, top.y, true)
            }
        } else for (s in held) c.card(s.card, s.x + carryX, s.y + carryY)
    }
}
