'use strict';
// Poses a mannequin the way the player renderer does, dressed in the generated robes, hat and held item.
const r = require('./render'), paint = require('./paint'), {decode} = require('./png'), fs = require('node:fs'), path = require('node:path');
const {SETS, SHEETS, PIVOT, faces, OUT} = require('./armor');
const {T, S, R, chain, at} = r, ROOT = chain(S(-1, -1, 1), T(0, -1.501, 0));
const SKIN = {head: [['bone', -4, -8, -4, 8, 8, 8]], body: [['iron', -4, 0, -2, 8, 12, 4]], right_arm: [['bone', -3, -2, -2, 4, 12, 4]], left_arm: [['bone', -1, -2, -2, 4, 12, 4]], right_leg: [['iron', -2, 0, -2, 4, 12, 4]], left_leg: [['iron', -2, 0, -2, 4, 12, 4]]};
const sheets = new Map(), read = p => { if (!sheets.has(p)) sheets.set(p, decode(fs.readFileSync(path.join(OUT, p)))); return sheets.get(p); };
function cube(at0, size, grow, m, tile) { // tile(face) -> {img, uv in pixels}
  const a = at0.map(v => v - grow), b = at0.map((v, i) => v + size[i] + grow), [x0, y0, z0] = a, [x1, y1, z1] = b;
  const V = {north: [[x0,y0,z0],[x0,y1,z0],[x1,y1,z0],[x1,y0,z0]], south: [[x1,y0,z1],[x1,y1,z1],[x0,y1,z1],[x0,y0,z1]], west: [[x0,y0,z1],[x0,y1,z1],[x0,y1,z0],[x0,y0,z0]], east: [[x1,y0,z0],[x1,y1,z0],[x1,y1,z1],[x1,y0,z1]],
    up: [[x0,y0,z1],[x0,y0,z0],[x1,y0,z0],[x1,y0,z1]], down: [[x0,y1,z1],[x0,y1,z0],[x1,y1,z0],[x1,y1,z1]]};
  return faces({size}).map(f => { const {img, uv: [u0, v0, u1, v1]} = tile(f); return {v: V[f.name].map(p => at(m, p.map(n => n / 16))), uv: [[u0,v0],[u0,v1],[u1,v1],[u1,v0]], img, both: f.name === 'down'}; });
}
/** pose: bone -> [x, y, z] degrees. */
function figure({set, slots = ['chest', 'legs', 'feet'], hat, held, off, pose = {}, scale = 1, tint = [170, 205, 232], bones, legColour}) {
  const out = [], joint = b => { const [x, y, z] = pose[b] || [0, 0, 0]; return chain(S(scale), T(0, (pose.sink || 0) / 16, 0), ROOT, T(...PIVOT[b].map((v, i) => (v + (pose.shift?.[b]?.[i] || 0)) / 16)), R('z', z), R('y', y), R('x', x)); };
  for (const [bone, list] of Object.entries(SKIN)) if (!bones || bones.includes(bone)) for (const [mat, ...n] of list) out.push(...cube(n.slice(0, 3), n.slice(3), 0, joint(bone), f => {
    const w = f.uv[2] - f.uv[0], h = f.uv[3] - f.uv[1], img = paint.face(f.name, w, h, mat, {seed: 2});
    if (bone === 'head' && f.name === 'north') for (const x of [1, 2, 5, 6]) img.set(x, 4, x === 1 || x === 6 ? [240, 240, 245] : [60, 50, 110]);
    if (legColour && bone.endsWith('leg')) for (let x = 0; x < w; x++) for (let y = 0; y < h; y++) img.set(x, y, legColour);
    return {img, uv: [0, 0, w, h]};
  }));
  if (set) for (const slot of slots) for (const c of SETS[set][slot].cubes) if (!bones || bones.includes(c.bone)) {
    const s = SHEETS[set][slot], img = read(`textures/models/armor/${set}_layer_${slot === 'legs' ? 2 : 1}.png`), p = c.rot && c.rot[2].map(v => v / 16);
    out.push(...cube(c.at, c.size, c.grow, c.rot ? chain(joint(c.bone), T(...p), R(c.rot[0], c.rot[1]), T(...p.map(v => -v))) : joint(c.bone), f => ({img, uv: f.uv.map((v, i) => ((i % 2 ? c.patch.v : c.patch.u) + v) * img.w / s.W)})));
  }
  if (hat) out.push(...r.move(r.quads(hat, tint), chain(joint('head'), T(0, -.25, 0), R('y', 180), S(.625, -.625, -.625), r.display(hat, 'head'))));
  for (const [name, side] of [[held, 1], [off, -1]]) if (name) out.push(...r.move(r.quads(name, tint), chain(joint(side > 0 ? 'right_arm' : 'left_arm'), R('x', -90), R('y', 180), T(side / 16, .125, -.625), r.display(name, side > 0 ? 'thirdperson_righthand' : 'thirdperson_lefthand', side < 0))));
  return out;
}
const IDLE = {right_arm: [-18, 0, 3], left_arm: [0, 0, -3]}, CAST = {right_arm: [-80, -10, 0], left_arm: [-60, 30, 0], head: [-6, 0, 0]}, WALK = {right_arm: [-38, 0, 3], left_arm: [35, 0, -3], right_leg: [38, 0, 0], left_leg: [-38, 0, 0]};
// HumanoidModel's crouch: the body leans, the legs step back and the renderer lowers everything by 2 px.
const SNEAK = {body: [28.65, 0, 0], right_arm: [5, 0, 3], left_arm: [23, 0, -3], shift: {head: [0, 4.2, 0], body: [0, 3.2, 0], right_arm: [0, 3.2, 0], left_arm: [0, 3.2, 0], right_leg: [0, .2, 4], left_leg: [0, .2, 4]}, sink: -2};
const DIRT = new (require('./png').Canvas)(1, 1); DIRT.set(0, 0, [120, 122, 112]);
const GROUND = [{v: [[-2, 0, -2], [-2, 0, 2], [2, 0, 2], [2, 0, -2]], uv: [[0, 0], [0, 1], [1, 1], [1, 0]], img: DIRT}];
module.exports = {SNEAK, GROUND, figure, IDLE, CAST, WALK};
