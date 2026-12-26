package io.github.ejl191.mines

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.max
import kotlin.math.min

/** Black Jack against the dealer, with advice from basic strategy and card counting for those who want it. */
class BlackJackActivity : CardActivity(R.string.black_jack, "blackjack", false), BlackJackStage.Host {
    override lateinit var game: BlackJack
    override lateinit var table: BlackJackStage
    override val footRows = 2
    private lateinit var money: TextView
    private lateinit var stake: TextView
    private lateinit var less: TextView
    private lateinit var more: TextView
    internal lateinit var deal: TextView
    private lateinit var plays: Map<Play, TextView>

    private val house get() = House(p.getInt("decks", 6), p.getBoolean("soft17", false), p.getBoolean("splitDouble", true))
    /** 0 no advice, 1 basic strategy, 2 the count as well. */
    override val help get() = p.getInt("help", 1)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        game = BlackJack.load(p.getString("game", null)) ?: BlackJack(house)
        table = BlackJackStage(k, look, this).apply { contentDescription = "Card table" }
        money = k.text("", 18f)
        stake = k.text("", 18f).apply { gravity = Gravity.CENTER }
        less = k.button("\u2212", 22f, "Bet less") { bet(-10) }
        more = k.button("+", 22f, "Bet more") { bet(10) }
        fun share(w: Float = 1f) = LinearLayout.LayoutParams(0, MATCH, w).apply { leftMargin = k.dp(3); rightMargin = k.dp(3) }
        val top = k.row().apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(money, share(1.1f)); addView(less, k.dp(50), MATCH); addView(stake, share()); addView(more, k.dp(50), MATCH)
        }
        deal = k.button("Deal", 18f) { deal() }
        plays = Play.entries.associateWith { a -> k.button(a.label, 16f) { choose(a) } }
        val low = k.row().apply { addView(deal, share()); plays.values.forEach { addView(it, share()) } }
        for (r in listOf(top, low)) foot.addView(r, LinearLayout.LayoutParams(MATCH, MATCH, 1f).apply { setMargins(0, k.dp(2), 0, k.dp(2)) })
        foot.setPadding(k.dp(4), k.dp(2), k.dp(4), k.dp(2))
        open(table, Bar("Game", gameMenu), Bar("Advice", adviceMenu), Bar("Phone", listOf(Item("Statistics...") { showStatistics() }, null, bigPrint, Item("Card back...") { showDeck() })), Bar("Help", helpMenu))
        refresh()
    }
    override fun save() = put { putString("game", game.save()) }

    /* ---------- Playing. The buttons wait for the cards to land. ---------- */

    private val settle = Runnable { refresh(); if (free) landed() }
    override fun syncClock() { later.removeCallbacks(settle); if (free) later.postDelayed(settle, max(50, table.restsAt - android.os.SystemClock.uptimeMillis() + 20)) }
    /** The player did something, which may have ended the round. */
    private fun played() {
        if (game.phase == BlackJack.Phase.PAID) put {
            fun count(vararg r: BlackJack.Result) = game.hands.count { it.result in r }
            add("hands", n = game.hands.size)
            add("wins", n = count(BlackJack.Result.WIN, BlackJack.Result.BLACKJACK))
            add("losses", n = count(BlackJack.Result.LOSE, BlackJack.Result.BUST))
            add("draws", n = count(BlackJack.Result.PUSH))
            add("naturals", n = count(BlackJack.Result.BLACKJACK))
            most("round", n = game.change); most("money", n = game.money)
            if (game.money >= LIMIT) add("shown") else if (game.money < BlackJack.MIN_BET) add("broke")
        }
        moved()
    }
    private fun showStatistics() = showStatistics(listOf(
        line("Hands played", "hands"), wins, losses, line("Pushes", "draws"), rate, line("Black jacks", "naturals"),
        lineIfAny("Best round", "round") { "+\$$it" }, lineIfAny("Most money", "money") { "\$$it" },
        line("Times you reached \$$LIMIT", "shown"), line("Times you went broke", "broke"),
    ), note = null)
    private fun moved() { table.arrange(220); refresh(); save(); syncClock() }

    private fun bet(by: Int) { game.bet += by; if (game.bet > game.money) game.bet = max(BlackJack.MIN_BET, game.money); refresh(); save() }
    private fun deal() {
        if (!game.canDeal()) return
        table.clear()
        game.deal()
        played()
    }
    private fun choose(a: Play) {
        if (table.moving || !game.can(a)) return
        val best = game.advice()
        if (help == 0 || a == best) { game.act(a); played(); return }
        // Going back does neither.
        var then: Play? = null
        show("A word of advice", words(reason(best)), k.button("Take it") {} to { then = best; true }, k.button("${a.label} anyway") {} to { then = a; true },
            closed = { then?.let { game.act(it); played() } })
    }
    private fun reason(best: Play): String {
        val h = game.hand
        val shows = BlackJack.value(game.dealer[0]).let { if (it == 11) "an ace" else if (it == 8) "an 8" else "a $it" }
        val have = if (h.cards.size == 2 && best == Play.SPLIT) "a pair" else if (h.soft) "a soft ${h.total}" else "${h.total}"
        return "You have $have and the dealer shows $shows. Basic strategy says ${best.label.lowercase()}."
    }

    /** The cards have landed: offer insurance, or see whether the player is finished. */
    private fun landed() {
        if (table.moving) { syncClock(); return }
        if (game.phase == BlackJack.Phase.INSURE) {
            ask("Insurance", "The dealer shows an ace. Bet \$${game.bet / 2} that the hidden card makes a black jack? It pays 2 to 1." + if (help > 0) "\n\nBasic strategy never takes insurance." else "",
                onNo = { game.insure(false); played() }) { game.insure(true); played() }
        } else if (game.phase == BlackJack.Phase.PAID) {
            if (game.money < BlackJack.MIN_BET) shown("You are out of money, and the pit boss shows you to the door.")
            else if (game.money >= LIMIT) shown("You have \$${game.money}. The pit boss has seen enough, and asks you to take your winnings elsewhere. Well played!")
        }
    }
    private fun shown(text: String) = tell("The pit boss", text) { newGame() }
    private fun newGame() { game = BlackJack(house); table.clear(); moved() }

    private fun refresh() {
        val still = !table.moving
        val betting = game.phase == BlackJack.Phase.BET || game.phase == BlackJack.Phase.PAID
        if (betting && still && game.bet > game.money && game.money >= BlackJack.MIN_BET) game.bet = game.money
        // Winnings are not shown until the cards that won them have landed.
        val won = if (still || game.phase != BlackJack.Phase.PAID) 0 else game.hands.sumOf(::paid) + if (BlackJack.total(game.dealer) == 21 && game.dealer.size == 2) game.insurance * 3 else 0
        money.text = "\$${game.money - won}"
        stake.text = "Bet \$${game.bet}"
        val open = betting && still
        less.isEnabled = open && game.bet > BlackJack.MIN_BET
        more.isEnabled = open && game.bet < min(BlackJack.MAX_BET, game.money)
        deal.visibility = if (betting) View.VISIBLE else View.GONE
        deal.isEnabled = open && game.canDeal()
        for ((a, b) in plays) { b.visibility = if (betting) View.GONE else View.VISIBLE; b.isEnabled = still && game.can(a) }
        table.invalidate()
    }
    private fun paid(h: BlackJack.Hand) = when (h.result) {
        BlackJack.Result.WIN -> 2 * h.bet; BlackJack.Result.PUSH -> h.bet; BlackJack.Result.BLACKJACK -> h.bet * 5 / 2; else -> 0
    }

    /* ---------- Menus ---------- */

    private fun showRules() {
        var decks = house.decks; var hit = house.hitSoft17; var das = house.doubleAfterSplit
        val body = k.column(
            pick("Decks in the shoe", listOf("One" to 1, "Two" to 2, "Four" to 4, "Six" to 6, "Eight" to 8), decks) { decks = it },
            check("Dealer hits soft 17", hit) { hit = it }, check("Double after splitting", das) { das = it },
        )
        show("Casino rules", body, ok {
            val now = House(decks, hit, das)
            if (now != game.house) {
                put { putInt("decks", decks); putBoolean("soft17", hit); putBoolean("splitDouble", das) }
                // Keep the money, less any bet still on the table.
                game = BlackJack(now, max(game.money, BlackJack.MIN_BET)).apply { bet = game.bet }
                table.clear(); moved()
            }
        }, cancel())
    }
    private fun level(name: String, n: Int) = Item(name, { help == n }) { put { putInt("help", n) }; refresh() }
    private val gameMenu = listOf(
        Item("New Game") { ask("Black Jack", "Start again with \$${BlackJack.STAKE}?") { newGame() } }, null,
        Item("Casino rules...") { showRules() }, null, Item("Exit") { finish() },
    )
    private val adviceMenu = listOf(
        level("None", 0), level("Basic strategy", 1), level("Basic strategy and counting", 2), null,
        Item("What should I do?", can = { game.phase == BlackJack.Phase.PLAY && !table.moving }) { tell("A word of advice", reason(game.advice())) },
    )
    private val helpMenu = listOf(
        Item("How to play") {
            guide("Get closer to 21 than the dealer without going over. Picture cards count 10, and an ace 1 or 11.",
                "Hit" to "Take another card.", "Stand" to "Take no more.",
                "Double" to "Double your bet for exactly one more card.",
                "Split" to "Make a pair into two hands, with a bet on each.",
                "Black jack" to "An ace and a ten to begin with pays 3 to 2.",
                end = "The dealer draws to 16 and stands on 17. Bet \$${BlackJack.MIN_BET} to \$${BlackJack.MAX_BET} a hand. Reach \$$LIMIT and the pit boss will want a word.")
        },
        Item("How to count cards") {
            guide("Add 1 for every 2, 3, 4, 5 or 6 you see and take off 1 for every ten, picture or ace. The rest are 0.",
                "True count" to "Divide by the number of decks still to come. The higher it is, the more tens and aces are left, which is good for you.",
                "Betting" to "Bet the least when the true count is 1 or lower, and more as it rises.")
        }, null,
        Item("About Black Jack...") { about("Black Jack", Program.BLACK_JACK, "A phone-sized tribute to the black jack game in the Windows Entertainment Pack. No real money is involved. Unofficial, and not connected with Microsoft.") },
    )

    private companion object { const val LIMIT = 10_000 }
}

/** The dealer's cards above, the player's below, and the shoe at the top right. */
@SuppressLint("ViewConstructor")
class BlackJackStage(k: Kit, look: Look, private val host: Host) : Stage(k, look) {
    interface Host { val game: BlackJack; val help: Int }
    private val game get() = host.game
    private val m get() = k.dp(10).toFloat()
    override fun cardWidth(w: Int, h: Int) = min(w * .24f, h * .34f * 71 / 96).coerceAtMost(k.dp(130).toFloat()).toInt()

    /** Sweep the last round away. */
    fun clear() { gone = true; arrange(0); gone = false }
    private var gone = false

    private val shoeX get() = width - m - art.w
    private val dealerY get() = m
    private val playerY get() = height - art.h - k.dp(if (width > height) 26 else 44).toFloat()
    private fun handX(n: Int): Float = width * (n + .5f) / game.hands.size
    private fun step(n: Int, room: Float) = min(art.w * .42f, max(0f, room - art.w) / max(1, n - 1))

    override fun lay(): List<Spot> = buildList {
        if (gone) return@buildList
        val g = game
        // New cards leave the shoe one after another.
        var late = 0L
        val order = if (g.hands.size == 1 && g.dealer.none(::known) && g.hands[0].cards.none(::known)) listOf(g.hands[0].cards[0], g.dealer[0], g.hands[0].cards[1], g.dealer[1]) else emptyList()
        fun wait(c: Card): Long = if (known(c)) 0 else if (c in order) order.indexOf(c) * GAP else { late += GAP; late + max(0, order.size - 1) * GAP }
        fun spot(c: Card, x: Float, y: Float, pile: Int, n: Int) = Spot(c, x, y, pile, n, wait(c), shoeX, dealerY)
        g.hands.forEachIndexed { i, h ->
            val room = width / g.hands.size - m
            val s = step(h.cards.size, room)
            val x = handX(i) - (art.w + s * (h.cards.size - 1)) / 2
            h.cards.forEachIndexed { n, c -> add(spot(c, x + n * s, playerY, i + 1, n)) }
        }
        val room = shoeX - 2 * m
        val s = step(g.dealer.size, room)
        val x = max(m, (width - art.w - s * (g.dealer.size - 1)) / 2 - art.w * .3f)
        g.dealer.forEachIndexed { n, c -> add(spot(c, x + n * s, dealerY, 0, n)) }
    }

    override fun under(c: Canvas) {
        for (n in 2 downTo 0) c.drawBitmap(art.back(), shoeX + n * k.line * 2, dealerY - n * k.line * 2, null)
        // On a phone lying down there is no room between the hands, but there is beside the dealer.
        val side = width > height
        val mid = if (side) dealerY + art.h * .4f else (dealerY + art.h + playerY) / 2
        val at = if (side) (width - art.w * 2.6f) / 4 else width / 2f
        val gold = 0xFFC0C000.toInt()
        c.words("BLACK JACK PAYS 3 TO 2", at, mid - k.dp(10), 17f, colour = gold)
        c.words(if (game.house.hitSoft17) "Dealer hits soft 17" else "Dealer stands on all 17s", at, mid + k.dp(10), 14f, colour = gold)
        if (host.help == 2) c.words("Count ${signed(game.count)}, true ${signed(game.trueCount)}" + if (moving) "" else if (game.trueCount >= 2) ": bet more" else ": bet low", at, mid + k.dp(32), 14f)
        else if (game.shuffled) c.words("New shoe", at, mid + k.dp(32), 14f)
    }
    private fun signed(n: Int) = if (n > 0) "+$n" else "$n"

    override fun over(c: Canvas) {
        val g = game
        if (g.hands.isEmpty() || moving) return
        val under = dealerY + art.h + k.dp(18)
        if (!g.hidden) c.words("${BlackJack.total(g.dealer)}" + if (BlackJack.total(g.dealer) > 21) "  Bust" else "", width / 2f - art.w * .3f, under, 17f)
        g.hands.forEachIndexed { i, h ->
            val x = handX(i)
            val now = g.phase == BlackJack.Phase.PLAY && i == g.at
            val total = (if (h.soft && h.total < 21 && !h.done) "Soft " else "") + h.total
            c.words((if (now && g.hands.size > 1) "\u25BC " else "") + total, x, playerY - k.dp(8), 17f, colour = if (now) 0xFFFFFF00.toInt() else -1)
            val result = when (h.result) {
                BlackJack.Result.WIN -> "Win \$${h.bet}"; BlackJack.Result.BLACKJACK -> "Black jack! \$${h.bet * 3 / 2}"
                BlackJack.Result.PUSH -> "Push"; BlackJack.Result.BUST -> "Bust"; BlackJack.Result.LOSE -> "Lose"; null -> "\$${h.bet}"
            }
            c.words(result, x, playerY + art.h + k.dp(if (width > height) 18 else 22), if (g.hands.size > 2) 14f else 17f, Paint.Align.CENTER)
        }
        if (g.insurance > 0) c.words(if (g.phase != BlackJack.Phase.PAID) "Insured for \$${g.insurance}" else if (BlackJack.total(g.dealer) == 21 && g.dealer.size == 2) "Insurance pays \$${g.insurance * 2}" else "Insurance lost", m, under, 14f, Paint.Align.LEFT)
    }

    private companion object { const val GAP = 220L }
}
