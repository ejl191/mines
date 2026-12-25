package io.github.ejl191.mines

import kotlin.math.max
import kotlin.random.Random

enum class Scoring { STANDARD, VEGAS, NONE }

/**
 * Klondike as Windows plays it.
 *
 * Standard scoring: 10 for a card to a suit stack, 5 from the deck to a row, 5 for turning a card
 * over, -15 for taking one back off a suit stack, and for going through the deck again -100
 * (Draw One) or -20 after three times (Draw Three). A timed game loses 2 every ten seconds and
 * earns 700,000 / seconds at the end if it took more than 30.
 * Vegas: 52 to play, 5 back for each card on a suit stack, and one or three times through the deck.
 */
class Solitaire private constructor(
    val three: Boolean, val scoring: Scoring, val timed: Boolean, val piles: List<MutableList<Card>>,
) {
    var score = 0; private set
    var seconds = 0; private set
    var bonus = 0; private set
    /** The clock waits for the first move. */
    var started = false; private set
    /** How many cards of the deck lie side by side, face up. */
    var spread = 0; private set
    private var turned = 0
    private var before: Before? = null

    private class Before(val piles: String, val spread: Int, val turned: Int, val earned: Int)

    val stock get() = piles[STOCK]
    val waste get() = piles[WASTE]
    val won get() = SUITS.all { piles[it].size == 13 }
    val canUndo get() = before != null && !won
    /** Whether an empty deck may be turned over again. */
    val canTurn get() = scoring != Scoring.VEGAS || turned + 1 < if (three) 3 else 1

    private inline fun step(act: () -> Int) {
        val was = Piles.write(piles); val s = spread; val t = turned
        val old = score
        earn(act())
        started = true
        before = Before(was, s, t, score - old)
        if (won) finish()
    }
    private fun earn(n: Int) {
        score = when (scoring) { Scoring.NONE -> 0; Scoring.VEGAS -> score + n; Scoring.STANDARD -> max(0, score + n) }
    }
    private fun finish() {
        before = null
        if (scoring == Scoring.STANDARD && timed && seconds > 30) { bonus = 700_000 / seconds; score += bonus }
    }

    /** Tap on the deck: turn up one or three cards, or turn the whole deck back over. */
    fun draw(): Boolean {
        if (stock.isEmpty() && (waste.isEmpty() || !canTurn)) return false
        step {
            if (stock.isNotEmpty()) {
                val n = if (three) minOf(3, stock.size) else 1
                repeat(n) { waste += stock.removeAt(stock.lastIndex).faceUp }
                spread = n
                0
            } else {
                stock += waste.reversed().map { it.faceDown }
                waste.clear()
                spread = 0
                turned++
                if (scoring != Scoring.STANDARD) 0 else if (!three) -100 else if (turned >= 3) -20 else 0
            }
        }
        return true
    }

    /** Turn over the card at the end of a row. As in the original, that cannot be undone. */
    fun flip(row: Int): Boolean {
        val p = piles[row]
        if (row !in ROWS || p.isEmpty() || p.last().up) return false
        p[p.lastIndex] = p.last().faceUp
        if (scoring == Scoring.STANDARD) earn(5)
        started = true
        before = null
        return true
    }

    /** How many cards come along when the card at [index] is picked up, or 0 if it stays put. */
    fun lift(pile: Int, index: Int): Int {
        val p = piles[pile]
        if (won || pile == STOCK || index !in p.indices || !p[index].up) return 0
        return if (pile in ROWS || index == p.lastIndex) p.size - index else 0
    }

    fun fits(from: Int, count: Int, to: Int): Boolean {
        if (from == to || count < 1) return false
        val card = piles[from][piles[from].size - count]
        val top = piles[to].lastOrNull()
        return when (to) {
            in SUITS -> count == 1 && if (top == null) card.rank == 1 else top.suit == card.suit && top.rank == card.rank - 1
            in ROWS -> if (top == null) card.rank == 13 else top.up && top.red != card.red && top.rank == card.rank + 1
            else -> false
        }
    }

    fun move(from: Int, count: Int, to: Int): Boolean {
        if (lift(from, piles[from].size - count) != count || !fits(from, count, to)) return false
        step { shift(from, count, to) }
        return true
    }

    private fun shift(from: Int, count: Int, to: Int): Int {
        piles[to] += piles[from].takeLastOff(count)
        if (from == WASTE) spread = max(spread - 1, minOf(1, waste.size))
        val up = to in SUITS && from !in SUITS
        val back = from in SUITS && to !in SUITS
        return if (scoring == Scoring.VEGAS) { if (up) 5 else if (back) -5 else 0 }
        else if (up) 10 else if (back) -15 else if (from == WASTE) 5 else 0
    }

    private fun home(from: Int) = piles[from].lastOrNull()?.takeIf { it.up }?.let { SUITS.find { to -> fits(from, 1, to) } }

    /** Double tap: send the last card of a pile to its suit stack. */
    fun sendHome(from: Int): Boolean = from !in SUITS && from != STOCK && home(from)?.let { move(from, 1, it) } == true

    /** The original's right click: send home every card that can go. */
    fun sendAllHome(): Boolean {
        val sources = ROWS + WASTE
        if (sources.none { home(it) != null }) return false
        step {
            var n = 0
            while (true) { val from = sources.find { home(it) != null } ?: break; n += shift(from, 1, home(from)!!) }
            n
        }
        return true
    }

    fun undo(): Boolean {
        val b = before ?: return false
        restore(b.piles)
        spread = b.spread; turned = b.turned
        earn(-b.earned)
        before = null
        return true
    }
    private fun restore(s: String) = Piles.read(s).forEachIndexed { n, p -> piles[n].clear(); piles[n] += p }

    /** A second has gone by. */
    fun tick() {
        if (!started || won) return
        seconds++
        if (timed && scoring == Scoring.STANDARD && seconds % 10 == 0) earn(-2)
    }

    fun save() = listOf(three, scoring, timed, score, seconds, bonus, started, spread, turned, Piles.write(piles),
        before?.run { "$piles;$spread;$turned;$earned" } ?: "").joinToString("|")

    companion object {
        const val STOCK = 0
        const val WASTE = 1
        val SUITS = 2..5
        val ROWS = 6..12

        /** [bank] is the running total when Vegas scores are kept from game to game. */
        fun deal(three: Boolean, scoring: Scoring, timed: Boolean, bank: Int = 0, random: Random = Random.Default): Solitaire {
            val deck = shuffled(Card.deck(), random)
            val piles = List(13) { mutableListOf<Card>() }
            for (r in 0..6) for (n in 0..r) piles[ROWS.first + r] += deck.removeAt(deck.lastIndex).let { if (n == r) it.faceUp else it }
            piles[STOCK] += deck
            return Solitaire(three, scoring, timed, piles).apply { if (scoring == Scoring.VEGAS) score = bank - 52 }
        }

        fun load(s: String?): Solitaire? = runCatching {
            val f = s!!.split('|')
            Solitaire(f[0].toBoolean(), Scoring.valueOf(f[1]), f[2].toBoolean(), Piles.read(f[9])).apply {
                check(piles.size == 13 && piles.flatten().map { it.id }.sorted() == Card.deck().map { it.id }.sorted())
                score = f[3].toInt(); seconds = f[4].toInt(); bonus = f[5].toInt()
                started = f[6].toBoolean(); spread = f[7].toInt(); turned = f[8].toInt()
                if (f[10].isNotEmpty()) before = f[10].split(';').let { Before(it[0], it[1].toInt(), it[2].toInt(), it[3].toInt()) }
            }
        }.getOrNull()
    }
}
