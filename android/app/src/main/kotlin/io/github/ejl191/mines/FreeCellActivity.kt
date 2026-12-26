package io.github.ejl191.mines

import android.annotation.SuppressLint
import android.app.Dialog
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.text.InputType
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import io.github.ejl191.mines.Pips.stamp
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/** FreeCell, with the menus, messages and numbered deals that Windows gave it. */
class FreeCellActivity : CardActivity(R.string.freecell, "freecell", true), FreeCellStage.Host {
    override lateinit var game: FreeCell
    override lateinit var table: FreeCellStage
    private lateinit var undo: TextView
    private lateinit var status: TextView

    private val messages get() = p.getBoolean("messages", true)
    private val quick get() = p.getBoolean("quick", false)
    override val doubleTap get() = p.getBoolean("double", true)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        game = FreeCell.load(p.getString("game", null)) ?: any()
        table = FreeCellStage(k, look, this).apply { contentDescription = "Card table" }
        undo = footButton("Undo") { undo() }
        status = footText()
        open(table, Bar("Game", gameMenu), Bar("Phone", listOf(bigPrint)), Bar("Help", helpMenu))
        refresh()
    }
    override fun save() = put { putString("game", game.save()) }

    private fun any() = FreeCell.deal(Random.nextInt(1, FreeCell.LAST + 1))
    private fun deal(g: FreeCell) {
        game = g
        table.dealt()
        refresh()
        save()
    }
    private fun refresh() {
        bar.name = "FreeCell Game #${game.number}"
        undo.isEnabled = game.canUndo
        status.text = "Cards left: ${game.left}"
    }

    /** Playing the same number again does not count, as in the original. */
    private fun count(won: Boolean) {
        if (p.getInt("last", 0) == game.number) return
        put { putInt("last", game.number) }
        record(won)
        if (won) sessionWins++ else sessionLosses++
    }
    /** Do something that ends this game, once the player has agreed to give it up. */
    private fun leave(then: () -> Unit) {
        if (!game.started || game.won || game.choices() == 0) then()
        else ask("FreeCell", "Do you want to resign this game?") { count(false); then() }
    }

    override fun moved() {
        table.arrange(if (quick) 0 else 160)
        refresh()
        save()
        if (game.won) { count(true); after { over("Congratulations, you win!", "Select game", false) { again -> if (again) select() else deal(any()) } } }
        else when (game.choices()) {
            0 -> { count(false); after { over("Sorry, you lose. There are no more legal moves.", "Same game", true) { again -> deal(if (again) game.restart() else any()) } } }
            1 -> bar.flash()
        }
    }
    /** Once the cards have landed. */
    private fun after(then: () -> Unit) {
        val g = game; val n = g.moves
        later.postDelayed({ if (game === g && g.moves == n) then() }, max(0, table.restsAt - android.os.SystemClock.uptimeMillis()) + 400)
    }
    private fun over(text: String, choice: String, chosen: Boolean, again: (Boolean) -> Unit) {
        var on = chosen; var yes = false
        show("Game over", k.column(words("$text\n\nDo you want to play again?"), check(choice, on) { on = it }),
            k.button("Yes") {} to { yes = true; true }, k.button("No") {} to { true }, closed = { if (yes) again(on) })
    }
    private fun undo() { if (game.undo()) moved() }

    /** The player tapped one pile and then another. */
    override fun send(from: Int, to: Int) {
        val g = game
        when (to) {
            in FreeCell.HOMES -> { val home = g.home(from); if (home != null) go(from, 1, home) else refuse() }
            in FreeCell.CELLS -> if (g.fits(from, 1, to)) go(from, 1, to) else refuse()
            else -> {
                val gap = g.piles[to].isEmpty()
                val n = if (gap) min(g.run(from), g.room(to)) else g.wanted(from, to)
                if (n == 0) refuse()
                else if (n > g.room(to)) tooMany(n, to)
                else if (gap && n > 1) {
                    var chosen = 0
                    var box: Dialog? = null
                    show("Move to Empty Column...", k.column().apply {
                        for ((text, many) in listOf("Move column" to n, "Move single card" to 1)) addView(k.button(text) { chosen = many; box?.dismiss() }, LinearLayout.LayoutParams(MATCH, k.dp(50)).apply { bottomMargin = k.dp(10) })
                    }, cancel(), closed = { if (chosen > 0) go(from, chosen, to) }) { box = this }
                } else go(from, n, to)
            }
        }
    }
    private fun go(from: Int, count: Int, to: Int) { if (game.move(from, count, to)) moved() }
    private fun refuse() { if (messages) tell("FreeCell", "That move is not allowed.") }
    override fun tooMany(count: Int, to: Int) {
        if (messages) tell("FreeCell", "That move requires moving $count cards. You only have enough free space to move ${game.room(to).let { if (it == 1) "1 card" else "$it cards" }}.")
    }

    private fun select() {
        val box = input("${Random.nextInt(1, FreeCell.LAST + 1)}", InputType.TYPE_CLASS_NUMBER, 7)
        val body = k.column(words("Select a game number from 1 to ${"%,d".format(FreeCell.LAST)}."), box)
        box.layoutParams = LinearLayout.LayoutParams(MATCH, k.dp(48))
        var number = 0
        show("Game Number", body, k.button("OK") {} to {
            number = box.text.toString().toIntOrNull()?.takeIf { it in 1..FreeCell.LAST } ?: 0
            if (number == 0) { box.setText(""); box.hint = "1 to ${FreeCell.LAST}" }
            number > 0
        }, cancel(), closed = { if (number > 0) deal(FreeCell.deal(number)) }) {
            box.requestFocus()
            window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        }
    }

    private fun showStatistics() {
        fun session(it: String) = it == SESSION
        showStatistics(
            listOf(
                Line("Won") { if (session(it)) "$sessionWins" else "${got("wins", it)}" }, Line("Lost") { if (session(it)) "$sessionLosses" else "${got("losses", it)}" },
                Line("Win rate", "wins", "losses") { if (session(it)) share(sessionWins, sessionWins + sessionLosses) else rate.show(it) },
            ) + streaks.map { l -> Line(l.name, *l.made) { if (session(it)) "" else l.show(it) } },
            listOf(SESSION to "This session", ALL to "Total"),
            "Resigning counts as a loss. Playing the same number again does not count.",
        ) { sessionWins = 0; sessionLosses = 0 }
    }
    private fun showOptions() {
        var a = messages; var b = quick; var c = doubleTap
        show("FreeCell Options", k.column(
            check("Display messages on illegal moves", a) { a = it }, check("Quick play (no animation)", b) { b = it },
            check("Double tap moves card to free cell", c) { c = it },
        ), ok { put { putBoolean("messages", a); putBoolean("quick", b); putBoolean("double", c) } }, cancel())
    }

    internal val gameMenu = listOf(
        Item("New Game") { leave { deal(any()) } },
        Item("Select Game...") { leave { select() } },
        Item("Restart Game", can = { game.started }) { leave { deal(game.restart()) } }, null,
        Item("Statistics...") { showStatistics() },
        Item("Options...") { showOptions() }, null,
        Item("Undo", can = { game.canUndo }) { undo() }, null,
        Item("Exit") { finish() },
    )
    private val helpMenu = listOf(
        Item("How to play") {
            guide("Build each suit from ace to king on the four home cells at the top right. In the columns, build down in alternate colours.",
                "Free cells" to "The four places at the top left hold any one card each.",
                "Drag" to "Move a card, or a run of cards.",
                "Tap, tap" to "Or tap a card, then where it should go.",
                "Double tap" to "Send a card to a free cell.",
                "Hold" to "See the whole of a covered card.",
                end = "Cards really move one at a time, so how many can go together depends on how many places are empty. Cards you no longer need go home by themselves. The title flashes when only one move is left.")
        },
        Item("About the numbers") {
            tell("Game numbers", "Each number is always the same deal, and the same one that Windows gives. The first Windows version had 1 to 32,000, and only one of those, #11982, has never been won. Windows XP went up to 1,000,000.")
        }, null,
        Item("About FreeCell...") { about("FreeCell", Program.FREECELL, "A phone-sized tribute to the FreeCell that came with Windows. Unofficial, and not connected with Microsoft.") },
    )

    private companion object {
        const val SESSION = "session"
        /** Since the app was started. */
        var sessionWins = 0
        var sessionLosses = 0
    }
}

/** Free cells at the left, home cells at the right, the king between them, and eight columns below. */
@SuppressLint("ViewConstructor")
class FreeCellStage(k: Kit, look: Look, private val host: Host) : PileStage(k, look) {
    interface Host { val game: FreeCell; val doubleTap: Boolean; fun moved(); fun send(from: Int, to: Int); fun tooMany(count: Int, to: Int) }
    private val game get() = host.game
    override val piles get() = game.piles
    override val columns = FreeCell.COLUMNS
    override val peeks = true
    override val deep = true

    private val gap get() = k.dp(3).toFloat()
    override fun cardWidth(w: Int, h: Int) =
        if (side) min((w - 13 * gap) / 12, h * .25f * 71 / 96).toInt()
        else min(min((w - k.dp(44)) / 8f, h * .2f * 71 / 96), k.dp(100).toFloat()).toInt()
    private fun column(n: Int) = if (side) across(n + 2, 12, .3f) else across(n, 8, .35f)
    private val rowTop get() = 2 * gap + art.h + k.dp(12)

    override fun corner(pile: Int): Pair<Float, Float> {
        val second = 3 * gap + art.h
        return when (pile) {
            in FreeCell.CELLS -> if (side) across(pile % 2, 12, .3f) to if (pile < 2) 2 * gap else gap + second else column(0) + pile * art.w to 2 * gap
            in FreeCell.HOMES -> (pile - FreeCell.HOMES.first).let { if (side) across(10 + it % 2, 12, .3f) to if (it < 2) 2 * gap else gap + second else column(7) - (3 - it) * art.w to 2 * gap }
            else -> column(pile - FreeCell.COLUMNS.first) to if (side) 2 * gap else rowTop
        }
    }
    override fun lift(pile: Int, index: Int) = game.lift(pile, index)
    override fun fits(from: Int, count: Int, to: Int) = game.fits(from, count, to)
    override fun drop(from: Int, count: Int, to: Int) { choose(-1); if (game.move(from, count, to)) host.moved() }
    override fun refused(from: Int, count: Int, to: Int) { choose(-1); if (game.belongs(from, count, to)) host.tooMany(count, to) }

    /* ---------- Tapping one pile and then another ---------- */

    private var chosen = -1
    private fun choose(pile: Int) { chosen = pile; marked = if (pile < 0) emptySet() else setOf(piles[pile].last().id) }
    fun dealt() { choose(-1); restyle() }

    override fun tap(pile: Int, index: Int) {
        val from = chosen
        if (from >= 0) { choose(-1); if (from != pile) host.send(from, pile) }
        else if (!game.won && pile !in FreeCell.HOMES && piles[pile].isNotEmpty()) choose(pile)
    }
    override fun tapTwice(pile: Int): Boolean {
        if (!host.doubleTap || !game.toCell(pile)) return false
        choose(-1)
        host.moved()
        return true
    }

    override fun lay(): List<Spot> = buildList {
        // Cards that go home by themselves follow the move, one after another.
        val late = game.homeward.withIndex().associate { (n, c) -> c.id to 160L + 90 * n }
        for (pile in FreeCell.CELLS + FreeCell.HOMES) corner(pile).let { (x, y) -> piles[pile].forEachIndexed { n, card -> add(Spot(card, x, y, pile, n, late[card.id] ?: 0)) } }
        for (pile in FreeCell.COLUMNS) corner(pile).let { (x, y) -> fan(pile, y, height - y - gap, k.line.toFloat(), this, x, most = if (side) art.show.toFloat() else max(art.show.toFloat(), art.h * .64f)) }
    }

    /* ---------- The king, who watches the play ---------- */

    private var way = 1
    override fun intercept(e: MotionEvent): Boolean {
        val now = if (e.x < width / 2f) -1 else 1
        if (now != way) { way = now; invalidate() }
        return false
    }
    override fun under(c: Canvas) {
        for (pile in FreeCell.CELLS + FreeCell.HOMES) corner(pile).let { (x, y) -> c.slot(x, y) }
        for (pile in FreeCell.COLUMNS) if (piles[pile].isEmpty()) corner(pile).let { (x, y) -> c.slot(x, y) }
        val s = max(1, k.dp(26) / Pips.FIGURE_W)
        val rows = Pips.king(way).take(25)
        val w = Pips.FIGURE_W * s; val h = rows.size * s
        // Between the cells, or under the free cells when the phone is on its side.
        val x = if (side) (corner(0).first + corner(1).first + art.w - w) / 2 else (width - w) / 2f
        val y = if (side) corner(2).second + art.h + k.dp(14) else 2 * gap + (art.h - h) / 2f
        val m = k.line * 2f
        paint.color = 0xFF004000.toInt(); c.drawRect(x - 2 * m, y - 2 * m, x + w + m, y + h + m, paint)
        paint.color = 0xFF40C040.toInt(); c.drawRect(x - m, y - m, x + w + 2 * m, y + h + 2 * m, paint)
        paint.color = Stage.GREEN; c.drawRect(x - m, y - m, x + w + m, y + h + m, paint)
        c.stamp(rows, x.toInt(), y.toInt(), s, ink = Pips.ink(Suit.DIAMONDS))
    }
    /** When every card is home, the king fills the table. */
    override fun over(c: Canvas) {
        if (!game.won || moving) return
        val top = if (side) 0f else rowTop
        val s = max(1f, min(width * .8f / Pips.FIGURE_W, (height - top) * .8f / Pips.FIGURE_H)).toInt()
        val w = Pips.FIGURE_W * s; val h = Pips.FIGURE_H * s
        val x = (width - w) / 2; val y = (top + (height - top - h) / 2).toInt()
        paint.style = Paint.Style.FILL; paint.color = Color.WHITE
        c.drawRect(x - 2f * s, y - 2f * s, x + w + 2f * s, y + h + 1f * s, paint)
        c.stamp(Pips.king(0), x, y, s, ink = Pips.ink(Suit.DIAMONDS))
    }
}
