package io.github.ejl191.mines

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.SpannableString
import android.text.style.ReplacementSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Suit signs within text, drawn like the ones on the cards so that every phone shows them the same. A number before one stays with it. */
class Sign(private val suit: Suit) : ReplacementSpan() {
    private fun unit(p: Paint) = max(1, (p.textSize * .76f / 7).roundToInt())
    private fun number(p: Paint, s: CharSequence?, a: Int, b: Int) = if (b - a > 1) p.measureText(s, a, b - 1) else 0f
    override fun getSize(p: Paint, s: CharSequence?, a: Int, b: Int, m: Paint.FontMetricsInt?): Int { m?.let(p::getFontMetricsInt); return (number(p, s, a, b) + 8 * unit(p)).roundToInt() }
    override fun draw(c: Canvas, s: CharSequence?, a: Int, b: Int, x: Float, top: Int, y: Int, bottom: Int, p: Paint) {
        val u = unit(p)
        if (b - a > 1) c.drawText(s!!, a, b - 1, x, y.toFloat(), p)
        with(Pips) { c.stamp(SMALL.getValue(suit), (x + number(p, s, a, b)).roundToInt(), y - 7 * u, u, if (suit.red) RED else p.color) }
    }
    companion object {
        private const val RED = 0xFFE00000.toInt()
        fun of(s: String): CharSequence {
            val signs = Call.SIGNS.take(4)
            if (s.none { it in signs }) return s
            return SpannableString(s).apply { s.forEachIndexed { n, c -> if (c in signs) setSpan(Sign(Suit.entries[signs.indexOf(c)]), if (n > 0 && s[n - 1].isDigit()) n - 1 else n, n + 1, 0) } }
        }
    }
}

/** What the table and the bidding panel show, and what they are told. */
interface BridgeHost {
    val game: Bridge
    /** Whether the person can see a player's cards. */
    fun open(p: Int): Boolean
    /** Whether the person plays the cards of [p]. */
    fun mine(p: Int): Boolean
    fun seat(p: Int): String
    fun chose(c: Card)
    fun call(c: Int)
}

/** Four hands round a table. The person's is along the bottom, and dummy's lies open at its own side. */
@SuppressLint("ViewConstructor")
class BridgeStage(k: Kit, look: Look, private val host: BridgeHost) : Stage(k, look) {
    private val g get() = host.game
    /** The trick is on its way to whoever won it. */
    var sweeping = false
    private var under: Card? = null // the card beneath the finger

    override val fanned get() = true
    private val m get() = k.dp(6).toFloat()
    override fun cardWidth(w: Int, h: Int) = min(w * .2f, h * .33f * 71 / 96).coerceAtMost(k.dp(120).toFloat()).toInt()
    /** Where the bidding panel has to end, on a table of this size. */
    fun handTop(w: Int, h: Int) = (h - cardWidth(w, h) * 96 / 71f * (1 + LIFT - sunk(w, h)) - 2 * m).toInt()
    /** On the lowest screens only the tops of the person's cards show during the bidding. */
    private fun sunk(w: Int, h: Int) = if (h < k.dp(250) || h > w && h < k.dp(360)) .5f else 0f

    fun sweep(ms: Long) { sweeping = true; arrange(ms) }

    private val lift get() = art.h * LIFT
    /** Not enough height for a trick between two open hands, so it goes beside them. */
    private val low get() = height < art.h * 3.8f
    private val beside get() = low && host.open(2)
    /** The others' cards hang off the edges of a narrow screen. */
    private val off get() = if (width < k.dp(560)) .45f else 0f
    private val rowWidth get() = if (beside) width * .64f else width.toFloat()
    private val bottom get() = height - art.h - lift - 2 * m - k.dp(14)
    private val top get() = if (beside) m else if (host.open(2)) m + art.h + k.dp(24) else if (low) k.dp(22).toFloat() else m + art.h * (1 - off) + k.dp(24)
    private val sideStep get() = min(art.h * .13f, (bottom - top - art.h - k.dp(20)) / 12)
    private val sideMid get() = (top + bottom - k.dp(20)) / 2

    /** Dummy at the left or right: a row for each suit, or a single row where there is no height for more. */
    private inner class Block(val p: Int) {
        val rows = if (low) listOf(g.hands[p].toList()) else g.hands[p].groupBy { it.suit }.values.toList()
        val down = min(art.fanDown.toFloat(), if (rows.size < 2) 0f else (bottom - this@BridgeStage.top - art.h) / (rows.size - 1))
        /** Room for the trick, and for the backs across the table. */
        private val spare = if (low) art.w * 4.3f + k.dp(62) else art.w * (3.35f - off) + m
        val stacked = !low && this@BridgeStage.top + (rows.size - 1) * down + art.h * 2.75f + 2 * m <= bottom
        private val most = width - 2 * m - if (stacked) 0f else spare
        private val longest = rows.maxOfOrNull { it.size } ?: 1
        val across = min(if (stacked || low) art.w * .36f else art.peekAcross * 1.15f, (most - art.w) / max(1, longest - 1))
        val w = art.w + (longest - 1) * across
        val h = art.h + (rows.size - 1) * down
        fun x(row: Int, n: Int) = if (p == 1) m + n * across else width - m - art.w - (rows[row].size - 1 - n) * across
        fun y(row: Int) = this@BridgeStage.top + row * down + if (low) (bottom - this@BridgeStage.top - art.h) / 2 else 0f
    }
    private fun block() = (1..3 step 2).firstOrNull { host.open(it) && g.hands[it].isNotEmpty() }?.let(::Block)

    /** The middle of the trick, how far its cards are from there, and whether they lie in a row. */
    private class Middle(val x: Float, val y: Float, val dx: Float, val dy: Float, val flat: Boolean)
    private fun middle(b: Block?): Middle {
        if (beside) return Middle(width * .811f, height / 2f, art.w * .62f, min(art.h * .5f, (height - 2 * m - art.h) / 2), false)
        val backs = if (low) 0f else m + art.w * (1 - off)
        val t = top + if (b != null && b.stacked) b.h + 2 * m else 0f
        val x = if (b == null || b.stacked) width / 2f else if (b.p == 1) (m + b.w + width - backs) / 2 else (backs + width - m - b.w) / 2
        val dy = min(art.h * .5f, (bottom - t - art.h) / 2)
        val flat = dy < art.h * .28f
        return Middle(x, (t + bottom) / 2, if (flat) min(art.w * 1.6f, width / 2f - backs - art.w / 2f - m) else art.w * .62f, max(0f, dy), flat)
    }

    override fun lay(): List<Spot> = buildList {
        fun fan(p: Int, y: Float, up: Float) {
            val h = g.hands[p]
            val step = min((rowWidth - 2 * m - art.w) / max(1, h.size - 1), art.w * .6f)
            val left = (rowWidth - step * (h.size - 1) - art.w) / 2
            h.forEachIndexed { i, c -> add(Spot(c.faceUp, left + i * step, y + if (c == under) up else 0f, p, i)) }
        }
        val b = if (g.phase == Bridge.Phase.BID) null else block()
        val mid = middle(b)
        if (g.phase != Bridge.Phase.BID) {
            for (p in 1..3) {
                val h = g.hands[p]
                if (p == b?.p) { b.rows.forEachIndexed { r, row -> row.forEachIndexed { n, c -> add(Spot(c.faceUp, b.x(r, n), b.y(r), p, h.indexOf(c))) } }; continue }
                if (p == 2 && host.open(2)) { fan(2, m, lift); continue }
                if (low) continue
                h.forEachIndexed { i, c ->
                    val along = (i - (h.size - 1) / 2f)
                    if (p == 2) add(Spot(c.faceDown, width / 2f - art.w / 2f + along * min(art.w * .22f, (width - 2f * art.w) / 13), m - art.h * off, p, i))
                    else {
                        val y = sideMid - art.h / 2f + along * sideStep
                        add(Spot(c.faceDown, if (p == 1) m - art.w * off else width - m - art.w * (1 - off), y, p, i))
                    }
                }
            }
        }
        fan(0, height - art.h * (if (g.phase == Bridge.Phase.BID) 1 - sunk(width, height) else 1f) - m, -lift)
        g.trick.forEachIndexed { i, c ->
            val p = (g.leader + i) and 3
            val x = mid.x - art.w / 2f; val y = mid.y - art.h / 2f
            // Where a player off the edge of the screen is.
            val (fx, fy) = when (p) { 0 -> x to height + m; 1 -> -art.w - m to y; 2 -> x to -art.h - m; else -> width + m to y }
            if (sweeping) {
                val (sx, sy) = when (g.taker) { 0 -> x to height + m; 1 -> -art.w - m to y; 2 -> x to -art.h - m; else -> width + m to y }
                add(Spot(c, sx, sy, 9, i))
            } else {
                val aside = if (mid.flat) art.w * .53f else 0f
                val (tx, ty) = when (p) { 0 -> x + aside to y + mid.dy; 1 -> x - mid.dx to y; 2 -> x - aside to y - mid.dy; else -> x + mid.dx to y }
                add(Spot(c, tx, ty, 9, i, fromX = fx, fromY = fy))
            }
        }
    }

    override fun over(c: Canvas) {
        if (g.phase == Bridge.Phase.BID) return
        val b = block(); val mid = middle(b)
        fun name(p: Int, x: Float, y: Float, align: Paint.Align = Paint.Align.CENTER) =
            c.words(host.seat(p), x, y, 15f, align, if (g.phase == Bridge.Phase.PLAY && g.trick.size < 4 && g.turn == p) YELLOW else Color.WHITE)
        name(0, rowWidth / 2, height - art.h - lift - 2 * m)
        name(2, if (low && !beside) mid.x else rowWidth / 2, if (host.open(2)) m + art.h + k.dp(18) else if (low) k.dp(16).toFloat() else m + art.h * (1 - off) + k.dp(18))
        for (p in 1..3 step 2) {
            val left = p == 1; val align = if (left) Paint.Align.LEFT else Paint.Align.RIGHT
            if (p == b?.p && low) name(p, if (left) m + b.w / 2 else width - m - b.w / 2, k.dp(16).toFloat())
            else if (p == b?.p) name(p, if (left) m else width - m, min(top + b.h + k.dp(17), height - k.dp(8).toFloat()), align)
            else if (low) {
                val half = (if (mid.flat) 2.1f * art.w else mid.dx + art.w / 2f) + k.dp(6)
                val word = k.dp(36)
                name(p, if (left) max(mid.x - half, word + k.dp(2).toFloat()) else min(mid.x + half, (width - word).toFloat()), mid.y + k.dp(5), if (left) Paint.Align.RIGHT else Paint.Align.LEFT)
            } else name(p, if (left) m else width - m, sideMid + 6 * sideStep + art.h / 2f + k.dp(17), align)
        }
    }

    /** Slide along the hand that is to play: the card under the finger stands out, and letting go plays it. */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val p = if (g.phase == Bridge.Phase.PLAY && g.trick.size < 4 && host.mine(g.turn)) g.turn else -1
        val near = if (p == 2) e.y < art.h + lift + 2 * m else e.y > height - art.h - lift - 2 * m
        val at = if (p >= 0 && near) spots.lastOrNull { it.pile == p && e.x >= it.x && e.x < it.x + art.w }?.card else null
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> if (at != under) { under = at; arrange(60) }
            MotionEvent.ACTION_UP -> { under = null; if (at != null) host.chose(at); arrange(if (moving) 200 else 90) }
            MotionEvent.ACTION_CANCEL -> { under = null; arrange(90) }
        }
        return true
    }
    private companion object { const val LIFT = .16f; const val YELLOW = 0xFFFFFF00.toInt() }
}

/** The auction so far in four columns, with West on the left as in every book. Touch a call to hear what it said. */
class AuctionGrid(private val k: Kit, private val size: Float, private val tapped: (Int) -> Unit) {
    val head = k.row()
    val rows = k.column()
    fun fill(g: Bridge) {
        head.removeAllViews(); rows.removeAllViews()
        for (p in ORDER) head.addView(k.text(NAMES[p], size - 1).apply {
            gravity = Gravity.CENTER
            if (g.vul(p and 1)) { setTextColor(0xFFC00000.toInt()); contentDescription = "${NAMES[p]}, vulnerable" }
        }, LinearLayout.LayoutParams(0, MATCH, 1f))
        val blank = ORDER.indexOf(g.dealer)
        for (row in (List(blank) { -1 } + g.calls.indices).chunked(4)) rows.addView(k.row().apply {
            for (n in 0..3) {
                val i = row.getOrElse(n) { -1 }
                addView(k.text("", size).apply {
                    gravity = Gravity.CENTER
                    if (i >= 0) {
                        text = Sign.of(Call.name(g.calls[i]))
                        contentDescription = "${NAMES[ORDER[n]]}: ${Call.spoken(g.calls[i])}"
                        setOnClickListener { tapped(i) }
                    }
                }, LinearLayout.LayoutParams(0, k.dp(size * 1.9f), 1f))
            }
        }, MATCH, WRAP)
    }
    companion object {
        val ORDER = listOf(1, 2, 3, 0)
        val NAMES = listOf("You", "West", "Partner", "East")
    }
}

/** The bidding: the auction so far, what a call means, and buttons to make one. */
@SuppressLint("ViewConstructor")
class BidPanel(private val k: Kit, private val host: BridgeHost) : LinearLayout(k.context) {
    private val g get() = host.game
    private val facts = k.text("", 13f, bold = false).apply { gravity = Gravity.CENTER; maxLines = 1; setAutoSizeTextTypeUniformWithConfiguration(8, 13, 1, android.util.TypedValue.COMPLEX_UNIT_DIP) }
    private val grid = AuctionGrid(k, 16f) { explain(it) }
    private val scroll = ScrollView(context).apply { addView(grid.rows); background = k.sunken(1, Color.WHITE); setPadding(k.dp(2), k.dp(2), k.dp(2), k.dp(2)) }
    private val says = k.text("", 14.5f, bold = false).apply { gravity = Gravity.CENTER; maxLines = 4; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(k.dp(6), k.dp(2), k.dp(6), k.dp(2)); accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE }
    private val levels = (1..7).map { n -> k.button("$n", 19f) { level = if (level == n) 0 else n; if (strain >= 0 && !free(n, strain)) strain = -1; doubling = false; show() } }
    private val strains = (0..4).map { s -> k.button("", 21f, Call.STRAINS[s]) {
        strain = s; doubling = false
        if (level == 0 || !free(level, s)) level = (1..7).firstOrNull { free(it, s) } ?: 0
        show()
    }.apply { text = if (s == Call.NT) "NT" else Sign.of("${Call.SIGNS[s]}"); if (s == Call.NT) textSize = 17f } }
    private val pass = k.button("Pass", 17f) { host.call(Call.PASS) }
    private val double = k.button("Double", 16f) { doubling = !doubling; level = 0; strain = -1; show() }
    private val go = k.button("Bid", 18f) { chosen?.let { c -> clear(); host.call(c) } }
    private val first = k.column(); private val second = k.column()
    private fun line(all: List<View>, weights: List<Float> = all.map { 1f }) = k.row().apply {
        all.forEachIndexed { n, v -> addView(v, LayoutParams(0, MATCH, weights[n]).apply { if (n > 0) leftMargin = k.dp(4) }) }
    }
    private val buttons = listOf(line(levels), line(strains), line(listOf(pass, double, go), listOf(1f, 1.15f, 1.5f)))

    /** What is picked: a level and a strain, or a double. */
    private var level = 0
    private var strain = -1
    private var doubling = false
    private val chosen: Int? get() = when {
        doubling -> if (g.allowed(Call.REDOUBLE)) Call.REDOUBLE else Call.DOUBLE
        level > 0 && strain >= 0 -> Call.bid(level, strain)
        else -> null
    }?.takeIf { yours && g.allowed(it) }
    private val yours get() = g.phase == Bridge.Phase.BID && g.bidder == 0
    private fun free(l: Int, s: Int) = yours && g.allowed(Call.bid(l, s))

    /** The auction is on one side and the buttons on the other when the phone lies down. */
    var wide: Boolean? = null
        set(v) {
            if (v == field) return
            field = v
            val across = v == true
            orientation = if (across) HORIZONTAL else VERTICAL
            val gap = k.dp(6)
            for (c in listOf(first, second)) c.layoutParams = if (across) LayoutParams(0, MATCH, 1f).apply { if (c == second) leftMargin = gap } else LayoutParams(MATCH, if (c == first) 0 else WRAP, if (c == first) 1f else 0f)
            if (across) says.layoutParams = LayoutParams(MATCH, 0, 1f)
            else says.layoutParams = LayoutParams(MATCH, k.dp(62))
            buttons.forEachIndexed { n, b -> b.layoutParams = LayoutParams(MATCH, k.dp(if (across) 40 else 46)).apply { topMargin = k.dp(if (n == 0) 0 else 4) } }
        }
    /** On the smallest phones the buttons and the words give way a little. */
    fun squeeze(h: Int) {
        if (wide == true) {
            val tight = h < k.dp(170)
            buttons.forEach { it.layoutParams.height = k.dp(if (tight) 38 else 40) }
            says.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, if (tight) 11.5f else 14.5f)
            says.maxLines = if (tight) 2 else 4; says.setPadding(k.dp(6), 0, k.dp(6), 0)
            setPadding(k.dp(8), k.dp(if (tight) 4 else 6), k.dp(8), k.dp(if (tight) 5 else 8))
            return
        }
        val tight = h < k.dp(330)
        buttons.forEach { it.layoutParams.height = k.dp(if (tight) 40 else 46) }
        says.layoutParams.height = k.dp(if (tight) 46 else 62)
        says.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, if (tight) 13f else 14.5f)
    }

    init {
        background = k.raised()
        setPadding(k.dp(8), k.dp(6), k.dp(8), k.dp(8))
        first.addView(facts, MATCH, k.dp(22)); first.addView(grid.head, MATCH, k.dp(22)); first.addView(scroll, LayoutParams(MATCH, 0, 1f))
        second.addView(says); buttons.forEach { second.addView(it) }
        addView(first); addView(second)
        isClickable = true // touches stay here
        wide = false
    }
    fun clear() { level = 0; strain = -1; doubling = false }

    private var talk: Talk? = null
    private fun talk() = talk?.takeIf { it.dealer == g.dealer && it.calls == g.calls } ?: Talk.of(g.dealer, g.calls).also { talk = it }
    private fun explain(i: Int) { says.text = Sign.of(meaning(i)) }
    fun meaning(i: Int): String {
        val who = AuctionGrid.NAMES[(g.dealer + i) and 3]
        return (if (who == "You") "Your" else "$who's") + " ${Call.name(g.calls[i])}: ${talk().read[i].says.small()}."
    }
    /** What the phone would call with the person's cards. */
    fun suggest() {
        val r = talk().choose(Holding(g.hands[0]))
        clear()
        if (Call.isBid(r.call)) { level = Call.level(r.call); strain = Call.strain(r.call) } else if (r.call != Call.PASS) doubling = true
        show()
        says.text = Sign.of("Suggested: ${Call.name(r.call)}. ${r.says}.")
    }
    private fun String.small() = if (startsWith("Jacoby") || startsWith("Stayman")) this else replaceFirstChar { it.lowercase() }

    /** Bring everything up to date. */
    fun refresh() {
        facts.text = "Dealer: ${AuctionGrid.NAMES[g.dealer].small()}    Vulnerable: ${listOf("nobody", "us", "them", "everyone")[g.vulnerable]}    Your points: ${Holding(g.hands[0]).hcp}"
        grid.fill(g)
        scroll.post { scroll.fullScroll(FOCUS_DOWN) }
        show()
    }
    private fun show() {
        levels.forEachIndexed { n, b -> b.mark(level == n + 1); b.isEnabled = (0..4).any { free(n + 1, it) } }
        strains.forEachIndexed { s, b -> b.mark(strain == s); b.isEnabled = (1..7).any { free(it, s) }; b.alpha = if (b.isEnabled) 1f else .4f }
        val twice = yours && g.allowed(Call.REDOUBLE)
        double.text = if (twice) "Redouble" else "Double"
        double.isEnabled = twice || yours && g.allowed(Call.DOUBLE); double.mark(doubling)
        pass.isEnabled = yours
        val c = chosen
        go.isEnabled = c != null
        go.text = if (c == null) "Bid" else if (Call.isBid(c)) Sign.of("Bid ${Call.name(c)}") else Call.spoken(c)
        go.contentDescription = if (c == null) null else if (Call.isBid(c)) "Bid ${Call.spoken(c)}" else null
        says.text = Sign.of(when {
            c != null -> "${if (Call.isBid(c)) Call.name(c) else Call.spoken(c)} would say: ${talk().meaning(c).says.small()}."
            // The last thing that partner said matters most, and then what anyone did.
            else -> (g.calls.indices.lastOrNull { (g.dealer + it) and 3 == 2 && g.calls[it] != Call.PASS } ?: g.calls.indices.lastOrNull { (g.dealer + it) and 3 != 0 && g.calls[it] != Call.PASS })
                ?.let(::meaning) ?: if (yours) "Choose a bid to see what it would say, or pass." else ""
        })
    }
    private fun TextView.mark(on: Boolean) { background = if (on) k.sunken(2, Color.WHITE) else k.raised(); isSelected = on }
}

/** The table, with the bidding panel over the part of it above the person's cards, and a strip of tips along the bottom. */
@SuppressLint("ViewConstructor")
class BridgeDesk(private val k: Kit, private val stage: BridgeStage, private val panel: BidPanel) : ViewGroup(k.context) {
    internal val strip = k.text("", 14.5f, bold = false).apply {
        gravity = Gravity.CENTER; setBackgroundColor(0xFFFFFFD8.toInt()); setPadding(k.dp(10), k.dp(3), k.dp(10), k.dp(3))
        setAutoSizeTextTypeUniformWithConfiguration(9, 15, 1, android.util.TypedValue.COMPLEX_UNIT_DIP)
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
    }
    /** What to say to someone new to the game, or null for no strip. */
    var tip: String? = null
        set(v) {
            if (v == field) return
            val same = (v == null) == (field == null)
            field = v
            strip.text = Sign.of(v ?: "")
            if (!same) requestLayout()
        }
    init { addView(stage); addView(panel); addView(strip) }
    /** Less on a low screen, and nothing on the lowest, where the cards need all of it. */
    private fun stripHeight(w: Int, h: Int) = if (tip == null || h < k.dp(230)) 0 else k.dp(if (h <= w) 36 else if (h < k.dp(420)) 52 else 60)
    private fun View.exactly(w: Int, h: Int) = measure(MeasureSpec.makeMeasureSpec(max(0, w), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(max(0, h), MeasureSpec.EXACTLY))
    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws); val all = MeasureSpec.getSize(hs); val gap = k.dp(6)
        val h = all - stripHeight(w, all)
        strip.exactly(w, all - h)
        stage.exactly(w, h)
        val room = stage.handTop(w, h) - gap
        val wide = w > h && room < k.dp(300)
        panel.wide = wide; panel.squeeze(room)
        panel.exactly(min(w - 2 * gap, k.dp(if (wide) 860 else 460)), min(room, k.dp(440)))
        setMeasuredDimension(w, all)
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val h = stage.measuredHeight
        stage.layout(0, 0, r - l, h); strip.layout(0, h, r - l, b - t)
        val x = (r - l - panel.measuredWidth) / 2; val y = (stage.handTop(r - l, h) - panel.measuredHeight + k.dp(6)) / 2
        panel.layout(x, y, x + panel.measuredWidth, y + panel.measuredHeight)
    }
}
