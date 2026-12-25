package io.github.ejl191.mines

import kotlin.random.Random

enum class Cell { HIDDEN, FLAG, QUESTION, OPEN }
enum class Status { READY, PLAYING, WON, LOST }

/** A field size. The first three are Windows 3.1's own. */
data class Field(val w: Int, val h: Int, val mines: Int) {
    companion object {
        val HEIGHTS = 8..24
        val WIDTHS = 8..30
        const val MIN_MINES = 10

        fun maxMines(w: Int, h: Int) = (w - 1) * (h - 1)

        /** Out-of-range custom fields are pulled to the nearest legal value. */
        fun custom(w: Int, h: Int, mines: Int): Field {
            val cw = w.coerceIn(WIDTHS)
            val ch = h.coerceIn(HEIGHTS)
            return Field(cw, ch, mines.coerceIn(MIN_MINES, maxMines(cw, ch)))
        }
    }
}

enum class Level(val label: String, val field: Field?) {
    BEGINNER("Beginner", Field(8, 8, 10)),
    INTERMEDIATE("Intermediate", Field(16, 16, 40)),
    EXPERT("Expert", Field(30, 16, 99)),
    CUSTOM("Custom", null),
}

/** The rules, with no drawing and nothing from Android. Squares are numbered row by row. */
class Game private constructor(val field: Field, private val mine: BooleanArray) {
    val w get() = field.w
    val h get() = field.h
    val size get() = w * h

    var status = Status.READY
        private set
    val over get() = status == Status.WON || status == Status.LOST

    private val view = Array(size) { Cell.HIDDEN }
    private val count = IntArray(size)
    private val hit = mutableSetOf<Int>()

    constructor(field: Field, random: Random = Random.Default) : this(
        field,
        BooleanArray(field.w * field.h).also { m ->
            m.indices.shuffled(random).take(field.mines).forEach { m[it] = true }
        },
    )

    init { recount() }

    operator fun get(i: Int) = view[i]
    fun number(i: Int) = count[i]
    fun isMine(i: Int) = mine[i]
    fun wentOff(i: Int) = i in hit
    /** The mines that were set off. */
    val detonated: Collection<Int> get() = hit
    /** Flags on squares that turned out to have no mine. */
    val wrongFlags get() = if (status == Status.LOST) view.indices.count { view[it] == Cell.FLAG && !mine[it] } else 0

    /** Goes below zero when there are more flags than mines, as the original did. */
    val minesLeft get() = field.mines - view.count { it == Cell.FLAG }

    fun neighbours(i: Int): List<Int> {
        val x = i % w
        val y = i / w
        return buildList(8) {
            for (ny in maxOf(0, y - 1)..minOf(h - 1, y + 1))
                for (nx in maxOf(0, x - 1)..minOf(w - 1, x + 1))
                    if (nx != x || ny != y) add(ny * w + nx)
        }
    }

    private fun recount() {
        for (i in count.indices) count[i] = neighbours(i).count { mine[it] }
    }

    /** Open one square. True if anything changed. */
    fun dig(i: Int): Boolean {
        if (over || view[i] == Cell.FLAG || view[i] == Cell.OPEN) return false
        if (status == Status.READY) {
            // The first square is never a mine: it moves to the first free square
            // from the top left, which is what the original does.
            if (mine[i]) {
                val free = mine.indices.first { !mine[it] }
                mine[i] = false
                mine[free] = true
                recount()
            }
            status = Status.PLAYING
        }
        open(listOf(i))
        return true
    }

    /** Open every unflagged neighbour of a number whose flags are all placed. */
    fun chord(i: Int): Boolean {
        if (status != Status.PLAYING || view[i] != Cell.OPEN || count[i] == 0) return false
        val near = neighbours(i)
        if (near.count { view[it] == Cell.FLAG } != count[i]) return false
        val todo = near.filter { view[it] == Cell.HIDDEN || view[it] == Cell.QUESTION }
        if (todo.isEmpty()) return false
        open(todo)
        return true
    }

    /** Blank, flag, question mark (only with Marks on), blank. */
    fun mark(i: Int, questions: Boolean): Boolean {
        if (over || view[i] == Cell.OPEN) return false
        view[i] = when {
            view[i] == Cell.HIDDEN -> Cell.FLAG
            view[i] == Cell.FLAG && questions -> Cell.QUESTION
            else -> Cell.HIDDEN
        }
        return true
    }

    private fun open(list: List<Int>) {
        val stack = ArrayDeque<Int>()
        for (i in list) if (mine[i]) hit += i else stack += i
        while (stack.isNotEmpty()) {
            val i = stack.removeLast()
            if (view[i] == Cell.OPEN || view[i] == Cell.FLAG) continue
            view[i] = Cell.OPEN
            if (count[i] == 0) stack += neighbours(i)
        }
        if (hit.isNotEmpty()) {
            status = Status.LOST
        } else if (view.indices.all { mine[it] || view[it] == Cell.OPEN }) {
            status = Status.WON
            for (i in view.indices) if (mine[i]) view[i] = Cell.FLAG
        }
    }

    /** One line of text that [load] turns back into the same game. */
    fun save() = listOf(
        w, h, field.mines, status.name,
        mine.joinToString("") { if (it) "1" else "0" },
        view.joinToString("") { it.ordinal.toString() },
        hit.joinToString("+"),
    ).joinToString(",")

    companion object {
        /** Null if the text is not a usable save. */
        fun load(text: String?): Game? = runCatching {
            val p = text!!.split(",")
            val field = Field(p[0].toInt(), p[1].toInt(), p[2].toInt())
            require(field == Field.custom(field.w, field.h, field.mines))
            val n = field.w * field.h
            require(p[4].length == n && p[5].length == n)
            require(p[4].all { it in "01" } && p[4].count { it == '1' } == field.mines)
            Game(field, BooleanArray(n) { p[4][it] == '1' }).apply {
                for (i in 0 until n) view[i] = Cell.entries[p[5][i].digitToInt()]
                if (p[6].isNotEmpty()) hit += p[6].split("+").map { it.toInt() }.onEach { require(mine[it]) }
                status = Status.valueOf(p[3])
            }
        }.getOrNull()

        /** A field from a picture, for tests: * is a mine. */
        internal fun of(vararg rows: String): Game {
            val all = rows.joinToString("")
            return Game(Field(rows[0].length, rows.size, all.count { it == '*' }), BooleanArray(all.length) { all[it] == '*' })
        }
    }
}
