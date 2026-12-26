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

/** Golf, from the first Windows Entertainment Pack. */
class GolfActivity : CardActivity(R.string.golf, "golf", true), GolfStage.Host {
    override lateinit var game: Golf
    override lateinit var table: GolfStage
    private lateinit var undo: TextView
    private lateinit var status: TextView

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        game = Golf.load(p.getString("game", null)) ?: Golf.deal()
        table = GolfStage(k, look, this).apply { contentDescription = "Card table" }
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
        status.text = note ?: if (game.over) "Deal again?" else "Cards left: ${game.left}"
        table.invalidate()
    }
    /** Put a finished deal in the statistics. */
    private fun count() {
        if (game.counted) return
        game.counted = true
        record(game.cleared) { least("fewest", n = game.left); add("cards", n = game.left) }
        save()
    }
    private fun deal() {
        fun next() {
            if (game.started) count()
            game = Golf.deal()
            table.restyle(); refresh(); save()
        }
        if (!game.started || game.over) next() else ask("Golf", "Do you want to give up this deal?") { next() }
    }
    private fun moved() {
        table.arrange(180)
        refresh(); save()
        if (!game.over) return
        count()
        val g = game
        later.postDelayed({
            if (game === g) ask("Golf", (if (g.cleared) "You cleared every card!" else "There are no more moves, with ${g.left} ${if (g.left == 1) "card" else "cards"} left.") + "\n\nDeal again?") { deal() }
        }, max(0, table.restsAt - SystemClock.uptimeMillis()) + 500)
    }
    override fun chosen(column: Int) {
        if (game.take(column)) moved()
        else if (!game.over && game.columns[column].isNotEmpty()) refresh(if (game.waste.last().rank == 13) "Nothing goes on a king" else "${game.columns[column].last().rankName} can't go on ${game.waste.last().rankName}")
    }
    override fun turn() { if (game.turn()) moved() }
    private fun undo() { if (game.undo()) { table.arrange(180); refresh(); save() } }

    private val gameMenu = listOf(
        Item("Deal") { deal() }, null,
        Item("Undo", can = { game.canUndo }) { undo() },
        Item("Deck...") { showDeck() },
        Item("Statistics...") {
            showStatistics(listOf(line("Cleared", "wins"), line("Not cleared", "losses"), rate, lineIfAny("Fewest cards left", "fewest"),
                Line("Average cards left", "cards") { (got("wins", it) + got("losses", it)).let { n -> if (n == 0) "-" else "%.1f".format(got("cards", it).toFloat() / n) } }) + streaks)
        }, null,
        Item("Exit") { finish() },
    )
    private val helpMenu = listOf(
        Item("How to play") {
            guide("Clear all seven columns. As in golf, a low score is a good one: it is the number of cards left at the end.",
                "Tap a card" to "Play the last card of a column, if it is one above or below the card you played last. Suits don't matter.",
                "Tap the deck" to "Turn a new card to play on. There are only 16.",
                "Kings, aces" to "Nothing goes on a king, so save them. An ace only goes next to a 2.",
                end = "Try to find long runs up and down before turning a card. Clearing everything is rare.")
        }, null,
        Item("About Golf...") { about("Golf", Program.GOLF, "A phone-sized tribute to the Golf that Ken Sykes wrote for a Windows Entertainment Pack. Unofficial, and not connected with Microsoft.") },
    )
}

@SuppressLint("ViewConstructor")
class GolfStage(k: Kit, look: Look, private val host: Host) : Stage(k, look) {
    interface Host { val game: Golf; fun chosen(column: Int); fun turn() }
    private val game get() = host.game
    /** Lying down, the deck and the pile stand to the left of the columns. */
    private val side get() = width > height && height < k.dp(480)
    override fun cardWidth(w: Int, h: Int) =
        if (side) min(w / 8.9f, (h - k.dp(20)) / 2.45f * 71 / 96).toInt()
        else min(min((w - k.dp(8)) / 7.35f, (h - k.dp(40)) / 3.9f * 71 / 96), k.dp(104).toFloat()).toInt()
    private val pitch get() = art.w + min((width - (if (side) 8.4f else 7f) * art.w) / 8f, art.w * .16f)
    private val columnsX get() = if (side) width - (width - 1.4f * art.w - 6 * pitch - art.w) / 2 - 6 * pitch - art.w else (width - 6 * pitch - art.w) / 2
    private val top get() = if (side) (height - art.h - 4 * step) / 2 else k.dp(18) + max(0f, height - k.dp(40) - 2.3f * art.h - 4 * step) * .3f
    private val step get() = min(art.h * .52f, (height - k.dp(20) - (if (side) 1f else 2.3f) * art.h) / 4)
    private val deckX get() = if (side) (columnsX - art.w) / 2 else columnsX
    private val deckY get() = if (side) height / 2f - art.h - k.dp(5) else top + 4 * step + 1.3f * art.h
    private val spread get() = if (side) 0f else min(art.w * .3f, (6 * pitch - art.w * 1.25f) / 15)
    private val wasteX get() = if (side) deckX else columnsX + 6 * pitch
    private val wasteY get() = if (side) height / 2f + k.dp(5) else deckY

    /** Where a card of a column is. */
    fun place(column: Int, n: Int) = columnsX + column * pitch to top + n * step
    override fun lay(): List<Spot> = buildList {
        game.deck.forEachIndexed { n, c -> add(Spot(c, deckX + n * spread, deckY, DECK, n)) }
        game.waste.forEachIndexed { n, c -> add(Spot(c, wasteX, wasteY, WASTE, n)) }
        game.columns.forEachIndexed { p, column -> column.forEachIndexed { n, c -> place(p, n).let { (x, y) -> add(Spot(c, x, y, p, n)) } } }
    }

    private var downX = 0f
    private var downY = 0f
    private val slop = ViewConfiguration.get(context).scaledTouchSlop * 2
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { downX = e.x; downY = e.y }
        if (e.actionMasked != MotionEvent.ACTION_UP || hypot(e.x - downX, e.y - downY) > slop || !ready) return true
        if (game.deck.isNotEmpty() && e.x >= deckX - k.dp(8) && e.x < deckX + (game.deck.size - 1) * spread + art.w + k.dp(8) && e.y >= deckY - k.dp(8) && e.y < deckY + art.h + k.dp(8)) host.turn()
        // Anywhere in a column will do.
        else if (e.y < top + 4 * step + art.h + k.dp(8) && e.x >= columnsX - k.dp(4)) ((e.x - columnsX + (pitch - art.w) / 2) / pitch).toInt().coerceIn(0, 6).let { if (game.columns[it].isNotEmpty()) host.chosen(it) }
        return true
    }
    override fun under(c: Canvas) {
        c.slot(wasteX, wasteY)
        if (game.deck.isEmpty()) c.slot(deckX, deckY)
        if (side) c.words("Deck: ${game.deck.size}", deckX + art.w / 2f, deckY - k.dp(7), 13f, colour = 0xFFC0FFC0.toInt())
        else c.words("Deck: ${game.deck.size}", width / 2f, deckY + art.h + k.dp(26), 15f, colour = 0xFFC0FFC0.toInt())
    }
    companion object { const val DECK = 7; const val WASTE = 8 }
}
