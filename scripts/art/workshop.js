#!/usr/bin/env node
'use strict';
// Native baked art for the inscription, control and mana transport families.
const {Tile, face, solid, pose, writer} = require(process.env.VECTOR_REGNUM_ART_KIT || './kit.js');
const out = writer();
const sides = ['down', 'up', 'north', 'south', 'west', 'east'];
const a = (tex, uv = [0,0,16,16]) => face(tex, uv);
const refs = {};
function tile(id, art) {
  refs[id] = out.tile('block', 'foundry_' + id, art);
}

function framed(base, inner, top, lower) {
  return new Tile(base).rect(0,0,16,1,top).rect(0,15,16,1,lower)
    .rect(1,1,14,14,inner).rect(0,1,1,14,top).rect(15,1,1,14,lower);
}
tile('device_stone', framed('basalt','middleStone','edgeStone','soot')
  .rect(3,4,10,1,'basalt').rect(3,5,10,1,'edgeStone')
  .rect(2,12,12,1,'basalt').rect(4,13,8,1,'edgeStone'));
tile('casting_fitting', new Tile('darkCopper')
  .rect(0,0,16,2,'brightCopper').rect(0,2,16,2,'copper')
  .rect(0,5,16,2,'brass').rect(0,7,16,1,'darkCopper')
  .rect(0,8,16,8,'copper').rect(1,9,14,5,'darkCopper')
  .rect(2,10,12,1,'brightCopper').rect(2,13,12,1,'basalt')
  .rect(2,3,2,1,'brass').rect(12,3,2,1,'brass'));
tile('tablet_relief', framed('darkPaper','paper','paperEdge','darkCopper')
  .rect(2,2,12,12,'darkPaper').rect(3,3,10,10,'paper')
  .rows(3,3,[
    'p        p',
    '  c cc c  ',
    '  p p  p  ',
    ' c  cc  c ',
    ' p cc c p ',
    ' c c cc c ',
    ' p  cc  p ',
    '    pp    ',
    '  v VV v  ',
    'p        p',
  ],{p:'paperEdge',c:'copper',v:'amethystShadow',V:'amethyst'}));
tile('relay_register', framed('basalt','edgeStone','polish','soot')
  .rect(2,2,12,7,'soot').rect(3,3,10,1,'darkCopper')
  .rect(5,6,6,1,'basalt').rect(2,10,12,4,'middleStone')
  .rows(3,10,[
    'i  i  i  i',
    'i  i  i  i',
    'I  I  I  I',
  ],{i:'darkCopper',I:'copper'}));
tile('relay_ceramic', framed('darkCopper','5c3239','copper','soot')
  .rect(4,3,8,1,'a06356').rect(5,5,6,6,'734049')
  .rect(5,11,6,1,'472b36').rect(6,6,4,1,'865050'));

const tiers = [
  {id:'raw_crystal_conduit', key:'raw', base:'darkCopper', sides:'copper', edge:'brightCopper',
    socket:'amethystShadow', inner:'amethyst', pin:'brass', rim:4.5, lip:5.5, core:6.25,
    pattern:['  +  ','  +  ','++*++','  +  ','  +  ']},
  {id:'runed_conduit', key:'runed', base:'304441', sides:'52625a', edge:'8d8b66',
    socket:'333342', inner:'6d6897', pin:'paper', rim:3.5, lip:4.65, core:5.55,
    pattern:['+   +',' + + ','  *  ',' + + ','+   +']},
  {id:'resonant_conduit', key:'resonant', base:'amethystShadow', sides:'amethyst', edge:'amethystEdge',
    socket:'2e293e', inner:'77709f', pin:'paperEdge', rim:2.75, lip:4, core:4.85,
    pattern:['+ * +',' +++ ','**+**',' +++ ','+ * +']},
];
for (const t of tiers) {
  tile(t.key+'_chassis', framed(t.base,t.sides,t.edge,'soot').rect(2,2,12,12,t.base)
    .rect(3,3,10,1,t.sides).rect(3,12,10,1,'soot')
    .rows(2,2,['++        ++','+          +','            ','            ','            ',
      '            ','            ','            ','            ','            ','+          +','++        ++'],{'+':t.edge}));
  tile(t.key+'_collar', framed(t.base,t.sides,t.edge,'soot')
    .rect(2,2,12,12,t.base).rect(4,4,8,8,t.sides).rect(6,6,4,4,t.edge));
  // Nearest equilateral-looking pixel marks on an even tile: repeat the center column/row.
  const pattern = t.pattern.map(row => row.slice(0,3) + row.slice(2));
  pattern.splice(3,0,pattern[2]);
  tile(t.key+'_socket', framed(t.socket,t.inner,t.edge,'soot').rect(3,3,10,10,t.socket)
    .rows(5,5,pattern,{'+':t.edge,'*':t.pin}));
}

function body(boxes, from, to, side, top = side, bottom = side) {
  const faces = Object.fromEntries(sides.map(d => [d, a(d === 'up' ? top : d === 'down' ? bottom : side)]));
  boxes.push(solid(from,to,faces));
}
function slab(boxes, from, to, edge, top, strip) {
  const faces = Object.fromEntries(sides.map(d => [d, d === 'up' ? a(top) : d === 'down' ? a(edge) : a(edge,strip)]));
  boxes.push(solid(from,to,faces));
}
function emit(id, textures, basalt, pieces, style) {
  out.model('block', id, {parent:'minecraft:block/block',
    textures:{...Object.fromEntries(textures.map(key => [key,refs[key]])),particle:refs[basalt]},
    elements:pieces});
  const {pitch, yaw, hand, size} = style;
  out.model('item', id, {parent:'vector_regnum:block/'+id,display:{
    gui:pose([pitch, yaw, 0],[0,0,0],size),
    ground:pose([0,0,0],[0,3,0],0.25),
    fixed:pose([18,yaw-225,0],[0,0,0],0.56),
    firstperson_righthand:pose([hand,45,0],[-0.9,1.15,0],0.38),
    firstperson_lefthand:pose([hand,225,0],[-0.9,1.15,0],0.38),
    thirdperson_righthand:pose([75,45,0],[0,2.5,0],0.375),
    thirdperson_lefthand:pose([75,45,0],[0,2.5,0],0.375),
  }});
}

{
  const pieces = [], stone = 'device_stone', metal = 'casting_fitting', relief = 'tablet_relief';
  slab(pieces,[0,0,0],[16,2,16],stone,stone,[0,12,16,14]);
  body(pieces,[0.6,2,0.6],[15.4,11.5,15.4],stone);
  slab(pieces,[0,11.5,0],[16,13,16],stone,stone,[0,0,16,2]);
  slab(pieces,[1,13,1],[15,14.5,15],metal,metal,[0,0,16,2]);
  slab(pieces,[2,14.5,2],[14,15.75,14],metal,relief,[0,3,16,5]);
  for (const x of [0,13]) for (const z of [0,13]) {
    slab(pieces,[x,13,z],[x+3,16,z+3],stone,metal,[4,5,7,8]);
  }
  for (const x of [2,11]) for (const z of [0.125,14.6]) {
    body(pieces,[x,3,z],[x+3,9.5,z+1.275],stone,metal);
  }
  emit('carved_spell_tablet',[stone,metal,relief],stone,pieces,{pitch:45,yaw:225,hand:28,size:0.595});
}

{
  const pieces = [], stone = 'device_stone', metal = 'casting_fitting', register = 'relay_register', ceramic = 'relay_ceramic';
  slab(pieces,[0,0,0],[16,2,16],stone,stone,[0,11,16,13]);
  body(pieces,[0.75,2,0.75],[15.25,12.5,15.25],stone);
  slab(pieces,[0,12.5,0],[16,14,16],metal,stone,[0,0,16,2]);
  slab(pieces,[2,14,2],[14,15,14],metal,register,[0,12,16,13]);
  for (const x of [0,13]) for (const z of [0,13]) {
    slab(pieces,[x,2,z],[x+3,4,z+3],metal,stone,[0,0,4,2]);
    body(pieces,[x+0.25,4,z+0.25],[x+2.75,12.5,z+2.75],stone);
    slab(pieces,[x,14,z],[x+3,16,z+3],stone,metal,[0,0,4,2]);
  }
  // Static recessed indicator plates, not stateful lights or directional IO.
  for (const z of [0.25,14.75]) {
    slab(pieces,[3.5,4,z],[12.5,11,z+1],metal,stone,[1,8,15,15]);
    const outer = z < 8 ? 'north' : 'south';
    const z0 = z < 8 ? 0 : 15.75;
    pieces.push(solid([4.5,5,z0],[11.5,10,z0+0.25],{[outer]:a(register)}));
  }
  body(pieces,[6,15,4],[10,16,7],ceramic,metal,ceramic);
  body(pieces,[6,15,9],[10,16,12],ceramic,metal,ceramic);
  emit('automation_relay',[stone,metal,register,ceramic],stone,pieces,{pitch:31,yaw:225,hand:12,size:0.615});
}

function orient(p, side) {
  const [u,v,d] = p;
  switch(side) {
    case 'north': return [u,v,d];
    case 'south': return [16-u,v,16-d];
    case 'west': return [d,v,16-u];
    case 'east': return [16-d,v,u];
    case 'down': return [u,d,16-v];
    case 'up': return [u,16-d,v];
    default: throw Error(side);
  }
}
function port(pieces, side, lo, depth, innerDepth, edge, surface) {
  const aa = orient([lo,lo,depth],side), bb = orient([16-lo,16-lo,innerDepth],side);
  const from = aa.map((n,i)=>Math.min(n,bb[i])), to = aa.map((n,i)=>Math.max(n,bb[i]));
  const opposite = {north:'south',south:'north',east:'west',west:'east',up:'down',down:'up'}[side];
  const faces = Object.fromEntries(sides.filter(d => d !== opposite).map(d =>
    [d, d === side ? a(surface) : a(edge,[0,0,16,3])]));
  pieces.push(solid(from,to,faces));
}
for (const t of tiers) {
  const pieces = [], frame = t.key+'_chassis', collar = t.key+'_collar', socket = t.key+'_socket';
  const sill = 0.625;
  body(pieces,[1.25,1.25,1.25],[14.75,14.75,14.75],frame);

  // The full collision block occludes the supporting block's top face.
  // A continuous opaque sill fills that footprint instead of isolated feet
  // revealing the void; the underside retains the same socket footprint as the top.
  pieces.push(solid([0,0,0],[16,sill,16],Object.fromEntries(
    sides.filter(d => d !== 'down').map(d => [d,d === 'up' ? a(frame) : a(collar,[0,15,16,16])]))));
  const lo = t.core, hi = 16 - lo;
  for (const [x,z,X,Z,tex] of [
    [0,0,16,lo,frame], [0,hi,16,16,frame],
    [0,lo,lo,hi,frame], [hi,lo,16,hi,frame], [lo,lo,hi,hi,socket],
  ]) {
    const uv = tex === socket ? [0,0,16,16] : [x,16-Z,X,16-z];
    pieces.push(solid([x,0,z],[X,sill,Z],{down:a(tex,uv)}));
  }
  for (const side of sides.filter(d => d !== 'down')) {
    port(pieces,side,t.rim,0.8,1.25,collar,collar);
    port(pieces,side,t.lip,0.325,0.8,collar,collar);
    port(pieces,side,t.core,0,0.325,collar,socket);
  }
  // Feet seat on the sill; omit the hidden mating face to avoid coplanar quads.
  for (const x of [0,13]) for (const y of [sill,13]) for (const z of [0,13]) {
    body(pieces,[x,y,z],[x+3,y === sill ? 3 : 16,z+3],frame,collar,frame);
    if (y === sill) delete pieces.at(-1).faces.down;
  }
  emit(t.id,[frame,collar,socket],frame,pieces,{pitch:34,yaw:225,hand:13,size:0.61});
}
