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
    key.add_argument('name', choices=['Escape', 'Return', 'BackSpace', 'F1', 'F2', 'F3', 'F5', 'F11',
                                    'e', 'v', 'k', 'o', 'l', 't', 'j', 'g', 'Shift+g', 'Tab', 'space', 'w', 'a', 's', 'd', 'q',
                                    '1', '2', '3', '4', '5', '6', '7', '8', '9'])
    sub.add_parser('use-held', help='right click at the verified Minecraft crosshair without moving the cursor')
    text = sub.add_parser('text')
    text.add_argument('value')
    text.add_argument('--clear', action='store_true', help='select and replace the current input')
    click = sub.add_parser('click')
    click.add_argument('x', type=int)
    click.add_argument('y', type=int)
    click.add_argument('--button', type=int, choices=(1, 3), default=1)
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
    if profile not in ('default', 'priority28-pack'):
        raise SystemExit('unexpected test profile')
    client_cgroup = None
    for side, task in (('client', 'runClient'), ('server', 'runServer')):
        unit = f'vector-regnum-dev-{side}.service'
        subprocess.run(['systemctl', '--user', 'is-active', '--quiet', unit], check=True)
        command = output('systemctl', '--user', 'show', unit, '--property=ExecStart', '--value')
        if profile == 'default':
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
            if args.name == 'Shift+g':
                press('g', shift=True)
            else:
                press(args.name)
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
            if not 0 <= args.x < value('Width') or not 0 <= args.y < value('Height'):
                raise ValueError('click lies outside Minecraft')
            x = value('Absolute upper-left X') + args.x
            y = value('Absolute upper-left Y') + args.y
            require_focused()
            xtst.XTestFakeMotionEvent(display, -1, x, y, 0)
            x11.XFlush(display)
            require_focused()
            xtst.XTestFakeButtonEvent(display, args.button, 1, 0)
            x11.XFlush(display)
            time.sleep(0.08)
            xtst.XTestFakeButtonEvent(display, args.button, 0, 0)
            x11.XFlush(display)
        print(f'HERMES_UI_OK window={window} action={args.action}')
    finally:
        x11.XCloseDisplay(display)


if __name__ == '__main__':
    main()
