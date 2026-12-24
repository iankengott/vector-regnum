'use strict';
// Paints one cuboid face at a time. Nothing here is random: the same seed gives the same pixels.
const {RAMPS, KIND} = require('./palette');
const {Canvas} = require('./png');
const hex = s => [parseInt(s.slice(0, 2), 16), parseInt(s.slice(2, 4), 16), parseInt(s.slice(4, 6), 16), 255];
const TABLE = Object.fromEntries(Object.entries(RAMPS).map(([k, v]) => [k, v.map(hex)]));
const clamp = (v, a, b) => Math.max(a, Math.min(b, v));
function hash(x, y, s) {
  let h = Math.imul(x + 101, 374761393) ^ Math.imul(y + 57, 668265263) ^ Math.imul(s + 13, 1274126177);
  h = Math.imul(h ^ (h >>> 13), 1274126177); return ((h ^ (h >>> 16)) >>> 0) / 4294967296;
}
const shade = (ramp, v) => TABLE[ramp][clamp(Math.round(v), 0, 4)];

// The same marks the grimoire draws (InkGlyphs.java), in its 16 by 16 box.
const GLYPH = {
  arcane: 'M8,1.5 L13.6,11.2 L2.4,11.2 L8,1.5 M8,14.5 L2.4,4.8 L13.6,4.8 L8,14.5',
  circle: 'C8,8,6.5 C8,8,3.5 D8,1.5 D13.6,11.2 D2.4,11.2 D8,8',
  execute: 'M8,1 L9.9,6 L15,6.2 L11,9.4 L12.5,14.5 L8,11.5 L3.5,14.5 L5,9.4 L1,6.2 L6.1,6 L8,1',
  signal: 'D8,12 A8,12,3.5,-145,-35 A8,12,6.5,-145,-35 A8,12,9.5,-140,-40',
  flame: 'M8,1.5 L11.5,6 L12,10 L10,13.5 L6,13.5 L4,10 L5,7 L7,8 L8,1.5',
  nature: 'M3,13 L12.5,3.5 M12.5,3.5 L5,4.5 L3.5,9 L5,11 M12.5,3.5 L11.5,10.5 L7,12.5 L5,11 M8.5,7.5 L8.5,5 M7,9 L10,9',
  link: 'M1.5,8 L5,8 M11,8 L14.5,8 M5,5.5 L8.5,5.5 L8.5,10.5 L5,10.5 L5,5.5 M7.5,4 L11,4 L11,12 L7.5,12',
  sound: 'M2,6 L4.5,6 L8,3 L8,13 L4.5,10 L2,10 L2,6 A8,8,3.5,-45,45 A8,8,6,-45,45',
  capture: 'A8,8,6,-40,220 M5,5.5 L8,8.5 L11,5.5 M8,8.5 L8,1.5',
  eye: 'A8,12,7,215,325 A8,4,7,35,145 C8,8,1.7 D8,8',
  anchor: 'C8,3.5,1.8 M8,5.3 L8,14 M5,7.5 L11,7.5 A8,8.5,5.5,10,170',
  spin: 'D8,8 A8,8,5.5,-80,200 M10,.8 L8.9,2.6 L10.8,3.8',
  coupling: 'M1.5,8 L3.5,5 L5.5,8 L7.5,11 L9.5,8 L11.5,5 L14.5,8 M4,12.5 L12,12.5 M4,2.5 L12,2.5',
  closed: 'M2.5,2.5 L13.5,13.5 M13.5,2.5 L2.5,13.5 C8,8,6.5',
  heat: 'M8,1.5 L11.5,6 L12,10 L10,13.5 L6,13.5 L4,10 L5,7 L7,8 L8,1.5 M8,9.5 L8,12',
  // Signature shapes of the three wizard sets, for cloth and metal alike.
  star4: 'M8,.5 L10.4,5.6 L15.5,8 L10.4,10.4 L8,15.5 L5.6,10.4 L.5,8 L5.6,5.6 L8,.5 D8,8',
  moon: 'C8,8,7',  // cut to a crescent below
  fork: 'M8,15 L8,8 M8,10 L3,5 L3,1 M8,8 L12.5,4.5 L12.5,1 M5,7 L1.5,7 M10.5,6.2 L14.5,7.5',
  kite: 'M8,.5 L12.5,7 L8,15.5 L3.5,7 L8,.5 M8,4 L10,7.2 L8,11.5 L6,7.2 L8,4',
};
function strokes(text) {
  const lines = []; let pen = null;
  const arc = (cx, cy, r, a, b) => { let last = null; for (let i = 0; i <= 24; i++) { const t = (a + (b - a) * i / 24) * Math.PI / 180, p = [cx + r * Math.cos(t), cy + r * Math.sin(t)]; if (last) lines.push([last, p]); last = p; } pen = last; };
  for (const word of text.split(' ')) {
    const v = word.slice(1).split(',').map(Number);
    if (word[0] === 'M') pen = v;
    if (word[0] === 'L') { lines.push([pen, v]); pen = v; }
    if (word[0] === 'D') lines.push([v, v]);
    if (word[0] === 'C') arc(v[0], v[1], v[2], 0, 360);
    if (word[0] === 'A') arc(...v);
  }
  return lines;
}
function glyph(c, name, ramp, cx, cy, size, opts = {}) {
  const put = (x, y, v, r = ramp) => { if (x >= 0 && y >= 0 && x < c.w && y < c.h) c.set(x, y, shade(r, v)); };
  const cells = new Set(), k = size / 16;
  for (const [a, b] of strokes(GLYPH[name])) {
    const p = [cx + (a[0] - 8) * k, cy + (a[1] - 8) * k], q = [cx + (b[0] - 8) * k, cy + (b[1] - 8) * k];
    const n = Math.max(1, Math.ceil(Math.hypot(q[0] - p[0], q[1] - p[1]) * 2));
    for (let i = 0; i <= n; i++) cells.add([Math.floor(p[0] + (q[0] - p[0]) * i / n), Math.floor(p[1] + (q[1] - p[1]) * i / n)].join());
  }
  if (opts.fill) fillStar(cells, c.w, c.h);
  if (name === 'moon') for (const id of [...cells]) { const [x, y] = id.split(',').map(Number); if (Math.hypot(x + .5 - cx - 3.4 * k, y + .5 - cy + 1.6 * k) < 5.6 * k) cells.delete(id); }
  const list = [...cells].map(s => s.split(',').map(Number));
  if (opts.under) for (const [x, y] of list) if (!cells.has([x, y + 1].join())) put(x, y + 1, 0, opts.under);
  for (const [x, y] of list) put(x, y, 3 + (y < cy ? 0.7 : -0.6) + (hash(x, y, 5) > .8 ? .5 : 0));
}
// Fills whatever the outline encloses.
function fillStar(cells, w, h) {
  const seen = new Set(), todo = [];
  for (let x = -1; x <= w; x++) todo.push([x, -1], [x, h]);
  for (let y = -1; y <= h; y++) todo.push([-1, y], [w, y]);
  while (todo.length) {
    const [x, y] = todo.pop(), id = [x, y].join();
    if (x < -1 || y < -1 || x > w || y > h || seen.has(id) || cells.has(id)) continue;
    seen.add(id); todo.push([x + 1, y], [x - 1, y], [x, y + 1], [x, y - 1]);
  }
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) if (!seen.has([x, y].join())) cells.add([x, y].join());
}

const BASE = {
  stone(x, y, w, h, s) {
    const big = hash(x >> 2, y >> 1, s), small = hash(x, y, s + 9);
    let v = 1.9 + (big - .5) * .95 + (small - .5) * .35;
    if (small > .985) v -= .8;
    return v;
  },
  wood(x, y, w, h, s) {
    const along = h >= w, a = along ? x : y, b = along ? y : x;
    let v = 1.9 + (hash(a, (b + (hash(a, 0, s) * 9 | 0)) >> 3, s) - .5) * 1.7 + (hash(a, b, s + 3) - .5) * .4;
    if (hash(a, b >> 2, s + 21) > .93) v -= 1;
    return v;
  },
  metal(x, y, w, h, s) { const d = (x + y) / Math.max(4, w + h - 2); return 2.5 - d * 1.5 + (Math.abs(d - .3) < .07 ? 1 : 0) + (hash(x, y, s) - .5) * .6; },
  cloth(x, y, w, h, s) {
    const f = Math.sin((x + hash(0, 0, s) * 6) * 1.15 + Math.sin(y * .28 + s) * .8);
    return 1.75 + f * .75 + (.4 - y / Math.max(1, h)) * .5 + ((x + y) & 1 ? .18 : -.18);
  },
  leather(x, y, w, h, s) { return 1.8 + (hash(x >> 1, y >> 1, s) - .5) * .9 + (hash(x, y, s) - .5) * .5; },
  page(x, y, w, h, s) { return 2.8 + (y & 1 ? -.7 : .4) + (hash(x, y, s) - .5) * .5; },
  rope(x, y, w, h, s) { return 2 + ((x + y) % 3 - 1) * 1.1 + (hash(x, y, s) - .5) * .3; },
  leaf(x, y, w, h, s) { return 2 + (hash(x >> 1, y >> 1, s) - .5) * 2 + (hash(x, y, s) - .5) * .7; },
  bone(x, y, w, h, s) { return 2.5 + (hash(x >> 1, y >> 2, s) - .5) * .9 + (hash(x, y, s) > .95 ? -1 : 0); },
  crystal(x, y, w, h, s) {
    const u = x / Math.max(1, w - 1), t = y / Math.max(1, h - 1);
    const cut = .38 + hash(1, 1, s) * .25, facet = u < cut ? 2.9 : 1.5;
    const band = w > 4 && h > 6 && Math.abs((u * w + y * .6 + hash(2, 2, s) * 9) % 11) < 1 ? .7 : 0;
    return facet + band + (.5 - t) * 1.7 + (hash(x, y, s) - .5) * .15;
  },
};
const EDGE = {stone: 1, wood: .8, metal: 1.4, cloth: .35, leather: .8, page: .2, rope: .3, leaf: .4, bone: .8, crystal: 1.4};

function face(side, w, h, mat, o = {}) {
  const c = new Canvas(w, h), kind = KIND[mat], s = o.seed || 0, e = EDGE[kind];
  if (!kind) throw new Error('unknown material ' + mat);
  const tilt = side === 'up' ? .35 : side === 'down' ? -.8 : 0;
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) {
    let v = BASE[kind](x, y, w, h, s) + tilt;
    if (w > 3 && h > 3) {
      if (y === 0) v += e; else if (x === 0) v += e * .6;
      if (y === h - 1) v -= e; else if (x === w - 1) v -= e * .7;
    } else if (h > w ? x === 0 : y === 0) v += e * .6;
    c.set(x, y, shade(mat, v));
  }
  for (const b of o.trim || []) {  // {at:'bottom', size, mat, style}
    if (b.sides && !b.sides.includes(side)) continue;
    if (side === 'up' || side === 'down') continue;
    const n = b.size, vertical = b.at === 'left' || b.at === 'right', len = vertical ? h : w;
    for (let k = 0; k < n; k++) for (let i = 0; i < len; i++) {
      const [x, y] = b.at === 'bottom' ? [i, h - 1 - (b.inset || 0) - k] : b.at === 'top' ? [i, (b.inset || 0) + k] : b.at === 'left' ? [(b.inset || 0) + k, i] : [w - 1 - (b.inset || 0) - k, i];
      if (x < 0 || y < 0 || x >= w || y >= h) continue;
      let v = 2.4 + (k === n - 1 ? 1 : 0) - (k === 0 && n > 1 ? 1 : 0) + (hash(i, k, s) - .5) * .6, m = b.mat;
      if (b.style === 'stitch' && i % 3 === 2) continue;
      if (b.style === 'diamond' && k > 0 && k < n - 1 && (i + k) % 4 === 0) { v = 4; }
      if (b.style === 'teeth' && k === n - 1 && i % 4 > 1) continue;
      c.set(x, y, shade(m, v));
    }
  }
  for (const d of o.decal || []) {
    if (d.sides && !d.sides.includes(side)) continue;
    const size = d.size || Math.min(w, h) - 2;
    glyph(c, d.glyph, d.mat, w / 2 + (d.x || 0), h / 2 + (d.y || 0), size, {under: d.under === undefined ? mat : d.under, fill: d.fill});
  }
  if (o.sparkle && !['up', 'down'].includes(side)) for (let y = 0; y < h; y++) for (let x = 0; x < w; x++)
    if (hash(x, y, s + 77) > .955) c.set(x, y, shade(o.sparkle, 2 + hash(y, x, s) * 2));
  return c;
}
module.exports = {face, hash, shade, GLYPH};
