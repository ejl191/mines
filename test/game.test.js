const test = require('node:test');
const assert = require('node:assert/strict');
const { Game, LEVELS, clampField, maxMines, HIDDEN, FLAG, QUESTION, OPEN } = require('../game.js');

// Build a game from a picture: * is a mine, . is clear.
function field(...rows) {
  const g = new Game(rows[0].length, rows.length, 0);
  [...rows.join('')].forEach((c, i) => { g.mine[i] = c === '*' ? 1 : 0; });
  g.mines = g.mine.reduce((a, b) => a + b, 0);
  g.recount();
  return g;
}

test('levels match Windows 3.1', () => {
  const size = l => [l.w, l.h, l.mines];
  assert.deepEqual(size(LEVELS.beginner), [8, 8, 10]);
  assert.deepEqual(size(LEVELS.intermediate), [16, 16, 40]);
  assert.deepEqual(size(LEVELS.expert), [30, 16, 99]);
});

test('a new field holds exactly the asked number of mines', () => {
  for (const { w, h, mines } of [...Object.values(LEVELS), { w: 30, h: 24, mines: 667 }]) {
    const g = new Game(w, h, mines);
    assert.equal(g.mine.reduce((a, b) => a + b, 0), mines);
  }
});

test('custom fields are pulled into range', () => {
  assert.deepEqual(clampField({ w: 99, h: 99, mines: 9999 }), { w: 30, h: 24, mines: 667 });
  assert.deepEqual(clampField({ w: 1, h: 1, mines: 0 }), { w: 8, h: 8, mines: 10 });
  assert.deepEqual(clampField({ w: '', h: 'x', mines: '12.9' }), { w: 8, h: 8, mines: 12 });
  assert.equal(maxMines(8, 8), 49);
});

test('the first square is never a mine, on any square of any field', () => {
  for (let n = 0; n < 300; n++) {
    const g = new Game(8, 8, 49), i = n % 64;
    g.dig(i);
    assert.notEqual(g.status, 'lost');
    assert.equal(g.view[i], OPEN);
    assert.equal(g.mine.reduce((a, b) => a + b, 0), 49);
  }
});

test('a first-square mine moves to the first free square from the top left', () => {
  const g = field('**..', '...*', '....');
  g.dig(7);
  assert.equal(g.mine[7], 0);
  assert.equal(g.mine[2], 1);
  assert.equal(g.count[7], 1);
});

test('opening a blank clears up to the numbers and leaves flags alone', () => {
  const g = field('.....', '.....', '....*');
  g.mark(0, true);
  g.dig(5);
  assert.equal(g.view[0], FLAG);
  assert.equal(g.status, 'playing');
  assert.equal(g.view[13], OPEN);
  assert.equal(g.view[14], HIDDEN);
});

test('flags block digging, question marks do not', () => {
  const g = field('..*', '...', '*..');
  g.mark(0, true);
  assert.equal(g.dig(0), false);
  g.mark(0, true);
  assert.equal(g.view[0], QUESTION);
  assert.equal(g.dig(0), true);
});

test('Marks off skips the question mark', () => {
  const g = field('..*', '...');
  g.mark(0, false); assert.equal(g.view[0], FLAG);
  g.mark(0, false); assert.equal(g.view[0], HIDDEN);
});

test('the counter goes negative with too many flags', () => {
  const g = field('*...', '....');
  [1, 2, 3].forEach(i => g.mark(i, true));
  assert.equal(g.minesLeft, -2);
});

test('a chord needs the right number of flags', () => {
  const g = field('*..', '...', '..*');
  g.dig(4);
  assert.equal(g.chord(4), false);
  g.mark(0); g.mark(8);
  assert.equal(g.chord(4), true);
  assert.equal(g.status, 'won');
});

test('a chord on wrong flags sets off every uncovered mine', () => {
  const g = field('*..', '...', '..*');
  g.dig(4);
  g.mark(1); g.mark(2);
  g.chord(4);
  assert.equal(g.status, 'lost');
  assert.deepEqual(g.hit, [0, 8]);
  assert.equal(g.dig(5), false);
  assert.equal(g.mark(5), false);
});

test('winning flags the remaining mines', () => {
  const g = field('*..', '...');
  g.dig(2); g.dig(3);
  assert.equal(g.status, 'won');
  assert.equal(g.view[0], FLAG);
  assert.equal(g.minesLeft, 0);
});

test('a game survives saving and loading', () => {
  const g = new Game(30, 16, 99);
  g.dig(200); g.mark(3, true); g.mark(4, true); g.mark(4, true);
  const back = Game.from(JSON.parse(JSON.stringify(g)));
  assert.deepEqual(back.toJSON(), g.toJSON());
  assert.deepEqual(back.count, g.count);
});

test('damaged saves are refused', () => {
  const ok = JSON.parse(JSON.stringify(new Game(8, 8, 10)));
  for (const bad of [null, {}, { ...ok, w: 9 }, { ...ok, mine: '1' }, { ...ok, mines: 11 }, { ...ok, view: ok.view.replace('0', '7') }, { ...ok, status: 'x' }]) {
    assert.equal(Game.from(bad), null);
  }
});
