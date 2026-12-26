package io.github.ejl191.mines

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import kotlin.math.min
import kotlin.random.Random

/** Solitaire, with the menus and options Windows gave it. */
class SolitaireActivity : CardActivity(R.string.solitaire, "solitaire", true), SolitaireStage.Host {
    override lateinit var game: Solitaire
    override lateinit var table: SolitaireStage
    private lateinit var status: TextView
    private lateinit var undo: TextView

    private val three get() = p.getBoolean("three", true)
    private val scoring get() = Scoring.valueOf(p.getString("scoring", null) ?: Scoring.STANDARD.name)
    private val timed get() = p.getBoolean("timed", true)
    private val statusBar get() = p.getBoolean("status", true)
    private val outline get() = p.getBoolean("outline", false)
    private val keep get() = p.getBoolean("keep", false)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        game = Solitaire.load(p.getString("game", null)) ?: Solitaire.deal(three, scoring, timed)
        table = SolitaireStage(k, look, this).apply { contentDescription = "Card table"; outline = this@SolitaireActivity.outline }
        footButton("Deal") { deal() }
        undo = footButton("Undo") { undo() }
        status = footText()
        foot.visibility = if (statusBar) View.VISIBLE else View.GONE
        open(table, Bar("Game", gameMenu), Bar("Phone", listOf(Item("Statistics...") { showStatistics() }, null, bigPrint)), Bar("Help", helpMenu))
        refresh()
    }
    override fun save() = put { putString("game", game.save()) }

    private fun deal() {
        table.stopShow()
        if (game.started && !game.won) record(false, kind)
        val bank = if (keep && game.scoring == Scoring.VEGAS && scoring == Scoring.VEGAS) game.score else 0
        game = Solitaire.deal(three, scoring, timed, bank)
        table.dealt()
        refresh()
        save()
    }
    private fun undo() { if (game.undo()) moved() }

    override fun moved() {
        table.arrange()
        refresh()
        save()
        if (!game.won) return
        record(true, kind) { least("quick", kind, game.seconds); if (game.scoring == Scoring.STANDARD) most("high", kind, game.score) }
        later.postDelayed({ if (game.won) table.startShow() }, 250)
    }
    override fun showOver() {
        if (!isFinishing) ask("Solitaire", if (game.bonus > 0) "Bonus: ${game.bonus}\n\nDeal again?" else "Deal again?") { deal() }
    }

    private val kind get() = if (game.three) "3" else "1"
    private fun showStatistics() = showStatistics(
        listOf(wins, losses, rate, lineIfAny("High score", "high"), lineIfAny("Quickest win", "quick", ::clock)) + streaks,
        listOf("1" to "Draw One", "3" to "Draw Three"), "$GIVEN_UP High scores are from Standard scoring.",
    )

    private fun refresh() {
        undo.isEnabled = game.canUndo
        status.text = listOfNotNull(
            when (game.scoring) { Scoring.STANDARD -> "Score: ${game.score}"; Scoring.VEGAS -> "Score: " + (if (game.score < 0) "-$" else "$") + Math.abs(game.score); else -> null },
            if (game.timed) "Time: ${game.seconds}" else null,
        ).joinToString("    ")
    }

    private val beat = object : Runnable { override fun run() { game.tick(); refresh(); table.invalidateBack(); later.postDelayed(this, 1000) } }
    override fun syncClock() {
        later.removeCallbacks(beat)
        if (free) later.postDelayed(beat, 1000)
    }

    internal val gameMenu = listOf(
        Item("Deal") { deal() }, null,
        Item("Undo", can = { game.canUndo }) { undo() },
        Item("Deck...") { showDeck() },
        Item("Options...") { showOptions() }, null,
        Item("Exit") { finish() },
    )
    private val helpMenu = listOf(
        Item("How to play") {
            guide("Build each suit from ace to king on the four places at the top right. In the rows below, build down in alternate colours.",
                "Drag" to "Move a card, or a run of cards.",
                "Tap the deck" to "Turn up the next cards. On the circle, turn the deck over to go through it again.",
                "Tap a back" to "Turn over the last card in a row.",
                "Double tap" to "Send a card to its suit.",
                "Hold the table" to "Send up every card that can go.",
                end = "Only a king can go on an empty row. Undo takes back one move, but not turning over a card.")
        },
        Item("Scoring") {
            guide("Standard: 10 for a card to a suit stack, 5 from the deck to a row, and 5 for turning a card over. Taking a card back off a suit stack loses 15.",
                "The deck" to "Going through it again loses 100 with Draw One, or 20 after three times with Draw Three.",
                "The clock" to "A timed game loses 2 every ten seconds, and pays a bonus at the end for being quick.",
                "Vegas" to "Pay $52 to play and win back $5 for every card on a suit stack. You go through the deck once with Draw One and three times with Draw Three.")
        }, null,
        Item("About Solitaire...") { about("Solitaire", Program.SOLITAIRE, "A phone-sized tribute to the Solitaire that came with Windows. Unofficial, and not connected with Microsoft.") },
    )

    private fun showOptions() {
        var three = three; var scoring = scoring; var timed = timed; var bar = statusBar; var outline = outline; var keep = keep
        val body = k.column(
            k.row(
                pick("Draw", listOf("Draw One" to false, "Draw Three" to true), three) { three = it },
                pick("Scoring", listOf("Standard" to Scoring.STANDARD, "Vegas" to Scoring.VEGAS, "None" to Scoring.NONE), scoring) { scoring = it }.apply { setPadding(k.dp(26), 0, 0, k.dp(6)) },
            ),
            check("Timed game", timed) { timed = it }, check("Status bar", bar) { bar = it },
            check("Outline dragging", outline) { outline = it }, check("Keep score (Vegas)", keep) { keep = it },
        )
        show("Options", body, ok {
            // As in the original, a different game means a new deal.
            val fresh = three != this.three || scoring != this.scoring || timed != this.timed
            put {
                putBoolean("three", three); putString("scoring", scoring.name); putBoolean("timed", timed)
                putBoolean("status", bar); putBoolean("outline", outline); putBoolean("keep", keep)
            }
            table.outline = outline
            foot.visibility = if (bar) View.VISIBLE else View.GONE
            if (fresh) deal()
        }, cancel())
    }
}

/** The seven rows, four suits and the deck, and the cards that bounce away after a win. */
@SuppressLint("ViewConstructor")
class SolitaireStage(k: Kit, look: Look, private val host: Host) : PileStage(k, look) {
    interface Host { val game: Solitaire; fun moved(); fun showOver() }
    private val game get() = host.game
    override val piles get() = game.piles
    override val columns = Solitaire.ROWS

    private val gap get() = k.dp(5).toFloat()
    override fun cardWidth(w: Int, h: Int) =
        if (side) min((w - 11 * gap) / 10, h * .25f * 71 / 96).toInt()
        else min(min((w - 8 * gap) / 7, (h - 4 * gap) / 2.9f * 71 / 96), k.dp(112).toFloat()).toInt()
    private fun column(n: Int) = across(n, if (side) 10 else 7, .4f)
    private val rowTop get() = 3 * gap + art.h + k.dp(6)

    override fun corner(pile: Int): Pair<Float, Float> {
        val second = 4 * gap + art.h
        return if (side) when (pile) {
            Solitaire.STOCK -> column(0) to 2 * gap
            Solitaire.WASTE -> column(0) to second
            in Solitaire.SUITS -> (pile - Solitaire.SUITS.first).let { column(8 + it % 2) to if (it < 2) 2 * gap else second }
            else -> column(1 + pile - Solitaire.ROWS.first) to 2 * gap
        } else when (pile) {
            Solitaire.STOCK -> column(0) to 2 * gap
            Solitaire.WASTE -> column(1) to 2 * gap
            in Solitaire.SUITS -> column(pile + 1) to 2 * gap
            else -> column(pile - Solitaire.ROWS.first) to rowTop
        }
    }
    override fun lift(pile: Int, index: Int) = game.lift(pile, index)
    override fun fits(from: Int, count: Int, to: Int) = game.fits(from, count, to)
    override fun drop(from: Int, count: Int, to: Int) { game.move(from, count, to); host.moved() }

    private var fresh = false
    fun dealt() { fresh = true; restyle(); fresh = false }

    override fun lay(): List<Spot> = buildList {
        for (pile in listOf(Solitaire.STOCK, Solitaire.WASTE) + Solitaire.SUITS) {
            val (x, y) = corner(pile)
            val p = piles[pile]
            p.forEachIndexed { n, card ->
                // Piles stand a little proud of the table; the last cards turned up lie side by side.
                val deep = (n / 8) * k.line.toFloat()
                val spread = if (pile == Solitaire.WASTE) maxOf(0, n - (p.size - game.spread)) else 0
                add(Spot(card, x + deep + if (side) 0 else spread * art.peekAcross, y + deep + if (side) spread * art.peek else 0, pile, n))
            }
        }
        for (r in Solitaire.ROWS) corner(r).let { (x, y) -> fan(r, y, height - y - gap, maxOf(3f * k.line, art.h * .07f), this, x) }
    }

    override fun under(c: Canvas) {
        for (s in Solitaire.SUITS) corner(s).let { (x, y) -> c.slot(x, y) }
        val (x, y) = corner(Solitaire.STOCK)
        if (game.stock.isNotEmpty()) return
        c.slot(x, y)
        // A circle where the deck can be turned over again, or a cross where it cannot.
        val mx = x + art.w / 2; val my = y + art.h / 2; val r = art.w * .3f
        paint.style = Paint.Style.STROKE; paint.strokeWidth = art.w * .09f
        if (game.canTurn) { paint.color = 0xFF00FF00.toInt(); c.drawCircle(mx, my, r, paint) }
        else { paint.color = 0xFFFF0000.toInt(); c.drawLine(mx - r, my - r, mx + r, my + r, paint); c.drawLine(mx + r, my - r, mx - r, my + r, paint) }
        paint.style = Paint.Style.FILL
    }

    override fun tap(pile: Int, index: Int) {
        val did = if (pile == Solitaire.STOCK) game.draw() else pile in Solitaire.ROWS && index == piles[pile].lastIndex && game.flip(pile)
        if (did) host.moved()
    }
    override fun tapTwice(pile: Int) = pile != Solitaire.STOCK && game.sendHome(pile).also { if (it) host.moved() }
    override fun hold() { if (game.sendAllHome()) host.moved() }

    /** In a timed game some card backs move. */
    fun invalidateBack() { if (look.back.moves && game.timed && game.started) invalidate() }
    override fun picture(c: Card) =
        if (look.back.moves && game.timed && game.started && c.id == game.stock.lastOrNull()?.id) art.back(game.seconds) else super.picture(c)
    override fun over(c: Canvas) {
        show?.run { draw(c) }
    }

    /* ---------- Winning ---------- */

    private var show: Show? = null
    fun startShow() { if (ready && show == null) { show = Show(); invalidate() } }
    fun stopShow() { show = null }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        if (show != null) { stopShow(); startShow() } // the phone was turned
    }
    val showing get() = show != null
    override fun intercept(e: MotionEvent): Boolean {
        if (show == null) return game.won
        if (e.actionMasked == MotionEvent.ACTION_DOWN) endShow()
        return true
    }
    private fun endShow() { stopShow(); invalidate(); host.showOver() }

    /** Kings first, each card bounces off the table and leaves its trail behind. */
    private inner class Show {
        private val trail = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        private val ink = Canvas(trail).apply {
            drawColor(GREEN); under(this)
            for (s in Solitaire.SUITS) corner(s).let { (x, y) -> piles[s].lastOrNull()?.let { card(it, x, y) } }
        }
        private val queue = (13 downTo 1).flatMap { r -> Solitaire.SUITS.map { it to r } }.toMutableList()
        private var card: Card? = null
        private var x = 0f; private var y = 0f; private var vx = 0f; private var vy = 0f
        private var last = SystemClock.uptimeMillis()

        private fun step() {
            val c = card
            if (c == null) {
                val (pile, rank) = queue.removeFirstOrNull() ?: return
                corner(pile).let { x = it.first; y = it.second }
                ink.slot(x, y)
                piles[pile].getOrNull(rank - 2)?.let { ink.card(it, x, y) }
                card = piles[pile][rank - 1]
                do vx = (Random.nextFloat() * 2 - 1) * k.dp(5) while (Math.abs(vx) < k.dp(1))
                vy = -Random.nextFloat() * k.dp(5)
                return
            }
            x += vx; y += vy; vy += k.dp(1) * .8f
            val floor = height - art.h.toFloat()
            if (y > floor) { y = floor; vy = -vy * .82f }
            ink.card(c, x, y)
            if (x < -art.w || x > width) card = null
        }

        fun draw(c: Canvas) {
            val now = SystemClock.uptimeMillis()
            // The same speed on every screen: about 100 steps a second, and no great leap after a pause.
            repeat(min(12, ((now - last) / 10).toInt())) { step(); last = now }
            c.drawBitmap(trail, 0f, 0f, null)
            if (card == null && queue.isEmpty()) post { if (show === this) endShow() } else postInvalidateOnAnimation()
        }
    }
}
