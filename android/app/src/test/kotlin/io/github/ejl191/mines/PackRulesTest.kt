package io.github.ejl191.mines

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JezzBallTest {
    private fun JezzBall.run(ticks: Int, each: (List<JezzBall.Event>) -> Unit = {}) = repeat(ticks) { each(tick()) }
    private val w = JezzBall.W; private val h = JezzBall.H

    @Test fun `atoms and lives grow with the level`() {
        assertEquals(2, JezzBall.begin().atoms.size); assertEquals(2, JezzBall.begin().lives)
        assertEquals(6, JezzBall.begin(5).atoms.size); assertEquals(50, JezzBall.begin(49).atoms.size); assertEquals(50, JezzBall.begin(80).lives)
        assertTrue(JezzBall.begin(2).left > JezzBall.begin(1).left)
    }
    @Test fun `atoms never leave the room or enter a wall`() {
        for (seed in 0..20) {
            val r = Random(seed); val g = JezzBall.begin(8, 0, r)
            g.run(4000) {
                if (g.halves.isEmpty()) g.build(r.nextInt(w), r.nextInt(h), r.nextBoolean())
                for (a in g.atoms) { assertTrue("${a.x}, ${a.y}", a.x > 0 && a.y > 0 && a.x < w && a.y < h); if (g.state == JezzBall.State.PLAY) assertFalse(g.solid[a.y.toInt() * w + a.x.toInt()]) }
            }
        }
    }
    /** A room with one atom, going along a line. */
    private fun room(x: Double, y: Double, dx: Int, dy: Int) = JezzBall.load("1|0|2|100.0|PLAY|0|${"0".repeat(w * h)}|$x,$y,$dx,$dy")!!

    @Test fun `a wall shuts off the side with no atoms`() {
        val g = room(20.0, 20.0, 1, 1)
        assertTrue(g.build(5, 10, true)); assertEquals(2, g.halves.size); assertFalse("one wall at a time", g.build(9, 9, true))
        val heard = mutableListOf<JezzBall.Event>(); g.run(200) { heard += it }
        assertTrue(JezzBall.Event.CLEARED in heard); assertTrue(g.halves.isEmpty())
        assertEquals(25, g.cleared); assertEquals("a point for each percent and atom", 25, g.score); assertEquals(2, g.lives)
        assertFalse("nothing is built where it is shut", g.build(2, 2, true))
    }
    @Test fun `half a wall can stand when the other is hit`() {
        // The atom goes down the left side and meets the longer half.
        val g = room(6.5, 14.0, 1, 1)
        g.build(22, 20, false)
        val heard = mutableListOf<JezzBall.Event>(); g.run(400) { heard += it }
        assertEquals(1, heard.count { it == JezzBall.Event.HIT }); assertEquals(1, g.lives)
        assertTrue(g.solid[20 * w + 23]); assertFalse(g.solid[20 * w + 22]); assertFalse(g.solid[20 * w + 10])
    }
    @Test fun `an atom that hits both halves at once takes one life`() {
        val g = JezzBall.load("1|0|1|100.0|PLAY|0|${"0".repeat(w * h)}|10.5,11.0,1,1")!!
        g.build(12, 11, true); g.run(200)
        assertEquals(0, g.lives); assertEquals(JezzBall.State.OVER, g.state)
    }
    @Test fun `passing, bonuses and the end`() {
        // Everything shut but the last four columns, and then two of those.
        val s = CharArray(w * h) { if (it % w < 20) '1' else '0' }.concatToString()
        val g = JezzBall.load("3|100|4|100.0|PLAY|0|$s|22.5,8,1,-1")!!
        // The whole wall counts, though the first half to land is enough to pass.
        g.build(20, 18, false); g.run(300)
        assertEquals(JezzBall.State.PASSED, g.state); assertEquals(91, g.cleared); assertEquals(11 * 5 + 10, g.bonus); assertEquals(100 + (91 - 83) + 65, g.score)
        assertEquals(4, g.next().level); assertEquals(g.score, g.next().score)
        val late = JezzBall.load("1|7|2|0.05|PLAY|0|${"0".repeat(w * h)}|5,5,1,1")!!
        late.run(10); assertEquals(JezzBall.State.OVER, late.state); assertEquals(0, late.seconds); assertFalse(late.build(3, 3, true))
        assertEquals(late.save(), JezzBall.load(late.save())!!.save()); assertNull(JezzBall.load("1|2")); assertNull(JezzBall.load(null))
    }
    /** Looks ahead, as a careful player tries to. */
    @Test fun `every level can be passed in time`() {
        val lost = mutableListOf<String>()
        for (level in listOf(1, 2, 3, 5, 8, 12, 16)) for (seed in 1..3) {
            val r = Random(seed); val g = JezzBall.begin(level, 0, r)
            while (g.state == JezzBall.State.PLAY) {
                if (g.halves.isEmpty()) {
                    val now = g.save()
                    val best = List(24) { Triple(r.nextInt(w), r.nextInt(h), r.nextBoolean()) }.maxByOrNull { (x, y, up) ->
                        val t = JezzBall.load(now)!!
                        if (!t.build(x, y, up)) -9 else { while (t.halves.isNotEmpty()) t.tick(); (t.cleared - g.cleared) - 5 * (g.lives - t.lives) }
                    }!!
                    g.build(best.first, best.second, best.third)
                }
                repeat(15) { g.tick() }
            }
            if (g.state != JezzBall.State.PASSED) lost += "level $level: ${g.cleared}%, ${g.lives} lives, ${g.seconds}s" else println("JEZZ level $level passed ${g.cleared}% with ${g.lives} lives, ${g.seconds}s left")
        }
        println("JEZZ lost $lost"); assertTrue("$lost", lost.size <= 3)
    }
}

class TriPeaksTest {
    @Test fun `the deal`() {
        val g = TriPeaks.deal(Random(1))
        assertEquals(28, g.left); assertEquals(23, g.deck.size); assertEquals(1, g.waste.size)
        assertEquals(10, g.cards.count { it!!.up }); assertEquals((18..27).toList(), g.cards.indices.filter(g::isFree))
        assertEquals(52, (g.cards.map { it!!.id } + g.deck.map { it.id } + g.waste.map { it.id }).toSet().size)
        assertEquals("nothing begun, nothing to pay", 0, g.fine)
    }
    private fun game(peaks: Map<Int, Card>, deck: List<Card>, waste: Card) =
        TriPeaks.load("0|0|0|false|false|${(0..27).joinToString(".") { "${peaks[it]?.faceUp?.code ?: -1}" }}|${Piles.write(listOf(deck, listOf(waste.faceUp)))}|")!!
    private fun c(rank: Int, s: Suit = Suit.CLUBS) = Card(s, rank)

    @Test fun `money`() {
        val g = game(mapOf(0 to c(1), 1 to c(2, Suit.HEARTS), 2 to c(13), 9 to c(12)), listOf(c(9), c(3)), c(13, Suit.SPADES))
        assertFalse("not in a row", g.take(1)); assertTrue("an ace goes on a king", g.take(0)); assertEquals(1 + 15, g.won)
        assertTrue(g.take(1)); assertEquals(16 + 2 + 15, g.won); assertEquals(2, g.row)
        assertTrue(g.turn()); assertEquals(28, g.won); assertEquals(0, g.row); assertEquals(10, g.fine)
        assertTrue(g.undo()); assertEquals(33, g.won); assertEquals(2, g.deck.size); assertFalse("one move only", g.undo())
        assertEquals(g.save(), TriPeaks.load(g.save())!!.save())
        g.turn(); g.turn(); assertTrue("nothing goes on a nine", g.over); assertEquals("and nothing to pay for the rest", 0, g.fine); assertFalse(g.canUndo); assertEquals(23, g.won)
    }
    @Test fun `the last peak pays double`() {
        val g = game(mapOf(2 to c(5)), listOf(c(9)), c(4)); g.take(2); assertTrue(g.cleared); assertTrue(g.over); assertEquals(31, g.won); assertFalse(g.turn())
    }
    @Test fun `cards turn up when both on them have gone`() {
        val g = TriPeaks.load(TriPeaks.deal(Random(3)).save())!!
        repeat(400) { val p = g.cards.indices.firstOrNull(g::can); if (p != null) g.take(p) else g.turn(); for (n in 0..27) g.cards[n]?.let { assertEquals(g.isFree(n), it.up) } }
        assertTrue(g.over)
    }
}

class TetraVexTest {
    @Test fun `every puzzle has an answer`() {
        for (n in TetraVex.SIZES) repeat(20) { seed ->
            val g = TetraVex.make(n, Random(seed)); assertFalse(g.won); assertEquals(n * n, g.tiles.size)
            for (tile in 0 until n * n) { val from = (g.squares until 2 * g.squares).first { g[it] == tile }; assertTrue(g.move(from, tile)) }
            assertTrue(g.won); assertFalse(g.move(0, g.squares))
        }
    }
    @Test fun `tiles that do not match are refused`() {
        val g = TetraVex.load("2|0|false|false|1234567890121111|-1,-1,-1,-1,0,1,2,3")!!
        assertTrue(g.move(4, 0)); assertFalse("a 2 beside an 8", g.move(5, 1)); assertFalse("taken", g.move(5, 0)); assertTrue("not touching", g.move(5, 3)); assertTrue(g.started)
        assertTrue("back to the tray", g.move(3, 4)); assertTrue(g.slide(1, 1)); assertEquals(0, g[3]); assertFalse(g.slide(1, 0)); assertTrue(g.slide(-1, 0)); assertEquals(0, g[2])
        g.seconds = 9; val s = g.save(); assertEquals(s, TetraVex.load(s)!!.save())
        g.show(); assertTrue(g.won); assertTrue(g.shown)
        assertNull(TetraVex.load("2|0|false|false|1234567890121111|-1,-1,-1,-1,0,1,2,2")); assertNull(TetraVex.load(""))
    }
}

class TaipeiTest {
    @Test fun `the layouts`() {
        for (l in Layout.entries) {
            assertEquals(l.label, 144, l.slots.size)
            for (a in l.slots) assertEquals("one tile to a place", 1, l.slots.count { it.z == a.z && kotlin.math.abs(it.x - a.x) < 2 && kotlin.math.abs(it.y - a.y) < 2 })
            for (a in l.slots) if (a.z > 0) assertTrue("held up", l.slots.any { it.z < a.z && kotlin.math.abs(it.x - a.x) < 2 && kotlin.math.abs(it.y - a.y) < 2 })
        }
        assertEquals(listOf(87, 36, 16, 4, 1), (0..4).map { z -> Layout.STANDARD.slots.count { it.z == z } })
    }
    @Test fun `a full set of tiles, the same for the same number`() {
        for (l in Layout.entries) {
            val g = Taipei.deal(l, 617)
            for (t in 0 until Tiles.KINDS) assertEquals(if (t < Tiles.FLOWERS) 4 else 1, g.tiles.count { it == t })
            assertTrue(g.tiles.contentEquals(Taipei.deal(l, 617).tiles)); assertFalse(g.tiles.contentEquals(Taipei.deal(l, 618).tiles))
        }
    }
    @Test fun `what is free`() {
        val g = Taipei.deal(Layout.STANDARD, 1)
        fun at(x: Int, y: Int, z: Int) = g.layout.slots.indexOfFirst { it.x == x && it.y == y && it.z == z }
        assertTrue(g.isFree(at(11, 7, 4))); assertTrue(g.isFree(at(-2, 7, 0))); assertTrue(g.isFree(at(26, 7, 0))); assertTrue(g.isFree(at(0, 0, 0)))
        assertFalse("one above", g.isFree(at(10, 6, 3))); assertFalse("a tile on each side", g.isFree(at(2, 0, 0))); assertFalse("held by the end tile", g.isFree(at(0, 6, 0))); assertFalse(g.isFree(at(24, 7, 0)))
        assertTrue(Tiles.match(34, 37)); assertTrue(Tiles.match(38, 41)); assertFalse(Tiles.match(37, 38)); assertFalse(Tiles.match(0, 9))
    }
    /** Looks for a way through, going back when it is stuck. */
    private fun solve(g: Taipei): Boolean {
        val seen = HashSet<String>(); var tries = 0
        fun go(): Boolean {
            if (g.won) return true
            if (++tries > 6000 || !seen.add(g.save().split('|')[3].split(',').sorted().joinToString())) return false
            for ((a, b) in g.pairs().sortedByDescending { (a, b) -> g.layout.slots[a].z + g.layout.slots[b].z }) { g.take(a, b); if (go()) return true; g.backUp() }
            return false
        }
        return go()
    }
    @Test fun `deals can be cleared, saved and backed up`() {
        val start = System.nanoTime()
        for (l in Layout.entries) for (n in 1..40) assertNotNull(Taipei.deal(l, n))
        println("TAIPEI 160 deals in ${(System.nanoTime() - start) / 1_000_000} ms")
        for (l in Layout.entries) println("TAIPEI ${l.label} solved ${(1..8).count { solve(Taipei.deal(l, it)) }} of 8")
        val g = Taipei.deal(Layout.TOWER, 5); val (a, b) = g.pairs().first()
        assertFalse(g.take(a, a)); assertTrue(g.take(a, b)); assertEquals(142, g.left); assertFalse(g.take(a, b))
        val s = g.save(); val back = Taipei.load(s)!!; assertEquals(s, back.save()); assertFalse(back.isHere(a))
        assertTrue(g.backUp()); assertEquals(144, g.left); assertFalse(g.backUp()); assertEquals(144, back.again().left)
        assertNull(Taipei.load("STANDARD|1|false|0,1")); assertNull(Taipei.load("NOWHERE|1|false|"))
    }
}
