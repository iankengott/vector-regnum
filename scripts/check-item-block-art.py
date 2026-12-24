#!/usr/bin/env python3
"""Verify the registered Vector-Regnum item and block asset graph without Gradle."""
import argparse
import itertools
import json
import math
from pathlib import Path
import re
import struct
import sys
import zlib

RESOURCE = Path(__file__).resolve().parents[1] / "src/main/resources"
ASSETS = RESOURCE / "assets/vector_regnum"
NAMESPACE = "vector_regnum"
ID = re.compile(r"[a-z0-9_.-]+(?::[a-z0-9_./-]+)?")
FACES = {"north", "east", "south", "west", "up", "down"}
ITEM_CONTEXTS = {
    "gui", "ground", "fixed", "firstperson_righthand", "firstperson_lefthand",
    "thirdperson_righthand", "thirdperson_lefthand",
}


def load(path):
    return json.loads(path.read_text(encoding="utf-8"))


def local_reference(kind, ident):
    if not isinstance(ident, str) or not ID.fullmatch(ident):
        raise ValueError(f"invalid {kind} reference: {ident!r}")
    namespace, _, name = ident.rpartition(":")
    if any(part in {"", ".", ".."} for part in name.split("/")):
        raise ValueError(f"invalid {kind} reference: {ident!r}")
    return name if namespace == NAMESPACE else None


def model_chain(name, cache, trail=()):
    if name in trail:
        raise ValueError(f"cyclic model inheritance: {' -> '.join((*trail, name))}")
    if name not in cache:
        cache[name] = load(ASSETS / "models" / f"{name}.json")
    current = cache[name]
    parent = current.get("parent")
    if parent is None:
        return [current]
    custom = local_reference("model", parent)
    return [current] + (model_chain(custom, cache, (*trail, name)) if custom else [])


def png(path):
    data = path.read_bytes()
    if not data.startswith(b"\x89PNG\r\n\x1a\n"):
        raise ValueError(f"bad PNG signature: {path.name}")
    offset, size, contains_pixels, ended = 8, None, False, False
    while offset + 12 <= len(data):
        length, kind = struct.unpack_from(">I4s", data, offset)
        end = offset + 12 + length
        if end > len(data):
            raise ValueError(f"truncated PNG chunk: {path.name}")
        if zlib.crc32(data[offset + 4:end - 4]) != struct.unpack_from(">I", data, end - 4)[0]:
            raise ValueError(f"bad PNG chunk CRC: {path.name}")
        if kind == b"IHDR":
            if offset != 8 or length != 13:
                raise ValueError(f"invalid PNG header: {path.name}")
            size = struct.unpack_from(">II", data, offset + 8)
            if not all(0 < axis <= 256 for axis in size):
                raise ValueError(f"unsupported item/block texture dimensions {size}: {path.name}")
        contains_pixels |= kind == b"IDAT"
        offset = end
        if kind == b"IEND":
            ended = length == 0
            break
    if size is None or not contains_pixels or not ended or offset != len(data):
        raise ValueError(f"incomplete PNG: {path.name}")


def bounded_vector(data, n, minimum, maximum):
    return isinstance(data, list) and len(data) == n and all(
        type(x) in (int, float) and math.isfinite(x) and minimum <= x <= maximum
        for x in data
    )


# Vanilla string and ingots are flat, and so are these on purpose.
FLAT_ITEMS = {"mana_thread", "alloy_ingot", "casting_ring", "linked_rings", "casting_gloves", "casting_orb"}


def fits_after_rotation(start, end, rotation):
    angle = math.radians(rotation["angle"])
    cos, sin = math.cos(angle), math.sin(angle)
    scale = 1 / cos if rotation.get("rescale", False) else 1
    origin = rotation["origin"]
    axis = "xyz".index(rotation["axis"])
    i, j = (axis + 1) % 3, (axis + 2) % 3
    for corner in itertools.product(*zip(start, end)):
        u, v = corner[i] - origin[i], corner[j] - origin[j]
        x = origin[i] + scale * (u * cos - v * sin)
        y = origin[j] + scale * (u * sin + v * cos)
        if not (-1e-8 <= x <= 16 + 1e-8 and -1e-8 <= y <= 16 + 1e-8):
            return False
    return True


def model_check(name, cache, textures_checked, strict):
    chain = model_chain(name, cache)
    textures, displays = {}, {}
    for model in reversed(chain):
        textures.update(model.get("textures", {}))
        displays.update(model.get("display", {}))

    def texture(reference):
        visited = set()
        while isinstance(reference, str) and reference.startswith("#"):
            key = reference[1:]
            if key in visited or key not in textures:
                # No legacy material depends on a vanilla variable: Minecraft
                # resolves those using variables on the child model.
                raise ValueError(f"missing/cyclic texture {reference}")
            visited.add(key)
            reference = textures[key]
        custom = local_reference("texture", reference)
        if custom and custom not in textures_checked:
            png(ASSETS / "textures" / f"{custom}.png")
            textures_checked.add(custom)

    for reference in textures.values():
        texture(reference)
    elements = next((m["elements"] for m in chain if "elements" in m), [])
    if len(elements) > 64:
        raise ValueError(f"too many cuboids: {len(elements)} (max 64)")
    if strict and len(elements) < 2:
        raise ValueError("redesigned model has no multi-part geometry")
    if strict and name.startswith("item/") and not ITEM_CONTEXTS <= displays.keys():
        raise ValueError(f"item misses deliberate display poses: {sorted(ITEM_CONTEXTS - displays.keys())}")
    for context, transform in displays.items():
        for key, bounds in {"rotation": (-360, 360), "translation": (-80, 80), "scale": (0.01, 4)}.items():
            if key in transform and not bounded_vector(transform[key], 3, *bounds):
                raise ValueError(f"invalid {context} display {key}: {transform[key]!r}")
    for entry in elements:
        start, end = entry.get("from"), entry.get("to")
        for vertex in (start, end):
            if not bounded_vector(vertex, 3, 0 if strict else -16, 16 if strict else 32):
                raise ValueError(f"invalid cuboid bounds: {vertex!r}")
        if not all(a < b for a, b in zip(start, end)):
            raise ValueError(f"degenerate cuboid: {start} -> {end}")
        rotation = entry.get("rotation")
        if rotation and (rotation.get("angle") not in {-45, -22.5, 0, 22.5, 45}
                         or rotation.get("axis") not in {"x", "y", "z"}
                         or not bounded_vector(rotation.get("origin"), 3, -16, 32)):
            raise ValueError(f"unsupported 1.21.1 cuboid rotation: {rotation!r}")
        if strict and rotation and not fits_after_rotation(start, end, rotation):
            raise ValueError(f"rotated cuboid crosses the model voxel: {start} -> {end}")
        for face, spec in entry["faces"].items():
            if face not in FACES or spec.get("rotation", 0) not in {0, 90, 180, 270}:
                raise ValueError(f"invalid face: {face!r}, {spec!r}")
            if "uv" in spec and not bounded_vector(spec["uv"], 4, 0, 16):
                raise ValueError(f"invalid model-space UV coordinates: {spec['uv']!r}")
            texture(spec["texture"])


def state_models(name):
    state = load(ASSETS / "blockstates" / f"{name}.json")
    choices = list(state.get("variants", {}).values()) + [p["apply"] for p in state.get("multipart", [])]
    if not choices:
        raise ValueError("block state has no model applications")
    for choice in choices:
        for leaf in choice if isinstance(choice, list) else [choice]:
            custom = local_reference("block-state model", leaf["model"])
            if custom is not None:
                yield custom
            else:
                raise ValueError(f"mod block state has no local model: {leaf['model']!r}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--require-sculpted", action="append", default=[], metavar="ID",
                        help="Require deliberate poses for an item and multi-part geometry (repeatable).")
    parser.add_argument("--all-player-content", action="store_true",
                        help="Require sculpted models for every registered item except the deliberately flat ones, including all player-placeable blocks.")
    args = parser.parse_args()
    strict = set(args.require_sculpted)
    registry = load(RESOURCE / "data/vector_regnum/registration_parity.json")["registries"]
    items, blocks = ({x.removeprefix(f"{NAMESPACE}:") for x in registry[key]}
                     for key in ("items", "blocks"))
    if args.all_player_content:
        strict |= items - FLAT_ITEMS
    if unknown := strict - items - blocks:
        parser.error(f"unknown content: {', '.join(sorted(unknown))}")
    cache, textures_checked, errors = {}, set(), []
    calls = [(name, lambda n=name: model_check(f"item/{n}", cache, textures_checked, n in strict))
             for name in sorted(items)]
    for name in sorted(blocks):
        def verify_block(n=name):
            for model in state_models(n):
                model_check(model, cache, textures_checked, n in strict)
        calls.append((name, verify_block))
    for name, verify in calls:
        try:
            verify()
        except (OSError, ValueError, TypeError, KeyError, AttributeError) as exc:
            errors.append(f"{name}: {exc}")
    if errors:
        print("\n".join(errors), file=sys.stderr)
        return 1
    print(f"REGNUM_ART_OK: {len(items)} items, {len(items & blocks)} player-placeable blocks, "
          f"{len(blocks - items)} spell-effect blocks, {len(textures_checked)} referenced textures; "
          f"{len(strict)} entries checked for sculpted geometry and item poses.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
