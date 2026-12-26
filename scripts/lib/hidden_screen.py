"""A private screen for a test client on NixOS: its picture, its keys and its pointer.

Xvfb draws in software. gpu=True starts a second KWin without any output, in its own session bus, runtime and settings
directories, and its Xwayland then draws with the real graphics card. Neither shows on the desktop or takes its input.
"""
import ctypes, fcntl, glob, os, struct, subprocess, time


def library(name):
    try:
        return ctypes.CDLL(name, mode=ctypes.RTLD_GLOBAL)
    except OSError:
        pass  # NixOS has no common place for them
    for root in ('/run/current-system', '/etc/profiles/per-user/iank'):
        paths = subprocess.run(['nix-store', '-qR', root], capture_output=True, text=True).stdout.split()
        for path in paths:
            for found in glob.glob(f'{path}/lib/{name}'):
                return ctypes.CDLL(found, mode=ctypes.RTLD_GLOBAL)
    raise SystemExit(f'{name} is not part of this system')


class Image(ctypes.Structure):
    _fields_ = [('width', ctypes.c_int), ('height', ctypes.c_int), ('xoffset', ctypes.c_int), ('format', ctypes.c_int),
                ('data', ctypes.c_void_p), ('byte_order', ctypes.c_int), ('bitmap_unit', ctypes.c_int), ('bitmap_bit_order', ctypes.c_int),
                ('bitmap_pad', ctypes.c_int), ('depth', ctypes.c_int), ('bytes_per_line', ctypes.c_int), ('bits_per_pixel', ctypes.c_int)]


class Shared(ctypes.Structure):
    _fields_ = [('segment', ctypes.c_ulong), ('id', ctypes.c_int), ('address', ctypes.c_void_p), ('read_only', ctypes.c_int)]


class Attributes(ctypes.Structure):
    _fields_ = [('x', ctypes.c_int), ('y', ctypes.c_int), ('width', ctypes.c_int), ('height', ctypes.c_int), ('border', ctypes.c_int), ('depth', ctypes.c_int),
                ('visual', ctypes.c_void_p), ('rest', ctypes.c_byte * 256)]


class Libraries:
    def __init__(self):
        self.x11, self.xtst, self.composite = library('libX11.so.6'), library('libXtst.so.6'), library('libXcomposite.so.1')
        self.xext, self.c = library('libXext.so.6'), ctypes.CDLL(None, use_errno=True)
        self.xext.XShmCreateImage.restype = ctypes.POINTER(Image)
        self.xext.XShmCreateImage.argtypes = [ctypes.c_void_p, ctypes.c_void_p, ctypes.c_uint, ctypes.c_int, ctypes.c_void_p, ctypes.POINTER(Shared), ctypes.c_uint, ctypes.c_uint]
        self.xext.XShmGetImage.argtypes = [ctypes.c_void_p, ctypes.c_ulong, ctypes.POINTER(Image), ctypes.c_int, ctypes.c_int, ctypes.c_ulong]
        self.xext.XShmAttach.argtypes = self.xext.XShmDetach.argtypes = [ctypes.c_void_p, ctypes.POINTER(Shared)]
        self.c.shmat.restype = ctypes.c_void_p
        self.c.shmat.argtypes, self.c.shmdt.argtypes = [ctypes.c_int, ctypes.c_void_p, ctypes.c_int], [ctypes.c_void_p]
        for call in (self.composite.XCompositeRedirectWindow, self.composite.XCompositeUnredirectWindow):
            call.argtypes = [ctypes.c_void_p, ctypes.c_ulong, ctypes.c_int]
        x = self.x11
        x.XOpenDisplay.restype = ctypes.c_void_p
        x.XStringToKeysym.restype = ctypes.c_ulong
        x.XKeysymToKeycode.argtypes = [ctypes.c_void_p, ctypes.c_ulong]
        x.XkbKeycodeToKeysym.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_int, ctypes.c_int]
        x.XkbKeycodeToKeysym.restype = ctypes.c_ulong
        x.XDefaultRootWindow.restype = ctypes.c_ulong
        x.XDestroyImage.argtypes = [ctypes.POINTER(Image)]
        x.XGetImage.restype = ctypes.POINTER(Image)
        x.XGetImage.argtypes = [ctypes.c_void_p, ctypes.c_ulong, ctypes.c_int, ctypes.c_int, ctypes.c_uint, ctypes.c_uint, ctypes.c_ulong, ctypes.c_int]


class Screen:
    def __init__(self, libraries, width, height, folder, env, started, gpu=False):
        """env gets what a client needs to draw here. started gets the processes to end afterwards."""
        self.x11, self.xtst, self.composite, self.xext, self.c = libraries.x11, libraries.xtst, libraries.composite, libraries.xext, libraries.c
        self.last = None
        self.width, self.height, self.folder, self.gpu = width, height, folder, gpu
        self.env = {'XDG_SESSION_TYPE': 'x11', 'ALSOFT_DRIVERS': 'null', '__GLX_VENDOR_LIBRARY_NAME': 'mesa'}
        folder.mkdir(parents=True, exist_ok=True)
        self._kwin(env, started) if gpu else self._xvfb(env, started)
        if gpu:
            os.environ['XAUTHORITY'] = self.env['XAUTHORITY']
        for _ in range(50):
            # A new screen may not answer at once while other games are starting.
            self.display = ctypes.c_void_p(self.x11.XOpenDisplay(self.env['DISPLAY'].encode()))
            if self.display.value:
                break
            time.sleep(.2)
        if not self.display.value:
            raise SystemExit('cannot reach the private display')

    def _xvfb(self, env, started):
        read, write = os.pipe()
        started.append(subprocess.Popen(
            ['Xvfb', '-displayfd', str(write), '-screen', '0', f'{self.width}x{self.height}x24', '-nolisten', 'tcp', '-fbdir', str(self.folder)],
            pass_fds=[write], stdout=subprocess.DEVNULL, stderr=open(self.folder / 'xvfb.log', 'w'), env=env))
        os.close(write)
        # The number and the end of its line can come one after the other, and Xvfb gives up when nobody reads the second.
        number = b''
        while not number.endswith(b'\n') and (more := os.read(read, 16)):
            number += more
        number = number.decode().strip()
        os.close(read)
        if not number:
            raise SystemExit('Xvfb did not start')
        self.env.update(DISPLAY=f':{number}', LIBGL_ALWAYS_SOFTWARE='1')

    def _kwin(self, env, started):
        dirs = {name: self.folder / name for name in ('runtime', 'config', 'cache', 'data', 'state')}
        for d in dirs.values():
            d.mkdir(mode=0o700, exist_ok=True)
        told = self.folder / 'display'
        told.unlink(missing_ok=True)
        tell = self.folder / 'tell.sh'
        tell.write_text(f'#!/bin/sh\necho "$DISPLAY $XAUTHORITY" > "{told}.new"; mv "{told}.new" "{told}"; exec sleep infinity\n')
        tell.chmod(0o700)
        # No borders, no locking, no first look at the desktop's own settings.
        (dirs['config'] / 'kwinrulesrc').write_text('[General]\ncount=1\nrules=1\n[1]\nDescription=all\nnoborder=true\nnoborderrule=2\nwmclassmatch=0\n')
        # Xwayland passes test keys on to KWin, which asks for permission first. Nobody can answer in here.
        (dirs['config'] / 'kwinrc').write_text('[Xwayland]\nXwaylandEisNoPrompt=true\n')
        session = {k: v for k, v in env.items() if k not in ('DBUS_SESSION_BUS_ADDRESS', 'WAYLAND_DISPLAY', 'DISPLAY', 'XAUTHORITY')}
        session.update(XDG_RUNTIME_DIR=str(dirs['runtime']), XDG_CONFIG_HOME=str(dirs['config']), XDG_CACHE_HOME=str(dirs['cache']),
                       XDG_DATA_HOME=str(dirs['data']), XDG_STATE_HOME=str(dirs['state']), QT_LOGGING_RULES='*.debug=false')
        started.append(subprocess.Popen(
            ['dbus-run-session', '--', '/run/current-system/sw/bin/kwin_wayland', '--virtual', '--width', str(self.width), '--height', str(self.height),
             '--xwayland', '--no-lockscreen', '--no-global-shortcuts', '--no-kactivities', '--socket', 'vr-test',
             str(tell)],
            stdout=open(self.folder / 'kwin.log', 'w'), stderr=subprocess.STDOUT, env=session, cwd=self.folder))
        for _ in range(100):
            if told.is_file():
                break
            time.sleep(.2)
        else:
            raise SystemExit(f'KWin did not start, see {self.folder}/kwin.log')
        display, _, authority = told.read_text().strip().partition(' ')
        # Without a name of its own, X would open the desktop's screen.
        if not display.startswith(':') or display == os.environ.get('DISPLAY'):
            raise SystemExit(f'KWin gave no screen of its own, see {self.folder}/kwin.log')
        self.env.update(DISPLAY=display, XAUTHORITY=authority)

    def _kids(self, window):
        root, parent, kids, count = ctypes.c_ulong(), ctypes.c_ulong(), ctypes.POINTER(ctypes.c_ulong)(), ctypes.c_uint()
        self.x11.XQueryTree(self.display, ctypes.c_ulong(window), ctypes.byref(root), ctypes.byref(parent), ctypes.byref(kids), ctypes.byref(count))
        return [kids[i] for i in range(count.value)]

    def _size(self, window):
        r, x, y, w, h, b, d = ctypes.c_ulong(), ctypes.c_int(), ctypes.c_int(), ctypes.c_uint(), ctypes.c_uint(), ctypes.c_uint(), ctypes.c_uint()
        self.x11.XGetGeometry(self.display, ctypes.c_ulong(window), *map(ctypes.byref, (r, x, y, w, h, b, d)))
        return w.value, h.value

    def _titled(self, window):
        name = ctypes.c_char_p()
        self.x11.XFetchName(self.display, ctypes.c_ulong(window), ctypes.byref(name))
        if (name.value or b'').startswith(b'Minecraft'):
            return window
        return next((found for kid in self._kids(window) if (found := self._titled(kid))), None)

    def window(self):
        """The game's window. A window manager may have put it inside others."""
        root = self.x11.XDefaultRootWindow(self.display)
        found = self._titled(root) if self.gpu else max(self._kids(root), key=lambda w: self._size(w)[0] * self._size(w)[1], default=None)
        if found is None:
            raise SystemExit('no Minecraft window')
        return found

    def focus(self):
        self.x11.XSetInputFocus(self.display, ctypes.c_ulong(self.window()), 1, 0)
        self.x11.XSync(self.display, 0)

    def press(self, code, down):
        self.xtst.XTestFakeKeyEvent(self.display, code, down, 0)
        self.x11.XFlush(self.display)

    def named(self, name):
        return self.x11.XStringToKeysym(name.encode())

    def hold(self, name, down):
        self.press(self.x11.XKeysymToKeycode(self.display, self.named(name)), down)

    def key(self, sym, seconds=.05):
        code = self.x11.XKeysymToKeycode(self.display, sym)
        if not code:
            raise SystemExit(f'no key for {sym:#x}')
        shift = self.x11.XkbKeycodeToKeysym(self.display, code, 0, 0) != sym
        if shift:
            self.hold('Shift_L', 1)
        self.press(code, 1)
        time.sleep(seconds)
        self.press(code, 0)
        if shift:
            self.hold('Shift_L', 0)
        time.sleep(.02)

    def button(self, number, hold=.1):
        for down in (1, 0):
            self.xtst.XTestFakeButtonEvent(self.display, number, down, 0)
            self.x11.XFlush(self.display)
            time.sleep(hold * down)

    def turn(self, dx, dy):
        self.xtst.XTestFakeRelativeMotionEvent(self.display, dx, dy, 0)
        self.x11.XFlush(self.display)

    def point(self, x, y):
        self.xtst.XTestFakeMotionEvent(self.display, -1, x, y, 0)
        self.x11.XFlush(self.display)

    def _pixels(self, window, w, h):
        image = self.x11.XGetImage(self.display, window, 0, 0, w, h, 0xffffffff, 2)
        if not image:
            raise SystemExit('no picture of the window')
        line = image.contents.bytes_per_line
        pixels = ctypes.string_at(image.contents.data, line * h)
        self.x11.XDestroyImage(image)
        return line, pixels

    def shot(self, path):
        if self.gpu:
            window = self.window()
            w, h = self._size(window)
            # A full window flips between buffers and X would hand out an old one. A redirected window is copied each frame.
            self.composite.XCompositeRedirectWindow(self.display, window, 0)
            try:
                for _ in range(8):
                    self.x11.XSync(self.display, 0)
                    time.sleep(.1)
                    line, pixels = self._pixels(window, w, h)
                    if pixels != self.last:
                        break
                else:
                    print(f'SCENE same picture as the last one: {path.name}', flush=True)
            finally:
                self.composite.XCompositeUnredirectWindow(self.display, window, 0)
                self.x11.XSync(self.display, 0)
            self.last = pixels
        else:
            raw = (self.folder / 'Xvfb_screen0').read_bytes()
            head = struct.unpack('>25I', raw[:100])
            offset, h, line, colours = head[0], head[5], head[12], head[19]
            start = offset + colours * 12
            pixels = raw[start:start + line * h]
        subprocess.run(['ffmpeg', '-v', 'error', '-y', '-f', 'rawvideo', '-pix_fmt', 'bgr0', '-s', f'{line // 4}x{h}', '-i', '-',
                        '-frames:v', '1', '-pix_fmt', 'rgb24', str(path)], input=pixels, check=True)

    def record(self, path, seconds, fps=60, begun=None):
        """Films the game's window in real time. Calls begun at the first picture and returns how many pictures came too late and were repeated."""
        d, window, info = self.display, self.window(), Attributes()
        self.x11.XGetWindowAttributes(d, ctypes.c_ulong(window), ctypes.byref(info))
        w, h, shared = info.width, info.height, Shared()
        self.composite.XCompositeRedirectWindow(d, window, 0)
        image = self.xext.XShmCreateImage(d, info.visual, info.depth, 2, None, ctypes.byref(shared), w, h)
        size = image.contents.bytes_per_line * h
        shared.id = self.c.shmget(0, ctypes.c_size_t(size), 0o1600)
        shared.address = self.c.shmat(shared.id, None, 0)
        image.contents.data = shared.address
        self.xext.XShmAttach(d, ctypes.byref(shared))
        self.x11.XSync(d, 0)
        self.c.shmctl(shared.id, 0, None)
        ffmpeg = subprocess.Popen(['ffmpeg', '-v', 'error', '-y', '-f', 'rawvideo', '-pix_fmt', 'bgr0', '-s', f'{image.contents.bytes_per_line // 4}x{h}', '-r', str(fps), '-i', '-',
                                   '-c:v', 'libx264', '-preset', 'ultrafast', '-crf', '10', '-pix_fmt', 'yuv444p', str(path)], stdin=subprocess.PIPE)
        fcntl.fcntl(ffmpeg.stdin, 1031, 1 << 20)
        pixels = (ctypes.c_char * size).from_address(shared.address)
        late, written, total = 0, 0, round(seconds * fps)
        try:
            time.sleep(.3)
            start = time.monotonic()
            if begun:
                begun()
            while written < total:
                if (early := start + written / fps - time.monotonic()) > 0:
                    time.sleep(early)
                self.xext.XShmGetImage(d, window, image, 0, 0, 0xffffffff)
                due = min(total, max(written + 1, int((time.monotonic() - start) * fps)))
                late += due - written - 1
                for _ in range(due - written):
                    ffmpeg.stdin.write(pixels)
                written = due
        finally:
            ffmpeg.stdin.close()
            ffmpeg.wait()
            self.xext.XShmDetach(d, ctypes.byref(shared))
            self.composite.XCompositeUnredirectWindow(d, window, 0)
            self.x11.XSync(d, 0)
            self.c.shmdt(shared.address)
        return late
