package io.github.ejl191.mines

import kotlin.random.Random

/**
 * TriPeaks, Robert Hogue's game: take cards one above or below the last, whatever their suits, with kings next to aces.
 * The first card in a row pays $1, the next $2 and so on. Turning a card costs $5 and starts the row again.
 * The first two peaks pay $15 and the last $30.
 */
class TriPeaks private constructor(private val peaks: MutableList<Card?>, private val stock: MutableList<Card>, private val used: MutableList<Card>) {
    /** The cards of the peaks, null where one has been taken: 3, then 6, 9 and 10. */
    val cards: List<Card?> get() = peaks
    /** The cards still to turn; the last is next. */
    val deck: List<Card> get() = stock
    /** The cards that have been played on; the last is the one that counts. */
    val waste: List<Card> get() = used
    var won = 0; private set
    var row = 0; private set
    var bestRow = 0; private set
    var started = false; private set
    /** Whether this deal is in the statistics. */
    var counted = false
    private var before: String? = null

    val left get() = peaks.count { it != null }
    val cleared get() = left == 0
    fun isFree(place: Int) = peaks[place] != null && COVERS[place].all { peaks[it] == null }
    fun can(place: Int) = isFree(place) && (peaks[place]!!.rank - used.last().rank).let { it == 1 || it == -1 || it == 12 || it == -12 }
    val over get() = cleared || (stock.isEmpty() && peaks.indices.none(::can))
    val canUndo get() = before != null && !over
    /** What it costs to leave this deal for another: $5 a card, unless it is over or has not been begun. */
    val fine get() = if (started && !over) 5 * left else 0

    fun take(place: Int): Boolean {
        if (!can(place)) return false
        remember()
        used += peaks[place]!!
        peaks[place] = null
        for (p in peaks.indices) if (isFree(p)) peaks[p] = peaks[p]!!.faceUp
        bestRow = maxOf(bestRow, ++row)
        won += row
        if (place < 3) won += if ((0..2).all { peaks[it] == null }) 30 else 15
        return true
    }
    fun turn(): Boolean {
        if (stock.isEmpty() || over) return false
        remember()
        used += stock.removeAt(stock.lastIndex).faceUp
        won -= 5
        row = 0
        return true
    }
    /** Give up, and pay for it. */
    fun leave() { won -= fine }

    private fun remember() { before = null; before = save(); started = true }
    fun undo(): Boolean {
        val b = load(before.takeIf { canUndo }) ?: return false
        peaks.indices.forEach { peaks[it] = b.peaks[it] }
        stock.clear(); stock += b.stock; used.clear(); used += b.used
        won = b.won; row = b.row; bestRow = b.bestRow; started = b.started
        before = null
        return true
    }

    fun save(): String = listOf(won, row, bestRow, started, counted, peaks.joinToString(".") { "${it?.code ?: -1}" }, Piles.write(listOf(stock, used)), before?.replace('|', '~') ?: "").joinToString("|")

    companion object {
        /** Where each card is, in half cards from the left, and its line. */
        val PLACES: List<Pair<Int, Int>> = (0..2).map { 3 + 6 * it to 0 } + (0..5).map { 2 + it / 2 * 6 + it % 2 * 2 to 1 } + (0..8).map { 1 + 2 * it to 2 } + (0..9).map { 2 * it to 3 }
        /** The cards that lie on each one. */
        private val COVERS = PLACES.map { (x, y) -> PLACES.indices.filter { PLACES[it].second == y + 1 && PLACES[it].first in listOf(x - 1, x + 1) } }

        fun deal(random: Random = Random.Default): TriPeaks {
            val deck = shuffled(Card.deck(), random)
            val peaks = deck.takeLastOff(28).mapIndexedTo(mutableListOf<Card?>()) { n, c -> if (n >= 18) c.faceUp else c }
            return TriPeaks(peaks, deck, mutableListOf()).apply { used += stock.removeAt(stock.lastIndex).faceUp }
        }
        fun load(s: String?): TriPeaks? = runCatching {
            val f = s!!.split('|')
            val (stock, used) = Piles.read(f[6])
            TriPeaks(f[5].split('.').mapTo(mutableListOf()) { n -> n.toInt().takeIf { it >= 0 }?.let(::Card) }, stock, used).apply {
                check(peaks.size == 28)
                won = f[0].toInt(); row = f[1].toInt(); bestRow = f[2].toInt(); started = f[3].toBoolean(); counted = f[4].toBoolean()
                before = f[7].replace('~', '|').ifEmpty { null }
            }
        }.getOrNull()
    }
}
