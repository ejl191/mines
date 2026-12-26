package io.github.ejl191.mines

import android.annotation.SuppressLint
import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Chess against the phone or someone beside you, as in the fourth Windows Entertainment Pack, with the ten levels of Chess Titans. */
class ChessActivity : TableActivity(R.string.chess, "chess"), ChessView.Host {
    override lateinit var game: Chess
    internal lateinit var board: ChessView
    private lateinit var undo: TextView
    private lateinit var status: TextView
    private var thinking = false

    private val level get() = p.getInt("level", 2).coerceIn(Thinker.LEVELS)
    /** The easiest level used in this game, which is the one a win counts for. */
    private val easiest get() = min(level, p.getInt("easiest", level))
    override val both get() = p.getBoolean("both", false)
    /** The player's side if it is against the phone: 1 for white, -1 for black. */
    override val me get() = p.getInt("me", 1)
    override val bottom get() = (if (both) 1 else me) * if (p.getBoolean("turned", false)) -1 else 1
    override val yours get() = game.end == null && !thinking && (both || game.board.side == me)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        game = Chess.load(p.getString("game", null)) ?: Chess()
        board = ChessView(k, this).apply { contentDescription = "Chess board" }
        undo = footButton("Undo") { undo() }
        footButton("Hint") { hint() }
        status = footText().apply { maxLines = 2; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        open(board, Bar("Game", gameMenu), Bar("Level", Thinker.LEVELS.map { n -> Item("$n" + when (n) { 1 -> " (easiest)"; Thinker.LEVELS.last -> " (hardest)"; else -> "" }, { level == n && !both }, { !both }) { choose(n) } }), Bar("Board", boardMenu), Bar("Help", helpMenu))
        refresh()
    }
    override fun save() = put { putString("game", game.save()) }
    private fun choose(n: Int) = put { putInt("level", n); putInt("easiest", if (game.started) min(easiest, n) else n) }

    /** Start again, as white (1), as black (-1), or for two players (0). */
    private fun fresh(side: Int) {
        val going = game.started && game.end == null && !both && !game.counted
        fun start() {
            if (going) record(false, "$easiest")
            game = Chess()
            put { putBoolean("both", side == 0); if (side != 0) putInt("me", side); putInt("easiest", level); putBoolean("turned", false) }
            board.fresh(); refresh(); save(); syncClock()
        }
        if (going) ask("Chess", "Do you want to give up this game? It counts as a loss.") { start() } else start()
    }

    private val next = Runnable { step() }
    override fun syncClock() { later.removeCallbacks(next); if (free) later.postDelayed(next, max(0, board.restsAt - SystemClock.uptimeMillis()) + 200) }
    private fun step() {
        if (!free || thinking) return
        val g = game
        if (g.end != null) { finished(); return }
        if (both || g.board.side == me) { refresh(); return }
        thinking = true
        refresh()
        val at = g.save(); val n = level
        aside({ Thinker(Chess.load(at)!!.board).best(n) }) { best ->
            thinking = false
            if (game === g && g.save() == at && free) best.getOrNull()?.let { played(it, null) } else { refresh(); syncClock() }
        }
    }
    override fun played(m: Int, from: Pair<Float, Float>?) {
        if (!game.play(m)) return
        board.moved(m, from)
        refresh(); save(); syncClock()
    }
    override fun grown(moves: List<Int>, from: Pair<Float, Float>?) {
        // A pawn that gets to the far side turns into what the player likes.
        var box: Dialog? = null; var chosen: Int? = null
        val row = k.row()
        for (m in moves.sortedByDescending { Board.turns(it) }) {
            val t = Board.turns(m)
            row.addView(k.picture(board.piece(t * game.board.side, k.dp(56))).apply {
                background = k.raised(); contentDescription = NAMES[t]; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                setOnClickListener { chosen = m; box?.dismiss() }
            }, LinearLayout.LayoutParams(0, k.dp(64), 1f).apply { rightMargin = k.dp(4) })
        }
        val body = k.column(words("What should your pawn turn into?"), row)
        row.layoutParams = LinearLayout.LayoutParams(MATCH, WRAP)
        show("Chess", body, cancel(), closed = { board.invalidate(); chosen?.let { played(it, from) } }) { box = this }
    }

    private val canUndo get() = !thinking && game.end == null && game.moves.size > if (!both && me < 0) 1 else 0
    private fun undo() {
        if (!canUndo) return
        game.undo()
        // The phone's move goes back too.
        if (!both && game.board.side != me && game.started) game.undo()
        board.fresh(); refresh(); save(); syncClock()
    }
    private var hinting = false
    private fun hint() {
        if (!yours || hinting) return
        val g = game; val at = g.save()
        hinting = true; refresh()
        aside({ Thinker(Chess.load(at)!!.board).best(9, 2000) }) { best ->
            hinting = false; refresh()
            if (game === g && g.save() == at) best.getOrNull()?.let(board::suggest)
        }
    }

    private fun refresh() {
        val g = game
        undo.isEnabled = canUndo
        val last = g.written.lastOrNull()
        status.text = when {
            g.end != null -> result()
            thinking || hinting -> "Thinking..."
            both -> (if (g.board.side > 0) "White's" else "Black's") + " turn" + (if (g.check) ": check!" else "")
            g.board.side == me -> (if (last != null) "$last\n" else "") + if (g.check) "Check! Your turn" else "Your turn"
            else -> "The phone's turn"
        }
        board.invalidate()
    }
    private fun result(): String {
        val g = game
        return if (g.end != Chess.End.MATE) "A draw" else if (both) (if (g.board.side < 0) "White won" else "Black won") else if (g.board.side == me) "You lost" else "You won!"
    }
    private fun finished() {
        refresh()
        val g = game
        if (g.counted) return
        g.counted = true
        if (!both) { val kind = "$easiest"; if (g.end == Chess.End.MATE) record(g.board.side != me, kind) else put { add("draws", kind) } }
        save()
        ask("Chess", "${g.end!!.text}. ${result()}${if (result().endsWith("!")) "" else "."}\n\nPlay another game?") { fresh(if (both) 0 else me) }
    }

    private val gameMenu = listOf(
        Item("New, playing white") { fresh(1) }, Item("New, playing black") { fresh(-1) }, Item("New, for two players") { fresh(0) }, null,
        Item("Undo", can = { canUndo }) { undo() }, Item("Hint", can = { yours }) { hint() }, null,
        Item("Statistics...") {
            showBest("Statistics", { listOf(listOf("Level", "", "Won", "Lost", "Drawn")) + Thinker.LEVELS.map { n -> listOf("$n", "", "${got("wins", "$n")}", "${got("losses", "$n")}", "${got("draws", "$n")}") } }) {
                put { for (n in Thinker.LEVELS) for (what in listOf("wins", "losses", "draws", "run", "bestRun", "worstRun")) remove("$what.$n") }
            }
        }, null,
        Item("Exit") { finish() },
    )
    private val boardMenu = listOf(
        Item("Moves so far...", can = { game.started }) { tell("Moves so far", game.written.chunked(2).withIndex().joinToString("\n") { (n, m) -> "${n + 1}.  ${m.joinToString("   ")}" }) },
        Item("Turn the board round") { put { putBoolean("turned", !p.getBoolean("turned", false)) }; board.fresh() },
        Item("Show where a piece can go", { dots }) { put { putBoolean("dots", !dots) }; board.invalidate() },
    )
    override val dots get() = p.getBoolean("dots", true)
    private val helpMenu = listOf(
        Item("How to play") {
            guide("Trap the other king: checkmate it, so that it is under attack and can't get away.",
                "Move" to "Drag a piece, or tap it and then where it should go. The dots show where it can.",
                "Castling" to "Move the king two squares towards the rook.",
                "Pawns" to "At the far side a pawn turns into a queen, rook, bishop or knight, whichever you choose.",
                "Level" to "1 makes plenty of mistakes. 10 thinks for some seconds and is hard to beat.",
                "Hint" to "Shows a good move.",
                "Undo" to "Takes back your last move and the phone's answer.",
                end = "It is a draw if a side can't move but isn't in check, if the same position comes up three times, after fifty moves each with no capture or pawn move, or if neither side has enough left to win.")
        },
        Item("How the pieces move") {
            guide("White goes first. Pieces capture by moving onto another. Only knights can jump.",
                "Pawn" to "One square forward, or two from where it starts. It captures one square cornerwise. If a pawn goes two squares and lands beside yours, you can take it on your next move as if it had gone one.",
                "Knight" to "Two squares one way and one to the side.", "Bishop" to "Any distance cornerwise.", "Rook" to "Any distance straight.",
                "Queen" to "Any distance, straight or cornerwise.", "King" to "One square any way, but never into attack.")
        }, null,
        Item("About Chess...") { about("Chess", Program.CHESS, "A phone-sized tribute to the Chess that came in a Windows Entertainment Pack, and Chess Titans after it. The phone's play was written for this app. Unofficial, and not connected with Microsoft.") },
    )
    private companion object { val NAMES = listOf("", "Pawn", "Knight", "Bishop", "Rook", "Queen", "King") }
}

/** The board, with a line above and below it, or on either side, for who is playing and what they have taken. */
@SuppressLint("ViewConstructor")
class ChessView(k: Kit, private val host: Host) : Scene(k) {
    interface Host {
        val game: Chess; val both: Boolean; val me: Int; val yours: Boolean; val dots: Boolean
        /** The side at the bottom of the screen. */
        val bottom: Int
        /** A move was made, by dragging if [from] says where the piece was let go. */
        fun played(m: Int, from: Pair<Float, Float>?)
        fun grown(moves: List<Int>, from: Pair<Float, Float>?)
    }
    private val game get() = host.game
    private val cell get() = (if (side) min((height - k.dp(10)) / 8, (width - k.dp(220)) / 8) else min((width - k.dp(8)) / 8, (height - k.dp(92)) / 8)).coerceIn(1, k.dp(96))
    private val boardX get() = (width - 8 * cell) / 2
    private val boardY get() = (height - 8 * cell) / 2
    fun middle(sq: Int): Pair<Float, Float> {
        val f = sq and 7; val r = sq shr 4; val up = host.bottom > 0
        return boardX + ((if (up) f else 7 - f) + .5f) * cell to boardY + ((if (up) r else 7 - r) + .5f) * cell
    }
    private fun square(x: Float, y: Float): Int {
        val f = Math.floor(((x - boardX) / cell).toDouble()).toInt(); val r = Math.floor(((y - boardY) / cell).toDouble()).toInt()
        return if (f !in 0..7 || r !in 0..7) -1 else if (host.bottom > 0) r * 16 + f else (7 - r) * 16 + 7 - f
    }

    /* ---------- Moving ---------- */

    private class Glide(val x: Float, val y: Float, val at: Long, val ms: Long)
    private val glides = mutableMapOf<Int, Glide>()
    var restsAt = 0L; private set
    fun fresh() { glides.clear(); restsAt = 0; chosen = -1; held = -1; idea = 0; invalidate() }
    fun moved(m: Int, from: Pair<Float, Float>?) {
        val now = SystemClock.uptimeMillis(); val ms = if (from == null) 220L else 90L
        chosen = -1; idea = 0; glides.clear()
        val a = Board.source(m); val b = Board.target(m)
        (from ?: middle(a)).let { (x, y) -> glides[b] = Glide(x, y, now, ms) }
        if (Board.kind(m) == Board.CASTLE) middle(if (b > a) b + 1 else b - 2).let { (x, y) -> glides[(a + b) / 2] = Glide(x, y, now, 220) }
        restsAt = now + 220
        invalidate()
    }
    private var idea = 0
    private var ideaAt = 0L
    fun suggest(m: Int) { idea = m; ideaAt = SystemClock.uptimeMillis(); invalidate() }

    private var chosen = -1
    private var held = -1
    private var wasChosen = false
    private var dragging = false
    private var downX = 0f; private var downY = 0f; private var atX = 0f; private var atY = 0f
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val lift get() = cell * .55f
    private fun go(from: Int, to: Int, at: Pair<Float, Float>?): Boolean {
        val all = game.from(from).filter { Board.target(it) == to }
        if (all.isEmpty()) return false
        chosen = -1
        if (all.size > 1) host.grown(all, at) else host.played(all[0], at)
        return true
    }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        atX = e.x; atY = e.y
        val sq = square(e.x, e.y)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; dragging = false; held = -1
                if (host.yours && sq >= 0) {
                    if (chosen >= 0 && go(chosen, sq, null)) { invalidate(); return true }
                    wasChosen = chosen == sq
                    if (game.board.at[sq] * game.board.side > 0) { held = sq; chosen = sq } else chosen = -1
                }
            }
            MotionEvent.ACTION_MOVE -> if (held >= 0 && !dragging && hypot(e.x - downX, e.y - downY) > slop) dragging = true
            MotionEvent.ACTION_UP -> {
                if (held >= 0) {
                    val from = held
                    held = -1
                    // The square is the one under the finger, not under the lifted piece.
                    if (dragging) { if (!host.yours || sq < 0 || !go(from, sq, e.x to e.y - lift)) { glides[from] = Glide(e.x, e.y - lift, SystemClock.uptimeMillis(), 140); if (sq != from) chosen = -1 } }
                    else if (wasChosen) chosen = -1
                }
                dragging = false
            }
            MotionEvent.ACTION_CANCEL -> { held = -1; dragging = false; chosen = -1 }
        }
        invalidate()
        return true
    }

    /* ---------- Drawing ---------- */

    private val pieces = HashMap<Int, Bitmap>()
    /** A picture of a piece, white if it is more than nothing. */
    fun piece(p: Int, size: Int): Bitmap = pieces.getOrPut(size * 16 + p + 6) {
        if (pieces.size > 60) pieces.clear()
        Bitmap.createBitmap(max(1, size), max(1, size), Bitmap.Config.ARGB_8888).also { ChessArt.draw(Canvas(it), abs(p), p > 0, size.toFloat()) }
    }
    private fun Canvas.put(p: Int, x: Float, y: Float, size: Int) = drawBitmap(piece(p, size), x - size / 2f, y - size / 2f, null)

    override fun onDraw(c: Canvas) {
        c.drawColor(0xFF006060.toInt())
        val g = game; val s = cell; val now = SystemClock.uptimeMillis(); val x0 = boardX.toFloat(); val y0 = boardY.toFloat(); val e = k.dp(2)
        c.fill(x0 - e, y0 - e, x0 + 8 * s + e, y0 + 8 * s + e, Color.BLACK)
        val last = g.moves.lastOrNull()
        val from = if (dragging) held else chosen
        val goes = if (from >= 0 && host.yours) g.from(from).map { Board.target(it) }.toSet() else emptySet()
        val over = if (dragging) square(atX, atY) else -1
        val king = if (g.check) g.board.king(g.board.side) else -1
        if (idea != 0 && now - ideaAt > 3000) idea = 0
        for (r in 0..7) for (f in 0..7) {
            val sq = r * 16 + f; val (mx, my) = middle(sq); val h = s / 2f; val dark = (r + f) % 2 == 1
            c.fill(mx - h, my - h, mx + h, my + h, if (dark) 0xFFB07848.toInt() else 0xFFF0DCB4.toInt())
            if (last != null && (sq == Board.source(last) || sq == Board.target(last))) c.fill(mx - h, my - h, mx + h, my + h, 0x70FFF000)
            if (sq == from) c.fill(mx - h, my - h, mx + h, my + h, 0x9040C040.toInt())
            if (sq == king) c.fill(mx - h, my - h, mx + h, my + h, 0xA0FF2020.toInt())
            if (idea != 0 && (sq == Board.source(idea) || sq == Board.target(idea))) c.fill(mx - h, my - h, mx + h, my + h, 0xA03080FF.toInt())
            if (sq == over && sq in goes) { paint.style = Paint.Style.STROKE; paint.strokeWidth = k.dp(3).toFloat(); paint.color = 0xFF208020.toInt(); c.drawRect(mx - h + e, my - h + e, mx + h - e, my + h - e, paint); paint.style = Paint.Style.FILL }
            // The names of the lines, small, in the corners along two sides.
            val ink = if (dark) 0xFFF0DCB4.toInt() else 0xFF906030.toInt(); val size = min(11f, s / k.dp(1) * .24f)
            if (my + h > y0 + 7.5f * s) c.words("${'a' + f}", mx + h - k.dp(2), my + h - k.dp(3), size, ink, Paint.Align.RIGHT)
            if (mx - h < x0 + .5f * s) c.words("${8 - r}", mx - h + k.dp(2), my - h + k.dp(size), size, ink, Paint.Align.LEFT)
        }
        var busy = idea != 0
        val above = mutableListOf<() -> Unit>()
        for (r in 0..7) for (f in 0..7) {
            val sq = r * 16 + f; val p = g.board.at[sq]
            if (p == 0 || dragging && sq == held) continue
            val (x, y) = middle(sq)
            val glide = glides[sq]?.takeIf { now - it.at < it.ms } ?: null.also { glides.remove(sq) }
            if (glide == null) c.put(p, x, y, s) else {
                busy = true
                val t = (1 - (now - glide.at).toFloat() / glide.ms).let { it * it }
                above += { c.put(p, x + (glide.x - x) * t, y + (glide.y - y) * t, s) }
            }
        }
        if (host.dots) for (sq in goes) middle(sq).let { (x, y) ->
            if (g.board.at[sq] == 0) { paint.style = Paint.Style.FILL; paint.color = 0xC0208020.toInt(); c.drawCircle(x, y, s * .14f, paint) }
            else { paint.style = Paint.Style.STROKE; paint.strokeWidth = s * .08f; paint.color = 0xC0208020.toInt(); c.drawCircle(x, y, s * .44f, paint); paint.style = Paint.Style.FILL }
        }
        above.forEach { it() }
        person(c, -host.bottom); person(c, host.bottom)
        if (dragging && held >= 0) c.put(g.board.at[held], atX, atY - lift, s * 5 / 4)
        if (busy) postInvalidateOnAnimation()
    }
    /** Who has these pieces, what they have taken, and by how much they are ahead. */
    private fun person(c: Canvas, who: Int) {
        val g = game; val low = who == host.bottom
        val name = if (host.both) (if (who > 0) "White" else "Black") else if (who == host.me) "You" else "The phone"
        val turn = g.board.side == who && g.end == null
        val taken = g.lost(-who)
        val ahead = (g.board.at.filterIndexed { sq, _ -> sq and 0x88 == 0 }.sumOf { WORTH[abs(it)] * (if (it > 0) 1 else -1) }) * who
        val small = k.dp(22)
        if (side) {
            val x0 = if (low) boardX + 8 * cell + k.dp(10) else k.dp(10); val wide = boardX - k.dp(20); val y = k.dp(24).toFloat()
            c.words(name, x0.toFloat(), y, 17, if (turn) 0xFFFFFF00.toInt() else Color.WHITE, Paint.Align.LEFT)
            if (ahead > 0) c.words("+$ahead", x0.toFloat() + wide, y, 14, 0xFFC0FFC0.toInt(), Paint.Align.RIGHT)
            val per = max(1, wide / small)
            taken.forEachIndexed { n, t -> c.put(-who * t, x0 + small * (n % per + .5f), y + k.dp(12) + small * (n / per + .5f), small) }
        } else {
            val y = if (low) boardY + 8 * cell + k.dp(22) else boardY - k.dp(22)
            val x = boardX + k.dp(6)
            c.words(name, x.toFloat(), y + k.dp(6).toFloat(), 17, if (turn) 0xFFFFFF00.toInt() else Color.WHITE, Paint.Align.LEFT)
            val from = x + k.dp(92); val right = boardX + 8 * cell - k.dp(if (ahead > 0) 40 else 8)
            val apart = min(small * .72f, (right - from - small).toFloat() / max(1, taken.size - 1))
            taken.forEachIndexed { n, t -> c.put(-who * t, from + small / 2f + n * apart, y.toFloat(), small) }
            if (ahead > 0) c.words("+$ahead", (boardX + 8 * cell - k.dp(6)).toFloat(), y + k.dp(6).toFloat(), 14, 0xFFC0FFC0.toInt(), Paint.Align.RIGHT)
        }
    }
    private companion object { val WORTH = intArrayOf(0, 1, 3, 3, 5, 9, 0) }
}

/** The chess pieces, drawn as shapes in a square that is 1 by 1. */
object ChessArt {
    private fun shape(vararg p: Float) = Path().apply { moveTo(p[0], p[1]); for (n in 2 until p.size step 2) lineTo(p[n], p[n + 1]); close() }
    private fun foot(wide: Float = .27f) = Path().apply { addRoundRect(.5f - wide, .78f, .5f + wide, .9f, .04f, .04f, Path.Direction.CW) }
    private fun ball(x: Float, y: Float, r: Float) = Path().apply { addCircle(x, y, r, Path.Direction.CW) }
    /** Each piece is several shapes, the furthest back first. */
    private val SHAPES: Map<Int, List<Path>> = mapOf(
        Board.PAWN to listOf(Path().apply { moveTo(.43f, .46f); quadTo(.42f, .66f, .3f, .79f); lineTo(.7f, .79f); quadTo(.58f, .66f, .57f, .46f); close() }, shape(.36f, .44f, .64f, .44f, .6f, .51f, .4f, .51f), ball(.5f, .32f, .13f), foot(.23f)),
        Board.ROOK to listOf(shape(.35f, .4f, .65f, .4f, .69f, .79f, .31f, .79f), shape(.26f, .17f, .37f, .17f, .37f, .25f, .445f, .25f, .445f, .17f, .555f, .17f, .555f, .25f, .63f, .25f, .63f, .17f, .74f, .17f, .74f, .33f, .67f, .42f, .33f, .42f, .26f, .33f), foot()),
        Board.BISHOP to listOf(shape(.42f, .62f, .58f, .62f, .68f, .79f, .32f, .79f), Path().apply { moveTo(.5f, .16f); cubicTo(.66f, .28f, .76f, .46f, .61f, .62f); lineTo(.39f, .62f); cubicTo(.24f, .46f, .34f, .28f, .5f, .16f); close() }, shape(.35f, .6f, .65f, .6f, .62f, .67f, .38f, .67f), ball(.5f, .14f, .045f), foot()),
        Board.QUEEN to listOf(shape(.28f, .79f, .13f, .32f, .3f, .55f, .32f, .22f, .43f, .52f, .5f, .18f, .57f, .52f, .68f, .22f, .7f, .55f, .87f, .32f, .72f, .79f), ball(.13f, .29f, .045f), ball(.32f, .19f, .045f), ball(.5f, .15f, .045f), ball(.68f, .19f, .045f), ball(.87f, .29f, .045f), foot(.29f)),
        Board.KING to listOf(shape(.47f, .07f, .53f, .07f, .53f, .13f, .59f, .13f, .59f, .19f, .53f, .19f, .53f, .32f, .47f, .32f, .47f, .19f, .41f, .19f, .41f, .13f, .47f, .13f),
            Path().apply { moveTo(.29f, .79f); cubicTo(.2f, .64f, .08f, .55f, .16f, .41f); cubicTo(.25f, .29f, .42f, .34f, .5f, .47f); cubicTo(.58f, .34f, .75f, .29f, .84f, .41f); cubicTo(.92f, .55f, .8f, .64f, .71f, .79f); close() },
            Path().apply { moveTo(.5f, .29f); quadTo(.61f, .4f, .5f, .58f); quadTo(.39f, .4f, .5f, .29f); close() }, foot(.29f)),
        Board.KNIGHT to listOf(Path().apply {
            moveTo(.33f, .79f); cubicTo(.33f, .66f, .5f, .6f, .49f, .48f); quadTo(.42f, .53f, .37f, .54f); lineTo(.3f, .62f); lineTo(.21f, .6f); lineTo(.17f, .51f)
            lineTo(.3f, .32f); quadTo(.31f, .26f, .37f, .22f); lineTo(.36f, .11f); lineTo(.47f, .19f); cubicTo(.72f, .2f, .8f, .5f, .74f, .79f); close()
        }, foot()),
    )
    private val LINES: Map<Int, List<Path>> = mapOf(
        Board.ROOK to listOf(Path().apply { moveTo(.35f, .47f); lineTo(.65f, .47f) }),
        Board.BISHOP to listOf(Path().apply { moveTo(.5f, .32f); lineTo(.5f, .5f); moveTo(.41f, .41f); lineTo(.59f, .41f) }),
        Board.QUEEN to listOf(Path().apply { moveTo(.29f, .69f); quadTo(.5f, .63f, .71f, .69f) }),
        Board.KING to listOf(Path().apply { moveTo(.28f, .7f); quadTo(.5f, .63f, .72f, .7f) }),
        Board.KNIGHT to listOf(Path().apply { moveTo(.54f, .27f); cubicTo(.65f, .36f, .67f, .54f, .64f, .72f) }, Path().apply { addCircle(.37f, .33f, .02f, Path.Direction.CW) }),
    )
    fun draw(c: Canvas, kind: Int, white: Boolean, size: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
        c.save(); c.scale(size, size)
        for (s in SHAPES.getValue(kind)) {
            p.style = Paint.Style.FILL; p.color = if (white) 0xFFFFFCF0.toInt() else 0xFF303030.toInt(); c.drawPath(s, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = .032f; p.color = Color.BLACK; c.drawPath(s, p)
        }
        p.strokeWidth = .028f; p.color = if (white) Color.BLACK else 0xFFE0E0E0.toInt()
        LINES[kind]?.forEach { c.drawPath(it, p) }
        // A black piece needs a little light to stand out from a dark square.
        if (!white) { p.strokeWidth = .02f; p.color = 0xFF909090.toInt(); c.drawLine(.5f - .2f, .81f, .5f + .2f, .81f, p) }
        c.restore()
    }
}
