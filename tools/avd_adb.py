#!/usr/bin/env python3
"""Wrapper de laboratorio AVD (V5): TODA chamada adb leva `-s emulator-5554`; aborta se `adb devices` listar serial que nao seja emulator-*.
Nunca usa `adb connect`. So para o AVD os308_t3_71 (ver docs/plans/v4/V5_BACKUP_DIAGNOSTICO.md). Nao e usado em campo."""
from __future__ import annotations

import os
import re
import subprocess
import sys
from pathlib import Path

ADB = str(Path(os.environ.get("LOCALAPPDATA", "")) / "Android" / "Sdk" / "platform-tools" / "adb.exe")
SERIAL = "emulator-5554"


def devices() -> list[str]:
    out = subprocess.run([ADB, "devices"], capture_output=True, text=True, timeout=30).stdout.splitlines()[1:]
    return [l.split()[0] for l in out if l.strip()]


def guard() -> None:
    bad = [d for d in devices() if not d.startswith("emulator-")]
    if bad:
        raise SystemExit("ABORTADO: serial nao-emulador visivel em adb devices: %s" % bad)


FORBIDDEN = ("connect", "disconnect", "tcpip", "-e", "-d", "-H", "-P", "-L", "pair", "mdns")


def cmd(*args: str) -> list[str]:
    """Monta a linha de comando do adb. Levanta ValueError (nunca assert, que some com -O) se QUALQUER elemento de args for proibido
    (connect/disconnect/tcpip/-e/-d/... exatos) ou se o serial nao for emulator-*; o comando final sempre leva `-s emulator-N`."""
    if not args:
        raise ValueError("adb sem argumentos")
    bad = [a for a in args if a in FORBIDDEN]
    if bad:
        raise ValueError("argumento adb proibido no laboratorio AVD: %s" % bad)
    if not re.fullmatch(r"emulator-\d+", SERIAL):
        raise ValueError("SERIAL deve ser emulator-N (atual: %r)" % SERIAL)
    if "-s" in args:
        raise ValueError("-s ja e imposto por cmd(); nao passe -s")
    return [ADB, "-s", SERIAL, *args]


def adb(*args: str, timeout: int = 120, check: bool = False) -> subprocess.CompletedProcess:
    c = cmd(*args)          # valida ANTES de qualquer chamada ao adb (nem `adb devices` roda com argumento proibido)
    guard()
    return subprocess.run(c, capture_output=True, text=True, timeout=timeout, check=check)


def sh(script: str, timeout: int = 120) -> str:
    r = adb("shell", script, timeout=timeout)
    return (r.stdout + r.stderr).replace("\r", "")


def popen_shell(script: str) -> subprocess.Popen:
    c = cmd("shell", script)
    guard()
    return subprocess.Popen(c, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)


if __name__ == "__main__":
    print(sh(" ".join(sys.argv[1:])))
