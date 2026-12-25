'use strict';
// The Casting Ring and the Linked Rings as items, and the swatches WornRings.java uses.
const {Tile, pose, out, clear, grain, box, views, shared, swatches, gem} = require('./casting-kit');
// ---- Metal. Grey, and it takes the colour of its alloy.
const metal = new Tile('cfcfcf'), shade = new Tile('8c8c8c'), band = new Tile('cfcfcf', 32), channel = new Tile('292733', 32), chain = new Tile(clear, 32);
for (let y = 0; y < 16; y++) for (let x = 0; x < 16; x++) {
  metal.put(x, y, y < 2 || x < 2 ? 'ffffff' : y > 13 || x > 13 ? '858585' : grain(x, y, 11) === 0 ? 'bebebe' : x + y < 13 ? 'dedede' : 'cacaca');
  shade.put(x, y, y < 2 || x < 1 ? '5a5a5a' : y > 13 ? '9a9a9a' : grain(x, y, 9) === 0 ? '686868' : '767676');
}
// Four pieces of 16 pixels: a rail lying down with its outer edge up, one standing with its outer edge left, the bracelet, and the back of the jewel.
const RAIL = [0, 0, 8, 8], POST = [8, 0, 16, 8], CUFF = [0, 8, 8, 16], BACK = [8, 8, 16, 16];
const rail = (along, across) => {
  if (across < 3) return 'ffffff';
  if (along === 0 || along === 15) return '8f8f8f';
  return across < 9 ? (along * 5 + across * 3) % 13 === 0 ? 'd4d4d4' : 'e6e6e6' : across < 14 ? 'c6c6c6' : '8c8c8c';
};
const cuff = ['ffffff', 'ececec', 'd6d6d6', 'd6d6d6', '9c9c9c', '545454', '5e5e5e', '868686', '868686', '5e5e5e', '545454', 'f0f0f0', 'd6d6d6', 'c6c6c6', 'a2a2a2', '747474'];
for (let y = 0; y < 16; y++) for (let x = 0; x < 16; x++) {
  band.put(x, y, rail(x, y)).put(16 + x, y, rail(y, x)).put(x, 16 + y, cuff[y]);
  // A groove from every chain to the middle, where the stone sits on the other side.
  const a = x - 7.5, b = y - 7.5, far = Math.hypot(a, b), edge = Math.min(x, y, 15 - x, 15 - y);
  const groove = far > 4 && edge > 0 && (Math.abs(a) < 1 || Math.abs(b) < 1 || (a < 0 && b < 0 && Math.abs(a - b) < 1.5));
  band.put(16 + x, 16 + y, groove || (far > 3.6 && far < 4.5) ? '505050' : far <= 3.6 ? (a + b < -1 ? 'f4f4f4' : 'c2c2c2') : edge === 0 ? (x === 0 || y === 0 ? 'ffffff' : '858585') : edge === 1 ? 'e2e2e2' : grain(x, y, 7) === 0 ? 'b2b2b2' : 'c4c4c4');
}
// The engraved groove, lying down and standing, with a hair of amethyst laid into it.
for (let y = 0; y < 16; y++) for (let x = 0; x < 16; x++) for (const [px, py] of [[x, y], [16 + y, x]])
  channel.put(px, py, y < 3 ? '181823' : y > 12 ? '403d4a' : y > 5 && y < 10 ? y < 7 ? 'ab91d2' : y < 9 ? '8468b4' : '45355f' : '292733');
// Four links, seen from the front in the left half and from the side in the right half.
for (let i = 0; i < 4; i++) for (let side = 0; side < 2; side++) {
  const x = side * 16, y = i * 8;
  if ((i + side) % 2 === 0) chain.rect(x + 1, y, 14, 8, 'e4e4e4').rect(x + 1, y, 3, 8, 'ffffff').rect(x + 13, y, 2, 8, '8c8c8c').rect(x + 6, y + 2, 4, 4, clear);
  else chain.rect(x + 4, y, 8, 8, 'bcbcbc').rect(x + 4, y, 3, 8, 'f0f0f0').rect(x + 10, y, 2, 8, '707070');
}
const jewelry = {metal: out.tile('item', 'casting_metal_foundry', metal), shade: out.tile('item', 'casting_metal_shade_foundry', shade), band: out.tile('item', 'casting_metal_band_foundry', band), stone: shared.stone};

/** A cuboid of metal. `cut` gives the piece of the texture for single sides. Only what is made of metal takes the colour of the alloy. */
function part(middle, half, skins, turn, cut = {}) {
  const made = box(middle, half, skins, turn, 0);
  for (const [side, face] of Object.entries(made.faces)) {
    if (cut[side]) face.uv = cut[side];
    if (['#stone', '#channel'].includes(face.texture)) delete face.tintindex;
  }
  return made;
}
const flipX = ([a, b, c, d]) => [c, b, a, d], flipY = ([a, b, c, d]) => [a, d, c, b];
/**
 * A closed band of eight pieces around the z axis (for a finger) or the y axis (for a wrist).
 * `wide` and `high` are its outer half sizes, `corner` is what is cut off the corners, `from` and `to` its reach along the axis.
 * The slanted pieces are a little narrower, so that no two sides lie in one plane.
 */
function hoop([x, y, z], {axis = 'z', wide, high = wide, corner = wide * (2 - Math.SQRT2), thick, from, to, outer = 'rail', inner = 'shade', sides = true, narrow = .08}) {
  const parts = [], t = thick / 2, flat = axis === 'z';
  const put = (u, v, length, upright, sign, angle) => {
    const slim = angle ? narrow : 0, middle = (from + to) / 2, deep = (to - from) / 2 - slim;
    const at = flat ? [x + u, y + v, z + middle] : [x + u, y + middle, z + v];
    const half = flat ? (upright ? [t, length, deep] : [length, t, deep]) : upright ? [t, deep, length] : [length, deep, t];
    const [plus, minus] = upright ? ['east', 'west'] : flat ? ['up', 'down'] : ['south', 'north'];
    const front = sign > 0 ? plus : minus, back = sign > 0 ? minus : plus, skins = {[front]: outer === 'channel' ? 'channel' : 'band', [back]: inner}, cut = {};
    cut[front] = outer === 'cuff' ? CUFF : upright ? POST : RAIL;
    if (sides) for (const side of flat ? ['south', 'north'] : ['up', 'down']) {
      skins[side] = 'band';
      // The bright edge of the texture belongs on the outside.
      if (upright) cut[side] = (side === 'north') === (sign > 0) ? POST : flipX(POST);
      else cut[side] = (flat ? sign > 0 : (side === 'up') === (sign < 0)) ? RAIL : flipY(RAIL);
    }
    // Straight pieces reach out further, so their ends show.
    if (!angle && sides) for (const side of upright ? flat ? ['up', 'down'] : ['north', 'south'] : ['east', 'west']) skins[side] = 'metal';
    parts.push(part(at, half, skins, angle ? [axis, angle] : undefined, cut));
  };
  for (const s of [1, -1]) {
    put(s * (wide - t), 0, high - corner, true, s, 0);
    put(0, s * (high - t), wide - corner, false, s, 0);
    for (const r of [1, -1]) put(s * (wide - corner / 2 - t * Math.SQRT1_2), r * (high - corner / 2 - t * Math.SQRT1_2), corner * Math.SQRT1_2, false, r, (flat ? -45 : 45) * s * r);
  }
  return parts;
}

// ---- One ring: two rails with a groove between them, which runs up to the stone from both sides.
const heart = [8, 6.1, 8];
const ring = [
  ...hoop(heart, {wide: 5.02, thick: .95, from: -.85, to: .85, outer: 'channel', sides: false}),
  ...hoop(heart, {wide: 5.4, thick: 1.42, from: .68, to: 1.45, inner: 'metal'}),
  ...hoop(heart, {wide: 5.4, thick: 1.42, from: -1.45, to: -.68, inner: 'metal'}),
  // Shoulders on the rails, leaving the groove open.
  ...[[-1, -1], [-1, 1], [1, -1], [1, 1]].map(([a, b]) => part([8 + a * 2.45, 11.35, 8 + b * 1.12], [.95, .42, .5], 'metal', ['z', a * -22.5])),
  // The seat with the end of the groove on both sides, and four claws bent over the stone.
  part([8, 11.8, 8], [1.75, .42, 1.75], {all: 'metal', up: 'shade'}),
  ...[-1, 1].map(a => part([8 + a * 1.8, 11.7, 8], [.12, .5, .5], {all: 'channel', down: null, [a > 0 ? 'west' : 'east']: null}, undefined, {east: POST, west: POST, up: POST, north: POST, south: POST})),
  ...[[-1, -1], [-1, 1], [1, -1], [1, 1]].flatMap(([a, b]) => [
    part([8 + a * 1.62, 12.75, 8 + b * 1.62], [.36, 1.0, .36], {all: 'metal', down: null}),
    part([8 + a * 1.3, 13.72, 8 + b * 1.3], [.42, .2, .42], 'metal')]),
  // The stone: a square body, a turned one through it, and the table on top.
  part([8, 12.85, 8], [1.48, .75, 1.48], {all: 'stone', down: null}), part([8, 12.95, 8], [1.38, .9, 1.38], {all: 'stone', down: null}, ['y', 45]), part([8, 14.1, 8], [.9, .32, .9], {all: 'stone', down: null}),
];
out.model('item', 'casting_ring', {textures: {...jewelry, channel: out.tile('item', 'casting_ring_channel_foundry', channel), particle: '#metal'}, elements: ring, display: views(
  pose([24, 38, 0], [0, .1, 0], .98), pose([0, 0, 0], [0, 3, 0], .4), pose([0, 180, 0], [0, 0, -1.2], .95),
  pose([8, 0, 0], [.6, 4, 0], .3), pose([20, 0, 0], [0, 3.2, .8], .3))});

// ---- Four crowned rings, their chains, the jewel for the back of the hand, and the bracelet.
const links = [], jewel = [8, 6.3];
const strand = (x, y, long, angle, z) => {
  const v = Math.min(16, long / 4.8 * 16);
  for (const [half, sides, u] of [[[.62, long / 2, .05], ['north', 'south'], 0], [[.05, long / 2, .62], ['east', 'west'], 8]])
    links.push(part([x, y, z], half, Object.fromEntries(sides.map(side => [side, 'chain'])), ['z', angle], Object.fromEntries(sides.map(side => [side, [u, 0, u + 8, v]]))));
};
for (const side of [-1, 1]) for (const [dx, y, angle] of [[6.2, 11.3, 45], [2.25, 12.5, 22.5]]) {
  const x = 8 + side * dx, t = angle * Math.PI / 180, way = [-side * Math.sin(t), -Math.cos(t)], on = far => [x + way[0] * far, y + way[1] * far];
  links.push(...hoop([x, y, 8], {wide: 1.62, thick: .55, from: -.75, to: .75}));
  // A thorn that faces the jewel, runs along the finger and has a stone at its foot.
  const lean = ['z', -side * (angle === 45 ? 0 : 22.5)];
  links.push(part([...on(1.8), 7.9], [.48, .48, 1.45], 'metal', lean), part([...on(1.8), 9.55], [.34, .34, .25], {all: 'stone', north: null}, lean));
  const end = angle === 45 ? 6.35 : 4.8, from = 2.15;
  strand(...on((from + end) / 2), end - from, -side * angle, side < 0 ? 8.6 : 8.7);
}
for (const side of [-1, 1]) strand(8 + side * 2.2, 4.1, 3.3, side * 45, 8.84);
links.push(
  part([...jewel, 8.7], [1.75, 1.75, .52], {all: 'metal', north: 'band'}, ['z', 45], {north: BACK}), part([...jewel, 9.25], [1.35, 1.35, .3], {all: 'shade', north: null}, ['z', 45]),
  part([...jewel, 9.7], [.95, .95, .4], {all: 'stone', north: null}, ['z', 45]), part([...jewel, 10.15], [.5, .5, .25], {all: 'stone', north: null}, ['z', 45]),
  ...hoop([8, 2, 5.9], {axis: 'y', wide: 4.8, high: 3.2, corner: 1.6, thick: .55, from: -1.05, to: 1.05, outer: 'cuff'}),
);
out.model('item', 'linked_rings', {textures: {...jewelry, chain: out.tile('item', 'casting_chain_foundry', chain), particle: '#metal'}, elements: links, display: views(
  pose([22, 12, 0], [0, 0, 0], 1.01), pose([0, 0, 0], [0, 3, 0], .5), pose([0, 180, 0], [0, 0, -4.5], 1),
  pose([4, -20, 0], [.2, 4.4, 0], .43), pose([65, 180, 0], [0, 3, 1], .45))});

const bright = (x, y) => x === 0 || y === 0 ? 'ffffff' : x === 7 || y === 7 ? '9a9a9a' : (x * 3 + y * 5) % 7 === 0 ? 'c4c4c4' : 'dadada';
const dull = (x, y) => x === 0 || y === 0 ? 'a0a0a0' : x === 7 || y === 7 ? '4c4c4c' : (x + y * 3) % 5 === 0 ? '686868' : '7c7c7c';
swatches('casting_rings', [bright, dull, gem]);
// The ring as a stripe, for arms that a resource pack shapes without fingers. One finger wide, on the outer edge of the hand, seen from the front, the side and the back.
const stripe = new Tile(clear, 64);
for (const [left, top] of [[40, 32], [48, 48]]) stripe.rect(left + 4, top + 14, 2, 1, 'ffffff').rect(left + 3, top + 14, 1, 1, 'd6d6d6').put(left + 5, top + 14, 'a8a8a8');
out.tile('entity', 'casting_ring', stripe);
