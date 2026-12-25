package io.github.ejl191.mines

import kotlin.math.roundToInt
import kotlin.random.Random

/** The casino's rules, which can be changed. */
data class House(val decks: Int = 6, val hitSoft17: Boolean = false, val doubleAfterSplit: Boolean = true)

enum class Play(val label: String) { HIT("Hit"), STAND("Stand"), DOUBLE("Double"), SPLIT("Split") }

/** One person against the dealer, for whole dollars. Black jack pays 3 to 2 and insurance 2 to 1. */
class BlackJack(val house: House, var money: Int = STAKE, private val random: Random = Random.Default) {
    enum class Phase { BET, INSURE, PLAY, PAID }
    enum class Result { WIN, LOSE, PUSH, BUST, BLACKJACK }

    class Hand(var bet: Int, val cards: MutableList<Card> = mutableListOf(), val split: Boolean = false) {
        var done = false
        var doubled = false
        var result: Result? = null
        val total get() = total(cards)
        val soft get() = soft(cards)
        val bust get() = total > 21
        val natural get() = !split && cards.size == 2 && total == 21
    }

    var phase = Phase.BET; private set
    var bet = 50
        set(v) { field = v.coerceIn(MIN_BET, MAX_BET) / MIN_BET * MIN_BET }
    val hands = mutableListOf<Hand>()
    var at = 0; private set
    val hand get() = hands[at]
    val dealer = mutableListOf<Card>()
    var insurance = 0; private set
    /** What the last round won or lost. */
    var change = 0; private set
    /** The Hi-Lo count of every card shown since the shuffle: 2 to 6 are +1, tens and aces -1. */
    var count = 0; private set
    /** True on the deal that starts a fresh shoe. */
    var shuffled = false; private set
    private var before = 0
    private val shoe = mutableListOf<Card>()

    val decksLeft get() = maxOf(.5, shoe.size / 52.0)
    /** The count for each deck still to come, which is what matters for betting. */
    val trueCount get() = (count / decksLeft).roundToInt()
    val hidden get() = dealer.size == 2 && !dealer[1].up

    private fun next(up: Boolean = true): Card {
        if (shoe.isEmpty()) shuffle()
        val c = shoe.removeAt(shoe.lastIndex)
        return if (up) c.faceUp.also { seen(it) } else c
    }
    private fun seen(c: Card) { count += if (c.rank in 2..6) 1 else if (c.rank == 1 || c.rank >= 10) -1 else 0 }
    private fun shuffle() {
        val out = (hands.flatMap { it.cards } + dealer).map { it.id }.toSet()
        shoe.clear()
        shoe += (0 until house.decks).flatMap { Card.deck(it) }.filter { it.id !in out }.shuffled(random)
        count = 0
        shuffled = true
    }

    fun canDeal() = (phase == Phase.BET || phase == Phase.PAID) && money >= bet

    fun deal() {
        check(canDeal())
        hands.clear(); dealer.clear()
        shuffled = false
        // The cut card: a quarter of the shoe is never dealt, or half of a single deck.
        if (shoe.size < house.decks * 52 * (if (house.decks == 1) .5 else .25)) shuffle()
        before = money
        money -= bet
        insurance = 0; at = 0
        val h = Hand(bet)
        hands += h
        h.cards += next(); dealer += next(); h.cards += next(); dealer += next(false)
        phase = if (dealer[0].rank == 1 && money >= bet / 2) Phase.INSURE else Phase.PLAY
        if (phase == Phase.PLAY) peek()
    }

    fun insure(yes: Boolean) {
        check(phase == Phase.INSURE)
        if (yes) { insurance = bet / 2; money -= insurance }
        phase = Phase.PLAY
        peek()
    }

    /** The dealer looks at the hidden card under an ace or a ten. */
    private fun peek() { if (total(dealer) == 21 || hands[0].natural) settle() }

    fun can(p: Play): Boolean {
        if (phase != Phase.PLAY) return false
        val h = hand
        val two = h.cards.size == 2
        return when (p) {
            Play.HIT, Play.STAND -> true
            Play.DOUBLE -> two && money >= h.bet && (!h.split || house.doubleAfterSplit)
            Play.SPLIT -> two && hands.size < 4 && money >= h.bet && value(h.cards[0]) == value(h.cards[1])
        }
    }

    fun act(p: Play) {
        check(can(p))
        val h = hand
        when (p) {
            Play.HIT -> { h.cards += next(); if (h.total >= 21) h.done = true }
            Play.STAND -> h.done = true
            Play.DOUBLE -> { money -= h.bet; h.bet *= 2; h.doubled = true; h.cards += next(); h.done = true }
            Play.SPLIT -> {
                money -= h.bet
                val aces = h.cards[0].rank == 1
                val a = Hand(h.bet, mutableListOf(h.cards[0], next()), true)
                val b = Hand(h.bet, mutableListOf(h.cards[1], next()), true)
                hands[at] = a; hands.add(at + 1, b)
                // Split aces get one card each.
                for (x in listOf(a, b)) if (aces || x.total == 21) x.done = true
            }
        }
        while (at < hands.size && hands[at].done) at++
        if (at == hands.size) { at = hands.lastIndex; settle() }
    }

    private fun settle() {
        dealer[1] = dealer[1].faceUp
        seen(dealer[1])
        val natural = total(dealer) == 21
        if (hands.any { !it.bust && !it.natural }) while (total(dealer) < 17 || (house.hitSoft17 && total(dealer) == 17 && soft(dealer))) dealer += next()
        val d = total(dealer)
        if (natural) money += insurance * 3
        for (h in hands) {
            val r = when {
                h.bust -> Result.BUST
                h.natural -> if (natural) Result.PUSH else Result.BLACKJACK
                natural -> Result.LOSE
                d > 21 || h.total > d -> Result.WIN
                h.total == d -> Result.PUSH
                else -> Result.LOSE
            }
            h.result = r
            h.done = true
            money += when (r) { Result.WIN -> 2 * h.bet; Result.PUSH -> h.bet; Result.BLACKJACK -> h.bet * 5 / 2; else -> 0 }
        }
        change = money - before
        phase = Phase.PAID
    }

    /** What basic strategy says to do. */
    fun advice(): Play {
        val h = hand
        val d = value(dealer[0]) // 11 is an ace
        val n = h.total
        val double = can(Play.DOUBLE)
        if (can(Play.SPLIT)) {
            val more = house.doubleAfterSplit
            val split = when (value(h.cards[0])) {
                11, 8 -> true
                9 -> d in 2..6 || d == 8 || d == 9
                7 -> d in 2..7
                6 -> d in (if (more) 2 else 3)..6
                4 -> more && d in 5..6
                2, 3 -> d in (if (more) 2 else 4)..7
                else -> false
            }
            if (split) return Play.SPLIT
        }
        if (h.soft) return when (n) {
            in 20..21 -> Play.STAND
            19 -> if (double && house.hitSoft17 && d == 6) Play.DOUBLE else Play.STAND
            18 -> if (double && d in (if (house.hitSoft17) 2 else 3)..6) Play.DOUBLE else if (d <= 8) Play.STAND else Play.HIT
            17 -> if (double && d in 3..6) Play.DOUBLE else Play.HIT
            15, 16 -> if (double && d in 4..6) Play.DOUBLE else Play.HIT
            else -> if (double && d in 5..6) Play.DOUBLE else Play.HIT
        }
        return when {
            n >= 17 -> Play.STAND
            n >= 13 -> if (d <= 6) Play.STAND else Play.HIT
            n == 12 -> if (d in 4..6) Play.STAND else Play.HIT
            n == 11 -> if (double && (d < 11 || house.hitSoft17)) Play.DOUBLE else Play.HIT
            n == 10 -> if (double && d <= 9) Play.DOUBLE else Play.HIT
            n == 9 -> if (double && d in 3..6) Play.DOUBLE else Play.HIT
            else -> Play.HIT
        }
    }

    fun save(): String {
        fun Hand.text() = "$bet,$split,$done,$doubled,${result ?: ""}"
        return listOf(house.decks, house.hitSoft17, house.doubleAfterSplit, money, bet, phase, at, insurance, change, count, before,
            hands.joinToString(";") { it.text() }, Piles.write(listOf(shoe, dealer) + hands.map { it.cards })).joinToString("|")
    }

    companion object {
        const val STAKE = 1000
        const val MIN_BET = 10
        const val MAX_BET = 500

        /** 2 to 10, or 11 for an ace. */
        fun value(c: Card) = if (c.rank == 1) 11 else minOf(10, c.rank)
        private fun low(cards: List<Card>) = cards.sumOf { minOf(10, it.rank) }
        fun soft(cards: List<Card>) = cards.any { it.rank == 1 } && low(cards) <= 11
        fun total(cards: List<Card>) = low(cards) + if (soft(cards)) 10 else 0

        fun load(s: String?): BlackJack? = runCatching {
            val f = s!!.split('|')
            BlackJack(House(f[0].toInt(), f[1].toBoolean(), f[2].toBoolean()), f[3].toInt()).apply {
                bet = f[4].toInt(); phase = Phase.valueOf(f[5]); at = f[6].toInt(); insurance = f[7].toInt()
                change = f[8].toInt(); count = f[9].toInt(); before = f[10].toInt()
                val piles = Piles.read(f[12])
                shoe += piles[0]; dealer += piles[1]
                if (f[11].isNotEmpty()) f[11].split(';').forEachIndexed { n, t ->
                    val v = t.split(',')
                    hands += Hand(v[0].toInt(), piles[n + 2], v[1].toBoolean()).apply {
                        done = v[2].toBoolean(); doubled = v[3].toBoolean(); result = v[4].takeIf { it.isNotEmpty() }?.let(Result::valueOf)
                    }
                }
                check(phase == Phase.BET || (at in hands.indices && dealer.size >= 2))
            }
        }.getOrNull()
    }
}
