package io.github.ejl191.mines

/** What is going on and what to do next, in plain words, for someone who has never played before. */
object BridgeTips {
    private val WHO = listOf("You", "West", "Partner", "East")
    private fun one(s: Suit) = s.name.lowercase().dropLast(1)
    private fun many(s: Suit) = s.name.lowercase()
    private fun the(c: Card) = "the ${c.spoken.lowercase()}"
    private fun tricks(n: Int) = "$n trick${if (n == 1) "" else "s"}"

    fun of(g: Bridge, mine: (Int) -> Boolean): String = when (g.phase) {
        Bridge.Phase.BID -> bidding(g)
        Bridge.Phase.PLAY -> playing(g, mine)
        else -> ""
    }

    private fun bidding(g: Bridge): String {
        if (g.bidder != 0) return "${WHO[g.bidder]} is choosing. Everyone takes turns to bid or pass, until three in a row pass."
        val h = Holding(g.hands[0]); val a = g.auction
        // The same as Hint would say, so that the two never disagree.
        val best = Talk.of(g.dealer, g.calls).choose(h).call
        val pass = best == Call.PASS
        return when {
            a.top == 0 -> when {
                pass -> "You have ${h.hcp} points. That is not enough to start the bidding, so press Pass."
                Call.isBid(best) && Call.level(best) == 1 && Call.strain(best) < 4 -> "You have ${h.hcp} points, enough to start. Bid 1 of your longest suit, but spades or hearts need 5 cards. Hint shows which."
                else -> "You have ${h.hcp} points, and a special kind of hand. Press Hint to see how to bid it."
            }
            a.by == 2 -> if (pass) "Partner's bid is high enough for the cards you two have, so press Pass." else "Partner has bid. Touch that bid in the list to read what it tells you. Then answer it: Hint shows how."
            a.by and 1 == 1 -> if (pass) "The other team has the highest bid. Your cards are not strong enough to go higher, so press Pass." else "The other team has the highest bid, but your cards are good enough to join in. Hint shows how."
            else -> "Press Hint to see what to do here, and why."
        }
    }

    private fun playing(g: Bridge, mine: (Int) -> Boolean): String {
        val k = g.contract!!; val us = k.side == 0; val p = g.turn
        val trumps = Suit.entries.getOrNull(k.strain)
        if (g.trick.size == 4) {
            val won = g.trick[(g.taker - g.leader) and 3]
            val how = if (trumps != null && won.suit == trumps && g.trick[0].suit != trumps) ", a trump" else ""
            return "${WHO[g.taker]} ${if (g.taker == 0) "win" else "wins"} this trick with ${the(won)}$how. That is one trick for ${if (g.taker and 1 == 0) "your team" else "the other team"}."
        }
        if (g.played.isEmpty()) {
            val goal = if (us) "Your team must win ${k.need} of the 13 tricks." else "The other team must win ${k.need} of the 13 tricks. Win ${14 - k.need} to stop them."
            val kind = if (trumps == null) " There are no trumps." else " ${many(trumps).replaceFirstChar { it.uppercase() }} are trumps."
            return goal + kind + if (mine(p)) " You play first: a low card from your longest suit is a good start." else " ${WHO[p]} plays the first card."
        }
        if (!mine(p)) return if (g.trick.isEmpty()) "${WHO[p]} won the last trick, so ${WHO[p]} starts the next one." else "${WHO[p]} is choosing a card. Everyone plays one card to each trick."

        // The person's own turn, from their own cards or from partner's.
        val dummy = p == 2
        val hand = g.hands[p]
        val has = if (dummy) "Partner's hand has" else "You have"
        if (g.trick.isEmpty()) {
            val start = if (dummy) "Partner's hand won the last trick, so start the next one from there. " else "You won the last trick, so you start the next one. "
            if (!us) return start + "Any card will do. Try a suit where your team may have high cards."
            val out = if (trumps == null) 0 else 13 - (g.hands[0] + g.hands[2] + g.played).count { it.suit == trumps }
            return start + when {
                out > 0 && hand.any { it.suit == trumps } -> "The other team still has $out trump${if (out == 1) "" else "s"} (${many(trumps!!)}). Playing yours makes them use theirs up."
                else -> "Any card will do. Aces and other cards that nobody can beat are safe winners."
            }
        }
        val led = g.trick[0].suit
        val top = g.trick[(g.taker - g.leader) and 3]
        val ours = g.taker and 1 == 0; val last = g.trick.size == 3
        fun beats(c: Card) = if (c.suit == top.suit) c.high > top.high else c.suit == trumps
        val can = g.legal(p); val wins = can.filter(::beats)
        if (can[0].suit == led) {
            val must = "This is a ${one(led)} trick, so ${if (dummy) "partner's hand" else "you"} must play ${a(led)}. "
            return must + when {
                can.size == 1 -> "There is only one to play."
                ours && last -> "Your team is winning it already, so a low one will do."
                wins.isEmpty() -> "None of them can beat ${the(top)}, so play the lowest."
                ours -> "Your team is winning with ${the(top)}. Play low, or go higher to be safer."
                last -> "Beat ${the(top)} with the lowest card that can."
                else -> "To win, beat ${the(top)}. If that looks hopeless, play low."
            }
        }
        val none = "This is a ${one(led)} trick. $has no ${many(led)}, so any card may be played. "
        return none + when {
            ours && last -> "Your team is winning already, so throw away a low card."
            ours -> "Your team is winning with ${the(top)}, so a low card will usually do."
            wins.isNotEmpty() -> "A trump (${a(trumps!!)}) can win this trick. Or throw away a low card."
            else -> "But none can win this trick, so throw away a low card."
        }
    }
    private fun a(s: Suit) = "a ${one(s)}"
}
