"""Run a Gradle smoke task on a private Windows desktop with OpenAL Soft's null output."""
import ctypes as ct
from ctypes import wintypes as w
import msvcrt
import os
from pathlib import Path
import subprocess
import sys
import uuid

ROOT = Path(__file__).resolve().parents[1]
user = ct.WinDLL("user32", use_last_error=True)
kernel = ct.WinDLL("kernel32", use_last_error=True)


class Startup(ct.Structure):
    _fields_ = [("size", w.DWORD), ("reserved", w.LPWSTR), ("desktop", w.LPWSTR),
                ("title", w.LPWSTR), ("coords", w.DWORD * 7), ("flags", w.DWORD),
                ("show", w.WORD), ("padding", w.WORD), ("extra", w.LPVOID),
                ("stdin", w.HANDLE), ("stdout", w.HANDLE), ("stderr", w.HANDLE)]


class Process(ct.Structure):
    _fields_ = [("process", w.HANDLE), ("thread", w.HANDLE), ("pid", w.DWORD), ("tid", w.DWORD)]


def bind(func, result, *args):
    func.restype, func.argtypes = result, args
    return func


def checked(value):
    if not value:
        raise ct.WinError(ct.get_last_error())
    return value


create = bind(user.CreateDesktopW, w.HANDLE, w.LPCWSTR, w.LPCWSTR, w.LPVOID, w.DWORD, w.DWORD, w.LPVOID)
open_input = bind(user.OpenInputDesktop, w.HANDLE, w.DWORD, w.BOOL, w.DWORD)
get_info = bind(user.GetUserObjectInformationW, w.BOOL, w.HANDLE, ct.c_int, w.LPVOID, w.DWORD, w.LPVOID)
close = bind(user.CloseDesktop, w.BOOL, w.HANDLE)
launch = bind(kernel.CreateProcessW, w.BOOL, w.LPCWSTR, w.LPWSTR, w.LPVOID, w.LPVOID,
              w.BOOL, w.DWORD, w.LPVOID, w.LPCWSTR, ct.POINTER(Startup), ct.POINTER(Process))
wait = bind(kernel.WaitForSingleObject, w.DWORD, w.HANDLE, w.DWORD)
status = bind(kernel.GetExitCodeProcess, w.BOOL, w.HANDLE, ct.POINTER(w.DWORD))
release = bind(kernel.CloseHandle, w.BOOL, w.HANDLE)


def input_name():
    desk = checked(open_input(0, False, 1))  # DESKTOP_READOBJECTS
    try:
        name = ct.create_unicode_buffer(256)
        checked(get_info(desk, 2, name, ct.sizeof(name), None))
        return name.value
    finally:
        close(desk)


def run(args):
    if not args or any(a.startswith("--daemon") or a.startswith("--foreground") for a in args):
        raise SystemExit("Usage: python scripts/run_smoke.py :rescue:runWhiteSmokeClient -PbingtangReview=true")
    java = Path(os.environ.get("JAVA_HOME", r"C:\Program Files\Java\jdk-21")) / "bin/java.exe"
    if not java.is_file():
        raise SystemExit("Set JAVA_HOME to JDK 21.")
    # No user audio settings, desktop switches, focus commands or simulated OS input.
    os.environ["ALSOFT_DRIVERS"] = "null"
    os.environ["JAVA_HOME"] = str(java.parent.parent)
    before = input_name()
    name = "CubeSmoke-" + uuid.uuid4().hex
    desk = checked(create(name, None, None, 0, 0x10000000, None))
    try:
        log = ROOT / "runs" / (name + ".log")
        log.parent.mkdir(exist_ok=True)
        print(f"Input desktop: {before}. Private desktop: {name}. Log: {log}", flush=True)
        cmd = [str(java), "-jar", "gradle/wrapper/gradle-wrapper.jar", "--no-daemon", "--offline",
               "--console=plain", "-PiceBackground=true", *args]
        si, pi = Startup(), Process()
        si.size, si.desktop, si.flags = ct.sizeof(si), name, 0x101  # USESHOWWINDOW (hidden) + USESTDHANDLES
        with open(os.devnull, "rb") as data, log.open("wb") as out:
            si.stdin = msvcrt.get_osfhandle(data.fileno())
            si.stdout = si.stderr = msvcrt.get_osfhandle(out.fileno())
            for handle in (si.stdin, si.stdout):
                os.set_handle_inheritable(handle, True)
            checked(launch(str(java), ct.create_unicode_buffer(subprocess.list2cmdline(cmd)),
                           None, None, True, subprocess.CREATE_NO_WINDOW, None, str(ROOT), ct.byref(si), ct.byref(pi)))
        release(pi.thread)
        try:
            if wait(pi.process, 0xFFFFFFFF) != 0:
                raise ct.WinError(ct.get_last_error())
            code = w.DWORD()
            checked(status(pi.process, ct.byref(code)))
        finally:
            release(pi.process)
        after = input_name()
        print(f"Input desktop after run: {after}. Gradle exit: {code.value}")
        if before != after:
            raise SystemExit("Input desktop changed during the run. Inspect the session.")
        return code.value
    finally:
        close(desk)


if __name__ == "__main__":
    sys.exit(run(sys.argv[1:]))
