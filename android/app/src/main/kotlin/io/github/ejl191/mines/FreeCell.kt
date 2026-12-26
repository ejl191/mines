package io.github.ejl191.mines

/**
 * FreeCell as Windows plays it, with the same numbered deals.
 *
 * Four free cells, four home cells and eight columns. Cards that are no longer needed go home by
 * themselves after each move, and undo takes back one move with everything that followed from it.
 */
class FreeCell private constructor(val number: Int, val piles: List<MutableList<Card>>) {
    private var before: String? = null
    var moves = 0; private set
    /** The cards that the last move sent home by themselves, in order. */
    var homeward = listOf<Card>(); private set

    val left get() = 52 - HOMES.sumOf { piles[it].size }
    val won get() = left == 0
    val canUndo get() = before != null && !won
    val started get() = moves > 0

    /** How many cards at the end of a column run down in alternate colours. */
    fun run(pile: Int): Int {
        val p = piles[pile]
        if (pile !in COLUMNS) return minOf(1, p.size)
        var n = minOf(1, p.size)
        while (n < p.size && follows(p[p.size - n], p[p.size - n - 1])) n++
        return n
    }
    private fun follows(card: Card, on: Card) = card.red != on.red && card.rank == on.rank - 1

    /** Cards really move one at a time, so how many can go together depends on the empty places. */
    fun room(to: Int): Int {
        val free = CELLS.count { piles[it].isEmpty() }
        val empty = COLUMNS.count { it != to && piles[it].isEmpty() }
        return (free + 1) shl empty
    }

    /** How many cards come along when the one at [index] is picked up, or 0 if it stays put. */
    fun lift(pile: Int, index: Int): Int {
        val n = piles[pile].size - index
        return if (won || pile in HOMES || index < 0 || n < 1 || n > run(pile)) 0 else n
    }

    /** Whether the cards belong there, never mind whether there is room to move so many. */
    fun belongs(from: Int, count: Int, to: Int): Boolean {
        if (from == to || count < 1 || count > run(from) || from in HOMES) return false
        val card = piles[from][piles[from].size - count]
        val top = piles[to].lastOrNull()
        return when (to) {
            in CELLS -> count == 1 && top == null
            in HOMES -> count == 1 && if (top == null) card.rank == 1 else top.suit == card.suit && top.rank == card.rank - 1
            else -> top == null || follows(card, top)
        }
    }
    fun fits(from: Int, count: Int, to: Int) = belongs(from, count, to) && (to !in COLUMNS || count <= room(to))

    /** How many cards from the end of [from] belong on the column [to], or 0. */
    fun wanted(from: Int, to: Int) = (1..run(from)).firstOrNull { belongs(from, it, to) } ?: 0

    /** The home cell that the last card of a pile can go to. */
    fun home(from: Int) = HOMES.firstOrNull { belongs(from, 1, it) }

    fun move(from: Int, count: Int, to: Int): Boolean {
        if (won || !fits(from, count, to)) return false
        before = Piles.write(piles)
        piles[to] += piles[from].takeLastOff(count)
        moves++
        homeward = buildList {
            while (true) {
                val p = (CELLS + COLUMNS).firstOrNull { spare(it) } ?: break
                val card = piles[p].takeLastOff(1).single()
                piles[HOMES.first { h -> piles[h].lastOrNull().let { if (it == null) card.rank == 1 else it.suit == card.suit } }] += card
                add(card)
            }
        }
        return true
    }
    /** Whether the last card can go home and nothing still out could need to be put on it. */
    private fun spare(pile: Int): Boolean {
        val card = piles[pile].lastOrNull() ?: return false
        if (home(pile) == null) return false
        return card.rank <= 2 || Suit.entries.filter { it.red != card.red }.all { s -> (HOMES.find { h -> piles[h].firstOrNull()?.suit == s }?.let { piles[it].size } ?: 0) >= card.rank - 1 }
    }

    fun toCell(from: Int) = CELLS.firstOrNull { piles[it].isEmpty() }?.let { from in COLUMNS && move(from, 1, it) } == true

    fun undo(): Boolean {
        if (!canUndo) return false
        Piles.read(before!!).forEachIndexed { n, p -> piles[n].clear(); piles[n] += p }
        before = null
        homeward = emptyList()
        moves = maxOf(1, moves - 1) // the game has still been begun
        return true
    }

    /** How many different moves there are: none means the game is lost, and one is worth a warning. */
    fun choices(): Int {
        val cell = CELLS.any { piles[it].isEmpty() }
        val gap = COLUMNS.any { piles[it].isEmpty() }
        return (CELLS + COLUMNS).filter { piles[it].isNotEmpty() }.sumOf { from ->
            val own = from in COLUMNS && piles[from].size == 1 // moving a lone card to another gap changes nothing
            COLUMNS.count { piles[it].isNotEmpty() && wanted(from, it).let { n -> n in 1..room(it) } } +
                (if (home(from) != null) 1 else 0) + (if (cell && from in COLUMNS) 1 else 0) + (if (gap && !own) 1 else 0)
        }
    }

    fun restart() = deal(number)
    fun save() = "$number|$moves|${Piles.write(piles)}|${before ?: ""}"

    companion object {
        val CELLS = 0..3
        val HOMES = 4..7
        val COLUMNS = 8..15
        const val LAST = 1_000_000

        /** The deal every Windows gives this number, from the random numbers of Microsoft's C library. */
        fun deal(number: Int): FreeCell {
            require(number in 1..LAST)
            val deck = (1..13).flatMap { r -> Suit.entries.map { Card(it, r).faceUp } }.toMutableList()
            val piles = List(16) { mutableListOf<Card>() }
            var seed = number
            for (n in 0..51) {
                seed = seed * 214013 + 2531011
                val at = (seed ushr 16 and 0x7FFF) % deck.size
                piles[COLUMNS.first + n % 8] += deck[at]
                deck[at] = deck.last()
                deck.removeAt(deck.lastIndex)
            }
            return FreeCell(number, piles)
        }

        fun load(s: String?): FreeCell? = runCatching {
            val f = s!!.split('|')
            fun whole(p: List<List<Card>>) = p.size == 16 && p.flatten().map { it.code }.sorted() == Card.deck().map { it.faceUp.code }.sorted()
            FreeCell(f[0].toInt(), Piles.read(f[2])).apply {
                check(number in 1..LAST && whole(piles))
                moves = f[1].toInt()
                if (f[3].isNotEmpty()) before = f[3].also { check(whole(Piles.read(it))) }
            }
        }.getOrNull()
    }
}
