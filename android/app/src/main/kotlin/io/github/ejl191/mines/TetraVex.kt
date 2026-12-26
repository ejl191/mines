package io.github.ejl191.mines

import kotlin.random.Random

/** A square tile with a number on each edge. */
class Tetra(val top: Int, val right: Int, val bottom: Int, val left: Int)

/** TetraVex: fill the board so that the numbers on touching edges are the same. */
class TetraVex private constructor(val size: Int, val tiles: List<Tetra>, private val at: IntArray) {
    val squares get() = size * size
    /** The tile in a place, or -1. The board comes first, row by row, and then the tray beside it. */
    operator fun get(place: Int) = at[place]
    fun onBoard(place: Int) = place < squares
    var seconds = 0
    var started = false; private set
    /** The answer has been looked at, so solving it proves nothing. */
    var shown = false; private set
    val won get() = (0 until squares).all { at[it] >= 0 }

    /** Whether the tile in [from] matches everything around [to]. */
    fun matches(from: Int, to: Int): Boolean {
        val t = tiles[at[from]]
        val x = to % size; val y = to / size
        fun near(nx: Int, ny: Int, same: (Tetra) -> Boolean): Boolean {
            if (nx !in 0 until size || ny !in 0 until size) return true
            val p = ny * size + nx
            return p == from || at[p] < 0 || same(tiles[at[p]])
        }
        return near(x, y - 1) { it.bottom == t.top } && near(x + 1, y) { it.left == t.right } && near(x, y + 1) { it.top == t.bottom } && near(x - 1, y) { it.right == t.left }
    }
    fun move(from: Int, to: Int): Boolean {
        if (won || from == to || at[from] < 0 || at[to] >= 0 || (onBoard(to) && !matches(from, to))) return false
        at[to] = at[from]; at[from] = -1
        started = true
        return true
    }
    /** Move everything on the board one square, if nothing falls off. */
    fun slide(dx: Int, dy: Int): Boolean {
        val on = (0 until squares).filter { at[it] >= 0 }
        if (won || on.isEmpty() || on.any { it % size + dx !in 0 until size || it / size + dy !in 0 until size }) return false
        val was = at.copyOf()
        for (p in on) at[p] = -1
        for (p in on) at[p + dy * size + dx] = was[p]
        return true
    }
    /** Put every tile where it was made. */
    fun show() { for (p in 0 until squares) { at[p] = p; at[squares + p] = -1 }; shown = true; started = true }

    fun save() = listOf(size, seconds, started, shown, tiles.joinToString("") { "${it.top}${it.right}${it.bottom}${it.left}" }, at.joinToString(",")).joinToString("|")

    companion object {
        val SIZES = 2..6
        fun make(size: Int, random: Random = Random.Default): TetraVex {
            // Number every edge, including the outside ones, and cut the board along them.
            val across = List(size + 1) { IntArray(size) { random.nextInt(10) } }
            val down = List(size) { IntArray(size + 1) { random.nextInt(10) } }
            val tiles = (0 until size * size).map { val x = it % size; val y = it / size; Tetra(across[y][x], down[y][x + 1], across[y + 1][x], down[y][x]) }
            // Shuffled so that it does not start solved, even at the smallest size.
            var tray = tiles.indices.toList()
            while (tray == tiles.indices.toList()) tray = tray.shuffled(random)
            return TetraVex(size, tiles, IntArray(2 * size * size) { if (it < size * size) -1 else tray[it - size * size] })
        }
        fun load(s: String?): TetraVex? = runCatching {
            val f = s!!.split('|')
            val n = f[0].toInt()
            val tiles = f[4].map { it.digitToInt() }.chunked(4).map { (t, r, b, l) -> Tetra(t, r, b, l) }
            val at = f[5].split(',').map { it.toInt() }.toIntArray()
            check(n in SIZES && tiles.size == n * n && at.size == 2 * n * n && at.filter { it >= 0 }.sorted() == tiles.indices.toList())
            TetraVex(n, tiles, at).apply { seconds = f[1].toInt(); started = f[2].toBoolean(); shown = f[3].toBoolean() }
        }.getOrNull()
    }
}
