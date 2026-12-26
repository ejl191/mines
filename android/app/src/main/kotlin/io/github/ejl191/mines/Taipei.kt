package io.github.ejl191.mines

import kotlin.math.abs

/** Where a tile lies. [x] and [y] count half tiles, and [z] is how high it is. */
class Slot(val x: Int, val y: Int, val z: Int)

/** Ways to stack the 144 tiles. The first is the classic turtle; the others were made for this app. */
enum class Layout(val label: String, make: MutableList<Slot>.() -> Unit) {
    STANDARD("Standard", {
        for ((y, wide) in listOf(12, 8, 10, 12, 12, 10, 8, 12).withIndex()) block(12 - wide, 2 * y, wide, 1, 0)
        add(Slot(-2, 7, 0)); add(Slot(24, 7, 0)); add(Slot(26, 7, 0))
        block(6, 2, 6, 6, 1); block(8, 4, 4, 4, 2); block(10, 6, 2, 2, 3); add(Slot(11, 7, 4))
    }),
    TOWER("Tower", { block(0, 0, 8, 10, 0); block(2, 3, 6, 7, 1); block(4, 6, 4, 4, 2); block(6, 7, 2, 3, 3) }),
    BRIDGE("Bridge", {
        for (x in listOf(0, 10)) for (z in 0..1) block(x, 0, 3, 10, z)
        block(6, 6, 2, 4, 0); block(0, 8, 8, 2, 2)
    }),
    CUBE("Cube", { for (z in 0..3) block(0, 0, 6, 6, z) });

    val slots: List<Slot> = mutableListOf<Slot>().apply(make)

    /** The tiles lying on each one, and those that touch its left and right sides. */
    internal val above = slots.map { s -> slots.indices.filter { slots[it].z > s.z && abs(slots[it].x - s.x) < 2 && abs(slots[it].y - s.y) < 2 }.toIntArray() }
    internal val lefts = beside(-2)
    internal val rights = beside(2)
    private fun beside(by: Int) = slots.map { s -> slots.indices.filter { slots[it].z == s.z && slots[it].x == s.x + by && abs(slots[it].y - s.y) < 2 }.toIntArray() }
}
private fun MutableList<Slot>.block(x: Int, y: Int, wide: Int, tall: Int, z: Int) { for (r in 0 until tall) for (c in 0 until wide) add(Slot(x + 2 * c, y + 2 * r, z)) }

/** Which tile: 1 to 9 of three suits, four winds and three dragons, four of each, then four flowers and four seasons. */
object Tiles {
    const val WINDS = 27
    const val DRAGONS = 31
    const val FLOWERS = 34
    const val SEASONS = 38
    const val KINDS = 42
    fun match(a: Int, b: Int) = a == b || (a in FLOWERS until SEASONS && b in FLOWERS until SEASONS) || (a >= SEASONS && b >= SEASONS)
    fun name(t: Int) = when {
        t < WINDS -> "${t % 9 + 1} of " + listOf("characters", "bamboos", "circles")[t / 9]
        t < DRAGONS -> listOf("East", "South", "West", "North")[t - WINDS] + " wind"
        t < FLOWERS -> listOf("Red", "Green", "White")[t - DRAGONS] + " dragon"
        t < SEASONS -> "a flower"
        else -> "a season"
    }
}

/** Taipei: take matching tiles away in pairs. A tile is free with nothing on it, and nothing touching one of its sides. */
class Taipei private constructor(val layout: Layout, val number: Int, val tiles: IntArray) {
    private val gone = BooleanArray(tiles.size)
    private val taken = mutableListOf<Int>()
    val left get() = tiles.size - taken.size
    val won get() = left == 0
    val started get() = taken.isNotEmpty()
    /** Whether this deal is in the statistics. */
    var counted = false

    fun isHere(slot: Int) = !gone[slot]
    fun isFree(slot: Int) = !gone[slot] && isFree(layout, slot, gone)
    /** Every pair that can be taken now. */
    fun pairs(): List<Pair<Int, Int>> {
        val free = tiles.indices.filter(::isFree)
        return free.flatMapIndexed { n, a -> free.drop(n + 1).filter { Tiles.match(tiles[a], tiles[it]) }.map { a to it } }
    }
    val stuck get() = !won && pairs().isEmpty()

    fun take(a: Int, b: Int): Boolean {
        if (a == b || !isFree(a) || !isFree(b) || !Tiles.match(tiles[a], tiles[b])) return false
        for (s in listOf(a, b)) { gone[s] = true; taken += s }
        return true
    }
    /** Put the last pair back. */
    fun backUp(): Boolean {
        if (taken.isEmpty() || won) return false
        repeat(2) { gone[taken.removeAt(taken.lastIndex)] = false }
        return true
    }
    fun again() = Taipei(layout, number, tiles).also { it.counted = counted }

    fun save() = listOf(layout, number, counted, taken.joinToString(",")).joinToString("|")

    companion object {
        const val LAST = 1_000_000
        private fun isFree(l: Layout, s: Int, gone: BooleanArray) =
            l.above[s].all { gone[it] } && (l.lefts[s].all { gone[it] } || l.rights[s].all { gone[it] })

        /** The same number always gives the same tiles, and every one can be cleared. */
        fun deal(layout: Layout, number: Int): Taipei {
            var seed = number.toLong()
            fun random(n: Int): Int { seed = (seed * 25214903917L + 11) and 0xFFFFFFFFFFFFL; return ((seed ushr 17) % n).toInt() }
            fun <T> MutableList<T>.pull() = random(size).let { n -> val v = this[n]; this[n] = last(); removeAt(lastIndex); v }
            repeat(8) { random(2) }
            val slots = layout.slots
            while (true) {
                val some = (0 until 4).toMutableList(); val more = (0 until 4).toMutableList()
                val pairs = (0 until Tiles.FLOWERS).flatMap { t -> listOf(t to t, t to t) }.toMutableList()
                repeat(2) { pairs += Tiles.FLOWERS + some.pull() to Tiles.FLOWERS + some.pull(); pairs += Tiles.SEASONS + more.pull() to Tiles.SEASONS + more.pull() }
                // Take the stack apart, writing a pair on each two free places. Played back, that clears it.
                val gone = BooleanArray(slots.size)
                val tiles = IntArray(slots.size)
                while (pairs.isNotEmpty()) {
                    val free = slots.indices.filterTo(mutableListOf()) { !gone[it] && isFree(layout, it, gone) }
                    if (free.size < 2) break
                    val a = free.pull(); val b = free.pull(); val (p, q) = pairs.pull()
                    tiles[a] = p; tiles[b] = q; gone[a] = true; gone[b] = true
                }
                if (pairs.isEmpty()) return Taipei(layout, number, tiles)
            }
        }
        fun load(s: String?): Taipei? = runCatching {
            val f = s!!.split('|')
            deal(Layout.valueOf(f[0]), f[1].toInt()).apply {
                counted = f[2].toBoolean()
                if (f[3].isNotEmpty()) f[3].split(',').map { it.toInt() }.chunked(2).forEach { (a, b) -> check(take(a, b)) }
            }
        }.getOrNull()
    }
}
