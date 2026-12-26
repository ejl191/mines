package io.github.ejl191.mines

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GolfTest {
    @Test fun `dealing, playing, taking back and saving`() {
        var cleared = 0; var left = 0
        for (n in 1..300) {
            val g = Golf.deal(Random(n)); val start = g.save()
            assertEquals(35, g.left); assertEquals(16, g.deck.size); assertEquals(1, g.waste.size)
            while (!g.over) {
                val c = (0..6).filter(g::can).maxByOrNull { g.columns[it].size }
                val was = g.save()
                if (c != null) assertTrue(g.take(c)) else assertTrue(g.turn())
                if (!g.over) { assertTrue(g.undo()); assertEquals(was, g.save()); if (c != null) g.take(c) else g.turn() }
                assertEquals(g.save(), Golf.load(g.save())!!.save())
            }
            assertEquals(52, (g.columns + listOf(g.deck, g.waste)).flatten().map { it.id }.distinct().size)
            if (g.cleared) cleared++; left += g.left
            assertEquals(start, Golf.deal(Random(n)).save())
        }
        println("golf: cleared $cleared of 300 by a simple player, ${left / 300} left on average")
        assertTrue(left / 300 in 5..20)
    }
    @Test fun `nothing goes on a king, and an ace only next to a two`() {
        fun game(top: Int, on: Int): Golf {
            val rest = Card.deck().filter { it.id != Card(Suit.CLUBS, top).id && it.id != Card(Suit.SPADES, on).id }.toMutableList()
            return Golf.load("false||" + Piles.write(List(7) { if (it == 0) listOf(Card(Suit.CLUBS, top).faceUp) else emptyList() } + listOf(rest, listOf(Card(Suit.SPADES, on).faceUp))))!!
        }
        assertFalse(game(12, 13).can(0)); assertTrue(game(13, 12).can(0)); assertFalse(game(1, 13).can(0)); assertFalse(game(13, 1).can(0)); assertTrue(game(2, 1).can(0)); assertTrue(game(1, 2).can(0)); assertFalse(game(5, 5).can(0))
        assertNull(Golf.load("rubbish")); assertNull(Golf.load(null))
    }
}

class TutTest {
    @Test fun `dealing, playing, taking back and saving`() {
        var won = 0; var left = 0
        for (n in 1..300) {
            val g = Tut.deal(Random(n)); val start = g.save()
            var turns = 0
            while (!g.won && !g.stuck && turns < 60) {
                val m = g.options().maxByOrNull { (a, b) -> listOf(a, b).count { it in 0..27 } }
                val was = g.save()
                if (m != null) { assertTrue(g.take(m.first, m.second)); turns = 0 } else { assertTrue(g.turn()); turns++ }
                if (!g.won) { assertTrue(g.undo()); assertEquals(was, g.save()); if (m != null) g.take(m.first, m.second) else g.turn() }
                assertEquals(g.save(), Tut.load(g.save())!!.save())
            }
            assertTrue("it always ends", g.won || g.stuck)
            if (g.won) won++; left += g.left
            if (!g.won) { while (g.undo()) Unit; assertEquals(start, g.save()) }
        }
        println("tut: won $won of 300 by a simple player, ${left / 300} left on average")
        assertTrue(won > 0)
    }
    @Test fun `pairs that cover each other, kings and the pile`() {
        val tomb = MutableList(28) { -1 }
        fun c(s: Suit, r: Int) = Card(s, r).faceUp.code
        // An 8 with only a 5 on it; and a queen that is covered by an ace and something else.
        tomb[0] = c(Suit.CLUBS, 8); tomb[1] = c(Suit.HEARTS, 5); tomb[3] = c(Suit.CLUBS, 13)
        fun game(waste: List<Card>) = Tut.load("false||${tomb.joinToString(".")}|${Piles.write(listOf(emptyList(), waste.map { it.faceUp }))}")!!
        val g = game(listOf(Card(Suit.CLUBS, 2), Card(Suit.HEARTS, 11), Card(Suit.SPADES, 13)))
        assertFalse("the 5 is under the king", g.match(0, 1)); assertTrue(g.isKing(3)); assertTrue(g.isKing(Tut.WASTE)); assertFalse(g.isKing(0))
        assertTrue(g.take(3)); assertTrue(g.match(1, 0)); assertFalse("only the top of the pile counts", g.isFree(Tut.UNDER))
        assertTrue(g.take(Tut.WASTE)); assertTrue("two in the pile", g.match(Tut.WASTE, Tut.UNDER)); val was = g.save(); assertTrue(g.take(Tut.UNDER, Tut.WASTE)); assertEquals(0, g.waste.size); g.undo(); assertEquals(was, g.save())
        assertTrue(g.take(0, 1)); assertTrue(g.won); assertFalse(g.canUndo)
        val dead = game(listOf(Card(Suit.CLUBS, 3))); dead.take(3); dead.take(0, 1); assertTrue(dead.won)
    }
}

class PeggedTest {
    /** Whether the pegs can be brought down to one in the middle, going through each position once. */
    private fun solve(g: Pegged, seen: HashSet<Long>): Boolean {
        if (g.perfect) return true
        if (!seen.add(g.pegs)) return false
        for (h in Pegged.HOLES) for (to in g.jumps(h)) { g.move(h, to); if (solve(g, seen)) return true; g.undo() }
        return false
    }
    @Test fun `every pattern can be solved`() {
        assertEquals(listOf(6, 9, 11, 17, 16, 24, 32), Pegged.Pattern.entries.map { it.count })
        assertEquals(33, Pegged.HOLES.size)
        for (p in Pegged.Pattern.entries) {
            val g = Pegged(p); assertTrue("$p", solve(g, HashSet())); assertTrue(g.won && g.over && g.perfect)
            val h = Pegged.load(g.save())!!; assertEquals(g.pegs, h.pegs); assertEquals(1, h.left)
            while (g.undo() != null) Unit; assertEquals(p.pegs, g.pegs)
        }
    }
    @Test fun `jumps`() {
        val g = Pegged(Pegged.Pattern.SOLITAIRE)
        assertEquals(4, Pegged.HOLES.sumOf { g.jumps(it).size }); assertFalse(g.move(24, 10)); assertFalse(g.move(9, 24)); assertTrue(g.move(10, 24)); assertEquals(31, g.left); assertFalse(g.has(17))
    }
}

class KlotskiTest {
    @Test fun `every level can be solved in as few moves as it says, and no fewer`() {
        for (n in Klotski.LEVELS.indices) {
            val g = Klotski(n); val w = g.level.width; val h = g.level.height
            // Blocks of one shape are as good as each other, so a position is which shape starts where.
            val shapes = g.blocks.map { it.cells.toSet() to it.main }.distinct(); val kind = g.blocks.map { b -> shapes.indexOf(b.cells.toSet() to b.main) }
            val cells = shapes.map { s -> s.first.map { (x, y) -> y * w + x }.toIntArray() }; val wide = shapes.map { s -> s.first.maxOf { it.first } }; val tall = shapes.map { s -> s.first.maxOf { it.second } }
            val main = shapes.indexOfFirst { it.second }; val goal = (h - 2) * w + g.level.exit
            // By a square that it fills, since two corner pieces can have the same corner.
            fun key(at: IntArray) = String(CharArray(w * h) { '.' }.also { c -> at.forEachIndexed { b, p -> c[p + cells[kind[b]].min()] = 'a' + kind[b] } })
            val first = IntArray(g.blocks.size) { g.y(it) * w + g.x(it) }
            val seen = HashSet<String>().apply { add(key(first)) }
            var edge = listOf(first); var steps = 0; var done = false
            while (!done && edge.isNotEmpty()) {
                steps++
                val next = mutableListOf<IntArray>()
                for (at in edge) {
                    val full = BooleanArray(w * h); at.forEachIndexed { b, p -> for (c in cells[kind[b]]) full[p + c] = true }
                    for (b in at.indices) {
                        val k = kind[b]; for (c in cells[k]) full[at[b] + c] = false
                        val been = BooleanArray(w * h); been[at[b]] = true; val go = ArrayDeque(listOf(at[b]))
                        while (go.isNotEmpty()) {
                            val p = go.removeLast()
                            for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                                val x = p % w + dx; val y = p / w + dy; val q = y * w + x
                                if (x < 0 || y < 0 || x + wide[k] >= w || y + tall[k] >= h || been[q] || cells[k].any { full[q + it] }) continue
                                been[q] = true; go += q
                                val to = at.copyOf(); to[b] = q
                                if (seen.add(key(to))) { next += to; if (k == main && q == goal) done = true }
                            }
                        }
                        for (c in cells[k]) full[at[b] + c] = true
                    }
                }
                edge = next
            }
            assertTrue("${g.level.name} can be solved", done); assertEquals(g.level.name, g.level.best, steps)
        }
        assertEquals(24, Klotski.LEVELS.size); assertEquals(Klotski.LEVELS.map { it.best }.sorted(), Klotski.LEVELS.map { it.best })
    }
    @Test fun `counting moves`() {
        val g = Klotski(Klotski.LEVELS.indexOfFirst { it.name == "Red Donkey" }); val start = g.save()
        val left = g.blocks.indices.first { g.x(it) == 0 && g.y(it) == 4 }
        assertFalse(g.slide(left, 0, -1)); assertTrue(g.slide(left, 1, 0)); assertTrue(g.slide(left, 1, 0)); assertEquals("the same block again is one move", 1, g.moves)
        assertEquals(g.save(), Klotski.load(g.save())!!.save())
        g.slide(left, -1, 0); assertEquals(1, g.moves); g.slide(left, -1, 0); assertEquals("back where it was", 0, g.moves); assertEquals(start, g.save())
        g.slide(left, 1, 0); assertTrue(g.undo()); assertEquals(start, g.save()); assertFalse(g.undo())
    }
}

class TicTacDropTest {
    @Test fun `grids, balls and lines`() {
        val g = TicTacDrop(TicTacDrop.Shape.RECTANGLE, 6, 7, 4)
        assertEquals(69, g.lines.size)
        for (c in listOf(3, 4, 3, 4, 3, 4)) g.play(c); assertEquals(0, g.winner); g.play(3); assertEquals(1, g.winner); assertTrue(g.over); assertEquals(-1, g.play(0))
        assertArrayEquals(intArrayOf(17, 24, 31, 38), g.line!!.sortedArray())
        assertEquals(g.save(), TicTacDrop.load(g.save())!!.save()); assertEquals(17, g.undo()); assertEquals(0, g.winner); assertEquals(1, g.turn)
        for (s in TicTacDrop.Shape.entries) for (r in TicTacDrop.SIZES) for (c in TicTacDrop.SIZES) {
            val b = TicTacDrop(s, r, c, 3); val open = b.cells.indices.count(b::inside)
            assertTrue("$s $r $c", b.possible)
            assertEquals("$s $r $c is the same both ways round", (0 until c).map { b.top[it] to b.bottom[it] }, (0 until c).reversed().map { b.top[it] to b.bottom[it] })
            // Filling it up and taking it all back.
            val r2 = Random(r * c); while (!b.over) b.play((0 until c).filter(b::can).random(r2)); if (b.winner == 0) assertEquals(open, b.moves.size)
            while (b.undo() >= 0) Unit; assertTrue(b.cells.all { it == 0 })
        }
        assertFalse(TicTacDrop(TicTacDrop.Shape.DIAMOND, 4, 4, 5).possible)
    }
    @Test fun `each skill beats the one below`() {
        for ((strong, weak) in listOf(1 to 0, 2 to 1)) {
            var wins = 0; var losses = 0
            for (n in 1..12) {
                val g = TicTacDrop(TicTacDrop.Shape.RECTANGLE, 6, 7, 4); val r = Random(n); val first = n % 2
                while (!g.over) g.play(g.best(if ((g.turn == 1) == (first == 1)) strong else weak, r, 30_000))
                if (g.winner != 0) if ((g.winner == 1) == (first == 1)) wins++ else losses++
            }
            println("drop: skill $strong against $weak: $wins won, $losses lost"); assertTrue("$strong $weak: $wins, $losses", wins > losses + 3)
        }
    }
    @Test fun `it takes a win and stops one`() {
        val g = TicTacDrop(TicTacDrop.Shape.RECTANGLE, 6, 7, 4)
        for (c in listOf(0, 6, 0, 6, 0)) g.play(c); for (s in 1..2) assertEquals(0, g.best(s)); g.play(5); for (s in 1..2) assertEquals(0, g.best(s))
    }
}

class RodentTest {
    private val n = Rodent.N
    private fun at(x: Int, y: Int) = y * n + x
    /** A room with only what is given in it. */
    private fun room(mouse: Int, cats: List<Int> = emptyList(), waves: Int = 1, lives: Int = 3, fill: Map<Int, Char> = emptyMap()): Rodent {
        val map = String(CharArray(n * n) { fill[it] ?: if (it % n == 0 || it % n == n - 1 || it < n || it >= n * (n - 1)) '#' else '.' })
        return Rodent.load("1|0|$lives|0|$waves|0|PLAY|MEDIUM|$mouse|$map|${cats.joinToString(";") { "$it,9999" }}|", Random(1))!!
    }
    @Test fun `pushing blocks`() {
        val g = room(at(5, 5), listOf(at(20, 20)), fill = mapOf(at(6, 5) to 'b', at(7, 5) to 'b', at(5, 6) to 'b', at(5, 7) to '#', at(9, 5) to 'c', at(6, 6) to 'b'))
        assertTrue(g.move(1, 0)); assertEquals(at(6, 5), g.mouse); assertEquals(Rodent.Kind.BLOCK, g.room[at(7, 5)]); assertEquals(Rodent.Kind.BLOCK, g.room[at(8, 5)])
        assertTrue(g.move(1, 0)); assertEquals("cheese is squashed", Rodent.Kind.BLOCK, g.room[at(9, 5)]); assertEquals(0, g.score)
        assertTrue(g.move(-1, 0)); assertTrue(g.move(-1, 0)); assertFalse("a wall holds it", g.move(0, 1)); assertFalse("not cornerwise", g.move(1, 1)); assertTrue("but it can go cornerwise", g.move(1, -1))
        assertEquals(g.save(), Rodent.load(g.save())!!.save())
    }
    @Test fun `shutting cats in makes cheese, and the last lot ends the level`() {
        val pen = (1..3).flatMap { x -> (1..3).map { at(x, it) } }.filter { it != at(1, 1) && it != at(3, 2) && it != at(2, 1) }.associateWith { 'b' }
        // One cat in the corner with one way out, at (2, 1), that a block can be pushed into.
        val g = room(at(5, 1), listOf(at(1, 1)), fill = pen + mapOf(at(3, 1) to 'b'))
        g.tick(); assertEquals(1, g.cats.size); assertFalse(g.cats[0].stuck)
        assertTrue(g.move(-1, 0)); assertTrue(g.move(-1, 0)); assertEquals(0, g.cats.size); assertEquals(Rodent.Kind.CHEESE, g.room[at(1, 1)]); assertTrue(Rodent.Event.CHEESE in g.tick()); assertEquals(Rodent.State.PLAY, g.state)
        var ticks = 0; while (g.cats.isEmpty() && ticks++ < 100) g.tick(); assertTrue("more come soon", g.cats.isNotEmpty()); assertEquals(0, g.waves)
        val last = room(at(5, 1), listOf(at(1, 1)), 0, fill = pen + mapOf(at(3, 1) to 'b')); last.move(-1, 0); last.move(-1, 0); assertEquals(Rodent.State.PASSED, last.state); assertEquals(2, last.next().level)
    }
    @Test fun `cats, traps, holes and cheese`() {
        val g = room(at(5, 5), listOf(at(9, 5)), fill = mapOf(at(4, 5) to 'c', at(3, 5) to 'o', at(2, 5) to 't'))
        g.move(-1, 0); assertEquals(100, g.score); g.move(-1, 0); assertFalse("stuck in a hole", g.move(-1, 0)); repeat(Rodent.HELD) { g.tick() }
        assertTrue(g.move(-1, 0)); assertEquals(Rodent.State.CAUGHT, g.state); assertEquals(2, g.lives); g.again(); assertEquals(Rodent.State.PLAY, g.state)
        val hunt = Rodent.load(room(at(5, 5), listOf(at(12, 5)), lives = 1).save().replace(",9999", ",1"))!!
        var ticks = 0; while (hunt.state == Rodent.State.PLAY && ticks++ < 2000) hunt.tick(); assertEquals("a cat finds a mouse that stands still", Rodent.State.OVER, hunt.state)
        val hole = Rodent.load(room(at(5, 5), listOf(at(7, 5)), lives = 1, fill = mapOf(at(4, 5) to 'o')).save().replace(",9999", ",5"))!!; hole.move(-1, 0); ticks = 0; while (hole.state == Rodent.State.PLAY && ticks++ < 2000) hole.tick(); assertEquals("and in a hole", Rodent.State.OVER, hole.state)
    }
    @Test fun `every level has room to play`() {
        for (l in 1..Rodent.LAST) {
            val g = Rodent.begin(l, random = Random(l)); val r = Random(l)
            assertTrue("$l", g.cats.isNotEmpty()); assertTrue(g.cats.none { it.at == g.mouse }); assertTrue(g.room.count { it == Rodent.Kind.BLOCK } > 60)
            assertTrue("$l: the mouse can get out", listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1).all { (x, y) -> Rodent.load(g.save().split('|').take(10).joinToString("|") + "||")!!.move(x, y) })
            // Nothing goes wrong however it is played.
            repeat(4000) { g.move(r.nextInt(-1, 2), r.nextInt(-1, 2)); g.tick(); if (g.state == Rodent.State.CAUGHT) g.again() }
            assertTrue(g.cats.all { g.room[it.at] == Rodent.Kind.EMPTY }); assertEquals(g.cats.size, g.cats.map { it.at }.distinct().size)
            assertEquals(g.save(), Rodent.load(g.save())!!.save())
        }
    }
}

class InkBallTest {
    private fun InkBall.run(seconds: Double, each: () -> Unit = {}): List<InkBall.Event> = buildList { repeat((seconds / InkBall.TICK).toInt()) { addAll(tick()); each() } }
    /** One ball in the first room, going where it is told. */
    private fun one(ball: String, board: Int = 0, queue: String = "") = InkBall.load(InkBall.begin(0, Random(1)).save().split('|').toMutableList().let { f -> f[0] = "$board"; f[7] = InkBall.load("$board|PLAY|0|0|0|90.0|99.0|${InkBall.ROOMS[board].let { r -> val m = InkBall::class.java; String(CharArray(289) { n -> tiles(board)[n] }) }}||")!!.let { String(CharArray(289) { n -> it.tile(n % 17, n / 17) }) }; f[6] = "99.0"; f[8] = queue; f[9] = ball; f.joinToString("|") })!!
    private fun tiles(board: Int): String { var g = InkBall.begin(0); repeat(board) { g = g.next() }; return String(CharArray(289) { g.tile(it % 17, it / 17) }) }

    @Test fun `balls bounce off walls and ink`() {
        val g = one("8.0,8.0,3.4,0.0,1", 1, "1")
        val line = g.draw(10.0, 6.0); assertTrue(g.go(line, 10.0, 11.0))
        assertTrue(InkBall.Event.INK in g.run(1.0)); assertTrue(g.balls[0].dx < 0); assertTrue("the line is used up", g.ink.isEmpty()); assertFalse(g.go(line, 9.0, 9.0))
        assertTrue(InkBall.Event.BOUNCE in g.run(3.0)); assertTrue(g.balls[0].dx > 0)
        repeat(30) { g.lift(g.draw(1.0, 1.0).also { l -> g.go(l, 2.0, 2.0 + it * .1) }) }; assertEquals(InkBall.LINES, g.ink.size); g.lift(g.draw(5.0, 5.0)); assertEquals("a dot is not a line", InkBall.LINES - 1, g.ink.size)
    }
    @Test fun `holes, paint and blocks`() {
        // The red hole of the second room is at 4, 13.
        val right = one("4.0,9.0,0.0,3.4,1", 1, ""); assertTrue(InkBall.Event.PASSED in right.run(2.0)); assertEquals(InkBall.State.PASSED, right.state); assertEquals(200 + right.bonus, right.score); assertTrue(right.bonus > 0); assertEquals(2, right.next().board)
        val wrong = one("4.0,9.0,0.0,3.4,2", 1, "1"); assertTrue(InkBall.Event.WRONG in wrong.run(2.0)); assertEquals(InkBall.State.OVER, wrong.state)
        val grey = one("4.0,9.0,0.0,3.4,0", 1, "1"); grey.run(2.0); assertEquals(InkBall.State.PLAY, grey.state); assertEquals(0, grey.score)
        val paint = one("8.0,6.0,0.0,-3.4,0", 7, "1"); assertTrue(InkBall.Event.PAINT in paint.run(2.0)); assertEquals(1, paint.balls[0].colour)
        val brick = one("8.5,4.0,0.0,3.4,1", 5, "1"); assertTrue(InkBall.Event.BREAK in brick.run(1.0)); assertEquals(1, brick.blocks); assertEquals('.', brick.tile(8, 5))
        assertFalse(brick.put(0, 0)); assertTrue(brick.put(3, 10)); assertEquals('x', brick.tile(3, 10)); assertFalse("none left", brick.put(3, 12))
        assertEquals(brick.save(), InkBall.load(brick.save())!!.save())
    }
    @Test fun `balls stay in the room at a steady pace, and there is time to draw`() {
        var early = 0; var tries = 0
        for (b in InkBall.ROOMS.indices) for (seed in 1..6) {
            var g = InkBall.begin(0, Random(seed)); repeat(b) { g = g.next() }
            var t = 0
            while (g.state == InkBall.State.PLAY && t++ < 9000) {
                g.tick()
                for (x in g.balls) { assertTrue("$b: ${x.x}, ${x.y}", x.x in 1.0..16.0 && x.y in 1.0..16.0); assertTrue(hypot(x.dx, x.dy) < 14) }
            }
            tries++; if (t < 200) early++
            assertTrue(g.state != InkBall.State.PLAY || t >= 9000)
        }
        println("inkball: $early of $tries boards were lost in the first two seconds without a line drawn"); assertTrue(early * 12 < tries)
    }
    @Test fun `time runs out`() { val g = InkBall.load(one("8.0,8.0,3.4,1.0,0", 0, "0").save().replace(Regex("""\|1[12]\d\.\d+\|"""), "|0.5|"))!!; g.run(1.0); assertEquals(InkBall.State.OVER, g.state) }
}

class ChessTest {
    private fun count(b: Board, depth: Int): Long {
        if (depth == 0) return 1
        val all = IntArray(256); val n = b.moves(all); var sum = 0L
        for (i in 0 until n) if (b.make(all[i])) { sum += count(b, depth - 1); b.undo(all[i]) }
        return sum
    }
    /** The numbers of positions that every chess program checks itself against. */
    @Test fun `the moves are the rules of chess`() {
        for ((fen, depth, want) in listOf(
            Triple(Board.START, 4, 197_281L), Triple("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1", 3, 97_862L),
            Triple("8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1", 5, 674_624L), Triple("r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1", 4, 422_333L),
            Triple("rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8", 3, 62_379L),
        )) { val b = Board.of(fen); val key = b.key; val worth = b.worth(); assertEquals(fen, want, count(b, depth)); assertEquals(key, b.key); assertEquals(worth, b.worth()) }
    }
    @Test fun `a position is worth the same whichever side it is seen from`() {
        for (fen in listOf("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R", "8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8", "rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R")) {
            val turned = fen.split('/').reversed().joinToString("/") { r -> r.map { if (it.isUpperCase()) it.lowercaseChar() else it.uppercaseChar() }.joinToString("") }
            assertEquals(fen, Board.of("$fen w - - 0 1").worth(), Board.of("$turned b - - 0 1").worth())
        }
    }
    @Test fun `how games end, and how moves are written`() {
        val mate = Chess(); for (m in "f2f3 e7e5 g2g4 d8h4".split(' ')) assertTrue(m, mate.play(m)); assertEquals(Chess.End.MATE, mate.end); assertEquals("f3 e5 g4 Qh4#", mate.written.joinToString(" "))
        assertEquals(mate.save(), Chess.load(mate.save())!!.save()); assertTrue(mate.undo()); assertNull(mate.end); assertEquals(3, mate.moves.size)
        val again = Chess(); repeat(2) { for (m in "g1f3 g8f6 f3g1 f6g8".split(' ')) again.play(m) }; assertEquals(Chess.End.REPEATED, again.end)
        assertEquals(Chess.End.STALEMATE, Chess("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1").end); assertEquals(Chess.End.BARE, Chess("7k/8/6K1/8/8/8/8/6N1 b - - 0 1").end); assertNull(Chess("7k/8/6K1/8/8/8/8/6R1 b - - 0 1").end)
        assertEquals(Chess.End.QUIET, Chess("7k/8/6K1/8/8/8/8/6R1 b - - 100 90").end)
        val open = Chess(); for (m in "e2e4 e7e5 g1f3 b8c6 f1c4 g8f6 e1g1 f6e4 d2d4 e5d4 f1e1 d7d5 c4d5 d8d5 b1c3".split(' ')) assertTrue(m, open.play(m))
        assertEquals("e4 e5 Nf3 Nc6 Bc4 Nf6 O-O Nxe4 d4 exd4 Re1 d5 Bxd5 Qxd5 Nc3", open.written.joinToString(" ")); assertEquals(listOf(Board.BISHOP, Board.PAWN, Board.PAWN), open.lost(1)); assertEquals(listOf(Board.PAWN), open.lost(-1))
        val grow = Chess("8/P6k/8/8/8/8/7K/8 w - - 0 1"); assertEquals(4, grow.from(0x10).size); grow.play("a7a8q"); assertEquals("a8=Q", grow.written[0])
        val passing = Chess("4k3/8/8/8/5p2/8/4P3/4K3 w - - 0 1"); passing.play("e2e4"); assertTrue(passing.play("f4e3")); assertEquals("fxe3", passing.written[1]); assertEquals(0, passing.board.at[0x44])
        val two = Chess("4k3/8/8/8/8/8/4K3/R6R w - - 0 1"); two.play("a1d1"); assertEquals("Rad1", two.written[0])
    }
    @Test fun `it finds mates and takes what is free`() {
        for (level in 5..10) {
            assertEquals("level $level", "a1a8", Board.text(Thinker(Board.of("6k1/5ppp/8/8/8/8/5PPP/R5K1 w - - 0 1"), Random(1)).best(level, 1500)))
            assertEquals("level $level", "d1d8", Board.text(Thinker(Board.of("3q2k1/5ppp/8/8/8/8/5PPP/3R2K1 w - - 0 1"), Random(1)).best(level, 1500)))
        }
        // Two moves deep: the queen is given up for a mate by the rook.
        assertEquals("d1d8", Board.text(Thinker(Board.of("r5k1/5ppp/8/8/8/8/3Q1PPP/3R2K1 w - - 0 1"), Random(1)).best(7, 1500)).let { if (it == "d2d8") "d1d8" else it })
    }
    @Test fun `every level plays whole games by the rules, and the higher ones win`() {
        for ((strong, weak) in listOf(4 to 1, 6 to 3, 8 to 5)) {
            var points = 0
            for (n in 0..3) {
                val g = Chess(); val r = Random(n); val white = n % 2 == 0; val t = Thinker(g.board, r)
                while (g.end == null && g.moves.size < 160) { val m = t.best(if ((g.board.side > 0) == white) strong else weak, 30); assertTrue(m in g.legal); g.play(m) }
                val ahead = g.board.at.filterIndexed { sq, _ -> sq and 0x88 == 0 }.sumOf { (if (it > 0) 1 else -1) * Board.VALUE[abs(it)] } * if (white) 1 else -1
                points += if (g.end == Chess.End.MATE) (if ((g.board.side < 0) == white) 2 else 0) else if (g.end == null && ahead > 300) 2 else if (g.end == null && ahead < -300) 0 else 1
                assertNotNull(Chess.load(g.save()))
            }
            println("chess: level $strong scored $points of 8 against level $weak"); assertTrue("$strong against $weak: $points", points >= 6)
        }
    }
}
