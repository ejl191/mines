package io.github.ejl191.mines

/** Pegged: jump pegs over one another until only one is left, best of all in the middle. Holes are numbered along the lines of a 7 by 7 square. */
class Pegged(val pattern: Pattern) {
    /** The traditional starting patterns, from the easiest. */
    enum class Pattern(val label: String, map: String) {
        CROSS("Cross", "  ... /  .o. / .ooo. /...o.../...o.../  ... /  ... "),
        PLUS("Plus", "  ... /  .o. /...o.../.ooooo./...o.../  .o. /  ... "),
        FIREPLACE("Fireplace", "  ooo /  ooo /..ooo../..o.o../......./  ... /  ... "),
        UP_ARROW("Up Arrow", "  .o. /  ooo /.ooooo./...o.../...o.../  ooo /  ooo "),
        PYRAMID("Pyramid", "  ... /  .o. /..ooo../.ooooo./ooooooo/  ... /  ... "),
        DIAMOND("Diamond", "  .o. /  ooo /.ooooo./ooo.ooo/.ooooo./  ooo /  .o. "),
        SOLITAIRE("Solitaire", "  ooo /  ooo /ooooooo/ooo.ooo/ooooooo/  ooo /  ooo ");
        val pegs = map.split('/').foldIndexed(0L) { y, all, row -> row.foldIndexed(all) { x, sum, c -> if (c == 'o') sum or at(y * 7 + x) else sum } }
        val count = java.lang.Long.bitCount(pegs)
    }

    var pegs = pattern.pegs; private set
    /** Each jump as where it was from and to. */
    private val moves = mutableListOf<Pair<Int, Int>>()
    val started get() = moves.isNotEmpty()
    /** Whether this game is in the statistics. */
    var counted = false

    fun has(hole: Int) = pegs and at(hole) != 0L
    val left get() = java.lang.Long.bitCount(pegs)
    fun jumps(from: Int) = if (!has(from)) emptyList() else JUMPS[from].filter { (over, to) -> has(over) && !has(to) }.map { it.second }
    val over get() = HOLES.all { jumps(it).isEmpty() }
    val won get() = left == 1
    val perfect get() = pegs == at(MIDDLE)

    fun move(from: Int, to: Int): Boolean {
        if (to !in jumps(from)) return false
        flip(from, to); moves += from to to
        return true
    }
    fun undo(): Pair<Int, Int>? = moves.removeLastOrNull()?.also { (from, to) -> flip(from, to) }
    private fun flip(from: Int, to: Int) { pegs = pegs xor at(from) xor at((from + to) / 2) xor at(to) }

    fun save() = "$pattern|$counted|${moves.joinToString(".") { "${it.first * 49 + it.second}" }}"

    companion object {
        const val MIDDLE = 24
        fun at(hole: Int) = 1L shl hole
        val HOLES = (0..48).filter { it % 7 in 2..4 || it / 7 in 2..4 }
        private val JUMPS = List(49) { h -> listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1).mapNotNull { (dx, dy) ->
            val x = h % 7 + 2 * dx; val y = h / 7 + 2 * dy
            if (h in HOLES && x in 0..6 && y in 0..6 && y * 7 + x in HOLES) h + dx + 7 * dy to y * 7 + x else null
        } }
        private fun <T> MutableList<T>.removeLastOrNull() = if (isEmpty()) null else removeAt(lastIndex)
        fun load(s: String?): Pegged? = runCatching {
            val (pattern, counted, moves) = s!!.split('|')
            Pegged(Pattern.valueOf(pattern)).apply {
                if (moves.isNotEmpty()) for (m in moves.split('.')) m.toInt().let { check(move(it / 49, it % 49)) }
                this.counted = counted.toBoolean()
            }
        }.getOrNull()
    }
}
