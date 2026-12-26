package io.github.ejl191.mines

import android.content.Context
import android.content.Context.MODE_PRIVATE
import java.time.LocalDate
import java.util.zip.CRC32

/**
 * Everything the games remember, as text to keep somewhere safe.
 * The last line is a checksum, so a damaged or edited file is refused instead of half read.
 */
object Backup {
    private const val HEAD = "Classic Games backup"
    private const val VERSION = 1
    /** The saved files of all the games. */
    val FILES = listOf("mines", "solitaire", "hearts", "freecell", "spider", "reversi", "blackjack", "jezzball", "tripeaks", "tetravex", "taipei",
        "golf", "tut", "pegged", "klotski", "tictacdrop", "rodent", "inkball", "chess", "bridge", "baccarat", "cards", "games")
    const val LIMIT = 1 shl 20

    class Saved(val day: LocalDate, val files: Map<String, Map<String, Any>>)

    fun write(context: Context, day: LocalDate = LocalDate.now()): String {
        val body = buildString {
            append("$HEAD $VERSION $day\n")
            for (f in FILES) {
                append("[$f]\n")
                for ((key, v) in context.getSharedPreferences(f, MODE_PRIVATE).all.toSortedMap()) {
                    val kind = when (v) { is String -> 's'; is Int -> 'i'; is Long -> 'l'; is Float -> 'f'; is Boolean -> 'b'; else -> continue }
                    append("$key=$kind${"$v".replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r")}\n")
                }
            }
        }
        return "${body}end ${sum(body)}\n"
    }
    private fun sum(s: String) = "%08x".format(CRC32().apply { update(s.toByteArray()) }.value)

    /** What a backup holds, or null if this is not a whole one that this version can read. */
    fun read(text: String): Saved? = runCatching {
        val s = text.removePrefix("\uFEFF").replace("\r\n", "\n")
        // Anything after the checksum was in the file before, and is not ours. No saved line can begin like it.
        val at = s.indexOf("\nend ") + 1
        val body = s.substring(0, at)
        check(s.substring(at + 4).take(8) == sum(body))
        val lines = body.lines()
        val (version, day) = lines[0].also { check(it.startsWith("$HEAD ")) }.removePrefix("$HEAD ").split(' ')
        check(version.toInt() <= VERSION)
        val files = LinkedHashMap<String, LinkedHashMap<String, Any>>()
        for (l in lines.drop(1)) {
            if (l.isEmpty()) continue
            if (l[0] == '[') { files[l.trim('[', ']')] = LinkedHashMap(); continue }
            val eq = l.indexOf('=')
            val v = l.substring(eq + 2)
            files.values.last()[l.substring(0, eq)] = when (l[eq + 1]) {
                's' -> Regex("""\\(.)""").replace(v) { when (it.groupValues[1]) { "n" -> "\n"; "r" -> "\r"; else -> it.groupValues[1] } }
                'i' -> v.toInt(); 'l' -> v.toLong(); 'f' -> v.toFloat(); 'b' -> v.toBooleanStrict(); else -> error("kind")
            }
        }
        Saved(LocalDate.parse(day), files.filterKeys { it in FILES })
    }.getOrNull()

    fun restore(context: Context, saved: Saved) {
        for ((f, all) in saved.files) context.getSharedPreferences(f, MODE_PRIVATE).edit().apply {
            clear()
            for ((key, v) in all) when (v) {
                is String -> putString(key, v); is Int -> putInt(key, v); is Long -> putLong(key, v); is Float -> putFloat(key, v); is Boolean -> putBoolean(key, v)
            }
        }.commit()
    }
}
