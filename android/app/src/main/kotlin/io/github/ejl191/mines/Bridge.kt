package io.github.ejl191.mines

import kotlin.random.Random

/** Who will play in what, and how many of the 13 tricks past six they promised. [doubled] is 0, 1 or 2 for redoubled. */
class Contract(val level: Int, val strain: Int, val doubled: Int, val declarer: Int) {
    val side get() = declarer and 1
    val dummy get() = (declarer + 2) and 3
    /** Tricks needed. */
    val need get() = level + 6
    val name get() = "$level${Call.SIGNS[strain]}" + listOf("", " doubled", " redoubled")[doubled]
    override fun equals(other: Any?) = other is Contract && other.code == code
    override fun hashCode() = code
    val code get() = ((level * 8 + strain) * 8 + doubled) * 8 + declarer
    companion object { fun of(code: Int) = Contract(code shr 9, code shr 6 and 7, code shr 3 and 7, code and 7) }
}

/** The calls of an auction as numbers: pass, double, redouble, then the 35 bids from one club up to seven no trumps. */
object Call {
    const val PASS = 0; const val DOUBLE = 1; const val REDOUBLE = 2
    /** Clubs, diamonds, hearts and spades are 0 to 3, as in [Suit]. */
    const val NT = 4
    const val SIGNS = "\u2663\u2666\u2665\u2660N"
    val STRAINS = listOf("clubs", "diamonds", "hearts", "spades", "no trumps")

    fun bid(level: Int, strain: Int) = 3 + (level - 1) * 5 + strain
    fun isBid(c: Int) = c >= 3
    fun level(c: Int) = (c - 3) / 5 + 1
    fun strain(c: Int) = (c - 3) % 5
    fun name(c: Int) = when (c) { PASS -> "Pass"; DOUBLE -> "Dbl"; REDOUBLE -> "Rdbl"; else -> "${level(c)}" + if (strain(c) == NT) "NT" else "${SIGNS[strain(c)]}" }
    fun spoken(c: Int) = when (c) {
        PASS -> "Pass"; DOUBLE -> "Double"; REDOUBLE -> "Redouble"
        else -> "${level(c)} " + STRAINS[strain(c)].let { if (level(c) == 1) it.dropLast(1) else it }
    }
}

/** A deal that has been played, with everything its score depends on. */
class Outcome(val dealer: Int, val contract: Contract?, val tricks: Int, val vulnerable: Int, val honours: Int, val honoursBy: Int) {
    /** Tricks over the contract, or below 0 the tricks it went down. */
    val over get() = contract?.let { tricks - it.need } ?: 0
    val made get() = contract != null && over >= 0
    /** Whether a side was vulnerable. */
    fun vul(side: Int) = vulnerable shr side and 1 == 1
}

/**
 * Bridge for one person and three computer players. Players sit clockwise: 0 is the person, sitting South, 1 is
 * West, 2 is North, the person's partner, and 3 is East. Side 0 is North and South.
 */
class Bridge(val kind: Kind = Kind.RUBBER, private val random: Random = Random.Default) {
    enum class Kind(val label: String) { RUBBER("Rubber bridge"), FOUR("Four deals") }
    enum class Phase { BID, PLAY, DONE, OVER }

    /** The hands as they were dealt. */
    val dealt = List(4) { mutableListOf<Card>() }
    val hands = List(4) { mutableListOf<Card>() }
    var dealer = 0; private set
    val calls = mutableListOf<Int>()
    val played = mutableListOf<Card>()
    var claimed = false; private set
    val results = mutableListOf<Outcome>()

    var phase = Phase.BID; private set
    var contract: Contract? = null; private set
    val trick = mutableListOf<Card>()
    /** The trick before this one, and who led it. */
    var before = listOf<Card>(); private set
    var beforeLed = 0; private set
    var leader = 0; private set
    val won = IntArray(2)

    val sheet get() = Sheet(kind, results)
    /** The sides that are vulnerable, a bit for each, in the deal being played. */
    var vulnerable = 0; private set
    fun vul(side: Int) = vulnerable shr side and 1 == 1

    init { dealer = random.nextInt(4); deal() }

    /** The next deal, or the first of a new game if the last one is over. */
    fun deal() {
        if (phase == Phase.OVER) results.clear()
        // A deal that is passed out in a game of four is dealt again by the same dealer.
        if (phase != Phase.BID && !(kind == Kind.FOUR && results.lastOrNull()?.contract == null && results.isNotEmpty())) dealer = (dealer + 1) and 3
        val deck = Card.deck().map { it.faceUp }.shuffled(random)
        dealt.forEachIndexed { p, h -> h.clear(); h += deck.subList(p * 13, p * 13 + 13) }
        calls.clear(); played.clear(); claimed = false
        restart()
    }
    /** Back to the start of the deal, as it was dealt. */
    private fun restart() {
        hands.forEachIndexed { p, h -> h.clear(); h += dealt[p]; sort(h, null) }
        phase = Phase.BID; contract = null; trick.clear(); before = emptyList(); won.fill(0)
        vulnerable = sheet.vulnerable(dealer)
    }
    private fun sort(h: MutableList<Card>, trumps: Int?) {
        // Trumps stand on the left, and the colours take turns.
        val order = when (trumps) { 0 -> listOf(0, 2, 3, 1); 1 -> listOf(1, 3, 2, 0); 2 -> listOf(2, 3, 1, 0); else -> listOf(3, 2, 0, 1) }
        h.sortWith(compareBy({ order.indexOf(it.suit.ordinal) }, { -it.high }))
    }

    /* ---------- The auction ---------- */

    val bidder get() = (dealer + calls.size) and 3
    val auction get() = Auction(dealer, calls)
    fun allowed(c: Int) = phase == Phase.BID && auction.allows(c)

    fun call(c: Int) {
        check(allowed(c)) { "${Call.name(c)} is not allowed" }
        calls += c
        if (!auction.over) return
        contract = auction.contract
        val k = contract
        if (k == null) { finish(); return }
        phase = Phase.PLAY
        leader = (k.declarer + 1) and 3
        hands.forEach { sort(it, k.strain) }
    }

    /* ---------- The play ---------- */

    val turn get() = if (phase == Phase.BID) bidder else (leader + trick.size) and 3
    /** Dummy's cards are on the table once the first card has been led. */
    val dummy get() = contract?.dummy?.takeIf { played.isNotEmpty() } ?: -1

    fun legal(p: Int): List<Card> = hands[p].let { h -> if (trick.isEmpty()) h else h.filter { it.suit == trick[0].suit }.ifEmpty { h } }

    fun play(c: Card) {
        check(phase == Phase.PLAY && trick.size < 4 && c in legal(turn)) { "$c is not allowed" }
        hands[turn] -= c
        trick += c
        played += c
    }
    val taker get() = (leader + trick.indices.maxBy { value(trick[it]) }) and 3
    private fun value(c: Card) = c.high + if (c.suit.ordinal == contract!!.strain) 100 else if (c.suit == trick[0].suit) 50 else 0

    /** The four cards on the table go to whoever won them. */
    fun take(): Int {
        check(trick.size == 4)
        val who = taker
        won[who and 1]++
        before = trick.toList(); beforeLed = leader
        trick.clear()
        leader = who
        if (played.size == 52) finish()
        return who
    }
    /** Whoever plays the hand takes the rest of the tricks. */
    fun claim() {
        check(phase == Phase.PLAY && trick.isEmpty())
        claimed = true
        won[contract!!.side] = 13 - won[1 - contract!!.side]
        finish()
    }

    private fun finish() {
        val k = contract
        var honours = 0; var by = 0
        if (k != null) for (p in 0..3) {
            val n = if (k.strain == Call.NT) dealt[p].count { it.rank == 1 } + 1 else dealt[p].count { it.suit.ordinal == k.strain && it.high >= 10 }
            val pts = if (n == 5) 150 else if (n == 4 && k.strain != Call.NT) 100 else 0
            if (pts > 0) { honours = pts; by = p and 1 }
        }
        results += Outcome(dealer, k, k?.let { won[it.side] } ?: 0, vulnerable, honours, by)
        phase = if (sheet.over) Phase.OVER else Phase.DONE
    }

    /* ---------- Taking back ---------- */

    /** Go back to the last thing that the person did in this deal; [mine] says whose cards they play. */
    fun undo(mine: (Int) -> Boolean): Boolean {
        val to = lastOwn(mine) ?: return false
        val cs = calls.toList(); val ps = played.toList()
        rewind(if (to.first) cs.take(to.second) else cs, if (to.first) emptyList() else ps.take(to.second))
        return true
    }
    fun canUndo(mine: (Int) -> Boolean) = lastOwn(mine) != null
    /** Whether it was a call, and how many there were before it. */
    private fun lastOwn(mine: (Int) -> Boolean): Pair<Boolean, Int>? {
        if (phase != Phase.BID && phase != Phase.PLAY) return null
        whose().withIndex().lastOrNull { mine(it.value) }?.let { return false to it.index }
        return calls.indices.lastOrNull { (dealer + it) and 3 == 0 }?.let { true to it }
    }
    /** Who played each card so far. */
    fun whose(): List<Int> {
        val k = contract ?: return emptyList()
        var led = (k.declarer + 1) and 3
        return buildList {
            for (four in played.chunked(4)) {
                for (n in four.indices) add((led + n) and 3)
                if (four.size == 4) led = (led + four.indices.maxBy { n -> four[n].let { it.high + if (it.suit.ordinal == k.strain) 100 else if (it.suit == four[0].suit) 50 else 0 } }) and 3
            }
        }
    }
    private fun rewind(cs: List<Int>, ps: List<Card>) {
        calls.clear(); played.clear(); claimed = false
        restart()
        cs.forEach(::call)
        for (c in ps) { play(c); if (trick.size == 4) take() }
    }

    /* ---------- Keeping a game ---------- */

    fun save() = listOf(kind, dealer, Piles.write(dealt), calls.joinToString("."), Piles.write(listOf(played)), claimed,
        // The deal on the table is worked out again, so only the ones before it are kept.
        results.dropLast(if (phase == Phase.DONE || phase == Phase.OVER) 1 else 0)
            .joinToString(";") { listOf(it.dealer, it.contract?.code ?: 0, it.tricks, it.vulnerable, it.honours, it.honoursBy).joinToString(",") }).joinToString("|")

    companion object {
        fun load(s: String?): Bridge? = runCatching {
            val f = s!!.split('|')
            Bridge(Kind.valueOf(f[0])).apply {
                dealer = f[1].toInt().also { check(it in 0..3) }
                Piles.read(f[2]).also { check(it.size == 4 && it.all { h -> h.size == 13 } && it.flatten().toSet().size == 52) }.forEachIndexed { p, h -> dealt[p].clear(); dealt[p] += h }
                results.clear()
                if (f[6].isNotEmpty()) for (r in f[6].split(';')) {
                    val v = r.split(',').map { it.toInt() }
                    results += Outcome(v[0], if (v[1] == 0) null else Contract.of(v[1]), v[2], v[3], v[4], v[5])
                }
                rewind(if (f[3].isEmpty()) emptyList() else f[3].split('.').map { it.toInt() }, Piles.read(f[4])[0])
                if (f[5].toBoolean()) claim()
            }
        }.getOrNull()
    }
}

/** The calls so far, and what may be called next. */
class Auction(val dealer: Int, val calls: List<Int>) {
    val last = calls.indexOfLast(Call::isBid)
    /** The highest bid so far, or 0. */
    val top = if (last < 0) 0 else calls[last]
    val by = (dealer + last) and 3
    val doubled = calls.drop(last + 1).maxOrNull() ?: 0
    val turn get() = (dealer + calls.size) and 3
    private val quiet = calls.takeLastWhile { it == Call.PASS }.size
    val over get() = if (last < 0) calls.size == 4 else quiet == 3

    fun allows(c: Int): Boolean = !over && when (c) {
        Call.PASS -> true
        Call.DOUBLE -> last >= 0 && doubled == 0 && (turn xor by) and 1 == 1
        Call.REDOUBLE -> last >= 0 && doubled == 1 && (turn xor by) and 1 == 0
        else -> c in 3..37 && c > top
    }
    /** What it has come to, unless everyone passed. The first of the side to name the strain plays it. */
    val contract: Contract? get() {
        if (last < 0) return null
        val s = Call.strain(top)
        val first = calls.indices.first { Call.isBid(calls[it]) && Call.strain(calls[it]) == s && (dealer + it - by) and 1 == 0 }
        return Contract(Call.level(top), s, doubled, (dealer + first) and 3)
    }
}

/** The score, worked out afresh from the deals played. We are side 0. */
class Sheet(val kind: Bridge.Kind, val results: List<Outcome>) {
    /** Points above the line, with what they were for, oldest first. */
    val above = List(2) { mutableListOf<Pair<Int, String>>() }
    /** Points below the line, a list for each game begun. */
    val below = List(2) { mutableListOf(mutableListOf<Int>()) }
    val games = IntArray(2)
    /** What each deal was worth to us, or below 0 to them. */
    val each = mutableListOf<Int>()
    /** Towards the next game. */
    fun part(side: Int) = below[side].last().sum()
    val total get() = IntArray(2) { s -> if (kind == Bridge.Kind.FOUR) each.sumOf { if (s == 0) maxOf(it, 0) else maxOf(-it, 0) } else above[s].sumOf { it.first } + below[s].sumOf { it.sum() } }
    var over = false; private set

    init { for (r in results) add(r) }

    private fun add(r: Outcome) {
        val before = total
        if (kind == Bridge.Kind.FOUR) {
            val k = r.contract
            if (k != null) each += score(k, r.tricks, r.vul(k.side)) * if (k.side == 0) 1 else -1
            over = each.size == 4
            return
        }
        val k = r.contract
        if (k == null) { each += 0; return }
        val s = k.side; val vul = r.vul(s)
        if (r.honours > 0) above[r.honoursBy] += r.honours to "Honours"
        if (r.over < 0) above[1 - s] += penalty(-r.over, k.doubled, vul) to "Down ${-r.over}"
        else {
            if (k.level >= 6) above[s] += slam(k.level, vul) to if (k.level == 7) "Grand slam" else "Small slam"
            if (k.doubled > 0) above[s] += k.doubled * 50 to "For the insult"
            if (r.over > 0) above[s] += extra(k, r.over, vul) to "Overtricks"
            below[s].last() += tricks(k)
            if (part(s) >= 100) {
                games[s]++
                if (games[s] == 2) { above[s] += (if (games[1 - s] == 0) 700 else 500) to "Rubber"; over = true }
                else for (side in 0..1) below[side] += mutableListOf<Int>()
            }
        }
        val now = total
        each += (now[0] - before[0]) - (now[1] - before[1])
    }

    /** The sides that are vulnerable in the next deal. */
    fun vulnerable(dealer: Int): Int =
        if (kind == Bridge.Kind.RUBBER) (if (over) 0 else (if (games[0] > 0) 1 else 0) + if (games[1] > 0) 2 else 0)
        else when (each.size % 4) { 0 -> 0; 3 -> 3; else -> 1 shl (dealer and 1) }

    companion object {
        /** What the tricks that were bid for are worth. */
        fun tricks(k: Contract) = (k.level * (if (k.strain < 2) 20 else 30) + if (k.strain == Call.NT) 10 else 0) shl k.doubled
        private fun extra(k: Contract, n: Int, vul: Boolean) = n * if (k.doubled == 0) (if (k.strain < 2) 20 else 30) else (if (vul) 200 else 100) * k.doubled
        private fun slam(level: Int, vul: Boolean) = when (level) { 6 -> if (vul) 750 else 500; 7 -> if (vul) 1500 else 1000; else -> 0 }
        fun penalty(down: Int, doubled: Int, vul: Boolean) = when {
            doubled == 0 -> down * if (vul) 100 else 50
            vul -> (300 * down - 100) * doubled
            else -> (if (down <= 3) 200 * down - 100 else 300 * down - 400) * doubled
        }
        /** The score of one deal by itself, to whoever played it. */
        fun score(k: Contract, tricks: Int, vul: Boolean): Int {
            val n = tricks - k.need
            if (n < 0) return -penalty(-n, k.doubled, vul)
            val t = tricks(k)
            return t + (if (t >= 100) (if (vul) 500 else 300) else 50) + slam(k.level, vul) + k.doubled * 50 + if (n > 0) extra(k, n, vul) else 0
        }
    }
}
