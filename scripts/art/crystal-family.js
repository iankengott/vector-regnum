#!/usr/bin/env node
"use strict";
// Six opaque crystal/storage designs; the windows are backed by visible
// solid ceramic. Small bevels are cosmetic, not holes or fluid meters.
const {Tile, face, solid, pose, writer} = require(process.env.VECTOR_REGNUM_ART_KIT || "./kit.js");
const out = writer();
const directions = ["north","east","south","west","up","down"];
const planes = [[2,0],[0,16],[2,16],[0,0],[1,16],[1,0]];
const col = {
  ".":"soot", "s":"basalt", "h":"middleStone", "z":"edgeStone", "g":"polish", "G":"746e7d",
  "d":"darkCopper", "c":"copper", "b":"brightCopper", "B":"brass",
  "u":"amethystShadow", "v":"amethyst", "l":"amethystEdge", "L":"c2a9d9",
  "p":"ead8eb", "t":"385274", "T":"537598", "w":"7793ad", "W":"b6c6cc"
};
// Each symbol square is an intentional 8x8 material face. Texture samples
// are independent of world coordinates so matching pieces share one atlas.
const patches = {
  mineral:[
    "LppLLllv","LpLLllvv","LLLllvvu","LlLLvvuu","lLLvvvuu","lLlvvuuu","llvvuuuu","lvvuuuuu"
  ],
  darkmin:[
    "luuuvvvv","uvvvvuuu","uvvuuuhu","vvhuuuuu","vhuvvuuu","uuvvuuuh","uvvuuuuh","vuuhuuhh"
  ],
  glass:[
    "tTTwTTtt","TwWTtttt","TWTwtTtt","TTwttTTt","TwttTTWt","wTtTTWtt","TtTTWttt","ttTTtttt"
  ],
  trim:[
    "BBBBbbbb","bbbbcccc","cccccccc","ccdccdcc","cccddccc","ccdccdcc","cccccddd","dddddddd"
  ],
  basalt:[
    "gGggzgGg","ggzzzzzg","zzhhhhzz","zhhshhhz","zhhhhshz","zhhshhhz","zhhhhshz","ssssssss"
  ],
  rail:[
    "gGGggGGg","gzzzzzzg","h.zhzh.h","zzzhhzzz","zhhhhhhz","zhhhhhhz","h.zzzh.h","ssssssss"
  ],
  seal:[
    "gGggggGg","gzzzzzzg","zztTTtzz","ztTWTTtz","ztTwTTtz","zztTTtzz","zsszzssz","ssssssss"
  ],
  runes:[
    "gGggggGg","gzzzzzzg","zhzBBzhz","zhb..bhz","zhbclbhz","zhzBBzhz","zsszzssz","ssssssss"
  ],
  cage:[
    "bbBBBbbb","cddddddc","cdlzvzdc","cdzvzzdc","cdzvzzdc","cdvzvzdc","cddddddc","dddddddd"
  ],
  bolt:[
    "gGggggGg","gz....zg","z.zggz.z","z.gGGg.z","z.gGGg.z","z.zggz.z","zs....sz","ssssssss"
  ],
  cold:[
    "ggGggGGg","gzzzwwzg","zztTWtzz","ztTWTTtz","ztTwTTtz","zztTTtzz","zsszzssz","ssssssss"
  ],
};
const grid = [[0,0,8,8],[8,0,16,8],[0,8,8,16],[8,8,16,16]];
function atlas(kind,id,names) {
  const tile = new Tile("soot");
  for (let i=0;i<names.length;i++) tile.rows(grid[i][0],grid[i][1],patches[names[i]],col);
  return out.tile(kind,"foundry_"+id,tile);
}
const uv = i => face("surface",grid[i]);
const geom = (a,b,options={},rotation=null) => {
  const faces = {};
  for (const [i, side] of directions.entries()) {
    const value = options[side] ?? options.all ?? 0;
    if (options.skip?.includes(side)) continue;
    faces[side] = uv(value);
    const [axis, boundary] = planes[i];
    if (options.cull && !rotation && (boundary ? b : a)[axis] === boundary) faces[side].cullface = side;
  }
  return solid(a,b,faces,rotation ? {rotation} : {});
};
const turn = (origin,axis,angle) => ({origin,axis,angle});
const balanced = (gui, hand, scale, size) => ({
  gui:pose(gui,[0,0,0],scale),
  ground:pose([0,0,0],[0,3,0],0.28),
  fixed:pose([0,0,0],[0,0,0],0.57),
  firstperson_righthand:pose(hand,[0,0.5,0],size),
  firstperson_lefthand:pose(hand,[0,0.5,0],size),
  thirdperson_righthand:pose([65,35,0],[0,2.1,0],size*0.85),
  thirdperson_lefthand:pose([65,35,0],[0,2.1,0],size*0.85),
});
function render(kind,id,names,elements,display) {
  const tex = atlas(kind,id,names);
  const model = {parent:"minecraft:block/block",textures:{particle:tex,surface:tex},elements};
  if (display && kind === "item") {
    model.display = display;
    model.gui_light = "front";
  }
  out.model(kind,id,model);
  if (kind === "block") out.model("item",id,{parent:"vector_regnum:block/"+id,display});
}
render("item","mana_crystal_shard",["mineral","darkmin","basalt","glass"],[
  geom([6,2,6],[10,13,10],{north:1,west:1,down:2},turn([8,7.5,8],"z",-22.5)),
  geom([7,1.5,6],[11,5.5,11],{north:2,west:1,down:2},turn([9,3.5,8.5],"y",22.5)),
  geom([8.8,7.7,6.6],[12.1,12.1,10.0],{north:1,up:3,west:1},turn([10.45,9.9,8.3],"z",45)),
],balanced([9,218,-8],[5,45,-8],0.92,0.68));

render("item","recording_crystal",["darkmin","mineral","trim","cage"],[
  geom([5.5,3,6.25],[10.5,13,9.75],{north:1,south:1,up:1},turn([8,8,8],"y",22.5)),
  geom([4.9,2.4,5.8],[11.1,4.0,10.2],{all:2,down:3}),
  geom([5.3,11.7,5.85],[10.7,13.1,10.15],{all:2,up:3}),
  geom([4.6,13.15,7.1],[11.4,14.6,8.9],{all:2,up:3}),
  geom([4.7,4,6.8],[5.35,13.15,7.75],{all:2}),
  geom([10.65,4,8.15],[11.3,13.15,9.1],{all:2}),
  geom([6.6,5,5.4],[9.4,7.4,5.92],{all:3,north:3}),
],balanced([12,204,4],[10,33,2],0.93,0.62));

render("item","elemental_prism",["glass","mineral","trim","basalt"],[
  geom([4.2,5,5.9],[11.8,12.6,10.1],{north:0,east:1,south:0,west:1,up:1},turn([8,8.8,8],"z",45)),
  geom([4.4,3.5,5.5],[11.6,5.3,10.5],{all:3,up:2,down:2}),
  geom([5.3,2,6.3],[10.7,3.5,9.7],{all:2}),
  geom([7.2,1.45,6.9],[8.8,2,9.1],{all:3}),
  geom([4.4,5.3,5.5],[5.8,7.2,7.3],{all:2}),
  geom([10.2,5.3,8.7],[11.6,7.2,10.5],{all:2}),
],balanced([19,208,0],[11,43,-5],0.89,0.62));

const group = (tier) => {
  const e = [];
  const add = (...args) => e.push(geom(...args));
  add([0,0,0],[16,2,16],{all:0,cull:true});
  add([1.15,2,1.15],[14.85,14,14.85],{all:0,up:2,skip:["down","up"]});
  add([0,14,0],[16,16,16],{all:0,up:2,cull:true});
  for (const x of [0,13.5]) for (const z of [0,13.5])
    add([x,2,z],[x+2.5,14,z+2.5],{all:tier === 2 ? 1 : 0,cull:true,skip:["up","down"]});

  const toward = [
    (x,y,h) => [[x,y,0.2],[x+h[0],y+h[1],1.1]],
    (x,y,h) => [[14.9,y,x],[15.8,y+h[1],x+h[0]]],
    (x,y,h) => [[x,y,14.9],[x+h[0],y+h[1],15.8]],
    (x,y,h) => [[0.2,y,x],[1.1,y+h[1],x+h[0]]],
  ];
  for (const [i,t] of toward.entries()) {
    const dir = directions[i];
    const field = (x,y,w,h,material) => add(...t(x,y,[w,h]),{all:1,[dir]:material});
    if (tier === 0) {
      // Small blue sealed ampoule and copper collar, set into a block-depth housing.
      field(4.3,4.7,7.4,6.6,2);
      field(5.2,11.3,5.6,1.1,2);
      field(5.05,12.4,5.9,1.15,1);
      field(4.95,3.6,6.1,1.1,1);
    } else if (tier === 1) {
      // Wide enclosing belts and a stationary amber rune key.
      field(2.8,2.5,10.4,2.1,1);
      field(2.8,11.4,10.4,2.1,1);
      field(4.1,4.8,7.8,6.4,2);
      field(3,5,0.85,6,3);
      field(12.15,5,0.85,6,3);
    } else {
      // Twin heavy oxide jambs and a mineral inlay embedded in the armored door.
      field(2.8,2.35,3.0,11.3,1);
      field(10.2,2.35,3.0,11.3,1);
      field(6.05,4.25,3.9,7.5,2);
      field(6.05,12.1,3.9,1.25,3);
      field(6.05,2.65,3.9,1.25,3);
    }
  }
  return e;
};
for (const [i,[id,tiles]] of [
  ["crystal_vial",["basalt","trim","seal","glass"]],
  ["runed_mana_cell",["rail","trim","runes","basalt"]],
  ["resonant_vault",["basalt","bolt","cold","rail"]]
].entries()) {
  render("block",id,tiles,group(i),balanced([32,225,0],[2,45,0],0.608,0.368));
}
