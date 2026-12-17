'use strict';
// Broad, indexed teaching folio. This tool writes only the model and original 16px sheets.
const {Tile, face, solid, pose, writer} = require('./kit');
const out = writer();
const cover = new Tile('middleStone').rect(0,0,16,1,'polish')
  .rect(1,1,14,13,'copper').rect(2,2,12,11,'soot').rect(3,2,10,10,'paper')
  .rect(3,2,10,1,'paperEdge').rect(3,12,10,1,'darkPaper')
  .rows(3,3,[
    ' xx   xx  ',
    ' xg  xxx  ',
    ' xxx  x   ',
    '   x  x   ',
    '   xxxx   ',
    '   x xx   ',
    '  axxxg   ',
    '  axx     ',
    '   .. .   ',
  ],{x:'edgeStone',g:'copper',a:'amethystShadow','.':'darkPaper'})
  .rect(0,14,16,1,'soot').rect(2,15,12,1,'edgeStone').put(1,1,'brass').put(14,1,'brass');
const backing = new Tile('basalt').rect(1,0,14,1,'polish').rect(1,1,14,13,'middleStone')
  .rect(1,1,1,13,'darkCopper').rect(14,1,1,13,'copper').rect(1,14,14,1,'soot')
  .rows(5,5,[' bb  ',' bcb ',' bcb ','  bb '],{c:'brightCopper',b:'darkCopper'});
const trim = new Tile('middleStone');
for (let i=0;i<16;i++) {
  trim.rect(0,i,4,1,['paper','darkPaper','paperEdge','paper'][i%4]);
  trim.rect(4,i,4,1,['middleStone','edgeStone','edgeStone','basalt'][i%4]);
  trim.rect(8,i,4,1,['brightCopper','brass','copper','darkCopper'][i%4]);
  trim.rect(12,i,4,1,['amethyst','amethystEdge','amethystShadow','amethyst'][i%4]);
}
const textures={cover:out.tile('item','sigil_tome_foundry_cover',cover),back:out.tile('item','sigil_tome_foundry_back',backing),trim:out.tile('item','sigil_tome_foundry_trim',trim)};
textures.particle=textures.cover;
const paper=face('trim',[0,0,4,16]), spine=face('trim',[4,0,8,16]), buckle=face('trim',[8,0,12,5]);
const tab=face('trim',[12,0,16,7]), heel=face('trim',[8,0,12,16]);
const box=(name,from,to,edge,specific={})=>{
  const faces=Object.fromEntries(['north','south','west','east','up','down'].map(dir=>[dir,edge]));
  for(const [dir,value] of Object.entries(specific)) if(value)faces[dir]=value;else delete faces[dir];
  return solid(from,to,faces,{name});
};
const elements=[
  box('Rigid back platen',[2.2,2.35,4.9],[13.3,13.7,5.85],spine,{north:face('back',[0,0,16,16])}),
  box('Broad indexed leaves',[2.9,2.82,5.85],[12.92,13.26,10.4],paper,{north:null,south:null,west:null}),
  box('Diagram face',[2.2,2.35,10.4],[13.3,13.7,11.52],spine,{south:face('cover',[0,0,16,16])}),
  box('Square folded spine',[1.53,2.35,5.1],[2.55,13.7,11.34],spine,{east:null}),
  box('Spine bead heel',[1.35,2.35,5.2],[1.81,13.7,11.22],heel,{east:null}),
  box('Toe corner reinforcement',[11.88,2.19,10.24],[13.45,3.36,11.73],buckle),
  box('Head corner reinforcement',[11.88,12.65,10.24],[13.45,13.86,11.73],buckle),
  box('Higher index leaf',[12.92,9.8,8.76],[14.49,11.17,9.28],buckle,{west:null}),
  box('Middle index leaf',[12.92,7.46,7.62],[14.21,8.76,8.07],tab,{west:null}),
  box('Lower index leaf',[12.92,5.17,6.62],[14.31,6.44,7.12],buckle,{west:null}),
  box('Plain registration bar',[4.46,2.91,11.52],[7.46,3.63,11.75],heel,{north:null})
];
out.model('item','sigil_tome',{gui_light:'side',textures,display:{
  gui:pose([17,-27,-5],[0,.12,0],.92),
  ground:pose([16,-13,-7],[0,3,0],.46),
  fixed:pose([0,180,0],[0,0,0],.9),
  head:pose([0,180,0],[0,13,7],.83),
  firstperson_righthand:pose([-7,-24,6],[-1.75,3.55,.8],.48),
  firstperson_lefthand:pose([-7,-24,6],[-1.75,3.55,.8],.48),
  thirdperson_righthand:pose([8,70,5],[0,3,1],.52),
  thirdperson_lefthand:pose([8,70,5],[0,3,1],.52)
},elements});
