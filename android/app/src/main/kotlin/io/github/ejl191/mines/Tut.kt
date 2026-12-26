package io.github.ejl191.mines

import kotlin.random.Random

/**
 * Tut's Tomb: take the pyramid apart in pairs that add up to 13, with kings going alone.
 * The deck is dealt three cards at a time, and turned over as often as you like.
 * As in the original, a card counts as uncovered if the only card on it is the one it is paired with.
 */
class Tut private constructor(private val tomb: MutableList<Card?>, private val stock: MutableList<Card>, private val used: MutableList<Card>) {
    /** The cards of the pyramid from the top, null where one has been taken. */
    val cards: List<Card?> get() = tomb
    /** The cards still to deal; the last is next. */
    val deck: List<Card> get() = stock
    val waste: List<Card> get() = used
    private val moves = mutableListOf<String>()
    val started get() = moves.isNotEmpty()
    var counted = false

    val left get() = tomb.count { it != null }
    val won get() = left == 0
    /** The cards that have been taken, in order. */
    val gone: List<Card> get() = moves.filter { ':' in it }.flatMap { m -> m.split(':').map { it.toInt() }.let { (a, b, ca, cb) -> if (b < 0) listOf(Card(ca)) else listOf(Card(ca), Card(cb)) } }
    /** The card at a place of the pyramid, or [WASTE] or the one [UNDER] it. */
    fun card(place: Int): Card? = when (place) { WASTE -> used.lastOrNull(); UNDER -> used.getOrNull(used.size - 2); else -> tomb[place] }
    private fun free(place: Int, but: Int) = when (place) {
        WASTE -> used.isNotEmpty()
        UNDER -> but == WASTE && used.size > 1
        else -> tomb[place] != null && COVERS[place].all { tomb[it] == null || it == but }
    }
    fun isFree(place: Int) = free(place, -1)
    fun isKing(place: Int) = isFree(place) && card(place)!!.rank == 13
    fun match(a: Int, b: Int) = a != b && free(a, b) && free(b, a) && card(a)!!.rank + card(b)!!.rank == 13

    /** Everything that can be taken now: pairs, and kings with -1. */
    fun options(): List<Pair<Int, Int>> = (0..UNDER).filter(::isKing).map { it to -1 } + (0..UNDER).flatMap { a -> (a + 1..UNDER).filter { match(a, it) }.map { a to it } }
    /** Nothing can be taken, however often the deck is dealt. */
    val stuck: Boolean get() {
        if (won) return false
        val g = Tut(tomb.toMutableList(), stock.toMutableList(), used.toMutableList())
        repeat(2 * (stock.size + used.size) / 3 + 5) { if (g.options().isNotEmpty()) return false; g.turn() }
        return true
    }

    fun take(a: Int, b: Int = -1): Boolean {
        if (if (b < 0) !isKing(a) else !match(a, b)) return false
        moves += "$a:$b:${card(a)!!.code}:${if (b < 0) 0 else card(b)!!.code}"
        for (p in listOf(a, b)) if (p >= WASTE) used.removeAt(used.lastIndex) else if (p >= 0) tomb[p] = null
        return true
    }
    /** Deal three cards, or turn the pile over when there are none left. */
    fun turn(): Boolean {
        if (won || stock.isEmpty() && used.isEmpty()) return false
        if (stock.isEmpty()) { stock += used.reversed().map { it.faceDown }; used.clear(); moves += "f" }
        else { val n = minOf(3, stock.size); repeat(n) { used += stock.removeAt(stock.lastIndex).faceUp }; moves += "$n" }
        return true
    }
    val canUndo get() = started && !won
    fun undo(): Boolean {
        if (!canUndo) return false
        val m = moves.removeAt(moves.lastIndex)
        if (m == "f") { used += stock.reversed().map { it.faceUp }; stock.clear() }
        else if (':' !in m) repeat(m.toInt()) { stock += used.removeAt(used.lastIndex).faceDown }
        else {
            val (a, b, ca, cb) = m.split(':').map { it.toInt() }
            // The lower of two cards from the pile goes back first.
            for ((p, code) in listOf(a to ca, b to cb).sortedByDescending { it.first }) if (p >= WASTE) used += Card(code) else if (p >= 0) tomb[p] = Card(code)
        }
        return true
    }

    fun save() = "$counted|${moves.joinToString(",")}|${tomb.joinToString(".") { "${it?.code ?: -1}" }}|${Piles.write(listOf(stock, used))}"

    companion object {
        const val WASTE = 28
        const val UNDER = 29
        /** The line of each card from the top, and its place in the line. */
        val PLACES = (0..6).flatMap { r -> (0..r).map { it to r } }
        private val COVERS = PLACES.map { (x, r) -> PLACES.indices.filter { PLACES[it].second == r + 1 && PLACES[it].first in x..x + 1 } }

        fun deal(random: Random = Random.Default): Tut {
            val deck = shuffled(Card.deck(), random)
            return Tut(deck.takeLastOff(28).mapTo(mutableListOf()) { it.faceUp }, deck, mutableListOf())
        }
        fun load(s: String?): Tut? = runCatching {
            val (counted, moves, tomb, piles) = s!!.split('|')
            val (stock, used) = Piles.read(piles)
            Tut(tomb.split('.').mapTo(mutableListOf()) { n -> n.toInt().takeIf { it >= 0 }?.let(::Card) }, stock, used).apply {
                check(this.tomb.size == 28)
                this.counted = counted.toBoolean(); if (moves.isNotEmpty()) this.moves += moves.split(',')
            }
        }.getOrNull()
    }
}
