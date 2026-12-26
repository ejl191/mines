package io.github.ejl191.mines

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * InkBall: balls bounce about a room, and lines of ink turn them towards holes of their own colour.
 * A line is gone once a ball has hit it. A ball in the wrong hole, or running out of time, ends the game.
 * Lengths are in squares of the room, which is [N] by [N]. Colours are 0 for grey, then red, blue, green and gold.
 */
class InkBall private constructor(val board: Int, private val random: Random) {
    /** [balls] are the colours in the order they come. In the map # is wall, A to D a wall that paints, x a block that breaks, 0 to 4 the corner of a hole, and s where balls come in. */
    class Room(val name: String, val balls: String, map: String) { internal val map = map.trimIndent().lines().joinToString("") }
    class Ball(var x: Double, var y: Double, var dx: Double, var dy: Double, var colour: Int)
    /** A line as it was drawn: x, y, x, y... */
    class Ink { val points = mutableListOf<Double>() }
    enum class State { PLAY, PASSED, OVER }
    enum class Event { BOUNCE, INK, PAINT, BREAK, HOLE, WRONG, BALL, PASSED, OVER }

    val room = ROOMS[board]
    val skill get() = board / PER_SKILL
    private val map = room.map.toCharArray()
    /** Goes up when the room itself changes. */
    var changes = 0; private set
    fun tile(x: Int, y: Int) = map[y * N + x]
    val holes = map.indices.filter { map[it] in '0'..'4' }.map { Triple(it % N + 1.0, it / N + 1.0, map[it] - '0') }
    private val doors = map.indices.filter { map[it] == 's' }.map { it % N + .5 to it / N + .5 }

    private val out = mutableListOf<Ball>()
    val balls: List<Ball> get() = out
    private val queue = room.balls.map { it - '0' }.toMutableList()
    /** The colours still to come. */
    val waiting: List<Int> get() = queue
    private val drawn = mutableListOf<Ink>()
    val ink: List<Ink> get() = drawn
    var state = State.PLAY; private set
    var score = 0; private set
    /** The points given for the time left at the end of the board. */
    var bonus = 0; private set
    /** Blocks that were broken, and can be put down again somewhere else. */
    var blocks = 0; private set
    var left = TIMES[skill].toDouble(); private set
    val seconds get() = max(0, kotlin.math.ceil(left).toInt())
    private var next = 0.0
    private val pace = PACES[skill]
    private val heard = mutableListOf<Event>()

    /* ---------- Ink ---------- */

    fun draw(x: Double, y: Double): Ink {
        while (drawn.size >= LINES) drawn.removeAt(0)
        return Ink().also { it.points += x; it.points += y; drawn += it }
    }
    /** Go on with a line, unless a ball has hit it already. */
    fun go(line: Ink, x: Double, y: Double): Boolean {
        if (line !in drawn) return false
        val p = line.points
        if (hypot(x - p[p.size - 2], y - p[p.size - 1]) > .12) { p += x; p += y }
        return true
    }
    /** A line that is hardly longer than a dot is not kept. */
    fun lift(line: Ink) { if (line.points.size < 4) drawn.remove(line) }
    /** Put down one of the blocks won. */
    fun put(x: Int, y: Int): Boolean {
        if (blocks == 0 || state != State.PLAY || x !in 0 until N || y !in 0 until N || map[y * N + x] != '.') return false
        if (holes.any { (hx, hy) -> abs(x + .5 - hx) < 1.6 && abs(y + .5 - hy) < 1.6 } || doors.any { (a, b) -> hypot(a - x - .5, b - y - .5) < 1.5 } || out.any { hypot(it.x - x - .5, it.y - y - .5) < 1.1 }) return false
        map[y * N + x] = 'x'; blocks--; changes++
        return true
    }

    /* ---------- Balls ---------- */

    fun tick(): List<Event> {
        heard.clear()
        if (state != State.PLAY) return heard
        left -= TICK
        next -= TICK
        if (queue.isNotEmpty() && (next <= 0 || out.isEmpty() && next < GAPS[skill] - 1)) doors.shuffled(random).firstOrNull { (x, y) -> out.none { hypot(it.x - x, it.y - y) < 1.2 } }?.let { (x, y) ->
            // Never quite straight across or down, or a ball could go to and fro for ever.
            val way = random.nextInt(4) * PI / 2 + PI / 4 + random.nextDouble(-.35, .35)
            out += Ball(x, y, cos(way) * pace, sin(way) * pace, queue.removeAt(0))
            next = GAPS[skill]
            heard += Event.BALL
        }
        for (b in out.toList()) move(b)
        for (i in out.indices) for (j in 0 until i) knock(out[i], out[j])
        if (state == State.PLAY) {
            if (out.isEmpty() && queue.isEmpty()) { bonus = seconds * 10; score += bonus; state = State.PASSED; heard += Event.PASSED }
            else if (left <= 0) { left = 0.0; over() }
        }
        return heard
    }
    private fun over() { state = State.OVER; heard += Event.OVER }

    private fun move(b: Ball) {
        var pulled = false
        for ((x, y, colour) in holes) {
            val d = hypot(x - b.x, y - b.y)
            if (d < .55) {
                out -= b
                if (b.colour != 0 && colour != 0 && b.colour != colour) { heard += Event.WRONG; over(); return }
                if (colour != 0) score += POINTS[b.colour]
                heard += Event.HOLE
                return
            }
            if (d < 1.25) { b.dx += (x - b.x) / d * PULL * TICK; b.dy += (y - b.y) / d * PULL * TICK; pulled = true }
        }
        if (!pulled) {
            val v = hypot(b.dx, b.dy)
            if (v < .01) { b.dx = pace; b.dy = 0.0 } else { b.dx *= pace / v; b.dy *= pace / v }
        }
        b.x += b.dx * TICK; b.y += b.dy * TICK
        // Whatever it is deepest in is dealt with first, so that a row of squares is as smooth as one long wall.
        repeat(3) {
            var hit = -1; var near = SIZE; var nx = 0.0; var ny = 0.0
            for (y in (b.y - SIZE).toInt()..(b.y + SIZE).toInt()) for (x in (b.x - SIZE).toInt()..(b.x + SIZE).toInt()) {
                if (x !in 0 until N || y !in 0 until N || map[y * N + x] !in SOLID) continue
                val cx = b.x.coerceIn(x.toDouble(), x + 1.0); val cy = b.y.coerceIn(y.toDouble(), y + 1.0)
                val d = hypot(b.x - cx, b.y - cy)
                if (d < near && d > 0) { near = d; hit = y * N + x; nx = (b.x - cx) / d; ny = (b.y - cy) / d }
            }
            if (hit < 0) return@repeat
            b.x += nx * (SIZE - near); b.y += ny * (SIZE - near)
            if (!bounce(b, nx, ny)) return@repeat
            when (val t = map[hit]) {
                'x' -> { map[hit] = '.'; changes++; blocks++; score += 10; heard += Event.BREAK }
                in 'A'..'D' -> { b.colour = t - 'A' + 1; heard += Event.PAINT }
                else -> heard += Event.BOUNCE
            }
        }
        for (line in drawn.toList()) {
            val p = line.points
            var near = SIZE + THICK; var nx = 0.0; var ny = 0.0
            for (i in 0 until p.size / 2) {
                val j = min(i + 1, p.size / 2 - 1)
                val x = p[2 * i]; val y = p[2 * i + 1]; val ex = p[2 * j] - x; val ey = p[2 * j + 1] - y
                val long = ex * ex + ey * ey
                val t = if (long == 0.0) 0.0 else (((b.x - x) * ex + (b.y - y) * ey) / long).coerceIn(0.0, 1.0)
                val d = hypot(b.x - x - t * ex, b.y - y - t * ey)
                if (d < near && d > 1e-6) { near = d; nx = (b.x - x - t * ex) / d; ny = (b.y - y - t * ey) / d }
            }
            if (nx != 0.0 || ny != 0.0) if (bounce(b, nx, ny)) { drawn -= line; heard += Event.INK }
        }
    }
    /** Turn a ball back from something in the direction opposite to (nx, ny). Says whether it was going that way. */
    private fun bounce(b: Ball, nx: Double, ny: Double): Boolean {
        val into = b.dx * nx + b.dy * ny
        if (into >= 0) return false
        b.dx -= 2 * into * nx; b.dy -= 2 * into * ny
        return true
    }
    private fun knock(a: Ball, b: Ball) {
        val d = hypot(a.x - b.x, a.y - b.y)
        if (d >= 2 * SIZE || d < 1e-6) return
        val nx = (a.x - b.x) / d; val ny = (a.y - b.y) / d
        val into = (a.dx - b.dx) * nx + (a.dy - b.dy) * ny
        if (into >= 0) return
        a.dx -= into * nx; a.dy -= into * ny; b.dx += into * nx; b.dy += into * ny
        heard += Event.BOUNCE
    }

    fun next() = InkBall(min(board + 1, ROOMS.lastIndex), random).also { it.score = score; it.blocks = blocks }

    /** Ink is not kept. */
    fun save() = listOf(board, state, score, bonus, blocks, left, next, String(map), queue.joinToString(""), out.joinToString(";") { "${it.x},${it.y},${it.dx},${it.dy},${it.colour}" }).joinToString("|")

    companion object {
        const val N = 17
        const val TICK = .01
        /** Half the width of a ball, and of a line. */
        const val SIZE = .42
        const val THICK = .09
        /** As many lines as there can be at once. */
        const val LINES = 20
        private const val PULL = 26.0
        private const val SOLID = "#ABCDx"
        val SKILLS = listOf("Beginner", "Novice", "Intermediate", "Advanced", "Expert")
        const val PER_SKILL = 4
        private val TIMES = intArrayOf(120, 120, 150, 180, 210)
        private val PACES = doubleArrayOf(3.4, 4.0, 4.6, 5.2, 5.8)
        /** Seconds from one ball to the next. */
        private val GAPS = doubleArrayOf(12.0, 11.0, 10.0, 9.0, 8.0)
        val POINTS = intArrayOf(0, 200, 400, 800, 1600)

        fun begin(skill: Int = 0, random: Random = Random.Default) = InkBall(skill * PER_SKILL, random)
        fun load(s: String?, random: Random = Random.Default): InkBall? = runCatching {
            val f = s!!.split('|')
            InkBall(f[0].toInt(), random).apply {
                state = State.valueOf(f[1]); score = f[2].toInt(); bonus = f[3].toInt(); blocks = f[4].toInt(); left = f[5].toDouble(); next = f[6].toDouble()
                check(f[7].length == N * N); f[7].toCharArray().copyInto(map)
                queue.clear(); queue += f[8].map { it - '0' }
                if (f[9].isNotEmpty()) for (b in f[9].split(';')) b.split(',').let { v -> out += Ball(v[0].toDouble(), v[1].toDouble(), v[2].toDouble(), v[3].toDouble(), v[4].toInt()) }
            }
        }.getOrNull()

        val ROOMS = listOf(
            Room("Open Floor", "000", """
                #################
                #...............#
                #...............#
                #..0............#
                #...............#
                #...............#
                #...............#
                #...............#
                #.......s.......#
                #...............#
                #...............#
                #...............#
                #...........0...#
                #...............#
                #...............#
                #...............#
                #################
            """),
            Room("First Red", "0101", """
                #################
                #.......#.......#
                #.......#.......#
                #.......#...0...#
                #...............#
                #...............#
                #...............#
                #...............#
                #.......s.......#
                #...............#
                #...............#
                #...............#
                #..1............#
                #.......#.......#
                #.......#.......#
                #.......#.......#
                #################
            """),
            Room("Red and Blue", "1212", """
                #################
                #...............#
                #...............#
                #..1............#
                #...............#
                #...............#
                #...............#
                #...............#
                ####....s....####
                #...............#
                #...............#
                #...............#
                #...........2...#
                #...............#
                #...............#
                #...............#
                #################
            """),
            Room("Two Rooms", "12102", """
                #################
                #.......#.......#
                #.......#.......#
                #.......#.......#
                #.......#.......#
                #.......#.......#
                #...............#
                #..1........2...#
                #.......s.......#
                #...............#
                #...............#
                #.......#.......#
                #.......#.......#
                #.......#.......#
                #.......#.......#
                #.......#.......#
                #################
            """),
            Room("Corners", "12120", """
                #################
                #...............#
                #.1.............#
                #...............#
                #...###.........#
                #...#...........#
                #...#...........#
                #...............#
                #.......s.......#
                #...............#
                #...........#...#
                #...........#...#
                #.........###...#
                #............2..#
                #...............#
                #...............#
                #################
            """),
            Room("Breakout", "1221", """
                #################
                #...............#
                #..1........2...#
                #...............#
                #...............#
                #...xxxxxxxxx...#
                #...............#
                #...............#
                #.......s.......#
                #...............#
                #...............#
                #...xxxxxxxxx...#
                #...............#
                #......0........#
                #...............#
                #...............#
                #################
            """),
            Room("Pillars", "21212", """
                #################
                #...............#
                #...............#
                #...............#
                #...#...#...#...#
                #...............#
                #...............#
                #1..............#
                #...#...s...#.2.#
                #...............#
                #...............#
                #...............#
                #...#...#...#...#
                #...............#
                #...............#
                #...............#
                #################
            """),
            Room("Red Paint", "00120", """
                #################
                #.....AAAAA.....#
                #...............#
                #...............#
                #...............#
                #...............#
                #...............#
                #.1.............#
                #.......s....2..#
                #...............#
                #...............#
                #...............#
                #...............#
                #...............#
                #...............#
                #.....BBBBB.....#
                #################
            """),
            Room("Three Doors", "123123", """
                #################
                #....#.....#....#
                #.1..#.2...#.3..#
                #....#.....#....#
                #....#.....#....#
                #....#.....#....#
                #...............#
                #...............#
                #...............#
                #...............#
                #.......s.......#
                #...............#
                #...............#
                #...............#
                #...............#
                #...............#
                #################
            """),
            Room("Paint Shop", "0102030", """
                #################
                #...............#
                #.1..........2..#
                #...............#
                #...............#
                #A.............B#
                #A.............B#
                #A......s......B#
                #A.............B#
                #A.............B#
                #A.............B#
                #A.............B#
                #......3........#
                #...............#
                #...............#
                #....CCCCCCC....#
                #################
            """),
            Room("Four Corners", "12312", """
                #################
                #...............#
                #.1..........2..#
                #......xxx......#
                #...............#
                #...............#
                #...............#
                #..x.........x..#
                #..x....s....x..#
                #..x.........x..#
                #...............#
                #...............#
                #...............#
                #.3....xxx...0..#
                #...............#
                #...............#
                #################
            """),
            Room("The Gate", "132132", """
                #################
                #...............#
                #...............#
                #...s.......s...#
                #...............#
                #...............#
                #...............#
                #...............#
                ######x...x######
                #...............#
                #...............#
                #...............#
                #...............#
                #.1....3.....2..#
                #...............#
                #...............#
                #################
            """),
            Room("Crossing", "1234123", """
                #################
                #...............#
                #.1..........2..#
                #.......#.......#
                #.......#.......#
                #.......#.......#
                #.......#.......#
                #...............#
                #..####.s.####..#
                #...............#
                #.......#.......#
                #.......#.......#
                #.......#.......#
                #.3.....#....4..#
                #...............#
                #...............#
                #################
            """),
            Room("Vault", "1441232", """
                #################
                #1............2.#
                #...............#
                #...............#
                #...............#
                #....##...##....#
                #....#.....#....#
                #....#.4...#....#
                #....#.....#....#
                #....#.....#....#
                #....#.....#....#
                #....##...##....#
                #...............#
                #...............#
                #.s....3......s.#
                #...............#
                #################
            """),
            Room("Mixed Paint", "0000000", """
                #################
                #AAAAAAA.BBBBBBB#
                #...............#
                #...............#
                #...............#
                #.1..........2..#
                #...............#
                #...............#
                #.......s.......#
                #...............#
                #.3..........4..#
                #...............#
                #...............#
                #...............#
                #...............#
                #CCCCCCC.DDDDDDD#
                #################
            """),
            Room("Brick Yard", "12344321", """
                #################
                #...............#
                #.1..........2..#
                #...............#
                #...............#
                #..xxxxxxxxxxx..#
                #...............#
                #...............#
                #....##.s.##....#
                #...............#
                #...............#
                #..xxxxxxxxxxx..#
                #...............#
                #.3..........4..#
                #...............#
                #...............#
                #################
            """),
            Room("Pinwheel", "123412340", """
                #################
                #...............#
                #.......A.......#
                #.......A.......#
                #...1...A..2....#
                #.......A.......#
                #...............#
                #...............#
                #.DDDD..s..BBBB.#
                #...............#
                #...............#
                #...4...C..3....#
                #.......C.......#
                #.......C.......#
                #.......C.......#
                #...............#
                #################
            """),
            Room("Side by Side", "43214321", """
                #################
                #...............#
                #...............#
                #..s.........s..#
                #...............#
                #...............#
                #...............#
                #...............#
                #...............#
                #...............#
                #...............#
                #...............#
                #...#...#...#...#
                #.1.#.2.#.3.#.4.#
                #...#...#...#...#
                #...#...#...#...#
                #################
            """),
            Room("Maze", "1234432112", """
                #################
                #...#.......#...#
                #1..#.s...s.#.2.#
                #...#.......#...#
                #...#...#...#...#
                #...#...#...#...#
                #...#...#...#...#
                #.......#.......#
                #.......#.......#
                #...............#
                #...#.......#...#
                #...#.......#...#
                #...#.......#...#
                #3..#.0.....#.4.#
                #...#.......#...#
                #...#.......#...#
                #################
            """),
            Room("Last Stroke", "1234123412", """
                #################
                #.......x.......#
                #.4.....x....3..#
                #.......x.......#
                #...............#
                #...............#
                #.....A...B.....#
                #...............#
                #xxx....s....xxx#
                #...............#
                #.....C...D.....#
                #...............#
                #...............#
                #.2.....x....1..#
                #.......x.......#
                #.......x.......#
                #################
            """),
        )
    }
}
