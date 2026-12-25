/* Minesweeper rules, with no drawing and no DOM. Loaded by index.html as a
   plain script (global `Mines`) and by the tests through require(). */
(function (root, make) {
  if (typeof module === 'object' && module.exports) module.exports = make();
  else root.Mines = make();
})(typeof self !== 'undefined' ? self : this, function () {
  'use strict';

  const HIDDEN = 0, FLAG = 1, QUESTION = 2, OPEN = 3;

  // Windows 3.1 field sizes.
  const LEVELS = {
    beginner: { name: 'Beginner', w: 8, h: 8, mines: 10 },
    intermediate: { name: 'Intermediate', w: 16, h: 16, mines: 40 },
    expert: { name: 'Expert', w: 30, h: 16, mines: 99 },
  };
  const LIMITS = { h: [8, 24], w: [8, 30], minMines: 10 };

  const clamp = (v, lo, hi) => Math.min(hi, Math.max(lo, v));
  const maxMines = (w, h) => (w - 1) * (h - 1);

  // Out-of-range custom fields are pulled to the nearest legal value.
  function clampField(f) {
    const int = (v, d) => (Number.isFinite(+v) && v !== '' && v !== null ? Math.trunc(+v) : d);
    const h = clamp(int(f.h, 8), ...LIMITS.h);
    const w = clamp(int(f.w, 8), ...LIMITS.w);
    return { w, h, mines: clamp(int(f.mines, 10), LIMITS.minMines, maxMines(w, h)) };
  }

  class Game {
    constructor(w, h, mines, rng = Math.random) {
      this.w = w; this.h = h; this.mines = mines;
      this.mine = new Uint8Array(w * h);
      this.view = new Uint8Array(w * h);
      this.count = new Uint8Array(w * h);
      this.status = 'ready';           // ready | playing | won | lost
      this.hit = [];                   // mines that went off
      const pool = Array.from({ length: w * h }, (_, i) => i);
      for (let k = 0; k < mines; k++) {
        const j = k + Math.floor(rng() * (pool.length - k));
        [pool[k], pool[j]] = [pool[j], pool[k]];
        this.mine[pool[k]] = 1;
      }
      this.recount();
    }

    get over() { return this.status === 'won' || this.status === 'lost'; }

    // Goes below zero when there are more flags than mines, as the original did.
    get minesLeft() {
      let n = this.mines;
      for (const v of this.view) if (v === FLAG) n--;
      return n;
    }

    neighbours(i) {
      const x = i % this.w, y = (i - x) / this.w, out = [];
      for (let dy = -1; dy <= 1; dy++) for (let dx = -1; dx <= 1; dx++) {
        const nx = x + dx, ny = y + dy;
        if ((dx || dy) && nx >= 0 && ny >= 0 && nx < this.w && ny < this.h) out.push(ny * this.w + nx);
      }
      return out;
    }

    recount() {
      for (let i = 0; i < this.count.length; i++) {
        this.count[i] = this.neighbours(i).reduce((n, j) => n + this.mine[j], 0);
      }
    }

    // Open one square. Returns true if anything changed.
    dig(i) {
      if (this.over || this.view[i] === FLAG || this.view[i] === OPEN) return false;
      if (this.status === 'ready') {
        // The first square is never a mine: it moves to the first free square
        // from the top left, which is what the original does.
        if (this.mine[i]) {
          const free = this.mine.findIndex((m, j) => !m && j !== i);
          this.mine[i] = 0; this.mine[free] = 1;
          this.recount();
        }
        this.status = 'playing';
      }
      this.open([i]);
      return true;
    }

    // Open every unflagged neighbour of a number whose flags are all placed.
    chord(i) {
      if (this.status !== 'playing' || this.view[i] !== OPEN || !this.count[i]) return false;
      const near = this.neighbours(i);
      if (near.filter(j => this.view[j] === FLAG).length !== this.count[i]) return false;
      const todo = near.filter(j => this.view[j] === HIDDEN || this.view[j] === QUESTION);
      if (!todo.length) return false;
      this.open(todo);
      return true;
    }

    // Blank -> flag -> question mark (only with Marks on) -> blank.
    mark(i, questions) {
      if (this.over || this.view[i] === OPEN) return false;
      this.view[i] = this.view[i] === HIDDEN ? FLAG
        : this.view[i] === FLAG && questions ? QUESTION : HIDDEN;
      return true;
    }

    open(list) {
      const stack = [];
      for (const i of list) {
        if (this.mine[i]) this.hit.push(i);
        else stack.push(i);
      }
      while (stack.length) {
        const i = stack.pop();
        if (this.view[i] === OPEN || this.view[i] === FLAG) continue;
        this.view[i] = OPEN;
        if (!this.count[i]) stack.push(...this.neighbours(i));
      }
      if (this.hit.length) { this.status = 'lost'; return; }
      if (this.view.every((v, i) => v === OPEN || this.mine[i])) {
        this.status = 'won';
        this.mine.forEach((m, i) => { if (m) this.view[i] = FLAG; });
      }
    }

    toJSON() {
      return {
        w: this.w, h: this.h, mines: this.mines, status: this.status, hit: this.hit,
        mine: this.mine.join(''), view: this.view.join(''),
      };
    }

    // Rebuild a saved game; null if the save is not usable.
    static from(o) {
      try {
        const n = o.w * o.h, f = clampField(o);
        if (f.w !== o.w || f.h !== o.h || f.mines !== o.mines) return null;
        if (!/^[01]+$/.test(o.mine) || !/^[0-3]+$/.test(o.view)) return null;
        if (o.mine.length !== n || o.view.length !== n) return null;
        if (o.mine.split('1').length - 1 !== o.mines) return null;
        if (!['ready', 'playing', 'won', 'lost'].includes(o.status)) return null;
        const g = new Game(o.w, o.h, 0);
        g.mines = o.mines;
        g.mine.set([...o.mine].map(Number));
        g.view.set([...o.view].map(Number));
        g.status = o.status;
        g.hit = Array.isArray(o.hit) ? o.hit.filter(i => g.mine[i]) : [];
        g.recount();
        return g;
      } catch { return null; }
    }
  }

  return { Game, LEVELS, LIMITS, maxMines, clampField, HIDDEN, FLAG, QUESTION, OPEN };
});
