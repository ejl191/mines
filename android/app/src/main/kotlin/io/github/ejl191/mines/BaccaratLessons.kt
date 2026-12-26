package io.github.ejl191.mines

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

/** How to play Baccarat, for someone who has never been near a casino. */
class BaccaratLessons(k: Kit, width: Int, back: Back, private val rules: Baccarat.Rules) : Lessons(k, width, back) {
    /** Cards with what each is worth below. */
    private fun worth(s: String) = cards(s).let { all -> shown(all, all.map { "" }, all.map { "${Baccarat.value(it)}" }, -1, all.joinToString(", ") { "${it.spoken}: ${Baccarat.value(it)}" } + ".") }
    /** One hand and how it adds up. */
    private fun sum(s: String): View = cards(s).let { all -> panel(listOf("" to all), "") }
    /** Player's and Banker's cards side by side, with who wins. All of it is worked out by the rules. */
    private fun round(player: String, banker: String): View {
        val p = cards(player); val b = cards(banker)
        val won = Baccarat.winner(p, b)
        return panel(listOf("Player" to p, "Banker" to b), won.label)
    }
    private fun panel(hands: List<Pair<String, List<Card>>>, won: String) = k.row().apply {
        setBackgroundColor(Stage.GREEN); gravity = Gravity.CENTER; setPadding(0, k.dp(8), 0, k.dp(8))
        contentDescription = hands.joinToString(" ") { (name, all) -> (if (name.isEmpty()) "" else "$name: ") + all.joinToString(", ") { it.spoken } + ". That makes ${Baccarat.total(all)}." } + if (won.isEmpty()) "" else if (won == "Tie") " It is a tie." else " $won wins."
        for ((name, all) in hands) addView(k.column().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            if (name.isNotEmpty()) addView(label(name))
            addView(fan(all, page / 2, art.w * .55f), WRAP, WRAP)
            addView(label(Baccarat.shown(all), name.isNotEmpty() && name == won, 15f))
            if (won.isNotEmpty()) addView(label(if (name == won) "wins" else if (won == "Tie") "tie" else "", true).apply { setPadding(0, k.dp(3), 0, 0) })
        }, LinearLayout.LayoutParams(0, WRAP, 1f))
    }

    override val pages = listOf(
        Page("What the game is") { listOf(
            say("Baccarat (say \u201Cbah-kuh-rah\u201D) is a guessing game played with cards in casinos. It is one of the easiest there is."),
            say("Two hands of cards are dealt. A hand is just the few cards that belong together. One hand is called Player, and the other is called Banker."),
            say("You guess which of them will win, and bet some money on it. That is all you ever do. The dealer does the rest, always by the same rules."),
            say("The names are confusing at first. Player is not you, and Banker is not the casino. They are only the names of the two hands, and you can bet on either."),
            say("The money here is not real."),
        ) },
        Page("What the cards are worth") { listOf(
            say("Each card is worth some points. The cards from 2 to 9 are worth their number, and an ace is worth 1:"),
            worth("AS 4H 7C 9D"), gap(),
            say("A 10, a jack, a queen and a king are all worth nothing:"),
            worth("TS JH QC KD"), gap(),
            say("Spades, hearts, diamonds and clubs make no difference in this game."),
        ) },
        Page("Adding up a hand") { listOf(
            say("Add up what the cards are worth. If that makes 10 or more, only the last digit counts."),
            sum("3S 5H"), gap(),
            say("3 and 5 make 8. So this hand has 8."),
            sum("7D 8C"), gap(),
            say("7 and 8 make 15. The last digit is 5, so this hand has only 5."),
            say("That means the best a hand can ever have is 9, and the worst is 0. You don't have to do the sums: the table shows them under the cards."),
        ) },
        Page("Who wins") { listOf(
            say("The hand that ends nearer to 9 wins. In other words, the higher number wins."),
            round("KS 7H", "2D 4C"), gap(),
            say("Player has 7 and Banker has 6, so Player wins. Everyone who bet on Player wins money, and everyone who bet on Banker loses."),
            round("9S 7D", "QH 6S"), gap(),
            say("If both have the same, it is called a tie, and neither hand wins."),
        ) },
        Page("The three bets") { listOf(
            say("There are three boxes on the table. A bet is money that you put in a box before the cards are dealt."),
            list("Player" to "Wins if Player wins. Bet \$100 and you win \$100.",
                "Banker" to "Wins if Banker wins. Bet \$100 and you win \$95. The next page says why.",
                "Tie" to "Wins if both hands end the same. Bet \$100 and you win \$${100 * rules.tie}."),
            say("Whenever you win, you also get back the money that you bet. When you lose, the casino keeps it."),
            say("If it is a tie, bets on Player and Banker don't lose. That money comes back to you."),
        ) },
        Page("Why Banker pays less") { listOf(
            say("Banker's cards are finished last, and that gives it a small advantage. In 100 rounds, on average:"),
            list("Banker" to "wins about 46 times", "Player" to "wins about 45 times", "Tie" to "comes about 9 or 10 times"),
            say("To even this out, the casino keeps \$5 of every \$100 that you win on Banker. This is called the commission. The game takes it off for you."),
        ) },
        Page("The third card") { listOf(
            say("Both hands start with two cards. Sometimes one or both of them get a third card. Nobody chooses this. The rules decide, so you can just watch."),
            say("If either hand has 8 or 9 from its first two cards, that is called a natural. The round ends at once, with no more cards."),
            say("If not, Player goes first:"),
            list("0 to 5" to "Player gets one more card.", "6 or 7" to "Player stops."),
            say("Then it is Banker's turn. Its rule is longer. If you are curious, it is under Third card rules in the Help menu."),
            say("No hand ever gets more than three cards."),
        ) },
        Page("A round from start to end") { listOf(
            say("Say that you bet \$100 on Player. The dealer gives each hand two cards:"),
            panel(listOf("Player" to cards("KH 4S"), "Banker" to cards("3D 3C")), ""), gap(),
            say("Player has 4. That is 5 or less, so Player gets a third card. It is a 5."),
            round("KH 4S 5D", "3D 3C"), gap(),
            say("Now Player has 9. Banker has 6, and here the rules tell it to stop. Player wins, and so do you: your \$100 comes back with \$100 more."),
        ) },
        Page("What to bet on") { listOf(
            say("Nobody can know which hand will win. But the three bets are not equally good. For every \$100 that you bet, over a long time you lose about:"),
            list("Banker" to "\$1", "Player" to "a little more than \$1", "Tie" to if (rules.tie == 9) "\$5" else "\$14"),
            say("So Banker is the best bet, with Player close behind. Tie looks tempting because it pays so much, but it loses the most."),
            say("The casino always has a small advantage. You can be lucky for an evening, but not forever."),
            say("The table shows who won the rounds before. It is fun to look at, but it can't tell you who wins next. Each round is a new guess."),
        ) },
        Page("The table") { listOf(
            say("Here is what you will see, from the top down:"),
            list("Winners so far" to "A dot for each round: P for Player, B for Banker, T for a tie.",
                "Won or lost" to "How far ahead or behind you are, and three others. Pauline, Michele and Ben are played by the phone. They bet beside you, not against you.",
                "The cards" to "Player's are on the left, and Banker's on the right. The sums are below them.",
                "The boxes" to "Player, Banker and Tie. Touch one to bet on it.", wide = 104),
        ) },
        Page("Your first round") { listOf(
            list("1" to "Touch a chip at the bottom to choose how much each touch bets: \$20, \$100 or \$500. Chips are what casinos use for money.",
                "2" to "Touch the Player or Banker box. A chip goes there. Touch it again to add another. Clear takes your bets back.",
                "3" to "Press Deal, and watch. Next goes on at once, if you don't want to wait.",
                "4" to "Your bet stays for the next round. Press Deal again, or change it first.", wide = 26),
            say("The yellow strip says what is happening all the way. You can turn it off in the Help menu, which also has this guide and a list of what the words mean."),
            say("You start with \$1000. See how far you can get. Good luck!"),
        ) },
    )
}
