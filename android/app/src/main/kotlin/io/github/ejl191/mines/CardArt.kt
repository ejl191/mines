package io.github.ejl191.mines

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private fun c(v: Int) = v or 0xFF000000.toInt()
private val RED = c(0xFF0000)
private val NAVY = c(0x000080)
private val TEAL = c(0x008080)

/** Pips, figures and card backs, all drawn for this app as pixels. */
object Pips {
    private fun art(s: String) = s.trimIndent().lines()

    /** 7 x 7, for the corner of a card. */
    val SMALL = mapOf(
        Suit.CLUBS to "..XXX.. ..XXX.. XX.X.XX XXXXXXX XX.X.XX ...X... ..XXX..",
        Suit.DIAMONDS to "...X... ..XXX.. .XXXXX. XXXXXXX .XXXXX. ..XXX.. ...X...",
        Suit.HEARTS to ".XX.XX. XXXXXXX XXXXXXX XXXXXXX .XXXXX. ..XXX.. ...X...",
        Suit.SPADES to "...X... ..XXX.. .XXXXX. XXXXXXX XXXXXXX .X.X.X. ..XXX..",
    ).mapValues { it.value.split(" ") }

    /** 11 x 11, for the middle of a card. */
    val MEDIUM = mapOf(
        Suit.CLUBS to "....XXX.... ...XXXXX... ...XXXXX... ....XXX.... .XXX.X.XXX. XXXXXXXXXXX XXXXXXXXXXX .XXX.X.XXX. .....X..... ....XXX.... ...XXXXX...",
        Suit.DIAMONDS to ".....X..... ....XXX.... ...XXXXX... ..XXXXXXX.. .XXXXXXXXX. XXXXXXXXXXX .XXXXXXXXX. ..XXXXXXX.. ...XXXXX... ....XXX.... .....X.....",
        Suit.HEARTS to "..XX...XX.. .XXXX.XXXX. XXXXXXXXXXX XXXXXXXXXXX XXXXXXXXXXX XXXXXXXXXXX .XXXXXXXXX. ..XXXXXXX.. ...XXXXX... ....XXX.... .....X.....",
        Suit.SPADES to ".....X..... ....XXX.... ...XXXXX... ..XXXXXXX.. .XXXXXXXXX. XXXXXXXXXXX XXXXXXXXXXX .XXX.X.XXX. .....X..... ....XXX.... ...XXXXX...",
    ).mapValues { it.value.split(" ") }

    /** Any size, [n] pixels across; worth using from about 15. */
    fun large(s: Suit, n: Int): List<String> = List(n) { row ->
        String(CharArray(n) { col ->
            val x = abs((col + .5) / n * 2 - 1)
            val y = (row + .5) / n * 2 - 1
            if (inside(s, x, y)) 'X' else '.'
        })
    }
    private fun disc(x: Double, y: Double, r: Double) = x * x + y * y <= r * r
    private fun heart(x: Double, y: Double) = disc(x - .48, y + .45, .54) || (y >= -.3 && x <= (1 - y) / 1.3 * (1 + .12 * (1 - y)) * .93)
    private fun stem(x: Double, y: Double) = y > 0 && x <= .07 + y * y * y * .4
    private fun inside(s: Suit, x: Double, y: Double) = when (s) {
        Suit.HEARTS -> heart(x, y)
        Suit.DIAMONDS -> x / .82 + abs(y) <= 1
        Suit.SPADES -> heart(x, -(y + .2) / .8) || stem(x, y)
        Suit.CLUBS -> disc(x, y + .52, .46) || disc(x - .53, y - .16, .46) || (x < .16 && abs(y) < .3) || stem(x, y)
    }

    /** 10 tall; the ten is 9 wide and the rest 7. */
    val RANKS = listOf(
        "..XXX.. ..XXX.. .XX.XX. .XX.XX. .XX.XX. XX...XX XXXXXXX XXXXXXX XX...XX XX...XX",
        ".XXXXX. XXXXXXX XX...XX .....XX ....XX. ...XX.. ..XX... .XX.... XXXXXXX XXXXXXX",
        ".XXXXX. XXXXXXX XX...XX .....XX ..XXXX. ..XXXX. .....XX XX...XX XXXXXXX .XXXXX.",
        "....XX. ...XXX. ..XXXX. .XX.XX. XX..XX. XXXXXXX XXXXXXX ....XX. ....XX. ....XX.",
        "XXXXXXX XXXXXXX XX..... XXXXXX. XXXXXXX .....XX .....XX XX...XX XXXXXXX .XXXXX.",
        ".XXXXX. XXXXXXX XX..... XX..... XXXXXX. XXXXXXX XX...XX XX...XX XXXXXXX .XXXXX.",
        "XXXXXXX XXXXXXX .....XX ....XX. ....XX. ...XX.. ...XX.. ..XX... ..XX... ..XX...",
        ".XXXXX. XXXXXXX XX...XX XX...XX .XXXXX. .XXXXX. XX...XX XX...XX XXXXXXX .XXXXX.",
        ".XXXXX. XXXXXXX XX...XX XX...XX XXXXXXX .XXXXXX .....XX .....XX XXXXXXX .XXXXX.",
        "XX..XXXX. XX.XXXXXX XX.XX..XX XX.XX..XX XX.XX..XX XX.XX..XX XX.XX..XX XX.XX..XX XX.XXXXXX XX..XXXX.",
        "...XXXX ...XXXX ....XX. ....XX. ....XX. ....XX. XX..XX. XX..XX. XXXXXX. .XXXX..",
        ".XXXXX. XXXXXXX XX...XX XX...XX XX...XX XX...XX XX.X.XX XX.XXXX XXXXXXX .XXXXXX",
        "XX...XX XX..XX. XX.XX.. XXXX... XXX.... XXXX... XX.XX.. XX..XX. XX...XX XX...XX",
    ).map { it.split(" ") }

    // The left half of each figure, 17 wide including the middle column; the right half mirrors it.
    // K line, P skin, H hair, Y gold, W white, R red, 1 and 2 the suit's own colours.
    private val KING = art("""
        ................K
        ...............KY
        .............KKYY
        ...............KY
        .....K.....K...KY
        ....KYK...KYK.KYY
        ....KYYK.KYYYKYYY
        ....KYYYKYYYYYYYY
        ....KYRYYY2YYYYRY
        ....KYYYYYYYYYYYY
        ....KKKKKKKKKKKKK
        ....KHHKPPPPPPPPP
        ...KHHHKPPKKKPPPP
        ...KHHHKPPPPPPPPP
        ...KHHHKPPKKPPPPP
        ...KHHHKPPKKPPPPP
        ...KHHHKPPPPPPPPP
        ...KHHHKPPPPPPPPP
        ...KHHHKRRPPPPPKP
        ...KHHHHKPPPPPKPP
        ....KHHHKPHHHHKKK
        ....KHHHHKHHHHHHH
        ....KHHHHHHHKRRRR
        .....KHHHHHHHKKKK
        .....KHHHHHHHHHHH
        ..KKKKKHHHHKHHHHK
        .KWWKWWKHHHHHKHHH
        KWWWWWWWKHHKHHHHK
        KWKWWWKWWKHHHKHHH
        KWWWKWWWWWKKHHHHK
        K1WWWWWKWWWWKKKHH
        K111WWWWWWKWWWWKK
        K1Y111WWWWWWWKWWW
        K11111111WWKWWWWW
        K111Y11112K2WWWKW
        K1Y1111122K22KWWW
        K1111Y1122K222KYY
        K11Y111122K2222KY
    """)
    private val QUEEN = art("""
        .................
        .................
        ...............KK
        .........K....KYY
        ........KYK..KYYR
        ......K.KYYKKYYYY
        .....KYKKYYYYYYYY
        .....KYYYYYRYYYYY
        .....KYYYYYYYYYYY
        ....KKKKKKKKKKKKK
        ...KHHHHHHHHHHHHH
        ..KHHHHHHHHHHHHPP
        ..KHHHHHHHHPPPPPP
        ..KHHHHHHPPPPPPPP
        ..KHHHHHPPKKKPPPP
        ..KHHHHKPPPPPPPPP
        ..KHHHHKPPKKKPPPP
        ..KHHHHKPPPKPPPPP
        ..KHHHHKPPPPPPPPP
        ..KHHHHKPRRPPPPPP
        ..KHHHHKPPPPPPPKK
        ..KHHHHHKPPPPPPPP
        ...KHHHHKPPPPPRRR
        ...KHHHHHKPPPPPRR
        ...KHHHHHHKPPPPPP
        ....KHHHHHHKKPPPP
        ....KHHHHHKPPPKKK
        ...KKKHHHKPPPPPPP
        ..K11YKKKYPPPPPPP
        .K1111YYYWYYPPPPP
        K11Y1111YWWWYYYPP
        K1111111YYWWWWWYY
        K11111Y111YYWWWWR
        K1Y11111122YYYWWW
        K11111112KK22YYYY
        K111Y112K1K222222
        K1111112K1K22Y222
        K1Y11112K1K222222
    """)
    private val JACK = art("""
        .................
        .................
        .................
        ........KKKKKKKKK
        ......KK111111111
        ....KK11111111111
        ...K1111111111111
        ..K11111111111111
        ..K1111Y111Y111Y1
        ..KKYYYYYYYYYYYYY
        ...KKKKKKKKKKKKKK
        ...KHHHHHHHHHHHHH
        ...KHHHHHHHHHHHHH
        ...KHHHHPPPPPPPPP
        ...KHHHKPPKKKPPPP
        ...KHHHKPPPPPPPPP
        ...KHHHKPPKKPPPPP
        ...KHHHKPPKKPPPPP
        ...KHHHKPPPPPPPPP
        ...KHHHKPRPPPPPPP
        ...KHHHKPPPPPPPKK
        ...KHHHHKPPPPPPPP
        ....KHHHKPPPPPKKK
        ....KHHHHKPPPPPRR
        .....KHHHKPPPPPPP
        ......KKKKKPPPPPP
        .........KPKKKKKK
        ......KKKWPPPPPPP
        ...KKK22KWWPPPPPP
        ..K22222KWWWWPPPP
        .K1K22221KKWWWWWW
        K111K2221122KKKWW
        K1111K22112222Y2K
        K11111K2112222222
        K1Y111K2112222Y22
        K11111K2112222222
        K111Y1K2112222Y22
        K11111K2112222222
    """)
    private val FIGURES = mapOf(11 to JACK, 12 to QUEEN, 13 to KING).mapValues { (_, half) -> half.map { it + it.dropLast(1).reversed() } }
    const val FIGURE_W = 33
    const val FIGURE_H = 38
    fun figure(rank: Int) = FIGURES.getValue(rank)
    /** The king looking left (-1), ahead (0) or right (1). */
    fun king(way: Int) = figure(13).mapIndexed { n, row ->
        if (n !in 14..15 || way == 0) row
        else String(CharArray(row.length) { x -> if (x - way in EYES) 'K' else if (x in EYES) 'P' else row[x] })
    }
    private val EYES = setOf(10, 11, 21, 22)

    fun ink(s: Suit): (Char) -> Int? {
        val (one, two, hair) = when (s) {
            Suit.SPADES -> Triple(NAVY, c(0x00A0C0), c(0x606060))
            Suit.HEARTS -> Triple(c(0xD00000), c(0x0000C0), c(0xB06000))
            Suit.DIAMONDS -> Triple(c(0xC04000), TEAL, c(0xE0B030))
            Suit.CLUBS -> Triple(c(0x006000), c(0xA00040), c(0x603000))
        }
        return {
            when (it) {
                'K' -> Color.BLACK; 'W' -> Color.WHITE; 'P' -> c(0xFFD8B0); 'Y' -> c(0xFFD800); 'R' -> c(0xE00020)
                'H' -> hair; '1' -> one; '2' -> two; else -> null
            }
        }
    }

    /** Paint text pixels, each [s] real pixels across. Runs of one colour go down together. */
    fun Canvas.stamp(rows: List<String>, x: Int, y: Int, s: Int, turned: Boolean = false, ink: (Char) -> Int?) {
        val p = Paint()
        val w = rows.maxOf { it.length }
        rows.forEachIndexed { r, row ->
            var a = 0
            while (a < row.length) {
                var b = a + 1
                while (b < row.length && row[b] == row[a]) b++
                ink(row[a])?.let {
                    p.color = it
                    val (l, t) = if (turned) (w - b) to (rows.size - 1 - r) else a to r
                    drawRect((x + l * s).toFloat(), (y + t * s).toFloat(), (x + (l + b - a) * s).toFloat(), (y + (t + 1) * s).toFloat(), p)
                }
                a = b
            }
        }
    }
    fun Canvas.stamp(rows: List<String>, x: Int, y: Int, s: Int, colour: Int, turned: Boolean = false) =
        stamp(rows, x, y, s, turned) { if (it == 'X') colour else null }
}

/** The card backs to choose from. The last three are pictures that move in a timed game. */
enum class Back(val label: String) {
    BLUE("Blue weave"), RED("Red weave"), ARGYLE("Argyle"), SCALES("Scales"), LEAVES("Leaves"), ROSES("Roses"),
    WAVES("Waves"), BRICKS("Bricks"), MINES("Minefield"), LIGHTHOUSE("Lighthouse"), ROCKET("Rocket"), AQUARIUM("Aquarium");
    val moves get() = this >= LIGHTHOUSE
}

/**
 * A pack of cards drawn [w] pixels wide, in the shape of the originals (71 by 96).
 * [big] trades the usual pips for one large figure and a corner that can be read on a phone.
 */
class CardArt(want: Int, val big: Boolean, val back: Back, private val fanned: Boolean = false) {
    /** Real pixels for each drawn one. */
    private val u = max(1, want / if (big) 47 else 62)
    val w = want / u * u
    val h = (w * 96 / 71f / u).roundToInt() * u
    private val lw = w / u
    private val lh = h / u
    private val line = max(1, w / 71)
    /** Corner marks on a large-print card have their own size. */
    private val mark = if (big) max(1, (w * .028f).roundToInt()) else u
    /** How much of a card must show for its corner to be read, down and across. */
    val peek = if (big) 13 * mark else 13 * u
    val peekAcross = if (big) 11 * mark else 11 * u
    /** How much must show for the suit under the rank to be read as well. */
    val fanDown = if (big && !fanned) peek else (if (big) mark else u) * 23

    /** On a large-print card, the picture starts below the corner marks. */
    private val top = line + mark + mark / 2 + 11 * mark
    private val scale = max(1, minOf((w - 2 * line - 2 * u) / Pips.FIGURE_W, (h - top - line) / (Pips.FIGURE_H - 2)))
    private fun portrait(rank: Int) = Pips.figure(rank).dropWhile { r -> r.all { it == '.' } }.let { it.takeLast(min(it.size, (h - line - u - peek) / scale)) }
    /** The most to show of a card in a row: enough to touch, but not the tips of a crown. */
    val show = max(peek, min(h / 3, if (big) h - line - u - (11..13).maxOf { portrait(it).size } * scale else h))

    private val faces = arrayOfNulls<Bitmap>(52)
    private val backs = arrayOfNulls<Bitmap>(FRAMES)
    fun face(c: Card) = faces[c.code and 63] ?: drawFace(c).also { faces[c.code and 63] = it }
    fun back(frame: Int = 0) = (if (back.moves) frame % FRAMES else 0).let { f -> backs[f] ?: drawBack(f).also { backs[f] = it } }
    fun of(c: Card) = if (c.up) face(c) else back()

    private fun blank(draw: Canvas.() -> Unit) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { Canvas(it).draw() }

    private fun Canvas.sheet(inset: Int, colour: Int) {
        val p = Paint().apply { color = colour }
        val a = inset.toFloat(); val r = w - a; val b = h - a; val s = u.toFloat()
        drawRect(a + 2 * s, a, r - 2 * s, b, p)
        drawRect(a + s, a + s, r - s, b - s, p)
        drawRect(a, a + 2 * s, r, b - 2 * s, p)
    }

    private fun drawFace(card: Card) = blank {
        sheet(0, Color.BLACK)
        sheet(line, Color.WHITE)
        val colour = if (card.red) RED else Color.BLACK
        val rank = Pips.RANKS[card.rank - 1]
        val pip = Pips.SMALL.getValue(card.suit)
        with(Pips) {
            if (big) {
                val m = mark
                val x = line + m + m / 2; val y = x
                stamp(rank, x, y, m, colour)
                if (!fanned) stamp(pip, w - x - 7 * m, y + m, m, colour)
                if (card.rank > 10) {
                    // Stand the figure on the bottom edge of the card.
                    val rows = portrait(card.rank)
                    stamp(rows, (w - Pips.FIGURE_W * scale) / 2, h - line - u - rows.size * scale, scale, ink = Pips.ink(card.suit))
                } else {
                    val n = minOf(lw * 6 / 10, (h - top) / u - 4) or 1
                    stamp(Pips.large(card.suit, n), (w - n * u) / 2, top + (h - line - top - n * u) / 2, u, colour)
                }
                if (fanned) {
                    // The suit goes under the rank, on a clean patch of the card.
                    val py = y + 12 * m
                    drawRect(line.toFloat(), py - m.toFloat(), x + 8f * m, py + 8f * m, Paint().apply { color = Color.WHITE })
                    stamp(pip, x, py, m, colour)
                }
            } else {
                val x = 3 * u; val y = 4 * u
                for (turned in listOf(false, true)) {
                    fun mark(rows: List<String>, dx: Int, dy: Int) = rows.let {
                        val rw = it[0].length * u; val rh = it.size * u
                        stamp(it, if (turned) w - dx - rw else dx, if (turned) h - dy - rh else dy, u, colour, turned)
                    }
                    mark(rank, x - (rank[0].length - 7) * u / 2, y)
                    mark(pip, x, y + 11 * u)
                }
                if (card.rank > 10) court(card) else pips(card, colour)
            }
        }
    }

    private fun Canvas.pips(card: Card, colour: Int) = with(Pips) {
        if (card.rank == 1) {
            val n = (if (card.suit == Suit.SPADES) 29 else 19)
            stamp(Pips.large(card.suit, n), (w - n * u) / 2, (h - n * u) / 2, u, colour)
            return@with
        }
        val rows = Pips.MEDIUM.getValue(card.suit)
        // Places run -1 to 1 across and down the middle of the card.
        for ((px, py) in PLACES[card.rank - 2]) {
            val x = lw / 2f + px * (lw / 2f - 11 - 7.5f) - 5.5f
            val y = lh / 2f + py * (lh / 2f - 5 - 5.5f) - 5.5f
            stamp(rows, x.roundToInt() * u, y.roundToInt() * u, u, colour, py > 0)
        }
    }

    private fun Canvas.court(card: Card) = with(Pips) {
        // Two busts, the lower upside down, meeting in the middle of a ruled frame.
        val half = lh / 2 - 4
        val rows = Pips.figure(card.rank).dropWhile { r -> r.all { it == '.' } }.take(half)
        val x = (lw - Pips.FIGURE_W) / 2
        val fl = x - 3; val ft = 4
        val p = Paint().apply { color = if (card.red) RED else NAVY }
        fun box(l: Int, t: Int, r: Int, b: Int) = drawRect((l * u).toFloat(), (t * u).toFloat(), (r * u).toFloat(), (b * u).toFloat(), p)
        box(fl, ft, lw - fl, ft + 1); box(fl, lh - ft - 1, lw - fl, lh - ft)
        box(fl, ft, fl + 1, lh - ft); box(lw - fl - 1, ft, lw - fl, lh - ft)
        val top = lh / 2 - rows.size
        stamp(rows, x * u, top * u, u, ink = Pips.ink(card.suit))
        stamp(rows, (lw - x - Pips.FIGURE_W) * u, (lh - lh / 2) * u, u, true, Pips.ink(card.suit))
        p.color = Color.BLACK
        box(fl + 1, lh / 2, lw - fl - 1, lh - lh / 2 + 1)
    }

    private fun drawBack(frame: Int) = blank {
        sheet(0, Color.BLACK)
        sheet(line, Color.WHITE)
        val edge = line + 2 * u
        val iw = (w - 2 * edge) / u; val ih = (h - 2 * edge) / u
        val small = Bitmap.createBitmap(iw, ih, Bitmap.Config.ARGB_8888)
        if (back.moves) scene(Canvas(small), iw, ih, frame) else for (y in 0 until ih) for (x in 0 until iw) small.setPixel(x, y, pattern(x, y, iw, ih))
        drawBitmap(Bitmap.createScaledBitmap(small, iw * u, ih * u, false), edge.toFloat(), edge.toFloat(), null)
    }

    private fun pattern(x: Int, y: Int, w: Int, h: Int): Int {
        // Count from the middle so every pattern is centred.
        val a = x - w / 2 + 480; val b = y - h / 2 + 480
        fun tile(rows: List<String>, vararg inks: Pair<Char, Int>): Int {
            val row = (b + rows.size / 2) % rows.size
            return inks.toMap().getValue(rows[row][(a + rows[0].length / 2) % rows[0].length])
        }
        return when (back) {
            Back.BLUE, Back.RED -> if ((a + b) % 6 == 0 || (a - b + 960) % 6 == 0) (if (back == Back.BLUE) c(0x0000C0) else c(0xC00000)) else if ((a + b) % 6 == 3 && (a - b + 960) % 6 == 3) c(0xC0C0C0) else Color.WHITE
            Back.ARGYLE -> {
                val d = abs(a % 16 - 8) + abs(b % 24 - 12) * 2 / 3
                val stitch = ((a % 16 - 8) * 3 == (b % 24 - 12) * 2 || (a % 16 - 8) * 3 == -(b % 24 - 12) * 2) && (a + b) % 2 == 0
                if (stitch) Color.WHITE else if (d <= 7) c(0x800080) else c(0x4040C0)
            }
            Back.SCALES -> {
                val row = b / 5; val dx = (a + (row % 2) * 5) % 10 - 4.5; val dy = b % 5
                val r = dx * dx + (dy + 1.0) * (dy + 1.0)
                if (r in 20.0..34.0) c(0x004040) else if (r < 7) c(0x60E0C0) else c(0x00A090)
            }
            Back.LEAVES -> tile(LEAF, '.' to c(0x004000), 'g' to c(0x40B040), 'l' to c(0xA0E060), 'v' to c(0x806020))
            Back.ROSES -> tile(ROSE, '.' to c(0x000060), 'r' to c(0xE02060), 'p' to c(0xFF90B0), 'g' to c(0x30A050), 'y' to c(0xFFE060))
            Back.WAVES -> when ((b + intArrayOf(0, 1, 2, 3, 3, 3, 2, 1, 0, 0)[a % 10]) % 8) { 0, 1 -> Color.WHITE; 2, 3 -> c(0x80C0FF); 4, 5 -> c(0x2070E0); else -> c(0x003090) }
            Back.BRICKS -> if (b % 6 == 0 || (a + (b / 6 % 2) * 6) % 12 == 0) c(0xE0C8A0) else if (b % 6 == 1) c(0xD06040) else c(0xA03020)
            else -> tile(MINE, '.' to c(0xC0C0C0), 'w' to Color.WHITE, 'd' to c(0x808080), 'k' to Color.BLACK, 'r' to RED)
        }
    }

    private fun scene(k: Canvas, w: Int, h: Int, frame: Int) {
        val p = Paint()
        fun box(l: Int, t: Int, r: Int, b: Int, colour: Int) { p.color = colour; k.drawRect(l.toFloat(), t.toFloat(), r.toFloat(), b.toFloat(), p) }
        fun dot(x: Int, y: Int, colour: Int) = box(x, y, x + 1, y + 1, colour)
        fun ball(x: Int, y: Int, r: Int, colour: Int) { for (dy in -r..r) for (dx in -r..r) if (dx * dx + dy * dy <= r * r + r / 2) dot(x + dx, y + dy, colour) }
        fun spike(x: Int, y: Int, tall: Int, wide: Int, colour: Int) { for (n in 0 until tall) box(x - n * wide / tall, y + n, x + n * wide / tall + 1, y + n + 1, colour) }
        val m = w / 2
        when (back) {
            Back.LIGHTHOUSE -> {
                box(0, 0, w, h, c(0x000050))
                for (n in 0 until 16) dot(n * n * 7919 % 1009 % w, n * n * 104729 % 1013 % (h / 2), if ((n + frame) % 4 == 0) c(0x8080C0) else Color.WHITE)
                val lamp = h * 3 / 10
                // The beam swings from side to side.
                val way = intArrayOf(-1, 0, 1, 0)[frame % 4]
                if (way != 0) for (d in 3..m) box(m + if (way < 0) -d else d, lamp - d / 4, m + (if (way < 0) -d else d) + 1, lamp + d / 4 + 1, c(0xFFF080))
                val sea = h * 4 / 5
                box(0, sea, w, h, c(0x005080))
                for (y in sea + 2 until h step 4) for (x in (y + frame * 2) % 8 until w step 8) box(x, y, x + 4, y + 1, c(0x40A0D0))
                for (y in lamp + 3 until sea + 2) { val r = 3 + (y - lamp) * 4 / (sea - lamp); box(m - r, y, m + r + 1, y + 1, if ((y - lamp) / 6 % 2 == 0) Color.WHITE else c(0xD02020)) }
                box(m - 4, lamp + 2, m + 5, lamp + 3, Color.BLACK)
                box(m - 2, lamp - 2, m + 3, lamp + 2, if (way == 0) c(0xFFFFC0) else c(0xFFE040))
                spike(m, lamp - 6, 4, 4, c(0xD02020))
                for (x in 0 until w) { val d = abs(x - m); if (d < w / 3) box(x, sea + 1 + d * d / (w / 2), x + 1, sea + 10 - d * d / (w * 2), if ((x * 7 + d) % 5 == 0) c(0x707070) else c(0x505050)) }
            }
            Back.ROCKET -> {
                box(0, 0, w, h, Color.BLACK)
                for (n in 0 until 30) dot(n * n * 7919 % 1009 % w, (n * n * 104729 % 1013 + frame * (1 + n % 3) * 2) % h, if (n % 3 == 0) c(0xFFFF80) else if (n % 3 == 1) Color.WHITE else c(0x80A0FF))
                ball(w - 8, 12, 5, c(0xE0A040)); for (x in w - 17..w) if (abs(x - (w - 8)) > 5) dot(x, 12 + (x - w + 8) / 4, c(0xFFE0A0))
                val top = h / 4; val low = h * 3 / 5
                spike(m, top, 10, 5, c(0xD02020))
                box(m - 5, top + 10, m + 6, low, c(0xD8D8D8)); box(m + 3, top + 10, m + 6, low, c(0x909090))
                ball(m, top + 16, 3, c(0x404040)); ball(m, top + 16, 2, c(0x60C0FF))
                for (n in 0..7) { box(m - 6 - n / 2 - 1, low - 8 + n, m - 5, low - 7 + n, c(0xD02020)); box(m + 6, low - 8 + n, m + 8 + n / 2, low - 7 + n, c(0xA01010)) }
                box(m - 3, low, m + 4, low + 2, c(0x606060))
                val fire = 8 + frame % 2 * 5
                for (n in 0 until fire) { val r = 3 - n * 4 / fire; if (r >= 0) box(m - r, low + 2 + n, m + r + 1, low + 3 + n, if (n < 4) c(0xFFFF80) else c(0xFF8020)) }
            }
            else -> {
                box(0, 0, w, h, c(0x0060B0)); box(0, 0, w, 3, c(0xA0E0FF))
                box(0, h - 7, w, h, c(0xE0C880)); for (n in 0 until 12) dot((n * 17 + 3) % w, h - 1 - n % 6, c(0xA08040))
                for ((n, x) in listOf(5, 9, w - 7, w - 12).withIndex()) for (y in 0 until 16 + n * 5) box(x + intArrayOf(0, 1, 1, 0, -1, -1)[(y / 2 + frame + n) % 6], h - 7 - y, x + 2 + intArrayOf(0, 1, 1, 0, -1, -1)[(y / 2 + frame + n) % 6], h - 6 - y, if (n % 2 == 0) c(0x20A040) else c(0x108030))
                fun fish(x: Int, y: Int, body: Int, stripe: Int) {
                    val tail = frame % 2
                    for (dx in -6..6) { val r = (4 * (1 - dx * dx / 42.0)).toInt(); box(x + dx, y - r, x + dx + 1, y + r + 1, if (dx == -1 || dx == 0) stripe else body) }
                    for (n in 0..3) box(x + 6 + n, y - n - 1 + tail, x + 7 + n, y + n + tail, body)
                    box(x - 4, y - 1, x - 3, y, Color.BLACK)
                }
                fish(m - 6 - frame % 4, h / 4, c(0xFF9020), Color.WHITE)
                fish(m + 4 - frame % 4, h / 2, c(0xFFE030), c(0x202020))
                fish(m - 3 + frame % 4, h * 7 / 10, c(0xE04080), c(0xFFC0D0))
                for (n in 0..3) ball(m + 12 + n % 2, (h - 14 - n * 14 - frame * 3 + h) % h, 1, c(0xC0F0FF))
            }
        }
    }

    companion object {
        const val FRAMES = 4

        private val PLACES: List<List<Pair<Float, Float>>> = run {
            val t = 1 / 3f
            fun both(y: Float) = listOf(-1f to y, 1f to y)
            val mid = listOf(0f to 0f)
            val four = both(-1f) + both(1f)
            listOf(
                listOf(0f to -1f, 0f to 1f), listOf(0f to -1f, 0f to 0f, 0f to 1f), four, four + mid, four + both(0f),
                four + both(0f) + listOf(0f to -.5f), four + both(0f) + listOf(0f to -.5f, 0f to .5f),
                four + both(-t) + both(t) + mid, four + both(-t) + both(t) + listOf(0f to -2 * t, 0f to 2 * t),
            )
        }

        private val LEAF = """
            .......v........
            ...gg..v..gg....
            ..glgg.v.gglg...
            ..gglggvgglgg...
            ...gglgvglgg....
            ....gggvggg.....
            .......v........
            .......vv.......
            ........v.......
            v.......v......v
            gg......v.....gg
            lgg.....v....ggl
            glgg....v...gglg
            gglg...vv...glgg
            .ggg...v....ggg.
            .......v........
        """.trimIndent().lines()
        private val ROSE = """
            ................
            .....rrrr.......
            ....rpprrr......
            ...rprrpprr.....
            ...rprryrpr.....
            ...rrpyyrpr.....
            ...rrrppprr.....
            ....rrrrrr......
            ..gg.rrrr.gg....
            ..ggg.gg.ggg....
            ...ggggggg......
            .....ggg........
            .........pp.....
            ........prrp....
            ........prrp....
            .........pp.....
        """.trimIndent().lines()
        private val MINE = """
            wwwwwwwwwwwwwwwd
            wwwwwwwwwwwwwwdd
            ww.....k......dd
            ww.....k......dd
            ww..k.kkk.k...dd
            ww...kkkkk....dd
            ww..kkwkkkk...dd
            ww.kkwwkkkkk..dd
            wwkkkkkkkkkkk.dd
            ww.kkkkkkkkk..dd
            ww..kkkkkkk...dd
            ww...kkkkk....dd
            ww..k.kkk.k...dd
            ww.....k......dd
            wddddddddddddddd
            dddddddddddddddd
        """.trimIndent().lines()
    }
}
