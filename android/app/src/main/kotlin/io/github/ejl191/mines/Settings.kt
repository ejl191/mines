package io.github.ejl191.mines

import android.content.SharedPreferences

data class Record(val secs: Int, val name: String)

/** Everything remembered between visits. */
class Settings(private val p: SharedPreferences) {
    var level: Level
        get() = Level.entries.find { it.name == p.getString("level", null) } ?: Level.BEGINNER
        set(v) = put { putString("level", v.name) }
    var custom: Field
        get() = Field.custom(p.getInt("w", 8), p.getInt("h", 8), p.getInt("mines", 10))
        set(v) = put { putInt("w", v.w); putInt("h", v.h); putInt("mines", v.mines) }
    val field get() = level.field ?: custom

    var marks by Flag("marks", true)
    var color by Flag("color", true)
    var sound by Flag("sound", false)
    var vibrate by Flag("vibrate", true)
    var turn by Flag("turn", true)
    var hold: Int
        get() = p.getInt("hold", 300)
        set(v) = put { putInt("hold", v) }

    /** Square size in dp for the current field, or 0 to let the app choose. */
    var zoom: Float
        get() = p.getFloat(zoomKey, 0f)
        set(v) = put { putFloat(zoomKey, v) }
    private val zoomKey get() = "zoom." + if (level == Level.CUSTOM) "${custom.w}x${custom.h}" else level.name

    var name: String
        get() = p.getString("name", null) ?: NOBODY.name
        set(v) = put { putString("name", v) }
    fun best(l: Level) = Record(p.getInt("best.${l.name}", NOBODY.secs), p.getString("best.${l.name}.name", null) ?: NOBODY.name)
    fun setBest(l: Level, r: Record) = put { putInt("best.${l.name}", r.secs); putString("best.${l.name}.name", r.name) }
    fun resetBest() = put { for (l in Level.entries) { remove("best.${l.name}"); remove("best.${l.name}.name") } }

    fun saveGame(g: Game, millis: Long) = put { putString("game", g.save()); putLong("millis", millis) }
    /** The game that was left, if it still belongs to the chosen level. */
    fun loadGame() = Game.load(p.getString("game", null))?.takeIf { it.field == field }
    val millis get() = p.getLong("millis", 0).coerceAtLeast(0)

    private inline fun put(edit: SharedPreferences.Editor.() -> Unit) = p.edit().apply(edit).apply()

    private inner class Flag(val key: String, val default: Boolean) {
        operator fun getValue(s: Settings, k: Any) = p.getBoolean(key, default)
        operator fun setValue(s: Settings, k: Any, v: Boolean) = put { putBoolean(key, v) }
    }

    companion object { val NOBODY = Record(999, "Anonymous") }
}
