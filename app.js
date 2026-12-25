/* The window around the game: touch, zoom, menus, dialogs, clock and saving. */
{
  'use strict';
  const { Game, LEVELS, LIMITS, maxMines, clampField, HIDDEN, FLAG, QUESTION, OPEN } = Mines;
  const { COLOR, MONO, tile, bevel, led, picture } = Sprites;
  const $ = id => document.getElementById(id);

  /* ---------- What is remembered between visits ---------- */

  const store = {
    get(key, fallback) {
      try { return { ...fallback, ...JSON.parse(localStorage.getItem('mines.' + key)) }; } catch { return { ...fallback }; }
    },
    set(key, value) { try { localStorage.setItem('mines.' + key, JSON.stringify(value)); } catch { /* private mode */ } },
  };
  const NOBODY = { secs: 999, name: 'Anonymous' };
  const set = store.get('settings', {
    level: 'beginner', custom: { w: 8, h: 8, mines: 10 }, marks: true, color: true, sound: false,
    vibrate: true, turn: true, hold: 300, zoom: {}, name: '',
  });
  if (set.level !== 'custom' && !LEVELS[set.level]) set.level = 'beginner';
  set.custom = clampField(set.custom || {});
  const best = store.get('best', { beginner: NOBODY, intermediate: NOBODY, expert: NOBODY });
  const saveSettings = () => store.set('settings', set);

  let game, pal = set.color ? COLOR : MONO;
  let flagMode = false, minimized = false;

  /* ---------- Clock: runs only while the field is on screen ---------- */

  let banked = 0, since = 0, ticker = 0, shown = 0;
  const millis = () => banked + (since ? performance.now() - since : 0);
  const seconds = () => (game.status === 'ready' ? 0 : Math.min(999, 1 + Math.floor(millis() / 1000)));

  function syncClock() {
    const run = game.status === 'playing' && !document.hidden && !minimized && !document.querySelector('dialog[open]');
    if (run && !since) {
      since = performance.now();
      ticker = setInterval(showTime, 100);
    } else if (!run && since) {
      banked = millis(); since = 0;
      clearInterval(ticker);
    }
    showTime();
  }
  function showTime() {
    const s = seconds();
    if (s === shown) return;
    shown = s;
    led($('time'), s, pal);
    $('time').setAttribute('aria-label', s + ' seconds');
    if (since && s > 1) sound.tick();
  }

  const saveGame = () => store.set('game', { ...game.toJSON(), ms: Math.round(millis()), level: set.level });

  /* ---------- Sound and vibration ---------- */

  const sound = {
    ctx: null,
    wake() {
      if (!set.sound) return;
      try { this.ctx = this.ctx || new (window.AudioContext || window.webkitAudioContext)(); this.ctx.resume(); } catch { /* no audio */ }
    },
    notes(list, step, type = 'square') {
      if (!set.sound || !this.ctx) return;
      const t0 = this.ctx.currentTime;
      list.forEach((hz, i) => {
        const o = this.ctx.createOscillator(), g = this.ctx.createGain(), t = t0 + i * step;
        o.type = type; o.frequency.value = hz;
        g.gain.setValueAtTime(0.06, t);
        g.gain.setValueAtTime(0.06, t + step * 0.8);
        g.gain.linearRampToValueAtTime(0, t + step);
        o.connect(g).connect(this.ctx.destination);
        o.start(t); o.stop(t + step);
      });
    },
    tick() { this.notes([1000], 0.03); },
    win() { this.notes([523, 659, 784, 1047, 784, 1047], 0.09); },
    lose() { this.notes([220, 185, 156, 131, 110, 92, 78, 65], 0.07, 'sawtooth'); },
  };
  const canBuzz = typeof navigator.vibrate === 'function';
  const buzz = pattern => { if (set.vibrate && canBuzz) navigator.vibrate(pattern); };

  /* ---------- The view: zoom, pan and which way up ---------- */

  const board = $('board'), host = $('host'), ctx = board.getContext('2d');
  const coarse = matchMedia('(pointer: coarse)');
  const PAD = 8, MAX_CELL = 80;
  let dpr = 1, cell = 32, cs = 32, ox = 0, oy = 0, vw = 0, vh = 0, turned = false, dirty = false;
  let press = null, cursor = -1;

  const cols = () => (turned ? game.h : game.w);
  const rows = () => (turned ? game.w : game.h);
  // Turning is a true quarter turn clockwise, so the field never mirrors.
  const toView = i => {
    const x = i % game.w, y = (i - x) / game.w;
    return turned ? [game.h - 1 - y, x] : [x, y];
  };
  const fromView = (vx, vy) => {
    if (vx < 0 || vy < 0 || vx >= cols() || vy >= rows()) return -1;
    return turned ? (game.h - 1 - vx) * game.w + vy : vy * game.w + vx;
  };
  const pad = () => Math.round(PAD * dpr);
  const fitCell = (w, h) => Math.min((w - 2 * PAD) / cols(), (h - 2 * PAD) / rows());
  const zoomKey = () => (set.level === 'custom' ? `custom-${game.w}x${game.h}` : set.level);

  function minCell() { return Math.min(fitCell(vw / dpr, vh / dpr), MAX_CELL); }
  function setCell(c) {
    cell = Math.max(minCell(), Math.min(MAX_CELL, c));
    // Rounding down keeps a field that fits from becoming one that scrolls.
    cs = Math.max(4, Math.floor(cell * dpr + 0.01));
    $('out').disabled = cell <= minCell() + 0.01;
    $('in').disabled = cell >= MAX_CELL;
  }
  const spare = () => [vw - cols() * cs - 2 * pad(), vh - rows() * cs - 2 * pad()];
  function clampPan() {
    const [sx, sy] = spare();
    ox = sx >= 0 ? sx / 2 : Math.min(0, Math.max(sx, ox));
    oy = sy >= 0 ? sy / 2 : Math.min(0, Math.max(sy, oy));
  }
  const canPan = () => spare().some(s => s < 0);

  function zoomAt(c, px, py) {
    const u = (px - ox - pad()) / cs, v = (py - oy - pad()) / cs;
    setCell(c);
    ox = px - pad() - u * cs; oy = py - pad() - v * cs;
    clampPan(); redraw();
  }
  let zoomSave = 0;
  function keepZoom() {
    clearTimeout(zoomSave);
    zoomSave = setTimeout(() => { set.zoom[zoomKey()] = Math.round(cell * 10) / 10; saveSettings(); }, 300);
  }
  function zoomBy(f) { zoomAt(cell * f, vw / 2, vh / 2); keepZoom(); }

  // Size the window to the field, or to the screen if the field is bigger.
  function layout(recentre) {
    if (minimized) return;
    const mid = recentre || !vw ? null : [(vw / 2 - ox - pad()) / cs, (vh / 2 - oy - pad()) / cs];
    const wasTurned = turned;
    const desk = $('desk'), box = getComputedStyle(desk), win = $('win');
    const W = desk.clientWidth - parseFloat(box.paddingLeft) - parseFloat(box.paddingRight);
    const H = desk.clientHeight - parseFloat(box.paddingTop) - parseFloat(box.paddingBottom);
    const side = matchMedia('(orientation: landscape) and (max-height: 520px)').matches;

    win.style.width = win.style.height = host.style.height = '';
    host.style.height = '0px';
    const chromeH = side ? $('top').offsetHeight + 2 : win.offsetHeight;
    const chromeW = side ? 98 * 2 + 2 : 2;
    const roomy = W >= 640 && !side;
    const aw = (roomy ? W - 48 : W) - chromeW, ah = (roomy ? H - 48 : H) - chromeH;

    turned = set.turn && game.w !== game.h && (game.w > game.h) !== (aw > ah);
    const touch = coarse.matches, floor = touch ? 36 : 24, fit = fitCell(aw, ah);
    const start = fit >= floor - 2 ? Math.min(fit, touch ? 56 : 40) : floor;
    let hw = Math.min(aw, cols() * start + 2 * PAD), hh = Math.min(ah, rows() * start + 2 * PAD);
    if (aw - hw < 48) hw = aw;
    if (ah - hh < 24) hh = ah;
    if (side) { hh = ah; win.style.height = '100%'; }
    win.style.width = Math.max(hw + chromeW, side ? 0 : Math.min(W, 344)) + 'px';
    host.style.height = hh + 'px';

    dpr = window.devicePixelRatio || 1;
    vw = Math.round(host.clientWidth * dpr); vh = Math.round(host.clientHeight * dpr);
    if (board.width !== vw || board.height !== vh) { board.width = vw; board.height = vh; }
    document.documentElement.style.setProperty('--menu-h', `${Math.max(160, desk.clientHeight - $('menus').getBoundingClientRect().bottom - 8)}px`);

    setCell(set.zoom[zoomKey()] || start);
    if (mid && wasTurned === turned) {
      ox = vw / 2 - pad() - mid[0] * cs; oy = vh / 2 - pad() - mid[1] * cs;
    } else [ox, oy] = spare().map(s => s / 2);
    clampPan(); redraw();
  }

  /* ---------- Drawing ---------- */

  let tiles = {}, tilesFor = '';
  function sprite(name) {
    const key = cs + '/' + !!pal.mono;
    if (key !== tilesFor) { tiles = {}; tilesFor = key; }
    return tiles[name] || (tiles[name] = tile(name, cs, pal));
  }
  function spriteFor(i, sunk) {
    const v = game.view[i];
    if (v === OPEN) return 'n' + game.count[i];
    if (game.status === 'lost') {
      if (game.hit.includes(i)) return 'boom';
      if (v === FLAG && !game.mine[i]) return 'wrong';
      if (v !== FLAG && game.mine[i]) return 'mine';
    }
    if (v === FLAG) return 'flag';
    if (v === QUESTION) return sunk ? 'qdown' : 'q';
    return sunk ? 'n0' : 'up';
  }
  function redraw() {
    if (dirty) return;
    dirty = true;
    requestAnimationFrame(draw);
  }
  function draw() {
    dirty = false;
    const x0 = Math.round(ox) + pad(), y0 = Math.round(oy) + pad(), W = cols() * cs, H = rows() * cs;
    ctx.fillStyle = pal.face;
    ctx.fillRect(0, 0, vw, vh);
    // The sunken frame hugs the field, or the window where the field runs on.
    const b = Math.max(1, Math.round(3 * dpr)), fx = Math.max(pad(), x0), fy = Math.max(pad(), y0);
    const fw = Math.min(vw - pad(), x0 + W) - fx, fh = Math.min(vh - pad(), y0 + H) - fy;
    bevel(ctx, fx - b, fy - b, fw + 2 * b, fh + 2 * b, b, pal.dark, pal.light);
    ctx.save();
    ctx.beginPath(); ctx.rect(fx, fy, fw, fh); ctx.clip();

    const sunk = new Set();
    if (press && press.at >= 0) {
      if (game.view[press.at] !== OPEN) { if (!press.chord && !(flagMode && press.touch)) sunk.add(press.at); }
      if (game.view[press.at] === OPEN || press.chord) game.neighbours(press.at).forEach(j => sunk.add(j));
      if (press.chord) sunk.add(press.at);
    }
    const c0 = Math.max(0, Math.floor(-x0 / cs)), c1 = Math.min(cols(), Math.ceil((vw - x0) / cs));
    const r0 = Math.max(0, Math.floor(-y0 / cs)), r1 = Math.min(rows(), Math.ceil((vh - y0) / cs));
    for (let r = r0; r < r1; r++) for (let c = c0; c < c1; c++) {
      const i = fromView(c, r);
      ctx.drawImage(sprite(spriteFor(i, sunk.has(i))), x0 + c * cs, y0 + r * cs);
    }
    if (cursor >= 0) {
      const [c, r] = toView(cursor), w = Math.max(2, Math.round(2 * dpr));
      ctx.lineWidth = w; ctx.strokeStyle = pal.mono ? '#000000' : '#000080';
      ctx.strokeRect(x0 + c * cs + w / 2, y0 + r * cs + w / 2, cs - w, cs - w);
    }
    ctx.restore();
    // Slim position markers when part of the field is off screen.
    const [sx, sy] = spare(), t = Math.round(3 * dpr);
    ctx.fillStyle = pal.mono ? '#000000' : '#000080';
    if (sx < 0) ctx.fillRect(-ox / (vw - sx) * vw, vh - t, vw * vw / (vw - sx), t);
    if (sy < 0) ctx.fillRect(vw - t, -oy / (vh - sy) * vh, t, vh * vh / (vh - sy));
  }

  let mood = '';
  function face() {
    const m = game.status === 'won' ? 'cool' : game.status === 'lost' ? 'dead' : press && press.at >= 0 ? 'ooh' : 'smile';
    if (m !== mood) picture($('face').firstChild, mood = m, pal);
  }

  function refresh() {
    const left = game.minesLeft, won = game.status === 'won';
    led($('left'), left, pal);
    $('left').setAttribute('aria-label', left + ' mines left');
    $('mode').hidden = game.over; $('over').hidden = !game.over;
    if (game.over) $('result').textContent = won ? `Cleared in ${seconds()} s` : 'Boom!';
    face(); syncClock(); redraw();
  }

  // Colour or black and white changes every picture on the page.
  function repaint() {
    pal = set.color ? COLOR : MONO;
    document.documentElement.toggleAttribute('data-mono', !set.color);
    mood = ''; tilesFor = '';
    picture($('dig').firstChild, 'shovel', pal);
    picture($('flag').firstChild, 'flag', pal);
    picture($('icon').firstChild, 'mine', COLOR);
    picture(document.querySelector('.who canvas'), 'mine', COLOR);
    led($('time'), seconds(), pal);
    refresh();
  }

  /* ---------- Playing ---------- */

  function setMode(flag) {
    flagMode = flag;
    $('dig').setAttribute('aria-checked', !flag);
    $('flag').setAttribute('aria-checked', flag);
    $('dig').tabIndex = flag ? -1 : 0; $('flag').tabIndex = flag ? 0 : -1;
  }

  function newGame() {
    const f = set.level === 'custom' ? set.custom : LEVELS[set.level];
    const same = game && game.w === f.w && game.h === f.h;
    endPress(); stopGlide(); cursor = -1;
    game = new Game(f.w, f.h, f.mines);
    banked = since = 0; clearInterval(ticker);
    setMode(false);
    if (!same || !vw) layout(true);
    refresh(); saveGame();
  }
  function choose(level) { set.level = level; saveSettings(); newGame(); }

  function act(kind, i) {
    if (i < 0 || game.over) return false;
    const done = game.view[i] === OPEN ? game.chord(i) : kind === 'flag' ? game.mark(i, set.marks) : game.dig(i);
    if (!done) return false;
    if (game.over) {
      if (since) { banked = millis(); since = 0; clearInterval(ticker); }
      finish();
    }
    refresh(); saveGame();
    return true;
  }

  function finish() {
    overAt = performance.now();
    if (game.status === 'lost') { sound.lose(); buzz([60, 40, 160]); say('You hit a mine.'); return; }
    sound.win(); buzz([30, 50, 30, 50, 30]);
    const s = seconds();
    say(`You cleared the field in ${s} seconds.`);
    if (LEVELS[set.level] && s < best[set.level].secs) {
      const level = set.level;
      setTimeout(() => {
        $('record-l').textContent = LEVELS[level].name.toLowerCase();
        $('who').value = set.name || 'Anonymous';
        openDialog('record', () => {
          set.name = $('who').value.trim() || 'Anonymous';
          best[level] = { secs: s, name: set.name };
          store.set('best', best); saveSettings();
          showBest();
        });
        $('who').select();
      }, 700);
    }
  }
  let overAt = 0;
  const say = text => { $('say').textContent = text; };

  /* ---------- Touch and mouse ---------- */

  const fingers = new Map();
  let pan = null, pinch = null, holdTimer = 0, glide = 0;

  const spot = e => {
    const r = board.getBoundingClientRect();
    return [(e.clientX - r.left) * vw / r.width, (e.clientY - r.top) * vh / r.height];
  };
  const cellAt = ([px, py]) => (px < pad() || py < pad() || px >= vw - pad() || py >= vh - pad() ? -1 : fromView(Math.floor((px - Math.round(ox) - pad()) / cs), Math.floor((py - Math.round(oy) - pad()) / cs)));
  function endPress() { clearTimeout(holdTimer); press = null; }
  function stopGlide() { cancelAnimationFrame(glide); glide = 0; }

  board.addEventListener('pointerdown', e => {
    e.preventDefault();
    closeMenus(); cursor = -1;
    board.focus({ preventScroll: true });
    try { board.setPointerCapture(e.pointerId); } catch { /* already gone */ }
    const p = spot(e), moving = !!glide;
    stopGlide();
    fingers.set(e.pointerId, p);

    if (fingers.size === 2) {
      endPress(); pan = null;
      const [a, b] = [...fingers.values()];
      pinch = { d: Math.hypot(a[0] - b[0], a[1] - b[1]) || 1, cell, m: [(a[0] + b[0]) / 2, (a[1] + b[1]) / 2] };
      face(); redraw();
      return;
    }
    if (fingers.size > 2) return;

    const touch = e.pointerType !== 'mouse', at = game.over ? -1 : cellAt(p);
    if (!touch && e.button === 2) { act('flag', at); return; }
    // A touch that only stops a glide should not open a square.
    press = { at: moving ? -1 : at, from: p, first: at, touch, chord: e.button === 1 };
    if (touch && press.at >= 0 && game.view[at] !== OPEN) {
      holdTimer = setTimeout(() => {
        const kind = flagMode ? 'dig' : 'flag';
        press = null;
        if (act(kind, at) && kind === 'flag') { buzz(25); popUp(at, e.clientX, e.clientY); }
        face(); redraw();
      }, set.hold);
    }
    face(); redraw();
  });

  board.addEventListener('pointermove', e => {
    // Both mouse buttons together, as in the original.
    if (e.pointerType === 'mouse' && e.buttons === 3 && !game.over && !(press && press.chord)) {
      const p = spot(e);
      press = { at: cellAt(p), from: p, touch: false, chord: true };
      face(); redraw();
    }
    if (!fingers.has(e.pointerId)) return;
    const p = spot(e);
    fingers.set(e.pointerId, p);

    if (pinch && fingers.size >= 2) {
      const [a, b] = [...fingers.values()], m = [(a[0] + b[0]) / 2, (a[1] + b[1]) / 2];
      ox += m[0] - pinch.m[0]; oy += m[1] - pinch.m[1];
      pinch.m = m;
      zoomAt(pinch.cell * Math.hypot(a[0] - b[0], a[1] - b[1]) / pinch.d, m[0], m[1]);
      return;
    }
    if (pan) {
      const now = performance.now(), dt = Math.max(1, now - pan.t);
      const dx = p[0] - pan.p[0], dy = p[1] - pan.p[1];
      pan.v = [pan.v[0] * 0.6 + dx / dt * 0.4, pan.v[1] * 0.6 + dy / dt * 0.4];
      pan.p = p; pan.t = now;
      ox += dx; oy += dy;
      clampPan(); redraw();
      return;
    }
    if (!press) return;
    if (canPan()) {
      if (Math.hypot(p[0] - press.from[0], p[1] - press.from[1]) > (press.touch ? 10 : 6) * dpr) {
        endPress();
        pan = { p, t: performance.now(), v: [0, 0] };
        face(); redraw();
      }
    } else {
      // The whole field is on screen: slide to another square, or off to cancel.
      const at = game.over ? -1 : cellAt(p);
      if (at !== press.at) {
        clearTimeout(holdTimer);
        press.at = at;
        face(); redraw();
      }
    }
  });

  function lift(e) {
    if (!fingers.delete(e.pointerId)) return;
    if (pinch) {
      if (fingers.size < 2) {
        pinch = null; keepZoom();
        const [rest] = fingers.values();
        if (rest) pan = { p: rest, t: performance.now(), v: [0, 0] };
      }
      return;
    }
    if (pan) {
      const [x, y] = pan.v, fresh = performance.now() - pan.t < 60;
      pan = null;
      if (fresh && !matchMedia('(prefers-reduced-motion: reduce)').matches) coast(x, y);
      return;
    }
    const p = press;
    sound.wake(); // iOS only unlocks audio as a finger lifts
    endPress();
    if (p && e.type === 'pointerup' && p.at >= 0) {
      if (!p.chord || game.view[p.at] === OPEN) act(flagMode && p.touch ? 'flag' : 'dig', p.at);
    }
    face(); redraw();
  }
  board.addEventListener('pointerup', lift);
  board.addEventListener('pointercancel', lift);

  function coast(x, y) {
    let last = performance.now();
    const step = now => {
      const dt = Math.min(40, now - last), k = Math.pow(0.996, dt);
      last = now;
      ox += x * dt; oy += y * dt;
      x *= k; y *= k;
      clampPan(); redraw();
      glide = Math.hypot(x, y) > 0.03 * dpr ? requestAnimationFrame(step) : 0;
    };
    if (Math.hypot(x, y) > 0.1 * dpr) glide = requestAnimationFrame(step);
  }

  // Show what the finger is covering.
  let popTimer = 0;
  function popUp(i, x, y) {
    const el = $('pop'), v = game.view[i];
    const c = el.getContext('2d');
    c.clearRect(0, 0, 192, 192);
    if (v === FLAG) picture(el, 'flag', pal);
    else if (v === QUESTION) c.drawImage(tile('qdown', 192, pal), 24, 24, 168, 168, 24, 24, 144, 144);
    else return;
    const r = document.documentElement;
    el.style.left = Math.min(r.clientWidth - 36, Math.max(36, x)) + 'px';
    el.style.top = Math.max(100, y) + 'px';
    el.hidden = true; void el.offsetWidth; el.hidden = false;
    clearTimeout(popTimer);
    popTimer = setTimeout(() => { el.hidden = true; }, 560);
  }

  board.addEventListener('wheel', e => {
    e.preventDefault();
    if (e.ctrlKey || e.metaKey) { zoomAt(cell * Math.exp(-e.deltaY / 200), ...spot(e)); keepZoom(); return; }
    ox -= e.deltaX * dpr; oy -= e.deltaY * dpr;
    clampPan(); redraw();
  }, { passive: false });
  document.addEventListener('contextmenu', e => { if (e.target.tagName !== 'INPUT') e.preventDefault(); });
  // Safari zooms the page on pinch and double tap unless told not to.
  for (const t of ['gesturestart', 'dblclick']) document.addEventListener(t, e => e.preventDefault(), { passive: false });

  /* ---------- Keyboard ---------- */

  board.addEventListener('keydown', e => {
    const step = { ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [0, -1], ArrowDown: [0, 1] }[e.key];
    if (step) {
      const [c, r] = cursor < 0 ? [0, 0] : toView(cursor);
      const next = cursor < 0 ? fromView(0, 0) : fromView(c + step[0], r + step[1]);
      if (next >= 0) { cursor = next; follow(); }
    } else if ((e.key === ' ' || e.key === 'Enter') && cursor >= 0) act('dig', cursor);
    else if (/^f$/i.test(e.key) && cursor >= 0) act('flag', cursor);
    else return;
    e.preventDefault(); redraw();
    if (cursor >= 0 && !game.over) {
      const [c, r] = toView(cursor), v = game.view[cursor];
      say(`Row ${r + 1}, column ${c + 1}: ${v === OPEN ? game.count[cursor] || 'clear' : v === FLAG ? 'flag' : v === QUESTION ? 'question mark' : 'covered'}`);
    }
  });
  function follow() {
    const [c, r] = toView(cursor), x = pad() + c * cs, y = pad() + r * cs;
    ox = Math.min(-x + vw - 2 * cs, Math.max(cs - x, ox));
    oy = Math.min(-y + vh - 2 * cs, Math.max(cs - y, oy));
    clampPan();
  }

  /* ---------- Menus: the Game menu is the original's, Phone is new ---------- */

  const check = (key, after) => ({ on: () => set[key], do: () => { set[key] = !set[key]; saveSettings(); if (after) after(); } });
  const hold = ms => ({ radio: true, on: () => set.hold === ms, do: () => { set.hold = ms; saveSettings(); } });
  const level = id => ({ radio: true, on: () => set.level === id, do: () => choose(id) });
  const MENUS = {
    Game: [
      { text: 'New', key: 'F2', do: newGame }, '-',
      { text: 'Beginner', ...level('beginner') },
      { text: 'Intermediate', ...level('intermediate') },
      { text: 'Expert', ...level('expert') },
      { text: 'Custom...', radio: true, on: () => set.level === 'custom', do: showCustom }, '-',
      { text: 'Marks (?)', ...check('marks') },
      { text: 'Color', ...check('color', repaint) },
      { text: 'Sound', ...check('sound', () => { sound.wake(); sound.tick(); }) }, '-',
      { text: 'Best times...', do: showBest }, '-',
      { text: 'Exit', do: minimize },
    ],
    Phone: [
      { text: 'Fit field to screen', do: () => { zoomAt(0, vw / 2, vh / 2); keepZoom(); } },
      { text: 'Turn field with phone', ...check('turn', () => layout()) },
      { text: 'Vibrate', ...check('vibrate', () => buzz(25)), off: !canBuzz }, '-',
      { text: 'Quick hold', ...hold(200) },
      { text: 'Normal hold', ...hold(300) },
      { text: 'Slow hold', ...hold(500) },
    ],
    Help: [
      { text: 'How to play', key: 'F1', do: () => openDialog('help') }, '-',
      { text: 'About Minesweeper...', do: () => openDialog('about') },
    ],
  };

  $('menus').innerHTML = Object.keys(MENUS).map(m =>
    `<div class="menu"><button id="menu-${m}" aria-haspopup="menu" aria-expanded="false"><u>${m[0]}</u>${m.slice(1)}</button><ul role="menu" aria-labelledby="menu-${m}" hidden></ul></div>`).join('');
  let openMenu = '';
  const menuEl = m => $('menu-' + m).nextElementSibling;

  function closeMenus() {
    if (!openMenu) return;
    $('menu-' + openMenu).setAttribute('aria-expanded', 'false');
    menuEl(openMenu).hidden = true;
    openMenu = '';
  }
  function showMenu(m, focus) {
    closeMenus();
    openMenu = m;
    let cut = false;
    menuEl(m).classList.toggle('long', MENUS[m].filter(it => it !== '-').length > 7);
    menuEl(m).innerHTML = MENUS[m].map((it, n) => {
      if (it === '-') { cut = true; return ''; }
      const li = `<li role="none"${cut ? ' class="cut"' : ''}><button role="${it.radio ? 'menuitemradio' : it.on ? 'menuitemcheckbox' : 'menuitem'}"${it.on ? ` aria-checked="${!!it.on()}"` : ''}${it.off ? ' disabled' : ''} data-n="${n}">${it.text}${it.key ? `<kbd>${it.key}</kbd>` : ''}</button></li>`;
      cut = false;
      return li;
    }).join('');
    menuEl(m).hidden = false;
    $('menu-' + m).setAttribute('aria-expanded', 'true');
    if (focus) menuEl(m).querySelector('button').focus();
  }
  $('menus').addEventListener('click', e => {
    const b = e.target.closest('button');
    if (!b) return;
    if (b.dataset.n) {
      const item = MENUS[openMenu][b.dataset.n];
      closeMenus(); item.do();
    } else {
      const m = b.id.slice(5);
      if (openMenu === m) closeMenus(); else showMenu(m, e.detail === 0);
    }
  });
  document.addEventListener('pointerdown', e => { if (openMenu && !e.target.closest('#menus')) closeMenus(); });
  document.addEventListener('keydown', e => {
    if (e.key === 'F2') { e.preventDefault(); if (!document.querySelector('dialog[open]') && !minimized) newGame(); }
    if (e.key === 'F1') { e.preventDefault(); if (!document.querySelector('dialog[open]') && !minimized) openDialog('help'); }
    if (!openMenu) return;
    if (e.key === 'Escape') { const m = openMenu; closeMenus(); $('menu-' + m).focus(); }
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      e.preventDefault();
      const list = [...menuEl(openMenu).querySelectorAll('button:not(:disabled)')], n = list.indexOf(document.activeElement);
      list[(n + (e.key === 'ArrowDown' ? 1 : -1) + list.length) % list.length].focus();
    }
    if (e.key === 'ArrowLeft' || e.key === 'ArrowRight') {
      e.preventDefault();
      const names = Object.keys(MENUS), n = names.indexOf(openMenu);
      showMenu(names[(n + (e.key === 'ArrowRight' ? 1 : -1) + names.length) % names.length], true);
    }
  });

  /* ---------- Dialogs ---------- */

  function openDialog(id, then) {
    const d = $(id);
    d.returnValue = '';
    d.showModal();
    d.onclose = () => { syncClock(); if (then) then(d.returnValue); };
    syncClock();
  }

  const FIELDS = [['h', 'Height'], ['w', 'Width'], ['mines', 'Mines']];
  document.querySelector('.fields').innerHTML = FIELDS.map(([k, name]) => `
    <div class="field"><label for="f-${k}">${name}</label>
    <button type="button" class="btn" data-f="${k}" data-by="-1" aria-label="Less ${name.toLowerCase()}">&minus;</button>
    <input id="f-${k}" inputmode="numeric" pattern="[0-9]*" maxlength="3" autocomplete="off">
    <button type="button" class="btn" data-f="${k}" data-by="1" aria-label="More ${name.toLowerCase()}">+</button>
    <small id="r-${k}"></small></div>`).join('');
  const readField = () => Object.fromEntries(FIELDS.map(([k]) => [k, $('f-' + k).value]));
  function ranges() {
    const f = clampField(readField());
    $('r-h').textContent = LIMITS.h.join(' to ');
    $('r-w').textContent = LIMITS.w.join(' to ');
    $('r-mines').textContent = `${LIMITS.minMines} to ${maxMines(f.w, f.h)}`;
  }
  function fillField(f) { for (const [k] of FIELDS) $('f-' + k).value = f[k]; ranges(); }
  function bump(k, by) {
    const f = readField();
    f[k] = (+f[k] || 0) + by;
    fillField(clampField(f));
  }
  let repeat = 0;
  const stopRepeat = () => { clearTimeout(repeat); repeat = 0; };
  document.querySelector('.fields').addEventListener('pointerdown', e => {
    const b = e.target.closest('[data-f]');
    if (!b) return;
    const go = wait => { repeat = setTimeout(() => { bump(b.dataset.f, +b.dataset.by); go(60); }, wait); };
    stopRepeat(); go(400);
  });
  for (const t of ['pointerup', 'pointercancel']) addEventListener(t, stopRepeat);
  document.querySelector('.fields').addEventListener('click', e => {
    const b = e.target.closest('[data-f]');
    if (b) bump(b.dataset.f, +b.dataset.by);
  });
  document.querySelector('.fields').addEventListener('input', ranges);

  function showCustom() {
    fillField(set.level === 'custom' ? set.custom : LEVELS[set.level]);
    openDialog('custom', v => {
      if (v !== 'ok') return;
      set.custom = clampField(readField());
      choose('custom');
    });
    document.activeElement.blur();
  }

  function showBest() {
    const body = document.querySelector('#best tbody');
    body.replaceChildren(...Object.entries(LEVELS).map(([id, l]) => {
      const tr = document.createElement('tr');
      const cells = [l.name + ':', best[id].secs + ' seconds', best[id].name];
      cells.forEach((text, n) => {
        const td = document.createElement(n ? 'td' : 'th');
        td.textContent = text;
        tr.append(td);
      });
      return tr;
    }));
    $('reset').textContent = 'Reset scores';
    if (!$('best').open) openDialog('best');
  }
  $('reset').addEventListener('click', () => {
    if ($('reset').textContent !== 'Really reset?') { $('reset').textContent = 'Really reset?'; return; }
    for (const id in LEVELS) best[id] = NOBODY;
    store.set('best', best);
    showBest();
  });

  /* ---------- Buttons, minimizing and leaving ---------- */

  $('face').addEventListener('click', () => { sound.wake(); newGame(); });
  $('again').addEventListener('click', () => { if (performance.now() - overAt > 350) { sound.wake(); newGame(); } });
  $('dig').addEventListener('click', () => setMode(false));
  $('flag').addEventListener('click', () => setMode(true));
  $('mode').addEventListener('keydown', e => {
    if (!/^Arrow/.test(e.key)) return;
    e.preventDefault(); setMode(!flagMode); $(flagMode ? 'flag' : 'dig').focus();
  });
  $('in').addEventListener('click', () => zoomBy(1.25));
  $('out').addEventListener('click', () => zoomBy(0.8));

  function minimize() {
    minimized = true;
    $('win').hidden = true; $('icon').hidden = false;
    endPress(); syncClock(); saveGame();
  }
  $('min').addEventListener('click', minimize);
  $('ctl').addEventListener('click', minimize);
  $('icon').addEventListener('click', () => {
    minimized = false;
    $('win').hidden = false; $('icon').hidden = true;
    layout(); refresh();
  });

  document.addEventListener('visibilitychange', () => { syncClock(); saveGame(); });
  addEventListener('pagehide', saveGame);
  let sized = 0;
  addEventListener('resize', () => { cancelAnimationFrame(sized); sized = requestAnimationFrame(() => layout()); });

  /* ---------- Start: pick up the game that was left, or deal a new one ---------- */

  function start(carried) {
    const saved = carried && carried.view ? carried : store.get('game', {});
    const old = saved.level === set.level ? Game.from(saved) : null;
    if (old) {
      game = old;
      banked = Math.max(0, +saved.ms || 0);
      setMode(false);
      layout(true);
    } else newGame();
    repaint();
  }
  // On claude.ai a new version of the page can hand the game over directly.
  const hot = window.claude && window.claude.hot;
  if (hot && hot.snapshot) hot.snapshot(() => ({ ...game.toJSON(), ms: Math.round(millis()), level: set.level }));
  if (hot && hot.ready) hot.ready(start); else start(hot && hot.data);

  // Offline play once installed. Skipped inside another site's frame.
  if ('serviceWorker' in navigator && window.top === window && /^https?:$/.test(location.protocol)) {
    navigator.serviceWorker.register('sw.js').catch(() => {});
  }
}
