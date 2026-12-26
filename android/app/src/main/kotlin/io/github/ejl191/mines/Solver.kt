package io.github.ejl191.mines

/**
 * How many tricks each side takes at Bridge when everyone can see every card and nobody goes wrong.
 *
 * A hand is a Long: 16 bits for each suit, of which the lowest 13 are its cards from the two up to the ace.
 * Players 0 and 2 are one side, 1 and 3 the other. The search asks only whether 0 and 2 can take some number
 * of tricks. What it learns is kept by the shape of the four hands and by who holds the high cards that
 * mattered, so that hands which differ only in small cards share it.
 */
class Solver(size: Int = 1 shl 17) {
    private val hand = LongArray(4)
    private var trump = NONE
    private var weights = PLAIN
    /** Positions looked at, and how many are allowed before giving up. */
    var nodes = 0L; private set
    private var most = Long.MAX_VALUE
    private var end = Long.MAX_VALUE
    class TooLong : RuntimeException(null, null, false, false)

    /** The cards that decided the last answer: every card as high as the lowest of these in its suit mattered. */
    private var why = 0L

    /* What is known: positions with the same shape and leader are chained together. */
    private val cap = size
    private val heads = IntArray(cap * 2)
    private val leads = ByteArray(cap * 2) { -1 }
    private var hint = -1
    private var worked = -1
    private val shapes = LongArray(cap + 1)
    private val next = IntArray(cap + 1)
    private val maskA = LongArray(cap + 1); private val maskB = LongArray(cap + 1)
    private val wordA = LongArray(cap + 1); private val wordB = LongArray(cap + 1)
    private val low = ByteArray(cap + 1); private val high = ByteArray(cap + 1)
    private var used = 0

    private fun forget() { heads.fill(0); used = 0 }

    /** Give up after so many positions or at a time by [System.nanoTime]. */
    fun limit(positions: Long = Long.MAX_VALUE, time: Long = Long.MAX_VALUE) { nodes = 0; most = positions; end = time }

    fun deal(hands: LongArray, trumps: Int) {
        if (trumps != trump) forget()
        trump = trumps
        weights = if (trumps < 4) TRUMPS else PLAIN
        for (p in 0..3) hand[p] = hands[p]
    }

    /** Whether 0 and 2 can take [want] of the tricks left when [lead] leads. */
    fun can(lead: Int, want: Int) = trick(lead, java.lang.Long.bitCount(hand[lead]), want)

    /** How many tricks 0 and 2 take from here when [lead] leads. */
    fun tricks(lead: Int, guess: Int = 6): Int {
        val all = java.lang.Long.bitCount(hand[lead])
        return seek(guess, all) { trick(lead, all, it) }
    }
    private inline fun seek(guess: Int, all: Int, can: (Int) -> Boolean): Int {
        var n = guess.coerceIn(0, all)
        if (n > 0 && !can(n)) { n--; while (n > 0 && !can(n)) n--; return n }
        while (n < all && can(n + 1)) n++
        return n
    }

    /**
     * How many of the tricks left 0 and 2 take, this one included, if [seat] now plays [card]. [table] holds what
     * has been played to the trick, in order, starting with [lead].
     */
    fun after(lead: Int, table: IntArray, count: Int, seat: Int, card: Int, guess: Int): Int {
        var top = -1; var who = lead; var down = 0L
        for (n in 0 until count) { down = down or (1L shl table[n]); if (top < 0 || beats(table[n], top)) { top = table[n]; who = (lead + n) and 3 } }
        val bit = 1L shl card
        val led = if (count == 0) card shr 4 else table[0] shr 4
        if (top < 0 || beats(card, top)) { top = card; who = seat }
        val left = java.lang.Long.bitCount(hand[seat])
        hand[seat] = hand[seat] xor bit
        try {
            val all = hand[0] or hand[1] or hand[2] or hand[3] or down or bit
            return seek(guess, left) { if (count == 3) won(who, top, down or bit, left, it) else follow(count + 1, (seat + 1) and 3, led, top, who, down or bit, left, it, all) }
        } finally { hand[seat] = hand[seat] or bit }
    }

    private fun beats(c: Int, top: Int) = if (c shr 4 == top shr 4) c > top else c shr 4 == trump

    private val quickWhy = LongArray(1)

    /** Tricks that [p] can take at once, straight from the top and then once across to partner, and which cards they rest on. */
    private fun quick(p: Int, all: Long, left: Int, need: Int): Int {
        val mine = hand[p]; val pard = hand[(p + 2) and 3]; val a = hand[(p + 1) and 3]; val b = hand[(p + 3) and 3]
        var total = 0; var theirs = 0; var seen = 0L; var theirsSeen = 0L
        var ruffA = false; var ruffB = false; var cross = false
        var most = left
        for (i in 0..4) {
            // Trumps first, since they decide whether the rest can be ruffed.
            val n = if (i == 0) trump else i - 1
            if (n > 3 || (i > 0 && n == trump)) continue
            val s = n * 16
            val t = suit(all, s)
            if (t == 0) continue
            val m = suit(mine, s); val q = suit(pard, s)
            var safe = 13
            if (i > 0) { if (ruffA) safe = Integer.bitCount(suit(a, s)); if (ruffB) safe = minOf(safe, Integer.bitCount(suit(b, s))) }
            val tops = run(t, m)
            if (i == 0) {
                ruffA = Integer.bitCount(suit(a, s)) > tops; ruffB = Integer.bitCount(suit(b, s)) > tops
                val trumps = Integer.bitCount(q)
                // Partner with nothing but trumps would have to ruff.
                if (trumps > tops) most = minOf(left, tops + left - trumps)
            }
            val got = minOf(tops, safe)
            if (got > 0) {
                val use = minOf(got, need - total)
                total += got; seen = seen or (lowest(t, use).toLong() shl s)
                if (total >= need && need <= most) { quickWhy[0] = seen; return need }
            }
            if (got < tops || q == 0) continue
            val rest = if (tops == 0) t else t and (lowest(t, tops) - 1)
            if (rest == 0) continue
            val more = minOf(run(rest, q), safe - tops, Integer.bitCount(q) - tops)
            if (more > 0) {
                theirs += more; theirsSeen = theirsSeen or (lowest(t, tops + more).toLong() shl s)
                if (Integer.bitCount(m) > tops) cross = true
            }
        }
        if (cross) { total += theirs; seen = seen or theirsSeen }
        quickWhy[0] = seen
        return minOf(total, most)
    }
    private fun suit(h: Long, s: Int) = (h ushr s).toInt() and 0x1FFF
    /** How many of the highest cards of [t] are in [m], from the top. */
    private fun run(t: Int, m: Int): Int {
        val other = t and m.inv()
        return if (other == 0) Integer.bitCount(t and m) else Integer.bitCount(m and (Integer.highestOneBit(other) - 1).inv())
    }
    /** The [n]th highest card of [t], as a bit. */
    private fun lowest(t: Int, n: Int): Int { var m = t; var b = 0; repeat(n) { b = Integer.highestOneBit(m); m = m xor b }; return b }

    /** Whether 0 and 2 can take [want] of the [left] tricks still to come. */
    private fun trick(lead: Int, left: Int, want: Int): Boolean {
        if (want <= 0) { why = 0; return true }
        if (want > left) { why = 0; return false }
        if (++nodes > most || (nodes and 255 == 0L && end != Long.MAX_VALUE && System.nanoTime() > end)) throw TooLong()
        val all = hand[0] or hand[1] or hand[2] or hand[3]
        if (left == 1) return last(lead)
        val ns = lead and 1 == 0

        val q = quick(lead, all, left, if (ns) want else left - want + 1)
        if (ns) { if (q >= want) { why = quickWhy[0]; return true } }
        else if (left - q < want) { why = quickWhy[0]; return false }
        if (trump < 4) {
            // The highest trumps are tricks for whoever holds them, whatever happens.
            val s = trump * 16
            val t = suit(all, s)
            if (t != 0) for (p in 0..3) {
                val n = run(t, suit(hand[p], s))
                if (n > 0) {
                    val need = if (p and 1 == 0) want else left - want + 1
                    if (n >= need) { why = lowest(t, need).toLong() shl s; return p and 1 == 0 }
                    break
                }
            }
        }

        // A side that needs every trick has to keep the lead with the suits whose top cards it holds.
        if (want == left || want == 1) {
            val side = if (want == left) 0 else 1
            if (trump == 4 || all and (0xFFFFL shl (trump * 16)) == 0L) {
                var sum = 0; var lost = 0L
                for (n in 0..3) {
                    val s = n * 16; val t = suit(all, s)
                    if (t == 0) continue
                    val best = Integer.highestOneBit(t)
                    val x = suit(hand[side], s); val y = suit(hand[side + 2], s)
                    if ((x or y) and best != 0) sum += maxOf(Integer.bitCount(x), Integer.bitCount(y)) else lost = lost or (best.toLong() shl s)
                }
                if (sum < left && lost != 0L && !(want == 1 && want == left)) { why = lost; return side == 1 }
            }
        }

        // Who holds each card, from the top of each suit down, two bits a card.
        val w0 = owners(suit(all, 0), 0); val w1 = owners(suit(all, 16), 16); val w2 = owners(suit(all, 32), 32); val w3 = owners(suit(all, 48), 48)
        val a = (w0 shl 26) or w1; val b = (w2 shl 26) or w3
        var shape = (left * 4 + lead).toLong()
        for (p in 0..3) { val h = hand[p]; shape = (((shape shl 4) or bits(h, 0)) shl 8) or (bits(h, 16) shl 4) or bits(h, 32) }
        val slot = ((shape * -0x61c8864680b583ebL) ushr 40).toInt() and (heads.size - 1)
        var e = heads[slot]
        while (e != 0) {
            if (shapes[e] == shape && a and maskA[e] == wordA[e] && b and maskB[e] == wordB[e]) {
                if (low[e] >= want) { why = cards(all, maskA[e], maskB[e]); return true }
                if (high[e] < want) { why = cards(all, maskA[e], maskB[e]); return false }
            }
            e = next[e]
        }

        hint = leads[slot].toInt()
        val ok = follow(0, lead, -1, -1, lead, 0, left, want, all)
        if (ok == ns) leads[slot] = worked.toByte()
        keep(shape, slot, all, a, b, left, want, ok)
        return ok
    }
    private fun bits(h: Long, s: Int) = Integer.bitCount(suit(h, s)).toLong()
    private fun owners(t: Int, s: Int): Long {
        var m = t; var at = 24; var w = 0L
        val h1 = suit(hand[1], s); val h2 = suit(hand[2], s); val h3 = suit(hand[3], s)
        while (m != 0) {
            val c = Integer.highestOneBit(m); m = m xor c
            val p = if (h1 and c != 0) 1L else if (h2 and c != 0) 2L else if (h3 and c != 0) 3L else 0L
            w = w or (p shl at); at -= 2
        }
        return w
    }
    /** The lowest card that counts in each suit, from how much of each word counts. */
    private fun cards(all: Long, a: Long, b: Long): Long {
        var r = 0L
        val n0 = java.lang.Long.bitCount(a ushr 26) / 2; val n1 = java.lang.Long.bitCount(a and 0x3FFFFFF) / 2
        val n2 = java.lang.Long.bitCount(b ushr 26) / 2; val n3 = java.lang.Long.bitCount(b and 0x3FFFFFF) / 2
        if (n0 > 0) r = r or lowest(suit(all, 0), n0).toLong()
        if (n1 > 0) r = r or (lowest(suit(all, 16), n1).toLong() shl 16)
        if (n2 > 0) r = r or (lowest(suit(all, 32), n2).toLong() shl 32)
        if (n3 > 0) r = r or (lowest(suit(all, 48), n3).toLong() shl 48)
        return r
    }
    private fun keep(shape: Long, slot: Int, all: Long, a: Long, b: Long, left: Int, want: Int, ok: Boolean) {
        fun mask(s: Int): Long {
            val w = suit(why, s)
            if (w == 0) return 0
            val n = Integer.bitCount(suit(all, s) and (Integer.lowestOneBit(w) - 1).inv())
            return 0x3FFFFFFL and (0x3FFFFFFL ushr (2 * n)).inv()
        }
        val ma = (mask(0) shl 26) or mask(16); val mb = (mask(32) shl 26) or mask(48)
        var e = heads[slot]
        while (e != 0) {
            if (shapes[e] == shape && maskA[e] == ma && maskB[e] == mb && wordA[e] == a and ma && wordB[e] == b and mb) {
                if (ok) { if (want > low[e]) low[e] = want.toByte() } else if (want <= high[e]) high[e] = (want - 1).toByte()
                return
            }
            e = next[e]
        }
        val at: Int
        if (used == cap) { forget() }
        at = ++used
        shapes[at] = shape; maskA[at] = ma; maskB[at] = mb; wordA[at] = a and ma; wordB[at] = b and mb
        low[at] = if (ok) want.toByte() else 0; high[at] = if (ok) left.toByte() else (want - 1).toByte()
        next[at] = heads[slot]; heads[slot] = at
    }

    private fun last(lead: Int): Boolean {
        var top = -1; var who = lead; var down = 0L
        for (n in 0..3) {
            val p = (lead + n) and 3
            val c = java.lang.Long.numberOfTrailingZeros(hand[p])
            down = down or hand[p]
            if (top < 0 || beats(c, top)) { top = c; who = p }
        }
        why = if (java.lang.Long.bitCount(down and (0xFFFFL shl (top and 48))) > 1) 1L shl top else 0
        return who and 1 == 0
    }

    /** The trick is over and [who] has it with [top]. */
    private fun won(who: Int, top: Int, down: Long, left: Int, want: Int): Boolean {
        val r = trick(who, left - 1, if (who and 1 == 0) want - 1 else want)
        // A card that beat others of its suit mattered for how high it is.
        if (java.lang.Long.bitCount(down and (0xFFFFL shl (top and 48))) > 1) why = why or (1L shl top)
        return r
    }

    private val order = Array(56) { IntArray(13) }
    private val worth = Array(56) { IntArray(13) }

    /** [seat] plays the [n]th card of the trick, after which it goes on. [down] is what is on the table. */
    private fun follow(n: Int, seat: Int, led: Int, top: Int, who: Int, down: Long, left: Int, want: Int, all: Long): Boolean {
        val mine = hand[seat]
        val same = if (n == 0) 0L else mine and (0xFFFFL shl (led * 16))
        var moves = if (same != 0L) same else mine
        val ns = seat and 1 == 0
        val p = weights

        // One of each run of touching cards is enough: the highest, which says least about the rest.
        val depth = left * 4 - n
        val list = order[depth]; val value = worth[depth]
        var count = 0
        while (moves != 0L) {
            val bit = java.lang.Long.lowestOneBit(moves)
            moves = moves xor bit
            val c = java.lang.Long.numberOfTrailingZeros(bit)
            // Is the next card up that is still about also ours?
            if (java.lang.Long.lowestOneBit(all and (0xFFFFL shl (c and 48)) and (bit + bit - 1).inv()) and mine != 0L) continue
            val v = rate(n, seat, c, bit, led, top, who, all, mine, p) + if (n == 0 && c == hint) p[29] else 0
            var i = count++
            while (i > 0 && value[i - 1] < v) { value[i] = value[i - 1]; list[i] = list[i - 1]; i-- }
            value[i] = v; list[i] = c
        }

        var acc = 0L
        // Below these, a suit's cards are all alike.
        var f0 = 0; var f1 = 0; var f2 = 0; var f3 = 0
        for (i in 0 until count) {
            val c = list[i]; val s = c shr 4; val r = c and 15
            if (r < (when (s) { 0 -> f0; 1 -> f1; 2 -> f2; else -> f3 })) continue
            val bit = 1L shl c
            hand[seat] = mine xor bit
            var t = top; var w = who
            if (n == 0 || beats(c, top)) { t = c; w = seat }
            val ok = if (n == 3) won(w, t, down or bit, left, want)
            else follow(n + 1, (seat + 1) and 3, if (n == 0) s else led, t, w, down or bit, left, want, all)
            hand[seat] = mine
            if (ok == ns) { if (n == 0) worked = c; return ok }
            acc = acc or why
            val floor = suit(why, s * 16).let { if (it == 0) 13 else Integer.numberOfTrailingZeros(it) }
            if (floor <= r) {
                // The cards touching this one fail for the same reason, one place lower.
                val t2 = suit(all, s * 16); val m2 = suit(mine, s * 16)
                var x = r; var k = r - 1
                while (k >= 0) { val b = 1 shl k; if (t2 and b != 0) { if (m2 and b != 0) x = k else break }; k-- }
                if (x < r) acc = acc or (1L shl (s * 16 + x))
            }
            when (s) { 0 -> f0 = maxOf(f0, if (r < floor) floor else 0); 1 -> f1 = maxOf(f1, if (r < floor) floor else 0); 2 -> f2 = maxOf(f2, if (r < floor) floor else 0); else -> f3 = maxOf(f3, if (r < floor) floor else 0) }
        }
        why = acc
        return !ns
    }

    /** Which card to look at first: a good guess saves most of the work. */
    private fun rate(n: Int, seat: Int, c: Int, bit: Long, led: Int, top: Int, who: Int, all: Long, mine: Long, p: IntArray): Int {
        val s = c and 48; val r = c and 15
        val rho = suit(hand[(seat + 3) and 3], s); val lho = suit(hand[(seat + 1) and 3], s); val pard = suit(hand[(seat + 2) and 3], s)
        val own = suit(mine, s); val long = Integer.bitCount(own)
        val isTrump = c shr 4 == trump
        if (n == 0) {
            val t = suit(all, s)
            val best = Integer.highestOneBit(t); val second = Integer.highestOneBit(t xor best)
            var v = p[0] * long + p[1] * Integer.bitCount(pard) + p[2] * Integer.bitCount(lho or rho)
            if (own and best != 0) v += if (run(t, own) >= Integer.bitCount(own and (1 shl r) - 1).let { long - it }) p[3] else p[4] - p[5] * r / 4
            else if (pard and best != 0) v += p[6] - p[5] * r / 4
            else if (lho and best != 0) v += p[7] - p[8] * r / 4
            else v += p[9] - p[8] * r / 4
            if ((own or pard) and second != 0) v += p[10]
            if (trump < 4) {
                val x = trump * 16
                if (isTrump) v += p[11] + if (lho or rho == 0) p[12] else 0
                else {
                    if ((lho == 0 && suit(hand[(seat + 1) and 3], x) != 0) || (rho == 0 && suit(hand[(seat + 3) and 3], x) != 0)) v += p[13]
                    if (pard == 0 && suit(hand[(seat + 2) and 3], x) != 0) v += p[14]
                    if (long == 1 && suit(mine, x) != 0) v += p[15]
                }
            }
            return v
        }
        val winning = if (c shr 4 == top shr 4) c > top else isTrump
        val ours = who == ((seat + 2) and 3)
        if (!winning) {
            if (c shr 4 == led) return p[16] - r
            // Throwing away: small cards, from suits that can spare them.
            val t = suit(all, s)
            val spare = if (own and Integer.highestOneBit(t) != 0) p[17] else 0
            return p[16] - r * p[18] / 4 + long * p[19] + spare + if (long == 2 && t and (1 shl r).inv() and (1 shl r) - 1 == 0) p[20] else 0
        }
        val lhoHand = hand[(seat + 1) and 3]
        // Is it good against whoever is still to play?
        val stays = n == 3 || !beaten(c, led, lhoHand)
        if (n == 3) return if (ours) p[21] - r else p[22] - r
        if (ours) return if (!beaten(top, led, lhoHand)) p[23] - r else if (stays) p[24] - r else p[25] - r
        return if (stays) p[26] - r else if (n == 1) p[27] - r else p[28] + r
    }
    private fun beaten(c: Int, led: Int, h: Long): Boolean {
        val s = c and 48
        val inLed = h and (0xFFFFL shl (led * 16))
        if (inLed != 0L) return if (c shr 4 == led) (h and (0xFFFFL shl s)) > (1L shl c) && (h and (0xFFFFL shl s) and ((1L shl c) - 1).inv()) != 0L else false
        if (trump == NONE || trump >= 4) return false
        val t = h and (0xFFFFL shl (trump * 16))
        if (t == 0L) return false
        return if (c shr 4 == trump) t and ((1L shl c) - 1).inv() != 0L else true
    }

    companion object {
        /** What [rate] goes by without trumps and with them, found by trying thousands of changes and keeping those that saved work. */
        @JvmField val PLAIN = intArrayOf(2, 3, -1, 10, 0, 4, 28, 12, 2, -3, 6, 17, -4, -31, 32, 6, 10, -4, 16, 1, -3, 14, 48, -3, 50, 10, 45, 35, 22, 40)
        @JvmField val TRUMPS = intArrayOf(2, 3, -1, 7, 0, 4, 28, 8, -2, -3, 6, 4, -4, -37, 24, -8, 10, -4, 14, 1, -3, 18, 58, 4, 50, 8, 45, 18, 23, 40)
        const val NONE = 4
        /** Where a card stands in a hand. */
        fun at(c: Card) = c.suit.ordinal * 16 + c.high - 2
        fun card(at: Int) = Card(Suit.entries[at shr 4], ((at and 15) + 1) % 13 + 1).faceUp
        fun hand(cards: Iterable<Card>) = cards.fold(0L) { h, c -> h or (1L shl at(c)) }
    }
}
