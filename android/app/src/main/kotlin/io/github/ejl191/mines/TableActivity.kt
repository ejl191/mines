package io.github.ejl191.mines

import android.content.SharedPreferences
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TableLayout
import android.widget.TableRow
import android.widget.TextView
import kotlin.math.max
import kotlin.math.min

/** What the games on a table share: the window, a bar below it, saving, and statistics. */
abstract class TableActivity(private val name: Int, private val key: String) : WindowActivity() {
    protected lateinit var p: SharedPreferences
    protected lateinit var foot: LinearLayout
    protected lateinit var bar: TitleBar
    protected open val footRows = 1

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        k = Kit(this, Palette.COLOR)
        p = getSharedPreferences(key, MODE_PRIVATE)
        foot = k.row().apply { setBackgroundColor(k.pal.face); gravity = Gravity.CENTER_VERTICAL; setPadding(k.dp(6), k.dp(4), k.dp(6), k.dp(4)) }
    }
    protected fun open(content: View, vararg bars: Bar) {
        bar = titleBar(getString(name))
        desk(TableWindow(k, bar, menuBar(*bars), content, foot, footRows), false)
    }

    override fun onPause() { super.onPause(); save() }
    protected abstract fun save()
    protected fun put(edit: SharedPreferences.Editor.() -> Unit) = p.edit().apply(edit).apply()

    protected fun footButton(s: String, act: () -> Unit) = k.button(s, 16f, onClick = act).also {
        it.setPadding(k.dp(16), 0, k.dp(16), 0)
        foot.addView(it, LinearLayout.LayoutParams(WRAP, MATCH).apply { rightMargin = k.dp(6) })
    }
    protected fun footText(): TextView = k.text("", 16f).also {
        it.gravity = Gravity.END or Gravity.CENTER_VERTICAL
        foot.addView(it, LinearLayout.LayoutParams(0, MATCH, 1f).apply { rightMargin = k.dp(6) })
    }

    /** Ask who did so well. The name is offered again next time. */
    protected fun askName(title: String, text: String, then: (String) -> Unit) {
        val who = input(p.getString("name", null) ?: getSharedPreferences("mines", MODE_PRIVATE).getString("name", null) ?: Settings.NOBODY.name,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_VARIATION_PERSON_NAME, 24)
        val body = k.column(words(text), who)
        who.layoutParams = LinearLayout.LayoutParams(MATCH, k.dp(48))
        var name = ""
        show(title, body, ok(), closed = {
            name = who.text.toString().trim().ifEmpty { Settings.NOBODY.name }
            put { putString("name", name) }
            then(name)
        }) {
            who.requestFocus()
            @Suppress("DEPRECATION") window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
    }
    /** A list of the best, a row for each. [clear] forgets them all. */
    protected fun showBest(title: String, rows: () -> List<List<String>>, clear: () -> Unit) {
        val t = TableLayout(this).apply { setColumnShrinkable(1, true); setColumnStretchable(1, true) }
        fun fill() {
            t.removeAllViews()
            for (r in rows()) t.addView(TableRow(this).apply {
                r.forEachIndexed { n, s -> addView(k.text(s, 15f, scaled = true, bold = n != 1).apply { setPadding(0, k.dp(8), k.dp(if (n < r.lastIndex) 12 else 0), k.dp(8)); if (n > 1) gravity = Gravity.END }) }
            })
        }
        fill()
        val reset = k.button("Reset") {}
        show(title, t, ok(), reset to { if (reset.text == "Really?") { clear(); fill(); reset.text = "Reset" } else reset.text = "Really?"; false })
    }

    /* ---------- The best scores ---------- */

    private class Best(val score: Int, val level: Int, val name: String)
    private fun best() = (0 until PLACES).mapNotNull { n -> p.getInt("best.$n", 0).takeIf { it > 0 }?.let { Best(it, p.getInt("best.$n.level", 1), p.getString("best.$n.name", null) ?: "") } }
    private fun setBest(all: List<Best>) = put {
        for (n in 0 until PLACES) {
            val b = all.getOrNull(n)
            if (b == null) { remove("best.$n"); remove("best.$n.level"); remove("best.$n.name") }
            else { putInt("best.$n", b.score); putInt("best.$n.level", b.level); putString("best.$n.name", b.name) }
        }
    }
    protected fun showScores() = showBest("High scores", {
        listOf(listOf("", "", "Level", "Score")) + best().mapIndexed { n, b -> listOf("${n + 1}", b.name, "${b.level}", "${b.score}") }.ifEmpty { listOf(listOf("", "Nobody yet", "", "")) }
    }) { setBest(emptyList()) }
    /** The game has ended. A score that is one of the best goes in the list with a name. */
    protected fun finalScore(why: String, score: Int, level: Int, then: () -> Unit) {
        val place = best().count { it.score >= score }
        val text = "$why\n\nYou reached level $level and scored $score."
        if (score > 0 && place < PLACES) askName("Game over", "$text That is one of the best $PLACES. Please type your name.") { name ->
            setBest((best().take(place) + Best(score, level, name) + best().drop(place)).take(PLACES))
            then()
            showScores()
        } else tell("Game over", text) { then() }
    }

    /* ---------- Statistics, kept apart for each kind of game, such as a difficulty ---------- */

    protected fun got(what: String, kind: String = ALL) = p.getInt("$what.$kind", 0)
    protected fun SharedPreferences.Editor.add(what: String, kind: String = ALL, n: Int = 1) = putInt("$what.$kind", got(what, kind) + n)
    protected fun SharedPreferences.Editor.most(what: String, kind: String = ALL, n: Int) = putInt("$what.$kind", max(got(what, kind), n))
    /** The smallest so far; it is there only once there has been one. */
    protected fun SharedPreferences.Editor.least(what: String, kind: String = ALL, n: Int) = putInt("$what.$kind", min(p.getInt("$what.$kind", n), n))

    /** A game was won or lost. */
    protected fun record(won: Boolean, kind: String = ALL, more: SharedPreferences.Editor.() -> Unit = {}) = put {
        val run = got("run", kind).let { if (won) max(it, 0) + 1 else min(it, 0) - 1 }
        putInt("run.$kind", run)
        add(if (won) "wins" else "losses", kind)
        most(if (won) "bestRun" else "worstRun", kind, if (won) run else -run)
        more()
    }

    /** A line of the statistics: its name, what it is made of, and how it reads for one kind of game. */
    protected class Line(val name: String, vararg val made: String, val show: (String) -> String)
    protected fun line(name: String, what: String) = Line(name, what) { "${got(what, it)}" }
    /** A line that is blank until there is something to show. */
    protected fun lineIfAny(name: String, what: String, show: (Int) -> String = { "$it" }) = Line(name, what) { if (p.contains("$what.$it")) show(got(what, it)) else "-" }
    protected val wins = line("Wins", "wins")
    protected val losses = line("Losses", "losses")
    protected fun share(part: Int, all: Int) = if (all == 0) "0%" else "${part * 100L / all}%"
    protected val rate = Line("Win rate") { share(got("wins", it), got("wins", it) + got("losses", it) + got("draws", it)) }
    protected val streaks = listOf(
        line("Most wins in a row", "bestRun"), line("Most losses in a row", "worstRun"),
        Line("Now", "run") { got("run", it).let { n -> if (n > 0) "$n won" else if (n < 0) "${-n} lost" else "0" } },
    )

    protected fun showStatistics(lines: List<Line>, kinds: List<Pair<String, String>> = listOf(ALL to ""), note: String? = GIVEN_UP, onReset: () -> Unit = {}) {
        val size = if (kinds.size > 3) 12.5f else 14f
        fun fill(t: TableLayout) {
            t.removeAllViews()
            fun row(name: String, bold: Boolean = false, value: (Pair<String, String>) -> String) = t.addView(TableRow(this).apply {
                addView(k.text(name, size, scaled = true).apply { setPadding(0, k.dp(7), k.dp(6), k.dp(7)) })
                for (kind in kinds) addView(k.text(value(kind), size, scaled = true, bold = bold).apply { gravity = Gravity.END; setPadding(k.dp(4), k.dp(7), k.dp(4), k.dp(7)) })
            })
            if (kinds.size > 1) row("", true) { it.second }
            for (l in lines) row(l.name) { l.show(it.first) }
        }
        val t = TableLayout(this).apply { setColumnShrinkable(0, true); setColumnStretchable(0, true); fill(this) }
        val body = k.column().apply {
            addView(t, MATCH, WRAP)
            note?.let { addView(k.text(it, 13f, scaled = true, bold = false).apply { setPadding(0, k.dp(8), 0, k.dp(6)) }, MATCH, WRAP) }
        }
        val reset = k.button("Reset") {}
        show("Statistics", body, ok(), reset to {
            if (reset.text == "Really?") {
                put { for ((kind, _) in kinds) for (l in lines) for (what in l.made) remove("$what.$kind") }
                onReset()
                fill(t); reset.text = "Reset"
            } else reset.text = "Really?"
            false
        })
    }

    protected companion object {
        const val ALL = "all"
        private const val PLACES = 5
        const val GIVEN_UP = "Giving up a game you have begun counts as a loss."
    }
}
