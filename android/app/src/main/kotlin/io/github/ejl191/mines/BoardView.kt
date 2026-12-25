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
        start = if (fit >= 34 * dp) min(fit, 56 * dp) else 36 * dp
        var w = min(availW.toFloat(), cols * start + 2 * pad)
        var h = min(availH.toFloat(), rows * start + 2 * pad)
        if (availW - w < 48 * dp) w = availW.toFloat()
        if (availH - h < 24 * dp) h = availH.toFloat()
        return Size(w.toInt(), h.toInt())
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
        // The sunken frame hugs the field, or the window where the field runs on.
        val l = max(pad, x0); val t = max(pad, y0)
        val r = min(width - pad, x0 + cols * cell); val b = min(height - pad, y0 + rows * cell)
        val e = (3 * dp).roundToInt().toFloat()
        Art.bevel(c, l - e, t - e, r + e, b + e, e, pal.dark, if (pal.mono) pal.dark else Color.WHITE)

        c.save()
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

        // Slim position markers when part of the field is off screen.
        paint.color = pal.title
        val s = 3 * dp
        if (spareX < 0) { val k = width / (width - spareX); c.drawRect(-ox * k, height - s, (width - ox) * k, height.toFloat(), paint) }
        if (spareY < 0) { val k = height / (height - spareY); c.drawRect(width - s, -oy * k, width.toFloat(), (height - oy) * k, paint) }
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
        if (game.over || x < pad || y < pad || x >= width - pad || y >= height - pad) return -1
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
