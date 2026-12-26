package io.github.ejl191.mines

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** A yellow strip that tells someone new to a game what is going on and what to do next. */
@SuppressLint("ViewConstructor", "AppCompatCustomView")
class TipStrip(private val k: Kit) : TextView(k.context) {
    /** What it says, or null for no strip. */
    var tip: String? = null
        set(v) {
            if (v == field) return
            val same = (v == null) == (field == null)
            field = v
            text = Sign.of(v ?: "")
            if (!same) requestLayout()
        }
    init {
        includeFontPadding = false; setTextColor(Color.BLACK)
        gravity = Gravity.CENTER; setBackgroundColor(0xFFFFFFD8.toInt()); setPadding(k.dp(10), k.dp(3), k.dp(10), k.dp(3))
        setAutoSizeTextTypeUniformWithConfiguration(9, 15, 1, TypedValue.COMPLEX_UNIT_DIP)
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
    }
    /** How much of a table of this size it takes: less on a low screen, and nothing on the lowest, where the cards need all of it. */
    fun room(w: Int, h: Int) = if (tip == null || h < k.dp(230)) 0 else k.dp(if (h <= w) 36 else if (h < k.dp(420)) 52 else 60)
}

/** How to play a game, a page at a time, for someone who has never played it. Pages are [page] wide. */
abstract class Lessons(protected val k: Kit, protected val page: Int, back: Back) {
    class Page(val title: String, val parts: () -> List<View>)
    abstract val pages: List<Page>

    protected val art = CardArt(minOf(k.dp(54), (page - k.dp(40)) / 4), false, back, true)

    protected fun say(s: String) = k.text("", 15.5f, scaled = true, bold = false).apply { text = Sign.of(s); setPadding(0, 0, 0, k.dp(11)); setLineSpacing(0f, 1.08f) }
    /** What something is, and what it means. */
    protected fun list(vararg lines: Pair<String, String>, wide: Int = 78) = k.column().apply {
        for ((what, does) in lines) addView(k.row().apply {
            isBaselineAligned = true
            addView(k.text("", 15.5f, scaled = true).apply { text = Sign.of(what); setPadding(0, 0, k.dp(8), 0) }, k.dp(wide), WRAP)
            addView(k.text("", 15.5f, scaled = true, bold = false).apply { text = Sign.of(does); setPadding(0, 0, 0, k.dp(8)) }, LinearLayout.LayoutParams(0, WRAP, 1f))
        }, MATCH, WRAP)
        setPadding(0, 0, 0, k.dp(4))
    }
    protected fun cards(s: String) = s.split(' ').map { c -> Card(Suit.entries.first { it.name[0] == c.last() }, "A23456789TJQK".indexOf(c[0]) + 1).faceUp }

    /** Cards on a piece of the table, with words above and below each. The words under card [bright] stand out. */
    protected fun shown(all: List<Card>, above: List<String>, below: List<String>, bright: Int, spoken: String): View = k.row().apply {
        setBackgroundColor(Stage.GREEN); gravity = Gravity.CENTER; setPadding(0, k.dp(8), 0, k.dp(8))
        contentDescription = spoken
        all.forEachIndexed { n, c -> addView(k.column(
            label(above[n]).apply { setPadding(0, 0, 0, k.dp(3)) }, k.picture(art.of(c)), label(below[n], n == bright).apply { setPadding(0, k.dp(3), 0, 0) },
        ).apply { gravity = Gravity.CENTER; setPadding(k.dp(3), 0, k.dp(3), 0) }, WRAP, WRAP) }
    }
    protected fun label(s: String, bright: Boolean = false, size: Float = 13f) = k.text(s.ifEmpty { " " }, size).apply { setTextColor(if (bright) 0xFFFFFF00.toInt() else Color.WHITE); gravity = Gravity.CENTER }

    /** Cards lying over each other, as they are held. */
    protected fun fan(all: List<Card>, wide: Int = page, step: Float = (wide - k.dp(12) - art.w) / (all.size - 1f)): View {
        val b = Bitmap.createBitmap(wide, art.h + k.dp(16), Bitmap.Config.ARGB_8888)
        val left = (wide - art.w - step * (all.size - 1)) / 2
        Canvas(b).apply { drawColor(Stage.GREEN); all.forEachIndexed { n, c -> drawBitmap(art.of(c), Math.round(left + n * step).toFloat(), k.dp(8).toFloat(), null) } }
        return k.picture(b).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES; contentDescription = all.joinToString(", ") { it.spoken } }
    }
    protected fun gap() = View(k.context).apply { minimumHeight = k.dp(11) }
}
