package io.github.ejl191.mines

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.widget.TableLayout
import android.widget.TableRow
import android.widget.TextView
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Spider, with the menus Windows XP gave it. */
class SpiderActivity : CardActivity(R.string.spider, "spider", true), SpiderStage.Host {
    override lateinit var game: Spider
    override lateinit var table: SpiderStage
    private lateinit var undo: TextView
    private lateinit var status: TextView

    private val suits get() = p.getInt("suits", 1)
    override val dealSlowly get() = p.getBoolean("slow", true)
    private val askSave get() = p.getBoolean("askSave", true)
    private val askOpen get() = p.getBoolean("askOpen", true)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val old = Spider.load(p.getString("game", null))
        game = old ?: Spider.deal(suits)
        table = SpiderStage(k, look, this).apply { contentDescription = "Card table" }
        undo = footButton("Undo") { undo() }
        footButton("Hint") { hint() }
        status = footText()
        open(table, Bar("Game", gameMenu), Bar("Deal!") { deal() }, Bar("Phone", listOf(bigPrint, Item("Card back...") { showDeck() })), Bar("Help", helpMenu))
        refresh()
        if (old == null) later.post { showDifficulty(true) }
    }
    override fun save() = put { putString("game", game.save()) }

    private fun refresh() { undo.isEnabled = game.canUndo; status.text = "Suits: ${game.suitsDone} of 8" }
    override fun moved() {
        table.arrange()
        refresh()
        save()
        if (game.won && !p.getBoolean("counted", false)) {
            put { putBoolean("counted", true) }
            record(true)
            table.celebrate()
        }
    }
    override fun celebrated() = ask("You won!", "Congratulations! You finished with ${game.score} points in ${game.moves} moves.\n\nPlay another game?") { fresh(Spider.deal(suits)) }

    private fun fresh(g: Spider) {
        // Leaving a game that was begun counts as losing it.
        if (game.started && !game.won) record(false)
        game = g
        put { putBoolean("counted", false) }
        table.dealt()
        refresh(); save()
    }
    private fun newGame(make: () -> Spider) {
        if (game.started && !game.won) ask("Spider", "A game is in progress, and giving it up counts as a loss. Start another?") { fresh(make()) } else fresh(make())
    }
    private fun undo() { if (game.undo()) moved() }
    override fun deal() {
        if (game.stock.isEmpty()) return
        if (game.gapped) tell("Spider", "You can't deal a new row while there is an empty column. Put a card in it first.")
        else { game.deal(); table.dealtRow(); refresh(); save() }
    }
    override fun hint() = table.showHint()

    /* ---------- Statistics, kept for each difficulty ---------- */

    private fun key(what: String, n: Int = game.suits) = "$what.$n"
    private fun record(won: Boolean) = put {
        val run = p.getInt(key("run"), 0).let { if (won) max(it, 0) + 1 else min(it, 0) - 1 }
        putInt(key("run"), run)
        val wins = key(if (won) "wins" else "losses"); putInt(wins, p.getInt(wins, 0) + 1)
        val best = key(if (won) "bestRun" else "worstRun"); putInt(best, max(p.getInt(best, 0), if (won) run else -run))
        if (won) putInt(key("high"), max(p.getInt(key("high"), 0), game.score))
    }
    private val levels = listOf(1 to "Easy", 2 to "Medium", 4 to "Difficult")
    private fun showStatistics() {
        fun fill(t: TableLayout) {
            t.removeAllViews()
            fun line(name: String, bold: Boolean = false, value: (Int) -> String) = t.addView(TableRow(this).apply {
                addView(k.text(name, 14f, scaled = true).apply { setPadding(0, k.dp(7), k.dp(6), k.dp(7)) })
                for ((n, _) in levels) addView(k.text(value(n), 14f, scaled = true, bold = bold).apply { gravity = Gravity.END; setPadding(k.dp(4), k.dp(7), k.dp(4), k.dp(7)) })
            })
            fun got(what: String, n: Int) = p.getInt(key(what, n), 0)
            line("", true) { n -> levels.first { it.first == n }.second }
            line("High score") { "${got("high", it)}" }
            line("Wins") { "${got("wins", it)}" }
            line("Losses") { "${got("losses", it)}" }
            line("Win rate") { n -> (got("wins", n) + got("losses", n)).let { if (it == 0) "0%" else "${got("wins", n) * 100 / it}%" } }
            line("Most wins in a row") { "${got("bestRun", it)}" }
            line("Most losses in a row") { "${got("worstRun", it)}" }
            line("Now") { n -> got("run", n).let { if (it > 0) "$it won" else if (it < 0) "${-it} lost" else "0" } }
        }
        val t = TableLayout(this).apply { setColumnShrinkable(0, true); setColumnStretchable(0, true); fill(this) }
        val reset = k.button("Reset") {}
        show("Statistics", t, ok(), reset to {
            if (reset.text == "Really?") {
                put { for ((n, _) in levels) for (w in listOf("high", "wins", "losses", "bestRun", "worstRun", "run")) remove(key(w, n)) }
                fill(t); reset.text = "Reset"
            } else reset.text = "Really?"
            false
        })
    }

    private fun showDifficulty(first: Boolean = false) {
        var n = suits
        show("Select game difficulty", pick(null, listOf("Easy: One Suit" to 1, "Medium: Two Suits" to 2, "Difficult: Four Suits" to 4), n) { n = it }, ok {
            put { putInt("suits", n) }
            if (first) { if (game.suits != n) fresh(Spider.deal(n)) } else later.post { newGame { Spider.deal(n) } }
        }, cancel())
    }
    private fun showOptions() {
        var slow = dealSlowly; var a = askSave; var b = askOpen
        val body = k.column(check("Animate when dealing cards", slow) { slow = it },
            check("Prompt before saving game", a) { a = it }, check("Prompt before opening saved game", b) { b = it },
            words("The game you are playing is always here when you come back. Save This Game keeps a second copy to go back to.").apply { textSize = 14f; setPadding(0, k.dp(8), 0, 0) })
        show("Options", body, ok { put { putBoolean("slow", slow); putBoolean("askSave", a); putBoolean("askOpen", b) } }, cancel())
    }
    private fun keepCopy() {
        fun go() = put { putString("saved", game.save()) }
        if (askSave && p.contains("saved")) ask("Save this game", "This replaces the game you saved before. Save?") { go() } else go()
    }
    private fun openCopy() {
        val g = Spider.load(p.getString("saved", null)) ?: return
        fun go() { game = g; put { putBoolean("counted", g.won) }; table.dealt(); refresh(); save() }
        if (askOpen && game.started && !game.won) ask("Open last saved game", "This replaces the game you are playing. Open?") { go() } else go()
    }

    internal val gameMenu = listOf(
        Item("New Game") { newGame { Spider.deal(suits) } },
        Item("Restart This Game") { newGame { game.restart() } }, null,
        Item("Undo", can = { game.canUndo }) { undo() },
        Item("Deal Next Row", can = { game.stock.isNotEmpty() }) { deal() },
        Item("Show An Available Move") { hint() }, null,
        Item("Difficulty...") { showDifficulty() },
        Item("Statistics...") { showStatistics() },
        Item("Options...") { showOptions() }, null,
        Item("Save This Game") { keepCopy() },
        Item("Open Last Saved Game", can = { p.contains("saved") }) { openCopy() }, null,
        Item("Exit") { finish() },
    )
    private val helpMenu = listOf(
        Item("How to play") {
            guide("Clear the table by building eight runs, each of one suit from king down to ace. A finished run goes away by itself.",
                "Drag" to "Put a card on any card one higher. Cards of the same suit in order move together.",
                "Empty column" to "Any card or run can go there.",
                "Tap the deck" to "Deal one card to every column. All the columns need a card in them first.",
                "Tap the score" to "Show a move you could make. Again for another.",
                end = "You start with 500 points. Each move or undo costs 1 and each finished suit earns 100. Undo goes back as far as the last deal.")
        }, null,
        Item("About Spider...") { about("Spider", Program.SPIDER, "A phone-sized tribute to the Spider Solitaire that came with Windows XP. Unofficial, and not connected with Microsoft.") },
    )
}

/** Ten columns, the deck at the bottom right, and finished suits at the bottom left. */
@SuppressLint("ViewConstructor")
class SpiderStage(k: Kit, look: Look, private val host: Host) : PileStage(k, look) {
    interface Host { val game: Spider; val dealSlowly: Boolean; fun moved(); fun deal(); fun hint(); fun celebrated() }
    private val game get() = host.game
    override val piles get() = game.piles
    override val columns = Spider.COLUMNS

    private val gap get() = k.dp(2).toFloat()
    override fun cardWidth(w: Int, h: Int) =
        if (side) min((w - 13 * gap) / 12, h * .25f * 71 / 96).toInt()
        else min(min((w - 11 * gap) / 10, h * .25f * 71 / 96), k.dp(100).toFloat()).toInt()
    private fun column(n: Int) = if (side) across(n + 1, 12, .35f) else across(n, 10, .35f)
    private val deckX get() = column(if (side) 10 else 9)
    private val doneX get() = column(if (side) -1 else 0)
    private val low get() = height - art.h - 3 * gap
    private val step get() = art.w * .22f

    override fun corner(pile: Int) = when (pile) {
        Spider.STOCK -> deckX to low
        Spider.DONE -> doneX to if (side) 3 * gap else low
        else -> column(pile) to 3 * gap
    }
    override fun lift(pile: Int, index: Int) = if (game.won) 0 else game.lift(pile, index)
    override fun fits(from: Int, count: Int, to: Int) = game.fits(from, count, to)
    override fun drop(from: Int, count: Int, to: Int) { game.move(from, count, to); host.moved() }

    private var wait: (Int, Int) -> Long = { _, _ -> 0 }
    private var from: Pair<Float, Float>? = null
    fun dealt() {
        if (!ready) return
        from = deckX to low
        restyleFresh()
        from = null
    }
    private fun restyleFresh() {
        if (host.dealSlowly) wait = { c, n -> if (n == piles[c].lastIndex) 40L * c else 0 }
        arrange(if (host.dealSlowly) 200 else 0)
        wait = { _, _ -> 0 }
    }
    fun dealtRow() = restyleFresh()

    override fun lay(): List<Spot> = buildList {
        for (c in Spider.COLUMNS) corner(c).let { (x, y) -> fan(c, y, (if (side) height.toFloat() else low) - y - gap, max(3f * k.line, art.h * .08f), this, x, { n -> wait(c, n) }, from) }
        // Each step of the deck is one more row to deal.
        val s = game.stock
        s.forEachIndexed { n, card ->
            val back = ((s.size - 1) / 10 - (s.size - 1 - n) / 10) * step
            add(if (side) Spot(card, deckX, low - back, Spider.STOCK, n) else Spot(card, deckX - back, low, Spider.STOCK, n))
        }
        // Finished suits lie with the king on top.
        game.done.chunked(13).forEachIndexed { n, suit -> suit.reversed().forEachIndexed { i, card -> add(
            if (side) Spot(card, doneX, 3 * gap + n * min(art.peek.toFloat(), (low - 3 * gap) / 7), Spider.DONE, n * 13 + i)
            else Spot(card, doneX + n * step, low, Spider.DONE, n * 13 + i)) } }
    }

    private fun scoreBox() =
        if (side) RectF(deckX, 3 * gap, deckX + art.w, 3 * gap + k.dp(80))
        else RectF(width / 2f - k.dp(62), low + (art.h - k.dp(46)) / 2f, width / 2f + k.dp(62), low + (art.h + k.dp(46)) / 2f)
    override fun under(c: Canvas) {
        for (n in Spider.COLUMNS) corner(n).let { (x, y) -> c.slot(x, y, n == slot) }
        val b = scoreBox()
        paint.color = 0xFF005000.toInt(); c.drawRect(b, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = k.line.toFloat(); paint.color = 0xFF40A040.toInt(); c.drawRect(b, paint); paint.style = Paint.Style.FILL
        c.words(if (side) "Score:\n${game.score}\nMoves:\n${game.moves}" else "Score: ${game.score}\nMoves: ${game.moves}", b.centerX(), b.top + k.dp(19), 14f)
    }
    override fun tap(pile: Int, index: Int) { if (pile == Spider.STOCK && index >= 0) host.deal() }
    override fun intercept(e: MotionEvent): Boolean {
        if (rockets != null) { if (e.actionMasked == MotionEvent.ACTION_DOWN) stopRockets(); return true }
        if (e.actionMasked == MotionEvent.ACTION_DOWN && scoreBox().contains(e.x, e.y)) { host.hint(); return true }
        return false
    }

    /* ---------- Hints: the cards to move show in reverse, then where they go ---------- */

    private var slot = -1
    private var hintAt = 0
    private var hintFor = ""
    fun showHint() {
        val all = game.hints()
        val now = "${game.moves}/${game.stock.size}"
        if (now != hintFor) { hintFor = now; hintAt = 0 }
        removeCallbacks(clear); slot = -1; marked = emptySet()
        if (all.isEmpty()) {
            // Nothing left but the deck.
            marked = game.stock.map { it.id }.toSet()
        } else {
            val h = all[hintAt++ % all.size]
            marked = piles[h.from].takeLast(h.count).map { it.id }.toSet()
            postDelayed({ if (now == hintFor) { marked = setOfNotNull(piles[h.to].lastOrNull()?.id); slot = if (piles[h.to].isEmpty()) h.to else -1; invalidate() } }, 450)
        }
        postDelayed(clear, 1000)
    }
    private val clear = Runnable { slot = -1; marked = emptySet() }

    /* ---------- Fireworks ---------- */

    private class Spark(val at: Long, val x: Float, val y: Float, val colour: Int, val n: Int)
    private var rockets: List<Spark>? = null
    fun celebrate() {
        val now = SystemClock.uptimeMillis() + 300
        val colours = listOf(0xFFFF4040, 0xFFFFFF40, 0xFF40FFFF, 0xFFFF60FF, 0xFFFFFFFF, 0xFF80FF40).map { it.toInt() }
        rockets = List(14) { Spark(now + it * 350L, width * (.15f + .7f * Random.nextFloat()), height * (.12f + .5f * Random.nextFloat()), colours[it % 6], 14 + Random.nextInt(8)) }
        invalidate()
    }
    private fun stopRockets() { rockets = null; invalidate(); host.celebrated() }
    override fun over(c: Canvas) {
        val all = rockets ?: return
        val now = SystemClock.uptimeMillis()
        val dot = k.dp(4).toFloat()
        for (r in all) {
            val t = (now - r.at) / 1000f
            if (t < 0) { // still rising
                val up = 1 + t / .5f
                if (up > 0) { paint.color = Color.WHITE; val y = height + (r.y - height) * up; c.drawRect(r.x, y, r.x + dot, y + 3 * dot, paint) }
            } else if (t < 1.4f) {
                paint.color = r.colour; paint.alpha = (255 * (1 - t / 1.4f)).toInt()
                for (n in 0 until r.n) for (ring in 1..2) {
                    val a = n * 2 * Math.PI.toFloat() / r.n
                    val d = k.dp(95) * ring / 2f * (1 - (1 - min(1f, t)) * (1 - min(1f, t)))
                    val x = r.x + cos(a) * d; val y = r.y + sin(a) * d + k.dp(60) * t * t
                    c.drawRect(x, y, x + dot, y + dot, paint)
                }
                paint.alpha = 255
            }
        }
        if (now > all.last().at + 1500) post { if (rockets === all) stopRockets() } else postInvalidateOnAnimation()
    }
}
