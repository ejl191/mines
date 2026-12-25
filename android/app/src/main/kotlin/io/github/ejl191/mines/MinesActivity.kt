package io.github.ejl191.mines

import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import kotlin.math.max
import kotlin.math.min

/** Minesweeper. */
class MinesActivity : WindowActivity(), BoardView.Host {
    internal lateinit var set: Settings
    override lateinit var game: Game
    override var flagMode = false

    private lateinit var status: StatusPanel
    private lateinit var tools: ToolsPanel
    internal lateinit var board: BoardView
    private val sound = Sound { set.sound }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        set = Settings(getSharedPreferences("mines", MODE_PRIVATE))
        val old = set.loadGame()
        game = old ?: Game(set.field)
        banked = if (old != null) set.millis else 0
        build()
    }

    override fun onPause() { super.onPause(); save() }
    override fun onDestroy() { sound.release(); super.onDestroy() }

    /* ---------- The screen ---------- */

    /** Builds everything again; choosing Color changes every part of it. */
    private fun build() {
        k = Kit(this, if (set.color) Palette.COLOR else Palette.MONO)
        status = StatusPanel(k, ::newGame)
        board = BoardView(this, set, k.pal, this).apply { contentDescription = "Minefield" }
        tools = ToolsPanel(k, { flagMode = it; refresh() }, { if (SystemClock.elapsedRealtime() - overAt > 350) newGame() }, { board.zoomBy(it) })
        val title = titleBar(getString(R.string.mines))
        val menus = menuBar(Bar("Game", gameMenu), Bar("Phone", phoneMenu), Bar("Help", helpMenu))
        desk(GameWindow(k, title, menus, status, board, tools), true)
        refresh()
    }

    private fun refresh() {
        status.left.value = game.minesLeft
        tools.show(flagMode, when (game.status) {
            Status.WON -> "Cleared in ${seconds()} s"
            Status.LOST -> "Boom!" + when (val n = game.wrongFlags) { 0 -> ""; 1 -> "\n1 wrong flag"; else -> "\n$n wrong flags" }
            else -> null
        })
        pressing(false)
        syncClock()
        board.invalidate()
    }

    /* ---------- Playing ---------- */

    private var overAt = 0L

    private fun newGame() {
        val same = game.field == set.field
        game = Game(set.field)
        banked = 0; since = 0
        flagMode = false
        if (!same) board.newField()
        refresh()
        save()
    }
    private fun choose(level: Level) { set.level = level; newGame() }
    private fun save() = set.saveGame(game, millis())

    override fun act(flag: Boolean, i: Int): Boolean {
        val changed = when {
            game[i] == Cell.OPEN -> game.chord(i)
            flag -> game.mark(i, set.marks)
            else -> game.dig(i)
        }
        if (!changed) return false
        if (game.over) finishGame()
        refresh()
        save()
        return true
    }

    private fun finishGame() {
        banked = millis(); since = 0
        overAt = SystemClock.elapsedRealtime()
        if (game.status == Status.LOST) {
            sound.lose(); buzz(set.vibrate, 0, 60, 40, 160)
            // Opening around a number can set off a mine that is off the screen.
            board.reveal(game.detonated.first())
            return
        }
        sound.win(); buzz(set.vibrate, 0, 30, 50, 30, 50, 30)
        val level = set.level
        val secs = seconds()
        if (level.field != null && secs < set.best(level).secs) {
            // Kept at once, so leaving before typing a name does not lose it.
            set.setBest(level, Record(secs, set.name))
            later.postDelayed({ showRecord(level, secs) }, 700)
        }
    }

    override fun pressing(down: Boolean) {
        status.mood = when {
            game.status == Status.WON -> Mood.COOL
            game.status == Status.LOST -> Mood.DEAD
            down -> Mood.OOH
            else -> Mood.SMILE
        }
    }

    override fun zoomed() = tools.canZoom(board.canZoomOut, board.canZoomIn)

    /** Show what the finger is covering. */
    override fun held(cell: Cell, x: Float, y: Float) {
        buzz(set.vibrate, 0, 25)
        val p = when (cell) { Cell.FLAG -> Picture.FLAG; Cell.QUESTION -> Picture.QUESTION; else -> return }
        val size = k.dp(64)
        val at = IntArray(2).also { board.getLocationInWindow(it) }
        val base = IntArray(2).also { root.getLocationInWindow(it) }
        val pop = k.picture(Art.picture(p, k.dp(48), k.pal)).apply {
            background = k.raised(3)
            scaleType = android.widget.ImageView.ScaleType.CENTER
            measure(View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY))
            layout(0, 0, size, size)
            translationX = (at[0] - base[0] + x - size / 2).coerceIn(0f, max(0, root.width - size).toFloat())
            translationY = max(0f, at[1] - base[1] + y - k.dp(76))
            scaleX = .4f; scaleY = .4f
        }
        root.overlay.add(pop)
        pop.animate().scaleX(1f).scaleY(1f).translationYBy(-k.dp(24).toFloat()).setDuration(180).withEndAction {
            pop.animate().alpha(0f).setStartDelay(220).setDuration(150).withEndAction { root.overlay.remove(pop) }
        }
    }

    /* ---------- Clock: runs only while the field is on screen ---------- */

    private var banked = 0L
    private var since = 0L

    private fun millis() = banked + if (since > 0) SystemClock.elapsedRealtime() - since else 0
    internal fun seconds() = if (game.status == Status.READY) 0 else min(999, 1 + (millis() / 1000).toInt())

    private val beat = object : Runnable {
        override fun run() {
            later.removeCallbacks(this)
            val s = seconds()
            if (since > 0 && s > status.time.value && s > 1) sound.tick()
            if (s != status.time.value || s == 0) status.time.value = s
            if (since > 0) later.postDelayed(this, 1000 - millis() % 1000)
        }
    }
    override fun syncClock() {
        val run = game.status == Status.PLAYING && awake && dialogs == 0
        if (run && since == 0L) since = SystemClock.elapsedRealtime()
        else if (!run && since > 0) { banked = millis(); since = 0 }
        beat.run()
    }

    /* ---------- Menus: Game is the original's, Phone is new ---------- */

    private fun level(l: Level, name: String = l.label) = Item(name, { set.level == l }) { choose(l) }
    private fun hold(name: String, ms: Int) = Item(name, { set.hold == ms }) { set.hold = ms }

    internal val gameMenu = listOf(
        Item("New") { newGame() }, null,
        level(Level.BEGINNER), level(Level.INTERMEDIATE), level(Level.EXPERT),
        Item("Custom...", { set.level == Level.CUSTOM }) { showCustom() }, null,
        Item("Marks (?)", { set.marks }) { set.marks = !set.marks },
        Item("Color", { set.color }) { set.color = !set.color; build() },
        Item("Sound", { set.sound }) { set.sound = !set.sound; sound.tick() }, null,
        Item("Best times...") { showBest() }, null,
        Item("Exit") { finish() },
    )
    internal val phoneMenu = listOf(
        Item("Fit field to screen") { board.fitToScreen() },
        Item("Turn field with phone", { set.turn }) { set.turn = !set.turn; board.requestLayout() },
        Item("Vibrate", { set.vibrate }) { set.vibrate = !set.vibrate; buzz(set.vibrate, 0, 25) }, null,
        hold("Quick hold", 200), hold("Normal hold", 300), hold("Slow hold", 500),
    )
    internal val helpMenu = listOf(
        Item("How to play") { showHelp() }, null,
        Item("About Minesweeper...") { showAbout() },
    )
    /* ---------- Dialogs ---------- */

    private fun showCustom() {
        val f = set.field
        val names = listOf("Height" to f.h, "Width" to f.w, "Mines" to f.mines)
        val boxes = names.map { (name, v) -> input("$v", InputType.TYPE_CLASS_NUMBER, 3).apply { gravity = Gravity.CENTER; contentDescription = name } }
        val hints = names.map { k.text("", 13f, scaled = true, bold = false).apply { gravity = Gravity.CENTER } }
        fun value(n: Int) = boxes[n].text.toString().toIntOrNull() ?: 0
        fun field() = Field.custom(value(1), value(0), value(2))
        fun hint() {
            hints[0].text = "${Field.HEIGHTS.first} to ${Field.HEIGHTS.last}"
            hints[1].text = "${Field.WIDTHS.first} to ${Field.WIDTHS.last}"
            hints[2].text = field().let { "${Field.MIN_MINES} to ${Field.maxMines(it.w, it.h)}" }
        }
        fun step(n: Int, by: Int) {
            val want = listOf(0, 1, 2).map { value(it) + if (it == n) by else 0 }
            Field.custom(want[1], want[0], want[2]).run { listOf(h, w, mines) }.forEachIndexed { j, v -> if (value(j) != v) boxes[j].setText("$v") }
        }
        val lying = resources.displayMetrics.run { widthPixels > heightPixels }
        val body = LinearLayout(this).apply { orientation = if (lying) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL }
        names.forEachIndexed { n, (name, _) ->
            val label = k.text(name, 16f, scaled = true)
            fun stepper(s: String, by: Int) = k.button(s, 22f, if (by < 0) "Less ${name.lowercase()}" else "More ${name.lowercase()}") { step(n, by) }
                .also { repeats(it) { step(n, by) } }
            val row = k.row().apply {
                gravity = Gravity.CENTER_VERTICAL
                if (!lying) addView(label, k.dp(72), WRAP)
                addView(stepper("\u2212", -1), k.dp(46), k.dp(46))
                addView(boxes[n], LinearLayout.LayoutParams(0, k.dp(46), 1f))
                addView(stepper("+", 1), k.dp(46), k.dp(46))
            }
            val group = k.column().apply {
                if (lying) addView(label.apply { setPadding(0, 0, 0, k.dp(6)) })
                addView(row, MATCH, WRAP)
                addView(hints[n].apply { setPadding(k.dp(if (lying) 0 else 72), k.dp(3), 0, k.dp(10)) }, MATCH, WRAP)
            }
            body.addView(group, if (lying) LinearLayout.LayoutParams(0, WRAP, 1f).apply { if (n > 0) leftMargin = k.dp(18) } else LinearLayout.LayoutParams(MATCH, WRAP))
            boxes[n].addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) = hint()
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            })
        }
        hint()
        show("Custom field", body, ok { set.custom = field(); choose(Level.CUSTOM) }, k.button("Cancel") {} to { true }, width = if (lying) 600 else 360) {
            window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        }
    }

    /** Holding the button keeps going. */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun repeats(b: View, step: () -> Unit) {
        val again = object : Runnable { override fun run() { step(); later.postDelayed(this, 60) } }
        b.setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_DOWN) later.postDelayed(again, 400)
            if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) later.removeCallbacks(again)
            false
        }
    }

    private fun showRecord(level: Level, secs: Int) {
        val who = input(set.name, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_VARIATION_PERSON_NAME, 24)
        val body = k.column().apply {
            addView(k.text("You have the fastest time for ${level.label.lowercase()} level. Please type your name.", 16f, scaled = true).apply { setPadding(0, 0, 0, k.dp(12)) })
            addView(who, MATCH, k.dp(48))
        }
        show("New record", body, ok {
            set.name = who.text.toString().trim().ifEmpty { Settings.NOBODY.name }
            set.setBest(level, Record(secs, set.name))
            showBest()
        }) {
            who.requestFocus()
            window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
    }

    private fun showBest() {
        val levels = Level.entries.filter { it.field != null }
        val rows = levels.map { listOf(k.text("${it.label}:", 14f, scaled = true), k.text("", 15f, scaled = true), k.text("", 15f, scaled = true)) }
        fun fill() = levels.forEachIndexed { n, l ->
            val b = set.best(l)
            rows[n][1].text = "${b.secs} seconds"
            rows[n][2].text = b.name
        }
        fill()
        val body = android.widget.TableLayout(this).apply {
            setColumnShrinkable(2, true); setColumnStretchable(2, true)
            for (r in rows) addView(android.widget.TableRow(context).apply {
                r.forEach { it.setPadding(0, k.dp(9), k.dp(12), k.dp(9)); addView(it) }
                r[1].gravity = Gravity.END
            })
        }
        val reset = k.button("Reset scores") {}
        show("Fastest mine sweepers", body, ok(), reset to {
            if (reset.text == REALLY) { set.resetBest(); fill(); reset.text = "Reset scores" } else reset.text = REALLY
            false
        })
    }

    private fun showHelp() {
        fun para(s: String) = k.text(s, 15f, scaled = true, bold = false).apply { setPadding(0, 0, 0, k.dp(12)) }
        val body = k.column(para("Open every square that has no mine. A number says how many mines touch that square."))
        for ((touch, does) in listOf(
            "Tap" to "Open a square.",
            "Hold" to "Plant a flag. Hold again for a question mark, and again to clear it.",
            "Tap a number" to "Once its flags are all placed, open the rest of the squares around it. A wrong flag here sets off a mine.",
            "Dig / Flag" to "Swap what tap and hold do.",
            "Drag, pinch" to "Move around and zoom a big field.",
            "Smiley" to "Start again.",
            "After a bang" to "The mine on red is the one that went off. A crossed-out mine is a flag you put on a safe square.",
        )) body.addView(k.row().apply {
            isBaselineAligned = true
            addView(k.text(touch, 15f, scaled = true), k.dp(104), WRAP)
            addView(para(does).apply { setPadding(0, 0, 0, k.dp(9)) }, LinearLayout.LayoutParams(0, WRAP, 1f))
        })
        body.addView(para("The clock starts on your first square and stops whenever you leave the game. Your field is kept until you come back."))
        show("How to play", body, ok())
    }

    private fun showAbout() {
        val icon = android.widget.ImageView(this).apply { setImageBitmap(Art.tile(Art.Tile.MINE, k.dp(56), k.pal)) }
        val body = k.row().apply {
            addView(icon, k.dp(56), k.dp(56))
            addView(k.text("A phone-sized tribute to the Minesweeper that came with Windows 3.1. Unofficial, and not connected with Microsoft.", 15f, scaled = true, bold = false)
                .apply { setPadding(k.dp(14), 0, 0, k.dp(8)) }, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        show("About Minesweeper", body, ok())
    }

    private companion object { const val REALLY = "Really reset?" }
}
