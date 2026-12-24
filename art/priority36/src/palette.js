'use strict';
// Shared colour ramps, dark to light. Every ramp has five steps so one painter can shade any material.
const RAMPS = {
  inkstone: ['1b1a26', '2b2936', '3d3b4b', '535064', '77738a'],
  basalt: ['16161d', '24232c', '33323d', '474551', '63606f'],
  palestone: ['54493f', '7d6f5c', 'a39478', 'c4b592', 'e6dab8'],
  slate: ['232b36', '35404e', '4b5968', '677787', '8fa0ac'],
  wood: ['25160f', '40271a', '5f3b28', '7f5337', 'a8754c'],
  root: ['26251a', '403c27', '5e5636', '80764a', 'a99e6c'],
  charwood: ['130f12', '221a1d', '35282a', '4d3a39', '6e5450'],
  bone: ['5f5140', '8d7c62', 'b8a685', 'd9caa7', 'f3ead0'],
  gold: ['4c2f18', '80521f', 'b37e31', 'dcae4e', 'f9e394'],
  copper: ['40211f', '6d3429', '9a553a', 'c98253', 'eebb80'],
  silver: ['373b4f', '5c627b', '8890a8', 'b9c1d1', 'eef3f6'],
  iron: ['1f2026', '34363f', '4f525d', '737783', 'a5a9b1'],
  // Grey on purpose: AlloyItem tints it.
  alloy: ['5a5a5e', '838387', 'aaaaae', 'cfcfd2', 'f6f6f8'],
  starcloth: ['141430', '1f2049', '2d2f68', '40448a', '666bb8'],
  mosscloth: ['1a2417', '29381f', '3c4f2c', '546b3b', '7b9557'],
  winecloth: ['260e18', '421424', '611f30', '832f40', 'ae5159'],
  nightcloth: ['0f0e19', '191826', '262536', '37354a', '524f69'],
  charcloth: ['151216', '231d22', '342b30', '493d41', '695a5b'],
  barkcloth: ['2a2016', '43331f', '5f4a2d', '7e653f', 'a58a5b'],
  linen: ['6d5b45', '97815f', 'bca47c', 'dbc99f', 'f3e8c8'],
  leather: ['27160f', '402519', '5e3925', '805335', 'a87650'],
  leaf: ['1d3216', '304f1f', '4a732c', '6f9c3f', 'a6cc65'],
  page: ['8e7954', 'b9a274', 'd9c696', 'ecdfb6', 'faf3d9'],
  wax: ['3f0d14', '6b1620', '96242b', 'c14239', 'ea7f63'],
  rope: ['4a3820', '70562f', '967644', 'b99a62', 'dcc48f'],
  amethyst: ['2e2050', '51398a', '7c5cc0', 'ae90e6', 'eadcff'],
  verdant: ['0f3a30', '1b6449', '35996a', '79d09a', 'd7f8d2'],
  ember: ['4c120d', '8f2b13', 'd25a1a', 'f7a13e', 'ffe99b'],
  starlight: ['26386a', '4467a8', '78a5dc', 'b4d8f5', 'f6feff'],
};
// One crystal ramp for every ManaAffinity the block states can hold.
const AFFINITY = {
  water: ['0d2a5c', '17509a', '2f86d0', '72bdf0', 'd6f3ff'],
  fire: RAMPS.ember,
  air: ['4e6f7c', '7fa5ae', 'aecfd2', 'd6ebe8', 'fbffff'],
  earth: ['37230f', '644119', '966929', 'c49a4b', 'eed596'],
  lightning: ['544a08', '94820f', 'd3bd22', 'f6e75c', 'ffffd8'],
  time: ['4a3213', '7f6030', 'b39459', 'dcc791', 'fff5d2'],
  space: ['1b0f47', '34208a', '4b43c4', '6f8df0', 'c9f0ff'],
  light: ['8d7d4a', 'c4b170', 'ead99a', 'fbf3cd', 'ffffff'],
  dark: ['0b0912', '1a1526', '2e253f', '4a3c60', '7b6a94'],
  nature: RAMPS.verdant,
  ice: ['2a5a78', '4c91b3', '86c7dd', 'bfe8f2', 'f5ffff'],
  sound: ['0f4a4a', '188080', '33b5a6', '84e0c9', 'e0fff0'],
  void: ['050308', '16082a', '3a0f56', '74249a', 'dc7cf0'],
  arcane: RAMPS.amethyst,
  frost: ['2a5a78', '4c91b3', '86c7dd', 'bfe8f2', 'f5ffff'],
};
const CLASS = {
  stone: 'inkstone basalt palestone slate', wood: 'wood root charwood', metal: 'gold copper silver iron alloy',
  cloth: 'starcloth mosscloth winecloth nightcloth charcloth barkcloth linen', leather: 'leather wax', page: 'page',
  rope: 'rope', leaf: 'leaf', bone: 'bone', crystal: 'amethyst verdant ember starlight',
};
const KIND = {};
for (const [kind, names] of Object.entries(CLASS)) for (const name of names.split(' ')) KIND[name] = kind;
for (const name of Object.keys(AFFINITY)) { RAMPS['aff_' + name] = AFFINITY[name]; KIND['aff_' + name] = 'crystal'; }
// "gem" is a stand-in the block generator repaints for each affinity.
RAMPS.gem = RAMPS.amethyst; KIND.gem = 'crystal';
module.exports = {RAMPS, KIND, AFFINITY};
