package io.github.ejl191.mines

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.LightingColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.os.SystemClock
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/** Taipei, from the first Windows Entertainment Pack. */
class TaipeiActivity : TableActivity(R.string.taipei, "taipei"), TaipeiView.Host {
    override lateinit var game: Taipei
    internal lateinit var board: TaipeiView
    private lateinit var back: TextView
    private lateinit var status: TextView
    override val large get() = p.getBoolean("large", true)
    override val shade get() = p.getBoolean("shade", false)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        game = Taipei.load(p.getString("game", null)) ?: Taipei.deal(Layout.entries.find { it.name == p.getString("layout", null) } ?: Layout.STANDARD, any())
        board = TaipeiView(k, this).apply { contentDescription = "Taipei tiles" }
        footButton("Hint") { hint() }
        back = footButton("Back up") { backUp() }
        status = footText().apply { maxLines = 2; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        open(board, Bar("Game", gameMenu), Bar("Layout", Layout.entries.map { l -> Item(l.label, { game.layout == l }) { leave { deal(l, any()) } } }), Bar("Phone", phoneMenu), Bar("Help", helpMenu))
        refresh()
    }
    override fun save() = put { putString("game", game.save()) }
    private fun any() = Random.nextInt(1, Taipei.LAST + 1)
    private fun refresh(note: String? = null) {
        bar.name = "Taipei Game #${game.number}"
        back.isEnabled = game.started && !game.won
        status.text = note ?: "Tiles left: ${game.left}"
    }
    override fun say(s: String) = refresh(s)

    private fun deal(l: Layout, number: Int) { put { putString("layout", l.name) }; begin(Taipei.deal(l, number)) }
    private fun begin(g: Taipei) { game = g; board.fresh(); refresh(); save() }
    private fun count(won: Boolean) { if (!game.counted) { game.counted = true; record(won, game.layout.name) } }
    /** Do something that ends this game, once the player has agreed to give it up. */
    private fun leave(then: () -> Unit) {
        if (!game.started || game.won) then()
        else if (game.counted || game.stuck) { count(false); then() }
        else ask("Taipei", "Do you want to give up this game?") { count(false); then() }
    }

    override fun moved() {
        refresh(); save()
        val g = game; val n = g.left
        if (g.won) { count(true); save(); later.postDelayed({ if (game === g) ask("Well done!", "The table is clear, and your fortune says:\n\n\u201C${FORTUNES.random()}\u201D\n\nPlay again?") { deal(g.layout, any()) } }, 700) }
        else if (g.stuck) later.postDelayed({
            if (game === g && g.left == n && free) show("Taipei", words("There are no more pairs. Every game can be cleared, so back up and try another way, or start this one over."),
                k.button("Back up", 15f) {} to { backUp(); true }, k.button("Start over", 15f) {} to { begin(g.again()); true }, k.button("New", 15f) {} to { count(false); deal(g.layout, any()); true })
        }, 700)
    }
    private fun backUp() { if (game.backUp()) { board.changed(); refresh(); save() } }

    private var hinted = 0
    private fun hint() {
        val all = game.pairs()
        if (all.isEmpty()) { if (!game.won) refresh("There are no more pairs"); return }
        val (a, b) = all[hinted++ % all.size]
        board.suggest(a, b)
        refresh(if (all.size == 1) "1 pair to take" else "${all.size} pairs to take")
    }

    private fun select() {
        val box = input("${any()}", InputType.TYPE_CLASS_NUMBER, 7)
        val body = k.column(words("Select a game number from 1 to ${"%,d".format(Taipei.LAST)}."), box)
        box.layoutParams = LinearLayout.LayoutParams(MATCH, k.dp(48))
        var number = 0
        show("Game Number", body, k.button("OK") {} to {
            number = box.text.toString().toIntOrNull()?.takeIf { it in 1..Taipei.LAST } ?: 0
            if (number == 0) { box.setText(""); box.hint = "1 to ${Taipei.LAST}" }
            number > 0
        }, cancel(), closed = { if (number > 0) deal(game.layout, number) }) {
            box.requestFocus()
            window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        }
    }

    private val gameMenu = listOf(
        Item("New") { leave { deal(game.layout, any()) } },
        Item("Select...") { leave { select() } },
        Item("Start Over", can = { game.started && !game.won }) { begin(game.again()) }, null,
        Item("Back Up", can = { game.started && !game.won }) { backUp() },
        Item("Hint") { hint() }, null,
        Item("Exit") { finish() },
    )
    private val phoneMenu = listOf(
        Item("Statistics...") { showStatistics(listOf(wins, losses, rate) + streaks, Layout.entries.map { it.name to it.label }) }, null,
        Item("Large print tiles", { large }) { put { putBoolean("large", !large) }; board.restyle() },
        Item("Shade tiles that are stuck", { shade }) { put { putBoolean("shade", !shade) }; board.invalidate() },
        Item("Show the whole table") { board.fit() },
    )
    private val helpMenu = listOf(
        Item("How to play") {
            guide("Clear the table by taking away tiles in matching pairs.",
                "Tap, tap" to "Tap a tile and then another just like it.",
                "Free tiles" to "You can only take a tile with nothing on top of it, and nothing touching its left side or its right side.",
                "Flowers" to "The four flowers are all different, but any two of them match. So do any two seasons.",
                "Pinch" to "Look closer, and drag to move around.",
                "Hint" to "Shows a pair. Press it again for another.",
                "Back up" to "Puts the last pair back, as many times as you like.",
                end = "Every game here can be cleared, but it's easy to take the wrong pair. The same number always gives the same game. Tower suits a phone held upright.")
        }, null,
        Item("About Taipei...") { about("Taipei", Program.TAIPEI, "A phone-sized tribute to the Taipei that Dave Norris wrote for a Windows Entertainment Pack. Unofficial, and not connected with Microsoft.") },
    )

    private companion object {
        val FORTUNES = listOf(
            "Patience has moved a mountain of tiles today.", "The pair you seek is under the one you took.", "A tidy table is the start of a tidy week.",
            "Someone will soon ask how you did it.", "Good things come in twos.", "You will find what you lost when you stop looking for it.",
            "The dragon is resting. So should you.", "A small kindness is on its way back to you.", "Four seasons pass, and still there is time for one more game.",
        )
    }
}

/** The stack of tiles, seen from above. It fits the screen, and can be pinched to look closer. */
@SuppressLint("ViewConstructor")
class TaipeiView(private val k: Kit, private val host: Host) : View(k.context) {
    interface Host { val game: Taipei; val large: Boolean; val shade: Boolean; fun moved(); fun say(s: String) }
    private val game get() = host.game
    private val slots get() = game.layout.slots

    /* ---------- Where things are, before any zooming ---------- */

    private var tw = 1f
    private var th = 1f
    /** How thick a tile looks. */
    private var deep = 1f
    private var ox = 0f
    private var oy = 0f
    private var order = listOf<Int>()
    private fun measure() {
        val x0 = slots.minOf { it.x }; val y0 = slots.minOf { it.y }
        val wide = (slots.maxOf { it.x } + 2 - x0) / 2f; val tall = (slots.maxOf { it.y } + 2 - y0) / 2f
        val layers = slots.maxOf { it.z } + 1
        val w = width - 2f * k.dp(5); val h = height - 2f * k.dp(8)
        tw = min(min(w / (wide + layers * DEEP), h / (tall * 1.22f + layers * DEEP)), k.dp(66).toFloat())
        deep = tw * DEEP
        th = min(tw * 1.45f, (h - layers * deep) / tall)
        ox = (width - wide * tw - layers * deep) / 2 + (layers - 1) * deep - x0 / 2f * tw
        oy = (height - tall * th - layers * deep) / 2 + (layers - 1) * deep - y0 / 2f * th
        // The lowest first, and each before those that hide its thick edges.
        order = slots.indices.sortedWith(compareBy({ slots[it].z }, { slots[it].y }, { slots[it].x }))
    }
    private fun corner(s: Int) = slots[s].let { ox + it.x / 2f * tw - it.z * deep to oy + it.y / 2f * th - it.z * deep }
    /** The middle of a tile on the screen. */
    fun middle(s: Int) = corner(s).let { (x, y) -> (x + tw / 2) * zoom + panX to (y + th / 2) * zoom + panY }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { zoom = 1f; panX = 0f; panY = 0f; restyle() }
    fun fresh() { chosen = -1; ghosts.clear(); idea = emptyList(); measure(); fit(); restyle() }
    fun changed() { chosen = -1; ghosts.clear(); idea = emptyList(); invalidate() }
    fun restyle() { if (width == 0) return; measure(); art = TileArt((tw * zoom).toInt().coerceAtLeast(8), (th * zoom).toInt().coerceAtLeast(8), (deep * zoom).toInt().coerceAtLeast(2), host.large); invalidate() }
    private var art: TileArt? = null

    /* ---------- Looking closer ---------- */

    private var zoom = 1f
    private var panX = 0f
    private var panY = 0f
    fun fit() { zoom = 1f; panX = 0f; panY = 0f; restyle() }
    private fun keep() { panX = panX.coerceIn(width - width * zoom, 0f); panY = panY.coerceIn(height - height * zoom, 0f) }

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var fingers = 0
    private var apart = 0f
    private var atX = 0f
    private var atY = 0f
    private var downX = 0f
    private var downY = 0f
    private var tapping = false
    private fun hold(e: MotionEvent, without: Int = -1) {
        val on = (0 until e.pointerCount).filter { it != without }
        fingers = on.size
        atX = on.map { e.getX(it) }.average().toFloat(); atY = on.map { e.getY(it) }.average().toFloat()
        apart = if (on.size > 1) hypot(e.getX(on[0]) - e.getX(on[1]), e.getY(on[0]) - e.getY(on[1])) else 0f
    }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { hold(e); downX = e.x; downY = e.y; tapping = true }
            MotionEvent.ACTION_POINTER_DOWN -> { hold(e); tapping = false }
            MotionEvent.ACTION_POINTER_UP -> { hold(e, e.actionIndex); restyle() }
            MotionEvent.ACTION_MOVE -> {
                if (tapping && hypot(e.x - downX, e.y - downY) > slop) tapping = false
                if (tapping) return true
                val x = atX; val y = atY; val was = apart
                hold(e)
                if (fingers > 1 && was > 0) {
                    // What is between the fingers stays between them.
                    val next = (zoom * apart / was).coerceIn(1f, 3f)
                    panX = atX - (x - panX) * next / zoom; panY = atY - (y - panY) * next / zoom
                    zoom = next
                } else { panX += atX - x; panY += atY - y }
                keep(); invalidate()
            }
            MotionEvent.ACTION_UP -> if (tapping) tap((e.x - panX) / zoom, (e.y - panY) / zoom)
        }
        return true
    }

    /* ---------- Choosing tiles ---------- */

    private var chosen = -1
    /** Tiles that have just been taken, fading away. */
    private class Ghost(val slot: Int, val from: Long)
    private val ghosts = mutableListOf<Ghost>()
    private var idea = listOf<Int>()
    private var ideaAt = 0L
    fun suggest(a: Int, b: Int) { chosen = -1; idea = listOf(a, b); ideaAt = SystemClock.uptimeMillis(); if (zoom > 1) fit(); invalidate() }

    private fun tap(x: Float, y: Float) {
        val g = game
        fun away(s: Int) = corner(s).let { (l, t) -> hypot(max(0f, max(l - x, x - l - tw)), max(0f, max(t - y, y - t - th))) }
        val under = order.lastOrNull { g.isHere(it) && away(it) == 0f }
        // A finger is wider than a tile, so the nearest free one will do.
        val hit = if (under != null && g.isFree(under)) under
            else order.filter(g::isFree).minByOrNull(::away)?.takeIf { away(it) < k.dp(11) / zoom }
        idea = emptyList()
        if (hit == null) { chosen = -1; if (under != null) host.say("That tile is not free") }
        else if (hit == chosen) chosen = -1
        else if (chosen >= 0 && g.take(chosen, hit)) {
            val now = SystemClock.uptimeMillis()
            ghosts += Ghost(chosen, now); ghosts += Ghost(hit, now)
            chosen = -1
            host.moved()
        } else { chosen = hit; host.say(Tiles.name(g.tiles[hit]).replaceFirstChar { it.uppercase() }) }
        invalidate()
    }

    /* ---------- Drawing ---------- */

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val lit = LightingColorFilter(0xFFE060, 0)
    private val dim = LightingColorFilter(0xA8A8B0, 0)
    private val blue = LightingColorFilter(0x90D0FF, 0)
    private val box = RectF()
    private fun Canvas.tile(s: Int, art: TileArt, grow: Float = 0f) {
        val (x, y) = corner(s)
        box.set(x - grow, y - grow, x + tw + deep + grow, y + th + deep + grow)
        drawBitmap(art.of(game.tiles[s]), null, box, paint)
    }
    override fun onDraw(c: Canvas) {
        c.drawColor(Stage.GREEN)
        val art = art ?: return
        val g = game; val now = SystemClock.uptimeMillis()
        val blink = idea.isNotEmpty() && now - ideaAt < 2400
        if (!blink) idea = emptyList()
        c.save(); c.translate(panX, panY); c.scale(zoom, zoom)
        for (s in order) {
            if (!g.isHere(s)) continue
            paint.colorFilter = if (s == chosen) lit else if (s in idea && (now - ideaAt) % 600 < 380) blue else if (host.shade && !g.isFree(s)) dim else null
            c.tile(s, art)
        }
        paint.colorFilter = null
        ghosts.removeAll { now - it.from > FADE }
        for (s in ghosts) { val t = (now - s.from).toFloat() / FADE; paint.alpha = (255 * (1 - t)).toInt(); c.tile(s.slot, art, tw * .25f * t) }
        paint.alpha = 255
        c.restore()
        if (blink || ghosts.isNotEmpty()) postInvalidateOnAnimation()
    }
    private companion object { const val DEEP = .13f; const val FADE = 260L }
}
