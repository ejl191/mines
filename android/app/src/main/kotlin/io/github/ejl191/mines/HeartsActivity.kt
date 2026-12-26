package io.github.ejl191.mines

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TableLayout
import android.widget.TableRow
import android.widget.TextView
import kotlin.math.min
import kotlin.random.Random

/** Hearts, with three computer players. */
class HeartsActivity : CardActivity(R.string.hearts, "hearts", false), HeartsStage.Host {
    override lateinit var game: Hearts
    override lateinit var table: HeartsStage
    private lateinit var status: TextView
    private lateinit var go: TextView
    private val sound = Sound { p.getBoolean("sound", true) }
    override val names get() = DEFAULTS.indices.map { p.getString("name.$it", null) ?: DEFAULTS[it] }
    private val pace get() = p.getInt("pace", 1)
    private fun ms(n: Int) = (n * floatArrayOf(1.7f, 1f, .45f)[pace]).toLong()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        game = Hearts.load(p.getString("game", null)) ?: Hearts()
        table = HeartsStage(k, look, this).apply { contentDescription = "Card table" }
        go = k.button("Pass Left", 18f) { press() }.apply { setPadding(k.dp(18), 0, k.dp(18), 0) }
        status = footText().apply { gravity = Gravity.CENTER; maxLines = 2; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        val content = FrameLayout(this).apply { addView(table); addView(go, FrameLayout.LayoutParams(WRAP, k.dp(54), Gravity.CENTER)) }
        open(content, Bar("Game", gameMenu), Bar("Phone", listOf(Item("Statistics...") { showStatistics() }, null, bigPrint, Item("Card back...") { showDeck() })), Bar("Help", helpMenu))
        refresh()
        if (!p.contains("name.0")) later.post { showWelcome() }
    }
    override fun onDestroy() { sound.release(); super.onDestroy() }
    override fun save() = put { putString("game", game.save()) }

    /* ---------- The game goes on by itself until it is the person's turn ---------- */

    private val next = Runnable { step() }
    override fun syncClock() { later.removeCallbacks(next); if (free) later.postDelayed(next, 200) }
    private fun wait(n: Int) { later.removeCallbacks(next); if (free) later.postDelayed(next, ms(n)) }

    private fun step() {
        when (game.phase) {
            Hearts.Phase.PLAY ->
                if (table.sweeping) { finishTrick() }
                else if (game.trick.size == 4) { table.sweep(ms(260)); wait(300) }
                else if (game.turn != 0) { play(game.choose()); wait(if (game.trick.size == 4) 900 else 420) }
                else refresh()
            Hearts.Phase.HAND_OVER, Hearts.Phase.GAME_OVER -> showScore(true)
            else -> refresh()
        }
    }
    private fun play(c: Card) {
        if (c.worth == 13) sound.lose() else if (c.worth == 1 && !game.broken) sound.tick()
        game.play(c)
        table.arrange(ms(200))
        refresh(); save()
    }
    private fun finishTrick() {
        table.sweeping = false
        game.take()
        if (game.phase == Hearts.Phase.HAND_OVER || game.phase == Hearts.Phase.GAME_OVER) finished()
        table.arrange(ms(200))
        refresh(); save()
        wait(250)
    }

    private fun finished() {
        if (game.shooter == 0) put { add("moons") }
        if (game.phase == Hearts.Phase.GAME_OVER) record(0 in game.winners) { least("low", n = game.totals[0]); add("points", n = game.totals[0]) }
    }
    private fun showStatistics() = showStatistics(listOf(
        Line("Games finished") { "${got("wins", it) + got("losses", it)}" }, wins, rate,
        lineIfAny("Lowest score", "low"), Line("Average score", "points") { (got("wins", it) + got("losses", it)).let { n -> if (n == 0) "-" else "${(got("points", it) + n / 2) / n}" } },
        line("Times you shot the moon", "moons"), Line("Most wins in a row", "bestRun", "losses", "worstRun") { "${got("bestRun", it)}" }, streaks.last(),
    ), note = "Only games played to the end count. A shared win is a win.")

    /** A card in the person's hand was tapped. */
    override fun chose(c: Card) {
        when (game.phase) {
            Hearts.Phase.PASS -> { table.raise(c); refresh() }
            Hearts.Phase.PLAY -> if (game.turn == 0 && game.trick.size < 4 && !table.sweeping) {
                if (c in game.legal(0)) { play(c); wait(if (game.trick.size == 4) 900 else 420) } else status.text = why(c)
            }
            else -> Unit
        }
    }
    private fun why(c: Card): String {
        val led = game.trick.firstOrNull()
        return when {
            led == null && game.tricks == 0 -> "The two of clubs must be led."
            led == null -> "Hearts can't be led until one has been played."
            game.hands[0].any { it.suit == led.suit } -> "You must follow suit: play a ${led.suit.name.lowercase().dropLast(1)}."
            else -> if (c.worth == 13) "The queen of spades can't be played on the first trick." else "Hearts can't be played on the first trick."
        }
    }
    private fun press() {
        if (game.phase == Hearts.Phase.PASS && table.raised.size == 3) { game.pass(table.raised.toList()); table.raised.clear() }
        else if (game.phase == Hearts.Phase.ACCEPT) game.accept()
        table.arrange(ms(260))
        refresh(); save()
        wait(500)
    }

    private fun refresh() {
        val way = mapOf(1 to "Left", 3 to "Right", 2 to "Across", 0 to "")[game.passing]!!
        val phase = game.phase
        go.visibility = if (phase == Hearts.Phase.PASS || phase == Hearts.Phase.ACCEPT) View.VISIBLE else View.GONE
        go.text = if (phase == Hearts.Phase.PASS) "Pass $way" else "OK"
        go.isEnabled = phase == Hearts.Phase.ACCEPT || table.raised.size == 3
        status.text = when (phase) {
            Hearts.Phase.PASS -> "Select 3 cards to pass ${way.lowercase()}."
            Hearts.Phase.ACCEPT -> "These are the cards you were passed. Press OK."
            Hearts.Phase.PLAY -> if (game.turn == 0 && game.trick.size < 4) (if (game.tricks == 0 && game.trick.isEmpty()) "You have the two of clubs. Play it to begin." else "Your turn: select a card to play.") else ""
            else -> ""
        }
    }

    /* ---------- Dialogs ---------- */

    private fun showScore(over: Boolean) {
        val ended = game.phase == Hearts.Phase.GAME_OVER
        val t = TableLayout(this).apply {
            isStretchAllColumns = true; isShrinkAllColumns = true
            fun line(cells: List<String>, bold: Boolean, struck: Boolean) = addView(TableRow(context).apply {
                for (s in cells) addView(k.text(s, 15f, scaled = true, bold = bold).apply {
                    gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(k.dp(2), k.dp(5), k.dp(2), k.dp(5))
                    if (struck) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                })
            })
            line(names, true, false)
            addView(k.rule())
            game.sheet.forEachIndexed { n, row -> line(row.map { "$it" }, n == game.sheet.lastIndex, n < game.sheet.lastIndex) }
            if (game.sheet.isEmpty()) line(List(4) { "0" }, true, false)
        }
        val shot = if (over) game.shooter?.let { if (it == 0) "You shot the moon! Everyone else takes 26." else "${names[it]} shot the moon! Everyone else takes 26." } else null
        val won = if (ended) game.winners.let { w -> if (w == listOf(0)) "Game over. You win!" else if (0 in w) "Game over. You share the win." else "Game over. ${w.joinToString(" and ") { names[it] }} won." } else null
        val body = k.column(t, words(listOfNotNull(shot, won).joinToString("\n")).apply { setPadding(0, k.dp(10), 0, 0); visibility = if (shot == null && won == null) View.GONE else View.VISIBLE })
        body.getChildAt(0).layoutParams = LinearLayout.LayoutParams(MATCH, WRAP)
        show("Score sheet", body, ok(), closed = {
            if (over && (game.phase == Hearts.Phase.HAND_OVER || game.phase == Hearts.Phase.GAME_OVER)) { game.deal(); table.dealt(); refresh(); save() }
        })
    }
    private fun newGame() { game = Hearts(); table.sweeping = false; table.raised.clear(); table.dealt(); refresh(); save(); syncClock() }

    private fun nameBox(n: Int) = input(names[n], InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_VARIATION_PERSON_NAME, 12)
    private fun showWelcome() {
        val who = nameBox(0)
        fun keep() = put { putString("name.0", who.text.toString().trim().ifEmpty { DEFAULTS[0] }) }
        show("Hearts", k.column(words("Welcome to Hearts. What is your name?"), who).apply { getChildAt(1).layoutParams = LinearLayout.LayoutParams(MATCH, k.dp(48)) },
            ok(), closed = { keep(); table.invalidate() })
    }
    private fun showOptions() {
        var pace = pace
        val boxes = DEFAULTS.indices.map(::nameBox)
        val body = k.column(k.text("Names", 15f, scaled = true).apply { setPadding(0, 0, 0, k.dp(6)) }).apply {
            for ((n, b) in boxes.withIndex()) addView(k.row(k.text(listOf("You", "Left", "Across", "Right")[n], 15f, scaled = true, bold = false), b).apply {
                gravity = Gravity.CENTER_VERTICAL
                getChildAt(0).layoutParams = LinearLayout.LayoutParams(k.dp(72), WRAP)
                getChildAt(1).layoutParams = LinearLayout.LayoutParams(0, k.dp(46), 1f)
            }, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = k.dp(6) })
            addView(pick("Animation speed", listOf("Slow" to 0, "Normal" to 1, "Fast" to 2), pace) { pace = it }.apply { setPadding(0, k.dp(8), 0, 0) })
        }
        show("Hearts options", body, ok {
            put { putInt("pace", pace); boxes.forEachIndexed { n, b -> putString("name.$n", b.text.toString().trim().ifEmpty { DEFAULTS[n] }) } }
            table.invalidate()
        }, cancel())
    }

    internal val gameMenu = listOf(
        Item("New Game") { if (game.sheet.isEmpty() && game.tricks == 0) newGame() else ask("Hearts", "Give up this game and start another?") { newGame() } }, null,
        Item("Score...") { showScore(false) },
        Item("Quote...") { QUOTES[Random.nextInt(QUOTES.size)].let { (say, from) -> tell("Shakespeare on hearts", "\u201C$say\u201D\n\n$from") } },
        Item("Options...") { showOptions() },
        Item("Sound", { p.getBoolean("sound", true) }) { put { putBoolean("sound", !p.getBoolean("sound", true)) }; sound.tick() }, null,
        Item("Exit") { finish() },
    )
    private val helpMenu = listOf(
        Item("How to play") {
            guide("Finish with the fewest points. Every heart you take costs 1, and the queen of spades costs 13.",
                "A trick" to "One round of four cards: everyone plays one, in turn. The highest card of the suit that was played first wins the trick, and its player takes all four cards.",
                "Passing" to "Before each hand, choose three cards to pass: left, then right, then across. The fourth hand has no passing.",
                "Playing" to "Tap a card, or slide along your hand and let go. You must follow suit if you can. The highest card of the suit that was led takes the trick.",
                "First trick" to "The two of clubs leads. No hearts or queen of spades on this one.",
                "Hearts" to "They can't be led until one has been thrown on another suit.",
                "The moon" to "Take every heart and the queen of spades, and everyone else gets 26 points.",
                end = "The game ends when someone reaches 100. The lowest score wins.")
        }, null,
        Item("About Hearts...") { about("Hearts", Program.HEARTS, "A phone-sized tribute to the Hearts that came with Windows. Unofficial, and not connected with Microsoft.") },
    )

    private companion object {
        val DEFAULTS = listOf("You", "Pauline", "Michele", "Ben")
        val QUOTES = listOf(
            "My heart is true as steel." to "A Midsummer Night's Dream",
            "I will wear my heart upon my sleeve for daws to peck at." to "Othello",
            "A light heart lives long." to "Love's Labour's Lost",
            "A merry heart goes all the day, your sad tires in a mile-a." to "The Winter's Tale",
            "Go to your bosom; knock there, and ask your heart what it doth know." to "Measure for Measure",
            "False face must hide what the false heart doth know." to "Macbeth",
            "The very instant that I saw you, did my heart fly to your service." to "The Tempest",
            "My crown is in my heart, not on my head." to "Henry VI, Part 3",
            "What stronger breastplate than a heart untainted!" to "Henry VI, Part 2",
            "Now cracks a noble heart. Good night, sweet prince." to "Hamlet",
        )
    }
}

/** Four hands round a table, with the person's face up along the bottom. */
@SuppressLint("ViewConstructor")
class HeartsStage(k: Kit, look: Look, private val host: Host) : Stage(k, look) {
    interface Host { val game: Hearts; val names: List<String>; fun chose(c: Card) }
    private val game get() = host.game
    /** Cards chosen to pass. */
    val raised = mutableListOf<Card>()
    /** The trick is on its way to whoever won it. */
    var sweeping = false
    private var under = -1 // the card beneath the finger

    override val fanned get() = true
    private val m get() = k.dp(6).toFloat()
    override fun cardWidth(w: Int, h: Int) = min(w * .2f, h * .33f * 71 / 96).coerceAtMost(k.dp(120).toFloat()).toInt()

    fun raise(c: Card) { if (!raised.remove(c) && raised.size < 3) raised += c; arrange(90) }
    fun sweep(ms: Long) { sweeping = true; arrange(ms) }
    fun dealt() { raised.clear(); under = -1; arrange(260) }

    private val lift get() = art.h * .16f
    private fun handStep(n: Int) = min((width - 2 * m - art.w - if (low) k.dp(180) else 0) / maxOf(1, n - 1), art.w * .6f)
    // The others' cards hang off the edges of a narrow screen.
    private val off get() = if (width < k.dp(560)) .45f else 0f
    /** Not enough height for a trick in the shape of a cross, so its cards lie side by side. */
    private val low get() = height < art.h * 3.8f
    private val offTop get() = if (low) .62f else off
    private val sideStep get() = min(art.h * .13f, (height * .56f - art.h) / 13)
    private val middle get() = (height - art.h - lift) / 2f

    override fun lay(): List<Spot> = buildList {
        val g = game
        val line = k.dp(22)
        for (p in 1..3) {
            val h = g.hands[p]
            val n = h.size
            val step = if (p == 2) min(art.w * .22f, (width - 2f * art.w) / 13) else sideStep
            h.forEachIndexed { i, c ->
                val along = (i - (n - 1) / 2f) * step
                when (p) {
                    1 -> add(Spot(c.faceDown, m - art.w * off, middle - art.h / 2f + along, p, i))
                    2 -> add(Spot(c.faceDown, width / 2f - art.w / 2f + along, m - art.h * offTop, p, i))
                    else -> add(Spot(c.faceDown, width - m - art.w * (1 - off), middle - art.h / 2f + along, p, i))
                }
            }
        }
        val mine = g.hands[0]
        val step = handStep(mine.size)
        val left = (width - step * (mine.size - 1) - art.w) / 2
        mine.forEachIndexed { i, c ->
            val up = c in raised || c in g.given || i == under
            add(Spot(c, left + i * step, height - art.h - m - if (up) lift else 0f, 0, i))
        }
        g.trick.forEachIndexed { i, c ->
            val p = (g.leader + i) % 4
            val cx = width / 2f - art.w / 2f
            val top = art.h * (1 - offTop) + if (low) m else line.toFloat()
            val cy = (top + height - art.h - lift - 2 * m) / 2 - art.h / 2f
            val dx = art.w * if (low) 1.6f else .62f; val aside = if (low) art.w * .53f else 0f
            val dy = min(art.h * .5f, (height - art.h - lift - 2 * m - top - art.h) / 2)
            if (sweeping) {
                val (x, y) = when (g.taker) { 0 -> cx to height + m; 1 -> -art.w - m to cy; 2 -> cx to -art.h - m; else -> width + m to cy }
                add(Spot(c, x, y, 9, i))
            } else add(when (p) { 0 -> Spot(c, cx + aside, cy + dy, 9, i); 1 -> Spot(c, cx - dx, cy, 9, i); 2 -> Spot(c, cx - aside, cy - dy, 9, i); else -> Spot(c, cx + dx, cy, 9, i) })
        }
    }

    override fun over(c: Canvas) {
        val names = host.names
        val y = height - art.h - lift - 2 * m
        // Below the hands at the sides, which are 13 cards deep to begin with.
        val beneath = middle + 6 * sideStep + art.h / 2f + k.dp(18)
        val pts = game.points
        fun name(p: Int) = names[p] + if (pts[p] > 0) "  ${pts[p]}" else ""
        c.words(name(1), m, beneath, 15f, Paint.Align.LEFT)
        c.words(name(3), width - m, beneath, 15f, Paint.Align.RIGHT)
        if (low) {
            // Beside the hands above and below, to leave the middle clear.
            c.words(name(2), width / 2f + art.w / 2f + 6 * min(art.w * .22f, (width - 2f * art.w) / 13) + m, k.dp(20).toFloat(), 15f, Paint.Align.LEFT)
            c.words(name(0), m, height - 2 * m, 15f, Paint.Align.LEFT)
        } else {
            c.words(name(2), width / 2f, m + art.h * (1 - offTop) + k.dp(18), 15f)
            c.words(name(0), width / 2f, y, 15f)
        }
    }

    /** Slide along the hand to choose: the card under the finger stands up, and letting go plays it. */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val hand = spots.filter { it.pile == 0 }
        val at = if (e.y > height - art.h - lift - 2 * m) hand.lastOrNull { e.x >= it.x && e.x < it.x + art.w }?.index ?: -1 else -1
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> if (at != under) { under = at; arrange(60) }
            MotionEvent.ACTION_UP -> { val c = game.hands[0].getOrNull(at); under = -1; if (c != null) host.chose(c); arrange(if (moving) 200 else 90) }
            MotionEvent.ACTION_CANCEL -> { under = -1; arrange(90) }
        }
        return true
    }
}
