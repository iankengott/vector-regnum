#!/usr/bin/env node

/*
 * Reproducible 16x16 Vector-Regnum art source.
 *
 * This intentionally uses only Node's standard library. It is a compact
 * pixel-art source file rather than a dependency on an external texture pack,
 * so a clean checkout can recreate every PNG byte-for-byte.
 */

const fs = require("node:fs");
const path = require("node:path");
const zlib = require("node:zlib");

const ROOT = path.resolve(__dirname, "..");
const OUTPUT_ROOT = process.env.VECTOR_REGNUM_ART_OUTPUT
  ? path.resolve(process.env.VECTOR_REGNUM_ART_OUTPUT)
  : ROOT;
const BLOCK_DIR = path.join(OUTPUT_ROOT, "src/main/resources/assets/vector_regnum/textures/block");
const ITEM_DIR = path.join(OUTPUT_ROOT, "src/main/resources/assets/vector_regnum/textures/item");
const SIZE = 16;

const COLORS = Object.freeze({
  transparent: [0, 0, 0, 0],
  ink0: [7, 10, 22, 255],
  ink1: [12, 18, 37, 255],
  ink2: [22, 31, 57, 255],
  ink3: [38, 50, 79, 255],
  copper0: [74, 37, 34, 255],
  copper1: [142, 67, 49, 255],
  copper2: [205, 119, 63, 255],
  copper3: [245, 191, 112, 255],
  amethyst0: [31, 20, 62, 255],
  amethyst1: [67, 43, 117, 255],
  amethyst2: [126, 77, 181, 255],
  amethyst3: [224, 172, 255, 255],
  cyan0: [19, 77, 89, 255],
  cyan1: [49, 164, 167, 255],
  cyan2: [137, 242, 221, 255],
  ember0: [102, 33, 31, 255],
  ember1: [204, 67, 39, 255],
  ember2: [255, 177, 74, 255],
  paper0: [171, 113, 67, 255],
  paper1: [232, 184, 111, 255],
  paper2: [255, 224, 161, 255],
});

function pixels(fill = COLORS.transparent) {
  const data = new Uint8Array(SIZE * SIZE * 4);
  for (let i = 0; i < SIZE * SIZE; i++) data.set(fill, i * 4);
  return data;
}

function set(data, x, y, color) {
  if (x < 0 || y < 0 || x >= SIZE || y >= SIZE) return;
  data.set(color, (y * SIZE + x) * 4);
}

function rect(data, x0, y0, x1, y1, color) {
  for (let y = y0; y <= y1; y++) {
    for (let x = x0; x <= x1; x++) set(data, x, y, color);
  }
}

function frame(data, x0, y0, x1, y1, color) {
  for (let x = x0; x <= x1; x++) {
    set(data, x, y0, color);
    set(data, x, y1, color);
  }
  for (let y = y0; y <= y1; y++) {
    set(data, x0, y, color);
    set(data, x1, y, color);
  }
}

function line(data, x0, y0, x1, y1, color) {
  let dx = Math.abs(x1 - x0);
  let sx = x0 < x1 ? 1 : -1;
  let dy = -Math.abs(y1 - y0);
  let sy = y0 < y1 ? 1 : -1;
  let err = dx + dy;
  while (true) {
    set(data, x0, y0, color);
    if (x0 === x1 && y0 === y1) return;
    const e2 = 2 * err;
    if (e2 >= dy) { err += dy; x0 += sx; }
    if (e2 <= dx) { err += dx; y0 += sy; }
  }
}

function diamond(data, cx, cy, radius, color) {
  for (let y = -radius; y <= radius; y++) {
    const half = radius - Math.abs(y);
    for (let x = -half; x <= half; x++) set(data, cx + x, cy + y, color);
  }
}

function diamondFrame(data, cx, cy, radius, color) {
  for (let d = 0; d <= radius; d++) {
    set(data, cx - d, cy - (radius - d), color);
    set(data, cx + d, cy - (radius - d), color);
    set(data, cx - d, cy + (radius - d), color);
    set(data, cx + d, cy + (radius - d), color);
  }
}

function circleFrame(data, cx, cy, radius, color) {
  const r2 = radius * radius;
  const inner = Math.max(0, radius - 1) ** 2;
  for (let y = -radius; y <= radius; y++) {
    for (let x = -radius; x <= radius; x++) {
      const d = x * x + y * y;
      if (d <= r2 && d >= inner) set(data, cx + x, cy + y, color);
    }
  }
}

function flecks(data, color, offset = 0) {
  for (let y = 1; y < 15; y += 4) {
    for (let x = 1; x < 15; x += 5) {
      if ((x + y + offset) % 3 !== 0) set(data, x, y, color);
    }
  }
}

function inkBase() {
  const data = pixels(COLORS.ink0);
  rect(data, 1, 1, 14, 14, COLORS.ink1);
  flecks(data, COLORS.ink2, 1);
  frame(data, 0, 0, 15, 15, COLORS.ink3);
  return data;
}

function copperBase() {
  const data = pixels(COLORS.copper0);
  rect(data, 1, 1, 14, 14, COLORS.copper1);
  for (let y = 2; y < 14; y += 3) line(data, 1, y, 14, y + 2, COLORS.copper0);
  frame(data, 0, 0, 15, 15, COLORS.copper2);
  set(data, 1, 1, COLORS.copper3);
  set(data, 14, 1, COLORS.copper3);
  return data;
}

function amethystBase() {
  const data = pixels(COLORS.amethyst0);
  rect(data, 1, 1, 14, 14, COLORS.amethyst1);
  for (let i = -8; i < 18; i += 4) line(data, i, 1, i + 13, 14, COLORS.amethyst0);
  for (let i = -4; i < 22; i += 6) line(data, i, 14, i + 13, 1, COLORS.amethyst2);
  frame(data, 0, 0, 15, 15, COLORS.amethyst2);
  return data;
}

function circleTile() {
  const data = inkBase();
  circleFrame(data, 7, 7, 6, COLORS.copper2);
  circleFrame(data, 7, 7, 4, COLORS.amethyst2);
  diamond(data, 7, 7, 1, COLORS.copper3);
  diamondFrame(data, 7, 1, 1, COLORS.copper1);
  diamondFrame(data, 14, 7, 1, COLORS.copper1);
  diamondFrame(data, 7, 14, 1, COLORS.copper1);
  diamondFrame(data, 1, 7, 1, COLORS.copper1);
  line(data, 3, 3, 5, 5, COLORS.cyan1);
  line(data, 9, 9, 11, 11, COLORS.cyan1);
  return data;
}

const ART = {
  inkstone: () => inkBase(),
  copper_etched: () => copperBase(),
  amethyst_lattice: () => amethystBase(),
  amethyst_core: () => {
    const data = amethystBase();
    diamondFrame(data, 7, 7, 5, COLORS.amethyst3);
    diamond(data, 7, 7, 2, COLORS.cyan1);
    set(data, 7, 7, COLORS.cyan2);
    return data;
  },
  crystal_faceted: () => {
    const data = pixels(COLORS.ink1);
    frame(data, 0, 0, 15, 15, COLORS.cyan0);
    diamond(data, 7, 7, 6, COLORS.amethyst1);
    diamondFrame(data, 7, 7, 6, COLORS.amethyst3);
    line(data, 7, 1, 4, 12, COLORS.cyan1);
    line(data, 7, 1, 11, 12, COLORS.cyan2);
    line(data, 4, 12, 11, 12, COLORS.amethyst2);
    return data;
  },
  copper_channel: () => {
    const data = copperBase();
    rect(data, 5, 0, 10, 15, COLORS.copper0);
    rect(data, 6, 0, 9, 15, COLORS.ink1);
    line(data, 7, 1, 7, 14, COLORS.copper2);
    line(data, 8, 1, 8, 14, COLORS.copper3);
    diamondFrame(data, 7, 7, 3, COLORS.cyan1);
    return data;
  },
  copper_channel_end: () => {
    const data = copperBase();
    circleFrame(data, 7, 7, 5, COLORS.ink1);
    circleFrame(data, 7, 7, 3, COLORS.copper3);
    diamond(data, 7, 7, 1, COLORS.cyan1);
    return data;
  },
  runed_channel: () => {
    const data = inkBase();
    rect(data, 5, 0, 10, 15, COLORS.copper0);
    rect(data, 6, 1, 9, 14, COLORS.copper1);
    line(data, 7, 1, 7, 14, COLORS.copper3);
    line(data, 8, 1, 8, 14, COLORS.amethyst2);
    diamondFrame(data, 7, 7, 3, COLORS.cyan2);
    return data;
  },
  runed_channel_end: () => {
    const data = inkBase();
    circleFrame(data, 7, 7, 5, COLORS.copper2);
    circleFrame(data, 7, 7, 3, COLORS.amethyst2);
    diamond(data, 7, 7, 1, COLORS.cyan2);
    return data;
  },
  resonant_channel: () => {
    const data = amethystBase();
    rect(data, 5, 0, 10, 15, COLORS.amethyst0);
    rect(data, 6, 1, 9, 14, COLORS.amethyst2);
    line(data, 7, 1, 7, 14, COLORS.cyan1);
    line(data, 8, 1, 8, 14, COLORS.cyan2);
    diamondFrame(data, 7, 7, 3, COLORS.copper3);
    return data;
  },
  resonant_channel_end: () => {
    const data = amethystBase();
    circleFrame(data, 7, 7, 5, COLORS.cyan1);
    circleFrame(data, 7, 7, 3, COLORS.amethyst3);
    diamond(data, 7, 7, 1, COLORS.copper3);
    return data;
  },
  vial_glass: () => {
    const data = pixels(COLORS.ink0);
    rect(data, 2, 2, 13, 13, COLORS.cyan0);
    rect(data, 4, 3, 11, 12, COLORS.ink1);
    rect(data, 5, 8, 10, 12, COLORS.cyan1);
    rect(data, 5, 9, 10, 10, COLORS.amethyst2);
    frame(data, 2, 2, 13, 13, COLORS.cyan2);
    line(data, 4, 3, 4, 12, COLORS.cyan2);
    set(data, 11, 4, COLORS.cyan2);
    set(data, 11, 5, COLORS.cyan2);
    return data;
  },
  vial_cork: () => {
    const data = copperBase();
    rect(data, 4, 4, 11, 11, COLORS.copper0);
    line(data, 4, 4, 11, 11, COLORS.copper3);
    line(data, 11, 4, 4, 11, COLORS.copper1);
    frame(data, 4, 4, 11, 11, COLORS.copper2);
    return data;
  },
  runed_cell: () => {
    const data = inkBase();
    frame(data, 2, 2, 13, 13, COLORS.copper2);
    frame(data, 4, 4, 11, 11, COLORS.amethyst2);
    circleFrame(data, 7, 7, 3, COLORS.cyan1);
    diamond(data, 7, 7, 1, COLORS.copper3);
    return data;
  },
  vault_frame: () => {
    const data = inkBase();
    frame(data, 1, 1, 14, 14, COLORS.copper2);
    frame(data, 3, 3, 12, 12, COLORS.copper0);
    for (const [x, y] of [[2, 2], [13, 2], [2, 13], [13, 13]]) {
      diamond(data, x, y, 1, COLORS.copper3);
    }
    return data;
  },
  vault_core: () => {
    const data = amethystBase();
    diamond(data, 7, 7, 4, COLORS.amethyst2);
    diamondFrame(data, 7, 7, 5, COLORS.cyan1);
    diamond(data, 7, 7, 1, COLORS.copper3);
    return data;
  },
  light_frame: () => {
    const data = copperBase();
    frame(data, 2, 2, 13, 13, COLORS.copper3);
    frame(data, 4, 4, 11, 11, COLORS.cyan1);
    return data;
  },
  light_core: () => {
    const data = pixels(COLORS.cyan0);
    rect(data, 2, 2, 13, 13, COLORS.cyan1);
    diamond(data, 7, 7, 5, COLORS.cyan2);
    diamond(data, 7, 7, 2, COLORS.paper2);
    frame(data, 0, 0, 15, 15, COLORS.amethyst2);
    return data;
  },
  oracle_frame: () => {
    const data = inkBase();
    frame(data, 1, 1, 14, 14, COLORS.copper1);
    frame(data, 3, 3, 12, 12, COLORS.ember1);
    diamond(data, 2, 2, 1, COLORS.copper3);
    diamond(data, 13, 13, 1, COLORS.copper3);
    return data;
  },
  oracle_core: () => {
    const data = pixels(COLORS.ember0);
    rect(data, 2, 2, 13, 13, COLORS.ember1);
    circleFrame(data, 7, 7, 5, COLORS.ember2);
    diamond(data, 7, 7, 3, COLORS.copper2);
    diamond(data, 7, 7, 1, COLORS.paper2);
    frame(data, 0, 0, 15, 15, COLORS.copper2);
    return data;
  },
  relay_front: () => {
    const data = inkBase();
    frame(data, 2, 2, 13, 13, COLORS.copper2);
    circleFrame(data, 7, 7, 4, COLORS.amethyst2);
    diamond(data, 7, 7, 2, COLORS.cyan1);
    set(data, 7, 7, COLORS.cyan2);
    return data;
  },
  node_side: () => amethystBase(),
  node_crystal: () => ART.crystal_faceted(),
  circle_side: () => {
    const data = inkBase();
    frame(data, 1, 1, 14, 14, COLORS.copper1);
    line(data, 2, 3, 13, 3, COLORS.amethyst2);
    line(data, 2, 12, 13, 12, COLORS.amethyst2);
    return data;
  },
  circle_top: () => circleTile(),
  tablet_side: () => {
    const data = inkBase();
    frame(data, 1, 1, 14, 14, COLORS.copper0);
    line(data, 2, 5, 13, 5, COLORS.ink3);
    line(data, 2, 10, 13, 10, COLORS.ink3);
    return data;
  },
  tablet_top: () => {
    const data = circleTile();
    frame(data, 1, 1, 14, 14, COLORS.copper3);
    return data;
  },
  sigil_tome: () => {
    const data = pixels();
    rect(data, 3, 2, 11, 13, COLORS.ink0);
    rect(data, 2, 3, 10, 12, COLORS.ink1);
    line(data, 3, 2, 11, 2, COLORS.copper2);
    line(data, 2, 3, 2, 12, COLORS.copper1);
    frame(data, 3, 3, 10, 12, COLORS.copper2);
    circleFrame(data, 6, 7, 3, COLORS.amethyst2);
    diamond(data, 6, 7, 1, COLORS.cyan2);
    line(data, 10, 4, 10, 11, COLORS.copper3);
    set(data, 4, 12, COLORS.copper3);
    return data;
  },
  spell_book: () => {
    const data = pixels();
    rect(data, 2, 3, 7, 13, COLORS.amethyst0);
    rect(data, 8, 2, 13, 12, COLORS.ink0);
    frame(data, 2, 3, 7, 13, COLORS.amethyst2);
    frame(data, 8, 2, 13, 12, COLORS.copper2);
    line(data, 8, 3, 8, 11, COLORS.copper3);
    circleFrame(data, 10, 7, 3, COLORS.cyan1);
    diamond(data, 10, 7, 1, COLORS.cyan2);
    line(data, 3, 5, 6, 5, COLORS.amethyst3);
    line(data, 3, 8, 6, 8, COLORS.amethyst3);
    return data;
  },
  spell_scroll: () => {
    const data = pixels();
    rect(data, 4, 2, 11, 13, COLORS.paper1);
    rect(data, 5, 3, 10, 12, COLORS.paper2);
    rect(data, 3, 2, 5, 4, COLORS.copper1);
    rect(data, 10, 11, 12, 13, COLORS.copper1);
    line(data, 6, 5, 9, 5, COLORS.amethyst1);
    line(data, 6, 7, 9, 7, COLORS.amethyst1);
    line(data, 6, 9, 8, 9, COLORS.amethyst1);
    diamond(data, 9, 10, 1, COLORS.cyan1);
    return data;
  },
  mana_crystal_shard: () => {
    const data = pixels();
    diamond(data, 8, 8, 6, COLORS.amethyst1);
    diamondFrame(data, 8, 8, 6, COLORS.amethyst3);
    line(data, 8, 2, 5, 13, COLORS.cyan1);
    line(data, 8, 2, 11, 13, COLORS.cyan2);
    line(data, 5, 13, 11, 13, COLORS.amethyst2);
    set(data, 8, 7, COLORS.paper2);
    set(data, 8, 8, COLORS.cyan2);
    return data;
  },
};

function crc32(data) {
  let crc = 0xffffffff;
  for (const value of data) {
    crc ^= value;
    for (let i = 0; i < 8; i++) crc = (crc >>> 1) ^ (0xedb88320 & -(crc & 1));
  }
  return (crc ^ 0xffffffff) >>> 0;
}

function chunk(type, payload) {
  const typeBytes = Buffer.from(type, "ascii");
  const body = Buffer.concat([typeBytes, payload]);
  const checksum = Buffer.alloc(4);
  checksum.writeUInt32BE(crc32(body), 0);
  const length = Buffer.alloc(4);
  length.writeUInt32BE(payload.length, 0);
  return Buffer.concat([length, body, checksum]);
}

function encodePng(data) {
  const scanlines = Buffer.alloc(SIZE * (1 + SIZE * 4));
  for (let y = 0; y < SIZE; y++) {
    const row = y * (1 + SIZE * 4);
    scanlines[row] = 0;
    Buffer.from(data.buffer, data.byteOffset + y * SIZE * 4, SIZE * 4).copy(scanlines, row + 1);
  }
  const header = Buffer.alloc(13);
  header.writeUInt32BE(SIZE, 0);
  header.writeUInt32BE(SIZE, 4);
  header[8] = 8; // RGBA bytes
  header[9] = 6; // truecolour with alpha
  return Buffer.concat([
    Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]),
    chunk("IHDR", header),
    chunk("IDAT", zlib.deflateSync(scanlines, { level: 9 })),
    chunk("IEND", Buffer.alloc(0)),
  ]);
}

const blockNames = [
  "inkstone", "copper_etched", "amethyst_lattice", "amethyst_core",
  "crystal_faceted", "copper_channel", "copper_channel_end", "runed_channel",
  "runed_channel_end", "resonant_channel", "resonant_channel_end", "vial_glass",
  "vial_cork", "runed_cell", "vault_frame", "vault_core", "light_frame",
  "light_core", "oracle_frame", "oracle_core", "relay_front", "node_side",
  "node_crystal", "circle_side", "circle_top", "tablet_side", "tablet_top",
];

const itemNames = ["sigil_tome", "spell_book", "spell_scroll", "mana_crystal_shard"];

function writeTextures(names, directory) {
  fs.mkdirSync(directory, { recursive: true });
  for (const name of names) {
    if (!ART[name]) throw new Error(`missing art recipe: ${name}`);
    fs.writeFileSync(path.join(directory, `${name}.png`), encodePng(ART[name]()));
  }
}

writeTextures(blockNames, BLOCK_DIR);
writeTextures(itemNames, ITEM_DIR);
console.log(`generated ${blockNames.length + itemNames.length} priority-29 textures`);
