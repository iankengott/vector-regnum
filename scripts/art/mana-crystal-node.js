#!/usr/bin/env node
// Geode, natural and crafted. The rock lip traces all twelve collision edges.
// Run from the repo with node scripts/art/mana-crystal-node.js; a separate
// VECTOR_REGNUM_ART_OUTPUT root allows checking bytes without touching source.
"use strict";
const fs = require("node:fs");
const path = require("node:path");
const zlib = require("node:zlib");

const root = process.env.VECTOR_REGNUM_ART_OUTPUT
  ? path.resolve(process.env.VECTOR_REGNUM_ART_OUTPUT)
  : path.resolve(__dirname, "../..");
const assets = path.join(root, "src/main/resources/assets/vector_regnum");
function write(file, data) {
  const dest = path.join(assets, file);
  fs.mkdirSync(path.dirname(dest), {recursive: true});
  fs.writeFileSync(dest, data);
}

// Opaque mineral faces. A few inclusions recall the lapis + obsidian recipe.
// The vein and its highlights are cut as clusters, without per-pixel noise.
const palette = {
  "0":"1b1927", "1":"232131", "2":"292733", "3":"33313e",
  "4":"403d4a", "5":"514e5d", "6":"66606c", "7":"827882",
  e:"746e7d", f:"b59bcf",
  a:"2a2b4b", b:"384064", c:"495988", d:"727eaa",
  k:"342741", l:"48375f", m:"594478", n:"6c5399",
  o:"8468ae", p:"997fc2", q:"ab91d2", r:"c5afdf",
  s:"e4cee9", t:"f6eddf", u:"6b4036", v:"985638", w:"cb8555", x:"e1ad78"
};
// Warm-grey top bevel and intermittent lateral cleavage, not a lit border.
const basalt = [
  "66eee6766eee6766",
  "5322333444432325",
  "5322223112321236",
  "6432322101232215",
  "5422223434431115",
  "5321233444331236",
  "4233444322224345",
  "5243322333223234",
  "2243222222112322",
  "1233211001122221",
  "3233221133222321",
  "4322344343321332",
  "4223443332322233",
  "2344322233211123",
  "2333112344332222",
  "3445544445554433"
];
const lode = [
  "3322133543llm443",
  "432212334kml2332",
  "42332k3klnl13222",
  "23323lknmnk22133",
  "1342kllnonllk233",
  "33klmnopnmllk32a",
  "4klnoqpomkmnlla3",
  "3lnrronlkllmkbaa",
  "2lpnmmllklmkacb3",
  "1mmlklknmllbdb32",
  "2lk12lnomlabc332",
  "2331klmlkab34233",
  "3422mkllka234322",
  "431ll1k212332212",
  "221k223312222123",
  "1211222221122322"
];
// Four separately mapped 8x8 surfaces: clear crystal, purple shadow,
// damaged lapis vein, and an unpolished copper inclusion in dark rock.
const facet = [
  "qsrrffqoonnmmllk",
  "qtsrffqoqpnmmmml",
  "qsqffqpoornmmnml",
  "rpffqqnompnnonml",
  "qpoqpoonmnnoonmk",
  "qoonmnmnlmnponmk",
  "pnnoonmmlmpoonmk",
  "onnnmmllmnnnmmlk",
  "bcddccba22344332",
  "bcdcbbaa34uvv432",
  "bcccbaaa2uwxwv33",
  "bcbbbaal2vwwvv32",
  "bbbcbaal3uvvu322",
  "abbccbak24112334",
  "aabbbcba32123344",
  "akaaabba22122333"
];
function chunk(tag, data) {
  const size = Buffer.alloc(4);
  size.writeUInt32BE(data.length);
  const body = Buffer.concat([Buffer.from(tag, "ascii"), data]);
  let crc = 0xffffffff;
  for (const b of body) {
    crc ^= b;
    for (let i = 0; i < 8; ++i) crc = (crc >>> 1) ^ (crc & 1 ? 0xedb88320 : 0);
  }
  const check = Buffer.alloc(4);
  check.writeUInt32BE((crc ^ 0xffffffff) >>> 0);
  return Buffer.concat([size, body, check]);
}
function png(rows) {
  if (rows.length !== 16 || rows.some(row => row.length !== 16)) throw Error("bad mineral grid");
  const header = Buffer.alloc(13);
  header.writeUInt32BE(16); header.writeUInt32BE(16, 4); header[8] = 8; header[9] = 6;
  const raw = Buffer.concat(rows.map(row => Buffer.concat([
    Buffer.of(0), ...[...row].map(key => {
      if (!palette[key]) throw Error("bad mineral color: " + key);
      return Buffer.from(palette[key] + "ff", "hex");
    })
  ])));
  return Buffer.concat([Buffer.from("89504e470d0a1a0a", "hex"), chunk("IHDR", header),
    chunk("IDAT", zlib.deflateSync(raw, {level:9})), chunk("IEND", Buffer.alloc(0))]);
}

const elements = [];
const sides = ["north", "east", "south", "west", "up", "down"];
const edges = {north:[2,0], east:[0,16], south:[2,16], west:[0,0], up:[1,16], down:[1,0]};
const crystal = {texture:"#facet", uv:[0,0,8,8]};
const shadow = {texture:"#facet", uv:[8,0,16,8]};
const lapis = {texture:"#facet", uv:[0,8,8,16]};
const copper = {texture:"#facet", uv:[8,8,16,16]};
const mineral = {texture:"#lode"};
const rock = {texture:"#basalt"};
function box(from, to, texture, exclude = [], rotation = null) {
  const part = {from, to, faces:{}};
  if (rotation) part.rotation = rotation;
  for (const dir of sides) {
    if (exclude.includes(dir)) continue;
    const face = {...(texture[dir] || texture.base || texture)};
    const [axis, limit] = edges[dir];
    if (!rotation && (limit ? to : from)[axis] === limit) face.cullface = dir;
    part.faces[dir] = face;
  }
  elements.push(part);
}

// Solid base, recessed fracture bed and four jointed basalt shoulders.
// The top rim prevents missing-neighbour faces when embedded in world stone.
box([0,0,0], [16,2,16], rock);
box([1.5,2,1.5], [14.5,12,14.5], mineral, ["down"]);
for (const x of [0,14]) for (const z of [0,14]) {
  box([x,2,z], [x+2,12,z+2], rock, ["up","down"]);
}
for (const x of [0,14]) box([x,12,0], [x+2,16,16], rock);
for (const z of [0,14]) box([2,12,z], [14,16,z+2], rock, ["east","west"]);

// Raised cleft on each vertical face. Paired short crystals are polished
// along one edge, the darker growth cuts across it without coplanar joins.
function vein(side, center, height, width, depth, angle, surface) {
  const [u,v] = center;
  const a = u-width/2, b = u+width/2, c = v-height/2, d = v+height/2;
  const shade = {base:shadow, up:crystal, [side]:surface};
  const pos = {
    south: [[a,c,14.4], [b,d,16-depth], [u,v,15], "z"],
    north: [[16-b,c,depth], [16-a,d,1.6], [16-u,v,1], "z"],
    east: [[14.4,c,16-b], [16-depth,d,16-a], [15,v,16-u], "x"],
    west: [[depth,c,a], [1.6,d,b], [1,v,u], "x"]
  }[side];
  const [from,to,origin,axis] = pos;
  const opposite = {south:"north", north:"south", east:"west", west:"east"};
  box(from,to,shade,[opposite[side]],{origin,axis,angle});
}
vein("south", [8.5,7.35], 5.9, 4.1, 0.1, -22.5, crystal);
vein("south", [5.0,5.75], 3.2, 2.25, 0.45, 22.5, lapis);
vein("south", [11.6,9.25], 2.15, 1.8, 0.76, 45, shadow);
vein("north", [7.3,7.4], 4.85, 4.85, 0.25, 45, crystal);
vein("north", [10.15,5.5], 3.75, 2.2, 0.6, -22.5, shadow);
vein("west", [7.3,7.15], 6.4, 3.6, 0.2, -22.5, crystal);
vein("west", [10.35,6.45], 4.35, 2.45, 0.47, 22.5, lapis);
vein("east", [8.65,7.35], 5.1, 4.9, 0.18, -45, crystal);
vein("east", [5.5,5.7], 2.45, 2.95, 0.6, 22.5, shadow);

// Native metal in two isolated pinches, never a full manufactured band.
box([2,8,0.56], [4,10,1.65], {base:rock,north:copper}, ["west","south"]);
box([11.5,4,14.3], [14,6.5,15.6], {base:rock,south:copper}, ["east","north"]);

// Highest point 12.75 + 2.25 sqrt(2) < 16. Mid and small shards are offset
// in depth and value. All three are rooted below the visible fracture bed.
box([5.75,10.5,4.25], [10.25,15,9.15],
    {base:shadow, east:crystal, up:crystal, south:crystal},
    [], {origin:[8,12.75,6.7],axis:"z",angle:45});
box([3.5,11.2,9.3], [7.5,14.8,12.3],
    {base:shadow, up:crystal, west:lapis}, [],
    {origin:[5.5,13,10.8],axis:"z",angle:22.5});
box([9,11.5,9.8], [12.6,14.4,12.1],
    {base:lapis, up:shadow, east:crystal}, ["down"],
    {origin:[10.8,12.95,10.95],axis:"y",angle:45});
box([2,12,2], [5,13.5,6], {base:rock,up:mineral}, ["down","north","west"]);
box([12,12,7], [14,13.5,12], {base:rock,up:mineral}, ["down","east"]);
box([7.5,12,12], [10.5,13,14], rock, ["down","south"]);

const name = "mana_crystal_node";
const ref = "vector_regnum:block/geode_";
const model = {
  parent:"minecraft:block/block",
  textures:{particle:ref+"lode",basalt:ref+"basalt",lode:ref+"lode",facet:ref+"facet"},
  elements
};
function pose(rotation, translation, scale) {
  return {rotation,translation,scale:[scale,scale,scale]};
}
const item = {
  parent:"vector_regnum:block/" + name,
  display:{
    gui:pose([33,225,0],[0,0,0],0.606),
    ground:pose([0,0,0],[0,3,0],0.275),
    fixed:pose([0,0,0],[0,0,0],0.5),
    firstperson_righthand:pose([0,44,0],[0,0.6,0],0.365),
    firstperson_lefthand:pose([0,224,0],[0,0.6,0],0.365),
    thirdperson_righthand:pose([72,45,0],[0,2.5,0],0.37),
    thirdperson_lefthand:pose([72,45,0],[0,2.5,0],0.37)
  }
};
for (const [key,rows] of Object.entries({basalt,lode,facet})) {
  write("textures/block/geode_" + key + ".png", png(rows));
}
write("models/block/" + name + ".json", JSON.stringify(model,null,2) + "\n");
write("models/item/" + name + ".json", JSON.stringify(item,null,2) + "\n");
