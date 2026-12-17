'use strict';
const {Tile, face, solid, pose, writer} = require('./kit');
const out = writer();
const tile = new Tile('basalt').rows(0,0,[
  'hhhedddcoeppwwww',
  'heddbcccosgtwooo',
  'eddbbbaacgslwool',
  'ddbbaaxxsgmlolmm',
  'bbbaaxxxtgmslmvv',
  'baaxxx00tgmllvvv',
  'xxx0000011223334',
  'x000000011223344',
  'aabbbbaa87765555',
  'abddbbaa76665555',
  'bdddbbba66665555',
  'bbbaaaax66655555',
  'aaxx001115556666',
  'axx0112215556666',
  'xx01122015566777',
  'x011220015667777',
],{
  '0':'1d1922','1':'292733','2':'403d4a','3':'5a5160','4':'857598',
  '5':'2a2027','6':'483037','7':'694048','8':'945d58',
  x:'542d29',a:'713e34',b:'985638',c:'cb8555',d:'d79563',e:'e9ab70',h:'f5d39a',
  g:'386265',s:'a7d8ce',t:'5e9b9a',m:'6c5399',l:'ab91d2',v:'45355f',
  o:'d0c7ee',p:'d4bb89',w:'f2e3be',
});
const atlas = {
  copper:[0,0,8,5], bevel:[0,0,8,3], dark:[0,4,8,8],
  leather:[8,8,16,16], leatherEdge:[8,8,12,12], buckle:[0,8,8,12],
  graphite:[8,6,16,8], lens:[8,0,16,6], glassEdge:[9,1,14,6], jewel:[11,1,16,5],
};
const surface = out.tile('item','mana_goggles_foundry',tile);
const pieces = [];
const uv = name => face('surface', atlas[name]);
function part(from, to, front, side=front, rear=side, rotation) {
  pieces.push(solid(from,to,{south:uv(front),north:uv(rear),up:uv(side),down:uv(side),
    west:uv(side),east:uv(side)},rotation ? {rotation} : {}));
}
function bar(center, dimensions, front, side, angle=0, rear=side) {
  const bounds = sign => center.map((v,i)=>+(v+sign*dimensions[i]/2).toFixed(4));
  part(bounds(-1),bounds(1),front,side,rear,
    angle ? {origin:center,axis:'z',angle} : undefined);
}
// The south faces are the front in the GUI and the lens frame's physical front.
for (const cx of [4.85,11.15]) {
  // Staggered layers cut the four corners without a transparent-polygon pass.
  bar([cx,8.15,10.95],[3.23,2.75,.9],'lens','glassEdge',0,'graphite');
  bar([cx,8.15,10.89],[2.49,3.48,.92],'lens','glassEdge',0,'graphite');
  for (const sign of [-1,1]) {
    bar([cx,8.15 + sign * 1.74,10.9],[2.86,.58,1.35],sign > 0 ? 'bevel':'copper','dark');
    bar([cx + sign * 1.88,8.15,10.9],[.58,2.02,1.35],'copper','dark');
    for(const vertical of [-1,1]){
      bar([cx+sign*1.53,8.15+vertical*1.37,10.9],[1.08,.63,1.35],
        vertical > 0 ? 'bevel':'copper','dark',-45*sign*vertical);
    }
  }
  bar([cx-.52,8.91,11.43],[.70,.20,.14],'glassEdge','lens',22.5);
}
bar([8,8.08,10.43],[2.45,.6,1.42],'buckle','dark');
bar([8,8.9,10.57],[1.26,1.20,1.5],'bevel','copper',45);
bar([8,8.9,11.41],[.59,.59,.2],'jewel','glassEdge',45);
for (const side of [-1,1]) {
  const x=8+side*5.45;
  bar([x,8.08,9.98],[.92,.88,1.76],'buckle','copper');
  bar([8+side*5.58,8.09,6.06],[.56,.76,7.17],'leatherEdge','leather');
  bar([8+side*5.50,7.83,2.37],[.58,1.13,1.43],'leather','leatherEdge');
  bar([8+side*5.72,8.09,6.65],[.36,1.01,1.15],'buckle','copper',0,'dark');
}
bar([8,7.92,1.88],[11.2,.62,.60],'leather','leatherEdge',0,'leather');
const hand=pose([-10,-21,7],[-1.6,3.2,.6],.47);
out.model('item','mana_goggles',{
  gui_light:'side',textures:{surface,particle:surface},
  display:{
    gui:pose([13,-16,-12],[0,0,0],.98),
    ground:pose([11,-5,-8],[0,2.7,0],.5),
    fixed:pose([0,180,0],[0,0,0],.95),
    firstperson_righthand:hand,firstperson_lefthand:hand,
    thirdperson_righthand:pose([6,71,5],[0,2.8,.8],.56),
    thirdperson_lefthand:pose([6,71,5],[0,2.8,.8],.56),
    // The vanilla CustomHeadLayer rotates the camera-facing item model.
    // A fitted face offset and the explicit context render the wearable native.
    head:pose([0,180,0],[0,.28,-5.7],[1.25,1.04,1.29]),
  },elements:pieces,
});
