#!/usr/bin/env node
'use strict';
// Suspended lens. The four split copper brackets leave air between the lens
// and its case from every side. Nothing here participates in block collision.
const {Tile, face, solid, writer} = require('./kit.js');
const out = writer();
const core = new Tile('187a87')
  .rect(1,1,14,14,'36b9b7').rect(2,2,12,12,'75ecdb')
  .rect(4,3,8,10,'aaffeb').rect(3,4,10,8,'aaffeb')
  .rows(3,3,[
    '    ++    ',
    '   +..+   ',
    '  +.**.+  ',
    ' +.****.+ ',
    '+.******.+',
    '+.******.+',
    ' +.****.+ ',
    '  +.**.+  ',
    '   +..+   ',
    '    ++    ',
  ],{'+':'fcce78','.':'fff5af','*':'fffef0'});
const frame = new Tile('darkCopper')
  .rect(0,1,16,14,'copper').rect(0,2,16,2,'brass')
  .rect(0,4,16,5,'brightCopper').rect(0,12,16,2,'darkCopper')
  .rect(0,14,16,1,'brightCopper');
const cap = new Tile('darkCopper')
  .rect(1,1,14,14,'brightCopper').rect(2,2,12,12,'brass')
  .rect(3,3,10,10,'basalt').rect(5,5,6,6,'amethyst')
  .rect(6,6,4,4,'amethystEdge').rect(7,7,2,2,'paperEdge');

const elements = [];
function piece(from, to, side, end = side) {
  const faces = {};
  for (const d of ['up','down','east','west','north','south']) {
    faces[d] = face(d === 'up' || d === 'down' ? end : side, [0,0,16,16]);
  }
  elements.push(solid(from,to,faces));
}
// Stepped biconvex lens and two detached, jewelled end fittings.
piece([5,5,5],[11,11,11],'core');
for (const upper of [false,true]) {
  function tier(y0, y1, r, side, end) {
    piece([8-r,upper ? 16-y1 : y0,8-r],[8+r,upper ? 16-y0 : y1,8+r],side,end);
  }
  tier(3.75,5,2,'core');
  tier(0.5,1.5,1.5,'frame','cap');
  tier(1.5,2.5,3,'frame','cap');
  tier(2.5,3,2,'frame');
  // Reflect each pair through the centre to form the corner brackets.
  for (const x of [2,12.5]) for (const z of [2,12.5]) {
    const lo = upper ? 10 : 4;
    piece([x,lo,z],[x+1.5,lo+2,z+1.5],'frame','cap');
    const y = upper ? 12 : 3;
    piece([x < 8 ? x : x-2,y,z],[x < 8 ? x+3.5 : x+1.5,y+1,z+1.5],'frame');
    piece([x,y,z < 8 ? z+1.5 : z-2],[x+1.5,y+1,z < 8 ? z+3.5 : z],'frame');
  }
}
out.model('block','mage_light',{
  parent:'minecraft:block/block', ambientocclusion:false,
  textures:{
    core:out.tile('block','light_core',core),
    frame:out.tile('block','light_frame',frame),
    cap:out.tile('block','light_cap',cap),
    particle:'#core',
  }, elements,
});
