"""Transporte FALSO de adb para os testes (tests/test_scripts.ps1). NUNCA fala com rede nem com a central.

Ativado por ADB308_ADB_PATH=<este diretório>\\fake_adb.cmd; o cenário vem de FAKE_ADB_SCENARIO (JSON) e o estado
(online/offline, contadores) fica em <cenário>.state.json. Reproduz os modos de falha vistos na sessão real de 2026-11-27:
queda do Wi-Fi no meio de um pull (stderr só com o progresso "[ 72%] ..."), pull que sai 0 com arquivo truncado/vazio/corrompido,
hash remoto que só existe como sha1sum, ls -l/-lR com o formato do toybox.

Cenário (todas as chaves opcionais):
  files:   {"/caminho": {"size": N}}                  conteúdo determinístico derivado do caminho
  pull:    {"/caminho": ["drop","ok"]}                 ação por tentativa (última se repete): ok drop lost short empty corrupt missing
  ls_size: {"/caminho": N}                             tamanho que o `ls` informa (diverge do real => "tamanho errado")
  sha256sum: true|false                                a central de verdade NÃO tem (padrão false); sha1sum sempre existe
  sha1_override: {"/caminho": "<hex>"}                 força o SHA-1 remoto (hash divergente)
  ls_root: "linhas de `ls /`"
  props:   {"ro.product.device": "t3-k2001-nwd"}
  proc_partitions: "texto de /proc/partitions"
  partitions: {"/dev/block/by-name/x": {"size": N, "reads": ["ok","flip"]}}   leituras do dd por chamada: ok flip drop
"""
import hashlib
import json
import os
import re
import sys

SC = os.environ.get("FAKE_ADB_SCENARIO", "")
scn = json.load(open(SC, encoding="utf-8")) if SC and os.path.exists(SC) else {}
ST = SC + ".state.json"
state = json.load(open(ST, encoding="utf-8")) if os.path.exists(ST) else {"offline": False, "calls": {}}


def save():
    json.dump(state, open(ST, "w", encoding="utf-8"))


def content(key, size, flip=False):
    seed = sum(key.encode())
    b = bytearray((i * 31 + seed) % 256 for i in range(size))
    if flip and size > 100:
        b[100] ^= 0xFF
    return bytes(b)


def nth(key):
    n = state["calls"].get(key, 0)
    state["calls"][key] = n + 1
    return n


def err(msg, code=1):
    sys.stderr.write(msg + "\n")
    save()
    sys.exit(code)


def ls_line(path, size):
    return f"-rw-r--r-- 1 root root {size:>9} 2008-08-01 09:00 {path}"


def listing(directory):
    d = directory.rstrip("/")
    groups = {}
    for p, meta in scn.get("files", {}).items():
        if p.startswith(d + "/"):
            parent, name = p.rsplit("/", 1)
            groups.setdefault(parent, []).append((name, scn.get("ls_size", {}).get(p, meta["size"])))
    out = []
    for parent in sorted(groups):
        out.append(f"{parent}:")
        out.append("total 0")
        out += [ls_line(n, s) for n, s in sorted(groups[parent])]
        out.append("")
    return "\n".join(out) + "\n"


def main():
    a = sys.argv[1:]
    if a[:1] == ["-s"]:
        a = a[2:]          # -s <serial> do Adb308
    if not a:
        err("fake_adb: sem argumentos", 2)
    cmd = a[0]
    if cmd in ("connect", "disconnect", "start-server", "version"):
        if cmd == "connect":
            state["offline"] = False
        save()
        print("ok")
        return 0
    if cmd == "devices":
        print("List of devices attached")
        return 0
    if cmd == "get-state":
        if state["offline"]:
            err("error: device offline")
        print("device")
        return 0
    if state["offline"]:
        err("adb: error: failed to get feature set: device 'FAKE:5555' not found")
    if cmd == "pull":
        args = [x for x in a[1:] if x != "-a"]
        remote, local = args[0], args[1]
        acts = scn.get("pull", {}).get(remote, ["ok"])
        act = acts[min(nth("pull:" + remote), len(acts) - 1)]
        size = scn.get("files", {}).get(remote, {}).get("size", 1000)
        if act == "missing":
            err(f"adb: error: remote object '{remote}' does not exist")
        if act == "lost":
            state["offline"] = True
            err("adb: error: failed to get feature set: device 'FAKE:5555' not found")
        data = content(remote, size)
        if act == "drop":
            open(local, "wb").write(data[: int(size * 0.8)])
            state["offline"] = True
            err(f"[ 72%] {remote}")
        if act == "short":
            data = data[: size - 100]
        elif act == "empty":
            data = b""
        elif act == "corrupt":
            data = content(remote, size, flip=True)
        open(local, "wb").write(data)
        save()
        print(f"{remote}: 1 file pulled, 0 skipped. 1.0 MB/s ({len(data)} bytes in 0.010s)")
        return 0
    if cmd == "exec-out":
        c = " ".join(a[1:]).replace(" 2>/dev/null", "")
        m = re.match(r"dd if=(\S+) bs=\d+$", c)
        if not m:
            err("fake_adb: exec-out desconhecido: " + c, 2)
        dev = m.group(1)
        meta = scn.get("partitions", {}).get(dev)
        if not meta:
            err(f"dd: {dev}: No such file or directory")
        reads = meta.get("reads", ["ok"])
        act = reads[min(nth("dd:" + dev), len(reads) - 1)]
        data = content(dev, meta["size"], flip=(act == "flip"))
        if act == "drop":
            sys.stdout.buffer.write(data[: len(data) // 2])
            sys.stdout.buffer.flush()
            state["offline"] = True
            err("adb: error: device offline")
        sys.stdout.buffer.write(data)
        sys.stdout.buffer.flush()
        save()
        return 0
    if cmd == "shell":
        c = " ".join(a[1:])
        for s in (" 2>/dev/null", " 2>&1"):
            if c.endswith(s):
                c = c[: -len(s)]
        t = c.split()
        if t[0] == "getprop" and len(t) == 2:
            print(scn.get("props", {}).get(t[1], ""))
        elif c == "cat /proc/partitions":
            print(scn.get("proc_partitions", ""))
        elif t[0] in ("sha1sum", "sha256sum", "md5sum") and len(t) == 2:
            algo = {"sha1sum": "sha1", "sha256sum": "sha256", "md5sum": "md5"}[t[0]]
            if algo != "sha1" and not (algo == "sha256" and scn.get("sha256sum")):
                err(f"/system/bin/sh: {t[0]}: not found", 127)
            p = t[1]
            if p in scn.get("sha1_override", {}) and algo == "sha1":
                print(f"{scn['sha1_override'][p]}  {p}")
            elif p in scn.get("files", {}):
                print(f"{hashlib.new(algo, content(p, scn['files'][p]['size'])).hexdigest()}  {p}")
            elif p in scn.get("partitions", {}):
                print(f"{hashlib.new(algo, content(p, scn['partitions'][p]['size'])).hexdigest()}  {p}")
            else:
                err(f"{t[0]}: {p}: No such file or directory")
        elif t[:2] == ["ls", "-lR"] and len(t) == 3:
            sys.stdout.write(listing(t[2]))
        elif t[:2] == ["ls", "-l"] and len(t) == 3:
            p = t[2]
            if p in scn.get("files", {}):
                print(ls_line(p, scn.get("ls_size", {}).get(p, scn["files"][p]["size"])))
        elif c == "ls /":
            print(scn.get("ls_root", ""))
        elif t[0] == "find" and len(t) >= 2:
            base = t[1].rstrip("/") + "/"
            for p in sorted(scn.get("files", {})):
                if p.startswith(base):
                    print(p)
        save()
        return 0
    err("fake_adb: subcomando não suportado: " + cmd, 2)


sys.exit(main())
