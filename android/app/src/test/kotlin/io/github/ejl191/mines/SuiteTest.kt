package io.github.ejl191.mines

import android.content.Context
import android.content.pm.ShortcutManager
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

internal const val SIDE = "w866dp-h411dp-land-420dpi"
internal const val SMALL = "w320dp-h533dp-port-xhdpi"
internal const val TABLET = "w800dp-h1200dp-port-xhdpi"
internal fun prefs(name: String) = RuntimeEnvironment.getApplication().getSharedPreferences(name, Context.MODE_PRIVATE)

/** Everything that can be tapped is on the screen. */
internal fun fits(v: View, screen: View) {
    val at = IntArray(2).also(v::getLocationInWindow)
    assertTrue("$v at ${at.toList()}", at[0] >= 0 && at[1] >= 0 && at[0] + v.width <= screen.width && at[1] + v.height <= screen.height)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CardArtTest {
    @Test fun `only the corner marks show on a covered card`() {
        for (want in 80..240 step 7) for (rank in 1..13) {
            val art = CardArt(want, true, Back.BLUE)
            val face = art.face(Card(Suit.SPADES, rank).faceUp)
            for (y in art.h / 20 until art.show) for (x in art.w * 9 / 20..art.w * 11 / 20)
                assertEquals("rank $rank, $want wide, at $x, $y of ${art.show}", -1, face.getPixel(x, y))
        }
    }
}

class GamesTest : ScreenTest<MainActivity>() {
    override val touched get() = screen
    private fun check(name: String) {
        start(MainActivity::class.java)
        shot(name)
        for (p in Program.entries) {
            // On the smallest phones some icons are a slide away.
            val list = views(screen).first { it is ScrollView } as ScrollView; val icon = named(p.label)
            val at = Rect().also(icon::getDrawingRect); list.offsetDescendantRectToMyCoords(icon, at); list.scrollTo(0, at.bottom - list.height); idle()
            assertTrue(p.label, at.top >= list.scrollY && at.bottom <= list.scrollY + list.height)
            fits(named(p.label), screen)
            press(p.label)
            assertEquals(p.screen.name, shadowOf(a).nextStartedActivity.component!!.className)
        }
    }
    @Test fun `every game opens from the window and from the app icon`() {
        check("games")
        val m = a.getSystemService(ShortcutManager::class.java)
        assertEquals(Program.entries.map { it.label }.take(m.maxShortcutCountPerActivity), m.dynamicShortcuts.sortedBy { it.rank }.map { it.shortLabel.toString() })
        // The games played last come first in the list that the app's icon opens.
        c.pause().resume(); assertEquals(Program.entries.last().label, m.dynamicShortcuts.minBy { it.rank }.shortLabel.toString())
        press("File"); shot("gamesmenu", popup.contentView); popup.dismiss()
        menu("File", "Hearts"); assertEquals(HeartsActivity::class.java.name, shadowOf(a).nextStartedActivity.component!!.className)
        menu("Help", "About these games..."); shot("gamesabout", inDialog); press("OK", inDialog)
        menu("File", "Exit"); assertTrue(a.isFinishing)
    }
    @Test @Config(qualifiers = SIDE) fun `lying down`() = check("gamesside")
    @Test @Config(qualifiers = SMALL, sdk = [26]) fun `on a small old phone`() = check("gamessmall")
    @Test @Config(qualifiers = "w533dp-h320dp-land-xhdpi") fun `on a small phone lying down`() = check("gamessmallside")
    @Test @Config(qualifiers = "w360dp-h640dp-port-xxhdpi") fun `on a common older phone`() = check("games360")
}

abstract class TableTest<A : CardActivity> : ScreenTest<A>() {
    override val touched: View get() = a.table
    internal fun board() = a.table
    protected fun spot(pile: Int, index: Int) = a.table.spots.first { it.pile == pile && it.index == index }
    protected fun point(s: Spot) = s.x + a.table.art.w * .4f to s.y + a.table.art.peek * .5f
    protected fun tapAt(p: Pair<Float, Float>) { touch(MotionEvent.ACTION_DOWN, p); idle(30); touch(MotionEvent.ACTION_UP, p); idle(400) }
    protected fun drag(from: Pair<Float, Float>, to: Pair<Float, Float>, half: () -> Unit = {}) {
        touch(MotionEvent.ACTION_DOWN, from)
        for (n in 1..8) { idle(16); touch(MotionEvent.ACTION_MOVE, from.first + (to.first - from.first) * n / 8 to from.second + (to.second - from.second) * n / 8); if (n == 5) half() }
        touch(MotionEvent.ACTION_UP, to); idle(400)
    }
    /** Every card is on the table. */
    protected fun allInside() {
        val t = a.table
        for (s in t.spots) assertTrue("${s.card} at ${s.x}, ${s.y} on ${t.width} x ${t.height}", s.x >= 0 && s.y >= 0 && s.x + t.art.w <= t.width && s.y + t.art.h <= t.height)
    }
}

/** Enough of every card in a row shows to read what it is. */
internal fun TableTest<*>.readable(pile: Int) {
    val row = board().spots.filter { it.pile == pile && it.card.up }
    for ((x, y) in row.zipWithNext()) assertTrue("${y.y - x.y} of ${board().art.peek}", y.y - x.y > board().art.peek * .85f)
}

class SolitaireScreenTest : TableTest<SolitaireActivity>() {
    private val g get() = a.game
    /** Red queen on black king, an ace to send home, and a card to turn over. */
    private fun setUp(edit: String = "") {
        val up = { s: Suit, r: Int -> Card(s, r).faceUp }
        val piles = List(13) { mutableListOf<Card>() }
        piles[6] += listOf(Card(Suit.CLUBS, 9), up(Suit.HEARTS, 12), up(Suit.SPADES, 11))
        piles[7] += up(Suit.SPADES, 13)
        piles[8] += listOf(up(Suit.DIAMONDS, 1))
        piles[1] += listOf(up(Suit.CLUBS, 5), up(Suit.HEARTS, 10), up(Suit.DIAMONDS, 10))
        val used = piles.flatten().map { it.id }.toSet()
        piles[0] += Card.deck().filter { it.id !in used }
        prefs("solitaire").edit().putString("game", "true|STANDARD|true|0|0|0|false|3|0|${Piles.write(piles)}|").commit()
        start(SolitaireActivity::class.java)
    }

    @Test fun `playing by touch`() {
        setUp()
        shot("sol")
        allInside()
        drag(point(spot(6, 1)), point(spot(7, 0))) { shot("soldrag") }
        assertEquals("KS QH JS", g.piles[7].joinToString(" "))
        tapAt(point(spot(6, 0))); assertTrue(g.piles[6][0].up); assertEquals(5, g.score)
        drag(point(spot(1, 2)), point(spot(8, 0))); assertEquals("ten does not go on an ace", 3, g.waste.size)
        val ace = point(spot(8, 0)); touch(MotionEvent.ACTION_DOWN, ace); idle(20); touch(MotionEvent.ACTION_UP, ace); idle(60)
        touch(MotionEvent.ACTION_DOWN, ace); idle(20); touch(MotionEvent.ACTION_UP, ace); idle(400)
        assertEquals(listOf("AD"), Solitaire.SUITS.flatMap { g.piles[it] }.map { "$it" }); assertEquals(15, g.score)
        drag(point(spot(1, 2)), point(spot(7, 2))); assertEquals(20, g.score); assertEquals(2, g.spread)
        press("Undo"); assertEquals(15, g.score); assertFalse(named("Undo").isEnabled)
        tapAt(point(spot(0, 0))); assertEquals(6, g.waste.size)
        shot("solplay")
        while (g.seconds % 10 != 0) idle(200)
        val then = g.seconds; val had = g.score; idle(10_000); assertEquals(then + 10, g.seconds); assertEquals(had - 2, g.score); named("Score: ${g.score}    Time: ${g.seconds}")
        val kept = g.save(); c.pause().stop().destroy(); start(SolitaireActivity::class.java); assertEquals(kept, g.save())
    }

    @Test fun `the options and the card backs`() {
        start(SolitaireActivity::class.java)
        shot("solnew")
        press("Game"); shot("solmenu", popup.contentView); popup.dismiss()
        menu("Game", "Options..."); shot("soloptions", inDialog)
        press("Vegas", inDialog); press("Draw One", inDialog); press("OK", inDialog)
        assertEquals(Scoring.VEGAS, g.scoring); assertFalse(g.three); assertEquals(-52, g.score); named("Score: -$52    Time: 0")
        while (g.stock.isNotEmpty()) tapAt(point(spot(0, 0)))
        shot("solcross")
        val was = g.waste.size; tapAt(a.table.width * .07f to a.table.height * .05f); assertEquals(was, g.waste.size)
        menu("Game", "Options..."); press("Status bar", inDialog); press("Outline dragging", inDialog); press("OK", inDialog)
        assertEquals("the same game goes on", was, g.waste.size); assertTrue(a.table.outline)
        menu("Game", "Deck..."); shot("soldeck", inDialog); press("Lighthouse", inDialog); press("OK", inDialog)
        press("Game"); press("Deal", popup.contentView); shot("solback")
        menu("Phone", "Large print cards"); assertFalse(a.table.art.big); shot("solclassic")
    }

    @Test fun `winning sets the cards bouncing, then offers another deal`() {
        val piles = List(13) { mutableListOf<Card>() }
        Suit.entries.forEachIndexed { n, s -> piles[2 + n] += (1..13).map { Card(s, it).faceUp } }
        piles[6] += piles[5].takeLastOff(1); piles[7] += piles[4].takeLastOff(1)
        prefs("solitaire").edit().putString("game", "true|STANDARD|true|90|140|0|true|0|0|${Piles.write(piles)}|").commit()
        start(SolitaireActivity::class.java)
        // Holding the table sends everything home.
        val empty = a.table.width / 2f to a.table.height * .9f
        touch(MotionEvent.ACTION_DOWN, empty); idle(600); touch(MotionEvent.ACTION_UP, empty)
        assertTrue(g.won); assertEquals(110 + 5000, g.score)
        idle(400); assertTrue(a.table.showing)
        frames(9000); shot("solwin")
        tapAt(empty); assertFalse(a.table.showing)
        shot("solagain", inDialog); named("Bonus: 5000\n\nDeal again?", inDialog)
        press("Yes", inDialog); assertFalse(g.won); assertEquals(24, g.stock.size); allInside()
    }

    @Test @Config(qualifiers = SIDE) fun `lying down`() { start(SolitaireActivity::class.java); allInside(); shot("solside") }
    @Test @Config(qualifiers = SMALL, sdk = [26]) fun `on a small old phone`() { start(SolitaireActivity::class.java); allInside(); shot("solsmall") }
    @Test @Config(qualifiers = TABLET) fun `on a tablet`() { start(SolitaireActivity::class.java); allInside(); shot("soltablet") }

    @Test fun `the longest row still fits`() {
        val piles = List(13) { mutableListOf<Card>() }
        piles[12] += (1..6).map { Card(Suit.CLUBS, it) } + (13 downTo 1).map { Card(if (it % 2 == 0) Suit.HEARTS else Suit.SPADES, it).faceUp }
        val used = piles.flatten().map { it.id }.toSet(); piles[0] += Card.deck().filter { it.id !in used }
        prefs("solitaire").edit().putString("game", "true|STANDARD|true|0|0|0|false|0|0|${Piles.write(piles)}|").commit()
        start(SolitaireActivity::class.java); allInside(); shot("sollong")
        RuntimeEnvironment.setQualifiers(SIDE)
        c.pause().stop().destroy(); start(SolitaireActivity::class.java); allInside(); readable(12); shot("sollongside")
        repeat(3) { tapAt(point(a.table.spots.last { it.pile == 0 })) }; allInside()
        // From the far row to a suit at the other side.
        drag(point(a.table.spots.last { it.pile == 12 }), point(Spot(Card(Suit.CLUBS, 1), a.table.width - a.table.art.w * 1.1f, a.table.height * .1f)))
        assertEquals(1, Solitaire.SUITS.sumOf { g.piles[it].size }); allInside(); shot("solsideplay")
    }
}

class SpiderScreenTest : TableTest<SpiderActivity>() {
    private val g get() = a.game
    private fun begin(level: String = "Easy: One Suit") { start(SpiderActivity::class.java); press(level, inDialog); press("OK", inDialog); idle(900) }

    @Test fun `playing by touch`() {
        start(SpiderActivity::class.java); idle(100)
        shot("spidifficulty", inDialog); press("OK", inDialog); idle(900)
        assertEquals(1, g.suits); allInside(); shot("spi")
        val h = g.hints().first { g.piles[it.to].isNotEmpty() }
        val from = spot(h.from, g.piles[h.from].size - h.count); val to = a.table.spots.last { it.pile == h.to }
        val was = g.save()
        drag(point(from), point(to)); assertNotEquals(was, g.save()); assertEquals(499, g.score); named("Suits: 0 of 8")
        press("Undo"); assertEquals(498, g.score)
        press("Hint"); idle(100); assertTrue(a.table.marked.isNotEmpty()); shot("spihint"); idle(1500); assertTrue(a.table.marked.isEmpty())
        press("Deal!"); idle(900); assertEquals(40, g.stock.size); assertFalse(g.canUndo); shot("spideal"); allInside()
        tapAt(point(a.table.spots.last { it.pile == Spider.STOCK })); idle(900); assertEquals(30, g.stock.size)
        menu("Game", "Save This Game"); val kept = g.save()
        press("Deal!"); idle(900); menu("Game", "Open Last Saved Game"); press("Yes", inDialog); idle(900); assertEquals(kept, g.save())
        press("Game"); shot("spimenu", popup.contentView); press("New Game", popup.contentView); press("Yes", inDialog); idle(900)
        menu("Game", "Statistics..."); shot("spistats", inDialog)
        assertEquals(1, prefs("spider").getInt("losses.1", 0))
    }

    @Test fun `no dealing over an empty column, and winning`() {
        val run = (13 downTo 1).map { Card(Suit.SPADES, it, 0) }
        val piles = List(12) { mutableListOf<Card>() }
        for (n in 1..7) piles[Spider.DONE] += (13 downTo 1).map { Card(Suit.SPADES, it, n).faceUp }
        piles[0] += run.dropLast(1).map { it.faceUp }; piles[3] += run.last().faceUp
        val text = Piles.write(piles)
        prefs("spider").edit().putString("game", "1|1100|100|$text|$text|").commit()
        start(SpiderActivity::class.java)
        shot("spiend")
        drag(point(spot(3, 0)), point(spot(0, 11)))
        assertTrue(g.won); assertEquals(1199, g.score); assertEquals(1199, prefs("spider").getInt("high.1", 0)); assertEquals(1, prefs("spider").getInt("wins.1", 0))
        frames(1900); shot("spiwin")
        frames(6000); shot("spiwon", inDialog); press("Yes", inDialog); idle(900); assertFalse(g.won); assertEquals(0, prefs("spider").getInt("losses.1", 0))
        val gap = List(12) { n -> if (n in 1..9) mutableListOf(Card(Suit.SPADES, 5, 0)) else mutableListOf() }
        assertTrue(gap[0].isEmpty())
    }

    @Test @Config(qualifiers = SIDE) fun `lying down`() { begin("Difficult: Four Suits"); assertEquals(4, g.suits); allInside(); shot("spiside"); repeat(5) { if (g.deal()) a.table.dealtRow() }; idle(900); allInside(); shot("spisidefull") }
    @Test @Config(qualifiers = SIDE) fun `a long column lying down`() {
        val piles = List(12) { mutableListOf<Card>() }
        for (n in 1..6) piles[Spider.DONE] += (13 downTo 1).map { Card(Suit.SPADES, it, n).faceUp }
        piles[4] += listOf(Card(Suit.SPADES, 1, 0)) + (1..3).map { Card(Suit.SPADES, it, 7) } + (13 downTo 2).map { Card(Suit.SPADES, it, 0).faceUp }
        piles[Spider.STOCK] += (4..13).map { Card(Suit.SPADES, it, 7) }
        val text = Piles.write(piles)
        prefs("spider").edit().putString("game", "1|1100|100|$text|$text|").commit()
        start(SpiderActivity::class.java); assertEquals(16, g.piles[4].size); allInside(); readable(4); shot("spisidelong")
    }
    @Test @Config(qualifiers = SMALL, sdk = [26]) fun `on a small old phone`() { begin("Medium: Two Suits"); assertEquals(2, g.suits); allInside(); shot("spismall") }
    @Test @Config(qualifiers = TABLET) fun `on a tablet`() { begin(); allInside(); shot("spitablet") }
}

class HeartsScreenTest : TableTest<HeartsActivity>() {
    private val g get() = a.game
    private fun begin() { start(HeartsActivity::class.java); idle(100); (views(inDialog).first { it is EditText } as EditText).setText("Ada"); press("OK", inDialog); idle(600) }
    private fun mine(c: Card) = a.table.spots.first { it.card.id == c.id }.let { it.x + a.table.art.w * .15f to it.y + a.table.art.h * .5f }
    private fun pass() { for (x in g.hands[0].take(3)) tapAt(mine(x)); idle(200); press(views(screen).first { it is TextView && it.isShown && it.text.startsWith("Pass ") }.let { (it as TextView).text.toString() }) }

    @Test fun `a whole hand by touch`() {
        start(HeartsActivity::class.java); idle(100); shot("hrtwelcome", inDialog); press("OK", inDialog); idle(600)
        assertEquals(Hearts.Phase.PASS, g.phase); assertFalse(named("Pass Left").isEnabled)
        for (x in g.hands[0].takeLast(3)) tapAt(mine(x))
        shot("hrtpass")
        val going = a.table.raised.toList(); assertEquals(3, going.size)
        press("Pass Left"); idle(400)
        assertEquals(Hearts.Phase.ACCEPT, g.phase); assertTrue(g.hands[1].containsAll(going)); shot("hrtgiven")
        press("OK")
        var shown = false
        for (turn in 1..13) {
            var n = 0
            while (!(g.turn == 0 && g.trick.size < 4 && g.hands[0].size == 14 - turn) && n++ < 60) idle(200)
            idle(400)
            if (g.trick.size >= 2 && !shown) { shown = true; shot("hrttrick") }
            if (turn == 6) shot("hrtplay")
            val wrong = g.hands[0].firstOrNull { it !in g.legal(0) }
            if (wrong != null) { tapAt(mine(wrong)); assertTrue(wrong in g.hands[0]) }
            // Not the queen: this hand is for its screens, not its luck.
            tapAt(mine(g.legal(0).minBy { it.worth * 100 + it.high })); assertEquals(13 - turn, g.hands[0].size)
        }
        idle(6000)
        assertEquals(Hearts.Phase.HAND_OVER, g.phase); shot("hrtscore", inDialog)
        press("OK", inDialog); idle(600); named("Pass Right"); assertEquals(13, g.hands[0].size)
    }

    @Test fun `the last hand ends the game and another begins`() {
        begin()
        g.sheet += listOf(99, 98, 97, 96)
        pass(); idle(300); press("OK")
        var n = 0
        while (g.phase == Hearts.Phase.PLAY && n++ < 400) { if (g.turn == 0 && g.trick.size < 4) tapAt(mine(g.legal(0).first())) else idle(300) }
        idle(2500); assertEquals(Hearts.Phase.GAME_OVER, g.phase); shot("hrtover", inDialog)
        dialog.onBackPressed(); idle(600)
        assertTrue(g.sheet.isEmpty()); assertEquals(Hearts.Phase.PASS, g.phase); named("Pass Left"); assertEquals(13, g.hands[0].size)
    }

    @Test fun `menus, and leaving in the middle`() {
        begin()
        menu("Game", "Options..."); shot("hrtoptions", inDialog); press("Fast", inDialog); press("OK", inDialog)
        assertEquals("Ada", prefs("hearts").getString("name.0", null)); assertEquals(2, prefs("hearts").getInt("pace", 0))
        menu("Game", "Quote..."); shot("hrtquote", inDialog); press("OK", inDialog)
        menu("Game", "Score..."); press("OK", inDialog)
        pass(); idle(300); press("OK"); idle(3000)
        val kept = g.save(); c.pause().stop(); idle(5000); assertEquals("nobody plays while you are away", kept, g.save())
        c.destroy(); start(HeartsActivity::class.java); idle(3000); assertEquals(kept, g.save())
    }

    @Test @Config(qualifiers = SIDE) fun `lying down`() { begin(); shot("hrtsidepass"); pass(); idle(300); press("OK"); idle(4000); shot("hrtside") }
    @Test @Config(qualifiers = SMALL, sdk = [26]) fun `on a small old phone`() { begin(); pass(); idle(300); press("OK"); idle(4000); shot("hrtsmall") }
    @Test @Config(qualifiers = TABLET) fun `on a tablet`() { begin(); pass(); idle(300); press("OK"); idle(4000); shot("hrttablet") }
}

class BlackJackScreenTest : TableTest<BlackJackActivity>() {
    private val g get() = a.game
    /** The next cards out are known. */
    private fun rig(next: String, help: Int = 1) {
        val cards = next.split(" ").map { s -> Card(Suit.entries.first { it.name[0] == s.last() }, when (val r = s.dropLast(1)) { "A" -> 1; "J" -> 11; "Q" -> 12; "K" -> 13; else -> r.toInt() }) }
        val shoe = List(300) { Card(Suit.CLUBS, 2 + it % 9, 7) } + cards.reversed()
        prefs("blackjack").edit().putInt("help", help).putString("game", "6|false|true|1000|50|BET|0|0|0|0|0||" + Piles.write(listOf(shoe, listOf()))).commit()
        start(BlackJackActivity::class.java)
    }

    @Test fun `betting, splitting and being advised`() {
        rig("8S 6C 8D 10C 3H KD 10H QS")
        shot("bj")
        press("Bet more"); press("Bet more"); press("Bet less"); named("Bet $60")
        press("Deal"); idle(1500); named("$940"); shot("bjdeal"); allInside()
        press("Stand"); dialog.onBackPressed(); idle(300); assertEquals("Back does neither", BlackJack.Phase.PLAY, g.phase); assertEquals(1, g.hands.size)
        press("Stand"); shot("bjadvice", inDialog); press("Take it", inDialog); idle(1000) // which is to split
        assertEquals(2, g.hands.size); assertEquals("11", "${g.hands[0].total}")
        press("Double"); idle(800); shot("bjsplit"); allInside()
        press("Stand"); idle(1500)
        assertEquals(BlackJack.Phase.PAID, g.phase); shot("bjpaid")
        assertEquals("dealer busts: 120 and 60", 1180, g.money); named("$1180")
        assertTrue(named("Deal").isEnabled)
    }

    @Test fun `insurance, the rules, the count and the pit boss`() {
        rig("10S AC 9D KC 10C 6C 6D 10D KH", 2)
        press("Deal"); idle(1500); shot("bjinsure", inDialog); dialog.onBackPressed(); idle(500)
        assertEquals(950, g.money); shot("bjcount")
        press("Deal"); idle(1500); menu("Advice", "What should I do?"); press("OK", inDialog)
        press("Hit"); press("Hit anyway", inDialog); idle(900); assertEquals(BlackJack.Result.BUST, g.hands[0].result); assertEquals(900, g.money)
        menu("Game", "Casino rules..."); shot("bjrules", inDialog); press("One", inDialog); press("OK", inDialog); idle(300)
        assertEquals(1, g.house.decks); assertEquals(900, g.money)
        g.money = 9980; g.bet = 500
        var n = 0
        while (g.money < 10_000 && n++ < 200) { g.bet = 500; g.deal(); if (g.phase == BlackJack.Phase.INSURE) g.insure(false); while (g.phase == BlackJack.Phase.PLAY) g.act(g.advice()); if (g.money < 500) g.money = 9980 }
        a.table.arrange(0); c.pause().resume(); idle(600); shot("bjpit", inDialog); press("OK", inDialog); idle(300); assertEquals(1000, g.money)
    }

    @Test @Config(qualifiers = SIDE) fun `lying down`() { rig("8S 6C 8D 10C 8H 8C 3H KD 10H QS", 2); press("Deal"); idle(1500); press("Split"); idle(1000); press("Split"); idle(1000); allInside(); shot("bjside") }
    @Test @Config(qualifiers = SMALL, sdk = [26]) fun `on a small old phone`() { rig("8S 6C 8D 10C 8H 8C 3H KD 10H QS"); press("Deal"); idle(1500); press("Split"); idle(1000); press("Split"); idle(1000); allInside(); shot("bjsmall") }
    @Test @Config(qualifiers = TABLET) fun `on a tablet`() { rig("AS 6C KD 10C"); press("Deal"); idle(1500); allInside(); shot("bjtablet") }
}
