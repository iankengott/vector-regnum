#!/usr/bin/env python3
"""Package only this mod and its documentation, on the guarded Hermes mirror or in a scripts/local-test.sh job."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import socket
import getpass
import tomllib
import zipfile

ROOT = Path(__file__).resolve().parent.parent
DOCS = ('LICENSE', 'INSTALLING.md', 'MIGRATION.md', 'CHANGELOG.md', 'README.md',
        'docs/PRIORITY_29_VALIDATION.md')
SOURCE_ROOTS = ('src', 'gradle', 'scripts', 'art', 'docs', 'dev')
SOURCE_FILES = ('build.gradle', 'settings.gradle', 'gradle.properties', 'gradlew',
                'gradlew.bat', '.gitignore', 'AGENTS.md', 'ROADMAP.md', 'SPELL_PRESENTATION.md', *DOCS)
STANDARD_MANIFEST = b'Manifest-Version: 1.0\r\n\r\n'


def digest(data):
    return hashlib.sha256(data).hexdigest()


def source_sha256(sources):
    return digest(json.dumps(sources, sort_keys=True).encode())


def release_artifacts(version):
    return (f'vector-regnum-{version}.jar',
            f'vector-regnum-{version}-sources.jar',
            f'vector-regnum-{version}-docs.zip',
            f'vector-regnum-{version}-source.zip')


def release_directory_names(version):
    return set(release_artifacts(version)) | {'release-manifest.json', 'SHA256SUMS'}


def reject_unexpected_release_entries(directory, version):
    if directory.is_symlink() or (directory.exists() and not directory.is_dir()):
        raise ValueError(f'unsafe release directory: {directory}')
    if not directory.exists():
        return
    allowed = release_directory_names(version)
    unexpected = [entry.name for entry in directory.iterdir()
                  if entry.name not in allowed or entry.is_symlink() or not entry.is_file()]
    if unexpected:
        raise ValueError('unexpected release directory entries: ' + ', '.join(sorted(unexpected)))


def tree_files(root, suffix=None):
    if root.is_symlink() or not root.is_dir():
        raise ValueError(f'missing or unsafe build tree: {root}')
    result = {}
    for path in root.rglob('*'):
        if path.is_symlink():
            raise ValueError(f'unsafe build tree entry: {path}')
        if path.is_file() and (suffix is None or path.suffix == suffix):
            result[path.relative_to(root).as_posix()] = path
    return result


def manifest_metadata(version, sources):
    props = properties()
    return dict(schema=1, version=version, channel='alpha', minecraft=props['minecraft_version'],
                tested_neoforge=props['neo_version'], optional_client_veil=props['veil_version'],
                java=21, license='All-Rights-Reserved', source_sha256=source_sha256(sources),
                source_files=sources)


def expanded_loader_metadata():
    props = properties()
    expected = (ROOT / 'src/main/resources/META-INF/neoforge.mods.toml').read_text()
    for key, value in {**props, 'version': props['mod_version']}.items():
        expected = expected.replace('${' + key + '}', value)
    return expected.encode()


def require_test_host():
    """The same rules as scripts/lib/test-host.sh."""
    if socket.gethostname() == 'nixos' and getpass.getuser() == 'iank':
        marker = ROOT / '.vector-regnum-local-test'
        if (not re.fullmatch(r'/home/iank/\.cache/vector-regnum-local-test(-[a-z0-9]+)?', str(ROOT))
                or marker.is_symlink() or not marker.is_file()
                or not Path('/proc/self/cgroup').read_text().strip().endswith('/vector-regnum-local-test.service')):
            raise ValueError('on NixOS, package only inside scripts/local-test.sh')
        return
    if socket.gethostname() != 'ian-kengott-GF63-Thin-11SC' or getpass.getuser() != 'ian-kengott':
        raise ValueError('release packaging must run on Hermes or in a NixOS test job')
    marker = ROOT / '.vector-regnum-hermes-worktree'
    if marker.is_symlink() or marker.read_text().strip() != 'vector-regnum-hermes-worktree-v1':
        raise ValueError('guarded worktree marker is missing or invalid')


def properties():
    return dict(line.strip().split('=', 1) for line in (ROOT / 'gradle.properties').read_text().splitlines()
                if '=' in line and not line.lstrip().startswith('#'))


def source_manifest():
    paths = [ROOT / name for name in SOURCE_FILES]
    for name in SOURCE_ROOTS:
        paths.extend(p for p in (ROOT / name).rglob('*') if p.is_file()
                     and '__pycache__' not in p.parts and p.suffix != '.pyc')
    result = {}
    for path in sorted(set(paths)):
        if path.is_symlink() or not path.is_file():
            raise ValueError(f'unsafe or missing source: {path}')
        result[path.relative_to(ROOT).as_posix()] = digest(path.read_bytes())
    return result


def family_shaders():
    """The shader of each family of looks, as build.gradle makes them from drawn_effect."""
    core = 'assets/vector_regnum/shaders/core/drawn_effect'
    made = {}
    for family in range(1, 10):
        for kind, find in (('fsh', 'const int FAMILY = %s;'), ('json', '"fragment": "vector_regnum:drawn_effect%s"')):
            text = (ROOT / 'src/main/resources' / f'{core}.{kind}').read_text()
            old, new = (find % '0', find % family) if kind == 'fsh' else (find % '', find % f'_{family}')
            if text.count(old) != 1:
                raise ValueError(f'the effect shader cannot be narrowed: {old}')
            made[f'{core}_{family}.{kind}'] = text.replace(old, new).encode()
    return made


def inspect_jar(path, version, sources=False):
    with zipfile.ZipFile(path) as jar:
        if jar.testzip() is not None:
            raise ValueError(f'corrupt archive: {path.name}')
        names = jar.namelist()
        if len(names) != len(set(names)) or any(n.startswith('/') or '..' in Path(n).parts for n in names):
            raise ValueError('unsafe or duplicate JAR entry')
        file_names = {name for name in names if not name.endswith('/')}
        if not sources:
            metadata = tomllib.loads(jar.read('META-INF/neoforge.mods.toml').decode())
            if metadata != tomllib.loads(expanded_loader_metadata().decode()):
                raise ValueError('packaged loader metadata differs from the current source')
            mod = next(m for m in metadata['mods'] if m['modId'] == 'vector_regnum')
            if mod['version'] != version:
                raise ValueError('binary version differs from gradle.properties')
            classes = tree_files(ROOT / 'build/classes/java/main')
            resources = tree_files(ROOT / 'build/resources/main')
            expected = {**classes, **resources,
                        'META-INF/MANIFEST.MF': STANDARD_MANIFEST,
                        'LICENSE_vector-regnum': ROOT / 'LICENSE'}
            if set(expected) != file_names:
                raise ValueError('binary archive contents differ from current build outputs')
            for name, source in expected.items():
                expected_bytes = source if isinstance(source, bytes) else source.read_bytes()
                if jar.read(name) != expected_bytes:
                    raise ValueError(f'stale packaged binary entry: {name}')
            source_resources = {**tree_files(ROOT / 'src/main/resources'), **family_shaders()}
            if set(resources) != set(source_resources):
                raise ValueError('processed resources differ from current source resources')
            for name, source in source_resources.items():
                expected_bytes = (expanded_loader_metadata() if name == 'META-INF/neoforge.mods.toml'
                                  else source if isinstance(source, bytes) else source.read_bytes())
                if resources[name].read_bytes() != expected_bytes:
                    raise ValueError(f'stale processed resource: {name}')
            if any(n.startswith(('net/minecraft/', 'foundry/veil/')) or n.endswith('.jar') for n in names):
                raise ValueError('release unexpectedly bundles a third-party runtime')
        else:
            sources = tree_files(ROOT / 'src/main/java')
            resources = tree_files(ROOT / 'src/main/resources')
            expected = {**sources, **resources, 'META-INF/MANIFEST.MF': STANDARD_MANIFEST}
            if set(expected) != file_names:
                raise ValueError('sources archive contents differ from current Java/resource sources')
            for name, source in expected.items():
                expected_bytes = source if isinstance(source, bytes) else source.read_bytes()
                if jar.read(name) != expected_bytes:
                    raise ValueError(f'stale packaged source entry: {name}')


def check(directory):
    manifest = json.loads((directory / 'release-manifest.json').read_text())
    if not isinstance(manifest, dict):
        raise ValueError('release manifest must be an object')
    props = properties()
    version = manifest.get('version')
    if type(version) is not str or version != props['mod_version']:
        raise ValueError('release manifest version does not match gradle.properties')
    sources = source_manifest()
    metadata = manifest_metadata(version, sources)
    if set(manifest) != set(metadata) | {'files'}:
        raise ValueError('release manifest metadata fields differ from the package contract')
    if any(type(manifest[name]) is not type(value) or manifest[name] != value
           for name, value in metadata.items()):
        raise ValueError('release manifest metadata does not match the current source/configuration')
    files = manifest.get('files')
    artifacts = release_artifacts(version)
    if type(files) is not dict or set(files) != set(artifacts):
        raise ValueError('release manifest artifact list differs from the package contract')
    reject_unexpected_release_entries(directory, version)
    checksums = (directory / 'SHA256SUMS').read_text().splitlines()
    expected = set(files) | {'release-manifest.json'}
    seen = set()
    for line in checksums:
        try:
            sha, name = line.split('  ', 1)
        except ValueError as error:
            raise ValueError('malformed checksum entry') from error
        if not re.fullmatch(r'[0-9a-f]{64}', sha) or name not in expected or name in seen:
            raise ValueError('unexpected checksum entry')
        seen.add(name)
        if digest((directory / name).read_bytes()) != sha:
            raise ValueError(f'checksum mismatch: {name}')
    if seen != expected:
        raise ValueError('incomplete checksums')
    for name, sha in files.items():
        if digest((directory / name).read_bytes()) != sha:
            raise ValueError(f'manifest mismatch: {name}')
    inspect_jar(directory / f'vector-regnum-{version}.jar', version)
    inspect_jar(directory / f'vector-regnum-{version}-sources.jar', version, sources=True)
    with zipfile.ZipFile(directory / f'vector-regnum-{version}-docs.zip') as archive:
        names = archive.namelist()
        if (len(names) != len(set(names))
                or any(n.startswith('/') or '..' in Path(n).parts for n in names)
                or set(names) != set(DOCS)):
            raise ValueError('documentation bundle contents differ')
        for name in DOCS:
            if archive.read(name) != (ROOT / name).read_bytes():
                raise ValueError(f'stale release documentation: {name}')
    with zipfile.ZipFile(directory / f'vector-regnum-{version}-source.zip') as archive:
        names = archive.namelist()
        if (len(names) != len(set(names))
                or any(n.startswith('/') or '..' in Path(n).parts for n in names)
                or set(names) != set(sources)):
            raise ValueError('source bundle contents differ')
        for name, sha in sources.items():
            if digest(archive.read(name)) != sha:
                raise ValueError(f'source bundle mismatch: {name}')
    print(f'RELEASE_CHECK_OK version={version} artifacts={len(files)} '
          f'source_sha256={metadata["source_sha256"]}')


def package():
    props = properties()
    version = props['mod_version']
    if not re.fullmatch(r'[0-9]+\.[0-9]+\.[0-9]+(?:-[a-z0-9.]+)?', version):
        raise ValueError('unsafe release version')
    directory = ROOT / 'build/releases' / version
    reject_unexpected_release_entries(directory, version)
    binary_name, sources_name, doc_name, source_name = release_artifacts(version)
    for name, sources in ((binary_name, False), (sources_name, True)):
        source = ROOT / 'build/libs' / name
        inspect_jar(source, version, sources=sources)
    directory.mkdir(parents=True, exist_ok=True)
    for name in (binary_name, sources_name):
        source = ROOT / 'build/libs' / name
        (directory / name).write_bytes(source.read_bytes())
    # A fixed ZIP timestamp makes unchanged documentation packages byte-identical.
    with zipfile.ZipFile(directory / doc_name, 'w', zipfile.ZIP_DEFLATED) as archive:
        for name in sorted(DOCS):
            info = zipfile.ZipInfo(name, (1980, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            archive.writestr(info, (ROOT / name).read_bytes())
    names = [binary_name, sources_name, doc_name, source_name]
    sources = source_manifest()
    with zipfile.ZipFile(directory / source_name, 'w', zipfile.ZIP_DEFLATED) as archive:
        for name in sorted(sources):
            info = zipfile.ZipInfo(name, (1980, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = (0o755 if (ROOT / name).stat().st_mode & 0o111 else 0o644) << 16
            archive.writestr(info, (ROOT / name).read_bytes())
    manifest = manifest_metadata(version, sources)
    manifest['files'] = {name: digest((directory / name).read_bytes()) for name in names}
    (directory / 'release-manifest.json').write_text(json.dumps(manifest, indent=2, sort_keys=True) + '\n')
    names.append('release-manifest.json')
    (directory / 'SHA256SUMS').write_text(''.join(
        f'{digest((directory / name).read_bytes())}  {name}\n' for name in sorted(names)))
    check(directory)
    print(f'RELEASE_PACKAGE_READY directory={directory}')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true', help='verify the existing package against source')
    args = parser.parse_args()
    require_test_host()
    if args.check:
        check(ROOT / 'build/releases' / properties()['mod_version'])
    else:
        package()
