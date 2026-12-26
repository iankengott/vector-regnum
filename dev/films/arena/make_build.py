"""Writes functions/build_*.mcfunction: a ruined colosseum, its gateway, the processional way and the ritual circle.
Run it again after a change: python3 make_build.py
With a folder as argument it also reads the written functions back onto made-up wild land, checks the result and
draws PNG views of it there: python3 make_build.py /tmp/arena_views [view ...]
x east, y up, z south. The ground's top block is y -1, feet stand at y 0. Needs only the standard library."""
import math, re, struct, sys, time, zlib
from pathlib import Path

OUT = Path(__file__).resolve().parent / 'functions'
V = {}          # solid things, (x, y, z) -> block state
LATE = {}       # things that need something to hold on to, placed afterwards
SKY = 47        # everything above the ground is cleared up to here
DEEP = -14
SIDES = {'east': (1, 0), 'west': (-1, 0), 'south': (0, 1), 'north': (0, -1)}
BACK = {'east': 'west', 'west': 'east', 'south': 'north', 'north': 'south'}
LEFT = {'north': 'west', 'west': 'south', 'south': 'east', 'east': 'north'}   # counterclockwise


# --- Chance that does not depend on the order of the code ---
def chance(*p):
    h = 2166136261
    for v in p:
        h = ((h ^ (int(v) & 0xffffffff)) * 16777619) & 0xffffffff
        h ^= h >> 13
    h = (h * 0x5bd1e995) & 0xffffffff
    h ^= h >> 15
    h = (h * 0x27d4eb2d) & 0xffffffff
    return ((h ^ (h >> 16)) & 0xffffff) / 0x1000000


def noise(x, z, s=0, y=0.):
    """Smooth values from 0 to 1 in three directions."""
    i, j, k = math.floor(x), math.floor(y), math.floor(z)
    u, v, w = x - i, y - j, z - k
    u, v, w = u * u * (3 - 2 * u), v * v * (3 - 2 * v), w * w * (3 - 2 * w)
    total = 0
    for a, p in ((0, 1 - u), (1, u)):
        for c, q in ((0, 1 - w), (1, w)):
            for b, o in ((0, 1 - v), (1, v)):
                if p * q * o:
                    total += p * q * o * chance(i + a, j + b, k + c, s)
    return total


def smooth(t):
    t = max(0, min(1, t))
    return t * t * (3 - 2 * t)


def choose(u, *kinds):
    """The kind at u (0 to 1) along a row of (name, share)."""
    u *= sum(w for _, w in kinds)
    for name, w in kinds:
        u -= w
        if u < 0:
            return name
    return kinds[-1][0]


# --- Stone. Patches from smooth noise with a little grain, so it reads as age and not as static ---
def stone(kind, x, y, z):
    grain = chance(x, y, z, 1)
    patch = noise(x / 5, z / 5, 2, y / 4)
    u = max(0, min(.999, (patch - .5) * 1.5 + .5 + (grain - .5) * .34))
    wet = max(0, (7 - y) / 7) * .55 + (.12 if z < -10 or x < -20 else 0) + (.3 if gone(x, z) > .3 else 0)
    if kind not in ('dark', 'copper') and noise(x / 3.5, z / 3.5, 3, y / 3) * 1.25 + (chance(x, y, z, 4) - .5) * .35 < wet:
        return 'mossy_cobblestone' if chance(x, y, z, 5) < .22 else 'mossy_stone_bricks'
    if kind == 'wall':
        return choose(u, ('tuff_bricks', 30), ('stone_bricks', 40), ('andesite', 9), ('cracked_stone_bricks', 14), ('tuff_bricks', 7))
    if kind == 'upper':
        return choose(u, ('tuff_bricks', 14), ('stone_bricks', 40), ('andesite', 9), ('cracked_stone_bricks', 17), ('polished_andesite', 12), ('stone_bricks', 10))
    if kind == 'shaft':
        if y > 9:
            return choose(u, ('polished_andesite', 50), ('stone_bricks', 25), ('polished_tuff', 25))
        return choose(u, ('polished_tuff', 45), ('tuff_bricks', 25), ('polished_andesite', 30))
    if kind == 'seat':
        return choose(u, ('stone_bricks', 24), ('polished_andesite', 32), ('andesite', 12), ('stone_bricks', 14), ('cracked_stone_bricks', 14), ('tuff_bricks', 8))
    if kind == 'pale':
        return choose(u, ('polished_andesite', 70), ('andesite', 20), ('stone_bricks', 10))
    if kind == 'dark':
        return choose(u, ('polished_deepslate', 40), ('deepslate_bricks', 45), ('cracked_deepslate_bricks', 15))
    if kind == 'copper':
        return choose(u, ('waxed_weathered_cut_copper', 75), ('waxed_oxidized_cut_copper', 25))
    if kind == 'pave':
        return choose(u, ('stone_bricks', 22), ('polished_andesite', 22), ('tuff_bricks', 16), ('cracked_stone_bricks', 16), ('andesite', 10), ('gravel', 5), ('coarse_dirt', 9))
    if kind == 'rubble':
        return choose(max(0, min(.999, (patch - .5) * 1.7 + .5 + (grain - .5) * .4)), ('cobblestone', 14), ('tuff', 14), ('mossy_cobblestone', 18), ('andesite', 12), ('cracked_stone_bricks', 14), ('tuff_bricks', 12), ('mossy_stone_bricks', 16))
    raise KeyError(kind)


TRIM = {'wall': 'tuff_brick', 'upper': 'stone_brick', 'shaft': 'polished_tuff', 'seat': 'stone_brick', 'pale': 'polished_andesite',
        'dark': 'polished_deepslate', 'copper': 'waxed_weathered_cut_copper', 'moss': 'mossy_stone_brick', 'tile': 'deepslate_tile'}


def trim(kind, x, y, z):
    if kind in ('wall', 'upper', 'seat') and noise(x / 3.5, z / 3.5, 3, y / 3) * 1.25 < .4 * max(0, (8 - y) / 8) + (.3 if gone(x, z) > .3 else .08):
        kind = 'moss'
    return TRIM[kind]


def stairs(kind, facing, half='bottom'):
    return f'{kind}_stairs[facing={facing},half={half},shape=straight]'


def slab(kind, half='bottom'):
    return f'{kind}_slab[type={half}]'


def put(x, y, z, state):
    V[x, y, z] = state


def late(x, y, z, state):
    if (x, y, z) not in V and (x, y, z) not in LATE:
        LATE[x, y, z] = state


def outward(x, z):
    if abs(x) > abs(z):
        return 'east' if x > 0 else 'west'
    return 'south' if z > 0 else 'north'


# --- The round plan. Degrees: 0 south, 90 east, 180 north, 270 west. 32 bays, one of them is the gateway ---
BAY = 360 / 32


def turn(x, z):
    return math.degrees(math.atan2(x, z)) % 360


def spot(deg, r):
    return r * math.sin(math.radians(deg)), r * math.cos(math.radians(deg))


def cell(deg, r):
    x, z = spot(deg, r)
    return round(x), round(z)


def gone(x, z):
    """How far the stands have fallen here, 0 to 1. The north-west, down to just south of west for the low sun."""
    return fallen(turn(x, z))


def fallen(a):
    return smooth((a - 200) / 20) * smooth((289 - a) / 15)


BREACH = 245    # the way through the rubble, in degrees


def off_breach(x, z):
    """Steps to the side of the middle of the breach."""
    ux, uz = spot(BREACH, 1)
    return abs(x * uz - z * ux) if x * ux + z * uz > 0 else 99


def whole_until(x, z, r):
    """Above this nothing of the stands is left."""
    half = math.floor((turn(x, z) + BAY / 4) / (BAY / 2))
    t = fallen(half * BAY / 2)
    rough = (noise(x / 3.2, z / 3.2, 21) - .5) * (1.7 + 4.5 * t)
    if r >= 35.5:
        lost = (0, 0, 0, 1, 0, 2, 0, 3)[int(chance(half, 22) * 8)]
        high = (1 - t) * (21.6 - lost) + t * (1.5 + 4 * chance(half, 23))
        # Two piers still stand alone in the gap
        for pier, up in ((19.5, 18.5), (21.5, 9.5)):
            s = math.radians(turn(x, z) - pier * BAY) * r
            if abs(s) < 2.6 and r < 41.6:
                high = max(high, up - 1.1 * abs(s) + rough)
        return high + rough * .8
    return (1 - t) * 13 + t * (2.4 + 2 * chance(half, 24)) + rough * t


# --- The land: a terrace, higher and lower by a block or two where nobody walks ---
def outside(x, z):
    """Steps beyond the rim of the terrace, below 0 on it."""
    a = math.hypot(x, z) - 48.5
    b = math.hypot(x, z - max(46, min(79, z))) - 26.5
    k = 9
    h = max(k - abs(a - b), 0) / k
    return min(a, b) - h * h * k / 4 + (noise(x / 9, z / 9, 31) - .5) * 7 + (noise(x / 3, z / 3, 32) - .5) * 1.6


def swell(x, z):
    """The top block of the terrace."""
    quiet = min((math.hypot(x, z) - 45) / 6, (abs(x) - 9) / 6, (math.hypot(x, z - 70) - 16) / 5)
    return -1 + round(max(0, min(1, quiet)) * (3.1 * noise(x / 8, z / 8, 33) - .75)) if quiet > 0 else -1


RIM = 10
EDGE = {}       # (x, z) -> steps beyond the rim, 0 on the terrace
TOP = {}        # (x, z) -> top block of our own ground
for x in range(-64, 65):
    for z in range(-64, 121):
        d = outside(x, z)
        if d < RIM:
            EDGE[x, z] = max(0, d)
            TOP[x, z] = swell(x, z)


def turf(x, z):
    n = noise(x / 4, z / 4, 34)
    g = chance(x, z, 35)
    if n < .24:
        return choose(g, ('moss_block', 6), ('grass_block', 4))
    if n > .77:
        return choose(g, ('coarse_dirt', 5), ('grass_block', 5), ('rooted_dirt', 2))
    return 'grass_block'


# --- The sand ---
for x in range(-23, 24):
    for z in range(-23, 24):
        r = math.hypot(x, z)
        if r >= 22.5:
            continue
        g, n = chance(x, z, 41), noise(x / 4.5, z / 4.5, 42)
        track = abs(r - 15.5 - 1.5 * noise(x / 6, z / 6, 43)) < 1.1     # where the chariots went
        if n + .2 * (g - .5) > .74:
            s = 'coarse_dirt' if g < .6 else 'gravel'
        elif n + .3 * (g - .5) < .30:
            s = 'smooth_sandstone'
        elif track and g < .55:
            s = 'smooth_sandstone' if g < .4 else 'gravel'
        else:
            s = 'gravel' if r > 20.6 and g < .35 else 'coarse_dirt' if r > 21 and g > .8 else 'sand'
        put(x, -1, z, s)
        put(x, -2, z, 'sandstone')

# The dais: one step, rings of dark and light
for x in range(-4, 5):
    for k in range(-4, 5):
        z, r = k - 14, math.hypot(x, k)
        if abs(x) + abs(k) > 6:
            continue
        put(x, -1, z, 'tuff_bricks')
        if max(abs(x), abs(k)) == 4 or abs(x) + abs(k) == 6:
            put(x, 0, z, stairs('polished_tuff', BACK[outward(x, k)]))
        else:
            put(x, 0, z, 'chiseled_tuff_bricks' if r < .5 else 'polished_deepslate' if r < 1.8 else 'chiseled_tuff' if r < 2.3 else 'polished_tuff' if chance(x, z, 44) < .8 else 'tuff_bricks')

# --- The stands ---
ROWS = [(26, 4), (27.45, 5), (28.9, 6), (30.35, 7), (33, 9), (34.4, 10), (35.8, 11)]    # where a row begins, its top block


def seat(r):
    y = 3
    for front, top in ROWS:
        if r >= front:
            y = top
    return y


def low_arch(s, y):
    return 0 <= y <= 4 and abs(s) < 2.35 or y > 4 and (y - 4) ** 2 + s * s < 2.5 ** 2


def high_arch(s, y):
    return 12 <= y <= 14 and abs(s) < 2.05 or y > 14 and (y - 14) ** 2 + s * s < 2.5 ** 2


STANDS = [(x, z) for x in range(-45, 46) for z in range(-45, 46) if 22.5 <= math.hypot(x, z) < 43.2]
for x, z in STANDS:
    r, a = math.hypot(x, z), turn(x, z)
    bay = round(a / BAY) % 32
    s = math.radians((a - bay * BAY + 180) % 360 - 180) * r             # along the wall from the middle of the bay
    edge = math.radians(BAY) * r / 2 - abs(s)                           # from the middle of the pier
    p23 = edge * 23 / r
    inner = r < 23.5

    # The podium: base, pilasters with panels between them, a cornice, and small niches in every other bay
    if r < 26:
        for y in range(0, 4):
            if inner:
                pier = p23 < .95
                if y == 0:
                    put(x, y, z, stone('dark', x, y, z))
                elif y == 3:
                    put(x, y, z, stone('pale', x, y, z))
                elif pier:
                    put(x, y, z, stone('shaft', x, y, z))
            elif r < 24.6 and bay % 2 and abs(s) < .75 and y in (1, 2):
                continue
            else:
                put(x, y, z, stone('wall', x, y, z) if y < 3 else stone('pave', x, y, z).replace('gravel', 'tuff_bricks').replace('coarse_dirt', 'mossy_stone_bricks'))
        if inner:
            broken = noise(x / 3, z / 3, 51)
            if p23 < .95:
                put(x, 4, z, stone('shaft', x, 4, z))
                put(x, 5, z, slab('polished_tuff'))
            elif broken > .33:
                put(x, 4, z, 'tuff_brick_wall' if broken > .42 else slab(trim('wall', x, 4, z)))
        continue

    # Seats and what is under them
    if r < 39:
        y1 = seat(r)
        for y in range(0, y1 + 1):
            if r >= 36 and y < 8:
                if y == 7 and edge < .8:
                    put(x, y, z, stone('wall', x, y, z))                # ribs of the vault in the walk below
                continue
            put(x, y, z, stone('seat' if y >= y1 - 1 else 'dark' if r > 34.8 and y < 8 else 'wall', x, y, z))    # dark behind the arches
        # Doors to the inside, in the wall between the lower and the upper rows
        door = bay % 4 == 0 and bay != 16
        if door and 33 <= r < 36.5 and abs(s) < 2.6:
            if abs(s) < 1.2:
                for y in (8, 9):
                    V.pop((x, y, z), None)
                put(x, 10, z, stone('dark', x, 10, z))
            elif r < 34.4:
                put(x, 10, z, stone('shaft', x, 10, z))
            if r < 34.4:
                put(x, 11, z, slab('polished_deepslate'))
        continue

    # The outer wall. Two orders of arches between engaged pillars, a frieze under each cornice
    main, pil = r < 40.5, 40.5 <= r < 41.5
    lower = pil and edge < 1.05
    upper = pil and edge < .75
    if main or pil:
        for y in range(0, 22):
            if main:
                if low_arch(s, y) or high_arch(s, y):
                    continue
                rim = low_arch(s * .74, y - 1 if y > 4 else y) and y < 8 or high_arch(s * .7, y - 1 if y > 14 else y) and 12 <= y < 18
                if y == 21 and not (edge < 1.3 or noise(x / 2, z / 2, 52) > .62):
                    continue
                if y == 20 and abs(s) < .8 or y == 19 and abs(s) < .8 and bay % 2:
                    continue
                kind = 'pale' if rim else 'pale' if y in (8, 18) else 'wall' if y < 9 else 'upper'
                if y == 17 and edge > .9 and r > 39.6:
                    kind = 'copper' if edge > 2.2 else kind
                put(x, y, z, stone(kind, x, y, z))
            elif y in (8, 18):
                put(x, y, z, stone('pale', x, y, z))
            elif lower and y < 8:
                put(x, y, z, stone('dark' if y < 2 else 'shaft', x, y, z) if y != 7 else 'chiseled_tuff')
            elif 9 < y < 12 and edge < 1.05:
                put(x, y, z, stone('shaft', x, y, z))
            elif upper and 11 < y < 18:
                put(x, y, z, stone('shaft', x, y, z) if y != 17 else 'chiseled_tuff')
            elif edge < .75 and y in (19, 20):
                put(x, y, z, stone('shaft', x, y, z))
            elif y == 0:
                put(x, y, z, stairs(trim('wall', x, y, z), BACK[outward(x, z)]) if abs(s) > 2.5 else slab(trim('wall', x, y, z)))
        if pil:
            put(x, 9, z, stone('pale', x, 9, z))
            put(x, 19, z, slab('polished_andesite')) if (x, 19, z) not in V else None
    elif r < 42.45:
        put(x, 9, z, stairs(trim('pale', x, 9, z), BACK[outward(x, z)], 'top'))
        if edge < 1.05:
            put(x, 0, z, stone('dark', x, 0, z))
            put(x, 1, z, slab('polished_deepslate'))
        put(x, 18, z, stairs(trim('pale', x, 18, z), BACK[outward(x, z)], 'top'))
        put(x, 10, z, slab('polished_andesite'))

# Rounded heads for the arches: a step upside down in each corner
for x, z in STANDS:
    if 39 <= math.hypot(x, z) < 40.5:
        for y in (5, 6, 15, 16):
            if (x, y, z) in V or (x, y + 1, z) not in V:
                continue
            along = ('north', 'south') if abs(x) > abs(z) else ('east', 'west')
            solid = [w for w in along if V.get((x + SIDES[w][0], y, z + SIDES[w][1]), '_stairs').find('_stairs') < 0]
            if len(solid) == 1:
                put(x, y, z, stairs('polished_andesite', solid[0], 'top'))

# Rails in the upper arches and pillars of the gallery behind them, with what is left of its beam and roof
for x, z in STANDS:
    r, a = math.hypot(x, z), turn(x, z)
    if 39.4 <= r < 40.5 and high_arch(math.radians((a - round(a / BAY) * BAY)) * r, 12) and noise(x / 3, z / 3, 53) > .36:
        put(x, 12, z, 'tuff_brick_wall')
    kept = noise(x / 6, z / 6, 54) + (.18 if 20 < a < 175 else -.02)
    if 36 <= r < 37 and kept > .5:
        put(x, 17, z, stone('upper', x, 17, z))
    if 36 <= r < 39 and kept + .15 * chance(x, z, 55) > .62:
        put(x, 18, z, slab('stone_brick' if chance(x, z, 56) < .7 else 'mossy_stone_brick'))
for n in range(64):
    x, z = cell((n + .5) * BAY / 2, 36.5)
    beam = (x, 17, z) in V
    up = 17 if beam else 13 + int(4 * chance(n, 57))
    for y in range(12, up):
        put(x, y, z, 'polished_deepslate' if y == 12 else 'chiseled_tuff' if y == 16 else 'polished_tuff')

# A shadow under the lip of every row, and flights of steps that cut through them
AISLES = [k * 45 + 22.5 for k in range(8)]
for x, z in STANDS:
    r, a = math.hypot(x, z), turn(x, z)
    if not 24.5 <= r < 36.6:
        continue
    out, y1 = outward(x, z), seat(r)
    i, k = SIDES[out]
    aisle = min(abs(math.radians((a - b + 180) % 360 - 180) * r) for b in AISLES) < 1.25
    if (x, y1, z) not in V or V[x, y1, z].startswith('deepslate'):
        continue
    if aisle:
        after = seat(math.hypot(x + i, z + k))
        put(x, y1, z, 'deepslate_tiles' if chance(x, z, 58) < .8 else 'cracked_deepslate_tiles')
        if after > y1:
            if after - y1 == 2:
                put(x, y1 + 1, z, 'deepslate_tiles')
                put(x, y1 + 2, z, stairs('deepslate_tile', out))
                put(x - i, y1 + 1, z - k, stairs('deepslate_tile', out))
            else:
                put(x, y1 + 1, z, stairs('deepslate_tile', out))
        continue
    lip = seat(math.hypot(x - i, z - k)) < y1 or r < 27 and seat(math.hypot(x - i, z - k)) < y1
    if lip and r > 25.5:
        worn = noise(x / 3, z / 3, 59) + .35 * (chance(x, z, 60) - .5)
        if worn < .2:
            del V[x, y1, z]
        elif worn < .29:
            put(x, y1, z, slab(trim('seat', x, y1, z)))
        else:
            put(x, y1, z, stairs('polished_andesite' if noise(x / 5, z / 5, 61) > .55 else trim('seat', x, y1, z), out, 'top'))

# --- The seat of honour in the north, behind the dais ---
for x in range(-9, 10):
    for z in range(-36, -21):
        r = math.hypot(x, z)
        if r < 22.5 or z < -34:
            continue
        for y in range(6 if abs(x) < 8 else 12, 17):
            if z > -33 and abs(x) <= 7:
                V.pop((x, y, z), None)
        if abs(x) <= 7 and z <= -23:
            for y in range(0, 6):
                panel = z == -23 and y in (1, 2, 3) and abs(x) % 3 != 0 and abs(x) < 7
                if panel:
                    V.pop((x, y, z), None)
                else:
                    put(x, y, z, stone('dark' if y in (0, 5) and z > -25 else 'wall', x, y, z))
            if z < -24 and abs(x) < 7:
                put(x, 5, z, 'polished_deepslate' if (x + z) % 2 else 'polished_tuff')
        if abs(x) == 7 and -31 <= z <= -25:
            for y in range(6, 9 - (z == -25)):
                put(x, y, z, stone('wall', x, y, z))
            put(x, 9 - (z == -25), z, slab('polished_andesite'))
        if z in (-32, -33) and abs(x) <= 7:
            for y in range(6, 14):
                if z == -32 and abs(x) in (0, 1, 2, 5) and y < 12 - (abs(x) in (2, 5)):
                    continue
                put(x, y, z, stone('shaft' if abs(x) in (3, 4, 6, 7) else 'wall', x, y, z))
for x in (-6, -3, 3, 6):                       # pillars; the second from the west is broken
    up = 9 if x == -3 else 13
    for y in range(6, up):
        put(x, y, -24, 'polished_deepslate' if y == 6 else 'chiseled_tuff' if y == 12 else 'polished_tuff')
    for name, (i, k) in SIDES.items():
        put(x + i, 6, -24 + k, stairs('polished_deepslate', BACK[name]))
        if up == 13:
            put(x + i, 12, -24 + k, stairs('polished_tuff', BACK[name], 'top'))
    if up == 9:
        put(x, 9, -24, slab('polished_tuff'))
for x in range(-7, 8):
    if x in (-4, -3, -2):
        continue
    for z in (-25, -24):
        put(x, 13, z, stone('pale', x, 13, z))
        if x > -2:
            high = 14 + max(0, 3 - (abs(x) + 1) // 2)
            for y in range(14, high):
                put(x, y, z, 'waxed_weathered_cut_copper' if y == 14 and abs(x) <= 1 and z == -24 else stone('upper', x, y, z))
            put(x, high, z, stairs('polished_andesite', 'west' if x > 0 else 'east') if x % 2 else slab('polished_andesite'))
put(-5, 14, -24, stairs('polished_andesite', 'west'))
for x in (-6, 3, 6):                           # beams to the back wall
    for z in range(-31, -25):
        if not (x == 3 and z in (-28, -29)):
            put(x, 13, z, stairs('dark_oak', 'east' if x < 0 else 'west', 'top') if x != 3 else 'stripped_dark_oak_log[axis=z]')
for x in (-1, 0, 1):
    put(x, 6, -30, slab('polished_deepslate') if x else 'chiseled_deepslate')
    put(x, 6, -29, stairs('polished_deepslate', 'north'))
put(0, 7, -30, stairs('polished_deepslate', 'north'))
for x in (-1, 1):
    put(x, 6, -30, 'polished_deepslate')
    put(x, 7, -30, 'polished_blackstone_wall')

# --- What fell: cut it away, then heap it up ---
HONOUR = {(x, z) for x in range(-9, 10) for z in range(-36, -21)}
for p in sorted(V):
    x, y, z = p
    r = math.hypot(x, z)
    if 22.5 <= r < 43.2 and y >= 0 and not ((x, z) in HONOUR and abs(x) < 8 and z > -34) and y > whole_until(x, z, r):
        del V[p]


def heap(x, z):
    """How high the rubble lies."""
    r, t = math.hypot(x, z), gone(x, z)
    if r < 23.5 or r > 53 or t <= 0:
        return -1
    h = 4.6 * smooth((r - 22) / 5) * smooth((53 - r) / 14)
    h = h * t + (noise(x / 3.6, z / 3.6, 71) - .5) * 5.2 * min(1, 2 * t) * smooth((54 - r) / 8)
    way = smooth((off_breach(x, z) - 2) / 5)
    h = h * way + (1 - way) * min(h, 1.2)
    return math.floor(h - .4)


RUBBLE = {}
for x in range(-54, 5):
    for z in range(-54, 20):
        h, r = heap(x, z), math.hypot(x, z)
        if h < 0 or (x, z) not in EDGE or EDGE[x, z] > 0:
            continue
        base = TOP[x, z] if r > 43 else -1
        for y in range(base + 1, h + 1):
            if (x, y, z) not in V:
                soil = noise(x / 3.5, z / 3.5, 72) > .6 and y == h
                put(x, y, z, choose(chance(x, z, 73), ('grass_block', 5), ('moss_block', 4), ('coarse_dirt', 4)) if soil else stone('rubble', x, y, z))
        if h > base and (x, h + 1, z) not in V:
            RUBBLE[x, z] = h
            g = chance(x, z, 74)
            if g < .16 and off_breach(x, z) > 3:
                put(x, h + 1, z, slab('mossy_stone_brick' if g < .06 else 'cobblestone' if g < .1 else 'tuff_brick'))
            elif g < .22 and off_breach(x, z) > 4:
                put(x, h + 1, z, stairs('mossy_stone_brick' if g < .19 else 'tuff_brick', list(SIDES)[int(chance(x, z, 75) * 4)], 'top' if g > .205 else 'bottom'))
# The way through stays open
for p in list(V):
    x, y, z = p
    if y >= 3 and 22 < math.hypot(x, z) < 56 and off_breach(x, z) < 4.6:
        del V[p]
for p in list(V):
    x, y, z = p
    if y in (1, 2) and 22 < math.hypot(x, z) < 26 and off_breach(x, z) < 2.6 + chance(x, z, 76):
        del V[p]


def lump(cx, cy, cz, size, yaw, tilt, kind='wall', drum=False):
    """A piece of wall as it came down, or a drum of a pillar."""
    a, b = math.radians(yaw), math.radians(tilt)
    reach = math.ceil(max(size)) + 2
    for x in range(round(cx) - reach, round(cx) + reach + 1):
        for z in range(round(cz) - reach, round(cz) + reach + 1):
            for y in range(max(0, round(cy) - reach), round(cy) + reach + 1):
                u, v, w = x - cx, y - cy, z - cz
                u, w = u * math.cos(a) + w * math.sin(a), -u * math.sin(a) + w * math.cos(a)
                u, v = u * math.cos(b) + v * math.sin(b), -u * math.sin(b) + v * math.cos(b)
                inside = abs(u) <= size[0] and (math.hypot(v, w) <= size[1] if drum else abs(v) <= size[1] and abs(w) <= size[2])
                if inside and (x, y, z) not in V and y > TOP.get((x, z), -1):
                    put(x, y, z, stone(kind, x, y, z))


for deg, r, y, size, yaw, tilt, kind in [(222, 47, 1.6, (3, 1.5, 1.3), 20, 28, 'upper'), (259, 46.5, 1.5, (2.6, 1.4, 1.6), 70, -24, 'wall'), (268, 49, 1, (1.8, 1.2, 1.4), 10, 12, 'upper'),
                                         (232, 51, .8, (1.6, 1.3, 1.2), 50, 30, 'wall'), (228, 31, 4.4, (2.4, 1.2, 1.3), 35, -20, 'upper'), (263, 32, 4, (2.2, 1.2, 1.2), 100, 25, 'upper'),
                                         (276, 45.5, 1.2, (1.7, 1.2, 1.2), 5, -15, 'wall')]:
    x, z = spot(deg, r)
    lump(x, y, z, size, yaw, tilt, kind)
for n in range(4):                             # a pillar that broke into drums
    x, z = spot(214 - 2.6 * n, 46.6 + .9 * n)
    lump(x, 1, z, (1.35, 1.25), 60 + 9 * n, 0, 'shaft', True)

# --- The gateway in the south, through all of the stands ---
for p in list(V):
    x, y, z = p
    if y >= 0 and z >= 21 and (abs(x) <= 7 or abs(x) <= 10 and z >= 38):
        del V[p]
VAULT = [14, 14, 13, 12]                       # underside of the solid vault at |x|
RIBS = {23, 24, 25, 29, 30, 34, 38, 39, 40, 41, 42}
ROOF = {23: 17, 24: 17, 25: 17, 29: 15, 30: 15, **{z: 17 for z in range(34, 42)}}
for z in range(23, 43):
    high = ROOF.get(z, 12)
    for side in (-1, 1):
        for w in range(4, 8):
            x = side * w
            if w == 7 and 26 <= z <= 38:       # against the seats
                for y in range(0, seat(math.hypot(x, z)) + 1):
                    put(x, y, z, stone('wall', x, y, z))
                continue
            for y in range(0, high + 1):
                if w == 4 and z not in RIBS and 1 <= y <= 8:
                    continue
                kind = 'dark' if y == 0 or y == 1 and z in RIBS else 'shaft' if w == 4 and z in RIBS else 'pale' if y in (10, 17) else 'wall'
                put(x, y, z, stone(kind, x, y, z))
            if w == 4 and z not in RIBS:
                before, after = z - 1 in RIBS, z + 1 in RIBS
                if before or after:
                    put(x, 8, z, stairs('tuff_brick', 'north' if before else 'south', 'top'))
                else:
                    late(x, 8, z, 'chain[axis=y]')
                    late(x, 7, z, 'lantern[hanging=true]')
            elif w == 4 and y == high:
                put(x, 10, z, stone('pale', x, 10, z))
        if high == 12:                         # the open stretches have a broken rim
            for w in (4, 5, 6):
                g = noise(z / 2, w / 2 + 9 * side, 81)
                put(side * w, 13, z, stone('upper', side * w, 13, z)) if g > .62 else put(side * w, 13, z, slab('stone_brick')) if g > .4 else None
    if z in ROOF:
        hole = z in (35, 36)
        for x in range(-3, 4):
            under = VAULT[abs(x)]
            for y in range(under, high + 1):
                if hole and (abs(x - 1) < 1.6 + (z == 35)):
                    continue
                put(x, y, z, stone('dark' if y == under and z in (23, 29, 30, 41) else 'wall' if y < 17 else 'pale', x, y, z))
            if x and not (hole and abs(x - 1) < 1.6 + (z == 35)):
                put(x, under - 1, z, stairs('polished_deepslate' if z in (23, 29, 30, 41) else 'tuff_brick', 'east' if x > 0 else 'west', 'top'))
# The inner front: pillars with a panel, a stepped gable that lost its middle
for side in (-1, 1):
    for w in (5, 6):
        for y in range(2, 10):
            V.pop((side * w, y, 23), None)
        put(side * w, 1, 23, stairs('polished_deepslate', 'south'))
        put(side * w, 10, 23, stairs('polished_andesite', 'south', 'top'))
        put(side * w, 13, 23, 'waxed_weathered_cut_copper')
        put(side * w, 15, 23, 'chiseled_tuff_bricks')
for z in (23, 24, 25):
    for x in range(-7, 8):
        rise = 3 - (abs(x) + 1) // 3
        for y in range(18, 18 + rise):
            if -2 <= x <= 1 and y > 18 or x in (-1, 0) and y == 18:
                continue
            put(x, y, z, stone('upper', x, y, z))
        if not -2 <= x <= 1:
            put(x, 18 + rise, z, stairs('polished_andesite', 'west' if x > 0 else 'east') if (abs(x) + 1) % 3 == 0 else slab('polished_andesite'))
# The outer front between the two towers
for x in range(-3, 4):
    for y in range(VAULT[abs(x)], 22):
        for z in (39, 40, 41):
            if y == 21 and noise(x / 2, z / 2, 82) < .5:
                continue
            niche = z == 41 and y in (19, 20) and x in (-2, 0, 2)
            if not niche:
                put(x, y, z, stone('upper', x, y, z) if y != 18 else stone('pale', x, y, z))
        if y <= VAULT[abs(x)] + 1:
            put(x, y, 42, 'waxed_weathered_cut_copper' if x == 0 else stone('dark', x, y, 42))
    put(x, 17, 42, stairs('polished_andesite', 'north', 'top'))
    put(x, 18, 42, slab('polished_andesite'))
    if x in (-2, 0, 2):
        put(x, 19, 40, 'waxed_weathered_cut_copper')
        put(x, 20, 40, 'waxed_weathered_cut_copper')
put(-2, 16, 42, 'chiseled_tuff_bricks')
put(2, 16, 42, 'chiseled_tuff_bricks')
# The towers
for side in (-1, 1):
    for w in range(4, 11):
        for z in range(38, 47):
            x = side * w
            foot = w == 10 or z == 46
            corner = w in (4, 9) or z in (39, 45)
            for y in range(0, 24):
                if foot:
                    if y < 2:
                        put(x, y, z, stone('dark', x, y, z))
                    elif y == 2:
                        put(x, y, z, stairs('polished_deepslate', 'north' if z == 46 else 'west' if side > 0 else 'east'))
                    elif y == 17:
                        put(x, y, z, stairs('polished_andesite', 'north' if z == 46 else 'west' if side > 0 else 'east', 'top'))
                    elif y == 18:
                        put(x, y, z, slab('polished_andesite'))
                    continue
                if z == 38 and y > 17:
                    continue
                front = z == 45 and 5 < w < 9 - 1 or z == 45 and w in (5, 8)
                flank = w == 9 and 40 < z < 44
                if (front and 5 <= w <= 8 or flank) and 4 <= y <= 15:
                    continue                    # a panel one deep
                if y >= 19 and (w in (4, 9) or z in (39, 45)):
                    continue                    # the upper part is smaller
                if y >= 19 and z == 44 and w in (6, 7) and 19 < y < 23:
                    continue
                if side < 0 and y >= 20 and w + (45 - z) * .6 + (y - 20) * .9 > 9.6 + 2 * noise(z / 2, y / 2, 83) and not (w <= 7 and z <= 43 and w >= 5):
                    continue                    # the western one lost a corner
                kind = 'dark' if y < 2 else 'pale' if y in (17, 18, 23) else 'shaft' if corner and y < 17 else 'wall' if y < 9 else 'upper'
                put(x, y, z, stone(kind, x, y, z))
            if (z == 45 and 5 <= w <= 8 or w == 9 and 40 < z < 44) and w < 10:
                put(x, 15, z, stairs('tuff_brick', 'north' if z == 45 else 'west' if side > 0 else 'east', 'top'))
                put(x, 4, z, slab('polished_deepslate'))
    for w in (6, 7):                            # copper plates behind the opening of the upper part
        for y in (20, 21, 22):
            if (side * w, y, 43) in V:
                put(side * w, y, 43, 'waxed_weathered_cut_copper' if y != 21 else 'chiseled_tuff_bricks')
    for w in range(4, 10):
        for z in range(39, 46):
            if (w in (4, 9) or z in (39, 45)) and (side * w, 18, z) in V and (side * w, 19, z) not in V:
                put(side * w, 19, z, slab('waxed_weathered_cut_copper'))

# --- Fire. Bowls on pillars; soul fire where the magic is ---
FIRES, BOWLS = [], []


def bowl(x, y, z, soul=False, big=True, plinth=2):
    """y is the block that the pillar stands on, plus one."""
    for j in range(plinth):
        put(x, y + j, z, 'polished_deepslate' if j == 0 else 'chiseled_tuff')
    y += plinth
    put(x, y, z, 'polished_deepslate')
    fire = ('soul_campfire' if soul else 'campfire') + '[facing=north,lit=true,signal_fire=false]'
    for name, (i, k) in SIDES.items():
        if plinth > 1 or (x + i, y, z + k) not in V:
            put(x + i, y, z + k, stairs('polished_deepslate', BACK[name], 'top'))
        if big:
            put(x + i, y + 1, z + k, fire)
            FIRES.append((x + i, y + 1, z + k))
        for m in (-1, 1):
            if i:
                put(x + i, y, z + m, slab('polished_deepslate', 'top'))
    put(x, y + 1, z, fire)
    FIRES.append((x, y + 1, z))
    BOWLS.append((x, y + 1, z, 'soul' if soul else 'fire'))


for n in (2.5, 4.5, 6.5, 8.5, 10.5, 12.5, 14, 18, 25.5, 27.5, 29.5):
    x, z = cell(n * BAY, 24.6)
    for i in (-1, 0, 1):
        for k in (-1, 0, 1):
            for y in (4, 5, 6, 7, 8):
                if math.hypot(x + i, z + k) > 23.5 or y > 4:
                    V.pop((x + i, y, z + k), None)
    bowl(x, 4, z)
for x in (-6, 6):
    bowl(x + (0 if x > 0 else 0), 24, 42, True, True, 1)
    for y in range(19, 24):
        for i in (-1, 0, 1):
            for k in (-1, 0, 1):
                if (x + i, y, 42 + k) not in V and y < 23:
                    put(x + i, y, 42 + k, stone('upper', x + i, y, 42 + k))
for x in (-5, 5):
    bowl(x, 6, -27, True, False, 1)

# --- The way to the circle ---
for x in range(-7, 8):
    for z in range(20, 59):
        inside = z <= 46 and math.hypot(x, z) >= 22.5
        if (abs(x) <= 3 and inside) or abs(x) <= 2 and z > 42:
            worn = noise(x / 2.4, z / 2.4, 91)
            put(x, -1, z, 'polished_deepslate' if x == 0 and worn > .3 and z % 3 else stone('pave', x, -1, z) if worn > .22 else choose(chance(x, z, 92), ('coarse_dirt', 5), ('gravel', 3), ('moss_block', 3)))
        elif abs(x) == 3 and z > 42 and noise(x, z / 2, 93) > .35:
            put(x, -1, z, choose(chance(x, z, 94), ('mossy_cobblestone', 5), ('coarse_dirt', 5), ('cobblestone', 2), ('moss_block', 3)))


def column(x, z, high, whole=False):
    """A pillar two thick on a stepped base; x and z are its lower corner."""
    for i in range(-1, 3):
        for k in range(-1, 3):
            put(x + i, -1, z + k, stone('wall', x + i, -1, z + k))
            core = 0 <= i <= 1 and 0 <= k <= 1
            side = 'east' if i == -1 else 'west' if i == 2 else 'south' if k == -1 else 'north'
            corner = i in (-1, 2) and k in (-1, 2)
            if not core and (whole or chance(x + i, z + k, 95) > .12):
                put(x + i, 0, z + k, slab('polished_deepslate') if corner else stairs('polished_deepslate', side))
                if whole:
                    put(x + i, high, z + k, slab('polished_tuff', 'top') if corner else stairs('polished_tuff', side, 'top'))
            if core:
                up = high + 1 if whole else high - int(2.6 * chance(x + i, z + k, 96))
                for y in range(0, up):
                    put(x + i, y, z + k, 'chiseled_tuff' if y in (1, high - 1) and (whole or y == 1) else stone('shaft', x + i, y, z + k))
                if not whole and chance(x + i, z + k, 97) < .6:
                    put(x + i, up, z + k, slab('polished_tuff') if i == k else stairs('tuff_brick', side if side != 'north' else 'west'))


column(6, 48, 8, True)
column(-7, 48, 5)
column(6, 55, 3)
column(-7, 55, 7)
for n in range(5):                              # the rest of the third one
    if n != 2:
        lump(11.5 + 1.7 * n, .9 + TOP.get((11 + 2 * n, 56), -1) + 1, 56.6 + .5 * n, (.8, 1.1), 16, 0, 'shaft', True)
for x, z, soul in [(6, 52, False), (-6, 52, False)]:
    for i in range(-1, 2):
        for k in range(-1, 2):
            put(x + i, -1, z + k, stone('wall', x + i, -1, z + k))
    bowl(x, 0, z, soul)

# --- The ritual circle ---
C = 70
for x in range(-13, 14):
    for z in range(C - 13, C + 14):
        r = math.hypot(x, z - C)
        if r > 12.45:
            continue
        deg = turn(x, z - C)
        ray = min(deg % 45, 45 - deg % 45) * math.pi / 180 * r < .8
        worn = noise(x / 2.2, z / 2.2, 101)
        if r < 5.6 or abs(x) <= 4 and abs(z - C) <= 3:
            s = 'polished_deepslate'
        elif r < 6.5:
            s = 'chiseled_tuff_bricks' if ray else 'polished_tuff'
        elif r < 9:
            s = 'deepslate_tiles' if ray else 'polished_tuff' if r < 7.5 else 'tuff_bricks' if worn > .3 else 'tuff'
        elif r < 10.05:
            s = 'waxed_weathered_cut_copper' if worn > .27 else 'waxed_oxidized_cut_copper'
        elif r < 11:
            s = 'deepslate_tiles' if worn > .33 else 'cracked_deepslate_tiles'
        else:
            s = 'chiseled_tuff' if ray else 'polished_deepslate' if worn > .3 else choose(chance(x, z, 102), ('mossy_stone_bricks', 3), ('coarse_dirt', 1), ('tuff', 3))
        put(x, -1, z, s)
        put(x, -2, z, 'stone')
STONES = []
for n in range(8):
    x, z = spot(22.5 + 45 * n, 14.3)
    x, z, high = round(x), round(z) + C, (3, 4, 2, 4, 3, 3, 4, 2)[n]
    STONES.append((x, z, high))
    a, b = (1, 0) if x > 0 else (-1, 0), (0, 1) if z > C else (0, -1)
    broad = b if abs(x) > abs(z - C) else a
    for m, (i, k) in enumerate(((0, 0), broad)):
        put(x + i, -1, z + k, 'mossy_cobblestone')
        for y in range(0, high - m):
            put(x + i, y, z + k, 'chiseled_deepslate' if y == 1 and not m else choose(chance(x + i, y, z + k, 103), ('cobbled_deepslate', 4), ('polished_deepslate', 4), ('tuff', 3), ('mossy_cobblestone', 2 if y < 2 else 0)))
        put(x + i, high - m, z + k, slab('cobbled_deepslate') if m else stairs('cobbled_deepslate', 'east' if a[0] < 0 else 'west'))

# --- Paving under the arches and round the wall ---
for x in range(-46, 47):
    for z in range(-46, 47):
        r = math.hypot(x, z)
        if 22.5 <= r < 44.4 + 1.6 * noise(x / 3, z / 3, 111) and (x, -1, z) not in V:
            put(x, -1, z, stone('pave', x, -1, z) if r > 35 and (r < 43 or noise(x / 2, z / 2, 112) > .4) else 'stone' if r < 35 else turf(x, z))

# --- Cloth, torn. Deep blue and purple ---
CLOTH = []


def cloth(cells, top, long, colour, seed):
    """Cells side by side; every strip hangs down a different way."""
    for n, (x, z) in enumerate(cells):
        ends = long - int(3.2 * chance(n, seed, 121)) + (1 if 0 < n < len(cells) - 1 else 0)
        for j in range(ends):
            border = j == 1 and len(cells) > 1
            if (x, top - j, z) in V:
                continue
            put(x, top - j, z, ('purple' if colour == 'blue' else 'blue') + '_wool' if border else colour + '_wool')
            CLOTH.append((x, top - j, z))


for side in (-1, 1):
    cloth([(side * 6, 45), (side * 7, 45)], 14, 10 if side > 0 else 8, 'blue', 3 + side)
    cloth([(side * 5, 23), (side * 6, 23)], 9, 7, 'purple', 7 + side)
    cloth([(side * 5, -32)], 10, 5, 'blue', 11 + side)
cloth([(-1, -32), (0, -32), (1, -32)], 11, 5, 'purple', 13)
for n in range(2, 31):                          # over the podium, in every other panel
    deg = n * BAY
    if n % 2 or n == 16 or fallen(deg) > .02 or n in (10, 14, 18, 22):
        continue
    cells = [(x, z) for x, z in STANDS if math.hypot(x, z) < 23.5 and abs((turn(x, z) - deg + 180) % 360 - 180) < 3]
    colour = 'blue' if n % 4 else 'purple'
    for m, (x, z) in enumerate(sorted(cells, key=lambda c: turn(*c))):
        for y in range(4, int(2 * chance(x, z, 123)), -1):
            put(x, y, z, colour + '_wool')
            CLOTH.append((x, y, z))
for n in (3, 5, 6, 9, 11, 14, 27, 29):          # between the pillars of the gallery
    cells = [(x, z) for x, z in STANDS if 36 <= math.hypot(x, z) < 37 and abs(turn(x, z) - n * BAY) < 2.6 and (x, 17, z) in V]
    cloth(sorted(cells, key=lambda c: turn(*c)), 16, 5, 'purple' if n % 2 else 'blue', 20 + n)
MASTS = []
for n in (2.5, 6.5, 9.5, 12.5, 28.5):           # flags on the crown
    x, z = cell(n * BAY, 40)
    y = max([p[1] for p in V if p[0] == x and p[2] == z])
    if y < 17:
        continue
    if not V[x, y, z].endswith(('s', 'e')):
        put(x, y, z, 'stone_bricks')
    for j in range(1, 7):
        put(x, y + j, z, 'dark_oak_fence')
    MASTS.append((x, y + 6, z))
    for m in range(1, 5):                       # the wind comes from the west
        for j in range(3):
            if m + j < 5 + (chance(m, j, int(n), 124) < .5) and (x + m, y + 6 - j - m // 3, z) not in V:
                put(x + m, y + 6 - j - m // 3, z, 'blue_wool' if n != 6.5 and n != 28.5 else 'purple_wool')
                CLOTH.append((x + m, y + 6 - j - m // 3, z))

# --- Trees ---
TREES = []


def cypress(x, z, high):
    y0, high = TOP[x, z] + 1, high + 2
    TREES.append((x, z, high))
    for y in range(high - 1):
        put(x, y0 + y, z, 'spruce_log[axis=y]')
    for y in range(1, high + 2):
        t = (y - 1) / (high + 1)
        wide = max(1.25 if y < high else 0, 1.8 * min(1, .6 + t * 2.2) * (1 - t) ** .7 + .2)
        for i in range(-2, 3):
            for k in range(-2, 3):
                if math.hypot(i, k) <= wide + .55 * (chance(x + i, y, z + k, 131) - .5) and (x + i, y0 + y, z + k) not in V:
                    put(x + i, y0 + y, z + k, 'spruce_leaves[persistent=true]')


def oak(x, z, high):
    y0 = TOP[x, z] + 1
    TREES.append((x, z, high))
    for y in range(-1, high):
        for i in (0, 1):
            for k in (0, 1):
                put(x + i, y0 + y, z + k, 'dark_oak_log[axis=y]')
    for i, k in ((-1, 0), (2, 1), (0, 2)):
        put(x + i, y0, z + k, 'dark_oak_wood[axis=y]')
    for cx, cy, cz, r in ((.5, high, .5, 3.6), (3, high - 1.2, 1.5, 2.5), (-2.2, high - 1, -.6, 2.6), (.8, high - .8, -2.6, 2.3), (-.4, high - 1.3, 3.1, 2.3)):
        for i in range(-7, 8):
            for j in range(-3, 4):
                for k in range(-7, 8):
                    e = math.hypot(i - cx % 1, j / .6, k - cz % 1) / r
                    q = (x + i + math.floor(cx), y0 + round(cy) + j, z + k + math.floor(cz))
                    if e < 1 + .3 * (chance(*q, 132) - .6) and chance(*q, 133) > .07 and q not in V:
                        put(*q, 'dark_oak_leaves[persistent=true]')


for x, z, high in [(17, 50, 13), (-17, 51, 12), (18, 57, 10), (-19, 58, 14), (21, 63, 13), (-21, 65, 11), (22, 72, 15), (-22, 73, 13), (20, 80, 11), (-20, 81, 14), (17, 87, 12), (-17, 88, 10),
                   (24, 47, 11), (-25, 46, 14), (48, 9, 13), (47, 16, 10), (46, -14, 12), (-46, 14, 12), (-44, 21, 14), (14, -47, 12), (21, -44, 14), (36, 33, 12), (-36, 32, 10)]:
    if EDGE.get((x, z), 9) == 0 and all((x + i, y, z + k) not in V for i in (-1, 0, 1) for k in (-1, 0, 1) for y in range(3, 10)):
        cypress(x, z, high)
for x, z, high in [(23, 53, 6), (-24, 78, 6), (25, 84, 5), (-23, 56, 5), (31, -37, 6)]:
    if EDGE.get((x, z), 9) == 0:
        oak(x, z, high)

# --- Tidy: nothing hangs in the air ---
NOT_FULL = ('_stairs', '_slab', '_wall', '_fence', 'campfire', 'lantern', 'chain', '_leaves', 'vine', '_carpet')


def name_of(s):
    return s.split('[')[0]


def full(p):
    s = V.get(p)
    return s is not None and not name_of(s).endswith(NOT_FULL)


def settle():
    """Drops what has no way down to the ground through its neighbours."""
    seen = {p for p in V if p[1] <= -1}
    todo = list(seen)
    while todo:
        x, y, z = todo.pop()
        for q in ((x + 1, y, z), (x - 1, y, z), (x, y + 1, z), (x, y - 1, z), (x, y, z + 1), (x, y, z - 1)):
            if q in V and q not in seen:
                seen.add(q)
                todo.append(q)
    for p in [p for p in V if p not in seen]:
        del V[p]


for x, z in EDGE:                               # columns of trees and stones also stand on our own ground
    if TOP[x, z] > -1 and (x, -1, z) not in V:
        put(x, -1, z, 'dirt')
        for y in range(0, TOP[x, z] + 1):
            put(x, y, z, 'dirt' if y < TOP[x, z] else turf(x, z)) if (x, y, z) not in V else None
    elif (x, -1, z) not in V:
        put(x, -1, z, turf(x, z))
settle()

# Broken edges: a worn slab or step on part of the open tops of the outer wall
for x, z in STANDS:
    r = math.hypot(x, z)
    if r < 38.9 or abs(x) < 11 and z > 0:
        continue
    y = max((q for q in range(-1, 24) if (x, q, z) in V), default=-1)
    if y > 2 and full((x, y, z)) and chance(x, z, 141) < .28:
        put(x, y + 1, z, slab(trim('upper', x, y, z)) if chance(x, z, 142) < .6 else stairs(trim('upper', x, y, z), list(SIDES)[int(chance(x, z, 143) * 4)]))

# Light: lanterns in the walk behind the arches, in the niches of the podium and in the doors
for n in range(32):
    deg = n * BAY
    if n and n not in (31, 1) and fallen(deg) < .3:
        x, z = cell(deg, 37.4)
        if full((x, 8, z)) and (x, 7, z) not in V:
            late(x, 7, z, 'lantern[hanging=true]')
        if n % 2:
            x, z = cell(deg, 24)
            if (x, 1, z) not in V and (x, 0, z) in V and (x, 2, z) not in V:
                late(x, 1, z, 'soul_lantern[hanging=false]' if n % 4 == 1 else 'lantern[hanging=false]')
        if n % 4 == 0 and n != 16:
            x, z = cell(deg, 35)
            if (x, 9, z) not in V and full((x, 10, z)):
                late(x, 9, z, 'soul_lantern[hanging=true]')
        if n % 4 == 2 and n != 14 and n != 18:
            x, z = cell(deg, 37.6)
            if (x, 18, z) in V and (x, 17, z) not in V:
                late(x, 17, z, 'lantern[hanging=true]')

# --- Growth ---
FREE_LOW = lambda x, z: math.hypot(x, z) <= 22.4 or abs(x) <= 3 and 20 <= z <= 90 or math.hypot(x, z - C) <= 13


def near_fire(x, y, z, reach=3.3):
    return any(abs(x - a) < 5 and abs(z - c) < 5 and math.dist((x, y, z), (a, b, c)) < reach for a, b, c in FIRES)


SOIL = ('grass_block', 'moss_block', 'coarse_dirt', 'rooted_dirt', 'dirt')
HIGHEST = {}
for x, y, z in V:
    if y > HIGHEST.get((x, z), -99):
        HIGHEST[x, z] = y
for (x, z), y in sorted(HIGHEST.items()):
    if FREE_LOW(x, z) or near_fire(x, y + 1, z) or y >= 1 and off_breach(x, z) < 5:
        continue
    r, s = math.hypot(x, z), name_of(V[x, y, z])
    g, lush = chance(x, z, 151), noise(x / 5, z / 5, 152)
    if s.endswith('_leaves'):                   # what grows under the trees
        y = TOP.get((x, z), -1)
        s = name_of(V.get((x, y, z), 'stone'))
        if (x, y + 1, z) in V:
            continue
    if s in SOIL:
        if g < .13 + .42 * lush:
            patch = noise(x / 6, z / 6, 153)
            flower = 'allium' if patch < .33 else 'cornflower' if patch < .5 else 'azure_bluet' if patch < .66 else 'oxeye_daisy'
            q = chance(x, z, 154)
            tall = q > .93 and r > 46 and abs(x) > 6 and (x, y + 2, z) not in V
            late(x, y + 1, z, flower if q < .2 else 'fern' if q < .3 else 'large_fern[half=lower]' if tall and q > .97 else 'tall_grass[half=lower]' if tall else 'short_grass')
            if tall and LATE.get((x, y + 1, z), '').endswith('[half=lower]'):
                late(x, y + 2, z, LATE[x, y + 1, z].replace('lower', 'upper'))
    elif full((x, y, z)) and y >= 0 and not s.endswith(('_wool', '_log', '_wood')) and g < .1 + .3 * gone(x, z) and noise(x / 3, z / 3, 155) > .45:
        late(x, y + 1, z, 'moss_carpet')
# Bushes that took hold of the ruin
for deg, r in [(212, 40), (226, 34), (238, 43.5), (256, 30), (270, 41), (281, 40), (285, 34), (203, 37.5), (150, 40), (118, 38), (62, 40), (33, 34.8), (330, 38), (312, 34), (296, 31)]:
    cx, cz = cell(deg, r)
    cy = HIGHEST.get((cx, cz), -1) + 1
    kind = 'flowering_azalea_leaves' if int(deg) % 3 == 0 else 'azalea_leaves'
    for i in range(-2, 3):
        for j in range(-1, 2):
            for k in range(-2, 3):
                q = (cx + i, cy + j, cz + k)
                if math.hypot(i, j * 1.5, k) < 1.5 + .9 * chance(*q, 161) and not near_fire(*q, 3.6) and q not in V and (off_breach(q[0], q[2]) > 5.2 or gone(q[0], q[2]) < .1):
                    LATE.pop(q, None)
                    V[q] = kind + '[persistent=true]'
settle()
for q in [q for q in LATE if q[1] and LATE[q].split('[')[0] in ('moss_carpet', 'short_grass', 'fern', 'allium', 'cornflower', 'azure_bluet', 'oxeye_daisy') and (q[0], q[1] - 1, q[2]) not in V]:
    del LATE[q]

for (x, y, z) in sorted(V, key=lambda p: (-p[1], p[0], p[2])):
    if y < 3 or not full((x, y, z)) or V[x, y, z].endswith(('_wool', '_log', 'axis=y]')):
        continue
    for side, (i, k) in SIDES.items():          # the stone is to that side of the vine
        a, c = x - i, z - k
        if (a, y, c) in V or FREE_LOW(a, c) or off_breach(a, c) < 5 or noise(a / 4, c / 4, 171, y / 6) < .64 or chance(a, y, c, 172) > .1:
            continue
        for down in range(1 + int(6 * chance(a, y, c, 173))):
            q = (a, y - down, c)
            if q in V or q in LATE or near_fire(*q) or q[1] < 0:
                break
            LATE[q] = f'vine[{side}=true]'


# --- States that depend on the neighbours, as the game works them out ---
def part(s, key):
    m = re.search(key + r'=(\w+)', s)
    return m and m.group(1)


def is_stairs(p):
    return name_of(V.get(p, '')).endswith('_stairs')


def shape_of(p):
    s = V[p]
    f, half = part(s, 'facing'), part(s, 'half')

    def step(way):
        return p[0] + SIDES[way][0], p[1], p[2] + SIDES[way][1]

    def may(way):
        q = step(way)
        return not is_stairs(q) or part(V[q], 'facing') != f or part(V[q], 'half') != half

    for way, word in ((f, 'outer'), (BACK[f], 'inner')):
        q = step(way)
        if is_stairs(q) and part(V[q], 'half') == half:
            g = part(V[q], 'facing')
            if g not in (f, BACK[f]) and may(BACK[g] if word == 'outer' else g):
                return word + ('_left' if g == LEFT[f] else '_right')
    return 'straight'


def joined(p, kind):
    out = {}
    for name, (i, k) in SIDES.items():
        q = (p[0] + i, p[1], p[2] + k)
        out[name] = full(q) and not V[q].endswith('_leaves') or name_of(V.get(q, '')).endswith(kind) or is_stairs(q) and part(V[q], 'facing') == BACK[name]
    return out


FINAL = dict(V)
for p, s in V.items():
    n = name_of(s)
    if n.endswith('_stairs'):
        FINAL[p] = s.replace('shape=straight', 'shape=' + shape_of(p))
    elif n.endswith('_fence'):
        j = joined(p, '_fence')
        FINAL[p] = f'{n}[' + ','.join(f'{d}={str(j[d]).lower()}' for d in ('east', 'north', 'south', 'west')) + ']'
    elif n.endswith('_wall'):
        j = joined(p, '_wall')
        above = (p[0], p[1] + 1, p[2])
        word = {d: ('tall' if full(above) else 'low') if j[d] else 'none' for d in j}
        straight = j['north'] and j['south'] and not j['east'] and not j['west'] or j['east'] and j['west'] and not j['north'] and not j['south'] or all(j.values())
        up = not straight or above in V and not full(above)
        FINAL[p] = f'{n}[east={word["east"]},north={word["north"]},south={word["south"]},up={str(up).lower()},west={word["west"]}]'
# What nobody can see is plain stone, which merges into large boxes
for p in V:
    x, y, z = p
    if y >= 0 and all(full(q) for q in ((x + 1, y, z), (x - 1, y, z), (x, y + 1, z), (x, y - 1, z), (x, y, z + 1), (x, y, z - 1))) and V[p] not in SOIL:
        FINAL[p] = 'stone'

# --- Checks ---
PROPS = {'_stairs': {'facing': 'north south east west', 'half': 'top bottom', 'shape': 'straight inner_left inner_right outer_left outer_right'}, '_slab': {'type': 'top bottom double'},
         '_wall': {**{d: 'none low tall' for d in SIDES}, 'up': 'true false'}, '_fence': {d: 'true false' for d in SIDES}, 'campfire': {'facing': 'north south east west', 'lit': 'true', 'signal_fire': 'true false'},
         'lantern': {'hanging': 'true false'}, 'chain': {'axis': 'x y z'}, '_log': {'axis': 'x y z'}, '_wood': {'axis': 'x y z'}, '_leaves': {'persistent': 'true'},
         'vine': {d: 'true' for d in SIDES}, 'tall_grass': {'half': 'lower upper'}, 'large_fern': {'half': 'lower upper'}}
PLAIN = set('''air stone dirt grass_block coarse_dirt rooted_dirt moss_block gravel sand sandstone smooth_sandstone stone_bricks cracked_stone_bricks mossy_stone_bricks cobblestone mossy_cobblestone andesite
polished_andesite tuff polished_tuff tuff_bricks chiseled_tuff chiseled_tuff_bricks polished_deepslate deepslate_bricks deepslate_tiles cracked_deepslate_tiles cracked_deepslate_bricks chiseled_deepslate
cobbled_deepslate waxed_weathered_cut_copper waxed_oxidized_cut_copper blue_wool purple_wool moss_carpet short_grass fern allium cornflower azure_bluet oxeye_daisy'''.split())
SHAPED = set('''tuff_brick_stairs stone_brick_stairs polished_tuff_stairs polished_andesite_stairs polished_deepslate_stairs mossy_stone_brick_stairs deepslate_tile_stairs cobbled_deepslate_stairs dark_oak_stairs
tuff_brick_slab stone_brick_slab polished_tuff_slab polished_andesite_slab polished_deepslate_slab mossy_stone_brick_slab cobblestone_slab cobbled_deepslate_slab waxed_weathered_cut_copper_slab tuff_brick_wall
polished_blackstone_wall dark_oak_fence campfire soul_campfire lantern soul_lantern chain spruce_log dark_oak_log stripped_dark_oak_log dark_oak_wood spruce_leaves dark_oak_leaves azalea_leaves
flowering_azalea_leaves vine tall_grass large_fern'''.split())
BURNS = ('_wool', '_log', '_wood', '_leaves', '_fence', 'vine', 'grass', 'fern', 'allium', 'cornflower', 'azure_bluet', 'oxeye_daisy', 'dark_oak_stairs')


def valid(s):
    m = re.fullmatch(r'([a-z_]+)(?:\[([a-z_]+=[a-z_]+(?:,[a-z_]+=[a-z_]+)*)\])?', s)
    if not m:
        return False
    n, rest = m.groups()
    if n in PLAIN:
        return rest is None
    if n not in SHAPED or rest is None:
        return False
    rules = next(v for k, v in PROPS.items() if n.endswith(k))
    pairs = [q.split('=') for q in rest.split(',')]
    return len({k for k, _ in pairs}) == len(pairs) and all(k in rules and v in rules[k].split() for k, v in pairs) and (n == 'vine' or len(pairs) == len(rules))


def must_be_free(x, y, z):
    """The places of the cameras and people."""
    r = math.hypot(x, z)
    if y < 0:
        return False
    if r <= 22 and y <= 40 and not (y == 0 and math.hypot(x, z + 14) < 4.5):
        return True
    if abs(x) <= 3 and 20 <= z <= 90 and (y <= 10 or z > 42):
        return True
    return math.hypot(x, z - C) <= 13


ALL = {**FINAL, **LATE}
assert not set(V) & set(LATE)
for p, s in ALL.items():
    assert valid(s), (p, s)
    assert not must_be_free(*p), ('in the way', p, s)
    if name_of(s).endswith(BURNS) and name_of(s) != 'grass_block':
        assert not near_fire(*p, 3), ('may burn', p, s)
    assert not (p[1] >= 3 and 22 < math.hypot(p[0], p[2]) < 60 and off_breach(p[0], p[2]) < 4.5), ('in the breach', p, s)
    if math.hypot(p[0], p[2] - C) <= 6:
        assert not re.search('copper|iron|gold|redstone|water|chain|lantern', s), ('metal in the circle', p, s)
for x in range(-23, 24):
    for z in range(-23, 24):
        assert math.hypot(x, z) > 22 or full((x, -1, z)), 'the sand is not flat'
for x in range(-4, 5):
    for z in range(67, 74):
        assert V[x, -1, z] == 'polished_deepslate'
for x, z, high in TREES:
    assert abs(x) >= 14 and math.hypot(x, z - C) >= 14, (x, z)
assert len(BOWLS) >= 10


# --- Writing ---
def merged(cells, limit=32000):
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
        while (i - x + 1) * (k - z + 1) * (j - y + 2) <= limit and all(left.get((a, j + 1, c)) == s for a in range(x, i + 1) for c in range(z, k + 1)):
            j += 1
        for a in range(x, i + 1):
            for b in range(y, j + 1):
                for c in range(z, k + 1):
                    del left[a, b, c]
        boxes.append(((x, y, z), (i, j, k), s))
    return boxes


def at(p):
    return ' '.join('~' + (str(v) if v else '') for v in p)


def line(a, b, s):
    size = math.prod(abs(v - u) + 1 for u, v in zip(a, b))
    assert size < 32768, (a, b, size)
    return f'setblock {at(a)} {s}' if a == b else f'fill {at(a)} {at(b)} {s}'


COUNTS = {}


def write(name, title, lines):
    assert len(lines) < 60000
    COUNTS[name] = sum(not v.startswith('#') for v in lines)
    (OUT / f'{name}.mcfunction').write_text(f'# {title}. Written by make_build.py\n' + '\n'.join(lines) + '\n')


OUT.mkdir(exist_ok=True)
# The slope beyond the rim: land above it is cut, land below it is filled, land between stays as it is.
SLOPE = {}
for (x, z), d in EDGE.items():
    if d > 0:
        rise = d * .95 + (noise(x / 3.5, z / 3.5, 181) - .5) * min(d, 3)
        SLOPE[x, z] = (max(0, math.ceil(rise)), max(0, math.floor(rise)))
air = {}
for (x, z), d in EDGE.items():
    begins = 0 if d == 0 else TOP[x, z] + 1 + SLOPE[x, z][0]
    air.setdefault(max(0, min(begins, 14)), []).append((x, z))
lines, open_now = [], {}
for low in range(0, 16):                        # from the bottom to the top
    for c in air.get(low, []):
        open_now[c[0], 0, c[1]] = 'air'
    if low in air or low == 15:
        highs = [low] if low < 15 else range(15, SKY + 1, 3)
    else:
        highs = [low]
    for y in highs:
        top = y if low < 15 else min(SKY, y + 2)
        for a, b, _ in merged(open_now, 32767 // (top - y + 1)):
            lines.append(line((a[0], y, a[2]), (b[0], top, b[2]), 'air'))
write('build_clear', 'Clears the place from the bottom to the top', lines)

earth = {}
for (x, z), d in EDGE.items():
    high = -2 if d == 0 else TOP[x, z] - SLOPE[x, z][1]
    for y in range(DEEP, high + 1):
        if (x, y, z) not in V:
            earth[x, y, z] = 'grass_block' if d and y == high else 'dirt' if y > min(high, -1) - 4 else 'stone'
write('build_earth', 'The ground of the terrace and the slope round it', [line(*b) for b in merged(earth)])

parts = {'build_floor': ('The sand, the paving, the circle and the turf', lambda p: p[1] < 0),
         'build_stands': ('The podium, the seats and the walk under them', lambda p: p[1] >= 0 and math.hypot(p[0], p[2]) < 38.9 and not (abs(p[0]) <= 10 and p[2] > 0)),
         'build_wall': ('The outer wall and the rubble', lambda p: p[1] >= 0 and 38.9 <= math.hypot(p[0], p[2]) < 54 and not (abs(p[0]) <= 10 and p[2] > 0) and p[2] < 42),
         'build_gate': ('The gateway, the way, the standing stones and the trees', lambda p: True)}
rest = dict(FINAL)
for name, (title, mine) in parts.items():
    cells = {p: s for p, s in rest.items() if mine(p)}
    for p in cells:
        del rest[p]
    write(name, title, [line(*b) for b in merged(cells)])

lines = []
for p in sorted(LATE, key=lambda p: (-p[1], p[0], p[2])):
    if LATE[p].endswith('half=upper]'):
        continue
    lines.append(line(p, p, LATE[p]))
    if LATE[p].endswith('half=lower]'):
        q = (p[0], p[1] + 1, p[2])
        lines.append(line(q, q, LATE[p].replace('lower', 'upper')))
write('build_growth', 'Lanterns, vines, moss, grass and flowers', lines)

# Bare earth on the slope turns green, on whatever land is there. Some rock stays.
lines = []
for (x, z), d in sorted(EDGE.items()):
    if d <= 0:
        continue
    here = f'execute positioned {at((x, 0, z))} positioned over motion_blocking_no_leaves'
    lines.append(f'{here} if block ~ ~-1 ~ dirt run setblock ~ ~-1 ~ grass_block')
    if noise(x / 3, z / 3, 191) < .7:
        lines.append(f'{here} if block ~ ~-1 ~ stone run setblock ~ ~-1 ~ ' + ('moss_block' if chance(x, z, 192) < .3 else 'grass_block'))
    g = chance(x, z, 193)
    if g < .24:
        lines.append(f'{here} if block ~ ~-1 ~ grass_block if block ~ ~ ~ air run setblock ~ ~ ~ ' + choose(g / .24, ('short_grass', 9), ('fern', 2), ('oxeye_daisy', 1), ('cornflower', 1), ('allium', 1)))
write('build_edge', 'The slope round the terrace', lines)

xs, zs = [p[0] for p in EDGE], [p[1] for p in EDGE]
corners = min(xs) - 1, min(zs) - 1, max(xs) + 1, max(zs) + 1
chunks = ((corners[2] - corners[0]) // 16 + 2) * ((corners[3] - corners[1]) // 16 + 2)
assert chunks <= 256
order = ['build_clear', 'build_earth', *parts, 'build_growth', 'build_edge']
write('build_arena', f'The whole set, about {round(sum(COUNTS.values()), -2)} commands. Run it at the spot, facing south',
      ['forceload add ~{} ~{} ~{} ~{}'.format(*corners), 'gamerule doTileDrops false', 'gamerule randomTickSpeed 0', *(f'function scene:{n}' for n in order),
       'kill @e[type=item,distance=..150]', 'kill @e[type=falling_block,distance=..150]'])
total = sum(COUNTS.values())
assert total < 40000, total
for name, n in COUNTS.items():
    print(f'{name:14}{n:7}')
print(f'{"commands":14}{total:7}\n{"blocks placed":14}{len(ALL):7} + {len(earth)} of earth; land x {min(xs)}..{max(xs)}, z {min(zs)}..{max(zs)}')
print('bowls of fire', BOWLS)
print('masts', MASTS)
print('standing stones', STONES)


# --- The views, made from the written functions ---
if len(sys.argv) < 2:
    sys.exit()
import multiprocessing, os
VIEWS = Path(sys.argv[1])
VIEWS.mkdir(parents=True, exist_ok=True)
X0, Y0, Z0, NX, NY, NZ = -90, -24, -90, 181, 76, 241
grid = bytearray(NX * NY * NZ * 2)              # two bytes a place
cellsof = memoryview(grid).cast('H')
NAMES, NUMBER = ['air'], {'air': 0}


def number(s):
    if s not in NUMBER:
        NUMBER[s] = len(NAMES)
        NAMES.append(s)
    return NUMBER[s]


def index(x, y, z):
    return ((y - Y0) * NZ + z - Z0) * NX + x - X0


def land(x, z):
    return max(-9, min(8, round(-1 + 15 * (noise(x / 26, z / 26, 201) - .5) + 7 * (noise(x / 9, z / 9, 202) - .5))))


for x in range(X0, X0 + NX):
    for z in range(Z0, Z0 + NZ):
        h = land(x, z)
        for y in range(Y0, h + 1):
            cellsof[index(x, y, z)] = number('grass_block' if y == h else 'dirt' if y > h - 4 else 'stone')
num = lambda v: int(v[1:] or 0)
for name in order:
    for row in (OUT / f'{name}.mcfunction').read_text().splitlines():
        w = row.split()
        if w[0] == 'setblock':
            cellsof[index(*map(num, w[1:4]))] = number(w[4])
        elif w[0] == 'fill':
            a, b, n = list(map(num, w[1:4])), list(map(num, w[4:7])), number(w[7])
            for y in range(a[1], b[1] + 1):
                for z in range(a[2], b[2] + 1):
                    i = index(a[0], y, z)
                    for q in range(i, i + b[0] - a[0] + 1):
                        cellsof[q] = n
        elif w[0] == 'execute':
            x, z = num(w[2]), num(w[4])
            y = next(y for y in range(Y0 + NY - 1, Y0, -1) if cellsof[index(x, y, z)] and not NAMES[cellsof[index(x, y, z)]].startswith(('short', 'fern', 'oxeye', 'corn', 'allium', 'spruce_leaves', 'dark_oak_leaves', 'azalea', 'flowering', 'vine', 'moss_carpet')))
            if w[w.index('block') + 4] == NAMES[cellsof[index(x, y, z)]]:
                if w[-1].endswith('block'):
                    cellsof[index(x, y, z)] = number(w[-1])
                elif not cellsof[index(x, y + 1, z)]:
                    cellsof[index(x, y + 1, z)] = number(w[-1])
# What the game would hold is what was meant
for (x, y, z), s in ALL.items():
    assert NAMES[cellsof[index(x, y, z)]] == s, (x, y, z, s, NAMES[cellsof[index(x, y, z)]])
for x in range(-23, 24):
    for z in range(20 - 43, 91):
        for y in range(0, 41):
            if must_be_free(x, y, z):
                assert not cellsof[index(x, y, z)], ('in the way', x, y, z)
for x, z in EDGE:
    for y in range(DEEP + 1, 30):
        if NAMES[cellsof[index(x, y, z)]] in ('sand', 'gravel'):
            assert cellsof[index(x, y - 1, z)], ('would fall', x, y, z)
print('read back: the same blocks, the free places are free')

COLOUR = {'stone': (125, 125, 125), 'dirt': (134, 96, 67), 'grass_block': (98, 140, 62), 'coarse_dirt': (119, 85, 59), 'rooted_dirt': (144, 103, 76), 'moss_block': (89, 109, 45), 'moss_carpet': (89, 109, 45),
          'gravel': (131, 127, 126), 'sand': (219, 207, 163), 'sandstone': (216, 203, 155), 'smooth_sandstone': (223, 214, 170), 'stone_brick': (122, 121, 122), 'cracked_stone_brick': (112, 111, 112),
          'mossy_stone_brick': (105, 116, 88), 'cobblestone': (127, 127, 127), 'mossy_cobblestone': (100, 114, 80), 'andesite': (136, 136, 136), 'tuff': (108, 109, 102), 'polished_tuff': (97, 104, 99),
          'tuff_brick': (98, 102, 95), 'chiseled_tuff': (89, 94, 86), 'polished_deepslate': (72, 72, 73), 'deepslate_brick': (70, 70, 71), 'deepslate_tile': (54, 54, 55), 'cracked_deepslate': (58, 58, 59),
          'chiseled_deepslate': (54, 54, 54), 'cobbled_deepslate': (77, 77, 80), 'weathered_cut_copper': (109, 145, 107), 'oxidized_cut_copper': (79, 153, 126), 'blackstone': (53, 49, 56), 'blue_wool': (53, 57, 157),
          'purple_wool': (121, 42, 172), 'soul_lantern': (120, 220, 230), 'lantern': (255, 200, 110), 'soul_campfire': (80, 224, 235), 'campfire': (255, 170, 60), 'spruce_log': (58, 37, 16), 'dark_oak': (66, 43, 20),
          'spruce_leaves': (58, 88, 58), 'dark_oak_leaves': (62, 92, 32), 'azalea_leaves': (90, 114, 44), 'short_grass': (92, 132, 60), 'fern': (80, 118, 54), 'large_fern': (80, 118, 54), 'tall_grass': (92, 132, 60),
          'allium': (178, 137, 203), 'cornflower': (79, 101, 196), 'azure_bluet': (209, 224, 187), 'oxeye_daisy': (229, 232, 203), 'vine': (62, 96, 34), 'chain': (51, 57, 74), 'polished_andesite': (132, 134, 133)}


def colour(s):
    n = name_of(s)
    return COLOUR[max((k for k in COLOUR if k in n), key=len, default='stone')]


def boxes(s):
    """What fills a place, None for all of it."""
    n = name_of(s)
    if n.endswith('_slab'):
        return [(0, .5, 0, 1, 1, 1)] if 'top' in s else [(0, 0, 0, 1, .5, 1)]
    if n.endswith('_stairs'):
        f, y = part(s, 'facing'), 0 if part(s, 'half') == 'bottom' else .5
        half = {'east': (.5, 0, 1, 1), 'west': (0, 0, .5, 1), 'south': (0, .5, 1, 1), 'north': (0, 0, 1, .5)}
        shape = part(s, 'shape')
        parts_, g = [half[f]], half[LEFT[f] if shape.endswith('left') else BACK[LEFT[f]]]
        both = (max(half[f][0], g[0]), max(half[f][1], g[1]), min(half[f][2], g[2]), min(half[f][3], g[3]))
        if shape.startswith('outer'):
            parts_ = [both]
        elif shape.startswith('inner'):
            parts_.append(g)
        return [(0, y, 0, 1, y + .5, 1)] + [(a, .5 - y, b, c, 1 - y, d) for a, b, c, d in parts_]
    if n.endswith(('_wall', '_fence')):
        t = .25 if n.endswith('_wall') else .375
        out = [(t, 0, t, 1 - t, 1, 1 - t)]
        for d, box in (('east', (.5, 0, .35, 1, .85, .65)), ('west', (0, 0, .35, .5, .85, .65)), ('south', (.35, 0, .5, .65, .85, 1)), ('north', (.35, 0, 0, .65, .85, .5))):
            if part(s, d) in ('low', 'tall', 'true'):
                out.append(box)
        return out
    if n.endswith('campfire'):
        return [(0, 0, 0, 1, .4, 1), (.25, .4, .25, .75, 1, .75)]
    if n.endswith('lantern'):
        return [(.3, 0, .3, .7, .6, .7)]
    if n == 'chain':
        return [(.42, 0, .42, .58, 1, .58)]
    if n == 'moss_carpet':
        return [(0, 0, 0, 1, .0625, 1)]
    if n == 'vine':
        return [{'east': (.93, 0, 0, 1, 1, 1), 'west': (0, 0, 0, .07, 1, 1), 'south': (0, 0, .93, 1, 1, 1), 'north': (0, 0, 0, 1, 1, .07)}[re.search(r'\[(\w+)', s).group(1)]]
    if n in ('short_grass', 'fern', 'tall_grass', 'large_fern'):
        return [(.2, 0, .2, .3, .7, .3), (.6, 0, .3, .7, .6, .4), (.4, 0, .65, .5, .8, .75)]
    if n in ('allium', 'cornflower', 'azure_bluet', 'oxeye_daisy'):
        return [(.35, .3, .35, .65, .65, .65)]


COL, BOX, GLOW = [colour(s) for s in NAMES], [boxes(s) for s in NAMES], [name_of(s).endswith(('lantern', 'campfire')) for s in NAMES]
SUN = (-math.cos(.2) * math.cos(.12), math.sin(.2), -math.cos(.2) * math.sin(.12))   # low in the west, a little to the north
FIRELIGHT = [(x + .5, y + .5, z + .5, k == 'soul') for x, y, z, k in BOWLS]


def ray(ox, oy, oz, dx, dy, dz, reach=400.):
    """The first thing in the way: distance, kind, axis of the side, its direction, place in the block."""
    t = 0.
    for o, d, lo, hi in ((ox, dx, X0, X0 + NX), (oy, dy, Y0, Y0 + NY), (oz, dz, Z0, Z0 + NZ)):
        if d:
            a, b = (lo - o) / d, (hi - o) / d
            if a > b:
                a, b = b, a
            t, reach = max(t, a), min(reach, b)
        elif not lo <= o < hi:
            return None
    if t >= reach:
        return None
    t += 1e-6
    reach -= 1e-4
    x, y, z = (min(n - 1 + lo, max(lo, math.floor(o + d * t))) for o, d, lo, n in ((ox, dx, X0, NX), (oy, dy, Y0, NY), (oz, dz, Z0, NZ)))
    sx, sy, sz = (1 if dx > 0 else -1), (1 if dy > 0 else -1), (1 if dz > 0 else -1)
    big = 1e30
    ax, ay, az = abs(1 / dx) if dx else big, abs(1 / dy) if dy else big, abs(1 / dz) if dz else big
    tx = ((x + (dx > 0)) - ox) / dx if dx else big
    ty = ((y + (dy > 0)) - oy) / dy if dy else big
    tz = ((z + (dz > 0)) - oz) / dz if dz else big
    i = ((y - Y0) * NZ + z - Z0) * NX + x - X0
    ix, iy, iz = sx, sy * NZ * NX, sz * NX
    side, cells_, box_ = 1, cellsof, BOX
    while t < reach:
        n = cells_[i]
        if n:
            shape = box_[n]
            if shape is None:
                return t, n, side, x, y, z
            best = None
            for x0, y0, z0, x1, y1, z1 in shape:
                near, away, s = -1., 1e30, side
                for axis, o, d, lo, hi in ((0, ox, dx, x + x0, x + x1), (1, oy, dy, y + y0, y + y1), (2, oz, dz, z + z0, z + z1)):
                    if d:
                        a, b = (lo - o) / d, (hi - o) / d
                        if a > b:
                            a, b = b, a
                        if a > near:
                            near, s = a, axis
                        away = min(away, b)
                    elif not lo < o < hi:
                        away = -1
                if near < away and near > 1e-4 and (best is None or near < best[0]):
                    best = near, n, s, x, y, z
            if best:
                return best
        if tx < ty and tx < tz:
            t = tx; tx += ax; x += sx; i += ix; side = 0
        elif ty < tz:
            t = ty; ty += ay; y += sy; i += iy; side = 1
        else:
            t = tz; tz += az; z += sz; i += iz; side = 2
    return None


def sky(dx, dy, dz):
    glow = max(0, dx * SUN[0] + dy * SUN[1] + dz * SUN[2])
    h = max(0, dy) ** .6
    base = [240 - 165 * h, 170 - 65 * h, 125 + 35 * h]
    return [min(255, b + a * glow ** 9 + 190 * (glow > .9985)) for b, a in zip(base, (70, 50, 0))]


def seen(o, d, clear=False):
    hit = ray(*o, *d)
    if not hit:
        return sky(*d)
    t, n, side, x, y, z = hit
    c = COL[n]
    if GLOW[n]:
        return c
    p = [o[i] + d[i] * t for i in range(3)]
    back = -1 if d[side] > 0 else 1
    p[side] += back * 2e-3
    grain = .93 + .14 * chance(x, y, z, 7)
    u = [(p[i] % 1) for i in range(3) if i != side]
    if t < 60 and min(u[0], u[1], 1 - u[0], 1 - u[1]) < .04:
        grain *= .87
    # Open sky above darkens or lights the place; a few short feelers
    openness = 0
    for q in ((.35, .9, .25), (-.5, .7, .5), (.1, .7, -.6)):
        openness += ray(*p, *q, 6.) is None
    light = [.62, .62, .72] if not clear else [.8, .8, .84]
    light = [v * (.4 + .2 * openness) * (1, .9, .82)[(1, 0, 2).index(side)] for v in light]
    face = SUN[side] * back
    if face > 0 and ray(*p, *SUN, 120.) is None:
        for i, v in enumerate((1.15, .78, .45)):
            light[i] += v * (.35 + .65 * face)
    for x1, y1, z1, soul in FIRELIGHT:
        q = (x1 - p[0]) ** 2 + (y1 - p[1]) ** 2 + (z1 - p[2]) ** 2
        if q < 150:
            for i, v in enumerate((.25, .6, .7) if soul else (.9, .5, .2)):
                light[i] += v * 3 / (q + 4)
    haze = 1 - math.exp(-t / 420)
    return [min(255, a * grain * b) * (1 - haze) + h * haze for a, b, h in zip(c, light, (222, 165, 130))]


def picture(name, wide, high, get):
    """get(i, k) is the colour of a point."""
    t0 = time.time()
    todo = list(range(0, high, 4))
    ctx = multiprocessing.get_context('fork')
    global rows

    def rows(first):
        return [bytes([0]) + bytes(int(max(0, min(255, v))) for i in range(wide) for v in get(i, k)) for k in range(first, min(high, first + 4))]
    with ctx.Pool(max(1, (os.cpu_count() or 2) - 4)) as pool:
        data = b''.join(r for block in pool.map(work, todo, 1) for r in block)
    piece = lambda kind, body: struct.pack('>I', len(body)) + kind + body + struct.pack('>I', zlib.crc32(kind + body))
    (VIEWS / f'{name}.png').write_bytes(b'\x89PNG\r\n\x1a\n' + piece(b'IHDR', struct.pack('>IIBBBBB', wide, high, 8, 2, 0, 0, 0)) + piece(b'IDAT', zlib.compress(data, 6)) + piece(b'IEND', b''))
    print(VIEWS / f'{name}.png', f'{time.time() - t0:.0f} s')


def work(first):
    return rows(first)


def camera(o, to, wide=880, high=495, angle=70):
    f = [b - a for a, b in zip(o, to)]
    n = math.hypot(*f)
    f = [v / n for v in f]
    n = math.hypot(f[0], f[2])
    right = (-f[2] / n, 0, f[0] / n)
    up = (right[1] * f[2] - right[2] * f[1], right[2] * f[0] - right[0] * f[2], right[0] * f[1] - right[1] * f[0])
    m = math.tan(math.radians(angle) / 2) * 2 / wide

    def get(i, k):
        u, v = (i + .5 - wide / 2) * m, (high / 2 - k - .5) * m
        d = [a + u * b + v * c for a, b, c in zip(f, right, up)]
        n = math.hypot(*d)
        return seen(o, [q / n for q in d])
    return wide, high, get


def cut(i, k):                                  # the section through x = 0, seen from the east
    z, y = i / 7 - 62, 42 - k / 7
    c = cellsof[index(0, math.floor(y), math.floor(z))]
    if c and (BOX[c] is None or any(b[1] <= y % 1 < b[4] and b[2] <= z % 1 < b[5] for b in BOX[c])):
        return [v * .55 + 90 * (i % 7 == 0 or k % 7 == 0) * .3 for v in COL[c]]
    return [v * .8 + 40 for v in seen((-.01, y, z), (-1, 1e-6, 1e-6), True)]


ALLVIEWS = {'top': (825, 938, lambda i, k: seen((i / 6 - 68.5, 51.9, k / 6 - 65), (1e-6, -1, 1e-6), True)),
            'section': (1190, 420, cut),
            'air': camera((78, 62, 82), (-4, 0, 6)),
            'air_west': camera((-85, 42, -40), (0, 2, 0)),
            'inside_north': camera((.5, 2.2, 17), (0, 6, -20), angle=85),
            'inside_west': camera((14, 2.2, -3), (-20, 7, -7), angle=85),
            'inside_south': camera((2, 2.7, -13), (0, 7, 25), angle=85),
            'gate': camera((1, 2.2, 68), (0, 11, 40), 1100, 620, 75),
            'dais': camera((7, 8, -3), (0, 0, -14)),
            'way': camera((5, 13, 92), (0, 5, 50), 1100, 620, 75),
            'wall': camera((66, 5, 6), (38, 10, 2), 1100, 620, 75),
            'crown': camera((30, 34, 34), (-6, 6, -14), 1100, 620, 75),
            'rubble': camera((-62, 13, -30), (-20, 4, -8), 1100, 620, 75),
            'stands': camera((-6, 9, 6), (30, 9, -4), 1100, 620, 80)}
for name, view in ALLVIEWS.items():
    if len(sys.argv) < 3 or name in sys.argv[2:]:
        picture(name, *view)
