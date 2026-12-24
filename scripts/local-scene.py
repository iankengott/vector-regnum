#!/usr/bin/env python3
"""Play one scripted scene in a hidden client or two and a server and keep pictures of it.

Only scripts/local-test.sh starts this, inside its memory-limited job and disposable copy on NixOS.
Each client draws on its own private Xvfb display with a software renderer and no sound output, so nothing
appears or can be heard on the desktop and no input can reach another window.

A scene is a directory with steps.txt and, optionally, functions/*.mcfunction (namespace "scene").
Steps, one a line:
  size <w> <h>         only as the first step; 1280 720 without it
  players 2            only at the top, after size: a second client, Mate, joins after Dev
  mate <step>          send that step to Mate's screen instead (chat reads Mate's log)
  run <command>        type a chat command
  now <command>        the same, without the wait of 0.4 s after it
  server <command>     give it to the server's console, and fail unless the server answers. Nothing is typed, so nothing
                       can get lost between two windows. Use @a[name=Dev] where the caster is meant
  key <name>           press a key (a letter, Escape, Return, F1, F3, F5)
  hold <name> <s>      hold a key
  down | up <name>     press a key and keep it, or let it go
  use | attack         click at the crosshair
  look <dx> <dy>       turn by pixels
  point <x> <y>        move the pointer in an open screen
  wait <s>
  shot <name>          save <name>.png
  chat <text>          fail unless this text reached the client log since the last chat step
"""
import ctypes, glob, hashlib, json, os, re, shutil, socket, struct, subprocess, sys, time, uuid
from pathlib import Path

PORT = 25575
copy, scene = Path.cwd(), Path(sys.argv[1]).resolve()
if socket.gethostname() != 'nixos' or not (copy / '.vector-regnum-local-test').is_file() \
        or not Path('/proc/self/cgroup').read_text().strip().endswith('/vector-regnum-local-test.service'):
    raise SystemExit('Start this with: scripts/local-test.sh scene <directory>')
steps = [l.strip() for l in (scene / 'steps.txt').read_text().splitlines() if l.strip() and not l.startswith('#')]
WIDTH, HEIGHT = map(int, steps.pop(0).split()[1:]) if steps[0].startswith('size ') else (1280, 720)
TWO = [s.split() for s in steps[:1]] == [['players', '2']]
if TWO:
    steps.pop(0)
if any(s.split()[0] == 'players' or (s.split()[0] == 'mate' and not TWO) for s in steps):
    raise SystemExit('"players 2" goes at the top, and "mate" steps need it')
work = copy / 'run/scene'
shutil.rmtree(work, ignore_errors=True)
server_dir, client_dir, out, frame, mate_dir, mate_frame = (work / n for n in ('server', 'client', 'shots', 'frame', 'client2', 'frame2'))
client_dirs = [client_dir, mate_dir] if TWO else [client_dir]
for d in (server_dir, out, frame, *client_dirs, *([mate_frame] if TWO else [])):
    d.mkdir(parents=True)
for name in ('eula.txt', 'server.properties'):
    shutil.copy(copy / 'dev/hermes' / name, server_dir)
subprocess.run(['bash', 'scripts/check-dev-server-config.sh', str(server_dir), str(PORT)], check=True)
# Offline UUID as Java's UUID.nameUUIDFromBytes("OfflinePlayer:<name>"). The development client's name is Dev.
(server_dir / 'ops.json').write_text(json.dumps([
    {'uuid': str(uuid.UUID(bytes=hashlib.md5(f'OfflinePlayer:{name}'.encode()).digest(), version=3)),
     'name': name, 'level': 4, 'bypassesPlayerLimit': False} for name in (['Dev', 'Mate'] if TWO else ['Dev'])]))
pack = server_dir / 'vector-regnum-test/datapacks/scene'
(pack / 'data/scene').mkdir(parents=True)
(pack / 'pack.mcmeta').write_text('{"pack":{"pack_format":48,"description":"disposable scene"}}')
if (scene / 'functions').is_dir():
    shutil.copytree(scene / 'functions', pack / 'data/scene/function')
options = '\n'.join([
    'version:3955', 'fullscreen:false', 'guiScale:2', 'pauseOnLostFocus:false',
    'narrator:0', 'tutorialStep:none', 'joinedFirstServer:true', 'onboardAccessibility:false', 'skipMultiplayerWarning:true',
    'renderDistance:6', 'simulationDistance:5', 'maxFps:30', 'graphicsMode:1', 'soundCategory_master:0.0', 'rawMouseInput:false',
    'bobView:false']) + '\n'
for d in client_dirs:
    (d / 'options.txt').write_text(options)
    (d / 'config').mkdir()
    (d / 'config/fml.toml').write_text(f'earlyWindowWidth = {WIDTH}\nearlyWindowHeight = {HEIGHT}\n')

# Other client mods and resource packs to film with: a directory with mods/, resourcepacks/ and options.txt, only read.
if os.environ.get('VR_SCENE_EXTRAS'):
    extras = Path(os.environ['VR_SCENE_EXTRAS']).resolve(strict=True)
    packs = sorted(p.name for p in (extras / 'resourcepacks').glob('*.zip'))
    for d in client_dirs:
        for kind, pattern in (('mods', '*.jar'), ('resourcepacks', '*.zip')):
            (d / kind).mkdir(exist_ok=True)
            for found in (extras / kind).glob(pattern):
                shutil.copy(found, d / kind)
        files = [f'file/{name}' for name in packs]
        with open(d / 'options.txt', 'a') as f:
            f.write(f'resourcePacks:{json.dumps(["vanilla", "mod_resources", *files])}\nincompatibleResourcePacks:{json.dumps(files)}\n')
            if (extras / 'options.txt').is_file():
                f.write((extras / 'options.txt').read_text())

started = []
def start(name, command, env, stdin=subprocess.DEVNULL):
    log = open(work / f'{name}.log', 'w')
    p = subprocess.Popen(command, stdout=log, stderr=subprocess.STDOUT, stdin=stdin, env=env)
    started.append(p)
    return p

def until(what, seconds, test, *alive):
    end = time.time() + seconds
    while time.time() < end:
        if (found := test()):
            return found
        for p in alive:
            if p.poll() is not None:
                raise SystemExit(f'{p.args[0]} ended while waiting for {what}')
        time.sleep(.5 if seconds > 10 else .02)
    raise SystemExit(f'timed out waiting for {what}')

env = {k: v for k, v in os.environ.items() if k not in ('DISPLAY', 'WAYLAND_DISPLAY', 'XAUTHORITY', 'PULSE_SERVER')}
env.update(JAVA_TOOL_OPTIONS='-Xmx2500m', VECTOR_REGNUM_VISUAL_CHECK='0')
gradle = ['./gradlew', '--no-daemon', '-Dorg.gradle.jvmargs=-Xmx700m', '-Pvector_regnum_enable_veil=' + ('false' if os.environ.get('VR_SCENE_VEIL') == '0' else 'true')]

def library(name):
    for root in ('/run/current-system', '/etc/profiles/per-user/iank'):
        paths = subprocess.run(['nix-store', '-qR', root], capture_output=True, text=True).stdout.split()
        for path in paths:
            for found in glob.glob(f'{path}/lib/{name}'):
                return ctypes.CDLL(found, mode=ctypes.RTLD_GLOBAL)
    raise SystemExit(f'{name} is not part of this system')

def screen(frame):
    """Start a private Xvfb display that keeps its picture in frame."""
    read, write = os.pipe()
    started.append(subprocess.Popen(
        ['Xvfb', '-displayfd', str(write), '-screen', '0', f'{WIDTH}x{HEIGHT}x24', '-nolisten', 'tcp', '-fbdir', str(frame)],
        pass_fds=[write], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, env=env))
    os.close(write)
    number = os.read(read, 16).decode().strip()
    os.close(read)
    if not number:
        raise SystemExit('Xvfb did not start')
    return f':{number}'

def controls(x11, xtst, display_name, frame, log):
    """The window focus and the step player for the client on one display."""
    display = ctypes.c_void_p(x11.XOpenDisplay(display_name.encode()))
    if not display.value:
        raise SystemExit('cannot reach the private display')
    seen = 0

    def focus():
        root, parent, kids, count = ctypes.c_ulong(), ctypes.c_ulong(), ctypes.POINTER(ctypes.c_ulong)(), ctypes.c_uint()
        x11.XQueryTree(display, ctypes.c_ulong(x11.XDefaultRootWindow(display)), ctypes.byref(root), ctypes.byref(parent),
                       ctypes.byref(kids), ctypes.byref(count))
        best, size = None, 0
        for i in range(count.value):
            r, x, y, w, h, b, d = ctypes.c_ulong(), ctypes.c_int(), ctypes.c_int(), ctypes.c_uint(), ctypes.c_uint(), ctypes.c_uint(), ctypes.c_uint()
            x11.XGetGeometry(display, ctypes.c_ulong(kids[i]), *map(ctypes.byref, (r, x, y, w, h, b, d)))
            if w.value * h.value > size:
                best, size = kids[i], w.value * h.value
        if best is None:
            raise SystemExit('no Minecraft window')
        x11.XSetInputFocus(display, ctypes.c_ulong(best), 1, 0)
        x11.XSync(display, 0)

    def press(code, down):
        xtst.XTestFakeKeyEvent(display, code, down, 0)
        x11.XFlush(display)

    def key(sym, seconds=.05):
        code = x11.XKeysymToKeycode(display, sym)
        if not code:
            raise SystemExit(f'no key for {sym:#x}')
        shift = x11.XkbKeycodeToKeysym(display, code, 0, 0) != sym
        shift_code = x11.XKeysymToKeycode(display, x11.XStringToKeysym(b'Shift_L'))
        if shift:
            press(shift_code, 1)
        press(code, 1)
        time.sleep(seconds)
        press(code, 0)
        if shift:
            press(shift_code, 0)
        time.sleep(.02)

    def named(name):
        return x11.XStringToKeysym(name.encode())

    def button(number):
        xtst.XTestFakeButtonEvent(display, number, 1, 0); x11.XFlush(display); time.sleep(.1)
        xtst.XTestFakeButtonEvent(display, number, 0, 0); x11.XFlush(display)

    def shot(name):
        raw = (frame / 'Xvfb_screen0').read_bytes()
        head = struct.unpack('>25I', raw[:100])
        offset, w, h, line, colours = head[0], head[4], head[5], head[12], head[19]
        start_at = offset + colours * 12
        subprocess.run(['ffmpeg', '-v', 'error', '-y', '-f', 'rawvideo', '-pix_fmt', 'bgr0', '-s', f'{line // 4}x{h}', '-i', '-',
                        '-frames:v', '1', '-pix_fmt', 'rgb24', str(out / f'{name}.png')], input=raw[start_at:start_at + line * h], check=True)
        print(f'SCENE shot {name}', flush=True)

    def play(verb, rest):
        nonlocal seen
        if verb in ('run', 'now'):
            key(named('t')); time.sleep(.4)
            for c in rest:
                key(ord(c), .012)
            time.sleep(.1); key(named('Return')); time.sleep(.4 if verb == 'run' else .05)
        elif verb == 'key': key(named(rest))
        elif verb == 'hold': name, s = rest.split(); key(named(name), min(10, float(s)))
        elif verb in ('down', 'up'): press(x11.XKeysymToKeycode(display, named(rest)), verb == 'down')
        elif verb == 'use': button(3)
        elif verb == 'attack': button(1)
        elif verb == 'look':
            dx, dy = map(int, rest.split())
            xtst.XTestFakeRelativeMotionEvent(display, dx, dy, 0); x11.XFlush(display)
        elif verb == 'point':
            x, y = map(int, rest.split())
            xtst.XTestFakeMotionEvent(display, -1, x, y, 0); x11.XFlush(display); time.sleep(.3)
        elif verb == 'wait': time.sleep(min(60, float(rest)))
        elif verb == 'shot': shot(rest)
        elif verb == 'chat':
            text = log.read_text(errors='replace')
            new, seen = text[seen:], len(text)
            if rest not in new:
                raise SystemExit(f'the client never showed: {rest}')
        else: raise SystemExit(f'unknown step: {verb} {rest}')
    return focus, play

def main():
    # Gradle does not pass the console on by itself.
    console = work / 'console.init.gradle'
    console.write_text("allprojects { tasks.matching { it.name == 'runServer' }.configureEach { standardInput = System.in } }\n")
    server = start('server', [*gradle, '--init-script', str(console), '-Pvector_regnum_server_game_dir=run/scene/server', 'runServer'], env, subprocess.PIPE)
    x11, xtst = library('libX11.so.6'), library('libXtst.so.6')
    x11.XOpenDisplay.restype = ctypes.c_void_p
    x11.XStringToKeysym.restype = ctypes.c_ulong
    x11.XKeysymToKeycode.argtypes = [ctypes.c_void_p, ctypes.c_ulong]
    x11.XkbKeycodeToKeysym.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_int, ctypes.c_int]
    x11.XkbKeycodeToKeysym.restype = ctypes.c_ulong
    x11.XDefaultRootWindow.restype = ctypes.c_ulong

    def listening():
        rows = subprocess.run(['ss', '-H', '-ltn', f'sport = :{PORT}'], capture_output=True, text=True).stdout
        if not rows.strip():
            return False
        subprocess.run(['bash', 'scripts/check-dev-listener.sh', str(PORT)], input=rows, text=True, check=True, stdout=subprocess.DEVNULL)
        return True
    until('the server', 150, listening, server)
    print('SCENE server ready on loopback', flush=True)
    slog = server_dir / 'logs/latest.log'

    def tell(command):
        before = slog.stat().st_size
        server.stdin.write(f'{command}\n'.encode()); server.stdin.flush()
        until(f'the server to answer {command}', 10, lambda: slog.stat().st_size != before, server)
    if any(step.startswith('server ') for step in steps):
        time.sleep(1)
        tell('time query day')

    def join(name, folder, frames, *task):
        display_name, log = screen(frames), folder / 'logs/latest.log'
        client = start(folder.name, ['steam-run', *gradle, f'-Pvector_regnum_client_game_dir=run/scene/{folder.name}', *task], env | {
            'DISPLAY': display_name, 'LIBGL_ALWAYS_SOFTWARE': '1', '__GLX_VENDOR_LIBRARY_NAME': 'mesa', 'ALSOFT_DRIVERS': 'null',
            'XDG_SESSION_TYPE': 'x11'})
        until(f'{name} to join', 240, lambda: slog.exists() and f'{name} joined the game' in slog.read_text(errors='replace'),
              *games, client)
        games.append(client)
        time.sleep(8)
        print(f'SCENE player joined: {name}', flush=True)
        return (log, *controls(x11, xtst, display_name, frames, log))

    games = [server]  # the processes that must stay up
    players = {'': join('Dev', client_dir, frame, 'runClient')}
    # Only now, so that the second Gradle build configures while the others are already running their games.
    if TWO:
        players['mate'] = join('Mate', mate_dir, mate_frame, '-Pvector_regnum_client_name=Mate', 'runClientMate')
    for _, focus, _ in players.values():
        focus()
    for step in steps:
        verb, _, rest = step.partition(' ')
        who = ''
        if verb == 'mate':
            who, (verb, _, rest) = verb, rest.partition(' ')
        if any(p.poll() is not None for p in games):
            raise SystemExit('the server or a client ended early')
        if verb == 'server':
            tell(rest)
            continue
        _, _, play = players[who]
        play(verb, rest)
    logs = [slog]
    for who, (log, _, _) in players.items():
        logs.append(log)
        for line in log.read_text(errors='replace').splitlines():
            if '[CHAT]' in line:
                print(f'{who}: ' * bool(who) + line.split('[CHAT]')[1].strip()[:200])
    problems = [l for log in logs for l in log.read_text(errors='replace').splitlines()
                if re.search(r'(?i)unknown (or incomplete )?command|failed to load function|Exception ticking|Incorrect argument', l)]
    print('\n'.join(problems[:10]))
    print(f'SCENE_{"PROBLEM" if problems else "OK"} shots={out}', flush=True)
    return 1 if problems else 0

try:
    code = main()
finally:
    for p in reversed(started):
        p.terminate()
    for p in started:
        try: p.wait(20)
        except subprocess.TimeoutExpired: p.kill()
sys.exit(code)
