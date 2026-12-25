#!/usr/bin/env python3
"""Packaged JARs on NixOS: a real production server and client, hidden, in disposable folders.

    VR_SCENE_GPU=1 VR_LOCAL_MEMORY_GB=12 VR_LOCAL_SECONDS=5400 scripts/local-test.sh run python3 "$PWD/scripts/local-packaged.py" chain CANDIDATE.jar [alphas]
    ... pack CANDIDATE.jar
    ... film CANDIDATE.jar REEL [shots]

chain  a world of every packaged alpha (1 to 8) is made with a client, opened in the candidate and read again. The last one
       then goes back to its alpha and forward once more. Prints ANSWER lines and what differs between the two sides.
pack   today's Regnum pack, staged as pack-trial.py describes, with its full client: join, draw mana, cast, restart, join
       again with shaders on. Adds the Fingers resource pack from ~/.cache/vector-regnum-scene-extras.
film   plays the shots of a reel and films them with Iris and the shaders of Evo Era, without HUD, with the sound of the
       game. The camera is a client of its own. scripts/README.md describes a reel.

Everything is in ~/.cache/vector-regnum-packaged. The launcher's libraries, assets and shader pack are only read. Both
sides are in a network of their own with nothing but loopback, and cannot see the desktop's screens. The client draws on the graphics card, on a screen that
nobody sees, or in software without VR_SCENE_GPU=1.
"""
import hashlib, json, os, re, shutil, socket, subprocess, sys, time, uuid, zipfile
from pathlib import Path

HOME = Path('/home/iank')
BASE, STAGED = HOME / '.cache/vector-regnum-packaged', HOME / '.cache/vector-regnum-pack-trial'
PRISM = HOME / '.local/share/PrismLauncher'
REPO = Path(__file__).resolve().parent.parent
NEO = '21.1.248'
if socket.gethostname() != 'nixos' or not Path('/proc/self/cgroup').read_text().strip().endswith('/vector-regnum-local-test.service'):
    sys.exit('Start this with scripts/local-test.sh run')
if len(sys.argv) < 3 or sys.argv[1] not in ('chain', 'pack', 'film') or not Path(sys.argv[2]).is_file():
    sys.exit(__doc__)
if os.environ.get('VR_PACKAGED') != 'isolated':
    os.environ['VR_PACKAGED'] = 'isolated'
    os.execvp('unshare', ['unshare', '-rnm', 'sh', '-c', 'ip link set lo up && mount -t tmpfs -o mode=1777 screens /tmp/.X11-unix && exec unshare -U --map-user=1000 --map-group=100 "$@"', 'sh',
                          sys.executable, str(Path(__file__).resolve()), sys.argv[1], os.path.abspath(sys.argv[2]), *([os.path.abspath(sys.argv[3]), *sys.argv[4:]] if sys.argv[1] == 'film' else sys.argv[3:])])
sys.path.insert(0, str(REPO / 'scripts/lib'))
from hidden_screen import Libraries, Screen

mode, candidate, rest = sys.argv[1], Path(sys.argv[2]), sys.argv[3:]
alphas = rest or list('12345678')
T = BASE / mode
SERVER, CLIENT, SHOTS = T / 'server', T / 'client', T / 'shots'
WIDTH, HEIGHT = 1600, 900
if BASE.is_symlink() or (BASE.exists() and any(BASE.iterdir()) and not (BASE / '.vector-regnum-local-test').is_file()):
    sys.exit(f'{BASE} is not ours')
T.mkdir(parents=True, exist_ok=True)
(BASE / '.vector-regnum-local-test').touch()
SHOTS.mkdir(exist_ok=True)
started = []
HOME_DIR = T / 'home'
HOME_DIR.mkdir(exist_ok=True)
env = {k: v for k, v in os.environ.items() if k not in ('DISPLAY', 'WAYLAND_DISPLAY', 'XAUTHORITY', 'PULSE_SERVER', 'JAVA_TOOL_OPTIONS')}
env.update(HOME=str(HOME_DIR), VECTOR_REGNUM_VISUAL_CHECK='0')


def client_args(name='Dev', folder=CLIENT, size=(WIDTH, HEIGHT), file=T / 'client.args'):
    """The arguments a launcher would give, from the files that Prism already has."""
    libs = PRISM / 'libraries'
    with zipfile.ZipFile(libs / f'net/neoforged/neoforge/{NEO}/neoforge-{NEO}-installer.jar') as z:
        neo = json.loads(z.read('version.json'))
    vanilla = json.loads((PRISM / 'meta/net.minecraft/1.21.1.json').read_text())
    lwjgl = json.loads((PRISM / 'meta/org.lwjgl3/3.3.3.json').read_text())
    found = {}

    def path_of(library):
        library, _, kind = library.partition('@')
        group, artifact, version, *extra = library.split(':')
        return f'{group.replace(".", "/")}/{artifact}/{version}/{"-".join([artifact, version, *extra])}.{kind or "jar"}'
    for library in vanilla['libraries'] + lwjgl['libraries'] + neo['libraries']:
        allowed = [r['action'] == 'allow' for r in library.get('rules', []) if r.get('os', {}).get('name', 'linux') == 'linux']
        if library.get('rules') and not (allowed and allowed[-1]):
            continue
        group, artifact, _, *extra = library['name'].partition('@')[0].split(':')
        found[group, artifact, *extra] = libs / path_of(library['name'])
    game_jar = libs / path_of(vanilla['mainJar']['name'])
    missing = [str(p) for p in [*found.values(), game_jar] if not p.is_file()]
    if missing:
        sys.exit('The launcher does not have:\n' + '\n'.join(missing))
    assets = T / 'assets'
    assets.mkdir(exist_ok=True)
    for part in ('indexes', 'objects'):
        if not (assets / part).is_symlink():
            (assets / part).symlink_to(PRISM / 'assets' / part)
    words = dict(library_directory=libs, classpath_separator=':', version_name=game_jar.stem, natives_directory=T / 'natives')

    def fill(items):
        out = []
        for item in items:
            if isinstance(item, str):
                for k, v in words.items():
                    item = item.replace('${' + k + '}', str(v))
                if '${' in item:
                    sys.exit(f'unknown launch value: {item}')
                out.append(item)
        return out
    offline = uuid.UUID(bytes=hashlib.md5(f'OfflinePlayer:{name}'.encode()).digest(), version=3).hex
    args = [*fill(neo['arguments']['jvm']), f'-Duser.home={HOME_DIR}', '-cp', ':'.join(map(str, [*found.values(), game_jar])), neo['mainClass'],
            *fill(neo['arguments']['game']), '--username', name, '--uuid', offline, '--accessToken', '0', '--userType', 'legacy', '--version', neo['id'],
            '--versionType', 'release', '--gameDir', str(folder), '--assetsDir', str(assets), '--assetIndex', vanilla['assetIndex']['id'],
            '--width', str(size[0]), '--height', str(size[1]), '--quickPlayMultiplayer', '127.0.0.1:25575']
    file.write_text('\n'.join('"' + a.replace('\\', '\\\\').replace('"', '\\"') + '"' for a in args) + '\n')


# Two games share one limit, so the server uses the collector with the least memory of its own. On a client in a full pack
# that one stands still for five seconds at a time.
LEAN = ('-Xms512m', '-XX:+UseSerialGC', '-XX:+UseStringDeduplication', '-XX:SoftRefLRUPolicyMSPerMB=50')


class Games:
    """One server and one client, by name of the pass."""
    def __init__(self, label, server_heap, client_heap):
        self.label, self.log = label, SERVER / 'logs/latest.log'
        self.log.unlink(missing_ok=True)
        self.server = self.start('server', ['java', *LEAN, f'-Xlog:gc:file={T}/{label}-server.gc', f'-Xmx{server_heap}', f'@libraries/net/neoforged/neoforge/{NEO}/unix_args.txt', 'nogui'], SERVER, env, subprocess.PIPE)
        self.client = None
        self.wait_log('For help, type "help"', 600)
        self.say('time query day')
        self.wait_log('The time is', 300)
        self.client = self.start('client', ['steam-run', 'java', '-Xms512m', f'-Xlog:gc:file={T}/{label}-client.gc:time,uptime', f'-Xmx{client_heap}', f'@{T}/client.args'], CLIENT, env | screen.env)
        self.wait_log('Dev joined the game', 600)
        time.sleep(3)
        screen.focus()

    def start(self, name, command, folder, environment, stdin=subprocess.DEVNULL):
        p = subprocess.Popen(command, cwd=folder, env=environment, stdin=stdin, stdout=open(T / f'{self.label}-{name}.out', 'w'), stderr=subprocess.STDOUT)
        started.append(p)
        return p

    def alive(self):
        for name, p in (('server', self.server), ('client', self.client)):
            if p and p.poll() is not None:
                sys.exit(f'{self.label}: the {name} ended with {p.returncode}, see {T}/{self.label}-{name}.out')

    def text(self):
        return self.log.read_text(errors='replace') if self.log.is_file() else ''

    def wait_log(self, what, seconds):
        end = time.time() + seconds
        while time.time() < end:
            if what in self.text():
                return
            self.alive()
            time.sleep(.3)
        sys.exit(f'{self.label}: no "{what}" after {seconds} s')

    def say(self, *commands):
        self.alive()
        for c in commands:
            self.server.stdin.write(f'{c}\n'.encode())
            self.server.stdin.flush()
            time.sleep(.1)

    def ask(self, command, name=None):
        before = len(self.text())
        self.say(command)
        for _ in range(100):
            # A drawn circle is saved as many lines.
            if m := re.search(r'MinecraftServer/?\]: (.*?)\n(?=\[|\Z)', self.text()[before:], re.S):
                answer = ' | '.join(m[1].split('\n'))
                print(f'ANSWER {self.label} {name or command}: {answer[:900]}', flush=True)
                return answer
            time.sleep(.1)
        print(f'ANSWER {self.label} {name or command}: none', flush=True)
        return ''

    def tick_rate(self):
        for _ in range(24):
            before = len(self.text())
            self.say('neoforge tps')
            time.sleep(1)
            if m := re.search(r'Overall: ([\d.]+) TPS \(([\d.]+) ms', self.text()[before:]):
                if float(m[1]) >= 19:
                    break
            time.sleep(4)
        print(f'TPS {self.label}: {m[0] + "/tick)" if m else "no answer"}', flush=True)

    def shot(self, name):
        self.alive()
        screen.shot(SHOTS / f'{self.label}-{name}.png')

    def close(self):
        self.say('save-all flush')
        self.wait_log('Saved the game', 120)
        self.client.terminate()
        end = time.time() + 40
        subprocess.run(['pkill', '-TERM', '-f', f'@{T}/client.args'])
        while self.client.poll() is None and time.time() < end:
            time.sleep(.2)
        if self.client.poll() is None:
            self.client.kill()
        self.client = None
        self.say('stop')
        self.server.wait(180)
        shutil.copy(self.log, T / f'{self.label}-server.log')
        shutil.copy(CLIENT / 'logs/latest.log', T / f'{self.label}-client.log')
        time.sleep(1)


def install(jar, name='vector-regnum.jar'):
    for side in (SERVER, CLIENT):
        (side / 'mods').mkdir(parents=True, exist_ok=True)
        shutil.copy(jar, side / 'mods' / name)


def properties(level, **more):
    (SERVER / 'eula.txt').write_text('eula=true\n')
    base = {'server-ip': '127.0.0.1', 'server-port': 25575, 'online-mode': 'false', 'level-name': level, 'level-seed': 6, 'max-tick-time': -1, 'spawn-protection': 0,
            'enable-rcon': 'false', 'enable-query': 'false', 'sync-chunk-writes': 'false'}
    (SERVER / 'server.properties').write_text(''.join(f'{k}={v}\n' for k, v in (base | {k.replace('_', '-'): v for k, v in more.items()}).items()))


EYE, FPS, CLIENT_JAVA, ACTOR_HEAP = (1920, 1080), 60, ['steam-run', 'java'], '800m'
VANILLA = PRISM / 'libraries/com/mojang/minecraft/1.21.1/minecraft-1.21.1-client.jar'


def eye_look(client):
    """The mods, shaders and settings of the camera in a film."""
    test, evo = (PRISM / f'instances/{n}/minecraft' for n in ('1.21.1-test', 'Create Evo Era - Space & Tech'))
    shader = 'LOW-ComplementaryUnbound + Euphoria'
    for pattern in ('iris-neoforge-*.jar', 'sodium-neoforge-*.jar'):
        shutil.copy(next((evo / 'mods').glob(pattern)), client / 'mods')
    shutil.copy(next((test / 'mods').glob('veil-neoforge-*4.4.1.jar')), client / 'mods')
    (client / 'shaderpacks').mkdir(exist_ok=True)
    if not (client / 'shaderpacks' / shader).is_dir():
        shutil.copytree(evo / 'shaderpacks' / shader, client / 'shaderpacks' / shader)
    shutil.copy(evo / 'shaderpacks' / f'{shader}.txt', client / 'shaderpacks')
    (client / 'config').mkdir(exist_ok=True)
    (client / 'config/iris.properties').write_text(f'enableShaders=true\nshaderPack={shader}\nmaxShadowRenderDistance=8\ndisableUpdateMessage=true\n')
    return {}


def options(path, extra):
    """The game refuses an option that is named twice."""
    old = dict(l.split(':', 1) for l in path.read_text().splitlines() if ':' in l) if path.is_file() else {}
    path.write_text(''.join(f'{k}:{v}\n' for k, v in (old | extra).items()))


def window_size(folder=CLIENT, width=WIDTH, height=HEIGHT):
    config = folder / 'config/fml.toml'
    config.parent.mkdir(parents=True, exist_ok=True)
    text = config.read_text() if config.is_file() else 'earlyWindowWidth = 1\nearlyWindowHeight = 1\n'
    config.write_text(re.sub(r'(earlyWindowHeight = )\d+', rf'\g<1>{height}', re.sub(r'(earlyWindowWidth = )\d+', rf'\g<1>{width}', text)))


def problems():
    for log in sorted(T.glob('*.log')):
        ours = {}
        for line in log.read_text(errors='replace').splitlines():
            if re.search(r'/(WARN|ERROR|FATAL)\]', line) and re.search(r'vector.?regnum', line, re.I):
                line = re.sub(r'^\[[^\]]*\] ', '', line)[:260]
                ours[line] = ours.get(line, 0) + 1
        print(f'== {log.name}: {len(ours)} kinds of warning or error about this mod', flush=True)
        for line, n in sorted(ours.items(), key=lambda x: -x[1])[:12]:
            print(f'   {n} x {line}')


QUIET = {'version': '3955', 'fullscreen': 'false', 'guiScale': '2', 'pauseOnLostFocus': 'false', 'soundCategory_master': '0.0', 'tutorialStep': 'none', 'narrator': '0',
         'joinedFirstServer': 'true', 'skipMultiplayerWarning': 'true', 'onboardAccessibility': 'false', 'enableVsync': 'false', 'rawMouseInput': 'false'}
BOLT = 'VM_SEM_ORIGIN_SELF VM_SEM_LOOK_VECTOR VM_SEM_ELEMENT_FIRE VM_SEM_SHAPE_PROJECTILE VM_SEM_SET_MAGNITUDE VM_SEM_APPLY_DAMAGE EXECUTE'.split()
DEV = 'execute as @a[name=Dev] at @s run '
DATA = 'data get entity @a[name=Dev,limit=1] "neoforge:attachments"."vector_regnum:'


def use(times):
    screen.focus()
    for _ in range(times):
        screen.button(3)
        time.sleep(.4)


def draw_bolt(g):
    g.say(DEV + 'vectorregnum circle new keep', DEV + 'vectorregnum circle size 1 8', *(f'{DEV}vectorregnum circle place 0 {n} {s}' for n, s in enumerate(BOLT)),
          DEV + 'vectorregnum circle parameter 0 4 2')


def chain():
    jars = {n: REPO / f'build/releases/0.1.0-alpha.{n}/vector-regnum-0.1.0-alpha.{n}.jar' for n in alphas}
    SERVER.mkdir(exist_ok=True)
    CLIENT.mkdir(exist_ok=True)
    if not (SERVER / 'libraries').exists():
        (SERVER / 'libraries').symlink_to(STAGED / 'server/libraries')
    properties('world', level_type=r'minecraft\:flat', view_distance=4, simulation_distance=4)
    options(CLIENT / 'options.txt', QUIET | {'renderDistance': '4', 'maxFps': '60'})
    window_size()
    told = {}
    value = lambda text: text.partition('following entity data: ')[2] or text.partition('following block data: ')[2] or text

    def opened(label, jar):
        install(jar)
        return Games(label, '2g', '3g')

    def read_back(g):
        told[g.label] = {k: g.ask(f'{DATA}{k}"', k) for k in ('natural_element', 'player_data_schema', 'mana_capacity', 'mana', 'authored_circle')}
        told[g.label] |= {k: g.ask(c, k) for k, c in (('inventory', 'data get entity @a[name=Dev,limit=1] Inventory'), ('node', 'data get block 203 -60 206'),
                                                    ('vessel', 'data get block 201 -60 206'))}
    for n in alphas:
        shutil.rmtree(SERVER / 'world', ignore_errors=True)
        g = opened(f'{n}-made', jars[n])
        g.say('gamerule doMobSpawning false', 'gamerule sendCommandFeedback false', 'time set 6000', 'weather clear', 'clear Dev', 'gamemode survival Dev',
              'forceload add 190 190 210 210', 'fill 190 -61 190 210 -61 210 smooth_stone', 'fill 190 -60 190 210 -55 210 air', 'tp Dev 200.5 -60 200.5 0 24',
              'setblock 200 -60 203 vector_regnum:mana_crystal_node', 'item replace entity Dev weapon.mainhand with vector_regnum:mana_crystal_shard 16')
        time.sleep(3)
        use(5)
        g.say('setblock 200 -60 203 air', 'setblock 203 -60 206 vector_regnum:mana_crystal_node[charge=5]', 'setblock 201 -60 206 vector_regnum:runed_mana_cell{stored_mana:77,affinity:"fire"}',
              'tp Dev 200.5 -60 200.5 0 5', DEV + 'vectorregnum mana refill', 'give Dev vector_regnum:spell_scroll 2')
        draw_bolt(g)
        g.say(DEV + 'vectorregnum circle bind scroll')
        time.sleep(1.5)
        g.say('gamerule sendCommandFeedback true')
        read_back(g)
        if value(told[g.label]['mana_capacity']) in ('0.0d', ''):
            sys.exit('the world that was made holds nothing worth checking')
        g.shot('end')
        g.close()
        g = opened(f'{n}-new', candidate)
        read_back(g)
        g.say(DEV + 'vectorregnum casting choose hand', 'summon husk 200.5 -60 206.5 {NoAI:1b,Silent:1b,PersistenceRequired:1b,Tags:["aim"]}', 'tp Dev 200.5 -60 200.5 0 5')
        time.sleep(1)
        g.ask('data get entity @e[tag=aim,limit=1] Health', 'husk before')
        g.say(DEV + 'vectorregnum circle cast')
        time.sleep(1)
        g.shot('cast')
        time.sleep(3)
        g.ask(DATA + 'mana"', 'after_cast')
        g.ask('data get entity @e[tag=aim,limit=1] Health', 'husk after')
        g.say('kill @e[tag=aim]')
        g.close()
    last = alphas[-1]
    for label, jar in ((f'{last}-back', jars[last]), (f'{last}-again', candidate)):
        g = opened(label, jar)
        read_back(g)
        g.close()
    pairs = [(f'{n}-made', f'{n}-new') for n in alphas] + [(f'{last}-new', f'{last}-back'), (f'{last}-back', f'{last}-again')]
    for a, b in pairs:
        changed = [k for k in told[a] if value(told[a][k]) != value(told[b][k])]
        print(f'COMPARE {a} -> {b}: differs in {", ".join(changed) or "nothing"}', flush=True)


def pack():
    if not (SERVER / 'mods').is_dir():
        shutil.copytree(STAGED / 'server', SERVER, ignore=lambda d, names: [n for n in names if d == str(STAGED / 'server') and n in ('trial', 'logs', 'backups')], symlinks=True)
    # WorldEdit's block tables take 4 GB in this pack, too much beside a client. pack-trial.py runs the server with it.
    for jar in (SERVER / 'mods').glob('worldedit-*.jar'):
        jar.unlink()
    if not (CLIENT / 'mods').is_dir():
        shutil.copytree(STAGED / 'source/minecraft', CLIENT, symlinks=True)
        shutil.copy(STAGED / 'source/options.txt', CLIENT)
    shutil.rmtree(SERVER / 'trial', ignore_errors=True)
    fingers = HOME / '.cache/vector-regnum-scene-extras/resourcepacks/Fingers1_0.zip'
    (CLIENT / 'resourcepacks').mkdir(exist_ok=True)
    (CLIENT / 'shaderpacks').mkdir(exist_ok=True)
    shutil.copy(fingers, CLIENT / 'resourcepacks')
    shader = next((PRISM / 'instances/1.21.1/minecraft/shaderpacks').glob('*.zip'))
    shutil.copy(shader, CLIENT / 'shaderpacks')
    options(CLIENT / 'options.txt', QUIET | {'maxFps': '120', 'renderDistance': '8', 'resourcePacks': json.dumps(['vanilla', 'mod_resources', f'file/{fingers.name}']),
                                           'incompatibleResourcePacks': json.dumps([f'file/{fingers.name}'])})
    window_size()
    host = json.loads((SERVER / 'automodpack/automodpack-server.json').read_text())
    if host['modpackHost'] is not False:
        sys.exit('the pack would host itself')
    properties('trial', view_distance=8, simulation_distance=6)
    install(candidate, 'vector-regnum-candidate.jar')
    for label, shaders in (('first', False), ('again', True)):
        (CLIENT / 'config/iris.properties').write_text(f'enableShaders={str(shaders).lower()}\nshaderPack={shader.name}\nmaxShadowRenderDistance=8\n')
        g = Games(label, '2500m', '5500m')
        time.sleep(20)
        g.shot('notices')
        # Another mod greets the player with a screen at every join. One Escape closes it, a second would open the menu.
        screen.key(screen.named('Escape'))
        time.sleep(4)
        g.shot('closed')
        g.say(DEV + 'vectorregnum casting choose hand')
        if label == 'first':
            g.say('gamerule doMobSpawning false', 'gamerule doDaylightCycle false', 'time set 14000', 'weather clear', 'gamemode creative Dev', 'forceload add 180 180 220 220',
                  'fill 180 149 180 220 149 220 smooth_stone', 'fill 180 150 180 220 158 220 air', 'tp Dev 200.5 150 200.5 0 24')
            g.tick_rate()
            g.say('setblock 200 150 203 vector_regnum:mana_crystal_node', 'clear Dev', 'item replace entity Dev weapon.mainhand with vector_regnum:mana_crystal_shard 16', 'gamemode survival Dev')
            time.sleep(4)
            use(5)
            g.say('setblock 200 150 203 air', 'clear Dev', DEV + 'vectorregnum mana refill', 'setblock 203 150 206 vector_regnum:mana_crystal_node', 'setblock 197 150 206 create:shaft',
                  'summon husk 200.5 150 209.5 {NoAI:1b,Silent:1b,PersistenceRequired:1b}')
            draw_bolt(g)
        g.tick_rate()
        g.say('tp Dev 200.5 150 200.5 0 2', DEV + 'vectorregnum mana refill')
        time.sleep(2)
        g.shot('before')
        g.ask(DATA + 'mana"', 'mana before')
        health = g.ask('data get entity @e[type=husk,limit=1] Health', 'husk before')
        g.say(DEV + 'vectorregnum circle cast')
        time.sleep(.7)
        g.shot('casting')
        time.sleep(.6)
        g.shot('flying')
        time.sleep(3)
        g.ask(DATA + 'mana"', 'mana after')
        g.ask(DATA + 'mana_capacity"', 'capacity')
        if health == g.ask('data get entity @e[type=husk,limit=1] Health', 'husk after'):
            print(f'PROBLEM {label}: the bolt hurt nothing', flush=True)
        g.say(*(f'item replace entity Dev {slot} with vector_regnum:emberglass_{piece}' for slot, piece in
                (('weapon.mainhand', 'staff'), ('armor.head', 'hat'), ('armor.chest', 'robe'), ('armor.legs', 'skirts'), ('armor.feet', 'boots'))))
        time.sleep(1)
        for _ in range(2):
            screen.key(screen.named('F5'))
        time.sleep(1)
        g.say(DEV + 'vectorregnum circle cast')
        time.sleep(.9)
        g.shot('dressed')
        screen.key(screen.named('F5'))
        g.say('clear Dev')
        time.sleep(1)
        screen.key(screen.named('F3'))
        time.sleep(1)
        g.shot('card')
        screen.key(screen.named('F3'))
        g.tick_rate()
        g.close()


for old in [*T.glob('*.log'), *T.glob('*.gc'), *T.glob('*.out'), *([] if mode == 'film' else SHOTS.glob('*.png'))]:
    old.unlink()
code = 1
try:
    if mode == 'film':
        import film
        film.play(candidate, Path(rest[0]), rest[1:], globals())
    else:
        client_args()
        screen = Screen(Libraries(), WIDTH, HEIGHT, T / 'screen', env, started, os.environ.get('VR_SCENE_GPU') == '1')
        chain() if mode == 'chain' else pack()
    code = 0
finally:
    for p in reversed(started):
        p.terminate()
    for p in started:
        try:
            p.wait(20)
        except subprocess.TimeoutExpired:
            p.kill()
    problems()
print(f'PACKAGED_{mode.upper()}_OK pictures={SHOTS}')
sys.exit(code)
