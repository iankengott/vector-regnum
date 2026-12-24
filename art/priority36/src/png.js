'use strict';
const zlib = require('node:zlib');
const u32 = n => { const b = Buffer.alloc(4); b.writeUInt32BE(n >>> 0); return b; };
function chunk(name, data) {
  const body = Buffer.concat([Buffer.from(name, 'ascii'), data]);
  return Buffer.concat([u32(data.length), body, u32(zlib.crc32(body))]);
}
class Canvas {
  constructor(w, h) { this.w = w; this.h = h; this.d = new Uint8Array(w * h * 4); }
  set(x, y, [r, g, b, a = 255]) { if (x < 0 || y < 0 || x >= this.w || y >= this.h) return; const i = (y * this.w + x) * 4; this.d[i] = r; this.d[i+1] = g; this.d[i+2] = b; this.d[i+3] = a; }
  get(x, y) { const i = (y * this.w + x) * 4; return this.d.subarray(i, i + 4); }
  blit(src, x, y) { for (let j = 0; j < src.h; j++) for (let i = 0; i < src.w; i++) { const p = src.get(i, j); if (p[3]) this.set(x + i, y + j, p); } }
  png() {
    const raw = Buffer.alloc((this.w * 4 + 1) * this.h);
    for (let y = 0; y < this.h; y++) Buffer.from(this.d.buffer, y * this.w * 4, this.w * 4).copy(raw, y * (this.w * 4 + 1) + 1);
    return Buffer.concat([Buffer.from('89504e470d0a1a0a', 'hex'),
      chunk('IHDR', Buffer.concat([u32(this.w), u32(this.h), Buffer.from([8, 6, 0, 0, 0])])),
      chunk('IDAT', zlib.deflateSync(raw, {level: 9})), chunk('IEND', Buffer.alloc(0))]);
  }
}
// Reads the unfiltered RGBA files this kit writes, so previews and checks use the shipped bytes.
function decode(buf) {
  let o = 8, w, h; const parts = [];
  while (o < buf.length) {
    const n = buf.readUInt32BE(o), kind = buf.toString('ascii', o + 4, o + 8), data = buf.subarray(o + 8, o + 8 + n);
    if (zlib.crc32(buf.subarray(o + 4, o + 8 + n)) !== buf.readUInt32BE(o + 8 + n)) throw new Error('bad PNG checksum');
    if (kind === 'IHDR') { w = data.readUInt32BE(0); h = data.readUInt32BE(4); if (data[8] !== 8 || data[9] !== 6) throw new Error('expected 8-bit RGBA'); }
    if (kind === 'IDAT') parts.push(data);
    o += n + 12;
  }
  const raw = zlib.inflateSync(Buffer.concat(parts)), c = new Canvas(w, h);
  for (let y = 0; y < h; y++) {
    if (raw[y * (w * 4 + 1)] !== 0) throw new Error('unexpected PNG filter');
    raw.copy(c.d, y * w * 4, y * (w * 4 + 1) + 1, (y + 1) * (w * 4 + 1));
  }
  return c;
}
module.exports = {Canvas, decode};
