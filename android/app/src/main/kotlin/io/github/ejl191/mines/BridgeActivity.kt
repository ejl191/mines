package io.github.ejl191.mines

import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.max
import kotlin.math.min

/** Bridge, with the phone as partner and as both opponents. */
class BridgeActivity : CardActivity(R.string.bridge, "bridge", false), BridgeHost {
    override lateinit var game: Bridge
    override lateinit var table: BridgeStage
    internal lateinit var panel: BidPanel
    internal lateinit var desk: BridgeDesk
    private lateinit var undo: TextView
    private lateinit var hint: TextView
    private lateinit var status: TextView
    private val mind by lazy { BridgeMind((Runtime.getRuntime().availableProcessors() - 1).coerceIn(1, 3)) }
    /** Working out a card, a hint or a claim, away from the screen. */
    private var thinking = false
    private var note: String? = null

    private val pace get() = p.getInt("pace", 1)
    private fun ms(n: Int) = (n * floatArrayOf(1.7f, 1f, .45f)[pace]).toLong()
    private val skill get() = BridgeMind.Skill.entries[p.getInt("skill", 0).coerceIn(0, 2)]
    /** Partner plays the contracts it wins itself, instead of leaving them to the person. */
    private val partnerPlays get() = p.getBoolean("partner", false)
    /** Whether the strip of tips is wanted. */
    private val tips get() = p.getBoolean("tips", true)
    private val watching get() = partnerPlays && game.contract?.declarer == 2

    override fun open(p: Int) = p == 0 || game.phase != Bridge.Phase.BID && game.played.isNotEmpty() && (p == game.dummy || p == 2 && game.contract!!.side == 0 && !watching)
    override fun mine(p: Int) = !watching && (p == 0 || p == 2 && game.contract?.side == 0)
    override fun seat(p: Int): String {
        val now = game.phase == Bridge.Phase.PLAY && game.turn == p && game.trick.size < 4 && mine(p) && !table.sweeping
        return if (!now) AuctionGrid.NAMES[p] else if (p == 2) "Play from partner's hand" else if (game.contract!!.side == 0) "Play from your hand" else "Your turn"
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        game = Bridge.load(p.getString("game", null)) ?: Bridge(kind)
        table = BridgeStage(k, look, this).apply { contentDescription = "Card table" }
        panel = BidPanel(k, this)
        undo = footButton("Undo") { undo() }
        hint = footButton("Hint") { hint() }
        status = footText().apply { maxLines = 2; textSize = if (resources.configuration.smallestScreenWidthDp < 360) 12.5f else 14.5f; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        desk = BridgeDesk(k, table, panel)
        open(desk, Bar("Game", gameMenu), Bar("Skill", skillMenu), Bar("Phone", phoneMenu), Bar("Help", helpMenu))
        refresh()
        if (!p.contains("taught")) later.post { put { putBoolean("taught", true) }; showLessons() }
    }
    override fun save() = put { putString("game", game.save()) }
    private val kind get() = if (p.getBoolean("four", false)) Bridge.Kind.FOUR else Bridge.Kind.RUBBER

    /* ---------- The game goes on by itself until the person has something to decide ---------- */

    private val next = Runnable { step() }
    override fun syncClock() { later.removeCallbacks(next); if (free) later.postDelayed(next, 200) }
    private fun wait(n: Int) { later.removeCallbacks(next); if (free) later.postDelayed(next, ms(n)) }

    private fun step() {
        if (!free || thinking) return
        val g = game
        when (g.phase) {
            Bridge.Phase.BID -> if (g.bidder == 0) refresh() else called(Talk.of(g.dealer, g.calls).choose(Holding(g.hands[g.bidder])).call)
            Bridge.Phase.PLAY -> when {
                table.sweeping -> finishTrick()
                g.trick.size == 4 -> { table.sweep(ms(260)); wait(300) }
                // The last card plays itself.
                g.hands[g.turn].size == 1 -> played(g.hands[g.turn][0])
                mine(g.turn) -> refresh()
                else -> think()
            }
            else -> showResult()
        }
    }
    private fun think() {
        val g = game; val at = g.save(); val began = SystemClock.uptimeMillis()
        val level = if (g.turn and 1 == 0) BridgeMind.Skill.EXPERT else skill
        thinking = true
        refresh()
        aside({ mind.choose(Bridge.load(at)!!, level, 900) }) { card ->
            thinking = false
            // Never so quick that nobody can follow.
            val rest = ms(420) - (SystemClock.uptimeMillis() - began)
            val c = card.getOrNull() ?: g.legal(g.turn)[0]
            if (game !== g || g.save() != at || !free) { refresh(); syncClock() }
            else if (rest > 20) later.postDelayed({ if (game === g && g.save() == at && free) played(c) else syncClock() }, rest) else played(c)
        }
    }
    private fun played(c: Card) {
        note = null
        table.marked = emptySet()
        game.play(c)
        table.arrange(ms(200))
        refresh(); save()
        // Time to read who won, while there are tips to read.
        wait(if (game.trick.size == 4) (if (tips) 1900 else 950) else 260)
    }
    private fun finishTrick() {
        table.sweeping = false
        game.take()
        if (game.phase != Bridge.Phase.PLAY) finished()
        table.arrange(ms(200))
        refresh(); save()
        wait(250)
    }
    private fun called(c: Int) {
        note = null
        game.call(c)
        if (game.phase != Bridge.Phase.BID && game.phase != Bridge.Phase.PLAY) finished()
        table.arrange(ms(200))
        refresh(); save()
        wait(if (game.phase == Bridge.Phase.BID) 520 else 1100)
    }
    override fun call(c: Int) { if (game.phase == Bridge.Phase.BID && game.bidder == 0 && game.allowed(c)) called(c) }

    /** A card that the person may play was tapped, or one that they may not. */
    override fun chose(c: Card) {
        val g = game
        if (thinking || table.sweeping || g.phase != Bridge.Phase.PLAY || g.trick.size == 4 || !mine(g.turn)) return
        if (c.faceUp in g.legal(g.turn)) played(c.faceUp)
        else { note = "You must follow suit:\nplay a ${g.trick[0].suit.name.lowercase().dropLast(1)}."; refresh() }
    }

    /** Count the deal that has just ended, and the game if it ended too. */
    private fun finished() {
        val r = game.results.last(); val s = game.sheet
        put {
            val kind = game.kind.name
            add("deals", kind)
            r.contract?.let { k ->
                val whose = if (k.side == 0) "ours" else "theirs"
                add(whose, kind); if (r.made) add("$whose.made", kind)
                if (k.side == 0 && k.level >= 6 && r.made) add("slams", kind)
            }
        }
        if (game.phase == Bridge.Phase.OVER) {
            val by = s.total[0] - s.total[1]
            if (by == 0) put { add("draws", game.kind.name) } else record(by > 0, game.kind.name) { if (by > 0) most("best", game.kind.name, by) }
        }
    }

    private fun undo() {
        if (thinking || !game.undo(::mine)) return
        note = null; table.sweeping = false; table.marked = emptySet(); panel.clear()
        table.arrange(ms(200)); refresh(); save(); syncClock()
    }
    private fun hint() {
        val g = game
        if (thinking) return
        if (g.phase == Bridge.Phase.BID) { if (g.bidder == 0) panel.suggest(); return }
        if (g.phase != Bridge.Phase.PLAY || g.trick.size == 4 || !mine(g.turn)) return
        val at = g.save()
        note = null; thinking = true; refresh(); status.text = "Thinking..."
        aside({ mind.choose(Bridge.load(at)!!, BridgeMind.Skill.EXPERT, 1800) }) { card ->
            thinking = false
            if (game === g && g.save() == at) card.getOrNull()?.let { table.marked = setOf(it.id) }
            refresh(); syncClock()
        }
    }
    /** Whoever plays the hand may take the rest at once if nothing the others do could stop it. */
    private fun claim() {
        val g = game; val at = g.save()
        thinking = true; refresh(); status.text = "Thinking..."
        aside({ mind.rest(Bridge.load(at)!!) }) { n ->
            thinking = false
            val left = 13 - g.won.sum()
            if (game !== g || g.save() != at) { refresh(); syncClock() }
            else if (n.getOrNull() == left) { g.claim(); finished(); table.arrange(ms(200)); refresh(); save(); syncClock() }
            else { refresh(); tell("Claim", if (n.getOrNull() == null) "It is too early to be sure of the rest of the tricks. Play a few more first." else "The other side can still take a trick, so the hand has to be played out.") }
        }
    }
    private val canClaim get() = !thinking && game.phase == Bridge.Phase.PLAY && game.contract?.side == 0 && !watching && game.trick.isEmpty() && game.played.isNotEmpty() && !table.sweeping

    private fun by(p: Int) = when (p) { 0 -> "by you"; 2 -> "by partner"; else -> "by ${AuctionGrid.NAMES[p]}" }
    private fun title(k: Contract) = "${k.level}${if (k.strain == Call.NT) "NT" else "${Call.SIGNS[k.strain]}"}${listOf("", " doubled", " redoubled")[k.doubled]} ${by(k.declarer)}"

    private fun refresh() {
        val g = game
        panel.visibility = if (g.phase == Bridge.Phase.BID) View.VISIBLE else View.GONE
        if (g.phase == Bridge.Phase.BID) panel.refresh()
        undo.isEnabled = !thinking && g.canUndo(::mine)
        val yours = g.phase == Bridge.Phase.BID && g.bidder == 0 || g.phase == Bridge.Phase.PLAY && g.trick.size < 4 && mine(g.turn)
        hint.isEnabled = !thinking && yours
        status.text = Sign.of(note ?: when {
            g.phase == Bridge.Phase.BID -> if (yours) "Your turn to bid" else "${AuctionGrid.NAMES[g.bidder]} to bid"
            g.phase == Bridge.Phase.PLAY -> title(g.contract!!).replace(" doubled", "x").replace(" redoubled", "xx") + "\n" + if (g.played.isEmpty()) (if (mine(g.turn)) "You play first" else "${AuctionGrid.NAMES[g.turn]} plays first") else g.contract!!.need.let { n -> if (g.contract!!.side == 0) "Tricks: we ${g.won[0]} of $n, they ${g.won[1]}" else "Tricks: we ${g.won[0]}, they ${g.won[1]} of $n" }
            else -> ""
        })
        desk.tip = if (tips) BridgeTips.of(g, ::mine).ifEmpty { desk.tip } else null
        table.invalidate()
    }

    /* ---------- Dialogs ---------- */

    private fun showResult() {
        val g = game; val r = g.results.last(); val k = r.contract; val s = g.sheet
        val over = g.phase == Bridge.Phase.OVER
        val name = if (k == null) "Passed out" else if (r.made) "Contract made" else "Contract not made"
        val said = buildString {
            if (k == null) append("Everyone passed, so nobody scores.")
            else {
                val n = s.each.last()
                append(title(k)).append(" needed ${k.need} tricks and won ${r.tricks}.\n")
                append(if (r.over < 0) "That is ${-r.over} short, so " else if (r.over == 0) "That is just enough, so " else "That is ${r.over} more than needed, so ")
                append(if (n >= 0) "we score $n." else "they score ${-n}.")
            }
            if (over) {
                val by = s.total[0] - s.total[1]
                val what = if (g.kind == Bridge.Kind.FOUR) "the four deals" else "the rubber"
                append("\n\n").append(if (by > 0) "You won $what by $by points!" else if (by < 0) "They won $what by ${-by} points." else "The four deals ended level.")
            }
        }
        val best = this.k.text("", 14f, scaled = true, bold = false).apply { setPadding(0, this@BridgeActivity.k.dp(8), 0, this@BridgeActivity.k.dp(4)); gravity = Gravity.CENTER }
        val body = this.k.column().apply { for (v in listOf(words("").apply { text = Sign.of(said) }, hands(g), best)) addView(v, MATCH, WRAP) }
        if (k == null) best.visibility = View.GONE else {
            best.text = "With best play by everyone: ..."
            val at = g.save()
            // A mind of its own, as the next deal may begin before it is done.
            aside({ BridgeMind().perfect(Bridge.load(at)!!) }) { n -> n.getOrNull().let { if (it == null) best.visibility = View.INVISIBLE else best.text = "With best play by everyone: $it trick${if (it == 1) "" else "s"}." } }
        }
        val score = this.k.button("Score") {} to { showScore(); false }
        val go = this.k.button(if (!over) "Next deal" else if (g.kind == Bridge.Kind.FOUR) "New game" else "New rubber") {} to { true }
        show(name, body, score, go, closed = { if (game === g && (g.phase == Bridge.Phase.DONE || g.phase == Bridge.Phase.OVER)) { if (over && g.kind != kind) game = Bridge(kind) else g.deal(); dealt() } })
    }
    private fun dealt() { note = null; table.sweeping = false; table.marked = emptySet(); panel.clear(); table.arrange(0); refresh(); save() }

    /** All four hands as they were dealt, laid out like the players. */
    private fun hands(g: Bridge): View {
        fun one(p: Int) = k.column(k.text(AuctionGrid.NAMES[p], 14f, scaled = true)).apply {
            for (s in Suit.entries.reversed()) addView(k.text("", 14f, scaled = true, bold = false).apply {
                val of = g.dealt[p].filter { it.suit == s }.sortedByDescending { it.high }
                text = Sign.of("${Call.SIGNS[s.ordinal]} ${of.joinToString("") { it.rankName }.ifEmpty { "-" }}")
                contentDescription = "${s.name.lowercase()}: ${of.joinToString(" ") { it.rankName }.ifEmpty { "none" }}"
                setPadding(0, k.dp(2), 0, 0)
            })
        }
        fun middle(p: Int) = k.row(View(this), one(p), View(this)).apply { for (n in 0..2) getChildAt(n).layoutParams = LinearLayout.LayoutParams(0, if (n == 1) WRAP else 0, if (n == 1) 1.1f else .8f) }
        return k.column(middle(2), k.row(one(1), one(3)).apply { for (n in 0..1) getChildAt(n).layoutParams = LinearLayout.LayoutParams(0, WRAP, if (n == 0) 1.35f else 1f) }, middle(0)).apply {
            background = k.sunken(1, 0xFFF4F4F4.toInt()); setPadding(k.dp(10), k.dp(8), k.dp(10), k.dp(8))
            for (n in 0..2) getChildAt(n).layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { if (n > 0) topMargin = k.dp(-8) }
        }
    }

    /** The score as it is written on paper: ours on the left, theirs on the right. */
    private fun showScore() {
        val s = game.sheet
        val body = k.column()
        fun cell(text: String, bold: Boolean, small: Boolean = false) = k.text("", if (small) 13f else 16f, scaled = true, bold = bold).apply { this.text = Sign.of(text); gravity = Gravity.CENTER; setPadding(k.dp(2), k.dp(4), k.dp(2), k.dp(4)) }
        fun line(cells: List<String>, bold: Boolean = false, small: Boolean = false, weights: List<Float> = cells.map { 1f }) = body.addView(k.row().apply {
            cells.forEachIndexed { n, c -> addView(cell(c, bold, small), LinearLayout.LayoutParams(0, WRAP, weights[n])) }
        }, MATCH, WRAP)
        fun rule(thick: Int = 1) = body.addView(View(this).apply { setBackgroundColor(if (thick > 1) 0xFF000000.toInt() else 0xFF909090.toInt()) }, LinearLayout.LayoutParams(MATCH, k.dp(thick)).apply { topMargin = k.dp(3); bottomMargin = k.dp(3) })
        if (game.kind == Bridge.Kind.FOUR) {
            val w = listOf(1.9f, 1f, 1f)
            line(listOf("Contract", "We", "They"), true, weights = w); rule(2)
            var n = 0
            for (r in game.results) r.contract?.let { c ->
                val pts = s.each[n++]
                line(listOf(title(c) + if (r.over == 0) " =" else if (r.over > 0) " +${r.over}" else " \u2212${-r.over}", if (pts > 0) "$pts" else "", if (pts < 0) "${-pts}" else ""), small = true, weights = w)
            }
            if (n == 0) line(listOf("No deals played yet", "", ""), small = true, weights = w)
            rule(2); line(listOf("Total", "${s.total[0]}", "${s.total[1]}"), true, weights = w)
        } else {
            line(listOf("We", "They"), true); rule()
            val high = max(s.above[0].size, s.above[1].size)
            // Written upwards from the line, as on paper.
            for (n in high - 1 downTo 0) line((0..1).map { side -> s.above[side].getOrNull(n)?.let { "${it.first}  ${it.second.replaceFirstChar { c -> c.lowercase() }}" } ?: "" }, small = true)
            if (high == 0) line(listOf("", ""), small = true)
            rule(3)
            for (game in s.below[0].indices) {
                if (game > 0) { if (s.over && game == s.below[0].lastIndex && s.below[0][game].isEmpty() && s.below[1][game].isEmpty()) break; rule() }
                val rows = max(s.below[0][game].size, s.below[1][game].size)
                for (n in 0 until max(1, rows)) line((0..1).map { side -> s.below[side][game].getOrNull(n)?.toString() ?: "" })
            }
            rule(2); line(s.total.map { "$it" }, true)
            if (!s.over) body.addView(k.text(listOf("Neither side has a game yet.", "We have a game, so we are vulnerable.", "They have a game, so they are vulnerable.", "One game each: the next one wins the rubber.")[(if (s.games[0] > 0) 1 else 0) + if (s.games[1] > 0) 2 else 0], 14f, scaled = true, bold = false).apply { setPadding(0, k.dp(8), 0, k.dp(6)); gravity = Gravity.CENTER }, MATCH, WRAP)
        }
        show("Score sheet", body, ok())
    }
    private fun showBidding() {
        val say = k.text("Touch a call to see what it said.", 15f, scaled = true, bold = false).apply { setPadding(0, k.dp(10), 0, 0); minHeight = k.dp(76); gravity = Gravity.TOP }
        val talk = BidPanel(k, this)
        val grid = AuctionGrid(k, 16f) { say.text = Sign.of(talk.meaning(it)) }.apply { fill(game) }
        show("The bidding", k.column().apply { addView(grid.head, MATCH, k.dp(26)); addView(grid.rows, MATCH, WRAP); addView(say, MATCH, WRAP) }, ok())
    }
    private fun showTrick() {
        val art = CardArt(k.dp(62), look.big, look.back, true)
        val body = k.row().apply {
            gravity = Gravity.CENTER
            game.before.forEachIndexed { n, c ->
                val who = AuctionGrid.NAMES[(game.beforeLed + n) and 3]
                addView(k.column(k.text(who, 13f).apply { gravity = Gravity.CENTER }, k.picture(art.of(c.faceUp))).apply { gravity = Gravity.CENTER; contentDescription = "$who: ${c.spoken}"; setPadding(k.dp(3), 0, k.dp(3), k.dp(10)) }, WRAP, WRAP)
            }
        }
        show("Last trick", body, ok())
    }
    private fun showStatistics() = showStatistics(listOf(
        wins, losses, rate, lineIfAny("Best winning margin", "best"), line("Deals played", "deals"),
        line("Contracts we bid", "ours"), Line("We made", "ours.made") { share(got("ours.made", it), got("ours", it)) }, line("Slams made", "slams"),
        line("Contracts they bid", "theirs"), Line("They made", "theirs.made") { share(got("theirs.made", it), got("theirs", it)) },
        line("Most wins in a row", "bestRun"), Line("Now", "run", "worstRun", "draws") { got("run", it).let { n -> if (n > 0) "$n won" else if (n < 0) "${-n} lost" else "0" } },
    ), listOf(Bridge.Kind.RUBBER.name to "Rubber", Bridge.Kind.FOUR.name to "Four deals"), "Only games played to the end count as won or lost.")
    private fun showSpeed() {
        var now = pace
        show("Speed", pick("How fast the others play", listOf("Slow" to 0, "Normal" to 1, "Fast" to 2), now) { now = it }, ok { put { putInt("pace", now) } }, cancel())
    }

    private fun begin(four: Boolean) {
        val go = { put { putBoolean("four", four) }; game = Bridge(kind); dealt(); syncClock() }
        if (game.results.isEmpty() && game.calls.isEmpty()) go() else ask("Bridge", "Give up this game and start another?") { go() }
    }
    private val gameMenu = listOf(
        Item("New rubber") { begin(false) },
        Item("New game of four deals") { begin(true) }, null,
        Item("Score sheet...") { showScore() },
        Item("The bidding...", can = { game.phase == Bridge.Phase.PLAY }) { showBidding() },
        Item("Last trick...", can = { game.phase == Bridge.Phase.PLAY && game.before.isNotEmpty() }) { showTrick() },
        Item("Claim the rest", can = { canClaim }) { claim() }, null,
        Item("Exit") { finish() },
    )
    private val skillMenu = BridgeMind.Skill.entries.map { s -> Item(s.label, { skill == s }) { put { putInt("skill", s.ordinal) } } }
    private val phoneMenu = listOf(
        Item("Statistics...") { showStatistics() }, null,
        Item("Partner plays its own contracts", { partnerPlays }) { put { putBoolean("partner", !partnerPlays) }; later.post { table.arrange(ms(200)); refresh(); syncClock() } }, null,
        Item("Speed...") { showSpeed() }, bigPrint, Item("Card back...") { showDeck() },
    )
    /** The whole game from the beginning, a page at a time. */
    private fun showLessons() {
        val wide = resources.displayMetrics
        val lessons = BridgeLessons(k, min(k.dp(360), wide.widthPixels - k.dp(24)) - k.dp(46), look.back)
        val body = k.column().apply { minimumHeight = min(k.dp(430), wide.heightPixels * 55 / 100) }
        val back = k.button("Back") {}; val next = k.button("Next") {}
        var at = 0
        fun turn(n: Int) {
            at = n
            val page = lessons.pages[n]
            body.removeAllViews()
            body.addView(k.row(k.text(page.title, 18f, scaled = true), k.text("${n + 1} of ${lessons.pages.size}", 13f, scaled = true, bold = false).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }).apply {
                getChildAt(0).layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f); setPadding(0, 0, 0, k.dp(11))
            }, MATCH, WRAP)
            for (v in page.parts()) body.addView(v, MATCH, WRAP)
            back.text = if (n == 0) "Close" else "Back"
            put { putInt("page", n) }
            next.text = if (n == lessons.pages.lastIndex) "Play" else "Next"
            (body.parent?.parent as? ScrollView)?.scrollTo(0, 0)
        }
        turn(p.getInt("page", 0).coerceIn(lessons.pages.indices))
        show("How to play", body, back to { if (at > 0) { turn(at - 1); false } else true }, next to { if (at < lessons.pages.lastIndex) { turn(at + 1); false } else { put { putInt("page", 0) }; true } })
    }
    private fun showWords() = guide("The words you will meet in this game.",
        "Trick" to "One round of four cards, one from each player. The best card wins it.",
        "Suit" to "Spades, hearts, diamonds or clubs.",
        "Follow suit" to "To play a card of the suit that the trick began with. You must if you can.",
        "Lead" to "To play the first card of a trick.",
        "Trumps" to "The suit that beats the other three in this hand.",
        "No trumps" to "A hand where no suit is trumps. Written NT.",
        "Bid" to "A promise to win a number of tricks, six more than the number you say.",
        "Pass" to "To say nothing. You can still bid at your next turn.",
        "Double" to "Makes the last bid of the other team worth more: to them if they keep it, and to you if they don't. Early on, it asks partner to bid a suit instead.",
        "Contract" to "The last bid. That team has to win that many tricks.",
        "Dummy" to "The hand that lies face up on the table.",
        "Points" to "Ace 4, king 3, queen 2, jack 1. They show how strong a hand is.",
        "Major suits" to "Spades and hearts. They score more than diamonds and clubs.",
        "Spread evenly" to "A hand with cards in all four suits, and none very long or very short.",
        "A high card in a suit" to "Enough to win a trick there, so that the other team can't win one after another in it.",
        "Overtricks" to "Tricks won beyond what was promised.",
        "Down" to "How many tricks a team fell short of its promise.",
        "Slam" to "Promising and winning 12 tricks, or all 13 for a grand slam.",
        "Honours" to "The ace, king, queen, jack and 10 of trumps. Four or five in one hand earn a bonus.",
        "Game" to "What a team wins when its kept promises reach 100 points. 3NT, 4 hearts or 4 spades do it at once.",
        "Rubber" to "A match that lasts until one team has won two games. The most points wins it.",
        "Vulnerable" to "Having won one game of the rubber. Falling short costs more then, and some bonuses are bigger. In a game of four deals, the teams take turns at it.", title = "What the words mean")
    private fun showButtons() = guide("What there is to touch.",
        "Bid buttons" to "Touch a number and a suit to see what that bid would tell partner. Press Bid to make it, or touch something else to change your mind.",
        "The list" to "Touch any bid in the list to read what it said.",
        "Cards" to "Tap one, or slide along the cards and let go on the one you want.",
        "Undo" to "Takes back your last bid or card, and what the others did after it.",
        "Hint" to "Chooses a bid and says why, or shows a card in reverse colors.",
        "Game menu" to "Shows the score, the bidding and the last trick again. Claim the rest ends a hand when your team is sure to win every trick that is left.",
        "Skill menu" to "How well West and East play their cards. Partner always plays as well as it can.",
        "Phone menu" to "Partner plays its own contracts: when partner named the trumps first, you watch instead of playing both hands.",
        "Tips" to "The yellow strip. Turn it on or off in the Help menu. A small phone lying on its side has no room for it.", title = "Buttons and menus")
    private fun showSystem() = guide("This is what the bids mean, for when you want more than Hint. Everyone bids the common American way. Points: ace 4, king 3, queen 2, jack 1. You and partner need about 25 together for 3NT, 4\u2665 or 4\u2660, and 33 to promise 12 tricks.",
        "To open" to "With 12 points or more, bid 1 of your longest suit. Hearts and spades need 5 cards. Without, bid the longer of clubs and diamonds, even with 3.",
        "1NT, 2NT" to "An even hand, with no suit very long or short, and 15 to 17 points. For 2NT, 20 to 21.",
        "2\u2663" to "Any very strong hand, 22 points or more. Partner's 2\u2666 only waits.",
        "Weak bids" to "2\u2666, 2\u2665 and 2\u2660 show 6 good cards and 5 to 10 points; 3 of a suit shows 7.",
        "Answering 1" to "6 points are enough. With 3 cards in partner's \u2665 or \u2660, bid that suit again. If not, show a new suit of 4 cards, or bid 1NT. Going to 2 of a new suit needs 11 points.",
        "After 1NT" to "2\u2663 asks for 4 hearts or 4 spades. 2\u2666 shows 5 hearts and 2\u2665 shows 5 spades: partner bids that suit.",
        "Double" to "Of a low suit bid, it asks partner to choose another suit. Of a high one, it says that they will fail.",
        "4NT" to "When you both like a suit, it asks how many aces partner has: 5\u2663 none or four, 5\u2666 one, 5\u2665 two, 5\u2660 three.",
        end = "The bidding buttons tell you what each call means as you go.", signs = true, title = "Bidding in detail")
    private fun showScoring() = guide("Only the tricks past six that were bid for count towards a game, which needs 100.",
        "Each trick" to "20 in clubs or diamonds, 30 in hearts or spades. In no trumps, 40 for the first and 30 for the rest. So 3NT, 4\u2665, 4\u2660, 5\u2663 and 5\u2666 make a game in one deal.",
        "Going down" to "Each trick short gives the others 50, or 100 if you are vulnerable. Doubled, it costs far more.",
        "Slams" to "12 tricks bid and made: 500, or 750 vulnerable. All 13: 1000 or 1500.",
        "Rubber" to "It ends when a side has two games. That side gets 700 more if the others have none, or 500 if they have one. The most points wins. A side with a game is vulnerable. Four or five top trumps in one hand, or four aces in no trumps, earn 100 or 150.",
        "Four deals" to "Each deal stands alone: 300 for a game, or 500 vulnerable, and 50 for less. Nobody is vulnerable first, then the dealer's side twice, then everyone.",
        end = "Doubling a contract that is made doubles its trick score, and adds 50.", signs = true, title = "Scoring in detail")
    private val helpMenu = listOf(
        Item("How to play") { showLessons() }, Item("What the words mean") { showWords() }, Item("Buttons and menus") { showButtons() }, Item("Bidding in detail") { showSystem() }, Item("Scoring in detail") { showScoring() }, null,
        Item("Tips while playing", { tips }) { put { putBoolean("tips", !tips) }; later.post { refresh() } }, null,
        Item("About Bridge...") { about("Bridge", Program.BRIDGE, "Contract bridge in the style of Windows 3.1, made for this phone. The three other players see only what a person in their place would see.") },
    )
}
