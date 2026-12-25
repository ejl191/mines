package io.github.ejl191.mines

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameTest {
    private fun Game.mines() = (0 until size).count { isMine(it) }

    @Test fun `levels match Windows 3_1`() {
        assertEquals(listOf(Field(8, 8, 10), Field(16, 16, 40), Field(30, 16, 99), null), Level.entries.map { it.field })
    }

    @Test fun `a new field holds exactly the asked number of mines`() {
        for (f in listOf(Field(8, 8, 10), Field(16, 16, 40), Field(30, 16, 99), Field(30, 24, 667))) assertEquals(f.mines, Game(f).mines())
    }

    @Test fun `custom fields are pulled into range`() {
        assertEquals(Field(30, 24, 667), Field.custom(99, 99, 9999))
        assertEquals(Field(8, 8, 10), Field.custom(1, 1, 0))
        assertEquals(49, Field.maxMines(8, 8))
    }

    @Test fun `the first square is never a mine`() {
        repeat(300) {
            val g = Game(Field(8, 8, 49))
            g.dig(it % 64)
            assertNotEquals(Status.LOST, g.status)
            assertEquals(Cell.OPEN, g[it % 64])
            assertEquals(49, g.mines())
        }
    }

    @Test fun `a first-square mine moves to the first free square from the top left`() {
        val g = Game.of("**..", "...*", "....")
        g.dig(7)
        assertFalse(g.isMine(7))
        assertTrue(g.isMine(2))
        assertEquals(1, g.number(7))
    }

    @Test fun `opening a blank clears up to the numbers and leaves flags alone`() {
        val g = Game.of(".....", ".....", "....*")
        g.mark(0, true)
        g.dig(5)
        assertEquals(Cell.FLAG, g[0])
        assertEquals(Status.PLAYING, g.status)
        assertEquals(Cell.OPEN, g[13])
        assertEquals(Cell.HIDDEN, g[14])
    }

    @Test fun `flags block digging, question marks do not`() {
        val g = Game.of("..*", "...", "*..")
        g.mark(0, true)
        assertFalse(g.dig(0))
        g.mark(0, true)
        assertEquals(Cell.QUESTION, g[0])
        assertTrue(g.dig(0))
    }

    @Test fun `Marks off skips the question mark`() {
        val g = Game.of("..*", "...")
        g.mark(0, false); assertEquals(Cell.FLAG, g[0])
        g.mark(0, false); assertEquals(Cell.HIDDEN, g[0])
    }

    @Test fun `the counter goes negative with too many flags`() {
        val g = Game.of("*...", "....")
        for (i in 1..3) g.mark(i, true)
        assertEquals(-2, g.minesLeft)
        assertEquals("-02", Art.ledText(g.minesLeft))
    }

    @Test fun `a chord needs the right number of flags`() {
        val g = Game.of("*..", "...", "..*")
        g.dig(4)
        assertFalse(g.chord(4))
        g.mark(0, true); g.mark(8, true)
        assertTrue(g.chord(4))
        assertEquals(Status.WON, g.status)
    }

    @Test fun `a chord on wrong flags sets off every uncovered mine`() {
        val g = Game.of("*..", "...", "..*")
        g.dig(4)
        g.mark(1, true); g.mark(2, true)
        g.chord(4)
        assertEquals(Status.LOST, g.status)
        assertTrue(g.wentOff(0) && g.wentOff(8))
        assertFalse(g.dig(5))
        assertFalse(g.mark(5, true))
    }

    @Test fun `winning flags the remaining mines`() {
        val g = Game.of("*..", "...")
        g.dig(2); g.dig(3)
        assertEquals(Status.WON, g.status)
        assertEquals(Cell.FLAG, g[0])
        assertEquals(0, g.minesLeft)
    }

    @Test fun `a game survives saving and loading`() {
        val g = Game(Field(30, 16, 99))
        g.dig(200); g.mark(3, true); g.mark(4, true); g.mark(4, true)
        val back = Game.load(g.save())!!
        assertEquals(g.save(), back.save())
        assertEquals((0 until g.size).map(g::number), (0 until g.size).map(back::number))
        while (!g.over) g.dig((0 until g.size).first { g[it] != Cell.OPEN && g[it] != Cell.FLAG && g.isMine(it) })
        assertEquals(g.save(), Game.load(g.save())!!.save())
    }

    @Test fun `damaged saves are refused`() {
        val ok = Game(Field(8, 8, 10)).save()
        for (bad in listOf(null, "", "8,8", ok.replaceFirst("8,8", "9,8"), ok.replaceFirst(",10,", ",11,"), ok.replace("READY", "X"), ok.dropLast(3))) assertNull(Game.load(bad))
    }

    @Test fun `sounds have the right length and stay in range`() {
        val pcm = Sound.square(90, intArrayOf(523, 659))
        assertEquals(2 * (22050 * 90 / 1000), pcm.size)
        assertTrue(pcm.all { it in -3000..3000 } && pcm.any { it > 2000 })
    }
}
