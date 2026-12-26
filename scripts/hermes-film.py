#!/usr/bin/env python3
"""Rehearses a reel on Hermes, which has no graphics card for the real pictures: small, slow, without shaders.

    scripts/hermes-sync.sh
    VR_HERMES_MEMORY_GB=12 VR_HERMES_HEADROOM_GB=4 VR_HERMES_SECONDS=1500 \\
        scripts/hermes-test.sh run python3 scripts/hermes-film.py CANDIDATE.jar dev/films/<reel> [shots]

    ... scripts/hermes-film.py CANDIDATE.jar --company <actors>     only their games, for scripts/film-company.sh

The commands, spells, places and times are those of the film on NixOS (local-packaged.py film). Everything is in run/film.
The launcher files, Veil and Sodium of run/pack-client-trial are only read. The screens are Xvfb's, so nobody sees them.
"""
import hashlib, os, re, shutil, socket, subprocess, sys, time, uuid
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
if socket.gethostname() != 'ian-kengott-GF63-Thin-11SC' or not Path('/proc/self/cgroup').read_text().strip().endswith('/vector-regnum-tests.service'):
    sys.exit('Start this with scripts/hermes-test.sh run')
if len(sys.argv) < 3 or not Path(sys.argv[1]).is_file():
    sys.exit(__doc__)
sys.path.insert(0, str(REPO / 'scripts/lib'))
import film
from hidden_screen import Libraries, Screen

T, PACK, NEO, FPS = REPO / 'run/film', REPO / 'run/pack-client-trial', '21.1.248', 10
SERVER, CLIENT, SHOTS, STAGED, PRISM = T / 'server', T / 'client', T / 'shots', PACK, None
EYE, ACTOR_HEAP, CLIENT_JAVA = (960, 540), '1100m', [str(PACK / 'jre/bin/java')]
VANILLA = next(PACK.glob('launcher/libraries/net/minecraft/client/1.21.1-*/client-*-extra.jar'))
EYE_CHAT = '0'  # a rehearsal shows what the game answers
LEAN = ('-Xms512m', '-XX:+UseSerialGC', '-XX:+UseStringDeduplication', '-XX:SoftRefLRUPolicyMSPerMB=50')
QUIET = {'version': '3955', 'fullscreen': 'false', 'guiScale': '2', 'pauseOnLostFocus': 'false', 'soundCategory_master': '0.0', 'tutorialStep': 'none', 'narrator': '0',
         'joinedFirstServer': 'true', 'skipMultiplayerWarning': 'true', 'onboardAccessibility': 'false', 'enableVsync': 'false', 'rawMouseInput': 'false'}
for folder in (T, SHOTS, T / 'home'):
    folder.mkdir(parents=True, exist_ok=True)
started = []
env = {k: v for k, v in os.environ.items() if k not in ('DISPLAY', 'WAYLAND_DISPLAY', 'XAUTHORITY', 'PULSE_SERVER', 'JAVA_TOOL_OPTIONS')}
env.update(HOME=str(T / 'home'), VECTOR_REGNUM_VISUAL_CHECK='0')


def options(path, extra):
    old = dict(l.split(':', 1) for l in path.read_text().splitlines() if ':' in l) if path.is_file() else {}
    path.write_text(''.join(f'{k}:{v}\n' for k, v in (old | extra).items()))


def window_size(folder, width, height):
    config = folder / 'config/fml.toml'
    config.parent.mkdir(parents=True, exist_ok=True)
    config.write_text(f'earlyWindowWidth = {width}\nearlyWindowHeight = {height}\nearlyWindowControl = false\n')


def client_args(name, folder, size, file):
    text = (PACK / 'launcher/client.args').read_text()
    offline = uuid.UUID(bytes=hashlib.md5(f'OfflinePlayer:{name}'.encode()).digest(), version=3).hex
    natives = T / f'natives-{name}'
    natives.mkdir(exist_ok=True)
    text = text.replace(str(PACK / 'launcher/natives'), str(natives))
    for key, value in (('username', name), ('gameDir', folder), ('uuid', offline)):
        text, count = re.subn(rf'("--{key}"\n)"[^"]*"', rf'\g<1>"{value}"', text)
        assert count == 1, key
    file.write_text(text + f'\n"--width"\n"{size[0]}"\n"--height"\n"{size[1]}"\n')


def install(jar):
    for side in (SERVER, CLIENT):
        (side / 'mods').mkdir(parents=True, exist_ok=True)
        shutil.copy(jar, side / 'mods/vector-regnum.jar')


def properties(level, **more):
    (SERVER / 'eula.txt').write_text('eula=true\n')
    base = {'server-ip': '127.0.0.1', 'server-port': 25575, 'online-mode': 'false', 'level-name': level, 'max-tick-time': -1, 'spawn-protection': 0,
            'enable-rcon': 'false', 'enable-query': 'false', 'sync-chunk-writes': 'false'}
    (SERVER / 'server.properties').write_text(''.join(f'{k}={v}\n' for k, v in (base | {k.replace('_', '-'): v for k, v in more.items()} | {'view-distance': 8}).items()))


def eye_look(client):
    for pattern in ('veil-neoforge-*.jar', 'sodium-neoforge-*.jar'):
        shutil.copy(next((PACK / 'client/mods').glob(pattern)), client / 'mods')
    return {'renderDistance': '7', 'maxFps': '30', 'graphicsMode': '0'}


def company(jar, names):
    """Only the games of these actors. The film itself runs on NixOS and its server's port comes here through ssh."""
    def open_door():
        with socket.socket() as s:
            return s.connect_ex(('127.0.0.1', 25575)) == 0
    libraries = Libraries()
    print('COMPANY waits', flush=True)
    while not open_door():
        time.sleep(1)
    for name in names:
        folder = T / f'actor-{name}'
        (folder / 'mods').mkdir(parents=True, exist_ok=True)
        shutil.copy(jar, folder / 'mods/vector-regnum.jar')
        options(folder / 'options.txt', QUIET | {'renderDistance': '4', 'maxFps': '30', 'graphicsMode': '0', 'particles': '2', 'mipmapLevels': '0', 'bobView': 'false'})
        window_size(folder, 640, 360)
        client_args(name, folder, (640, 360), T / f'{name}.args')
        screen = Screen(libraries, 640, 360, T / f'screen-{name}', env, started, False)
        started.append(subprocess.Popen([*CLIENT_JAVA, *LEAN, '-Xms256m', f'-Xmx{ACTOR_HEAP}', f'@{T}/{name}.args'], cwd=folder, env=env | screen.env | {'MALLOC_ARENA_MAX': '2'},
                                        stdin=subprocess.DEVNULL, stdout=open(T / f'{name}.out', 'w'), stderr=subprocess.STDOUT))
        print(f'COMPANY {name} started', flush=True)
        time.sleep(12)
    while open_door():
        time.sleep(2)


code = 1
try:
    if sys.argv[2] == '--company':
        company(Path(sys.argv[1]).resolve(), sys.argv[3:])
    else:
        film.play(Path(sys.argv[1]).resolve(), Path(sys.argv[2]).resolve(), sys.argv[3:], globals())
    code = 0
finally:
    for p in reversed(started):
        p.terminate()
    for p in started:
        try:
            p.wait(20)
        except subprocess.TimeoutExpired:
            p.kill()
print(f'HERMES_FILM_OK pictures={SHOTS}')
sys.exit(code)
