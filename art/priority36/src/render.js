'use strict';
// Software preview renderer. It reads the written JSON and PNG files, so a picture shows what ships.
const fs = require('node:fs'), path = require('node:path');
const {Canvas, decode} = require('./png'), {OUT} = require('./kit');
const I = [1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,0,1];
const mul = (a, b) => { const o = Array(16).fill(0); for (let r = 0; r < 4; r++) for (let c = 0; c < 4; c++) for (let k = 0; k < 4; k++) o[r*4+c] += a[r*4+k] * b[k*4+c]; return o; };
const T = (x, y, z) => [1,0,0,x, 0,1,0,y, 0,0,1,z, 0,0,0,1], S = (x, y = x, z = x) => [x,0,0,0, 0,y,0,0, 0,0,z,0, 0,0,0,1];
function R(axis, deg) { const t = deg * Math.PI / 180, c = Math.cos(t), s = Math.sin(t); return axis === 'x' ? [1,0,0,0, 0,c,-s,0, 0,s,c,0, 0,0,0,1] : axis === 'y' ? [c,0,s,0, 0,1,0,0, -s,0,c,0, 0,0,0,1] : [c,-s,0,0, s,c,0,0, 0,0,1,0, 0,0,0,1]; }
const chain = (...m) => m.reduce(mul, I);
const at = (m, [x, y, z]) => [m[0]*x+m[1]*y+m[2]*z+m[3], m[4]*x+m[5]*y+m[6]*z+m[7], m[8]*x+m[9]*y+m[10]*z+m[11]];
const images = new Map();
function image(id) { const name = id.replace('vector_regnum:', ''); if (!images.has(name)) images.set(name, decode(fs.readFileSync(path.join(OUT, 'textures', name + '.png')))); return images.get(name); }
function resolve(name) {
  const m = JSON.parse(fs.readFileSync(path.join(OUT, 'models', name + '.json')));
  if (!m.parent || !m.parent.startsWith('vector_regnum:')) return m;
  const p = resolve(m.parent.slice(14)); return {...p, ...m, textures: {...p.textures, ...m.textures}, display: {...p.display, ...m.display}, elements: m.elements || p.elements};
}
const CORNERS = { // top-left, bottom-left, bottom-right, top-right as seen from outside
  up: [[0,1,0],[0,1,1],[1,1,1],[1,1,0]], down: [[0,0,1],[0,0,0],[1,0,0],[1,0,1]], north: [[1,1,0],[1,0,0],[0,0,0],[0,1,0]],
  south: [[0,1,1],[0,0,1],[1,0,1],[1,1,1]], west: [[0,1,0],[0,0,0],[0,0,1],[0,1,1]], east: [[1,1,1],[1,0,1],[1,0,0],[1,1,0]],
};
/** Quads of a baked model in block units, before any display transform. */
function quads(name, tint) {
  const m = resolve(name), out = [];
  for (const e of m.elements) for (const [side, f] of Object.entries(e.faces)) {
    const r = e.rotation, turn = r && chain(T(...r.origin), R(r.axis, r.angle), T(...r.origin.map(v => -v)));
    const v = CORNERS[side].map(c => { const p = c.map((k, i) => k ? e.to[i] : e.from[i]); return at(turn || I, p).map(n => n / 16); });
    let ref = f.texture; while (ref.startsWith('#')) ref = m.textures[ref.slice(1)];
    const img = image(ref), [u0, v0, u1, v1] = f.uv;
    out.push({v, uv: [[u0,v0],[u0,v1],[u1,v1],[u1,v0]].map(([a, b]) => [a / 16 * img.w, b / 16 * img.h]), img, tint: f.tintindex === undefined ? null : tint});
  }
  return out;
}
const move = (list, m) => list.map(q => ({...q, v: q.v.map(p => at(m, p))}));
/** The game's own display transform: translate, rotate X then Y then Z, scale, centre. */
function display(name, context, left) {
  const d = (resolve(name).display || {})[context]; if (!d) return T(-.5, -.5, -.5);
  const s = left ? -1 : 1, [a, b, c] = d.rotation, [x, y, z] = d.translation.map(v => v / 16);
  return chain(T(s * x, y, z), R('x', a), R('y', s * b), R('z', s * c), S(...d.scale), T(-.5, -.5, -.5));
}
const sub = (a, b) => a.map((v, i) => v - b[i]), dot = (a, b) => a[0]*b[0]+a[1]*b[1]+a[2]*b[2], cross = (a, b) => [a[1]*b[2]-a[2]*b[1], a[2]*b[0]-a[0]*b[2], a[0]*b[1]-a[1]*b[0]];
const unit = a => { const n = Math.hypot(...a) || 1; return a.map(v => v / n); };
const L1 = unit([.35, 1, .75]), L2 = unit([-.55, .6, .6]);
/** view maps the scene so +z faces the camera; units is how many pixels one block fills. */
function draw(list, {w = 256, h = 256, view = I, units = 200, bg = [36, 34, 44], cx = 0, cy = 0, ss = 2, fov = 0} = {}) {
  const W = w * ss, H = h * ss, U = units * ss, zb = new Float32Array(W * H).fill(-1e9), buf = new Float32Array(W * H * 3);
  for (let y = 0; y < H; y++) for (let x = 0; x < W; x++) { const g = 1.25 - .55 * y / H - .25 * Math.abs(x / W - .5); for (let k = 0; k < 3; k++) buf[(y * W + x) * 3 + k] = bg[k] * g; }
  for (const q of list) {
    const p = q.v.map(v => at(view, v)), n = unit(cross(sub(p[1], p[0]), sub(p[2], p[0])));
    if (!fov && n[2] <= 1e-4 && !q.both) continue;
    const lit = Math.min(1, .46 + .5 * Math.max(0, dot(n, L1)) + .26 * Math.max(0, dot(n, L2)));
    const s = p.map(v => { const k = fov ? 1 / Math.max(.05, -v[2] * fov) : 1; return [W / 2 + (v[0] * k - cx) * U, H / 2 - (v[1] * k - cy) * U, fov ? k : v[2], fov ? k : 1]; });
    for (const [a, b, c] of [[0, 1, 2], [0, 2, 3]]) {
      const [A, B, C] = [s[a], s[b], s[c]], area = (B[0]-A[0])*(C[1]-A[1]) - (B[1]-A[1])*(C[0]-A[0]); if (Math.abs(area) < 1e-9) continue;
      const x0 = Math.max(0, Math.floor(Math.min(A[0], B[0], C[0]))), x1 = Math.min(W - 1, Math.ceil(Math.max(A[0], B[0], C[0])));
      const y0 = Math.max(0, Math.floor(Math.min(A[1], B[1], C[1]))), y1 = Math.min(H - 1, Math.ceil(Math.max(A[1], B[1], C[1])));
      for (let y = y0; y <= y1; y++) for (let x = x0; x <= x1; x++) {
        const X = x + .5, Y = y + .5, e1 = ((C[0]-B[0])*(Y-B[1]) - (C[1]-B[1])*(X-B[0])) / area, e2 = ((A[0]-C[0])*(Y-C[1]) - (A[1]-C[1])*(X-C[0])) / area, e3 = 1 - e1 - e2;
        if (e1 < 0 || e2 < 0 || e3 < 0) continue;
        const z = e1*A[2] + e2*B[2] + e3*C[2], i = y * W + x; if (z <= zb[i]) continue;
        const k = e1*A[3] + e2*B[3] + e3*C[3], f = j => (e1*q.uv[a][j]*A[3] + e2*q.uv[b][j]*B[3] + e3*q.uv[c][j]*C[3]) / k;
        const t = q.img.get(Math.max(0, Math.min(q.img.w - 1, Math.floor(f(0)))), Math.max(0, Math.min(q.img.h - 1, Math.floor(f(1))))); if (t[3] < 26) continue;
        zb[i] = z; for (let j = 0; j < 3; j++) buf[i*3+j] = t[j] * lit * (q.tint ? q.tint[j] / 255 : 1);
      }
    }
  }
  const c = new Canvas(w, h);
  for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) { const o = [0, 0, 0]; for (let j = 0; j < ss; j++) for (let i = 0; i < ss; i++) for (let k = 0; k < 3; k++) o[k] += buf[((y*ss+j)*W + x*ss+i)*3+k]; c.set(x, y, o.map(v => Math.min(255, v / ss / ss))); }
  return c;
}
function grid(cells, columns) { const w = cells[0].w, h = cells[0].h, c = new Canvas(w * columns, h * Math.ceil(cells.length / columns)); cells.forEach((x, i) => c.blit(x, (i % columns) * w, Math.floor(i / columns) * h)); return c; }
module.exports = {OUT, I, T, S, R, chain, at, quads, move, display, draw, grid, resolve, image, CORNERS};
