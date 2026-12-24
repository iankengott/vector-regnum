'use strict';
const {Model, save, json, pose} = require('./kit');
const {AFFINITY} = require('./palette');
const BLOCK = {
  gui: pose([30, 225, 0], [0, 0, 0], .625), ground: pose([0, 0, 0], [0, 3, 0], .25), fixed: pose([0, 0, 0], [0, 0, 0], .5),
  firstperson_righthand: pose([0, 45, 0], [0, 0, 0], .4), firstperson_lefthand: pose([0, 225, 0], [0, 0, 0], .4),
  thirdperson_righthand: pose([75, 45, 0], [0, 2.5, 0], .375), thirdperson_lefthand: pose([75, 45, 0], [0, 2.5, 0], .375),
};
const GEMS = Object.keys(AFFINITY).map(id => [id, 'aff_' + id]);
const ref = name => ({model: `vector_regnum:block/${name}`});
const item = (id, display = BLOCK) => save(`models/item/${id}.json`, json({parent: `vector_regnum:block/${id}`, display}));
const state = (id, parts) => save(`blockstates/${id}.json`, json({multipart: parts}));
/** One crystal model per affinity. Only the sheet changes, so the shape is written once. */
function affinities(m, name, groups) {
  m.write(name, groups);
  for (const [a] of GEMS) save(`models/block/${name}_${a}.json`, json({parent: `vector_regnum:block/${name}`, textures: {gem: `vector_regnum:block/p36/${m.id}_gem_${a}`, particle: `vector_regnum:block/p36/${m.id}_gem_${a}`}}));
}
const gold = (at, size = 1, inset = 0) => ({at, size, inset, mat: 'gold'});

// --- Ritual table -----------------------------------------------------------------------------------------
{
  const m = new Model('engraved_spell_circle', {kind: 'block'});
  m.box('inkstone', 0, 0, 0, 16, 2, 16).box('basalt', 1.5, 2, 1.5, 14.5, 3.5, 14.5);
  m.column('inkstone', 8, 8, 3.6, 3.5, 11, {decal: [{glyph: 'coupling', mat: 'gold', size: 11}]});
  m.around(() => {
    m.box('palestone', 1.5, 3.5, 1.5, 4, 6, 4);                                   // clawed foot
    m.box('inkstone', 1.9, 5.6, 2.9, 3.9, 11.4, 4.9, {rot: ['x', 22.5, [2.9, 11.4, 3.9]], trim: [gold('top', 1, 1)]});
    m.box('gold', 5.5, 12.1, .1, 10.5, 13.4, .6, {});                              // rim plate
    m.box('gem', 1, 14.5, 1, 2.4, 16, 2.4, {rot: ['y', 45]});
    m.box('gold', .7, 14.5, .7, 2.7, 14.9, 2.7);
  });
  m.box('palestone', 1, 10.6, 1, 15, 11.6, 15, {omit: 'up'});
  m.box('inkstone', 0, 11.5, 0, 16, 14, 16, {trim: [{at: 'top', size: 1, mat: 'palestone'}]});
  m.box('palestone', 1.2, 14, 1.2, 14.8, 14.5, 14.8, {decal: [{glyph: 'circle', mat: 'inkstone', size: 25, sides: ['up'], under: 'bone'}]});
  m.textures().write(); item(m.id); state(m.id, [{apply: ref(m.id)}]);
}
// --- Standing tablet --------------------------------------------------------------------------------------
{
  const m = new Model('carved_spell_tablet', {kind: 'block'});
  m.box('basalt', 0, 0, 0, 16, 2, 16).box('inkstone', 1, 2, 2, 15, 3.6, 14);
  const ink = {decal: [{glyph: 'execute', mat: 'gold', size: 18, sides: ['north', 'south'], y: -1}]};
  m.box('palestone', 2, 3.6, 5, 14, 12.6, 11, ink);
  m.box('palestone', 3, 12.6, 5, 13, 14.4, 11, {omit: 'down'}).box('palestone', 4.8, 14.4, 5, 11.2, 15.8, 11, {omit: 'down'});
  for (const x of [1.1, 12.9]) m.box('inkstone', x, 3.6, 4.4, x + 2, 11.6, 11.6, {trim: [gold('top')]}).box('inkstone', x + .3, 11.6, 5.2, x + 1.7, 13, 10.8);
  for (const z of [4.55, 10.85]) { // rune tail and lintel stand off both faces
    m.box('gold', 6.6, 13, z, 9.4, 13.6, z + .6);
    m.box('gem', 7.2, 13.35, z - .1, 8.8, 14.95, z + .7, {rot: ['z', 45]});
    m.box('gold', 4, 4.2, z, 12, 4.8, z + .6);
  }
  m.around(() => { m.box('basalt', .4, 2, .4, 3, 4.2, 3).box('gem', 1, 4.2, 1, 2.4, 6, 2.4, {rot: ['y', 45]}); });
  m.box('root', 13.4, 2, 1, 15.2, 7.4, 2.6, {rot: ['z', 22.5, [14.3, 2, 1.8]]}).box('leaf', 11, 6.4, .7, 13, 7.6, 2.9).box('leaf', 13, 3.4, .4, 14.6, 4.6, 1.8);
  m.textures().write(); item(m.id); state(m.id, [{apply: ref(m.id)}]);
}
// --- Mana crystal: growth stages, charge lights and affinity ----------------------------------------------
{
  const m = new Model('mana_crystal_node', {kind: 'block'});
  m.in('rock', () => {
    m.box('basalt', 0, 0, 0, 16, 2.4, 16).box('basalt', 2, 2.4, 2, 14, 4, 14);
    m.box('basalt', .4, 2, 3, 3, 6.6, 9).box('basalt', 12.6, 2, 6, 15.6, 7.4, 12.6).box('basalt', 4, 2, 12.4, 10.6, 5.8, 15.6).box('basalt', 6, 2, .5, 12, 5.2, 3.4);
    m.box('inkstone', 1.4, 2.2, 1, 4.6, 4.8, 4.2, {rot: ['y', 22.5]}).box('inkstone', 11.6, 2.2, 12, 14.6, 5.2, 15, {rot: ['y', -22.5]});
  });
  m.in('gem0', () => m.gem('gem', 8, 8, 4, 8.4, 3, {sitting: true}).gem('gem', 4.4, 9.4, 3.6, 6.8, 1.8, {sitting: true}));
  m.in('gem1', () => m.gem('gem', 8, 8, 4, 11, 3.8, {sitting: true}).gem('gem', 5, 9.6, 3.6, 9, 2.2, {tilt: ['z', 22.5]}).gem('gem', 11, 6.4, 3.6, 8, 2, {tilt: ['z', -22.5]}));
  m.in('gem2', () => m.gem('gem', 8, 8, 4, 13.4, 4.4, {sitting: true}).gem('gem', 5.6, 9.8, 3.6, 10.6, 2.6, {tilt: ['z', 22.5]}).gem('gem', 10.6, 6.6, 3.6, 9.8, 2.4, {tilt: ['z', -22.5]}).gem('gem', 9, 11, 3.6, 9, 2, {tilt: ['x', 22.5]}));
  m.in('gem3', () => m.gem('gem', 8, 8, 4, 16, 5, {sitting: true}).gem('gem', 6, 9.8, 3.6, 12.4, 3, {tilt: ['z', 22.5]}).gem('gem', 10.2, 6.4, 3.6, 11.6, 2.8, {tilt: ['z', -22.5]})
    .gem('gem', 9.2, 10.6, 3.6, 10.6, 2.4, {tilt: ['x', 22.5]}).gem('gem', 6.8, 5.6, 3.6, 9.8, 2.2, {tilt: ['x', -22.5]}));
  // Eight shards around the rim. One stands lit for every charge that is left.
  const seat = [[1.2, 11.2], [3, 13.6], [11.6, 13.2], [13.6, 13], [13.4, 4], [12.4, 1.6], [4.6, 1], [1, 4.8]];
  seat.forEach(([x, z], i) => {
    m.in('gemlit' + (i + 1), () => m.box('gem', x, 2.4, z, x + 1.4, 6, z + 1.4, {rot: ['y', 45]}).box('gem', x + .35, 5.9, z + .35, x + 1.05, 7.2, z + 1.05, {rot: ['y', 45]}));
    m.in('spent' + (i + 1), () => m.box('inkstone', x, 2.4, z, x + 1.4, 4.4, z + 1.4, {rot: ['y', 45]}).box('basalt', x + .3, 4.4, z + .3, x + 1.1, 4.9, z + 1.1, {rot: ['y', 45]}));
  });
  m.textures(GEMS).write(m.id, ['rock', 'gem3', ...seat.map((_, i) => 'gemlit' + (i + 1))]);
  m.write(m.id + '_rock', ['rock']);
  const parts = [{apply: ref(m.id + '_rock')}];
  for (let g = 0; g < 4; g++) { affinities(m, `${m.id}_growth${g}`, ['gem' + g]); for (const [a] of GEMS) parts.push({when: {growth_stage: String(g), affinity: a}, apply: ref(`${m.id}_growth${g}_${a}`)}); }
  for (let i = 1; i <= 8; i++) {
    affinities(m, `${m.id}_charge${i}`, ['gemlit' + i]); m.write(`${m.id}_spent${i}`, ['spent' + i]);
    const lit = Array.from({length: 9 - i}, (_, k) => i + k).join('|'), out = Array.from({length: i}, (_, k) => k).join('|');
    for (const [a] of GEMS) parts.push({when: {charge: lit, affinity: a}, apply: ref(`${m.id}_charge${i}_${a}`)});
    parts.push({when: {charge: out}, apply: ref(`${m.id}_spent${i}`)});
  }
  state(m.id, parts); item(m.id);
}
// --- Conduits: closed solids, so they drop in without touching occlusion ----------------------------------
function conduit(id, {frame, core, corner, inlay, plate, gem, glyph, raw}) {
  const m = new Model(id, {kind: 'block'});
  m.in('frame', () => {
    m.box(core, 1.8, 1.8, 1.8, 14.2, 14.2, 14.2);
    const lintel = {trim: raw ? [] : [{at: 'bottom', size: 3, inset: 1, mat: inlay, style: 'diamond', sides: ['north']}]};
    m.around(() => {
      m.box(frame, 0, 0, 0, 3, 16, 3, {trim: raw ? [{at: 'top', size: 3, inset: 4, mat: 'rope'}, {at: 'bottom', size: 3, inset: 4, mat: 'rope'}] : []});
      m.box(frame, 3, 13, 0, 13, 16, 3, lintel).box(frame, 3, 0, 0, 13, 3, 3, lintel);
      if (!raw) { // brackets round off the square opening into an arch
        m.box(frame, 2.4, 11.4, .5, 5.2, 13.4, 1.9, {rot: ['z', 45]}).box(frame, 10.8, 11.4, .5, 13.6, 13.4, 1.9, {rot: ['z', -45]});
      } else {
        m.box('root', 2, 4, .5, 4, 12, 2, {rot: ['z', 22.5]}).box('leaf', 11.2, 11.6, .3, 13.6, 13.4, 1.8);
      }
    });
  });
  const six = (group, draw) => m.in(group, () => {
    m.around(() => draw('n'));
    draw('u'); draw('d');
  });
  // Lays a plaque or stone on a side: n is the north face, turned for the others, u and d are the ends.
  const lay = (side, mat, half, depth0, depth1, o = {}, spin) => {
    const a = 8 - half, b = 8 + half;
    if (side === 'n') m.box(mat, a, a, depth0, b, b, depth1, {...o, rot: spin ? ['z', 45] : undefined});
    if (side === 'u') m.box(mat, a, 16 - depth1, a, b, 16 - depth0, b, {...o, rot: spin ? ['y', 45] : undefined});
    if (side === 'd') m.box(mat, a, depth0, a, b, depth1, b, {...o, rot: spin ? ['y', 45] : undefined});
  };
  // Two crossed bars seal every opening, so a shut conduit reads from any side.
  const bars = s => { for (const a of [45, -45]) {
    if (s === 'n') m.box(corner, 7.2, 1.9, .3, 8.8, 14.1, 1 + a / 1e3, {rot: ['z', a]});
    if (s === 'u') m.box(corner, 7.2, 15 - a / 1e3, 1.9, 8.8, 15.7, 14.1, {rot: ['y', a]});
    if (s === 'd') m.box(corner, 7.2, .3, 1.9, 8.8, 1 + a / 1e3, 14.1, {rot: ['y', a]});
  } };
  six('open', s => { lay(s, plate, 3.3, 1, 2); lay(s, plate, 3.3, 1.02, 2, {}, true); });
  six('gemopen', s => { lay(s, 'gem', 2.2, .5, 1.4, {}, true); lay(s, 'gem', 1.3, .1, .9); });
  six('closed', s => { lay(s, frame, 4.6, 1.1, 2, glyph ? {decal: [{glyph, mat: inlay, size: 15}]} : {}); bars(s); lay(s, corner, 1.3, .1, 1.1, {}, true); });
  // The gem keeps one look per tier: conduits have no affinity of their own.
  const tex = {gem: `vector_regnum:block/p36/${id}_gem_tier`};
  save(`textures/block/p36/${id}_gem_tier.png`, repaint(m, gem));
  m.write(id, ['frame', 'open', 'gemopen'], {textures: tex}).write(id + '_closed', ['frame', 'closed']);
  save(`blockstates/${id}.json`, json({variants: {'powered=false': ref(id), 'powered=true': ref(id + '_closed')}}));
  item(id);
}
function repaint(m, ramp) { const fs = require('node:fs'), p = require('node:path'), {OUT} = require('./kit'); m.textures([['tier', ramp]]); fs.unlinkSync(p.join(OUT, `textures/block/p36/${m.id}_gem.png`)); return fs.readFileSync(p.join(OUT, `textures/block/p36/${m.id}_gem_tier.png`)); }
conduit('raw_crystal_conduit', {frame: 'wood', core: 'basalt', corner: 'rope', inlay: 'rope', plate: 'basalt', gem: 'amethyst', raw: true});
conduit('runed_conduit', {frame: 'inkstone', core: 'basalt', corner: 'copper', inlay: 'copper', plate: 'copper', gem: 'amethyst', glyph: 'coupling'});
conduit('resonant_conduit', {frame: 'palestone', core: 'inkstone', corner: 'gold', inlay: 'gold', plate: 'gold', gem: 'starlight', glyph: 'link'});

// --- Reservoirs: the crystal takes the colour of the stored affinity --------------------------------------
function reservoir(id, build, display) {
  const m = new Model(id, {kind: 'block'});
  build(m); m.textures(GEMS).write().write(id + '_frame', ['main']);
  affinities(m, id + '_core', ['gem']);
  state(id, [{apply: ref(id + '_frame')}, ...GEMS.map(([a]) => ({when: {affinity: a}, apply: ref(`${id}_core_${a}`)}))]);
  item(id, display);
}
reservoir('crystal_vial', m => {
  m.box('wood', 2, 0, 2, 14, 1.4, 14).box('wood', 3.4, 1.4, 3.4, 12.6, 2.4, 12.6, {trim: [gold('top')]});
  m.around(() => { // four roots curl up and hold the stone
    m.box('root', 7, 1.2, 1.4, 9, 5.6, 3.2).box('root', 7.1, 5, 1.7, 8.9, 9.6, 3.3, {rot: ['x', 22.5, [8, 5, 2.5]]}).box('gold', 6.8, 5, 1.2, 9.2, 5.8, 3.5);
    m.box('leaf', 9, 2.4, 2.6, 10.6, 3.6, 4.2);
  });
  m.column('rope', 8, 8, 1.7, 12.5, 13.5).column('wood', 8, 8, 1.3, 13.5, 15.4);
  m.in('gem', () => { m.column('gem', 8, 8, 2, 2.4, 4).column('gem', 8, 8, 3.7, 4, 9.6).column('gem', 8, 8, 2.6, 9.6, 11.2).column('gem', 8, 8, 1.4, 11.2, 12.5); });
}, {...BLOCK, gui: pose([24, 225, 0], [0, 0, 0], .78), firstperson_righthand: pose([0, 45, 0], [0, 1, 0], .45), firstperson_lefthand: pose([0, 225, 0], [0, 1, 0], .45)});
reservoir('runed_mana_cell', m => {
  m.box('inkstone', 0, 0, 0, 16, 2, 16).box('basalt', 1.2, 2, 1.2, 14.8, 3.2, 14.8, {trim: [{at: 'top', size: 1, mat: 'copper'}]});
  m.box('inkstone', 1, 12.8, 1, 15, 15, 15, {decal: [{glyph: 'capture', mat: 'copper', size: 4.4, sides: ['north', 'south', 'east', 'west']}]}).box('basalt', 3, 15, 3, 13, 16, 13, {decal: [{glyph: 'capture', mat: 'copper', size: 17, sides: ['up']}]});
  m.around(() => {
    m.box('palestone', 1.4, 3.2, 1.4, 4, 4.4, 4).box('inkstone', 1.8, 4.4, 1.8, 3.6, 11.8, 3.6, {trim: [{at: 'top', size: 1, inset: 6, mat: 'copper'}]}).box('palestone', 1.4, 11.8, 1.4, 4, 12.8, 4);
    m.box('copper', 5.4, 3.2, 1.7, 10.6, 3.9, 2.5).box('inkstone', 4, 11.4, 2.1, 6.4, 12.8, 3.4).box('inkstone', 9.6, 11.4, 2.1, 12, 12.8, 3.4);
  });
  m.column('copper', 8, 8, 2.6, 3.2, 4.2);
  m.in('gem', () => m.gem('gem', 8, 8, 4, 12.8, 7).box('gem', 4.4, 6.6, 4.4, 5.6, 9.4, 5.6, {rot: ['y', 45]}).box('gem', 10.4, 7, 10.4, 11.6, 10, 11.6, {rot: ['y', 45]}));
});
reservoir('resonant_vault', m => {
  m.box('palestone', 0, 0, 0, 16, 2.4, 16, {trim: [gold('top')]}).box('inkstone', 1, 2.4, 1, 15, 4, 15);
  m.around(() => {
    m.box('palestone', .4, 2.4, .4, 3.8, 9.6, 3.8, {trim: [gold('top'), gold('bottom')]});                 // heavy corner piers
    m.box('inkstone', .9, 9.6, .9, 3.3, 11, 3.3).box('gold', 1.4, 11, 1.4, 2.8, 11.7, 2.8);
    m.box('gold', 1.5, 10.6, 7.4, 2.7, 13.4, 8.6, {rot: ['z', -45, [2.1, 11, 8]]}).box('gold', .8, 4, 7.2, 2.2, 11.2, 8.8);   // ribs of the open dome
    m.box('inkstone', 4.2, 4, .8, 6.6, 6.2, 2.2, {decal: [{glyph: 'capture', mat: 'gold', size: 4, sides: ['north']}]}).box('inkstone', 9.4, 4, .8, 11.8, 6.2, 2.2, {decal: [{glyph: 'capture', mat: 'gold', size: 4, sides: ['north']}]});
  });
  m.ring('gold', 8, 12.9, 8, 'y', 4.9, 1.1, 1.2).ring('gold', 8, 14.4, 8, 'y', 2.4, .9, 1);
  m.in('gem', () => m.gem('gem', 8, 8, 4, 16, 6, {sitting: true}).gem('gem', 5.6, 6, 4, 10.6, 3, {tilt: ['z', 22.5]}).gem('gem', 10.4, 10, 4, 10, 3, {tilt: ['z', -22.5]}).gem('gem', 6.4, 10.6, 4, 9.4, 2.6, {tilt: ['x', 22.5]}));
});
// --- Relay: a rune disc hung in a stone ring --------------------------------------------------------------
{
  const m = new Model('automation_relay', {kind: 'block'});
  m.in('frame', () => {
    m.box('inkstone', 0, 0, 0, 16, 2, 16).box('basalt', 2, 2, 2, 14, 3.2, 14, {trim: [{at: 'top', size: 1, mat: 'copper'}]});
    m.around(() => m.box('palestone', .6, 2, .6, 3, 3.8, 3).box('gem', 1.2, 3.8, 1.2, 2.4, 5.4, 2.4, {rot: ['y', 45]}));
    m.ring('inkstone', 8, 9.2, 8, 'z', 6.7, 1.7, 3.2, {trim: [{at: 'top', size: 1, mat: 'copper'}]});
    for (const x of [2.6, 11.4]) m.box('palestone', x, 2.6, 5.6, x + 2, 6, 10.4);
    m.box('copper', 7.2, 13.6, 7.2, 8.8, 14.6, 8.8).box('copper', 7.2, 3.6, 7.2, 8.8, 4.8, 8.8);
  });
  m.in('rune', () => {
    m.column('gold', 8, 8, .5, 4.8, 13.6);
    const plate = {decal: [{glyph: 'signal', mat: 'gold', size: 11, y: 1.5, sides: ['north', 'south']}]};
    m.box('inkstone', 4.7, 7.8, 7.3, 11.3, 10.6, 8.7).box('inkstone', 6.6, 5.9, 7.3, 9.4, 12.5, 8.7);
    m.box('inkstone', 5.2, 6.4, 7.1, 10.8, 12, 8.9, plate);
    for (const [x, y] of [[8, 13], [8, 5.4], [4.2, 9.2], [11.8, 9.2]]) m.box('gem', x - .7, y - .7, 7.3, x + .7, y + .7, 8.7, {rot: ['z', 45]});
  });
  m.textures().write().write(m.id + '_frame', ['frame']).write(m.id + '_rune', ['rune']);
  state(m.id, [{apply: ref(m.id + '_frame')}, {apply: ref(m.id + '_rune')}]); item(m.id);
}
// --- Spell props that carry their own art -----------------------------------------------------------------
{
  const m = new Model('mage_light', {kind: 'block'});
  m.gem('starlight', 8, 8, 4.4, 11.6, 3.6).ring('gold', 8, 8, 8, 'y', 5, .8, .8);
  m.around(() => m.box('starlight', 7.4, 7.2, 1.6, 8.6, 8.8, 2.8, {rot: ['y', 45]}).box('gold', 7.7, 7.7, 2.6, 8.3, 8.3, 4));
  m.textures().write(); save('blockstates/mage_light.json', json({variants: {'': ref(m.id)}}));
}
{
  const m = new Model('oracle_signal', {kind: 'block'});
  m.box('basalt', 1, 1, 1, 15, 15, 15);
  const eye = {decal: [{glyph: 'eye', mat: 'ember', size: 20}]};
  m.around(() => {
    m.box('inkstone', 0, 0, 0, 2.6, 16, 2.6, {trim: [{at: 'top', size: 1, inset: 5, mat: 'copper'}, {at: 'bottom', size: 1, inset: 5, mat: 'copper'}]});
    m.box('inkstone', 2.6, 13.4, 0, 13.4, 16, 2.6).box('inkstone', 2.6, 0, 0, 13.4, 2.6, 2.6);
    m.box('basalt', 2.6, 2.6, .8, 13.4, 13.4, 1.4, eye).box('ember', 7, 7, .2, 9, 9, .9, {rot: ['z', 45]});
  });
  for (const [a, b, c, d] of [[14.6, 15.2, 15.1, 15.8], [.8, 1.4, .2, .9]]) m.box('basalt', 2.6, a, 2.6, 13.4, b, 13.4, eye).box('ember', 7, c, 7, 9, d, 9, {rot: ['y', 45]});
  m.textures().write(); save('blockstates/oracle_signal.json', json({variants: {'': ref(m.id)}}));
}
module.exports = {BLOCK};
