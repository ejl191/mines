package io.github.ejl191.mines

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * A chess position, and the moves from it. Squares are 0 to 127 with 16 to a line, a8 first, so that a square is on the board if it has no bit of 0x88.
 * Pieces are 1 to 6 for a pawn, knight, bishop, rook, queen and king, and black's are negative.
 */
class Board {
    val at = IntArray(128)
    /** 1 for white, -1 for black. */
    var side = 1; private set
    private var castles = 0
    private var passing = -1
    /** Moves by each side since a capture or a pawn move. */
    var quiet = 0; private set
    private val kings = IntArray(2)
    var key = 0L; private set
    /** How good the position is for white, early and late in the game, and how many pieces are left. */
    private var early = 0
    private var late = 0
    private var phase = 0

    private val past = LongArray(2048)
    private val keys = LongArray(2048)
    private val taken = IntArray(2048)
    private var n = 0

    private fun put(sq: Int, p: Int) {
        at[sq] = p; key = key xor ZOBRIST[(p + 6) * 128 + sq]
        val t = abs(p); val c = if (p > 0) 1 else -1; val s = if (p > 0) sq else sq xor 0x70
        early += c * EARLY[t][s]; late += c * LATE[t][s]; phase += PHASE[t]
        if (t == KING) kings[if (p > 0) 0 else 1] = sq
    }
    private fun lift(sq: Int) {
        val p = at[sq]
        at[sq] = 0; key = key xor ZOBRIST[(p + 6) * 128 + sq]
        val t = abs(p); val c = if (p > 0) 1 else -1; val s = if (p > 0) sq else sq xor 0x70
        early -= c * EARLY[t][s]; late -= c * LATE[t][s]; phase -= PHASE[t]
    }
    fun king(who: Int) = kings[if (who > 0) 0 else 1]
    fun inCheck(who: Int = side) = attacked(king(who), -who)

    fun attacked(sq: Int, by: Int): Boolean {
        // A white pawn attacks up the board, towards smaller numbers.
        for (d in PAWNS) { val f = sq + by * 16 + d; if (f and 0x88 == 0 && at[f] == by * PAWN) return true }
        for (d in KNIGHTS) { val f = sq + d; if (f and 0x88 == 0 && at[f] == by * KNIGHT) return true }
        for (n in 0..7) {
            val d = LINES[n]; var f = sq + d; var first = true
            while (f and 0x88 == 0) {
                val p = at[f] * by
                if (at[f] != 0) { if (p == QUEEN || p == (if (n < 4) ROOK else BISHOP) || first && p == KING) return true; break }
                f += d; first = false
            }
        }
        return false
    }

    /** Every move that the pieces could make, some of which may leave the king in check. */
    fun moves(out: IntArray, captures: Boolean = false): Int {
        var c = 0
        fun add(from: Int, to: Int, kind: Int = 0) { out[c++] = from or (to shl 7) or (kind shl 14) }
        for (sq in 0..119) {
            if (sq and 0x88 != 0) continue
            val p = at[sq] * side
            if (p <= 0) continue
            when (p) {
                PAWN -> {
                    val on = sq - 16 * side
                    val last = on shr 4 == (if (side > 0) 0 else 7)
                    if (at[on] == 0) {
                        if (last) { add(sq, on, QUEEN); if (!captures) { add(sq, on, KNIGHT); add(sq, on, ROOK); add(sq, on, BISHOP) } }
                        else if (!captures) {
                            add(sq, on)
                            if (sq shr 4 == (if (side > 0) 6 else 1) && at[on - 16 * side] == 0) add(sq, on - 16 * side, DOUBLE)
                        }
                    }
                    for (d in PAWNS) {
                        val to = on + d
                        if (to and 0x88 != 0) continue
                        if (at[to] * side < 0) { if (last) { add(sq, to, QUEEN); add(sq, to, KNIGHT); add(sq, to, ROOK); add(sq, to, BISHOP) } else add(sq, to) }
                        else if (to == passing) add(sq, to, PASSING)
                    }
                }
                KNIGHT -> for (d in KNIGHTS) { val to = sq + d; if (to and 0x88 == 0 && (if (captures) at[to] * side < 0 else at[to] * side <= 0)) add(sq, to) }
                KING -> {
                    for (d in LINES) { val to = sq + d; if (to and 0x88 == 0 && (if (captures) at[to] * side < 0 else at[to] * side <= 0)) add(sq, to) }
                    if (!captures) {
                        val short = if (side > 0) 1 else 4
                        if (castles and short != 0 && at[sq + 1] == 0 && at[sq + 2] == 0 && !attacked(sq, -side) && !attacked(sq + 1, -side)) add(sq, sq + 2, CASTLE)
                        if (castles and (short shl 1) != 0 && at[sq - 1] == 0 && at[sq - 2] == 0 && at[sq - 3] == 0 && !attacked(sq, -side) && !attacked(sq - 1, -side)) add(sq, sq - 2, CASTLE)
                    }
                }
                else -> for (n in (if (p == BISHOP) 4 else 0)..(if (p == ROOK) 3 else 7)) {
                    val d = LINES[n]; var to = sq + d
                    while (to and 0x88 == 0) {
                        if (at[to] == 0) { if (!captures) add(sq, to) } else { if (at[to] * side < 0) add(sq, to); break }
                        to += d
                    }
                }
            }
        }
        return c
    }

    /** Make a move, or put it back and say false if it would leave the king in check. */
    fun make(m: Int): Boolean {
        val from = source(m); val to = target(m); val kind = kind(m)
        val p = at[from]
        past[n] = (castles.toLong() shl 40) or ((passing + 1).toLong() shl 20) or quiet.toLong()
        keys[n] = key
        val dead = if (kind == PASSING) to + 16 * side else to
        taken[n++] = at[dead]
        quiet = if (at[dead] != 0 || abs(p) == PAWN) 0 else quiet + 1
        if (at[dead] != 0) lift(dead)
        lift(from); put(to, if (kind in KNIGHT..QUEEN) kind * side else p)
        if (kind == CASTLE) { val r = if (to > from) to + 1 else to - 2; val rook = at[r]; lift(r); put((from + to) / 2, rook) }
        key = key xor RIGHTS[castles] xor (if (passing >= 0) FILES[passing and 7] else 0)
        castles = castles and KEEPS[from] and KEEPS[to]
        passing = if (kind == DOUBLE) (from + to) / 2 else -1
        key = key xor RIGHTS[castles] xor (if (passing >= 0) FILES[passing and 7] else 0) xor BLACK
        side = -side
        if (attacked(king(-side), side)) { undo(m); return false }
        return true
    }
    fun undo(m: Int) {
        val from = source(m); val to = target(m); val kind = kind(m)
        side = -side
        val p = if (kind in KNIGHT..QUEEN) PAWN * side else at[to]
        lift(to); put(from, p)
        if (kind == CASTLE) { val r = if (to > from) to + 1 else to - 2; val mid = (from + to) / 2; val rook = at[mid]; lift(mid); put(r, rook) }
        val dead = taken[--n]
        if (dead != 0) put(if (kind == PASSING) to + 16 * side else to, dead)
        val b = past[n]
        castles = (b shr 40).toInt(); passing = ((b shr 20) and 0xFFFFF).toInt() - 1; quiet = (b and 0xFFFFF).toInt()
        key = keys[n]
    }
    /** Let the other side go twice. Only for looking ahead. */
    fun pass() {
        past[n] = (castles.toLong() shl 40) or ((passing + 1).toLong() shl 20) or quiet.toLong(); keys[n] = key; taken[n++] = 0
        if (passing >= 0) key = key xor FILES[passing and 7]
        passing = -1; key = key xor BLACK; side = -side; quiet++
    }
    fun unpass() { side = -side; val b = past[--n]; castles = (b shr 40).toInt(); passing = ((b shr 20) and 0xFFFFF).toInt() - 1; quiet = (b and 0xFFFFF).toInt(); key = keys[n] }

    fun legal(): List<Int> { val all = IntArray(256); return (0 until moves(all)).map { all[it] }.filter { m -> make(m).also { if (it) undo(m) } } }
    /** How often this position has been on the board before, going back [far] moves. */
    fun seen(far: Int = quiet): Int { var c = 0; var i = n - 2; while (i >= 0 && i >= n - far) { if (keys[i] == key) c++; i -= 2 }; return c }
    /** Neither side has enough left to win with. */
    val bare: Boolean get() {
        val left = at.indices.filter { it and 0x88 == 0 && at[it] != 0 && abs(at[it]) != KING }
        if (left.size <= 1) return left.all { abs(at[it]) in KNIGHT..BISHOP }
        return left.all { abs(at[it]) == BISHOP } && left.map { ((it shr 4) + (it and 7)) % 2 }.distinct().size == 1
    }
    /** Something other than pawns, for the side to move. */
    fun pieces() = at.any { it * side in KNIGHT..QUEEN }

    /** How good the position is for the side to move, in hundredths of a pawn. */
    fun worth(): Int {
        var e = early; var l = late
        // How many pawns each side has on each file, and how far on the furthest is.
        for (i in 0..7) { mine[i] = 0; theirs[i] = 0; front[i] = 7; back[i] = 0 }
        var whites = 0; var blacks = 0
        for (sq in 0..119) {
            if (sq and 0x88 != 0) continue
            when (at[sq]) {
                PAWN -> { val f = sq and 7; mine[f]++; back[f] = max(back[f], sq shr 4) }
                -PAWN -> { val f = sq and 7; theirs[f]++; front[f] = min(front[f], sq shr 4) }
                BISHOP -> whites++; -BISHOP -> blacks++
            }
        }
        for (sq in 0..119) {
            if (sq and 0x88 != 0) continue
            val f = sq and 7; val r = sq shr 4
            when (at[sq]) {
                PAWN -> {
                    if (mine[f] > 1) { e -= 6; l -= 12 }
                    if ((f == 0 || mine[f - 1] == 0) && (f == 7 || mine[f + 1] == 0)) { e -= 10; l -= 12 }
                    if ((max(0, f - 1)..min(7, f + 1)).all { theirs[it] == 0 || front[it] >= r }) { e += PASSED[7 - r] / 2; l += PASSED[7 - r] }
                }
                -PAWN -> {
                    if (theirs[f] > 1) { e += 6; l += 12 }
                    if ((f == 0 || theirs[f - 1] == 0) && (f == 7 || theirs[f + 1] == 0)) { e += 10; l += 12 }
                    if ((max(0, f - 1)..min(7, f + 1)).all { mine[it] == 0 || back[it] <= r }) { e -= PASSED[r] / 2; l -= PASSED[r] }
                }
                ROOK -> if (mine[f] == 0) e += if (theirs[f] == 0) 24 else 12
                -ROOK -> if (theirs[f] == 0) e -= if (mine[f] == 0) 24 else 12
            }
        }
        // Two bishops are worth more together.
        if (whites > 1) { e += 25; l += 40 }
        if (blacks > 1) { e -= 25; l -= 40 }
        val p = min(phase, 24)
        return ((e * p + l * (24 - p)) / 24) * side + 8
    }
    private val mine = IntArray(8); private val theirs = IntArray(8)
    private val front = IntArray(8); private val back = IntArray(8)

    companion object {
        const val PAWN = 1; const val KNIGHT = 2; const val BISHOP = 3; const val ROOK = 4; const val QUEEN = 5; const val KING = 6
        /** What is special about a move, if it is not what a pawn turns into. */
        private const val DOUBLE = 6; private const val PASSING = 7; const val CASTLE = 1
        fun source(m: Int) = m and 127
        fun target(m: Int) = (m shr 7) and 127
        fun kind(m: Int) = m shr 14
        /** What a pawn turns into, or 0. */
        fun turns(m: Int) = kind(m).let { if (it in KNIGHT..QUEEN) it else 0 }
        fun isPassing(m: Int) = kind(m) == PASSING
        fun name(sq: Int) = "${'a' + (sq and 7)}${8 - (sq shr 4)}"
        fun text(m: Int) = name(source(m)) + name(target(m)) + (if (turns(m) > 0) " nbrq"[turns(m) - 1] else "")

        private val PAWNS = intArrayOf(-1, 1)
        private val KNIGHTS = intArrayOf(-33, -31, -18, -14, 14, 18, 31, 33)
        private val LINES = intArrayOf(-16, 16, -1, 1, -17, -15, 15, 17)
        val VALUE = intArrayOf(0, 100, 320, 335, 500, 960, 0)
        private val PHASE = intArrayOf(0, 0, 1, 1, 2, 4, 0)
        private val PASSED = intArrayOf(0, 5, 10, 22, 42, 75, 120, 0)
        private val KEEPS = IntArray(128) { when (it) { 0x74 -> 12; 0x77 -> 14; 0x70 -> 13; 0x04 -> 3; 0x07 -> 11; 0x00 -> 7; else -> 15 } }
        private val random = Random(20_231)
        private val ZOBRIST = LongArray(13 * 128) { random.nextLong() }
        private val RIGHTS = LongArray(16) { random.nextLong() }
        private val FILES = LongArray(8) { random.nextLong() }
        private val BLACK = random.nextLong()

        /** How much a piece is worth on each square, seen from white's side: in the middle of the board for most of them. */
        private fun table(late: Boolean) = Array(7) { t -> IntArray(128) { sq ->
            val f = sq and 7; val r = 7 - (sq shr 4)
            if (sq and 0x88 != 0 || t == 0) return@IntArray 0
            // 0 at the edge to 3 in the middle.
            val cf = min(f, 7 - f); val cr = min(r, 7 - r); val mid = cf + cr
            VALUE[t] + when (t) {
                PAWN -> if (late) r * r * 2 - 10 else (r - 1) * 3 + (if (cf == 3) intArrayOf(0, -18, 6, 22, 28, 30, 40, 0)[r] else if (cf == 2) intArrayOf(0, 0, 2, 8, 12, 20, 30, 0)[r] else 0)
                KNIGHT -> mid * 9 - 34 - (if (cf == 0 || cr == 0) 8 else 0) + (if (r in 3..5) 6 else 0)
                BISHOP -> mid * 4 - 10 - (if (r == 0) 10 else 0) + (if (r == 1 && cf == 1) 10 else 0)
                ROOK -> (if (r == 6) 18 else 0) + (if (r == 0 && cf == 3) 8 else 0)
                QUEEN -> if (late) mid * 5 - 12 else mid - 2 - (if (r in 2..5) 2 else 0)
                else -> if (late) mid * 11 - 30 else when (r) { 0 -> intArrayOf(22, 30, 8, -6)[cf] + (if (f == 6 || f == 1) 6 else 0); 1 -> intArrayOf(10, 6, -14, -20)[cf]; else -> -28 - 12 * r - 6 * cf }
            }
        } }
        private val EARLY = table(false)
        private val LATE = table(true)

        const val START = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
        /** Set up a position from its usual one-line description. */
        fun of(fen: String = START) = Board().apply {
            val f = fen.split(' ')
            f[0].split('/').forEachIndexed { r, row -> var x = 0; for (c in row) if (c.isDigit()) x += c - '0' else { val t = " PNBRQK".indexOf(c.uppercaseChar()); put(r * 16 + x++, if (c.isUpperCase()) t else -t) } }
            if (f[1] == "b") { side = -1; key = key xor BLACK }
            castles = f[2].sumOf { c -> when (c) { 'K' -> 1; 'Q' -> 2; 'k' -> 4; 'q' -> 8; else -> 0 }.toInt() }
            key = key xor RIGHTS[castles]
            if (f[3] != "-") { passing = f[3][0] - 'a' + (8 - (f[3][1] - '0')) * 16; key = key xor FILES[passing and 7] }
            quiet = f.getOrNull(4)?.toIntOrNull() ?: 0
        }
    }
}

/** A game of chess: the position, how it came about, and whether it is over. */
class Chess(private val fen: String = Board.START) {
    val board = Board.of(fen)
    private val played = mutableListOf<Int>()
    val moves: List<Int> get() = played
    private val names = mutableListOf<String>()
    /** The moves as they are written down, such as Nf3. */
    val written: List<String> get() = names
    val started get() = played.isNotEmpty()
    var counted = false
    var legal = board.legal(); private set

    enum class End(val text: String) { MATE("Checkmate"), STALEMATE("Stalemate"), REPEATED("The same position three times"), QUIET("Fifty moves without a capture or a pawn move"), BARE("Neither side can win") }
    var end: End? = judge(); private set
    val check get() = board.inCheck()
    private fun judge() = when {
        legal.isEmpty() -> if (board.inCheck()) End.MATE else End.STALEMATE
        board.bare -> End.BARE
        board.quiet >= 100 -> End.QUIET
        board.seen() >= 2 -> End.REPEATED
        else -> null
    }
    private fun changed() { legal = board.legal(); end = judge() }

    fun from(sq: Int) = if (end != null) emptyList() else legal.filter { Board.source(it) == sq }
    fun play(m: Int): Boolean {
        if (end != null || m !in legal) return false
        val name = name(m)
        board.make(m); played += m
        changed()
        names += name + if (end == End.MATE) "#" else if (check) "+" else ""
        return true
    }
    fun play(text: String) = legal.firstOrNull { Board.text(it) == text }?.let(::play) ?: false
    fun undo(): Boolean {
        if (played.isEmpty()) return false
        board.undo(played.removeAt(played.lastIndex)); names.removeAt(names.lastIndex)
        changed()
        return true
    }
    private fun name(m: Int): String {
        val from = Board.source(m); val to = Board.target(m); val t = abs(board.at[from])
        if (Board.kind(m) == Board.CASTLE) return if (to > from) "O-O" else "O-O-O"
        val takes = board.at[to] != 0 || Board.isPassing(m)
        if (t == Board.PAWN) return (if (takes) "${'a' + (from and 7)}x" else "") + Board.name(to) + (if (Board.turns(m) > 0) "=${"  NBRQ"[Board.turns(m)]}" else "")
        // Another of the same kind that could go there has to be told apart.
        val others = legal.filter { Board.target(it) == to && Board.source(it) != from && board.at[Board.source(it)] == board.at[from] }.map { Board.source(it) }
        val which = if (others.isEmpty()) "" else if (others.none { it and 7 == from and 7 }) Board.name(from).take(1) else if (others.none { it shr 4 == from shr 4 }) Board.name(from).drop(1) else Board.name(from)
        return "${"  NBRQK"[t]}$which${if (takes) "x" else ""}${Board.name(to)}"
    }
    /** The pieces that [who] has lost, the most valuable first. */
    fun lost(who: Int): List<Int> {
        val now = IntArray(7); for (p in board.at) if (p * who > 0) now[abs(p)]++
        // Pawns that turned into something are not lost.
        val grown = (Board.KNIGHT..Board.QUEEN).sumOf { max(0, now[it] - FULL[it]) }
        return (Board.QUEEN downTo Board.PAWN).flatMap { t -> List(max(0, FULL[t] - now[t] - if (t == Board.PAWN) grown else 0)) { t } }
    }

    fun save() = "$counted|$fen|${played.joinToString(" ") { Board.text(it) }}"

    companion object {
        private val FULL = intArrayOf(0, 8, 2, 2, 2, 1, 1)
        fun load(s: String?): Chess? = runCatching {
            val (counted, fen, moves) = s!!.split('|')
            Chess(fen).apply { if (moves.isNotEmpty()) for (m in moves.split(' ')) check(play(m)); this.counted = counted.toBoolean() }
        }.getOrNull()
    }
}

/** Chooses the phone's moves, at levels 1 to 10. */
class Thinker(private val b: Board, private val random: Random = Random.Default) {
    /** How far a level looks, how many positions it may try, and how far wrong it may judge a move, in hundredths of a pawn. */
    private class Skill(val depth: Int, val nodes: Int, val slips: Int)
    private var nodes = 0
    private var most = 0
    private var stops = 0L
    private var out = false
    private val lists = Array(MOST) { IntArray(256) }
    private val ranks = Array(MOST) { IntArray(256) }
    private val killers = Array(MOST) { IntArray(2) }
    private val history = IntArray(1 shl 14)
    private val tableKeys = LongArray(TABLE)
    private val table = LongArray(TABLE)

    fun best(level: Int, time: Long = 6000): Int {
        val s = SKILLS[level - 1]
        val moves = b.legal().shuffled(random)
        if (moves.size < 2) return moves.firstOrNull() ?: 0
        most = s.nodes; stops = System.nanoTime() + time * 1_000_000; nodes = 0; out = false
        if (s.slips > 0) {
            // Every move is judged on its own, and then not quite rightly.
            return moves.map { m -> b.make(m); val v = -look(s.depth - 1, -MATE, MATE, 1, level > 2); b.undo(m); m to v + (if (v > MATE - 100) 0 else random.nextInt(-s.slips, s.slips + 1)) }.maxBy { it.second }.first
        }
        var best = moves[0]
        var order = moves
        for (depth in 1..s.depth) {
            var low = -MATE; var now = 0
            for ((n, m) in order.withIndex()) {
                b.make(m)
                var v = if (n == 0) -look(depth - 1, -MATE, -low, 1, true) else -look(depth - 1, -low - 1, -low, 1, true)
                if (n > 0 && v > low && !out) v = -look(depth - 1, -MATE, -low, 1, true)
                b.undo(m)
                if (out) break
                if (v > low) { low = v; now = m }
            }
            if (now != 0) best = now
            if (out || low > MATE - 100 || low < 100 - MATE) break
            order = listOf(best) + (order - best)
        }
        return best
    }

    private fun look(depth: Int, low: Int, high: Int, ply: Int, careful: Boolean): Int {
        if (b.quiet >= 100 || b.seen() > 0) return 0
        val check = b.inCheck()
        if (depth <= 0 && !check) return if (careful) settle(low, high, ply) else b.worth()
        if (ply >= MOST - 1) return b.worth()
        if (++nodes and 1023 == 0 && System.nanoTime() > stops || nodes > most) out = true
        if (out) return 0
        val slot = (b.key and (TABLE - 1L)).toInt()
        var first = 0
        if (tableKeys[slot] == b.key) {
            val t = table[slot]
            first = (t and 0x3FFFFF).toInt()
            val v = ((t shr 32).toInt()).let { if (it > MATE - 200) it - ply else if (it < 200 - MATE) it + ply else it }
            val kind = ((t shr 30) and 3).toInt()
            if ((t shr 22 and 0xFF).toInt() >= depth && (kind == 0 || kind == 1 && v >= high || kind == 2 && v <= low)) return v
        }
        // If the other side could go twice and still be losing, there is no need to look further.
        if (!check && careful && depth >= 3 && high < MATE - 200 && high - low == 1 && b.pieces() && b.worth() >= high) {
            b.pass(); val v = -look(depth - 3 - depth / 5, -high, 1 - high, ply + 1, careful); b.unpass()
            if (out) return 0
            if (v >= high) return high
        }
        val moves = lists[ply]; val n = b.moves(moves)
        rank(moves, n, ply, first)
        var a = low; var best = -MATE; var bestMove = 0; var tried = 0
        for (i in 0 until n) {
            val m = pick(moves, i, n, ply)
            val calm = b.at[Board.target(m)] == 0 && Board.turns(m) == 0
            if (!b.make(m)) continue
            tried++
            val on = depth - 1 + if (check) 1 else 0
            var v: Int
            if (tried == 1) v = -look(on, -high, -a, ply + 1, careful)
            else {
                // Moves that look unlikely get a shorter look first.
                val less = if (depth >= 3 && tried > 4 && calm && !check) 1 + tried / 16 else 0
                v = -look(on - less, -a - 1, -a, ply + 1, careful)
                if (v > a && less > 0) v = -look(on, -a - 1, -a, ply + 1, careful)
                if (v > a && v < high) v = -look(on, -high, -a, ply + 1, careful)
            }
            b.undo(m)
            if (out) return 0
            if (v > best) { best = v; bestMove = m }
            if (v > a) a = v
            if (a >= high) {
                if (calm) {
                    if (killers[ply][0] != m) { killers[ply][1] = killers[ply][0]; killers[ply][0] = m }
                    val h = m and 0x3FFF; history[h] = min(history[h] + depth * depth, 1 shl 20)
                }
                break
            }
        }
        if (tried == 0) return if (check) ply - MATE else 0
        val keep = if (best > MATE - 200) best + ply else if (best < 200 - MATE) best - ply else best
        tableKeys[slot] = b.key
        table[slot] = (keep.toLong() shl 32) or ((if (best >= high) 1L else if (best <= low) 2L else 0L) shl 30) or (max(0, min(depth, 255)).toLong() shl 22) or bestMove.toLong()
        return best
    }
    /** Follow captures until things are quiet. */
    private fun settle(low: Int, high: Int, ply: Int): Int {
        nodes++
        val now = b.worth()
        if (now >= high || ply >= MOST - 1) return now
        var a = max(low, now); var best = now
        val moves = lists[ply]; val n = b.moves(moves, true)
        rank(moves, n, ply, 0)
        for (i in 0 until n) {
            val m = pick(moves, i, n, ply)
            // Not worth it if even a free capture would not be enough.
            if (now + Board.VALUE[abs(b.at[Board.target(m)])] + 200 < a && Board.turns(m) == 0) continue
            if (!b.make(m)) continue
            val v = -settle(-high, -a, ply + 1)
            b.undo(m)
            if (v > best) best = v
            if (v > a) a = v
            if (a >= high) break
        }
        return best
    }
    private fun rank(moves: IntArray, n: Int, ply: Int, first: Int) {
        for (i in 0 until n) {
            val m = moves[i]; val prey = abs(b.at[Board.target(m)])
            ranks[ply][i] = when {
                m == first -> 1 shl 30
                prey != 0 -> (1 shl 25) + Board.VALUE[prey] * 16 - Board.VALUE[abs(b.at[Board.source(m)])] / 10 + (if (prey == Board.KING) 1 shl 26 else 0)
                Board.turns(m) > 0 -> (1 shl 25) + Board.turns(m)
                m == killers[ply][0] -> (1 shl 24) + 1
                m == killers[ply][1] -> 1 shl 24
                else -> history[m and 0x3FFF]
            }
        }
    }
    private fun pick(moves: IntArray, i: Int, n: Int, ply: Int): Int {
        val r = ranks[ply]; var top = i
        for (j in i + 1 until n) if (r[j] > r[top]) top = j
        val m = moves[top]; moves[top] = moves[i]; moves[i] = m
        val v = r[top]; r[top] = r[i]; r[i] = v
        return m
    }

    companion object {
        private const val MATE = 30_000
        private const val MOST = 64
        private const val TABLE = 1 shl 17
        private val SKILLS = listOf(Skill(1, 1 shl 30, 260), Skill(1, 1 shl 30, 120), Skill(1, 1 shl 30, 90), Skill(2, 1 shl 30, 45), Skill(3, 1 shl 30, 25),
            Skill(4, 60_000, 0), Skill(6, 150_000, 0), Skill(8, 400_000, 0), Skill(20, 1_000_000, 0), Skill(40, 1 shl 30, 0))
        val LEVELS = 1..SKILLS.size
    }
}
