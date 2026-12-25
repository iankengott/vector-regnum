'use strict';
// The Threaded Gloves as an item: a pair crossed at the cuffs. One mana thread runs from the cuff to the gem and on to every fingertip.
const {Tile, pose, out, grain, box, views, shared} = require('./casting-kit');

// ---- One sheet, four texels to a model unit. Each patch is [x, y, wide, high].
const SHEET = 64;
const LEATHER = '7a4e33', LIGHT = '9a6844', WORN = 'c48f61', DARK = '573524', DEEP = '38221a', STITCH = 'd4bb89';
const PATCH = {
  back: [0, 0, 18, 16], palm: [19, 0, 18, 16], side: [38, 0, 8, 16], finger: [47, 0, 4, 9], pad: [52, 0, 4, 9], flank: [57, 0, 6, 9],
  tip: [47, 10, 4, 5], cord: [52, 10, 2, 16], cordSide: [55, 10, 2, 16],
  cuffBack: [0, 17, 22, 7], cuff: [23, 17, 22, 7], lining: [0, 25, 22, 7], rim: [23, 25, 22, 2], hem: [23, 28, 22, 2],
  wrist: [0, 33, 19, 6], hole: [20, 33, 19, 11], plates: [0, 40, 17, 3], thumb: [41, 33, 5, 9],
};
const sheet = new Tile(LEATHER, SHEET);
const paint = (name, color) => {
  const [x0, y0, w, h] = PATCH[name];
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) sheet.put(x0 + x, y0 + y, color(x, y, w, h));
};
const hide = (x, y) => grain(x, y, 11) === 0 ? '6b432c' : grain(x, y, 11) === 4 ? '875839' : LEATHER;
/** Leather with a worn top, a light left edge and a dark one opposite. Quiet, so that the thread stands out. */
const panel = (x, y, w, h) => y === 0 ? WORN : x === 0 ? LIGHT : y === h - 1 || x === w - 1 ? DARK : hide(x, y);
// The back is sewn from strips that lead to the fingers.
paint('back', (x, y, w, h) => (x === 4 || x === 13) && y > 0 ? (y % 3 === 1 ? LIGHT : DARK) : x === w - 1 ? DARK : x === 0 ? WORN : hide(x, y));
paint('palm', (x, y, w, h) => {
  if (x < 2 || x > w - 3 || y < 2 || y > h - 3) return x === 0 || y === 0 ? LIGHT : x === w - 1 || y === h - 1 ? DEEP : DARK;
  const edge = x === 2 || x === w - 3 || y === 2 || y === h - 3;
  if (edge) return (x + y) % 2 ? STITCH : LIGHT;
  return y === 6 && x > 4 || y === 9 && x < 12 && x > 3 ? '7f5236' : grain(x, y, 9) === 0 ? '8f5f3e' : 'a3704a';
});
paint('side', (x, y, w, h) => x === 0 ? WORN : x === w - 1 ? DARK : x === 4 ? (y % 3 ? DARK : STITCH) : hide(x, y));
paint('finger', panel);
paint('pad', (x, y, w, h) => x === 0 || x === w - 1 ? DARK : y === 0 ? WORN : y === h - 1 ? DEEP : grain(x, y, 7) === 0 ? '8f5f3e' : 'a3704a');
paint('flank', (x, y, w, h) => y === 0 ? WORN : y === h - 1 ? DEEP : x === 3 ? (y % 3 ? DARK : LIGHT) : hide(x, y));
paint('tip', (x, y, w, h) => y > h - 3 && (x === 1 || x === 2) ? '9a7cc8' : x === 0 || y === 0 ? WORN : LIGHT);
paint('thumb', panel);
// Two strands twisted together. They are dull, because no mana runs through a glove that nobody wears.
paint('cord', (x, y) => (x + y) % 4 === 0 ? '7a5fae' : '9a7cc8');
paint('cordSide', (x, y) => (x + y) % 4 === 0 ? '4c3b70' : '5f4a8c');
const cuff = (x, y, w, h) => y === h - 2 ? 'eab679' : y === h - 1 ? '985638' : y === h - 3 ? DARK : y === 0 ? WORN : y === 1 && x % 2 ? STITCH : grain(x, y, 9) === 0 ? '87593a' : LIGHT;
paint('cuff', cuff);
paint('cuffBack', (x, y, w, h) => (x === 10 || x === 11) && y < h - 2 ? ((x + y) % 4 === 0 ? '7a5fae' : '9a7cc8') : (x === 9 || x === 12) && y < h - 2 ? DARK : cuff(x, y, w, h));
paint('lining', (x, y, w, h) => y > h - 2 ? DARK : y > h - 4 ? DEEP : '21140f');
paint('hole', (x, y, w, h) => Math.min(x, y, w - 1 - x, h - 1 - y) < 2 ? '1c110d' : '120b0a');
paint('rim', (x, y) => y ? '985638' : 'cb8555');
paint('hem', (x, y) => y ? LIGHT : WORN);
paint('wrist', (x, y, w, h) => y === h - 1 ? DEEP : x % 5 === 2 ? DARK : x % 5 === 3 ? LIGHT : hide(x, y));
// Four plates, one over each knuckle.
paint('plates', (x, y) => x % 4 === 0 && x > 0 && x < 16 ? '633c34' : y === 0 ? 'eab679' : y === 1 ? 'cb8555' : '633c34');

/** A box with patches of the sheet on it. Sides that are left out are hidden inside the glove. */
function sewn(middle, half, patches, turn) {
  const element = box(middle, half, Object.fromEntries(Object.keys(patches).map(side => [side, 'leather'])), turn);
  for (const [side, name] of Object.entries(patches)) element.faces[side].uv = [PATCH[name][0], PATCH[name][1], PATCH[name][0] + PATCH[name][2], PATCH[name][1] + PATCH[name][3]].map(v => v * 16 / SHEET);
  return element;
}

const SIZE = 1.08;
/** One glove with its fingers up and its back to the south. `way` is where the thumb points, `tilt` leans the whole glove. */
function glove(x, y, z, way, tilt) {
  const foot = [x, y, z], parts = [], t = tilt * Math.PI / 180;
  /** From and to are in the glove's own space, `more` turns a part about its own middle. */
  const place = (make, from, to, skins, more = 0) => {
    const [a, b, c] = from.map((v, i) => (v + to[i]) / 2 * SIZE), half = from.map((v, i) => (to[i] - v) / 2 * SIZE);
    parts.push(make([x + a * Math.cos(t) - b * Math.sin(t), y + a * Math.sin(t) + b * Math.cos(t), z + c], half, skins, ['z', tilt + more]));
  };
  const sew = (...a) => place(sewn, ...a), put = (...a) => place(box, ...a);
  const cord = {south: 'cord', west: 'cordSide', east: 'cordSide', up: 'cordSide', down: 'cordSide'};
  // The cuff is open: four walls around a dark lining.
  sew([-2.75, 0, 1.25], [2.75, 1.7, 1.75], {south: 'cuffBack', north: 'lining', west: 'cuff', east: 'cuff', up: 'hem', down: 'rim'});
  sew([-2.75, 0, -1.75], [2.75, 1.7, -1.25], {north: 'cuff', south: 'lining', west: 'cuff', east: 'cuff', up: 'hem', down: 'rim'});
  for (const side of [-1, 1]) sew([side * 2.5 - .25, 0, -1.25], [side * 2.5 + .25, 1.7, 1.25], {[side > 0 ? 'east' : 'west']: 'cuff', [side > 0 ? 'west' : 'east']: 'lining', up: 'hem', down: 'rim'});
  sew([-2.3, 1.2, -1.3], [2.3, 2.7, 1.3], {south: 'wrist', north: 'wrist', west: 'wrist', east: 'wrist', down: 'hole'});
  put([-2.4, 2.45, -1.38], [2.4, 2.95, 1.38], 'copper');
  sew([-2.2, 2.8, -1.05], [2.2, 6.7, 1.05], {south: 'back', north: 'palm', west: 'side', east: 'side', up: 'wrist'});
  sew([-2.12, 6.1, .95], [2.12, 6.8, 1.25], {south: 'plates', up: 'rim', down: 'rim', west: 'rim', east: 'rim'});
  // The thread up to the gem.
  sew([-.24, 1.6, 1], [.24, 3.9, 1.47], cord);
  put([-.95, 3.35, 1], [.95, 5.25, 1.3], 'copper', -way * 45);
  put([-.7, 3.6, 1.2], [.7, 5, 1.75], 'stone', -way * 45);
  // Fingers from the thumb's side outward. All but the little one bend towards the palm.
  [[2.6, .3], [3.3, .4], [3.05, .45], [2.1, 0]].forEach(([long, bend], i) => {
    const dx = way * (1.68 - i * 1.12), joint = bend ? 6.6 + long * .52 : 6.6 + long, end = 6.6 + long, inner = i === 1 || i === 2;
    const skin = {south: 'finger', north: 'pad', west: 'flank', east: 'flank', up: 'tip'};
    sew([dx - .46, 6.6, -.55], [dx + .46, joint, 1], skin);
    sew([dx - .17, inner ? 4.7 : 6.2, .85], [dx + .17, joint - (bend ? -.02 : .1), 1.38], cord);
    if (!bend) return;
    sew([dx - .42, joint - .3, -.6 - bend], [dx + .42, end, 1 - bend], skin);
    sew([dx - .14, joint - .1, .9 - bend], [dx + .14, end - .1, 1.33 - bend], cord);
  });
  // The outer two leave the gem at a slant.
  for (const side of [-1, 1]) sew([side * 1.22 - .17, 4.2, .9], [side * 1.22 + .17, 6.6, 1.36], cord, -side * 22.5);
  // The thumb grows out of the heel of the hand and has its own thread.
  sew([way * 2.2 - .68, 3.15, -.75], [way * 2.2 + .68, 5.45, .85], {south: 'thumb', north: 'pad', west: 'flank', east: 'flank', up: 'hem', down: 'hem'}, -way * 45);
  sew([way * 3 - .48, 4.6, -.7], [way * 3 + .48, 6.6, .75], {south: 'thumb', north: 'pad', west: 'flank', east: 'flank', up: 'tip', down: 'hem'}, -way * 22.5);
  sew([way * 1.7 - .16, 3.6, .7], [way * 1.7 + .16, 5.8, 1.28], cord, -way * 67.5);
  sew([way * 2.98 - .16, 4.85, .6], [way * 2.98 + .16, 6.5, 1.1], cord, -way * 22.5);
  return parts;
}

// A copper button on either side holds the two cuffs together.
const clasp = [11.8, 4.2].map(z => box([8, 3.55, z], [.6, .75, .28], 'copper'));
for (const part of clasp) for (const side of ['north', 'south']) part.faces[side].uv = [0, 0, 16, 7];

out.model('item', 'casting_gloves', {textures: {leather: out.tile('item', 'casting_leather_foundry', sheet), ...shared, particle: '#leather'},
  elements: [...glove(6.4, 1.9, 6.2, 1, 22.5), ...glove(9.6, 1.9, 9.8, -1, -22.5), ...clasp], display: views(
    pose([6, 6, 0], [0, .7, 0], 1.02), pose([0, 0, 0], [0, 3, 0], .5), pose([0, 180, 0], [0, 0, 0], 1),
    // Held by the cuffs: upright before the eyes, hanging from the fist for everybody else.
    pose([2, -20, 0], [-1.8, 3.4, 0], .46), pose([-65, 0, 0], [0, 1.6, -1.6], .46))});
