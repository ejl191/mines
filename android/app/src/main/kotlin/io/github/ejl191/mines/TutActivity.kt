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

/** Tut's Tomb, from the second Windows Entertainment Pack. */
class TutActivity : CardActivity(R.string.tut, "tut", true), TutStage.Host {
    override lateinit var game: Tut
    override lateinit var table: TutStage
    private lateinit var undo: TextView
    private lateinit var status: TextView
    /** The card waiting for another to go with it. */
    private var chosen = -1
        set(v) { field = v; table.marked = if (v < 0) emptySet() else setOfNotNull(game.card(v)?.id) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        game = Tut.load(p.getString("game", null)) ?: Tut.deal()
        table = TutStage(k, look, this).apply { contentDescription = "Card table" }
        footButton("Deal") { deal() }
        undo = footButton("Undo") { undo() }
        footButton("Hint") { hint() }
        status = footText().apply { maxLines = 2 }
        open(table, Bar("Game", gameMenu), Bar("Phone", listOf(bigPrint)), Bar("Help", helpMenu))
        refresh()
    }
    override fun save() = put { putString("game", game.save()) }
    private fun refresh(note: String? = null) {
        undo.isEnabled = game.canUndo
        status.text = note ?: if (game.won) "Deal again?" else "Left: ${game.left}"
        table.invalidate()
    }
    private fun count() {
        if (game.counted) return
        game.counted = true
        record(game.won) { least("fewest", n = game.left) }
        save()
    }
    private fun deal() {
        fun next() {
            if (game.started) count()
            game = Tut.deal(); chosen = -1
            table.restyle(); refresh(); save()
        }
        if (!game.started || game.won || game.stuck) next() else ask("Tut's Tomb", "Do you want to give up this deal?") { next() }
    }

    private fun moved() {
        chosen = -1
        table.arrange(200)
        refresh(); save()
        val g = game; val then = g.save()
        if (g.won) { count(); later.postDelayed({ if (game === g) ask("Tut's Tomb", "You took the whole pyramid apart!\n\nDeal again?") { deal() } }, wait) }
        else if (g.stuck) later.postDelayed({
            if (game === g && g.save() == then && free) show("Tut's Tomb", words("There are no more pairs, however often you go through the deck. ${g.left} ${if (g.left == 1) "card is" else "cards are"} left."),
                k.button("Undo", 15f) {} to { undo(); true }, k.button("Deal again", 15f) {} to { deal(); true })
        }, wait)
    }
    private val wait get() = max(0, table.restsAt - SystemClock.uptimeMillis()) + 500
    override fun tapped(place: Int) {
        val g = game
        if (g.isKing(place)) { g.take(place); moved() }
        else if (place == chosen) { chosen = -1; refresh() }
        else if (chosen >= 0 && g.match(chosen, place)) { g.take(chosen, place); moved() }
        else if (g.isFree(place)) { chosen = place; g.card(place)!!.let { refresh("${it.rankName} needs ${Card(Suit.CLUBS, 13 - it.rank).rankName}") } }
        else refresh("That card is covered")
    }
    override fun turn() {
        val over = game.deck.isEmpty()
        if (!game.turn()) return
        chosen = -1
        table.arrange(if (over) 260 else 200)
        refresh(); save()
    }
    private fun undo() { if (game.undo()) { chosen = -1; table.arrange(200); refresh(); save() } }
    private var hinted = 0
    private fun hint() {
        if (game.won) return
        val all = game.options()
        chosen = -1
        if (all.isEmpty()) { refresh(if (game.stuck) "There are no more pairs" else "Tap the deck"); return }
        val (a, b) = all[hinted++ % all.size]
        table.marked = setOfNotNull(game.card(a)?.id, if (b < 0) null else game.card(b)?.id)
        val shown = table.marked
        later.postDelayed({ if (table.marked == shown && chosen < 0) table.marked = emptySet() }, 1300)
    }

    private val gameMenu = listOf(
        Item("Deal") { deal() }, null,
        Item("Undo", can = { game.canUndo }) { undo() },
        Item("Hint") { hint() },
        Item("Deck...") { showDeck() },
        Item("Statistics...") { showStatistics(listOf(wins, losses, rate, lineIfAny("Fewest cards left", "fewest")) + streaks) }, null,
        Item("Exit") { finish() },
    )
    private val helpMenu = listOf(
        Item("How to play") {
            guide("Take the pyramid apart, two cards at a time.",
                "Pairs" to "Tap two cards that add up to 13. A jack is 11, a queen 12 and an ace 1.",
                "Kings" to "They are 13 already, so tap one to take it.",
                "Free cards" to "Cards with nothing on top of them, and the top one of the pile by the deck. If only its partner lies on a card, the two can go together.",
                "Tap the deck" to "Deals three cards. When it's empty, tap to turn the pile over and go through it again, as often as you like.",
                "Undo" to "Goes back as far as you want.",
                end = "Many deals can't be cleared, so taking most of the pyramid is doing well.")
        }, null,
        Item("About Tut's Tomb...") { about("Tut's Tomb", Program.TUT, "A phone-sized tribute to the Tut's Tomb that came in a Windows Entertainment Pack. Unofficial, and not connected with Microsoft.") },
    )
}

@SuppressLint("ViewConstructor")
class TutStage(k: Kit, look: Look, private val host: Host) : Stage(k, look) {
    interface Host { val game: Tut; fun tapped(place: Int); fun turn() }
    private val game get() = host.game
    /** Lying down, the deck and the pile stand to the left of the pyramid. */
    private val side get() = width > height && height < k.dp(480)
    private val step get() = if (side) .38f else .52f
    override fun cardWidth(w: Int, h: Int) =
        if (side) min(w / 9.6f, (h - k.dp(16)) / 3.3f * 71 / 96).toInt()
        else min(min((w - k.dp(8)) / 7.3f, (h - k.dp(50)) / 5.5f * 71 / 96), k.dp(96).toFloat()).toInt()
    private val pitch get() = art.w + min((width - (if (side) 9.2f else 7f) * art.w) / 8f, art.w * .12f)
    private val middle get() = if (side) width - (width - 2f * art.w - 6 * pitch) / 2 - 3 * pitch - art.w / 2 - k.dp(4) else width / 2f
    private val tall get() = art.h * (1 + 6 * step)
    private val top get() = if (side) (height - tall) / 2 else k.dp(14) + max(0f, height - k.dp(50) - tall - 1.35f * art.h) * .35f
    private val deckX get() = if (side) k.dp(10).toFloat() else middle - 3 * pitch - art.w / 2
    private val deckY get() = if (side) height / 2f - art.h - k.dp(6) else top + tall + art.h * .35f
    private val wasteX get() = if (side) deckX else deckX + art.w * 1.2f
    private val wasteY get() = if (side) height / 2f + k.dp(6) else deckY
    private val peek get() = art.w * if (art.big) .42f else .3f
    private val goneX get() = if (side) width - art.w - k.dp(10).toFloat() else middle + 3 * pitch - art.w / 2
    private val goneY get() = if (side) k.dp(8).toFloat() else deckY

    /** Where a card of the pyramid is. */
    fun place(n: Int) = Tut.PLACES[n].let { (x, r) -> middle + (x - r / 2f) * pitch - art.w / 2 to top + r * step * art.h }
    override fun lay(): List<Spot> = buildList {
        game.gone.forEachIndexed { n, c -> add(Spot(c, goneX, goneY, GONE, n)) }
        game.deck.forEachIndexed { n, c -> add(Spot(c, deckX, deckY, DECK, n)) }
        // The last three are fanned out, as they were dealt.
        val shown = min(3, game.waste.size)
        game.waste.forEachIndexed { n, c -> add(Spot(c, wasteX + max(0, n - (game.waste.size - shown)) * peek, wasteY, PILE, n)) }
        game.cards.forEachIndexed { n, c -> if (c != null) place(n).let { (x, y) -> add(Spot(c, x, y, TOMB, n)) } }
    }

    private var downX = 0f
    private var downY = 0f
    private val slop = ViewConfiguration.get(context).scaledTouchSlop * 2
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { downX = e.x; downY = e.y }
        if (e.actionMasked != MotionEvent.ACTION_UP || hypot(e.x - downX, e.y - downY) > slop || !ready) return true
        val hit = spots.lastOrNull { e.x >= it.x && e.x < it.x + art.w && e.y >= it.y && e.y < it.y + art.h }
        val near = k.dp(8)
        when {
            hit?.pile == TOMB -> host.tapped(hit.index)
            hit?.pile == PILE && hit.index >= game.waste.size - 2 -> host.tapped(if (hit.index == game.waste.lastIndex) Tut.WASTE else Tut.UNDER)
            e.x >= deckX - near && e.x < deckX + art.w + near && e.y >= deckY - near && e.y < deckY + art.h + near -> host.turn()
        }
        return true
    }
    override fun under(c: Canvas) {
        c.slot(deckX, deckY); c.slot(goneX, goneY)
        if (game.waste.isEmpty()) c.slot(wasteX, wasteY)
        if (game.deck.isEmpty() && game.waste.isNotEmpty()) c.words("Turn\nover", deckX + art.w / 2f, deckY + art.h * .45f, 13f, colour = 0xFFC0FFC0.toInt())
        c.words("Deck: ${game.deck.size}", max(deckX + art.w / 2f, k.dp(34).toFloat()), if (side) deckY - k.dp(7) else deckY + art.h + k.dp(20), 13f, colour = 0xFFC0FFC0.toInt())
    }
    companion object { const val TOMB = 0; const val DECK = 1; const val PILE = 2; const val GONE = 3 }
}
