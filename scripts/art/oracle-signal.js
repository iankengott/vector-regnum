#!/usr/bin/env node
'use strict';
// A redstone source powers every face. Each side gets the same raised
// copper bezel and red iris. Broad end plates preserve the solid footprint.
const {Tile, face, solid, writer} = require('./kit.js');
const out = writer();
const iron = new Tile('basalt')
  .rect(0,0,16,2,'polish').rect(0,14,16,2,'soot')
  .rect(2,2,12,12,'soot').rect(3,3,10,10,'middleStone');
for (const u of [1,13]) for (const v of [1,13]) {
  iron.rect(u,v,2,2,'darkCopper').put(u,v,'brass');
}
const rim = new Tile('darkCopper')
  .rect(1,1,14,14,'brightCopper').rect(2,2,12,12,'brass')
  .rect(3,3,10,10,'copper').rect(4,4,8,8,'soot');
for (const v of [0,13]) {
  rim.rect(7,v,2,3,'darkCopper').rect(v,7,3,2,'darkCopper');
}
const iris = new Tile('soot').rows(0,0,[
  '       rr       ',
  '       RR       ',
  '      rRRr      ',
  '     rRffRr     ',
  '   rrRffffRrr   ',
  '  rRfYyrryYfRr  ',
  '  RfYyr  ryYfR  ',
  'rRfYyr yy ryYfRr',
  'rRfYyr yy ryYfRr',
  '  RfYyr  ryYfR  ',
  '  rRfYyrryYfRr  ',
  '   rrRffffRrr   ',
  '     rRffRr     ',
  '      rRRr      ',
  '       RR       ',
  '       rr       ',
],{r:'8d1b20',R:'d52622',f:'ff4930',Y:'ff922e',y:'ffe49d'});

const elements = [];
function box(lo, hi, material, end) {
  const faces = {};
  for (const side of ['down','up','north','south','west','east']) {
    faces[side] = face(end && (side === 'up' || side === 'down') ? end : material,[0,0,16,16]);
  }
  elements.push(solid(lo,hi,faces));
}
box([0,0,0],[16,2,16],'rim','iris');
box([0,14,0],[16,16,16],'rim','iris');
box([1,2,1],[15,14,15],'iron');
for (const x of [0,13]) for (const z of [0,13]) {
  // Corner guards meet the inset body at its sides.
  box([x,2,z],[x+3,14,z+3],'iron');
}
for (const axis of [0,2]) for (const high of [false,true]) {
  const side = (axis === 0 ? ['west','east'] : ['north','south'])[Number(high)];
  function panel(r, near, far, front) {
    const lo = [8-r,8-r,8-r], hi = [8+r,8+r,8+r];
    lo[axis] = high ? 16-far : near;
    hi[axis] = high ? 16-near : far;
    const faces = {[side]:face(front,[0,0,16,16])};
    for (const d of ['up','down',...(axis === 0 ? ['north','south'] : ['west','east'])]) {
      faces[d] = face('rim',[0,0,16,2]);
    }
    elements.push(solid(lo,hi,faces));
  }
  panel(5,0.5,1,'rim');
  panel(3.25,0,0.5,'iris');
}
out.model('block','oracle_signal',{
  parent:'minecraft:block/block',
  textures:{
    iron:out.tile('block','oracle_frame',iron),
    iris:out.tile('block','oracle_core',iris),
    rim:out.tile('block','oracle_bezel',rim),
    particle:'#iris',
  }, elements,
});
