#!/usr/bin/env python3
"""Play one scripted scene in one to four hidden clients and a server and keep pictures of it.

Only scripts/local-test.sh starts this, inside its memory-limited job and disposable copy on NixOS.
Each client draws on its own private display without sound output, so nothing appears or can be heard on the desktop
and no input can reach another window. It draws in software, or on the graphics card with VR_SCENE_GPU=1.

A scene is a directory with steps.txt and, optionally, functions/*.mcfunction (namespace "scene").
Steps, one a line:
  size <w> <h>         only as the first step; 1280 720 without it
  players <n>          only at the top, after size: 2 to 4 clients. Mate, Kin and Sage join after Dev, in that order
  option <key>:<value> only at the top, after players: a line for options.txt, such as option lang:es_es
  mate <step>          send that step to Mate's screen instead (chat reads Mate's log). The same for kin and sage
  answer <text>        fail unless the server's answer to the last "server" step holds this text
  keep <command>       give it to the server and remember the answer
  same <command>       give it again and fail unless the answer is the remembered one
  leave <who>          end that client at once, as a crash or a lost connection would
  rejoin <who>         start it again and wait until it has joined
  run <command>        type a chat command
  now <command>        the same, without the wait of 0.4 s after it
  server <command>     give it to the server's console, and fail unless the server answers. Nothing is typed, so nothing
                       can get lost between two windows. Use @a[name=Dev] where the caster is meant
  type <text>          type into the open screen
  key <name>           press a key (a letter, Escape, Return, F1, F3, F5)
  hold <name> <s>      hold a key
  down | up <name>     press a key and keep it, or let it go
  use | attack         click at the crosshair
  look <dx> <dy>       turn by pixels
  point <x> <y>        move the pointer in an open screen
  wait <s>
  held <label>         collect all garbage in the client and print the memory it still holds
  shot <name>          save <name>.png
  chat <text>          fail unless this text reached the client log since the last chat step
"""
import glob, hashlib, json, os, re, shutil, signal, socket, subprocess, sys, time, uuid
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent / 'lib'))
from hidden_screen import Libraries, Screen

PORT = 25575
copy, scene = Path.cwd(), Path(sys.argv[1]).resolve()
if socket.gethostname() != 'nixos' or not (copy / '.vector-regnum-local-test').is_file() \
        or not Path('/proc/self/cgroup').read_text().strip().endswith('/vector-regnum-local-test.service'):
    raise SystemExit('Start this with: scripts/local-test.sh scene <directory>')
steps = [l.strip() for l in (scene / 'steps.txt').read_text().splitlines() if l.strip() and not l.startswith('#')]
WIDTH, HEIGHT = map(int, steps.pop(0).split()[1:]) if steps[0].startswith('size ') else (1280, 720)
count = int(steps.pop(0).split()[1]) if steps[0].startswith('players ') else 1
if not 1 <= count <= 4:
    raise SystemExit('1 to 4 players')
chosen = []
while steps[0].startswith('option '):
    chosen.append(steps.pop(0).split(maxsplit=1)[1])
GPU = os.environ.get('VR_SCENE_GPU') == '1'
NAMES = ['Dev', 'Mate', 'Kin', 'Sage'][:count]
OTHERS = [n.lower() for n in NAMES[1:]]
for s in steps:
    words = s.split()
    if words[0] in ('players', 'option') or (words[0] in ('mate', 'kin', 'sage') and words[0] not in OTHERS) \
            or (words[0] in ('leave', 'rejoin') and words[1:] not in [[o] for o in OTHERS]):
        raise SystemExit(f'"players <n>" and "option" go at the top, and this step needs a player who is not there: {s}')
work = copy / 'run/scene'
shutil.rmtree(work, ignore_errors=True)
server_dir, out = work / 'server', work / 'shots'
client_dirs, frames = ([work / f'{kind}{n + 1 if n else ""}' for n in range(count)] for kind in ('client', 'frame'))
for d in (server_dir, out, *client_dirs, *frames):
    d.mkdir(parents=True)
for name in ('eula.txt', 'server.properties'):
    shutil.copy(copy / 'dev/hermes' / name, server_dir)
subprocess.run(['bash', 'scripts/check-dev-server-config.sh', str(server_dir), str(PORT)], check=True)
# Offline UUID as Java's UUID.nameUUIDFromBytes("OfflinePlayer:<name>"). The development client's name is Dev.
(server_dir / 'ops.json').write_text(json.dumps([
    {'uuid': str(uuid.UUID(bytes=hashlib.md5(f'OfflinePlayer:{name}'.encode()).digest(), version=3)),
     'name': name, 'level': 4, 'bypassesPlayerLimit': False} for name in NAMES]))
pack = server_dir / 'vector-regnum-test/datapacks/scene'
(pack / 'data/scene').mkdir(parents=True)
(pack / 'pack.mcmeta').write_text('{"pack":{"pack_format":48,"description":"disposable scene"}}')
if (scene / 'functions').is_dir():
    shutil.copytree(scene / 'functions', pack / 'data/scene/function')
options = '\n'.join([
    'version:3955', 'fullscreen:false', 'guiScale:2', 'pauseOnLostFocus:false',
    'narrator:0', 'tutorialStep:none', 'joinedFirstServer:true', 'onboardAccessibility:false', 'skipMultiplayerWarning:true',
    'renderDistance:6', 'simulationDistance:5', 'maxFps:30', 'graphicsMode:1', 'soundCategory_master:0.0', 'rawMouseInput:false',
    'bobView:false', *chosen]) + '\n'
# The game refuses a file that names an option twice. The scene's own choice counts.
options = ''.join(f'{k}:{v}\n' for k, v in dict(l.split(':', 1) for l in options.splitlines()).items())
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
env.update(JAVA_TOOL_OPTIONS='-Xmx2500m' if count < 3 else '-Xmx1500m', VECTOR_REGNUM_VISUAL_CHECK='0')
gradle = ['./gradlew', '--no-daemon', '-Dorg.gradle.jvmargs=-Xmx700m', '-Pvector_regnum_enable_veil=' + ('false' if os.environ.get('VR_SCENE_VEIL') == '0' else 'true')]

def games_in(folder):
    for link in glob.glob('/proc/[0-9]*/cwd'):
        try:
            if os.readlink(link) == str(folder):
                yield int(link.split('/')[2])
        except (FileNotFoundError, PermissionError, ProcessLookupError):
            pass

def held(label, folder):
    """Collect all garbage in the client, then print what it still holds."""
    for pid in games_in(folder):
        if Path(f'/proc/{pid}/comm').read_text().strip() == 'java':
            subprocess.run(['jcmd', str(pid), 'GC.run'], check=True, stdout=subprocess.DEVNULL)
            time.sleep(2)
            info = subprocess.run(['jcmd', str(pid), 'GC.heap_info'], check=True, capture_output=True, text=True).stdout
            print(f'SCENE held {label} {" ".join(info.split())[:300]}', flush=True)
            return
    raise SystemExit('no client to measure')

def end_game(folder, launcher):
    """Kill the game that runs in folder, then wait for the Gradle that started it."""
    for pid in games_in(folder):
        try:
            os.kill(pid, signal.SIGKILL)
        except ProcessLookupError:
            pass
    launcher.wait(40)

def controls(screen, log):
    """The step player for the client on one screen."""
    seen = 0
    key, named = screen.key, screen.named

    def play(verb, rest):
        nonlocal seen
        if verb in ('run', 'now'):
            key(named('t')); time.sleep(.4)
            for c in rest:
                key(ord(c), .012)
            time.sleep(.1); key(named('Return')); time.sleep(.4 if verb == 'run' else .05)
        elif verb == 'type':
            for c in rest:
                key(ord(c), .03)
        elif verb == 'key': key(named(rest))
        elif verb == 'hold': name, s = rest.split(); key(named(name), min(10, float(s)))
        elif verb in ('down', 'up'): screen.hold(rest, verb == 'down')
        elif verb == 'use': screen.button(3)
        elif verb == 'attack': screen.button(1)
        elif verb == 'look': screen.turn(*map(int, rest.split()))
        elif verb == 'point': screen.point(*map(int, rest.split())); time.sleep(.3)
        elif verb == 'wait': time.sleep(min(600, float(rest)))
        elif verb == 'held': held(rest, log.parent.parent)
        elif verb == 'shot':
            screen.shot(out / f'{rest}.png')
            print(f'SCENE shot {rest}', flush=True)
        elif verb == 'chat':
            text = log.read_text(errors='replace')
            new, seen = text[seen:], len(text)
            if rest not in new:
                raise SystemExit(f'the client never showed: {rest}')
        else: raise SystemExit(f'unknown step: {verb} {rest}')
    return play

def main():
    # Gradle does not pass the console on by itself.
    console = work / 'console.init.gradle'
    console.write_text("allprojects { tasks.matching { it.name == 'runServer' }.configureEach { standardInput = System.in } }\n")
    server = start('server', [*gradle, '--init-script', str(console), '-Pvector_regnum_server_game_dir=run/scene/server', 'runServer'], env, subprocess.PIPE)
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
        time.sleep(.15)
        with open(slog, 'rb') as f:
            f.seek(before)
            text = f.read().decode(errors='replace')
        # Only the console's own replies: other lines of the log can come in between.
        entries = re.split(r'^(?=\[)', text, flags=re.M)
        return '\n'.join(e.split(']: ', 1)[-1].strip() for e in entries if 'MinecraftServer' in e.split(']: ', 1)[0])
    if any(step.startswith('server ') for step in steps):
        time.sleep(1)
        tell('time query day')

    def join(n):
        name, folder, frames_dir, log = NAMES[n], client_dirs[n], frames[n], client_dirs[n] / 'logs/latest.log'
        if n not in displays:
            displays[n] = Screen(libraries, WIDTH, HEIGHT, frames_dir, env, started, GPU)
        screen = displays[n]
        task = ['runClient'] if n == 0 else [f'-Pvector_regnum_client_name={name}', 'runClientMate']
        joined = f'{name} joined the game'
        before = slog.read_text(errors='replace').count(joined)
        client = start(folder.name, ['steam-run', *gradle, f'-Pvector_regnum_client_game_dir=run/scene/{folder.name}', *task], env | screen.env)
        until(f'{name} to join', 240, lambda: slog.read_text(errors='replace').count(joined) > before,
              *games.values(), client)
        games[name.lower()] = client
        time.sleep(8)
        print(f'SCENE player joined: {name}', flush=True)
        return log, screen.focus, controls(screen, log)

    libraries = Libraries()
    displays, games = {}, {'server': server}  # games: the processes that must stay up
    # One after another, so that each Gradle build configures while the others are already running their games.
    players = {name.lower() if n else '': join(n) for n, name in enumerate(NAMES)}
    answer, kept = '', {}
    for _, focus, _ in players.values():
        focus()
    for step in steps:
        verb, _, rest = step.partition(' ')
        who = ''
        if verb in OTHERS:
            who, (verb, _, rest) = verb, rest.partition(' ')
        if any(p.poll() is not None for p in games.values()):
            raise SystemExit('the server or a client ended early')
        if verb == 'server':
            answer = tell(rest)
            continue
        if verb == 'answer':
            print(f'SCENE answer {answer[:300]!r}', flush=True)
            if rest not in answer:
                raise SystemExit(f'the server did not answer: {rest}')
            continue
        if verb == 'keep':
            kept[rest] = tell(rest)
            print(f'SCENE keep {kept[rest][:300]!r}', flush=True)
            continue
        if verb == 'same':
            if (now := tell(rest)) != kept[rest]:
                raise SystemExit(f'{rest}\n  was {kept[rest]}\n  is  {now}')
            print(f'SCENE same {rest}', flush=True)
            continue
        if verb == 'leave':
            left = f'{rest.capitalize()} left the game'
            before = slog.read_text(errors='replace').count(left)
            end_game(client_dirs[OTHERS.index(rest) + 1], games.pop(rest))
            until(f'{rest} to leave', 40, lambda: slog.read_text(errors='replace').count(left) > before, *games.values())
            print(f'SCENE player left: {rest}', flush=True)
            continue
        if verb == 'rejoin':
            players[rest] = join(OTHERS.index(rest) + 1)
            players[rest][1]()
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
