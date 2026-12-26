package io.github.ejl191.mines

import io.github.ejl191.mines.Baccarat.Phase
import io.github.ejl191.mines.Baccarat.Side
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cards such as "KH 4S", with T for a ten. */
internal fun cardsOf(s: String) = s.split(' ').map { c -> Card(Suit.entries.first { it.name[0] == c.last() }, "A23456789TJQK".indexOf(c[0]) + 1) }
/** A Baccarat table where the next cards out are known. */
internal fun baccarat(next: String, money: Int = 1000, bets: String = "0,0,0", history: String = "", tie: Int = 8) =
    "8|$tie|$money|$bets|0,0,0|BET|TWO|0|false|$history|1,100,0;0,80,0;0,40,0||" + Piles.write(listOf(List(200) { Card(Suit.CLUBS, 2 + it % 8, 7) } + cardsOf(next).reversed(), emptyList(), emptyList()))

class BaccaratRulesTest {
    /** Every way that six cards can come out of eight packs, by what they are worth. */
    @Test fun `the odds are those of the real game`() {
        val left = IntArray(10) { if (it == 0) 128 else 32 }
        val ways = DoubleArray(3)
        fun draw(n: Int, had: IntArray, chance: Double) {
            if (n == 6) {
                // The order of the deal: Player, Banker, Player, Banker, and then the third cards.
                var p = (had[0] + had[2]) % 10; var b = (had[1] + had[3]) % 10
                if (p < 8 && b < 8) {
                    var third: Int? = null; var at = 4
                    if (Baccarat.playerDraws(p)) { third = had[at++]; p = (p + third) % 10 }
                    if (Baccarat.bankerDraws(b, third)) b = (b + had[at]) % 10
                }
                ways[if (p > b) 0 else if (b > p) 1 else 2] += chance; return
            }
            for (v in 0..9) { val c = left[v]; if (c == 0) continue; had[n] = v; left[v]--; draw(n + 1, had, chance * c / (416 - n)); left[v]++ }
        }
        draw(0, IntArray(6), 1.0)
        assertEquals(.446247, ways[0], 1e-6); assertEquals(.458597, ways[1], 1e-6); assertEquals(.095156, ways[2], 1e-6)
        // What the guide says each bet loses.
        assertEquals(.0106, -(ways[1] * .95 - ways[0]), 1e-4); assertEquals(.0124, -(ways[0] - ways[1]), 1e-4); assertEquals(.1436, -(ways[2] * 8 - (1 - ways[2])), 1e-4); assertEquals(.0484, -(ways[2] * 9 - (1 - ways[2])), 1e-4)
    }

    private fun round(next: String, bets: String, tie: Int = 8) = Baccarat.load(baccarat(next, bets = bets, tie = tie))!!.apply { deal(); while (phase == Phase.PLAY) go() }
    @Test fun `what each bet pays`() {
        // Player 9 to 6, with a third card for Player only.
        round("KH 3D 4S 3C 5D", "100,0,0").let { assertEquals(Side.PLAYER, it.winner); assertEquals(3, it.player.size); assertEquals(2, it.banker.size); assertEquals(1100, it.money); assertEquals(100, it.change) }
        round("KH 3D 4S 3C 5D", "0,100,20").let { assertEquals(880, it.money); assertEquals(-120, it.change) }
        // A natural 8 for Banker.
        round("KH 3D 4S 5C 5D", "0,100,0").let { assertEquals(Side.BANKER, it.winner); assertEquals(2, it.player.size); assertEquals(1095, it.money) }
        round("KH 3D 4S 5C 5D", "0,20,0").let { assertEquals(1019, it.money) }
        // Six each, and nobody draws.
        round("KH 3D 6S 3C 5D", "100,100,20").let { assertEquals(Side.TIE, it.winner); assertEquals(1160, it.money); assertEquals(160, it.change) }
        round("KH 3D 6S 3C 5D", "0,100,20", 9).let { assertEquals(1180, it.money) }
        assertEquals("7 + 8 = 15 \u2192 5", Baccarat.shown(cardsOf("7D 8C"))); assertEquals("0 + 7 = 7", Baccarat.shown(cardsOf("KS 7H")))
    }

    @Test fun `thousands of rounds add up, and can be put away at any time`() {
        val r = Random(8); var g = Baccarat(money = 5000, random = r); var shoes = 0; val seen = IntArray(3)
        repeat(4000) {
            if (r.nextInt(3) == 0) g.clear()
            while (g.total == 0 || r.nextInt(3) == 0) { val s = Side.entries.random(r); if (g.canPut(s, 20)) g.put(s, 20) else if (g.total > 0) break }
            val had = g.money; val on = g.bets.copyOf(); val nets = g.guests.map { it.net }
            g.deal(); val theirs = g.guests.map { it.on to it.bet }; if (g.shuffled) { shoes++; assertTrue(g.history.isEmpty()) }
            assertEquals(had - on.sum(), g.money)
            var steps = 0
            while (g.phase == Phase.PLAY) { assertNull(g.winner); g = Baccarat.load(g.save())!!.also { assertEquals(g.save(), it.save()) }; g.go(); assertTrue(++steps < 4) }
            val p = g.player.sumOf { minOf(10, it.rank) } % 10; val b = g.banker.sumOf { minOf(10, it.rank) } % 10
            val won = if (p > b) 0 else if (b > p) 1 else 2; seen[won]++
            assertEquals(won, g.winner!!.ordinal); assertEquals(won, g.history.last().ordinal)
            fun gain(side: Int, n: Int) = if (side == won) listOf(n, n * 19 / 20, n * 8)[side] else if (won == 2) 0 else -n
            assertEquals(had + (0..2).sumOf { gain(it, on[it]) }, g.money); assertEquals(g.money - had, g.change)
            if (!g.shuffled) theirs.forEachIndexed { n, (side, bet) -> assertEquals(nets[n] + gain(side.ordinal, bet), g.guests[n].net) }
            assertTrue("bets that can't be paid go", g.total <= g.money)
            if (g.money < 200 || g.money > 50_000) g = Baccarat(money = 5000, random = r)
        }
        assertTrue("$shoes shoes", shoes > 40); assertTrue(seen.toList().toString(), seen[1] in 1700..1960 && seen[0] in 1660..1910 && seen[2] in 310..455)
        assertNull(Baccarat.load("rubbish")); assertNull(Baccarat.load(null)); assertNull(Baccarat.load(baccarat("KH").replace("BET", "PAID")))
    }

    @Test fun `bets have limits, and stay for the next round`() {
        val g = Baccarat.load(baccarat("KH 3D 4S 3C 5D"))!!
        assertFalse(g.canDeal()); g.put(Side.PLAYER, 500); g.put(Side.TIE, 500); assertFalse("no money left", g.canPut(Side.BANKER, 20)); g.clear(); assertEquals(0, g.total)
        g.money = 3000; g.put(Side.PLAYER, 500); g.put(Side.PLAYER, 500); assertFalse("the most for one box", g.canPut(Side.PLAYER, 20)); assertTrue(g.canPut(Side.BANKER, 20))
        g.deal(); assertFalse(g.canPut(Side.BANKER, 20)); while (g.phase == Phase.PLAY) g.go()
        assertEquals(1000, g.bets[0]); assertEquals(4000, g.money); g.put(Side.TIE, 20); assertEquals(Phase.BET, g.phase); assertTrue(g.player.isEmpty()); assertEquals(1020, g.total)
    }

    @Test fun `the others bet in their own ways`() {
        val g = Baccarat(random = Random(3)); val ben = g.guests[2]; val michele = g.guests[1]; g.put(Side.PLAYER, 20)
        assertEquals(40, ben.bet); var last: Side? = null; var bet = 0; var lost: Boolean? = null; var doubled = 0
        repeat(60) {
            g.deal(); val won0 = last.takeUnless { g.shuffled }
            assertEquals(Side.BANKER, g.guests[0].on); assertEquals(100, g.guests[0].bet)
            if (won0 != null) { assertEquals(won0, michele.on); assertEquals(if (won0 == Side.PLAYER) Side.BANKER else Side.PLAYER, ben.on) }
            if (it > 0) { assertEquals(if (lost == null) bet else if (lost == true && bet < 640) bet * 2 else 40, ben.bet); if (ben.bet > 40) doubled++ }
            bet = ben.bet; while (g.phase == Phase.PLAY) g.go()
            val w = g.winner!!; lost = if (w == Side.TIE) null else w != ben.on; if (w != Side.TIE) last = w
            if (g.total == 0) { g.money = 1000; g.put(Side.PLAYER, 20) }
        }
        assertTrue(doubled > 5)
    }

    @Test fun `tips say what is so`() {
        val r = Random(5); val kinds = HashMap<String, Int>(); fun kind(s: String) = kinds.merge(s, 1, Int::plus)
        val g = Baccarat(money = 100_000, random = r)
        assertTrue(BaccaratTips.of(g).contains("Touch its box"))
        repeat(1500) {
            g.clear(); do g.put(Side.entries.random(r), 20 * (1 + r.nextInt(5))) while (r.nextInt(3) == 0)
            BaccaratTips.of(g).let { t -> assertTrue(t, t.length < 150 && t.endsWith(".")); if (g.bets[0] == 0 && g.bets[2] == 0) assertTrue(t, "win \$${g.bets[1] * 95 / 100}." in t); assertEquals(t, g.bets[0] > 0 && g.bets[1] > 0, "both" in t) }
            g.deal()
            while (g.phase == Phase.PLAY) {
                for (moving in listOf(true, false)) BaccaratTips.of(g, moving).let { assertTrue(it, it.length < 165 && it.endsWith(".")) }
                val t = BaccaratTips.of(g); val was = g.player.size to g.banker.size
                assertTrue(t, "${Baccarat.total(g.player)}" in t && "${Baccarat.total(g.banker)}" in t || "Player gets" in t)
                g.go()
                if ("Player gets a third" in t) { kind("player"); assertEquals(t, was.first + 1, g.player.size) }
                if ("it gets a third" in t || "give it a third" in t) { kind("banker"); assertEquals(t, was.second + 1, g.banker.size) }
                if ("ends the round" in t || "no more cards" in t || "stops there" in t || "Nobody gets more" in t) { kind("over"); assertEquals(t, Phase.PAID, g.phase) }
            }
            val t = BaccaratTips.of(g); val w = g.winner!!
            assertTrue(t, t.length < 165); assertEquals(t, w != Side.TIE, "so ${w.label} wins" in t); assertEquals(t, w == Side.TIE, "it is a tie" in t)
            if (w != Side.TIE) { assertEquals(t, g.change > 0, "You win \$${g.change}." in t); assertEquals(t, g.change < 0, "You lose \$${-g.change}." in t) } else { kind("tie"); if (g.stake[2] > 0) assertTrue(t, "wins \$${g.change}" in t) }
        }
        for (s in listOf("player", "banker", "over", "tie")) assertTrue("$s: ${kinds[s]}", (kinds[s] ?: 0) > 50)
    }
}
