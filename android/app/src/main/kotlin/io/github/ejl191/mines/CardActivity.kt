package io.github.ejl191.mines

import android.content.SharedPreferences
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** What the card games share: a green table, a bar below it, and how the cards look. */
abstract class CardActivity(private val name: Int, private val key: String, private val bigFirst: Boolean) : WindowActivity() {
    protected lateinit var p: SharedPreferences
    private lateinit var shared: SharedPreferences
    protected lateinit var look: Look
    internal abstract val table: Stage
    protected lateinit var foot: LinearLayout
    protected open val footRows = 1

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        k = Kit(this, Palette.COLOR)
        p = getSharedPreferences(key, MODE_PRIVATE)
        shared = getSharedPreferences("cards", MODE_PRIVATE)
        look = Look(Back.entries.find { it.name == shared.getString("back", null) } ?: Back.BLUE, p.getBoolean("big", bigFirst))
        foot = k.row().apply { setBackgroundColor(k.pal.face); gravity = Gravity.CENTER_VERTICAL; setPadding(k.dp(6), k.dp(4), k.dp(6), k.dp(4)) }
    }
    protected fun open(content: View, vararg bars: Bar) = desk(TableWindow(k, titleBar(getString(name)), menuBar(*bars), content, foot, footRows), false)

    override fun onPause() { super.onPause(); save() }
    protected abstract fun save()
    protected fun put(edit: SharedPreferences.Editor.() -> Unit) = p.edit().apply(edit).apply()

    protected fun footButton(s: String, act: () -> Unit) = k.button(s, 16f, onClick = act).also {
        it.setPadding(k.dp(16), 0, k.dp(16), 0)
        foot.addView(it, LinearLayout.LayoutParams(WRAP, MATCH).apply { rightMargin = k.dp(6) })
    }
    protected fun footText(): TextView = k.text("", 16f).also {
        it.gravity = Gravity.END or Gravity.CENTER_VERTICAL
        foot.addView(it, LinearLayout.LayoutParams(0, MATCH, 1f).apply { rightMargin = k.dp(6) })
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
