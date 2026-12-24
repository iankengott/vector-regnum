'use strict';
// node check.js   Static checks for the staged priority 36 art. Exits 1 on any problem.
const fs = require('node:fs'), path = require('node:path'), os = require('node:os'), {execFileSync} = require('node:child_process');
const {decode} = require('./png'), OUT = path.resolve(__dirname, '../resources/assets/vector_regnum'), bad = [], read = p => fs.readFileSync(path.join(OUT, p));
const walk = d => fs.readdirSync(d, {withFileTypes: true}).flatMap(e => e.isDirectory() ? walk(path.join(d, e.name)) : [path.join(d, e.name)]);
const files = walk(OUT).map(f => path.relative(OUT, f)), have = new Set(files), used = new Set();
const flat = name => { const m = JSON.parse(read(`models/${name}.json`)); if (!m.parent?.startsWith('vector_regnum:')) return m; const p = flat(m.parent.slice(14)); return {...p, ...m, textures: {...p.textures, ...m.textures}, display: {...p.display, ...m.display}, elements: m.elements || p.elements}; };
let elements = 0, models = 0; const sizes = new Map(), VIEWS = ['gui', 'ground', 'fixed', 'firstperson_righthand', 'firstperson_lefthand', 'thirdperson_righthand', 'thirdperson_lefthand'];
const {R, at} = require('./render'), AX = {down: [1, 'from'], up: [1, 'to'], north: [2, 'from'], south: [2, 'to'], west: [0, 'from'], east: [0, 'to']};

for (const f of files.filter(f => f.startsWith('models/'))) {
  const name = f.slice(7, -5), m = flat(name), fail = t => bad.push(`${name}: ${t}`); models++; elements += m.elements.length;
  if (m.elements.length > 64) fail(`${m.elements.length} cuboids, limit 64`);
  if (name.startsWith('item/')) for (const v of VIEWS) if (!m.display?.[v]) fail('no ' + v + ' pose');
  if (/_hat$|goggles$/.test(name) && !m.display.head) fail('no head pose');
  for (const t of Object.values(m.textures)) {
    const p = `textures/${t.replace('vector_regnum:', '')}.png`; used.add(p);
    if (!have.has(p)) { fail('missing ' + p); continue; }
    if (!sizes.has(p)) { const c = decode(read(p)); sizes.set(p, c); if ([c.w, c.h].some(n => n > 256 || n & n - 1)) fail(`${p} is ${c.w} by ${c.h}`); for (let i = 3; i < c.d.length; i += 4) if (name.startsWith('block/') && c.d[i] !== 255) { fail(p + ' is not opaque'); break; } }
  }
  const planes = [];
  m.elements.forEach((e, n) => {
    if (e.from.some((v, i) => !(v < e.to[i]))) fail(`cuboid ${n} is empty`);
    const r = e.rotation; if (r && (![22.5, 45, -22.5, -45].includes(r.angle) || !'xyz'.includes(r.axis))) fail(`cuboid ${n} turns by ${r.angle}`);
    for (let k = 0; k < 8; k++) { let v = [0, 1, 2].map(i => (k >> i & 1 ? e.to : e.from)[i]); if (r) v = at(R(r.axis, r.angle), v.map((x, i) => x - r.origin[i])).map((x, i) => x + r.origin[i]); if (v.some(x => x < -.002 || x > 16.002)) { fail(`cuboid ${n} leaves the block at ${v.map(x => x.toFixed(2))}`); break; } }
    for (const [side, face] of Object.entries(e.faces)) {
      if (face.uv.some(v => v < 0 || v > 16)) fail(`cuboid ${n} ${side} reads outside its texture`);
      const [i, end] = AX[side]; planes.push({n, i, side, d: e[end][i], key: r ? r.axis + r.angle + r.origin : '', e});
      if (face.cullface && Math.abs(e[end][i] - (end === 'to' ? 16 : 0)) > 1e-6) fail(`cuboid ${n} culls ${side} away from the edge`);
    }
  });
  for (let a = 0; a < planes.length; a++) for (let b = a + 1; b < planes.length; b++) { const p = planes[a], q = planes[b]; if (p.side === q.side && p.key === q.key && Math.abs(p.d - q.d) < .004 && [0, 1, 2].every(k => k === p.i || Math.min(p.e.to[k], q.e.to[k]) - Math.max(p.e.from[k], q.e.from[k]) > .03)) fail(`cuboids ${p.n} and ${q.n} flicker on ${p.side}`); }
}
// Every state the block classes can hold must select a crystal of its own affinity and nothing missing.
const AFF = ['water', 'fire', 'air', 'earth', 'lightning', 'time', 'space', 'light', 'dark', 'nature', 'ice', 'sound', 'void', 'arcane', 'frost'], range = n => Array.from({length: n}, (_, i) => String(i));
const vessel = {affinity: AFF}, SPACE = {mana_crystal_node: {affinity: AFF, charge: range(9), growth_stage: range(4), natural: ['true', 'false']}, crystal_vial: vessel, runed_mana_cell: vessel, resonant_vault: vessel};
let states = 0;
for (const f of files.filter(f => f.startsWith('blockstates/'))) {
  const id = f.slice(12, -5), s = JSON.parse(read(f)), refs = [...Object.values(s.variants || {}), ...(s.multipart || []).map(p => p.apply)];
  for (const r of refs) if (!have.has(`models/${r.model.slice(14)}.json`)) bad.push(`${id}: missing model ${r.model}`);
  if (s.variants) { const keys = Object.keys(s.variants).sort().join(); states += refs.length; if (keys !== (id.endsWith('conduit') ? 'powered=false,powered=true' : '')) bad.push(`${id}: unexpected variants ${keys}`); continue; }
  let combos = [{}]; for (const [k, vs] of Object.entries(SPACE[id] || {})) combos = combos.flatMap(c => vs.map(v => ({...c, [k]: v})));
  for (const p of s.multipart) for (const [k, v] of Object.entries(p.when || {})) for (const x of v.split('|')) if (!SPACE[id]?.[k]?.includes(x)) bad.push(`${id}: no such state ${k}=${x}`);
  for (const c of combos) {
    states++; const hit = s.multipart.filter(p => Object.entries(p.when || {}).every(([k, v]) => v.split('|').includes(c[k]))).map(p => p.apply.model);
    const want = id === 'mana_crystal_node' ? 10 : c.affinity ? 2 : s.multipart.length;
    if (hit.length !== want || (c.affinity && !hit.some(h => h.endsWith('_' + c.affinity)))) bad.push(`${id} ${JSON.stringify(c)} draws ${hit.length} parts, expected ${want}`);
    if (id === 'mana_crystal_node' && hit.filter(h => h.includes('_charge')).length !== +c.charge) bad.push(`${id}: charge ${c.charge} is miscounted`);
  }
}
// Conduits still hide their neighbours' faces, so no line of sight may pass from one side of the block to another.
for (const id of ['raw_crystal_conduit', 'runed_conduit', 'resonant_conduit', 'raw_crystal_conduit_closed', 'runed_conduit_closed', 'resonant_conduit_closed', 'oracle_signal']) {
  const N = 48, solid = new Uint8Array(N ** 3), ix = (x, y, z) => (x * N + y) * N + z;
  for (const e of flat('block/' + id).elements) if (!e.rotation) for (let x = 0; x < N; x++) for (let y = 0; y < N; y++) for (let z = 0; z < N; z++) if ([x, y, z].every((v, i) => (v + .5) * 16 / N > e.from[i] && (v + .5) * 16 / N < e.to[i])) solid[ix(x, y, z)] = 1;
  const seen = new Uint8Array(N ** 3); let leak = false;
  for (let s = 0; s < N ** 3; s++) { if (solid[s] || seen[s]) continue; const todo = [s], sides = new Set(); seen[s] = 1;
    while (todo.length) { const c = todo.pop(), p = [Math.floor(c / N / N), Math.floor(c / N) % N, c % N]; for (let i = 0; i < 3; i++) for (const d of [-1, 1]) { const q = [...p]; q[i] += d; if (q[i] < 0 || q[i] >= N) { sides.add(i * 2 + (d > 0)); continue; } const k = ix(...q); if (!solid[k] && !seen[k]) { seen[k] = 1; todo.push(k); } } }
    if (sides.size > 1) leak = true; }
  if (leak) bad.push(`${id}: a gap joins two sides of the block`);
}
// Robes: patches stay inside the sheet and off each other, and limbs keep the hand free.
const {SETS, SHEETS} = require('./armor'); let cubes = 0;
for (const [set, o] of Object.entries(SETS)) {
  for (const layer of [1, 2]) used.add(`textures/models/armor/${set}_layer_${layer}.png`);
  for (const [slot, piece] of Object.entries(o)) for (const c of piece.cubes) { cubes++; const s = SHEETS[set][slot], p = c.patch; if (p.u + p.w > s.W || p.v + p.h > s.H) bad.push(`${set} ${slot}: patch leaves the sheet`); if (c.bone.endsWith('arm') && c.at[1] + c.size[1] + c.grow > 11 ) bad.push(`${set}: sleeve covers the hand`); }
  for (const [slots, s] of [[['chest', 'feet'], SHEETS[set].chest], [['legs'], SHEETS[set].legs]]) { const ps = [...new Set(slots.flatMap(k => o[k].cubes.map(c => c.patch)))]; ps.forEach((a, i) => ps.slice(0, i).forEach(b => { if (a.u < b.u + b.w && b.u < a.u + a.w && a.v < b.v + b.h && b.v < a.v + a.h) bad.push(`${set}: patches overlap`); })); void s; }
}
// In a full outfit no stride or view may show the wearer's legs, which are painted magenta here.
{ const r = require('./render'), {figure, SNEAK} = require('./figure');
  for (const set of Object.keys(SETS)) for (const lean of [{}, SNEAK]) for (const swing of [0, 20, 45, 70]) for (const yaw of [0, 45, 90, 135, 180, 225, 270, 315]) {
    const list = figure({set, legColour: [255, 0, 255], pose: {...lean, right_leg: [swing, 0, 0], left_leg: [-swing, 0, 0]}});
    const c = r.draw(list, {w: 130, h: 160, units: 70, cy: .9, ss: 1, bg: [0, 0, 0], view: r.chain(r.R('x', 8), r.R('y', yaw))}); let n = 0;
    for (let i = 0; i < c.d.length; i += 4) if (c.d[i] > 40 && c.d[i + 1] === 0 && c.d[i + 2] === c.d[i]) n++;
    if (n) bad.push(`${set}: ${n} px of leg show at swing ${swing}, yaw ${yaw}${lean === SNEAK ? ', sneaking' : ''}`);
  } }
for (const f of files.filter(f => f.endsWith('.png'))) if (!used.has(f)) bad.push('unused texture ' + f);
// The generators must reproduce the staged tree byte for byte.
const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'priority36-'));
for (const g of ['blocks', 'items', 'armor']) execFileSync(process.execPath, [path.join(__dirname, g + '.js')], {env: {...process.env, PRIORITY36_OUT: tmp}});
const again = walk(tmp).map(f => path.relative(tmp, f)); if (again.sort().join() !== [...files].sort().join()) bad.push('staged files differ from what the generators write');
else for (const f of files) if (!read(f).equals(fs.readFileSync(path.join(tmp, f)))) bad.push('stale file ' + f);
fs.rmSync(tmp, {recursive: true});
if (bad.length) { console.error([...new Set(bad)].slice(0, 60).join('\n') + `\n${bad.length} problems`); process.exit(1); }
console.log(`PRIORITY36_ART_OK: ${models} models with ${elements} cuboids, ${files.filter(f => f.endsWith('.png')).length} textures, ${states} block states, ${cubes} robe cuboids; rebuild is identical.`);
