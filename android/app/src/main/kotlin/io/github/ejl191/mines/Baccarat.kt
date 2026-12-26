package io.github.ejl191.mines

import kotlin.random.Random

/**
 * Baccarat as casinos deal it, also called punto banco. Two hands are dealt by fixed rules, and all anyone does is
 * bet on which will end nearer to nine. Bets go up in steps of 20, so that the 5% kept from Banker's wins is in whole dollars.
 */
class Baccarat(val rules: Rules = Rules(), var money: Int = STAKE, private val random: Random = Random.Default) {
    /** How many packs are shuffled together, and what a tie pays for each dollar. */
    data class Rules(val decks: Int = 8, val tie: Int = 8)
    enum class Side(val label: String) { PLAYER("Player"), BANKER("Banker"), TIE("Tie") }
    enum class Phase { BET, PLAY, PAID }
    /** What has been dealt so far: two cards each, a third for Player, and a third for Banker. */
    enum class Dealt { TWO, PLAYER, BANKER }

    /** Someone else at the table, played by the phone. [net] is what they have won or lost since they sat down. */
    class Guest(val name: String, val way: String) {
        var on = Side.PLAYER; internal set
        var bet = 0; internal set
        var net = 0; internal set
    }

    var phase = Phase.BET; private set
    var dealt = Dealt.TWO; private set
    val player = mutableListOf<Card>()
    val banker = mutableListOf<Card>()
    /** What the person bets on the next round, for each side. It stays there until they change it. */
    val bets = IntArray(3)
    /** What they bet on the round on the table. */
    val stake = IntArray(3)
    /** What the last round won or lost them. */
    var change = 0; private set
    /** Who won each round since the cards were shuffled. */
    val history = mutableListOf<Side>()
    val guests = listOf(
        Guest("Pauline", "always bets \$100 on Banker"),
        Guest("Michele", "bets \$80 on whoever won last"),
        Guest("Ben", "bets against whoever won last, and doubles the bet after losing"),
    )
    /** True on the round that starts a fresh shoe. */
    var shuffled = false; private set
    private val shoe = mutableListOf<Card>()
    init { choose() }

    private fun next(): Card = shoe.removeAt(shoe.lastIndex).faceUp
    val total get() = bets.sum()
    val winner: Side? get() = if (phase != Phase.PAID) null else winner(player, banker)

    /* ---------- Betting ---------- */

    fun canPut(side: Side, chip: Int) = phase != Phase.PLAY && total + chip <= money && bets[side.ordinal] + chip <= MOST
    fun put(side: Side, chip: Int) { check(canPut(side, chip)); fresh(); bets[side.ordinal] += chip }
    fun clear() { check(phase != Phase.PLAY); fresh(); bets.fill(0) }
    fun canDeal() = phase != Phase.PLAY && total in 1..money

    /** The last round is taken off the table, and everyone else bets on the next. */
    private fun fresh() {
        if (phase != Phase.PAID) return
        player.clear(); banker.clear(); stake.fill(0); change = 0; dealt = Dealt.TWO
        phase = Phase.BET
        choose()
    }
    private fun choose() {
        val last = history.lastOrNull { it != Side.TIE }
        guests[0].apply { on = Side.BANKER; bet = 100 }
        guests[1].apply { on = last ?: Side.PLAYER; bet = 80 }
        guests[2].apply {
            on = if (last == Side.PLAYER) Side.BANKER else Side.PLAYER
            // Doubling up to 640 after each loss, and back to 40 after a win or when that is lost too. After a tie nothing changes.
            bet = if (bet == 0 || lost == false || lost == true && bet >= 640) 40 else if (lost == true) bet * 2 else bet
        }
    }
    /** Whether Ben lost the last round, or null after a tie. */
    private var lost: Boolean? = null

    /* ---------- A round ---------- */

    /** Two cards for each hand, in turn. */
    fun deal() {
        check(canDeal())
        fresh()
        shuffled = shoe.size < CUT
        if (shuffled) {
            shoe.clear(); shoe += (0 until rules.decks).flatMap { Card.deck(it) }.shuffled(random)
            history.clear()
        }
        bets.copyInto(stake)
        money -= stake.sum()
        repeat(2) { player += next(); banker += next() }
        phase = Phase.PLAY
    }

    /** What the rules do next: give a third card, or if null, pay out. */
    val coming: Side? get() = when {
        phase != Phase.PLAY || dealt == Dealt.BANKER -> null
        dealt == Dealt.TWO && natural(player, banker) -> null
        dealt == Dealt.TWO && playerDraws(total(player)) -> Side.PLAYER
        bankerDraws(total(banker), player.getOrNull(2)?.let(::value)) -> Side.BANKER
        else -> null
    }
    fun go() {
        check(phase == Phase.PLAY)
        when (coming) {
            Side.PLAYER -> { player += next(); dealt = Dealt.PLAYER }
            Side.BANKER -> { banker += next(); dealt = Dealt.BANKER }
            else -> pay()
        }
    }
    private fun pay() {
        phase = Phase.PAID
        val won = winner!!
        history += won
        change = Side.entries.sumOf { gain(it, stake[it.ordinal], won) }
        money += stake.sum() + change
        for (g in guests) { val n = gain(g.on, g.bet, won); g.net += n; if (g === guests[2]) lost = if (n == 0) null else n < 0 }
        if (total > money) bets.fill(0)
    }
    /** What a bet of [bet] on [side] wins, or loses, when [won] has won. A tie gives back bets on the other two. */
    fun gain(side: Side, bet: Int, won: Side) = if (side == won) prize(side, bet) else if (won == Side.TIE) 0 else -bet
    fun prize(side: Side, bet: Int) = when (side) { Side.PLAYER -> bet; Side.BANKER -> bet - bet * FEE / 100; Side.TIE -> bet * rules.tie }

    fun save() = listOf(rules.decks, rules.tie, money, bets.joinToString(","), stake.joinToString(","), phase, dealt, change, shuffled,
        history.joinToString("") { it.name.take(1) }, guests.joinToString(";") { "${it.on.ordinal},${it.bet},${it.net}" }, lost ?: "",
        Piles.write(listOf(shoe, player, banker))).joinToString("|")

    companion object {
        const val STAKE = 1000
        const val LEAST = 20
        const val MOST = 1000
        /** What the casino keeps of a win on Banker, in hundredths. */
        const val FEE = 5
        /** With fewer cards than this left, all of them are shuffled again before the next round. */
        const val CUT = 16

        /** An ace is 1, and tens and pictures are nothing. */
        fun value(c: Card) = if (c.rank >= 10) 0 else c.rank
        fun sum(cards: List<Card>) = cards.sumOf(::value)
        /** Only the last digit counts. */
        fun total(cards: List<Card>) = sum(cards) % 10
        /** Either hand has 8 or 9 from two cards, which ends the round. */
        fun natural(player: List<Card>, banker: List<Card>) = player.size == 2 && banker.size == 2 && (total(player) >= 8 || total(banker) >= 8)
        fun playerDraws(total: Int) = total <= 5
        /** [third] is what Player's third card counts, or null if Player took none. */
        fun bankerDraws(total: Int, third: Int?) = if (third == null) total <= 5 else when (total) {
            0, 1, 2 -> true
            3 -> third != 8
            4 -> third in 2..7
            5 -> third in 4..7
            6 -> third in 6..7
            else -> false
        }
        fun winner(player: List<Card>, banker: List<Card>) = total(player).compareTo(total(banker)).let { if (it > 0) Side.PLAYER else if (it < 0) Side.BANKER else Side.TIE }
        /** The adding up, such as 7 + 8 = 15 → 5. */
        fun shown(cards: List<Card>) = cards.joinToString(" + ") { "${value(it)}" } + " = ${sum(cards)}" + if (sum(cards) >= 10) " \u2192 ${total(cards)}" else ""

        fun load(s: String?): Baccarat? = runCatching {
            val f = s!!.split('|')
            Baccarat(Rules(f[0].toInt(), f[1].toInt()), f[2].toInt()).apply {
                f[3].split(',').forEachIndexed { n, v -> bets[n] = v.toInt() }
                f[4].split(',').forEachIndexed { n, v -> stake[n] = v.toInt() }
                phase = Phase.valueOf(f[5]); dealt = Dealt.valueOf(f[6]); change = f[7].toInt(); shuffled = f[8].toBoolean()
                f[9].forEach { c -> history += Side.entries.first { it.name[0] == c } }
                f[10].split(';').forEachIndexed { n, g -> val v = g.split(',').map { it.toInt() }; guests[n].on = Side.entries[v[0]]; guests[n].bet = v[1]; guests[n].net = v[2] }
                lost = f[11].takeIf { it.isNotEmpty() }?.toBoolean()
                val piles = Piles.read(f[12])
                shoe += piles[0]; player += piles[1]; banker += piles[2]
                check(rules.decks in 1..8 && money >= 0 && bets.all { it in 0..MOST })
                check(if (phase == Phase.BET) player.isEmpty() && banker.isEmpty() else player.size in 2..3 && banker.size in 2..3)
            }
        }.getOrNull()
    }
}
