#!/usr/bin/env node
// Engraved spell circle, drawn as a surveyor’s instrument in a stepped basalt case.
// Regenerate only this block, its inherited item model and the four named tiles.
// No external files, images, npm packages, or probabilistic texture noise.
'use strict';

const fs = require('node:fs');
const path = require('node:path');
const zlib = require('node:zlib');
const root = path.resolve(__dirname, '../../src/main/resources/assets/vector_regnum');

const palette = {
  ' ': '181823', '.': '232330', a: '292733', b: '34323f', c: '403d4a', d: '504e5b',
  1: '533334', 2: '754035', 3: '985638', 4: 'b97047', 5: 'cb8555', 6: 'e9ab70', 7: 'f5d39a',
  i: '917052', p: 'd4bb89', P: 'f8e2ac', v: '453768', V: '6c5399', A: 'ab91d2',
};

function u32(number) {
  const bytes = Buffer.alloc(4);
  bytes.writeUInt32BE(number >>> 0);
  return bytes;
}

function chunk(type, data) {
  const body = Buffer.concat([Buffer.from(type), data]);
  let crc = -1;
  for (const byte of body) {
    crc ^= byte;
    for (let bit = 0; bit < 8; bit++) crc = (crc >>> 1) ^ ((crc & 1) ? 0xedb88320 : 0);
  }
  return Buffer.concat([u32(data.length), body, u32(~crc)]);
}

const textureMap = {};
function create(name, rows) {
  if (rows.length !== 16 || rows.some(line => line.length !== 16)) throw Error('Invalid tile: ' + name);
  const raw = [];
  for (const line of rows) {
    raw.push(0);
    for (const pixel of line) {
      if (!palette[pixel]) throw Error('Unknown shade ' + pixel);
      raw.push(...Buffer.from(palette[pixel], 'hex'), 255);
    }
  }
  const id = 'engraved_circle_' + name;
  textureMap[name] = 'vector_regnum:block/' + id;
  fs.writeFileSync(path.join(root, 'textures/block/' + id + '.png'), Buffer.concat([
    Buffer.from('89504e470d0a1a0a', 'hex'),
    chunk('IHDR', Buffer.concat([u32(16), u32(16), Buffer.from([8, 6, 0, 0, 0])])),
    chunk('IDAT', zlib.deflateSync(Buffer.from(raw), {level: 9})),
    chunk('IEND', Buffer.alloc(0)),
  ]));
}

// Quarter marks line up with the central amethyst across the two axes.
create('dial', [
  '3334556pp6554333',
  '3ccbaaa65aaabbc3',
  '3cbba55pp55aabc3',
  '4cbd5.a54aa5abc4',
  '5ab5.3a..a3a5ba5',
  '5a5a3aappaa3a5a5',
  '6a4.aa5..5aa.4a6',
  'pp5.ap.AV.paa5pp',
  'pp5.ap.Vv.pa.5pp',
  '6a4.aa5..5aa.4a6',
  '5a5a3aappaa3a5a5',
  '5ab5a3a..a3a5ba5',
  '4cba5aa45a.5dbc4',
  '3cbba55pp55abbc3',
  '3cbbbaa56aaabbc3',
  '3334556pp6554333',
]);

create('case', [
  'dddddccdddddcccd',
  'bbbcbbbbbbccbbbb',
  'aaaaaaaaaaaaaaaa',
  '................',
  'aaccddddddddccaa',
  'abcbba.a.abbcbba',
  'abbca.3443.acbba',
  'abb.a4a..a4a.bba',
  'abb.5.avva.5.bba',
  'abb.a3a..a3a.bba',
  'abbba.2332.abbaa',
  'abbbbbbaabbbbbaa',
  'a..............a',
  'ccccbcccccbbcccc',
  'bbbbbbbbaabbbbba',
  'aaaaaaaaaaaaaaaa',
]);

create('fittings', [
  '6655544566555445',
  '5322343153223431',
  '4521632145216321',
  '3425452134254521',
  '2413321124133211',
  '1233332112333321',
  '6765367645664567',
  '3433333423333232',
  '6dvb6dba6dba6dba',
  '5cba5cba5cba5cba',
  '4cba4cb.4cba4cba',
  '3baa3baa3baa3baa',
  '6665575522224321',
  '53P63431a4pp4aa1',
  '43234431a3AA3aa1',
  '2221121112222121',
]);

create('fascia', [
  '6655455566554545',
  '3422222122222233',
  '2111113113111112',
  'ddcddddccdcccddd',
  'cabbbbbbbaabbbbc',
  'baaaaaaaaaaaaaab',
  'a..3i3....3i3..a',
  '................',
  'ddcccccdcccdcccd',
  'cbbbbbcbabbbbbbc',
  'abaaaabaaaaabaaa',
  'aa.aa.........aa',
  '4443555444544454',
  '3333233333324333',
  '2211222122212222',
  '1111111111111111',
]);


const elements = [];
function face(tex, uv, cullface) {
  return {uv, texture: '#' + tex, ...(cullface ? {cullface} : {})};
}

// Omit internal endcaps. Only full boundary faces cull against the next block.
function panel(from, to, tex, uv, top = null, base = null, opts = {}) {
  const faces = {};
  for (const dir of ['north', 'east', 'south', 'west']) {
    if (dir !== opts.skip) faces[dir] = face(tex, uv, opts.outer ? dir : null);
  }
  if (top) faces.up = face(...top);
  if (base) faces.down = face(...base);
  elements.push({from, to, faces});
}

const stone = ['case', [0, 0, 16, 16]];
const underside = ['fascia', [0, 7, 16, 11]];
const metal = ['fittings', [0, 0, 4, 4]];

// Solid stepped base and enclosed apron: never imply walkable space behind the piers.
panel([0, 0, 0], [16, 2, 16], 'fascia', [0, 8, 16, 10], stone, [...stone, 'down'], {outer: true});
panel([0.65, 2, 0.65], [15.35, 3, 15.35], 'fascia', [0, 13, 16, 14], stone);
panel([1.5, 3, 1.5], [14.5, 12, 14.5], 'case', [1, 4, 15, 13]);
panel([0.65, 12, 0.65], [15.35, 13, 15.35], 'fascia', [0, 10, 16, 11], null, underside);
panel([0, 13, 0], [16, 15.5, 16], 'fascia', [0, 3, 16, 6], ['dial', [0, 0, 16, 16]], underside, {outer: true});

// Cast end shoes, chased vertical posts, collars and corner rivets.
for (const east of [false, true]) {
  for (const south of [false, true]) {
    function corner(a, b, y, height, tex, uv, up, down) {
      const [x, X] = east ? [16 - b, 16 - a] : [a, b];
      const [z, Z] = south ? [16 - b, 16 - a] : [a, b];
      panel([x, y, z], [X, y + height, Z], tex, uv, up, down);
    }
    corner(0, 3, 2, 2, 'fascia', [0, 12, 3, 14], metal);
    corner(0.3, 2.7, 4, 6.5, 'fittings', [4, 8, 8, 12]);
    corner(0, 3, 10.5, 2.5, 'fittings', [0, 0, 4, 4], null, metal);
    corner(0, 3, 15.5, 0.5, 'fascia', [0, 13, 3, 14], ['fittings', [0, 12, 4, 16], 'up']);
  }
}

// Mirrored slide registers sit on two faces; indicator is intentionally off center.
const railTop = ['fascia', [0, 0, 8, 1]];
const railBottom = ['fascia', [0, 15, 8, 16]];
panel([4, 6.5, 0.875], [12, 9.5, 1.5], 'fittings', [8, 12, 16, 16], railTop, railBottom, {skip: 'south'});
panel([4, 6.5, 14.5], [12, 9.5, 15.125], 'fittings', [8, 12, 16, 16], railTop, railBottom, {skip: 'north'});
panel([8.5, 6.5, 0.25], [10.5, 9.5, 0.875], 'fittings', [0, 0, 2, 4], metal, metal, {skip: 'south'});
panel([5.5, 6.5, 15.125], [7.5, 9.5, 15.75], 'fittings', [0, 0, 2, 4], metal, metal, {skip: 'north'});

function writeModel(kind, model) {
  const text = JSON.stringify(model, null, 2)
    .replace(/\[\s*([-\d.,\s]+)\s*\]/g, (_, entries) => '[' + entries.trim().replace(/\s+/g, ' ') + ']')
    .replace(/\{\s*"uv": \[.*?\],\s*"texture": "#\w+"(?:,\s*"cullface": "\w+")?\s*\}/g,
      line => line.replace(/\s+/g, ' ').replace('{ ', '{').replace(' }', '}'));
  fs.writeFileSync(path.join(root, 'models/' + kind + '/engraved_spell_circle.json'), text + '\n');
}
writeModel('block', {
  parent: 'minecraft:block/block',
  textures: {...textureMap, particle: textureMap.case},
  elements,
});

function pose(rotation, translation, size) {
  return {rotation, translation, scale: [size, size, size]};
}
writeModel('item', {
  parent: 'vector_regnum:block/engraved_spell_circle',
  display: {
    gui: pose([38, 225, 0], [0, 0, 0], 0.62),
    ground: pose([0, 0, 0], [0, 3, 0], 0.25),
    fixed: pose([30, 0, 0], [0, 0, 0], 0.57),
    firstperson_righthand: pose([14, 45, 0], [-0.9, 1.15, 0], 0.38),
    firstperson_lefthand: pose([14, 225, 0], [-0.9, 1.15, 0], 0.38),
    thirdperson_righthand: pose([75, 45, 0], [0, 2.5, 0], 0.375),
    thirdperson_lefthand: pose([75, 45, 0], [0, 2.5, 0], 0.375),
  },
});
