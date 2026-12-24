'use strict';
// What finger, open-hand and orb casters use. Flat items, and paint for the sleeve that every player model has.
const {Tile, writer} = require('./kit');
const out = writer();
const clear = '00000000';
const flat = (id, texture, more) => out.model('item', id, {parent: 'minecraft:item/generated', textures: {layer0: out.tile('item', id + '_foundry', texture)}, ...more});

// The band is grey and takes the colour of its metal. The stone is a second, untinted layer.
const band = new Tile(clear).rows(0, 0, [
  '                ', '                ', '                ', '                ',
  '      hhhh      ', '    hhl  lhe    ', '   hl      le   ', '   hl      me   ',
  '   hl      me   ', '   el      me   ', '   el      me   ', '   eml    mde   ',
  '    emmmmmde    ', '     eedde      ', '                ', '                ',
], {e: '5a5a5a', h: 'ffffff', l: 'd6d6d6', m: 'a8a8a8', d: '7a7a7a'});
const stone = new Tile(clear).rows(0, 0, [
  '                ', '      kkkk      ', '     kwvak      ', '     kvaak      ',
  '     kaask      ', '      kkk       ',
], {k: 'soot', w: 'eed8ff', v: 'amethystEdge', a: 'amethyst', s: 'amethystShadow'});
out.model('item', 'casting_ring', {parent: 'minecraft:item/generated', textures: {
  layer0: out.tile('item', 'casting_ring_band_foundry', band), layer1: out.tile('item', 'casting_ring_stone_foundry', stone)}});
// Four crowned bands, their chains, and the jewel on the back of the hand.
const links = new Tile(clear).rows(0, 0, [
  '                ', '    d      d    ', '   hl  d   hl   ', '   hl  hl  hl d ',
  ' d mm  hl  mm hl', ' hlem  mm  me hl', ' hl d  em  d  mm', ' mm  d  d d  dem',
  ' em  ed d de d  ', '  d   edhld  de ', '   de hllmd e   ', '     dhl  md    ',
  '      ml  me    ', '      emmmd     ', '     d eed d    ', '    ed      de  ',
], {e: '5a5a5a', h: 'ffffff', l: 'd6d6d6', m: 'a8a8a8', d: '7a7a7a'});
const jewel = new Tile(clear).rows(8, 10, [' k ', 'wa', 'vs'], {k: 'amethystEdge', w: 'eed8ff', v: 'amethystEdge', a: 'amethyst', s: 'amethystShadow'});
out.model('item', 'linked_rings', {parent: 'minecraft:item/generated', textures: {
  layer0: out.tile('item', 'linked_rings_band_foundry', links), layer1: out.tile('item', 'linked_rings_stone_foundry', jewel)}});

flat('casting_gloves', new Tile(clear).rows(0, 0, [
  '                ', '     kk kk      ', '    kLlkLlkk    ', '    kLlkLlkLk   ',
  '    kLlkLlkLk   ', '  kkkLlkLlkLk   ', ' kLlkLlLlLlLk   ', ' kLlkLvLlvLlk   ',
  ' kLllLlvvLllk   ', '  kLlLlvvLllk   ', '   kLLvLlvLdk   ', '    kLlLlLdk    ',
  '    kbBbBbck    ', '    kLlLlldk    ', '    kddddddk    ', '     kkkkkk     ',
], {k: 'soot', L: '8a5a3a', l: '744a30', d: '573524', v: 'amethystEdge', b: 'copper', B: 'brass', c: 'darkCopper'}));

flat('casting_orb', new Tile(clear).rows(0, 0, [
  '                ', '     eeeeee     ', '   eegggggge    ', '  egwwggggGge   ',
  '  gwwgggGGGGe   ', ' egwgggvaGGGde  ', ' eggggvwaaGGde  ', ' egggvvaasGGde  ',
  ' egggvaaasGGde  ', ' eggGGaasGGdde  ', '  gGGGGsGGGde   ', '  eGGGGGGGdde   ',
  '   eddGGddde    ', '    ceeeeec     ', '    bBBBBbc     ', '                ',
], {e: '6f8296', g: 'b9d2e080', G: '7f9db080', d: '55708499', w: 'ffffffd0', v: 'eed8ff', a: 'amethystEdge', s: 'amethyst',
  b: 'copper', B: 'brass', c: 'darkCopper'}), {display: {
  // A ball looks the same from every side, so it always turns its face to whoever holds it.
  firstperson_righthand: {rotation: [0, 0, 0], translation: [0, 3.4, 0], scale: [.42, .42, .42]},
  firstperson_lefthand: {rotation: [0, 0, 0], translation: [0, 3.4, 0], scale: [.42, .42, .42]},
  thirdperson_righthand: {rotation: [0, 0, 0], translation: [0, 4, 1], scale: [.6, .6, .6]},
  thirdperson_lefthand: {rotation: [0, 0, 0], translation: [0, 4, 1], scale: [.6, .6, .6]},
}});

// Rows 11 to 15 of an arm are the hand. The right sleeve starts at (40, 32) and the left one at (48, 48).
const skin = () => new Tile(clear, 64);
const gloves = skin();
for (const [left, top] of [[40, 32], [48, 48]]) {
  gloves.rect(left, top + 11, 16, 5, '744a30').rect(left, top + 11, 16, 1, 'copper').rect(left, top + 12, 16, 1, '573524');
  for (let x = 0; x < 16; x += 2) gloves.put(left + x, top + 13 + (x / 2) % 2, 'amethystEdge');
  gloves.rect(left + 7, top, 5, 4, '8a5a3a');
}
out.tile('entity', 'casting_gloves', gloves);
// The rings themselves are shapes. Three swatches side by side: metal, metal in shadow and the stone.
const metal = new Tile(clear, 32);
for (let y = 0; y < 8; y++) for (let x = 0; x < 8; x++) {
  const edge = x === 0 || y === 0, foot = x === 7 || y === 7;
  metal.put(x, y, edge ? 'ffffff' : foot ? '9a9a9a' : (x * 3 + y * 5) % 7 === 0 ? 'c4c4c4' : 'dadada');
  metal.put(8 + x, y, edge ? 'a0a0a0' : foot ? '4c4c4c' : (x + y * 3) % 5 === 0 ? '686868' : '7c7c7c');
  metal.put(16 + x, y, x + y < 4 ? 'eed8ff' : x + y < 7 ? 'amethystEdge' : x + y < 12 ? '8a6cc0' : 'amethyst');
}
out.tile('entity', 'casting_rings', metal);
// The same ring as a stripe, for arms that a resource pack shapes without fingers. One finger wide, on the outer edge of the hand, seen from the front, the side and the back.
const ring = skin();
for (const [left, top] of [[40, 32], [48, 48]]) ring.rect(left + 4, top + 14, 2, 1, 'ffffff').rect(left + 3, top + 14, 1, 1, 'd6d6d6').put(left + 5, top + 14, 'a8a8a8');
out.tile('entity', 'casting_ring', ring);
