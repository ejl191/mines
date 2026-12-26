package io.github.ejl191.mines

import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import io.github.ejl191.mines.Baccarat.Side
import kotlin.math.max

/** Baccarat, with three others at the table who are played by the phone. */
class BaccaratActivity : CardActivity(R.string.baccarat, "baccarat", false), BaccaratHost {
    override lateinit var game: Baccarat
    override lateinit var table: BaccaratStage
    override val footRows = 2
    internal lateinit var desk: BaccaratDesk
    private lateinit var money: TextView
    private lateinit var stake: TextView
    private lateinit var clear: TextView
    internal lateinit var deal: TextView
    private lateinit var chips: Map<Int, TextView>
    /** Something to say at once instead of the usual tip. */
    private var note: String? = null

    private val rules get() = Baccarat.Rules(p.getInt("decks", 8), p.getInt("tie", 8))
    private val chip get() = p.getInt("chip", 100)
    private val tips get() = p.getBoolean("tips", true)
    private val pace get() = p.getInt("pace", 1)
    private fun ms(n: Int) = (n * floatArrayOf(1.7f, 1f, .45f)[pace]).toLong()
    override val company get() = p.getBoolean("company", true)
    override val gap get() = ms(320)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        game = Baccarat.load(p.getString("game", null)) ?: Baccarat(rules)
        table = BaccaratStage(k, look, this)
        desk = BaccaratDesk(k, table, this)
        table.setOnClickListener { if (game.phase == Baccarat.Phase.PLAY) step() }
        money = k.text("", 18f)
        stake = k.text("", 18f).apply { gravity = Gravity.CENTER }
        clear = k.button("Clear") { game.clear(); note = null; moved() }
        deal = k.button("Deal", 18f) { if (game.phase == Baccarat.Phase.PLAY) step() else deal() }
        chips = listOf(20, 100, 500).associateWith { n -> k.button("$$n", 16f, "Bet $$n at a time") { put { putInt("chip", n) }; note = null; refresh() } }
        fun share(w: Float = 1f) = LinearLayout.LayoutParams(0, MATCH, w).apply { leftMargin = k.dp(3); rightMargin = k.dp(3) }
        val top = k.row().apply { gravity = Gravity.CENTER_VERTICAL; addView(money, share(1.1f)); addView(stake, share(1.2f)); addView(clear, share(.9f)) }
        val low = k.row().apply { chips.values.forEach { addView(it, share(.8f)) }; addView(deal, share(1.4f)) }
        for (r in listOf(top, low)) foot.addView(r, LinearLayout.LayoutParams(MATCH, MATCH, 1f).apply { setMargins(0, k.dp(2), 0, k.dp(2)) })
        foot.setPadding(k.dp(4), k.dp(2), k.dp(4), k.dp(2))
        open(desk, Bar("Game", gameMenu), Bar("Phone", phoneMenu), Bar("Help", helpMenu))
        refresh()
        if (!p.contains("taught")) later.post { put { putBoolean("taught", true) }; showLessons() }
    }
    override fun save() = put { putString("game", game.save()) }

    /* ---------- A round goes on by itself, with time to read, unless the person hurries it ---------- */

    private val next = Runnable { if (free && game.phase == Baccarat.Phase.PLAY) step() }
    private val landed = Runnable { refresh(); if (free) settled() }
    override fun syncClock() {
        later.removeCallbacks(next); later.removeCallbacks(landed)
        if (!free) return
        val rest = max(0, table.restsAt - SystemClock.uptimeMillis()) + 20
        later.postDelayed(landed, rest)
        if (game.phase == Baccarat.Phase.PLAY) later.postDelayed(next, rest + ms(if (tips) 3200 else 1100))
    }
    private fun moved() { table.arrange(ms(240)); refresh(); save(); syncClock() }

    private fun deal() {
        if (!game.canDeal()) return
        note = null
        table.clear()
        game.deal()
        moved()
    }
    /** The next thing that the rules say: a third card, or paying out. */
    private fun step() {
        note = null
        if (table.moving) { table.arrange(0); refresh(); syncClock(); return }
        game.go()
        if (game.phase == Baccarat.Phase.PAID) put {
            add("rounds"); add("${game.winner!!.name.lowercase()}Won")
            add(if (game.change > 0) "wins" else if (game.change < 0) "losses" else "draws")
            most("round", n = game.change); most("money", n = game.money)
            if (game.money >= GOAL) add("goal") else if (game.money < Baccarat.LEAST) add("broke")
        }
        moved()
    }
    override fun touched(side: Side) {
        if (game.phase == Baccarat.Phase.PLAY) { if (table.moving) return; note = "The cards are out, so bets have to wait until this round is over."; refresh(); return }
        if (!game.canPut(side, chip)) {
            note = if (game.total + chip > game.money) "You don't have another $$chip to bet. Choose a smaller chip, or press Clear to change your bets." else "The most you may bet in one box is $${Baccarat.MOST}."
            if (!tips) bar.flash()
            refresh(); return
        }
        note = null
        game.put(side, chip)
        moved()
    }
    /** Everything lies still: see whether the game is over. */
    private fun settled() {
        if (table.moving || game.phase != Baccarat.Phase.PAID) return
        if (game.money < Baccarat.LEAST) over("Out of money", "You have ${if (game.money == 0) "no money" else "only $${game.money}"} left, and the smallest bet is $${Baccarat.LEAST}. Start again with $${Baccarat.STAKE}!")
        else if (game.money >= GOAL) over("You win!", "You have $${game.money}! You reached $$GOAL, and the casino would rather not lose any more tonight. Well played!")
    }
    private fun over(title: String, text: String) = later.postDelayed({ if (free && game.phase == Baccarat.Phase.PAID && (game.money < Baccarat.LEAST || game.money >= GOAL)) tell(title, text) { newGame() } }, ms(1500)).let { }
    private fun newGame() { game = Baccarat(rules); note = null; table.clear(); moved() }

    private fun refresh() {
        val g = game; val still = !table.moving; val playing = g.phase == Baccarat.Phase.PLAY
        money.text = "$${g.money}"
        stake.text = "Bet $${if (playing) g.stake.sum() else g.total}"
        clear.isEnabled = !playing && g.total > 0
        for ((n, b) in chips) { b.isSelected = n == chip; b.background = if (n == chip) k.sunken(2, android.graphics.Color.WHITE) else k.raised(); b.isEnabled = !playing }
        deal.text = if (playing) "Next" else "Deal"
        deal.isEnabled = playing || g.canDeal()
        desk.strip.tip = if (tips) note ?: BaccaratTips.of(g, !still) else null
        table.contentDescription = if (g.player.isEmpty()) "Card table" else listOf("Player" to g.player, "Banker" to g.banker).joinToString(" ") { (name, hand) -> "$name: ${hand.joinToString(", ") { it.spoken }}. ${Baccarat.total(hand)}." }
        desk.refresh()
    }

    /* ---------- Menus ---------- */

    private fun showStatistics() = showStatistics(listOf(
        line("Rounds played", "rounds"), line("You won", "wins"), line("You lost", "losses"), line("Even", "draws"),
        line("Banker won", "bankerWon"), line("Player won", "playerWon"), line("Ties", "tieWon"),
        lineIfAny("Best round", "round") { BaccaratStage.money(it) }, lineIfAny("Most money", "money") { "$$it" },
        line("Times you reached $$GOAL", "goal"), line("Times you ran out", "broke"),
    ), note = null)
    private fun showRules() {
        var decks = rules.decks; var tie = rules.tie
        val body = k.column(
            pick("Packs of cards shuffled together", listOf("Six" to 6, "Eight" to 8), decks) { decks = it },
            pick("A tie pays, for every $1", listOf("$8" to 8, "$9" to 9), tie) { tie = it },
        )
        show("Table rules", body, ok {
            val now = Baccarat.Rules(decks, tie)
            if (now != game.rules) {
                put { putInt("decks", decks); putInt("tie", tie) }
                // Keep the money, with any bet that is still on the table.
                val has = game.money + if (game.phase == Baccarat.Phase.PLAY) game.stake.sum() else 0
                game = Baccarat(now, has); note = null
                table.clear(); moved()
            }
        }, cancel())
    }
    private fun showPace() { var n = pace; show("Speed", k.column(pick("How fast the cards are dealt", listOf("Slow" to 0, "Normal" to 1, "Fast" to 2), n) { n = it }), ok { put { putInt("pace", n) } }, cancel()) }
    private fun showLessons() = showLessons { wide, back -> BaccaratLessons(k, wide, back, game.rules) }
    private fun showWords() = guide("The words you will meet in this game.",
        "Bet" to "Money that you put on a guess before the cards are dealt.",
        "Round" to "One deal of the cards, from the bets to the winner.",
        "Hand" to "The two or three cards that belong together.",
        "Player" to "The name of the hand on the left. It is not you.",
        "Banker" to "The name of the hand on the right. It is not the casino.",
        "Tie" to "Both hands end with the same number.",
        "Picture cards" to "The jack, queen and king. They are worth nothing here, and so is a 10.",
        "Natural" to "An 8 or 9 from the first two cards. It ends the round at once.",
        "Third card" to "One more card, when the rules say so. Nobody chooses it.",
        "Commission" to "The \$5 that the casino keeps of every \$100 you win on Banker.",
        "Chip" to "What casinos use for money. Here they are worth \$20, \$100 or \$500.",
        "Dealer" to "Whoever gives out the cards. Here it is the phone.",
        "Pack" to "The 52 cards of an ordinary set. ${game.rules.decks} packs are shuffled together, so the same card can come twice.",
        title = "What the words mean")
    private fun showThird() = guide("The rules decide who gets a third card. You never have to know this to play. An 8 or 9 from two cards ends the round, and then nobody gets one.",
        "Player" to "Gets a card with 0 to 5, and stops with 6 or 7.",
        "Banker" to "If Player stopped, it does the same: a card with 0 to 5, and none with 6 or 7. If Player got a third card, it depends on what that card was:",
        "Has 0, 1 or 2" to "Always gets a card.",
        "Has 3" to "Gets a card, unless Player's was an 8.",
        "Has 4" to "Gets a card if Player's was 2 to 7.",
        "Has 5" to "Gets a card if Player's was 4 to 7.",
        "Has 6" to "Gets a card if Player's was a 6 or 7.",
        "Has 7" to "Always stops.", title = "Third card rules")
    private fun showButtons() = guide("What there is to touch.",
        "Boxes" to "Touch Player, Banker or Tie to put a chip there. Touch again to add more, up to \$${Baccarat.MOST} in each.",
        "\$20 \$100 \$500" to "Chooses how much each touch bets.",
        "Clear" to "Takes all of your bets back.",
        "Deal" to "Starts the round. Your bets stay for the next one until you change them.",
        "Next" to "Goes on at once while the cards are being dealt. Touching the cards does the same.",
        "Game menu" to "New game starts again with \$${Baccarat.STAKE}. Table rules changes how many packs there are, and what a tie pays.",
        "Phone menu" to "Statistics, speed, large print cards, and whether the others are at the table.",
        "Others" to game.guests.joinToString(". ") { "${it.name} ${it.way}" } + ". None of these ways beats the casino for long.",
        "Tips" to "The yellow strip. Turn it on or off in the Help menu. A small phone lying on its side has no room for it.", title = "Buttons and menus")

    private val gameMenu = listOf(
        Item("New Game") { ask("Baccarat", "Start again with $${Baccarat.STAKE}?") { newGame() } }, null,
        Item("Table rules...") { showRules() }, null, Item("Exit") { finish() },
    )
    private val phoneMenu = listOf(
        Item("Statistics...") { showStatistics() }, null, Item("Speed...") { showPace() }, bigPrint,
        Item("Others at the table", { company }) { put { putBoolean("company", !company) }; later.post { refresh() } },
    )
    private val helpMenu = listOf(
        Item("How to play") { showLessons() }, Item("What the words mean") { showWords() }, Item("Buttons and menus") { showButtons() }, Item("Third card rules") { showThird() }, null,
        Item("Tips while playing", { tips }) { put { putBoolean("tips", !tips) }; later.post { refresh() } }, null,
        Item("About Baccarat...") { about("Baccarat", Program.BACCARAT, "The casino game in the style of Windows 3.1, made for this phone. The cards are shuffled fairly, and no real money is involved.") },
    )

    private companion object { const val GOAL = 10_000 }
}
