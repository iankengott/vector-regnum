'use strict';
// Single-use rolled parchment. The coiled ends are part of the baked geometry, not billboard layers.
const {Tile, face, solid, pose, writer} = require('./kit');
const out=writer();
const wrap=new Tile('paper').rect(0,0,16,1,'paperEdge').rect(0,15,16,1,'darkPaper')
  .rows(0,0,[
    'a d           aa',
    'a  w           a',
    'a    w         a',
    'a         d    a',
    'a   w         da',
    'a       w      a',
    'a ww        w  a',
    'a          w   a',
    'a        w  w  a',
    'a    w         a',
    'a         d   da',
    'a            d a',
    'a     w        a',
    'a    w         a',
    'a       w    aaa',
    'a aaaaaaaaaaaaaa',
  ],{a:'darkPaper',w:'paperEdge',d:'b69c70'});
const coil = new Tile('darkPaper')
  .rows(1,1,[
    '    PPPPPP    ',
    '  PPwwwwwwPP  ',
    ' PPwwwppwwwPP ',
    ' PPwppppppwPP ',
    'PPwpdddddpwwPP',
    'PPwpdwwwwdpwPP',
    'PPwpdwAdddpwPP',
    'PPwpdwAAwdpwPP',
    'PPwpdwwwwdpwPP',
    'PPwppddddppwPP',
    ' PPwppppppwPP ',
    ' PPwwwwwwwwPP ',
    '  PPwwwwwwPP  ',
    '    PPPPPP    ',
  ],{P:'paperEdge',w:'paper',p:'c1a173',d:'856746',A:'433529'});
const seal=new Tile('darkCopper').rect(0,0,16,2,'copper').rect(0,2,16,12,'brightCopper')
  .rect(0,2,16,1,'brass').rect(0,13,16,1,'copper').rect(2,3,1,10,'brass')
  .rect(13,3,1,10,'copper').rows(4,4,[
    '  cbbc  ',
    ' cdttdc ',
    'cdtbbtdc',
    'bdtbbtdb',
    'bdtdbtdb',
    'cdtbbtdc',
    ' cddddc ',
    '  cbbc  ',
  ],{c:'darkCopper',b:'amethystShadow',d:'copper',t:'brass'});
const textures={wrap:out.tile('item','spell_scroll_foundry_wrap',wrap),coil:out.tile('item','spell_scroll_foundry_coil',coil),seal:out.tile('item','spell_scroll_foundry_seal',seal)};
textures.particle=textures.wrap;
const elements=[];
const box=(name,from,to,material,custom={})=>{
  const faces=Object.fromEntries(['north','south','west','east','up','down'].map(dir=>[dir,material]));
  for(const [dir,value] of Object.entries(custom)) if(value)faces[dir]=value;else delete faces[dir];
  elements.push(solid(from,to,faces,{name}));
};
const wrapFace=face('wrap',[0,0,16,6]), underside=face('wrap',[0,9,16,16]);
const roll=(x0,x1,y0,y1,z0,z1,name,area)=>{
  box(name,[x0,y0,z0],[x1,y1,z1],wrapFace,{
    east:face('coil',area),west:face('coil',area),down:underside,
  });
};
// Five fitted horizontal signatures create a stepped cross-section. UV slices meet at the seams.
roll(1.6,14.4,5.28,5.96,6.12,9.88,'Bottom rolled layer',[3,13,13,15]);
roll(1.48,14.52,5.96,6.83,5.54,10.46,'Lower shoulders',[1.5,11,14.5,13]);
roll(1.33,14.67,6.83,9.17,5.18,10.82,'Wide roll waist',[1,5,15,11]);
roll(1.48,14.52,9.17,10.04,5.54,10.46,'Upper shoulders',[1.5,3,14.5,5]);
roll(1.6,14.4,10.04,10.72,6.12,9.88,'Top rolled layer',[3,1,13,3]);
box('Loose folded leading edge',[2.32,6.96,10.82],[14.03,9.35,11.1],
    face('wrap',[0,4,16,11]),{north:null,up:face('wrap',[0,0,16,3]),down:underside});
box('Rolled lip at leading edge',[2.32,6.71,10.95],[14.03,7.13,11.39],
    face('wrap',[0,13,16,16]),{up:face('wrap',[0,1,16,4])});
const band=face('seal',[0,0,16,4]), bandEdge=face('seal',[1,0,4,5]);
box('Single breakable band top',[7.11,10.72,5.89],[9.55,11.01,10.11],band,{down:null,east:bandEdge,west:bandEdge});
box('Single breakable band front',[7.11,5.92,10.82],[9.55,9.66,11.28],band,{north:null,east:bandEdge,west:bandEdge});
box('Band upper front bend',[7.11,9.66,9.87],[9.55,10.75,10.72],band,{north:null,down:null,east:bandEdge,west:bandEdge});
box('Single breakable band back',[7.11,5.94,4.88],[9.55,9.69,5.22],band,{south:null,east:bandEdge,west:bandEdge});
box('Band upper rear bend',[7.11,9.69,5.26],[9.55,10.75,6.05],band,{south:null,down:null,east:bandEdge,west:bandEdge});
box('Band lower front bend',[7.11,5.26,9.86],[9.55,5.92,11.13],band,{north:null,east:bandEdge,west:bandEdge});
box('Band lower rear bend',[7.11,5.26,5.04],[9.55,5.94,6.16],band,{south:null,east:bandEdge,west:bandEdge});
box('Band underside',[7.11,5.01,6.06],[9.55,5.28,9.95],band,{up:null,east:bandEdge,west:bandEdge});
box('Stamped one-use seal',[7.28,6.77,11.28],[9.4,9.19,11.58],face('seal',[0,3,3,12]),{north:null,south:face('seal',[0,0,16,16])});
out.model('item','spell_scroll',{gui_light:'side',textures,display:{
  gui:pose([15,-29,36],[0,.3,0],1.0),
  ground:pose([2,-15,18],[0,3,0],.51),
  fixed:pose([0,180,23],[0,.12,0],.91),
  head:pose([0,180,20],[0,13,7],.86),
  firstperson_righthand:pose([-7,-27,32],[-1.85,3.55,.8],.49),
  firstperson_lefthand:pose([-7,-27,32],[-1.85,3.55,.8],.49),
  thirdperson_righthand:pose([8,66,45],[0,3,1],.54),
  thirdperson_lefthand:pose([8,66,45],[0,3,1],.54)
},elements});
