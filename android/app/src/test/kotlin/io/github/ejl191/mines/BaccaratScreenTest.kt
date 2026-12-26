package io.github.ejl191.mines

import android.view.View
import android.widget.TextView
import io.github.ejl191.mines.Baccarat.Phase
import io.github.ejl191.mines.Baccarat.Side
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

class BaccaratScreenTest : TableTest<BaccaratActivity>() {
    private val g get() = a.game
    private fun put(game: String?, more: android.content.SharedPreferences.Editor.() -> Unit = {}) {
        prefs("baccarat").edit().putBoolean("taught", true).apply { if (game != null) putString("game", game) }.apply(more).commit(); start(BaccaratActivity::class.java); idle(100)
    }
    private fun again() { c.pause().stop().destroy(); start(BaccaratActivity::class.java); idle(100) }
    private fun box(s: Side) = a.desk.boxes[s.ordinal]
    private fun bet(s: Side) { box(s).performClick(); idle(50) }
    private fun says(s: String, v: View = screen) = views(v).any { it is TextView && it.isShown && it.text.toString().contains(s) }
    private fun dialogs() = org.robolectric.shadows.ShadowDialog.getLatestDialog()?.isShowing == true
    private fun until(what: Phase) { var n = 0; while (g.phase != what && n++ < 300) idle(100); assertEquals(what, g.phase) }

    /** The cards, the boxes and the strip are all on the screen, and none covers another. */
    private fun tidy() {
        allInside(); val t = a.table
        val cards = a.table.spots.map { android.graphics.RectF(it.x, it.y, it.x + t.art.w, it.y + t.art.h) }
        val all = a.desk.boxes.map { android.graphics.RectF(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat()) }
        for (b in a.desk.boxes) { fits(b, screen); assertTrue("${b.side} is ${b.height} high", b.height >= a.resources.displayMetrics.density * 34) }
        for (b in all) { assertTrue(b.bottom <= t.height); for (x in cards) assertFalse("$x on $b", android.graphics.RectF.intersects(x, b)); for (o in all) if (o !== b) assertFalse(android.graphics.RectF.intersects(o, b)) }
    }

    @Test fun `a round by touch`() {
        put(baccarat("KH 3D 4S 3C 5D 7C 9H AC", history = "PPBTBBBP"))
        shot("ba"); tidy(); assertTrue(says("Which hand will end nearer to 9")); assertFalse(named("Deal").isEnabled); assertFalse(named("Clear").isEnabled)
        bet(Side.PLAYER); assertEquals(100, g.bets[0]); named("Bet $100"); assertTrue(says("If Player wins, you win $100")); press("Bet $20 at a time"); bet(Side.TIE); assertEquals(20, g.bets[2]); shot("babet"); assertTrue(says("\$20 on a tie"))
        press("Deal"); assertEquals(Phase.PLAY, g.phase); idle(100); assertTrue(says("two cards to Player")); idle(1800); shot("batwo"); tidy()
        assertTrue(says("Player has 4. With 5 or less")); named("$880"); assertEquals(listOf(2, 2), listOf(g.player.size, g.banker.size))
        bet(Side.BANKER); assertEquals("too late", 0, g.bets[1]); assertTrue(says("bets have to wait"))
        idle(3000); assertEquals("by itself", 3, g.player.size); idle(600); assertTrue(says("A 5 for Player, who now has 9")); shot("bathird"); tidy()
        press("Next"); assertEquals(Phase.PAID, g.phase); assertEquals(1080, g.money); assertTrue(says("9 beats 6, so Player wins. You win $80.")); shot("bapaid"); tidy()
        assertTrue(a.table.contentDescription.contains("Player: King of hearts, 4 of spades, 5 of diamonds. 9.")); assertTrue(box(Side.PLAYER).contentDescription.contains("You win $100")); assertTrue(box(Side.TIE).contentDescription.contains("You lose $20"))
        // The same bets again, which can be put away in the middle.
        press("Deal"); idle(100); assertEquals(960, g.money); val at = g.save(); again(); assertEquals(at, g.save()); until(Phase.PAID)
        press("Clear"); assertEquals(0, g.total); assertEquals(Phase.BET, g.phase); assertTrue(a.table.spots.isEmpty())
        assertEquals(2, prefs("baccarat").getInt("rounds.all", 0)); menu("Phone", "Statistics..."); shot("bastats", inDialog); press("OK", inDialog)
    }

    @Test fun `the end of the money, and the top`() {
        put(baccarat("KH 3D 4S 5C 5D", 95)); bet(Side.PLAYER); assertEquals("not enough", 0, g.total); assertTrue(says("You don't have another $100"))
        press("Bet $20 at a time"); repeat(5) { bet(Side.PLAYER) }; assertEquals(80, g.total); press("Deal"); idle(1800); press("Next"); assertEquals(15, g.money); assertFalse(dialogs())
        idle(2500); shot("babroke", inDialog); assertTrue(says("only $15", inDialog)); press("OK", inDialog); idle(100); assertEquals(1000, g.money); assertTrue(g.history.isEmpty()); assertEquals(1, prefs("baccarat").getInt("broke.all", 0))
        c.pause().stop().destroy(); put(baccarat("KH 3D 4S 5C 5D", 9500)) { putInt("chip", 500) }; bet(Side.BANKER); bet(Side.BANKER); bet(Side.BANKER); assertEquals(1000, g.total); assertTrue(says("The most you may bet in one box"))
        press("Deal"); idle(1800); press("Next"); assertEquals(10_450, g.money); idle(2500); shot("batop", inDialog); press("OK", inDialog); idle(100); assertEquals(1000, g.money)
    }

    @Test fun `the menus`() {
        put(baccarat("KH 3D 6S 3C", bets = "0,100,0")); press("Deal"); idle(500); press("Next"); assertFalse("a touch lands the cards first", a.table.moving); assertEquals(Phase.PLAY, g.phase)
        menu("Game", "Table rules..."); shot("barules", inDialog); press("$9", inDialog); press("Six", inDialog); press("OK", inDialog); assertEquals(Baccarat.Rules(6, 9), g.rules); assertEquals("the bet comes back", 1000, g.money); assertTrue(box(Side.TIE).isShown)
        menu("Phone", "Speed..."); press("Fast", inDialog); press("OK", inDialog); assertEquals(2, prefs("baccarat").getInt("pace", 1))
        menu("Phone", "Others at the table"); idle(50); assertFalse(box(Side.BANKER).contentDescription.contains("Pauline")); bet(Side.BANKER); shot("baalone"); menu("Phone", "Others at the table"); idle(50); assertTrue(box(Side.BANKER).contentDescription.contains("Pauline bets $100"))
        menu("Phone", "Large print cards"); press("Deal"); until(Phase.PAID); idle(600); shot("babig"); tidy()
        for ((n, h) in listOf("What the words mean", "Buttons and menus", "Third card rules", "About Baccarat...").withIndex()) { menu("Help", h); shot("bahelp$n", inDialog); press("OK", inDialog) }
        menu("Help", "Tips while playing"); idle(50); assertEquals(0, a.desk.strip.height); shot("banotips"); tidy()
        menu("Game", "New Game"); press("Yes", inDialog); idle(100); assertEquals(1000, g.money); assertEquals(Phase.BET, g.phase)
    }

    /** Every page can be read, and the guide opens where it was left. */
    private fun lessons(name: String) {
        start(BaccaratActivity::class.java); idle(300)
        for (n in 1..11) {
            assertTrue("page $n", says("$n of 11", inDialog)); shot("$name$n", inDialog)
            for (v in views(inDialog)) if (v is TextView && v.isShown && v.layout != null) assertTrue("${v.text} is cut off", v.layout.height <= v.height - v.paddingTop - v.paddingBottom + 1)
            press(if (n < 11) "Next" else "Play", inDialog); idle(50)
        }
        assertFalse(dialogs())
    }
    private fun pictures() = views(inDialog).mapNotNull { it.contentDescription?.toString() }.filter { "makes" in it }.toList()
    @Test fun `the first time`() {
        lessons("balesson"); again(); idle(300); assertFalse("only once", dialogs())
        menu("Help", "How to play"); repeat(2) { press("Next", inDialog) }; assertTrue(pictures().toString(), pictures()[0].endsWith("makes 8.") && pictures()[1].endsWith("makes 5."))
        press("Next", inDialog); assertTrue(pictures().toString(), pictures()[0].endsWith("makes 7. Banker: 2 of diamonds, 4 of clubs. That makes 6. Player wins.") && pictures()[1].endsWith("It is a tie."))
        repeat(4) { press("Next", inDialog) }; assertTrue(pictures().toString(), pictures()[0].contains("makes 4.") && pictures()[1].contains("makes 9.") && pictures()[1].endsWith("Player wins."))
        // What the page says the rules do.
        assertTrue(Baccarat.playerDraws(4)); assertFalse(Baccarat.bankerDraws(6, 5))
        dialog.dismiss(); idle(); menu("Help", "How to play"); assertTrue(says("8 of 11", inDialog)); repeat(7) { press("Back", inDialog) }; press("Close", inDialog); assertFalse(dialogs())
    }
    @Test @Config(qualifiers = SMALL, sdk = [26]) fun `the first time on a small old phone`() = lessons("bamlesson")
    @Test @Config(qualifiers = SIDE) fun `the first time lying down`() = lessons("baslesson")

    /** The fullest table there can be, with the longest tips. */
    private fun sizes(name: String, least: Float?) {
        val past = "PPBTBBBPPBPBTTPBBBPPPPBBPBPBTPBPBBBPPBPBTBBPPBPPBBBBPTPBPBPPBBPPPBTPBPPBB"
        put(baccarat("7D 9C 8C 4D 6H 7S", 12_345 - 3000, "0,1000,500", past)); shot("${name}bet"); tidy()
        press("Deal"); idle(1800); shot("${name}two"); tidy(); press("Next"); idle(500); press("Next"); idle(500); assertEquals(3, g.player.size); shot("${name}six"); tidy(); press("Next"); idle(100); shot("${name}paid"); tidy()
        val s = a.desk.strip; if (least == null) { assertEquals(0, s.height); return }
        for (t in listOf("You have bet on both Player and Banker. When one wins the other loses, so it is better to press Clear and choose one.",
            "Player's cards add up to 15. Only the last digit counts, so that is 5. With 5 or less, Player gets a third card.",
            "You don't have another \$100 to bet. Choose a smaller chip, or press Clear to change your bets.",
            "Both have 6, so it is a tie. Your bet on a tie wins \$8000, and your other \$2000 comes back. Press Deal to bet the same again.")) {
            s.tip = t; idle(20); assertTrue("$t: ${s.textSize}", s.textSize / a.resources.displayMetrics.density >= least); assertTrue("$t is cut off", s.layout.height <= s.height - s.paddingTop - s.paddingBottom + 1)
        }
    }
    @Test fun `on a phone`() = sizes("bap", 12f)
    @Test @Config(qualifiers = SIDE) fun `lying down`() = sizes("bas", 11f)
    @Test @Config(qualifiers = SMALL, sdk = [26]) fun `on a small old phone`() = sizes("bam", 11f)
    @Test @Config(qualifiers = "w533dp-h320dp-land-xhdpi") fun `on a small phone lying down`() = sizes("bak", null)
    @Test @Config(qualifiers = TABLET) fun `on a tablet`() = sizes("bat", 12f)
}
