package io.github.ejl191.mines

import android.annotation.SuppressLint
import android.app.Dialog
import android.graphics.Canvas
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.min

/** Klotski, from the third Windows Entertainment Pack. */
class KlotskiActivity : TableActivity(R.string.klotski, "klotski"), KlotskiView.Host {
    override lateinit var game: Klotski
    internal lateinit var board: KlotskiView
    private lateinit var undo: TextView
    private lateinit var status: TextView

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        game = Klotski.load(p.getString("game", null)) ?: Klotski(0)
        board = KlotskiView(k, this).apply { contentDescription = "Klotski board" }
        footButton("Restart") { restart() }
        undo = footButton("Undo") { undo() }
        status = footText().apply { maxLines = 2 }
        open(board, Bar("Game", gameMenu), Bar("Level", levelMenu), Bar("Help", helpMenu))
        refresh()
    }
    override fun save() = put { putString("game", game.save()) }
    private fun best(n: Int) = if (p.contains("best.$n")) got("best", "$n") else null
    private fun refresh() {
        undo.isEnabled = game.moves > 0 && !game.won
        status.text = "${game.number + 1}. ${game.level.name}"
        board.invalidate()
    }
    private fun go(n: Int) { game = Klotski(n); board.fresh(); refresh(); save() }
    private fun restart() {
        if (game.moves < 20 || game.won) go(game.number) else ask("Klotski", "Do you want to put the blocks back to where they started?") { go(game.number) }
    }
    private fun undo() { if (game.undo()) { board.fresh(); refresh(); save() } }

    override fun moved() {
        refresh(); save()
        val g = game
        if (!g.won) return
        val before = best(g.number)
        if (!g.counted) { g.counted = true; put { least("best", "${g.number}", g.moves) }; save() }
        later.postDelayed({
            if (game !== g) return@postDelayed
            val how = if (g.moves <= g.level.best) "That is the fewest there can be!" else "It can be done in ${g.level.best}." + if (before != null && g.moves < before) " Your best before was $before." else ""
            val text = "You got the big block out in ${g.moves} moves. $how"
            if (g.number < Klotski.LEVELS.lastIndex) ask("Klotski", "$text\n\nGo on to ${Klotski.LEVELS[g.number + 1].name}?") { go(g.number + 1) } else tell("Klotski", text)
        }, 900)
    }

    private fun choose() {
        val list = k.column()
        var box: Dialog? = null
        Klotski.LEVELS.forEachIndexed { n, l ->
            list.addView(k.text("${if (best(n) != null) "✓ " else ""}${n + 1}. ${l.name}\nFewest moves ${l.best}${best(n)?.let { ", yours $it" } ?: ""}", 15f, scaled = true, bold = n == game.number).apply {
                minimumHeight = k.dp(48); setPadding(k.dp(8), k.dp(5), k.dp(8), k.dp(5)); k.highlight(this)
                setOnClickListener { box?.dismiss(); go(n) }
            }, MATCH, WRAP)
        }
        show("Levels", list, cancel()) { box = this }
    }
    private val gameMenu = listOf(
        Item("Restart") { restart() },
        Item("Undo", can = { game.moves > 0 && !game.won }) { undo() }, null,
        Item("Forget best results...") { ask("Klotski", "Do you want to forget your best result for every level?") { put { for (n in Klotski.LEVELS.indices) remove("best.$n") } } }, null,
        Item("Exit") { finish() },
    )
    private val levelMenu = listOf(
        Item("Choose...") { choose() }, null,
        Item("Next", can = { game.number < Klotski.LEVELS.lastIndex }) { go(game.number + 1) },
        Item("Previous", can = { game.number > 0 }) { go(game.number - 1) },
    )
    private val helpMenu = listOf(
        Item("How to play") {
            guide("Get the big red block out through the gap at the bottom.",
                "Drag" to "Slide a block into the empty space. It follows your finger, round corners too, but can't jump over others.",
                "Moves" to "Sliding one block is one move, however far it goes. Only the red block can go through the gap.",
                "Undo" to "Goes back as far as you like.",
                "Level" to "There are ${Klotski.LEVELS.size}, from easy to very hard. You can start any of them.",
                end = "Red Donkey is the famous old puzzle, which takes at least 81 moves. The other levels were made for this app.")
        }, null,
        Item("About Klotski...") { about("Klotski", Program.KLOTSKI, "A phone-sized tribute to the Klotski that came in a Windows Entertainment Pack, with levels of its own. Unofficial, and not connected with Microsoft.") },
    )
}

@SuppressLint("ViewConstructor")
class KlotskiView(k: Kit, private val host: Host) : Scene(k) {
    interface Host { val game: Klotski; fun moved() }
    private val game get() = host.game
    private val wood get() = k.dp(14)
    private val cell: Float get() {
        val w = width - 2 * wood - k.dp(if (side) 220 else 20); val h = height - 2 * wood - k.dp(if (side) 34 else 92)
        return min(min(w.toFloat() / game.level.width, h.toFloat() / game.level.height), k.dp(110).toFloat()).toInt().coerceAtLeast(1).toFloat()
    }
    private val boardX get() = ((width - cell * game.level.width) / 2).toInt().toFloat()
    private val boardY get() = ((height - cell * game.level.height) / 2).toInt() + k.dp(if (side) -8 else 14).toFloat()
    /** The middle of a square, which may be outside. */
    fun middle(x: Int, y: Int) = boardX + (x + .5f) * cell to boardY + (y + .5f) * cell

    /** The block under the finger, where it began, and how far from its square it is drawn. */
    private var held = -1
    private var baseX = 0; private var baseY = 0
    private var downX = 0f; private var downY = 0f
    private var offX = 0f; private var offY = 0f
    private var wantX = 0f; private var wantY = 0f
    private var out = 0L
    fun fresh() { held = -1; offX = 0f; offY = 0f; wantX = 0f; wantY = 0f; loose = -1; out = 0; invalidate() }
    /** The block on its way back to its square after being let go. */
    private var loose = -1

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val g = game
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val x = Math.floor(((e.x - boardX) / cell).toDouble()).toInt(); val y = Math.floor(((e.y - boardY) / cell).toDouble()).toInt()
                held = if (g.won) -1 else g.blocks.indices.firstOrNull { b -> g.blocks[b].cells.any { (cx, cy) -> g.x(b) + cx == x && g.y(b) + cy == y } } ?: -1
                if (held >= 0) { baseX = g.x(held); baseY = g.y(held); downX = e.x; downY = e.y; offX = 0f; offY = 0f; wantX = 0f; wantY = 0f; loose = -1 }
            }
            MotionEvent.ACTION_MOVE -> if (held >= 0) {
                for (n in 0 until e.historySize) follow(e.getHistoricalX(n), e.getHistoricalY(n))
                follow(e.x, e.y)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { loose = held; held = -1; wantX = 0f; wantY = 0f }
        }
        invalidate()
        return true
    }
    /** Bring the held block as near to the finger as the others let it. */
    private fun follow(x: Float, y: Float) {
        val b = held
        if (b < 0) return
        repeat(12) {
            val g = game
            val rx = baseX + (x - downX) / cell - g.x(b); val ry = baseY + (y - downY) / cell - g.y(b)
            val dx = if (rx > 0) 1 else -1; val dy = if (ry > 0) 1 else -1
            val across = abs(rx) > .5f && g.can(b, dx, 0); val down = abs(ry) > .5f && g.can(b, 0, dy)
            val sideways = across && (!down || abs(rx) >= abs(ry))
            if (!across && !down) {
                // Between two squares, along whichever way is open and wanted more.
                val ax = if (g.can(b, dx, 0)) rx.coerceIn(-.5f, .5f) else 0f; val ay = if (g.can(b, 0, dy)) ry.coerceIn(-.5f, .5f) else 0f
                wantX = if (abs(ax) >= abs(ay)) ax else 0f; wantY = if (abs(ax) >= abs(ay)) 0f else ay
                return
            }
            if (if (sideways) !g.slide(b, dx, 0) else !g.slide(b, 0, dy)) return
            // It stays where it is on the screen, and goes on from there.
            if (sideways) offX -= dx else offY -= dy
            if (g.won) { held = -1; loose = b; wantX = 0f; wantY = 0f; out = SystemClock.uptimeMillis() + 150 }
            host.moved()
            if (g.won) return
        }
    }

    private fun Canvas.block(b: Klotski.Block, x: Float, y: Float) {
        val s = cell; val gap = k.line * 1f; val e = min(s * .09f, k.dp(6).toFloat())
        val face = when { b.main -> 0xFFD02020.toInt(); b.cells.size == 1 -> 0xFFE8C020.toInt(); b.cells.size > 2 -> 0xFF9050C0.toInt(); b.width > 1 -> 0xFF30A050.toInt(); else -> 0xFF3868D8.toInt() }
        val light = mix(face, Color.WHITE, .55f); val dark = mix(face, Color.BLACK, .45f)
        for ((cx, cy) in b.cells) {
            fun has(dx: Int, dy: Int) = (cx + dx) to (cy + dy) in b.cells
            val l = x + cx * s + if (has(-1, 0)) 0f else gap; val r = x + (cx + 1) * s - if (has(1, 0)) 0f else gap
            val t = y + cy * s + if (has(0, -1)) 0f else gap; val d = y + (cy + 1) * s - if (has(0, 1)) 0f else gap
            fill(l, t, r, d, face)
            if (!has(0, 1)) fill(l, d - e, r, d, dark); if (!has(1, 0)) fill(r - e, t, r, d, dark)
            if (!has(0, -1)) fill(l, t, r, t + e, light); if (!has(-1, 0)) fill(l, t, l + e, d, light)
            // The inside of a corner.
            if (has(1, 0) && has(0, 1) && !has(1, 1)) fill(r - e, d - e, r, d, dark)
        }
    }
    private fun mix(a: Int, b: Int, part: Float) = Color.rgb((Color.red(a) * (1 - part) + Color.red(b) * part).toInt(), (Color.green(a) * (1 - part) + Color.green(b) * part).toInt(), (Color.blue(a) * (1 - part) + Color.blue(b) * part).toInt())

    override fun onDraw(c: Canvas) {
        c.drawColor(0xFF008080.toInt())
        val g = game; val s = cell; val x = boardX; val y = boardY; val w = g.level.width * s; val h = g.level.height * s; val f = wood.toFloat()
        c.raised(x - f, y - f, x + w + f, y + h + f, k.dp(2).toFloat(), 0xFFA06830.toInt(), 0xFFD8A060.toInt(), 0xFF502808.toInt())
        c.fill(x, y, x + w, y + h, 0xFF282828.toInt())
        // The gap.
        val gx = x + g.level.exit * s
        c.fill(gx, y + h, gx + 2 * s, y + h + f, 0xFF282828.toInt())
        c.words("▼", gx + s, y + h + f - k.dp(2), 11, 0xFFFF6060.toInt())
        val on = if (held >= 0) held else loose
        if (on >= 0) {
            offX += (wantX - offX) * .55f; offY += (wantY - offY) * .55f
            if (abs(wantX - offX) + abs(wantY - offY) > .01f) postInvalidateOnAnimation() else { offX = wantX; offY = wantY; if (held < 0) loose = -1 }
        }
        val since = if (g.won) (if (out == 0L) 1f else ((SystemClock.uptimeMillis() - out) / 500f).coerceIn(0f, 1f)) else 0f
        for (b in g.blocks.indices) {
            if (b == on || g.won && b == g.main) continue
            c.block(g.blocks[b], x + g.x(b) * s, y + g.y(b) * s)
        }
        if (on >= 0 && !(g.won && on == g.main)) c.block(g.blocks[on], x + (g.x(on) + offX) * s, y + (g.y(on) + offY) * s)
        if (g.won && since < 1f) {
            // Out it goes.
            c.save(); c.clipRect(0f, y, width.toFloat(), y + h + f + 2 * s * since)
            c.block(g.blocks[g.main], x + (g.x(g.main) + offX) * s, y + (g.y(g.main) + offY + since * since * 4) * s)
            c.restore()
            postInvalidateOnAnimation()
        }
        c.numbers(listOf("Moves" to "${g.moves}", "Fewest possible" to "${g.level.best}"), x - f, x + w + f, y - f - k.dp(44))
    }
}
