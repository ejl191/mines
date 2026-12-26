package io.github.ejl191.mines

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.TextView
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** TriPeaks, from the third Windows Entertainment Pack. The aim is to win money, and it is kept from deal to deal. */
class TriPeaksActivity : CardActivity(R.string.tripeaks, "tripeaks", true), TriPeaksStage.Host {
    override lateinit var game: TriPeaks
    override lateinit var table: TriPeaksStage
    private lateinit var undo: TextView
    private lateinit var status: TextView
    override val money get() = got("money") + if (game.counted) 0 else game.won

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        game = TriPeaks.load(p.getString("game", null)) ?: TriPeaks.deal()
        table = TriPeaksStage(k, look, this).apply { contentDescription = "Card table" }
        footButton("Deal") { deal() }
        undo = footButton("Undo") { undo() }
        status = footText().apply { maxLines = 2 }
        open(table, Bar("Game", gameMenu), Bar("Phone", listOf(bigPrint)), Bar("Help", helpMenu))
        refresh()
        if (game.over) count()
    }
    override fun save() = put { putString("game", game.save()) }
    private fun refresh(note: String? = null) {
        undo.isEnabled = game.canUndo
        status.text = note ?: if (game.over) "Deal again?" else "Deck: ${game.deck.size}"
        table.invalidate()
    }

    /** Put a finished deal in the statistics. */
    private fun count() {
        if (game.counted) return
        game.counted = true
        put {
            add("deals"); add("money", n = game.won)
            if (game.cleared) add("wins")
            if (got("deals") == 0 || game.won > got("best")) putInt("best.$ALL", game.won)
            least("worst", n = game.won)
            most("row", n = game.bestRow)
        }
        save()
    }
    private fun deal() {
        val fine = game.fine
        fun next() {
            if (game.started) { game.leave(); count() }
            game = TriPeaks.deal()
            table.dealt(); refresh(); save()
        }
        if (fine == 0) next()
        else ask("TriPeaks", "There ${if (game.left == 1) "is 1 card" else "are ${game.left} cards"} left on the peaks. Leaving now costs $$fine. Deal again?") { next() }
    }
    private fun moved() {
        table.arrange(180)
        refresh(); save()
        if (!game.over) return
        count()
        val g = game
        later.postDelayed({
            if (game === g) ask("TriPeaks", (if (g.cleared) "You cleared all three peaks!" else "There are no more moves.") + " This deal ${if (g.won < 0) "lost" else "won"} ${dollars(kotlin.math.abs(g.won))}.\n\nDeal again?") { deal() }
        }, max(0, table.restsAt - SystemClock.uptimeMillis()) + 500)
    }
    override fun chosen(place: Int) {
        if (game.take(place)) moved()
        else if (!game.over) refresh("${game.cards[place]!!.rankName} can't go on ${game.waste.last().let { if (it.rank == 1 || it.rank == 8) "an" else "a" }} ${game.waste.last().rankName}")
    }
    override fun turn() { if (game.turn()) moved() }
    private fun undo() { if (game.undo()) { table.arrange(180); refresh(); save() } }

    private fun showStatistics() = showStatistics(listOf(
        Line("Winnings", "money") { dollars(got("money", it)) }, line("Deals", "deals"), line("All three peaks cleared", "wins"),
        Line("Average deal") { got("deals", it).let { n -> if (n == 0) "-" else dollars(Math.round(got("money", it).toFloat() / n)) } },
        lineIfAny("Best deal", "best", ::dollars), lineIfAny("Worst deal", "worst", ::dollars), line("Most cards in a row", "row"),
    ), note = "Winnings carry on from deal to deal. This one is added when it ends.") { table.invalidate() }

    private val gameMenu = listOf(
        Item("Deal") { deal() }, null,
        Item("Undo", can = { game.canUndo }) { undo() },
        Item("Deck...") { showDeck() },
        Item("Statistics...") { showStatistics() }, null,
        Item("Exit") { finish() },
    )
    private val helpMenu = listOf(
        Item("How to play") {
            guide("Win as much money as you can by taking cards off the three peaks.",
                "Tap a card" to "Take it, if it is one above or below the card beside the deck. Suits don't matter, and an ace goes with a king as well as a 2.",
                "In a row" to "The first card pays $1, the next $2, the next $3 and so on.",
                "Tap the deck" to "Turn a new card. It costs $5, and the row starts again.",
                "Peaks" to "The first two you reach pay $15 each, and the last $30.",
                end = "Dealing again while there are still moves costs $5 for each card left. When you have no moves and no deck, it's free.")
        }, null,
        Item("About TriPeaks...") { about("TriPeaks", Program.TRIPEAKS, "A phone-sized tribute to the TriPeaks that came in a Windows Entertainment Pack, a game invented by Robert Hogue. Unofficial, and not connected with Microsoft.") },
    )
    companion object { fun dollars(n: Int) = if (n < 0) "-$${-n}" else "$$n" }
}

@SuppressLint("ViewConstructor")
class TriPeaksStage(k: Kit, look: Look, private val host: Host) : Stage(k, look) {
    interface Host { val game: TriPeaks; val money: Int; fun chosen(place: Int); fun turn() }
    private val game get() = host.game

    private val side get() = width > height && height < k.dp(480)
    private val start get() = if (side) k.dp(120).toFloat() else 0f
    /** How far down each line of the peaks is from the one above, in cards. */
    private val step get() = if (side) .5f else .72f
    override fun cardWidth(w: Int, h: Int) =
        if (side) min((w - start) / 10.7f, (h - k.dp(24)) / 3.65f * 71 / 96).toInt()
        else min(min((w - k.dp(8)) / 10.3f, (h - k.dp(130)) / 4.6f * 71 / 96), k.dp(76).toFloat()).toInt()
    private val pitch get() = art.w + min((width - start - 10 * art.w) / 11f, art.w * .14f)
    private val left get() = start + (width - start - 9 * pitch - art.w) / 2
    private val tall get() = art.h * (1 + 3 * step)
    private val rest get() = if (side) k.dp(10).toFloat() else art.h * .7f
    private val top get() = if (side) (height - tall - rest - art.h) / 2 else k.dp(78) + (height - k.dp(78) - tall - rest - art.h) * .35f
    private val deckY get() = top + tall + rest
    /** The deck is spread out, so that its length can be seen. */
    private val spread get() = min(art.w * .28f, (9 * pitch - art.w * 1.3f) / 22)
    private val wasteX get() = left + 9 * pitch

    /** Where a card of the peaks is. */
    fun place(n: Int) = TriPeaks.PLACES[n].let { (x, y) -> left + x * pitch / 2 to top + y * step * art.h }
    fun dealt() = restyle()

    override fun lay(): List<Spot> = buildList {
        game.deck.forEachIndexed { n, c -> add(Spot(c, left + n * spread, deckY, DECK, n)) }
        game.waste.forEachIndexed { n, c -> add(Spot(c, wasteX, deckY, WASTE, n)) }
        game.cards.forEachIndexed { n, c -> if (c != null) place(n).let { (x, y) -> add(Spot(c, x, y, PEAKS, n)) } }
    }

    private var downX = 0f
    private var downY = 0f
    private val slop = ViewConfiguration.get(context).scaledTouchSlop * 2
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { downX = e.x; downY = e.y }
        if (e.actionMasked != MotionEvent.ACTION_UP || hypot(e.x - downX, e.y - downY) > slop || !ready) return true
        fun away(l: Float, t: Float, r: Float, b: Float) = hypot(max(0f, max(l - e.x, e.x - r)), max(0f, max(t - e.y, e.y - b)))
        // A finger is wide: near a card is good enough, and best of all near one that can be taken.
        val near = k.dp(12)
        val cards = (0..27).filter(game::isFree).map { n -> n to place(n).let { (x, y) -> away(x, y, x + art.w, y + art.h) } }.filter { it.second < near }
        val hit = cards.filter { game.can(it.first) }.minByOrNull { it.second }?.takeIf { it.second < near / 2 || cards.none { c -> c.second == 0f } } ?: cards.minByOrNull { it.second }
        if (hit != null) host.chosen(hit.first)
        else if (game.deck.isNotEmpty() && away(left, deckY, left + (game.deck.size - 1) * spread + art.w, deckY + art.h) < near) host.turn()
        return true
    }

    override fun under(c: Canvas) {
        c.slot(wasteX, deckY)
        if (game.deck.isEmpty()) c.slot(left, deckY)
        val all = listOf("Winnings" to TriPeaksActivity.dollars(host.money), "This deal" to TriPeaksActivity.dollars(game.won), "In a row" to "${game.row}")
        all.forEachIndexed { n, (what, much) ->
            val x = if (side) start / 2 + k.dp(4) else width * (n + .5f) / 3
            val y = if (side) height * (n + .5f) / 3 - k.dp(6) else k.dp(28).toFloat()
            c.words(what, x, y, 13f, colour = 0xFFC0FFC0.toInt())
            c.words(much, x, y + k.dp(26), 23f, colour = if (much[0] == '-') 0xFFFFFF00.toInt() else android.graphics.Color.WHITE)
        }
    }

    companion object { const val PEAKS = 0; const val DECK = 1; const val WASTE = 2 }
}
