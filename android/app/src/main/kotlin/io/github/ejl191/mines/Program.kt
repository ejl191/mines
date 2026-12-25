package io.github.ejl191.mines

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import io.github.ejl191.mines.Pips.stamp

/** The games in the box, with their icons. */
enum class Program(val label: String, val screen: Class<out WindowActivity>) {
    SOLITAIRE("Solitaire", SolitaireActivity::class.java),
    MINESWEEPER("Minesweeper", MinesActivity::class.java),
    HEARTS("Hearts", HeartsActivity::class.java),
    SPIDER("Spider", SpiderActivity::class.java),
    BLACK_JACK("Black Jack", BlackJackActivity::class.java);

    /** A 32 x 32 picture, as near to [size] as whole pixels allow, in the middle of that square. */
    fun draw(size: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val s = maxOf(1, size / 32)
        Canvas(out).apply { translate(((size - 32 * s) / 2).toFloat(), ((size - 32 * s) / 2).toFloat()); paint(s) }
        return out
    }

    private fun Canvas.paint(s: Int) {
        val p = Paint()
        val red = 0xFFFF0000.toInt(); val black = Color.BLACK
        fun box(l: Int, t: Int, r: Int, b: Int, colour: Int) { p.color = colour; drawRect((l * s).toFloat(), (t * s).toFloat(), (r * s).toFloat(), (b * s).toFloat(), p) }
        fun card(x: Int, y: Int, w: Int = 17, h: Int = 23, fill: Int = Color.WHITE) {
            box(x + 1, y, x + w - 1, y + h, black); box(x, y + 1, x + w, y + h - 1, black); box(x + 1, y + 1, x + w - 1, y + h - 1, fill)
        }
        fun back(x: Int, y: Int) { card(x, y); for (r in 2..20) for (c in 2..14) box(x + c, y + r, x + c + 1, y + r + 1, if ((r + c) % 3 == 0) Color.WHITE else 0xFF0000C0.toInt()) }
        fun rank(n: Int, x: Int, y: Int, colour: Int) = stamp(Pips.RANKS[n - 1], x * s, y * s, s, colour)
        when (this@Program) {
            SOLITAIRE -> { back(1, 1); card(8, 5); stamp(Pips.SMALL.getValue(Suit.HEARTS), 10 * s, 7 * s, s, red); card(14, 9); stamp(Pips.MEDIUM.getValue(Suit.SPADES), 17 * s, 15 * s, s, black) }
            MINESWEEPER -> drawBitmap(Art.tile(Art.Tile.MINE, 32 * s, Palette.COLOR).let { mine -> Art.tile(Art.Tile.UP, 32 * s, Palette.COLOR).also { up ->
                // The mine without its square's edges, on a raised square.
                val m = 4 * s; Canvas(up).drawBitmap(mine, android.graphics.Rect(2 * s, 2 * s, 32 * s, 32 * s), android.graphics.Rect(m, m, 32 * s - m, 32 * s - m), null)
            } }, 0f, 0f, null)
            HEARTS -> { card(2, 1, 21, 28); card(9, 3, 21, 28); stamp(Pips.large(Suit.HEARTS, 15), 12 * s, 10 * s, s, red) }
            SPIDER -> {
                card(4, 1, 24, 30)
                val legs = listOf("X........X", ".X......X.", "..XXXXXX..", "XX.XXXX.XX", "..XXXXXX..", ".X.XXXX.X.", "X.XXXXXX.X", ".XXXXXXXX.", "X.XXXXXX.X", "X..XXXX..X", ".X......X.")
                box(15, 2, 17, 7, 0xFF808080.toInt())
                stamp(legs.map { r -> r.flatMap { listOf(it, it) }.joinToString("") }, 6 * s, 7 * s, s, black)
                for (n in 0..1) box(13 + n * 4, 11, 15 + n * 4, 13, red)
                stamp(Pips.SMALL.getValue(Suit.SPADES), 13 * s, 21 * s, s, black)
            }
            BLACK_JACK -> {
                card(1, 1, 19, 26); rank(1, 4, 4, black); stamp(Pips.SMALL.getValue(Suit.SPADES), 4 * s, 16 * s, s, black)
                card(12, 5, 19, 26); rank(11, 15, 8, red); stamp(Pips.MEDIUM.getValue(Suit.DIAMONDS), 17 * s, 18 * s, s, red)
            }
        }
    }
}
