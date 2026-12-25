/* Pixel art, drawn from text bitmaps at whatever size the zoom asks for. */
(function (root) {
  'use strict';

  const INK = {
    K: '#000000', W: '#ffffff', R: '#ff0000', Y: '#ffff00', S: '#c0c0c0', N: '#808000', D: '#808080',
  };
  const MONO_INK = { K: '#000000', W: '#ffffff', R: '#000000', Y: '#ffffff', S: '#ffffff', N: '#000000', D: '#000000' };

  const COLOR = {
    face: '#c0c0c0', light: '#ffffff', dark: '#808080', boom: '#ff0000', ink: INK,
    digits: ['', '#0000ff', '#008000', '#ff0000', '#000080', '#800000', '#008080', '#000000', '#808080'],
    led: { bg: '#000000', on: '#ff0000', off: '#400000' },
  };
  const MONO = {
    mono: true, face: '#ffffff', light: '#ffffff', dark: '#000000', boom: '#000000', ink: MONO_INK,
    digits: Array(9).fill('#000000'),
    led: { bg: '#ffffff', on: '#000000', off: '#ffffff' },
  };

  // 8 x 10 glyphs, set in the 16 x 16 square at (4, 3).
  const DIGITS = {
    1: ['...XX...', '..XXX...', '.XXXX...', '...XX...', '...XX...', '...XX...', '...XX...', '...XX...', '.XXXXXX.', '.XXXXXX.'],
    2: ['.XXXXXX.', 'XXXXXXXX', 'XX....XX', '.....XXX', '...XXXX.', '.XXXX...', 'XXX.....', 'XX......', 'XXXXXXXX', 'XXXXXXXX'],
    3: ['XXXXXXX.', 'XXXXXXXX', '......XX', '......XX', '..XXXXX.', '..XXXXX.', '......XX', '......XX', 'XXXXXXXX', 'XXXXXXX.'],
    4: ['...XXXX.', '..XXXXX.', '..XX.XX.', '.XXX.XX.', '.XX..XX.', 'XXXXXXXX', 'XXXXXXXX', '.....XX.', '.....XX.', '.....XX.'],
    5: ['XXXXXXXX', 'XXXXXXXX', 'XX......', 'XX......', 'XXXXXXX.', 'XXXXXXXX', '......XX', '......XX', 'XXXXXXXX', 'XXXXXXX.'],
    6: ['.XXXXXX.', 'XXXXXXX.', 'XX......', 'XX......', 'XXXXXXX.', 'XXXXXXXX', 'XX....XX', 'XX....XX', 'XXXXXXXX', '.XXXXXX.'],
    7: ['XXXXXXXX', 'XXXXXXXX', '......XX', '......XX', '.....XX.', '.....XX.', '....XX..', '....XX..', '...XX...', '...XX...'],
    8: ['.XXXXXX.', 'XXXXXXXX', 'XX....XX', 'XX....XX', '.XXXXXX.', '.XXXXXX.', 'XX....XX', 'XX....XX', 'XXXXXXXX', '.XXXXXX.'],
    '?': ['..XXXX..', '.XX..XX.', '.XX..XX.', '.....XX.', '....XX..', '...XX...', '...XX...', '........', '...XX...', '...XX...'],
  };

  const FLAG = [
    '................', '................', '................',
    '.......RR.......', '.....RRRR.......', '....RRRRR.......', '.....RRRR.......', '.......RR.......',
    '........K.......', '........K.......', '......KKKK......', '....KKKKKKKK....', '....KKKKKKKK....',
    '................', '................', '................',
  ];
  const MINE = [
    '................', '................',
    '........K.......', '........K.......', '....K.KKKKK.K...', '.....KKKKKKK....',
    '....KKWWKKKKK...', '....KKWWKKKKK...', '..KKKKKKKKKKKKK.', '....KKKKKKKKK...',
    '....KKKKKKKKK...', '.....KKKKKKK....', '....K.KKKKK.K...', '........K.......', '........K.......',
    '................',
  ];
  const SHOVEL = [
    '.....NNNNNN.....', '.....N....N.....', '.....NNNNNN.....', '.......NN.......',
    '.......NN.......', '.......NN.......', '.......NN.......', '...KKKKNNKKKK...',
    '...KWSSSSSSDK...', '...KWSSSSSSDK...', '...KWSSSSSSDK...', '...KWSSSSSSDK...',
    '....KWSSSSDK....', '.....KWSSDK.....', '......KKKK......', '................',
  ];

  // Faces share a disc; each adds its own eyes and mouth. 17 x 17.
  const DISC = (() => {
    const inside = (x, y) => Math.hypot(x - 8, y - 8) <= 8.3;
    return Array.from({ length: 17 }, (_, y) => Array.from({ length: 17 }, (_, x) =>
      !inside(x, y) ? '.' : [[1, 0], [-1, 0], [0, 1], [0, -1]].some(([a, b]) => !inside(x + a, y + b)) ? 'K' : 'Y').join(''));
  })();
  const EYES = [[5, 5], [6, 5], [5, 6], [6, 6], [10, 5], [11, 5], [10, 6], [11, 6]];
  const cross = x => [[x, 4], [x + 2, 4], [x + 1, 5], [x, 6], [x + 2, 6]];
  const run = (y, a, b) => Array.from({ length: b - a + 1 }, (_, i) => [a + i, y]);
  const FEATURES = {
    smile: [...EYES, [4, 10], [12, 10], [5, 11], [11, 11], ...run(12, 6, 10)],
    ooh: [...EYES, ...run(9, 7, 9), ...run(13, 7, 9), [6, 10], [6, 11], [6, 12], [10, 10], [10, 11], [10, 12]],
    dead: [...cross(4), ...cross(10), ...run(10, 6, 10), [5, 11], [11, 11], [4, 12], [12, 12]],
    cool: [...run(5, 2, 14), ...run(6, 4, 7), ...run(6, 9, 12), ...run(7, 4, 7), ...run(7, 9, 12), ...run(8, 5, 6), ...run(8, 10, 11),
      [2, 6], [14, 6], [5, 11], [11, 11], ...run(12, 6, 10)],
  };
  const FACES = Object.fromEntries(Object.entries(FEATURES).map(([k, dots]) => {
    const g = DISC.map(r => [...r]);
    for (const [x, y] of dots) g[y][x] = 'K';
    return [k, g.map(r => r.join(''))];
  }));

  // Paint a bitmap of n units across into a square of `size` device pixels.
  function paint(c, rows, colours, size, n = 16, ox = 0, oy = 0) {
    const at = k => Math.round(k * size / n);
    rows.forEach((row, y) => {
      for (let x = 0; x < row.length;) {
        const ch = row[x];
        let e = x + 1;
        while (row[e] === ch) e++;
        const fill = typeof colours === 'string' ? (ch === 'X' ? colours : null) : colours[ch];
        if (fill) {
          c.fillStyle = fill;
          const l = at(ox + x), t = at(oy + y);
          c.fillRect(l, t, at(ox + e) - l, at(oy + y + 1) - t);
        }
        x = e;
      }
    });
  }

  function canvas(w, h = w) {
    const el = document.createElement('canvas');
    el.width = w; el.height = h;
    return el;
  }

  // Light top-left, dark bottom-right, mitred at the corners.
  function bevel(c, x, y, w, h, b, light, dark) {
    c.fillStyle = light;
    c.fillRect(x, y, w, h);
    c.fillStyle = dark;
    c.beginPath();
    c.moveTo(x + w, y); c.lineTo(x + w, y + h); c.lineTo(x, y + h);
    c.lineTo(x + b, y + h - b); c.lineTo(x + w - b, y + h - b); c.lineTo(x + w - b, y + b);
    c.fill();
  }

  // One square of the field, `size` device pixels across.
  function tile(name, size, p) {
    const el = canvas(size), c = el.getContext('2d');
    const raised = name === 'up' || name === 'flag' || name === 'q';
    if (raised) {
      const b = Math.max(1, Math.round(size / 8));
      bevel(c, 0, 0, size, size, b, p.light, p.dark);
      c.fillStyle = p.face;
      c.fillRect(b, b, size - 2 * b, size - 2 * b);
      if (p.mono) {
        // One-bit screens get grey by dithering; leave a clear plate for a mark.
        const at = k => Math.round(k * size / 16), plate = name !== 'up';
        c.fillStyle = p.dark;
        for (let y = 0; y < 14; y++) for (let x = y % 2; x < 14; x += 2) {
          if (plate && x > 2 && x < 13 && y > 1 && y < 14) continue;
          c.fillRect(at(x), at(y), at(x + 1) - at(x), at(y + 1) - at(y));
        }
      }
    } else {
      const line = Math.max(1, Math.round(size / 16));
      c.fillStyle = p.dark;
      c.fillRect(0, 0, size, size);
      c.fillStyle = name === 'boom' ? p.boom : p.face;
      c.fillRect(line, line, size - line, size - line);
    }
    if (name === 'flag') paint(c, FLAG, p.ink, size);
    if (name === 'q' || name === 'qdown') paint(c, DIGITS['?'], p.ink.K, size, 16, 4, 3);
    if (name === 'mine' || name === 'wrong') paint(c, MINE, p.ink, size);
    if (name === 'boom') paint(c, MINE, p.mono ? { K: '#ffffff', W: '#000000' } : p.ink, size);
    if (name === 'wrong') {
      c.strokeStyle = p.mono ? '#ffffff' : p.ink.R;
      c.lineWidth = Math.max(1.5, size / 9);
      const a = size * 0.17, b = size * 0.88;
      const x = () => { c.beginPath(); c.moveTo(a, a); c.lineTo(b, b); c.moveTo(b, a); c.lineTo(a, b); c.stroke(); };
      x();
      if (p.mono) { c.strokeStyle = '#000000'; c.lineWidth /= 2.5; x(); }
    }
    if (/^n[1-8]$/.test(name)) paint(c, DIGITS[name[1]], p.digits[name[1]], size, 16, 4, 3);
    return el;
  }

  const SEGMENTS = {
    a: [2.2, 1, 10.8, 1, 8.4, 3.4, 4.6, 3.4], d: [2.2, 22, 10.8, 22, 8.4, 19.6, 4.6, 19.6],
    f: [1.4, 1.8, 3.8, 4.2, 3.8, 9.5, 1.4, 10.9], b: [11.6, 1.8, 9.2, 4.2, 9.2, 9.5, 11.6, 10.9],
    e: [1.4, 12.1, 3.8, 13.5, 3.8, 18.8, 1.4, 21.2], c: [11.6, 12.1, 9.2, 13.5, 9.2, 18.8, 11.6, 21.2],
    g: [2.2, 11.5, 4.3, 10.3, 8.7, 10.3, 10.8, 11.5, 8.7, 12.7, 4.3, 12.7],
  };
  const LIT = { 0: 'abcdef', 1: 'bc', 2: 'abged', 3: 'abgcd', 4: 'fgbc', 5: 'afgcd', 6: 'afgedc', 7: 'abc', 8: 'abcdefg', 9: 'abcdfg', '-': 'g' };

  // Three seven-segment digits, 39 x 23 units.
  function led(el, value, p) {
    const c = el.getContext('2d'), k = el.width / 39;
    const text = value < 0 ? '-' + String(Math.min(99, -value)).padStart(2, '0') : String(Math.min(999, value)).padStart(3, '0');
    c.fillStyle = p.led.bg;
    c.fillRect(0, 0, el.width, el.height);
    [...text].forEach((ch, i) => {
      for (const s in SEGMENTS) {
        c.fillStyle = LIT[ch].includes(s) ? p.led.on : p.led.off;
        c.beginPath();
        const pts = SEGMENTS[s];
        for (let j = 0; j < pts.length; j += 2) c.lineTo((pts[j] + i * 13) * k, pts[j + 1] * k);
        c.fill();
      }
    });
  }

  function picture(el, name, p) {
    const c = el.getContext('2d');
    c.clearRect(0, 0, el.width, el.height);
    if (FACES[name]) paint(c, FACES[name], p.ink, el.width, 17);
    // The flag sits small in its square, so crop in when it stands alone.
    else if (name === 'flag') paint(c, FLAG, p.ink, el.width, 12, -2, -2);
    else paint(c, { mine: MINE, shovel: SHOVEL }[name], p.ink, el.width);
  }

  root.Sprites = { COLOR, MONO, tile, bevel, led, picture };
})(window);
