package io.github.ejl191.mines

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * JezzBall: atoms fly about a room, and walls shut them into less and less of it.
 * Level 1 has two atoms and each level adds one, with as many lives as atoms. Shutting off 75% passes the level,
 * and every percent above 80, and again above 90, earns more.
 */
class JezzBall private constructor(val level: Int, score: Int) {
    enum class State { PLAY, PASSED, OVER }
    enum class Event { ANCHORED, CLEARED, HIT, PASSED, OVER }
    /** A middle, and which way it is going. */
    class Atom(var x: Double, var y: Double, var dx: Int, var dy: Int)
    /** Half of a wall, growing one way from where it was begun. */
    class Half(val red: Boolean, val dx: Int, val dy: Int, internal var x: Int, internal var y: Int) {
        val cells = mutableListOf<Int>()
        internal var grown = 1.0
    }

    /** True where the room is shut off or walled. */
    val solid = BooleanArray(W * H)
    var atoms = listOf<Atom>(); private set
    var halves = listOf<Half>(); private set
    var score = score; private set
    var lives = min(level + 1, MOST); private set
    var left = limit(level); private set
    var state = State.PLAY; private set
    /** The part of the score that came from finishing this level well. */
    var bonus = 0; private set
    /** How much of the room is shut off, in percent. */
    var cleared = 0; private set
    private fun measure() { cleared = solid.count { it } * 100 / solid.size }
    val seconds get() = Math.ceil(left).toInt()
    /** Goes up whenever [solid] changes. */
    var changes = 0; private set

    private val heard = mutableListOf<Event>()

    /** Start a wall both ways from an open square, unless one is still growing. */
    fun build(x: Int, y: Int, upright: Boolean): Boolean {
        if (state != State.PLAY || halves.isNotEmpty() || x !in 0 until W || y !in 0 until H || solid[y * W + x]) return false
        val dx = if (upright) 0 else 1; val dy = 1 - dx
        halves = listOf(Half(true, -dx, -dy, x, y), Half(false, dx, dy, x + dx, y + dy))
        return true
    }

    /** A hundredth of a second goes by. */
    fun tick(): List<Event> {
        heard.clear()
        if (state != State.PLAY) return heard
        left -= TICK
        for (a in atoms) {
            val nx = a.x + a.dx * SPEED * TICK
            if (touches(nx, a.y) { solid[it] }) a.dx = -a.dx else a.x = nx
            val ny = a.y + a.dy * SPEED * TICK
            if (touches(a.x, ny) { solid[it] }) a.dy = -a.dy else a.y = ny
        }
        for (h in halves) {
            h.grown += GROWTH * TICK
            while (h.grown >= 1 && h in halves) { h.grown -= 1; grow(h) }
        }
        val hit = halves.filter { h -> atoms.any { a -> touches(a.x, a.y) { it in h.cells } } }
        if (hit.isNotEmpty()) {
            // A half that was not hit may still get there, and stays if it does. Both at once cost one life.
            halves = halves - hit.toSet()
            heard += Event.HIT
            lives--
        }
        // Once enough is shut off, the level is passed when the wall has finished, whatever became of it.
        if (halves.isEmpty() && cleared >= GOAL) {
            bonus = (max(0, cleared - 80) * 5 + max(0, cleared - 90) * 10) * atoms.size
            score += bonus
            end(State.PASSED)
        } else if (lives == 0) end(State.OVER)
        if (left <= 0 && state == State.PLAY) { left = 0.0; end(State.OVER) }
        return heard
    }
    private fun end(s: State) { state = s; halves = emptyList(); heard += if (s == State.OVER) Event.OVER else Event.PASSED }

    /** Whether an atom there would be over the edge, or over a square like that. */
    private inline fun touches(x: Double, y: Double, what: (Int) -> Boolean): Boolean {
        val l = floor(x - SIZE).toInt(); val t = floor(y - SIZE).toInt(); val r = floor(x + SIZE).toInt(); val b = floor(y + SIZE).toInt()
        if (l < 0 || t < 0 || r >= W || b >= H) return true
        for (cy in t..b) for (cx in l..r) if (what(cy * W + cx)) return true
        return false
    }

    private fun grow(h: Half) {
        val at = h.y * W + h.x
        if (h.x in 0 until W && h.y in 0 until H && !solid[at]) { h.cells += at; h.x += h.dx; h.y += h.dy; return }
        halves = halves - h
        if (h.cells.isEmpty()) return
        val before = cleared
        for (c in h.cells) solid[c] = true
        val shut = shut()
        changes++
        measure()
        heard += if (shut) Event.CLEARED else Event.ANCHORED
        score += (cleared - before) * atoms.size
    }
    /** Shut off every part of the room that no atom can get to. */
    private fun shut(): Boolean {
        val seen = BooleanArray(W * H)
        val todo = ArrayDeque<Int>()
        fun see(x: Int, y: Int) { val c = y * W + x; if (x in 0 until W && y in 0 until H && !solid[c] && !seen[c]) { seen[c] = true; todo += c } }
        for (a in atoms) see(a.x.toInt(), a.y.toInt())
        while (todo.isNotEmpty()) { val c = todo.removeLast(); val x = c % W; val y = c / W; see(x - 1, y); see(x + 1, y); see(x, y - 1); see(x, y + 1) }
        var any = false
        for (c in solid.indices) if (!solid[c] && !seen[c]) { solid[c] = true; any = true }
        // A half that was growing in there has nothing left to do.
        halves = halves.filter { h -> h.cells.none { solid[it] } }
        return any
    }

    fun next(random: Random = Random.Default) = begin(level + 1, score, random)

    /** A wall still growing is left out, and costs nothing. */
    fun save() = listOf(level, score, lives, left, state, bonus, solid.joinToString("") { if (it) "1" else "0" },
        atoms.joinToString(";") { "${it.x},${it.y},${it.dx},${it.dy}" }).joinToString("|")

    companion object {
        const val W = 24
        const val H = 36
        const val GOAL = 75
        const val MOST = 50
        const val TICK = .01
        /** Half the width of an atom, in squares. */
        const val SIZE = .45
        private const val SPEED = 7.0
        private const val GROWTH = 16.0
        /** More atoms, more time. */
        private fun limit(level: Int) = 30.0 + 20 * min(level + 1, MOST)

        fun begin(level: Int = 1, score: Int = 0, random: Random = Random.Default) = JezzBall(level, score).apply {
            fun way() = if (random.nextBoolean()) 1 else -1
            atoms = List(lives) { Atom(random.nextDouble(2.0, W - 2.0), random.nextDouble(2.0, H - 2.0), way(), way()) }
        }
        fun load(s: String?): JezzBall? = runCatching {
            val f = s!!.split('|')
            JezzBall(f[0].toInt(), f[1].toInt()).apply {
                lives = f[2].toInt(); left = f[3].toDouble(); state = State.valueOf(f[4]); bonus = f[5].toInt()
                check(f[6].length == W * H)
                f[6].forEachIndexed { n, c -> solid[n] = c == '1' }
                measure()
                atoms = f[7].split(';').map { a -> a.split(',').let { Atom(it[0].toDouble(), it[1].toDouble(), it[2].toInt(), it[3].toInt()) } }
            }
        }.getOrNull()
    }
}
