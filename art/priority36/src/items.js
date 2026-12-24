'use strict';
const {Model, pose} = require('./kit');
const V = {  // shared starting poses; each family states what differs
  tool: (o = {}) => ({
    gui: pose([20, -30, 0], [0, 0, 0], 1), ground: pose([0, 0, 0], [0, 3, 0], .5), fixed: pose([0, 180, 0], [0, 0, 0], .9),
    firstperson_righthand: pose([0, -30, 0], [-.6, 4, 0], .6), firstperson_lefthand: pose([0, -30, 0], [-.6, 4, 0], .6),
    thirdperson_righthand: pose([70, 0, 0], [0, 2.5, 1], .55), thirdperson_lefthand: pose([70, 0, 0], [0, 2.5, 1], .55), ...o}),
};
/** A long tool gripped partway up. In the hand the head leans forward and out, clear of the hat. */
function haft({scale, grip, gui = 1.25, tilt = 45, roll = 0, first = 1.05, guiShift = [0, 0, 0], yaw = 0, view}) {
  const lift = (8 - grip) * scale, t = tilt * Math.PI / 180, o = roll * Math.PI / 180, r = v => Math.round(v * 100) / 100;
  const third = pose([tilt, yaw, roll], [r(-lift * Math.sin(o)), r(1.5 + lift * Math.cos(o) * Math.cos(t)), r(.5 + lift * Math.cos(o) * Math.sin(t))], scale), up = (8 - grip) * first;
  const hand = pose([8, view ?? yaw + 15, 12], [r(1.2 - up * .2 - (yaw ? 3.5 : 0)), r(1.5 + up), 0], first);
  return {gui: pose([0, 0, -45], guiShift, gui), ground: pose([0, 0, 90], [0, 1.5, 0], .8), fixed: pose([0, 180, 45], [0, 0, 0], 1.25),
    firstperson_righthand: hand, firstperson_lefthand: hand, thirdperson_righthand: third, thirdperson_lefthand: third};
}
const done = (m, display, extra = {}) => m.textures().write(m.id, undefined, {display, ...extra});
const gold = (at, size = 1, inset = 0) => ({at, size, inset, mat: 'gold'});

// === Staffs: one head per wizard set ======================================================================
const STAFF = haft({scale: 2, grip: 6.4, tilt: 30, roll: -14});
{ // Starfall: a four-point star hung inside a waning moon
  const m = new Model('starfall_staff', {density: 4});
  m.box('silver', 7.55, 0, 7.55, 8.45, .7, 8.45).box('charwood', 7.65, .7, 7.65, 8.35, 9.6, 8.35);
  for (const y of [2.2, 8.2]) m.box('gold', 7.5, y, 7.5, 8.5, y + .35, 8.5);
  m.box('starcloth', 7.55, 5.4, 7.55, 8.45, 7.6, 8.45, {trim: [{at: 'top', size: 1, mat: 'gold'}, {at: 'bottom', size: 1, mat: 'gold'}]});
  m.box('gold', 7.35, 9.5, 7.35, 8.65, 10, 8.65).box('silver', 7.55, 10, 7.55, 8.45, 10.5, 8.45);
  const c = [8, 13.1, 8], n = 2.75, seg = (x0, y0, x1, y1, a) => m.box('silver', x0, y0, 7.6 + (a ? .02 : 0), x1, y1, 8.4 - (a ? .02 : 0), a ? {rot: ['z', a, c]} : {});
  seg(6.85, 10.35, 9.15, 11.15); seg(5.25, 11.95, 6.05, 14.25); seg(9.95, 11.95, 10.75, 14.25);              // moon, open at the top
  seg(6.85, 10.35, 9.15, 11.15, 45); seg(6.85, 10.35, 9.15, 11.15, -45);
  m.box('silver', 5.3, 13.9, 7.7, 6.1, 15.9, 8.3, {rot: ['z', -22.5, [5.7, 13.9, 8]]}).box('silver', 9.9, 13.9, 7.7, 10.7, 15.9, 8.3, {rot: ['z', 22.5, [10.3, 13.9, 8]]});
  for (const [x, y] of [[4.95, 13], [10.45, 13]]) m.box('gold', x, y, 7.5, x + .6, y + .6, 8.5);
  m.box('starlight', 7.65, 11.7, 7.65, 8.35, 15.5, 8.35).box('starlight', 6.1, 13.25, 7.67, 9.9, 13.95, 8.33);          // star
  m.box('starlight', 7, 12.6, 7.4, 9, 14.6, 8.6, {rot: ['z', 45]}).box('gold', 7.7, 13.3, 7.2, 8.3, 13.9, 8.8, {rot: ['z', 45]});
  m.box('gold', 5.4, 10.7, 7.9, 5.55, 12, 8.1).box('starlight', 5.2, 9.9, 7.75, 5.75, 10.7, 8.25, {rot: ['y', 45]});  // hanging charms
  m.box('gold', 10.45, 10.9, 7.9, 10.6, 12, 8.1).box('starlight', 10.25, 10.2, 7.75, 10.8, 10.9, 8.25, {rot: ['y', 45]});
  done(m, STAFF);
}
{ // Rootbound: living wood forks round a green crystal
  const m = new Model('rootbound_staff', {density: 4});
  m.box('root', 7.7, 0, 7.7, 8.3, 2, 8.3).box('root', 7.5, 1.6, 7.55, 8.45, 5, 8.45).box('root', 7.65, 4.6, 7.4, 8.55, 7.4, 8.3).box('root', 7.45, 7, 7.5, 8.45, 10.4, 8.5);
  m.box('leather', 7.35, 5.1, 7.25, 8.65, 7, 8.55, {trim: [{at: 'top', size: 2, inset: 2, mat: 'rope'}]});
  m.box('root', 8.2, 3, 7.7, 8.8, 4.6, 8.3, {rot: ['z', -22.5]}).box('leaf', 8.8, 4.1, 7.6, 9.9, 4.6, 8.4, {rot: ['z', 22.5]});
  m.box('root', 6.6, 9.6, 7.55, 7.5, 12, 8.4, {rot: ['z', 22.5, [7.2, 10, 8]]}).box('root', 8.4, 9.6, 7.6, 9.3, 12, 8.45, {rot: ['z', -22.5, [8.7, 10, 8]]});
  m.box('root', 5.4, 11.6, 7.6, 6.3, 14.2, 8.4).box('root', 9.7, 11.6, 7.6, 10.6, 13.6, 8.4);
  m.box('root', 5.5, 13.9, 7.65, 6.2, 16 - .2, 8.35, {rot: ['z', -22.5, [5.8, 13.9, 8]]}).box('root', 9.75, 13.3, 7.65, 10.45, 15.5, 8.35, {rot: ['z', 22.5, [10.1, 13.3, 8]]});
  m.box('root', 4, 12.6, 7.7, 5.6, 13.2, 8.3, {rot: ['z', -22.5]}).box('root', 10.4, 12.2, 7.7, 12, 12.8, 8.3, {rot: ['z', 22.5]});
  m.box('root', 7.6, 9.8, 8.4, 8.4, 12.2, 9.1, {rot: ['x', 22.5, [8, 9.8, 8.7]]}).box('root', 7.6, 9.8, 6.9, 8.4, 12.2, 7.6, {rot: ['x', -22.5, [8, 9.8, 7.3]]});
  m.gem('verdant', 8, 8, 10.4, 15.6, 2.1);
  m.box('leaf', 3.4, 13, 7.5, 4.6, 13.6, 8.5, {rot: ['z', 22.5]}).box('leaf', 11.4, 12.7, 7.5, 12.6, 13.3, 8.5, {rot: ['z', -22.5]}).box('leaf', 5.9, 14, 7.4, 6.9, 14.5, 8.6, {rot: ['z', 45]}).box('leaf', 9.2, 10.4, 8.2, 10.4, 10.9, 9.2, {rot: ['z', 22.5]}).box('leaf', 5.6, 10.6, 7, 6.7, 11.1, 8, {rot: ['z', -22.5]});
  done(m, STAFF);
}
{ // Emberglass: a caged flame between copper horns
  const m = new Model('emberglass_staff', {density: 4});
  m.box('copper', 7.7, 0, 7.7, 8.3, 1.4, 8.3, {}).box('copper', 7.4, 1, 7.4, 8.6, 1.5, 8.6).box('charwood', 7.6, 1.5, 7.6, 8.4, 9.4, 8.4);
  m.box('leather', 7.5, 5, 7.5, 8.5, 7.6, 8.5, {trim: [{at: 'top', size: 1, mat: 'copper'}, {at: 'bottom', size: 1, mat: 'copper'}, {at: 'top', size: 1, inset: 5, mat: 'copper'}]});
  m.box('copper', 7.3, 9.2, 7.3, 8.7, 9.7, 8.7).box('iron', 7.1, 9.7, 7.1, 8.9, 10.4, 8.9, {trim: [{at: 'top', size: 1, mat: 'copper'}]}).box('copper', 6.8, 10.4, 6.8, 9.2, 10.8, 9.2);
  m.around(() => {
    m.box('copper', 7.65, 10.6, 5.9, 8.35, 12.6, 6.6, {rot: ['x', -22.5, [8, 10.6, 6.6]]});
    m.box('copper', 7.7, 12.2, 5.35, 8.3, 14, 5.95).box('copper', 7.75, 13.8, 5.4, 8.25, 15.4, 5.9, {rot: ['x', 22.5, [8, 13.8, 5.6]]});
  });
  m.ring('iron', 8, 12.9, 8, 'y', 2.35, .35, .45);
  m.gem('ember', 8, 8, 10.8, 16, 2.4);
  for (const x of [6.3, 9.1]) m.box('copper', x + .25, 8.3, 7.9, x + .4, 9.6, 8.1).box('ember', x, 7.3, 7.7, x + .6, 8.3, 8.3, {rot: ['y', 45]});
  done(m, STAFF);
}
{ // Smith's staff: every bright fitting takes the colour of its alloy
  const m = new Model('alloy_staff', {density: 4}), a = {tint: 0};
  m.box('alloy', 7.6, 0, 7.6, 8.4, 1.6, 8.4, a).box('wood', 7.65, 1.6, 7.65, 8.35, 9.6, 8.35).box('leather', 7.5, 5.3, 7.5, 8.5, 7.5, 8.5, {trim: [{at: 'top', size: 1, inset: 2, mat: 'rope'}, {at: 'bottom', size: 1, inset: 2, mat: 'rope'}]});
  m.box('alloy', 7.4, 9.4, 7.4, 8.6, 10.6, 8.6, a).box('alloy', 7.2, 10, 7.2, 8.8, 10.4, 8.8, a);
  m.ring('alloy', 8, 13.2, 8, 'z', 2.7, .7, 1, a).ring('alloy', 8, 13.2, 8, 'x', 1.75, .4, .5, a);
  m.box('palestone', 7.45, 12.65, 7.45, 8.55, 13.75, 8.55, {rot: ['z', 45]}).box('amethyst', 7.6, 12.2, 7.6, 8.4, 14.2, 8.4, {rot: ['y', 45]});
  for (const x of [5, 10.3]) m.box('alloy', x, 12.9, 7.3, x + .7, 13.5, 8.7, {...a, rot: ['z', 45]});
  done(m, STAFF);
}
// === Smith hammers ========================================================================================
{ // Everyday hammer: tinted head, flat face one side, wedge the other
  const m = new Model('smith_hammer', {density: 3}), a = {tint: 0};
  m.box('alloy', 7.2, 1, 7.2, 8.8, 2.2, 8.8, a).box('wood', 7.4, 2.2, 7.4, 8.6, 11, 8.6).box('leather', 7.2, 2.6, 7.2, 8.8, 6.4, 8.8, {trim: [{at: 'top', size: 1, inset: 2, mat: 'rope'}, {at: 'top', size: 1, inset: 5, mat: 'rope'}, {at: 'top', size: 1, inset: 8, mat: 'rope'}]});
  m.box('alloy', 7, 9.8, 7, 9, 10.6, 9, a);
  m.box('alloy', 5.6, 10.6, 6.2, 10.2, 14, 9.8, {...a, decal: [{glyph: 'heat', mat: 'inkstone', size: 9, under: 'alloy', sides: ['north', 'south']}]});
  m.box('alloy', 3.6, 10.9, 6.5, 5.6, 13.7, 9.5, a).box('alloy', 2.2, 10.4, 6, 3.6, 14.2, 10, a);                       // face
  m.box('alloy', 10.2, 11, 6.5, 11.8, 13.8, 9.5, a).box('alloy', 11.8, 11.6, 6.6, 13, 13.4, 9.4, a).box('alloy', 13, 12.1, 6.7, 14, 12.9, 9.3, a);
  m.box('wood', 7.3, 14, 7.3, 8.7, 14.6, 8.7).box('alloy', 7.8, 14.4, 7.4, 8.2, 14.8, 8.6, a);
  done(m, haft({scale: 1.15, grip: 4.4, gui: 1, first: .7, yaw: 90, view: 115, guiShift: [-.8, -.8, 0]}));
}
{ // Runecarver: slim peen and chisel with a crystal striking heart
  const m = new Model('runecarver_hammer', {density: 4});
  m.box('gold', 7.4, 1.4, 7.4, 8.6, 2.2, 8.6).box('bone', 7.5, 2.2, 7.5, 8.5, 10.6, 8.5).box('leather', 7.35, 2.8, 7.35, 8.65, 6, 8.65, {trim: [{at: 'top', size: 1, inset: 3, mat: 'gold'}, {at: 'bottom', size: 1, inset: 3, mat: 'gold'}]});
  m.box('gold', 7.1, 9.6, 7.1, 8.9, 10.2, 8.9).box('silver', 6.4, 10.2, 6.7, 9.6, 13, 9.3, {trim: [gold('top'), gold('bottom')]});
  m.box('amethyst', 7.1, 10.7, 6.3, 8.9, 12.5, 9.7, {rot: ['z', 45]});
  m.box('silver', 4.8, 10.6, 7, 6.4, 12.6, 9).box('gold', 4.4, 10.3, 6.7, 4.9, 12.9, 9.3).box('silver', 3, 10.8, 7.2, 4.4, 12.4, 8.8);
  m.box('silver', 9.6, 10.7, 7.1, 11.2, 12.7, 8.9).box('silver', 11, 10.9, 7.3, 13.4, 12, 8.7, {rot: ['z', -22.5, [11, 11.8, 8]]}).box('gold', 10.8, 10.5, 6.9, 11.3, 12.9, 9.1);
  m.box('gold', 7.5, 13, 7.5, 8.5, 13.6, 8.5).box('amethyst', 7.6, 13.6, 7.6, 8.4, 14.8, 8.4, {rot: ['y', 45]});
  done(m, haft({scale: 1.1, grip: 4.4, gui: 1.1, first: .75, yaw: 90, view: 115, guiShift: [-.6, -.6, 0]}));
}
{ // Goliath maul: a quarried block bound to a tree limb
  const m = new Model('goliath_maul', {density: 3}), a = {tint: 0};
  m.box('alloy', 7.1, 0, 7.1, 8.9, 1.2, 8.9, a).box('wood', 7.3, 1.2, 7.3, 8.7, 10.4, 8.7).box('leather', 7.15, 1.8, 7.15, 8.85, 4.2, 8.85, {trim: [{at: 'top', size: 2, inset: 2, mat: 'rope'}]}).box('leather', 7.15, 5.8, 7.15, 8.85, 7.8, 8.85, {trim: [{at: 'top', size: 2, inset: 2, mat: 'rope'}]});
  m.box('alloy', 6.6, 9, 6.6, 9.4, 9.8, 9.4, a);
  m.box('inkstone', 3.4, 9.8, 5, 12.6, 15, 11, {decal: [{glyph: 'heat', mat: 'gold', size: 13, sides: ['north', 'south']}]});
  for (const x of [1, 12.6]) m.box('alloy', x, 9.4, 4.6, x + 2.4, 15.4, 11.4, a);
  for (const x of [.4, 15]) m.box('alloy', x, 10.4, 5.6, x + .6, 14.4, 10.4, a);
  for (const x of [4.2, 10.7]) m.box('alloy', x, 9.6, 4.8, x + 1.1, 15.2, 11.2, a);
  m.box('alloy', 7, 15, 7, 9, 15.7, 9, a).box('root', 6.7, 9.7, 4.85, 7.4, 10.6, 11.15).box('root', 8.6, 9.7, 4.85, 9.3, 10.6, 11.15);
  done(m, haft({scale: 1.4, grip: 5, gui: .84, first: .55, yaw: 90, view: 115, tilt: 35, guiShift: [-.8, -.8, 0]}));
}
// === Hats: baked models worn through the head pose, like the goggles ======================================
// One model unit is one skin pixel on the head. The skull spans 4 to 12 across, its crown sits at y = 3.
// translateToHead puts the model centre 4 px above the neck and scales by 0.625, so 14.4 lifts y = 3 onto the crown.
/** A rounded tier: a box and the same box turned 45 degrees, a little narrower. */
const tier = (m, mat, r, y0, y1, z, o = {}) => m.box(mat, 8 - r, y0, z - r, 8 + r, y1, z + r, o).box(mat, 8 - r * .8, y0 + .02, z - r * .8, 8 + r * .8, y1 - .02, z + r * .8, {...o, rot: ['y', 45, [8, y0, z]]});
const HAT = {
  head: pose([0, 0, 0], [0, 14.4, 0], 1.6), gui: pose([18, 145, 0], [0, -.2, 0], .8), ground: pose([0, 0, 0], [0, 2, 0], .6), fixed: pose([0, 0, 0], [0, 0, 0], .9),
  firstperson_righthand: pose([10, 120, 0], [0, 3, 0], .6), firstperson_lefthand: pose([10, 120, 0], [0, 3, 0], .6),
  thirdperson_righthand: pose([80, 0, 0], [0, 2.5, -1], .8), thirdperson_lefthand: pose([80, 0, 0], [0, 2.5, -1], .8),
};
{ // Starfall: tall cone that folds back under the weight of a hanging star
  const m = new Model('starfall_hat', {density: 2}), s = {sparkle: 'gold'}, band = {at: 'bottom', mat: 'gold'};
  m.box('starcloth', 0.6, 1, .6, 15.4, 1.7, 15.4, {trim: [{...band, size: 1}]}).box('starcloth', 2.6, .8, 0, 13.4, 1.5, 16, {trim: [{...band, size: 1}]}).box('starcloth', 0, .82, 2.6, 16, 1.52, 13.4, {trim: [{...band, size: 1}]});
  m.box('starcloth', 3.2, 1.6, 3.2, 12.8, 4, 12.8, {trim: [{at: 'bottom', size: 3, mat: 'gold', style: 'diamond'}]});
  tier(m, 'starcloth', 4.5, 3.9, 5.6, 8, s); tier(m, 'starcloth', 3.9, 5.5, 7.2, 8.2, s); tier(m, 'starcloth', 3.3, 7.1, 8.9, 8.5, s);
  m.box('starcloth', 5.4, 8.2, 6, 10.6, 10.6, 11.2, {...s, rot: ['x', 22.5, [8, 8.6, 8.5]]}).box('starcloth', 6, 10.2, 7.6, 10, 12.6, 11.4, {...s, rot: ['x', 22.5, [8, 11, 9.6]]});
  m.box('starcloth', 6.9, 12.6, 9.9, 9.1, 14.4, 13.3, {rot: ['x', -22.5]}).box('starcloth', 7.3, 11.3, 12.6, 8.7, 13.6, 14);
  m.box('gold', 7.85, 9.8, 13.15, 8.15, 11.3, 13.45).box('starlight', 7.2, 8.4, 12.9, 8.8, 10, 13.7, {rot: ['z', 45]});
  m.box('silver', 6.4, 1.8, 2.6, 9.6, 5, 3.3, {rot: ['z', 45]}).box('starlight', 7.2, 2.6, 2.2, 8.8, 4.2, 3.2, {rot: ['z', 45]}).box('gold', 7.6, 1, 2.5, 8.4, 5.8, 3.15).box('gold', 5.6, 3, 2.5, 10.4, 3.8, 3.12);
  done(m, HAT);
}
{ // Rootbound: slouched bark-cloth with a leaf brim and small antlers
  const m = new Model('rootbound_hat', {density: 2}), cord = {at: 'bottom', size: 2, mat: 'rope'};
  m.box('mosscloth', 1, 1, 1, 15, 1.8, 15).box('mosscloth', .4, 1.2, 3, 3.2, 2, 13, {rot: ['z', 22.5, [3.2, 2, 8]]}).box('mosscloth', 12.8, 1.2, 3, 15.6, 2, 13, {rot: ['z', -22.5, [12.8, 2, 8]]}).box('mosscloth', 3, .9, .2, 13, 1.7, 15.8);
  m.box('barkcloth', 3.2, 1.7, 3.2, 12.8, 4.8, 12.8, {trim: [cord]}).box('barkcloth', 3.8, 4.6, 3.8, 12.2, 6.4, 12.2, {trim: [{at: 'top', size: 1, inset: 1, mat: 'linen', style: 'stitch'}]});
  m.box('mosscloth', 4.6, 6.2, 4.8, 11.4, 8.2, 11.6).box('mosscloth', 5.6, 8, 6, 10.6, 10, 11.4, {rot: ['z', -22.5, [8, 8, 8.5]]}).box('mosscloth', 8.4, 9, 7, 11.8, 10.9, 10.4, {rot: ['z', -45, [10, 10, 8.7]]}).box('barkcloth', 11.2, 7.6, 7.7, 12.8, 9.6, 9.6);
  for (const [x, k] of [[2.9, 1], [12.1, -1]]) {
    m.box('root', x, 3.6, 6.8, x + 1, 8, 7.8, {rot: ['z', 22.5 * k, [x + .5, 3.6, 7.3]]});
    const y = x - 1.3 * k; m.box('root', y, 7.4, 6.9, y + .8, 11.4, 7.7).box('root', y - .9 * k, 8.6, 7, y - .9 * k + .7, 10.6, 7.6, {rot: ['z', 22.5 * k]}).box('root', y + .05, 9, 5, y + .75, 9.7, 7, {});
  }
  m.box('leaf', 5, 2.4, 2.4, 7.4, 3.6, 3.3, {rot: ['z', -22.5]}).box('leaf', 8.6, 2.4, 2.4, 11, 3.6, 3.3, {rot: ['z', 22.5]}).box('verdant', 7.2, 2.2, 2.1, 8.8, 3.8, 3.4, {rot: ['z', 45]}).box('leaf', 12.4, 1.8, 11, 14.6, 2.6, 13, {rot: ['y', 22.5]}).box('leaf', 1.2, 1.8, 2, 3, 2.5, 4.2, {rot: ['y', 22.5]});
  done(m, HAT);
}
{ // Emberglass: stiff cone, upswept split brim, copper flame points
  const m = new Model('emberglass_hat', {density: 2}), edge = {at: 'top', size: 1, mat: 'copper'};
  m.box('charcloth', 1.6, 1, 1.6, 14.4, 1.8, 14.4, {trim: [edge]});
  m.box('charcloth', .2, 1.2, 3, 3, 2, 13, {rot: ['z', -22.5, [3, 1.4, 8]], trim: [edge]}).box('charcloth', 13, 1.2, 3, 15.8, 2, 13, {rot: ['z', 22.5, [13, 1.4, 8]], trim: [edge]});
  m.box('charcloth', 4, 1.1, .2, 12, 1.9, 3, {rot: ['x', -22.5, [8, 1.9, 3]], trim: [edge]}).box('charcloth', 3.4, .9, 13, 12.6, 1.7, 15.8, {trim: [edge]});
  m.box('winecloth', 3.2, 1.7, 3.2, 12.8, 4.2, 12.8, {trim: [{at: 'bottom', size: 3, mat: 'copper', style: 'diamond'}]});
  [[4.5, 4.1, 5.3], [4.1, 5.2, 6.5], [3.7, 6.4, 7.8], [3.3, 7.7, 9.1], [2.8, 9, 10.4], [2.3, 10.3, 11.8], [1.8, 11.7, 13.2]].forEach(([r, a, b]) => tier(m, 'winecloth', r, a, b, 8));
  m.box('winecloth', 6.9, 13, 6.9, 9.1, 14.9, 9.1).box('copper', 7.4, 14.6, 7.4, 8.6, 15.6, 8.6, {rot: ['y', 45]});
  m.around(t => { m.box('copper', 7.2, 3.4, 2.7, 8.8, t === 0 ? 8.6 : 6.4, 3.5).box('copper', 4, 3.4, 2.75, 5.4, 5.6, 3.45).box('copper', 10.6, 3.4, 2.75, 12, 5.6, 3.45); });
  m.box('ember', 7.1, 3.1, 2, 8.9, 4.9, 3.1, {rot: ['z', 45]}).box('ember', 7.6, 7.6, 2.8, 8.4, 8.4, 3.6, {rot: ['z', 45]});
  tier(m, 'copper', 3.95, 7.4, 7.9, 8); tier(m, 'copper', 2.55, 11.4, 11.9, 8);
  done(m, HAT);
}
// === Books and scroll =====================================================================================
const BOOK = V.tool({gui: pose([12, -28, 8], [0, 0, 0], 1.02), firstperson_righthand: pose([-8, -25, 8], [-1, 4.4, 0], .55), firstperson_lefthand: pose([-8, -25, 8], [-1, 4.4, 0], .55), thirdperson_righthand: pose([75, 0, 0], [0, 3, 1], .55), thirdperson_lefthand: pose([75, 0, 0], [0, 3, 1], .55)});
{ // Spell book: starry cloth over boards, silver corners and a clasp
  const m = new Model('spell_book', {density: 3});
  m.box('page', 3.8, 2, 6.7, 12.4, 14, 9.3);
  const cover = {decal: [{glyph: 'star4', mat: 'gold', size: 19, x: 1, fill: true, under: 'nightcloth', sides: ['south', 'north']}], trim: [{at: 'top', size: 1, inset: 2, mat: 'gold'}, {at: 'bottom', size: 1, inset: 2, mat: 'gold'}]};
  m.box('starcloth', 3, 1.4, 9.3, 13, 14.6, 10.1, cover).box('starcloth', 3, 1.4, 5.9, 13, 14.6, 6.7, cover).box('starcloth', 2.6, 1.4, 6, 3.6, 14.6, 10);
  for (const y of [3, 6, 9.2, 12.2]) m.box('gold', 2.3, y, 5.8, 3.9, y + .7, 10.2);
  for (const y of [1.1, 12.7]) for (const z of [5.7, 9.9]) m.box('silver', 11.2, y, z - .1, 13.3, y + 2.2, z + .5);
  m.box('silver', 12.2, 7, 5.6, 13.4, 9, 10.5).box('starlight', 12.6, 7.4, 7.4, 13.9, 8.6, 8.6, {rot: ['x', 45]});
  m.box('starlight', 7.6, 7.2, 9.9, 9.2, 8.8, 10.7, {rot: ['z', 45]}).box('wax', 6, .2, 7.8, 7, 2.4, 8);
  done(m, BOOK);
}
{ // Sigil tome: wooden boards with iron straps and an open eye
  const m = new Model('sigil_tome', {density: 3});
  m.box('page', 3.2, 1.8, 5.6, 13, 14.2, 10.4);
  for (const z of [4.4, 10.4]) m.box('wood', 2.4, 1, z, 13.8, 15, z + 1.2);
  m.box('leather', 1.6, 1, 4.6, 3, 15, 11.4);
  for (const y of [2.6, 11.6]) m.box('iron', 1.3, y, 4.1, 11, y + 1.6, 11.9, {trim: [{at: 'top', size: 1, inset: 2, mat: 'copper', style: 'stitch'}]});
  for (const [z0, z1] of [[11.4, 12.2], [3.8, 4.6]]) m.box('palestone', 5.8, 5.4, z0, 11, 10.6, z1, {decal: [{glyph: 'eye', mat: 'inkstone', size: 14, sides: ['north', 'south']}]}).box('palestone', 6.3, 5.9, z0 + .1, 10.5, 10.1, z1 - .1, {rot: ['z', 45]});
  m.box('amethyst', 7.6, 7.2, 11.9, 9.2, 8.8, 12.9, {rot: ['z', 45]});
  m.box('copper', 12.6, 6.8, 4, 14.2, 9.2, 12).box('wax', 9.6, .1, 7.2, 10.5, 2, 7.45).box('starcloth', 11.2, .4, 8.6, 12.1, 2, 8.85);
  for (const y of [.8, 13.6]) m.box('copper', 12.6, y, 4.2, 14, y + 1.6, 11.8);
  done(m, BOOK);
}
{ // Scroll: half open between carved rods
  const m = new Model('spell_scroll', {density: 3});
  m.box('page', 4, 4, 7.7, 12, 12.4, 8.3, {decal: [{glyph: 'circle', mat: 'inkstone', size: 18, under: null, sides: ['north', 'south']}]});
  for (const y of [2.6, 12]) {
    m.box('page', 3.8, y, 6.8, 12.2, y + 2, 8.8).box('page', 3.9, y + .3, 6.5, 12.1, y + 1.7, 9.1);
    for (const x of [2.4, 12.2]) m.box('wood', x, y + .4, 7.2, x + 1.4, y + 1.6, 8.4);
    for (const x of [1.6, 13.6]) m.box('gold', x, y + .2, 7, x + .8, y + 1.8, 8.6);
  }
  m.box('wax', 9.4, 3, 8.6, 11.2, 4.8, 9.5, {rot: ['z', 22.5]}).box('wax', 9.7, 1, 8.7, 10.3, 3.4, 9.2, {rot: ['z', 22.5]}).box('wax', 10.5, 1, 8.75, 11.1, 3.4, 9.15);
  done(m, BOOK);
}
// === Crystals =============================================================================================
{
  const m = new Model('mana_crystal_shard', {density: 3});
  m.gem('amethyst', 8, 8, 2, 14.8, 4.2).gem('amethyst', 6.6, 7.6, 3, 9.4, 2.4, {tilt: ['z', 22.5]}).gem('amethyst', 9.6, 8.4, 3, 8.4, 2, {tilt: ['z', -22.5]}).gem('amethyst', 8.2, 9.4, 2.8, 8, 1.8, {tilt: ['x', 22.5]});
  m.box('basalt', 6, 1.4, 6.2, 9.8, 3.4, 9.8).box('basalt', 7, .8, 5.6, 10.4, 2.6, 8.4, {rot: ['y', 22.5]});
  done(m, V.tool({gui: pose([15, -25, -25], [0, 0, 0], 1.1)}));
}
{ // Recording crystal: a listening stone strung in a bone lyre
  const m = new Model('recording_crystal', {density: 3});
  m.box('wood', 4.4, 1, 6.4, 11.6, 2.8, 9.6, {trim: [gold('top')]}).box('wood', 5.4, .4, 6.8, 10.6, 1, 9.2);
  for (const [x, k] of [[4, 1], [10.6, -1]]) { m.box('bone', x, 2.6, 7.2, x + 1.4, 9.8, 8.8).box('bone', x, 9.4, 7.3, x + 1.3, 13.4, 8.7, {rot: ['z', 22.5 * k, [x + .7, 9.4, 8]]}); m.box('gold', x - .2, 6, 7, x + 1.6, 6.8, 9); }
  m.box('gold', 1.9, 12.7, 7.4, 14.1, 13.4, 8.6);
  for (const x of [6.3, 9.4]) m.box('silver', x, 2.6, 7.9, x + .3, 12.8, 8.1);
  m.gem('aff_sound', 8, 8, 3.6, 11.8, 3.2).box('gold', 6.8, 2.8, 6.8, 9.2, 3.6, 9.2).box('gold', 7.3, 11.6, 7.3, 8.7, 12.8, 8.7);
  done(m, V.tool({gui: pose([14, -26, 0], [0, .6, 0], 1.02)}));
}
{ // Elemental prism: four affinities set round one clear heart
  const m = new Model('elemental_prism', {density: 3});
  m.gem('starlight', 8, 8, 4.4, 11.6, 3.4).ring('gold', 8, 8, 8, 'z', 5.2, .9, 1.3);
  for (const [x, y, a] of [[8, 13.6, 'fire'], [8, 2.4, 'water'], [2.4, 8, 'earth'], [13.6, 8, 'air']]) m.box('gold', x - 1.3, y - 1.3, 7.2, x + 1.3, y + 1.3, 8.8, {rot: ['z', 45]}).box('aff_' + a, x - 1, y - 1, 6.7, x + 1, y + 1, 9.3, {rot: ['z', 45]});
  m.box('gold', 7.7, 2.9, 7.7, 8.3, 4.8, 8.3).box('gold', 7.7, 11.2, 7.7, 8.3, 13, 8.3);
  done(m, V.tool({gui: pose([14, -24, 0], [0, 0, 0], 1)}));
}
// === Instruments ==========================================================================================
{ // Goggles: carved owl mask with crystal eyes
  const m = new Model('mana_goggles', {density: 3});
  for (const [x, k] of [[5.7, 1], [10.3, -1]]) {
    m.box('gold', x - 1.9, 6.1, 2.6, x + 1.9, 9.9, 3.5).box('gold', x - 1.6, 6.4, 2.4, x + 1.6, 9.6, 3.55, {rot: ['z', 45]});
    m.box('amethyst', x - 1.2, 6.8, 2.1, x + 1.2, 9.2, 3, {}).box('starlight', x - .5, 7.5, 1.8, x + .5, 8.5, 2.6, {rot: ['z', 45]});
    m.box('wood', x - 2, 9.4, 2.7, x + 1.8, 10.6, 3.5, {rot: ['z', -22.5 * k]}).box('leaf', x - 2.6 * k - .6, 10.4, 2.8, x - 2.6 * k + .6, 12.6, 3.3, {rot: ['z', 22.5 * k]});
    const side = x < 8 ? 3 : 12.2; m.box('leather', side, 7.2, 3.2, side + .8, 8.8, 12.8, {trim: [{at: 'top', size: 1, mat: 'gold', style: 'stitch'}]});
  }
  m.box('wood', 7.2, 6.6, 2.5, 8.8, 9.6, 3.4).box('gold', 7.4, 5.6, 2.2, 8.6, 7, 3.2, {rot: ['z', 45]}).box('leather', 3.2, 7.2, 12.2, 12.8, 8.8, 13).box('gold', 7, 6.9, 12.8, 9, 9.1, 13.2);
  done(m, {...HAT, gui: pose([10, 160, 0], [0, 0, 0], 1.15), head: pose([0, 0, 0], [0, 0, 0], 1.6), fixed: pose([0, 0, 0], [0, 0, -3], 1.05)});
}
{ // Mana meter: crystal column in a carved bone wand, with a gold ring at every eighth
  const m = new Model('mana_meter', {density: 4});
  m.box('wood', 7, .8, 7, 9, 5, 9, {trim: [{at: 'top', size: 2, inset: 3, mat: 'rope'}, {at: 'bottom', size: 2, inset: 4, mat: 'rope'}]}).box('gold', 7.2, .2, 7.2, 8.8, .8, 8.8).box('gold', 6.4, 5, 6.4, 9.6, 5.8, 9.6);
  m.box('amethyst', 7, 5.8, 7, 9, 14, 9);
  for (const x of [5.8, 9.4]) m.box('bone', x, 5.4, 7.2, x + .8, 13.6, 8.8).box('bone', x === 5.8 ? 5.4 : 9.8, 5.2, 7, x === 5.8 ? 6.2 : 10.6, 7, 9);
  for (let i = 0; i < 7; i++) m.box('gold', i % 2 ? 6.6 : 6.2, 6.6 + i, 6.8, i % 2 ? 9.4 : 9.8, 6.9 + i, 9.2);
  m.box('bone', 5.6, 13.6, 6.9, 10.4, 14.5, 9.1).box('gold', 7.2, 14.5, 7.2, 8.8, 15, 8.8).box('amethyst', 7.4, 14.2, 7.4, 8.6, 15.8, 8.6, {rot: ['y', 45]});
  done(m, V.tool({gui: pose([10, -25, -35], [0, 0, 0], 1.1), thirdperson_righthand: pose([45, 0, 0], [0, 3.6, 1.5], .7), thirdperson_lefthand: pose([45, 0, 0], [0, 3.6, 1.5], .7)}));
}
{ // Resonance lens: scrying glass in a braided branch
  const m = new Model('resonance_lens', {density: 3});
  m.box('root', 7.2, .4, 7.2, 8.8, 5, 8.8).box('leather', 7, 1.2, 7, 9, 3.8, 9, {trim: [{at: 'top', size: 2, inset: 3, mat: 'rope'}]}).box('gold', 6.6, 4.4, 6.8, 9.4, 5.2, 9.2);
  m.ring('root', 8, 10, 8, 'z', 5.4, 1.2, 1.8).ring('gold', 8, 10, 8, 'z', 4.3, .5, 1.3);
  m.box('starlight', 4.4, 8.5, 7.7, 11.6, 11.5, 8.3).box('starlight', 6.5, 6.4, 7.71, 9.5, 13.6, 8.29).box('starlight', 5.2, 7.2, 7.69, 10.8, 12.8, 8.31, {decal: [{glyph: 'coupling', mat: 'gold', size: 13, under: null, sides: ['north', 'south']}]});
  for (const [x, y] of [[8, 14.8], [3.1, 10], [12.9, 10]]) m.box('amethyst', x - .8, y - .8, 7, x + .8, y + .8, 9, {rot: ['z', 45]});
  m.box('leaf', 9.2, 4.6, 7.4, 11.2, 5.4, 8.6, {rot: ['z', 22.5]});
  done(m, V.tool({gui: pose([8, -20, -25], [.4, 0, 0], 1), thirdperson_righthand: pose([45, 0, 0], [0, 3.6, 1.5], .65), thirdperson_lefthand: pose([45, 0, 0], [0, 3.6, 1.5], .65)}));
}
{ // Thaumometer: a dowsing fork whose arrow crystal hangs between its tines
  const m = new Model('thaumometer', {density: 3});
  m.box('root', 7.1, .4, 7.1, 8.9, 5.6, 8.9).box('leather', 6.9, 1, 6.9, 9.1, 3.6, 9.1, {trim: [{at: 'top', size: 2, inset: 3, mat: 'copper'}]});
  for (const [x, k] of [[6.4, 1], [8.2, -1]]) { m.box('root', x, 5, 7.2, x + 1.4, 9, 8.8, {rot: ['z', 45 * k, [x + .7, 5.4, 8]]}); const y = k > 0 ? 3.2 : 11.4; m.box('root', y, 7.6, 7.2, y + 1.4, 13.6, 8.8).box('copper', y - .2, 12.6, 7, y + 1.6, 13.4, 9).box('amethyst', y + .2, 13.6, 7.5, y + 1.2, 15.6, 8.5, {rot: ['y', 45]}); }
  m.box('copper', 4.4, 12.8, 7.8, 11.6, 13.2, 8.2).box('copper', 7.8, 11.6, 7.8, 8.2, 13, 8.2);
  m.box('ember', 7.3, 8.2, 7.3, 8.7, 11.8, 8.7, {rot: ['y', 45]}).box('ember', 7.6, 6.8, 7.6, 8.4, 8.4, 8.4, {rot: ['y', 45]}).box('copper', 6.4, 10, 7.4, 9.6, 10.6, 8.6).box('ember', 6.9, 9.2, 7.5, 9.1, 11.4, 8.5, {rot: ['z', 45]});
  done(m, V.tool({gui: pose([8, -22, -20], [.3, 0, 0], 1), thirdperson_righthand: pose([45, 0, 0], [0, 3.6, 1.5], .65), thirdperson_lefthand: pose([45, 0, 0], [0, 3.6, 1.5], .65)}));
}
module.exports = {HAT};
