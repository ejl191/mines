package io.github.ejl191.mines

import android.content.SharedPreferences
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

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
}
