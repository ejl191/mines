package io.github.ejl191.mines

import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Insets
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.EditText
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.time.Duration

private const val PHONE = "w411dp-h866dp-port-420dpi"

/** Plays the real screen by touch. Pictures of each step land in build/shots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = PHONE)
class PhoneTest {
    private lateinit var c: ActivityController<MainActivity>
    private val a get() = c.get()
    private val g get() = a.game
    private val board get() = a.board
    private val prefs get() = RuntimeEnvironment.getApplication().getSharedPreferences("mines", Context.MODE_PRIVATE)

    private fun open(level: Level = Level.BEGINNER) {
        if (level != Level.BEGINNER) Settings(prefs).level = level
        c = Robolectric.buildActivity(MainActivity::class.java).setup()
        idle()
    }

    private fun idle(ms: Long = 50) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private var down = 0L
    private fun touch(action: Int, vararg p: Pair<Float, Float>) {
        if (action == MotionEvent.ACTION_DOWN) down = SystemClock.uptimeMillis()
        val props = p.indices.map { MotionEvent.PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } }.toTypedArray()
        val at = p.map { MotionEvent.PointerCoords().apply { x = it.first; y = it.second; pressure = 1f; size = 1f } }.toTypedArray()
        val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, p.size, props, at, 0, 0, 1f, 1f, 0, 0, 0x1002, 0)
        board.dispatchTouchEvent(e)
        e.recycle()
    }
    private fun tap(i: Int) { val p = board.middle(i); touch(MotionEvent.ACTION_DOWN, p); idle(40); touch(MotionEvent.ACTION_UP, p); idle(20) }
    private fun hold(i: Int, ms: Long = 350) { val p = board.middle(i); touch(MotionEvent.ACTION_DOWN, p); idle(ms); touch(MotionEvent.ACTION_UP, p); idle(20) }

    private fun views(v: View): Sequence<View> = sequence {
        yield(v)
        if (v is ViewGroup) for (n in 0 until v.childCount) yieldAll(views(v.getChildAt(n)))
    }
    private val screen get() = a.window.decorView
    private fun named(s: String, within: View = screen) =
        views(within).first { it.isShown && (it.contentDescription?.toString() == s || it is TextView && it.text.toString() == s) }
    private fun press(s: String, within: View = screen) {
        var v: View = named(s, within)
        while (!v.isClickable) v = v.parent as View
        assertTrue("$s should be enabled", v.isEnabled)
        v.performClick(); idle()
    }
    @Suppress("DEPRECATION") private val popup get() = shadowOf(RuntimeEnvironment.getApplication()).latestPopupWindow
    private fun menu(m: String, item: String) { press(m); press(item, popup.contentView) }
    private val dialog: Dialog get() = ShadowDialog.getLatestDialog()
    private val inDialog get() = dialog.window!!.decorView
    private fun time() = (named("${a.seconds()} seconds") as Led).value

    /** Let time pass while drawing, since glides move as the field is drawn. */
    private fun frames(ms: Int) {
        val b = Bitmap.createBitmap(screen.width, screen.height, Bitmap.Config.ARGB_8888)
        repeat(ms / 16) { idle(16); screen.draw(Canvas(b)) }
    }

    private fun shot(name: String, v: View = screen) {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File(System.getProperty("shots")!!).apply { mkdirs() }.resolve("$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun `tap opens, hold flags, and the clock waits for the first square`() {
        open()
        shot("new")
        hold(0)
        assertEquals(Cell.FLAG, g[0]); assertEquals(Status.READY, g.status); assertEquals(0, time())
        assertTrue(shadowOf(a.getSystemService(Context.VIBRATOR_SERVICE) as android.os.Vibrator).let { it.pattern != null || it.milliseconds > 0 })
        tap(0); assertEquals(Cell.FLAG, g[0])
        hold(0); assertEquals(Cell.QUESTION, g[0])
        hold(0); assertEquals(Cell.HIDDEN, g[0])
        tap(27); assertEquals(Cell.OPEN, g[27]); assertEquals(1, time())
        shot("play")
        idle(2100)
        if (!g.over) assertEquals(3, time())
    }

    @Test fun `a held flag shows above the finger, then goes`() {
        open()
        // Real frame timing; by default animations finish at once here.
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(15))
        fun flags(): Int {
            val b = Bitmap.createBitmap(screen.width, screen.height, Bitmap.Config.ARGB_8888)
            screen.draw(Canvas(b))
            val (x, y) = board.middle(28)
            val at = IntArray(2).also(board::getLocationInWindow)
            val above = (at[1] + y).toInt() - board.height / 8
            return (0 until board.height / 5).count { b.getPixel((at[0] + x).toInt() - 4, above - it) == android.graphics.Color.RED }
        }
        assertEquals(0, flags())
        touch(MotionEvent.ACTION_DOWN, board.middle(28)); repeat(35) { idle(15) }
        assertEquals(Cell.FLAG, g[28])
        shot("pop")
        assertTrue("flag is drawn above the finger", flags() > 0)
        touch(MotionEvent.ACTION_UP, board.middle(28)); repeat(60) { idle(15) }
        assertEquals(0, flags())
    }

    @Test fun `the window keeps clear of the status and navigation bars`() {
        open(Level.EXPERT)
        val root = (screen.findViewById<ViewGroup>(android.R.id.content)).getChildAt(0) as ViewGroup
        root.dispatchApplyWindowInsets(WindowInsets.Builder()
            .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 130, 0, 0))
            .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 126)).build())
        idle()
        val window = root.getChildAt(0)
        assertTrue("${window.top}..${window.bottom} of ${root.height}", window.top >= 130 && window.bottom <= root.height - 126)
        shot("bars")
    }

    @Test @Config(qualifiers = "ar-ldrtl-$PHONE") fun `languages with other digits and right-to-left text`() {
        java.util.Locale.setDefault(java.util.Locale.forLanguageTag("ar-EG"))
        try { open(); tap(27); shot("arabic") } finally { java.util.Locale.setDefault(java.util.Locale.US) }
    }

    @Test fun `the icon draws`() {
        open()
        val d = a.getDrawable(R.mipmap.icon)!!
        val b = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, 432, 432); d.draw(Canvas(b))
        File(System.getProperty("shots")!!).resolve("icon.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun `flag mode swaps tap and hold, and a new game goes back to dig`() {
        open()
        press("Flag")
        tap(5); assertEquals(Cell.FLAG, g[5])
        hold(60); assertEquals(Cell.OPEN, g[60])
        shot("flagmode")
        val old = g
        press("New game")
        assertNotSame(old, g); assertFalse(a.flagMode); assertEquals(Status.READY, g.status)
    }

    @Test fun `sliding off the field cancels, sliding to a neighbour moves the press`() {
        open()
        touch(MotionEvent.ACTION_DOWN, board.middle(9)); touch(MotionEvent.ACTION_MOVE, 5f to 2f); touch(MotionEvent.ACTION_UP, 5f to 2f); idle()
        assertEquals(Status.READY, g.status)
        touch(MotionEvent.ACTION_DOWN, board.middle(9)); touch(MotionEvent.ACTION_MOVE, board.middle(10)); idle(600); touch(MotionEvent.ACTION_UP, board.middle(10)); idle()
        assertEquals(Cell.OPEN, g[10])
    }

    @Test fun `tapping a satisfied number opens its neighbours`() {
        open()
        for (attempt in 1..60) {
            press("New game"); tap(27)
            val n = (0 until g.size).find { i -> g[i] == Cell.OPEN && g.number(i) > 0 && g.neighbours(i).count { g[it] != Cell.OPEN } > g.number(i) }
            if (g.over || n == null) continue
            tap(n); assertTrue(g.neighbours(n).any { g[it] == Cell.HIDDEN })
            g.neighbours(n).filter(g::isMine).forEach { hold(it) }
            tap(n)
            assertTrue(g.neighbours(n).all { g.isMine(it) || g[it] == Cell.OPEN })
            return
        }
        error("no field to try")
    }

    @Test fun `a fast win asks for a name and lands in best times, which can be reset`() {
        open()
        tap(27)
        for (i in 0 until g.size) if (!g.isMine(i) && g[i] != Cell.OPEN) tap(i)
        assertEquals(Status.WON, g.status)
        val secs = a.seconds()
        shot("won")
        assertEquals(Record(secs, "Anonymous"), a.set.best(Level.BEGINNER))
        idle(800)
        (views(inDialog).first { it is EditText } as EditText).setText("Ada")
        shot("record", inDialog)
        press("OK", inDialog)
        assertEquals(Record(secs, "Ada"), a.set.best(Level.BEGINNER))
        named("Ada", inDialog)
        shot("best", inDialog)
        press("Reset scores", inDialog); assertEquals(secs, a.set.best(Level.BEGINNER).secs)
        press("Really reset?", inDialog); assertEquals(999, a.set.best(Level.BEGINNER).secs)
        press("OK", inDialog)
        idle(400)
        named("Cleared in $secs s")
        press("New game", named("Cleared in $secs s").parent as View)
        assertEquals(Status.READY, g.status)
    }

    @Test fun `hitting a mine ends the game, in colour and in black and white`() {
        open()
        tap(27)
        if (g.over) return
        hold((0 until g.size).first { !g.isMine(it) && g[it] == Cell.HIDDEN })
        tap((0 until g.size).first(g::isMine))
        assertEquals(Status.LOST, g.status)
        shot("lost")
        menu("Game", "Color"); assertFalse(a.set.color); idle(400)
        assertEquals(Status.LOST, g.status)
        shot("mono")
    }

    @Test fun `leaving stops the clock and the game is there on return`() {
        open()
        tap(27); idle(1200)
        val field = g.save(); val playing = !g.over; val t = a.seconds()
        c.pause().stop(); idle(5000)
        c.destroy()
        open()
        assertEquals(field, g.save())
        if (playing) { assertEquals(t, a.seconds()); idle(1100); assertEquals(t + 1, a.seconds()) }
    }

    @Test fun `a dialog stops the clock`() {
        open()
        tap(27); if (g.over) return
        val t = a.seconds()
        menu("Help", "How to play"); shot("help", inDialog); idle(5000)
        assertEquals(t, a.seconds())
        dialog.onBackPressed(); idle(1100)
        assertEquals(t + 1, a.seconds())
        menu("Help", "About Minesweeper..."); shot("about", inDialog)
    }

    @Test fun `every level starts from the Game menu`() {
        open()
        for (l in listOf(Level.INTERMEDIATE, Level.EXPERT, Level.BEGINNER)) { menu("Game", l.label); assertEquals(l.field, g.field) }
        press("Game"); shot("menu", popup.contentView)
        assertTrue("menu hugs its text", popup.contentView.width < board.width * 3 / 4); popup.dismiss()
        press("Phone"); shot("phonemenu", popup.contentView)
    }

    @Test fun `custom fields are typed or stepped, kept in range, and can be cancelled`() {
        open()
        val before = g
        menu("Game", "Custom..."); press("Cancel", inDialog); assertSame(before, g)
        menu("Game", "Custom...")
        val (h, w, m) = views(inDialog).filterIsInstance<EditText>().toList()
        h.setText("99"); w.setText("12"); press("More mines", inDialog)
        assertEquals(listOf("24", "12", "11"), listOf(h, w, m).map { it.text.toString() })
        shot("custom", inDialog)
        press("OK", inDialog)
        assertEquals(Field(12, 24, 11), g.field); assertEquals(Level.CUSTOM, a.set.level)
    }

    @Test fun `a big field drags and pinches without opening anything`() {
        open(Level.EXPERT)
        shot("expert")
        val fresh = g.save(); val (x, y) = board.width / 2f to board.height / 2f; val was = board.middle(200)
        touch(MotionEvent.ACTION_DOWN, x to y)
        for (n in 1..10) { idle(16); touch(MotionEvent.ACTION_MOVE, x - n * 20 to y - n * 12) }
        assertNotSame(was, board.middle(200)); assertTrue(board.middle(200).first < was.first - 100)
        touch(MotionEvent.ACTION_UP, x - 200 to y - 120); idle(1500)
        touch(MotionEvent.ACTION_DOWN, x - 300 to y)
        touch(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), x - 300 to y, x + 300 to y)
        for (n in 1..10) { idle(16); touch(MotionEvent.ACTION_MOVE, x - 300 + n * 25 to y, x + 300 - n * 25 to y) }
        touch(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), x - 50 to y, x + 50 to y)
        touch(MotionEvent.ACTION_UP, x - 50 to y); idle(500)
        assertEquals(fresh, g.save())
        assertTrue("zoomed out to ${a.set.zoom}", a.set.zoom in 5f..30f)
        assertFalse(named("Zoom out").isEnabled)
        tap(200); assertEquals(Cell.OPEN, g[200])
        shot("expertfit")
        press("Zoom in"); tap(201.coerceAtMost(g.size - 1)); shot("expertin")
    }

    @Test @Config(qualifiers = "w866dp-h411dp-land-420dpi") fun `a phone on its side`() {
        open(Level.EXPERT)
        shot("side")
        press("Game"); shot("sidemenu", popup.contentView)
        assertTrue(popup.contentView.height < screen.height && named("Exit", popup.contentView).run { right <= popup.contentView.width })
        press("Beginner", popup.contentView)
        tap(27); if (!g.over) tap((0 until g.size).first(g::isMine))
        shot("sidelost")
        menu("Game", "Custom..."); shot("sidecustom", inDialog)
    }

    /** A player's board: a 4 at the edge of the screen looked wrong, because three of its mines were out of sight. */
    @Test @Config(qualifiers = "w446dp-h992dp-port-387dpi") fun `a field that runs off the screen says so, and shows what went off`() {
        val field = Game.of(
            ".*........*.....",
            ".........*.**.*.",
            ".*..*...***...*.",
            ".....*.....*..*.",
            "................",
            "***.........*..*",
            "....*...........",
            "..*..*......*...",
            ".....*.........*",
            "........*.......",
            "..........*.....",
            "............*...",
            "........*...**..",
            "*......*..*.*...",
            ".............*..",
            "....*...*.*.....",
        )
        fun at(row: Int, col: Int) = (row - 1) * 16 + col - 1
        // The squares the player had flagged, the last of them wrongly, then some of those they had opened.
        val wrong = at(2, 14)
        val flags = listOf(at(2, 12), at(2, 13), at(3, 5), at(3, 9), at(3, 10), at(3, 11), at(4, 6), at(4, 12), at(6, 13), at(8, 13), wrong)
        flags.forEach { field.mark(it, true) }
        for (i in listOf(at(1, 5), at(5, 8), at(1, 13), at(1, 14), at(3, 12), at(3, 13), at(3, 14), at(4, 13), at(4, 14))) field.dig(i)
        assertEquals(29, field.minesLeft)
        assertEquals(4, field.number(at(3, 14)))
        assertEquals(3, field.neighbours(at(3, 14)).count { field.isMine(it) && it % 16 == 14 })
        Settings(prefs).run { level = Level.INTERMEDIATE; saveGame(field, 38_000) }
        open()
        assertEquals(field.save(), g.save())

        // Squares are cut off at both sides, not framed off.
        shot("cut")
        val width = board.width.toFloat()
        val across = (1..16).map { board.middle(at(8, it)).first }
        val cell = across[1] - across[0]
        assertTrue("a square is cut by the right edge", across.any { it - cell * .3f < width && it + cell * .3f > width })
        assertTrue("a square is cut by the left edge", across.any { it - cell * .3f < 0 && it + cell * .3f > 0 })

        tap(at(1, 14))
        assertEquals(Status.LOST, g.status)
        assertEquals(listOf(at(2, 15)), g.detonated.toList())
        assertTrue("it was out of sight", board.middle(at(2, 15)).first > width - cell / 2)
        frames(600)
        assertTrue("the mine that went off is in sight", board.middle(at(2, 15)).first < width - cell / 2)
        named("Boom!\n1 wrong flag")
        shot("bang")
    }

    @Test @Config(qualifiers = "w320dp-h533dp-port-xhdpi", sdk = [26]) fun `a small old phone`() {
        open()
        tap(0); assertEquals(Cell.OPEN, g[0])
        shot("small")
        press("Game"); assertTrue(popup.contentView.height <= screen.height && popup.contentView.width <= screen.width)
    }

    @Test @Config(qualifiers = "w800dp-h1200dp-port-xhdpi") fun `a tablet`() { open(Level.INTERMEDIATE); tap(100); shot("tablet") }
}
