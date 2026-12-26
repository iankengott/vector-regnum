"""Plays a reel for local-packaged.py: actors on a server, and a camera that glides and records.

A reel is a directory:
  reel.txt              actors <names>       players in front of the camera, one hidden client each (default Dev)
                        seed <n>             of the world, which has natural ground
                        place <name> <x> <y> <z> [the_nether]   a spot. y is the block that feet stand on, plus one
                        reach <blocks>       how far around the spot the land stays loaded (default 48)
                        like <reel>          starts from the functions of the reel beside it, and of what that one is like
                        eyes [degrees]       Eye is a caster and the picture is what Eye sees, hands included. No camera steps
  functions/*.mcfunction   namespace scene
  <shot>.txt            one shot, a step in every line. Everything is relative to its spot
Steps:
  at <place>            the spot, as the first step
  do <function>         run scene:<function> at the spot, facing south
  say <command>         a command on the server. {x} {y} {z} are the spot, and {x+3} or {z-2.5} count from it
  as <actor> <command>  a command as that actor, from where the actor stands
  stand <actor> <x> <y> <z> <yaw> <pitch>
  use <actor>           the actor uses what is in the right hand. key <actor> <key> presses a key
  room <actor> <n>      the actor puts n mana shards into a crystal, for a body that holds more
  ritual <leader> <mana> <actors>   the leader's page becomes a ritual with a copy for everybody, each gives up to that much, a quartz and
                        agrees. "as <leader> vectorregnum ritual start {ritual}" begins it
  split <leader> <mana> <actors>    the same for one cast that all of them pay together
  camera <second> <x> <y> <z> <yaw> <pitch>   where the camera is at that second of the recording. Two or more make a smooth path
  path <actor> <second> <x> <y> <z> <yaw> <pitch> > <second> ...   the actor walks there while it records, at rest at both ends.
                        Whoever is somewhere else by then, for example through an opening, is left alone. So a second path can wait for them there
  In stand and path, <actor>@<place> counts from another place than the shot's
  ready                 put the camera at its first place. Do this before a wait, so that the land is loaded
  wait <seconds>
  roll <seconds>        start the recording and the camera. The next steps run meanwhile
  until <second>        wait for that second of the recording
  turn <seconds> <x> <y>   Eye looks that many pixels of the mouse to the right and down, for a reel with eyes. Other steps go on
  still <name>          a picture, not while it records
  stall <seconds>       the server stands still. Later it sets the clock of the clients back
  cut                   wait for the end of the recording
VR_FILM_AWAY names actors whose games run on Hermes (see scripts/film-company.sh). They can do everything but use, key and room.
Yaw is the game's: 0 looks south (+z), 90 west, 180 north, -90 east. Pitch 90 looks down.
"""
import json, os, re, shutil, signal, socket, struct, subprocess, sys, threading, time, zipfile, zlib
from pathlib import Path

CLEAR = 'hotbar hotbar_selection hotbar_offhand_left hotbar_offhand_right crosshair crosshair_attack_indicator_background crosshair_attack_indicator_full crosshair_attack_indicator_progress'


def clear_pack(folder, repo, vanilla):
    """Hands only show while the HUD does, so a pack for the film alone takes the HUD's pictures and the short messages away."""
    sprites = folder / 'assets/minecraft/textures/gui/sprites/hud'
    sprites.mkdir(parents=True, exist_ok=True)
    (folder / 'pack.mcmeta').write_text('{"pack":{"pack_format":34,"description":"film"}}')
    piece = lambda kind, data: struct.pack('>I', len(data)) + kind + data + struct.pack('>I', zlib.crc32(kind + data))
    nothing = b'\x89PNG\r\n\x1a\n' + piece(b'IHDR', struct.pack('>IIBBBBB', 1, 1, 8, 6, 0, 0, 0)) + piece(b'IDAT', zlib.compress(b'\0' * 5)) + piece(b'IEND', b'')
    for name in CLEAR.split():
        (sprites / f'{name}.png').write_bytes(nothing)
    # Eye would get a skin with dark gloves, which hide the fingers.
    skins = folder / 'assets/minecraft/textures/entity/player/slim'
    skins.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(vanilla) as jar:
        (skins / 'makena.png').write_bytes(jar.read('assets/minecraft/textures/entity/player/slim/alex.png'))
    words = json.loads((repo / 'src/main/resources/assets/vector_regnum/lang/en_us.json').read_text())
    lang = folder / 'assets/vector_regnum/lang'
    lang.mkdir(parents=True, exist_ok=True)
    (lang / 'en_us.json').write_text(json.dumps({k: '' for k in words if k.startswith('message.')}))


def door(path):
    """Lets actors whose games run on another machine in: a socket file that leads to the server's port. The film has a network of its own."""
    path.unlink(missing_ok=True)
    listener = socket.socket(socket.AF_UNIX)
    listener.bind(str(path))
    path.chmod(0o600)
    listener.listen()

    def carry(a, b):
        try:
            while data := a.recv(65536):
                b.sendall(data)
        except OSError:
            pass
        for s in (a, b):
            try:
                s.shutdown(socket.SHUT_RDWR)
            except OSError:
                pass

    def answer():
        while True:
            guest = listener.accept()[0]
            host = socket.create_connection(('127.0.0.1', 25575))
            host.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
            for pair in ((guest, host), (host, guest)):
                threading.Thread(target=carry, args=pair, daemon=True).start()
    threading.Thread(target=answer, daemon=True).start()


def path_between(keys, second):
    """A smooth line through the places, at rest at both ends."""
    if len(keys) == 1 or second <= keys[0][0]:
        return keys[0][1]
    if second >= keys[-1][0]:
        return keys[-1][1]
    i = max(n for n, k in enumerate(keys) if k[0] <= second)
    (t0, a), (t1, b) = keys[i], keys[i + 1]
    t, span = (second - t0) / (t1 - t0), t1 - t0

    def slope(n):
        if n in (0, len(keys) - 1):
            return [0] * 5
        return [(q - p) / (keys[n + 1][0] - keys[n - 1][0]) for p, q in zip(keys[n - 1][1], keys[n + 1][1])]
    m0, m1 = slope(i), slope(i + 1)
    return [(2 * t ** 3 - 3 * t ** 2 + 1) * p + (t ** 3 - 2 * t ** 2 + t) * span * u + (3 * t ** 2 - 2 * t ** 3) * q + (t ** 3 - t ** 2) * span * v
            for p, q, u, v in zip(a, b, m0, m1)]


def play(jar, reel, only, rig):
    T, SERVER, CLIENT, SHOTS, PRISM, env, started = (rig[k] for k in ('T', 'SERVER', 'CLIENT', 'SHOTS', 'PRISM', 'env', 'started'))
    size_of_eye, java = rig['EYE'], rig['CLIENT_JAVA']
    SHOTS = SHOTS / reel.name
    SHOTS.mkdir(parents=True, exist_ok=True)
    actors, seed, places, worlds, reach, eyes, like = ['Dev'], 6, {}, {}, 48, None, None
    for line in (reel / 'reel.txt').read_text().splitlines():
        word, *more = line.split() or ['#']
        if word == 'actors':
            actors = more
        elif word == 'seed':
            seed = int(more[0])
        elif word == 'place':
            places[more[0]], worlds[more[0]] = tuple(map(float, more[1:4])), more[4] if len(more) > 4 else 'overworld'
        elif word == 'reach':
            reach = int(more[0])
        elif word == 'like':
            like = reel.parent / more[0]
        elif word == 'eyes':
            eyes = float(more[0]) if more else 70
        elif not word.startswith('#'):
            sys.exit(f'reel.txt: {line}')
    shots = {p.stem: [l.strip() for l in p.read_text().splitlines() if l.strip() and not l.startswith('#')] for p in sorted(reel.glob('*.txt')) if p.stem != 'reel'}
    if unknown := set(only) - set(shots):
        sys.exit(f'no such shot: {", ".join(sorted(unknown))}')
    if only:
        shots = {k: shots[k] for k in only}
        # Every player is a whole game, so those that these shots never name stay away.
        actors = [a for a in actors if any(re.search(rf'\b{a}\b', s) for steps in shots.values() for s in steps)]

    # The camera's way, worked out before the server starts: one function for each tick.
    pack = T / 'pack'
    shutil.rmtree(pack, ignore_errors=True)
    (pack / 'data/scene').mkdir(parents=True)
    (pack / 'pack.mcmeta').write_text('{"pack":{"pack_format":48,"description":"film"}}')
    functions = pack / 'data/scene/function'
    functions.mkdir()
    sources = [reel]
    while like:
        sources.insert(0, like)
        like = next((like.parent / l.split()[1] for l in (like / 'reel.txt').read_text().splitlines() if l.startswith('like ')), None)
    for source in sources:
        if (source / 'functions').is_dir():
            shutil.copytree(source / 'functions', functions, dirs_exist_ok=True)
    first, walks = {}, {}

    def ticks(name, keys, target, world, begin=0, end=None, waits=False):
        """One function for each tick. A scheduled function runs in the overworld, so each names its own."""
        last = round((keys[-1][0] if end is None else end) * 20)
        for tick in range(round(begin * 20), last + 1):
            x, y, z, yaw, pitch = path_between(keys, tick / 20)
            if target[0] != '@' and (waits or tick > round(begin * 20)):
                target_now = f'execute in {world} positioned {x:.4f} {y:.4f} {z:.4f} run tp @a[name={target},distance=..3]'
            else:
                target_now = f'execute in {world} run tp {target}'
            go = f'{target_now} {x:.4f} {y:.4f} {z:.4f} {(yaw + 180) % 360 - 180:.3f} {pitch:.3f}\n'
            if tick < last:
                go += f'schedule function scene:{name}_{tick + 1} 1t\n'
            (functions / f'{name}_{tick}.mcfunction').write_text(go)

    def key_of(numbers, spot, before):
        second, x, y, z, yaw, pitch = map(float, numbers)
        if before:
            yaw = before[-1][1][3] + (yaw - before[-1][1][3] + 180) % 360 - 180
        return second, [x + places[spot][0], y + places[spot][1], z + places[spot][2], yaw, pitch]
    for name, steps in shots.items():
        word, _, spot = steps[0].partition(' ')
        if word != 'at' or spot not in places:
            sys.exit(f'{name}: starts with "at <place>"')
        keys, walked = [], set()
        for s in steps:
            if s.startswith('camera '):
                keys.append(key_of(s.split()[1:], spot, keys))
            elif s.startswith('path '):
                _, who, way = s.split(None, 2)
                walk = []
                who, _, other = who.partition('@')
                for part in way.split('>'):
                    walk.append(key_of(part.split(), other or spot, walk))
                begin = round(walk[0][0] * 20)
                walks.setdefault(name, []).append((begin, f'walk_{name}_{len(walks.get(name, []))}'))
                ticks(walks[name][-1][1], walk, who, worlds[other or spot], walk[0][0], waits=who in walked)
                walked.add(who)
        length = max([float(s.split()[1]) for s in steps if s.startswith('roll ')] or [0])
        if not keys and eyes is None:
            sys.exit(f'{name}: no camera')
        if not keys:
            continue
        ticks(f'eye_{name}', keys, f'@e[type=item_display,tag=eye_{name},limit=1]', worlds[spot], 0, length)
        first[name] = keys[0][1]

    for folder in (SERVER, CLIENT):
        folder.mkdir(exist_ok=True)
    if not (SERVER / 'libraries').exists():
        (SERVER / 'libraries').symlink_to(rig['STAGED'] / 'server/libraries')
    rig['install'](jar)
    rig['properties'](f'film-{seed}', level_seed=seed, view_distance=12, simulation_distance=6, allow_flight='true', gamemode='creative')
    datapacks = SERVER / f'film-{seed}/datapacks'
    shutil.rmtree(datapacks / 'film', ignore_errors=True)
    datapacks.mkdir(parents=True, exist_ok=True)
    shutil.copytree(pack, datapacks / 'film')

    look = rig['eye_look'](CLIENT) | {'fov': f'{((eyes or 50) - 70) / 40:g}'}
    if eyes is not None:
        clear_pack(CLIENT / 'resourcepacks/film-clear', rig['REPO'], rig['VANILLA'])
        look |= {'resourcePacks': json.dumps(['vanilla', 'mod_resources', 'file/film-clear']), 'chatVisibility': rig.get('EYE_CHAT', '2')}
    else:
        look |= {'resourcePacks': '[]', 'chatVisibility': '0'}
    rig['options'](CLIENT / 'options.txt', rig['QUIET'] | {'renderDistance': '12', 'maxFps': '260', 'graphicsMode': '1', 'bobView': 'false', 'soundCategory_master': '1.0',
                                                          'soundCategory_music': '0.0', 'fovEffectScale': '0.0', 'darknessEffectScale': '0.0'} | look)
    wave = T / 'game.wav'
    wave.unlink(missing_ok=True)
    (T / 'alsoft.conf').write_text(f'[general]\ndrivers = wave\nchannels = stereo\nsample-type = int16\nfrequency = 48000\n[wave]\nfile = "{wave}"\n')

    server_log = SERVER / 'logs/latest.log'
    server_log.unlink(missing_ok=True)
    server = subprocess.Popen(['java', *rig['LEAN'], f'-Xmx{os.environ.get("VR_FILM_SERVER_HEAP", "2000m")}', f'@libraries/net/neoforged/neoforge/{rig["NEO"]}/unix_args.txt', 'nogui'], cwd=SERVER, env=env,
                              stdin=subprocess.PIPE, stdout=open(T / 'server.out', 'w'), stderr=subprocess.STDOUT)
    started.append(server)
    clients = {}

    def say(*commands):
        for name, p in (('server', server), *clients.items()):
            if p.poll() is not None:
                sys.exit(f'the {name} ended with {p.returncode}, see {T}/{name}.out')
        for c in commands:
            server.stdin.write(f'{c}\n'.encode())
        server.stdin.flush()

    def heard(what, seconds, since=0):
        end = time.time() + seconds
        while time.time() < end:
            if server_log.is_file() and what in server_log.read_text(errors='replace')[since:]:
                return
            say()
            time.sleep(.3)
        sys.exit(f'no "{what}" after {seconds} s')
    heard('For help, type "help"', 900)
    # The world is kept, and an actor who died in it would lie there for good.
    say('gamerule doImmediateRespawn true')
    libraries = rig['Libraries']()
    screens = {}
    away = os.environ.get('VR_FILM_AWAY', '').split()
    if away:
        door(T / 'server.sock')
    for name in ('Eye', *(a for a in actors if a not in away)):
        eye = name == 'Eye'
        folder, size = (CLIENT, size_of_eye) if eye else (T / f'actor-{name}', (640, 360))
        if not eye:
            (folder / 'mods').mkdir(parents=True, exist_ok=True)
            shutil.copy(jar, folder / 'mods/vector-regnum.jar')
            rig['options'](folder / 'options.txt', rig['QUIET'] | {'renderDistance': '4', 'maxFps': '30', 'graphicsMode': '0', 'particles': '2', 'mipmapLevels': '0', 'bobView': 'false'})
        rig['window_size'](folder, *size)
        rig['client_args'](name, folder, size, T / f'{name}.args')
        screens[name] = rig['Screen'](libraries, *size, T / f'screen-{name}', env, started, os.environ.get('VR_SCENE_GPU') == '1')
        mine = env | screens[name].env
        if eye:
            mine |= {'ALSOFT_DRIVERS': 'wave', 'ALSOFT_CONF': str(T / 'alsoft.conf')}
        else:
            mine |= {'MALLOC_ARENA_MAX': '2'}
        memory = ['-Xms512m', f'-Xmx{os.environ.get("VR_FILM_EYE_HEAP", "4500m")}'] if eye else [*rig['LEAN'], '-Xms256m', f'-Xmx{os.environ.get("VR_FILM_ACTOR_HEAP", rig["ACTOR_HEAP"])}']
        clients[name] = subprocess.Popen([*java, *memory, f'@{T}/{name}.args'], cwd=folder, env=mine,
                                         stdin=subprocess.DEVNULL, stdout=open(T / f'{name}.out', 'w'), stderr=subprocess.STDOUT)
        started.append(clients[name])
        heard(f'{name} joined the game', 600)
        time.sleep(2)
        screens[name].focus()
    for name in away:
        if name in actors:
            heard(f'{name} joined the game', 900)
    say('gamerule doMobSpawning false', 'gamerule doDaylightCycle false', 'gamerule doWeatherCycle false', 'gamerule sendCommandFeedback false', 'gamerule logAdminCommands false',
        'gamerule announceAdvancements false', 'gamerule doPatrolSpawning false', 'gamerule doTraderSpawning false', 'gamerule spawnChunkRadius 0', 'weather clear', 'time set 6000',
        'gamemode spectator Eye' if eyes is None else 'gamemode creative Eye', *(f'gamemode creative {a}' for a in actors), 'kill @e[tag=eye]')
    time.sleep(1)
    if eyes is None:
        screens['Eye'].key(screens['Eye'].named('F1'))

    made = []
    for name, steps in shots.items():
        spot = places[steps[0].split()[1]]
        x, y, z, yaw, pitch = first.get(name, (*spot, 0, 0))
        rolling, begun, ritual = None, [0, 0], ['']
        world = f'execute in {worlds[steps[0].split()[1]]} run '
        here = world[:-4] + 'positioned {} {} {} rotated 0 0 run '.format(*spot)
        loaded = f'{spot[0] - reach:.0f} {spot[2] - reach:.0f} {spot[0] + reach:.0f} {spot[2] + reach:.0f}'

        def fill(text):
            text = text.replace('{ritual}', ritual[0])
            return re.sub(r'\{([xyz])([+-][\d.]+)?\}', lambda m: f'{spot["xyz".index(m[1])] + float(m[2] or 0):g}', text)

        def ready():
            if name not in first:
                say('forceload remove all', f'{world}forceload add {loaded}', f'{world}tp Eye {x} {y} {z}')
                return
            say('execute as Eye run spectate', 'forceload remove all', f'{world}forceload add {loaded}', 'kill @e[tag=eye]', f'{world}tp Eye {x} {y} {z} {yaw} {pitch}')
            time.sleep(.5)
            say(f'{world}summon item_display {x} {y} {z} {{Tags:["eye","eye_{name}"],teleport_duration:3,Rotation:[{yaw}f,{pitch}f]}}')
            time.sleep(.3)
            say('spectate @e[tag=eye,limit=1] Eye')
        print(f'FILM {name}', flush=True)
        for step in steps:
            word, _, more = step.partition(' ')
            if word in ('at', 'camera', 'path'):
                continue
            elif word == 'do':
                say(f'{here}function scene:{more}')
            elif word == 'say':
                say(world + fill(more).removeprefix('/'))
            elif word == 'as':
                who, _, command = more.partition(' ')
                say(f'execute as {who} at @s run {fill(command).removeprefix("/")}')
            elif word == 'stand':
                who, *place = more.split()
                a, b, c, turn, tilt = map(float, place)
                who, _, other = who.partition('@')
                base, there = (places[other], f'execute in {worlds[other]} run ') if other else (spot, world)
                say(f'{there}tp {who} {base[0] + a} {base[1] + b} {base[2] + c} {turn} {tilt}')
            elif word == 'use':
                screens[more].focus()
                screens[more].button(3)
            elif word == 'key':
                who, key = more.split()
                screens[who].key(screens[who].named(key))
            elif word == 'room':
                who, times = more.split()
                screens[who].focus()
                say(f'execute as {who} at @s anchored eyes run setblock ^ ^ ^2 vector_regnum:mana_crystal_node', f'item replace entity {who} weapon.mainhand with vector_regnum:mana_crystal_shard 64')
                time.sleep(.5)
                # The first click only takes hold of the mouse. A held button uses the shards five times a second.
                screens[who].button(3)
                time.sleep(.3)
                screens[who].button(3, int(times) * .2)
                time.sleep(.3)
                say(f'execute as {who} at @s anchored eyes run setblock ^ ^ ^2 air', f'item replace entity {who} weapon.mainhand with air',
                    f'execute as {who} at @s run vectorregnum mana refill')
            elif word in ('ritual', 'split'):
                who, mana, *others = more.split()
                since = len(server_log.read_text(errors='replace'))
                for a in (who, *others):
                    say(f'execute as {a} at @s run vectorregnum reagents clear', f'give {a} quartz 1', f'execute as {a} at @s run vectorregnum reagents stage offering 1')
                time.sleep(.5)
                say(f'execute as {who} at @s run vectorregnum ritual create {"split" if word == "split" else "replicate"} {mana} 1 20')
                heard('RITUAL_CREATED', 10, since)
                ritual[0] = re.search(r'RITUAL_CREATED.*?([0-9a-f]{8})-', server_log.read_text(errors='replace')[since:])[1]
                say(*(f'execute as {who} at @s run vectorregnum ritual invite {ritual[0]} {o} {mana} 1 20' for o in others))
                time.sleep(.5)
                say(*(f'execute as {a} at @s run vectorregnum ritual approve {ritual[0]}' for a in (who, *others)))
                time.sleep(.5)
            elif word == 'ready':
                ready()
            elif word == 'wait':
                time.sleep(float(more))
            elif word == 'roll':
                clip, seconds = SHOTS / f'{name}.mkv', float(more)

                def start(clip=clip, name=name):
                    begun[:] = time.monotonic(), wave.stat().st_size if wave.is_file() else 0
                    if name in first:
                        say(f'function scene:eye_{name}_0')
                    for tick, walk in walks.get(name, []):
                        say(f'schedule function scene:{walk}_{tick} {tick}t' if tick else f'function scene:{walk}_0')

                def film(clip=clip, seconds=seconds, name=name):
                    late = screens['Eye'].record(clip, seconds, rig['FPS'], start)
                    print(f'FILM {name}: {seconds} s, {late} of {round(seconds * rig["FPS"])} pictures late', flush=True)
                rolling = threading.Thread(target=film)
                rolling.start()
                while not begun[0] and rolling.is_alive():
                    time.sleep(.005)
                made.append((clip, begun[1], seconds))
            elif word == 'until':
                time.sleep(max(0, begun[0] + float(more) - time.monotonic()))
            elif word == 'turn':
                seconds, across, down = map(float, more.split())
                begin, steps, gone = time.monotonic(), round(seconds * 100), [0, 0]

                def move(across=across, down=down, seconds=seconds, steps=steps, gone=gone, begin=begin):
                    for i in range(1, steps + 1):
                        t = i / steps
                        t = t * t * (3 - 2 * t)
                        step = [round(across * t) - gone[0], round(down * t) - gone[1]]
                        if any(step):
                            screens['Eye'].turn(*step)
                            gone[0] += step[0]
                            gone[1] += step[1]
                        time.sleep(max(0, begin + seconds * i / steps - time.monotonic()))
                threading.Thread(target=move, daemon=True).start()
            elif word == 'stall':
                server.send_signal(signal.SIGSTOP)
                time.sleep(float(more))
                server.send_signal(signal.SIGCONT)
            elif word == 'cut':
                rolling.join()
                rolling = None
            elif word == 'still':
                screens['Eye'].shot(SHOTS / f'{more}.png')
            else:
                sys.exit(f'{name}: unknown step: {step}')
        if rolling:
            rolling.join()
    for name in ('server', *clients):
        print(f'FILM {name} is up', flush=True)
    if made and wave.is_file():
        # Close the game first, then cut its sound to the clips.
        subprocess.run(['pkill', '-TERM', '-f', f'@{T}/Eye.args'])
        time.sleep(5)
        head = wave.read_bytes()[:200]
        at = head.index(b'fmt ') + 8
        kind, channels, rate, _, frame, bits = struct.unpack('<HHIIHH', head[at:at + 16])
        begin = head.index(b'data') + 8
        for clip, size, seconds in made:
            with open(wave, 'rb') as f:
                f.seek(begin + (max(0, size - begin) // frame) * frame)
                sound = f.read(int(seconds * rate) * frame)
            code = {(1, 16): 's16le', (3, 32): 'f32le'}.get((kind if kind != 0xfffe else (1 if bits == 16 else 3), bits))
            subprocess.run(['ffmpeg', '-v', 'error', '-y', '-f', code, '-ar', str(rate), '-ac', str(channels), '-i', '-', str(clip.with_suffix('.wav'))], input=sound, check=True)
