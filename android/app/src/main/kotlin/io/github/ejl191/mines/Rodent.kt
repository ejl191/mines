package io.github.ejl191.mines

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * Rodent's Revenge: a mouse pushes blocks about to shut cats in. When no cat can move, they all turn to cheese.
 * More cats come each time the clock's hand gets to a mark, and the level is over when the last of them are cheese.
 * Squares are numbered along the lines of a [N] by [N] room with a wall round it.
 */
class Rodent private constructor(val level: Int, private val random: Random) {
    /** What fills a square, apart from what moves by itself. */
    enum class Kind(val sign: Char) { EMPTY('.'), BLOCK('b'), WALL('#'), HOLE('o'), TRAP('t'), CHEESE('c') }
    enum class State { PLAY, CAUGHT, PASSED, OVER }
    enum class Event { STEP, PUSH, STUCK, ATE, CAUGHT, CHEESE, CATS, PASSED, OVER }
    /** How long a cat waits between steps, in ticks of 0.05 s. */
    enum class Speed(val label: String, val wait: Int) { SNAIL("Snail", 30), SLOW("Slow", 21), MEDIUM("Medium", 14), FAST("Fast", 9), BLAZING("Blazing", 6) }

    class Cat(var at: Int, var wait: Int, var stuck: Boolean = false)
    /** A ball of yarn, which rolls about in later levels until it hits something. */
    class Yarn(var at: Int, var dx: Int, var dy: Int, var wait: Int)

    val room = Array(N * N) { Kind.EMPTY }
    var mouse = N * N / 2; private set
    private val all = mutableListOf<Cat>()
    val cats: List<Cat> get() = all
    private val balls = mutableListOf<Yarn>()
    val yarn: List<Yarn> get() = balls
    var state = State.PLAY; private set
    var score = 0; private set
    var lives = 3; private set
    /** Ticks since the level began, or since the last cats came. */
    var clock = 0; private set
    /** How many lots of cats are still to come. */
    var waves = 0; private set
    /** Ticks until the mouse gets out of a sinkhole. */
    var held = 0; private set
    var speed = Speed.MEDIUM

    private val sent get() = min(1 + (level + 1) / 3, 6)
    private val heard = mutableListOf<Event>()

    fun isCat(at: Int) = all.any { it.at == at }
    private fun open(at: Int) = room[at] == Kind.EMPTY && !isCat(at) && balls.none { it.at == at }

    /** Move the mouse one square, pushing blocks if it goes straight. What happened is in the [news]. */
    fun move(dx: Int, dy: Int): Boolean {
        if (state != State.PLAY || held > 0 || (dx == 0 && dy == 0)) return false
        val step = dx + dy * N
        val to = mouse + step
        when (room[to]) {
            Kind.WALL -> return false
            Kind.BLOCK -> {
                if (dx != 0 && dy != 0) return false
                var end = to
                while (room[end] == Kind.BLOCK) end += step
                // Cheese is squashed. Anything else in the way holds the whole row.
                if ((room[end] != Kind.EMPTY && room[end] != Kind.CHEESE) || isCat(end) || balls.any { it.at == end }) return false
                room[end] = Kind.BLOCK
                room[to] = Kind.EMPTY
                heard += Event.PUSH
            }
            Kind.CHEESE -> { room[to] = Kind.EMPTY; score += 100; heard += Event.ATE }
            Kind.HOLE -> { held = HELD; heard += Event.STUCK }
            Kind.TRAP -> { room[to] = Kind.EMPTY; mouse = to; caught(); return true }
            Kind.EMPTY -> heard += Event.STEP
        }
        mouse = to
        if (isCat(mouse) || balls.any { it.at == mouse }) caught()
        else look()
        return true
    }

    private fun caught() {
        if (state != State.PLAY) return
        heard += Event.CAUGHT
        held = 0
        if (--lives == 0) { state = State.OVER; heard += Event.OVER } else state = State.CAUGHT
    }
    /** Put the mouse back, as far from the cats as may be. */
    fun again() {
        if (state != State.CAUGHT) return
        state = State.PLAY
        mouse = room.indices.filter { open(it) && around(it).count { n -> room[n] == Kind.EMPTY } > 1 }.shuffled(random)
            .maxByOrNull { at -> all.minOfOrNull { apart(it.at, at) } ?: 0 } ?: mouse
        for (c in all) c.wait = max(c.wait, 20)
    }

    /** Which cats can move, and whether that is the end of them. */
    private fun look() {
        if (state != State.PLAY) return
        for (c in all) c.stuck = around(c.at).none { it == mouse || open(it) }
        // Cats side by side with no room between them are shut in together.
        if (all.isEmpty() || all.any { !it.stuck }) return
        for (c in all) room[c.at] = Kind.CHEESE
        all.clear()
        heard += Event.CHEESE
        if (waves == 0) { state = State.PASSED; heard += Event.PASSED }
        // With nobody left to run from, the next do not take long.
        else clock = max(clock, WAVE - 60)
    }

    /** A twentieth of a second. */
    fun tick(): List<Event> {
        if (state == State.PLAY) {
            if (held > 0) held--
            clock++
            if (clock >= WAVE && waves > 0) { clock = 0; waves--; send(); heard += Event.CATS; look() }
            for (c in all) if (--c.wait <= 0 && state == State.PLAY) prowl(c)
            for (b in balls.toList()) if (--b.wait <= 0 && state == State.PLAY) roll(b)
        }
        return news()
    }
    /** What has happened since this was last asked. */
    fun news(): List<Event> = heard.toList().also { heard.clear() }
    private fun prowl(c: Cat) {
        c.wait = speed.wait + random.nextInt(max(1, speed.wait / 4))
        val ways = around(c.at).filter { it == mouse || open(it) }
        if (ways.isEmpty()) return
        // Mostly straight for the mouse, but it can be put off the scent.
        if (mouse in ways) { if (room[mouse] == Kind.EMPTY) c.at = mouse; caught(); return }
        c.at = if (random.nextInt(6) == 0) ways.random(random) else ways.shuffled(random).minBy { apart(it, mouse) * 100 + far(it, mouse) }
        look()
    }
    private fun roll(b: Yarn) {
        b.wait = 5
        for (n in 0..3) {
            val to = b.at + b.dx + b.dy * N
            if (to == mouse) { b.at = to; caught(); return }
            if ((b.dx != 0 || b.dy != 0) && open(to)) { b.at = to; return }
            val (dx, dy) = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1).random(random)
            b.dx = dx; b.dy = dy
        }
    }
    private fun send() = repeat(sent) { spot { apart(it, mouse) > 6 }?.let { all += Cat(it, 20 + random.nextInt(20)) } }
    private fun spot(fit: (Int) -> Boolean = { true }): Int? {
        val open = room.indices.filter { open(it) && it != mouse }
        return (open.filter(fit).ifEmpty { open }).randomOrNull(random)
    }

    fun next() = make(level + 1, score, min(lives, 9), speed, random)

    fun save() = listOf(level, score, lives, clock, waves, held, state, speed, mouse, room.joinToString("") { it.sign.toString() },
        all.joinToString(";") { "${it.at},${it.wait}" }, balls.joinToString(";") { "${it.at},${it.dx},${it.dy},${it.wait}" }).joinToString("|")

    companion object {
        const val N = 23
        /** Ticks between one lot of cats and the next. */
        const val WAVE = 60 * 20
        const val HELD = 60
        const val LAST = 50
        private fun around(at: Int) = intArrayOf(at - N - 1, at - N, at - N + 1, at - 1, at + 1, at + N - 1, at + N, at + N + 1)
        private fun apart(a: Int, b: Int) = max(abs(a % N - b % N), abs(a / N - b / N))
        private fun far(a: Int, b: Int) = abs(a % N - b % N) + abs(a / N - b / N)

        /** How the blocks lie, by how far across and down from the middle. The levels go round these, with more in the way each time. */
        private val PATTERNS = listOf<(Int, Int) -> Boolean>(
            { x, y -> abs(x) <= 7 && abs(y) <= 7 },
            { x, y -> abs(x) + abs(y) <= 9 },
            { x, y -> abs(x) <= 9 && abs(y) <= 9 && (x + y) % 2 == 0 },
            { x, y -> abs(x) <= 8 && abs(y) <= 8 && (abs(x) !in 3..4 || abs(y) <= 1) },
            { x, y -> x * x + y * y <= 72 && x * x + y * y > 5 },
            { x, y -> abs(x) <= 8 && abs(y) <= 9 && y % 3 != 0 },
            { x, y -> max(abs(x), abs(y)) in listOf(2, 3, 5, 6, 8) },
            { x, y -> abs(x) <= 9 && abs(y) <= 9 && (x % 4 != 0 || y % 4 != 0) && (x + 20) / 2 % 2 == (y + 20) / 2 % 2 },
            { x, y -> (abs(x) <= 3 || abs(y) <= 3) && abs(x) <= 8 && abs(y) <= 8 },
            { x, y -> abs(x) in 1..8 && abs(y) in 1..8 },
        )

        fun begin(level: Int = 1, speed: Speed = Speed.MEDIUM, random: Random = Random.Default) = make(level.coerceIn(1, LAST), 0, 3, speed, random)
        private fun make(level: Int, score: Int, lives: Int, speed: Speed, random: Random) = Rodent(min(level, LAST), random).apply {
            this.score = score; this.lives = lives; this.speed = speed
            val mid = N / 2; val round = (this.level - 1) / PATTERNS.size
            val pattern = PATTERNS[(this.level - 1) % PATTERNS.size]
            for (y in 0 until N) for (x in 0 until N) room[y * N + x] = when {
                x == 0 || y == 0 || x == N - 1 || y == N - 1 -> Kind.WALL
                x == mid && y == mid -> Kind.EMPTY
                pattern(x - mid, y - mid) -> Kind.BLOCK
                else -> Kind.EMPTY
            }
            fun put(kind: Kind, n: Int, where: (Int) -> Boolean) = repeat(n) {
                // The rows out from the mouse are left clear, so that it can always push its way out.
                room.indices.filter { where(it) && apart(it, mouse) > 2 && it % N != mid && it / N != mid }.randomOrNull(random)?.let { room[it] = kind }
            }
            // Walls take the place of blocks, and the traps go where there is nothing.
            put(Kind.WALL, min(2 * (this.level - 1), 12 + 7 * round)) { room[it] == Kind.BLOCK }
            put(Kind.HOLE, if (this.level < 4) 0 else 1 + this.level / 4) { room[it] == Kind.EMPTY }
            put(Kind.TRAP, if (this.level < 7) 0 else this.level / 5) { room[it] == Kind.EMPTY }
            repeat(if (this.level < 11) 0 else min(1 + (this.level - 11) / 8, 4)) { spot { apart(it, mouse) > 6 }?.let { balls += Yarn(it, 0, 0, 40) } }
            waves = min(2 + (this.level - 1) / 4, 5)
            send()
        }

        fun load(s: String?, random: Random = Random.Default): Rodent? = runCatching {
            val f = s!!.split('|')
            Rodent(f[0].toInt(), random).apply {
                score = f[1].toInt(); lives = f[2].toInt(); clock = f[3].toInt(); waves = f[4].toInt(); held = f[5].toInt()
                state = State.valueOf(f[6]); speed = Speed.valueOf(f[7]); mouse = f[8].toInt()
                check(f[9].length == N * N && mouse in room.indices)
                f[9].forEachIndexed { n, c -> room[n] = Kind.entries.first { it.sign == c } }
                if (f[10].isNotEmpty()) for (c in f[10].split(';')) c.split(',').map { it.toInt() }.let { (at, wait) -> all += Cat(at, wait) }
                if (f[11].isNotEmpty()) for (b in f[11].split(';')) b.split(',').map { it.toInt() }.let { (at, dx, dy, wait) -> balls += Yarn(at, dx, dy, wait) }
                for (c in all) c.stuck = around(c.at).none { it == mouse || open(it) }
            }
        }.getOrNull()
    }
}
