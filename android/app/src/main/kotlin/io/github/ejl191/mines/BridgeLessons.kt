package io.github.ejl191.mines

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

/** How to play Bridge, a page at a time, for someone who has never played a game like it. Pages are [width] wide. */
class BridgeLessons(private val k: Kit, private val width: Int, back: Back) {
    class Page(val title: String, val parts: () -> List<View>)

    private val art = CardArt(min(k.dp(54), (width - k.dp(40)) / 4), false, back, true)
    private fun min(a: Int, b: Int) = if (a < b) a else b

    private fun say(s: String) = k.text("", 15.5f, scaled = true, bold = false).apply { text = Sign.of(s); setPadding(0, 0, 0, k.dp(11)); setLineSpacing(0f, 1.08f) }
    /** What something is, and what it means. */
    private fun list(vararg lines: Pair<String, String>, wide: Int = 78) = k.column().apply {
        for ((what, does) in lines) addView(k.row().apply {
            isBaselineAligned = true
            addView(k.text("", 15.5f, scaled = true).apply { text = Sign.of(what); setPadding(0, 0, k.dp(8), 0) }, k.dp(wide), WRAP)
            addView(k.text("", 15.5f, scaled = true, bold = false).apply { text = Sign.of(does); setPadding(0, 0, 0, k.dp(8)) }, LinearLayout.LayoutParams(0, WRAP, 1f))
        }, MATCH, WRAP)
        setPadding(0, 0, 0, k.dp(4))
    }
    private fun card(s: String) = Card(Suit.entries.first { it.name[0] == s.last() }, "A23456789TJQK".indexOf(s[0]) + 1).faceUp

    /** The four cards of a trick on a piece of the table, from the one who played first. The winner is worked out. */
    private fun trick(first: Int, cards: String, trumps: Suit? = null): View {
        val all = cards.split(' ').map(::card)
        val won = all.indices.maxBy { n -> all[n].let { it.high + if (it.suit == trumps) 100 else if (it.suit == all[0].suit) 50 else 0 } }
        val names = all.indices.map { AuctionGrid.NAMES[(first + it) and 3] }
        return k.row().apply {
            setBackgroundColor(Stage.GREEN); gravity = Gravity.CENTER; setPadding(0, k.dp(8), 0, k.dp(8))
            contentDescription = all.indices.joinToString(", ") { "${names[it]}: ${all[it].spoken}" } + ". ${names[won]} ${if (names[won] == "You") "win" else "wins"}."
            all.forEachIndexed { n, c -> addView(k.column(
                k.text(names[n], 13f).apply { setTextColor(Color.WHITE); gravity = Gravity.CENTER; setPadding(0, 0, 0, k.dp(3)) }, k.picture(art.of(c)),
                k.text(if (n == won) "wins" else if (n == 0) "first" else " ", 13f).apply { setTextColor(if (n == won) 0xFFFFFF00.toInt() else Color.WHITE); gravity = Gravity.CENTER; setPadding(0, k.dp(3), 0, 0) },
            ).apply { gravity = Gravity.CENTER; setPadding(k.dp(3), 0, k.dp(3), 0) }, WRAP, WRAP) }
        }
    }
    /** Thirteen cards side by side, as they are held. */
    private fun fan(cards: String): View {
        val all = cards.split(' ').map(::card)
        val step = (width - k.dp(12) - art.w) / (all.size - 1f)
        val b = Bitmap.createBitmap(width, art.h + k.dp(16), Bitmap.Config.ARGB_8888)
        Canvas(b).apply { drawColor(Stage.GREEN); all.forEachIndexed { n, c -> drawBitmap(art.of(c), Math.round(k.dp(6) + n * step).toFloat(), k.dp(8).toFloat(), null) } }
        return k.picture(b).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES; contentDescription = all.joinToString(", ") { it.spoken } }
    }
    private fun gap() = View(k.context).apply { minimumHeight = k.dp(11) }

    val pages = listOf(
        Page("What the game is") { listOf(
            say("Bridge is a card game for two teams of two. You and your partner play against West and East. The phone plays all three of the others."),
            say("Everyone is dealt 13 cards. The cards are played in 13 short rounds, called tricks. Winning tricks is what the whole game is about."),
            list("First:" to "The bidding. The teams compete to promise how many tricks they will win. The highest promise is the one that counts.",
                "Then:" to "The play. The cards are played out to see if that promise is kept."),
            say("The next pages take these one at a time."),
        ) },
        Page("What a trick is") { listOf(
            say("A trick is one round of four cards. Each player puts one card on the table, going round to the left. The best of the four cards wins the trick for that player's team."),
            trick(1, "5H KH 2H 9H"), gap(),
            say("West went first, with a heart. Partner's king is the highest heart, so your team wins this trick."),
            say("From low to high, the cards go 2, 3, 4 and so on to 10, then jack, queen, king and ace. The ace is the highest."),
            say("Whoever wins a trick plays the first card of the next one. After 13 tricks all the cards are gone."),
        ) },
        Page("Following suit") { listOf(
            say("There are four suits: spades \u2660, hearts \u2665, diamonds \u2666 and clubs \u2663."),
            say("The first card of a trick decides its suit. If you have a card of that suit, you must play one. This is called following suit."),
            say("If you have none, you may play any card. But a card of another suit can't win, however high it is:"),
            trick(1, "7D TD QD KS"), gap(),
            say("This trick began with a diamond, and you had none. Your king of spades loses, because it is not a diamond. East's queen wins."),
            say("There is one exception, and it is on the next page."),
        ) },
        Page("Trumps") { listOf(
            say("In most hands, one suit is chosen to be trumps. A trump beats every card of the other three suits. Even the 2 of trumps beats an ace."),
            say("Say that hearts are trumps:"),
            trick(1, "AC 4C 9C 2H", Suit.HEARTS), gap(),
            say("West began with the ace of clubs. You had no clubs, so you were free to play a trump. Your little 2 of hearts wins."),
            say("You can't do this while you still have a card of the suit that was played first. If two players use trumps, the higher trump wins."),
            say("Sometimes a hand is played with no trumps at all. That is written NT."),
        ) },
        Page("A bid is a promise") { listOf(
            say("Before any card is played, the teams bid. A bid has a number and a suit. The suit will be trumps. The number is how many tricks you promise to win, after the first six. So always add 6."),
            list("1\u2665" to "7 tricks, with hearts as trumps", "3NT" to "9 tricks, with no trumps", "4\u2660" to "10 tricks, with spades as trumps", "7\u2663" to "all 13 tricks, with clubs as trumps", wide = 58),
            say("You take turns to bid or pass. Each new bid must be higher: a bigger number, or the same number and a higher suit. From low to high, the suits go \u2663 \u2666 \u2665 \u2660 and then NT."),
            say("When three players in a row pass, the bidding ends. The last bid is now the contract: the promise that has to be kept."),
        ) },
        Page("Who plays what") { listOf(
            say("The team that made the last bid must win the tricks it promised. The other team tries to stop it."),
            say("After the first card is played, one hand of the bidding team is laid face up on the table for all to see. It is called the dummy, and its owner sits out."),
            list("Your bid" to "If your team made the last bid, you play both hands: your own, and partner's at the top. Yellow words tell you which one is next.",
                "Their bid" to "If West and East made it, you play only your own cards. You and partner try to win enough tricks to stop them."),
            say("The gray bar at the bottom keeps count. It shows the contract, the tricks each team has won, and how many are needed."),
        ) },
        Page("Counting your cards") { listOf(
            say("How do you know what to promise? High cards win tricks, so count points for them. The game does the adding for you."),
            list("Ace" to "4 points", "King" to "3 points", "Queen" to "2 points", "Jack" to "1 point", wide = 64),
            fan(HAND), gap(),
            say("This hand has two aces, a king, a queen and a jack: 4 + 4 + 3 + 2 + 1 makes 14 points. The average is 10, so this is a good hand."),
            say("Having many cards of one suit is good too. That suit would make good trumps. This hand has five spades."),
        ) },
        Page("Starting the bidding") { listOf(
            say("When nobody has bid yet, and it is your turn:"),
            list("0 to 11" to "points: pass.",
                "12 or more" to "points: bid 1 of your longest suit. For \u2660 or \u2665 you need at least 5 cards. If you don't have that, bid 1\u2663 or 1\u2666, whichever you have more of.",
                "15 to 17" to "points, with no suit very long or very short: bid 1NT.", wide = 92),
            say("The hand on the last page has 14 points and five spades. So it bids 1\u2660."),
            say("To bid, touch the number, then the suit. The game tells you what that bid would say to partner. If you agree, press the Bid button."),
            say("There are a few special bids too. You don't have to learn them yet: Hint knows them all."),
        ) },
        Page("Answering partner") { listOf(
            say("Bids are also how partners talk. If partner bids, it tells you about their cards. Touch any bid in the list to read what it means. Then answer:"),
            list("0 to 5" to "points: pass.",
                "6 or more" to "points: bid something. With 3 cards or more in partner's \u2665 or \u2660, bid that suit again, one higher. If not, name a suit where you have 4 cards, or bid 1NT.", wide = 92),
            say("Think of the two hands together. With about 25 points between you, aim for 3NT, 4\u2665 or 4\u2660. Any of these is called a game, and earns a big bonus. With fewer, stop low, because a promise you can't keep costs points."),
            say("If you are not sure, press Hint. It chooses a bid and says why."),
        ) },
        Page("Playing the cards") { listOf(
            say("Tap a card to play it. Or slide along your cards, and let go on the one you want. A few good habits:"),
            list("Partner winning?" to "If your team is winning the trick already, play a low card. Save the high ones.",
                "Can't win?" to "Then play your lowest.",
                "Your contract" to "If your team chose the trumps, play trumps early on, until the others have none left. Then they can't use them to beat your high cards.",
                "Their contract" to "If you play the very first card, choose a low one from your longest suit.", wide = 104),
            say("Undo takes back your last card, as often as you like."),
        ) },
        Page("Keeping score") { listOf(
            say("The game keeps the score for you, so you can skip this at first."),
            say("If a team wins the tricks it promised, it scores. If it falls short, the other team scores instead."),
            say("Big promises that are kept earn far more. That is why teams with good cards bid as high as 3NT, 4\u2665 or 4\u2660: one of these, kept, wins a game. Smaller promises add up to a game over several hands."),
            say("The whole match is called a rubber. It ends when a team has won two games. That team gets a bonus, and whoever has the most points wins."),
            say("A rubber can take a while. For a shorter match, choose New game of four deals in the Game menu."),
            say("Vulnerable means that your team has won one game already. From then on, falling short costs more."),
        ) },
        Page("Your first hand") { listOf(
            say("That is all you need to begin."),
            list("Tips" to "The yellow strip above the bottom bar says what is happening and what you can do. Turn it off in the Help menu when you no longer need it.",
                "Hint" to "Chooses a bid or a card for you. Use it as often as you like. It is a good way to learn.",
                "Skill" to "Set it to Beginner while you learn, so that West and East play more simply.",
                "Help" to "Opens this guide again. It also has a list of what all the words mean."),
            say("Don't worry about losing the first few. Bridge takes everyone a while."),
        ) },
    )
    companion object {
        /** The example that is counted on one page and bid on the next. */
        const val HAND = "AS QS 8S 5S 2S KH 7H 4H 9C 3C AD JD 6D"
    }
}
