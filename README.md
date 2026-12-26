# Mines and the other classic games

Windows 3.1 style games made for phones: Minesweeper, Solitaire, Hearts, FreeCell, Spider, Reversi, Black Jack, JezzBall, TriPeaks, TetraVex, Taipei, Golf, Tut's Tomb, Pegged, Klotski, Tic Tac Drop, Rodent's Revenge, InkBall, Chess, Bridge and Baccarat.

- **`android/`** is the native Android app, in Kotlin with nothing outside Android itself. It needs Android 8 or later and has no internet permission.
- **The rest of this folder** is an earlier web version of Minesweeper alone, in plain HTML, CSS and JavaScript.

The app opens on a Games window. Hold a game's icon there to give it one of its own on the home screen, or hold the app's icon for the games played last. Every game is saved after each move, and clocks stop while you are away.

**Save a backup**, in the File menu, puts best times, statistics, settings and games in progress in a text file wherever you choose, and **Restore a backup** brings them back, on another phone too.

## The games

| Game | Follows | What it has |
| --- | --- | --- |
| Minesweeper | Windows 3.1 | Beginner, Intermediate, Expert, Custom, Marks (?), Color, Sound, Best times |
| Solitaire | Windows 3.x to XP | Draw One or Three; Standard, Vegas or no scoring; timed game; outline dragging; keep score; undo; 12 card backs, 3 of which move; bouncing cards |
| Hearts | Windows for Workgroups to XP | Three computer players, passing left, right, across and none, shooting the moon, score sheet, names and speed |
| FreeCell | Windows 95 to XP | The same numbered deals, 1 to 1,000,000; cards that go home by themselves, moving several cards at once, statistics |
| Spider | Windows XP | One, two or four suits, hints, undo, restart, save and open, statistics, fireworks |
| Reversi | Windows 1 to 3.0 | Four skill levels, hints, passing |
| Black Jack | Windows Entertainment Pack | Bets of $10 to $500, casino rules, insurance, splitting, basic strategy and card counting advice, a pit boss |
| JezzBall | Windows Entertainment Pack 4 | One more atom and life each level, 75% to pass, bonuses over 80% and 90%, high scores |
| TriPeaks | Windows Entertainment Pack 3 | Playing for money that carries on from deal to deal, statistics |
| TetraVex | Windows Entertainment Pack 3 | Boards from 2 by 2 to 6 by 6, best times |
| Taipei | Windows Entertainment Pack 1 | The turtle and three more layouts, numbered games that can all be cleared, hints, unlimited undo |
| Golf | Windows Entertainment Pack 1 | Seven columns of five, nothing on a king, unlimited undo, fewest and average cards left |
| Tut's Tomb | Windows Entertainment Pack 2 | Pairs that make 13, dealing three at a time as often as you like, hints, unlimited undo |
| Pegged | Windows Entertainment Pack 1 | Seven patterns from Cross to Solitaire, unlimited undo, the best result for each |
| Klotski | Windows Entertainment Pack 3 | 24 levels, each with the fewest moves that will do, unlimited undo, your best results |
| Tic Tac Drop | Windows Entertainment Pack 4 | Three shapes of grid from 4 by 4 to 9 by 9; three, four or five in a line; three skill levels or two players |
| Rodent's Revenge | Windows Entertainment Pack 2 | 50 levels, five speeds, cats, cheese, sinkholes, mousetraps and yarn, high scores |
| InkBall | Windows Vista | 20 boards in five difficulties, coloured walls, bricks to win and put down, high scores |
| Chess | Windows Entertainment Pack 4 and Chess Titans | Ten levels, playing white or black, two players, hints, undo, list of moves |
| Bridge | The rules of contract bridge | A computer partner and two computer opponents, rubbers or games of four deals, a 12 page guide for people who have never played, tips on every turn, what every call means, hints, undo, claiming, three skill levels, score sheet, statistics |
| Baccarat | Casino baccarat, or punto banco | Bets on Player, Banker or a tie, three computer players beside you, an 11 page guide for people who have never played, tips all through each round, the sums under the cards, the winners so far, six or eight packs, statistics |

The rules, scoring and menus follow the originals as closely as could be checked. These are this app's own: JezzBall's points and time limits, every Taipei layout but the turtle, every Klotski level but Red Donkey (a much older puzzle), all the levels of Rodent's Revenge and InkBall with their points and times, and the way the phone plays Chess, Tic Tac Drop and Bridge. Five of Pegged's seven patterns are from memory, so they may differ. All the pictures are drawn for this app; none of Microsoft's art or sound is used.

## Playing on a phone

| Game | Touch |
| --- | --- |
| Minesweeper | Tap to open and hold to flag, or swap them with Dig / Flag. Tap a number to open round it. Drag and pinch a big field. |
| Solitaire | Drag cards, tap the deck, tap a back to turn it over, double tap to send a card to its suit, hold the table to send them all |
| Hearts | Tap a card, or slide along your hand and let go |
| FreeCell | Drag cards, or tap one and then where it goes; double tap to send a card to a free cell; hold a covered card to see it |
| Spider | Drag cards, tap the deck to deal, tap the score or Hint for a move |
| Reversi | Tap a square with a cross |
| Black Jack | Buttons under the table |
| JezzBall | Swipe up, down or across where a wall should go, or tap and let the button choose |
| TriPeaks | Tap a card or the deck |
| TetraVex | Drag tiles, or tap one and then its place; drag an empty square to slide them all |
| Taipei | Tap two tiles; pinch to look closer |
| Golf | Tap a column or the deck |
| Tut's Tomb | Tap a king, or two cards that make 13; tap the deck to deal three |
| Pegged | Drag a peg over its neighbour, or tap it and then a lit hole |
| Klotski | Drag blocks; they follow your finger round corners |
| Tic Tac Drop | Tap a column, or slide along and let go |
| Rodent's Revenge | Swipe in the room and hold to keep going, or use the eight keys |
| InkBall | Draw with a finger; hold still on an empty square to put down a brick |
| Chess | Drag a piece, or tap it and then where it should go |
| Bridge | Tap a number and a suit to see what the bid says, then Bid; tap any call to see what it said; tap a card, or slide along the hand and let go |
| Baccarat | Tap Player, Banker or Tie to bet, then Deal; Next or a tap on the cards goes on at once |

Card games can use large print cards, from the Phone menu. Statistics are there too, unless the original had them in its Game menu.

## Building

Open `android/` in Android Studio, or build it from the command line with a JDK (17 or later) and the Android SDK:

    cd android
    ./gradlew assembleRelease     # app/build/outputs/apk/release/app-release.apk
    ./gradlew testDebugUnitTest   # rules, plus touch tests on the real views

The touch tests save a picture of each screen in `android/build/shots`.

**Signing key.** Release builds are signed with `android/mines.jks`, which git ignores. Keep it safe: Android only installs an update over the app if the same key signed it, and uninstalling loses the best times. Without the file, release builds use your debug key. Raise `versionCode` in `android/app/build.gradle.kts` for each release.

| File | What is in it |
| --- | --- |
| `Game.kt`, `Solitaire.kt`, `Hearts.kt`, `FreeCell.kt`, `Spider.kt`, `Reversi.kt`, `BlackJack.kt`, `JezzBall.kt`, `TriPeaks.kt`, `TetraVex.kt`, `Taipei.kt`, `Golf.kt`, `Tut.kt`, `Pegged.kt`, `Klotski.kt`, `TicTacDrop.kt`, `Rodent.kt`, `InkBall.kt`, `Chess.kt`, `Bridge.kt`, `Baccarat.kt`, `Cards.kt` | The rules, with no Android in them |
| `MinesActivity.kt`, `SolitaireActivity.kt` and so on | Each game on screen: table, menus, dialogs and saving |
| `MainActivity.kt`, `Program.kt` | The Games window and its icons |
| `WindowActivity.kt`, `Widgets.kt` | Title bars, menus, dialogs, counters and window layout |
| `TableActivity.kt` | What the games on a table share: window, saving, statistics and high scores |
| `Scene.kt`, `LiveActivity.kt` | What the games with a board of their own share, and those that go on by themselves |
| `Backup.kt` | Backups, as text with a checksum |
| `Bidding.kt`, `BridgeMind.kt`, `Solver.kt` | How the phone plays Bridge: its bidding rules, its card play, and what a deal is worth with every card in view |
| `BridgeTable.kt` | The Bridge table, the bidding panel, and suit signs in text |
| `BaccaratTable.kt` | The Baccarat table and its boxes to bet in |
| `Teaching.kt` | What the guides for beginners share, and the strip of tips |
| `BridgeLessons.kt`, `BridgeTips.kt`, `BaccaratLessons.kt`, `BaccaratTips.kt` | The guides themselves, and what to do next in plain words |
| `CardActivity.kt`, `Stage.kt` | What the card games share: moving cards, dragging and dropping |
| `CardArt.kt`, `TileArt.kt`, `Art.kt` | Pixel art |
| `BoardView.kt` | The minefield: drawing, zoom, panning and touch |
| `Settings.kt`, `Sound.kt` | What Minesweeper remembers, and the PC speaker |

## Web version

    npm start      # serves http://localhost:8080
    npm test       # rules tests, needs Node 18 or later

Served over HTTPS it can be added to a phone's home screen and played offline.

An unofficial tribute, not connected with Microsoft.
