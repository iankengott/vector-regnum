#!/usr/bin/env python3
"""Writes the shots of the arena film. A camera is given as where it is and what it looks at, which is easier to change than angles.
Takes of one event from several sides play the same steps again, so the cut can go from one to the other."""
import math
from pathlib import Path

HERE = Path(__file__).parent
NAMES = 'Fay Mira Kai Sol Ren'.split()
# Places in the ring, a fifth of the way round each. Fay's is the one toward the arena.
RING = {n: (.5 + 7 * math.sin(math.pi - a), .5 - 7 * math.cos(a)) for i, n in enumerate(NAMES) for a in [math.tau * i / 5]}


def aim(a, b):
    dx, dy, dz = (q - p for p, q in zip(a, b))
    return f'{math.degrees(math.atan2(-dx, dz)):.1f} {-math.degrees(math.atan2(dy, math.hypot(dx, dz))):.1f}'


def camera(*keys):
    """(second, from, at) ..."""
    return [f'camera {t} {a[0]} {a[1]} {a[2]} {aim(a, b)}' for t, a, b in keys]


def walk(who, begin, places, speed, yaw=None):
    """At an even pace through these places."""
    t, parts = begin, []
    for i, (x, y, z) in enumerate(places):
        if i:
            t += math.dist((x, y, z), places[i - 1]) / speed
        a, b = (places[i], places[i + 1]) if i + 1 < len(places) else (places[i - 1], places[i])
        turn = aim((a[0], 0, a[2]), (b[0], 0, b[2])).split()[0] if yaw is None or i + 1 < len(places) else yaw
        parts.append(f'{t:.2f} {x:.2f} {y:.2f} {z:.2f} {turn} 0')
    return f'path {who} ' + ' > '.join(parts)


def shot(name, place, cameras, *steps):
    (HERE / f'{name}.txt').write_text('\n'.join([f'at {place}', *cameras, 'ready', *steps, 'cut']) + '\n')


SKY = 'say time set 12400'
DRESS = [SKY, 'say gamerule mobGriefing true', 'say gamerule doTileDrops false', 'say kill @e[type=warden]', 'say kill @e[type=item]', 'do company']
STAFF = 'do thick_staff {who:"Fay"}'
# A wizard's element comes from their player ID for good. Fay was born to light, like the spell that fells the giant. Light is close to space, so the jump and the opening cost less too.
# A body burns when it holds much more than it needs, so Fay fills up just before the spell.
FIGHT = ['say gamemode survival Fay', 'say effect give Fay resistance infinite 255 true', 'say attribute Fay minecraft:generic.knockback_resistance base set 1']

# --- Once for each film world: p0 builds the place and gives Fay room for the spell. The others
# give everybody room for the ring. Fay's comes last, after the arena, because so much mana burns a body in survival mode.
HOLDS = lambda who: [f'as {n} vectorregnum mana' for n in who]
shot('p0_build', 'arena', camera((0, (0, 9, 30), (0, 2, 0)), (1, (0, 9, 30), (0, 2, 0))),
     'wait 3', 'do build_arena', 'wait 25', *DRESS, 'stand Fay 0.5 0 5.5 180 30', 'room Fay 36', 'say gamerule sendCommandFeedback true', *HOLDS(['Fay']), 'say gamerule sendCommandFeedback false', 'still built', 'roll 1')
for shot_name, who in (('p1_room', ('Mira', 'Kai')), ('p2_room', ('Sol', 'Ren')), ('p3_room', ('Fay',))):
    shot(shot_name, 'ring', camera((0, (0, 9, 20), (0, 0, 0)), (1, (0, 9, 20), (0, 0, 0))),
         SKY, *[f'stand {n} {RING[n][0]:.2f} 0 {RING[n][1]:.2f} 0 30' for n in who], 'wait 2', *[f'room {n} {55 if n == "Fay" else 96}' for n in who],
         'say gamerule sendCommandFeedback true', *HOLDS(who), 'say gamerule sendCommandFeedback false', 'roll 1')

# --- The arena
shot('s01_glide', 'arena', camera((0, (-75, 30, -38), (0, 6, 0)), (5, (-51, 15, -25), (0, 5, 2)), (10, (-21, 5, -9), (4, 4, 8))),
     *DRESS, 'do build_floor', 'stand Fay 0.5 0 60 180 0', 'wait 9', 'roll 10')
shot('s02_enter', 'arena', camera((0, (2.6, .7, 23), (.5, 2.2, 38)), (6, (1.9, 1.0, 20.5), (.5, 1.9, 32))),
     *DRESS, STAFF, 'stand Fay 0.5 0 39 180 0', 'wait 5', walk('Fay', 0, [(.5, 0, 39 - 2 * i) for i in range(8)], 2.4), 'roll 6')
shot('s03_reveal', 'arena', camera((0, (.5, 1.9, 38.5), (.5, 2.0, 20)), (3, (.8, 2.6, 33.5), (.5, 2.8, 0)), (7, (2.0, 5.5, 27.5), (.5, 3.4, -12))),
     *DRESS, STAFF, 'stand Fay 0.5 0 35 180 0', 'wait 5', walk('Fay', 0, [(.5, 0, 35 - 2 * i) for i in range(10)], 2.6), 'roll 7')
shot('s04_rise', 'arena', camera((0, (-4.5, 1.6, -4.5), (.5, 1.6, -13.5)), (3.5, (-4.2, 1.2, -4.6), (.5, 5, -13.5)), (7.5, (-3.4, .9, -4.2), (.5, 8, -13.5))),
     *DRESS, STAFF, 'stand Fay 0.5 0 14.5 180 -6', 'wait 6', 'roll 7.5', 'until .2', 'do giant')
ROAR = 'do giant_angry {y:1,z:-13.5,yaw:0}'
QUERY = [s for t in range(3, 9) for s in (f'until {t}', 'say data get entity @e[type=warden,limit=1] Pos')]
JUMP = 8.2
shot('s05_roar', 'arena', camera((0, (3.6, 1.0, -3.5), (.5, 6.5, -13.5)), (4.5, (2.8, .9, -1.5), (.5, 7.5, -13.5)), (8, (4.5, 1.2, 4), (.5, 5, -2))),
     *DRESS, STAFF, 'stand Fay 0.5 0 14.5 180 0', *FIGHT, 'wait 6', 'roll 8', 'until .1', ROAR, 'say gamerule sendCommandFeedback true', *QUERY[:-2], 'say gamerule sendCommandFeedback false')
shot('s06_dodge', 'arena', camera((0, (-17, 2.4, 15), (.5, 3.6, 4)), (5, (-17, 2.2, 14), (.5, 3.6, 6)), (JUMP + .8, (-15, 1.9, 13), (.5, 3.4, 8)), (JUMP + 1.8, (-14.5, 2.0, 11), (.5, 3.2, 5)), (13, (-13, 2.4, 8), (.5, 3.2, 4))),
     *DRESS, STAFF, 'stand Fay 0.5 0 14.5 180 0', 'do jump {who:"Fay"}', STAFF, 'stand Fay 0.5 0 14.5 180 6.6', 'as Fay vectorregnum circle compile', *FIGHT, 'wait 6',
     'roll 13', 'until .1', ROAR, f'until {JUMP}', 'as Fay vectorregnum circle cast', f'until {JUMP + 2}', 'say gamerule sendCommandFeedback true', 'say data get entity Fay Pos', 'say data get entity @e[type=warden,limit=1] Pos', 'say gamerule sendCommandFeedback false')


def skyfall(name, cameras, seconds, *more):
    steps = ['do build_floor', *DRESS, STAFF, 'stand Fay 0.5 0 0.5 0 30', 'do skyfall {who:"Fay"}', STAFF, 'stand Fay 0.5 0 0.5 0 -8', 'as Fay vectorregnum circle compile', *FIGHT,
             'wait 8', *more, f'roll {seconds}', 'until .1', 'do giant_angry {y:0,z:15,yaw:180}', 'until .3', 'as Fay vectorregnum mana refill', 'as Fay vectorregnum circle cast']
    shot(name, 'arena', cameras, *steps)
    # The spell goes on for 20 s, whatever the camera does, and must not reach into the next take.
    p = HERE / f'{name}.txt'
    p.write_text(p.read_text() + 'until 24\n')


skyfall('s07_page', camera((0, (3.4, 2.2, -5.5), (.5, 3.2, 9)), (8, (1.9, 1.5, -3.2), (.5, 4.2, 9))), 8)
# Feet land near (-8.6, 0, 4.6) in arena coordinates. Fay turns to follow the lift.
skyfall('s08_whirl', camera((0, (22, 2, -10), (.5, 4, 6)), (5, (20, 2, -7), (.5, 5, 7)),
        (7, (16, 3, -5), (-2, 9, 7)), (8.8, (12, 5, -2), (-6, 16, 6)),
        (9.2, (12, 6, -1), (-7, 18, 6)), (9.5, (12, 7, 0), (-8, 27, 5)),
        (10, (12, 9, 1), (-8.6, 60, 4.6))), 11,
        'path Fay 5 .5 0 .5 0 -8 > 7 .5 0 .5 21 -29 > 9 .5 0 .5 51 -55 > 10 .5 0 .5 65 -78')

# Track the centre of the ten-block body with the measured heights above the sand.
# Rise alongside it, then look down past it toward the arena on the descent.
def flight_camera():
    heights = [(9, 13), (9.5, 22.5), (10, 55.5), (10.5, 76.4), (11, 86.3),
               (11.5, 87.2), (12, 80.7), (12.5, 68.3), (13, 51), (13.5, 29.3), (14, 7)]
    keys = [(0, (19, 17, 9), (-7, 17, 6))]
    for t, feet in heights:
        x = 19 - 1.5 * (t - 9)
        z = 9 + 1.6 * (t - 9)
        centre = feet + 5
        over = 8 * max(0, t - 11.5)
        keys.append((t, (x, round(centre - 1 + over, 2), round(z, 2)), (-8.6, centre + min(3, max(0, 2 * (t - 11.5))), 4.6)))
    return camera(*keys)


skyfall('s09_clouds', flight_camera(), 15)
FALL = ['say gamerule sendCommandFeedback true']
for i in range(8, 33):
    FALL += [f'until {i / 2}', 'say data get entity @e[type=warden,limit=1] Pos']
    if i in (12, 26, 28, 30):
        FALL.append('say data get entity @e[type=warden,limit=1] Health')
FALL.append('say gamerule sendCommandFeedback false')
# The view across the exit lane separates Fay from the impact. Watch it settle, turn and leave.
exit_path = walk('Fay', 15.6, [(.5, 0, .5 + 2 * i) for i in range(11)], 2.2)
watch = ('path Fay 13 .5 0 .5 65 -77 > 13.8 .5 0 .5 65 -62 > 14.3 .5 0 .5 65 -8'
         ' > 14.9 .5 0 .5 65 5 > 15.35 .5 0 .5 13 0 > ')
skyfall('s10_crash', camera((0, (3, 3, 17), (-8.6, 60, 4.6)), (13, (3, 3, 17), (-8.6, 56, 4.6)),
        (13.5, (2, 3, 17), (-8.6, 34, 4.6)), (13.78, (1.5, 3, 17), (-8, 17, 4.6)),
        (13.96, (1, 3, 17), (-6, 7, 3)), (14.12, (1, 3, 17), (-4.5, 3, 2.5)),
        (14.35, (1, 3, 17), (-4.5, 3, 2.5)),
        (14.7, (1, 3.4, 17), (-4.5, 1.8, 2.5)), (16, (1, 5, 16), (-4, .8, 3)),
        (19, (3, 4, 17), (.5, 1.2, 7)), (25, (3, 3, 28), (.5, 1.5, 19))), 25,
        watch + exit_path.removeprefix('path Fay '))
s = HERE / 's10_crash.txt'
s.write_text(s.read_text().removesuffix('cut\nuntil 24\n') + '\n'.join(FALL + ['cut', 'still crater']) + '\n')

# --- The ring
others = [f'stand {n} {x:.2f} 0 {z:.2f} {aim((x, 0, z), (.5, 0, .5)).split()[0]} 4' for n, (x, z) in RING.items()]
STAFFS = [f'do thick_staff {{who:"{n}"}}' for n in NAMES]
shot('r01_arch', 'ring', camera((0, (.5, 2.2, -39.5), (.5, 1.8, -20)), (3.5, (1.0, 4.2, -33), (.5, 1.2, -6)), (8, (3.0, 12, -23), (.5, 0, 2.5))),
     *DRESS, *STAFFS, *others[1:], 'stand Fay 0.5 0 -35.5 0 0', 'wait 9', walk('Fay', 0, [(.5, 0, -35.5 + 2 * i) for i in range(13)], 2.9), 'roll 8')
shot('r02_place', 'ring', camera((0, (.5, 2.1, 12.5), (.5, 2.0, -11)), (6, (.5, 1.7, 9.5), (.5, 1.7, -6.5))),
     *DRESS, *STAFFS, *others[1:], 'stand Fay 0.5 0 -17 0 0', 'wait 7', walk('Fay', 0, [(.5, 0, z) for z in (-17, -15, -13, -11, -9, -7.5, -6.5)], 2.4), 'roll 6')

MOWN = 'do far_clear'
OPENS, PACE = 14.5, 3.5


def cross(name, place, cameras, seconds, far_end=None):
    steps = [*DRESS]
    if place == 'far':
        steps.append(MOWN)
        steps.append('say execute in overworld run forceload add 1360 -110 1410 -50')
    steps += [f'say {s}' for s in []]
    at = '' if place == 'ring' else '@ring'
    stand = [s.replace(' ', f'{at} ', 2).replace(f'stand{at}', 'stand', 1) if at else s for s in others]
    steps += [*stand, *STAFFS, 'do opening {who:"Fay",x:1570,y:108,z:-643}', *STAFFS, stand[0].rsplit(' ', 1)[0] + ' 14', 'as Fay vectorregnum circle compile',
              *[f'as {n} vectorregnum mana refill' for n in NAMES], 'split Fay 26000 Mira Kai Sol Ren', 'wait 8']
    for i, n in enumerate(NAMES):
        x, z = RING[n]
        ends = [(x + (1 - 2 * k / 12) * 0 + (1 - x - x) * k / 12, 0, z + (1 - z - z) * k / 12) for k in range(13)]
        begin = OPENS + .9 * i
        steps.append(walk(n + ('' if place == 'ring' else '@ring'), begin, ends, PACE))
        steps.append(walk(n + ('@far' if place == 'ring' else ''), begin - 4.6 / PACE, ends, PACE))
    shot(name, place, cameras, *steps, f'roll {seconds}', 'until .3', 'as Fay vectorregnum ritual start {ritual}')
    # Everybody walks to the end, or the next take would find them on their way.
    p = HERE / f'{name}.txt'
    p.write_text(p.read_text() + 'until 25\n')


def orbit(t0, t1, a0, a1, r0, r1, h0, h1, at0, at1, n=5):
    keys = []
    for i in range(n):
        f = i / (n - 1)
        a, r, h = (math.radians(a0 + (a1 - a0) * f), r0 + (r1 - r0) * f, h0 + (h1 - h0) * f)
        keys.append((round(t0 + (t1 - t0) * f, 2), (round(.5 + r * math.sin(a), 2), round(h, 2), round(.5 + r * math.cos(a), 2)), (.5, at0 + (at1 - at0) * f, .5)))
    return keys


cross('r03_pour', 'ring', camera(*orbit(0, 15, 65, -25, 14, 11, 9, 3.5, 1, 1.4, 7)), 15)
cross('r04_open', 'ring', camera((0, (1.6, 1.3, 12), (.5, 1.6, -3)), (12, (1.3, 1.3, 10.5), (.5, 1.7, -3)), (19, (.8, 1.5, 8), (.5, 1.8, -5))), 19)
cross('r05_walk', 'ring', camera((0, (9.5, 2.0, -9.5), (.5, 1.4, -3)), (13, (9.5, 2.0, -9.5), (.5, 1.4, -3)), (21, (6.5, 1.8, -12), (.5, 1.5, -3))), 21)
cross('f01_arrive', 'far', camera((0, (-4.5, 1.7, 9), (.7, 1.8, 0)), (13, (-4.5, 1.7, 9), (.7, 1.8, 0)), (23, (-7.5, 2.8, 10), (.5, 1.6, 0))), 23)
LINE = dict(Fay=.5, Mira=2.8, Kai=5, Sol=-4, Ren=-1.8)
shot('f02_end', 'far', camera((0, (.9, 1.7, -7), (.5, 1.5, -1)), (4, (.4, 3.2, -13), (.5, 1.7, -1)), (8, (0, 11, -29), (.5, 2.4, 0)), (13, (-3, 27, -56), (0, 6, 4))),
     *DRESS, MOWN, *STAFFS, *[f'stand {n} {x} 0 {3 + abs(x) / 4:.2f} 180 0' for n, x in LINE.items()], 'wait 12',
     *[walk(n, .2 + i * .15, [(x, 0, 3 + abs(x) / 4 - k * .8) for k in range(7)], 2, 180) for i, (n, x) in enumerate(LINE.items())], 'roll 13')
