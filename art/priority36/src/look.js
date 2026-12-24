// node look.js out.png columns model[@yaw,pitch] ...   quick contact sheet of baked models
const r = require('./render'), fs = require('node:fs');
const [out, cols, ...names] = process.argv.slice(2);
const cells = names.map(n => { const [m, a] = n.split('@'), [yaw, pitch] = (a || '215,28').split(',').map(Number);
  return r.draw(r.move(r.quads(m, [150, 190, 220]), r.T(-.5, -.5, -.5)), {w: 300, h: 300, units: 175, view: r.chain(r.R('x', pitch), r.R('y', yaw))}); });
fs.writeFileSync(out, r.grid(cells, +cols).png());
