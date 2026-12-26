package io.github.ejl191.mines

import java.util.PriorityQueue
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeCellTest {
    private fun rows(g: FreeCell) = (0..6).map { r -> FreeCell.COLUMNS.mapNotNull { g.piles[it].getOrNull(r) }.joinToString(" ") }
    private fun game(text: String): FreeCell {
        val piles = List(16) { mutableListOf<Card>() }
        for (part in text.split(";")) part.trim().split(" ").let { w -> piles[w[0].toInt()] += w.drop(1).map(::card) }
        // Whatever is not mentioned lies, out of the way, at the head of the last column.
        val used = piles.flatten().map { it.id }
        piles[15].addAll(0, Card.deck().filter { it.id !in used }.map { it.faceUp })
        return FreeCell.load("1|0|${Piles.write(piles)}|")!!
    }
    private fun card(s: String) = Card(Suit.entries.first { it.name[0] == s.last() }, when (val r = s.dropLast(1)) { "A" -> 1; "J" -> 11; "Q" -> 12; "K" -> 13; else -> r.toInt() }).faceUp

    @Test fun `the numbered deals are Microsoft's`() {
        assertEquals(listOf("JD 2D 9H JC 5D 7H 7C 5H", "KD KC 9S 5S AD QC KH 3H", "2S KS 9D QD JS AS AH 3C", "4C 5C 10S QH 4H AC 4D 7S",
            "3S 10D 4S 10H 8H 2C JH 7D", "6D 8S 8D QS 6C 3D 8C 10C", "6S 9C 2H 6H"), rows(FreeCell.deal(1)))
        assertEquals(listOf("7D AD 5C 3S 5S 8C 2D AH", "10D 7S QD AC 6D 8H AS KH", "10H QC 3H 9D 6S 8D 3D 10C", "KD 5H 9S 3C 8S 7H 4D JS",
            "4C QS 9C 9H 7C 6H 2C 2S", "4S 10S 2H 5D JC 6C JH QH", "JD KS KC 4H"), rows(FreeCell.deal(617)))
        assertEquals("AH AS 4H AC 2D 6S 10S JS", rows(FreeCell.deal(11982))[0])
    }

    @Test fun `moving several cards needs room for them`() {
        val g = game("8 9S 8H 7C 6D; 9 9C; 10 10D; 11 KS; 12 KH; 13 KC; 14 KD")
        assertEquals(4, g.run(8)); assertEquals(5, g.room(10)); assertEquals(4, g.wanted(8, 10))
        assertTrue(g.move(11, 1, 0)); assertTrue(g.move(12, 1, 1))
        assertEquals("two free cells and two gaps", 12, g.room(10))
        for ((n, from) in listOf(13, 14).withIndex()) assertTrue(g.move(from, 1, 2 + n))
        assertEquals(16, g.room(10)); assertEquals("a gap that is being filled does not count", 8, g.room(11))
        for (n in 0..3) assertTrue(g.move(n, 1, 11 + n))
        assertTrue(g.move(9, 1, 10)); assertTrue(g.move(10, 2, 9))
        assertEquals("the nine stays, the rest go", 3, g.wanted(8, 9)); assertFalse(g.move(8, 4, 9)); assertTrue(g.move(8, 3, 9)); assertEquals(5, g.run(9))
    }

    @Test fun `too many cards`() {
        val g = game("0 KS; 1 KH; 2 KC; 8 9S 8H 7C; 9 10D; 10 QD; 11 QH; 12 QS; 13 QC; 14 JD")
        assertEquals(3, g.wanted(8, 9)); assertEquals(2, g.room(9)); assertTrue(g.belongs(8, 3, 9)); assertFalse(g.fits(8, 3, 9)); assertFalse(g.move(8, 3, 9))
        assertTrue(g.move(8, 1, 3)); assertFalse(g.toCell(8)); assertEquals(1, g.room(9))
    }

    @Test fun `cards go home by themselves once nothing needs them`() {
        val g = game("8 AS 2H 9C; 9 AH; 10 3H; 11 KS; 12 KH; 13 KC; 14 KD")
        assertTrue(g.move(8, 1, 0))
        // The two aces and the two, but not the three: the black twos are still out.
        assertEquals("[AH, 2H, AS]", "${g.homeward}")
        assertEquals("3H", "${g.piles[10].last()}"); assertEquals(49, g.left)
        assertTrue(g.undo()); assertEquals(52, g.left); assertFalse(g.canUndo); assertTrue(g.homeward.isEmpty()); assertTrue(g.started)
    }

    @Test fun `no moves left`() {
        val g = game("0 KS; 1 KH; 2 KC; 3 KD; 8 QS; 9 QC; 10 JS; 11 JC; 12 9S; 13 9C; 14 7S; 15 7C")
        assertEquals("7C", "${g.piles[15].last()}"); assertEquals(0, g.choices())
        assertTrue(game("0 KS; 1 KH; 2 KC; 8 QS; 9 QC; 10 JS; 11 JC; 12 9S; 13 9C; 14 7S; 15 7C").choices() == 8)
    }

    @Test fun `random play keeps every card, saves exactly, and undoes one move`() {
        val r = Random(5)
        for (n in 1..150) {
            val g = FreeCell.deal(r.nextInt(1, FreeCell.LAST + 1))
            repeat(80) {
                val all = (0..15).flatMap { f -> (1..g.run(f)).flatMap { c -> (0..15).filter { g.fits(f, c, it) }.map { Triple(f, c, it) } } }
                assertEquals("choices and moves agree", all.isEmpty(), g.choices() == 0)
                val (f, c, to) = all.randomOrNull(r) ?: return@repeat
                val was = Piles.write(g.piles)
                assertTrue(g.move(f, c, to))
                assertEquals(52, g.piles.flatten().map { it.id }.toSet().size)
                assertEquals(g.save(), FreeCell.load(g.save())!!.save())
                if (g.won) return@repeat
                if (r.nextInt(4) == 0) { assertTrue(g.undo()); assertEquals(was, Piles.write(g.piles)); assertFalse(g.undo()) }
            }
        }
        assertNull(FreeCell.load("1|0|1.2.3|")); assertNull(FreeCell.load(null))
    }

    /** A plain best-first search, to show that real deals can be won by these rules. */
    @Test fun `real deals can be won`() {
        val won = (1..8).filter(::win)
        println("SOLVED $won")
        assertTrue("$won", won.size >= 4)
    }
    private fun win(n: Int): Boolean {
            class Node(val state: String, val cost: Int)
            fun cost(g: FreeCell): Int {
                var c = g.left * 4 + FreeCell.CELLS.count { g.piles[it].isNotEmpty() } * 3
                for (p in FreeCell.COLUMNS) g.piles[p].let { col -> for (i in 1 until col.size) if (col.take(i).any { it.rank < col[i].rank }) c += 2 }
                return c
            }
            val seen = HashSet<String>()
            fun key(g: FreeCell) = FreeCell.CELLS.map { Piles.write(listOf(g.piles[it])) }.sorted().joinToString() + FreeCell.COLUMNS.map { Piles.write(listOf(g.piles[it])) }.sorted().joinToString("/")
            val open = PriorityQueue<Node>(compareBy { it.cost })
            open += Node(FreeCell.deal(n).save(), 0)
            var won = false; var looked = 0
            while (!won && open.isNotEmpty() && looked++ < 5_000) {
                val at = open.poll()!!.state
                val g0 = FreeCell.load(at)!!
                for (f in FreeCell.CELLS + FreeCell.COLUMNS) for (c in 1..g0.run(f)) {
                    val to = FreeCell.COLUMNS.filter { g0.fits(f, c, it) } + listOfNotNull(if (c == 1) g0.home(f) else null, if (c == 1 && f in FreeCell.COLUMNS) FreeCell.CELLS.find { g0.piles[it].isEmpty() } else null)
                    for (t in to) {
                        val g = FreeCell.load(at)!!
                        assertTrue(g.move(f, c, t))
                        if (g.won) won = true
                        if (seen.add(key(g))) open += Node(g.save(), cost(g))
                    }
                }
            }
            return won
    }
}

class ReversiTest {
    /** The rules again, square by square, to check the quick way against. */
    private fun slow(me: Long, you: Long, s: Int): Long {
        if ((me or you) ushr s and 1 != 0L) return 0
        var all = 0L
        for (dx in -1..1) for (dy in -1..1) if (dx != 0 || dy != 0) {
            var x = s % 8 + dx; var y = s / 8 + dy; var run = 0L
            while (x in 0..7 && y in 0..7 && you ushr (y * 8 + x) and 1 != 0L) { run = run or (1L shl (y * 8 + x)); x += dx; y += dy }
            if (x in 0..7 && y in 0..7 && me ushr (y * 8 + x) and 1 != 0L) all = all or run
        }
        return all
    }

    @Test fun `the start`() {
        val g = Reversi()
        assertTrue(g.redTurn); assertEquals(2, g.reds); assertEquals(2, g.blues); assertEquals(4, g.legal.countOneBits())
        assertTrue("red may have blue begin", g.canPass)
        assertTrue(g.pass()); assertFalse(g.redTurn); assertFalse(g.canPass)
        assertNull(g.play(0))
        val fresh = Reversi(); assertEquals(1, fresh.play((0..63).first(fresh::can))!!.countOneBits()); assertEquals(4, fresh.reds); assertEquals(1, fresh.blues)
    }

    @Test fun `random games follow the rules and save exactly`() {
        val r = Random(3)
        repeat(300) {
            val g = Reversi()
            while (!g.over) {
                assertEquals(g.save(), Reversi.load(g.save())!!.save())
                val (me, you) = if (g.redTurn) g.red to g.blue else g.blue to g.red
                val legal = (0..63).filter { slow(me, you, it) != 0L }
                assertEquals(legal, (0..63).filter(g::can))
                if (legal.isEmpty()) { assertTrue(g.canPass); g.pass(); continue }
                if (g.started) assertFalse(g.canPass)
                val s = legal.random(r)
                assertEquals(slow(me, you, s), g.play(s))
                assertEquals(0L, g.red and g.blue)
            }
            assertFalse(g.pass()); assertEquals(-1, g.best(Skill.MASTER))
        }
        assertNull(Reversi.load("3|1|true|true")); assertNull(Reversi.load("")); assertNull(Reversi.load(null))
    }

    /** How often [strong] beats [weak], from openings of four random moves, taking each colour in turn. */
    private fun rate(strong: Skill, weak: Skill?, games: Int): Double {
        val r = Random(11)
        var won = 0.0
        repeat(games) { n ->
            val g = Reversi()
            repeat(4) { g.play((0..63).filter(g::can).random(r)) }
            val red = n % 2 == 0
            while (!g.over) {
                if (g.legal == 0L) { g.pass(); continue }
                val who = if (g.redTurn == red) strong else weak
                g.play(if (who == null) (0..63).filter(g::can).random(r) else g.best(who).also { assertTrue(g.can(it)) })
            }
            val by = if (red) g.reds - g.blues else g.blues - g.reds
            won += if (by > 0) 1.0 else if (by == 0) .5 else 0.0
        }
        return (won / games).also { println("SKILL $strong beats ${weak ?: "chance"}: $it") }
    }
    @Test fun `each skill is better than the one below`() {
        assertTrue(rate(Skill.BEGINNER, null, 200) > .55)
        assertTrue(rate(Skill.NOVICE, Skill.BEGINNER, 200) > .7)
        assertTrue(rate(Skill.EXPERT, Skill.NOVICE, 60) > .65)
        assertTrue(rate(Skill.MASTER, Skill.EXPERT, 24) > .6)
    }

    @Test fun `the hardest skill does not keep anyone waiting`() {
        val r = Random(2)
        var worst = 0L
        repeat(6) {
            val g = Reversi()
            while (!g.over) {
                if (g.legal == 0L) { g.pass(); continue }
                val t = System.nanoTime(); val s = g.best(Skill.MASTER); worst = maxOf(worst, (System.nanoTime() - t) / 1_000_000)
                g.play(if (r.nextBoolean()) s else (0..63).filter(g::can).random(r))
            }
        }
        println("SKILL slowest move $worst ms")
        assertTrue("$worst ms", worst < 3000)
    }
}
