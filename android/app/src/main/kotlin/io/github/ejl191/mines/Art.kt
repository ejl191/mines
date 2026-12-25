package io.github.ejl191.mines

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

private const val BLACK = Color.BLACK
private const val WHITE = Color.WHITE
private fun rgb(v: Int) = v or 0xFF000000.toInt()

/** Colours for the whole screen: the 16-colour original, or black and white. */
class Palette(
    val mono: Boolean, val face: Int, val dark: Int, val title: Int, val desk: Int, val boom: Int,
    val ink: Map<Char, Int>, val digits: List<Int>, val ledBack: Int, val ledOn: Int, val ledOff: Int,
) {
    companion object {
        val COLOR = Palette(
            false, rgb(0xC0C0C0), rgb(0x808080), rgb(0x000080), rgb(0x008080), rgb(0xFF0000),
            mapOf('K' to BLACK, 'W' to WHITE, 'R' to rgb(0xFF0000), 'Y' to rgb(0xFFFF00),
                'S' to rgb(0xC0C0C0), 'N' to rgb(0x808000), 'D' to rgb(0x808080)),
            listOf(0, 0x0000FF, 0x008000, 0xFF0000, 0x000080, 0x800000, 0x008080, 0x000000, 0x808080).map(::rgb),
            BLACK, rgb(0xFF0000), rgb(0x400000),
        )
        val MONO = Palette(
            true, WHITE, BLACK, BLACK, WHITE, BLACK,
            mapOf('K' to BLACK, 'W' to WHITE, 'R' to BLACK, 'Y' to WHITE, 'S' to WHITE, 'N' to BLACK, 'D' to BLACK),
            List(9) { BLACK }, WHITE, BLACK, WHITE,
        )
    }
}

enum class Mood { SMILE, OOH, DEAD, COOL }
enum class Picture { FLAG, QUESTION, SHOVEL }

/** Pixel art, drawn from text bitmaps at whatever size is asked for. */
object Art {
    // 8 x 10 glyphs, set in the 16 x 16 square at (4, 3). The first is "?".
    private val GLYPHS = listOf(
        "..XXXX.. .XX..XX. .XX..XX. .....XX. ....XX.. ...XX... ...XX... ........ ...XX... ...XX...",
        "...XX... ..XXX... .XXXX... ...XX... ...XX... ...XX... ...XX... ...XX... .XXXXXX. .XXXXXX.",
        ".XXXXXX. XXXXXXXX XX....XX .....XXX ...XXXX. .XXXX... XXX..... XX...... XXXXXXXX XXXXXXXX",
        "XXXXXXX. XXXXXXXX ......XX ......XX ..XXXXX. ..XXXXX. ......XX ......XX XXXXXXXX XXXXXXX.",
        "...XXXX. ..XXXXX. ..XX.XX. .XXX.XX. .XX..XX. XXXXXXXX XXXXXXXX .....XX. .....XX. .....XX.",
        "XXXXXXXX XXXXXXXX XX...... XX...... XXXXXXX. XXXXXXXX ......XX ......XX XXXXXXXX XXXXXXX.",
        ".XXXXXX. XXXXXXX. XX...... XX...... XXXXXXX. XXXXXXXX XX....XX XX....XX XXXXXXXX .XXXXXX.",
        "XXXXXXXX XXXXXXXX ......XX ......XX .....XX. .....XX. ....XX.. ....XX.. ...XX... ...XX...",
        ".XXXXXX. XXXXXXXX XX....XX XX....XX .XXXXXX. .XXXXXX. XX....XX XX....XX XXXXXXXX .XXXXXX.",
    ).map { it.split(" ") }

    private val FLAG = """
        ................
        ................
        ................
        .......RR.......
        .....RRRR.......
        ....RRRRR.......
        .....RRRR.......
        .......RR.......
        ........K.......
        ........K.......
        ......KKKK......
        ....KKKKKKKK....
        ....KKKKKKKK....
    """.trimIndent().lines()
    private val MINE = """
        ................
        ................
        ........K.......
        ........K.......
        ....K.KKKKK.K...
        .....KKKKKKK....
        ....KKWWKKKKK...
        ....KKWWKKKKK...
        ..KKKKKKKKKKKKK.
        ....KKKKKKKKK...
        ....KKKKKKKKK...
        .....KKKKKKK....
        ....K.KKKKK.K...
        ........K.......
        ........K.......
    """.trimIndent().lines()
    private val SHOVEL = """
        .....NNNNNN.....
        .....N....N.....
        .....NNNNNN.....
        .......NN.......
        .......NN.......
        .......NN.......
        .......NN.......
        ...KKKKNNKKKK...
        ...KWSSSSSSDK...
        ...KWSSSSSSDK...
        ...KWSSSSSSDK...
        ...KWSSSSSSDK...
        ....KWSSSSDK....
        .....KWSSDK.....
        ......KKKK......
    """.trimIndent().lines()

    // Faces share a 17 x 17 disc; each mood adds its own eyes and mouth.
    private val DISC = run {
        fun inside(x: Int, y: Int) = hypot(x - 8.0, y - 8.0) <= 8.3
        List(17) { y ->
            String(CharArray(17) { x ->
                when {
                    !inside(x, y) -> '.'
                    !inside(x + 1, y) || !inside(x - 1, y) || !inside(x, y + 1) || !inside(x, y - 1) -> 'K'
                    else -> 'Y'
                }
            })
        }
    }
    private fun run(y: Int, a: Int, b: Int) = (a..b).map { it to y }
    private fun cross(x: Int) = listOf(x to 4, x + 2 to 4, x + 1 to 5, x to 6, x + 2 to 6)
    private val EYES = run(5, 5, 6) + run(6, 5, 6) + run(5, 10, 11) + run(6, 10, 11)
    private val GRIN = listOf(5 to 11, 11 to 11) + run(12, 6, 10)
    private val FACES = mapOf(
        Mood.SMILE to EYES + GRIN + listOf(4 to 10, 12 to 10),
        Mood.OOH to EYES + run(9, 7, 9) + run(13, 7, 9) + (10..12).flatMap { listOf(6 to it, 10 to it) },
        Mood.DEAD to cross(4) + cross(10) + run(10, 6, 10) + listOf(5 to 11, 11 to 11, 4 to 12, 12 to 12),
        Mood.COOL to run(5, 2, 14) + run(6, 4, 7) + run(6, 9, 12) + run(7, 4, 7) + run(7, 9, 12) +
            run(8, 5, 6) + run(8, 10, 11) + listOf(2 to 6, 14 to 6) + GRIN,
    ).mapValues { (_, dots) ->
        DISC.mapIndexed { y, row -> String(CharArray(17) { x -> if (x to y in dots) 'K' else row[x] }) }
    }

    /** Paint a bitmap that is [n] squares across into [size] pixels. */
    private fun Canvas.art(rows: List<String>, size: Int, n: Int = 16, ox: Int = 0, oy: Int = 0, ink: (Char) -> Int?) {
        val p = Paint()
        fun at(k: Int) = (k * size / n.toFloat()).roundToInt().toFloat()
        rows.forEachIndexed { y, row ->
            var x = 0
            while (x < row.length) {
                var e = x + 1
                while (e < row.length && row[e] == row[x]) e++
                ink(row[x])?.let {
                    p.color = it
                    drawRect(at(ox + x), at(oy + y), at(ox + e), at(oy + y + 1), p)
                }
                x = e
            }
        }
    }

    private fun Canvas.glyph(n: Int, colour: Int, size: Int) = art(GLYPHS[n], size, 16, 4, 3) { if (it == 'X') colour else null }

    /** Light top left, dark bottom right, mitred at the corners. */
    fun bevel(c: Canvas, l: Float, t: Float, r: Float, b: Float, edge: Float, light: Int, dark: Int) {
        val p = Paint().apply { color = light }
        c.drawRect(l, t, r, b, p)
        p.color = dark
        c.drawPath(Path().apply {
            moveTo(r, t); lineTo(r, b); lineTo(l, b)
            lineTo(l + edge, b - edge); lineTo(r - edge, b - edge); lineTo(r - edge, t + edge)
            close()
        }, p)
    }

    enum class Tile { UP, FLAG, QUESTION, QUESTION_DOWN, MINE, BOOM, WRONG, N0, N1, N2, N3, N4, N5, N6, N7, N8 }
    fun numberTile(n: Int) = Tile.entries[Tile.N0.ordinal + n]

    /** One square of the field, [size] pixels across. */
    fun tile(t: Tile, size: Int, pal: Palette): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val s = size.toFloat()
        val p = Paint()
        if (t == Tile.UP || t == Tile.FLAG || t == Tile.QUESTION) {
            val b = max(1, (s / 8).roundToInt()).toFloat()
            bevel(c, 0f, 0f, s, s, b, WHITE, pal.dark)
            p.color = pal.face
            c.drawRect(b, b, s - b, s - b, p)
            if (pal.mono) {
                // One-bit screens get grey by dithering; leave a clear plate for a mark.
                c.art(List(14) { y ->
                    String(CharArray(14) { x ->
                        val plate = t != Tile.UP && x in 3..12 && y in 2..13
                        if ((x + y) % 2 == 0 && !plate) 'K' else '.'
                    })
                }, size) { if (it == 'K') BLACK else null }
            }
        } else {
            val line = max(1, (s / 16).roundToInt()).toFloat()
            c.drawColor(pal.dark)
            p.color = if (t == Tile.BOOM) pal.boom else pal.face
            c.drawRect(line, line, s, s, p)
        }
        when (t) {
            Tile.UP, Tile.N0 -> Unit
            Tile.FLAG -> c.art(FLAG, size) { pal.ink[it] }
            Tile.QUESTION, Tile.QUESTION_DOWN -> c.glyph(0, BLACK, size)
            Tile.MINE -> c.art(MINE, size) { pal.ink[it] }
            Tile.BOOM -> c.art(MINE, size) { ch ->
                pal.ink[ch]?.let { if (!pal.mono) it else if (ch == 'K') WHITE else BLACK }
            }
            Tile.WRONG -> {
                c.art(MINE, size) { pal.ink[it] }
                fun cross(colour: Int, width: Float) {
                    p.color = colour; p.strokeWidth = width; p.isAntiAlias = true
                    c.drawLine(s * .17f, s * .17f, s * .88f, s * .88f, p)
                    c.drawLine(s * .88f, s * .17f, s * .17f, s * .88f, p)
                }
                if (pal.mono) cross(WHITE, s / 8)
                cross(if (pal.mono) BLACK else pal.boom, if (pal.mono) s / 20 else s / 9)
            }
            else -> {
                val n = t.ordinal - Tile.N0.ordinal
                c.glyph(n, pal.digits[n], size)
            }
        }
        return bmp
    }

    fun face(mood: Mood, size: Int, pal: Palette) = blank(size) { art(FACES.getValue(mood), size, 17) { pal.ink[it] } }

    fun picture(p: Picture, size: Int, pal: Palette) = blank(size) {
        when (p) {
            // The flag sits small in its square, so crop in when it stands alone.
            Picture.FLAG -> art(FLAG, size, 12, -2, -2) { pal.ink[it] }
            Picture.QUESTION -> art(GLYPHS[0], size, 12, 2, 1) { if (it == 'X') BLACK else null }
            Picture.SHOVEL -> art(SHOVEL, size) { pal.ink[it] }
        }
    }

    private fun blank(size: Int, draw: Canvas.() -> Unit): Bitmap =
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { Canvas(it).draw() }

    /** The desktop's diamond pattern; repeat it in both directions. */
    fun wallpaper(unit: Int, pal: Palette): Bitmap = blank(16 * unit) {
        drawColor(pal.desk)
        val shade = if (pal.mono) rgb(0xD8D8D8) else rgb(0x006B6B)
        val spark = if (pal.mono) rgb(0xF0F0F0) else rgb(0x339999)
        art(List(16) { y ->
            String(CharArray(16) { x ->
                val d = (if (x < 8) 7 - x else x - 8) + (if (y < 8) 7 - y else y - 8)
                if (x in 7..8 && y in 7..8 || d == 14) 's' else if (d <= 7) 'd' else '.'
            })
        }, 16 * unit) { if (it == 'd') shade else if (it == 's') spark else null }
    }

    private val SEGMENTS = mapOf(
        'a' to floatArrayOf(2.2f, 1f, 10.8f, 1f, 8.4f, 3.4f, 4.6f, 3.4f),
        'd' to floatArrayOf(2.2f, 22f, 10.8f, 22f, 8.4f, 19.6f, 4.6f, 19.6f),
        'f' to floatArrayOf(1.4f, 1.8f, 3.8f, 4.2f, 3.8f, 9.5f, 1.4f, 10.9f),
        'b' to floatArrayOf(11.6f, 1.8f, 9.2f, 4.2f, 9.2f, 9.5f, 11.6f, 10.9f),
        'e' to floatArrayOf(1.4f, 12.1f, 3.8f, 13.5f, 3.8f, 18.8f, 1.4f, 21.2f),
        'c' to floatArrayOf(11.6f, 12.1f, 9.2f, 13.5f, 9.2f, 18.8f, 11.6f, 21.2f),
        'g' to floatArrayOf(2.2f, 11.5f, 4.3f, 10.3f, 8.7f, 10.3f, 10.8f, 11.5f, 8.7f, 12.7f, 4.3f, 12.7f),
    )
    private val LIT = mapOf(
        '0' to "abcdef", '1' to "bc", '2' to "abged", '3' to "abgcd", '4' to "fgbc",
        '5' to "afgcd", '6' to "afgedc", '7' to "abc", '8' to "abcdefg", '9' to "abcdfg", '-' to "g",
    )

    // Built by hand: format() would use the phone's own digits in some languages.
    fun ledText(v: Int) = if (v < 0) "-" + "${minOf(99, -v)}".padStart(2, '0') else "${minOf(999, v)}".padStart(3, '0')

    /** Three seven-segment digits, 39 x 23 units. */
    fun led(c: Canvas, value: Int, l: Float, t: Float, w: Float, h: Float, pal: Palette) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.ledBack }
        c.drawRect(l, t, l + w, t + h, p)
        val kx = w / 39
        val ky = h / 23
        ledText(value).forEachIndexed { i, ch ->
            for ((name, pts) in SEGMENTS) {
                p.color = if (name in LIT.getValue(ch)) pal.ledOn else pal.ledOff
                c.drawPath(Path().apply {
                    for (j in pts.indices step 2) {
                        val x = l + (pts[j] + i * 13) * kx
                        val y = t + pts[j + 1] * ky
                        if (j == 0) moveTo(x, y) else lineTo(x, y)
                    }
                    close()
                }, p)
            }
        }
    }
}

/** A Windows 3.1 button face, or a sunken panel. */
class Bevel(
    private val pal: Palette, private val edge: Float, private val line: Float,
    private val sunken: Boolean = false, private val fill: Int = pal.face,
) : Drawable() {
    private var pressed = false
    private val p = Paint()

    override fun draw(c: Canvas) {
        val b = bounds
        val l = b.left.toFloat(); val t = b.top.toFloat(); val r = b.right.toFloat(); val m = b.bottom.toFloat()
        val o = if (sunken) 0f else line
        if (!sunken) { p.color = BLACK; c.drawRect(l, t, r, m, p) }
        if (sunken || pressed) Art.bevel(c, l + o, t + o, r - o, m - o, edge, pal.dark, if (pressed) fill else if (pal.mono) BLACK else WHITE)
        else Art.bevel(c, l + o, t + o, r - o, m - o, edge, WHITE, pal.dark)
        p.color = fill
        c.drawRect(l + o + edge, t + o + edge, r - o - edge, m - o - edge, p)
    }

    override fun isStateful() = !sunken
    override fun onStateChange(state: IntArray): Boolean {
        val now = android.R.attr.state_pressed in state && android.R.attr.state_enabled in state
        if (now == pressed) return false
        pressed = now
        invalidateSelf()
        return true
    }
    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.OPAQUE
}
