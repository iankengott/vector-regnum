#!/usr/bin/env python3
"""Send bounded inspection input to the one guarded Hermes Minecraft window."""
import argparse
import ctypes
import ctypes.util
import getpass
import os
from pathlib import Path
import re
import shutil
import socket
import subprocess
import time

ROOT = Path(__file__).resolve().parent.parent


def output(*args):
    return subprocess.check_output(args, text=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest='action', required=True)
    key = sub.add_parser('key')
    key.add_argument('name', choices=['Escape', 'Return', 'BackSpace', 'Page_Up', 'Page_Down', 'Home', 'End', 'F1', 'F2', 'F3', 'F5', 'F11',
                                    'Up', 'Down', 'Left', 'Right', 'Delete', 'Ctrl+z', 'Ctrl+f', 'Shift+Return', 'Shift+Tab',
                                    'minus', 'equal', '0', 'e', 'v', 'k', 'o', 'l', 't', 'j', 'g', 'Shift+g', 'Tab', 'space', 'w', 'a', 's', 'd', 'q',
                                    '1', '2', '3', '4', '5', '6', '7', '8', '9'])
    sub.add_parser('use-held', help='right click at the verified Minecraft crosshair without moving the cursor')
    crouch = sub.add_parser('crouch', help='hold sneak for up to five seconds')
    crouch.add_argument('seconds', type=float)
    crouch.add_argument('--use', action='store_true', help='right click once while sneaking')
    mine = sub.add_parser('mine', help='hold attack at the crosshair for up to five seconds')
    mine.add_argument('seconds', type=float)
    text = sub.add_parser('text')
    text.add_argument('value')
    text.add_argument('--clear', action='store_true', help='select and replace the current input')
    click = sub.add_parser('click')
    click.add_argument('x', type=int)
    click.add_argument('y', type=int)
    click.add_argument('--button', type=int, choices=(1, 3), default=1)
    hover = sub.add_parser('hover', help='place the pointer inside the window without a click')
    wheel = sub.add_parser('wheel', help='turn the wheel at a point, up for a positive count')
    drag = sub.add_parser('drag', help='press at one point and let go at another')
    for each in (hover, wheel, drag):
        each.add_argument('x', type=int)
        each.add_argument('y', type=int)
    wheel.add_argument('notches', type=int)
    drag.add_argument('to_x', type=int)
    drag.add_argument('to_y', type=int)
    move = sub.add_parser('move')
    move.add_argument('dx', type=int)
    move.add_argument('dy', type=int)
    args = parser.parse_args()
    if socket.gethostname() != 'ian-kengott-GF63-Thin-11SC' or getpass.getuser() != 'ian-kengott':
        raise SystemExit('UI input is Hermes-only')
    marker = ROOT / '.vector-regnum-hermes-worktree'
    if marker.is_symlink() or marker.read_text().strip() != 'vector-regnum-hermes-worktree-v1':
        raise SystemExit('guarded mirror marker mismatch')
    profile = os.environ.get('VR_TEST_PROFILE', 'default')
    trial = None
    if profile == 'alpha-upgrade':
        name = os.environ.get('VR_UPGRADE_TRIAL', '')
        if not re.fullmatch(r'alpha-upgrade\.[A-Za-z0-9]{8}', name):
            raise SystemExit('expected the disposable alpha upgrade directory name')
        trial = ROOT / 'run' / name
        if trial.resolve(strict=True) != trial or not (trial / 'before/player.dat').is_file():
            raise SystemExit('missing or unsafe upgrade snapshot')
    elif profile in ('pack-client', 'alpha-chain'):
        trial = ROOT / 'run' / {'pack-client': 'pack-client-trial'}.get(profile, profile)
        if trial.resolve(strict=True) != trial or not (trial / 'launcher/client.args').is_file():
            raise SystemExit('missing or unsafe pack client trial')
    elif profile not in ('default', 'priority28-pack'):
        raise SystemExit('unexpected test profile')
    client_cgroup = None
    for side, task in (('client', 'runClient'), ('server', 'runServer')):
        unit = f'vector-regnum-dev-{side}.service'
        subprocess.run(['systemctl', '--user', 'is-active', '--quiet', unit], check=True)
        command = output('systemctl', '--user', 'show', unit, '--property=ExecStart', '--value')
        if trial:
            workdir = output('systemctl', '--user', 'show', unit, '-p', 'WorkingDirectory', '--value').strip()
            argument = (trial / 'launcher/client.args' if side == 'client'
                        else trial / 'server/libraries/net/neoforged/neoforge/21.1.248/unix_args.txt')
            runtime = Path('/usr/lib/jvm/java-21-openjdk-amd64/bin/java')
            if side == 'client' and (trial / 'jre/bin/java').is_file():
                runtime = trial / 'jre/bin/java'
            owned = (workdir == str(trial / side) and f'path={runtime} ' in command
                     and '@' + str(argument) in command)
        elif profile == 'default':
            owned = str(ROOT / 'gradlew') in command and task in command
        else:
            argument = (ROOT / 'run/priority28-pack-launcher/client.args' if side == 'client'
                        else ROOT / 'run/priority28-pack-server/libraries/net/neoforged/neoforge/21.1.248/unix_args.txt')
            owned = ('/usr/lib/jvm/java-21-openjdk-amd64/bin/java' in command
                     and '@' + str(argument) in command)
        if not owned:
            raise SystemExit(f'refusing unexpected unit command: {unit}')
        if side == 'client':
            client_cgroup = output('systemctl', '--user', 'show', unit,
                                   '--property=ControlGroup', '--value').strip()
            if (not client_cgroup.startswith('/')
                    or client_cgroup.split('/')[-1] != unit):
                raise SystemExit('expected the exact owned client control group')
    listener = output('ss', '-H', '-ltn', 'sport = :25575')
    subprocess.run([str(ROOT / 'scripts/check-dev-listener.sh'), '25575'],
                   input=listener, text=True, check=True, stdout=subprocess.DEVNULL)
    env = dict(line.split('=', 1) for line in output('systemctl', '--user', 'show-environment').splitlines()
               if '=' in line)
    if env.get('DISPLAY') != ':0' or env.get('WAYLAND_DISPLAY') != 'wayland-0':
        raise SystemExit('Hermes desktop display does not match the development launcher')
    os.environ['DISPLAY'] = env['DISPLAY']
    authority = env.get('XAUTHORITY')
    if authority:
        path = Path(authority)
        if not path.is_file() or path.stat().st_uid != os.getuid() or not os.access(path, os.R_OK):
            raise SystemExit('Hermes session X authority is not readable and owned')
        os.environ['XAUTHORITY'] = authority
    else:
        # Xlib uses the logged-in owner's normal authority when the compositor
        # does not set an override. Never inherit an SSH caller's override.
        os.environ.pop('XAUTHORITY', None)
    windows = output('xprop', '-root', '_NET_CLIENT_LIST')
    candidates = []
    for window in re.findall(r'0x[0-9a-fA-F]+', windows):
        identity = output('xprop', '-id', window, '_NET_WM_NAME', 'WM_CLASS')
        if ('WM_CLASS(STRING) = "Minecraft* 1.21.1", "Minecraft* 1.21.1"' in identity
                and any(title in identity for title in (
                    'Multiplayer (3rd-party Server)', 'Multijugador (servidor de terceros)'))):
            candidates.append(window)
    if len(candidates) != 1:
        raise SystemExit(f'expected one guarded Minecraft window, found {len(candidates)}')
    window = candidates[0]

    def owned_pid():
        line = output('xprop', '-id', window, '_NET_WM_PID').strip()
        match = re.fullmatch(r'_NET_WM_PID\(CARDINAL\) = ([1-9][0-9]*)', line)
        if not match:
            raise SystemExit('the Minecraft window has no verifiable process ID')
        pid = int(match[1])
        try:
            memberships = Path(f'/proc/{pid}/cgroup').read_text().splitlines()
            if Path(f'/proc/{pid}').stat().st_uid != os.getuid():
                raise SystemExit('the Minecraft window is not owned by the Hermes user')
        except OSError as exc:
            raise SystemExit('the Minecraft window process is no longer reachable') from exc
        # On Hermes the unified hierarchy begins with 0::. Accept the unit's
        # exact ControlGroup or a descendant, never a substring-only match.
        if not any(row.startswith('0::') and
                   (row[3:] == client_cgroup or row[3:].startswith(client_cgroup + '/'))
                   for row in memberships):
            raise SystemExit('the Minecraft window process is outside the owned client unit')
        return pid

    pid = owned_pid()

    def require_focused():
        active = output('xprop', '-root', '_NET_ACTIVE_WINDOW').strip()
        match = re.fullmatch(r'_NET_ACTIVE_WINDOW\(WINDOW\): window id # (0x[0-9a-fA-F]+)', active)
        if not match or int(match[1], 16) != int(window, 16) or owned_pid() != pid:
            raise SystemExit('refusing input: the exact owned Minecraft client is not focused')

    if shutil.which('wmctrl'):
        subprocess.run(['wmctrl', '-ia', window], check=True)
        time.sleep(0.3)
    # Without a window manager helper, only an already-focused game is safe.
    require_focused()
    x11 = ctypes.CDLL(ctypes.util.find_library('X11'))
    xtst = ctypes.CDLL(ctypes.util.find_library('Xtst'))
    x11.XOpenDisplay.restype = ctypes.c_void_p
    x11.XOpenDisplay.argtypes = [ctypes.c_char_p]
    x11.XStringToKeysym.restype = ctypes.c_ulong
    x11.XStringToKeysym.argtypes = [ctypes.c_char_p]
    x11.XKeysymToKeycode.restype = ctypes.c_uint
    x11.XKeysymToKeycode.argtypes = [ctypes.c_void_p, ctypes.c_ulong]
    x11.XFlush.argtypes = [ctypes.c_void_p]
    x11.XCloseDisplay.argtypes = [ctypes.c_void_p]
    xtst.XTestFakeKeyEvent.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_int, ctypes.c_ulong]
    xtst.XTestFakeMotionEvent.argtypes = [ctypes.c_void_p, ctypes.c_int, ctypes.c_int, ctypes.c_int, ctypes.c_ulong]
    xtst.XTestFakeRelativeMotionEvent.argtypes = [ctypes.c_void_p, ctypes.c_int, ctypes.c_int, ctypes.c_ulong]
    xtst.XTestFakeButtonEvent.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_int, ctypes.c_ulong]
    display = x11.XOpenDisplay(None)
    if not display:
        raise SystemExit('could not open the Hermes Xwayland display')
    def code(name):
        value = x11.XKeysymToKeycode(display, x11.XStringToKeysym(name.encode('ascii')))
        if not value:
            raise ValueError(f'unsupported key {name}')
        return value
    def press(name, shift=False, control=False):
        require_focused()
        keycode = code(name)
        if control:
            xtst.XTestFakeKeyEvent(display, code('Control_L'), 1, 0)
        if shift:
            xtst.XTestFakeKeyEvent(display, code('Shift_L'), 1, 0)
        xtst.XTestFakeKeyEvent(display, keycode, 1, 0)
        x11.XFlush(display)
        time.sleep(0.08)
        xtst.XTestFakeKeyEvent(display, keycode, 0, 0)
        if shift:
            xtst.XTestFakeKeyEvent(display, code('Shift_L'), 0, 0)
        if control:
            xtst.XTestFakeKeyEvent(display, code('Control_L'), 0, 0)
        x11.XFlush(display)
        time.sleep(0.12)
    try:
        if args.action == 'key':
            held, _, name = args.name.rpartition('+')
            press(name, shift=held == 'Shift', control=held == 'Ctrl')
        elif args.action == 'text':
            if len(args.value) > 256 or not re.fullmatch(r'[A-Za-z0-9 /_.:\-]+', args.value):
                raise ValueError('inspection text accepts at most 256 plain command/search characters')
            if args.clear:
                press('a', control=True)
            names = {' ': 'space', '/': 'slash', '_': 'underscore', '.': 'period',
                     ':': 'colon', '-': 'minus'}
            for char in args.value:
                press(names.get(char, char.lower()), char.isupper() or char in '_:')
        elif args.action == 'use-held':
            require_focused()
            xtst.XTestFakeButtonEvent(display, 3, 1, 0)
            x11.XFlush(display)
            try:
                time.sleep(0.08)
            finally:
                xtst.XTestFakeButtonEvent(display, 3, 0, 0)
                x11.XFlush(display)
        elif args.action == 'crouch':
            if not .2 <= args.seconds <= 5:
                raise ValueError('sneaking is limited to five seconds')
            require_focused()
            xtst.XTestFakeKeyEvent(display, code('Shift_L'), 1, 0)
            x11.XFlush(display)
            try:
                time.sleep(args.seconds / 2)
                if args.use:
                    require_focused()
                    xtst.XTestFakeButtonEvent(display, 3, 1, 0)
                    x11.XFlush(display)
                    time.sleep(0.08)
                    xtst.XTestFakeButtonEvent(display, 3, 0, 0)
                    x11.XFlush(display)
                time.sleep(args.seconds / 2)
            finally:
                xtst.XTestFakeKeyEvent(display, code('Shift_L'), 0, 0)
                x11.XFlush(display)
        elif args.action == 'mine':
            if not .1 <= args.seconds <= 5:
                raise ValueError('mining is limited to five seconds')
            require_focused()
            xtst.XTestFakeButtonEvent(display, 1, 1, 0)
            x11.XFlush(display)
            try:
                time.sleep(args.seconds)
            finally:
                xtst.XTestFakeButtonEvent(display, 1, 0, 0)
                x11.XFlush(display)
        elif args.action == 'move':
            if abs(args.dx) > 400 or abs(args.dy) > 400:
                raise ValueError('relative inspection movement is limited to 400 pixels per axis')
            require_focused()
            # Minecraft discards its first mouse delta after regaining focus.
            xtst.XTestFakeRelativeMotionEvent(display, 1, 0, 0)
            x11.XFlush(display)
            time.sleep(0.15)
            require_focused()
            xtst.XTestFakeRelativeMotionEvent(display, args.dx, args.dy, 0)
            x11.XFlush(display)
        else:
            info = output('xwininfo', '-id', window)
            def value(label):
                return int(re.search(rf'{label}:\s*(-?\d+)', info).group(1))
            def point(px, py):
                if not 0 <= px < value('Width') or not 0 <= py < value('Height'):
                    raise ValueError('the point lies outside Minecraft')
                require_focused()
                xtst.XTestFakeMotionEvent(display, -1, value('Absolute upper-left X') + px,
                                          value('Absolute upper-left Y') + py, 0)
                x11.XFlush(display)
                time.sleep(0.05)
                require_focused()
            def button(number, down):
                xtst.XTestFakeButtonEvent(display, number, down, 0)
                x11.XFlush(display)
            point(args.x, args.y)
            if args.action == 'click':
                button(args.button, 1)
                time.sleep(0.08)
                button(args.button, 0)
            elif args.action == 'wheel':
                if not 1 <= abs(args.notches) <= 20:
                    raise ValueError('the wheel turns by one to twenty notches')
                for _ in range(abs(args.notches)):
                    button(4 if args.notches > 0 else 5, 1)
                    button(4 if args.notches > 0 else 5, 0)
                    time.sleep(0.05)
            elif args.action == 'drag':
                button(1, 1)
                try:
                    for step in range(1, 9):
                        point(args.x + (args.to_x - args.x) * step // 8, args.y + (args.to_y - args.y) * step // 8)
                finally:
                    button(1, 0)
        print(f'HERMES_UI_OK window={window} action={args.action}')
    finally:
        x11.XCloseDisplay(display)


if __name__ == '__main__':
    main()
