#!/usr/bin/env python3
"""Start a staged copy of the Regnum pack server with and without Vector-Regnum.

Run it through scripts/local-test.sh, which limits memory and refuses while a game runs:

    VR_LOCAL_MEMORY_GB=12 scripts/local-test.sh run python3 "$PWD/scripts/pack-trial.py" CANDIDATE.jar

~/.cache/vector-regnum-pack-trial/server holds the staged pack. The server gets a network of
its own with nothing but loopback, so no pack mod can reach a real service or another server.
"""
import json, os, pathlib, re, shutil, subprocess, sys, time

D = pathlib.Path.home() / '.cache/vector-regnum-pack-trial'
S, NAME = D / 'server', 'vector-regnum-candidate.jar'
if os.environ.get('VR_PACK_TRIAL') != 'isolated':
    if not (D / '.vector-regnum-local-test').is_file():
        sys.exit(f'{D} is not a staged pack')
    os.environ['VR_PACK_TRIAL'] = 'isolated'
    os.execvp('unshare', ['unshare', '-rn', 'sh', '-c', 'ip link set lo up && exec "$@"', 'sh', sys.executable, *map(os.path.abspath, sys.argv[:2]), *sys.argv[2:]])

candidate = pathlib.Path(sys.argv[1])
(S / 'eula.txt').write_text('eula=true\n')
(S / 'server.properties').write_text('\n'.join((
    'server-ip=127.0.0.1', 'server-port=25575', 'online-mode=false', 'level-name=trial', 'level-seed=6', 'max-tick-time=-1',
    'view-distance=6', 'simulation-distance=6', 'spawn-protection=0', 'enable-rcon=false', 'enable-query=false', 'sync-chunk-writes=false', '')))
(S / 'automodpack').mkdir(exist_ok=True)
(S / 'automodpack/automodpack-server.json').write_text(json.dumps(dict(
    DO_NOT_CHANGE_IT=2, modpackName='trial', modpackHost=False, generateModpackOnStart=False, requireAutoModpackOnClient=False,
    nagUnModdedClients=False, bindAddress='127.0.0.1', bindPort=-1, addressToSend='127.0.0.1', portToSend=-1, selfUpdater=False)))
args = next(S.glob('libraries/net/neoforged/neoforge/21.1.248/unix_args.txt'))


def run(name, with_mod, commands):
    jar = S / 'mods' / NAME
    jar.unlink(missing_ok=True)
    if with_mod:
        shutil.copy(candidate, jar)
    log, started = D / f'{name}.log', time.time()
    with open(log, 'w') as out:
        p = subprocess.Popen(['java', '-Xms1g', '-Xmx6g', f'@{args.relative_to(S)}', 'nogui'], cwd=S, stdin=subprocess.PIPE,
                             stdout=out, stderr=subprocess.STDOUT, text=True)

        def wait(text, limit):
            end = time.time() + limit
            while time.time() < end:
                if text in log.read_text(errors='replace'):
                    return
                if p.poll() is not None:
                    sys.exit(f'{name} stopped early, see {log}')
                time.sleep(.5)
            p.kill()
            sys.exit(f'{name}: no "{text}", see {log}')
        wait('For help, type "help"', 600)
        # A big pack stands still for a while after it says it is ready. Wait until it answers.
        p.stdin.write('time query day\n')
        p.stdin.flush()
        wait('The time is', 300)
        ready = time.time() - started
        for c in commands:
            if isinstance(c, (int, float)):
                time.sleep(c)
                continue
            before, end = log.stat().st_size, time.time() + 60
            p.stdin.write(c + '\n')
            p.stdin.flush()
            while log.stat().st_size == before and time.time() < end:
                time.sleep(.1)
            time.sleep(.6)
        # What stays after a full collection is what the server needs, whatever it was allowed.
        subprocess.run(['jcmd', str(p.pid), 'GC.run'], capture_output=True, timeout=120)
        heap = subprocess.run(['jcmd', str(p.pid), 'GC.heap_info'], capture_output=True, text=True, timeout=60).stdout
        used = re.search(r'used (\d+)K', heap)
        print(f'{name}: {int(used[1]) // 1024 if used else "unknown"} MB held after a full collection', flush=True)
        p.stdin.write('save-all flush\n')
        p.stdin.flush()
        wait('Saved the game', 120)
        p.stdin.write('stop\n')
        p.stdin.flush()
        code = p.wait(180)
    text = log.read_text(errors='replace')
    print(f'== {name}: ready after {ready:.0f} s, exit {code}, {len(text.splitlines())} log lines')
    for line in text.splitlines():
        if re.search(r'Overall|entity data|block data|Test (passed|failed)|No entity|Unknown or|Incorrect arg', line):
            print('  ', line[:400])
    return text


def problems(text):
    found = set()
    for line in text.splitlines():
        if re.search(r'/(WARN|ERROR|FATAL)\]', line):
            line = re.sub(r'^\S+ ?\[[^\]]*\] |\[[^\]]*/(WARN|ERROR|FATAL)\]', r'\1', line)
            found.add(re.sub(r'\d+(\.\d+)?|@[0-9a-f]+', '#', line)[:300])
    return found


READ = ['data get entity @e[type=item,tag=lump,limit=1] Item', 'data get block 9 200 9', 'execute if block 9 200 9 vector_regnum:mana_crystal_node',
        'execute if block 11 200 11 vector_regnum:raw_crystal_conduit']
shutil.rmtree(S / 'trial', ignore_errors=True)
plain = run('pack-without', False, [20, 'neoforge tps'])
shutil.rmtree(S / 'trial', ignore_errors=True)
first = run('pack-with', True, [
    'forceload add 0 0', 'fill 4 199 4 12 199 12 obsidian', 'setblock 9 200 9 vector_regnum:mana_crystal_node',
    'setblock 11 200 11 vector_regnum:raw_crystal_conduit', 'setblock 11 200 10 vector_regnum:runed_mana_cell',
    'summon item 6.5 200.2 6.5 {Tags:["lump"],Age:-32768s,PickupDelay:32767s,Item:{id:"vector_regnum:alloy_ingot",count:1,components:'
    '{"vector_regnum:alloy":{ingots:{copper:3,gold:1},order:0.5d,stress:0.25d,mana:60.0d}}}}', 20, 'neoforge tps', *READ])
again = run('pack-restarted', True, [10, *READ, 20, 'neoforge tps'])
for name, text in (('with', first), ('restarted', again)):
    ours = [l for l in text.splitlines() if re.search(r'vector.?regnum', l, re.I) and re.search(r'WARN|ERROR|FATAL|Exception', l)]
    print(f'-- {name}: lines about this mod with a warning or error: {len(ours)}')
    for l in ours[:40]:
        print('  ', l[:400])
print('-- warnings and errors that appear only with this mod')
for l in sorted(problems(first) - problems(plain))[:60]:
    print('  ', l)
