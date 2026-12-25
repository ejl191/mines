# Mines

Windows 3.1 style Minesweeper, made for phones.

- **`android/`** is the native Android app, in Kotlin with nothing outside Android itself. It needs Android 8 or later and has no internet permission.
- **The rest of this folder** is an earlier web version, in plain HTML, CSS and JavaScript.

## The original's options

- **Beginner** 8 x 8 with 10 mines, **Intermediate** 16 x 16 with 40, **Expert** 30 x 16 with 99
- **Custom**: height 8 to 24, width 8 to 30, 10 to (height - 1) x (width - 1) mines
- **Marks (?)**, **Color**, **Sound**, **Best times** with names and a reset
- The first square is never a mine, the clock starts at 1, and the counter goes negative if you plant too many flags

## Playing on a phone

| Touch | What it does |
| --- | --- |
| Tap | Open a square |
| Hold | Flag, then question mark, then clear |
| Tap a number | Open the squares around it once its flags are placed |
| Dig / Flag | Swap what tap and hold do |
| Drag, pinch | Move around and zoom a big field |

Fields that are wider than tall turn to match the way you hold the phone. The game in progress is saved after every move, and the clock stops while you are away. The Phone menu has vibration, turning, hold time and fit to screen.

## Android app

Open `android/` in Android Studio, or build it from the command line with a JDK (17 or later) and the Android SDK:

    cd android
    ./gradlew assembleRelease     # app/build/outputs/apk/release/app-release.apk
    ./gradlew testDebugUnitTest   # rules, plus touch tests on the real views

The touch tests save a picture of each screen in `android/build/shots`.

**Signing key.** Release builds are signed with `android/mines.jks`, which git ignores. Keep it safe: Android only installs an update over the app if the same key signed it, and uninstalling loses the best times. Without the file, release builds use your debug key. Raise `versionCode` in `android/app/build.gradle.kts` for each release.

| File | What is in it |
| --- | --- |
| `Game.kt` | The rules, with no Android in them |
| `Art.kt` | Pixel art, colours and counters |
| `BoardView.kt` | The field: drawing, zoom, panning and touch |
| `Widgets.kt` | Title bar, counters, thumb controls, window layout and dialog frame |
| `MainActivity.kt` | The game on screen: menus, dialogs, clock and saving |
| `Settings.kt`, `Sound.kt` | What is remembered, and the PC speaker |

## Web version

    npm start      # serves http://localhost:8080
    npm test       # rules tests, needs Node 18 or later

Served over HTTPS it can be added to a phone's home screen and played offline.

An unofficial tribute, not connected with Microsoft.
