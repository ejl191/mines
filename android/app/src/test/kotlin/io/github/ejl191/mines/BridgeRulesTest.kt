package io.github.ejl191.mines

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A hand written as spades.hearts.diamonds.clubs, with T for a ten. */
internal fun hand(s: String): List<Card> = s.split('.').flatMapIndexed { n, suit -> suit.filter { it != '-' }.map { c -> Card(Suit.entries[3 - n], "A23456789TJQK".indexOf(c) + 1).faceUp } }
/** A deal from the hands of South, West, North and East, as the app keeps it. */
internal fun kept(hands: String, dealer: Int = 0, calls: List<Int> = emptyList(), kind: String = "RUBBER", results: String = "") =
    "$kind|$dealer|${Piles.write(hands.split(' ').map(::hand))}|${calls.joinToString(".")}||false|$results"
internal fun calls(s: String) = s.split(' ').filter { it.isNotEmpty() }.map { c -> when (c) { "P" -> 0; "X" -> 1; "XX" -> 2; else -> Call.bid(c[0] - '0', "CDHSN".indexOf(c[1])) } }

class SolverTest {
    /** Every line of play, with nothing clever. */
    private fun plain(h: Array<MutableList<Card>>, trumps: Int, lead: Int, trick: List<Card>): Int {
        if (trick.size == 4) {
            val w = (lead + trick.indices.maxBy { n -> trick[n].let { it.high + if (it.suit.ordinal == trumps) 100 else if (it.suit == trick[0].suit) 50 else 0 } }) and 3
            return (if (w and 1 == 0) 1 else 0) + if (h[0].isEmpty()) 0 else plain(h, trumps, w, emptyList())
        }
        val p = (lead + trick.size) and 3
        val can = h[p].filter { trick.isEmpty() || it.suit == trick[0].suit }.ifEmpty { h[p].toList() }
        val all = can.map { c -> h[p].remove(c); plain(h, trumps, lead, trick + c).also { h[p].add(c) } }
        return if (p and 1 == 0) all.max() else all.min()
    }
    @Test fun `it finds the same as trying everything`() {
        val r = Random(4); val s = Solver(1 shl 12)
        repeat(60) {
            val d = Card.deck().map { it.faceUp }.shuffled(r); val h = Array(4) { p -> d.subList(p * 4, p * 4 + 4).toMutableList() }
            val trumps = r.nextInt(5); val lead = r.nextInt(4)
            s.deal(LongArray(4) { Solver.hand(h[it]) }, trumps)
            assertEquals(plain(h, trumps, lead, emptyList()), s.tricks(lead))
            // And after each first card.
            for (c in h[lead].toList()) { h[lead].remove(c); val want = plain(h, trumps, lead, listOf(c)); h[lead].add(c); assertEquals(want, s.after(lead, IntArray(4), 0, lead, Solver.at(c), 2)) }
        }
    }
    @Test fun `a whole deal`() {
        // Thirteen top tricks, and none once the other side leads its own suit.
        val s = Solver()
        s.deal(LongArray(4) { p -> Solver.hand(hand(listOf("AKQJT98765432.-.-.-", "-.AKQJT98765432.-.-", "-.-.AKQJT98765432.-", "-.-.-.AKQJT98765432")[p])) }, 3)
        assertEquals(13, s.tricks(1))
        s.deal(LongArray(4) { p -> Solver.hand(hand(listOf("AKQJT98765432.-.-.-", "-.AKQJT98765432.-.-", "-.-.AKQJT98765432.-", "-.-.-.AKQJT98765432")[p])) }, 4)
        assertEquals(0, s.tricks(1)); assertEquals(13, s.tricks(0))
    }
}

class BridgeRulesTest {
    private fun k(level: Int, strain: Int, doubled: Int = 0, by: Int = 0) = Contract(level, strain, doubled, by)

    @Test fun `what each contract is worth`() {
        assertEquals(400, Sheet.score(k(3, 4), 9, false)); assertEquals(600, Sheet.score(k(3, 4), 9, true)); assertEquals(630, Sheet.score(k(3, 4), 10, true))
        assertEquals(420, Sheet.score(k(4, 3), 10, false)); assertEquals(620, Sheet.score(k(4, 2), 10, true)); assertEquals(110, Sheet.score(k(2, 3), 8, false)); assertEquals(90, Sheet.score(k(1, 4), 7, true))
        assertEquals(400, Sheet.score(k(5, 0), 11, false)); assertEquals(920, Sheet.score(k(6, 1), 12, false)); assertEquals(1430, Sheet.score(k(6, 3), 12, true)); assertEquals(1520, Sheet.score(k(7, 4), 13, false)); assertEquals(2220, Sheet.score(k(7, 4), 13, true))
        // Doubled, a part score becomes a game.
        assertEquals(470, Sheet.score(k(2, 3, 1), 8, false)); assertEquals(180, Sheet.score(k(2, 0, 1), 8, false)); assertEquals(280, Sheet.score(k(2, 0, 1), 9, false)); assertEquals(1080, Sheet.score(k(4, 3, 2), 11, false))
        for ((down, pts) in listOf(1 to 50, 3 to 150)) assertEquals(-pts, Sheet.score(k(4, 3), 10 - down, false))
        for ((down, pts) in listOf(1 to 100, 2 to 300, 3 to 500, 4 to 800)) assertEquals(-pts, Sheet.score(k(4, 3, 1), 10 - down, false))
        for ((down, pts) in listOf(1 to 200, 2 to 500, 3 to 800, 4 to 1100)) { assertEquals(-pts, Sheet.score(k(4, 3, 1), 10 - down, true)); assertEquals(-2 * pts, Sheet.score(k(4, 3, 2), 10 - down, true)) }
    }

    @Test fun `a rubber on the score sheet`() {
        fun r(k: Contract, tricks: Int, vul: Int, honours: Int = 0, by: Int = 0) = Outcome(0, k, tricks, vul, honours, by)
        val all = mutableListOf(r(k(2, 3), 9, 0)) // 60 below, 30 above
        assertEquals(60, Sheet(Bridge.Kind.RUBBER, all).part(0))
        all += r(k(3, 4, by = 1), 7, 0) // they go down two
        all += r(k(2, 1), 8, 0) // 40 more makes a game
        Sheet(Bridge.Kind.RUBBER, all).let { s -> assertEquals(1, s.games[0]); assertEquals(0, s.part(0)); assertEquals(1, s.vulnerable(2)); assertEquals(listOf(230, 0), s.total.toList()); assertFalse(s.over) }
        all += r(k(4, 2, by = 3), 10, 1, 100, 1)
        assertEquals(3, Sheet(Bridge.Kind.RUBBER, all).vulnerable(0))
        all += r(k(6, 3), 12, 3)
        Sheet(Bridge.Kind.RUBBER, all).let { s ->
            assertTrue(s.over); assertEquals(listOf(2, 1), s.games.toList())
            assertEquals(listOf(230 + 750 + 180 + 500, 220), s.total.toList()); assertEquals(listOf(90, 100, 40, -220, 1430), s.each)
        }
        // Two games to none earns more.
        Sheet(Bridge.Kind.RUBBER, listOf(r(k(3, 4), 9, 0), r(k(3, 4), 9, 1))).let { s -> assertTrue(s.over); assertEquals(900, s.total[0]) }
    }

    @Test fun `four deals, and a deal passed out`() {
        val g = Bridge(Bridge.Kind.FOUR, Random(1)); val first = g.dealer
        repeat(4) { g.call(Call.PASS) }
        assertEquals(Bridge.Phase.DONE, g.phase); assertNull(g.contract)
        g.deal(); assertEquals("the same dealer again", first, g.dealer); assertEquals(0, g.vulnerable)
        val vul = mutableListOf<Int>(); val dealers = mutableListOf<Int>()
        while (g.phase != Bridge.Phase.OVER) {
            vul += g.vulnerable; dealers += g.dealer
            g.call(Call.bid(1, 0)); repeat(3) { g.call(Call.PASS) }
            while (g.phase == Bridge.Phase.PLAY) { g.play(g.legal(g.turn)[0]); if (g.trick.size == 4) g.take() }
            if (g.phase == Bridge.Phase.DONE) g.deal()
        }
        assertEquals(List(4) { (first + it) and 3 }, dealers); assertEquals(listOf(0, 1 shl (dealers[1] and 1), 1 shl (dealers[2] and 1), 3), vul)
        g.deal(); assertTrue(g.results.isEmpty()); assertEquals(Bridge.Phase.BID, g.phase)
    }

    @Test fun `what may be called, and who plays it`() {
        fun a(s: String) = Auction(0, calls(s))
        assertFalse(a("1H").allows(Call.bid(1, 1))); assertTrue(a("1H").allows(Call.bid(1, 3))); assertTrue(a("1H").allows(Call.bid(2, 0)))
        assertFalse(a("").allows(Call.DOUBLE)); assertTrue(a("1H").allows(Call.DOUBLE)); assertFalse(a("1H P").allows(Call.DOUBLE)); assertTrue(a("1H P P").allows(Call.DOUBLE))
        assertFalse(a("1H X P").allows(Call.REDOUBLE)); assertTrue(a("1H X P P").allows(Call.REDOUBLE)); assertFalse(a("1H X").allows(Call.DOUBLE)); assertTrue(a("1H X XX").allows(Call.bid(1, 3)))
        assertFalse(a("P P P").over); assertTrue(a("P P P P").over); assertNull(a("P P P P").contract); assertFalse(a("1H P P").over); assertTrue(a("1H P P P").over)
        // North raised hearts, but South named them first.
        assertEquals(Contract(4, 2, 0, 0), a("1H P 2H P 4H P P P").contract); assertEquals(Contract(4, 2, 0, 2), a("P 1S 2H P 4H P P P").contract)
        assertEquals(Contract(1, 4, 1, 1), a("P 1N X P P P").contract); assertEquals("a bid ends the doubling", Contract(2, 0, 0, 3), a("1C 1N X 2C P P P").contract)
        assertEquals("4\u2665 doubled", Contract(4, 2, 1, 0).name); for (c in 0..37) assertEquals(c, calls(listOf("P", "X", "XX").getOrElse(c) { "${Call.level(c)}${"CDHSN"[Call.strain(c)]}" })[0])
    }

    @Test fun `keeping, taking back and claiming`() {
        val r = Random(8)
        repeat(25) {
            val g = Bridge(random = r)
            repeat(3) {
                while (g.phase == Bridge.Phase.BID) { g.call(Talk.of(g.dealer, g.calls).choose(Holding(g.hands[g.bidder])).call); if (g.phase == Bridge.Phase.BID) assertEquals(g.save(), Bridge.load(g.save())!!.save()) }
                while (g.phase == Bridge.Phase.PLAY) {
                    if (r.nextInt(9) == 0) {
                        val at = g.save(); val same = Bridge.load(at)!!
                        assertEquals(at, same.save()); assertEquals(g.hands.toList(), same.hands.toList()); assertEquals(g.turn, same.turn); assertEquals(g.won.toList(), same.won.toList())
                        val mine = { p: Int -> p == 0 || p == 2 && g.contract!!.side == 0 }
                        if (same.undo(mine)) assertTrue(if (same.phase == Bridge.Phase.BID) same.bidder == 0 else mine(same.turn))
                    }
                    g.play(g.legal(g.turn).random(r)); if (g.trick.size == 4) g.take()
                }
                val at = g.save(); assertEquals(at, Bridge.load(at)!!.save()); assertEquals(g.sheet.total.toList(), Bridge.load(at)!!.sheet.total.toList())
                assertFalse(g.canUndo { true }); if (g.phase == Bridge.Phase.DONE || g.phase == Bridge.Phase.OVER) g.deal()
            }
        }
        val g = Bridge.load(kept("AKQ.AKQ.AKQ.AKQJ 543.543.5432.543 J62.J62.JT9.T962 T987.T987.876.87", calls = calls("7N P P P")))!!
        g.play(g.legal(1)[0]); g.play(g.legal(2)[0]); g.play(g.legal(3)[0]); g.play(g.legal(0)[0]); g.take()
        assertEquals(12, BridgeMind().rest(g)); g.claim(); assertEquals(13, g.results.last().tricks); assertEquals("aces in one hand", 150, g.results.last().honours); assertEquals(g.save(), Bridge.load(g.save())!!.save())
        for (bad in listOf(null, "", "RUBBER|0", kept("AKQ.AKQ.AKQ.AKQ 543.543.5432.543 J62.J62.JT9.T962 T987.T987.876.87"), kept("AKQ.AKQ.AKQ.AKQJ 543.543.5432.543 J62.J62.JT9.T962 T987.T987.876.87", calls = calls("1N 1C")))) assertNull(Bridge.load(bad))
    }
}

class BiddingTest {
    /** What the hand would call after the calls so far, with the first of them by the dealer. */
    private fun call(hand: String, so: String = "") = Talk.of(0, calls(so)).choose(Holding(hand(hand))).call
    private fun say(want: String, hand: String, so: String = "") = assertEquals("$hand after '$so': ${Talk.of(0, calls(so)).choose(Holding(hand(hand))).says}", want, call(hand, so).let { c -> if (c < 3) listOf("P", "X", "XX")[c] else "${Call.level(c)}${"CDHSN"[Call.strain(c)]}" })

    @Test fun `opening bids`() {
        say("1N", "KQ4.AJ3.KJ52.Q63"); say("2N", "AQ4.AKJ.QJ52.A63"); say("2C", "AKQ4.AKJ.AJ52.A6"); say("2C", "AKQJT4.AKJ.AK5.6")
        say("1S", "AQJ54.K3.KJ52.63"); say("1H", "A4.KQ653.KJ52.63"); say("1S", "AQJ54.KQ653.K5.3"); say("1D", "AQ54.K32.KJ52.63"); say("1C", "AQ54.K62.A52.632"); say("1D", "AQ54.KQ62.A532.6")
        say("2S", "KQJ954.63.752.63"); say("3H", "6.KQJ9542.752.63"); say("P", "KQ54.Q63.752.K63"); say("P", "Q86542.J3.752.63")
    }
    @Test fun `answering partner`() {
        say("4S", "KJ542.3.98542.63", "1S P"); say("2S", "K54.Q3.98542.K63", "1S P"); say("3S", "K542.A3.9854.K63", "1S P"); say("2N", "KQ42.A3.A854.K63", "1S P"); say("P", "K542.93.98542.63", "1D P"); say("P", "54.J32.98542.632", "1S P")
        say("1H", "KJ42.Q853.85.K63", "1C P"); say("1S", "KJ542.Q8532.8.K3", "1D P"); say("1N", "K4.Q83.J9852.J63", "1S P"); say("2H", "K4.AQ832.985.K63", "1S P"); say("3N", "K43.QJ3.KQ8.K632", "1C P"); say("1D", "K43.QJ3.KQ85.K63", "1C P")
    }
    @Test fun `over one no trump`() {
        say("2C", "KJ42.Q853.A5.763", "1N P"); say("2H", "KJ542.853.85.763", "1N P"); say("2D", "K4.QJ853.A85.K63", "1N P"); say("3N", "K43.QJ3.KQ852.63", "1N P"); say("P", "K43.J32.8542.763", "1N P"); say("6N", "KQ3.AJ3.KQ85.KJ3", "1N P")
        say("2H", "AQ43.KQ32.K54.Q6", "1N P 2C P"); say("2S", "AQ43.K32.KQ4.J62", "1N P 2C P"); say("2D", "AQ3.K32.KQ64.J62", "1N P 2C P"); say("2S", "AQ3.K32.KQ64.J62", "1N P 2H P")
        say("4S", "KJ42.Q853.A5.763", "1N P 2C P 2S P"); say("3N", "KJ42.Q8.A532.763", "1N P 2C P 2H P"); say("3N", "K4.QJ853.A85.K63", "1N P 2D P 2H P"); say("4H", "K4.QJ8532.A85.63", "1N P 2D P 2H P")
    }
    @Test fun `when both sides bid`() {
        say("X", "AQ54.3.KJ52.K632", "1H"); say("1S", "AQJ54.32.K52.632", "1H"); say("1N", "AQ5.KJ3.KJ52.Q63", "1H"); say("2S", "KQJ954.32.752.63", "1H"); say("P", "Q54.J32.KJ52.Q63", "1H")
        say("2H", "K4.Q853.J52.Q632", "1H 1S"); say("X", "K4.QJ53.J852.Q63", "1C 1S"); say("4H", "K4.QJ853.J852.A3", "1C X P")
        // Aces are asked for with a suit agreed.
        say("4N", "AKQ54.A3.KQJ2.K3", "1S P 3S P"); say("5H", "KJ32.A32.A54.632", "1S P 3S P 4N P"); say("6S", "AKQ54.A3.KQJ2.K3", "1S P 3S P 4N P 5H P")
    }
    @Test fun `every auction ends somewhere sensible`() {
        val r = Random(77); var points = 0; var games = 0
        repeat(400) {
            val g = Bridge(random = r)
            while (g.phase == Bridge.Phase.BID) {
                val talk = Talk.of(g.dealer, g.calls); val rule = talk.choose(Holding(g.hands[g.bidder]))
                assertTrue(g.allowed(rule.call)); assertTrue(rule.says.isNotEmpty()); assertTrue(talk.meaning(rule.call).says.length < 170); g.call(rule.call)
                assertTrue("${g.calls}", g.calls.size < 40)
            }
            val k = g.contract ?: return@repeat
            val both = (0..3).filter { it and 1 == k.side }; val hcp = both.sumOf { Holding(g.dealt[it]).hcp }
            if (k.level == 3 && k.strain == 4) { points += hcp; games++ }
            if (k.level >= 6) assertTrue("a slam with $hcp points: ${g.calls}", hcp >= 25)
            if (k.strain < 4) assertTrue("only ${both.sumOf { p -> g.dealt[p].count { it.suit.ordinal == k.strain } }} trumps: ${g.calls} ${g.dealt}", both.sumOf { p -> g.dealt[p].count { it.suit.ordinal == k.strain } } >= 5)
        }
        assertTrue("$games", games > 40); assertTrue("${points / games}", points / games in 24..28)
    }
}

class BridgeMindTest {
    @Test fun `whatever the person bids, the others carry on`() {
        val r = Random(12); val mind = BridgeMind(1, Random(2))
        repeat(250) {
            val g = Bridge(random = r)
            while (g.phase == Bridge.Phase.BID) {
                val wild = (0..37).filter { g.allowed(it) && (it < 3 || Call.level(it) <= Call.level(maxOf(3, g.auction.top)) + 1) }
                Talk.of(g.dealer, g.calls).let { t -> wild.forEach { c -> assertTrue(t.meaning(c).says.isNotEmpty()) } }
                g.call(if (g.bidder == 0 && r.nextInt(3) > 0) wild.random(r) else Talk.of(g.dealer, g.calls).choose(Holding(g.hands[g.bidder])).call)
                assertTrue("${g.calls}", g.calls.size < 70)
            }
            while (g.phase == Bridge.Phase.PLAY) { g.play(if (g.turn == 0) g.legal(0).random(r) else mind.choose(g, if (it % 10 == 0 && g.won.sum() > 6) BridgeMind.Skill.EXPERT else BridgeMind.Skill.BEGINNER, 60_000, 20_000)); if (g.trick.size == 4) g.take() }
        }
    }
    private val fixed = 40_000L
    private fun bid(g: Bridge) { while (g.phase == Bridge.Phase.BID) g.call(Talk.of(g.dealer, g.calls).choose(Holding(g.hands[g.bidder])).call) }

    @Test fun `it never uses what it can't see`() {
        val r = Random(5); var tried = 0
        while (tried < 12) {
            val g = Bridge(random = r); bid(g); val k = g.contract ?: continue
            g.play(BridgeMind(1, Random(1)).choose(g, BridgeMind.Skill.BEGINNER))
            // Swap cards between the two hands that the next player can't see.
            val p = g.turn; val seer = if (p == g.dummy) k.declarer else p
            val (a, b) = (0..3).filter { it != seer && it != g.dummy }
            val gone = g.played.toSet()
            val pool = (g.dealt[a] + g.dealt[b]).filter { it !in gone }.shuffled(r); val fromA = g.dealt[a].filter { it in gone }; val fromB = g.dealt[b].filter { it in gone }
            val other = List(4) { s -> if (s == a) fromA + pool.take(13 - fromA.size) else if (s == b) fromB + pool.drop(13 - fromA.size) else g.dealt[s].toList() }
            val f = g.save().split('|').toMutableList(); f[2] = Piles.write(other); val h = Bridge.load(f.joinToString("|"))!!
            for (s in BridgeMind.Skill.entries) assertEquals("${g.save()} $s", BridgeMind(1, Random(9)).choose(g, s, 60_000, fixed), BridgeMind(1, Random(9)).choose(h, s, 60_000, fixed))
            tried++
        }
    }
    @Test fun `opening leads`() {
        fun lead(want: String, hand: String, so: String) {
            // South bids, so that West leads.
            val rest = Card.deck().map { it.faceUp } - hand(hand).toSet()
            val g = Bridge.load("RUBBER|0|${Piles.write(listOf(rest.take(13), hand(hand), rest.drop(13).take(13), rest.drop(26)))}|${calls(so).joinToString(".")}||false|")!!
            assertEquals("$hand against $so", want, "${BridgeMind().choose(g)}")
        }
        lead("4S", "KJ742.Q3.852.963", "1N P 3N P P P"); lead("QS", "QJT42.Q3.852.963", "1N P 3N P P P"); lead("KD", "8742.J3.KQJ5.963", "4S P P P"); lead("7C", "Q842.J63.98543.7", "1S P 2S P 4S P P P")
        lead("AH", "Q42.AK63.854.973", "1S P 4S P P P")
    }
    @Test fun `skill counts`() {
        // The same contracts, played by a strong and by a weak player against the same defence.
        fun play(skill: BridgeMind.Skill): Int {
            val r = Random(21); var tricks = 0
            repeat(24) {
                val g = Bridge(random = r); bid(g); val k = g.contract ?: return@repeat
                val mind = BridgeMind(1, Random(3))
                // Everyone is weak for the first five tricks, which would take the longest to think about.
                while (g.phase == Bridge.Phase.PLAY) { g.play(mind.choose(g, if (g.turn and 1 == k.side && g.won.sum() >= 5) skill else BridgeMind.Skill.BEGINNER, 60_000, 60_000)); if (g.trick.size == 4) g.take() }
                tricks += g.won[k.side]
            }
            return tricks
        }
        val strong = play(BridgeMind.Skill.EXPERT); val weak = play(BridgeMind.Skill.BEGINNER)
        assertTrue("$strong against $weak", strong > weak)
    }
    @Test fun `what all the cards would have allowed`() {
        val g = Bridge.load(kept("AKQ.AKQ.AKQ.AKQJ 543.543.5432.543 J62.J62.JT9.T962 T987.T987.876.87", calls = calls("6N P P P")))!!
        assertEquals(13, BridgeMind().perfect(g)); assertNotNull(BridgeMind().rest(g))
    }
}

/** What the tips say is true, on many deals. */
class BridgeTipsTest {
    companion object {
        /** Every tip seen while playing hands at random. */
        val all by lazy { HashSet<String>().also { seen -> play(60) { _, t -> seen += t } } }
        fun play(deals: Int, each: (Bridge, String) -> Unit) {
            val r = Random(31); val mind = BridgeMind(1, Random(4))
            repeat(deals) {
                val g = Bridge(random = r)
                fun mine(p: Int) = p == 0 || p == 2 && g.contract?.side == 0
                while (g.phase == Bridge.Phase.BID) { each(g, BridgeTips.of(g, ::mine)); g.call(Talk.of(g.dealer, g.calls).choose(Holding(g.hands[g.bidder])).call) }
                while (g.phase == Bridge.Phase.PLAY) {
                    each(g, BridgeTips.of(g, ::mine))
                    if (g.trick.size == 4) g.take() else g.play(if (it % 2 == 0) g.legal(g.turn).random(r) else mind.choose(g, BridgeMind.Skill.BEGINNER, 60_000, 5_000))
                }
            }
        }
    }
    @Test fun `tips say what is so`() {
        val kinds = HashMap<String, Int>(); fun kind(s: String) = kinds.merge(s, 1, Int::plus)
        play(150) { g, t ->
            assertTrue(t.isNotEmpty() && t.length < 190 && t.endsWith("."))
            if (g.phase == Bridge.Phase.BID) {
                if (g.bidder == 0) assertEquals(t, Talk.of(g.dealer, g.calls).choose(Holding(g.hands[0])).call == Call.PASS, "press Pass" in t)
                return@play
            }
            val p = g.turn; val k = g.contract!!; val yours = p == 0 || p == 2 && k.side == 0
            fun after(c: Card) = Bridge.load(g.save())!!.also { it.play(c) }
            if (g.trick.size == 4) { val o = Bridge.load(g.save())!!; if (o.trick.size == 4) o.take(); kind("won"); assertEquals(t, o.won[0] > g.won[0], "for your team" in t) }
            else if (yours && g.trick.isNotEmpty()) {
                val can = g.legal(p); val led = g.trick[0].suit; val follows = can[0].suit == led
                assertEquals(t, follows, "must play a" in t); assertEquals(t, !follows, "any card may be played" in t)
                val good = can.any { after(it).taker == p }; val ours = g.taker and 1 == 0
                if ("None of them can beat" in t || "none can win" in t) { kind("none"); assertFalse(t, good) }
                if ("Beat the" in t || "To win, beat" in t || "A trump (" in t) { kind("beat"); assertTrue(t, good && !ours) }
                if ("team is winning" in t) { kind("ours"); assertTrue(t, ours) }
            } else if (yours && "still has" in t) {
                kind("trumps"); val left = (g.hands[1] + g.hands[3]).count { it.suit.ordinal == k.strain }
                assertTrue("$t but $left", " $left trump" in t)
            }
        }
        for (s in listOf("won", "none", "beat", "ours", "trumps")) assertTrue("$s: ${kinds[s]}", (kinds[s] ?: 0) > 20)
    }
    @Test fun `the hand in the lessons is what they say it is`() {
        val h = Holding(BridgeLessons.HAND.split(' ').map { Card(Suit.entries.first { s -> s.name[0] == it[1] }, "A23456789TJQK".indexOf(it[0]) + 1) })
        assertEquals(13, h.cards.distinct().size); assertEquals(14, h.hcp); assertEquals(5, h.len[3])
        val best = Talk.of(0, emptyList()).choose(h).call; assertEquals(1, Call.level(best)); assertEquals(3, Call.strain(best))
    }
}
