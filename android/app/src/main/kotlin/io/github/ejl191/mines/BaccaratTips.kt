package io.github.ejl191.mines

import io.github.ejl191.mines.Baccarat.Side

/** What is going on at the Baccarat table and what to do next, in plain words. */
object BaccaratTips {
    private fun a(c: Card) = when (c.rank) { 1 -> "an ace"; 8 -> "an 8"; 11 -> "a jack"; 12 -> "a queen"; 13 -> "a king"; else -> "a ${c.rank}" }

    /** [moving] while cards are on their way. */
    fun of(g: Baccarat, moving: Boolean = false): String = when (g.phase) {
        Baccarat.Phase.BET -> betting(g)
        Baccarat.Phase.PLAY -> if (!moving) playing(g) else when (g.dealt) {
            Baccarat.Dealt.TWO -> (if (g.shuffled) "All the cards have been shuffled. " else "") + "The dealer gives two cards to Player and two to Banker."
            Baccarat.Dealt.PLAYER -> "Player gets a third card."
            Baccarat.Dealt.BANKER -> "Banker gets a third card."
        }
        Baccarat.Phase.PAID -> paid(g)
    }

    private fun betting(g: Baccarat): String {
        val (p, b, t) = g.bets.toList()
        val side = if (p > 0) Side.PLAYER else Side.BANKER; val on = p + b
        return when {
            g.total == 0 -> "Which hand will end nearer to 9, Player or Banker? Touch its box to bet on it."
            p > 0 && b > 0 -> "You have bet on both Player and Banker. When one wins the other loses, so it is better to press Clear and choose one."
            on == 0 -> "You bet \$$t on a tie. It would win \$${g.prize(Side.TIE, t)}, but only about 1 round in 10 is a tie. Press Deal."
            t > 0 -> "You bet \$$on on ${side.label} and \$$t on a tie. Press Deal to see the cards."
            else -> "You bet \$$on on ${side.label}. If ${side.label} wins, you win \$${g.prize(side, on)}. Press Deal, or touch the box to bet more."
        }
    }

    /** What has just been dealt, and what the rules do about it. */
    private fun playing(g: Baccarat): String {
        val p = Baccarat.total(g.player); val b = Baccarat.total(g.banker)
        return when (g.dealt) {
            Baccarat.Dealt.TWO -> {
                val sum = Baccarat.sum(g.player)
                val has = if (sum >= 10) "Player's cards add up to $sum. Only the last digit counts, so that is $p. " else "Player has $p. "
                when {
                    Baccarat.natural(g.player, g.banker) -> "Player has $p and Banker has $b. An 8 or 9 from two cards ends the round at once."
                    g.coming == Side.PLAYER -> has + "With 5 or less, Player gets a third card."
                    g.coming == Side.BANKER -> "Player has $p, and stops at 6 or 7. Banker has $b. With 5 or less, it gets a third card."
                    else -> "Player has $p and Banker has $b. Both stop at 6 or 7, so there are no more cards."
                }
            }
            Baccarat.Dealt.PLAYER -> "${a(g.player[2]).replaceFirstChar { it.uppercase() }} for Player, who now has $p. Banker has $b, and the rules " + if (g.coming == Side.BANKER) "give it a third card too." else "say it stops there."
            Baccarat.Dealt.BANKER -> "${a(g.banker[2]).replaceFirstChar { it.uppercase() }} for Banker, who now has $b. Player has $p. Nobody gets more than three cards."
        }
    }

    private fun paid(g: Baccarat): String {
        val p = Baccarat.total(g.player); val b = Baccarat.total(g.banker); val won = g.winner!!
        val what = when (won) {
            Side.PLAYER -> "$p beats $b, so Player wins. "
            Side.BANKER -> "$b beats $p, so Banker wins. "
            Side.TIE -> "Both have $p, so it is a tie. "
        }
        val back = g.stake[0] + g.stake[1]
        val you = when {
            won == Side.TIE && g.stake[2] > 0 -> "Your bet on a tie wins \$${g.change}" + if (back > 0) ", and your other \$$back comes back." else "."
            won == Side.TIE -> "Your \$$back comes back to you."
            g.change > 0 -> "You win \$${g.change}."
            g.change < 0 -> "You lose \$${-g.change}."
            else -> "You neither win nor lose."
        }
        val then = if (g.money < Baccarat.LEAST) "" else if (g.total > 0) " Press Deal to bet the same again." else " Touch a box to bet again."
        return what + you + then
    }
}
