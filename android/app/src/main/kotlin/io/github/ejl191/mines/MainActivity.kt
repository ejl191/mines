package io.github.ejl191.mines

import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Icon
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import kotlin.math.max

/** The Games group: an icon for each game, as Windows 3.1's Program Manager had. */
class MainActivity : WindowActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        k = Kit(this, Palette.COLOR)
        val lying = resources.displayMetrics.run { widthPixels > heightPixels }
        build(lying)
        shortcuts()
    }
    override fun onConfigurationChanged(c: android.content.res.Configuration) {
        super.onConfigurationChanged(c)
        build(c.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE)
    }

    private fun build(lying: Boolean) {
        val across = if (lying) 5 else 2
        val icons = k.column().apply {
            setBackgroundColor(Color.WHITE)
            setPadding(k.dp(8), k.dp(18), k.dp(8), k.dp(18))
            for (some in Program.entries.chunked(across)) addView(k.row().apply { for (p in some) addView(icon(p), k.dp(if (lying) 128 else 156), WRAP) })
        }
        val line = { View(this).apply { setBackgroundColor(Color.BLACK) } }
        val inside = k.column().apply {
            addView(titleBar("Games"), MATCH, k.dp(40)); addView(line(), MATCH, k.line)
            addView(menuBar(Bar("File", fileMenu), Bar("Help", helpMenu)), MATCH, k.dp(42)); addView(line(), MATCH, k.line)
            addView(icons, MATCH, WRAP)
        }
        val frame = object : LinearLayout(this) {
            // The bars are as wide as the icons.
            override fun onMeasure(w: Int, h: Int) {
                icons.measure(MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(w), MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED)
                super.onMeasure(MeasureSpec.makeMeasureSpec(max(icons.measuredWidth, k.dp(250)) + 2 * k.line, MeasureSpec.EXACTLY), h)
            }
        }.apply { setBackgroundColor(Color.BLACK); setPadding(k.line, k.line, k.line, k.line); addView(inside, LinearLayout.LayoutParams(MATCH, WRAP)) }
        desk(frame, true)
    }

    private fun icon(p: Program) = k.column().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(k.dp(4), k.dp(12), k.dp(4), k.dp(12))
        isFocusable = true
        contentDescription = p.label
        addView(k.picture(p.draw(k.dp(72))), k.dp(72), k.dp(72))
        addView(k.text(p.label, 16f).apply { setPadding(k.dp(6), k.dp(4), k.dp(6), k.dp(4)); k.highlight(this) }, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = k.dp(8) })
        setOnClickListener { open(p) }
    }
    private fun open(p: Program) = startActivity(Intent(this, p.screen))

    private val fileMenu = Program.entries.map { p -> Item(p.label) { open(p) } } + listOf(null, Item("Exit") { finishAndRemoveTask() })
    private val helpMenu = listOf(
        Item("How to add a game to your home screen") {
            tell("Home screen", "Hold this app's icon on your home screen. Each game is in the list that opens: tap one to play it, or drag it out to give it an icon of its own.")
        }, null,
        Item("About these games...") {
            about("these games", Program.SOLITAIRE, "Phone-sized tributes to the games that came with Windows and its Entertainment Packs. All the pictures and code are new. Unofficial, and not connected with Microsoft.")
        },
    )

    /** Hold the app's icon to go straight to a game. */
    private fun shortcuts() {
        val m = getSystemService(ShortcutManager::class.java) ?: return
        runCatching {
            m.dynamicShortcuts = Program.entries.take(m.maxShortcutCountPerActivity).mapIndexed { n, p ->
                val size = k.dp(108)
                val art = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                Canvas(art).apply { drawColor(k.pal.desk); p.draw(k.dp(64)).let { drawBitmap(it, (size - it.width) / 2f, (size - it.height) / 2f, null) } }
                ShortcutInfo.Builder(this, p.name).setShortLabel(p.label).setIcon(Icon.createWithAdaptiveBitmap(art)).setRank(n)
                    .setIntent(Intent(this, p.screen).setAction(Intent.ACTION_VIEW)).build()
            }
        }
    }
}
