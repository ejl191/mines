package io.github.ejl191.mines

import android.widget.TextView

/** What the games that go on by themselves share: they wait until the player is ready, can be paused, make a noise, and end with a score. */
abstract class LiveActivity(name: Int, key: String) : TableActivity(name, key), LiveScene.Host {
    internal abstract val scene: LiveScene
    /** Set once the window is up. */
    protected var ready = false
    /** Between the start of a level and its end. */
    protected abstract val going: Boolean
    /** What is about to start, such as a level. */
    protected abstract val title: String
    /** A level or the game has ended, and it is time to say so. */
    protected abstract fun ended()

    private lateinit var hold: TextView
    /** The game waits, to be started by a tap, whenever the player may not be ready. */
    protected var waiting = true; private set
    protected var begun
        get() = p.getBoolean("begun", false)
        private set(v) = put { putBoolean("begun", v) }
    override val running get() = free && !waiting && going
    override val message get() = if (!waiting || !going) null else if (begun) "Paused\nTap to go on" else "$title\nTap to start"
    protected val sound = Sound { p.getBoolean("sound", false) }
    protected val shakes get() = p.getBoolean("vibrate", true)

    override fun onDestroy() { sound.release(); super.onDestroy() }
    override fun syncClock() {
        if (!awake) waiting = true
        if (!ready) return
        refresh(); scene.wake()
        // A level that ended just as the player left is still to be dealt with.
        if (free) end()
    }
    protected fun holdButton() { hold = footButton("Pause") { pause() } }
    protected open fun refresh() { hold.text = if (waiting) "Go on" else "Pause"; scene.invalidate() }
    private fun pause() {
        if (!going) return
        waiting = !waiting
        if (!waiting) begun = true else save()
        refresh(); scene.wake()
    }
    override fun touched() { if (waiting) pause() }

    /** There is a new level or a new game to play. */
    protected fun begin() {
        telling = false; waiting = true; begun = false
        scene.fresh(); refresh(); save()
    }
    private var telling = false
    private fun end() { if (telling || going) return; telling = true; ended() }
    protected fun endSoon(ms: Long) { save(); later.postDelayed({ if (free) end() }, ms) }
    /** Say how it went, take a name if it was one of the best, and start again. */
    protected fun over(why: String, score: Int, level: Int, again: () -> Unit) { telling = true; finalScore(why, score, level, again) }

    protected val pauseItem = Item("Pause", { waiting && begun }) { pause() }
    protected val soundItem = Item("Sound", { p.getBoolean("sound", false) }) { put { putBoolean("sound", !p.getBoolean("sound", false)) }; sound.tick() }
    protected val shakeItem = Item("Vibrate", { shakes }) { put { putBoolean("vibrate", !shakes) }; buzz(shakes, 0, 25) }
    protected val scoresItem = Item("High Scores...") { showScores() }
}
