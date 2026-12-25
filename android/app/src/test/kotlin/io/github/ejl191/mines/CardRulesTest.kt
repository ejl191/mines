package io.github.ejl191.mines

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

private fun card(s: String) = Card(Suit.entries.first { it.name[0] == s.last() }, when (val r = s.dropLast(1)) { "A" -> 1; "J" -> 11; "Q" -> 12; "K" -> 13; else -> r.toInt() })
private fun cards(s: String) = if (s.isBlank()) listOf() else s.split(" ").map(::card)
private fun faces(c: Collection<Card>) = c.map { it.id }.sorted()

class SolitaireTest {
    private val all = faces(Card.deck())

    /** A game with chosen piles: "+" cards are face up. Cards not named go face down in the deck. */
    private fun set(three: Boolean = true, scoring: Scoring = Scoring.STANDARD, timed: Boolean = true, vararg at: Pair<Int, String>): Solitaire {
        val piles = List(13) { mutableListOf<Card>() }
        for ((n, s) in at) piles[n] += s.split(" ").map { if (it[0] == '+') card(it.drop(1)).faceUp else card(it) }
        val used = piles.flatten().map { it.id }.toSet()
        piles[0].addAll(0, Card.deck().filter { it.id !in used })
        return Solitaire.load("$three|$scoring|$timed|${if (scoring == Scoring.VEGAS) -52 else 0}|0|0|false|${piles[1].size.coerceAtMost(3)}|0|${Piles.write(piles)}|")!!
    }

    @Test fun `the deal`() {
        val g = Solitaire.deal(true, Scoring.STANDARD, true)
        assertEquals((1..7).toList(), Solitaire.ROWS.map { g.piles[it].size })
        assertTrue(Solitaire.ROWS.all { r -> g.piles[r].last().up && g.piles[r].dropLast(1).none { it.up } })
        assertEquals(24, g.stock.size); assertEquals(all, faces(g.piles.flatten())); assertEquals(0, g.score)
        assertEquals(-52, Solitaire.deal(true, Scoring.VEGAS, true).score)
        assertEquals(-14, Solitaire.deal(true, Scoring.VEGAS, true, 38).score)
    }

    @Test fun `standard points`() {
        val g = set(at = arrayOf(1 to "+5C +4C +AD", 6 to "9C +5D", 7 to "+6S", 8 to "+KH"))
        assertTrue(g.move(1, 1, 2)); assertEquals(10, g.score) // deck to suit stack
        assertTrue(g.move(1, 1, 6)); assertEquals(15, g.score) // deck to row
        assertFalse(g.move(1, 1, 6))
        assertTrue(g.move(6, 2, 7)); assertEquals(15, g.score) // row to row
        assertFalse(g.move(6, 1, 9))
        assertTrue(g.flip(6)); assertEquals(20, g.score); assertFalse(g.canUndo) // turning over
        assertFalse("kings only", g.move(7, 3, 9)); assertTrue(g.move(8, 1, 9))
        assertTrue(g.undo()); assertFalse("one step back", g.undo())
        val h = set(at = arrayOf(2 to "+AD +2D", 6 to "+3S", 7 to "+3D"))
        h.move(7, 1, 2); assertEquals(10, h.score)
        h.undo(); assertEquals(0, h.score)
        h.move(7, 1, 2); h.move(6, 1, 7); assertFalse(h.fits(2, 1, 7))
        val b = set(at = arrayOf(2 to "+AD +2D", 6 to "+3S", 7 to "+AC", 8 to "+AH"))
        b.sendHome(7); b.sendHome(8); b.move(2, 1, 6); assertEquals(5, b.score) // 20, then 15 off
    }

    @Test fun `going through the deck again costs points, or is not allowed`() {
        fun through(g: Solitaire) { while (g.stock.isNotEmpty()) g.draw() }
        fun rich(three: Boolean) = Solitaire.load(Solitaire.deal(three, Scoring.STANDARD, false).save().split('|').toMutableList().also { it[3] = "500" }.joinToString("|"))!!
        val one = rich(false); val three = rich(true)
        val a = (1..4).map { through(one); one.draw(); one.score }
        val b = (1..5).map { through(three); three.draw(); three.score }
        assertEquals(listOf(400, 300, 200, 100), a)
        assertEquals(listOf(500, 500, 480, 460, 440), b)
        val v = Solitaire.deal(true, Scoring.VEGAS, false)
        repeat(2) { through(v); assertTrue(v.draw()) }
        through(v); assertFalse(v.canTurn); assertFalse(v.draw())
        val w = Solitaire.deal(false, Scoring.VEGAS, false); through(w); assertFalse(w.draw())
    }

    @Test fun `three cards lie spread and close up as they are played`() {
        val g = Solitaire.deal(true, Scoring.NONE, false)
        assertEquals(0, g.spread); g.draw(); assertEquals(3, g.spread); assertEquals(3, g.waste.size)
        g.undo(); assertEquals(0, g.spread); assertEquals(24, g.stock.size)
        val h = set(at = arrayOf(1 to "+9H +3S +2S +AS"))
        h.sendHome(1); assertEquals(2, h.spread); h.sendHome(1); assertEquals(1, h.spread); h.sendHome(1); assertEquals(1, h.spread)
    }

    @Test fun `the clock takes points and pays the bonus`() {
        val g = set(at = arrayOf(2 to "+AC +2C", 6 to "+3C"))
        g.tick(); assertEquals("waits for a move", 0, g.seconds)
        g.move(6, 1, 2); repeat(20) { g.tick() }; assertEquals(6, g.score); assertEquals(20, g.seconds)
        fun nearly(secs: Int, scoring: Scoring = Scoring.STANDARD, timed: Boolean = true): Solitaire {
            val piles = List(13) { mutableListOf<Card>() }
            Suit.entries.forEachIndexed { n, s -> piles[2 + n] += (1..13).map { Card(s, it).faceUp } }
            piles[6] += piles[5].takeLastOff(1)
            return Solitaire.load("true|$scoring|$timed|100|$secs|0|true|0|0|${Piles.write(piles)}|")!!.also { it.sendHome(6); assertTrue(it.won) }
        }
        assertEquals(110 + 7000, nearly(100).score); assertEquals(110, nearly(30).score); assertEquals(110 + 22580, nearly(31).score)
        assertEquals(110, nearly(100, timed = false).score); assertEquals(105, nearly(100, Scoring.VEGAS).score)
        assertEquals(0, nearly(100, Scoring.NONE).score); assertFalse(nearly(100).canUndo)
    }

    @Test fun `random play never loses a card, and undo and saving are exact`() {
        val r = Random(7)
        repeat(300) { n ->
            var g = Solitaire.deal(n % 2 == 0, Scoring.entries[n % 3], true, random = r)
            repeat(250) {
                val was = g.piles.map { it.toList() }; val s = g.score
                val moves = (1..12).flatMap { f -> g.piles[f].indices.map { g.lift(f, it) }.filter { it > 0 }.flatMap { c -> (2..12).filter { g.fits(f, c, it) }.map { Triple(f, c, it) } } }
                val did = when (r.nextInt(6)) {
                    0, 1 -> g.draw()
                    2 -> Solitaire.ROWS.any { g.flip(it) }
                    3 -> g.sendAllHome()
                    else -> moves.randomOrNull(r)?.let { (f, c, t) -> g.move(f, c, t) } ?: false
                }
                if (did && g.canUndo && r.nextInt(4) == 0) {
                    g.undo(); assertEquals(was, g.piles.map { it.toList() }); assertEquals(s, g.score)
                }
                assertEquals(all, faces(g.piles.flatten()))
                for (p in Solitaire.ROWS) g.piles[p].filter { it.up }.zipWithNext { a, b -> assertTrue(a.rank == b.rank + 1 && a.red != b.red) }
                if (r.nextInt(20) == 0) g = Solitaire.load(g.save())!!.also { assertEquals(g.save(), it.save()) }
                g.tick()
            }
        }
        assertNull(Solitaire.load("nonsense")); assertNull(Solitaire.load(null))
    }
}

class SpiderTest {
    @Test fun `the deal`() {
        for ((asked, used) in listOf(1 to 1, 2 to 2, 4 to 4)) {
            val g = Spider.deal(asked)
            assertEquals(listOf(6, 6, 6, 6, 5, 5, 5, 5, 5, 5), Spider.COLUMNS.map { g.piles[it].size })
            assertEquals(50, g.stock.size); assertEquals(500, g.score); assertEquals(used, g.piles.flatten().map { it.suit }.distinct().size)
            assertEquals(104, g.piles.flatten().distinctBy { it.id }.size)
            assertTrue(g.piles.flatten().groupBy { it.rank }.values.all { it.size == 8 })
        }
    }

    private fun set(vararg cols: String): Spider {
        val piles = List(12) { n -> cols.getOrNull(n)?.let { s -> cards(s).map { it.faceUp }.toMutableList() } ?: mutableListOf() }
        val used = piles.flatten().map { it.id }.toSet()
        piles[Spider.STOCK] += (Card.deck(0) + Card.deck(1)).filter { it.id !in used }
        return Spider.load("4|500|0|${Piles.write(piles)}|${Piles.write(piles)}|")!!
    }

    @Test fun `only one suit moves together, onto any suit`() {
        val g = set("9H 8S 7S", "8D", "9C", "", "KH")
        assertEquals(2, g.lift(0, 1)); assertEquals(0, g.lift(0, 0)); assertEquals(2, g.run(0))
        assertTrue(g.move(0, 1, 1)); assertEquals(499, g.score); assertEquals(1, g.moves)
        assertTrue(g.undo()); assertEquals(498, g.score); assertEquals(2, g.moves)
        assertTrue(g.move(0, 2, 2)); assertTrue("anything fits a gap", g.move(2, 2, 3)); assertFalse(g.move(4, 1, 0))
        assertFalse("no deal over a gap", g.deal())
    }

    @Test fun `a finished suit goes away and scores`() {
        val run = "KS QS JS 10S 9S 8S 7S 6S 5S 4S 3S 2S"
        val g = set("9H $run", "KD AS", "4C", "5C", "6C", "7C", "8C", "9C", "10C", "JC")
        assertTrue(g.move(1, 1, 0))
        assertEquals(1, g.suitsDone); assertEquals(599, g.score); assertEquals("9H", g.piles[0].joinToString(" "))
        assertTrue(g.undo()); assertEquals(0, g.suitsDone); assertEquals(498, g.score)
        assertTrue(g.deal()); assertFalse("a deal cannot be undone", g.canUndo); assertEquals(498, g.score)
    }

    @Test fun `play by hints keeps every card, saves exactly, and can win`() {
        val r = Random(3)
        var wins = 0
        for (n in 0 until 150) {
            var g = Spider.deal(1, r)
            val start = g.restart().save()
            val been = mutableSetOf<String>()
            for (turn in 0 until 600) {
                if (g.won) break
                val h = g.hints().firstOrNull { h -> been.add("${h.from},${h.count},${h.to}:" + Piles.write(g.piles)) }
                if (h != null) assertTrue(g.move(h.from, h.count, h.to))
                else if (!g.deal()) {
                    // Fill a gap with anything, so the next row can be dealt.
                    val gap = Spider.COLUMNS.find { g.piles[it].isEmpty() }
                    val from = Spider.COLUMNS.maxBy { g.piles[it].size }
                    if (gap == null || g.stock.isEmpty() || !g.move(from, 1, gap)) break
                }
                assertEquals(104, g.piles.flatten().distinctBy { it.id }.size)
                assertTrue(Spider.COLUMNS.all { c -> g.piles[c].lastOrNull()?.up != false })
                if (turn % 40 == 0) { val s = g.save(); g = Spider.load(s)!!; assertEquals(s, g.save()) }
            }
            if (g.won) { wins++; assertTrue(g.hints().isEmpty()); assertEquals(500 + 800 - g.moves, g.score) }
            assertEquals(start, g.restart().save())
        }
        println("Spider one-suit wins by hints alone: $wins of 150")
        assertTrue("won $wins", wins > 0)
        assertNull(Spider.load("4|x"))
    }
}

class HeartsTest {
    @Test fun `whole games follow the rules and the computer beats careless play`() {
        val r = Random(11)
        var careless = 0; var clever = 0; var moons = 0; var games = 0
        repeat(120) {
            var g = Hearts(r)
            var hand = 0
            while (true) {
                assertEquals(listOf(1, 3, 2, 0)[hand % 4], g.passing)
                if (g.phase == Hearts.Phase.PASS) {
                    val mine = g.hands[0].shuffled(r).take(3)
                    val from = (4 - g.passing) % 4; val theirs = g.hands[from].toList()
                    g.pass(mine)
                    assertTrue(g.hands[g.passing].containsAll(mine)); assertTrue(theirs.containsAll(g.given) && g.hands[0].containsAll(g.given))
                    g.accept()
                }
                assertTrue(g.hands.all { it.size == 13 })
                assertEquals("2C", g.legal(g.turn).joinToString())
                while (g.phase == Hearts.Phase.PLAY) {
                    if (r.nextInt(200) == 0) { val s = g.save(); g = Hearts.load(s)!!; assertEquals(s, g.save()) }
                    while (g.trick.size < 4) {
                        val p = g.turn; val legal = g.legal(p); val h = g.hands[p].toList()
                        assertTrue(legal.isNotEmpty())
                        if (g.trick.isNotEmpty() && h.any { it.suit == g.trick[0].suit }) assertTrue(legal.all { it.suit == g.trick[0].suit })
                        if (g.tricks == 0 && h.any { it.worth == 0 }) assertTrue(legal.none { it.worth > 0 })
                        if (g.trick.isEmpty() && !g.broken && h.any { it.suit != Suit.HEARTS }) assertTrue(legal.none { it.suit == Suit.HEARTS })
                        g.play(if (p == 0) legal.random(r) else g.choose())
                    }
                    val who = g.taker; assertEquals(who, g.take()); assertEquals(who, g.leader)
                }
                hand++
                assertEquals(26, g.points.sum()); assertEquals(hand, g.sheet.size)
                val gained = g.sheet.last().zip(g.sheet.getOrElse(hand - 2) { List(4) { 0 } }) { a, b -> a - b }
                if (g.shooter != null) { moons++; assertEquals(0, gained[g.shooter!!]); assertEquals(78, gained.sum()) } else assertEquals(g.points.toList(), gained)
                if (g.phase == Hearts.Phase.GAME_OVER) break
                assertTrue(g.totals.max() < 100)
                g.deal()
            }
            assertTrue(g.totals.max() >= 100); games++
            careless += g.totals[0]; clever += g.totals.drop(1).sum() / 3
            assertTrue(g.winners.all { w -> g.totals.all { it >= g.totals[w] } })
            g.deal(); assertTrue(g.sheet.isEmpty() && g.passing == 1)
        }
        println("Hearts: careless ${careless / games}, computer ${clever / games} a game, $moons moons")
        assertTrue("careless $careless, computer $clever", careless > clever * 3 / 2)
        assertNull(Hearts.load("PLAY|"))
    }
}

class BlackJackTest {
    @Test fun `counting a hand`() {
        for ((s, n, soft) in listOf(Triple("AS KD", 21, true), Triple("AS AD", 12, true), Triple("AS 6D", 17, true), Triple("AS 6D 10C", 17, false),
            Triple("10C 9D 5H", 24, false), Triple("AS AD AC AH 7D", 21, true), Triple("5C 6D", 11, false))) {
            assertEquals(s, n, BlackJack.total(cards(s))); assertEquals(s, soft, BlackJack.soft(cards(s)))
        }
    }

    /** A table where the next cards out are known: yours, dealer's, yours, dealer's hidden one, then the rest. */
    private fun rig(next: String, house: House = House(), money: Int = 1000) =
        BlackJack.load("${house.decks}|${house.hitSoft17}|${house.doubleAfterSplit}|$money|100|BET|0|0|0|0|0||" +
            Piles.write(listOf(List(300) { Card(Suit.CLUBS, 2, 7) } + cards(next).reversed(), listOf())))!!

    @Test fun `paying out`() {
        fun play(next: String, vararg acts: Play, house: House = House()) = rig(next, house).also { it.deal(); for (a in acts) it.act(a) }
        assertEquals("black jack pays 3 to 2", 1150, play("AS 5D KD 9C").money)
        assertEquals("both have it", 1000, play("AS KC KD AC").money)
        assertEquals("dealer's ends it", 900, play("10S KC 9D AC").run { assertEquals(BlackJack.Phase.PAID, phase); money })
        assertEquals("stand on 20 against 19", 1100, play("10S 10C KD 9C", Play.STAND).money)
        assertEquals("push", 1000, play("10S 10C KD QC", Play.STAND).money)
        assertEquals("bust", 900, play("10S 10C 6D 7C KH", Play.HIT).run { assertEquals("dealer need not draw", 2, dealer.size); money })
        assertEquals("double and win", 1200, play("5S 6C 6D 10C 10H KD", Play.DOUBLE).money)
        assertEquals("split eights, both win", 1200, play("8S 6C 8D 10C 10H JD QH", Play.SPLIT, Play.STAND, Play.STAND).run { assertEquals(2, hands.size); money })
        assertEquals("split aces take one card each and 21 is not a black jack", 1200, play("AS 6C AD 10C KH QD 9H", Play.SPLIT).money)
        assertEquals("dealer stands on soft 17", 1100, play("10S 6C 8D AC KH", Play.STAND).money)
        assertEquals("or hits it", 900, play("10S 6C 8D AC 3H", Play.STAND, house = House(hitSoft17 = true)).money)
    }

    @Test fun `insurance`() {
        val a = rig("10S AC 9D KC").apply { deal(); assertEquals(BlackJack.Phase.INSURE, phase); insure(true) }
        assertEquals("the bet is lost but insurance covers it", 1000, a.money)
        val b = rig("10S AC 9D 7C").apply { deal(); insure(true); assertEquals(BlackJack.Phase.PLAY, phase); act(Play.STAND) }
        assertEquals("19 beats 18, less the insurance", 1050, b.money)
        val c = rig("AS AC KD KC").apply { deal(); insure(false) }
        assertEquals(1000, c.money)
    }

    @Test fun `what is allowed`() {
        val poor = rig("8S 6C 8D 10C", money = 150).apply { deal() }
        assertFalse(poor.can(Play.SPLIT) || poor.can(Play.DOUBLE)); assertTrue(poor.can(Play.HIT))
        val g = rig("8S 6C 8D 10C 8H 8C 3D 3S", House(doubleAfterSplit = false)).apply { deal(); act(Play.SPLIT) }
        assertFalse(g.can(Play.DOUBLE)); assertTrue(g.can(Play.SPLIT))
        g.act(Play.SPLIT); g.act(Play.STAND); g.act(Play.STAND); assertFalse("four hands at most", g.hands.size > 4)
        g.bet = 5; assertEquals(10, g.bet); g.bet = 999; assertEquals(500, g.bet)
    }

    /** Playing the advice should lose about half a cent on the dollar, as the published figures for these rules say. */
    private fun edge(house: House, rounds: Int): Double {
        val g = BlackJack(house, 1_000_000_000, Random(5)); g.bet = 100
        var total = 0L
        repeat(rounds) { g.deal(); if (g.phase == BlackJack.Phase.INSURE) g.insure(false); while (g.phase == BlackJack.Phase.PLAY) g.act(g.advice()); total += g.change }
        return total / 100.0 / rounds * 100
    }
    @Test fun `the advice plays as well as basic strategy should`() {
        val stands = edge(House(6, false, true), 3_000_000)
        val hits = edge(House(6, true, true), 3_000_000)
        println("Black Jack edge, percent: dealer stands on soft 17 %.2f, hits %.2f".format(stands, hits))
        assertTrue("$stands", stands in -0.65..-0.15); assertTrue("$hits", hits in -0.90..-0.35)
    }

    @Test fun `random play saves exactly and the count comes out even`() {
        val r = Random(9)
        var g = BlackJack(House(2), 100_000, r)
        repeat(3000) {
            if (g.phase == BlackJack.Phase.PAID || g.phase == BlackJack.Phase.BET) g.deal()
            else if (g.phase == BlackJack.Phase.INSURE) g.insure(r.nextBoolean())
            else g.act(Play.entries.filter(g::can).random(r))
            if (it % 10 == 0) { val s = g.save(); g = BlackJack.load(s)!!; assertEquals(s, g.save()) }
            assertTrue(g.dealer.isEmpty() || (g.hands.flatMap { h -> h.cards } + g.dealer).distinctBy { c -> c.id }.size == g.hands.sumOf { h -> h.cards.size } + g.dealer.size)
        }
        assertNotNull(g); assertNull(BlackJack.load(""))
    }
}
