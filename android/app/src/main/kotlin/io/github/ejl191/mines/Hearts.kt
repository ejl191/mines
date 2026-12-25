package io.github.ejl191.mines

import kotlin.random.Random

/**
 * Hearts for one person and three computer players, by Windows' rules. Pass three cards left, right,
 * across, then not at all. The two of clubs leads. No hearts and no queen of spades on the first
 * trick, and no leading hearts until one has been played. A heart is 1 point and the queen of spades 13;
 * whoever takes all 26 gives them to everyone else instead. At 100 the lowest score wins.
 *
 * Players sit clockwise: 0 is the person, 1 is on their left, 2 opposite, 3 on their right.
 */
class Hearts(private val random: Random = Random.Default) {
    enum class Phase { PASS, ACCEPT, PLAY, HAND_OVER, GAME_OVER }

    val hands = List(4) { mutableListOf<Card>() }
    /** Points taken so far in this hand. */
    val points = IntArray(4)
    /** Everyone's running total after each hand. */
    val sheet = mutableListOf<List<Int>>()
    val trick = mutableListOf<Card>()
    var leader = 0; private set
    var tricks = 0; private set
    var broken = false; private set
    var phase = Phase.PASS; private set
    /** The cards the person was just passed. */
    val given = mutableListOf<Card>()
    private val seen = mutableSetOf<Int>()

    /** How many places round the table cards are passed: 1 left, 3 right, 2 across, 0 not at all. */
    val passing get() = listOf(1, 3, 2, 0)[handsPlayed % 4]
    private val handsPlayed get() = sheet.size - if (phase == Phase.HAND_OVER || phase == Phase.GAME_OVER) 1 else 0
    val totals get() = sheet.lastOrNull() ?: List(4) { 0 }
    val turn get() = (leader + trick.size) % 4
    /** The lowest scores, once somebody has reached 100. */
    val winners get() = totals.indices.filter { totals[it] == totals.min() }

    init { deal() }

    fun deal() {
        if (phase == Phase.GAME_OVER) sheet.clear()
        val deck = Card.deck().map { it.faceUp }.shuffled(random)
        phase = Phase.PASS
        hands.forEachIndexed { n, h -> h.clear(); h += deck.subList(n * 13, n * 13 + 13); sort(h) }
        points.fill(0); trick.clear(); given.clear(); seen.clear()
        tricks = 0; broken = false
        if (passing == 0) begin()
    }
    private fun sort(h: MutableList<Card>) = h.sortWith(compareBy({ SHOWN.indexOf(it.suit) }, { it.high }))

    private fun begin() { phase = Phase.PLAY; leader = hands.indexOfFirst { h -> h.any(::isTwo) } }
    private fun isTwo(c: Card) = c.suit == Suit.CLUBS && c.rank == 2

    fun pass(mine: List<Card>) {
        check(phase == Phase.PASS && mine.size == 3 && hands[0].containsAll(mine))
        val out = List(4) { if (it == 0) mine else choosePass(hands[it]) }
        for (p in 0..3) hands[p] -= out[p].toSet()
        for (p in 0..3) hands[(p + passing) % 4] += out[p]
        given += out[(4 - passing) % 4]
        hands.forEach(::sort)
        phase = Phase.ACCEPT
    }
    fun accept() { check(phase == Phase.ACCEPT); given.clear(); begin() }

    fun legal(p: Int): List<Card> {
        val h = hands[p]
        if (trick.isEmpty()) return when {
            tricks == 0 -> h.filter(::isTwo)
            broken -> h
            else -> h.filter { it.suit != Suit.HEARTS }.ifEmpty { h }
        }
        return h.filter { it.suit == trick[0].suit }.ifEmpty { if (tricks > 0) h else h.filter { it.worth == 0 }.ifEmpty { h } }
    }

    fun play(c: Card) {
        check(phase == Phase.PLAY && trick.size < 4 && c in legal(turn)) { "$c is not allowed" }
        hands[turn] -= c
        trick += c
        seen += c.id
        if (c.suit == Suit.HEARTS) broken = true
    }

    /** Who is winning the cards on the table. */
    val taker get() = (leader + trick.indices.filter { trick[it].suit == trick[0].suit }.maxBy { trick[it].high }) % 4

    /** The trick goes to whoever won it, and after the thirteenth the hand is scored. */
    fun take(): Int {
        check(trick.size == 4)
        val who = taker
        points[who] += trick.sumOf { it.worth }
        trick.clear()
        leader = who
        if (++tricks == 13) score()
        return who
    }
    /** Who took all 26 points of the hand, if anyone. */
    val shooter get() = points.indexOf(26).takeIf { it >= 0 }
    private fun score() {
        val s = shooter
        val before = totals
        sheet += List(4) { before[it] + if (s == null) points[it] else if (it == s) 0 else 26 }
        phase = if (totals.max() >= 100) Phase.GAME_OVER else Phase.HAND_OVER
    }

    /* ---------- The computer players. They use only what a person in their seat could see. ---------- */

    private fun queen(c: Card) = c.suit == Suit.SPADES && c.rank == 12

    internal fun choosePass(hand: List<Card>): List<Card> {
        val count = hand.groupingBy { it.suit }.eachCount()
        return hand.sortedByDescending { c ->
            val n = count.getValue(c.suit)
            when (c.suit) {
                Suit.SPADES -> if (c.high < 12) -20 + c.high else if (n >= 5) -5 else 80 + c.high
                Suit.HEARTS -> if (c.high >= 10) 30 + c.high else c.high
                else -> c.high + if (n <= 3) 24 - 6 * n else 0
            }
        }.take(3)
    }

    fun choose(p: Int = turn): Card {
        val can = legal(p)
        if (can.size == 1) return can[0]
        val mine = hands[p].map { it.id }.toSet()
        val left = Card.deck().filter { it.id !in seen && it.id !in mine }
        val queenOut = left.any(::queen)
        if (trick.isEmpty()) return can.minBy { lead(it, hands[p], left, queenOut) }

        val best = trick[taker.let { (it - leader + 4) % 4 }]
        val worth = trick.sumOf { it.worth }
        val last = trick.size == 3
        // Someone who has every point so far may be trying for all of them.
        val moon = points.indices.find { it != p && points[it] >= 8 && points[it] == points.sum() }

        if (can[0].suit == trick[0].suit) {
            val under = can.filter { it.high < best.high }
            val over = can.filter { it.high > best.high }
            under.find(::queen)?.let { return it }
            if (moon != null && worth > 0 && over.isNotEmpty() && worth < 13) return over.maxBy { it.high }
            val plain = can.filterNot(::queen)
            if (last && worth == 0) return plain.maxByOrNull { it.high } ?: can[0]
            if (under.isNotEmpty()) return under.maxBy { it.high }
            // Has to go over: get rid of something high if it is safe or the trick is lost anyway.
            val safe = tricks == 0 || (worth == 0 && can[0].suit != Suit.HEARTS && !(can[0].suit == Suit.SPADES && queenOut)
                && left.count { it.suit == can[0].suit } >= 7)
            return (if (last || safe) plain.maxByOrNull { it.high } else plain.minByOrNull { it.high }) ?: can[0]
        }

        // Throwing away.
        can.find(::queen)?.let { return it }
        if (queenOut) can.filter { it.suit == Suit.SPADES && it.high > 12 }.maxByOrNull { it.high }?.let { return it }
        val hearts = can.filter { it.suit == Suit.HEARTS }
        if (moon != null && hearts.isNotEmpty()) {
            // Keep a high heart back to break up a sweep.
            if (moon == taker) (can - hearts.toSet()).maxByOrNull { it.high }?.let { return it }
        }
        hearts.maxByOrNull { it.high }?.takeIf { it.high >= 6 }?.let { return it }
        val count = hands[p].groupingBy { it.suit }.eachCount()
        return can.maxBy { it.high * 4 - count.getValue(it.suit) }
    }

    /** How bad it would be to lead a card; lower is better. */
    private fun lead(c: Card, hand: List<Card>, left: List<Card>, queenOut: Boolean): Double {
        val others = left.filter { it.suit == c.suit }
        val lower = others.count { it.high < c.high }
        val higher = others.size - lower
        var bad = lower * 2.0 - higher
        if (others.isEmpty()) bad += 40 // it must win, and everyone throws points on it
        else if (higher == 0) bad += 12
        if (others.size in 1..3) bad += 6
        when (c.suit) {
            Suit.SPADES -> when {
                queen(c) -> bad += 60
                queenOut -> bad += if (c.high > 12) 40 else -8
                hand.any(::queen) -> bad += 10
            }
            Suit.HEARTS -> bad += 4
            else -> Unit
        }
        return bad
    }

    /* ---------- Keeping a game ---------- */

    fun save() = listOf(phase, leader, tricks, broken, points.joinToString(","), sheet.joinToString(";") { it.joinToString(",") },
        seen.joinToString(","), Piles.write(hands + listOf(trick, given))).joinToString("|")

    companion object {
        /** The order suits are held in: black and red by turns. */
        private val SHOWN = listOf(Suit.CLUBS, Suit.DIAMONDS, Suit.SPADES, Suit.HEARTS)

        fun load(s: String?): Hearts? = runCatching {
            val f = s!!.split('|')
            fun ints(t: String) = if (t.isEmpty()) emptyList() else t.split(',').map { it.toInt() }
            Hearts().apply {
                phase = Phase.valueOf(f[0]); leader = f[1].toInt(); tricks = f[2].toInt(); broken = f[3].toBoolean()
                ints(f[4]).forEachIndexed { n, v -> points[n] = v }
                sheet.clear(); if (f[5].isNotEmpty()) f[5].split(';').forEach { sheet += ints(it) }
                seen.clear(); seen += ints(f[6])
                val piles = Piles.read(f[7])
                hands.forEachIndexed { n, h -> h.clear(); h += piles[n] }
                trick.clear(); trick += piles[4]
                given.clear(); given += piles[5]
                check(hands.sumOf { it.size } + trick.size == 52 - 4 * tricks && sheet.all { it.size == 4 })
            }
        }.getOrNull()
    }
}

/** Rank with the ace on top. */
val Card.high get() = if (rank == 1) 14 else rank
/** Points in Hearts. */
val Card.worth get() = if (suit == Suit.HEARTS) 1 else if (suit == Suit.SPADES && rank == 12) 13 else 0
