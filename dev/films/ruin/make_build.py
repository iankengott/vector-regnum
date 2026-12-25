"""Writes functions/build_*.mcfunction, the hill and the ruin. Run it again after a change: python3 make_build.py
Places count from the spot. The plain is at y -1, the floor of the ruin at y 4, so feet stand at y 5.
With a path as argument it also writes every block there, for a check outside the game."""
import json, math, random, sys
from pathlib import Path

OUT = Path(__file__).parent / 'functions'
V = {}          # solid things, (x, y, z) -> block state
LATE = {}       # things that need something to hold on to
FLOOR, OWN = 4, 27.5
rnd = random.Random(6)

# No plant or vine here: the light beams of shot 3, the places of people, the ways of the camera (x, y, z, radius)
FREE = [(3.5, 6, .5, 1.3), (-1.6, 6, 3.5, 1.2), (2.6, 6, -2.5, 1.2), (7.5, 6, -3.2, 1.2), (3, 6, 1.2, 1),
        (-.4, 6, -2.2, 1), (-.1, 6, .5, 1), (-.4, 6, 3.2, 1),
        (10.5, 6, 1, 2.6), (8, 6, 5.5, 1.8), (6.5, 6, 4.5, 1.2), (0, 6, 9.5, 1.4), (6.3, 6, 1.7, 1.6)]


def noise(x, z, s=0):
    def at(i, k):
        return random.Random(i * 7919 + k * 104729 + s * 31).random()
    i, k = math.floor(x), math.floor(z)
    u, w = x - i, z - k
    u, w = u * u * (3 - 2 * u), w * w * (3 - 2 * w)
    return (at(i, k) * (1 - u) + at(i + 1, k) * u) * (1 - w) + (at(i, k + 1) * (1 - u) + at(i + 1, k + 1) * u) * w


def smooth(t):
    t = max(0, min(1, t))
    return t * t * (3 - 2 * t)


def far(x, z):
    return math.hypot(x, z + 1.5)


def ground(x, z):
    """The top block of the hill."""
    a, r = math.atan2(z + 1.5, x), far(x, z)
    inner = 14.8 + 1.2 * math.sin(3 * a + .7) + .8 * math.sin(5 * a + 2)
    outer = 26.5 + 1.0 * math.sin(2 * a + 1) + .8 * math.sin(5 * a)
    t = (r - inner) / (outer - inner)
    h = -1 + 5 * (1 - smooth(t))
    if 0 < t < 1:
        h += (noise(x / 4, z / 4, 1) - .5) * 2.2 * 4 * t * (1 - t)
    h += 3.4 * math.exp(-((x - 7) ** 2 + (z + 23) ** 2) / 34)
    return max(-1, round(h))


def pick(*kinds):
    names, weights = zip(*kinds)
    return rnd.choices(names, weights)[0]


def put(x, y, z, state):
    V[x, y, z] = state


def late(x, y, z, state):
    if (x, y, z) not in V and (x, y, z) not in LATE:
        LATE[x, y, z] = state


def brick(y=9):
    """Wall stone, greener near the ground."""
    wet = max(0, 9 - y)
    return pick(('stone_bricks', 34), ('cracked_stone_bricks', 18), ('mossy_stone_bricks', 6 + 6 * wet), ('andesite', 7),
                ('cobblestone', 5), ('mossy_cobblestone', 2 + 3 * wet), ('stone', 5))


def tuff(y=9):
    """Pillar stone."""
    wet = max(0, 8 - y)
    return pick(('tuff_bricks', 40), ('polished_tuff', 16), ('tuff', 9), ('stone_bricks', 8), ('cracked_stone_bricks', 5), ('mossy_stone_bricks', 3 + 7 * wet))


def stair(kind, facing, half='bottom'):
    return f'{kind}_stairs[facing={facing},half={half}]'


# --- The hill ---
TOP = {}
for x in range(-28, 29):
    for z in range(-30, 28):
        if far(x, z) > OWN:
            continue
        h = TOP[x, z] = ground(x, z)
        for y in range(-1, h):
            put(x, y, z, 'dirt' if y > h - 3 else 'stone')
        r, n = far(x, z), noise(x / 3, z / 3, 2)
        near = r < 18
        put(x, h, z, pick(('grass_block', 60), ('moss_block', 26 if near else 6), ('coarse_dirt', 16 if near else 3), ('rooted_dirt', 3)) if n > .42 else
            ('moss_block' if near and n < .22 else 'grass_block'))

# --- The floor, with a place for a great circle in the middle ---
HOLES = set()
for x in range(-14, 15):
    for z in range(-15, 13):
        e = math.hypot(x / 13, (z + 1.6) / 11.8) + (noise(x / 2, z / 2, 3) - .5) * .22
        if e > 1:
            continue
        r = math.hypot(x, z)
        if r < .5:
            s = 'vector_regnum:engraved_spell_circle'
        elif r < 2.3:
            s = pick(('smooth_stone', 5), ('polished_andesite', 9), ('stone', 2), ('andesite', 2))
        elif r < 3.3:
            s = pick(('polished_deepslate', 12), ('deepslate_tiles', 5), ('cracked_deepslate_tiles', 5))
        elif r < 4.3:
            s = pick(('chiseled_tuff_bricks', 5), ('polished_tuff', 8), ('tuff_bricks', 5))
        else:
            s = pick(('stone_bricks', 20), ('cracked_stone_bricks', 16), ('mossy_stone_bricks', 14), ('polished_andesite', 14), ('andesite', 9), ('tuff_bricks', 8),
                     ('cobblestone', 4), ('mossy_cobblestone', 5))
            # Two cracks and the rim, where earth has come through
            crack = abs(z - (.55 * x + 1.5 * math.sin(x * .8))) < .7 or abs(x + 5 + .5 * z + math.sin(z)) < .6
            if (crack and r > 4.4 and noise(x, z, 4) > .3) or (e > .82 and noise(x / 2, z / 2, 5) > .5):
                s = pick(('moss_block', 6), ('coarse_dirt', 5), ('gravel', 3), ('grass_block', 4))
                HOLES.add((x, z))
        put(x, FLOOR, z, s)
        put(x, FLOOR - 1, z, 'stone')
        TOP[x, z] = FLOOR


def top(x, z):
    y = TOP.get((x, z), -1)
    while (x, y + 1, z) in V:
        y += 1
    return y


# --- Pillars ---
def pillar(x, z, high, whole):
    y0 = FLOOR + 1
    for i in range(-1, 3):
        for k in range(-1, 3):
            inside = 0 <= i <= 1 and 0 <= k <= 1
            for y in range(TOP.get((x + i, z + k), -1), y0):
                put(x + i, y, z + k, brick(y))
            if inside:
                continue
            if rnd.random() < .14:
                continue
            corner = i in (-1, 2) and k in (-1, 2)
            face = 'east' if i == -1 else 'west' if i == 2 else 'south' if k == -1 else 'north'
            put(x + i, y0, z + k, pick(('stone_brick_slab', 3), ('mossy_stone_brick_slab', 4)) if corner else stair(pick(('stone_brick', 3), ('mossy_stone_brick', 3), ('tuff_brick', 2)), face))
    for i in range(2):
        for k in range(2):
            for y in range(high):
                s = tuff(y0 + y)
                if whole and y == high - 1 or y == 1 and high > 3:
                    s = 'chiseled_tuff'
                if not whole and y >= high - 2 and rnd.random() < .3 + .3 * (y - high + 2):
                    if y == high - 1 or rnd.random() < .4:
                        put(x + i, y0 + y, z + k, pick(('tuff_brick_slab', 2), ('polished_tuff_slab', 1), (stair('tuff_brick', rnd.choice(['north', 'south', 'east', 'west'])), 3)))
                    break
                put(x + i, y0 + y, z + k, s)
    if whole:
        y = y0 + high
        for i in range(-1, 3):
            for k in range(-1, 3):
                if 0 <= i <= 1 and 0 <= k <= 1:
                    put(x + i, y, z + k, 'tuff_bricks')
                    continue
                if rnd.random() < .16:
                    continue
                corner = i in (-1, 2) and k in (-1, 2)
                face = 'east' if i == -1 else 'west' if i == 2 else 'south' if k == -1 else 'north'
                put(x + i, y, z + k, 'tuff_brick_slab[type=top]' if corner else stair('tuff_brick', face, 'top'))


PILLARS = [(11, -5, 7, True), (11, 4, 7, True), (8, -10, 4, False), (3, -13, 8, True), (-4, -13, 8, True), (-9, -10, 3, False),
           (-13, -6, 9, True), (-13, 4, 5, False), (-9, 7, 7, True), (-3, 9, 2, False), (3, 9, 6, True)]
for p in PILLARS:
    pillar(*p)


def beam_stone():
    return pick(('stone_bricks', 9), ('cracked_stone_bricks', 6), ('mossy_stone_bricks', 4), ('polished_andesite', 6), ('tuff_bricks', 3))


# The lintel in the north is whole. The one over the eastern gate broke, and its middle lies on the stairs.
for x in range(-5, 6):
    for z in (-13, -12):
        put(x, 14, z, beam_stone())
        if rnd.random() < .8:
            put(x, 15, z, pick(('stone_brick_slab', 4), ('mossy_stone_brick_slab', 3), (stair('stone_brick', 'south' if z < -12.5 else 'north'), 4), ('moss_block', 1)))
for z in list(range(-6, 0)) + [3, 4, 5, 6]:
    for x in (11, 12):
        if z in (-1, 3) and x == 12:
            continue
        put(x, 13, z, beam_stone())
        if z not in (-1, -2, 3) and rnd.random() < .7:
            put(x, 14, z, pick(('stone_brick_slab', 3), ('mossy_stone_brick_slab', 3), ('stone_bricks', 1)))
put(11, 13, -1, stair('stone_brick', 'north', 'top'))
put(11, 13, 3, stair('stone_brick', 'south', 'top'))

# --- A piece of wall behind the northern pillars, with a niche for a tablet ---
for a in range(196, 345):
    for step in (0, .5):
        t = math.radians(a + step)
        for thick in (0, .8):
            x, z = round((12.2 + thick) * math.cos(t)), round(-1.6 + (13.4 + thick) * math.sin(t))
            if (x, FLOOR + 1, z) in V or (x, z) not in TOP:
                continue
            high = 1.2 + 5.5 * noise(x / 3.2, z / 6, 7) + (2.2 if abs(x) < 7 else 0) - 1.2 * thick
            if abs(x) <= 1:
                high = 7 if thick else 0
            for y in range(TOP[x, z] + 1, FLOOR + 1 + int(high)):
                # A window on either side
                if abs(abs(x) - 8) <= 0 and y in (7, 8):
                    continue
                put(x, y, z, brick(y))
            y = FLOOR + 1 + int(high)
            if high > 1 and rnd.random() < .5:
                put(x, y, z, pick(('stone_brick_slab', 3), ('mossy_stone_brick_slab', 3), (stair('stone_brick', rnd.choice(['east', 'west'])), 3)))
for x in (-1, 0, 1):
    put(x, 5, -15, 'chiseled_stone_bricks' if x == 0 else stair('stone_brick', 'east' if x < 0 else 'west'))
    for y in range(6, 11):
        V.pop((x, y, -15), None)
put(0, 6, -15, 'vector_regnum:carved_spell_tablet')

# --- Two tall stones with old gold in them, and the white stone that the light ends on ---
for x in range(-1, 3):
    for y in range(5, 9):
        s = 'gold_block' if x in (0, 1) and y in (6, 7) else pick(('tuff_bricks', 4), ('polished_tuff', 3), ('chiseled_tuff_bricks', 2))
        put(x, y, -8, s)
put(-1, 9, -8, 'tuff_brick_slab')
put(0, 9, -8, stair('tuff_brick', 'west'))
del V[2, 8, -8]
for z in range(-4, 0):
    for y in range(5, 9):
        s = 'gold_block' if z in (-3, -2) and y in (6, 7) else pick(('tuff_bricks', 4), ('polished_tuff', 3), ('chiseled_tuff_bricks', 2))
        put(-8, y, z, s)
put(-8, 9, -4, stair('tuff_brick', 'north'))
put(-8, 9, -3, 'tuff_brick_slab')
del V[-8, 8, -1]
put(-4, 5, -1, 'polished_tuff')
put(-4, 6, -1, 'chiseled_quartz_block')


# --- Mana crystals that grow through the stone, a store on either side, and lines of conduit in the floor ---
def crystal(x, y, z, stage=3, kind='arcane'):
    put(x, y, z, f'vector_regnum:mana_crystal_node[affinity={kind},charge={(2, 4, 6, 8)[stage]},growth_stage={stage}]')


for c in [(-4, 7, -1), (7, 5, -9), (6, 5, -10, 2), (9, 5, -7), (10, 5, -8, 1), (7, 5, -11, 3), (-7, 5, -9), (-6, 5, -10, 2), (-8, 5, -8, 1), (-10, 5, -4, 2),
          (-11, 5, -2), (-10, 5, 2, 1), (-11, 5, 7, 2), (-7, 5, 5, 1), (9, 5, 3, 2), (8, 5, 6, 1), (13, 5, -6, 2), (-1, 5, -11, 1), (1, 5, -10, 0),
          (-6, 4, 2, 2), (6, 4, 4, 1), (5, 4, 7, 2)]:
    crystal(*c)
crystal(-3, 7, 9, 3)
crystal(8, 9, -10, 2)
crystal(9, top(9, -10) + 1, -10, 1)
for n, (x, z) in enumerate([(5, -6), (5, -5), (5, -4), (4, -4), (4, -3)]):
    put(x, FLOOR, z, 'vector_regnum:runed_conduit')
for n, (x, z) in enumerate([(-6, -6), (-6, -5), (-6, -4), (-5, -4), (-5, -3), (-4, -3)]):
    put(x, FLOOR, z, 'vector_regnum:resonant_conduit' if n % 2 else 'vector_regnum:runed_conduit')
put(5, 5, -7, 'vector_regnum:resonant_vault[affinity=arcane]{stored_mana:8000,affinity:"arcane"}')
put(-6, 5, -7, 'vector_regnum:runed_mana_cell[affinity=arcane]{stored_mana:1000,affinity:"arcane"}')
put(6, 5, -7, 'vector_regnum:raw_crystal_conduit')
put(-7, 5, -7, 'vector_regnum:raw_crystal_conduit')

# --- The stairs in the east ---
for x in range(13, 25):
    surface = FLOOR if x == 13 else 4 - (x - 13) // 2 if x % 2 else 4 - (x - 14) // 2
    for z in range(-4, 5):
        bank = TOP.get((x, z), -1)
        for y in range(surface + 1, 20):
            if abs(z) < 3 or y > bank:
                V.pop((x, y, z), None)
        if abs(z) <= 2:
            for y in range(-1, surface):
                put(x, y, z, 'stone')
            broken = noise(x / 1.5, z / 1.5, 9) < .24
            if x % 2 == 0 and x > 13:
                if broken:
                    put(x, surface, z, pick(('stone_brick_slab', 2), ('mossy_stone_brick_slab', 2)))
                else:
                    put(x, surface, z, stair(pick(('stone_brick', 5), ('mossy_stone_brick', 5), ('cobblestone', 1)), 'west'))
            else:
                put(x, surface, z, pick(('moss_block', 4), ('coarse_dirt', 3)) if broken else brick(6))
            TOP[x, z] = surface
        elif abs(z) == 3 and x > 14:
            for y in range(-1, max(bank, surface) + (1 if noise(x / 2, z, 10) > .35 else 0) + 1):
                put(x, y, z, brick(y + 3))
            TOP[x, z] = top(x, z)
# What fell from the gate
for x, z, s in [(17, 1, 'stone_bricks'), (17, 2, 'cracked_stone_bricks'), (16, 2, 'mossy_stone_bricks'), (15, -2, 'mossy_stone_brick_slab'), (9, -1, 'cracked_stone_bricks'),
                (9, -2, stair('stone_brick', 'north')), (21, -1, 'mossy_cobblestone')]:
    put(x, top(x, z) + (0 if x in (16,) else 1), z, s)

# --- A fallen pillar in the south-east, and loose stones ---
for n in range(7):
    x, z = 7 + n, 11 + n // 4
    if n == 3:
        continue
    y = max(top(x, z), top(x, z + 1)) + 1
    for k in range(2):
        for j in range(2):
            put(x, y + j, z + k, 'chiseled_tuff' if n in (1, 5) else tuff(6))
        for under in range(TOP.get((x, z + k), -1) + 1, y):
            put(x, under, z + k, 'mossy_cobblestone')
for n in range(46):
    a, r = rnd.uniform(0, 2 * math.pi), rnd.uniform(8.5, 23)
    x, z = round(r * math.cos(a)), round(r * math.sin(a) - 1.5)
    if abs(z) < 4 and x > 5 or any(math.hypot(x + .5 - f[0], z + .5 - f[2]) < f[3] + 1 for f in FREE) or (x, z) not in TOP or top(x, z) != TOP[x, z]:
        continue
    if not V[x, TOP[x, z], z].split('[')[0].endswith(('block', 'bricks', 'dirt', 'andesite', 'stone')):
        continue
    put(x, TOP[x, z] + 1, z, pick(('mossy_cobblestone', 5), ('mossy_stone_brick_slab', 4), ('stone_brick_slab', 3), ('tuff_brick_slab', 3), ('cobblestone', 2), ('mossy_stone_brick_wall', 1)))


# --- Trees and bushes. The leaves stay ---
def ball(x, y, z, rx, ry, state, thin=.12):
    for i in range(-math.ceil(rx), math.ceil(rx) + 1):
        for j in range(-math.ceil(ry), math.ceil(ry) + 1):
            for k in range(-math.ceil(rx), math.ceil(rx) + 1):
                if (i / rx) ** 2 + (j / ry) ** 2 + (k / rx) ** 2 <= 1 + rnd.uniform(-.25, .1) and rnd.random() > thin and (x + i, y + j, z + k) not in V:
                    put(x + i, y + j, z + k, state)


def tree(x, z, high, lean, wood='oak'):
    y0, leaves = TOP[x, z] + 1, f'{wood}_leaves[persistent=true]'
    px, pz = x, z
    for y in range(high):
        px, pz = round(x + lean[0] * (y / high) ** 1.5), round(z + lean[1] * (y / high) ** 1.5)
        put(px, y0 + y, pz, f'{wood}_log')
        if y == 0:
            for i, k in ((1, 0), (-1, 0), (0, 1)):
                if (x + i, z + k) in TOP and rnd.random() < .7:
                    put(x + i, TOP[x + i, z + k] + 1, z + k, f'{wood}_wood')
    for i, j, k, r in ((0, 0, 0, 2.8), (2, -1, 1, 2.1), (-2, -1, 1, 2.0), (1, -1, -2, 2.1), (-1, 1, -1, 1.8)):
        ball(px + i, y0 + high + j, pz + k, r, r * .62, leaves)


tree(8, -23, 6, (-2, 1))
tree(-19, 12, 6, (2, -1))
tree(-20, -13, 5, (1, 2))
tree(17, 13, 4, (1, 1))
for x, z, r in [(-15, -10, 1.4), (14, -9, 1.3), (-16, 1, 1.2), (12, 15, 1.4), (-8, 15, 1.3), (20, -7, 1.4), (-22, 3, 1.3), (1, -19, 1.5)]:
    ball(x, TOP[x, z] + 1, z, r, 1.1, rnd.choice(['azalea_leaves[persistent=true]', 'flowering_azalea_leaves[persistent=true]', 'oak_leaves[persistent=true]']), .1)

# --- Vines, moss and grass ---
SIDES = {'east': (1, 0), 'west': (-1, 0), 'south': (0, 1), 'north': (0, -1)}
FULL = ('bricks', 'tuff', 'stone', 'andesite', 'cobblestone')


def full(p):
    s = V.get(p, '')
    return '[' not in s and s.endswith(FULL) and not s.startswith('vector')


def free(x, y, z):
    return all(math.hypot(x + .5 - f[0], z + .5 - f[2]) > f[3] for f in FREE)


for (x, y, z) in sorted(V, key=lambda p: (-p[1], p[0], p[2])):
    if y < 6 or not full((x, y, z)) or V[x, y, z] == 'chiseled_tuff':
        continue
    for side, (i, k) in SIDES.items():
        # The stone is to that side of the vine
        a, c = x - i, z - k
        if (a, y, c) in V or not free(a, y, c) or noise(a / 3, c / 3 + y / 5, 11) < .5 or rnd.random() > .20:
            continue
        # Not over the gold, not in the beams of light
        if y < 9 and -9 < a < 9 and -8 < c < 1:
            continue
        for down in range(rnd.randint(1, 5)):
            if (a, y - down, c) in V or (a, y - down, c) in LATE or y - down < TOP.get((a, c), -1) + 1:
                break
            late(a, y - down, c, f'vine[{side}=true]')
for (x, z), y in sorted(TOP.items()):
    y = top(x, z)
    s, over = V.get((x, y, z), ''), (x, y + 1, z)
    if over in V or not free(x, y, z):
        continue
    middle, u = math.hypot(x, z) < 4.4, rnd.random()
    if s in ('grass_block', 'moss_block', 'coarse_dirt', 'rooted_dirt') and not middle:
        lush = noise(x / 3.5, z / 3.5, 12)
        if s != 'coarse_dirt' and u < .16 + .5 * lush and abs(z) > 2 or (x, z) in HOLES and u < .5:
            plant = pick(('short_grass', 60), ('fern', 14), ('azure_bluet', 4), ('oxeye_daisy', 4), ('allium', 3), ('cornflower', 3), ('dead_bush', 0), ('azalea', 2), ('tall_grass', 6 if far(x, z) > 16 else 0))
            if s == 'coarse_dirt':
                plant = 'short_grass'
            late(x, y + 1, z, plant)
        elif u > .93:
            late(x, y + 1, z, 'moss_carpet')
    elif full((x, y, z)) and not middle and u < .13 and noise(x / 3, z / 3, 13) > .4:
        late(x, y + 1, z, 'moss_carpet')


# --- Writing ---
def merged(cells):
    """Boxes of one state, as few as a simple search finds."""
    left, boxes = dict(cells), []
    for p in sorted(left, key=lambda p: (p[1], p[2], p[0])):
        if p not in left:
            continue
        s, (x, y, z) = left[p], p
        i = x
        while left.get((i + 1, y, z)) == s:
            i += 1
        k = z
        while all(left.get((a, y, k + 1)) == s for a in range(x, i + 1)):
            k += 1
        j = y
        while all(left.get((a, j + 1, c)) == s for a in range(x, i + 1) for c in range(z, k + 1)):
            j += 1
        for a in range(x, i + 1):
            for b in range(y, j + 1):
                for c in range(z, k + 1):
                    del left[a, b, c]
        boxes.append(((x, y, z), (i, j, k), s))
    return boxes


def at(p):
    return ' '.join('~' + (str(v) if v else '') for v in p)


def line(a, b, s, how=''):
    return f'setblock {at(a)} {s}{how}' if a == b else f'fill {at(a)} {at(b)} {s}{how}'


def write(name, title, lines):
    (OUT / f'{name}.mcfunction').write_text(f'# {title}. Written by make_build.py\n' + '\n'.join(lines) + '\n')


# What was there before goes, from the top down. Round, so no straight edge shows.
lines = ['# The trees around']
for y in range(34, -7, -4):
    for tag in ('logs', 'leaves'):
        lines.append(f'fill ~-40 ~{y} ~-40 ~40 ~{y + 3} ~38 air replace #minecraft:{tag}'.replace('~0 ', '~ '))
lines.append('# Room for the hill')
clear = {}
for x in range(-34, 35):
    for z in range(-36, 33):
        r = far(x, z)
        if r <= 34:
            clear[x, z] = 0 if r <= OWN else math.ceil((r - OWN) * .7)
for low in range(0, 6):
    layer = {(x, 0, z): 'air' for (x, z), v in clear.items() if v <= low}
    for a, b, _ in merged(layer):
        lines.append(line((a[0], low, a[2]), (b[0], low if low < 5 else 9, b[2]), 'air'))
        if low == 5:
            for y in (10, 18, 26):
                lines.append(line((a[0], y, a[2]), (b[0], y + 7, b[2]), 'air'))
write('build_clear', 'Clears the place', lines)

under = {}
for (x, z) in clear:
    r = far(x, z)
    high = -2 if r <= OWN else math.floor(-1 - (r - OWN) * .55)
    for y in range(-9, high + 1):
        under[x, y, z] = 'grass_block' if y == high and r > OWN else 'dirt'
lines = [f'fill ~-34 ~{y} ~-36 ~34 ~{y + 3} ~32 dirt replace water' for y in (-9, -5)]
lines += [line(a, b, s, ' keep') for a, b, s in merged(under)]
write('build_under', 'Fills what is hollow under the hill', lines)

soil = {p: s for p, s in V.items() if s in ('dirt', 'stone', 'grass_block', 'moss_block', 'coarse_dirt', 'rooted_dirt', 'gravel')}
rest = {p: s for p, s in V.items() if p not in soil}
write('build_hill', 'The hill', [line(*b) for b in merged(soil)])
write('build_stone', 'The ruin, its crystals and the trees', [line(*b) for b in merged(rest)])

lines = []
for p in sorted(LATE, key=lambda p: (-p[1], p[0], p[2])):
    s = LATE[p]
    if s == 'tall_grass':
        lines += [line(p, p, 'tall_grass[half=lower]'), line((p[0], p[1] + 1, p[2]), (p[0], p[1] + 1, p[2]), 'tall_grass[half=upper]')]
    else:
        lines.append(line(p, p, s))
write('build_growth', 'Vines, moss, grass and flowers', lines)

# The rim, on whatever ground is there: grass on bare earth, and plants.
lines = []
for (x, z) in sorted(clear):
    r = far(x, z)
    if r > OWN - 3.5:
        here = f'execute positioned ~{x} ~ ~{z} positioned over motion_blocking_no_leaves'.replace('~0 ', '~ ')
        if r > OWN:
            lines.append(f'{here} if block ~ ~-1 ~ dirt run setblock ~ ~-1 ~ grass_block')
            lines.append(f'{here} if block ~ ~-1 ~ stone run setblock ~ ~-1 ~ moss_block')
            if rnd.random() < .3:
                lines.append(f'{here} if block ~ ~-1 ~ grass_block if block ~ ~ ~ air run setblock ~ ~ ~ ' + pick(('short_grass', 9), ('fern', 2), ('oxeye_daisy', 1), ('cornflower', 1)))
write('build_edge', 'The rim of the hill', lines)

if len(sys.argv) > 1:
    Path(sys.argv[1]).write_text(json.dumps([[*p, s] for p, s in V.items()] + [[*p, s] for p, s in LATE.items()]))
for f in sorted(OUT.glob('build_*')):
    print(f.name, len(f.read_text().splitlines()))
