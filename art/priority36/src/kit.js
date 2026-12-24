'use strict';
// Cuboid modelling kit for priority 36. It packs one painted tile per face into a private atlas.
const fs = require('node:fs'), path = require('node:path');
const paint = require('./paint'), {Canvas} = require('./png');
const OUT = path.resolve(process.env.PRIORITY36_OUT || path.join(__dirname, '../resources/assets/vector_regnum'));
const r4 = n => Math.round(n * 1e4) / 1e4;
const TURN = {north: 'east', east: 'south', south: 'west', west: 'north'};

function save(rel, data) {
  const to = path.join(OUT, rel); fs.mkdirSync(path.dirname(to), {recursive: true}); fs.writeFileSync(to, data);
}
function json(v) {
  return JSON.stringify(v, null, 1).replace(/\[\s+(-?[\d.]+(?:,\s+-?[\d.]+)*)\s+\]/g, (_, t) => '[' + t.replace(/,\s+/g, ', ') + ']') + '\n';
}
/** Packs tiles into the smallest square power-of-two sheet, with a one-pixel gutter copied from each edge. */
function pack(tiles) {
  const order = [...tiles].sort((a, b) => b.c.h - a.c.h || b.c.w - a.c.w);
  for (let size = 16; size <= 256; size *= 2) {
    let x = 0, y = 0, row = 0, ok = true;
    for (const t of order) {
      const w = t.c.w + 2, h = t.c.h + 2;
      if (w > size) { ok = false; break; }
      if (x + w > size) { x = 0; y += row; row = 0; }
      if (y + h > size) { ok = false; break; }
      t.x = x + 1; t.y = y + 1; x += w; row = Math.max(row, h);
    }
    if (ok) return size;
  }
  throw new Error('atlas overflows 256 pixels');
}
function sheet(tiles, size) {
  const c = new Canvas(size, size), sum = [0, 0, 0]; let n = 0;
  for (const t of tiles) for (let i = 0; i < t.c.d.length; i += 4) { for (let k = 0; k < 3; k++) sum[k] += t.c.d[i + k]; n++; }
  const mean = sum.map(v => Math.round(v / n));
  for (let y = 0; y < size; y++) for (let x = 0; x < size; x++) c.set(x, y, mean);  // opaque, so mipmaps never darken an edge
  for (const t of tiles) for (let y = -1; y <= t.c.h; y++) for (let x = -1; x <= t.c.w; x++)
    c.set(t.x + x, t.y + y, t.c.get(Math.max(0, Math.min(t.c.w - 1, x)), Math.max(0, Math.min(t.c.h - 1, y))));
  return c;
}

class Model {
  constructor(id, {density = 2, kind = 'item'} = {}) { Object.assign(this, {id, density, kind, parts: [], turn: 0, group: 'main', count: 0}); }
  /** box(material, x0,y0,z0, x1,y1,z1, options). rot = [axis, angle, [x,y,z]] or [axis, angle] about its own centre. */
  box(mat, x0, y0, z0, x1, y1, z1, o = {}) {
    let from = [x0, y0, z0], to = [x1, y1, z1], rot = o.rot && [...o.rot];
    if (from.some((v, i) => v >= to[i])) throw new Error(`${this.id}: empty box ${from} ${to}`);
    if (rot && !rot[2]) rot[2] = from.map((v, i) => (v + to[i]) / 2);
    const part = {mat, o, group: this.group, seed: o.seed ?? this.count++, turns: this.turn};
    for (let k = 0; k < this.turn; k++) {
      [from, to] = [[16 - to[2], from[1], from[0]], [16 - from[2], to[1], to[0]]];
      if (rot) { const [a, d, p] = rot; rot = [a === 'x' ? 'z' : a === 'z' ? 'x' : 'y', a === 'z' ? -d : d, [16 - p[2], p[1], p[0]]]; }
    }
    this.parts.push(Object.assign(part, {from: from.map(r4), to: to.map(r4), rot}));
    return this;
  }
  /** Repeats a shape at quarter turns about the vertical axis through the middle. */
  around(fn, turns = [0, 1, 2, 3]) { const n = this.count; for (const t of turns) { this.count = n; this.turn = t; fn(t); } this.turn = 0; return this; }
  in(group, fn) { const g = this.group; this.group = group; fn(); this.group = g; return this; }
  /** Eight-sided column. */
  column(mat, cx, cz, r, y0, y1, o = {}) {
    const s = r * .4142;
    this.box(mat, cx - r, y0, cz - s, cx + r, y1, cz + s, o); this.box(mat, cx - s, y0, cz - r, cx + s, y1, cz + r, o);
    const p = [cx, (y0 + y1) / 2, cz];
    this.box(mat, cx - r, y0 + .01, cz - s, cx + r, y1 - .01, cz + s, {...o, rot: ['y', 45, p]});
    return this.box(mat, cx - s, y0 + .01, cz - r, cx + s, y1 - .01, cz + r, {...o, rot: ['y', 45, p]});
  }
  /** Eight-segment ring. axis is the direction it faces. t is its radial thickness, d its depth. */
  ring(mat, cx, cy, cz, axis, r, t, d, o = {}) {
    const s = r * .4142, p = [cx, cy, cz], i = 'xyz'.indexOf(axis), [a, b] = [0, 1, 2].filter(k => k !== i);
    const seg = (sign, along, across, angle, e) => {
      const f = [], g = []; f[i] = p[i] - d / 2 + e; g[i] = p[i] + d / 2 - e;
      f[along] = p[along] - s; g[along] = p[along] + s;
      f[across] = p[across] + (sign > 0 ? r - t : -r); g[across] = p[across] + (sign > 0 ? r : t - r);
      this.box(mat, ...f, ...g, {...o, rot: angle ? [axis, angle, p] : undefined});
    };
    for (const sign of [1, -1]) { seg(sign, a, b, 0, 0); seg(sign, b, a, 0, 0); seg(sign, a, b, 45, .015); seg(sign, b, a, 45, .015); }
    return this;
  }
  /** Faceted crystal: a turned waist between narrower tips. */
  gem(mat, cx, cz, y0, y1, w, o = {}) {
    const h = y1 - y0, q = w / 2, p = [cx, y0 + h / 2, cz], tilt = o.tilt;
    if (tilt) { // tilted crystals stay on one axis, so stack three nested prisms instead
      const rot = [tilt[0], tilt[1], tilt[2] || [cx, y0, cz]];
      this.box(mat, cx - q, y0, cz - q, cx + q, y0 + h * .68, cz + q, {...o, rot});
      this.box(mat, cx - q * .66, y0 + h * .68, cz - q * .66, cx + q * .66, y0 + h * .87, cz + q * .66, {...o, rot});
      return this.box(mat, cx - q * .3, y0 + h * .87, cz - q * .3, cx + q * .3, y1, cz + q * .3, {...o, rot});
    }
    const lo = o.sitting ? 0 : .22;
    this.box(mat, cx - q, y0 + h * lo, cz - q, cx + q, y0 + h * .68, cz + q, {...o, rot: ['y', 45, p]});
    this.box(mat, cx - q * .78, y0 + h * lo * .45, cz - q * .78, cx + q * .78, y0 + h * .84, cz + q * .78, o);
    return this.box(mat, cx - q * .4, y0, cz - q * .4, cx + q * .4, y1, cz + q * .4, {...o, rot: ['y', 45, p]});
  }
  /** Pulls the smaller of two coplanar, overlapping faces inward, so nothing flickers. */
  settle() {
    const key = p => p.rot ? p.rot[0] + p.rot[1] + p.rot[2].map(r4) : '';
    for (let pass = 0, moved = true; moved && pass < 40; pass++) {
      moved = false;
      for (let a = 0; a < this.parts.length; a++) for (let b = a + 1; b < this.parts.length; b++) {
        const p = this.parts[a], q = this.parts[b]; if (key(p) !== key(q)) continue;
        for (const [end, dir] of [['to', -1], ['from', 1]]) for (let i = 0; i < 3; i++) {
          if (Math.abs(p[end][i] - q[end][i]) > .005) continue;
          if ([0, 1, 2].some(k => k !== i && Math.min(p.to[k], q.to[k]) - Math.max(p.from[k], q.from[k]) < .01)) continue;
          const area = e => [0, 1, 2].reduce((n, k) => k === i ? n : n * (e.to[k] - e.from[k]), 1), small = area(q) <= area(p) ? q : p;
          small[end][i] = r4(small[end][i] + dir * .02); moved = true;
        }
      }
    }
  }
  tiles() {
    if (this.packed) return this.packed;
    this.settle();
    const seen = new Map(), D = this.density;
    for (const p of this.parts) {
      const [w, h, d] = p.to.map((v, i) => v - p.from[i]), omit = [p.o.omit || []].flat();
      p.faces = {};
      for (const side of ['down', 'up', 'north', 'south', 'west', 'east']) {
        // A turned part keeps the art of the side it was drawn for.
        let drawn = side; for (let k = 0; k < (4 - p.turns) % 4; k++) drawn = TURN[drawn] || drawn;
        if (omit.includes(drawn)) continue;
        const [fw, fh] = side === 'up' || side === 'down' ? [w, d] : side === 'north' || side === 'south' ? [w, h] : [d, h];
        const px = [Math.max(1, Math.round(fw * D)), Math.max(1, Math.round(fh * D))];
        const art = {trim: p.o.trim, decal: p.o.decal, sparkle: p.o.sparkle, seed: p.o.decal ? 0 : p.seed % 3};
        const sheetName = p.group.startsWith('gem') ? 'gem' : 'main';
        const key = JSON.stringify([sheetName, p.mat, px, drawn === 'up' || drawn === 'down' ? drawn : art.trim || art.decal ? drawn : 'side', art]);
        if (!seen.has(key)) seen.set(key, {sheet: sheetName, c: paint.face(drawn, ...px, p.mat, art), paint: ramp => paint.face(drawn, ...px, ramp, art)});
        p.faces[side] = seen.get(key);
      }
    }
    const all = [...seen.values()], sheets = {};
    for (const name of new Set(all.map(t => t.sheet))) { const tiles = all.filter(t => t.sheet === name); sheets[name] = {tiles, size: pack(tiles)}; }
    return this.packed = sheets;
  }
  textures(extraGem) {
    for (const [name, s] of Object.entries(this.tiles())) {
      save(`textures/${this.kind}/p36/${this.id}${name === 'gem' ? '_gem' : ''}.png`, sheet(s.tiles, s.size).png());
      if (name === 'gem' && extraGem) for (const [id, ramp] of extraGem) {
        const again = s.tiles.map(t => ({...t, c: t.paint(ramp)}));
        save(`textures/${this.kind}/p36/${this.id}_gem_${id}.png`, sheet(again, s.size).png());
      }
    }
    return this;
  }
  json(groups, {display, textures} = {}) {
    const sheets = this.tiles(), elements = [], used = new Set();
    for (const p of this.parts) {
      if (groups && !groups.includes(p.group)) continue;
      const faces = {};
      for (const [side, t] of Object.entries(p.faces)) {
        const k = 16 / sheets[t.sheet].size; used.add(t.sheet);
        faces[side] = {uv: [t.x * k, t.y * k, (t.x + t.c.w) * k, (t.y + t.c.h) * k].map(r4), texture: '#' + t.sheet};
        if (p.o.tint !== undefined) faces[side].tintindex = p.o.tint;
        const i = {down: 1, up: 1, north: 2, south: 2, west: 0, east: 0}[side], high = 'up south east'.includes(side);
        if (this.kind === 'block' && !p.rot && (high ? p.to[i] === 16 : p.from[i] === 0)) faces[side].cullface = side;
      }
      const e = {from: p.from, to: p.to};
      if (p.rot) e.rotation = {origin: p.rot[2].map(r4), axis: p.rot[0], angle: p.rot[1]};
      elements.push({...e, faces});
    }
    if (!elements.length) throw new Error(`${this.id}: nothing in ${groups}`);
    const base = `vector_regnum:${this.kind}/p36/${this.id}`, tex = {};
    if (used.has('main')) tex.main = base;
    if (used.has('gem')) tex.gem = base + '_gem';
    tex.particle = tex.main || tex.gem;
    return {...(this.kind === 'block' ? {parent: 'minecraft:block/block'} : {gui_light: 'side'}), textures: {...tex, ...textures}, ...(display && {display}), elements};
  }
  write(name = this.id, groups, extra) { save(`models/${this.kind}/${name}.json`, json(this.json(groups, extra))); return this; }
}
const pose = (rotation, translation, s) => ({rotation, translation, scale: [s, s, s]});
module.exports = {Model, save, json, pose, OUT};
