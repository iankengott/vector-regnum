'use strict';
// Worn robes, skirts and boots. One list of cuboids gives the entity model, its texture and the inventory model.
const fs = require('node:fs'), path = require('node:path');
const {save, json, pose, OUT} = require('./kit'), paint = require('./paint'), {Canvas} = require('./png');
const PIVOT = {head: [0, 0, 0], body: [0, 0, 0], right_arm: [-5, 2, 0], left_arm: [5, 2, 0], right_leg: [-1.9, 12, 0], left_leg: [1.9, 12, 0]};
const D = 2; // texture pixels per model pixel

/** Coordinates are the game's: y runs down from the neck and the front faces -z. */
class Outfit {
  constructor() { this.cubes = []; }
  /** cube(bone, material, x,y,z, w,h,d, options). grow inflates it, rot = [axis, degrees, pivot]. */
  cube(bone, mat, x, y, z, w, h, d, o = {}) { this.cubes.push({bone, mat, at: [x, y, z], size: [w, h, d], grow: o.grow || 0, rot: o.rot && [o.rot[0], o.rot[1], o.rot[2] || [x + w / 2, y + h / 2, z + d / 2]], o}); return this; }
  /** Draws a limb part on the right and mirrors it to the left, a hair deeper so the two never share a plane. */
  pair(limb, mat, x, y, z, w, h, d, o = {}) {
    this.cube('right_' + limb, mat, x, y, z, w, h, d, o);
    const r = o.rot && [o.rot[0], o.rot[0] === 'x' ? o.rot[1] : -o.rot[1], o.rot[2] ? [-o.rot[2][0], o.rot[2][1], o.rot[2][2]] : undefined];
    return this.cube('left_' + limb, mat, -x - w, y, limb === 'leg' ? z + .04 : z, w, h, d, {...o, rot: r});
  }
}
const hem = (mat, size = 1, inset = 0, style) => ({at: 'bottom', size, inset, mat, style});
const top = (mat, size = 1, inset = 0, style) => ({at: 'top', size, inset, mat, style});

function starfall() {
  const c = 'starcloth', n = 'nightcloth', g = 'gold', chest = new Outfit(), legs = new Outfit(), feet = new Outfit();
  const star = (size, sides = ['north', 'south'], y = 0) => ({glyph: 'moon', mat: 'silver', size, sides, y, fill: true, under: 'gold'});
  chest.cube('body', c, -4, 0, -2, 8, 12, 4, {grow: .5, sparkle: 'gold'})
    .cube('body', n, -1.5, 1, -3, 3, 11, .5, {trim: [{at: 'left', size: 1, mat: g}, {at: 'right', size: 1, mat: g}], decal: [{glyph: 'moon', mat: 'silver', size: 6, y: 4, sides: ['north'], fill: true, under: null}]})
    .cube('body', c, -5, -.4, -3.2, 10, 2.5, 6.4, {trim: [hem(g)]}).cube('body', c, -5.5, 1.5, -3.4, 11, 2.5, 6.8, {trim: [hem(g, 3, 0, 'diamond')]})   // two-tier mantle
    .cube('body', c, -4.5, 3.5, 2.8, 9, 5, 1, {trim: [hem(g, 2)], decal: [star(8, ['south'], -.5)]})                                                 // back drop
    .cube('body', n, -4, -1, 2.2, 8, 2, 2.5, {rot: ['x', 22.5], trim: [top(g)]}).cube('body', n, -4.6, -.9, -2.6, 1.2, 1.5, 5.2, {trim: [top(g)]}).cube('body', n, 3.4, -.9, -2.6, 1.2, 1.5, 5.2, {trim: [top(g)]})
    .cube('body', 'silver', -1.5, .5, -4, 3, 3, .8, {rot: ['z', 45]}).cube('body', 'starlight', -1, 1, -4.5, 2, 2, .8, {rot: ['z', 45]})
    .cube('body', 'leather', -4.5, 9, -2.8, 9, 1.5, 5.6, {trim: [{at: 'top', size: 1, inset: 1, mat: g, style: 'stitch'}]}).cube('body', 'silver', -1, 8.75, -3.4, 2, 2, .7, {rot: ['z', 45]})
    .cube('body', 'leather', 3, 9.5, -2.6, 2, 2.5, 2.5, {trim: [top(g)]}).cube('body', 'page', -5, 10, -2, 1, 1, 4);
  chest.pair('arm', c, -3, -2, -2, 4, 7, 4, {grow: .5, sparkle: 'gold'})
    .pair('arm', c, -4, -3, -3, 5, 2, 6, {trim: [hem(g)], rot: ['z', -22.5, [0, -2, 0]]}).pair('arm', 'silver', -4.5, -1.5, -1.5, 1, 3, 3, {rot: ['x', 45], trim: []}).pair('arm', 'starlight', -4.75, -.75, -.75, 1, 1.5, 1.5, {rot: ['x', 45]})
    .pair('arm', c, -3.5, 4, -2.5, 5, 2.5, 5.5, {}).pair('arm', c, -4, 6, -3, 6, 2.5, 7.5, {trim: [hem(g, 3, 0, 'diamond')]}).pair('arm', c, -3, 8, 2, 4, 2.5, 2.5, {trim: [hem(g)]}).pair('arm', 'linen', -3, 7.5, -2, 4, 1.5, 4, {grow: .2});
  legs.cube('body', n, -4, 9, -2, 8, 3.5, 4, {grow: .3}).pair('leg', n, -2, 0, -2, 4, 10.5, 4, {grow: .3})   // lining, seen inside the stride
    .pair('leg', c, -2.5, -.5, -2.5, 4.4, 6, 5, {sparkle: 'gold'}).pair('leg', c, -3, 5, -3, 4.9, 6, 6, {sparkle: 'gold', trim: [hem(g, 3, 0, 'diamond')]})
    .pair('leg', n, .4, -.5, -3.4, 1.5, 9.5, .8, {trim: [{at: 'left', size: 1, mat: g, sides: ['north']}, hem(g, 1)]}).pair('leg', n, -.6, -.5, 2.8, 2.5, 8, .8, {trim: [hem(g, 2)]})
    .pair('leg', c, -3.5, 0, -2, 1, 5, 4, {trim: [hem(g, 1)], rot: ['z', 22.5, [-3, 0, 0]], decal: [{glyph: 'moon', mat: 'silver', size: 7, sides: ['west', 'east'], fill: true, under: null}]});
  feet.pair('leg', n, -2, 6, -2, 4, 6, 4, {grow: .4}).pair('leg', c, -2.5, 6.5, -2.5, 5, 1.5, 5, {trim: [hem(g)]}).pair('leg', n, -2, 10.3, -4, 4, 1.5, 2, {grow: .2})
    // Sneaking sinks the feet 2 px, to y = 9.8 here. The curl stays under that line, so it can't show without its boot.
    // These sizes fill the same texture slots as the first toe, which leaves the robe on the shared sheet untouched.
    .pair('leg', c, -1.25, 10.2, -5.7, 2.5, 1.5, 2, {rot: ['x', 22.5]}).pair('leg', g, -.5, 9.85, -6.2, 1, 1, 1);
  return {chest, legs, feet};
}
function rootbound() {
  const c = 'mosscloth', b = 'barkcloth', chest = new Outfit(), legs = new Outfit(), feet = new Outfit();
  const rag = m => ({at: 'bottom', size: 3, mat: m, style: 'teeth'});
  chest.cube('body', c, -4, 0, -2, 8, 12, 4, {grow: .5}).cube('body', b, -2.5, 2, -3, 5, 10, .5, {trim: [{at: 'left', size: 1, inset: 1, mat: 'linen', style: 'stitch'}, {at: 'right', size: 1, inset: 1, mat: 'linen', style: 'stitch'}], decal: [{glyph: 'fork', mat: 'linen', size: 9, y: -3, sides: ['north'], under: null}]})
    .cube('body', b, -5.5, -.5, -3.4, 11, 3, 6.8, {trim: [rag('leaf')]}).cube('body', c, -5, 1.5, -3.2, 10, 3, 6.4, {trim: [rag('leaf')]})
    .cube('body', 'leaf', -5, 1.75, -4, 3, 1, 2, {rot: ['z', 22.5]}).cube('body', 'leaf', 2, 1.75, -4, 3, 1, 2, {rot: ['z', -22.5]}).cube('body', 'leaf', -3, 3.5, -3.75, 2.5, 1, 1, {rot: ['z', 45]}).cube('body', 'leaf', .5, 3.5, -3.75, 2.5, 1, 1, {rot: ['z', -45]})
    .cube('body', c, -4.5, -1.5, 2, 9, 2.5, 3, {rot: ['x', 22.5]}).cube('body', b, -3, .5, 4, 6, 3.5, 1.5, {rot: ['x', 22.5], trim: [hem('leaf', 2, 0, 'teeth')]})                 // folded hood
    .cube('body', 'root', -1, .5, -4.2, 2, 2, .8, {rot: ['z', 45]}).cube('body', 'verdant', -.75, .75, -4.7, 1.5, 1.5, .8, {rot: ['z', 45]})
    .cube('body', 'rope', -4.5, 9, -2.8, 9, 1.5, 5.6).cube('body', 'rope', -2, 10, -3.4, 1, 4.5, .5).cube('body', 'rope', -.75, 10, -3.4, 1, 3.5, .5).cube('body', 'leather', 3, 9.5, -2.5, 2, 3, 3, {trim: [top('rope', 1, 2)]}).cube('body', 'bone', -5.25, 9.75, -1.5, 1, 2.5, 1, {rot: ['x', 22.5]});
  chest.pair('arm', c, -3, -2, -2, 4, 8, 4, {grow: .5}).pair('arm', b, -4, -3.25, -2.75, 5, 2, 5.5, {rot: ['z', -22.5, [0, -2, 0]], trim: [hem('root')]}).pair('arm', c, -4.25, -1.75, -2.5, 4.5, 2.5, 5, {rot: ['z', -22.5, [0, -1, 0]], trim: [rag('leaf')]})
    .pair('arm', 'root', -4, -5.5, -.5, 1, 3, 1, {rot: ['z', -22.5]}).pair('arm', 'root', -5, -5, -.5, 1, 2, 1, {rot: ['z', -45]}).pair('arm', 'leaf', -3, -4, 1, 2, 1, 2, {rot: ['y', 22.5]})
    .pair('arm', b, -3.5, 5, -2.5, 5, 3, 5.5, {trim: [rag('leaf')]}).pair('arm', 'leather', -3, 7, -2, 4, 2, 4, {grow: .3, trim: [top('rope', 1, 1), top('rope', 1, 3)]});
  legs.cube('body', b, -4, 9, -2, 8, 3.5, 4, {grow: .3}).pair('leg', b, -2, 0, -2, 4, 9, 4, {grow: .3})   // lining
    .pair('leg', c, -2.5, -.5, -2.5, 4.4, 5.5, 5, {trim: [rag('leaf')]}).pair('leg', b, -2.8, 3.5, -2.8, 4.7, 5.5, 5.6, {trim: [rag('mosscloth')]})
    .pair('leg', c, .4, -.5, -3.3, 1.5, 7.5, .8, {trim: [hem('leaf', 2, 0, 'teeth')]}).pair('leg', c, -3.5, -.5, -2.25, 1, 6, 4.5, {rot: ['z', 22.5, [-3, 0, 0]], trim: [rag('leaf')]}).pair('leg', c, -1.5, -.5, 2.6, 3.4, 9.5, .9, {trim: [rag('leaf')]});
  feet.pair('leg', 'leather', -2, 5.5, -2, 4, 6.5, 4, {grow: .4, trim: [top('rope', 1, 5), top('rope', 1, 8)]}).pair('leg', b, -2.5, 5, -2.5, 5, 2, 5, {trim: [rag('linen')]}).pair('leg', 'leather', -2, 10, -3.75, 4, 2, 2, {grow: .3}).pair('leg', 'leaf', -3, 6.5, -1, 1, 2, 2, {rot: ['z', -22.5]});
  return {chest, legs, feet};
}
function emberglass() {
  const c = 'winecloth', k = 'charcloth', m = 'copper', chest = new Outfit(), legs = new Outfit(), feet = new Outfit();
  const kite = (size, sides) => ({glyph: 'kite', mat: 'copper', size, sides, under: null});
  chest.cube('body', k, -4, 0, -2, 8, 12, 4, {grow: .5}).cube('body', c, -4, 0, -3, 2.5, 9, .6, {trim: [{at: 'right', size: 1, mat: m, sides: ['north']}]}).cube('body', c, 1.5, 0, -3, 2.5, 9, .6, {trim: [{at: 'left', size: 1, mat: m, sides: ['north']}]})
    .cube('body', 'leather', -4.5, 6.5, -2.9, 9, 3.5, 5.8, {trim: [top(m), hem(m), {at: 'top', size: 1, inset: 3, mat: m, style: 'stitch'}]}).cube('body', m, -1.5, 6.75, -3.6, 3, 3, .8, {rot: ['z', 45]}).cube('body', 'ember', -1, 7.25, -4, 2, 2, .8, {rot: ['z', 45]})
    .cube('body', c, -5, -.5, -3.2, 10, 2.5, 6.4, {trim: [hem(m)]}).cube('body', c, -4.5, 1.5, 2.5, 9, 7, 1, {trim: [hem(m, 2)], decal: [kite(11, ['south'])]})
    .cube('body', k, -5, -2.25, 2.75, 10, 3, 1.5, {rot: ['x', -22.5], trim: [top(m)]}).cube('body', k, -5.25, -1.5, -2, 1, 2.5, 5, {rot: ['z', -22.5], trim: [top(m)]}).cube('body', k, 4.25, -1.5, -2, 1, 2.5, 5, {rot: ['z', 22.5], trim: [top(m)]})
    .cube('body', m, -.75, 1.5, -3.2, 1.5, 1.5, .8, {rot: ['z', 45]}).cube('body', m, -.75, 4, -3.2, 1.5, 1.5, .8, {rot: ['z', 45]});
  chest.pair('arm', k, -3, -2, -2, 4, 8, 4, {grow: .45}).pair('arm', c, -4.5, -3.5, -3, 5.5, 2, 6, {rot: ['z', 22.5, [0, -2, 0]], trim: [hem(m)]}).pair('arm', c, -4, -2, -2.75, 4.5, 2, 5.5, {rot: ['z', 22.5, [0, -1, 0]], trim: [hem(m)]}).pair('arm', c, -3.75, -.5, -2.5, 4, 2, 5, {trim: [hem(m)]})
    .pair('arm', m, -5.5, -5.75, -.75, 1, 3, 1.5, {rot: ['z', -22.5]}).pair('arm', m, -4.75, -5, -2.5, 1, 2, 1, {rot: ['z', -22.5]}).pair('arm', m, -4.75, -5, 1.5, 1, 2, 1, {rot: ['z', -22.5]}).pair('arm', 'ember', -4.75, -2.5, -.75, 1, 1.5, 1.5, {rot: ['x', 45]})
    .pair('arm', c, -3.5, 5, -2.5, 5, 3.5, 5, {trim: [top(m), hem(m, 2)], decal: [kite(6, ['west', 'east'])]}).pair('arm', k, -2.5, 8, 2, 3, 2, 1.5, {trim: [hem(m)]});
  legs.cube('body', k, -4, 9, -2, 8, 3.5, 4, {grow: .3}).pair('leg', k, -2, 0, -2, 4, 9, 4, {grow: .3})
    .pair('leg', c, -2.75, -.5, -2.75, 3, 5, 5.5, {trim: [hem(m)]}).pair('leg', c, -3.25, 4, -3, 2.5, 7, 6.25, {trim: [hem(m, 3, 0, 'diamond')]})                                     // split coat
    .pair('leg', c, -1.5, -.5, 2.6, 3.4, 11.5, .9, {trim: [hem(m, 3, 0, 'diamond')]}).pair('leg', 'leather', -3.75, 0, -1.75, 1, 4.5, 3.5, {rot: ['z', 22.5, [-3, 0, 0]], trim: [hem(m), top(m)], decal: [kite(5, ['west', 'east'])]})
    .pair('leg', m, -1.5, 5.75, -2.9, 1.5, 1.5, .8, {rot: ['z', 45]});
  feet.pair('leg', 'charwood', -2, 6, -2, 4, 6, 4, {grow: .4}).pair('leg', m, -2.5, 5.5, -2.5, 5, 1.5, 5).pair('leg', c, -2.25, 7, -2.75, 4.5, 2.5, 1, {trim: [hem(m)], decal: [kite(4, ['north'])]}).pair('leg', 'charwood', -2, 10, -3.75, 4, 2, 2, {grow: .3}).pair('leg', m, -2, 11, -4.5, 4, 1, 1, {grow: .2});
  return {chest, legs, feet};
}

/** Grows the later of two cuboids that share a visible plane, so nothing flickers. */
function settle(o) {
  const off = (c, i) => c.at[i] + PIVOT[c.bone][i], key = c => c.rot ? [c.rot[0], c.rot[1], ...c.rot[2].map((v, i) => v + PIVOT[c.bone][i])].join() : '', lo = (c, i) => off(c, i) - c.grow, hi = (c, i) => off(c, i) + c.size[i] + c.grow;
  for (let pass = 0, moved = true; moved && pass < 40; pass++) {
    moved = false;
    o.cubes.forEach((q, b) => o.cubes.slice(0, b).forEach(p => {
      if (key(p) !== key(q)) return;
      for (let i = 0; i < 3; i++) for (const end of [lo, hi]) if (Math.abs(end(p, i) - end(q, i)) < .01 && [0, 1, 2].every(k => k === i || Math.min(hi(p, k), hi(q, k)) - Math.max(lo(p, k), lo(q, k)) > .02)) { q.grow = Math.round((q.grow + .025) * 1e3) / 1e3; moved = true; return; }
    }));
  }
}
/** Box-UV layout. Several cuboids of the same look share one patch. */
function layout(outfits) {
  const patches = new Map();
  for (const o of outfits) for (const c of o.cubes) {
    const {trim, decal, sparkle} = c.o, key = JSON.stringify([c.mat, c.size, trim, decal, sparkle]);
    if (!patches.has(key)) patches.set(key, {c, w: Math.ceil(2 * (c.size[0] + c.size[2])), h: Math.ceil(c.size[1] + c.size[2])});
    c.patch = patches.get(key);
  }
  const all = [...patches.values()].sort((a, b) => b.h - a.h || b.w - a.w);
  for (const [W, H] of [[64, 64], [128, 64], [128, 128]]) {
    let x = 0, y = 0, row = 0, ok = true;
    for (const p of all) { if (x + p.w > W) { x = 0; y += row; row = 0; } if (y + p.h > H) { ok = false; break; } p.u = x; p.v = y; x += p.w; row = Math.max(row, p.h); }
    if (!ok) continue;
    const img = new Canvas(W * D, H * D); let seed = 0;
    for (const p of all) for (const f of faces(p.c)) {
      const px = [f.uv[2] - f.uv[0], f.uv[3] - f.uv[1]].map(v => Math.max(1, Math.round(v * D)));
      img.blit(paint.face(f.name, ...px, p.c.mat, {trim: p.c.o.trim, decal: p.c.o.decal, sparkle: p.c.o.sparkle, seed: seed++ % 5}), Math.round((p.u + f.uv[0]) * D), Math.round((p.v + f.uv[1]) * D));
    }
    return {W, H, img};
  }
  throw new Error('robe texture overflows');
}
// Face rectangles inside a patch, exactly as ModelPart.Cube reads them.
function faces({size: [w, h, d]}) {
  return [{name: 'up', uv: [d, 0, d + w, d]}, {name: 'down', uv: [d + w, 0, d + 2 * w, d]}, {name: 'west', uv: [0, d, d, d + h]}, {name: 'north', uv: [d, d, d + w, d + h]}, {name: 'east', uv: [d + w, d, 2 * d + w, d + h]}, {name: 'south', uv: [2 * d + w, d, 2 * d + 2 * w, d + h]}];
}
/** Inventory model: the worn cuboids turned upright and shrunk into one block. */
function inventory(id, outfit, sheet, texture, {spread = 0, yaw = 160} = {}) {
  const raw = outfit.cubes.map(c => {
    const p = [...PIVOT[c.bone]], a0 = spread * Math.sign(p[0]); p[0] += a0;
    const a = c.at.map((v, i) => v + p[i] - c.grow), b = c.at.map((v, i) => v + p[i] + c.size[i] + c.grow);
    return {c, from: [-b[0], -b[1], a[2]], to: [-a[0], -a[1], b[2]], rot: c.rot && [c.rot[0], c.rot[0] === 'z' ? c.rot[1] : -c.rot[1], [-(c.rot[2][0] + p[0]), -(c.rot[2][1] + p[1]), c.rot[2][2] + p[2]]]};
  });
  const {R, at} = require('./render'), lo = [9e9, 9e9, 9e9], hi = [-9e9, -9e9, -9e9];
  for (const e of raw) for (let k = 0; k < 8; k++) {
    let v = [0, 1, 2].map(i => k >> i & 1 ? e.to[i] : e.from[i]);
    if (e.rot) v = at(R(e.rot[0], e.rot[1]), v.map((n, i) => n - e.rot[2][i])).map((n, i) => n + e.rot[2][i]);
    v.forEach((n, i) => { lo[i] = Math.min(lo[i], n); hi[i] = Math.max(hi[i], n); });
  }
  const s = 15.6 / Math.max(...hi.map((v, i) => v - lo[i])), mid = lo.map((v, i) => (v + hi[i]) / 2), fit = v => v.map((n, i) => Math.round(((n - mid[i]) * s + 8) * 1e4) / 1e4);
  const elements = raw.map(e => {
    const out = {}, q = e.c.patch, U = u => Math.round((q.u + u) / sheet.W * 16 * 1e4) / 1e4, V = v => Math.round((q.v + v) / sheet.H * 16 * 1e4) / 1e4;
    for (const f of faces(e.c)) {
      const [a, b, c, d] = f.uv, side = f.name === 'west' ? 'east' : f.name === 'east' ? 'west' : f.name;
      out[side] = {uv: f.name === 'up' ? [U(c), V(d), U(a), V(b)] : f.name === 'down' ? [U(c), V(b), U(a), V(d)] : [U(a), V(b), U(c), V(d)], texture: '#cloth'};
    }
    return {from: fit(e.from), to: fit(e.to), ...(e.rot && {rotation: {origin: fit(e.rot[2]), axis: e.rot[0], angle: e.rot[1]}}), faces: out};
  });
  const hand = pose([70, 0, 0], [0, 2.5, 1], .55), first = pose([10, 150, 0], [1, 3, 0], .55);
  save(`models/item/${id}.json`, json({gui_light: 'side', textures: {cloth: texture, particle: texture}, display: {gui: pose([12, yaw, 0], [0, 0, 0], spread ? .86 : .95), ground: pose([0, 0, 0], [0, 2.5, 0], .5), fixed: pose([0, 0, 0], [0, 0, 0], .95), firstperson_righthand: first, firstperson_lefthand: first, thirdperson_righthand: hand, thirdperson_lefthand: hand}, elements}));
}
const JAVA = [];
const f = v => (Math.round(v * 1e4) / 1e4) + 'F';
function java(name, outfit, sheet) {
  const lines = [`    private static LayerDefinition ${name}() {`, '        MeshDefinition mesh = blank();', '        PartDefinition root = mesh.getRoot();'];
  outfit.cubes.forEach((c, i) => {
    const p = c.rot ? c.rot[2] : [0, 0, 0], o = c.at.map((v, k) => v - p[k]), a = ['x', 'y', 'z'].map(k => c.rot && c.rot[0] === k ? c.rot[1] * Math.PI / 180 : 0);
    lines.push(`        root.getChild("${c.bone}").addOrReplaceChild("p${i}", CubeListBuilder.create().texOffs(${c.patch.u}, ${c.patch.v})`,
      `                .addBox(${[...o, ...c.size].map(f).join(', ')}${c.grow ? `, new CubeDeformation(${f(c.grow)})` : ''}),`,
      `                ${c.rot ? `PartPose.offsetAndRotation(${[...p, ...a].map(f).join(', ')})` : 'PartPose.ZERO'});`);
  });
  lines.push(`        return LayerDefinition.create(mesh, ${sheet.W}, ${sheet.H});`, '    }', ''); JAVA.push(...lines);
}
const SETS = {starfall: starfall(), rootbound: rootbound(), emberglass: emberglass()}, SHEETS = {};
const PIECE = {chest: 'robe', legs: 'skirts', feet: 'boots'};
for (const [set, o] of Object.entries(SETS)) {
  for (const slot of ['chest', 'legs', 'feet']) settle(o[slot]);
  const outer = layout([o.chest, o.feet]), inner = layout([o.legs]); SHEETS[set] = {chest: outer, feet: outer, legs: inner};
  save(`textures/models/armor/${set}_layer_1.png`, outer.img.png()); save(`textures/models/armor/${set}_layer_2.png`, inner.img.png());
  // The inventory reads the block atlas, so it needs its own copies.
  save(`textures/item/p36/${set}_outer.png`, outer.img.png()); save(`textures/item/p36/${set}_inner.png`, inner.img.png());
  for (const slot of ['chest', 'legs', 'feet']) {
    inventory(`${set}_${PIECE[slot]}`, o[slot], SHEETS[set][slot], `vector_regnum:item/p36/${set}_${slot === 'legs' ? 'inner' : 'outer'}`, slot === 'feet' ? {spread: 1.6, yaw: 145} : {});
    java(`${set}${slot[0].toUpperCase()}${slot.slice(1)}`, o[slot], SHEETS[set][slot]);
  }
}
if (require.main === module && !process.env.PRIORITY36_OUT) {
  const to = path.join(__dirname, '../java/vectorregnum/neoforge/wardrobe/WizardRobeLayers.java'); fs.mkdirSync(path.dirname(to), {recursive: true});
  const entries = Object.keys(SETS).flatMap(s => ['Chest', 'Legs', 'Feet'].map(p => [s, p]));
  fs.writeFileSync(to, `package vectorregnum.neoforge.wardrobe;

import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/** Generated by art/priority36/src/armor.js. Change the shapes there, not here. */
public final class WizardRobeLayers {
    /** Keyed by set and slot, for example "starfall_chest". */
    public static final Map<String, Supplier<LayerDefinition>> ALL = Map.ofEntries(
${entries.map(([s, p]) => `            Map.entry("${s}_${p.toLowerCase()}", WizardRobeLayers::${s}${p})`).join(',\n')});

    private WizardRobeLayers() {}

    /** Empty bones at the player's joints, so HumanoidModel can pose them. */
    private static MeshDefinition blank() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        root.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);
${Object.entries(PIVOT).map(([b, p]) => `        root.addOrReplaceChild("${b}", CubeListBuilder.create(), PartPose.offset(${p.map(f).join(', ')}));`).join('\n')}
        return mesh;
    }

${JAVA.join('\n')}}
`);
}
module.exports = {SETS, SHEETS, PIVOT, faces, OUT};
