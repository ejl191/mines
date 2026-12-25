package io.github.ejl191.mines

import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import java.io.File
import java.time.Duration
import org.junit.Assert.assertTrue
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

const val PHONE = "w411dp-h866dp-port-420dpi"

/** Works a real screen by touch. Pictures of each step land in build/shots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = PHONE)
abstract class ScreenTest<A : WindowActivity> {
    protected lateinit var c: ActivityController<A>
    protected val a: A get() = c.get()
    protected abstract val touched: View
    protected fun start(screen: Class<A>) { c = Robolectric.buildActivity(screen).setup(); idle() }

    protected fun idle(ms: Long = 50) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private var down = 0L
    protected fun touch(action: Int, vararg p: Pair<Float, Float>) {
        if (action == MotionEvent.ACTION_DOWN) down = SystemClock.uptimeMillis()
        val props = p.indices.map { MotionEvent.PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } }.toTypedArray()
        val at = p.map { MotionEvent.PointerCoords().apply { x = it.first; y = it.second; pressure = 1f; size = 1f } }.toTypedArray()
        val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, p.size, props, at, 0, 0, 1f, 1f, 0, 0, 0x1002, 0)
        touched.dispatchTouchEvent(e)
        e.recycle()
    }
    protected fun views(v: View): Sequence<View> = sequence {
        yield(v)
        if (v is ViewGroup) for (n in 0 until v.childCount) yieldAll(views(v.getChildAt(n)))
    }
    protected val screen get() = a.window.decorView
    protected fun named(s: String, within: View = screen) =
        views(within).first { it.isShown && (it.contentDescription?.toString() == s || it is TextView && it.text.toString() == s) }
    protected fun press(s: String, within: View = screen) {
        var v: View = named(s, within)
        while (!v.isClickable) v = v.parent as View
        assertTrue("$s should be enabled", v.isEnabled)
        v.performClick(); idle()
    }
    @Suppress("DEPRECATION") protected val popup get() = shadowOf(RuntimeEnvironment.getApplication()).latestPopupWindow
    protected fun menu(m: String, item: String) { press(m); press(item, popup.contentView) }
    protected val dialog: Dialog get() = ShadowDialog.getLatestDialog()
    protected val inDialog get() = dialog.window!!.decorView
    /** Let time pass while drawing, since glides move as the field is drawn. */
    protected fun frames(ms: Int) {
        val b = Bitmap.createBitmap(screen.width, screen.height, Bitmap.Config.ARGB_8888)
        repeat(ms / 16) { idle(16); screen.draw(Canvas(b)) }
    }

    protected fun shot(name: String, v: View = screen) {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File(System.getProperty("shots")!!).apply { mkdirs() }.resolve("$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
