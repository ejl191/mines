package io.github.ejl191.mines

import android.content.SharedPreferences
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import kotlin.math.min

/** What the card games share: how the cards look. */
abstract class CardActivity(name: Int, key: String, private val bigFirst: Boolean) : TableActivity(name, key) {
    private lateinit var shared: SharedPreferences
    protected lateinit var look: Look
    internal abstract val table: Stage

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        shared = getSharedPreferences("cards", MODE_PRIVATE)
        look = Look(Back.entries.find { it.name == shared.getString("back", null) } ?: Back.BLUE, p.getBoolean("big", bigFirst))
    }

    protected val bigPrint = Item("Large print cards", { look.big }) {
        look.big = !look.big
        put { putBoolean("big", look.big) }
        table.restyle()
    }

    /** Choose the picture on the back of the cards. */
    protected fun showDeck() {
        var chosen = look.back
        val art = Back.entries.associateWith { CardArt(k.dp(52), false, it).back() }
        val boxes = mutableMapOf<Back, View>()
        fun ring() = boxes.forEach { (b, v) -> v.isSelected = b == chosen; v.setBackgroundColor(if (b == chosen) k.pal.title else Color.TRANSPARENT) }
        val grid = k.column().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            for (some in Back.entries.chunked(4)) addView(k.row().apply {
                for (b in some) addView(k.picture(art.getValue(b)).apply {
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                    contentDescription = b.label
                    setPadding(k.dp(4), k.dp(4), k.dp(4), k.dp(4))
                    setOnClickListener { chosen = b; ring() }
                    boxes[b] = this
                }, LinearLayout.LayoutParams(WRAP, WRAP).apply { setMargins(k.dp(2), k.dp(2), k.dp(2), k.dp(2)) })
            }, WRAP, WRAP)
        }
        ring()
        show("Select card back", grid, ok {
            look.back = chosen
            shared.edit().putString("back", chosen.name).apply()
            table.restyle()
        }, cancel())
    }

    /** A game from the very beginning, a page at a time, from where the person left off. [make] is told how wide the pages are. */
    protected fun showLessons(make: (Int, Back) -> Lessons) {
        val screen = resources.displayMetrics
        val pages = make(min(k.dp(360), screen.widthPixels - k.dp(24)) - k.dp(46), look.back).pages
        val body = k.column().apply { minimumHeight = min(k.dp(430), screen.heightPixels * 55 / 100) }
        val back = k.button("Back") {}; val next = k.button("Next") {}
        var at = 0
        fun turn(n: Int) {
            at = n
            body.removeAllViews()
            body.addView(k.row(k.text(pages[n].title, 18f, scaled = true), k.text("${n + 1} of ${pages.size}", 13f, scaled = true, bold = false).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }).apply {
                getChildAt(0).layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f); setPadding(0, 0, 0, k.dp(11))
            }, MATCH, WRAP)
            for (v in pages[n].parts()) body.addView(v, MATCH, WRAP)
            back.text = if (n == 0) "Close" else "Back"
            next.text = if (n == pages.lastIndex) "Play" else "Next"
            put { putInt("page", n) }
            (body.parent?.parent as? ScrollView)?.scrollTo(0, 0)
        }
        turn(p.getInt("page", 0).coerceIn(pages.indices))
        show("How to play", body, back to { if (at > 0) { turn(at - 1); false } else true }, next to { if (at < pages.lastIndex) { turn(at + 1); false } else { put { putInt("page", 0) }; true } })
    }
}
