'use strict';
// Field instruments: carved analog face, a clear-aperture sight, and a bifurcated
// sounding fork. These are static shells; live measurements stay in game text.
const {Tile, face, solid, pose, writer} = require('./kit');
const out = writer();

const c = {
  '0':'181823', '1':'292733', '2':'403d4a', '3':'5d5966', '4':'817789',
  x:'4a3030', a:'713e34', b:'985638', d:'cb8555', e:'e6a667', h:'ffcf8a',
  p:'d4bb89', w:'f3dfb4', i:'ae8c62', v:'45355f', m:'6c5399', l:'ab91d2', o:'ddd0f3',
  t:'386265', g:'6baaa1', s:'b7e0ce',
};

// Each atlas has a unique top panel. The bottom six rows hold shaped metal,
// side, trim and edge swatches. Lines on the handgrip are deliberately broad.
function stock() {
  return new Tile('basalt').rows(0,10,[
    'hhheeeed44333322',
    'edddebba33222110',
    'dbbbbbba22111110',
    'baaaaaxx11000000',
    'ppwwwipilmovtgss',
    'iiipppiivmlmgtsg',
  ],c);
}
const u = {
  gold:[0,10,7,12], metal:[0,10,8,14], band:[1,11,7,13], bronze:[0,12,8,14],
  trim:[0,10,4,11], shadow:[5,12,8,14], black:[11,12,15,14], steel:[8,10,16,14],
  dark:[10,11,16,14], light:[2,14,5,15], clay:[0,15,5,16],
  lilac:[8,14,11,16], violet:[8,15,11,16], green:[12,14,16,16], glass:[13,14,16,15],
  grip:[11,0,16,10], back:[0,0,10,10],
};

// The model's south face points at the reader. On turned pieces, narrow side
// strips are sampled separately so the broad front illustration is not tiled.
function shape(list, lo, hi, front, side=front, back=side, opts={}) {
  const tex = tile => face('surface', Array.isArray(tile) ? tile : u[tile]);
  const faces = {south:tex(front), north:tex(back), up:tex(side), down:tex(side),
    west:tex(side), east:tex(side)};
  list.push(solid(lo,hi,faces,opts));
}
function bar(list, center, size, front, side, angle=0, back=side) {
  const corner = sign => center.map((x,i)=>+(x+sign*size[i]/2).toFixed(4));
  const rotation = angle ? {rotation:{axis:'z',angle,origin:center}} : {};
  shape(list,corner(-1),corner(1),front,side,back,rotation);
}
function finish(id, tile, elements, gui, hand, carry) {
  const surface = out.tile('item',id+'_foundry',tile);
  out.model('item',id,{
    gui_light:'side',textures:{surface,particle:surface},display:{
      gui,
      ground:pose([6,-11,carry],[0,2.6,0],.46),
      fixed:pose([0,180,0],[0,0,0],.91),
      firstperson_righthand:hand,firstperson_lefthand:hand,
      thirdperson_righthand:pose([5,72,3],[0,3.1,1.1],.56),
      thirdperson_lefthand:pose([5,72,3],[0,3.1,1.1],.56),
    },elements,
  });
}

function meter() {
  const tile = stock().rows(0,0,[
    'bdehhheeab0a221a',
    'dpw1111wpa0b311b',
    'ew1pwipw1p0d222d',
    'h1pwwiwwp10a211a',
    'e1wwpwpwp10b211b',
    'd1iwpwppi10d222d',
    'b1wppppip10a211a',
    'ap1ppppi1i0b311b',
    'xai1111iaa0d222d',
    'xabbddbbax0a211a',
  ], c);
  const parts=[];
  // Inset pleated grips, beveled foot, keystone and guarded pressure crown.
  shape(parts,[6,1,6.5],[10,7,9.5],'grip','dark','grip');
  shape(parts,[5.7,.5,6.25],[10.3,1.5,9.75],'metal','bronze');
  shape(parts,[5.7,5.5,6.25],[10.3,6.75,9.75],'gold','metal');
  shape(parts,[5.15,6.35,6],[10.85,7,10],'steel','dark');
  shape(parts,[6.9,13.65,7],[9.1,15.45,9],'metal','bronze');
  shape(parts,[6.5,14.75,6.75],[9.5,15.55,9.25],'gold','band');
  // The removable dial sits on a broad scroll-case back.
  shape(parts,[4.45,7,6],[11.55,14,10],'back','metal','steel');
  shape(parts,[3.85,7.7,6.35],[4.45,13.3,9.65],'band','bronze');
  shape(parts,[11.55,7.7,6.35],[12.15,13.3,9.65],'band','bronze');
  shape(parts,[4.85,13.6,9.5],[11.15,14.25,10.25],'trim','metal');
  shape(parts,[4.85,6.75,9.5],[11.15,7.4,10.25],'bronze','band');
  for (const x of [4.47,11.53]) bar(parts,[x,10.5,9.98],[.65,5.9,.48],'metal','bronze');
  // A static index with a jewel pivot, not an animated quantity or fill level.
  bar(parts,[8.48,10.33,10.14],[.52,3.85,.25],'black','dark',-22.5);
  bar(parts,[8,9.14,10.42],[1.24,1.24,.4],'lilac','gold',45);
  bar(parts,[8,9.14,10.7],[.46,.46,.2],'trim','metal',45);
  shape(parts,[11.85,9.1,7.05],[12.85,10.9,8.95],'metal','gold');
  bar(parts,[8,3.52,9.67],[1.35,1.35,.34],'bronze','gold',45);
  finish('mana_meter',tile,parts,pose([12,-20,-19],[0,.2,0],.98),
    pose([-8,-17,7],[-1.5,3.2,.6],.475),-15);
}

function lens() {
  const tile=stock().rows(0,0,[
    'hheeeeeddh01d331',
    'edbbbbbbae02b221',
    'dbbaaaxxad01b211',
    'aaxxxxxxxa02d321',
    'ssggggtggs01b211',
    'ggtttttttg02b211',
    '114321123101d321',
    '223211123202b211',
    '011100011101b221',
    '000000000002d331',
  ],c);
  const parts=[];
  // Four flats and four mitred bars circumscribe a true empty aperture.
  const ring=[0,0,10,4], bevel=[0,4,10,6], channel=[0,6,10,10];
  const X=7.4, Y=10.1, R=4.55, A=3.218;
  for (const s of [-1,1]) {
    bar(parts,[X,Y+s*R,8],[4.06,1.52,2.3],ring,'bronze',0,channel);
    bar(parts,[X+s*R,Y,8],[1.52,4.06,2.3],ring,'bronze',0,channel);
    bar(parts,[X,Y+s*(R-.63),9.16],[3.1,.38,.25],bevel,'green');
    bar(parts,[X+s*(R-.63),Y,9.16],[.38,3.1,.25],bevel,'green');
    for(const t of [-1,1]) {
      bar(parts,[X+s*A,Y+t*A,8],[4.34,1.52,2.18],ring,'bronze',-45*s*t,channel);
    }
  }
  // Two cool refraction studs and a top calibration bead. No glass plane:
  // reading through the hole works in the opaque, non-shader render path.
  for(const s of [-1,1]) {
    bar(parts,[X+s*R,Y,9.24],[1.42,1.42,.54],'steel','metal',45);
    bar(parts,[X+s*R,Y,9.59],[.85,.85,.23],'glass','green',45);
  }
  bar(parts,[X,14.85,9.25],[1.25,.8,.45],'light','gold');
  bar(parts,[9.18,5.35,8],[3.1,1.44,2.8],'metal','band',22.5);
  bar(parts,[10.23,3.05,8],[2.02,4.45,2.16],'grip','dark',22.5,'grip');
  bar(parts,[11,1.14,8],[2.48,.93,2.54],'gold','bronze',22.5);
  bar(parts,[9.4,5.4,9.51],[.87,.87,.32],'green','dark',45);
  finish('resonance_lens',tile,parts,pose([8,-10,9],[0,-.12,0],.966),
    pose([-7,-15,7],[-1.3,3.1,.4],.455),15);
}

function detector() {
  const tile=stock().rows(0,0,[
    'wpppipwppi012321',
    'wpppipwppi012211',
    'wpppipwppi0ddbbb',
    'wpppipwppi012211',
    'wpppipwppi012211',
    'wpppipwppi0ddbbb',
    'ipppiiwppi012211',
    'ibbbiiwppi012211',
    '33110011000ddbbb',
    '2233112211012321',
  ],c);
  const parts=[];
  // Thick lower ferrule, two socketed ceramic prongs, dark rear resonator.
  bar(parts,[8,3.23,8],[2.78,5.15,2.65],'grip','dark',0,'grip');
  bar(parts,[8,.91,8],[3.35,.92,3.14],'metal','bronze');
  bar(parts,[8,5.62,8],[3.66,1.26,3.18],'metal','bronze');
  bar(parts,[8,6.87,8],[7.94,1.56,2.82],'steel','dark',0,'bronze');
  bar(parts,[8,7.62,8],[5.9,.78,2.95],'bronze','metal');
  for(const s of [-1,1]) {
    const x=8+3.26*s;
    bar(parts,[x,7.76,8],[2.65,2.38,3.25],'metal','bronze');
    bar(parts,[x,8.7,8],[2.84,.65,3.53],'gold','band');
    bar(parts,[x,11.93,8],[1.78,5.82,1.95],[0,0,5,8],'clay',0,[5,0,10,8]);
    bar(parts,[x,14.54,8],[2.26,.85,2.38],'bronze','band');
    bar(parts,[x,15.16,8],[1.92,.52,2.03],'light','clay');
    bar(parts,[x,7.6,9.77],[.94,.94,.4],'dark','gold',45);
  }
  bar(parts,[8,7.03,9.56],[2.49,2.49,.57],'metal','shadow',45);
  bar(parts,[8,7.03,10.02],[1.69,1.69,.46],'lilac','violet',45);
  bar(parts,[7.8,7.23,10.31],[.53,.53,.15],'light','lilac',45);
  bar(parts,[8,3.7,6.56],[1.4,2.9,.36],'dark','steel',0,'metal');
  finish('thaumometer',tile,parts,pose([11,-17,-15],[0,0,0],.962),
    pose([-9,-19,3],[-1.28,3.2,.5],.47),-9);
}

meter();
lens();
detector();
