"""Compare the three trusted, local snapshots from hermes-alpha-upgrade.sh."""
from dataclasses import dataclass
import gzip
from pathlib import Path
import struct
import sys


@dataclass(frozen=True)
class Tag:
    kind: int
    payload: object
    element_kind: int | None = None


def read_nbt(path):
    # Unnamed root compound, big-endian Java Edition NBT. Keep strings as
    # bytes so modified UTF-8 in book pages is compared without conversion.
    with gzip.open(path) as stream:
        def take(size):
            if size < 0:
                raise ValueError(f"Negative length in {path}")
            data = stream.read(size)
            if len(data) != size:
                raise ValueError(f"Truncated tag in {path}")
            return data

        def number(fmt):
            return struct.unpack(">" + fmt, take(struct.calcsize(">" + fmt)))[0]

        def string():
            return take(number("H"))

        def value(tag):
            if 1 <= tag <= 6:
                return Tag(tag, take((1, 2, 4, 8, 4, 8)[tag - 1]))
            if tag == 8:
                return Tag(tag, string())
            if tag == 9:
                kind = number("B")
                size = number("i")
                if size < 0 or not 0 <= kind <= 12 or (size and kind == 0):
                    raise ValueError(f"Invalid list in {path}")
                return Tag(tag, [value(kind) for _ in range(size)], kind)
            if tag == 10:
                result = {}
                while kind := number("B"):
                    key = string()
                    if key in result:
                        raise ValueError(f"Duplicate key {key!r} in {path}")
                    result[key] = value(kind)
                return Tag(tag, result)
            if tag in (7, 11, 12):
                return Tag(tag, take(number("i") * {7: 1, 11: 4, 12: 8}[tag]))
            raise ValueError(f"Unexpected tag {tag} in {path}")

        if number("B") != 10 or string():
            raise ValueError(f"Expected unnamed compound in {path}")
        root = value(10)
        if stream.read(1):
            raise ValueError(f"Unexpected trailing NBT data in {path}")
        return root.payload


def snapshot(folder):
    player = read_nbt(folder / "player.dat")
    attachments = {key.decode(): value for key, value in player[b"neoforge:attachments"].payload.items()
                   if key.startswith(b"vector_regnum:")}
    saved = {path.stem: read_nbt(path)[b"data"] for path in folder.glob("vector_regnum*.dat")}
    return {"inventory": player[b"Inventory"], "identity": player[b"UUID"], **attachments, **saved}


EXPECTED = {f"vector_regnum:{name}" for name in ("mana", "mana_capacity", "player_data_schema")}


def number(fields, name):
    tag = fields[f"vector_regnum:{name}"]
    return struct.unpack({3: ">i", 6: ">d"}[tag.kind], tag.payload)[0]


def expected_changes(original, current, held):
    """The one-time shard upgrade, and the mana that a player gives off while online. Returns those seconds."""
    if number(original, "player_data_schema") != 3 or number(current, "player_data_schema") != 4:
        raise ValueError("Expected data schema 3 to become 4")
    if number(current, "mana_capacity") != 3 * number(original, "mana_capacity"):
        raise ValueError("Capacity must triple exactly once")
    # HeldMana: m / 40,000 x (1 + (m / 2,000)^2) a second. Each login lasts about 30 seconds.
    seconds = (held - number(current, "mana")) / (held / 40_000 * (1 + (held / 2_000) ** 2))
    if not 20 <= seconds <= 60:
        raise ValueError(f"Held mana went from {held} to {number(current, 'mana')}, which is not 20 to 60 seconds of glow")
    return seconds


def check(trial):
    original = snapshot(trial / "before")
    if (len(original) != 18 or len(original["inventory"].payload) != 18
            or original["vector_regnum:tutorial_guide_version"] != Tag(3, struct.pack(">i", 15))
            or not original["vector_regnum:authored_circle"].payload
            or not original["vector_regnum:progression_unlocks"].payload
            or len(original["vector_regnum_spell_claims"].payload[b"claims"].payload) != 3
            or original["vector_regnum_persistent_effects"].payload[b"effects"].payload):
        raise ValueError("Expected September player, two claims and empty effects")
    held = number(original, "mana")
    for stage in ("upgrade", "restart"):
        current = snapshot(trial / stage)
        seconds = expected_changes(original, current, held)
        held = number(current, "mana")
        changed = sorted(key for key in original if key not in EXPECTED and current.get(key) != original[key])
        if changed:
            raise ValueError(f"{stage} changed {changed}")
        added = sorted(current.keys() - original.keys())
        if added:
            print(f"{stage}: additional fields {added}")
        print(f"{stage}: capacity tripled once, schema 4, and {seconds:.0f} seconds of glow left the held mana")
        print(f"{stage}: preserved the other {len(original) - len(EXPECTED)} fields including inventory, attachments and world data")


if __name__ == "__main__":
    check(Path(sys.argv[1]))
