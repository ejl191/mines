package io.github.ejl191.mines

import kotlin.math.max
import kotlin.math.min

/** A hand as a bidder sees it. */
class Holding(val cards: List<Card>) {
    private val suits = List(4) { s -> cards.filter { it.suit.ordinal == s }.map { it.high }.sortedDescending() }
    val len = IntArray(4) { suits[it].size }
    /** High card points: 4 for an ace down to 1 for a jack. */
    val hcp = cards.sumOf { max(0, it.high - 10) }
    /** With one more for each card past four in a suit. */
    val long = hcp + len.sumOf { max(0, it - 4) }
    val aces = cards.count { it.rank == 1 }
    val shape = len.sortedDescending()
    val balanced = shape[3] >= 2 && shape[2] >= 3
    fun has(s: Int, rank: Int) = rank in suits[s]
    fun points(s: Int) = suits[s].sumOf { max(0, it - 10) }
    /** With short suits counted, for when [s] will be trumps. */
    fun support(s: Int): Int {
        val worth = if (len[s] >= 4) intArrayOf(5, 3, 1) else if (len[s] == 3) intArrayOf(3, 2, 1) else intArrayOf(0, 0, 0)
        return hcp + (0..3).filter { it != s && len[it] < 3 }.sumOf { worth[len[it]] }
    }
    /** A suit that the other side can't run straight away. */
    fun stops(s: Int) = has(s, 14) || (has(s, 13) && len[s] >= 2) || (has(s, 12) && len[s] >= 3) || (has(s, 11) && len[s] >= 4)
    /** Good enough to bid without much else: two of the top three, or three of the top five. */
    fun good(s: Int) = suits[s].count { it >= 12 } >= 2 || suits[s].count { it >= 10 } >= 3
    fun fair(s: Int) = good(s) || (suits[s].any { it >= 12 } && suits[s].count { it >= 10 } >= 2)
    /** Tricks that ought to come in against someone else's contract. */
    val defence get() = (0..3).sumOf { s ->
        val a = has(s, 14); val k = has(s, 13); val q = has(s, 12)
        if (len[s] > 6) .5 else if (a && k) 2.0 else if (a && q) 1.5 else if (a) 1.0 else if (k && q) 1.0 else if (k && len[s] >= 2) .5 else 0.0
    }
    /** Which is bid first out of the suits in [from]: the longest, and of two as long the higher from five cards up. */
    fun longest(from: Iterable<Int> = 0..3) = from.maxByOrNull { len[it] * 10 + if (len[it] >= 5) it else 3 - it }!!
}

/** What everyone at the table can tell about a hand. */
class Known(var lo: Int = 0, var hi: Int = 37, val min: IntArray = IntArray(4), val max: IntArray = IntArray(4) { 13 }) {
    fun copy() = Known(lo, hi, min.copyOf(), max.copyOf())
    fun learn(r: Rule) {
        if (r.lo > hi || r.hi < lo) { lo = r.lo; hi = r.hi } else { lo = max(lo, r.lo); hi = min(hi, r.hi) }
        for (s in 0..3) {
            if (r.min[s] > max[s] || r.max[s] < min[s]) { min[s] = r.min[s]; max[s] = r.max[s] }
            else { min[s] = max(min[s], r.min[s]); max[s] = min(max[s], r.max[s]) }
        }
        tidy()
    }
    /** Thirteen cards: long suits make the others short. */
    private fun tidy() {
        val sum = min.sum()
        for (s in 0..3) max[s] = min(max[s], max(min[s], 13 - (sum - min[s])))
    }
    /** How far a hand is from fitting, 0 if it does. */
    fun miss(hcp: Int, len: IntArray): Int {
        var m = 0
        val pts = hcp + len.sumOf { max(0, it - 4) }
        if (pts < lo) m += lo - pts
        if (hcp > hi) m += hcp - hi
        for (s in 0..3) m += 2 * (max(0, min[s] - len[s]) + max(0, len[s] - max[s]))
        return m
    }
}

/** What a call asks for or sets up, which decides how the answers are read. */
enum class Ask { NONE, NOTRUMP, STAYMAN, TRANSFER, RELAY, ACES, STRONG, WEAK, RAISE, TAKEOUT, NEGATIVE, PENALTY, WAITING }

/** How the points for a call are counted. */
enum class Count { HIGH, LONG, SUPPORT }

/** A call and the hands that make it. The same rules choose a call and explain what it means. */
class Rule(
    val call: Int, val says: String, val lo: Int = 0, val hi: Int = 37,
    val min: IntArray = IntArray(4), val max: IntArray = IntArray(4) { 13 },
    val count: Count = Count.LONG, val suit: Int = -1, val ask: Ask = Ask.NONE,
    /** 1 if partner has to bid again, 2 if both must until a game is reached. */
    val forces: Int = 0,
    /** The suit both now know will be trumps, or -1. */
    val agree: Int = -1,
    /** A last resort, which others at the table will take for the usual meaning. */
    val vague: Boolean = false,
    val also: Holding.() -> Boolean = { true },
) {
    /** Which chapter of the book it is from. */
    var part = 0
    fun takes(h: Holding): Boolean {
        val n = when (count) { Count.HIGH -> h.hcp; Count.LONG -> h.long; Count.SUPPORT -> h.support(suit) }
        return n in lo..hi && (0..3).all { h.len[it] in min[it]..max[it] } && h.also()
    }
}

/** An auction as everybody at the table hears it: what each call showed, and what the next ones would. */
class Talk(val dealer: Int) {
    val calls = mutableListOf<Int>()
    val known = List(4) { Known() }
    val read = mutableListOf<Rule>()
    private val agreed = IntArray(2) { -1 }
    private val game = BooleanArray(2)
    private val named = List(4) { mutableListOf<Int>() } // suits each has shown, in order

    val auction get() = Auction(dealer, calls)

    fun hear(c: Int) {
        val r = meaning(c)
        val p = (dealer + calls.size) and 3
        known[p].learn(r)
        // A bid that promises three or more of its suit is a real one.
        if (Call.isBid(c) && Call.strain(c) < 4 && r.min[Call.strain(c)] >= 3) named[p] += Call.strain(c)
        if (r.ask == Ask.TRANSFER) named[p] += r.suit
        if (r.agree >= 0) agreed[p and 1] = r.agree
        if (r.forces == 2) game[p and 1] = true
        calls += c; read += r
    }
    /** What a call made now would mean. */
    fun meaning(c: Int): Rule {
        // What it means in this very place comes before what it would mean anywhere.
        val any = rules().filter { it.call == c }
        if (any.isEmpty()) return natural(c)
        val here = any.filter { it.part == any[0].part }
        val all = here.filter { !it.vague }.ifEmpty { here }
        if (all.size == 1) return all[0]
        // One call, several kinds of hand.
        val a = all[0]
        return Rule(c, all.map { it.says }.distinct().take(3).joinToString(", or "), all.minOf { it.lo }, all.maxOf { it.hi },
            IntArray(4) { s -> all.minOf { it.min[s] } }, IntArray(4) { s -> all.maxOf { it.max[s] } }, a.count, a.suit, a.ask, all.maxOf { it.forces }, a.agree)
    }
    fun choose(h: Holding): Rule = rules().firstOrNull { it.takes(h) } ?: natural(Call.PASS)

    private fun natural(c: Int): Rule = when {
        c == Call.PASS -> Rule(c, "Nothing more to say")
        c == Call.DOUBLE -> Rule(c, "Expects them to fail", ask = Ask.PENALTY)
        c == Call.REDOUBLE -> Rule(c, "Strong", 10)
        Call.strain(c) == Call.NT -> Rule(c, "Wants to play this")
        else -> { val s = Call.strain(c); Rule(c, "Long ${name(s)}", min = lens(s to if (Call.level(c) > 2) 6 else 5)) }
    }

    /* ---------- Who has done what ---------- */

    private fun lens(vararg v: Pair<Int, Int>) = IntArray(4).also { a -> v.forEach { (s, n) -> a[s] = n } }
    private fun most(vararg v: Pair<Int, Int>) = IntArray(4) { 13 }.also { a -> v.forEach { (s, n) -> a[s] = n } }
    private fun name(s: Int) = Call.STRAINS[s]
    private fun sign(s: Int) = Call.SIGNS[s]
    private fun by(p: Int) = calls.indices.filter { (dealer + it) and 3 == p }
    private fun bid(level: Int, strain: Int) = Call.bid(level, strain)

    /** Everything the next player might say, best first, with what it would mean. */
    fun rules(): List<Rule> {
        val a = auction
        if (a.over) return emptyList()
        val me = a.turn; val pard = (me + 2) and 3
        val out = Book(a, me, pard)
        val open = calls.indexOfFirst(Call::isBid)
        if (open < 0) out.openings()
        else {
            val opener = (dealer + open) and 3
            val ours = (opener xor me) and 1 == 0
            val mine = by(me).filter { calls[it] != Call.PASS }; val theirs = by(pard).filter { calls[it] != Call.PASS }
            val asked = theirs.lastOrNull()?.let { read[it] }
            // Partner's last call was an artificial one, and nobody has come in since.
            val clear = theirs.isNotEmpty() && calls.drop(theirs.last() + 1).all { it == Call.PASS }
            if (asked != null && by(pard).last() == theirs.last()) out.answers(asked, clear, theirs.last())
            out.part = 1
            if (ours) {
                if (pard == opener && mine.isEmpty()) out.responses(calls[open], open)
                else if (me == opener && mine.size == 1 && theirs.size == 1) out.rebids(calls[open], calls[theirs[0]], theirs[0])
            } else if (mine.isEmpty()) {
                if (theirs.isEmpty()) out.entries(calls[open], open) else if (calls[theirs[0]] != Call.DOUBLE) out.advances(calls[theirs[0]])
            }
            out.part = 2
            out.general()
        }
        return out.list
    }

    private inner class Book(val a: Auction, val me: Int, val pard: Int) {
        val list = mutableListOf<Rule>()
        private val top = a.top
        private fun can(c: Int) = c == Call.PASS || a.allows(c)
        var part = 0
        fun add(r: Rule) { if (can(r.call)) { r.part = part; list += r } }
        /** The lowest level at which a strain can be bid. */
        private fun low(strain: Int) = (1..8).first { it == 8 || bid(it, strain) > top }
        private val theirSuits = (0..3).filter { s -> named[(me + 1) and 3].contains(s) || named[(me + 3) and 3].contains(s) }
        private fun Holding.stopped() = theirSuits.all { stops(it) }

        /* ----- Opening ----- */

        fun openings() {
            val seat = calls.size
            fun flat(level: Int, lo: Int, hi: Int) = add(Rule(bid(level, Call.NT), "$lo to $hi points, cards spread evenly", lo, hi, lens(0 to 2, 1 to 2, 2 to 2, 3 to 2), most(0 to 6, 1 to 6, 2 to 5, 3 to 5), Count.HIGH, ask = Ask.NOTRUMP) { balanced })
            add(Rule(bid(2, 0), "Very strong: 22 points or more, any shape", 22, count = Count.HIGH, ask = Ask.STRONG, forces = 1))
            add(Rule(bid(2, 0), "Very strong: 22 points or more, any shape", 20, count = Count.HIGH, ask = Ask.STRONG, forces = 1) { long >= 23 && shape[0] >= 6 && defence >= 4 })
            flat(2, 20, 21); flat(1, 15, 17)
            // Twelve points, or a little less with long suits.
            val enough: Holding.() -> Boolean = { hcp >= 12 || (hcp >= 10 && hcp + shape[0] + shape[1] >= 20 && defence >= 1.5) || (seat == 2 && hcp >= 11) }
            val start: Holding.() -> Boolean = { enough() && (seat < 3 || hcp >= 13 || shape[0] >= 7 || hcp + len[3] >= 15) }
            for (s in 3 downTo 2) add(Rule(bid(1, s), "5 or more ${name(s)}, 12 to 21 points", 11, 23, lens(s to 5)) { start() && longest() == s })
            for (s in 1 downTo 0) add(Rule(bid(1, s), "3 or more ${name(s)}, 12 to 21 points", 11, 23, lens(s to 3), most(2 to 5, 3 to 5)) {
                start() && longest() .let { l -> if (l >= 2 && len[l] < 5) (if (len[1] >= 4 || len[1] > len[0]) 1 else 0) else l } == s
            })
            if (seat < 3) {
                for (s in 3 downTo 0) add(Rule(bid(4, s), "8 or more ${name(s)} and a weak hand", 4, 14, lens(s to 8), count = Count.LONG) { hcp <= 10 && s >= 2 })
                for (s in 3 downTo 0) add(Rule(bid(3, s), "7 ${name(s)} and a weak hand", 7, 13, lens(s to 7), most(s to 8)) { hcp in 4..10 && fair(s) })
                for (s in 3 downTo 1) add(Rule(bid(2, s), "6 good ${name(s)}, 5 to 10 points", 7, 13, lens(s to 6), most(s to 7), ask = Ask.WEAK) { hcp in 5..10 && fair(s) && (2..3).none { it != s && len[it] >= 4 } })
            }
            add(Rule(Call.PASS, "Fewer than 12 points", 0, 12))
        }

        /* ----- Partner opened, and this is the first answer ----- */

        fun responses(open: Int, at: Int) {
            val level = Call.level(open); val s = Call.strain(open)
            val over = calls.drop(at + 1).firstOrNull { it != Call.PASS }
            if (level == 1 && s < 4) { if (over == null) quiet(s) else crowded(s, over) }
            else if (level in 2..4 && s < 4 && open != bid(2, 0)) toWeak(level, s)
        }
        private fun quiet(s: Int) {
            if (s >= 2) {
                val o = 5 - s
                add(Rule(bid(2, 4), "Game or more, with 4 or more ${name(s)}", 13, 37, lens(s to 4), count = Count.SUPPORT, suit = s, ask = Ask.RAISE, forces = 2, agree = s))
                add(Rule(bid(4, s), "5 ${name(s)}, few points, and very few cards of some other suit", 5, 11, lens(s to 5), count = Count.SUPPORT, suit = s, agree = s) { hcp <= 9 && shape[3] <= 1 })
                add(Rule(bid(3, s), "10 to 12 points with ${name(s)}: asks for game", 10, 12, lens(s to 3), count = Count.SUPPORT, suit = s, agree = s))
                add(Rule(bid(2, s), "6 to 9 points with 3 or more ${name(s)}", 6, 9, lens(s to 3), count = Count.SUPPORT, suit = s, agree = s))
                if (o == 3) add(Rule(bid(1, 3), "4 or more spades, 6 points or more", 6, 37, lens(3 to 4), forces = 1) { longest(0..3) == 3 || hcp < 11 || len[3] >= len.max() })
                add(Rule(bid(3, 4), "15 to 17 points, cards spread evenly, 2 ${name(s)}", 15, 17, lens(s to 2, 0 to 2, 1 to 2), most(s to 2), Count.HIGH) { balanced })
                for (n in (if (s == 3) listOf(2, 1, 0) else listOf(1, 0))) add(Rule(bid(2, n), "${if (n == 2) 5 else 4} or more ${name(n)}, 11 points or more", 11, 37, lens(n to if (n == 2) 5 else 4), forces = 1) {
                    longest((0..3).filter { it != s && it < s }.let { l -> if (len[2] < 5) l.filter { it != 2 } else l }.ifEmpty { listOf(n) }) == n })
                add(Rule(bid(1, 4), "6 to 10 points, fewer than 3 ${name(s)}", 6, 11, max = most(s to 3, 3 to if (s == 2) 3 else 13), count = Count.HIGH))
            } else {
                // Up the line: the longest suit, and of fours the cheapest.
                for (n in listOf(1, 2, 3)) if (n > s) add(Rule(bid(1, n), "4 or more ${name(n)}, 6 points or more", 6, 37, lens(n to 4), forces = 1, also = rule@{
                    val l = (1..3).filter { it > s && len[it] >= 4 }
                    val best = l.maxOf { len[it] }
                    if (s == 1 && hcp >= 11 && len[0] > best) return@rule false
                    // A weak hand shows a major before diamonds.
                    if (n == 1) (hcp >= 12 || (len[2] < 4 && len[3] < 4)) && len[1] == best || l.none { it >= 2 }
                    else (if (best >= 5) l.last { len[it] == best } else l.first { it >= 2 }) .let { b -> if (b == 1) l.firstOrNull { it >= 2 } ?: 1 else b } == n
                }))
                add(Rule(bid(3, 4), "13 to 15 points, cards spread evenly", 13, 15, lens(0 to 2, 1 to 2, 2 to 2, 3 to 2), most(2 to 3, 3 to 3), Count.HIGH) { balanced })
                add(Rule(bid(2, 4), "11 or 12 points, cards spread evenly: asks for game", 11, 12, lens(0 to 2, 1 to 2, 2 to 2, 3 to 2), most(2 to 3, 3 to 3), Count.HIGH) { balanced })
                if (s == 1) add(Rule(bid(2, 0), "4 or more clubs, 11 points or more", 11, 37, lens(0 to 4), forces = 1))
                add(Rule(bid(3, s), "10 to 12 points with ${name(s)}: asks for game", 10, 12, lens(s to 5), most(2 to 3, 3 to 3), agree = s))
                add(Rule(bid(2, s), "6 to 9 points with ${name(s)}", 6, 9, lens(s to if (s == 0) 5 else 4), most(2 to 3, 3 to 3), agree = s) { !balanced || len[s] >= 5 })
                add(Rule(bid(1, 4), "6 to 10 points, without 4 hearts or 4 spades", 6, 11, max = most(2 to 3, 3 to 3), count = Count.HIGH))
                add(Rule(bid(3, 4), "Enough for game, without 4 hearts or 4 spades", 13, 18, max = most(2 to 3, 3 to 3), count = Count.HIGH))
            }
            add(Rule(Call.PASS, "Fewer than 6 points", 0, 6))
        }
        /** The other side has come in over partner's opening. */
        private fun crowded(s: Int, over: Int) {
            val dbl = over == Call.DOUBLE
            val o = if (dbl) -1 else Call.strain(over)
            val need = if (s >= 2) 3 else if (s == 1) 4 else 5
            if (dbl) add(Rule(Call.REDOUBLE, "10 points or more", 10, 37, count = Count.HIGH, forces = 1) { len[s] < 4 || s < 2 })
            if (s >= 2) add(Rule(bid(4, s), "Game with ${name(s)}", 13, 18, lens(s to 3), count = Count.SUPPORT, suit = s, agree = s))
            if (s >= 2) add(Rule(bid(4, s), "Game with ${name(s)}", 6, 12, lens(s to 5), count = Count.SUPPORT, suit = s, agree = s) { shape[3] <= 1 })
            if (o in 0..3) {
                // A double asks partner to choose, and promises any major suit not yet named.
                val majors = (2..3).filter { it != s && it != o }
                if (Call.level(over) <= 3 && majors.isNotEmpty()) {
                    val lo = listOf(6, 8, 10)[Call.level(over) - 1]
                    add(Rule(Call.DOUBLE, "${majors.joinToString(" and ") { "4 " + name(it) }}, $lo points or more", lo, 37, lens(*majors.map { it to 4 }.toTypedArray()), ask = Ask.NEGATIVE, forces = 1) {
                        // A five card suit that can be bid is better bid, if strong enough.
                        majors.none { len[it] >= 5 && (low(it) == 1 || hcp >= 11) } && len[s] < if (s >= 2) 3 else 6
                    })
                }
            }
            for (n in 3 downTo 0) {
                if (n == s || n == o) continue
                val l = low(n)
                if (l == 1) add(Rule(bid(1, n), "${if (n == 3 && o == 2) 5 else 4} or more ${name(n)}, 6 points or more", 6, 37, lens(n to if (n == 3 && o == 2) 5 else 4), forces = 1) { len[n] == len.max() || len[n] >= 5 })
                else if (l == 2) add(Rule(bid(2, n), "5 or more ${name(n)}, ${if (dbl) "6 to 9" else "11 or more"} points", if (dbl) 7 else 11, if (dbl) 11 else 37, lens(n to 5), forces = if (dbl) 0 else 1) { longest((0..3).filter { it != s && it != o }) == n && (!dbl || len[n] >= 6 || fair(n)) })
                else if (l == 3) add(Rule(bid(3, n), "5 or more ${name(n)}, 12 points or more", 13, 37, lens(n to 5), forces = 1) { longest((0..3).filter { it != s && it != o }) == n })
            }
            val l = low(s)
            if (l <= 3) {
                if (l < 3) add(Rule(bid(3, s), "10 to 12 points with ${name(s)}", 10, 12, lens(s to need), count = Count.SUPPORT, suit = s, agree = s))
                add(Rule(bid(l, s), "${if (l == 2) "6 to 9" else "8 to 12"} points with ${name(s)}", if (l == 2) 6 else 8, if (l == 2) 9 else 12, lens(s to need), count = Count.SUPPORT, suit = s, agree = s))
            }
            if (o in 0..3) {
                add(Rule(bid(3, 4), "Game, with a high card in ${name(o)}", 13, 18, count = Count.HIGH) { stops(o) && shape[3] >= 1 })
                if (low(4) <= 2) add(Rule(bid(2, 4), "11 or 12 points, a high card in ${name(o)}", 11, 12, count = Count.HIGH) { stops(o) && shape[3] >= 1 })
                if (low(4) == 1) add(Rule(bid(1, 4), "7 to 10 points, a high card in ${name(o)}", 7, 10, count = Count.HIGH) { stops(o) && shape[3] >= 1 })
                add(Rule(Call.DOUBLE, "10 points or more, but nothing better to bid", 10, 37, count = Count.HIGH, ask = Ask.NEGATIVE, forces = 1) { Call.level(over) <= 3 })
            } else if (o == 4) add(Rule(Call.DOUBLE, "Expects them to fail: 10 points or more", 10, 37, count = Count.HIGH, ask = Ask.PENALTY))
            add(Rule(Call.PASS, "Not enough to bid", 0, 10))
        }
        private fun toWeak(level: Int, s: Int) {
            val l = low(s)
            if (l > 4 && s >= 2 || calls.last() != Call.PASS && low(s) > 4) return
            val sure = 8 - level // cards partner has, at least, is 4 + level
            if (level == 4) { add(Rule(Call.PASS, "Happy with that", 0, 17)); return }
            if (s >= 2) {
                add(Rule(bid(4, s), "Game with ${name(s)}", 15, 20, lens(s to max(1, sure - 4)), agree = s) { hcp + len[s] >= 17 && defence >= 3 })
                add(Rule(bid(4, s), "Game with ${name(s)}", 5, 14, lens(s to if (level == 2) 4 else 3), agree = s) { hcp in 5..14 && shape[3] <= 1 })
            }
            if (level == 2) {
                add(Rule(bid(2, 4), "Asks how good that hand is", 15, 37, count = Count.HIGH, ask = Ask.WEAK, forces = 1))
                for (n in 3 downTo 0) if (n != s) add(Rule(bid(low(n), n), "5 or more ${name(n)}, 14 points or more", 15, 37, lens(n to 5), forces = 1) { hcp >= 13 && len[s] < 3 && good(n) })
                add(Rule(bid(3, s), "3 or 4 ${name(s)}, to get in the way", 5, 14, lens(s to 3), agree = s) { len[s] >= 4 || shape[3] <= 1 || calls.last() != Call.PASS })
            } else add(Rule(bid(3, 4), "Enough for game", 17, 22, count = Count.HIGH) { (0..3).all { it == s || stops(it) } })
            add(Rule(Call.PASS, "Happy with that", 0, 15))
        }

        /* ----- The opener's second bid ----- */

        fun rebids(open: Int, answer: Int, at: Int) {
            val s = Call.strain(open)
            if (Call.level(open) != 1 || s == 4 || !Call.isBid(answer)) return
            val n = Call.strain(answer); val l = Call.level(answer)
            val r = read[at]
            if (r.ask == Ask.RAISE || n == s || calls.last() != Call.PASS && low(4) > 2) return
            if (n < 4 && l == 1) {
                // Partner has four or more of a new suit, and may have a lot.
                if (n >= 1) {
                    add(Rule(bid(4, n), "19 or more points with 4 ${name(n)}", 19, 23, lens(n to 4), count = Count.SUPPORT, suit = n, agree = n) { n >= 2 })
                    add(Rule(bid(3, n), "16 to 18 points with 4 ${name(n)}", 16, 18, lens(n to 4), count = Count.SUPPORT, suit = n, agree = n))
                    if (n >= 2) add(Rule(bid(low(n), n), "12 to 15 points with 4 ${name(n)}", 12, 15, lens(n to 4), count = Count.SUPPORT, suit = n, agree = n))
                }
                for (m in n + 1..3) if (m != s && low(m) == 1) add(Rule(bid(1, m), "4 ${name(m)}, 12 to 18 points", 12, 18, lens(m to 4)))
                own(s, n, true)
            } else if (n < 4) {
                // Two of a new suit: eleven points or more, so this goes on.
                if (n == 2) add(Rule(bid(4, 2), "3 or more hearts, 12 to 14 points", 12, 15, lens(2 to 3), count = Count.SUPPORT, suit = 2, agree = 2))
                if (n == 2) add(Rule(bid(3, 2), "3 or more hearts, 15 points or more", 15, 23, lens(2 to 3), count = Count.SUPPORT, suit = 2, agree = 2, forces = 2))
                add(Rule(bid(3, s), "6 good ${name(s)}, 16 points or more", 17, 23, lens(s to 6), forces = 2))
                for (m in 3 downTo 0) if (m != s && m != n) add(Rule(bid(low(m), m), "4 or more ${name(m)}", if (low(m) == 2 && m < s) 12 else 15, 23, lens(m to 4), forces = 1) { low(m) == 2 && (m < s || hcp >= 15) || low(m) == 3 && hcp >= 15 })
                add(Rule(bid(3, n), "4 ${name(n)}", 12, 23, lens(n to 4), agree = n, forces = 1))
                add(Rule(bid(3, 4), "18 or 19 points, cards spread evenly", 18, 19, count = Count.HIGH) { balanced })
                add(Rule(bid(2, 4), "12 to 14 points, cards spread evenly", 12, 14, lens(0 to 2, 1 to 2, 2 to 2, 3 to 2), count = Count.HIGH) { balanced && (len[s] == 5 || s < 2) })
                add(Rule(bid(2, s), "5 or more ${name(s)}, 12 to 16 points", 12, 17, lens(s to 5)))
                add(Rule(bid(2, 4), "12 to 14 points", 11, 16, count = Count.HIGH, vague = true))
                add(Rule(bid(3, n), "3 or more ${name(n)}", 12, 23, lens(n to 3), agree = n))
            } else if (l == 1) own(s, 4, false)
        }
        /** Describing the rest of an opening hand after a cheap answer in [n]. */
        private fun own(s: Int, n: Int, forced: Boolean) {
            add(Rule(bid(2, 4), "18 or 19 points, cards spread evenly", 18, 19, lens(0 to 2, 1 to 2, 2 to 2, 3 to 2), count = Count.HIGH) { balanced })
            if (n == 4) add(Rule(Call.PASS, "12 to 14 points, cards spread evenly", 12, 15, lens(0 to 2, 1 to 2, 2 to 2, 3 to 2), count = Count.HIGH) { balanced })
            // A second suit: a jump shows game, and one above the first at the two level shows extra strength.
            for (m in 3 downTo 0) if (m != s && m != n) {
                val l = low(m)
                val dear = l == 2 && m > s
                if (l == 2 && !dear) add(Rule(bid(3, m), "4 or more ${name(m)}, 19 points or more", 19, 23, lens(m to 4, s to 4), forces = 2) { hcp >= 18 })
                if (dear) add(Rule(bid(2, m), "4 or more ${name(m)} and longer ${name(s)}, 17 points or more", 17, 23, lens(m to 4, s to 5), forces = 1) { hcp >= 16 && len[s] > len[m] })
            }
            if (s >= 2) add(Rule(bid(4, s), "6 or more ${name(s)}, 19 points or more", 20, 23, lens(s to 6)) { hcp >= 17 })
            add(Rule(bid(3, s), "6 or more ${name(s)}, 16 to 18 points", 17, 20, lens(s to 6)) { hcp >= 15 })
            for (m in 3 downTo 0) if (m != s && m != n && low(m) == 2 && m < s) add(Rule(bid(2, m), "4 or more ${name(m)}, 12 to 17 points", 12, 19, lens(m to 4, s to if (s == 1) 4 else 5)) { len[s] < 6 || len[m] >= 5 })
            if (low(s) == 2) add(Rule(bid(2, s), "6 or more ${name(s)}, 12 to 15 points", 12, 17, lens(s to 6)))
            if (forced) {
                if (low(4) == 1) add(Rule(bid(1, 4), "12 to 14 points, cards spread evenly", 11, 14, lens(0 to 2, 1 to 2, 2 to 2, 3 to 2), count = Count.HIGH) { len[s] < 6 })
                if (n in 2..3 && low(n) == 2) add(Rule(bid(2, n), "3 ${name(n)}, 12 to 15 points", 12, 16, lens(n to 3), agree = n) { shape[3] <= 1 })
                if (low(s) == 2) add(Rule(bid(2, s), "5 or more ${name(s)}, 12 to 15 points", 12, 17, lens(s to 5), vague = true))
                if (low(4) == 1) add(Rule(bid(1, 4), "12 to 14 points", 12, 17, count = Count.HIGH, vague = true))
            } else add(Rule(Call.PASS, "Happy with that", 12, 16))
        }

        /* ----- The other side opened ----- */

        fun entries(open: Int, at: Int) {
            val s = Call.strain(open); val level = Call.level(open)
            // Last to speak, with the other side stopping low: bid on a little less.
            val late = calls.size >= 2 && calls.takeLast(2).all { it == Call.PASS }
            val less = if (late) 3 else 0
            val now = Call.strain(top); val high = Call.level(top)
            if (s == 4 || open == bid(2, 0) && level == 2) {
                if (s == 4 && top == open && level == 1) {
                    add(Rule(Call.DOUBLE, "Expects them to fail: as strong as the 1NT bid", 15 - less / 2, 37, count = Count.HIGH, ask = Ask.PENALTY) { hcp >= 16 || shape[0] >= 5 })
                    for (m in 3 downTo 0) add(Rule(bid(low(m), m), "5 or more good ${name(m)}, 10 to 16 points", 11, 18, lens(m to 5)) { hcp >= 9 && (len[m] >= 6 || good(m) && shape[1] >= 4) && longest() == m })
                }
                add(Rule(Call.PASS, "Nothing to say", 0, 16))
                return
            }
            // Takeout: short in their suit, with the others.
            val short: Holding.() -> Boolean = { theirSuits.all { len[it] <= 2 } && (0..3).all { it in theirSuits || len[it] >= 3 } && (2..3).any { it in theirSuits || len[it] >= 4 } }
            val lo = (if (high >= 3) 14 else 12) - less
            // One no trump.
            if (theirSuits.size == 1) {
                val nt = low(4)
                if (nt == 1) add(Rule(bid(1, 4), if (late) "11 to 15 points, cards spread evenly" else "15 to 18 points, cards spread evenly, a high card in ${name(s)}", if (late) 11 else 15, if (late) 15 else 18, lens(0 to 2, 1 to 2, 2 to 2, 3 to 2), count = Count.HIGH, ask = Ask.NONE) { balanced && stops(s) })
                if (nt == 2 && level == 2) add(Rule(bid(2, 4), "15 to 18 points, cards spread evenly, a high card in ${name(s)}", 15, 18, lens(0 to 2, 1 to 2, 2 to 2, 3 to 2), count = Count.HIGH) { balanced && stops(s) })
                if (nt == 3 && level == 3) add(Rule(bid(3, 4), "Wants to play this, with a high card in ${name(s)}", 16, 23, count = Count.HIGH) { stops(s) && (balanced || shape[0] >= 6) })
            }
            // Too strong for anything else.
            if (high <= 4) add(Rule(Call.DOUBLE, "Asks for your best suit", 18, 37, ask = Ask.TAKEOUT, forces = 1, count = Count.HIGH))
            for (m in 3 downTo 0) {
                if (m in theirSuits) continue
                val l = low(m)
                if (l > 4) continue
                if (!late && theirSuits.size == 1 && (l == 1 || l == 2 && m >= 1)) add(Rule(bid(l + 1, m), "${if (l == 1) 6 else 7} or more ${name(m)} and a weak hand", 6, 13, lens(m to if (l == 1) 6 else 7)) { hcp in 4..10 && fair(m) })
                val text = "5 or more ${name(m)}, ${listOf("8 to 16", "11 to 17", "13 to 18", "14 or more")[l - 1]} points"
                add(Rule(bid(l, m), text, listOf(9, 12, 14, 16)[l - 1] - less, if (l < 3) 18 else 21, lens(m to 5)) {
                    longest((0..3).filter { it !in theirSuits }) == m && when (l) {
                        1 -> hcp >= 8 - less && (fair(m) || hcp >= 11 || len[m] >= 6)
                        2 -> hcp >= 10 - less && (len[m] >= 6 && (fair(m) || hcp >= 12) || good(m) && hcp >= 12 - less)
                        else -> hcp >= 12 && (len[m] >= 6 || good(m) && hcp >= 14)
                    } && !(short() && len[m] == 5 && m < 2 && hcp >= 12)
                })
            }
            if (high <= 4 && now < 4 || high == 1) add(Rule(Call.DOUBLE, "Asks for your best suit, $lo points or more", lo, 37,
                IntArray(4) { if (it in theirSuits) 0 else 3 }, IntArray(4) { if (it in theirSuits) 3 else 5 }, Count.HIGH, ask = Ask.TAKEOUT, forces = 1) { short() && high <= if (hcp >= 15) 4 else 3 })
            add(Rule(Call.PASS, "Nothing to say", 0, 16 - less))
        }

        /** Partner came in over the other side's opening. */
        fun advances(call: Int) {
            val l = Call.level(call); val s = Call.strain(call)
            if (s == 4) return
            val lead = read[calls.indexOf(call).coerceAtLeast(0)]
            if (lead.hi <= 13) { // a weak jump
                if (s >= 2) add(Rule(bid(4, s), "Game with ${name(s)}", 15, 25, lens(s to 2), count = Count.SUPPORT, suit = s, agree = s) { defence >= 3 })
                if (low(s) == l + 1) add(Rule(bid(l + 1, s), "More ${name(s)}, to get in the way", 5, 14, lens(s to 3), agree = s))
                add(Rule(Call.PASS, "Nothing to add", 0, 15)); return
            }
            if (s >= 2) {
                add(Rule(bid(4, s), "Game with ${name(s)}", listOf(14, 12, 9, 9)[min(l, 4) - 1], 25, lens(s to 3), count = Count.SUPPORT, suit = s, agree = s))
                add(Rule(bid(4, s), "5 ${name(s)} and very few cards of some other suit", 6, 13, lens(s to 5), count = Count.SUPPORT, suit = s, agree = s) { shape[3] <= 1 })
            }
            if (low(s) <= 2) add(Rule(bid(3, s), "11 to 13 points with ${name(s)}: asks for game", 11, 13, lens(s to 3), count = Count.SUPPORT, suit = s, agree = s))
            if (low(s) <= 3) add(Rule(bid(low(s), s), "${if (low(s) == 2) "6 to 10" else "8 to 12"} points with ${name(s)}", if (low(s) == 2) 6 else 8, if (low(s) == 2) 10 else 13, lens(s to 3), count = Count.SUPPORT, suit = s, agree = s))
            add(Rule(bid(3, 4), "Game, with a high card in their suit", 15, 25, count = Count.HIGH) { stopped() })
            for (m in 3 downTo 0) if (m != s && m !in theirSuits) { val n = low(m); if (n <= 3) add(Rule(bid(n, m), "5 or more ${name(m)}, ${7 + 2 * n} points or more", 7 + 2 * n, 18, lens(m to 5), forces = if (n == 3) 1 else 0) { longest((0..3).filter { it !in theirSuits && it != s }) == m && (fair(m) || len[m] >= 6) }) }
            if (low(4) <= 2) add(Rule(bid(2, 4), "12 to 14 points, a high card in their suit", 12, 14, count = Count.HIGH) { stopped() && len[s] >= 1 })
            if (low(4) == 1) add(Rule(bid(1, 4), "8 to 11 points, a high card in their suit", 8, 11, count = Count.HIGH) { stopped() && len[s] >= 1 })
            add(Rule(Call.PASS, "Nothing to add", 0, 12))
        }

        /* ----- Answers to calls that ask something ----- */

        fun answers(r: Rule, clear: Boolean, at: Int) {
            val base = known[pard]
            when (r.ask) {
                Ask.NOTRUMP -> if (clear) toNoTrump(Call.level(r.call), base) else overNoTrump()
                Ask.STAYMAN -> if (clear) {
                    val l = Call.level(r.call)
                    add(Rule(bid(l, 2), "4 hearts, perhaps 4 spades too", min = lens(2 to 4), ask = Ask.WAITING))
                    add(Rule(bid(l, 3), "4 spades", min = lens(3 to 4), max = most(2 to 3), ask = Ask.WAITING))
                    add(Rule(bid(l, 1), "Without 4 hearts or 4 spades", max = most(2 to 3, 3 to 3), ask = Ask.WAITING))
                }
                Ask.TRANSFER -> if (clear) {
                    val l = Call.level(r.call); val s = r.suit
                    if (l == 2) add(Rule(bid(3, s), "4 ${name(s)} and the most points", 17, 18, lens(s to 4), agree = s))
                    add(Rule(bid(l, s), "As asked", ask = Ask.WAITING))
                } else add(Rule(bid(low(r.suit), r.suit), "3 or more ${name(r.suit)}", min = lens(r.suit to 3), agree = r.suit) .takeIf { low(r.suit) <= 3 } ?: natural(Call.PASS))
                Ask.RELAY -> if (clear) add(Rule(bid(3, 0), "As asked", ask = Ask.WAITING))
                Ask.WAITING -> if (clear) onward(at)
                Ask.ACES -> if (clear) {
                    val gerber = Call.strain(r.call) == 0
                    for (n in 0..3) add(Rule(if (gerber) bid(4, 1 + n) else bid(5, n), listOf("No aces, or all four", "1 ace", "2 aces", "3 aces")[n], ask = Ask.WAITING, suit = r.suit) { aces and 3 == n })
                }
                Ask.STRONG -> if (clear) {
                    for (s in 3 downTo 2) add(Rule(bid(2, s), "5 good ${name(s)}, 8 points or more", 9, 37, lens(s to 5), forces = 2) { hcp >= 8 && fair(s) })
                    add(Rule(bid(2, 1), "Waiting to hear more", ask = Ask.WAITING, forces = 1))
                }
                Ask.WEAK -> if (clear && r.call == bid(2, 4)) {
                    val s = named[me].first()
                    add(Rule(bid(3, 4), "The best hand of its kind, with a very strong suit", 10, 13, lens(s to 6)) { hcp >= 8 && points(s) >= 9 })
                    for (n in 3 downTo 0) if (n != s) add(Rule(bid(3, n), "8 to 10 points, with something in ${name(n)}", 10, 13, lens(s to 6), forces = 1, ask = Ask.WAITING) { hcp >= 8 && points(n) >= 3 && n < s || hcp >= 9 && points(n) >= 3 })
                    add(Rule(bid(3, s), "5 to 7 points", 7, 11, lens(s to 6)))
                }
                Ask.RAISE -> if (clear) {
                    val s = Call.strain(calls[calls.indexOfFirst(Call::isBid)])
                    for (n in 3 downTo 0) if (n != s) add(Rule(bid(3, n), "0 or 1 ${name(n)}", 12, 23, max = most(n to 1), forces = 2, ask = Ask.WAITING, suit = s, agree = s))
                    add(Rule(bid(3, s), "18 points or more", 18, 23, count = Count.HIGH, forces = 2, agree = s, ask = Ask.NONE))
                    add(Rule(bid(3, 4), "15 to 17 points", 15, 18, count = Count.HIGH, forces = 2, agree = s))
                    add(Rule(bid(4, s), "12 to 14 points", 12, 15, agree = s))
                }
                Ask.TAKEOUT -> takeout(clear)
                Ask.NEGATIVE -> negative()
                Ask.PENALTY -> add(Rule(Call.PASS, "Let them play it", also = { shape[0] < 7 || hcp >= 8 }))
                Ask.NONE -> Unit
            }
        }
        /** Partner has an even hand of known strength and opened or rebid no trumps at [l]. */
        private fun toNoTrump(l: Int, k: Known) {
            val game = 25 - k.lo // points that make game sure
            val ask = max(0, 25 - k.hi).let { if (l == 1) game - 2 else it }
            if (l > 2) { slams(k); add(Rule(bid(4, 3), "6 spades", 0, 8, lens(3 to 6))); add(Rule(bid(4, 2), "6 hearts", 0, 8, lens(2 to 6))); add(Rule(Call.PASS, "Happy with that", 0, 32 - k.lo)); return }
            // A long major and enough for game opposite two or more: ask with a transfer all the same.
            for (s in 3 downTo 2) add(Rule(bid(l + 1, s - 1), "Really shows 5 or more ${name(s)}. Partner now bids ${name(s)}", 0, 37, lens(s to 5), suit = s, ask = Ask.TRANSFER, forces = 1) { longest(2..3) == s })
            add(Rule(bid(l + 1, 0), "Asks for 4 hearts or 4 spades", max(ask, 1), 37, count = Count.HIGH, ask = Ask.STAYMAN, forces = 1) { (len[2] == 4 || len[3] == 4) && (hcp >= ask) })
            slams(k)
            if (l == 1) add(Rule(bid(2, 3), "A weak hand with 6 clubs or 6 diamonds. Partner bids 3${sign(0)}", 0, 7, ask = Ask.RELAY, forces = 1) { max(len[0], len[1]) >= 6 && hcp < ask })
            add(Rule(bid(3, 4), "Enough for game", game, 32 - k.lo, count = Count.HIGH))
            add(Rule(bid(3, 4), "Enough for game with a long suit", game - 2, 32 - k.lo, count = Count.HIGH) { shape[0] >= 6 && (good(0) && len[0] >= 6 || good(1) && len[1] >= 6) })
            if (l == 1) add(Rule(bid(2, 4), "$ask or ${game - 1} points: asks for game", ask, game - 1, count = Count.HIGH))
            add(Rule(Call.PASS, "Not enough for game", 0, game - 1))
        }
        private fun slams(k: Known) {
            add(Rule(bid(7, 4), "Enough for all the tricks", 37 - k.lo, 40, count = Count.HIGH))
            add(Rule(bid(6, 4), "Enough for 12 tricks", 33 - k.lo, 36 - k.lo, count = Count.HIGH) { balanced || shape[0] >= 5 })
            add(Rule(bid(4, 4), "Asks for 12 tricks if you have the most points", 31 - k.lo, 32 - k.lo, count = Count.HIGH, ask = Ask.NONE) { balanced })
        }
        /** Partner opened no trumps, and the other side came in. */
        private fun overNoTrump() {
            for (s in 3 downTo 2) add(Rule(bid(4, s), "6 ${name(s)} and enough for game", 11, 17, lens(s to 6)))
            for (s in 3 downTo 2) if (low(s) <= 3) add(Rule(bid(3, s), "5 or more ${name(s)}, enough for game", 11, 20, lens(s to 5), forces = 2) { hcp >= 9 && longest(2..3) == s })
            add(Rule(bid(3, 4), "Enough for game", 10, 16, count = Count.HIGH) { stopped() })
            add(Rule(Call.DOUBLE, "Expects them to fail", 9, 20, count = Count.HIGH, ask = Ask.PENALTY) { theirSuits.all { len[it] >= 3 } })
            for (s in 3 downTo 0) if (low(s) == 2) add(Rule(bid(2, s), "5 or more ${name(s)}, not enough for game", 5, 10, lens(s to 5)))
            add(Rule(bid(2, 4), "8 or 9 points", 8, 9, count = Count.HIGH) { stopped() })
            add(Rule(Call.PASS, "Nothing to add", 0, 10))
        }
        /** Partner has done as asked, or answered; now say what the asking was for. */
        private fun onward(at: Int) {
            val before = by(me).lastOrNull { calls[it] != Call.PASS } ?: return
            val r = read[before]; val k = known[pard]
            val answer = calls[at]; val s = Call.strain(answer); val l = Call.level(answer)
            val game = 25 - k.lo
            when (r.ask) {
                Ask.STAYMAN -> {
                    if (s >= 2) {
                        add(Rule(bid(4, 4), "Asks how many aces, to try for 12 tricks in ${name(s)}", 33 - k.lo, 37, lens(s to 4), count = Count.SUPPORT, suit = s, ask = Ask.ACES, forces = 1, agree = s))
                        add(Rule(bid(4, s), "Game with 4 ${name(s)}", game, 32 - k.lo, lens(s to 4), count = Count.SUPPORT, suit = s, agree = s))
                        if (l == 2) add(Rule(bid(3, s), "4 ${name(s)}: asks for game", game - 2, game - 1, lens(s to 4), count = Count.SUPPORT, suit = s, agree = s))
                    }
                    slams(k)
                    add(Rule(bid(3, 4), if (s == 2) "Enough for game, with 4 spades" else "Enough for game", game, 32 - k.lo, if (s == 2) lens(3 to 4) else lens(), count = Count.HIGH))
                    if (l == 2) add(Rule(bid(2, 4), if (s == 2) "8 or 9 points, with 4 spades" else "8 or 9 points", game - 2, game - 1, if (s == 2) lens(3 to 4) else lens(), count = Count.HIGH))
                    add(Rule(Call.PASS, "Wants to play this", 0, game - 1))
                }
                Ask.TRANSFER -> {
                    val t = r.suit
                    add(Rule(bid(4, 4), "Asks how many aces, to try for 12 tricks in ${name(t)}", 33 - k.lo, 37, lens(t to 6), count = Count.LONG, suit = t, ask = Ask.ACES, forces = 1, agree = t))
                    add(Rule(bid(4, t), "6 or more ${name(t)}, enough for game", game, 33 - k.lo, lens(t to 6), agree = t))
                    if (l == 2) add(Rule(bid(3, t), "6 ${name(t)}: asks for game", game - 2, game - 1, lens(t to 6), agree = t))
                    slams(k)
                    for (n in 3 downTo 0) if (n != t && low(n) <= 3 && l == 2) add(Rule(bid(low(n), n), "4 or more ${name(n)}, enough for game", game + 1, 37, lens(n to 4, t to 5), forces = 2) { shape[3] <= 1 })
                    add(Rule(bid(3, 4), "5 ${name(t)}, enough for game: choose", game, 32 - k.lo, lens(t to 5), most(t to 5), count = Count.HIGH))
                    if (l == 2) add(Rule(bid(2, 4), "5 ${name(t)}, 8 or 9 points", game - 2, game - 1, lens(t to 5), most(t to 5), count = Count.HIGH))
                    add(Rule(Call.PASS, "Not enough for game", 0, game - 1))
                }
                Ask.RELAY -> { add(Rule(bid(3, 1), "Diamonds, to play", 0, 8, lens(1 to 6))); add(Rule(Call.PASS, "Clubs, to play", 0, 8, lens(0 to 6))) }
                Ask.ACES -> {
                    // Counting ours with theirs: short of two, stop at five.
                    val t = r.suit
                    val n = when (s) { 4 -> 3; else -> if (Call.strain(r.call) == 0) s - 1 else s }
                    fun Holding.all() = aces + if (n == 0 && aces == 0) 4 else n
                    val strain = if (t in 0..3) t else 4
                    add(Rule(bid(7, strain), "All the aces, and enough for every trick", 37 - k.lo, 40) { all() == 4 })
                    add(Rule(bid(6, strain), "Enough aces for 12 tricks", 0, 40) { all() >= 3 })
                    if (strain == s && l == 5) add(Rule(Call.PASS, "Two aces are missing"))
                    add(Rule(bid(low(strain), strain), "Two aces are missing"))
                }
                else -> Unit
            }
            // The opener's own second bid after the waiting answer.
            if (calls[before] == bid(2, 0) && answer == bid(2, 1)) {
                add(Rule(bid(2, 4), "22 to 24 points, cards spread evenly", 22, 24, lens(0 to 2, 1 to 2, 2 to 2, 3 to 2), count = Count.HIGH, ask = Ask.NOTRUMP) { balanced })
                add(Rule(bid(3, 4), "25 to 27 points, cards spread evenly", 25, 27, lens(0 to 2, 1 to 2, 2 to 2, 3 to 2), count = Count.HIGH, ask = Ask.NOTRUMP) { balanced })
                for (m in 3 downTo 0) add(Rule(bid(low(m), m), "5 or more ${name(m)}, enough for game", 22, 37, lens(m to 5), forces = 2) { longest() == m })
                for (m in 3 downTo 0) add(Rule(bid(low(m), m), "4 or more ${name(m)}, enough for game", 22, 37, lens(m to 4), forces = 2) { longest() == m })
            }
        }
        /** Partner doubled for takeout: bid the best suit, higher with more. */
        private fun takeout(clear: Boolean) {
            val s = Call.strain(top)
            val others = (0..3).filter { it !in theirSuits }
            if (others.isEmpty()) return
            val best: Holding.() -> Int = { others.maxByOrNull { len[it] * 10 + if (it >= 2) 11 else 0 }!! }
            if (s < 4 && clear) add(Rule(Call.PASS, "Strong ${name(s)}: let them play it", 6, 20, lens(s to 5)) { points(s) >= 5 && good(s) && len[s] + Call.level(top) >= 6 })
            for (m in 3 downTo 2) if (m in others) add(Rule(bid(4, m), "4 or more ${name(m)}, enough for game", 12, 25, lens(m to 4), count = Count.LONG) { best() == m && hcp >= 11 })
            add(Rule(bid(3, 4), "Enough for game, a high card in their suit", 13, 25, count = Count.HIGH) { stopped() && best() < 2 || stopped() && len[best()] < 4 })
            for (m in 3 downTo 0) if (m in others && low(m) + 1 <= 3) add(Rule(bid(low(m) + 1, m), "4 or more ${name(m)}, 9 to 11 points", 9, 12, lens(m to 4)) { best() == m })
            if (low(4) <= 2) add(Rule(bid(2, 4), "11 or 12 points, a high card in their suit", 11, 12, count = Count.HIGH) { stopped() })
            if (low(4) == 1) add(Rule(bid(1, 4), "7 to 10 points, a high card in their suit", 7, 10, count = Count.HIGH) { stopped() && (best() < 2 || len[best()] < 4) })
            if (!clear) { // they bid again, so there is no need to
                for (m in others.reversed()) if (low(m) <= 3) add(Rule(bid(low(m), m), "4 or more ${name(m)}, some points", if (low(m) >= 3) 8 else 6, 12, lens(m to 4)) { best() == m })
                add(Rule(Call.PASS, "Nothing to say", 0, 9))
                return
            }
            for (m in 3 downTo 0) if (m in others) add(Rule(bid(low(m), m), "Best suit ${name(m)}, 0 to 8 points", 0, if (low(m) >= 3) 11 else 9, lens(m to 3)) { best() == m })
            others.forEach { m -> add(Rule(bid(low(m), m), "Best suit", 0, 12, lens(m to 3)) { best() == m }) }
        }
        /** Partner doubled to show the suits not bid yet. */
        private fun negative() {
            val s = Call.strain(calls[calls.indexOfFirst(Call::isBid)])
            if ((dealer + calls.indexOfFirst(Call::isBid)) and 3 != me || s == 4) return
            val showed = (2..3).filter { known[pard].min[it] >= 4 }
            for (m in showed) {
                add(Rule(bid(4, m), "4 ${name(m)}, 19 points or more", 18, 25, lens(m to 4), count = Count.SUPPORT, suit = m, agree = m))
                if (low(m) + 1 < 4) add(Rule(bid(low(m) + 1, m), "4 ${name(m)}, 15 to 17 points", 15, 17, lens(m to 4), count = Count.SUPPORT, suit = m, agree = m))
                if (low(m) < 4) add(Rule(bid(low(m), m), "4 ${name(m)}", 12, 17, lens(m to 4), count = Count.SUPPORT, suit = m, agree = m))
            }
            add(Rule(bid(3, 4), "18 points or more, a high card in their suit", 18, 23, count = Count.HIGH) { stopped() })
            if (low(4) < 3) add(Rule(bid(low(4), 4), "12 to 14 points, a high card in their suit", if (low(4) == 2) 14 else 12, if (low(4) == 2) 17 else 14, count = Count.HIGH) { balanced && stopped() })
            if (low(s) <= 3) add(Rule(bid(low(s), s), "6 or more ${name(s)}", 12, 17, lens(s to 6)))
            for (m in 0..3) if (m != s && m !in theirSuits && low(m) <= 3) add(Rule(bid(low(m), m), "4 ${name(m)}", 12, 17, lens(m to 4)) { m < s || low(m) == 1 || hcp >= 15 })
            if (low(s) <= 3) add(Rule(bid(low(s), s), "5 or more ${name(s)}", 12, 17, lens(s to 5)))
            if (low(4) <= 2) add(Rule(bid(low(4), 4), "Nothing better to bid", 12, 17))
        }

        /* ----- Everything else: add up what both have shown ----- */

        fun general() {
            val k = known[pard]; val i = known[me]
            val side = me and 1
            val last = if (a.last >= 0) a.by else -1
            val ourBid = last >= 0 && (last xor me) and 1 == 0
            val strain = if (top > 0) Call.strain(top) else -1; val level = if (top > 0) Call.level(top) else 0
            val said = by(pard).lastOrNull()?.let { read[it] }
            // The bidding must go on if partner's last bid asked it to, or a game was promised and is not there yet.
            val atGame = ourBid && tricksWorth(top) >= 100
            val quiet = calls.isNotEmpty() && calls.last() == Call.PASS
            val must = ourBid && last == pard && quiet && !atGame && ((said?.forces ?: 0) >= 1 || game[side]) || (game[side] && !atGame && ourBid)
            val g = agreed[side]
            val partnerBid = by(pard).any { calls[it] != Call.PASS }
            // Partner probably has a little more than the least it could be.
            val has = k.lo + if (k.hi > k.lo) 1 else 0

            // Suits that are long enough between the two, counting only what partner has shown, best first.
            fun need(s: Int) = max(0, 8 - k.min[s])
            val fits = (0..3).filter { s -> s !in theirSuits && (s == g || k.min[s] >= 2) }.sortedByDescending { (if (it == g) 100 else 0) + k.min[it] * 2 + if (it >= 2) 5 else 0 }
            fun want(s: Int) = if (s >= 2) 25 else 28

            if (partnerBid && k.lo > 0) {
                // Slams first.
                if (g >= 0 || strain != 4) for (s in fits) if (level <= 4 && top < bid(4, 4) && said?.ask != Ask.ACES) {
                    add(Rule(bid(4, 4), "Asks how many aces, to try for 12 tricks in ${name(s)}", 33 - k.lo, 40, lens(s to if (s == g) max(3, i.min[s]) else need(s)), count = if (s == g && i.min[s] < 5) Count.SUPPORT else Count.LONG, suit = s, ask = Ask.ACES, forces = 1, agree = s) { shape[3] >= 1 && hcp >= 12 || hcp + k.lo >= 30 })
                    if (s == g || k.min[s] >= 5) add(Rule(bid(6, s), "Enough for 12 tricks in ${name(s)}", 34 - k.lo, 40, lens(s to max(3, need(s))), count = Count.LONG, suit = s, agree = s) { shape[3] == 0 })
                }
                if (!quiet || strain == 4 || g < 0) {
                    add(Rule(bid(6, 4), "Enough for 12 tricks", 33 - k.lo, 40, count = Count.HIGH) { shape[3] >= 1 && stopped() })
                    if (ourBid && strain == 4 && level < 4 && last == pard) add(Rule(bid(4, 4), "Asks for 12 tricks if you have the most points", 31 - k.lo, 32 - k.lo, count = Count.HIGH) { balanced })
                }
                // Partner asked for a slam in no trumps.
                if (ourBid && top == bid(4, 4) && last == pard && said?.ask == Ask.NONE) {
                    val mid = (i.lo + i.hi + 1) / 2
                    add(Rule(bid(6, 4), "The most points it could be", mid + 1, 40, count = Count.HIGH)); add(Rule(Call.PASS, "Not the most points", 0, mid, count = Count.HIGH)); return
                }
                if (atGame && ourBid) { settle(k, fits); add(Rule(Call.PASS, "Happy with that")); return }

                val room = { s: Int, l: Int -> low(s) <= l }
                // Game in a major suit that fits.
                for (s in fits) if (s >= 2 && room(s, 4)) {
                    val n = if (s == g) max(i.min[s], min(3, need(s))).coerceAtMost(max(3, i.min[s])) else need(s)
                    if (n > 8) continue
                    val c = if (k.min[s] >= 4 && i.min[s] < 5) Count.SUPPORT else Count.LONG
                    add(Rule(bid(4, s), "Game in ${name(s)}", want(s) - has, 40, lens(s to n), count = c, suit = s, agree = s))
                    // With less, ask, if partner might have more than the least.
                    if (room(s, 3) && k.hi > k.lo + 1 && !game[side] && !(ourBid && strain == s && level == 3)) {
                        val from = max(want(s) - k.hi + 1, want(s) - has - 2).coerceAtLeast(i.lo)
                        if (from < want(s) - has) add(Rule(bid(3, s), "Asks for game in ${name(s)}", from, want(s) - has - 1, lens(s to n), count = c, suit = s, agree = s))
                    }
                    if (game[side] && room(s, 3) && low(s) == 3) add(Rule(bid(3, s), "${name(s).replaceFirstChar { it.uppercase() }} agreed, with extra strength", want(s) + 3 - k.lo, 40, lens(s to n), count = c, suit = s, agree = s, forces = 2))
                }
                // A long major of our own, whatever partner has in it.
                if (ourBid) for (s in named[me].distinct()) if (s >= 2 && g < 0) {
                    val n = max(6, i.min[s])
                    if (room(s, 4)) add(Rule(bid(4, s), "Long ${name(s)} and enough for game", 25 - has, 40, lens(s to n), agree = s) { len[s] >= 7 || good(s) })
                    if (low(s) == 2 && !game[side]) add(Rule(bid(3, s), "6 or more ${name(s)}: asks for game", 22 - has, 24 - has, lens(s to n)))
                }
                // Game in no trumps: the suits nobody has bid ought to be stopped.
                if (g < 2 && room(4, 3)) {
                    val shown = named[me] + named[pard]
                    val open = (0..3).filter { it !in shown }
                    add(Rule(bid(3, 4), "Enough for game", want(4) - has, 32 - k.lo, count = Count.HIGH) { stopped() && (open.size >= 3 || open.all { stops(it) || len[it] >= 4 }) })
                    if (room(4, 2) && k.hi > k.lo + 1 && !game[side]) {
                        val from = max(want(4) - k.hi + 1, want(4) - has - 2).coerceAtLeast(i.lo)
                        if (from < want(4) - has) add(Rule(bid(2, 4), "Asks for game", from, want(4) - has - 1, count = Count.HIGH) { stopped() && (shape[3] >= 1) })
                    }
                }
                if (ourBid) {
                    // Enough for game, but no telling where yet: never stop short.
                    val enough = 25 - has
                    val new = (0..3).filter { it !in theirSuits && it !in named[me] && it !in named[pard] && low(it) <= 3 }
                    for (s in new) add(Rule(bid(low(s), s), "4 or more ${name(s)}, enough for game", enough, 40, lens(s to 4), forces = 2) { longest(new) == s })
                    for (s in named[me].distinct()) if (low(s) == 3) add(Rule(bid(3, s), "${max(6, i.min[s] + 1)} or more ${name(s)}", enough, 40, lens(s to max(6, i.min[s] + 1)), forces = 2))
                    if (new.size == 1) add(Rule(bid(low(new[0]), new[0]), "Asks you to say more: enough for game", enough, 40, forces = 2, ask = Ask.NONE) { !stops(new[0]) })
                }
                for (s in fits) if (s < 2 && room(s, 5)) {
                    val n = if (s == g) max(3, i.min[s]) else max(need(s), 8 - k.min[s])
                    add(Rule(bid(5, s), "Game in ${name(s)}", want(s) - has, 40, lens(s to n), suit = s, agree = s) { shape[3] <= 1 })
                    if (low(s) <= 4 && (game[side] || must) && !(ourBid && strain == s)) add(Rule(bid(low(s), s), "Likes your ${name(s)}", 0, 40, lens(s to n), agree = s, forces = if (game[side]) 2 else 0))
                }
            }
            if (partnerBid && ourBid && k.lo > 0 && !atGame && low(4) <= 3) add(Rule(bid(3, 4), "Enough for game", 25 - has, 32 - k.lo, count = Count.HIGH, vague = true) { stopped() || theirSuits.isEmpty() })
            val mineLong = (0..3).filter { it !in theirSuits }
            if (must) {
                // Say something natural, as cheaply as possible.
                val shown = named[me].filter { it < 4 }
                for (s in mineLong.reversed()) if (s in shown && low(s) <= 4) add(Rule(bid(low(s), s), "${i.min[s] + 1} or more ${name(s)}", i.lo, i.hi, lens(s to i.min[s] + 1), forces = if (game[side]) 2 else 0) { len[s] >= 6 })
                for (s in fits) if (k.min[s] >= 4 && low(s) <= 4) add(Rule(bid(low(s), s), "Likes your ${name(s)}", i.lo, i.hi, lens(s to need(s)), agree = s))
                for (s in mineLong) if (s !in shown && s !in named[pard] && low(s) <= 3) add(Rule(bid(low(s), s), "4 or more ${name(s)}", i.lo, i.hi, lens(s to 4), forces = 1) { longest(mineLong.filter { it !in shown && it !in named[pard] }) == s })
                if (low(4) <= 3) add(Rule(bid(low(4), 4), "Nothing more to show", i.lo, i.hi) { stopped() })
                for (s in fits) if (low(s) <= 5) add(Rule(bid(low(s), s), "Going back to ${name(s)}", i.lo, i.hi, lens(s to 7 - min(5, k.min[s])), agree = -1))
                for (s in mineLong.reversed()) if (low(s) <= 5) add(Rule(bid(low(s), s), "5 or more ${name(s)}", i.lo, i.hi, lens(s to 5)))
                if (low(4) <= 5) add(Rule(bid(low(4), 4), "Nothing better to bid", i.lo, i.hi))
                add(Rule(Call.PASS, "Nothing more to say")); return
            }
            if (ourBid) { settle(k, fits); add(Rule(Call.PASS, "Happy with that", i.lo, min(i.hi, max(i.lo, 24 - k.lo)))); return }

            // The other side has the last bid: bid on, double, or let them have it.
            if (last >= 0) {
                val total = k.lo
                for (s in fits) if (k.min[s] >= 3 || s == g) {
                    val l = low(s)
                    // Bid for as many tricks as there are trumps between the two.
                    if (l in 2..4 && partnerBid) {
                        val n = max(l + 6 - k.min[s], 1)
                        if (n <= 8 && !(l == 4 && s < 2)) add(Rule(bid(l, s), "$n or more ${name(s)}, to outbid them", max(i.lo, 17 + l - total - if (l == 2) 2 else 0), i.hi, lens(s to n), agree = s) { len[s] >= n && (l < 4 || shape[3] <= 1) })
                    }
                }
                if (named[me].isNotEmpty()) for (s in named[me].distinct()) if (s < 4 && low(s) <= 3) add(Rule(bid(low(s), s), "${low(s) + 4} or more ${name(s)}", max(i.lo, 13), i.hi, lens(s to low(s) + 4)) { hcp >= 11 + low(s) && (low(s) == 2 || good(s)) })
                val doubled = by(me).firstOrNull { calls[it] != Call.PASS }?.let { read[it].ask == Ask.TAKEOUT } == true
                if (doubled) for (s in (3 downTo 0).filter { it !in theirSuits }) if (low(s) <= 3) add(Rule(bid(low(s), s), "5 or more ${name(s)}, too strong to bid it at once", 18, 37, lens(s to 5)) { hcp >= 17 && longest((0..3).filter { it !in theirSuits }) == s })
                if (partnerBid || i.lo >= 11) {
                    // They look to be too high.
                    add(Rule(Call.DOUBLE, "Expects them to fail", max(0, 24 - total), 40, count = Count.HIGH, ask = Ask.PENALTY) {
                        val trumps = if (strain < 4) (if (len[strain] >= 4) 1.0 else 0.0) + (if (len[strain] >= 5) 1.0 else 0.0) else .5
                        level >= 3 && defence + trumps + total / 11.0 >= 13 - (level + 6) + 1 + .7
                    })
                }
                if (level >= 4) add(Rule(Call.DOUBLE, "Expects them to fail", ask = Ask.PENALTY) {
                    val trumps = if (strain < 4 && len[strain] >= 4) (if (points(strain) >= 4) 2.0 else 1.0) else 0.0
                    defence + trumps >= 13 - (level + 6) + 1.2
                })
            }
            add(Rule(Call.PASS, "Nothing more to say", i.lo, i.hi))
        }
        /** Choose between the strains partner has offered, when there is no more to say about strength. */
        private fun settle(k: Known, fits: List<Int>) {
            if (calls.last() != Call.PASS) return
            val s = Call.strain(top); val l = Call.level(top)
            val g = agreed[me and 1]
            if (g >= 0 && s == g) return
            // Three no trumps, but there is a major suit that fits.
            if (s == 4 && l == 3) for (m in 3 downTo 2) if (k.min[m] >= 4) add(Rule(bid(4, m), "Rather play in ${name(m)}", min = lens(m to max(3, 8 - k.min[m])), agree = m) { g == m || shape[0] > 4 || shape[1] > 3 })
            if (tricksWorth(top) >= 100) return
            val mine = named[pard].filter { it < 4 }.distinct()
            // Partner has shown two suits: go back to the first if it is as long.
            if (s < 4) for (m in mine) if (m != s && low(m) <= l + 1 && low(m) <= 3) add(Rule(bid(low(m), m), "Going back to ${name(m)}", 0, 12, lens(m to 2)) {
                val here = len[s] + k.min[s]; val there = len[m] + k.min[m]
                there > here || there == here && m >= 2 && s < 2 })
            for (m in named[me].filter { it < 4 }.distinct()) if (low(m) <= 3 && m != s) add(Rule(bid(low(m), m), "6 or more ${name(m)}, not enough for game", 0, 12, lens(m to 6)) { (s == 4 && (m >= 2 || shape[3] <= 1)) || s < 4 && len[m] + k.min[m] > len[s] + k.min[s] })
        }
        private fun tricksWorth(c: Int) = if (Call.isBid(c)) Sheet.tricks(Contract(Call.level(c), Call.strain(c), 0, 0)) else 0
    }

    companion object {
        fun of(dealer: Int, calls: List<Int>) = Talk(dealer).apply { calls.forEach(::hear) }
    }
}
