'use strict';
// Native art utilities; no npm packages, randomness, interpolation, or hidden file I/O.
const fs = require('node:fs');
const path = require('node:path');
const zlib = require('node:zlib');

const BANK = Object.freeze({
  soot: '181823', basalt: '292733', middleStone: '343240', edgeStone: '403d4a', polish: '55515f',
  darkCopper: '633c34', copper: '985638', brightCopper: 'cb8555', brass: 'eab679',
  darkPaper: '8f734f', paper: 'd4bb89', paperEdge: 'eed8aa',
  amethystShadow: '45355f', amethyst: '6c5399', amethystEdge: 'ab91d2',
});
const SIZE = 16;
const FACES = ['down', 'up', 'north', 'south', 'west', 'east'];
const SAFE = /^[a-z0-9_]+$/;

function u32(number) {
  const bytes = Buffer.alloc(4);
  bytes.writeUInt32BE(number >>> 0);
  return bytes;
}

function chunk(name, data) {
  const body = Buffer.concat([Buffer.from(name, 'ascii'), data]);
  let crc = 0xffffffff;
  for (const byte of body) {
    crc ^= byte;
    for (let bit = 0; bit < 8; ++bit) crc = (crc >>> 1) ^ ((crc & 1) ? 0xedb88320 : 0);
  }
  return Buffer.concat([u32(data.length), body, u32(crc ^ 0xffffffff)]);
}

function rgba(value) {
  const str = BANK[value] || value;
  if (!/^(?:[0-9a-f]{6}|[0-9a-f]{8})$/i.test(str)) throw new Error(`invalid art color: ${value}`);
  return Buffer.from(str.length === 6 ? str + 'ff' : str, 'hex');
}

class Tile {
  constructor(base, size = SIZE) {
    rgba(base);
    this.size = size;
    this.pixels = Array(size * size).fill(base);
  }

  put(x, y, color) {
    if (![x,y].every(i => Number.isInteger(i) && i >= 0 && i < this.size))
      throw new Error(`art pixel (${x},${y}) falls outside the tile`);
    this.pixels[y * this.size + x] = color;
    return this;
  }

  rect(x, y, width, height, color) {
    if (!(Number.isInteger(width) && Number.isInteger(height) && width > 0 && height > 0))
      throw new Error('art rectangle must have positive integer size');
    for (let j = 0; j < height; ++j) for (let i = 0; i < width; ++i) this.put(x + i, y + j, color);
    return this;
  }

  rows(x, y, glyphs, symbols) {
    glyphs.forEach((line, j) => Array.from(line).forEach((symbol, i) => {
      if (symbol === ' ') return; // untouched texel, not transparent
      if (!Object.hasOwn(symbols, symbol)) throw new Error(`undefined art symbol: "${symbol}"`);
      this.put(x + i, y + j, symbols[symbol]);
    }));
    return this;
  }

  png() {
    const {size} = this;
    const rowBytes = 1 + size * 4;
    const samples = Buffer.alloc(rowBytes * size);
    this.pixels.forEach((color,index) =>
      rgba(color).copy(samples, (index % size) * 4 + 1 + Math.floor(index / size) * rowBytes));
    return Buffer.concat([
      Buffer.from('89504e470d0a1a0a', 'hex'),
      chunk('IHDR', Buffer.concat([u32(size), u32(size), Buffer.from([8, 6, 0, 0, 0])])),
      chunk('IDAT', zlib.deflateSync(samples)),
      chunk('IEND', Buffer.alloc(0)),
    ]);
  }
}

function face(texture, uv, options = {}) {
  const spec = {texture: '#' + texture, ...options};
  if (uv) spec.uv = uv;
  return spec;
}

// A supplied face map can omit interior faces. Only mark cullface on
// actual boundary planes; inset ornament must still render beside a neighbour.
function solid(from, to, surface, options = {}) {
  const faces = typeof surface === 'string'
    ? Object.fromEntries(FACES.map(side => [side, face(surface)]))
    : surface;
  return {from, to, ...options, faces};
}

function pose(rotation, translation, size) {
  const scale = Array.isArray(size) ? size : [size, size, size];
  return {rotation, translation, scale};
}

// All generators can instead target a clean temporary repo root and compare bytes.
function writer() {
  const root = path.resolve(process.env.VECTOR_REGNUM_ART_OUTPUT || path.join(__dirname, '../..'),
    'src/main/resources/assets/vector_regnum');
  function file(folder, kind, id, suffix, bytes) {
    if (!['block','item','entity'].includes(kind) || !SAFE.test(id)) throw new Error(`invalid art destination ${kind}/${id}`);
    const target = path.join(root, folder, kind, id + suffix);
    fs.mkdirSync(path.dirname(target), {recursive:true});
    fs.writeFileSync(target, bytes);
  }
  return {
    tile(kind, id, atlas) {
      if (!(atlas instanceof Tile)) throw new Error('tile output requires a Tile');
      file('textures', kind, id, '.png', atlas.png());
      return `vector_regnum:${kind}/${id}`;
    },
    model(kind, id, model) {
      // Keep small UV/position vectors compact while retaining line-based review.
      const body = JSON.stringify(model, null, 2).replace(
        /\[\n\s*(-?\d+(?:\.\d+)?(?:,\s*-?\d+(?:\.\d+)?)*)\s*\n\s*\]/g,
        (_match, terms) => '[' + terms.replace(/,\s*/g, ', ') + ']');
      file('models', kind, id, '.json', body + '\n');
    },
  };
}

module.exports = {BANK, Tile, face, solid, pose, writer};
