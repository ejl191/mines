package io.github.ejl191.mines

import android.view.View
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

class BridgeScreenTest : TableTest<BridgeActivity>() {
    private val g get() = a.game
    private fun until(what: String, ok: () -> Boolean) { var n = 0; while (!ok() && n++ < 2500) { Thread.sleep(4); idle(60) }; assertTrue(what, ok()) }
    private fun put(game: String?, more: android.content.SharedPreferences.Editor.() -> Unit = {}) {
        prefs("bridge").edit().putBoolean("taught", true).putInt("pace", 2).putInt("skill", 0).apply { if (game != null) putString("game", game) }.apply(more).commit(); start(BridgeActivity::class.java)
    }
    private fun again() { c.pause().stop().destroy(); start(BridgeActivity::class.java) }
    private val yours get() = g.phase == Bridge.Phase.BID && g.bidder == 0 || g.phase == Bridge.Phase.PLAY && g.trick.size < 4 && a.mine(g.turn) && !a.table.sweeping && g.hands[g.turn].size > 1
    private fun play(x: Card) { val s = a.table.spots.first { it.card.id == x.id && it.pile < 4 }; tapAt(s.x + a.table.art.w * .12f to s.y + a.table.art.h * .5f) }
    private fun says(s: String, v: View = screen) = views(v).any { it is TextView && it.isShown && it.text.toString().contains(s) }

    /** South has the even hand, and partner enough for game with four hearts. */
    private val ours = "KQ4.AJ32.KJ5.Q63 J973.K8.Q842.T94 AT2.QT76.A97.K85 865.954.T63.AJ72"
    /** West has the strong spades, and East the dummy. */
    private val theirs = "743.Q98.KT85.Q76 AKJ985.A4.A72.K3 T.JT732.J964.T98 Q62.K65.Q3.AJ542"

    @Test fun `bidding and playing a hand by touch`() {
        put(kept(ours))
        shot("br"); insidePanel(); assertFalse(named("Bid").isEnabled); assertFalse(named("Double").isEnabled)
        press("spades"); named("Bid 1 spade"); press("3"); named("Bid 3 spades"); press("1"); press("no trumps"); named("Bid 1 no trump"); assertTrue(says("15 to 17 points")); shot("brbid"); insidePanel()
        press("Bid 1 no trump"); until("back to the person") { g.calls.size == 4 }; idle(300)
        assertEquals(calls("1N P 2C P"), g.calls); assertTrue(says("asks for 4 hearts")); shot("branswer")
        press("You: 1 no trump"); assertTrue(says("Your 1NT: 15 to 17")); press("Hint"); assertTrue(says("Suggested: 2")); press("Bid 2 hearts"); until("game is bid") { g.calls.size == 8 }; idle(300)
        assertEquals("4H", "${Call.level(g.calls[6])}${"CDHSN"[Call.strain(g.calls[6])]}"); shot("brlong"); insidePanel()
        press("Undo"); assertEquals(4, g.calls.size); press("2"); press("hearts"); press("Bid 2 hearts"); until("again") { g.calls.size == 8 }; pass(); until("West leads") { g.played.isNotEmpty() && yours }; idle(600)
        assertEquals(Contract(4, 2, 0, 0), g.contract); assertEquals(2, g.turn); shot("brdummy"); allFaces()
        assertTrue(says("4\u2665 by you")); assertTrue(says("Tricks: we 0 of 10, they 0"))
        // Dummy has to follow suit.
        g.hands[2].firstOrNull { it !in g.legal(2) }?.let { play(it); assertEquals(1, g.played.size); assertTrue(says("You must follow suit")) }
        press("Hint"); until("a hint") { a.table.marked.isNotEmpty() }; shot("brhint"); val best = g.hands[2].first { it.id in a.table.marked }; play(best); assertEquals(2, g.played.size); assertTrue(a.table.marked.isEmpty())
        until("own turn") { yours }; idle(400); press("Undo"); assertEquals("back to dummy's card", 1, g.played.size); until("ready") { yours && named("Undo").isEnabled || g.played.size == 1 }
        var n = 0
        while (g.phase == Bridge.Phase.PLAY && n++ < 40) { until("a turn") { yours || g.phase != Bridge.Phase.PLAY }; if (!yours) break; idle(200); if (g.hands[g.turn].size == 7 && g.trick.isNotEmpty()) shot("brplay"); play(g.legal(g.turn)[0]) }
        until("the result") { dialogs() }; idle(300); until("all is worked out") { says("play by everyone:", inDialog) && !says("...", inDialog) }; shot("brresult", inDialog)
        assertEquals(1, g.results.size); assertEquals(1, prefs("bridge").getInt("deals.RUBBER", 0)); assertEquals(1, prefs("bridge").getInt("ours.RUBBER", 0))
        val first = dialog; press("Score", inDialog); shot("brscore", inDialog); press("OK", inDialog); press("Next deal", first.window!!.decorView); idle(300); assertEquals(Bridge.Phase.BID, g.phase); assertEquals(1, g.dealer); assertEquals(1, g.results.size)
        val at = g.save(); again(); assertEquals(1, g.results.size); assertEquals(at.substringBeforeLast('|').split('|')[2], g.save().split('|')[2])
    }
    /** The button, and not a pass in the list. */
    private fun pass() { views(a.panel).last { it is TextView && it.text.toString() == "Pass" }.also { assertTrue(it.isEnabled) }.performClick(); idle() }
    private fun dialogs() = org.robolectric.shadows.ShadowDialog.getLatestDialog()?.isShowing == true
    /** Everything in the bidding panel can be read and touched. */
    private fun insidePanel() { for (v in views(a.panel)) if (v.isShown && v.isClickable && v !== a.panel && v.contentDescription?.contains(":") != true) { fits(v, screen); assertTrue("$v is ${v.height} high", v.height >= a.resources.displayMetrics.density * 38) } }
    private fun allFaces() { val t = a.table; for (s in t.spots.filter { it.card.up }) assertTrue("${s.card} at ${s.x}, ${s.y} on ${t.width} x ${t.height}", s.x >= 0 && s.y >= 0 && s.x + t.art.w <= t.width && s.y + t.art.h <= t.height) }

    @Test fun `defending, with dummy at the side`() {
        put(kept(theirs, 1, calls("1S P 3S P 4S P P P"))); idle(600)
        assertEquals("partner leads", 2, g.turn); until("the person plays last") { yours && g.played.isNotEmpty() }; idle(500); shot("brdefend"); allFaces()
        assertTrue(says("4\u2660 by West")); assertTrue(says("they 0 of 10")); val had = g.hands[0].size
        menu("Game", "The bidding..."); press("Partner: Pass", inDialog); shot("brauction", inDialog); press("OK", inDialog); idle(300)
        play(g.legal(0)[0]); assertEquals(had - 1, g.hands[0].size); until("the next turn") { yours }; idle(400); shot("brdefend2"); allFaces()
        menu("Game", "Last trick..."); shot("brlast", inDialog); press("OK", inDialog)
        // Nobody plays while the person is away.
        val at = g.save(); c.pause().stop(); idle(3000); assertEquals(at, g.save()); c.destroy(); start(BridgeActivity::class.java); idle(500); assertEquals(at.split('|')[4].isEmpty(), g.save().split('|')[4].isEmpty())
    }

    @Test fun `claiming, and the end of a rubber`() {
        val sure = "AKQ.AKQ.AKQ.AKQJ 543.543.5432.543 J62.J62.JT9.T962 T987.T987.876.87"
        put(kept(sure, 0, calls("6N P P P"), results = "0,${Contract(3, 4, 0, 0).code},9,0,0,0;1,${Contract(4, 3, 0, 1).code},9,1,0,0"))
        until("a lead") { yours }; idle(300); play(g.legal(2)[0]); until("own turn") { yours }; play(g.legal(0)[0]); until("a new trick") { yours && g.trick.isEmpty() }; idle(200)
        menu("Game", "Claim the rest"); until("it is over") { g.phase == Bridge.Phase.OVER }; until("the result") { dialogs() }; idle(200); assertEquals(13, g.results.last().tricks); until("all is worked out") { says("play by everyone: 13", inDialog) }; shot("brrubber", inDialog); assertTrue(says("You won the rubber", inDialog))
        val first = dialog; press("Score", inDialog); shot("brsheet", inDialog); press("OK", inDialog); assertEquals(1, prefs("bridge").getInt("wins.RUBBER", 0)); assertEquals(1, prefs("bridge").getInt("slams.RUBBER", 0))
        press("New rubber", first.window!!.decorView); idle(200); assertTrue(g.results.isEmpty()); menu("Phone", "Statistics..."); shot("brstats", inDialog); press("OK", inDialog)
        menu("Game", "New game of four deals"); if (dialogs()) press("Yes", inDialog); idle(200); assertEquals(Bridge.Kind.FOUR, g.kind); menu("Game", "Score sheet..."); shot("brfour0", inDialog); press("OK", inDialog)
        // Not sure yet: the other side has an ace.
        c.pause().stop().destroy(); put(kept(ours, 0, calls("4H P P P"))); until("a lead") { yours }; play(g.legal(2)[0]); until("own turn") { yours }; play(g.legal(0).last()); until("a new trick") { yours && g.trick.isEmpty() || g.trick.isNotEmpty() && yours }; idle(200)
        if (g.trick.isEmpty()) { menu("Game", "Claim the rest"); until("no") { dialogs() }; assertTrue(says("The other side can still", inDialog)); press("OK", inDialog) }
    }

    @Test fun `partner plays its own contract, and the other menus`() {
        put(kept(ours, 2, calls("4H P P P"))) { putBoolean("partner", true) }; until("everyone plays by themselves") { g.phase == Bridge.Phase.DONE }; until("the result") { dialogs() }; idle(200); assertEquals(2, g.results[0].contract!!.declarer); press("Next deal", inDialog)
        menu("Skill", "Expert"); assertEquals(2, prefs("bridge").getInt("skill", 0)); press("Skill"); shot("brskill", popup.contentView); popup.dismiss(); press("Game"); shot("brgame", popup.contentView); popup.dismiss()
        press("Phone"); shot("brphone", popup.contentView); popup.dismiss(); menu("Phone", "Speed..."); press("Slow", inDialog); press("OK", inDialog); assertEquals(0, prefs("bridge").getInt("pace", 1))
        for ((n, h) in listOf("What the words mean", "Buttons and menus", "Bidding in detail", "Scoring in detail", "About Bridge...").withIndex()) { menu("Help", h); shot("brhelp$n", inDialog); press("OK", inDialog) }
    }
    @Test fun `four deals on one sheet`() {
        val done = "0,${Contract(3, 4, 0, 0).code},9,0,0,0;1,0,0,2,0,0;1,${Contract(4, 3, 1, 1).code},8,2,0,0;2,${Contract(2, 0, 0, 3).code},9,1,0,0"
        put(kept(ours, 3, calls("P 1N P P P"), "FOUR", done)); menu("Game", "Score sheet..."); shot("brfour", inDialog); assertTrue(says("1NT by you", inDialog) || says("3NT by you =", inDialog)); press("OK", inDialog); assertEquals(3, g.vulnerable)
    }
    /** Every page fits its window across, and is about what its title says. */
    private fun lessons(name: String) {
        start(BridgeActivity::class.java); idle(300)
        for (n in 1..12) {
            assertTrue("page $n", says("$n of 12", inDialog)); shot("$name$n", inDialog)
            for (v in views(inDialog)) if (v is TextView && v.isShown && v.layout != null) assertTrue("${v.text} is cut off", v.layout.height <= v.height - v.paddingTop - v.paddingBottom + 1)
            press(if (n < 12) "Next" else "Play", inDialog); idle(50)
        }
        assertFalse(dialogs())
    }
    @Test fun `the first time`() {
        lessons("brlesson"); again(); idle(300); assertFalse("only once", dialogs())
        // It opens where it was left, and the first page can be closed.
        menu("Help", "How to play"); press("Next", inDialog); assertTrue(says("The best of the four cards wins", inDialog)); assertTrue(views(inDialog).any { it.contentDescription?.endsWith("Partner wins.") == true })
        press("Next", inDialog); assertTrue(views(inDialog).any { it.contentDescription?.endsWith("East wins.") == true }); press("Next", inDialog); assertTrue(views(inDialog).any { it.contentDescription?.endsWith("You win.") == true })
        dialog.dismiss(); idle(); menu("Help", "How to play"); assertTrue(says("4 of 12", inDialog)); repeat(3) { press("Back", inDialog) }; press("Close", inDialog); assertFalse(dialogs())
    }
    @Test @Config(qualifiers = SMALL, sdk = [26]) fun `the first time on a small old phone`() = lessons("brmlesson")
    @Test @Config(qualifiers = SIDE) fun `the first time lying down`() = lessons("brslesson")

    /** The longest tips there are still fit their strip at a size that can be read. */
    private fun strip(name: String, least: Float) {
        put(kept(ours)); idle(300); assertTrue(says("You have 16 points")); val s = a.desk.strip; val d = a.resources.displayMetrics.density
        val all = BridgeTipsTest.all.sortedByDescending { it.length }.take(40); assertTrue(all.size == 40)
        for (t in all) { a.desk.tip = t; idle(20); assertTrue("$t: ${s.textSize / d}", s.textSize / d >= least); assertTrue("$t is cut off", s.layout.height <= s.height - s.paddingTop - s.paddingBottom + 1) }
        shot(name); menu("Help", "Tips while playing"); idle(100); assertEquals(0, s.height); assertFalse(prefs("bridge").getBoolean("tips", true))
        menu("Help", "Tips while playing"); idle(100); assertTrue(s.height > 0)
    }
    @Test fun `tips fit`() = strip("brtip", 12f)
    @Test @Config(qualifiers = SMALL, sdk = [26]) fun `tips fit on a small old phone`() = strip("brmtip", 11f)
    @Test @Config(qualifiers = SIDE) fun `tips fit lying down`() = strip("brstip", 11f)
    @Test fun `with large print`() { put(kept(ours, 0, calls("4H P P P"))) { putBoolean("big", true) }; until("a lead") { yours }; idle(500); shot("brbig"); allFaces() }

    /** The panel, and dummy in every place. */
    private fun sizes(name: String) {
        put(kept(ours, 0, calls("1N P 2C P 2H P 4H P"))); idle(300); shot("${name}bid"); insidePanel(); assertTrue("room for the last bids", views(a.panel).first { it is android.widget.ScrollView }.height >= 38 * a.resources.displayMetrics.density); c.pause().stop().destroy()
        put(kept(ours, 0, calls("4H P P P"))); until("a lead") { yours }; idle(500); shot("${name}north"); allFaces(); play(g.legal(2)[0]); until("own turn") { yours }; idle(400); shot("${name}north2"); allFaces(); c.pause().stop().destroy()
        put(kept(theirs, 1, calls("4S P P P"))); until("a turn") { yours && g.played.isNotEmpty() }; idle(500); shot("${name}east"); allFaces(); c.pause().stop().destroy()
        val (s, w, n, e) = theirs.split(' '); put(kept("$s $e $n $w", 3, calls("4S P P P"))); until("the person leads") { yours }; play(g.legal(0)[0]); until("a turn") { yours }; idle(500); shot("${name}west"); allFaces()
    }
    @Test fun `on a phone`() = sizes("brp")
    @Test @Config(qualifiers = SIDE) fun `lying down`() = sizes("brs")
    @Test @Config(qualifiers = SMALL, sdk = [26]) fun `on a small old phone`() = sizes("brm")
    @Test @Config(qualifiers = "w533dp-h320dp-land-xhdpi") fun `on a small phone lying down`() = sizes("brk")
    @Test @Config(qualifiers = TABLET) fun `on a tablet`() = sizes("brt")
}
