package io.github.ejl191.mines

import kotlin.random.Random

/**
 * Spider as Windows plays it: two decks in ten columns, 500 points to begin with, one off for each
 * move or undo and 100 on for each suit finished. Undo reaches back as far as the last deal.
 */
class Spider private constructor(val suits: Int, val piles: List<MutableList<Card>>, private val first: String) {
    var score = 500; private set
    var moves = 0; private set
    private val past = ArrayDeque<String>()

    val stock get() = piles[STOCK]
    /** One king to ace run for each finished suit, thirteen cards at a time. */
    val done get() = piles[DONE]
    val suitsDone get() = done.size / 13
    val won get() = suitsDone == 8
    val canUndo get() = past.isNotEmpty() && !won
    val started get() = moves > 0 || stock.size < 50
    val gapped get() = COLUMNS.any { piles[it].isEmpty() }

    /** How many cards come along when the card at [index] is picked up: a run of one suit, or 0. */
    fun lift(col: Int, index: Int): Int {
        val p = piles[col]
        if (col !in COLUMNS || index !in p.indices || !p[index].up) return 0
        for (i in index until p.lastIndex) if (p[i].suit != p[i + 1].suit || p[i].rank != p[i + 1].rank + 1) return 0
        return p.size - index
    }
    /** The longest run that can be lifted from a column. */
    fun run(col: Int): Int { var n = 0; while (lift(col, piles[col].size - n - 1) > 0) n++; return n }

    fun fits(from: Int, count: Int, to: Int): Boolean {
        if (from == to || to !in COLUMNS || count < 1) return false
        val top = piles[to].lastOrNull() ?: return true
        return top.rank == piles[from][piles[from].size - count].rank + 1
    }

    fun move(from: Int, count: Int, to: Int): Boolean {
        if (lift(from, piles[from].size - count) != count || !fits(from, count, to)) return false
        past.addLast(Piles.write(piles))
        piles[to] += piles[from].takeLastOff(count)
        score--; moves++
        settle(to); settle(from)
        return true
    }

    /** Take away a finished suit and turn up what is under it. */
    private fun settle(col: Int) {
        val p = piles[col]
        if (p.size >= 13 && p[p.size - 13].rank == 13 && lift(col, p.size - 13) == 13) { done += p.takeLastOff(13); score += 100 }
        if (p.isNotEmpty() && !p.last().up) p[p.lastIndex] = p.last().faceUp
    }

    /** One card on every column. Not allowed while a column is empty. */
    fun deal(): Boolean {
        if (stock.isEmpty() || gapped) return false
        for (c in COLUMNS) piles[c] += stock.removeAt(stock.lastIndex).faceUp
        for (c in COLUMNS) settle(c)
        past.clear()
        return true
    }

    fun undo(): Boolean {
        if (!canUndo) return false
        val suitsWere = suitsDone
        Piles.read(past.removeLast()).forEachIndexed { n, p -> piles[n].clear(); piles[n] += p }
        score -= 1 + 100 * (suitsWere - suitsDone); moves++
        return true
    }

    class Hint(val from: Int, val count: Int, val to: Int)
    /** Moves worth showing, best first. Leaves out moves that only shuffle cards about. */
    fun hints(): List<Hint> = COLUMNS.flatMap { from ->
        val p = piles[from]
        val n = run(from)
        COLUMNS.filter { fits(from, n, it) }.mapNotNull { to ->
            val card = p[p.size - n]
            val onto = piles[to].lastOrNull()
            val under = p.getOrNull(p.size - n - 1)
            val same = onto?.suit == card.suit
            val worth = when {
                onto == null -> if (under == null) null else 0
                same -> 3 * 13 + n
                under != null && under.up && under.rank == card.rank + 1 -> null
                under == null || !under.up -> 2 * 13
                else -> 13
            }
            worth?.let { it to Hint(from, n, to) }
        }
    }.sortedByDescending { it.first }.map { it.second }

    /** The same cards again, from the start. */
    fun restart() = Spider(suits, Piles.read(first), first)

    fun save() = listOf(suits, score, moves, Piles.write(piles), first, past.joinToString(";")).joinToString("|")

    companion object {
        val COLUMNS = 0..9
        const val STOCK = 10
        const val DONE = 11

        fun deal(suits: Int, random: Random = Random.Default): Spider {
            val used = when (suits) { 1 -> listOf(Suit.SPADES); 2 -> listOf(Suit.SPADES, Suit.HEARTS); else -> Suit.entries }
            val cards = shuffled((0 until 8 / used.size).flatMap { copy -> used.flatMap { s -> (1..13).map { Card(s, it, copy) } } }, random)
            val piles = List(12) { mutableListOf<Card>() }
            for (c in COLUMNS) {
                piles[c] += cards.takeLastOff(if (c < 4) 6 else 5)
                piles[c][piles[c].lastIndex] = piles[c].last().faceUp
            }
            piles[STOCK] += cards
            return Spider(used.size, piles, Piles.write(piles))
        }

        fun load(s: String?): Spider? = runCatching {
            val f = s!!.split('|')
            Spider(f[0].toInt(), Piles.read(f[3]), f[4]).apply {
                check(piles.size == 12 && piles.flatten().distinctBy { it.id }.size == 104)
                score = f[1].toInt(); moves = f[2].toInt()
                if (f[5].isNotEmpty()) past += f[5].split(';')
            }
        }.getOrNull()
    }
}
