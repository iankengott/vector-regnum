'use strict';
// A plain poured bar in grey. The game tints it by the metals in it and by its heat.
// Flat like vanilla ingots, so it needs no model geometry of its own.
const {Tile, writer} = require('./kit');
const out = writer();
const bar = new Tile('00000000').rows(0, 0, [
  '                ',
  '                ',
  '                ',
  '          eeee  ',
  '       eeehhhhe ',
  '    eeehhhhhhlme',
  '  eehhhhhhllllme',
  ' ehhhhllllllllme',
  ' elllllsllllmmde',
  ' emlllllllmmdde ',
  ' emmllslmmddee  ',
  ' edmmmmmddee    ',
  '  edddddee      ',
  '   eeeee        ',
  '                ',
  '                ',
], {e: '4a4a4a', h: 'ffffff', l: 'd6d6d6', m: 'a8a8a8', d: '7a7a7a', s: 'c2c2c2'});
const layer0 = out.tile('item', 'alloy_ingot_foundry', bar);
// The second layer is lit by itself. The game gives it the colour and strength of the metal's own glow.
out.model('item', 'alloy_ingot', {
  parent: 'minecraft:item/generated',
  loader: 'neoforge:item_layers',
  textures: {layer0, layer1: layer0},
  neoforge_data: {layers: {1: {block_light: 15, sky_light: 15}}},
});
