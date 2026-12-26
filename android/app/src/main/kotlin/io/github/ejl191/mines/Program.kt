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
    FREECELL("FreeCell", FreeCellActivity::class.java),
    SPIDER("Spider", SpiderActivity::class.java),
    REVERSI("Reversi", ReversiActivity::class.java),
    BLACK_JACK("Black Jack", BlackJackActivity::class.java),
    JEZZBALL("JezzBall", JezzActivity::class.java),
    TRIPEAKS("TriPeaks", TriPeaksActivity::class.java),
    TETRAVEX("TetraVex", TetraActivity::class.java),
    TAIPEI("Taipei", TaipeiActivity::class.java);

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
            FREECELL -> {
                for (n in 0..3) card(n * 8, 0, 8, 10, if (n == 1) 0xFFFFFFFF.toInt() else 0xFF008000.toInt())
                box(10, 3, 14, 7, red)
                card(5, 8, 22, 24)
                stamp(Pips.king(0).take(20).map { it.drop(6).dropLast(6) }, 5 * s + s / 2, 10 * s, s, ink = Pips.ink(Suit.DIAMONDS))
            }
            REVERSI -> {
                box(1, 1, 31, 31, black)
                for (y in 0..1) for (x in 0..1) {
                    val l = 2 + x * 14 + x; val t = 2 + y * 14 + y
                    box(l, t, l + 13, t + 13, 0xFFC0C0C0.toInt())
                    val ink = if (x == y) red else 0xFF0000FF.toInt()
                    for ((n, row) in listOf("..KKKKK..", ".KXXXXXK.", "KXWWXXXXK", "KXWXXXXXK", "KXXXXXXXK", "KXXXXXXXK", "KXXXXXXXK", ".KXXXXXK.", "..KKKKK..").withIndex())
                        for ((i, ch) in row.withIndex()) if (ch != '.') box(l + 2 + i, t + 2 + n, l + 3 + i, t + 3 + n, when (ch) { 'K' -> black; 'W' -> Color.WHITE; else -> ink })
                }
            }
            JEZZBALL -> {
                box(0, 2, 32, 30, black); box(1, 3, 31, 29, 0xFFC0C0C0.toInt())
                for (x in 6..26 step 5) box(x, 3, x + 1, 29, 0xFF909090.toInt()); for (y in 8..28 step 5) box(1, y, 31, y + 1, 0xFF909090.toInt())
                box(1, 3, 9, 29, black)
                box(9, 21, 18, 24, 0xFF0000FF.toInt()); box(18, 21, 31, 24, red)
                p.isAntiAlias = true
                val r = android.graphics.RectF(14f * s, 5f * s, 27f * s, 18f * s)
                p.color = black; drawOval(r, p); r.inset(s.toFloat(), s.toFloat())
                p.color = Color.WHITE; drawArc(r, -45f, 180f, true, p); p.color = red; drawArc(r, 135f, 180f, true, p)
            }
            TRIPEAKS -> {
                for ((x, y) in listOf(11 to 1, 5 to 7, 17 to 7)) { card(x, y, 11, 14); for (r in 2..11) for (c in 2..8) box(x + c, y + r, x + c + 1, y + r + 1, if ((r + c) % 3 == 0) Color.WHITE else 0xFF0000C0.toInt()) }
                for ((n, suit) in listOf(Suit.HEARTS, Suit.SPADES, Suit.DIAMONDS).withIndex()) { card(n * 11 - n / 2, 15, 11, 16); stamp(Pips.SMALL.getValue(suit), (n * 11 - n / 2 + 2) * s, 20 * s, s, if (suit.red) red else black) }
            }
            TETRAVEX -> {
                p.isAntiAlias = true
                val m = 16f * s; val e = 31f * s; val o = 1f * s
                box(0, 0, 32, 32, black)
                for ((colour, a, b) in listOf(Triple(0xFFE02020.toInt(), o to o, e to o), Triple(0xFFFFE000.toInt(), e to o, e to e), Triple(0xFF00A000.toInt(), e to e, o to e), Triple(0xFF3050FF.toInt(), o to e, o to o))) {
                    p.color = colour
                    drawPath(android.graphics.Path().apply { moveTo(m, m); lineTo(a.first, a.second); lineTo(b.first, b.second); close() }, p)
                }
                p.color = black; p.strokeWidth = s.toFloat(); drawLine(o, o, e, e, p); drawLine(e, o, o, e, p)
                p.isAntiAlias = false
                stamp(Pips.RANKS[1], 13 * s, 2 * s, s, Color.WHITE); stamp(Pips.RANKS[6], 13 * s, 20 * s, s, Color.WHITE)
                stamp(Pips.RANKS[4], 2 * s, 11 * s, s, Color.WHITE); stamp(Pips.RANKS[3], 23 * s, 11 * s, s, black)
            }
            TAIPEI -> {
                box(7, 3, 29, 31, black); box(8, 4, 28, 30, 0xFF208040.toInt()); box(5, 2, 27, 29, black); box(6, 3, 26, 28, 0xFFD8D0A8.toInt())
                box(3, 0, 25, 27, black); box(4, 1, 24, 26, 0xFFFFFBE8.toInt())
                stamp(TileArt.DRAGON, 6 * s, 5 * s, s, red)
            }
            BLACK_JACK -> {
                card(1, 1, 19, 26); rank(1, 4, 4, black); stamp(Pips.SMALL.getValue(Suit.SPADES), 4 * s, 16 * s, s, black)
                card(12, 5, 19, 26); rank(11, 15, 8, red); stamp(Pips.MEDIUM.getValue(Suit.DIAMONDS), 17 * s, 18 * s, s, red)
            }
        }
    }
}
