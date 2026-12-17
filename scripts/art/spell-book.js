// Closed travel codex. North is the blind-stamped back, south the compass face.
// The hand-painted boards, spine/page strip and hardware each use native 16px UV space.
const ink = {
  '.':'201d29', k:'292733', i:'33303e', l:'403d4a', s:'514958', h:'675866',
  b:'6e3b32', c:'985638', d:'cb8555', g:'eeb573', t:'f6d79a',
  o:'92724f', a:'b79365', p:'d4bb89', w:'e9d4a1', f:'f7e5bb',
  m:'48315f', v:'6c5399', u:'ab91d2', j:'deccf8',
};
const fill = c => Array.from({length:16}, () => Array(16).fill(c));
function rect(map, x, y, w, h, c) {
  for (let j=y;j<y+h;++j) for(let i=x;i<x+w;++i) map[j][i]=c;
}
function stamp(map, x, y, rows) {
  rows.forEach((row,j)=>[...row].forEach((c,i)=>{if(c!==' ')map[y+j][x+i]=c;}));
}
function board(front) {
  const map=fill('k');
  rect(map,0,0,12,16,'l'); rect(map,0,1,12,15,'i'); rect(map,1,2,10,13,'k');
  rect(map,1,1,10,1,'c'); rect(map,1,14,10,1,'b');
  for (let y=1;y<15;++y) {map[y][1]=y%3===0?'b':'c'; map[y][10]=y%3===0?'k':'b';}
  for(const x of [1,10]) for(const y of [1,14]) {
    map[y][x]='g';map[y+(y===1?1:-1)][x]='d';map[y][x+(x===1?1:-1)]='d';
  }
  // A north-pointing brass compass; two-tone diamond, dark recessed socket.
  if(front) stamp(map,2,2,[
    '    g   ',
    '   dt   ',
    '  cgbd  ',
    ' dgtkcd ',
    ' gd.umdc',
    'ctkjuvbg',
    ' gdvvmbc',
    ' cdikbc ',
    '  bddc  ',
    '   cg   ',
    '    d   ',
  ]);
  else stamp(map,2,4,[
    '   ll   ',
    '  l  l  ',
    ' l    l ',
    'l  dc  l',
    'l  bd  l',
    ' l    l ',
    '  l  l  ',
    '   ll   ',
  ]);
  return map;
}
const trim = fill('k');
// Four-pixel strips: leather spine, page edges, hammer-marked copper, ribbon.
for(let y=0;y<16;y++){
  stamp(trim,0,y,[['.lsi','.sli','.lsi','.hli'][y%4]]);
  stamp(trim,4,y,[['awpa','pwpo','awwa','pfpa','pwpo'][y%5]]);
  stamp(trim,8,y,[['cgdc','dtdb','cgdb','cdcb'][y%4]]);
  stamp(trim,12,y,[['mvum','mvvm','muvm','mvvv'][y%4]]);
}
stamp(trim,0,6,['.cd.','.gt.','.cd.','.bc.']);
for(const y of [0,15])stamp(trim,4,y,['oaao']);
const atlas = {cover:board(true),back:board(false),trim};
// Encoded as unfiltered RGBA so the native mip chain is deterministic.
function png(map) {
  const uint = x => [x>>>24,(x>>>16)&255,(x>>>8)&255,x&255];
  function chunk(kind,data) {
    const body=[...[...kind].map(c=>c.charCodeAt(0)),...data];
    let crc=-1;
    for(const byte of body){crc^=byte;for(let k=0;k<8;++k)crc=(crc>>>1)^((crc&1)?0xedb88320:0);}
    return [...uint(data.length),...body,...uint(~crc)];
  }
  const raw=map.flatMap(row=>[0,...row.flatMap(c=>{
    const value=parseInt(ink[c],16);
    return [(value>>>16)&255,(value>>>8)&255,value&255,255];
  })]);
  let a=1,b=0;for(const i of raw){a=(a+i)%65521;b=(b+a)%65521;}
  const deflated=[120,1,1,raw.length&255,raw.length>>8,(~raw.length)&255,((~raw.length)>>8)&255,...raw,...uint((b<<16)|a)];
  return [137,80,78,71,13,10,26,10,...chunk('IHDR',[...uint(16),...uint(16),8,6,0,0,0]),...chunk('IDAT',deflated),...chunk('IEND',[])];
}
const elements=[];
const uv=(u,v,U,V,texture='trim',rotation=0)=>({texture:'#'+texture,uv:[u,v,U,V],...(rotation?{rotation}:{})});
const leather=uv(0,1,4,4), copper=uv(8,0,12,4), edge=uv(8,3,12,4), gold=uv(9,1,10,2), binding=uv(0,0,4,16);
const paper=uv(4,0,8,16), grain=uv(4,0,8,12,'trim',90), strip=uv(12,0,16,5);
function box(name,from,to,base,sides={}){
  const faces={};
  for (const side of ['north','south','west','east','up','down']) {
    const face = Object.hasOwn(sides,side)?sides[side]:base;
    if (face) faces[side]=face;
  }
  elements.push({name,from,to,faces});
}
box('Blind stamped lower board',[3.5,1.75,6],[13.5,15,6.75],leather,
    {north:uv(0,0,12,16,'back'),west:null});
box('Sewn signatures',[3.5,2.2,6.75],[13,14.55,9.25],paper,
    {west:null,up:grain,down:grain,south:null,north:null});
box('Compass board',[3.5,1.75,9.25],[13.5,15,10],leather,
    {south:uv(0,0,12,16,'cover'),west:null});
box('Rounded spine waist',[2.25,1.75,5.9],[3.5,15,10.1],binding,{up:leather,down:leather});
for(const [name,y] of [['Foot',3.12],['Head',12.65]]) {
  box(name+' binding ring',[2,y,5.64],[3.83,y+1,10.36],copper,
      {south:uv(8,0,11,2),up:edge,down:edge});
}
for(const [name,y] of [['Foot',1.56],['Head',13.98]]) {
  box(name+' corner shoe',[12.25,y,9.1],[13.7,y+1.2,10.18],copper,{up:edge,down:edge});
  box(name+' back shoe',[12.25,y,5.82],[13.7,y+1.2,6.9],copper,{up:edge,down:edge});
}
box('Fore-edge strap',[13,7.25,6.91],[13.7,9.65,9.09],leather,{west:null});
box('Spring clasp',[13.5,7.38,5.82],[14,9.52,10.27],copper,{up:edge,down:edge});
box('Clasp tongue',[11.38,7.38,10],[13.5,9.52,10.27],copper,{north:null,east:null,up:edge,down:edge});
box('Hammered pin',[11.73,8.02,10.27],[12.6,8.9,10.56],edge,{south:gold,north:null});
box('Bookmark',[8.8,0.67,7.62],[10.3,2.2,8.03],strip,{up:null});
box('Bookmark fold',[8.8,0.25,7.62],[9.54,0.67,8.03],uv(12,1,14,3),{up:null});
// Low-set square amethyst, turned on its point over the printed socket.
box('Inlaid lodestone',[8.04,7.85,10],[9.65,9.46,10.31],uv(12,1,14,3),
    {north:null,south:uv(12,0,16,3)});
elements[elements.length-1].rotation={origin:[8.845,8.655,10],axis:'z',angle:45};
const pose=(rotation,translation,s)=>({rotation,translation,scale:[s,s,s]});
const model={
  gui_light:'side',
  textures:{particle:'vector_regnum:item/spell_book_foundry_cover',...Object.fromEntries(Object.keys(atlas).map(key=>[key,'vector_regnum:item/spell_book_foundry_'+key]))},
  display:{
    gui:pose([19,-27,-9],[0,.08,0],.94),
    ground:pose([9,0,-9],[0,3,0],.49),
    fixed:pose([0,180,0],[0,0,0],.92),
    head:pose([0,180,0],[0,13,7],.9),
    firstperson_righthand:pose([-8,-23,8],[-1.6,3.55,.8],.5),
    firstperson_lefthand:pose([-8,-23,8],[-1.6,3.55,.8],.5),
    thirdperson_righthand:pose([8,74,6],[0,3.1,1.1],.55),
    thirdperson_lefthand:pose([8,74,6],[0,3.1,1.1],.55)
  },
  elements
};

// Keep each face together when reviewing geometry diffs.
const modelJson=JSON.stringify(model,null,2)
  .replace(/\[\n\s+([\d.\-,\s]+?)\n\s+]/g,(_,body)=>'['+body.replace(/\s+/g,' ')+']')
  .replace(/\{\n\s+"texture": "([^"]+)",\n\s+"uv": (\[[^\]]+])(?:,\n\s+"rotation": (\d+))?\n\s+}/g,
    (_,texture,area,angle)=>'{"texture": "'+texture+'", "uv": '+area+(angle?', "rotation": '+angle:'')+'}');
const fs=require('node:fs'), path=require('node:path');
const root=path.resolve(process.env.VECTOR_REGNUM_ART_OUTPUT || path.join(__dirname,'../..'),
                        'src/main/resources/assets/vector_regnum');
for (const dir of ['textures/item','models/item']) fs.mkdirSync(path.join(root,dir),{recursive:true});
for (const [key,surface] of Object.entries(atlas))
  fs.writeFileSync(path.join(root,'textures/item/spell_book_foundry_'+key+'.png'),Buffer.from(png(surface)));
fs.writeFileSync(path.join(root,'models/item/spell_book.json'),modelJson+'\n');
