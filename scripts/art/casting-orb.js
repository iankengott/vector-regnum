'use strict';
// The Casting Orb: a ball of cut glass around a crystal, in a copper cradle.
const {Tile, pose, out, clear, box, views, shared} = require('./casting-kit');
const MIDDLE = [8, 8.7, 8], R = 5.3, AXES = 'xyz';
/** The way a face looks, and where the u and v of its picture run, as seen from outside. */
const FACES = {
  east: [[1, 0, 0], [0, 0, -1], [0, -1, 0]], west: [[-1, 0, 0], [0, 0, 1], [0, -1, 0]], up: [[0, 1, 0], [1, 0, 0], [0, 0, 1]],
  down: [[0, -1, 0], [1, 0, 0], [0, 0, -1]], south: [[0, 0, 1], [1, 0, 0], [0, -1, 0]], north: [[0, 0, -1], [-1, 0, 0], [0, -1, 0]],
};
const dot = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
/** Turns a direction about an axis, as the model does. */
function turned(p, axis, angle) {
  const i = (axis + 1) % 3, j = (axis + 2) % 3, t = angle * Math.PI / 180, o = [...p];
  o[i] = p[i] * Math.cos(t) - p[j] * Math.sin(t); o[j] = p[i] * Math.sin(t) + p[j] * Math.cos(t);
  return o;
}
// ---- The glass: 6 straight facets and 12 slanted ones, all as far from the middle, so that every edge is shared.
const cuts = [];
for (const [side, ways] of Object.entries(FACES)) {
  const own = ways[0].findIndex(n => n);
  cuts.push({side, own, axis: 0, angle: 0, ways});
  for (let axis = 0; axis < 3; axis++) if (axis !== own) cuts.push({side, own, axis, angle: 45, ways: ways.map(p => turned(p, axis, 45))});
}
// The 8 corner facets would need a turn about two axes. The slanted panes run on over them to a low point instead, and only the rim is drawn.
const CORNERS = [-1, 1].flatMap(x => [-1, 1].flatMap(y => [-1, 1].map(z => [x, y, z].map(n => n * Math.sqrt(1 / 3)))));
const CORNER_REACH = R * (2 * Math.SQRT2 - 1) * Math.sqrt(1 / 3), DENSITY = 8, RIM = .2;
// Up and to the left of the icon, and the same from behind.
const LIGHTS = [[-.61, .707, .354], [.61, .707, -.354]];

/** The outline of a facet on its own plane: a wide square, less all that the other facets cut away. */
function outline({ways: [normal, u, v]}) {
  // How far a point of the plane lies inside another plane.
  const edge = (other, reach) => {
    const a = dot(other, u), b = dot(other, v), size = Math.hypot(a, b);
    return size < 1e-6 ? null : p => (reach - dot(other, normal) * R - p[0] * a - p[1] * b) / size;
  };
  const edges = cuts.map(cut => edge(cut.ways[0], R)).filter(Boolean), corners = CORNERS.map(way => edge(way, CORNER_REACH));
  let points = [[-9, -9], [9, -9], [9, 9], [-9, 9]];
  for (const inside of edges) points = points.flatMap((p, k) => {
    const q = points[(k + 1) % points.length], l = inside(p), m = inside(q), t = l / (l - m);
    return [...(l >= 0 ? [p] : []), ...(l >= 0 !== m >= 0 ? [[p[0] + t * (q[0] - p[0]), p[1] + t * (q[1] - p[1])]] : [])];
  });
  const least = list => p => Math.min(...list.map(inside => inside(p)));
  return {points, left: least(edges), corner: least(corners)};
}
/** Clear in the middle and bright along the cuts, more so towards the light. The facet that faces the light shines back. */
function paint(normal, p, point, left, corner) {
  const lit = Math.max(...LIGHTS.map(l => dot(point, l) / Math.hypot(...point))), facing = Math.max(...LIGHTS.map(l => dot(normal, l)));
  // The game drops anything below a tenth, so this is as thin as glass gets.
  if (corner < -RIM) return lit > .3 ? 'd4e6f21c' : '86a6be1c';
  if (Math.min(left, Math.abs(corner)) < RIM) return lit > .5 ? 'f2faffd0' : lit > -.1 ? 'cfe4f0a0' : '9fb9cc78';
  const streak = p[0] + p[1];
  if (facing > .9 && Math.min(left, corner) > .5 && streak > -1 && streak < 0) return 'ffffff90';
  return facing > .6 ? 'b4d0e440' : facing > -.1 ? '93b4cc34' : '6f8fae38';
}
const sheet = new Tile(clear, 256), glass = [];
let column = 0, row = 0, tall = 0;
for (const cut of cuts) {
  const {points, left, corner} = outline(cut), [normal, u, v] = cut.ways;
  const low = [0, 1].map(k => Math.min(...points.map(p => p[k]))), high = [0, 1].map(k => Math.max(...points.map(p => p[k])));
  const [w, h] = [0, 1].map(k => Math.ceil((high[k] - low[k]) * DENSITY));
  if (column + w > 256) { column = 0; row += tall; tall = 0; }
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) {
    const p = [low[0] + (x + .5) / w * (high[0] - low[0]), low[1] + (y + .5) / h * (high[1] - low[1])], rest = left(p);
    // Half a texel over the edge, so that slanted edges close.
    if (rest > -.5 / DENSITY) sheet.put(column + x, row + y, paint(normal, p, normal.map((n, k) => n * R + u[k] * p[0] + v[k] * p[1]), rest, corner(p)));
  }
  // The box lies unturned, and is then turned about the middle.
  const [ahead, across, down] = FACES[cut.side], middle = [...MIDDLE], half = [0, 0, 0];
  middle[cut.own] += ahead[cut.own] * (R - .03); half[cut.own] = .03;
  [across, down].forEach((way, k) => { half[way.findIndex(n => n)] = (high[k] - low[k]) / 2; });
  const pane = box(middle, half, {all: null, [cut.side]: 'glass'}, cut.angle && [AXES[cut.axis], cut.angle, MIDDLE]);
  pane.faces[cut.side].uv = [column, row, column + w, row + h].map(n => n / 16);
  glass.push(pane);
  column += w; tall = Math.max(tall, h);
}
const cradle = [
  box([8, 2.6, 8], [2.5, .75, 2.5], 'copper'), box([8, 2.6, 8], [2.5, .7, 2.5], 'copper', ['y', 45]), box([8, 1.45, 8], [3.1, .4, 3.1], 'copper'),
  box([8, 1.47, 8], [3.05, .36, 3.05], 'copper', ['y', 45]),
];
// Four straps up the slanted lower panes, each with a bent tip. They lie on the glass and do not cut it.
for (const [axis, i, sign] of [['z', 0, 1], ['z', 0, -1], ['x', 2, 1], ['x', 2, -1]]) {
  const half = [.55, .55, .55], at = [...MIDDLE];
  at[1] -= R + .26; half[1] = .24; half[i] = 2.5;
  cradle.push(box(at, half, 'copper', [axis, axis === 'z' ? sign * 45 : -sign * 45, MIDDLE]));
  const tip = [...MIDDLE], size = [.5, 1.1, .5];
  tip[i] += sign * (R + .25); tip[1] -= .7; size[i] = .22;
  cradle.push(box(tip, size, 'copper'));
}
const core = [
  box(MIDDLE, [1.15, 2.5, 1.15], 'stone', ['y', 45]), box(MIDDLE, [1.5, 1.7, 1.5], 'stone'),
  box([MIDDLE[0] + 1.5, MIDDLE[1] - .6, MIDDLE[2] + .5], [.5, 1.3, .5], 'stone', ['z', -22.5]), box([MIDDLE[0] - 1.4, MIDDLE[1] - .3, MIDDLE[2] - .6], [.55, 1.5, .55], 'stone', ['z', 22.5]),
];
out.model('item', 'casting_orb', {textures: {glass: out.tile('item', 'casting_orb_glass_foundry', sheet), ...shared, particle: '#stone'},
  // Without a render type the item is drawn like stained glass. NeoForge's translucent type would hide the back of an item frame.
  // What is inside comes first, so that the glass is laid over it.
  elements: [...core, ...cradle, ...glass], display: views(
    pose([22, 32, 0], [0, .6, 0], 1), pose([0, 0, 0], [0, 3, 0], .5), pose([0, 212, 0], [0, 0, -3], 1),
    pose([0, 20, 0], [-.8, 4.6, 0], .5), pose([75, 20, 0], [0, 3.6, 4], .5))});
