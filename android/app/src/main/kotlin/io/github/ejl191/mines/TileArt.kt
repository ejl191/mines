package io.github.ejl191.mines

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Mahjong tiles, [w] by [h] with an edge [deep] showing at the right and below.
 * [large] has one big number and a small mark instead of the traditional pictures.
 */
class TileArt(private val w: Int, private val h: Int, private val deep: Int, private val large: Boolean) {
    private val made = arrayOfNulls<Bitmap>(Tiles.KINDS)
    fun of(t: Int) = made[t] ?: Bitmap.createBitmap(w + deep, h + deep, Bitmap.Config.ARGB_8888).also { Canvas(it).draw(t); made[t] = it }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = max(1f, w / 45f)

    private fun Canvas.draw(t: Int) {
        val fw = w.toFloat(); val fh = h.toFloat(); val d = deep.toFloat()
        // Bone in front and green behind, with a dark line round it all.
        fun slab(by: Float, colour: Int) {
            val path = Path().apply { moveTo(fw, 0f); lineTo(fw + by, by); lineTo(fw + by, fh + by); lineTo(by, fh + by); lineTo(0f, fh); lineTo(fw, fh); close() }
            p.style = Paint.Style.FILL; p.color = colour; drawPath(path, p)
        }
        slab(d, 0xFF103818.toInt()); slab(d - line, 0xFF2E8B4A.toInt()); slab(d * .55f, 0xFFCFC596.toInt())
        p.color = 0xFF484030.toInt(); drawRect(0f, 0f, fw, fh, p)
        p.color = 0xFFFFFBE8.toInt(); drawRect(line, line, fw - line, fh - line, p)
        val m = w * .09f
        val face = RectF(m, m, fw - m, fh - m)
        when {
            t >= Tiles.SEASONS -> { season(t - Tiles.SEASONS, face); corner(t - Tiles.SEASONS + 1, RED) }
            t >= Tiles.FLOWERS -> { flower(t - Tiles.FLOWERS, face); corner(t - Tiles.FLOWERS + 1, BLUE) }
            t >= Tiles.DRAGONS -> dragon(t - Tiles.DRAGONS, face)
            t >= Tiles.WINDS -> text("ESWN"[t - Tiles.WINDS].toString(), face, Color.BLACK)
            large -> {
                val n = t % 9 + 1
                val top = RectF(face.left, face.top, face.right, face.top + face.height() * .66f)
                text("$n", top, listOf(RED, GREEN, BLUE)[t / 9])
                val low = RectF(face.left, face.top + face.height() * .7f, face.right, face.bottom)
                when (t / 9) { 0 -> seal(low); 1 -> for (x in -1..1) stick(low.centerX() + x * low.width() * .26f, low.centerY(), low.height(), if (x == 0) RED else GREEN); else -> ring(low.centerX(), low.centerY(), low.height() / 2, BLUE) }
            }
            t < 9 -> { text("${t + 1}", RectF(face.left, face.top, face.right, face.centerY()), BLUE); seal(RectF(face.left, face.centerY() + m / 2, face.right, face.bottom)) }
            t < 18 -> rows(BAMBOO[t - 9], face) { x, y, cw, ch, n -> stick(x, y, min(ch * .92f, cw * 1.9f), if (n == 0) RED else GREEN) }
            else -> circles(t - 17, face)
        }
    }

    /** As big as the box allows. */
    private fun Canvas.text(s: String, box: RectF, colour: Int, face: Typeface = Typeface.DEFAULT_BOLD) {
        p.style = Paint.Style.FILL; p.color = colour; p.typeface = face; p.textAlign = Paint.Align.CENTER
        p.textSize = min(box.height() / .74f, box.width() * 1.35f)
        drawText(s, box.centerX(), box.centerY() + p.textSize * .36f, p)
    }
    private fun Canvas.corner(n: Int, colour: Int) {
        p.style = Paint.Style.FILL; p.color = colour; p.typeface = Typeface.DEFAULT_BOLD; p.textAlign = Paint.Align.LEFT; p.textSize = w * .34f
        drawText("$n", w * .1f, w * .36f, p)
    }
    /** The word for ten thousand, or a red seal where the phone has no letters for it. */
    private fun Canvas.seal(b: RectF) {
        p.typeface = Typeface.DEFAULT_BOLD
        if (p.hasGlyph(WAN)) { p.textSize = min(b.height() * 1.05f, b.width()); p.color = RED; p.textAlign = Paint.Align.CENTER; p.style = Paint.Style.FILL; drawText(WAN, b.centerX(), b.centerY() + p.textSize * .37f, p); return }
        val r = min(b.width(), b.height()) / 2
        p.style = Paint.Style.FILL; p.color = RED; drawRect(b.centerX() - r, b.centerY() - r, b.centerX() + r, b.centerY() + r, p)
        p.color = 0xFFFFFBE8.toInt()
        for (n in -1..1) drawRect(b.centerX() - r * .65f, b.centerY() + r * (n * .5f - .1f), b.centerX() + r * .65f, b.centerY() + r * (n * .5f + .1f), p)
        drawRect(b.centerX() - r * .1f, b.centerY() - r * .75f, b.centerX() + r * .1f, b.centerY() + r * .75f, p)
    }
    private fun Canvas.stick(x: Float, y: Float, tall: Float, colour: Int) {
        val r = tall * .13f
        p.style = Paint.Style.FILL; p.color = colour
        drawRoundRect(x - r, y - tall / 2, x + r, y + tall / 2, r, r, p)
        for (n in -1..1) drawRoundRect(x - r * 1.6f, y + n * tall * .4f - tall * .07f, x + r * 1.6f, y + n * tall * .4f + tall * .07f, r, r, p)
        p.color = 0xFFFFFBE8.toInt(); for (n in 0..1) drawRect(x - r * .25f, y + (n - .75f) * tall * .4f, x + r * .25f, y + (n - .25f) * tall * .4f, p)
    }
    private fun Canvas.ring(x: Float, y: Float, r: Float, colour: Int) {
        p.style = Paint.Style.FILL; p.color = colour; drawCircle(x, y, r, p)
        p.color = 0xFFFFFBE8.toInt(); drawCircle(x, y, r * .62f, p)
        p.color = if (colour == RED) BLUE else RED; drawCircle(x, y, r * .3f, p)
    }
    private inline fun rows(counts: List<Int>, b: RectF, put: (Float, Float, Float, Float, Int) -> Unit) {
        val most = max(2, counts.max()); val cw = b.width() / most; val ch = b.height() / max(2, counts.size)
        val y0 = b.centerY() - ch * counts.size / 2
        for ((r, n) in counts.withIndex()) for (c in 0 until n) put(b.centerX() + (c - (n - 1) / 2f) * cw, y0 + (r + .5f) * ch, cw, ch, if (n == 1) 0 else 1)
    }
    private fun Canvas.circles(n: Int, b: RectF) {
        if (n == 1) { ring(b.centerX(), b.centerY(), b.width() * .46f, GREEN); return }
        val slant = { from: Float, to: Float, r: Float -> for (i in -1..1) ring(b.centerX() + i * b.width() * .32f, (b.top + b.height() * (from + (to - from) * (i + 1) / 2)), r, listOf(BLUE, RED, GREEN)[i + 1]) }
        when (n) {
            3 -> slant(.18f, .82f, b.width() * .19f)
            7 -> { slant(.1f, .34f, b.width() * .15f); rows(listOf(2, 2), RectF(b.left, b.top + b.height() * .46f, b.right, b.bottom)) { x, y, cw, ch, _ -> ring(x, y, min(cw, ch) * .44f, RED) } }
            else -> { val all = CIRCLES.getValue(n); var i = 0; rows(all, b) { x, y, cw, ch, _ -> ring(x, y, min(cw, ch) * .45f, if (all.size == 1 || i < all.sum() / 2) BLUE else if (n == 5 && i == 2) RED else GREEN); i++ } }
        }
    }
    private fun Canvas.dragon(n: Int, b: RectF) {
        if (n == 2) {
            // The white dragon is an empty frame.
            for ((i, colour) in listOf(BLUE, 0xFFFFFBE8.toInt(), BLUE, 0xFFFFFBE8.toInt()).withIndex()) { val d = w * (.05f + .07f * i); p.style = Paint.Style.FILL; p.color = colour; drawRect(b.left + d, b.top + d, b.right - d, b.bottom - d, p) }
            return
        }
        val s = b.width() / DRAGON[0].length
        val y = b.centerY() - s * DRAGON.size / 2
        p.style = Paint.Style.FILL; p.color = if (n == 0) RED else GREEN; p.isAntiAlias = false
        for ((r, row) in DRAGON.withIndex()) for ((c, ch) in row.withIndex()) if (ch == 'X') drawRect(b.left + c * s, y + r * s, b.left + (c + 1) * s, y + (r + 1) * s, p)
        p.isAntiAlias = true
    }
    private fun Canvas.flower(n: Int, b: RectF) {
        val x = b.centerX(); val y = b.top + b.height() * .5f; val r = b.width() * .23f
        p.strokeWidth = w * .07f; p.color = GREEN; p.style = Paint.Style.STROKE; drawLine(x, y, x, b.bottom, p)
        p.style = Paint.Style.FILL; drawOval(x, b.bottom - r * 1.2f, x + r * 1.7f, b.bottom - r * .4f, p)
        p.color = listOf(0xFFE84090.toInt(), 0xFF9040D0.toInt(), 0xFFF08000.toInt(), 0xFFE02020.toInt())[n]
        for (i in 0..4) { val a = i * 2 * PI / 5 - PI / 2; drawCircle(x + (cos(a) * r).toFloat(), y + (sin(a) * r).toFloat(), r * .72f, p) }
        p.color = 0xFFFFE040.toInt(); drawCircle(x, y, r * .55f, p)
    }
    /** Spring, summer, autumn and winter: a shoot, the sun, a leaf and a snowflake. */
    private fun Canvas.season(n: Int, b: RectF) {
        val x = b.centerX(); val y = b.top + b.height() * .57f; val r = b.width() * .42f
        p.strokeCap = Paint.Cap.ROUND
        when (n) {
            0 -> {
                p.color = GREEN; p.strokeWidth = w * .08f; p.style = Paint.Style.STROKE; drawLine(x, y + r, x, y - r * .1f, p)
                p.style = Paint.Style.FILL
                drawPath(Path().apply { moveTo(x, y); quadTo(x - r, y, x - r, y - r * .9f); quadTo(x, y - r * .9f, x, y); moveTo(x, y + r * .3f); quadTo(x + r, y + r * .3f, x + r, y - r * .6f); quadTo(x, y - r * .6f, x, y + r * .3f) }, p)
            }
            1 -> {
                p.color = 0xFFF0A000.toInt(); p.strokeWidth = w * .07f; p.style = Paint.Style.STROKE
                for (i in 0..7) { val a = i * PI / 4; drawLine(x + (cos(a) * r * .7f).toFloat(), y + (sin(a) * r * .7f).toFloat(), x + (cos(a) * r).toFloat(), y + (sin(a) * r).toFloat(), p) }
                p.style = Paint.Style.FILL; drawCircle(x, y, r * .5f, p)
            }
            2 -> {
                p.style = Paint.Style.FILL; p.color = 0xFFC05010.toInt()
                drawPath(Path().apply { moveTo(x, y - r * 1.1f); quadTo(x + r * 1.3f, y, x, y + r * .8f); quadTo(x - r * 1.3f, y, x, y - r * 1.1f) }, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = w * .045f; p.color = 0xFFFFE0A0.toInt(); drawLine(x, y - r * .6f, x, y + r * .6f, p)
                p.color = 0xFFC05010.toInt(); drawLine(x, y + r * .7f, x, y + r * 1.1f, p)
            }
            else -> {
                p.style = Paint.Style.STROKE; p.strokeWidth = w * .07f; p.color = 0xFF3090E0.toInt()
                for (i in 0..5) {
                    val a = i * PI / 3 + PI / 6; val cx = cos(a).toFloat(); val cy = sin(a).toFloat()
                    drawLine(x, y, x + cx * r, y + cy * r, p)
                    for (t in listOf(-.6, .6)) drawLine(x + cx * r * .55f, y + cy * r * .55f, x + cx * r * .55f + (cos(a + t) * r * .35f).toFloat(), y + cy * r * .55f + (sin(a + t) * r * .35f).toFloat(), p)
                }
            }
        }
        p.strokeCap = Paint.Cap.BUTT
    }

    companion object {
        private const val WAN = "\u842C"
        private const val RED = 0xFFC81818.toInt()
        private const val GREEN = 0xFF107830.toInt()
        private const val BLUE = 0xFF1838B0.toInt()
        private val BAMBOO = listOf(listOf(1), listOf(1, 1), listOf(1, 2), listOf(2, 2), listOf(2, 1, 2), listOf(3, 3), listOf(1, 3, 3), listOf(4, 4), listOf(3, 3, 3))
        private val CIRCLES = mapOf(2 to listOf(1, 1), 4 to listOf(2, 2), 5 to listOf(2, 1, 2), 6 to listOf(2, 2, 2), 8 to listOf(2, 2, 2, 2), 9 to listOf(3, 3, 3))
        /** A dragon's head, looking left. */
        val DRAGON = """
            ........X.....X.
            ....X..XX...XX..
            ....XXXX..XXX...
            ...XXXXXXXXX....
            ..XXXXXXXXXXX...
            .XXX..XXXXXXXXX.
            XXXX..XXXXXXX...
            XXXXXXXXXXXXXX..
            X.XXXXXXXXXXXXXX
            XXXXXXXXXXXXXX..
            ..X.X.XXXXXXXXX.
            ........XXXXXX..
            .X.X..XXXXXXXXXX
            XXXXXXXXXXXXXX..
            .XXXXXXXXXXXXXX.
            .X..XXXXXXXXXX..
            X.....XXXXXXXXX.
        """.trimIndent().lines()
    }
}
