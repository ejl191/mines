package io.github.ejl191.mines

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.TextView
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

class FreeCellScreenTest : TableTest<FreeCellActivity>() {
    private val g get() = a.game
    private fun card(s: String) = Card(Suit.entries.first { it.name[0] == s.last() }, when (val r = s.dropLast(1)) { "A" -> 1; "J" -> 11; "Q" -> 12; "K" -> 13; else -> r.toInt() }).faceUp
    private fun begin(number: Int) { prefs("freecell").edit().putString("game", FreeCell.deal(number).save()).commit(); start(FreeCellActivity::class.java) }
    private fun begin(text: String) {
        val piles = List(16) { mutableListOf<Card>() }
        for (part in text.split(";")) part.trim().split(" ").let { w -> piles[w[0].toInt()] += w.drop(1).map(::card) }
        // The rest are home already.
        for ((n, s) in Suit.entries.withIndex()) piles[4 + n] += (1..13).map { Card(s, it).faceUp }.filter { it !in piles.flatten() }
        prefs("freecell").edit().putString("game", "7|3|${Piles.write(piles)}|").commit()
        start(FreeCellActivity::class.java)
    }
    private fun last(pile: Int) = point(a.table.spots.last { it.pile == pile })
    private fun twice(p: Pair<Float, Float>) { touch(MotionEvent.ACTION_DOWN, p); idle(20); touch(MotionEvent.ACTION_UP, p); idle(60); touch(MotionEvent.ACTION_DOWN, p); idle(20); touch(MotionEvent.ACTION_UP, p); idle(600) }

    @Test fun `playing by touch`() {
        begin(1)
        named("FreeCell Game #1"); named("Cards left: 52"); allInside(); shot("fc")
        // Not every deal has a move from one column to another, and number 1 has none.
        fun moves(g: FreeCell) = FreeCell.COLUMNS.flatMap { f -> FreeCell.COLUMNS.map { f to it } }.filter { (f, t) -> g.fits(f, 1, t) }
        val number = (2..99).first { moves(FreeCell.deal(it)).isNotEmpty() }
        c.pause().stop().destroy(); begin(number)
        val (from, to) = moves(g).first()
        val was = g.save()
        tapAt(last(from)); assertEquals(1, a.table.marked.size); shot("fcchosen")
        tapAt(last(to)); assertNotEquals(was, g.save()); assertTrue(a.table.marked.isEmpty())
        press("Undo"); assertEquals(Piles.write(FreeCell.deal(number).piles), Piles.write(g.piles)); assertFalse(named("Undo").isEnabled)
        drag(last(from), last(to)) { shot("fcdrag") }; assertNotEquals(was, g.save()); assertTrue(g.canUndo)
        val end = g.piles[8].last(); twice(last(8)); assertEquals(listOf(end), g.piles[0]); shot("fccell")
        // Taps below a column mean the column.
        val low = last(9).first to a.table.height - 20f
        tapAt(low); assertEquals(setOf(g.piles[9].last().id), a.table.marked); tapAt(low); assertTrue(a.table.marked.isEmpty())
        // A move that is not allowed is refused, unless the messages are turned off.
        val (f2, t2) = FreeCell.COLUMNS.flatMap { f -> FreeCell.COLUMNS.map { f to it } }.first { (f, t) -> f != t && g.wanted(f, t) == 0 }
        tapAt(last(f2)); tapAt(last(t2)); shot("fcno", inDialog); press("OK", inDialog)
        menu("Game", "Options..."); shot("fcoptions", inDialog); press("Display messages on illegal moves", inDialog); press("OK", inDialog)
        val kept = g.save(); tapAt(last(f2)); tapAt(last(t2)); assertFalse(dialog.isShowing); assertEquals(kept, g.save())
        // Holding shows a covered card.
        val hidden = point(spot(10, 1)); touch(MotionEvent.ACTION_DOWN, hidden); idle(700); shot("fcpeek"); touch(MotionEvent.ACTION_UP, hidden); idle(); assertEquals(kept, g.save()); assertTrue(a.table.marked.isEmpty())
        c.pause().stop().destroy(); start(FreeCellActivity::class.java); assertEquals(kept, g.save())
    }

    @Test fun `choosing a game, resigning and the statistics`() {
        begin(1)
        press("Game"); shot("fcmenu", popup.contentView); press("Select Game...", popup.contentView); shot("fcselect", inDialog)
        val box = views(inDialog).first { it is EditText } as EditText
        box.setText("1000001"); press("OK", inDialog); assertTrue(dialog.isShowing)
        box.setText("617"); press("OK", inDialog); assertFalse(dialog.isShowing); named("FreeCell Game #617")
        assertEquals("nothing was begun, so nothing was lost", 0, prefs("freecell").getInt("losses.all", 0))
        twice(last(8)); menu("Game", "Restart Game"); shot("fcresign", inDialog); press("Yes", inDialog); idle(400)
        assertEquals(Piles.write(FreeCell.deal(617).piles), Piles.write(g.piles)); assertEquals(1, prefs("freecell").getInt("losses.all", 0))
        twice(last(8)); menu("Game", "New Game"); press("Yes", inDialog); idle(400)
        assertNotEquals(617, g.number); assertEquals("the same game does not count twice", 1, prefs("freecell").getInt("losses.all", 0))
        menu("Game", "Statistics..."); shot("fcstats", inDialog); press("Reset", inDialog); press("Really?", inDialog); press("OK", inDialog)
        assertEquals(0, prefs("freecell").getInt("losses.all", 0))
    }

    @Test fun `several cards into an empty column, and too many`() {
        begin("0 KS; 8 9S 8H 7C; 9 QH; 10 10D; 11 KH KD; 12 KC QD; 13 QS QC; 14 JD JH JC JS; 15 10H 10C 10S")
        // Three cards onto the ten of diamonds; there is room.
        drag(point(spot(8, 0)), last(10)); assertEquals("10D 9S 8H 7C", g.piles[10].joinToString(" ")); assertTrue(g.piles[8].isEmpty())
        tapAt(last(10)); tapAt(a.table.spots.first { it.pile == 9 }.let { it.x - a.table.art.w * .5f to it.y + 20f }); shot("fcempty", inDialog)
        press("Move single card", inDialog); idle(400); assertEquals("7C", g.piles[8].joinToString(" "))
        press("Undo"); idle(300); tapAt(last(10)); tapAt(a.table.spots.first { it.pile == 9 }.let { it.x - a.table.art.w * .5f to it.y + 20f }); press("Move column", inDialog); idle(400)
        assertEquals("10D 9S 8H 7C", g.piles[8].joinToString(" ")); assertTrue(g.piles[10].isEmpty())
        c.pause().stop().destroy()
        begin("0 KS; 1 KH; 2 KC; 8 9S 8H 7C; 9 QH; 10 10D; 11 KD; 12 QD; 13 QS QC; 14 JD JH JC JS; 15 10H 10C 10S")
        drag(point(spot(8, 0)), last(10)); named("That move requires moving 3 cards. You only have enough free space to move 2 cards.", inDialog); shot("fcmany", inDialog)
    }

    @Test fun `winning and losing`() {
        begin("0 KS; 8 QS; 9 KH; 10 KC; 11 KD")
        tapAt(last(8)); tapAt(last(7)); assertTrue(g.won); idle(1500); assertEquals(1, prefs("freecell").getInt("wins.all", 0))
        shot("fcwin"); shot("fcwon", inDialog); press("Select game", inDialog); press("Yes", inDialog); idle(200); named("Game Number", inDialog); press("Cancel", inDialog)
        c.pause().stop().destroy()
        // One move left, which loses the game: the last cell is filled and nothing else fits.
        prefs("freecell").edit().remove("last").commit()
        val piles = List(16) { mutableListOf<Card>() }
        "0 KS; 1 KH; 2 KC; 8 QS; 9 QC; 10 JS; 11 JC; 12 9S; 13 9C; 14 7S; 15 5S 7C".split(";").forEach { part -> part.trim().split(" ").let { w -> piles[w[0].toInt()] += w.drop(1).map(::card) } }
        val used = piles.flatten().map { it.id }; piles[15].addAll(0, Card.deck().filter { it.id !in used }.map { it.faceUp })
        prefs("freecell").edit().putString("game", "9|3|${Piles.write(piles)}|").commit(); start(FreeCellActivity::class.java)
        twice(last(15)); assertEquals(0, g.choices()); idle(1500); shot("fclost", inDialog); assertEquals(1, prefs("freecell").getInt("losses.all", 0))
        press("Yes", inDialog); idle(300); named("FreeCell Game #9"); assertEquals(52, g.left); assertFalse(g.started)
    }

    private fun long() { begin("8 KC QD JC 10D 9C 8D 7C 6D 5C 4D 3C; 9 KD QC JD 10C 9D 8C 7D 6C 5D 4C 3D; 10 KS QH JS 10H 9S 8H; 11 KH QS JH 10S 9H 8S"); allInside(); readable(8) }
    @Test @Config(qualifiers = SIDE) fun `lying down`() { begin(1); allInside(); shot("fcside"); c.pause().stop().destroy(); long(); shot("fcsidelong") }
    @Test @Config(qualifiers = SMALL, sdk = [26]) fun `on a small old phone`() { begin(1); allInside(); shot("fcsmall"); c.pause().stop().destroy(); long() }
    @Test @Config(qualifiers = TABLET) fun `on a tablet`() { begin(1); allInside(); shot("fctablet") }
}

class ReversiScreenTest : ScreenTest<ReversiActivity>() {
    override val touched: View get() = a.board
    private val g get() = a.game
    private fun tapSquare(s: Int) { val p = a.board.middle(s); touch(MotionEvent.ACTION_DOWN, p); idle(30); touch(MotionEvent.ACTION_UP, p); idle(30) }
    /** The computer thinks on a thread of its own. */
    private fun until(done: () -> Boolean) { var n = 0; while (!done() && n++ < 600) { Thread.sleep(5); idle(50) }; assertTrue("waited too long", done()) }
    private fun first() = (0..63).first(g::can)

    @Test fun `playing by touch`() {
        start(ReversiActivity::class.java)
        shot("rev"); assertEquals(4, g.reds + g.blues)
        tapSquare(0); named("You may only move to a square that has a cross."); assertEquals(4, g.reds + g.blues)
        val s = first(); tapSquare(s); assertEquals(5, g.reds + g.blues); idle(120); frames(130); shot("revturn")
        until { g.redTurn }; assertEquals(6, g.reds + g.blues); idle(700); shot("revplay"); assertFalse(named("Pass").isEnabled)
        press("Hint"); Thread.sleep(200); idle(100); shot("revhint"); idle(2500)
        menu("Skill", "Expert"); assertEquals("EXPERT", prefs("reversi").getString("skill", null))
        val kept = g.save(); c.pause().stop().destroy(); start(ReversiActivity::class.java); assertEquals(kept, g.save())
        var n = 0
        while (!g.over && n++ < 80) { until { g.redTurn || g.over }; idle(900); if (g.over) break; if (g.legal == 0L) press("Pass") else tapSquare(first()) }
        until { g.over && dialog.isShowing }; shot("revover"); shot("revresult", inDialog)
        val p = prefs("reversi"); assertEquals("counted once", 1, (0..3).sumOf { p.getInt("wins.$it", 0) + p.getInt("losses.$it", 0) + p.getInt("draws.$it", 0) })
        assertEquals("for the easiest skill used", 1, p.getInt("wins.0", 0) + p.getInt("losses.0", 0) + p.getInt("draws.0", 0))
        press("No", inDialog); c.pause().resume(); idle(2000); assertFalse("asked once", dialog.isShowing)
        menu("Phone", "Statistics..."); shot("revstats", inDialog); press("OK", inDialog)
        menu("Game", "New"); assertEquals(4, g.reds + g.blues); assertEquals(1, (0..3).sumOf { p.getInt("wins.$it", 0) + p.getInt("losses.$it", 0) + p.getInt("draws.$it", 0) })
        press("Pass"); until { g.redTurn }; assertEquals("blue began", 5, g.reds + g.blues)
        menu("Phone", "Show where you can move"); idle(900); shot("revplain")
    }

    @Test fun `nobody plays while you are away`() {
        start(ReversiActivity::class.java)
        tapSquare(first()); val kept = g.save(); c.pause().stop(); Thread.sleep(100); idle(3000); assertEquals(kept, g.save())
        c.restart().start().resume(); until { g.redTurn }
    }
    @Test @Config(qualifiers = SIDE) fun `lying down`() { start(ReversiActivity::class.java); tapSquare(first()); until { g.redTurn }; idle(900); shot("revside") }
    @Test @Config(qualifiers = SMALL, sdk = [26]) fun `on a small old phone`() { start(ReversiActivity::class.java); shot("revsmall") }
    @Test @Config(qualifiers = TABLET) fun `on a tablet`() { start(ReversiActivity::class.java); shot("revtablet") }
}

class StatisticsTest : ScreenTest<SolitaireActivity>() {
    override val touched: View get() = a.table
    private fun texts() = views(inDialog).filter { it is TextView && it.isShown }.map { (it as TextView).text.toString() }.toList()
    private fun row(name: String) = texts().let { t -> t.indexOf(name).let { t.subList(it + 1, it + 3) } }

    @Test fun `solitaire counts wins, and games given up`() {
        start(SolitaireActivity::class.java)
        press("Deal"); assertEquals("nothing was begun", 0, prefs("solitaire").getInt("losses.3", 0))
        a.game.draw(); press("Deal"); assertEquals(1, prefs("solitaire").getInt("losses.3", 0))
        val piles = List(13) { mutableListOf<Card>() }
        Suit.entries.forEachIndexed { n, s -> piles[2 + n] += (1..13).map { Card(s, it).faceUp } }
        piles[6] += piles[5].takeLastOff(1)
        c.pause().stop().destroy()
        prefs("solitaire").edit().putString("game", "true|STANDARD|true|90|140|0|true|0|0|${Piles.write(piles)}|").commit()
        start(SolitaireActivity::class.java)
        val empty = a.table.width / 2f to a.table.height * .9f
        touch(MotionEvent.ACTION_DOWN, empty); idle(600); touch(MotionEvent.ACTION_UP, empty)
        assertTrue(a.game.won); idle(50)
        menu("Phone", "Statistics..."); shot("solstats", inDialog)
        assertEquals(listOf("0", "1"), row("Wins")); assertEquals(listOf("0", "1"), row("Losses")); assertEquals(listOf("0%", "50%"), row("Win rate"))
        assertEquals(listOf("-", "2:20"), row("Quickest win")); assertEquals(listOf("-", "${a.game.score}"), row("High score")); assertEquals(listOf("0", "1 won"), row("Now"))
    }
}
class OldStatisticsTest : ScreenTest<SpiderActivity>() {
    override val touched: View get() = a.table
    @Test fun `spider keeps the statistics from before`() {
        prefs("spider").edit().putInt("wins.1", 3).putInt("losses.1", 1).putInt("high.1", 1021).putInt("run.1", 2).putInt("bestRun.1", 2).putString("game", Spider.deal(1).save()).commit()
        start(SpiderActivity::class.java); menu("Game", "Statistics..."); shot("spistats2", inDialog)
        for (s in listOf("1021", "75%", "2 won")) named(s, inDialog)
    }
}
class HeartsStatisticsTest : ScreenTest<HeartsActivity>() {
    override val touched: View get() = a.table
    @Test fun `hearts counts finished games`() {
        prefs("hearts").edit().putString("name.0", "Ada").putInt("pace", 2).commit()
        start(HeartsActivity::class.java)
        val g = a.game; g.sheet += listOf(10, 98, 97, 96)
        g.pass(g.hands[0].take(3)); g.accept()
        // The person's cards are played for them; the screen takes the tricks.
        var n = 0
        while (g.phase == Hearts.Phase.PLAY && n++ < 900) { if (g.turn == 0 && g.trick.size < 4) a.chose(g.choose()); idle(200) }
        assertEquals(Hearts.Phase.GAME_OVER, g.phase); idle(1500); press("OK", inDialog); idle(300)
        menu("Phone", "Statistics..."); shot("hrtstats", inDialog)
        assertEquals(1, prefs("hearts").getInt("wins.all", 0) + prefs("hearts").getInt("losses.all", 0)); assertTrue(prefs("hearts").getInt("low.all", 0) >= 10)
    }
}
class BlackJackStatisticsTest : ScreenTest<BlackJackActivity>() {
    override val touched: View get() = a.table
    @Test fun `black jack counts every hand once`() {
        prefs("blackjack").edit().putInt("help", 0).commit()
        start(BlackJackActivity::class.java)
        var hands = 0
        repeat(12) {
            press("Deal"); idle(1500)
            if (a.game.phase == BlackJack.Phase.INSURE) { press("No", inDialog); idle(500) }
            while (a.game.phase == BlackJack.Phase.PLAY) { press("Stand"); idle(900) }
            hands += a.game.hands.size; idle(1500)
        }
        c.pause().resume(); idle(500)
        val p = prefs("blackjack")
        assertEquals(hands, p.getInt("hands.all", 0)); assertEquals(hands, p.getInt("wins.all", 0) + p.getInt("losses.all", 0) + p.getInt("draws.all", 0))
        assertTrue(p.getInt("money.all", 0) > 0)
        menu("Phone", "Statistics..."); shot("bjstats", inDialog)
    }
}

class BackupTest : ScreenTest<MainActivity>() {
    override val touched: View get() = screen
    private val file: Uri = Uri.parse("content://files/backup.txt")
    private fun says(text: String) = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window?.decorView?.let { d -> views(d).any { it is TextView && it.text.contains(text) } } == true
    private fun wait(text: String) { var n = 0; while (!says(text) && n++ < 200) { Thread.sleep(5); idle(20) }; assertTrue(text, says(text)) }
    private fun give(bytes: ByteArray) = shadowOf(a.contentResolver).registerInputStream(file, bytes.inputStream())
    private fun answer(result: Int = Activity.RESULT_OK) = shadowOf(a).nextStartedActivityForResult.intent.also { shadowOf(a).receiveResult(it, result, Intent().setData(file)); idle() }

    private fun fill() {
        prefs("mines").edit().putInt("best.EXPERT", 143).putString("best.EXPERT.name", "Zo\u00EB = 1\\n\n[x]").putFloat("zoom.EXPERT", 31.5f).putLong("millis", 98_765_432_101).putBoolean("marks", false).commit()
        prefs("spider").edit().putInt("wins.4", 2).commit()
        prefs("jezzball").edit().putInt("best.0", 77).commit(); prefs("tripeaks").edit().putInt("money.all", -26).commit()
        prefs("tetravex").edit().putInt("quick.3", 8).commit(); prefs("taipei").edit().putInt("wins.TOWER", 4).commit()
        for ((n, f) in listOf("golf", "tut", "pegged", "klotski", "tictacdrop", "rodent", "inkball", "chess", "bridge", "baccarat").withIndex()) prefs(f).edit().putInt("best.$n", 40 + n).commit()
        prefs("freecell").edit().putString("game", FreeCell.deal(617).save()).commit()
    }

    @Test fun `there and back again`() {
        fill()
        start(MainActivity::class.java)
        val out = ByteArrayOutputStream(); shadowOf(a.contentResolver).registerOutputStream(file, out)
        menu("File", "Save a backup..."); val asked = answer()
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, asked.action); assertEquals("Classic Games ${LocalDate.now()}.txt", asked.getStringExtra(Intent.EXTRA_TITLE))
        wait("Your backup is saved."); shot("bksaved", inDialog); press("OK", inDialog)
        val before = Backup.FILES.associateWith { prefs(it).all.toMap() }
        for (f in Backup.FILES) prefs(f).edit().clear().commit()
        prefs("mines").edit().putInt("best.EXPERT", 999).commit(); prefs("hearts").edit().putInt("wins.all", 5).commit()
        give(out.toByteArray())
        menu("File", "Restore a backup..."); assertEquals(Intent.ACTION_OPEN_DOCUMENT, answer().action)
        wait("This backup is from"); shot("bkask", inDialog); assertEquals("not until agreed", 999, prefs("mines").getInt("best.EXPERT", 0))
        press("Restore", inDialog); idle(); named("Your games are back as they were.", inDialog); press("OK", inDialog)
        assertEquals(before, Backup.FILES.associateWith { prefs(it).all.toMap() })
        assertEquals(617, FreeCell.load(prefs("freecell").getString("game", null))!!.number)
        assertEquals(47, prefs("chess").getInt("best.7", 0)); assertEquals(48, prefs("bridge").getInt("best.8", 0)); assertEquals(49, prefs("baccarat").getInt("best.9", 0))
    }

    @Test fun `files that are not whole backups change nothing`() {
        fill(); start(MainActivity::class.java)
        val good = Backup.write(a); assertNotNull(Backup.read(good)); assertNotNull(Backup.read("\uFEFF" + good.replace("\n", "\r\n") + "\n\n")); assertNotNull("saved over a longer file", Backup.read(good + good.takeLast(300)))
        val before = Backup.FILES.associateWith { prefs(it).all.toMap() }
        for (bad in listOf("", "hello", good.replace("143", "003"), good.take(good.length / 2), good.replaceFirst("backup 1", "backup 9"), "end 00000000")) {
            assertNull(Backup.read(bad)); give(bad.toByteArray())
            menu("File", "Restore a backup..."); answer(); wait("Nothing has been changed."); shot("bkbad", inDialog); press("OK", inDialog)
        }
        menu("File", "Restore a backup..."); answer(Activity.RESULT_CANCELED); assertFalse(dialog.isShowing)
        assertEquals(before, Backup.FILES.associateWith { prefs(it).all.toMap() })
    }

    @Test fun `hold an icon to put it on the home screen`() {
        start(MainActivity::class.java)
        var v = named("FreeCell"); while (!v.isLongClickable) v = v.parent as View
        v.performLongClick(); idle()
        val m = a.getSystemService(android.content.pm.ShortcutManager::class.java)
        assertTrue(m.pinnedShortcuts.any { it.shortLabel == "FreeCell" } || dialog.isShowing)
    }
}
