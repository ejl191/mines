package io.github.ejl191.mines

import android.app.ActivityManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Icon
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.max
import kotlin.math.min

/** The Games group: an icon for each game, as Windows 3.1's Program Manager had. */
class MainActivity : WindowActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        k = Kit(this, Palette.COLOR)
        build()
    }
    override fun onResume() { super.onResume(); shortcuts() }
    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c); build() }

    private fun build() {
        // As many icons in a line as will fit, and as big as leaves room for them all. On the smallest phones the rest are a slide away.
        val screen = resources.configuration
        val w = screen.screenWidthDp - 18
        val n = Program.entries.size
        val across = if (screen.screenWidthDp > screen.screenHeightDp) (n + 2) / 3 else if (w >= 560) 5 else 4
        val cell = min(128, w / across)
        val room = (screen.screenHeightDp - 100) / ((n + across - 1) / across)
        val size = Size(cell, if (room >= 142 && cell >= 118) 72 else if (room >= 106) 56 else 48, if (room >= 142) 12 else if (room >= 114) 7 else 3, if (cell >= 118) 15f else if (cell >= 96) 13f else 11.5f)
        val icons = k.column().apply {
            setBackgroundColor(Color.WHITE)
            setPadding(k.dp(8), k.dp(size.pad), k.dp(8), k.dp(size.pad))
            for (some in Program.entries.chunked(across)) addView(k.row().apply { for (p in some) addView(icon(p, size), k.dp(cell), WRAP) })
        }
        val line = { View(this).apply { setBackgroundColor(Color.BLACK) } }
        val inside = k.column().apply {
            addView(titleBar("Games"), MATCH, k.dp(40)); addView(line(), MATCH, k.line)
            addView(menuBar(Bar("File", fileMenu), Bar("Help", helpMenu)), MATCH, k.dp(42)); addView(line(), MATCH, k.line)
            addView(ScrollView(this@MainActivity).apply { setBackgroundColor(Color.WHITE); addView(icons, MATCH, WRAP) }, LinearLayout.LayoutParams(MATCH, WRAP, 1f))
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

    /** Of an icon's place in the window, in dp. */
    private class Size(val cell: Int, val art: Int, val pad: Int, val text: Float)

    private fun icon(p: Program, size: Size) = k.column().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(0, k.dp(size.pad), 0, k.dp(size.pad))
        isFocusable = true
        contentDescription = p.label
        addView(k.picture(p.draw(k.dp(size.art))), k.dp(size.art), k.dp(size.art))
        addView(k.text(p.label, size.text).apply { gravity = Gravity.CENTER; setPadding(k.dp(if (size.cell < 96) 2 else 6), k.dp(4), k.dp(if (size.cell < 96) 2 else 6), k.dp(4)); k.highlight(this) }, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = k.dp(size.pad / 2) })
        setOnClickListener { open(p) }
        setOnLongClickListener { pin(p); true }
    }
    private fun open(p: Program) {
        recent = listOf(p) + (recent - p)
        startActivity(Intent(this, p.screen))
    }
    private val p by lazy { getSharedPreferences("games", MODE_PRIVATE) }
    /** Every game, with those played last first. */
    private var recent: List<Program>
        get() = ((p.getString("recent", null) ?: "").split(',').mapNotNull { n -> Program.entries.find { it.name == n } } + Program.entries).distinct()
        set(v) = p.edit().putString("recent", v.joinToString(",") { it.name }).apply()

    private val fileMenu = Program.entries.map { p -> Item(p.label) { open(p) } } + listOf(
        null, Item("Save a backup...") { saveBackup() }, Item("Restore a backup...") { openBackup() }, null, Item("Exit") { finishAndRemoveTask() })
    private val helpMenu = listOf(
        Item("How to add a game to your home screen") {
            tell("Home screen", "Hold a game's icon in this window to give it an icon of its own on your home screen.\n\nOr hold this app's icon there. The games you played last are in the list that opens.")
        },
        Item("Keeping your scores safe") {
            tell("Backups", "Save a backup, in the File menu, puts your best times, statistics, settings and games in progress in a small file. Keep it somewhere other than this phone, such as Google Drive.\n\nOn a new phone, install the games, then choose Restore a backup and pick that file.")
        }, null,
        Item("About these games...") {
            about("these games", Program.SOLITAIRE, "Phone-sized tributes to the games that came with Windows and its Entertainment Packs. All the pictures and code are new. Unofficial, and not connected with Microsoft.")
        },
    )

    /** Hold the app's icon to go straight to a game. */
    private fun shortcuts() {
        val m = getSystemService(ShortcutManager::class.java) ?: return
        runCatching {
            m.dynamicShortcuts = recent.take(m.maxShortcutCountPerActivity).mapIndexed { n, p -> shortcut(p).setRank(n).build() }
        }
    }
    private fun shortcut(p: Program): ShortcutInfo.Builder {
        val size = k.dp(108)
        val art = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        Canvas(art).apply { drawColor(k.pal.desk); p.draw(k.dp(64)).let { drawBitmap(it, (size - it.width) / 2f, (size - it.height) / 2f, null) } }
        return ShortcutInfo.Builder(this, p.name).setShortLabel(p.label).setIcon(Icon.createWithAdaptiveBitmap(art))
            .setIntent(Intent(this, p.screen).setAction(Intent.ACTION_VIEW))
    }
    /** Give a game an icon of its own. The phone asks before adding it. */
    private fun pin(p: Program) {
        val m = getSystemService(ShortcutManager::class.java)
        if (m == null || !m.isRequestPinShortcutSupported || runCatching { m.requestPinShortcut(shortcut(p).build(), null) }.getOrDefault(false) != true)
            tell("Home screen", "Your home screen can't add ${p.label} from here.")
    }

    /* ---------- Backups, in a file that the person chooses ---------- */

    private fun saveBackup() = pickFile(Intent(Intent.ACTION_CREATE_DOCUMENT).setType("text/plain").putExtra(Intent.EXTRA_TITLE, "Classic Games ${LocalDate.now()}.txt"), SAVE)
    private fun openBackup() = pickFile(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"), OPEN)
    private fun pickFile(i: Intent, code: Int) {
        try { startActivityForResult(i.addCategory(Intent.CATEGORY_OPENABLE), code) }
        catch (e: ActivityNotFoundException) { tell("Backup", "This phone has no app for choosing files.") }
    }

    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        val file = data?.data
        if (result != RESULT_OK || file == null) return
        // The file may be a long way off, so not on the screen's own thread.
        if (code == SAVE) aside({
            val text = Backup.write(this).toByteArray()
            // Not every place that keeps files can shorten one that is there already.
            (runCatching { contentResolver.openOutputStream(file, "wt") }.getOrNull() ?: contentResolver.openOutputStream(file, "w"))!!.use { it.write(text) }
        }) { tell("Backup", if (it.isSuccess) "Your backup is saved. Keep it somewhere other than this phone." else "The backup could not be saved there. Try another place.") }
        else if (code == OPEN) aside({ contentResolver.openInputStream(file)!!.use { Backup.read(String(it.readNBytesUpTo(Backup.LIMIT))) } }) { got ->
            val saved = got.getOrNull()
            if (got.isFailure) tell("Backup", "That file could not be opened.")
            else if (saved == null) tell("Backup", "That file is not a backup from this app, or it is damaged. Nothing has been changed.")
            else ask("Restore a backup", "This backup is from ${saved.day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG))}. It replaces every best time, statistic, setting and game in progress on this phone. Restore it?", "Restore", "Cancel") {
                // A game left open in a window of its own would save itself over what comes back.
                getSystemService(ActivityManager::class.java).appTasks.forEach { if (it.taskInfo.id != taskId) it.finishAndRemoveTask() }
                Backup.restore(this, saved)
                shortcuts()
                tell("Backup", "Your games are back as they were.")
            }
        }
    }
    private fun InputStream.readNBytesUpTo(n: Int): ByteArray {
        val out = ByteArrayOutputStream(); val some = ByteArray(8192)
        while (out.size() < n) { val got = read(some); if (got < 0) break; out.write(some, 0, got) }
        return out.toByteArray()
    }

    private companion object { const val SAVE = 1; const val OPEN = 2 }
}
