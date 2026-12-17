#!/usr/bin/env python3
"""Prepare a production client argfile for the isolated Hermes pack gate."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import platform
import re
import urllib.request
import uuid
import zipfile


def fetch(url, path, sha1=None, size=None):
    if not url.startswith("https://"):
        raise ValueError("artifact URL must use HTTPS")
    def valid():
        return (path.is_file() and not path.is_symlink()
                and (size is None or path.stat().st_size == size)
                and (sha1 is None or hashlib.sha1(path.read_bytes()).hexdigest() == sha1))
    if valid():
        return
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = path.with_name(path.name + ".download")
    with urllib.request.urlopen(url, timeout=60) as response:
        temporary.write_bytes(response.read())
    temporary.replace(path)
    if not valid():
        path.unlink()
        raise ValueError(f"download verification failed: {path.name}")


def allowed(rules):
    result = not rules
    for rule in rules:
        operating = rule.get("os", {})
        matches = operating.get("name", "linux") == "linux"
        if "arch" in operating:
            matches &= bool(re.search(operating["arch"], platform.machine()))
        if "version" in operating:
            matches &= bool(re.search(operating["version"], platform.release()))
        matches &= all(value is False for value in rule.get("features", {}).values())
        if matches:
            result = rule["action"] == "allow"
    return result


def safe_child(root, relative):
    result = root / relative
    if not result.resolve().is_relative_to(root.resolve()) or result.is_symlink():
        raise ValueError(f"unsafe artifact path: {relative}")
    return result


def arguments(items, substitutions):
    output = []
    for item in items:
        if isinstance(item, dict):
            if not allowed(item.get("rules", [])):
                continue
            item = item["value"]
        for value in item if isinstance(item, list) else [item]:
            for key, replacement in substitutions.items():
                value = value.replace("${" + key + "}", str(replacement))
            if "${" in value:
                raise ValueError(f"unresolved launch substitution: {value}")
            output.append(value)
    return output


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, required=True)
    parser.add_argument("--game-dir", type=Path, required=True)
    parser.add_argument("--assets-dir", type=Path, required=True)
    options = parser.parse_args()
    if platform.node() != "ian-kengott-GF63-Thin-11SC" or os.getuid() != 1000:
        raise ValueError("client preparation requires the documented Hermes user/host")
    repo = Path("/home/ian-kengott/projects/vector-regnum")
    if (repo / ".vector-regnum-hermes-worktree").read_text().strip() != "vector-regnum-hermes-worktree-v1":
        raise ValueError("worktree ownership marker does not match")
    if (options.root != repo / "run/priority28-pack-launcher"
            or options.game_dir != repo / "run/priority28-pack-client"
            or options.assets_dir != Path("/home/ian-kengott/.gradle/caches/neoformruntime/assets")
            or options.root.is_symlink() or options.game_dir.is_symlink()):
        raise ValueError("unexpected isolated client paths")
    root, game, assets = options.root, options.game_dir, options.assets_dir
    version = root / "versions/neoforge-21.1.248/neoforge-21.1.248.json"
    neo = json.loads(version.read_text())
    if neo.get("inheritsFrom") != "1.21.1":
        raise ValueError("unexpected Minecraft version")
    manifest = root / "version_manifest_v2.json"
    fetch("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json", manifest)
    entry = next(v for v in json.loads(manifest.read_text())["versions"] if v["id"] == "1.21.1")
    vanilla_path = root / "versions/1.21.1/1.21.1.json"
    fetch(entry["url"], vanilla_path, entry["sha1"])
    vanilla = json.loads(vanilla_path.read_text())
    libs = root / "libraries"
    natives = root / "natives"
    natives.mkdir(exist_ok=True)
    # Later loader coordinates replace vanilla versions of the same artifact/classifier.
    library_map = {}
    for library in vanilla["libraries"] + neo["libraries"]:
        coordinate = library["name"].split(":")
        key = tuple(coordinate[:2] + coordinate[3:])
        library_map[key] = library
    classpath = []
    for library in library_map.values():
        if not allowed(library.get("rules", [])):
            continue
        downloads = library.get("downloads", {})
        artifact = downloads.get("artifact")
        if artifact:
            path = safe_child(libs, artifact["path"])
            if artifact.get("url"):
                fetch(artifact["url"], path, artifact.get("sha1"), artifact.get("size"))
            elif not path.is_file():
                raise ValueError(f"installer artifact missing: {path}")
            classpath.append(str(path))
        classifier = library.get("natives", {}).get("linux")
        if classifier:
            native = downloads["classifiers"][classifier.replace("${arch}", "64")]
            path = safe_child(libs, native["path"])
            fetch(native["url"], path, native.get("sha1"), native.get("size"))
            with zipfile.ZipFile(path) as archive:
                for name in archive.namelist():
                    if name.endswith(".so"):
                        safe_child(natives, Path(name).name).write_bytes(archive.read(name))
    client = vanilla["downloads"]["client"]
    # The loader's official ignoreList names ${version_name}.jar. Match it so
    # bootstrap discovery does not treat the vanilla jar as a second game module.
    client_path = root / "versions" / neo["id"] / (neo["id"] + ".jar")
    fetch(client["url"], client_path, client["sha1"], client["size"])
    classpath.append(str(client_path))
    asset_index = vanilla["assetIndex"]
    index_path = assets / "indexes" / (asset_index["id"] + ".json")
    fetch(asset_index["url"], index_path, asset_index["sha1"], asset_index["size"])
    for asset in json.loads(index_path.read_text())["objects"].values():
        digest = asset["hash"]
        fetch(f"https://resources.download.minecraft.net/{digest[:2]}/{digest}",
              assets / "objects" / digest[:2] / digest, digest, asset["size"])
    username = "Dev"
    offline = bytearray(hashlib.md5(("OfflinePlayer:" + username).encode()).digest())
    offline[6] = (offline[6] & 0x0f) | 0x30
    offline[8] = (offline[8] & 0x3f) | 0x80
    substitutions = dict(natives_directory=natives, launcher_name="VectorRegnumPackGate",
                         launcher_version="1", classpath=os.pathsep.join(classpath),
                         library_directory=libs, classpath_separator=os.pathsep,
                         auth_player_name=username, version_name=neo["id"], game_directory=game,
                         assets_root=assets, assets_index_name=asset_index["id"],
                         auth_uuid=uuid.UUID(bytes=bytes(offline)).hex, auth_access_token="0",
                         clientid="", auth_xuid="", user_type="legacy", version_type="release",
                         user_properties="{}")
    jvm = arguments(vanilla["arguments"]["jvm"] + neo["arguments"]["jvm"], substitutions)
    game_args = arguments(vanilla["arguments"]["game"] + neo["arguments"]["game"], substitutions)
    argv = jvm + [neo["mainClass"]] + game_args + ["--quickPlayMultiplayer", "127.0.0.1:25575"]
    def quote(value):
        if "\n" in value or "\r" in value:
            raise ValueError("newline in argument")
        return '"' + value.replace("\\", "\\\\").replace('"', '\\"') + '"'
    (root / "client.args").write_text("\n".join(map(quote, argv)) + "\n")
    (root / "client-launch.json").write_text(json.dumps(dict(
        minecraft="1.21.1", neoforge="21.1.248", production=True,
        endpoint="127.0.0.1:25575", username=username, main_class=neo["mainClass"],
        classpath_entries=len(classpath)), indent=2) + "\n")
    print(f"PRIORITY28_CLIENT_PREPARED production=true classpath_entries={len(classpath)}")


if __name__ == "__main__":
    main()
