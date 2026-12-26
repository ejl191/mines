package io.github.ejl191.mines

import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

private const val TINY_SIDE = "w533dp-h320dp-land-xhdpi"

class JezzScreenTest : ScreenTest<JezzActivity>() {
    override val touched: View get() = a.scene
    private val g get() = a.game
    private fun tap(x: Double, y: Double) { val p = a.scene.point(x, y); touch(MotionEvent.ACTION_DOWN, p); idle(20); touch(MotionEvent.ACTION_UP, p) }
    private fun swipe(x: Double, y: Double, dx: Float, dy: Float) {
        val p = a.scene.point(x, y); val d = a.resources.displayMetrics.density * 40
        touch(MotionEvent.ACTION_DOWN, p); touch(MotionEvent.ACTION_MOVE, p.first + dx * d to p.second + dy * d); touch(MotionEvent.ACTION_UP, p.first + dx * d to p.second + dy * d)
    }
    private fun begin(atoms: String, level: Int = 1, lives: Int = 2, time: Double = 100.0, score: Int = 0, solid: String = "0".repeat(JezzBall.W * JezzBall.H)) {
        prefs("jezzball").edit().putString("game", "$level|$score|$lives|$time|PLAY|0|$solid|$atoms").commit(); start(JezzActivity::class.java)
    }

    @Test fun `building walls by touch`() {
        begin("20.5,30,1,1;18,25,1,1")
        shot("jz"); frames(200); assertEquals("nothing moves until it is started", 100.0, g.left, 0.0)
        tap(12.0, 18.0); assertTrue("the first tap only starts it", g.halves.isEmpty()); frames(300); assertTrue(g.left < 99.8)
        swipe(6.0, 12.0, 0f, -1f); assertEquals(2, g.halves.size); frames(300); shot("jzgrow"); assertTrue(g.halves.isNotEmpty()); assertTrue(g.halves.all { it.dx == 0 })
        frames(2500); assertTrue(g.halves.isEmpty()); assertTrue("${g.cleared}", g.cleared >= 25); shot("jzshut")
        // The button turns tapped walls.
        press("Walls: up, down"); named("Walls: across"); tap(15.0, 33.0); assertTrue(g.halves.all { it.dy == 0 }); frames(1500); shot("jzacross")
        press("Pause"); val kept = g.save(); frames(500); assertEquals(kept, g.save()); shot("jzpause")
        c.pause().stop().destroy(); start(JezzActivity::class.java); assertEquals(kept, g.save()); frames(300); assertEquals("still paused", kept, g.save()); press("Go on"); frames(200); assertNotEquals(kept, g.save())
        c.pause(); val away = g.save(); c.resume(); frames(300); assertEquals("waits after being away", away, g.save())
    }
    @Test fun `passing a level, losing, and the high scores`() {
        val most = CharArray(JezzBall.W * JezzBall.H) { if (it % JezzBall.W < 16) '1' else '0' }.concatToString()
        begin("20,6,1,-1", 2, 1, 50.0, 40, most)
        tap(20.0, 6.0); swipe(20.0, 24.0, 1f, 0f); frames(900); assertEquals(JezzBall.State.PASSED, g.state); idle(700); shot("jzpassed", inDialog)
        press("OK", inDialog); assertEquals(3, g.level); assertEquals(4, g.atoms.size); shot("jzlevel3"); assertTrue(g.score > 40)
        c.pause().stop().destroy()
        begin("8,18,1,1", 3, 1, 60.0, 500); tap(5.0, 5.0)
        repeat(30) { if (g.state == JezzBall.State.PLAY) { if (g.halves.isEmpty()) g.atoms[0].let { swipe(it.x + 2 * it.dx, it.y + it.dy, 0f, 1f) }; frames(200) } }
        assertEquals(JezzBall.State.OVER, g.state); idle(900); shot("jzover", inDialog)
        (views(inDialog).first { it is EditText } as EditText).setText("Ada"); press("OK", inDialog); idle(); named("Ada", inDialog); named("${prefs("jezzball").getInt("best.0", 0)}", inDialog); shot("jzscores", inDialog); press("OK", inDialog)
        assertEquals(1, g.level); assertEquals(0, g.score)
        tap(5.0, 5.0); frames(100); menu("Game", "New"); press("Yes", inDialog); idle(); named("OK", inDialog); assertTrue("nothing scored, so no name", views(inDialog).none { it is EditText }); press("OK", inDialog)
        menu("Game", "High Scores..."); press("Reset", inDialog); press("Really?", inDialog); named("Nobody yet", inDialog); press("OK", inDialog)
    }
    @Test fun `running out of time while away is dealt with on return`() {
        begin("8,18,1,1", 1, 2, .05); tap(5.0, 5.0); frames(200); assertEquals(JezzBall.State.OVER, g.state); c.pause(); idle(2000); c.resume(); idle(200)
        assertTrue(dialog.isShowing); assertTrue(views(inDialog).any { it is TextView && it.text.contains("ran out of time") })
    }
    @Test @Config(qualifiers = SIDE) fun `lying down`() {
        begin("20.5,30,1,1;18,25,1,1"); tap(3.0, 3.0); swipe(6.0, 12.0, 1f, 0f); assertTrue("across the screen is along the room", g.halves.all { it.dx == 0 }); frames(2500); shot("jzside"); assertTrue(g.cleared >= 25)
    }
    @Test @Config(qualifiers = SMALL, sdk = [26]) fun `on a small old phone`() { start(JezzActivity::class.java); shot("jzsmall") }
    @Test @Config(qualifiers = TINY_SIDE) fun `on a small phone lying down`() { start(JezzActivity::class.java); shot("jzsmallside") }
    @Test @Config(qualifiers = TABLET) fun `on a tablet`() { prefs("jezzball").edit().putString("game", JezzBall.begin(15).save()).commit(); start(JezzActivity::class.java); shot("jztablet") }
}

class TriPeaksScreenTest : TableTest<TriPeaksActivity>() {
    private val g get() = a.game
    private fun tapCard(n: Int) { val (x, y) = a.table.place(n); tapAt(x + a.table.art.w / 2 to y + a.table.art.h * .8f) }
    private fun tapDeck() { val s = a.table.spots.first { it.pile == TriPeaksStage.DECK }; tapAt(s.x + 10 to s.y + 10) }
    @Test fun `playing by touch`() {
        prefs("tripeaks").edit().putString("game", TriPeaks.deal(kotlin.random.Random(4)).save()).commit(); start(TriPeaksActivity::class.java)
        allInside(); shot("tp")
        var n = 0
        while (!g.over && g.left > 12 && n++ < 60) { val i = (0..27).firstOrNull(g::can); if (i != null) { val left = g.left; tapCard(i); assertEquals(left - 1, g.left) } else { val d = g.deck.size; tapDeck(); assertEquals(d - 1, g.deck.size) } }
        shot("tpplay")
        val won = g.won; if (named("Undo").isEnabled) { press("Undo"); idle(300); assertNotEquals(won, g.won); assertFalse(named("Undo").isEnabled) }
        val no = (0..27).firstOrNull { g.isFree(it) && !g.can(it) }; if (no != null) { val kept = g.save(); tapCard(no); assertEquals(kept, g.save()); shot("tpno") }
        val kept = g.save(); c.pause().stop().destroy(); start(TriPeaksActivity::class.java); assertEquals(kept, g.save())
        val fine = g.fine; val had = g.won; assertTrue(fine > 0); press("Deal"); shot("tpfine", inDialog); press("No", inDialog); assertEquals(kept, g.save()); press("Deal"); press("Yes", inDialog); idle(300)
        assertEquals(28, g.left); assertEquals(had - fine, prefs("tripeaks").getInt("money.all", 0)); assertEquals(1, prefs("tripeaks").getInt("deals.all", 0))
        press("Deal"); assertEquals("an untouched deal is free", 1, prefs("tripeaks").getInt("deals.all", 0))
        menu("Game", "Statistics..."); shot("tpstats", inDialog)
    }
    @Test fun `clearing the peaks`() {
        val cards = (0..27).joinToString(".") { if (it == 1) "${Card(Suit.HEARTS, 5).faceUp.code}" else "-1" }
        prefs("tripeaks").edit().putString("game", "80|3|9|true|false|$cards|${Piles.write(listOf(listOf(Card(Suit.CLUBS, 9)), listOf(Card(Suit.CLUBS, 4).faceUp)))}|").commit()
        start(TriPeaksActivity::class.java); tapCard(1); assertTrue(g.cleared); idle(900); shot("tpwon", inDialog); assertEquals(114, prefs("tripeaks").getInt("money.all", 0)); assertEquals(1, prefs("tripeaks").getInt("wins.all", 0))
        press("Yes", inDialog); idle(300); assertEquals(28, g.left); assertEquals("counted once", 114, prefs("tripeaks").getInt("money.all", 0)); assertEquals(114, a.money)
    }
    @Test @Config(qualifiers = SIDE) fun `lying down`() { start(TriPeaksActivity::class.java); allInside(); shot("tpside"); tapDeck(); assertEquals(22, g.deck.size) }
    @Test @Config(qualifiers = SMALL, sdk = [26]) fun `on a small old phone`() { start(TriPeaksActivity::class.java); allInside(); shot("tpsmall") }
    @Test @Config(qualifiers = TINY_SIDE) fun `on a small phone lying down`() { start(TriPeaksActivity::class.java); allInside(); shot("tpsmallside") }
    @Test @Config(qualifiers = TABLET) fun `on a tablet`() { start(TriPeaksActivity::class.java); allInside(); shot("tptablet") }
}

class TetraScreenTest : ScreenTest<TetraActivity>() {
    override val touched: View get() = a.board
    private val g get() = a.game
    private fun middle(p: Int): Pair<Float, Float> { val (x, y) = a.board.corner(p); val (nx, _) = a.board.corner(p - p % g.size + 1); val (zx, _) = a.board.corner(p - p % g.size); val h = (nx - zx) / 2; return x + h to y + h }
    private fun drag(from: Pair<Float, Float>, to: Pair<Float, Float>, half: () -> Unit = {}) { touch(MotionEvent.ACTION_DOWN, from); for (n in 1..8) { idle(16); touch(MotionEvent.ACTION_MOVE, from.first + (to.first - from.first) * n / 8 to from.second + (to.second - from.second) * n / 8); if (n == 5) half() }; touch(MotionEvent.ACTION_UP, to); idle(250) }
    private fun tap(p: Int) { touch(MotionEvent.ACTION_DOWN, middle(p)); idle(20); touch(MotionEvent.ACTION_UP, middle(p)); idle(250) }
    private fun where(tile: Int) = (0 until 2 * g.squares).first { g[it] == tile }

    @Test fun `solving by touch`() {
        prefs("tetravex").edit().putString("game", TetraVex.make(3, kotlin.random.Random(5)).save()).commit(); start(TetraActivity::class.java); shot("tv")
        idle(5000); assertEquals("the clock waits for a tile", 0, g.seconds)
        drag(middle(where(0)), middle(0)) { shot("tvdrag") }; assertEquals(0, g[0])
        tap(where(1)); shot("tvchosen"); tap(1); assertEquals(1, g[1])
        // One that does not match goes back.
        val wrong = (2..8).first { t -> !g.matches(where(t), 2) }; val at = where(wrong); drag(middle(at), middle(2)); assertEquals(at, where(wrong)); named("The numbers don't match")
        // Everything on the board slides together, and nothing falls off.
        drag(middle(4), middle(7)); assertEquals(0, g[3]); assertEquals(1, g[4]); drag(middle(0), middle(3)); assertEquals(0, g[6]); drag(middle(0), middle(3)); assertEquals(0, g[6])
        drag(middle(5), middle(2)); drag(middle(5), middle(2)); assertEquals(0, g[0])
        idle(3000); assertTrue(g.seconds >= 2); val kept = g.save(); c.pause().stop().destroy(); start(TetraActivity::class.java); assertEquals(kept, g.save())
        for (t in 2..8) drag(middle(where(t)), middle(t)); assertTrue(g.won); frames(500); shot("tvwon"); idle(2000); shot("tvbest", inDialog)
        (views(inDialog).first { it is EditText } as EditText).setText("Ada"); press("OK", inDialog); idle(); named("Ada", inDialog); shot("tvtimes", inDialog); press("OK", inDialog)
        val secs = g.seconds; idle(3000); assertEquals("stopped", secs, g.seconds)
        menu("Phone", "Statistics..."); shot("tvstats", inDialog); press("OK", inDialog)
        menu("Game", "6 by 6"); assertEquals(36, g.tiles.size); shot("tv6"); menu("Phone", "Show the answer"); press("Yes", inDialog); assertTrue(g.won); idle(3000); shot("tv6won"); assertEquals("not counted", 0, prefs("tetravex").getInt("solved.6", 0)); assertFalse(dialog.isShowing)
        press("New"); assertFalse(g.won)
    }
    @Test @Config(qualifiers = SIDE) fun `lying down`() { prefs("tetravex").edit().putInt("size", 4).commit(); start(TetraActivity::class.java); shot("tvside") }
    @Test @Config(qualifiers = SMALL, sdk = [26]) fun `on a small old phone`() { prefs("tetravex").edit().putInt("size", 6).commit(); start(TetraActivity::class.java); shot("tvsmall"); drag(middle(where(7)), middle(7)); assertEquals(7, g[7]) }
    @Test @Config(qualifiers = TABLET) fun `on a tablet`() { start(TetraActivity::class.java); shot("tvtablet") }
}

class TaipeiScreenTest : ScreenTest<TaipeiActivity>() {
    override val touched: View get() = a.board
    private val g get() = a.game
    private fun tap(s: Int) { val p = a.board.middle(s); touch(MotionEvent.ACTION_DOWN, p); idle(20); touch(MotionEvent.ACTION_UP, p); idle(350) }
    private fun begin(l: Layout, n: Int) { prefs("taipei").edit().putString("game", "$l|$n|false|").commit(); start(TaipeiActivity::class.java) }

    @Test fun `playing by touch`() {
        begin(Layout.STANDARD, 617); named("Taipei Game #617"); shot("ta")
        menu("Phone", "Large print tiles"); shot("tasmallprint"); menu("Phone", "Shade tiles that are stuck"); shot("tashade"); menu("Phone", "Large print tiles"); menu("Phone", "Shade tiles that are stuck")
        val (x, y) = g.pairs().first(); tap(x); shot("tachosen"); tap(y); assertEquals(142, g.left); assertFalse(g.isHere(x))
        press("Back up"); assertEquals(144, g.left); assertFalse(named("Back up").isEnabled)
        press("Hint"); shot("tahint"); idle(3000)
        repeat(12) { g.pairs().firstOrNull()?.let { (p, q) -> tap(p); tap(q) } }; assertEquals(120, g.left); shot("taplay")
        val kept = g.save(); c.pause().stop().destroy(); start(TaipeiActivity::class.java); assertEquals(kept, g.save())
        menu("Game", "New"); shot("tagive", inDialog); press("Yes", inDialog); idle(); assertEquals(144, g.left); assertEquals(1, prefs("taipei").getInt("losses.STANDARD", 0))
        menu("Game", "Select..."); (views(inDialog).first { it is EditText } as EditText).setText("42"); press("OK", inDialog); named("Taipei Game #42")
        menu("Phone", "Statistics..."); shot("tastats", inDialog); press("OK", inDialog)
        for (l in listOf("Tower", "Bridge", "Cube")) { menu("Layout", l); assertEquals(l, g.layout.label); shot("ta$l") }
    }
    @Test fun `pinching to look closer`() {
        begin(Layout.STANDARD, 3)
        val s = g.layout.slots.indices.first { g.isFree(it) }; val before = a.board.middle(s)
        val mid = a.board.width / 2f to a.board.height / 2f
        touch(MotionEvent.ACTION_DOWN, mid.first - 100 to mid.second)
        touch(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), mid.first - 100 to mid.second, mid.first + 100 to mid.second)
        touch(MotionEvent.ACTION_MOVE, mid.first - 200 to mid.second, mid.first + 200 to mid.second)
        touch(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), mid.first - 200 to mid.second, mid.first + 200 to mid.second)
        touch(MotionEvent.ACTION_MOVE, mid.first - 180 to mid.second); touch(MotionEvent.ACTION_UP, mid.first - 180 to mid.second); idle()
        assertNotEquals(before, a.board.middle(s)); assertEquals("a pinch takes nothing", 144, g.left); shot("tazoom")
        val seen = g.pairs().firstOrNull { (p, q) -> listOf(p, q).all { a.board.middle(it).let { (x, y) -> x > 20 && y > 20 && x < a.board.width - 20 && y < a.board.height - 20 } } }
        if (seen != null) { tap(seen.first); tap(seen.second); assertEquals(142, g.left) }
        menu("Phone", "Show the whole table"); assertEquals(before, a.board.middle(s))
    }
    @Test fun `clearing the table, and getting stuck`() {
        // Take pairs at random until one game is won and another is stuck.
        var won = false; var stuck = false
        for (n in 1..400) {
            val t = Taipei.deal(Layout.BRIDGE, n); val r = kotlin.random.Random(n)
            var last = t.save()
            while (true) { val all = t.pairs(); if (all.isEmpty()) break; last = t.save(); all.random(r).let { (p, q) -> t.take(p, q) } }
            if (t.won && !won || !t.won && !stuck) {
                prefs("taipei").edit().putString("game", last).commit(); start(TaipeiActivity::class.java)
                while (g.pairs().isNotEmpty()) { val (p, q) = g.pairs().first(); tap(p); tap(q) }
                idle(1000)
                if (t.won) { won = true; shot("tawon", inDialog); assertEquals(1, prefs("taipei").getInt("wins.BRIDGE", 0)); press("Yes", inDialog); idle(); assertEquals(144, g.left) }
                else if (g.stuck) { stuck = true; shot("tastuck", inDialog); press("Back up", inDialog); assertTrue(g.pairs().isNotEmpty()) }
                c.pause().stop().destroy()
            }
            if (won && stuck) break
        }
        assertTrue(won); assertTrue(stuck)
    }
    @Test @Config(qualifiers = SIDE) fun `lying down`() { begin(Layout.STANDARD, 617); shot("taside") }
    @Test @Config(qualifiers = SMALL, sdk = [26]) fun `on a small old phone`() { begin(Layout.STANDARD, 617); shot("tasmall"); val (x, y) = g.pairs().first(); tap(x); tap(y); assertEquals(142, g.left) }
    @Test @Config(qualifiers = TABLET) fun `on a tablet`() { begin(Layout.STANDARD, 617); shot("tatablet") }
}
