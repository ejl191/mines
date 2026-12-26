package io.github.ejl191.mines

/** Klotski: slide the blocks about until the big one can leave by the gap in the bottom edge. Moving one block, however far, is one move. */
class Klotski(val number: Int) {
    /** [best] is the fewest moves that will do, and [exit] the column of the gap. A letter for each block, with X for the one to get out. */
    class Level(val name: String, val best: Int, val exit: Int, map: String) {
        internal val rows = map.split('/')
        val width = rows[0].length
        val height = rows.size
    }
    /** A block: which squares it covers, from its top left corner. */
    class Block(val cells: List<Pair<Int, Int>>, val main: Boolean) {
        val width = cells.maxOf { it.first } + 1
        val height = cells.maxOf { it.second } + 1
    }

    val level = LEVELS[number]
    val blocks: List<Block>
    private val spots: IntArray
    init {
        val at = LinkedHashMap<Char, MutableList<Pair<Int, Int>>>()
        level.rows.forEachIndexed { y, row -> row.forEachIndexed { x, c -> if (c != '.') at.getOrPut(c) { mutableListOf() } += x to y } }
        val corners = at.values.map { b -> b.minOf { it.first } to b.minOf { it.second } }
        blocks = at.entries.mapIndexed { n, (c, b) -> Block(b.map { (x, y) -> x - corners[n].first to y - corners[n].second }, c == 'X') }
        spots = IntArray(blocks.size) { corners[it].second * level.width + corners[it].first }
    }
    fun x(block: Int) = spots[block] % level.width
    fun y(block: Int) = spots[block] / level.width
    val main = blocks.indexOfFirst { it.main }
    val won get() = x(main) == level.exit && y(main) == level.height - 2

    /** Each move: the block, and where it was. */
    private val before = mutableListOf<Pair<Int, Int>>()
    val moves get() = before.size
    var counted = false

    private fun fits(block: Int, x: Int, y: Int): Boolean {
        val taken = blocks.indices.filter { it != block }.flatMap { b -> blocks[b].cells.map { (cx, cy) -> (y(b) + cy) * level.width + x(b) + cx } }
        return blocks[block].cells.all { (cx, cy) -> x + cx in 0 until level.width && y + cy in 0 until level.height && (y + cy) * level.width + x + cx !in taken }
    }
    fun can(block: Int, dx: Int, dy: Int) = fits(block, x(block) + dx, y(block) + dy)
    /** Slide a block one square. Several slides of the same block, one after another, are one move, and none if it ends up where it was. */
    fun slide(block: Int, dx: Int, dy: Int): Boolean {
        if (won || !can(block, dx, dy)) return false
        if (before.lastOrNull()?.first != block) before += block to spots[block]
        spots[block] += dx + dy * level.width
        if (before.last().second == spots[block]) before.removeAt(before.lastIndex)
        return true
    }
    fun undo(): Boolean {
        if (before.isEmpty() || won) return false
        val (block, at) = before.removeAt(before.lastIndex)
        spots[block] = at
        return true
    }

    fun save() = "$number|$counted|${spots.joinToString(",")}|${before.joinToString(",") { "${it.first * 64 + it.second}" }}"

    companion object {
        val LEVELS = listOf(
            Level("Doorstep", 8, 1, "ABCC/AXXD/EXX./EF.G/H.IJ"),
            Level("Garden Gate", 9, 1, "ABCD/EXXD/EXXF/.GHF/..IJ"),
            Level("Side Door", 10, 1, "ABB./AXXC/DXX./EFGH/EI.H"),
            Level("Courtyard", 13, 3, "AAB.C/A.DXX/EFGXX/EFHIJ/.KHLL"),
            Level("Corner Shop", 16, 1, "XXA./XXBB/.C.B/DEFG/DHIG"),
            Level("Staircase", 19, 1, "AAXX/B.XX/CDE./CDFG/.HFG"),
            Level("Bookcase", 23, 1, "AXXB/AXXC/DEF./GE.H/.IIH"),
            Level("Market Square", 26, 3, "AXXBB/CXXDE/F.GDD/FH.IJ/KLMNN"),
            Level("Drawbridge", 30, 1, "XX../XXAA/BCDE/FCDG/F.HH"),
            Level("Narrow Hall", 34, 1, "AXXB/AXXC/.DEE/FDGG/..HH"),
            Level("Town Hall", 37, 3, "XXABB/XXA../CC.DD/EFGHD/EIIJJ"),
            Level("Canal Lock", 42, 1, ".XXA/BXXA/..CD/EFGG/EFHH"),
            Level("Back Alley", 47, 1, "XXA./XXAB/..CB/DDCC/EFGH"),
            Level("Clock Tower", 52, 1, "XXAB/XXCB/DEFF/GE.H/.IJJ"),
            Level("Railway Yard", 57, 0, "ABCDD/AXX.E/FXXEE/FG.HH/.GIIH"),
            Level("Signal Box", 62, 1, "ABXX/A.XX/CDEF/GHIF/GHH."),
            Level("Old Harbour", 68, 1, "ABBC/DXXE/DXXE/FFGG/HI.."),
            Level("Crooked House", 73, 1, ".AXX/BCXX/BCD./EEDF/GG.F"),
            Level("Red Donkey", 81, 1, "AXXB/AXXB/CDDE/CFGE/H..I"),
            Level("Stone Bridge", 88, 1, "ABXX/CDXX/.DEF/GGEF/HHI."),
            Level("Warehouse", 93, 0, "XXAAB/XXCDB/EE.D./FEGHH/IIJKK"),
            Level("Cellar", 104, 1, "A.XX/B.XX/CCDE/FDDE/FGHI"),
            Level("Mountain Pass", 118, 1, "ABXX/ACXX/DEFF/GEH./G.II"),
            Level("Labyrinth", 125, 1, "XXAB/XXAB/CC../DD.E/DFFG"),
        )
        fun load(s: String?): Klotski? = runCatching {
            val (number, counted, spots, before) = s!!.split('|')
            Klotski(number.toInt()).apply {
                val at = spots.split(',').map { it.toInt() }
                check(at.size == blocks.size)
                at.forEachIndexed { n, v -> this.spots[n] = v }
                check(blocks.indices.all { fits(it, x(it), y(it)) })
                if (before.isNotEmpty()) this.before += before.split(',').map { it.toInt().let { v -> v / 64 to v % 64 } }
                this.counted = counted.toBoolean()
            }
        }.getOrNull()
    }
}
