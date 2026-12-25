"""Prints cracks, block heat and loose mana from a saved world, since no command does.
Run `save-all flush` first. Usage: python3 read-state.py <world folder>"""
import gzip, struct, sys
from pathlib import Path


def tree(data):
    at = 0

    def take(kind):
        nonlocal at
        value = struct.unpack_from('>' + kind, data, at)[0]
        at += struct.calcsize(kind)
        return value

    def text():
        nonlocal at
        size = take('H')
        at += size
        return data[at - size:at].decode(errors='replace')

    def tag(kind):
        if kind in (1, 2, 3, 4, 5, 6):
            return take('bhiqfd'[kind - 1])
        if kind == 8:
            return text()
        if kind in (7, 11, 12):
            return [take({7: 'b', 11: 'i', 12: 'q'}[kind]) for _ in range(take('i'))]
        if kind == 9:
            inner = take('b')
            return [tag(inner) for _ in range(take('i'))]
        found = {}
        while inner := take('b'):
            name = text()
            found[name] = tag(inner)
        return found
    kind = take('b')
    text()
    return tag(kind)


def place(value):
    if not isinstance(value, int):
        return value
    signed = lambda v, bits: v - (1 << bits) if v >> (bits - 1) else v
    value &= (1 << 64) - 1
    return signed(value >> 38, 26), signed(value & 4095, 12), signed(value >> 12 & (1 << 26) - 1, 26)


for name in ('block_strain', 'thermal_v1', 'loose_mana'):
    file = Path(sys.argv[1]) / f'data/vector_regnum_{name}.dat'
    print(name)
    if not file.is_file():
        print('  no file')
        continue
    for key, rows in tree(gzip.decompress(file.read_bytes()))['data'].items():
        if not isinstance(rows, list):
            print(' ', key, rows)
            continue
        for row in rows:
            print(' ', key, {k: place(v) if k == 'pos' else v for k, v in row.items()} if isinstance(row, dict) else row)
