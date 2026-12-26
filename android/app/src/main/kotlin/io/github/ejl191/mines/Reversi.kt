package io.github.ejl191.mines

enum class Skill(val label: String) { BEGINNER("Beginner"), NOVICE("Novice"), EXPERT("Expert"), MASTER("Master") }

/** Reversi against the computer. The person is red and plays first. Squares run 0 to 63, left to right and down. */
class Reversi private constructor(red: Long, blue: Long, turn: Boolean, begun: Boolean) {
    constructor() : this(at(28) or at(35), at(27) or at(36), true, false)

    /** One bit for each square. */
    var red = red; private set
    var blue = blue; private set
    /** Whether it is red's turn. */
    var redTurn = turn; private set
    var started = begun; private set

    val legal get() = if (redTurn) moves(red, blue) else moves(blue, red)
    val over get() = moves(red, blue) == 0L && moves(blue, red) == 0L
    val reds get() = red.countOneBits()
    val blues get() = blue.countOneBits()
    /** Red may pass when stuck, or to have blue begin. */
    val canPass get() = !over && (legal == 0L || (redTurn && !started))

    fun can(square: Int) = legal and at(square) != 0L

    /** Play a square, and say which discs turned over, or null if that is not allowed. */
    fun play(square: Int): Long? {
        if (!can(square)) return null
        val turned = if (redTurn) flips(red, blue, square) else flips(blue, red, square)
        if (redTurn) { red = red or turned or at(square); blue = blue and turned.inv() }
        else { blue = blue or turned or at(square); red = red and turned.inv() }
        redTurn = !redTurn
        started = true
        return turned
    }
    fun pass(): Boolean {
        if (!canPass) return false
        redTurn = !redTurn
        started = true
        return true
    }

    /** The move the computer would make for whoever's turn it is, or -1 if there is none. */
    fun best(skill: Skill): Int = if (redTurn) Thinker(skill).choose(red, blue) else Thinker(skill).choose(blue, red)

    fun save() = "$red|$blue|$redTurn|$started"

    private class Thinker(private val skill: Skill) {
        private val deep = when (skill) { Skill.BEGINNER -> 1; Skill.NOVICE -> 2; Skill.EXPERT -> 4; Skill.MASTER -> 6 }
        /** With this many squares left, play the rest out exactly. */
        private val end = when (skill) { Skill.BEGINNER -> 0; Skill.NOVICE -> 4; Skill.EXPERT -> 8; Skill.MASTER -> 11 }

        fun choose(me: Long, you: Long): Int {
            val left = 64 - (me or you).countOneBits()
            val exact = left <= end
            var best = -1; var alpha = -FAR
            for (s in order(moves(me, you))) {
                val turned = flips(me, you, s)
                val v = -search(you and turned.inv(), me or turned or at(s), if (exact) 64 else deep - 1, -FAR, -alpha, exact)
                if (v > alpha) { alpha = v; best = s }
            }
            return best
        }

        private fun search(me: Long, you: Long, depth: Int, low: Int, high: Int, exact: Boolean, passed: Boolean = false): Int {
            if (depth == 0) return worth(me, you)
            val all = moves(me, you)
            if (all == 0L) return if (passed) (me.countOneBits() - you.countOneBits()) * WIN else -search(you, me, depth, -high, -low, exact, true)
            var alpha = low
            for (s in order(all)) {
                val turned = flips(me, you, s)
                val v = -search(you and turned.inv(), me or turned or at(s), depth - 1, -high, -alpha, exact)
                if (v > alpha) { alpha = v; if (alpha >= high) break }
            }
            return alpha
        }

        /** A beginner only counts discs. The others know that corners matter most, and that having moves matters. */
        private fun worth(me: Long, you: Long): Int {
            if (skill == Skill.BEGINNER) return me.countOneBits() - you.countOneBits()
            var v = 0
            for ((mask, n) in WORTH) v += n * ((me and mask).countOneBits() - (you and mask).countOneBits())
            return v + if (skill == Skill.NOVICE) 0 else 5 * (moves(me, you).countOneBits() - moves(you, me).countOneBits())
        }
    }

    companion object {
        private const val WIN = 10_000
        private const val FAR = 1_000_000
        fun at(square: Int) = 1L shl square

        private const val NOT_LEFT = 0x7F7F7F7F7F7F7F7FL           // squares that have one to their right
        private val NOT_RIGHT = 0xFEFEFEFEFEFEFEFEuL.toLong()      // squares that have one to their left
        private fun shift(b: Long, way: Int) = when (way) {
            0 -> b and NOT_LEFT shl 1; 1 -> b and NOT_RIGHT ushr 1; 2 -> b shl 8; 3 -> b ushr 8
            4 -> b and NOT_LEFT shl 9; 5 -> b and NOT_RIGHT ushr 9; 6 -> b and NOT_RIGHT shl 7; else -> b and NOT_LEFT ushr 7
        }

        fun moves(me: Long, you: Long): Long {
            val empty = (me or you).inv()
            var all = 0L
            for (way in 0..7) {
                var run = shift(me, way) and you
                repeat(5) { run = run or (shift(run, way) and you) }
                all = all or (shift(run, way) and empty)
            }
            return all
        }
        fun flips(me: Long, you: Long, square: Int): Long {
            var all = 0L
            for (way in 0..7) {
                var run = 0L
                var next = shift(at(square), way)
                while (next and you != 0L) { run = run or next; next = shift(next, way) }
                if (next and me != 0L) all = all or run
            }
            return all
        }

        /** What each kind of square is worth: corners, the squares that give them away, edges and the rest. */
        private val WORTH = buildList {
            val table = listOf(
                100, -20, 10, 5, 5, 10, -20, 100,
                -20, -50, -2, -2, -2, -2, -50, -20,
                10, -2, 3, 1, 1, 3, -2, 10,
                5, -2, 1, 1, 1, 1, -2, 5,
            )
            val whole = table + table.chunked(8).reversed().flatten()
            for (n in whole.distinct()) add(whole.indices.filter { whole[it] == n }.fold(0L) { b, s -> b or at(s) } to n)
        }
        /** Look at the squares most likely to be good first, which saves looking at most of the others. */
        private val ORDER = WORTH.sortedByDescending { it.second }.flatMap { (mask, _) -> (0..63).filter { mask and at(it) != 0L } }.toIntArray()
        private fun order(set: Long): IntArray {
            val out = IntArray(set.countOneBits()); var n = 0
            for (s in ORDER) if (set and at(s) != 0L) out[n++] = s
            return out
        }

        fun load(s: String?): Reversi? = runCatching {
            val f = s!!.split('|')
            Reversi(f[0].toLong(), f[1].toLong(), f[2].toBooleanStrict(), f[3].toBooleanStrict()).also { check(it.red and it.blue == 0L && it.reds + it.blues >= 4) }
        }.getOrNull()
        internal fun of(red: Long, blue: Long, redTurn: Boolean) = Reversi(red, blue, redTurn, true)
    }
}
