'use strict';
// Draws every preview sheet from the generated files: node preview.js
const r = require('./render'), {figure, IDLE, CAST, WALK, SNEAK, GROUND} = require('./figure'), fs = require('node:fs'), path = require('node:path');
const DIR = path.resolve(process.env.PRIORITY36_PREVIEWS || path.join(__dirname, '../previews')); fs.mkdirSync(DIR, {recursive: true});
const out = (name, c) => fs.writeFileSync(path.join(DIR, name + '.png'), c.png());
const {T, S, R, chain} = r, ALLOY = [170, 205, 232], sets = ['starfall', 'rootbound', 'emberglass'];
const icon = id => r.draw(r.move(r.quads('item/' + id, ALLOY), r.display('item/' + id, 'gui')), {w: 160, h: 160, units: 144, bg: [70, 66, 78]});
const spin = (name, yaw = 215, pitch = 28, units = 190) => r.draw(r.move(r.quads(name, ALLOY), T(-.5, -.5, -.5)), {w: 320, h: 320, units, view: chain(R('x', pitch), R('y', yaw))});
const BLOCKS = ['engraved_spell_circle', 'carved_spell_tablet', 'mana_crystal_node', 'automation_relay', 'crystal_vial', 'runed_mana_cell', 'resonant_vault', 'raw_crystal_conduit', 'runed_conduit', 'resonant_conduit'];
const TOOLS = ['spell_book', 'sigil_tome', 'spell_scroll', 'mana_crystal_shard', 'recording_crystal', 'elemental_prism', 'mana_goggles', 'mana_meter', 'resonance_lens', 'thaumometer'];
const GEAR = ['starfall_staff', 'rootbound_staff', 'emberglass_staff', 'alloy_staff', 'smith_hammer', 'runecarver_hammer', 'goliath_maul'];
const WEAR = sets.flatMap(s => ['hat', 'robe', 'skirts', 'boots'].map(p => `${s}_${p}`));
out('inventory', r.grid([...BLOCKS, ...TOOLS, ...GEAR, ...WEAR].map(icon), 10));
out('blocks', r.grid([...BLOCKS, 'raw_crystal_conduit_closed', 'runed_conduit_closed', 'resonant_conduit_closed', 'mage_light', 'oracle_signal'].map(b => spin('block/' + b)), 5));
out('items', r.grid(TOOLS.map(i => i === 'mana_goggles' ? spin('item/' + i, 205, 15) : spin('item/' + i, -25, 15)), 5));
out('gear', r.grid([...GEAR.map(i => spin('item/' + i, -25, 10, 260)), ...sets.map(s => spin(`item/${s}_hat`, 205, 12, 230))], 5));

// Every state the block files choose between: growth across, affinity and charge down.
const pick = (id, props) => JSON.parse(fs.readFileSync(path.join(r.OUT, `blockstates/${id}.json`))).multipart.filter(p => !p.when || Object.entries(p.when).every(([k, v]) => v.split('|').includes(String(props[k])))).flatMap(p => r.quads(p.apply.model.split(':')[1]));
const placed = (id, props) => r.draw(r.move(pick(id, props), T(-.5, -.5, -.5)), {w: 240, h: 240, units: 140, view: chain(R('x', 28), R('y', 215))});
out('states', r.grid([
  ...[[0, 0], [1, 2], [2, 5], [3, 8]].map(([growth_stage, charge]) => placed('mana_crystal_node', {growth_stage, charge, affinity: 'arcane'})), ...['fire', 'ice', 'void'].map(affinity => placed('mana_crystal_node', {growth_stage: 3, charge: 8, affinity})),
  ...['water', 'fire', 'nature', 'lightning', 'space', 'dark', 'time'].map(affinity => placed('runed_mana_cell', {affinity})), ...['water', 'fire', 'nature', 'lightning', 'space', 'dark', 'time'].map(affinity => placed('crystal_vial', {affinity}))], 7));

const body = (o, yaw, extra = {}) => r.draw(figure(o), {w: 380, h: 520, units: 165, cy: 1.35, view: chain(R('x', 10), R('y', yaw)), ...extra});
out('wizards', r.grid(sets.flatMap(set => { const o = {set, hat: `item/${set}_hat`, held: `item/${set}_staff`}; return [body({...o, pose: IDLE}, 205), body({...o, pose: IDLE}, 20), body({...o, pose: WALK}, 125), body({...o, pose: CAST}, 235), body({...o, pose: CAST}, 180)]; }), 5));
// A 1.9 block wizard beside a 3.8 block Goliath, on one scale.
const pairUp = (set, tool, pose, x) => r.move(figure({set, hat: `item/${set}_hat`, held: 'item/' + tool, pose, scale: 2}), T(x, 0, 0));
const small = (set, tool, pose, x) => r.move(figure({set, hat: `item/${set}_hat`, held: 'item/' + tool, pose}), T(x, 0, 0));
out('goliath', r.draw([...small('starfall', 'smith_hammer', IDLE, 3.4), ...pairUp('emberglass', 'goliath_maul', IDLE, 1.2), ...pairUp('rootbound', 'rootbound_staff', CAST, -1.7), ...small('rootbound', 'alloy_staff', IDLE, -4.1)], {w: 1400, h: 860, units: 145, cy: 2.45, view: chain(R('x', 6), R('y', 180))}));
// The shape drawn in the hand, seen by its holder at 70 degrees.
const first = id => r.draw(r.move(r.quads('item/' + id, ALLOY), chain(T(.56, -.52, -.72), r.display('item/' + id, 'firstperson_righthand'))), {w: 427, h: 240, units: 120, fov: Math.tan(35 * Math.PI / 180), bg: [92, 108, 126]});
out('first_person', r.grid([...GEAR, 'spell_book', 'sigil_tome', 'spell_scroll', 'elemental_prism', 'mana_meter', 'resonance_lens', 'thaumometer', 'recording_crystal'].map(first), 5));
out('goggles_worn', r.grid([180, 215, 20].map(y => body({hat: 'item/mana_goggles', set: 'starfall', pose: IDLE, held: 'item/thaumometer'}, y)), 3));
// Walking from the side, one leg from inside the stride, then sneaking from the side, the front corner and mid-step.
const step = {...SNEAK, right_leg: [28, 0, 0], left_leg: [-28, 0, 0]}, LEFT = ['body', 'left_leg'];
const legs = (set, pose, yaw, bones) => r.draw([...figure({set, pose, bones}), ...GROUND], {w: 380, h: 340, units: 250, cy: .55, view: chain(R('x', 8), R('y', yaw))});
out('legs', r.grid(sets.flatMap(s => [legs(s, WALK, 90), legs(s, WALK, 270, LEFT), legs(s, WALK, 130), legs(s, SNEAK, 90), legs(s, SNEAK, 145), legs(s, step, 90)]), 6));
