package io.github.ejl191.mines

import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.TextView
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

private const val TINY_SIDE = "w533dp-h320dp-land-xhdpi"

class GolfScreenTest : TableTest<GolfActivity>() {
    private val g get() = a.game
    private fun tapColumn(n: Int) { val (x, y) = a.table.place(n, g.columns[n].lastIndex.coerceAtLeast(0)); tapAt(x + a.table.art.w / 2 to y + a.table.art.h * .5f) }
    private fun tapDeck() { val s = a.table.spots.first { it.pile == GolfStage.DECK }; tapAt(s.x + 10 to s.y + 10) }
    @Test fun `playing by touch`() {
        prefs("golf").edit().putString("game", Golf.deal(Random(4)).save()).commit(); start(GolfActivity::class.java)
        allInside(); shot("go"); val first = g.save()
        assertFalse(named("Undo").isEnabled)
        val no = (0..6).first { !g.can(it) }; tapColumn(no); assertEquals(first, g.save()); shot("gono")
        repeat(20) { if (!g.over && g.left > 14) { val i = (0..6).firstOrNull(g::can); if (i != null) { val left = g.left; tapColumn(i); assertEquals(left - 1, g.left) } else { val d = g.deck.size; tapDeck(); assertEquals(d - 1, g.deck.size) }; if (it == 8) shot("goplay") } }
        val kept = g.save(); c.pause().stop().destroy(); start(GolfActivity::class.java); assertEquals(kept, g.save())
        while (named("Undo").isEnabled) press("Undo"); assertEquals(first, g.save()); idle(300)
        repeat(60) { if (!g.over) { val i = (0..6).firstOrNull(g::can); if (i != null) tapColumn(i) else tapDeck() } }
        assertTrue(g.over); assertFalse(named("Undo").isEnabled); idle(900); shot("goover", inDialog); val left = g.left
        press("Yes", inDialog); idle(300); assertEquals(35, g.left); assertEquals(1, prefs("golf").getInt("losses.all", 0) + prefs("golf").getInt("wins.all", 0)); assertEquals(left, prefs("golf").getInt("fewest.all", 99))
        press("Deal"); menu("Game", "Statistics..."); shot("gostats", inDialog); press("OK", inDialog); assertEquals("an untouched deal is free", 1, prefs("golf").getInt("losses.all", 0) + prefs("golf").getInt("wins.all", 0))
        menu("Help", "How to play"); shot("gohelp", inDialog); press("OK", inDialog); menu("Help", "About Golf..."); shot("goabout", inDialog)
    }
    @Test @Config(qualifiers = SIDE) fun `lying down`() { start(GolfActivity::class.java); allInside(); shot("goside"); tapDeck(); assertEquals(15, g.deck.size); val i = (0..6).firstOrNull(g::can); if (i != null) { tapColumn(i); assertEquals(34, g.left) } }
    @Test @Config(qualifiers = SMALL, sdk = [26]) fun `on a small old phone`() { start(GolfActivity::class.java); allInside(); shot("gosmall") }
    @Test @Config(qualifiers = TINY_SIDE) fun `on a small phone lying down`() { start(GolfActivity::class.java); allInside(); shot("gosmallside") }
    @Test @Config(qualifiers = TABLET) fun `on a tablet`() { start(GolfActivity::class.java); allInside(); shot("gotablet") }
}

class TutScreenTest : TableTest<TutActivity>() {
    private val g get() = a.game
    private fun tapPlace(n: Int) {
        if (n < 28) { val (x, y) = a.table.place(n); tapAt(x + a.table.art.w / 2 to y + a.table.art.h * .8f) }
        else { val s = a.table.spots.last { it.pile == TutStage.PILE && it.index == g.waste.lastIndex - (n - 28) }; tapAt(s.x + a.table.art.w * .1f to s.y + a.table.art.h * .8f) }
    }
    private fun tapDeck() { val s = a.table.spots.first { it.pile == TutStage.DECK }; tapAt(s.x + 10 to s.y + 10) }
    @Test fun `playing by touch`() {
        prefs("tut").edit().putString("game", Tut.deal(Random(5)).save()).commit(); start(TutActivity::class.java)
        allInside(); shot("tu"); val first = g.save()
        tapPlace(0); named("That card is covered"); assertEquals(first, g.save())
        repeat(3) { tapDeck() }; assertEquals(15, g.deck.size); assertEquals(9, g.waste.size); shot("tupile")
        var taken = 0
        repeat(40) {
            val o = g.options().firstOrNull()
            if (g.won || g.stuck) return@repeat
            if (o != null) { val left = g.left; tapPlace(o.first); if (o.second >= 0) { if (taken == 1) shot("tuchosen"); tapPlace(o.second) }; assertTrue(g.left <= left); taken++ } else if (g.deck.isNotEmpty()) tapDeck() else { val n = g.waste.size; idle(100); val s = a.table.spots.first { it.pile == TutStage.PILE }; val p = s.x - a.table.art.w * .7f to s.y + 20; if (g.waste.isNotEmpty()) { shot("tuturn"); tapAt(p); assertEquals(n, g.deck.size) } }
        }
        assertTrue("$taken", taken > 6); shot("tuplay"); allInside()
        val kept = g.save(); c.pause().stop().destroy(); start(TutActivity::class.java); assertEquals(kept, g.save())
        press("Hint"); shot("tuhint"); idle(2000)
        while (named("Undo").isEnabled) press("Undo"); assertEquals(first, g.save())
        press("Deal"); assertNotEquals(first, g.save()); assertEquals(0, prefs("tut").getInt("losses.all", 0)); tapDeck(); press("Deal"); press("Yes", inDialog); assertEquals(1, prefs("tut").getInt("losses.all", 0))
        menu("Help", "How to play"); shot("tuhelp", inDialog)
    }
    private fun few(waste: List<Card>, vararg at: Pair<Int, Card>) {
        val tomb = MutableList(28) { -1 }; for ((n, card) in at) tomb[n] = card.faceUp.code
        prefs("tut").edit().putString("game", "false||${tomb.joinToString(".")}|${Piles.write(listOf(emptyList(), waste.map { it.faceUp }))}").commit(); start(TutActivity::class.java)
    }
    @Test fun `winning, and having no more pairs`() {
        few(listOf(Card(Suit.CLUBS, 4)), 0 to Card(Suit.HEARTS, 9), 1 to Card(Suit.CLUBS, 13)); tapPlace(1); assertEquals("a king goes at once", 1, g.left); tapPlace(28); tapPlace(0); assertTrue(g.won); idle(900); shot("tuwon", inDialog)
        assertEquals(1, prefs("tut").getInt("wins.all", 0)); press("Yes", inDialog); idle(300); assertEquals(28, g.left); assertEquals(1, prefs("tut").getInt("wins.all", 0)); assertEquals(0, prefs("tut").getInt("losses.all", 0))
        c.pause().stop().destroy()
        few(listOf(Card(Suit.CLUBS, 4)), 0 to Card(Suit.HEARTS, 9), 1 to Card(Suit.CLUBS, 9), 2 to Card(Suit.SPADES, 13)); tapPlace(28); tapPlace(1); assertTrue(g.stuck || g.left == 2); if (!g.stuck) tapPlace(2)
        assertTrue(g.stuck); idle(900); shot("tustuck", inDialog); press("Undo", inDialog); assertFalse(g.stuck)
    }
    @Test @Config(qualifiers = SIDE) fun `lying down`() { start(TutActivity::class.java); allInside(); tapDeck(); tapDeck(); assertEquals(18, g.deck.size); shot("tuside"); allInside() }
    @Test @Config(qualifiers = SMALL, sdk = [26]) fun `on a small old phone`() { start(TutActivity::class.java); allInside(); tapDeck(); shot("tusmall"); allInside() }
    @Test @Config(qualifiers = TINY_SIDE) fun `on a small phone lying down`() { start(TutActivity::class.java); allInside(); tapDeck(); shot("tusmallside"); allInside() }
    @Test @Config(qualifiers = TABLET) fun `on a tablet`() { start(TutActivity::class.java); allInside(); tapDeck(); shot("tutablet") }
}

/** A finger on a board that is not a card table. */
abstract class BoardTest<A : TableActivity> : ScreenTest<A>() {
    protected fun drag(vararg p: Pair<Float, Float>, half: () -> Unit = {}) {
        touch(MotionEvent.ACTION_DOWN, p[0])
        for ((from, to) in p.toList().zipWithNext()) for (n in 1..8) { idle(16); touch(MotionEvent.ACTION_MOVE, from.first + (to.first - from.first) * n / 8 to from.second + (to.second - from.second) * n / 8); if (n == 5) half() }
        touch(MotionEvent.ACTION_UP, p.last()); idle(50)
    }
    protected fun tap(p: Pair<Float, Float>, after: Long = 300) { touch(MotionEvent.ACTION_DOWN, p); idle(20); touch(MotionEvent.ACTION_UP, p); idle(after) }
    protected fun saysHere(text: String) = views(inDialog).any { it is TextView && it.text.contains(text) }
    /** Wait for the phone to think. */
    protected fun until(what: String, ok: () -> Boolean) { var n = 0; while (!ok() && n++ < 2000) { Thread.sleep(5); idle(50) }; assertTrue(what, ok()) }
    protected fun again(screen: Class<A>) { c.pause().stop().destroy(); start(screen) }
}

class PeggedScreenTest : BoardTest<PeggedActivity>() {
    override val touched: View get() = a.board
    private val g get() = a.game
    private fun at(h: Int) = a.board.middle(h)
    @Test fun `playing by touch`() {
        start(PeggedActivity::class.java); shot("pe"); assertEquals(Pegged.Pattern.CROSS, g.pattern)
        menu("Pattern", "Solitaire"); assertEquals(32, g.left); shot("pesol")
        drag(at(10), at(24)) { shot("pedrag") }; assertEquals(31, g.left); frames(80); shot("pehop"); frames(250)
        drag(at(24), at(25)); assertEquals("not a jump", 31, g.left)
        val hop = Pegged.HOLES.first { g.jumps(it).isNotEmpty() }; tap(at(hop)); shot("pechosen"); tap(at(g.jumps(hop)[0])); assertEquals(30, g.left)
        val kept = g.save(); again(PeggedActivity::class.java); assertEquals(kept, g.save())
        press("Undo"); press("Undo"); assertEquals(32, g.left); assertFalse(named("Undo").isEnabled)
        press("New"); assertEquals("nothing was played", 0, prefs("pegged").getInt("games.SOLITAIRE", 0))
        // Play until stuck.
        repeat(40) { Pegged.HOLES.firstOrNull { g.jumps(it).isNotEmpty() }?.let { drag(at(it), at(g.jumps(it)[0])) } }
        assertTrue(g.over); val left = g.left; idle(900); shot("peover", inDialog); press("OK", inDialog); press("Undo"); assertFalse("Undo still works", g.over)
        press("New"); assertEquals(1, prefs("pegged").getInt("games.SOLITAIRE", 0)); assertEquals(left, prefs("pegged").getInt("fewest.SOLITAIRE", 0))
        menu("Game", "Statistics..."); shot("pestats", inDialog); press("OK", inDialog); menu("Help", "How to play"); shot("pehelp", inDialog)
    }
    @Test fun `solving one`() {
        start(PeggedActivity::class.java)
        val seen = HashSet<Long>(); val way = mutableListOf<Pair<Int, Int>>(); val s = Pegged(Pegged.Pattern.CROSS)
        fun solve(): Boolean { if (s.perfect) return true; if (!seen.add(s.pegs)) return false; for (h in Pegged.HOLES) for (to in s.jumps(h)) { s.move(h, to); way += h to to; if (solve()) return true; way.removeAt(way.lastIndex); s.undo() }; return false }
        assertTrue(solve()); for ((from, to) in way) drag(at(from), at(to)); assertTrue(g.perfect); named("Perfect!"); idle(900); shot("pewon", inDialog)
        assertEquals(1, prefs("pegged").getInt("perfect.CROSS", 0)); press("Yes", inDialog); assertEquals(Pegged.Pattern.PLUS, g.pattern); assertEquals(1, prefs("pegged").getInt("games.CROSS", 0))
    }
    @Test @Config(qualifiers = SIDE) fun `lying down`() { start(PeggedActivity::class.java); shot("peside"); val h = Pegged.HOLES.first { g.jumps(it).isNotEmpty() }; drag(at(h), at(g.jumps(h)[0])); assertEquals(5, g.left) }
    @Test @Config(qualifiers = SMALL, sdk = [26]) fun `on a small old phone`() { start(PeggedActivity::class.java); shot("pesmall") }
    @Test @Config(qualifiers = TABLET) fun `on a tablet`() { start(PeggedActivity::class.java); shot("petablet") }
}

class KlotskiScreenTest : BoardTest<KlotskiActivity>() {
    override val touched: View get() = a.board
    private val g get() = a.game
    private fun at(x: Int, y: Int) = a.board.middle(x, y)
    private fun begin(level: Int) { prefs("klotski").edit().putString("game", Klotski(level).save()).commit(); start(KlotskiActivity::class.java) }
    /** The fewest slides to get the big block out from here. */
    private fun solve(k: Klotski): List<Triple<Int, Int, Int>> {
        val from = HashMap<String, Pair<String, Triple<Int, Int, Int>>?>(); fun key(s: String) = s.split('|')[2]
        val first = k.save(); from[key(first)] = null; val queue = ArrayDeque(listOf(first))
        while (queue.isNotEmpty()) {
            val now = queue.removeFirst()
            for (b in k.blocks.indices) for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                val m = Klotski.load(now)!!; if (!m.slide(b, dx, dy)) continue
                val s = m.save(); if (key(s) in from) continue
                from[key(s)] = key(now) to Triple(b, dx, dy)
                if (m.won) { val way = mutableListOf<Triple<Int, Int, Int>>(); var at: String = key(s); while (true) { val (before, step) = from[at] ?: break; way.add(0, step); at = before }; return way }
                queue += s.split('|').let { "${it[0]}|${it[1]}|${it[2]}|" }
            }
        }
        error("no way out")
    }
    @Test fun `sliding by touch`() {
        begin(Klotski.LEVELS.indexOfFirst { it.name == "Red Donkey" }); shot("kl")
        // AXXB/AXXB/CDDE/CFGE/H..I: the small one at the bottom left goes along, and another drops in behind it.
        val corner = g.blocks.indices.first { g.x(it) == 0 && g.y(it) == 4 }
        drag(at(0, 4), at(2, 4)) { shot("kldrag") }; assertEquals(2, g.x(corner)); assertEquals(1, g.moves); frames(200)
        drag(at(0, 3), at(0, 4)); assertEquals("a tall one moves down", 2, g.moves); frames(100)
        drag(at(1, 0), at(1, 3)); assertEquals("the big one is shut in", 2, g.moves); frames(100); shot("klplay")
        val kept = g.save(); again(KlotskiActivity::class.java); assertEquals(kept, g.save())
        press("Undo"); press("Undo"); assertEquals(0, g.moves); assertFalse(named("Undo").isEnabled)
        // Round a corner in one go: the corner piece goes along, then up behind the one that left.
        val small = g.blocks.indices.first { g.x(it) == 1 && g.y(it) == 3 }
        drag(at(1, 3), at(1, 4), at(2, 4)); assertEquals(2, g.x(small)); assertEquals(4, g.y(small)); assertEquals(1, g.moves)
        menu("Level", "Choose..."); shot("kllevels", inDialog); views(inDialog).first { it is TextView && it.text.startsWith("4. ") }.performClick(); idle(); assertEquals(3, g.number); assertFalse(dialog.isShowing); shot("kl4")
        menu("Level", "Next"); assertEquals(4, g.number); menu("Level", "Previous"); menu("Level", "Previous"); assertEquals(2, g.number); menu("Help", "How to play"); shot("klhelp", inDialog)
    }
    @Test fun `getting it out`() {
        begin(0)
        for ((b, dx, dy) in solve(Klotski(0))) { val (cx, cy) = g.blocks[b].cells[0]; val x = g.x(b) + cx; val y = g.y(b) + cy; drag(at(x, y), at(x + dx, y + dy)); frames(48) }
        assertTrue(g.won); frames(300); shot("klout"); idle(900); shot("klwon", inDialog); assertTrue(saysHere("${g.moves} moves")); assertEquals(g.moves, prefs("klotski").getInt("best.0", 0)); assertTrue(g.moves >= Klotski.LEVELS[0].best)
        press("Yes", inDialog); assertEquals(1, g.number); assertEquals(0, g.moves)
    }
    @Test @Config(qualifiers = SIDE) fun `lying down`() { begin(3); shot("klside") }
    @Test @Config(qualifiers = SMALL, sdk = [26]) fun `on a small old phone`() { begin(14); shot("klsmall") }
    @Test @Config(qualifiers = TINY_SIDE) fun `on a small phone lying down`() { begin(18); shot("klsmallside") }
    @Test @Config(qualifiers = TABLET) fun `on a tablet`() { begin(20); shot("kltablet") }
}

class DropScreenTest : BoardTest<DropActivity>() {
    override val touched: View get() = a.board
    private val g get() = a.game
    private fun column(n: Int) = a.board.middle((g.rows - 1) * g.columns + n)
    @Test fun `against the phone`() {
        start(DropActivity::class.java); shot("dr"); assertFalse(named("Undo").isEnabled)
        touch(MotionEvent.ACTION_DOWN, column(1)); idle(20); shot("draim"); touch(MotionEvent.ACTION_MOVE, column(3)); touch(MotionEvent.ACTION_UP, column(3)); assertEquals(listOf(3), g.moves); frames(100); shot("drfall")
        until("the phone answers") { g.moves.size == 2 }; idle(600); assertEquals(1, g.turn); shot("drtwo")
        val kept = g.save(); again(DropActivity::class.java); assertEquals(kept, g.save()); press("Undo"); assertEquals("both go back", 0, g.moves.size)
        prefs("tictacdrop").edit().putString("game", "RECTANGLE|6|7|4|false|0162516").commit(); c.pause().stop().destroy()
        prefs("tictacdrop").edit().putString("game", "RECTANGLE|6|7|4|false|010101").commit(); start(DropActivity::class.java); tap(column(0), 700); assertEquals(1, g.winner); named("You won"); shot("drwon"); until("it is counted") { g.counted }; idle(900); shot("drwondlg", inDialog)
        assertEquals(1, prefs("tictacdrop").getInt("wins.0", 0)); press("Yes", inDialog); idle(500); assertEquals(0, g.moves.size); assertEquals(1, prefs("tictacdrop").getInt("wins.0", 0))
        menu("Game", "Statistics..."); shot("drstats", inDialog)
    }
    @Test fun `other grids and two players`() {
        start(DropActivity::class.java)
        menu("Options", "Grid..."); shot("drgrid", inDialog); press("Triangle", inDialog); press("More: Columns", inDialog); press("More: Columns", inDialog); press("More: Rows", inDialog); press("OK", inDialog); assertEquals(TicTacDrop.Shape.TRIANGLE, g.shape); assertEquals(9, g.columns); assertEquals(7, g.rows); shot("drtri")
        menu("Options", "Players..."); shot("drplayers", inDialog); press("Someone beside you", inDialog); press("OK", inDialog); named("Red's turn"); tap(column(4), 700); named("Yellow's turn"); tap(column(4), 700); tap(column(3), 700); assertEquals(listOf(4, 4, 3), g.moves); shot("drboth"); press("Undo"); assertEquals(2, g.moves.size)
        menu("Options", "Grid..."); press("Diamond", inDialog); repeat(6) { press("Fewer: Columns", inDialog); press("Fewer: Rows", inDialog) }; press("More: How many in a line wins", inDialog); val box = inDialog; press("OK", inDialog); shot("drnofit", inDialog); assertEquals("asked again", 9, g.columns); press("OK", inDialog); press("Fewer: How many in a line wins", box); press("Fewer: How many in a line wins", box); press("OK", box); assertEquals(3, g.need); assertEquals(4, g.columns); shot("drdiamond")
        menu("Options", "Players..."); press("The phone", inDialog); views(inDialog).filter { it is TextView && it.text == "The phone" }.last().performClick(); press("OK", inDialog); until("the phone goes first") { g.moves.size == 1 }; idle(500); assertFalse("its first ball stays", named("Undo").isEnabled)
    }
    @Test @Config(qualifiers = SIDE) fun `lying down`() { prefs("tictacdrop").edit().putString("game", "DIAMOND|9|9|5|false|443322").commit(); start(DropActivity::class.java); shot("drside") }
    @Test @Config(qualifiers = SMALL, sdk = [26]) fun `on a small old phone`() { start(DropActivity::class.java); shot("drsmall"); menu("Options", "Grid..."); shot("drsmallgrid", inDialog) }
    @Test @Config(qualifiers = TABLET) fun `on a tablet`() { start(DropActivity::class.java); shot("drtablet") }
}

class RodentScreenTest : BoardTest<RodentActivity>() {
    override val touched: View get() = a.scene
    private val g get() = a.game
    private val n = Rodent.N
    private fun put(g: Rodent) { prefs("rodent").edit().putString("game", g.save()).commit(); start(RodentActivity::class.java) }
    private fun put(mouse: Int, cats: List<Int>, waves: Int, lives: Int, fill: Map<Int, Char>, score: Int = 0) {
        val map = String(CharArray(n * n) { fill[it] ?: if (it % n == 0 || it % n == n - 1 || it < n || it >= n * (n - 1)) '#' else '.' })
        prefs("rodent").edit().putString("game", "1|$score|$lives|0|$waves|0|PLAY|SNAIL|$mouse|$map|${cats.joinToString(";") { "$it,9999" }}|").commit(); start(RodentActivity::class.java)
    }
    private fun at(x: Int, y: Int) = y * n + x
    private fun swipe(dx: Int, dy: Int, hold: Int = 0) {
        val p = a.scene.middle(at(11, 11)); val d = a.resources.displayMetrics.density * 30
        touch(MotionEvent.ACTION_DOWN, p); touch(MotionEvent.ACTION_MOVE, p.first + dx * d to p.second + dy * d); if (hold > 0) frames(hold); touch(MotionEvent.ACTION_UP, p.first + dx * d to p.second + dy * d)
    }
    private fun key(dx: Int, dy: Int) { val p = a.scene.key(dx, dy); touch(MotionEvent.ACTION_DOWN, p); idle(20); touch(MotionEvent.ACTION_UP, p) }

    @Test fun `moving by touch`() {
        put(Rodent.begin(1, Rodent.Speed.SNAIL, Random(3))); shot("ro"); val still = g.save(); frames(300); assertEquals("nothing moves until it is started", still, g.save())
        tap(a.scene.middle(at(11, 11)), 0); frames(50); val mid = g.mouse; assertEquals(at(11, 11), mid)
        swipe(1, 0); assertEquals(mid + 1, g.mouse); swipe(-1, 0); assertEquals(mid, g.mouse); swipe(0, -1); assertEquals("a short swipe is one step", mid - n, g.mouse)
        key(0, 1); assertEquals(mid, g.mouse); key(0, 1); key(-1, -1); assertEquals("not cornerwise through a block", mid + n, g.mouse)
        val from = g.mouse; swipe(1, 0, 700); val far = g.mouse - from; assertTrue("$far", far in 3..7); shot("roplay")
        val kept = { g.save() }; press("Pause"); val away = kept(); frames(400); assertEquals(away, kept()); shot("ropause"); swipe(1, 0); assertEquals("no moves while paused", away, kept())
        again(RodentActivity::class.java); assertEquals(away, kept()); press("Go on"); frames(200); assertNotEquals(away, kept())
        menu("Speed", "Fast"); assertEquals(Rodent.Speed.FAST, g.speed); menu("Help", "How to play"); shot("rohelp", inDialog)
    }
    @Test fun `cheese, a new level, and being caught`() {
        val pen = (1..3).flatMap { x -> (1..3).map { at(x, it) } }.filter { it != at(1, 1) && it != at(2, 1) }.associateWith { 'b' }
        put(at(5, 1), listOf(at(1, 1)), 0, 3, pen, 200); tap(a.scene.middle(at(11, 11)), 0); frames(50); shot("rocat"); swipe(-1, 0); assertEquals(1, g.cats.size); swipe(-1, 0); assertEquals(Rodent.State.PASSED, g.state); frames(200); shot("rocheese"); idle(1000); shot("ropassed", inDialog)
        press("OK", inDialog); assertEquals(2, g.level); assertEquals(200, g.score); shot("ro2"); c.pause().stop().destroy()
        put(at(5, 5), listOf(at(6, 6)), 1, 2, emptyMap(), 300); tap(a.scene.middle(at(11, 11)), 0); swipe(1, 1); assertEquals(Rodent.State.CAUGHT, g.state); assertEquals(1, g.lives); frames(200); shot("rocaught"); frames(1300); assertEquals(Rodent.State.PLAY, g.state); shot("roback")
        val cat = g.cats[0].at; c.pause().stop().destroy(); put(cat - 1, listOf(cat), 1, 1, emptyMap(), 300); tap(a.scene.middle(at(11, 11)), 0); swipe(1, 0); assertEquals(Rodent.State.OVER, g.state); frames(100); idle(1200); shot("roover", inDialog)
        (views(inDialog).first { it is EditText } as EditText).setText("Ada"); press("OK", inDialog); idle(); named("Ada", inDialog); named("300", inDialog); press("OK", inDialog); assertEquals(1, g.level); assertEquals(0, g.score)
        menu("Game", "Start at level..."); shot("rolevel", inDialog); press("+10", inDialog); press("+1", inDialog); press("OK", inDialog); assertEquals(12, g.level); shot("ro12")
    }
    @Test @Config(qualifiers = SIDE) fun `lying down`() { put(Rodent.begin(8, random = Random(2))); shot("roside"); tap(a.scene.middle(at(11, 11)), 0); key(0, -1); assertEquals(at(11, 10), g.mouse) }
    @Test @Config(qualifiers = SMALL, sdk = [26]) fun `on a small old phone`() { put(Rodent.begin(15, random = Random(2))); shot("rosmall"); tap(a.scene.middle(at(11, 11)), 0); key(-1, 0); assertEquals(at(10, 11), g.mouse) }
    @Test @Config(qualifiers = TINY_SIDE) fun `on a small phone lying down`() { put(Rodent.begin(5, random = Random(2))); shot("rosmallside") }
    @Test @Config(qualifiers = TABLET) fun `on a tablet`() { put(Rodent.begin(23, random = Random(2))); shot("rotablet") }
}

class InkScreenTest : BoardTest<InkActivity>() {
    override val touched: View get() = a.scene
    private val g get() = a.game
    private fun at(x: Double, y: Double) = a.scene.point(x, y)
    private fun put(board: Int, queue: String, balls: String, blocks: Int = 0, score: Int = 0) {
        val f = InkBall.begin(0, Random(1)).let { var b = it; repeat(board) { b = b.next() }; b }.save().split('|').toMutableList()
        f[2] = "$score"; f[4] = "$blocks"; f[6] = "99.0"; f[8] = queue; f[9] = balls; prefs("inkball").edit().putString("game", f.joinToString("|")).commit(); start(InkActivity::class.java)
    }
    @Test fun `drawing by touch`() {
        put(1, "101", "8.0,8.0,3.4,0.0,1"); shot("in"); val kept = g.save(); frames(200); assertEquals(kept, g.save()); drag(at(4.0, 4.0), at(6.0, 6.0)); assertTrue("nothing is drawn while it waits", g.ink.isEmpty())
        tap(at(8.0, 3.0), 0); frames(50); drag(at(10.0, 6.0), at(10.6, 8.0), at(10.0, 11.0)) { shot("indraw") }; assertEquals(1, g.ink.size); assertTrue(g.ink[0].points.size > 20); shot("inline")
        frames(900); assertTrue("the ball hit it", g.ink.isEmpty()); assertTrue(g.balls[0].dx < 0)
        press("Pause"); val away = g.save(); frames(300); assertEquals(away, g.save()); shot("inpause"); again(InkActivity::class.java); assertEquals(away, g.save()); press("Go on"); frames(100); assertNotEquals(away, g.save())
        menu("Help", "How to play"); shot("inhelp", inDialog)
    }
    @Test fun `bricks, a new board, and the wrong hole`() {
        put(1, "", "4.0,6.0,0.0,3.4,1", 1); tap(at(8.0, 8.0), 0); frames(20)
        touch(MotionEvent.ACTION_DOWN, at(10.5, 9.5)); idle(500); assertEquals(0, g.blocks); assertEquals('x', g.tile(10, 9)); touch(MotionEvent.ACTION_UP, at(10.5, 9.5)); shot("inbrick")
        frames(2600); assertEquals(InkBall.State.PASSED, g.state); idle(700); shot("inpassed", inDialog); val score = g.score; assertTrue(score > 200); press("OK", inDialog); assertEquals(2, g.board); assertEquals(score, g.score); shot("in3"); c.pause().stop().destroy()
        put(1, "11", "4.0,9.0,0.0,3.4,2", 0, 900); tap(at(8.0, 8.0), 0); frames(1500); assertEquals(InkBall.State.OVER, g.state); idle(1000); shot("inover", inDialog); assertTrue(saysHere("wrong colour"))
        (views(inDialog).first { it is EditText } as EditText).setText("Ada"); press("OK", inDialog); idle(); named("Ada", inDialog); press("OK", inDialog); assertEquals(0, g.board); assertEquals(0, g.score)
        menu("Difficulty", "Expert"); assertEquals(16, g.board); shot("in17")
    }
    @Test fun `every board`() { for (b in InkBall.ROOMS.indices) { put(b, InkBall.ROOMS[b].balls, ""); shot("inroom${b + 1}", a.scene); c.pause().stop().destroy() }; start(InkActivity::class.java) }
    @Test @Config(qualifiers = SIDE) fun `lying down`() { put(9, "1234", "8.0,8.0,3.4,1.0,1"); shot("inside") }
    @Test @Config(qualifiers = SMALL, sdk = [26]) fun `on a small old phone`() { put(13, "12341", "8.0,8.0,3.4,1.0,4"); shot("insmall") }
    @Test @Config(qualifiers = TINY_SIDE) fun `on a small phone lying down`() { put(6, "12341", "8.0,8.0,3.4,1.0,4"); shot("insmallside") }
    @Test @Config(qualifiers = TABLET) fun `on a tablet`() { put(18, "1234", ""); shot("intablet") }
}

class ChessScreenTest : BoardTest<ChessActivity>() {
    override val touched: View get() = a.board
    private val g get() = a.game
    private fun sq(s: String) = (8 - (s[1] - '0')) * 16 + (s[0] - 'a')
    private fun at(s: String) = a.board.middle(sq(s))
    private fun put(fen: String, moves: String = "", more: android.content.SharedPreferences.Editor.() -> Unit = {}) { prefs("chess").edit().putString("game", "false|$fen|$moves").apply(more).commit(); start(ChessActivity::class.java) }
    @Test fun `against the phone`() {
        prefs("chess").edit().putInt("level", 6).commit(); start(ChessActivity::class.java); shot("ch")
        tap(at("g1")); shot("chdots"); tap(at("g3")); assertEquals("not a knight's move", 0, g.moves.size); drag(at("e2"), at("e4")) { shot("chdrag") }; assertEquals("e4", g.written[0]); until("the phone answers") { g.moves.size == 2 }; idle(500); frames(300); shot("chtwo")
        tap(at("g1")); tap(at("f3")); assertEquals("Nf3", g.written[2]); until("the phone answers") { g.moves.size == 4 }; idle(500)
        val kept = g.save(); again(ChessActivity::class.java); assertEquals(kept, g.save()); press("Undo"); assertEquals("both go back", 2, g.moves.size)
        press("Hint"); until("a hint") { views(screen).none { it is TextView && it.text == "Thinking..." } }; shot("chhint"); assertEquals(2, g.moves.size); idle(3500)
        menu("Board", "Turn the board round"); shot("chturned"); drag(at("d2"), at("d4")); assertEquals(3, g.moves.size)
        menu("Board", "Moves so far..."); shot("chmoves", inDialog); press("OK", inDialog)
        menu("Game", "New, playing black"); shot("chgiveup", inDialog); press("Yes", inDialog); assertEquals(1, prefs("chess").getInt("losses.6", 0)); until("white is the phone") { g.moves.size == 1 }; idle(500); frames(300); shot("chblack"); assertFalse("its first move stays", named("Undo").isEnabled)
        menu("Help", "How to play"); shot("chhelp", inDialog); press("OK", inDialog); menu("Help", "How the pieces move"); shot("chpieces", inDialog)
    }
    @Test fun `promotion, mate, and a draw`() {
        put("7k/P7/8/8/8/8/8/K7 w - - 0 1", more = { putInt("level", 3) }); drag(at("a7"), at("a8")); shot("chgrow", inDialog); press("Cancel", inDialog); assertEquals("not moved", 0, g.moves.size); drag(at("a7"), at("a8")); press("Rook", inDialog); assertEquals("a8=R+", g.written[0]); c.pause().stop().destroy()
        put("6k1/5ppp/8/8/8/8/5PPP/R5K1 w - - 0 1", more = { putInt("level", 3) }); tap(at("a1")); tap(at("a8")); assertEquals("Ra8#", g.written[0]); until("it is counted") { g.counted }; shot("chmate"); shot("chmatedlg", inDialog); assertTrue(saysHere("You won!")); assertEquals(1, prefs("chess").getInt("wins.3", 0))
        press("Yes", inDialog); assertEquals(0, g.moves.size); assertEquals(1, prefs("chess").getInt("wins.3", 0)); menu("Game", "Statistics..."); shot("chstats", inDialog); press("OK", inDialog); c.pause().stop().destroy()
        put("7k/8/5K2/6Q1/8/8/8/8 w - - 0 1"); drag(at("g5"), at("g6")); assertEquals(Chess.End.STALEMATE, g.end); until("it is counted") { g.counted }; assertTrue(saysHere("Stalemate")); assertEquals(1, prefs("chess").getInt("draws.2", 0) + prefs("chess").getInt("draws.3", 0))
    }
    @Test fun `two players`() {
        start(ChessActivity::class.java); menu("Game", "New, for two players"); named("White's turn"); drag(at("f2"), at("f3")); named("Black's turn"); idle(1000); assertEquals("nobody else moves", 1, g.moves.size); drag(at("e7"), at("e5")); drag(at("g2"), at("g4")); drag(at("d8"), at("h4")); assertEquals("f3 e5 g4 Qh4#", g.written.joinToString(" ")); idle(800); assertTrue(saysHere("Black won")); assertEquals(0, (1..10).sumOf { prefs("chess").getInt("losses.$it", 0) })
        press("Yes", inDialog); assertEquals(0, g.moves.size); drag(at("e2"), at("e4")); press("Undo"); assertEquals(0, g.moves.size)
    }
    private val busy = "e2e4 e7e5 g1f3 b8c6 f1c4 g8f6 e1g1 f6e4 d2d4 e5d4 f1e1 d7d5 c4d5 d8d5 b1c3"
    @Test @Config(qualifiers = SIDE) fun `lying down`() { put(Board.START, busy, { putBoolean("both", true) }); shot("chside") }
    @Test @Config(qualifiers = SMALL, sdk = [26]) fun `on a small old phone`() { put(Board.START, busy, { putBoolean("both", true) }); shot("chsmall"); tap(at("d5")); shot("chsmalldots") }
    @Test @Config(qualifiers = TINY_SIDE) fun `on a small phone lying down`() { put(Board.START, busy, { putBoolean("both", true) }); shot("chsmallside") }
    @Test @Config(qualifiers = TABLET) fun `on a tablet`() { put(Board.START, busy, { putBoolean("both", true) }); shot("chtablet") }
}
