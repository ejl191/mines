package io.github.ejl191.mines

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.Size
import android.view.InputDevice
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.OverScroller
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The minefield: drawing, zooming, panning, and turning touches into moves. */
@SuppressLint("ViewConstructor")
class BoardView(context: Context, private val set: Settings, private val pal: Palette, private val host: Host) : View(context) {

    interface Host {
        val game: Game
        val flagMode: Boolean
        /** Dig or flag a square; on an open number, open its neighbours. */
        fun act(flag: Boolean, i: Int): Boolean
        /** A finger went down on the field, or came up. */
        fun pressing(down: Boolean)
        /** A held square changed; (x, y) is the finger's place in this view. */
        fun held(cell: Cell, x: Float, y: Float)
        fun zoomed()
    }

    private val game get() = host.game
    private val dp = resources.displayMetrics.density
    private val pad = 8 * dp
    private val maxCell = 80 * dp

    private var turned = false
    private var cell = 32 * dp      // width of a square
    private var ox = 0f             // where the field's corner sits inside the padding
    private var oy = 0f
    private val cols get() = if (turned) game.h else game.w
    private val rows get() = if (turned) game.w else game.h

    // Turning is a true quarter turn clockwise, so the field never mirrors.
    private fun square(c: Int, r: Int): Int = when {
        c < 0 || r < 0 || c >= cols || r >= rows -> -1
        turned -> (game.h - 1 - c) * game.w + r
        else -> r * game.w + c
    }

    /* ---------- Size ---------- */

    private var start = cell
    private var recentre = true

    fun newField() { recentre = true; stop(); requestLayout(); invalidate() }

    /** How much of the free space the field wants, and which way up it goes. */
    fun plan(availW: Int, availH: Int): Size {
        val was = turned
        turned = set.turn && game.w != game.h && (game.w > game.h) != (availW > availH)
        if (was != turned) recentre = true
        val fit = fitCell(availW, availH)
        // Big fields start at a size a thumb can hit, and scroll.
        start = if (fit >= 34 * dp) min(fit, 56 * dp) else peek(availW.toFloat())
        var w = min(availW.toFloat(), cols * start + 2 * pad)
        var h = min(availH.toFloat(), rows * start + 2 * pad)
        if (availW - w < 48 * dp) w = availW.toFloat()
        if (availH - h < 24 * dp) h = availH.toFloat()
        return Size(w.toInt(), h.toInt())
    }

    /**
     * A size near 36dp that leaves half a square showing at the side, so that a field
     * which runs on never looks as if it ends there.
     */
    private fun peek(across: Float): Float {
        val shown = floor(across / (36 * dp) - .5f) + .5f
        return if (shown + .5f < cols) across / shown else 36 * dp
    }

    private fun fitCell(w: Int, h: Int) = min((w - 2 * pad) / cols, (h - 2 * pad) / rows)
    private val minCell get() = floor(fitCell(width, height)).coerceIn(4f, maxCell)
    val canZoomIn get() = cell < maxCell
    val canZoomOut get() = cell > minCell

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        if (!changed && !recentre) return
        val u = (lastW / 2 - pad - ox) / cell
        val v = (lastH / 2 - pad - oy) / cell
        setCell(if (set.zoom > 0) set.zoom * dp else start)
        cell = floor(cell)
        if (recentre) { ox = spareX / 2; oy = spareY / 2 }
        else { ox = width / 2 - pad - u * cell; oy = height / 2 - pad - v * cell }
        recentre = false
        lastW = width.toFloat(); lastH = height.toFloat()
        clamp()
        host.zoomed()
    }
    private var lastW = 0f
    private var lastH = 0f

    private val spareX get() = width - 2 * pad - cols * cell
    private val spareY get() = height - 2 * pad - rows * cell
    private val scrolls get() = spareX < 0 || spareY < 0

    /**
     * The part of the view that shows squares. Where the field runs on, squares carry on to
     * the window's edge, or to the scroll bar, with no frame to suggest that they stop.
     */
    private val sight = RectF()
        get() = field.apply {
            val x0 = pad + ox
            val y0 = pad + oy
            set(
                if (ox < 0) 0f else x0,
                if (oy < 0) pad / 2 else y0,
                if (ox > spareX + 1 && spareX < 0) width - (if (spareY < 0) pad else 0f) else min(width - pad, x0 + cols * cell),
                if (oy > spareY + 1 && spareY < 0) height - (if (spareX < 0) pad else pad / 2) else min(height - pad, y0 + rows * cell),
            )
        }

    private fun setCell(size: Float) { cell = size.coerceIn(minCell, maxCell) }
    private fun clamp() {
        ox = if (spareX >= 0) spareX / 2 else ox.coerceIn(spareX, 0f)
        oy = if (spareY >= 0) spareY / 2 else oy.coerceIn(spareY, 0f)
        invalidate()
    }

    /** Zoom so that the point at (x, y) stays under the finger. */
    private fun zoomTo(size: Float, x: Float, y: Float) {
        val u = (x - pad - ox) / cell
        val v = (y - pad - oy) / cell
        setCell(size)
        ox = x - pad - u * cell
        oy = y - pad - v * cell
        clamp()
    }
    private fun keepZoom() {
        zoomTo(cell.roundToInt().toFloat(), width / 2f, height / 2f)
        set.zoom = cell / dp
        host.zoomed()
    }
    fun zoomBy(f: Float) { stop(); zoomTo(cell * f, width / 2f, height / 2f); keepZoom() }
    fun fitToScreen() = zoomBy(0f)

    /** Glide until a square is comfortably in sight. */
    fun reveal(i: Int) {
        val (x, y) = middle(i)
        val room = 1.5f * cell + pad
        fun shift(at: Float, size: Int) = when {
            size < 2 * room -> size / 2 - at
            at < room -> room - at
            at > size - room -> size - room - at
            else -> 0f
        }
        val dx = if (spareX < 0) (ox + shift(x, width)).coerceIn(spareX, 0f) - ox else 0f
        val dy = if (spareY < 0) (oy + shift(y, height)).coerceIn(spareY, 0f) - oy else 0f
        if (dx == 0f && dy == 0f) return
        scroller.startScroll(ox.toInt(), oy.toInt(), dx.roundToInt(), dy.roundToInt(), 400)
        postInvalidateOnAnimation()
    }

    /* ---------- Drawing ---------- */

    private val tiles = HashMap<Art.Tile, Bitmap>()
    private var tileSize = 0
    private val paint = Paint()
    private val box = RectF()

    private fun tile(t: Art.Tile) = tiles.getOrPut(t) { Art.tile(t, tileSize, pal) }

    private fun look(i: Int, sunk: Boolean): Art.Tile {
        val v = game[i]
        val lost = game.status == Status.LOST
        return when {
            v == Cell.OPEN -> Art.numberTile(game.number(i))
            game.wentOff(i) -> Art.Tile.BOOM
            lost && v == Cell.FLAG && !game.isMine(i) -> Art.Tile.WRONG
            v == Cell.FLAG -> Art.Tile.FLAG
            lost && game.isMine(i) -> Art.Tile.MINE
            v == Cell.QUESTION -> if (sunk) Art.Tile.QUESTION_DOWN else Art.Tile.QUESTION
            else -> if (sunk) Art.Tile.N0 else Art.Tile.UP
        }
    }

    private fun sunkSquares(): Collection<Int> {
        val i = press
        return when {
            i < 0 -> emptyList()
            game[i] == Cell.OPEN -> game.neighbours(i)
            host.flagMode -> emptyList()
            else -> listOf(i)
        }
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(pal.face)
        // While pinching, stretch the squares already made; redraw them sharp afterwards.
        if (mode != Mode.PINCH && tileSize != cell.toInt() || tileSize == 0) {
            tiles.clear()
            tileSize = cell.toInt()
        }
        paint.isFilterBitmap = mode == Mode.PINCH

        val x0 = (pad + ox).roundToInt().toFloat()
        val y0 = (pad + oy).roundToInt().toFloat()
        val seen = sight
        val l = seen.left; val t = seen.top; val r = seen.right; val b = seen.bottom
        // The sunken frame goes round the field itself, so it only shows where the field ends.
        val e = (3 * dp).roundToInt().toFloat()
        c.save()
        c.clipRect(l - e, t - e, r + e, b + e)
        Art.bevel(c, x0 - e, y0 - e, x0 + cols * cell + e, y0 + rows * cell + e, e, pal.dark, if (pal.mono) pal.dark else Color.WHITE)
        c.clipRect(l, t, r, b)
        val sunk = sunkSquares()
        for (row in max(0, ((t - y0) / cell).toInt())..min(rows - 1, ((b - y0) / cell).toInt())) {
            for (col in max(0, ((l - x0) / cell).toInt())..min(cols - 1, ((r - x0) / cell).toInt())) {
                val i = square(col, row)
                box.set((x0 + col * cell).roundToInt().toFloat(), (y0 + row * cell).roundToInt().toFloat(),
                    (x0 + (col + 1) * cell).roundToInt().toFloat(), (y0 + (row + 1) * cell).roundToInt().toFloat())
                c.drawBitmap(tile(look(i, i in sunk)), null, box, paint)
            }
        }
        c.restore()

        val end = height.toFloat()
        val side = width.toFloat()
        if (spareX < 0) scrollBar(c, RectF(0f, end - pad + dp, if (spareY < 0) side - pad else side, end), -ox, width - spareX, true)
        if (spareY < 0) scrollBar(c, RectF(side - pad + dp, 0f, side, if (spareX < 0) end - pad else end), -oy, height - spareY, false)
    }

    /** A slim Windows 3.1 scroll bar: a grey channel with a raised slider showing how much is in sight. */
    private fun scrollBar(c: Canvas, bar: RectF, from: Float, whole: Float, across: Boolean) {
        paint.color = Color.BLACK
        c.drawRect(bar, paint)
        val line = max(1f, floor(dp / 2))
        bar.inset(line, line)
        paint.color = if (pal.mono) Color.WHITE else pal.dark
        c.drawRect(bar, paint)
        val size = if (across) width else height
        val length = if (across) bar.width() else bar.height()
        val a = from / whole * length
        val z = a + size / whole * length
        if (across) box.set(bar.left + a, bar.top, bar.left + z, bar.bottom) else box.set(bar.left, bar.top + a, bar.right, bar.top + z)
        paint.color = Color.BLACK
        c.drawRect(box, paint)
        box.inset(if (across) line else 0f, if (across) 0f else line)
        Art.bevel(c, box.left, box.top, box.right, box.bottom, max(1f, floor(1.5f * dp)), if (pal.mono) Color.BLACK else Color.WHITE, if (pal.mono) Color.BLACK else pal.dark)
        box.inset(max(1f, floor(1.5f * dp)), max(1f, floor(1.5f * dp)))
        paint.color = if (pal.mono) Color.BLACK else pal.face
        c.drawRect(box, paint)
    }

    /* ---------- Touch ---------- */

    private enum class Mode { IDLE, PRESS, PAN, PINCH }
    private var mode = Mode.IDLE
    private var press = -1
        set(v) { if (v != field) { field = v; host.pressing(v >= 0); invalidate() } }
    private var downX = 0f
    private var downY = 0f
    private var pinchGap = 1f
    private var pinchCell = 1f
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val scroller = OverScroller(context)
    private var speed: VelocityTracker? = null

    private fun squareAt(x: Float, y: Float): Int {
        if (game.over || !sight.contains(x, y)) return -1
        return square(floor((x - (pad + ox).roundToInt()) / cell).toInt(), floor((y - (pad + oy).roundToInt()) / cell).toInt())
    }

    /** Where a square's middle is in this view. */
    internal fun middle(i: Int): Pair<Float, Float> {
        for (r in 0 until rows) for (c in 0 until cols) if (square(c, r) == i) return pad + ox + (c + .5f) * cell to pad + oy + (r + .5f) * cell
        error("no square $i")
    }

    private val onHold = Runnable {
        val i = press
        mode = Mode.IDLE
        press = -1
        if (host.act(!host.flagMode, i) && !host.flagMode) host.held(game[i], downX, downY)
    }

    private fun stop() {
        removeCallbacks(onHold)
        scroller.forceFinished(true)
        mode = Mode.IDLE
        press = -1
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // A touch that only stops a glide should not open a square.
                val gliding = !scroller.isFinished
                stop()
                downX = e.x; downY = e.y
                speed?.recycle()
                speed = VelocityTracker.obtain().apply { addMovement(e) }
                if (e.isFromSource(InputDevice.SOURCE_MOUSE) && e.buttonState == MotionEvent.BUTTON_SECONDARY) {
                    squareAt(e.x, e.y).let { if (it >= 0) host.act(true, it) }
                    return true
                }
                mode = Mode.PRESS
                press = if (gliding) -1 else squareAt(e.x, e.y)
                if (press >= 0 && game[press] != Cell.OPEN) postDelayed(onHold, set.hold.toLong())
            }

            MotionEvent.ACTION_POINTER_DOWN -> if (e.pointerCount == 2) {
                stop()
                mode = Mode.PINCH
                pinchGap = max(1f, gap(e)); pinchCell = cell
                downX = (e.getX(0) + e.getX(1)) / 2; downY = (e.getY(0) + e.getY(1)) / 2
            }

            MotionEvent.ACTION_MOVE -> {
                speed?.addMovement(e)
                when (mode) {
                    Mode.PRESS ->
                        if (scrolls) {
                            if (hypot(e.x - downX, e.y - downY) > slop) {
                                removeCallbacks(onHold)
                                press = -1
                                mode = Mode.PAN
                                downX = e.x; downY = e.y
                            }
                        } else {
                            // The whole field is on screen: slide to another square, or off to cancel.
                            val i = squareAt(e.x, e.y)
                            if (i != press) { removeCallbacks(onHold); press = i }
                        }
                    Mode.PAN -> {
                        ox += e.x - downX; oy += e.y - downY
                        downX = e.x; downY = e.y
                        clamp()
                    }
                    Mode.PINCH -> if (e.pointerCount >= 2) {
                        val x = (e.getX(0) + e.getX(1)) / 2
                        val y = (e.getY(0) + e.getY(1)) / 2
                        ox += x - downX; oy += y - downY
                        downX = x; downY = y
                        zoomTo(pinchCell * gap(e) / pinchGap, x, y)
                    }
                    Mode.IDLE -> Unit
                }
            }

            MotionEvent.ACTION_POINTER_UP -> if (mode == Mode.PINCH && e.pointerCount == 2) {
                // Carry on panning with the finger that is left.
                mode = Mode.PAN
                keepZoom()
                val rest = 1 - e.actionIndex
                downX = e.getX(rest); downY = e.getY(rest)
                speed?.clear()
            }

            MotionEvent.ACTION_UP -> {
                removeCallbacks(onHold)
                val was = mode
                val i = press
                mode = Mode.IDLE
                press = -1
                if (was == Mode.PRESS && i >= 0) {
                    performClick()
                    host.act(host.flagMode, i)
                } else if (was == Mode.PAN) speed?.run {
                    computeCurrentVelocity(1000, ViewConfiguration.get(context).scaledMaximumFlingVelocity.toFloat())
                    if (hypot(xVelocity, yVelocity) > ViewConfiguration.get(context).scaledMinimumFlingVelocity) {
                        scroller.fling(ox.toInt(), oy.toInt(), xVelocity.toInt(), yVelocity.toInt(),
                            min(spareX, ox).toInt(), max(0f, ox).toInt(), min(spareY, oy).toInt(), max(0f, oy).toInt())
                        postInvalidateOnAnimation()
                    }
                }
                speed?.recycle(); speed = null
            }

            MotionEvent.ACTION_CANCEL -> {
                if (mode == Mode.PINCH) { mode = Mode.IDLE; keepZoom() }
                stop()
                speed?.recycle(); speed = null
            }
        }
        return true
    }

    override fun computeScroll() {
        if (!scroller.computeScrollOffset()) return
        ox = scroller.currX.toFloat()
        oy = scroller.currY.toFloat()
        clamp()
        postInvalidateOnAnimation()
    }

    private fun gap(e: MotionEvent) = hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1))
}
