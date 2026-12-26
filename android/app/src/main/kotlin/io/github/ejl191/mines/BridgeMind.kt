package io.github.ejl191.mines

import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * A computer player's card play. It looks only at what a person in its seat could see: its own cards, dummy, what
 * has been played, and what the bidding said. From those it imagines ways the hidden cards could lie, works out how
 * each card would do in each of them, and plays the one that does best on the whole.
 */
class BridgeMind(private val threads: Int = 1, private val random: Random = Random.Default) {
    enum class Skill(val label: String) { BEGINNER("Beginner"), INTERMEDIATE("Intermediate"), EXPERT("Expert") }

    private val solvers = List(threads) { Solver() }
    /** How many layouts the last choice was made from. */
    var looked = 0; private set

    /** The card for whoever's turn it is, in about [ms] or after so many positions. */
    fun choose(g: Bridge, skill: Skill = Skill.EXPERT, ms: Long = 1000, positions: Long = Long.MAX_VALUE): Card {
        looked = 0
        val p = g.turn
        val can = g.legal(p)
        if (can.size == 1) return can[0]
        val seen = See(g)
        if (g.played.isEmpty()) return seen.openingLead()
        val simple = seen.simple()
        val groups = seen.groups(can)
        if (groups.size == 1) return seen.from(groups[0], simple)
        if (skill == Skill.BEGINNER) return simple
        val most = if (skill == Skill.INTERMEDIATE) 3 else 60
        val worth = weigh(g, seen, groups.map { Solver.at(it.last()) }, most, ms, positions) ?: return simple
        // A small push towards what a careful person would do, for when it makes no difference.
        val push = if (looked < 6) 25.0 else 8.0
        val best = groups.indices.maxBy { worth[it] + (if (simple in groups[it]) push else 0.0) - groups[it].last().high * .05 }
        return seen.from(groups[best], simple)
    }

    /** What each card is worth on average to the side playing it, in points. */
    private fun weigh(g: Bridge, seen: See, cards: List<Int>, most: Int, ms: Long, positions: Long): DoubleArray? {
        val k = g.contract!!
        val end = System.nanoTime() + ms * 1_000_000
        val worlds = List(most) { seen.world() }
        val p = g.turn
        val table = IntArray(4) { if (it < g.trick.size) Solver.at(g.trick[it]) else 0 }
        val sign = if (p and 1 == k.side) 1 else -1
        // The score for each number of tricks the declarer might end with.
        val points = IntArray(14) { Sheet.score(k, it, g.vul(k.side)) * sign }
        val sums = Array(threads) { DoubleArray(cards.size) }; val counts = IntArray(threads)
        val left = 13 - g.won[0] - g.won[1]
        fun work(t: Int) {
            val solver = solvers[t]
            solver.limit(positions / threads, end)
            var guess = left / 2
            val now = DoubleArray(cards.size)
            try {
                for (n in t until worlds.size step threads) {
                    solver.deal(worlds[n], k.strain)
                    for (i in cards.indices) {
                        val ns = solver.after(g.leader, table, g.trick.size, p, cards[i], guess)
                        guess = ns
                        now[i] = points[g.won[k.side] + if (k.side == 0) ns else left - ns].toDouble()
                    }
                    for (i in cards.indices) sums[t][i] += now[i]
                    counts[t]++
                }
            } catch (e: Solver.TooLong) { /* what there is will do */ }
        }
        if (threads == 1) work(0) else (0 until threads).map { t -> Thread { work(t) }.apply { start() } }.forEach { it.join() }
        looked = counts.sum()
        if (looked == 0) return null
        return DoubleArray(cards.size) { i -> sums.sumOf { it[i] } / looked }
    }

    /** What can be seen from the seat of whoever is to play. */
    private inner class See(val g: Bridge) {
        val k = g.contract!!
        val p = g.turn
        /** Declarer plays dummy's cards too. */
        val me = if (p == g.dummy) k.declarer else p
        val pard = (p + 2) and 3
        val hand = g.hands[p]
        val trumps = k.strain
        val talk by lazy { Talk.of(g.dealer, g.calls) }
        private val whose = g.whose()
        val open = setOf(me, g.dummy) // -1 before the lead
        val out: List<Card> // cards that this player can't see
        /** Suits that each player has been unable to follow. */
        val void = List(4) { BooleanArray(4) }
        private val had = List(4) { p -> g.played.indices.filter { whose[it] == p }.map { g.played[it] } }

        init {
            val known = g.played.map { it.id }.toSet() + open.filter { it >= 0 }.flatMap { g.hands[it] }.map { it.id }
            out = Card.deck().filter { it.id !in known }.map { it.faceUp }
            g.played.forEachIndexed { n, c -> val led = g.played[n / 4 * 4].suit; if (c.suit != led) void[whose[n]][led.ordinal] = true }
        }

        /** Cards of one suit with nothing between them that is still about, highest first: as good as each other. */
        fun groups(can: List<Card>): List<List<Card>> {
            val gone = g.played.dropLast(g.trick.size).map { it.id }.toSet()
            val all = mutableListOf<MutableList<Card>>()
            for (c in can.sortedWith(compareBy({ it.suit }, { -it.high }))) {
                val last = all.lastOrNull()?.last()
                if (last != null && last.suit == c.suit && (c.high + 1 until last.high).all { h -> Card(c.suit, if (h == 14) 1 else h).id in gone }) all.last() += c
                else all += mutableListOf(c)
            }
            return all
        }
        /** Which of a group to play: the top to lead with, otherwise the lowest. */
        fun from(group: List<Card>, simple: Card) = if (simple in group) simple else if (g.trick.isEmpty() && group[0].high >= 10) group[0] else group.last()

        /** One way the hidden cards could lie, by all that has been said and done. */
        fun world(): LongArray {
            val hands = LongArray(4) { if (it in open) Solver.hand(g.hands[it]) else 0L }
            val (a, b) = (0..3).filter { it !in open }
            val roomA = g.hands[a].size // how many cards someone holds is there for all to see
            val mineA = ArrayList<Card>(); val mineB = ArrayList<Card>()
            for (c in out.shuffled(random)) {
                val s = c.suit.ordinal
                if (void[a][s]) mineB += c else if (void[b][s]) mineA += c
                else if (mineA.size < roomA) mineA += c else mineB += c
            }
            // Cards that could only be in one place may have made that hand too big.
            fun even(big: MutableList<Card>, small: MutableList<Card>, room: Int, other: Int) {
                while (big.size > room) { val i = big.indices.filter { !void[other][big[it].suit.ordinal] }.randomOrNull(random) ?: break; small += big.removeAt(i) }
            }
            even(mineA, mineB, roomA, b); even(mineB, mineA, out.size - roomA, a)
            // Trade cards until the two hands fit the bidding, as far as they can.
            val ka = talk.known[a]; val kb = talk.known[b]
            val lenA = IntArray(4); val lenB = IntArray(4); var ha = 0; var hb = 0
            for (c in had[a] + mineA) { lenA[c.suit.ordinal]++; ha += max(0, c.high - 10) }
            for (c in had[b] + mineB) { lenB[c.suit.ordinal]++; hb += max(0, c.high - 10) }
            var miss = ka.miss(ha, lenA) + kb.miss(hb, lenB)
            var tries = 0
            while (miss > 0 && tries++ < 150 && mineA.isNotEmpty() && mineB.isNotEmpty()) {
                val i = random.nextInt(mineA.size); val j = random.nextInt(mineB.size)
                val x = mineA[i]; val y = mineB[j]; val sx = x.suit.ordinal; val sy = y.suit.ordinal
                if (void[b][sx] || void[a][sy]) continue
                val dx = max(0, x.high - 10); val dy = max(0, y.high - 10)
                lenA[sx]--; lenA[sy]++; lenB[sy]--; lenB[sx]++
                val now = ka.miss(ha - dx + dy, lenA) + kb.miss(hb - dy + dx, lenB)
                if (now <= miss) { miss = now; ha += dy - dx; hb += dx - dy; mineA[i] = y; mineB[j] = x }
                else { lenA[sx]++; lenA[sy]--; lenB[sy]++; lenB[sx]-- }
            }
            hands[a] = Solver.hand(mineA); hands[b] = Solver.hand(mineB)
            return hands
        }

        /* ---------- Rules of thumb ---------- */

        private fun beats(c: Card, top: Card) = if (c.suit == top.suit) c.high > top.high else c.suit.ordinal == trumps
        /** Nothing out against us, as far as can be seen, is higher in its suit. */
        private fun master(c: Card) = out.none { it.suit == c.suit && it.high > c.high }

        /** Second hand low, third hand high, and so on. */
        fun simple(): Card {
            val can = g.legal(p)
            if (g.trick.isEmpty()) return lead(can)
            val led = g.trick[0].suit
            val best = g.trick[g.trick.indices.first { ((g.leader + it) and 3) == g.taker }]
            val ours = g.taker == pard
            val wins = can.filter { beats(it, best) }.sortedBy { it.high + if (it.suit.ordinal == trumps) 20 else 0 }
            val low = can.minBy { it.high + if (it.suit.ordinal == trumps) 40 else 0 }
            val last = g.trick.size == 3
            if (can[0].suit == led) {
                if (wins.isEmpty()) return low
                if (last) return if (ours) low else wins[0]
                if (g.trick.size == 2) {
                    if (ours && (master(best) || best.high >= wins.last().high - 1)) return low
                    // Third hand plays high, but no higher than it has to beside dummy.
                    return if (wins.last().high >= 10) wins.last().let { top -> wins.lastOrNull { w -> (w.high until top.high).all { h -> h == w.high || wins.any { it.high == h } } } ?: top } else low
                }
                return if (master(wins.last()) && best.high >= 10) wins.last() else low
            }
            if (wins.isNotEmpty() && !(ours && (last || master(best) || best.high >= 12))) return wins[0]
            return throwAway(can)
        }
        private fun throwAway(can: List<Card>): Card {
            val plain = can.filter { it.suit.ordinal != trumps }.ifEmpty { can }
            return plain.minBy { c ->
                val n = hand.count { it.suit == c.suit }
                // Keep what guards a king or a queen.
                val top = hand.filter { it.suit == c.suit }.maxOf { it.high }
                val guard = if (top == 13 && n <= 2 || top == 12 && n <= 3 || top == 11 && n <= 4) 8 else 0
                c.high * 2 - n + guard + if (master(c)) 30 else 0
            }
        }
        private fun lead(can: List<Card>): Card {
            val mine = p and 1 == k.side
            val partners = if (pard in open) g.hands[pard] else emptyList()
            if (mine && trumps < 4) {
                val theirs = out.count { it.suit.ordinal == trumps }
                val have = can.filter { it.suit.ordinal == trumps }
                val all = have.size + partners.count { it.suit.ordinal == trumps }
                if (theirs > 0 && have.isNotEmpty() && all > theirs) {
                    val top = have.maxBy { it.high }
                    return if (master(top) || partners.none { it.suit.ordinal == trumps && master(it) }) top else have.minBy { it.high }
                }
            }
            can.filter { master(it) && it.suit.ordinal != trumps }.maxByOrNull { c -> can.count { it.suit == c.suit } * 4 + c.high }?.let { return it }
            // Partner's suit first, then our longest.
            val led = (0 until g.played.size step 4).firstOrNull { whose[it] == pard }?.let { g.played[it].suit }
            val s = can.map { it.suit }.distinct().maxBy { s ->
                can.count { it.suit == s } + partners.count { it.suit == s } + (if (!mine && s == led) 6 else 0) + (if (s.ordinal == trumps) -4 else 0) + if (partners.any { it.suit == s && master(it) }) 5 else 0
            }
            val from = can.filter { it.suit == s }.sortedByDescending { it.high }
            return if (from.size >= 2 && from[0].high >= 10 && from[0].high - from[1].high == 1) from[0] else from.last()
        }

        /** The first card, before dummy is seen: chosen by the old sayings. */
        fun openingLead(): Card {
            val know = talk
            fun bid(q: Int, s: Int) = know.known[q].min[s] >= 4
            val short = hand.count { it.suit.ordinal == trumps }
            fun rate(s: Int): Pair<Int, Card>? {
                val c = hand.filter { it.suit.ordinal == s }.sortedByDescending { it.high }
                if (c.isEmpty()) return null
                val r = c.map { it.high }; val n = c.size
                val pards = bid(pard, s); val theirs = bid(k.declarer, s) || bid(k.dummy, s)
                val touch = n >= 2 && r[0] >= 10 && r[0] - r[1] == 1
                val run = touch && n >= 3 && r[1] - r[2] <= 2
                val inside = n >= 3 && r[0] >= 12 && r[1] in 10..11 && r[1] - r[2] == 1
                val honour = r[0] >= 11
                if (trumps == 4) {
                    val v = n * 10 + r.sumOf { max(0, it - 9) } * 2 + (if (run) 12 else if (touch || inside) 5 else 0) + (if (pards) 32 else 0) - (if (theirs) 25 else 0) - if (n <= 2 && !pards) 15 else 0
                    val card = when {
                        r[0] == 14 && n >= 3 && r[1] == 13 -> if (n >= 5 && !run) c[min(3, n - 1)] else c[0]
                        run -> c[0]
                        inside -> c[1]
                        n <= 2 -> c[0]
                        n == 3 -> if (honour) c[2] else c[0]
                        else -> if (r[0] < 10) c[1] else c[3]
                    }
                    return v to card
                }
                if (s == trumps) return (if (honour || n == 1) -8 else 13) to c.last()
                val ace = r[0] == 14; val both = ace && n >= 2 && r[1] == 13
                val v = 10 + (if (pards) 24 else 0) - (if (theirs) 12 else 0) + when {
                    both -> 26
                    n == 1 -> if (short in 1..3 && !ace) 20 else 4
                    ace -> -14
                    run && r[0] == 13 -> 20
                    touch && r[0] >= 12 -> 13
                    touch -> 8
                    n == 2 -> if (r[0] >= 12) -8 else 5
                    r[0] == 13 -> -5
                    r[0] == 12 -> -2
                    else -> 4
                }
                val card = when { both || ace -> c[0]; touch -> c[0]; n <= 2 -> c[0]; honour || r[0] == 10 -> c[min(3, n - 1)]; else -> if (n == 3) c[0] else c[1] }
                return v to card
            }
            return (0..3).mapNotNull(::rate).maxBy { it.first }.second
        }
    }

    /** How many tricks whoever plays the hand still takes if nobody goes wrong, or null if it is taking too long to tell. */
    fun rest(g: Bridge, positions: Long = 3_000_000): Int? {
        val k = g.contract ?: return null
        val s = solvers[0]
        s.limit(positions)
        s.deal(LongArray(4) { Solver.hand(g.hands[it]) }, k.strain)
        val left = 13 - g.won[0] - g.won[1]
        return try { s.tricks(g.leader).let { if (k.side == 0) it else left - it } } catch (e: Solver.TooLong) { null }
    }
    /** What the contract would have made from the start with every card in view. */
    fun perfect(g: Bridge, positions: Long = 6_000_000): Int? {
        val k = g.contract ?: return null
        val s = solvers[0]
        s.limit(positions)
        s.deal(LongArray(4) { Solver.hand(g.dealt[it]) }, k.strain)
        return try { s.tricks((k.declarer + 1) and 3, if (k.side == 0) k.need else 13 - k.need).let { if (k.side == 0) it else 13 - it } } catch (e: Solver.TooLong) { null }
    }
}
