'use strict';
// A figure-eight skein: plain string twisted with violet mana, tied by a turn of copper wire.
// Flat like vanilla string, so it needs no model geometry of its own.
const {Tile, writer} = require('./kit');
const out = writer();
const clear = '00000000';
const skein = new Tile(clear).rows(0, 0, [
  '                ',
  '         ssss   ',
  '       ssppppd  ',
  '      spppmmppd ',
  '      spmmvvmpd ',
  '     spmvk kvpd ',
  '     spmvkkvmpd ',
  '      spmbBmpd  ',
  '     sspBbmpd   ',
  '   ssppmcbvd    ',
  '  sppmmvpdkv    ',
  ' sppmvkvmpd v   ',
  ' spmvk vmpd m   ',
  ' spmvvvmpd  v   ',
  ' dppmmppd  m    ',
  '  ddddddd       ',
], {s: 'paper', p: 'paperEdge', d: 'darkPaper', m: 'amethystEdge', v: 'amethyst', k: 'amethystShadow',
  c: 'darkCopper', b: 'copper', B: 'brass'});
const layer0 = out.tile('item', 'mana_thread_foundry', skein);
out.model('item', 'mana_thread', {parent: 'minecraft:item/generated', textures: {layer0}});
