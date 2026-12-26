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
    TAIPEI("Taipei", TaipeiActivity::class.java),
    GOLF("Golf", GolfActivity::class.java),
    TUT("Tut's Tomb", TutActivity::class.java),
    PEGGED("Pegged", PeggedActivity::class.java),
    KLOTSKI("Klotski", KlotskiActivity::class.java),
    TICTACDROP("Tic Tac Drop", DropActivity::class.java),
    RODENT("Rodent's Revenge", RodentActivity::class.java),
    INKBALL("InkBall", InkActivity::class.java),
    CHESS("Chess", ChessActivity::class.java),
    BRIDGE("Bridge", BridgeActivity::class.java),
    BACCARAT("Baccarat", BaccaratActivity::class.java);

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
            GOLF -> {
                // A flag in a green, with a card for the course.
                card(3, 1, 26, 30); box(5, 20, 27, 29, 0xFF20A040.toInt()); box(5, 19, 27, 20, 0xFF107028.toInt())
                box(14, 5, 16, 25, black); for (r in 0..4) box(16, 5 + r, 18 + r * 2, 6 + r, red); for (r in 5..8) box(16, 5 + r, 34 - r * 2, 6 + r, red)
                box(11, 24, 19, 26, black); box(21, 23, 24, 26, black); box(21, 22, 23, 25, Color.WHITE); box(20, 23, 24, 24, Color.WHITE)
            }
            TUT -> {
                p.isAntiAlias = true
                fun face(colour: Int, vararg v: Float) { p.color = colour; drawPath(android.graphics.Path().apply { moveTo(v[0] * s, v[1] * s); for (n in 2 until v.size step 2) lineTo(v[n] * s, v[n + 1] * s); close() }, p) }
                p.color = 0xFFFFE040.toInt(); drawCircle(26f * s, 6f * s, 4.5f * s, p)
                face(black, 14f, 1f, 32f, 30f, 0f, 30f); face(0xFFF0C860.toInt(), 14f, 3.4f, 20f, 29f, 1.8f, 29f); face(0xFFB07820.toInt(), 14f, 3.4f, 30f, 29f, 20f, 29f)
                p.color = 0xFFA87020.toInt(); p.strokeWidth = s.toFloat() * .8f
                for (r in listOf(9f, 14f, 19f, 24f)) { val t = (r - 3.4f) / 25.6f; drawLine((14 - 12.2f * t) * s, r * s, (14 + 6 * t) * s, r * s, p) }
                p.isAntiAlias = false
                box(8, 22, 13, 29, black); box(9, 21, 12, 22, black)
            }
            PEGGED -> {
                box(10, 0, 22, 32, black); box(0, 10, 32, 22, black); box(11, 1, 21, 31, 0xFFC08040.toInt()); box(1, 11, 31, 21, 0xFFC08040.toInt())
                p.isAntiAlias = true
                for ((x, y) in listOf(16 to 6, 6 to 16, 16 to 16, 26 to 16, 16 to 26)) {
                    if (x == 16 && y == 16) { p.color = 0xFF502808.toInt(); drawCircle(x * s + 0f, y * s + 0f, 2.6f * s, p); continue }
                    p.color = black; drawCircle(x * s + 0f, y * s + 0f, 4.2f * s, p); p.color = 0xFF3050F0.toInt(); drawCircle(x * s + 0f, y * s + 0f, 3.4f * s, p)
                    p.color = Color.WHITE; drawCircle((x - 1.1f) * s, (y - 1.2f) * s, 1f * s, p)
                }
                p.isAntiAlias = false
            }
            KLOTSKI -> {
                fun block(l: Int, t: Int, r: Int, b: Int, colour: Int) { box(l, t, r, b, black); box(l + 1, t + 1, r - 1, b - 1, Color.WHITE); box(l + 2, t + 2, r - 1, b - 1, colour) }
                box(1, 0, 31, 32, 0xFF804818.toInt()); box(3, 2, 29, 30, 0xFF282828.toInt()); box(10, 30, 22, 32, 0xFF282828.toInt())
                block(9, 2, 23, 15, red); block(3, 2, 9, 15, 0xFF3868D8.toInt()); block(23, 2, 29, 15, 0xFF3868D8.toInt())
                block(9, 16, 23, 22, 0xFF30A050.toInt()); block(3, 16, 9, 29, 0xFF3868D8.toInt()); block(23, 23, 29, 29, 0xFFE8C020.toInt()); block(9, 23, 15, 29, 0xFFE8C020.toInt())
            }
            TICTACDROP -> {
                box(0, 4, 32, 32, black); box(1, 5, 31, 31, 0xFF2850C0.toInt())
                p.isAntiAlias = true
                val yellow = 0xFFFFE040.toInt(); val none = 0xFF003040.toInt()
                for ((n, colour) in listOf(none, none, red, none, red, yellow, red, yellow, yellow).withIndex()) {
                    val x = (6.5f + n % 3 * 9.5f) * s; val y = (9.5f + n / 3 * 8.5f) * s
                    p.color = black; drawCircle(x, y, 4f * s, p); p.color = colour; drawCircle(x, y, 3.3f * s, p)
                }
                p.color = black; drawCircle(25.5f * s, 4f * s, 4f * s, p); p.color = red; drawCircle(25.5f * s, 4f * s, 3.3f * s, p)
                p.isAntiAlias = false
            }
            RODENT -> {
                // A mouse looking out, with cheese.
                p.isAntiAlias = true
                fun disc(x: Float, y: Float, r: Float, colour: Int) { p.color = colour; drawCircle(x * s, y * s, r * s, p) }
                for (x in listOf(8f, 24f)) { disc(x, 8f, 7.5f, black); disc(x, 8f, 6.4f, 0xFF8090B0.toInt()); disc(x, 8.5f, 4f, 0xFFFFB0C0.toInt()) }
                disc(16f, 17f, 11.5f, black); disc(16f, 17f, 10.4f, 0xFF8090B0.toInt())
                for (x in listOf(11.5f, 20.5f)) { disc(x, 15f, 2.6f, Color.WHITE); disc(x + .4f, 15.4f, 1.6f, black) }
                disc(16f, 21f, 2f, 0xFFFF7090.toInt())
                p.isAntiAlias = false
                for (r in 0..6) box(20 - r * 2, 24 + r, 32, 25 + r, 0xFFFFD820.toInt()); box(8, 30, 32, 32, 0xFFD0A000.toInt()); box(22, 26, 25, 28, 0xFFB08000.toInt()); box(27, 28, 29, 30, 0xFFB08000.toInt())
            }
            INKBALL -> {
                box(0, 0, 32, 32, 0xFF485060.toInt()); box(2, 2, 30, 30, 0xFFF4EAD0.toInt())
                p.isAntiAlias = true
                fun disc(x: Float, y: Float, r: Float, colour: Int) { p.color = colour; drawCircle(x * s, y * s, r * s, p) }
                disc(22f, 10f, 7f, 0xFF303030.toInt()); disc(22f, 10f, 6.2f, 0xFF2848D8.toInt()); disc(22f, 10f, 3.8f, black)
                p.color = 0xFF101040.toInt(); p.strokeWidth = 2f * s; p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
                drawPath(android.graphics.Path().apply { moveTo(5f * s, 9f * s); cubicTo(4f * s, 20f * s, 10f * s, 27f * s, 24f * s, 27f * s) }, p)
                p.style = Paint.Style.FILL
                disc(12f, 18f, 5f, black); disc(12f, 18f, 4.2f, 0xFF4868FF.toInt()); disc(10.6f, 16.4f, 1.2f, Color.WHITE)
                p.isAntiAlias = false
            }
            CHESS -> {
                for (y in 0..3) for (x in 0..3) box(x * 8, y * 8, x * 8 + 8, y * 8 + 8, if ((x + y) % 2 == 0) 0xFFF0DCB4.toInt() else 0xFFB07848.toInt())
                ChessArt.draw(this, Board.KNIGHT, true, 32f * s)
            }
            BRIDGE -> {
                // A suit in each corner of the table, two and two.
                box(0, 0, 32, 32, black)
                Suit.entries.reversed().forEachIndexed { n, suit ->
                    val x = n % 2 * 16; val y = n / 2 * 16
                    box(x + 1, y + 1, x + 15, y + 15, Color.WHITE)
                    stamp(Pips.MEDIUM.getValue(suit), (x + 2) * s + s / 2, (y + 2) * s + s / 2, s, if (suit.red) red else black)
                }
            }
            BACCARAT -> {
                // A nine, the best there is, and a chip.
                card(1, 1, 19, 26); rank(9, 4, 4, red); stamp(Pips.SMALL.getValue(Suit.DIAMONDS), 4 * s, 16 * s, s, red)
                for (y in -9..9) for (x in -9..9) {
                    val d = x * x + y * y
                    if (d <= 88) box(21 + x, 21 + y, 22 + x, 22 + y, if (d > 72) black else if (d > 34) (if (x == 0 || y == 0 || kotlin.math.abs(x) == kotlin.math.abs(y)) Color.WHITE else 0xFF0000C0.toInt()) else if (d > 20) Color.WHITE else 0xFF0000C0.toInt())
                }
            }
            BLACK_JACK -> {
                card(1, 1, 19, 26); rank(1, 4, 4, black); stamp(Pips.SMALL.getValue(Suit.SPADES), 4 * s, 16 * s, s, black)
                card(12, 5, 19, 26); rank(11, 15, 8, red); stamp(Pips.MEDIUM.getValue(Suit.DIAMONDS), 17 * s, 18 * s, s, red)
            }
        }
    }
}
