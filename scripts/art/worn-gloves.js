'use strict';
// Swatches for the gloves on a hand, see WornGloves.java: leather, seam, stone, copper and cuff.
const {Tile, pose, out, clear, grain, box, views, shared, swatches, gem} = require('./casting-kit');
swatches('casting_gloves', [
  (x, y) => y === 7 || x === 7 ? '5f3b27' : grain(x, y, 7) === 0 ? '67412b' : grain(x, y, 7) === 3 ? '805338' : '744a30',
  (x, y) => y === 0 ? '6b4530' : grain(x, y, 5) === 0 ? '4a2d1f' : '573524',
  gem,
  (x, y) => y === 0 ? 'eab679' : y < 3 ? 'cb8555' : y > 6 ? '633c34' : grain(x, y, 6) === 0 ? 'b06a44' : '985638',
  (x, y) => y === 0 ? 'a87450' : y > 6 ? '6b4530' : grain(x, y, 6) === 0 ? '7f5236' : '8a5a3a',
]);
