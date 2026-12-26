"""Writes the three huge circles of the trailer as commands that a player could type: python3 make_spells.py

grand/functions/maelstrom.mcfunction   lifts a ring of bodies, whirls them round the caster and throws them out
grand/functions/inferno.mcfunction     one fire page for every caster of a ritual
duel/functions/frost.mcfunction        an ice blast that climbs to full power in steps
arena/functions/skyfall.mcfunction     takes a giant up above the clouds and hurls it down
arena/functions/jump.mcfunction        the library's teleport
arena/functions/opening.mcfunction     the held opening that the ring pays for
Every function takes {who}. A nested circle is written first, bound to a spellbook, and read from the hand into the page
around it. Prints what each page holds beside what the game draws at most: 256 sigils and 24 circles inside, 3 deep.
"""
import math
from pathlib import Path

HERE = Path(__file__).parent
SEM = 'VM_SEM_'


class Page:
    """Rings of steps, from the outside in. A step is a name with its parameters, or another page."""
    def __init__(self, name, slots, *rings):
        self.name, self.slots, self.rings = name, slots, rings
        for ring in rings:
            assert len(ring) <= slots, name

    def steps(self):
        return [(r, s, step) for r, ring in enumerate(self.rings) for s, step in enumerate(ring)]

    def inside(self):
        return [step for _, _, step in self.steps() if isinstance(step, Page)]

    def drawn(self):
        return len(self.steps()) + sum(p.drawn() for p in self.inside())

    def circles(self):
        return len(self.inside()) + sum(p.circles() for p in self.inside())

    def opened(self):
        return sum(step.opened() - 1 if isinstance(step, Page) else 1 for _, _, step in self.steps())


def commands(page, who='$(who)'):
    out, free = [], list(range(26, -1, -1))
    do = lambda text: out.append(f'$execute as {who} at @s run {text}')
    hand = f'$item replace entity {who} weapon.mainhand '

    def write(page):
        books = {}
        for i, inner in enumerate(page.inside()):
            write(inner)
            books[i] = free.pop()
            out.append(hand + 'with air')
            do('vectorregnum circle bind book')
            out.append(f'$item replace entity {who} inventory.{books[i]} from entity {who} weapon.mainhand')
        out.append(hand + 'with air')
        do(f'vectorregnum circle new {page.name}')
        do(f'vectorregnum circle size {len(page.rings)} {page.slots}')
        i = 0
        for ring, slot, step in page.steps():
            if isinstance(step, Page):
                out.append(f'{hand}from entity {who} inventory.{books[i]}')
                do(f'vectorregnum circle place {ring} {slot} VM_CIRCLE')
                out.append(f'$item replace entity {who} inventory.{books[i]} with air')
                free.append(books[i])
                i += 1
                continue
            name, *values = step
            do(f'vectorregnum circle place {ring} {slot} {name}')
            assert len(values) <= 16
            if values:
                do(f'vectorregnum circle params {ring} {slot} ' + ','.join(v if isinstance(v, str) else f'{v:g}' for v in values))
        out.append(hand + 'with air')
    out.append(f'$execute as {who} at @s run tp @s ~ ~ ~ ~ 90')
    write(page)
    return out


def save(page, path, note):
    path.write_text(f'# {{who}}. {note}. Written by make_spells.py\n' + '\n'.join(commands(page)) + '\n')
    print(f'{path.relative_to(HERE)}: {page.drawn()} sigils drawn, {page.circles()} circles inside, {page.opened()} steps')
    assert page.drawn() <= 256 and page.circles() <= 24


# --- Maelstrom. The middle is the middle of the ruin's floor.
MIDDLE = (480.5, 102, -991.5)
# A sigil holds 16 values at most, so a path has five places.
RING, LIFTS, THROWS, HOLD, TURNS, HIGH = 7, 16, 8, 90, 1, 9


def around(turn, radius, up):
    a = 2 * math.pi * turn
    return [round(v, 2) for v in (MIDDLE[0] + radius * math.sin(a), MIDDLE[1] + up, MIDDLE[2] + radius * math.cos(a))]


def lift(n):
    """Whoever stands in this part of the ring goes up a winding path."""
    turn, path = n / LIFTS, []
    for i in range(1, 6):
        t = i / 5
        path += around(turn + TURNS * t, RING - 2 * t, HIGH * t)
    return Page(f'lift_{n + 1}', 3, [('VM_PUSH_POINT', *around(turn, RING, 1)), ('VM_PUSH_NUMBER', 1.3), ('VM_SELECT_HOSTILE', 1.3, 4)],
                [('VM_ITERATOR_BEGIN', 'text:body', 8, 2), ('VM_PUSH_POINT_LIST', *path), ('VM_PUSH_NUMBER', .55)],
                [('VM_FOLLOW_PATH', 45, 0), ('VM_ITERATOR_NEXT', 'text:body', 4), ('EXECUTE',)])


def throw(n):
    """Where two of those paths end, everybody is thrown outward."""
    turn = (2 * n + .5) / LIFTS + TURNS
    a = 2 * math.pi * turn
    return Page(f'throw_{n + 1}', 3, [('VM_PUSH_POINT', *around(turn, RING - 2, HIGH)), ('VM_PUSH_NUMBER', 2.2), ('VM_SELECT_HOSTILE', 2.2, 6)],
                [('VM_ITERATOR_BEGIN', 'text:body', 7, 4), ('VM_PUSH_VECTOR', round(1.5 * math.sin(a), 3), .45, round(1.5 * math.cos(a), 3))],
                [('VM_IMPULSE', 42, 0), ('VM_ITERATOR_NEXT', 'text:body', 4), ('EXECUTE',)])


inner = [('VM_DELAY', 34), ('VM_DELAY', 34)]
for n in range(THROWS):
    inner += [throw(n), ('VM_DELAY', 1)]
maelstrom = Page('maelstrom', 18, [('VM_DURATION', HOLD), *(lift(n) for n in range(LIFTS)), ('VM_DELAY', 1)], inner, [('EXECUTE',)])
save(maelstrom, HERE / 'grand/functions/maelstrom.mcfunction', 'Lifts a ring of bodies, whirls them and throws them out')

# --- Frost. Twelve stages, each wider and stronger than the last.
sem = lambda name, *values: (SEM + name, *values)
stages = [Page(f'stage_{n + 1}', 4, [sem('SET_RADIUS', round(2 + n / 2, 2)), sem('SET_MAGNITUDE', round(1.5 * (n + 1), 1)), sem('WAIT_TICKS', 1), ('EXECUTE',)]) for n in range(10)]
aim = Page('aim', 4, [sem('ORIGIN_SELF'), sem('LOOK_VECTOR'), sem('SHAPE_PROJECTILE'), ('EXECUTE',)])
wider = [Page(f'reach_{n + 1}', 3, [sem('SET_TARGET_LIMIT', 2 * n + 2), sem('WAIT_TICKS', 1), ('EXECUTE',)]) for n in range(8)]
frost = Page('frost', 14, [sem('ELEMENT_ICE'), aim, *stages, sem('SET_RADIUS', 7.5), sem('SET_MAGNITUDE', 15.5)],
             [*wider, sem('SET_RADIUS', 8), sem('SET_MAGNITUDE', 16), sem('SET_TARGET_LIMIT', 16), sem('WAIT_TICKS', 2), sem('APPLY_EXPLOSION'), sem('APPLY_FEATHERFALL')], [('EXECUTE',)])
save(frost, HERE / 'duel/functions/frost.mcfunction', 'An ice blast at the most power a page can ask for')

# --- Inferno. Eight circles that each hold two more.
def flame(n):
    a = Page(f'heat_{n + 1}', 3, [sem('SET_RADIUS', min(n + 1, 5)), sem('SET_MAGNITUDE', 2 * n + 2), ('EXECUTE',)])
    b = Page(f'reach_{n + 1}', 3, [sem('SET_TARGET_LIMIT', 2 * n + 2), sem('WAIT_TICKS', 1), ('EXECUTE',)])
    return Page(f'flame_{n + 1}', 4, [a, sem('WAIT_TICKS', 1), b, ('EXECUTE',)])


inferno = Page('inferno', 8, [flame(n) for n in range(8)],
               [sem('ORIGIN_SELF'), sem('LOOK_VECTOR'), sem('ELEMENT_FIRE'), sem('SHAPE_PROJECTILE'), sem('SET_RADIUS', 5), sem('SET_MAGNITUDE', 16), sem('APPLY_EXPLOSION'), ('EXECUTE',)])
save(inferno, HERE / 'grand/functions/inferno.mcfunction', 'One page of the ritual')

# --- Skyfall. Two light discharges in the same instant, then a single rising line.
# Fay was born to light, so it costs a quarter of what it would cost a lightning caster. The landing has to finish the job.
GIANT = 'text:00000000-0000-0036-0000-000000000036'
# Rotate the measured 20.04-block horizontal pull 41 degrees west of north.
# The giant travels about 14.5 of those blocks including drift, leaving Fay a clear way south.
ABOVE = (1371.81, 147, -149.59)


def lift(speed):
    # A distant waypoint avoids crossing and reversing at the end of each pull.
    return [('VM_DURATION', 24), ('VM_PUSH_ENTITY', GIANT), ('VM_PUSH_POINT_LIST', *ABOVE),
            ('VM_PUSH_NUMBER', speed), ('VM_FOLLOW_PATH', 360, 0), ('VM_DELAY', 24)]


def drive(up, ticks, work):
    return [('VM_DURATION', ticks), ('VM_PUSH_ENTITY', GIANT), ('VM_PUSH_VECTOR', 0, up, 0), ('VM_ACCELERATION', work, 0), ('VM_DELAY', ticks)]


charge = lambda n: Page(f'charge_{n + 1}', 3, [sem('SET_MAGNITUDE', n + 1), sem('WAIT_TICKS', 1), ('EXECUTE',)])
steps = [sem('ORIGIN_SELF'), sem('SELECT_NEARBY_ENTITIES', 16), sem('FILTER_HOSTILE'), sem('ELEMENT_LIGHT'),
         sem('SET_TARGET_LIMIT', 1), *(charge(n) for n in range(8)),
         sem('SET_MAGNITUDE', 16), sem('APPLY_DAMAGE'), sem('SET_MAGNITUDE', 6), sem('APPLY_DAMAGE')]
for speed in (.15, .18, .2, .26):
    steps += lift(speed)
# Reach flight speed, then release before leaving range. Air and gravity turn the giant around.
for work in (1200, 1500, 1400):
    steps += drive(.6, 4, work)
steps += [('VM_DELAY', 72)]
for n in range(4):
    steps += drive(-.4, 8, 500)
steps += [('EXECUTE',)]
print('skyfall', len(steps), 'places')
rim = 44
skyfall = Page('skyfall', rim, *(steps[k:k + rim] for k in range(0, len(steps), rim)))
save(skyfall, HERE / 'arena/functions/skyfall.mcfunction', 'Lifts the giant in light, launches it above the clouds and drives it down')
save(Page('teleport', 24, [sem('ORIGIN_SELF'), sem('LOOK_VECTOR'), sem('RAYCAST_BLOCK'), sem('ELEMENT_SPACE'), sem('TELEPORT_CASTER'), ('EXECUTE',)]),
     HERE / 'arena/functions/jump.mcfunction', 'The teleport of the library')
# --- The opening. A jump over an area, held. One caster draws it and the ring pays for it. {x} {y} {z} is where it leads.
# The rim has as many places as a ring can have, so that it carries the mana of five.
stage = lambda n: Page(f'wider_{n + 1}', 3, [sem('SET_RADIUS', round(1 + (n + 1) / 24, 2)), sem('SET_DURATION', 20 + 5 * (n + 1)), ('EXECUTE',)])
wide = [stage(n) for n in range(24)]
opening = [sem('ORIGIN_SELF'), sem('LOOK_VECTOR'), sem('RAYCAST_BLOCK'), sem('ELEMENT_SPACE'), sem('AT_PLACE', '$(x)', '$(y)', '$(z)'), *wide, sem('SET_RADIUS', 2), sem('SET_DURATION', 140), sem('TELEPORT_CASTER'), ('EXECUTE',)]
save(Page('opening', 64, opening), HERE / 'arena/functions/opening.mcfunction', 'A jump over an area that is held open, to {x} {y} {z}')
