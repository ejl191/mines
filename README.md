# Mines and the other classic games

Windows 3.1 style games made for phones: Minesweeper, Solitaire, Hearts, Spider and Black Jack.

- **`android/`** is the native Android app, in Kotlin with nothing outside Android itself. It needs Android 8 or later and has no internet permission.
- **The rest of this folder** is an earlier web version of Minesweeper alone, in plain HTML, CSS and JavaScript.

The app opens on a Games window. Hold its icon on the home screen to go straight to a game. Every game is saved after each move, and clocks stop while you are away.

## The games

| Game | Follows | What it has |
| --- | --- | --- |
| Minesweeper | Windows 3.1 | Beginner, Intermediate, Expert, Custom, Marks (?), Color, Sound, Best times |
| Solitaire | Windows 3.x to XP | Draw One or Three; Standard, Vegas or no scoring; timed game; outline dragging; keep score; undo; 12 card backs, 3 of which move; bouncing cards |
| Hearts | Windows for Workgroups to XP | Three computer players, passing left, right, across and none, shooting the moon, score sheet, names and speed |
| Spider | Windows XP | One, two or four suits, hints, undo, restart, save and open, statistics, fireworks |
| Black Jack | Windows Entertainment Pack | Bets of $10 to $500, casino rules, insurance, splitting, basic strategy and card counting advice, a pit boss |

The rules, scoring and menus follow the originals. All the pictures are drawn for this app; none of Microsoft's art or sound is used.

## Playing on a phone

| Game | Touch |
| --- | --- |
| Minesweeper | Tap to open and hold to flag, or swap them with Dig / Flag. Tap a number to open round it. Drag and pinch a big field. |
| Solitaire | Drag cards, tap the deck, tap a back to turn it over, double tap to send a card to its suit, hold the table to send them all |
| Hearts | Tap a card, or slide along your hand and let go |
| Spider | Drag cards, tap the deck to deal, tap the score or Hint for a move |
| Black Jack | Buttons under the table |

Card games can use large print cards, from the Phone menu.

## Building

Open `android/` in Android Studio, or build it from the command line with a JDK (17 or later) and the Android SDK:

    cd android
    ./gradlew assembleRelease     # app/build/outputs/apk/release/app-release.apk
    ./gradlew testDebugUnitTest   # rules, plus touch tests on the real views

The touch tests save a picture of each screen in `android/build/shots`.

**Signing key.** Release builds are signed with `android/mines.jks`, which git ignores. Keep it safe: Android only installs an update over the app if the same key signed it, and uninstalling loses the best times. Without the file, release builds use your debug key. Raise `versionCode` in `android/app/build.gradle.kts` for each release.

| File | What is in it |
| --- | --- |
| `Game.kt`, `Solitaire.kt`, `Hearts.kt`, `Spider.kt`, `BlackJack.kt`, `Cards.kt` | The rules, with no Android in them |
| `MinesActivity.kt`, `SolitaireActivity.kt` and so on | Each game on screen: table, menus, dialogs and saving |
| `MainActivity.kt`, `Program.kt` | The Games window and its icons |
| `WindowActivity.kt`, `Widgets.kt` | Title bars, menus, dialogs, counters and window layout |
| `CardActivity.kt`, `Stage.kt` | What the card games share: moving cards, dragging and dropping |
| `CardArt.kt`, `Art.kt` | Pixel art |
| `BoardView.kt` | The minefield: drawing, zoom, panning and touch |
| `Settings.kt`, `Sound.kt` | What Minesweeper remembers, and the PC speaker |

## Web version

    npm start      # serves http://localhost:8080
    npm test       # rules tests, needs Node 18 or later

Served over HTTPS it can be added to a phone's home screen and played offline.

An unofficial tribute, not connected with Microsoft.
