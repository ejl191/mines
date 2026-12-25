# Mines

Windows 3.1 style Minesweeper, made for phones. Plain HTML, CSS and JavaScript with no build step and no dependencies.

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

## Running it

    npm start      # serves http://localhost:8080
    npm test       # rules tests, needs Node 18 or later

To install it on a phone, serve this folder over HTTPS (GitHub Pages works as is), open it, and choose Add to Home Screen. It then runs full screen and offline.

## Files

- `game.js` rules, with no drawing
- `sprites.js` pixel art
- `app.js` touch, zoom, menus, dialogs, clock and saving
- `sw.js`, `manifest.webmanifest`, `icons/` install and offline support. Raise the version in `sw.js` if you add or rename files.

An unofficial tribute, not connected with Microsoft.
