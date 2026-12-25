'use strict';
// Shared by the scripts for finger, open-hand and orb casters: casting-rings.js, casting-gloves.js, casting-orb.js and worn-gloves.js.
const {Tile, face, solid, pose, writer} = require('./kit');
const out = writer();
const clear = '00000000';
const round = n => Math.round(n * 1000) / 1000;
const SIDES = ['down', 'up', 'north', 'south', 'west', 'east'];
/** Texel noise that is the same every time. */
const grain = (x, y, n) => (x * 7 + y * 13 + (x * y) % 5) % n;

/** A cuboid around a middle. `at` gives half sizes, `turn` is [axis, angle, origin]. `skins` names a texture for all or for single sides. */
function box(middle, half, skins, turn, tint) {
  const all = typeof skins === 'string' ? {all: skins} : skins, faces = {};
  for (const side of SIDES) {
    const name = side in all ? all[side] : all.all;
    if (name) faces[side] = {...face(name, [0, 0, 16, 16]), ...(tint === undefined ? {} : {tintindex: tint})};
  }
  const turned = turn && {rotation: {axis: turn[0], angle: turn[1], origin: (turn[2] || middle).map(round)}};
  return solid(middle.map((v, i) => round(v - half[i])), middle.map((v, i) => round(v + half[i])), faces, turned || {});
}

/** All eight views. The left hand mirrors the right one by itself. */
const views = (gui, ground, fixed, first, third) => ({gui, ground, fixed,
  firstperson_righthand: first, firstperson_lefthand: first, thirdperson_righthand: third, thirdperson_lefthand: third, head: pose([0, 180, 0], [0, 13, 0], .8)});

const stone = new Tile('ab91d2');
for (let y = 0; y < 16; y++) for (let x = 0; x < 16; x++) {
  const d = x + y;
  stone.put(x, y, x === 0 || y === 0 ? 'eed8ff' : x === 15 || y === 15 ? '45355f' : d < 9 ? 'dcc6f6' : d < 15 ? 'ab91d2' : d < 22 ? '8468b4' : '6c5399');
}
const copper = new Tile('985638');
for (let y = 0; y < 16; y++) for (let x = 0; x < 16; x++) copper.put(x, y, y < 3 ? 'eab679' : y < 7 ? 'cb8555' : y > 12 ? '633c34' : grain(x, y, 9) === 0 ? 'b06a44' : '985638');
/** Textures more than one of them uses. Every script writes the same bytes. */
const shared = {stone: out.tile('item', 'casting_stone_foundry', stone), copper: out.tile('item', 'casting_copper_foundry', copper)};
// Swatches for what is worn on a hand, eight pixels square and four in a row.
const swatches = (id, list) => {
  const sheet = new Tile(clear, 32);
  list.forEach((paint, i) => { for (let y = 0; y < 8; y++) for (let x = 0; x < 8; x++) sheet.put(i % 4 * 8 + x, Math.floor(i / 4) * 8 + y, paint(x, y)); });
  out.tile('entity', id, sheet);
};
const gem = (x, y) => x + y < 4 ? 'eed8ff' : x + y < 7 ? 'amethystEdge' : x + y < 12 ? '8a6cc0' : 'amethyst';
module.exports = {Tile, pose, out, clear, grain, box, views, shared, swatches, gem};
