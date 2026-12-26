package io.github.ejl191.mines

import kotlin.math.abs
import kotlin.random.Random

/**
 * Golf: seven rows of five cards, to be cleared by playing cards one above or below the last, whatever their suits.
 * Nothing goes on a king, and an ace only next to a 2. The cards left at the end are the score, so fewer is better.
 */
class Golf private constructor(private val rows: List<MutableList<Card>>, private val stock: MutableList<Card>, private val used: MutableList<Card>) {
    val columns: List<List<Card>> get() = rows
    /** The cards still to turn; the last is next. */
    val deck: List<Card> get() = stock
    val waste: List<Card> get() = used
    /** The columns that were played from, or [TURN]. */
    private val moves = mutableListOf<Int>()
    val started get() = moves.isNotEmpty()
    /** Whether this deal is in the statistics. */
    var counted = false

    val left get() = rows.sumOf { it.size }
    val cleared get() = left == 0
    fun can(column: Int) = rows[column].isNotEmpty() && used.last().rank != 13 && abs(rows[column].last().rank - used.last().rank) == 1
    val over get() = cleared || (stock.isEmpty() && rows.indices.none(::can))
    val canUndo get() = started && !over

    fun take(column: Int): Boolean {
        if (!can(column)) return false
        used += rows[column].takeLastOff(1)
        moves += column
        return true
    }
    fun turn(): Boolean {
        if (stock.isEmpty() || over) return false
        used += stock.removeAt(stock.lastIndex).faceUp
        moves += TURN
        return true
    }
    fun undo(): Boolean {
        if (!canUndo) return false
        val from = moves.removeAt(moves.lastIndex); val card = used.removeAt(used.lastIndex)
        if (from == TURN) stock += card.faceDown else rows[from] += card
        return true
    }

    fun save() = "$counted|${moves.joinToString(".")}|${Piles.write(rows + listOf(stock, used))}"

    companion object {
        const val TURN = 7
        fun deal(random: Random = Random.Default): Golf {
            val deck = shuffled(Card.deck(), random)
            val rows = List(7) { deck.takeLastOff(5).mapTo(mutableListOf()) { it.faceUp } }
            return Golf(rows, deck, mutableListOf()).apply { used += stock.removeAt(stock.lastIndex).faceUp }
        }
        fun load(s: String?): Golf? = runCatching {
            val (counted, moves, piles) = s!!.split('|')
            val p = Piles.read(piles)
            check(p.size == 9 && p.sumOf { it.size } == 52 && p[8].isNotEmpty())
            Golf(p.take(7), p[7], p[8]).apply { this.counted = counted.toBoolean(); if (moves.isNotEmpty()) this.moves += moves.split('.').map { it.toInt() } }
        }.getOrNull()
    }
}
