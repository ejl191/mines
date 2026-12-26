package io.github.ejl191.mines

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.random.Random

/** Tic Tac Drop: balls fall to the bottom of a grid, and the first to get enough of them in a straight line wins. */
class TicTacDrop(val shape: Shape, val rows: Int, val columns: Int, val need: Int) {
    enum class Shape(val label: String) { RECTANGLE("Rectangle"), TRIANGLE("Triangle"), DIAMOND("Diamond") }

    /** The first and last row of each column that is part of the grid. */
    val top = IntArray(columns); val bottom = IntArray(columns)
    init {
        for (c in 0 until columns) {
            val out = abs(2 * c - (columns - 1)) / max(1, columns - 1).toDouble()
            when (shape) {
                Shape.RECTANGLE -> { top[c] = 0; bottom[c] = rows - 1 }
                Shape.TRIANGLE -> { top[c] = (out * (rows - 1)).roundToInt(); bottom[c] = rows - 1 }
                Shape.DIAMOND -> { top[c] = (out * (rows - 1) / 2).toInt(); bottom[c] = rows - 1 - top[c] }
            }
        }
    }
    fun inside(cell: Int) = (cell / columns) in top[cell % columns]..bottom[cell % columns]
    /** Every straight line that would win. */
    internal val lines: List<IntArray> = buildList {
        for (y in 0 until rows) for (x in 0 until columns) for ((dx, dy) in listOf(1 to 0, 0 to 1, 1 to 1, -1 to 1)) {
            val ex = x + dx * (need - 1); val ey = y + dy * (need - 1)
            if (ex !in 0 until columns || ey !in 0 until rows) continue
            val line = IntArray(need) { (y + it * dy) * columns + x + it * dx }
            if (line.all(::inside)) add(line)
        }
    }
    val possible get() = lines.isNotEmpty()

    /** 0 where there is no ball, or whose it is, 1 or 2. */
    val cells = IntArray(rows * columns)
    private val played = mutableListOf<Int>()
    val moves: List<Int> get() = played
    /** Whose turn it is. */
    val turn get() = played.size % 2 + 1
    val started get() = played.isNotEmpty()
    var counted = false

    /** The square a ball dropped in this column would come to, or -1. */
    fun landing(column: Int): Int { for (y in bottom[column] downTo top[column]) if (cells[y * columns + column] == 0) return y * columns + column; return -1 }
    fun can(column: Int) = column in 0 until columns && !over && landing(column) >= 0
    val line: IntArray? get() = if (played.isEmpty()) null else lines.firstOrNull { l -> cells[l[0]] != 0 && l.all { cells[it] == cells[l[0]] } }
    /** 0 while nobody has won. */
    val winner get() = line?.let { cells[it[0]] } ?: 0
    val full get() = (0 until columns).all { landing(it) < 0 }
    val over get() = winner != 0 || full

    fun play(column: Int): Int {
        if (!can(column)) return -1
        val to = landing(column)
        cells[to] = turn; played += column
        return to
    }
    /** Take back the last ball; says where it was. */
    fun undo(): Int {
        if (played.isEmpty()) return -1
        val c = played.removeAt(played.lastIndex)
        val at = (landing(c).let { if (it < 0) top[c] - 1 else it / columns } + 1) * columns + c
        cells[at] = 0
        return at
    }
    fun save() = "$shape|$rows|$columns|$need|$counted|${played.joinToString("")}"
    fun fresh() = TicTacDrop(shape, rows, columns, need)

    /* ---------- The phone's moves ---------- */

    /** A column for whoever's turn it is, at skill 0 to 2. */
    fun best(skill: Int, random: Random = Random.Default, most: Int = 500_000): Int {
        val open = (0 until columns).filter(::can)
        val wins = open.filter { ends(it, turn) }
        val saves = open.filter { ends(it, 3 - turn) }
        // A beginner does not always look.
        if (wins.isNotEmpty() && (skill > 0 || random.nextInt(4) > 0)) return wins.random(random)
        if (saves.isNotEmpty() && (skill > 0 || random.nextInt(3) > 0)) return saves.random(random)
        if (skill == 0) return open.random(random)
        val s = Search(most)
        var best = open
        for (depth in 1..(if (skill == 1) 3 else 24)) {
            val scores = open.sortedBy { if (it in best) 0 else 1 }.map { c -> val at = landing(c); s.put(at, turn); val v = -s.look(depth - 1, -WIN, WIN, 3 - turn); s.take(at, turn); c to v }
            if (s.out) break
            val top = scores.maxOf { it.second }
            best = scores.filter { it.second == top }.map { it.first }
            if (abs(top) > WIN / 2) break
        }
        return best.minBy { abs(2 * it - (columns - 1)) * 2 + random.nextInt(2) }
    }
    private fun ends(column: Int, who: Int): Boolean { val at = landing(column); return lines.any { l -> at in l && l.all { it == at || cells[it] == who } } }

    /** Looks ahead, keeping count of how full each line is for both sides. */
    private inner class Search(private val most: Int) {
        private val through = Array(cells.size) { c -> lines.indices.filter { c in lines[it] }.toIntArray() }
        private val count = Array(3) { who -> IntArray(lines.size) { l -> lines[l].count { cells[it] == who } } }
        private val order = (0 until columns).sortedBy { abs(2 * it - (columns - 1)) }.toIntArray()
        private var nodes = 0
        private var done = false
        val out get() = nodes > most
        fun put(at: Int, who: Int) { cells[at] = who; for (l in through[at]) { count[who][l]++; if (count[who][l] == need) done = true } }
        fun take(at: Int, who: Int) { cells[at] = 0; for (l in through[at]) count[who][l]--; done = false }
        private fun worth(who: Int): Int {
            var sum = 0
            for (l in lines.indices) { val a = count[who][l]; val b = count[3 - who][l]; if (b == 0) sum += WORTH[a] else if (a == 0) sum -= WORTH[b] }
            return sum
        }
        fun look(depth: Int, low: Int, high: Int, who: Int): Int {
            // The last ball may have won. Sooner is better.
            if (done) return -(WIN - 100 + depth)
            if (++nodes > most) return 0
            if (depth == 0) return worth(who)
            var best = -WIN; var a = low; var moved = false
            for (c in order) {
                val at = landing(c)
                if (at < 0) continue
                moved = true
                put(at, who)
                val v = -look(depth - 1, -high, -a, 3 - who)
                take(at, who)
                if (v > best) best = v
                a = max(a, v)
                if (a >= high) break
            }
            return if (moved) best else 0
        }
    }

    companion object {
        private const val WIN = 1_000_000
        private val WORTH = intArrayOf(0, 1, 8, 40, 200, 0)
        val SIZES = 4..9
        val SKILLS = listOf("Beginner", "Intermediate", "Advanced")
        fun load(s: String?): TicTacDrop? = runCatching {
            val f = s!!.split('|')
            TicTacDrop(Shape.valueOf(f[0]), f[1].toInt(), f[2].toInt(), f[3].toInt()).apply {
                check(rows in SIZES && columns in SIZES && need in 3..5)
                for (c in f[5]) check(play(c - '0') >= 0)
                counted = f[4].toBoolean()
            }
        }.getOrNull()
    }
}
