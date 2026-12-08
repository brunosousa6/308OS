#!/usr/bin/env python3
"""Laboratorio AVD API 25 (V5, fase 2) para tools/legacy_snapshot.sh. SOMENTE AVD os308_t3_71 (emulator-5554) via tools/avd_adb.py.
Escritor sintetico: android/labwriter (br.os308.lab.snapwriter, 3 threads, WAL, esquema TripDbSchema v1). Nunca br.os308.shell nem BD real.
Nenhum dado real: tudo sintetico. Saida: JSON (docs/plans/v4/V5_avd_snapshot_resultado.json). Uso: python tools/avd_snapshot_lab.py <fase> [saida.json]
Fases: positivo | threads | anr | pty | toybox | todas
"""
from __future__ import annotations

import json
import re
import shutil
import sys
import tempfile
import threading
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))
import avd_adb as A  # noqa: E402
import legacy_snapshot_check as chk  # noqa: E402

PKG = "br.os308.lab.snapwriter"
DB = "/data/data/%s/databases/mytrips.db" % PKG
SCRIPT = "/data/local/tmp/legacy_snapshot.sh"
REMOTE = "/data/local/tmp/snaplab"
AM_START = "am start -n %s/.MainActivity >/dev/null 2>&1" % PKG


def tap(timeout: int = 12) -> bool:
    """input tap com limite; False se o `input` do shell ficou bloqueado (injecao sincrona esperando o app parado)."""
    try:
        A.adb("shell", "input tap 320 320", timeout=timeout)
        return True
    except Exception:
        return False


def tap_burst() -> int:
    """6 toques ASSINCRONOS (cada `input tap` em segundo plano; o shell `input` injeta em modo sincrono e bloquearia): modela toque do usuario
    chegando durante a pausa. Retorna quantos foram disparados."""
    A.sh("for i in 1 2 3 4 5 6; do (input tap 320 320 >/dev/null 2>&1 &); sleep 0.4; done", timeout=30)
    return 6


def pid() -> str:
    return A.sh("pidof %s" % PKG).strip()


def ensure_running() -> str:
    p = pid()
    if not p or " " in p:
        A.sh("am force-stop %s; %s; sleep 3" % (PKG, AM_START))
        p = pid()
    return p


def wstate(p: str) -> str:
    out = A.sh("grep State: /proc/%s/status" % p).split()
    return out[1] if len(out) > 1 else "?"


def run_snapshot(name: str, maxf: int = 2, env: str = "", timeout: int = 90) -> dict:
    out = "%s/%s" % (REMOTE, name)
    t0 = time.time()
    txt = A.sh("%s sh %s %s %s %s %d; echo RC=$?" % (env, SCRIPT, PKG, DB, out, maxf), timeout=timeout)
    m = re.search(r"RC=(\d+)", txt)
    return {"rc": int(m.group(1)) if m else -1, "wall_s": round(time.time() - t0, 2), "txt": txt.replace("\n", " | ")[-300:], "remote": out}


def pull_and_check(remote: str, local: Path, **kw) -> dict:
    r = A.adb("pull", remote + "/.", str(local), timeout=120)
    if not (local / "manifest.txt").exists():
        return {"pull": r.stderr.strip()[-200:], "ok": False, "reasons": ["sem manifest.txt"]}
    c = chk.check_snapshot(local, **kw)
    m = chk.parse_manifest(local / "manifest.txt")
    return {"ok": c["ok"], "reasons": c["reasons"][:4], "freeze_ms": m.get("freeze_ms"), "tasks_total": m.get("tasks_total"),
            "tasks_stopped": m.get("tasks_stopped"), "result": m.get("result"), "wal_size": m.get("copy.wal.size"),
            "shm_mxframe": c["info"].get("shm_mxframe"), "trips": (c["info"].get("recovered") or {}).get("tables", {}).get("trips")}


class Taps:
    """Input continuo no AVD (adb shell input tap) enquanto a fase roda."""

    def __init__(self) -> None:
        self.stop = False
        self.n = 0
        self.t = threading.Thread(target=self.run, daemon=True)

    def run(self) -> None:
        while not self.stop:
            try:
                A.adb("shell", "input tap %d %d" % (300 + self.n % 50, 300), timeout=20)
            except Exception:
                pass
            self.n += 1

    def __enter__(self):
        self.t.start()
        return self

    def __exit__(self, *a):
        self.stop = True
        self.t.join(timeout=30)


def fg() -> str:
    return A.sh("dumpsys activity activities | grep -E 'mResumedActivity|ResumedActivity' | head -2").strip()[:200]


def phase_positivo(n: int = 20, maxf: int = 2) -> dict:
    A.guard()
    A.sh("rm -rf %s; mkdir -p %s" % (REMOTE, REMOTE))
    A.adb("push", str(ROOT / "tools" / "legacy_snapshot.sh"), SCRIPT)
    p = ensure_running()
    res = {"n": n, "max_freeze_s": maxf, "pid_escritor": bool(p), "resumed_activity": fg(), "approved": 0, "rc_nonzero": 0, "freeze_ms": [], "tasks_total": [], "trips": [], "falhas": []}
    tmp = Path(tempfile.mkdtemp(prefix="avdsnap_"))
    try:
        with Taps() as taps:
            for i in range(n):
                time.sleep(0.3)
                r = run_snapshot("p%02d" % i, maxf)
                v = pull_and_check(r["remote"], tmp / ("p%02d" % i))
                A.sh("rm -rf %s" % r["remote"])
                alive = wstate(pid() or "0") != "T"
                if r["rc"] == 0 and v["ok"] and alive:
                    res["approved"] += 1
                else:
                    res["rc_nonzero"] += 1 if r["rc"] != 0 else 0
                    res["falhas"].append({"i": i, "rc": r["rc"], "txt": r["txt"][-200:], "v": v})
                res["freeze_ms"].append(v.get("freeze_ms"))
                res["tasks_total"].append(v.get("tasks_total"))
                res.setdefault("tasks_stopped", []).append(v.get("tasks_stopped"))
                if r["rc"] == 4:
                    res["rejeicoes_por_orcamento"] = res.get("rejeicoes_por_orcamento", 0) + 1
                res["trips"].append(v.get("trips"))
        res["taps_enviados"] = taps.n
        fz = sorted(int(x) for x in res["freeze_ms"] if x not in (None, ""))
        res["freeze_ms_stats"] = {"n": len(fz), "min": fz[0] if fz else None, "max": fz[-1] if fz else None,
                                  "mediana": (fz[len(fz) // 2] if len(fz) % 2 else (fz[len(fz) // 2 - 1] + fz[len(fz) // 2]) / 2) if fz else None}
        res["rejeicoes_por_orcamento"] = res.get("rejeicoes_por_orcamento", 0)
        res["todas_threads_paradas"] = all(a == b for a, b in zip(res.get("tasks_stopped", []), res["tasks_total"]))
    finally:
        shutil.rmtree(tmp, ignore_errors=True)
    return res


SAMPLE = ("P=$(pidof @PKG@); i=0; while [ $i -lt 600 ]; do "
          "s=$(grep State: /proc/$P/status); case \"$s\" in *\"T (\"*) break;; esac; i=$((i+1)); done; "
          "for t in /proc/$P/task/*; do read -r l < $t/stat; r=${l##*) }; echo ${r%% *}; done | sort | uniq -c; echo SPIN=$i")


def phase_threads() -> dict:
    """A6-08: estado de TODAS as threads (/proc/PID/task/*/stat) durante a pausa, escritor com 3 threads de gravacao + binder/UI."""
    A.guard()
    p = ensure_running()
    ntasks = A.sh("ls /proc/%s/task | wc -l" % p).strip()
    names = A.sh("for t in /proc/%s/task/*; do read -r n < $t/comm; echo $n; done | sort | uniq -c | sort -rn | head -8" % p).strip().replace("\n", "; ")
    A.sh("rm -rf %s/th1; mkdir -p %s" % (REMOTE, REMOTE))
    cmd = "(SNAP_LAB=1 SNAP_LAB_HOLD=1 sh %s %s %s %s/th1 3 >%s/th1.log 2>&1 &); " % (SCRIPT, PKG, DB, REMOTE, REMOTE) + SAMPLE.replace("@PKG@", PKG)
    txt = A.sh(cmd, timeout=60)
    time.sleep(3)
    log = A.sh("cat %s/th1.log; grep -E 'tasks_|state_frozen|freeze_ms|result' %s/th1/manifest.txt" % (REMOTE, REMOTE)).replace("\n", " | ")
    return {"threads_no_processo": ntasks, "nomes": names, "amostra_estado_durante_pausa": txt.strip().replace("\n", " | "), "manifesto": log[-400:]}


def anr_probe(label: str, maxf: int, hold: int, taps_during: bool = True) -> dict:
    A.guard()
    ensure_running()
    A.sh("logcat -b all -c; rm -rf %s/%s; mkdir -p %s" % (REMOTE, label, REMOTE))
    t0 = time.time()
    holder: dict = {}
    th = threading.Thread(target=lambda: holder.update(run_snapshot(label, maxf, "SNAP_LAB=1 SNAP_LAB_HOLD=%d" % hold, timeout=120)))
    th.start()
    obs: dict = {"first": None, "last": None, "stop": False}
    p0 = pid()

    def poll() -> None:
        while not obs["stop"]:
            tnow = time.time()
            if wstate(p0) == "T":
                obs["first"] = obs["first"] or tnow
                obs["last"] = tnow
            time.sleep(0.05)

    pt = threading.Thread(target=poll, daemon=True)
    pt.start()
    time.sleep(0.6)
    sent = 0
    if taps_during:
        sent += tap_burst()
    th.join()
    obs["stop"] = True
    pt.join(timeout=10)
    pausa = round(obs["last"] - obs["first"], 1) if obs["first"] else 0.0
    time.sleep(6)
    events = A.sh("logcat -b events -d | grep -E 'am_anr|am_proc_died|am_crash' | tail -5").strip()
    main = A.sh("logcat -b main,system,crash -d | grep -iE 'ANR in|Input dispatching timed out|not responding|Watchdog' | tail -5").strip()
    dumps = A.sh("dumpsys activity processes | grep -iE 'notResponding|crashing' | head -3").strip()
    m = A.sh("grep -E 'result|reason|freeze_ms|state_after' %s/%s/manifest.txt" % (REMOTE, label)).strip().replace("\n", " | ")
    return {"maxf": maxf, "hold_s": hold, "rc_script": holder.get("rc"), "wall_script_s": holder.get("wall_s"), "taps_durante_pausa": sent,
            "am_anr_events": events[-300:], "logcat_anr": main[-400:], "dumpsys_notResponding": dumps[-200:], "manifesto": m[-300:],
            "pausa_observada_s_aprox": pausa, "app_vivo_depois": bool(pid()), "total_s": round(time.time() - t0, 1)}


def manual_pause_control(sec: int) -> dict:
    """CONTROLE (so no app sintetico do AVD): SIGSTOP manual de `sec` s + input, para mostrar que o metodo de deteccao enxerga ANR."""
    A.guard()
    p = ensure_running()
    A.sh("logcat -b all -c")
    A.sh("kill -STOP %s" % p)
    t0 = time.time()
    sent = 0
    sent += tap_burst()
    while time.time() - t0 < sec:
        time.sleep(0.2)
    A.sh("kill -CONT %s" % p)
    time.sleep(6)
    events = A.sh("logcat -b events -d | grep -E 'am_anr' | tail -3").strip()
    main = A.sh("logcat -b main,system -d | grep -iE 'ANR in|Input dispatching timed out' | tail -3").strip()
    return {"pausa_s": sec, "taps": sent, "am_anr_events": events[-300:], "logcat_anr": main[-400:]}


def phase_anr() -> dict:
    out = {}
    out["dentro_do_orcamento_pausa_normal"] = anr_probe("a1", 2, 0)
    out["no_limite_do_orcamento_maxf3_hold2"] = anr_probe("a2", 3, 2)
    out["acima_do_orcamento_maxf3_hold7"] = anr_probe("a3", 3, 7)
    out["controle_pausa_manual_8s_fora_do_script"] = manual_pause_control(8)
    A.sh("am force-stop %s; %s" % (PKG, AM_START))
    return out


def phase_pty() -> dict:
    out = {}
    for label, flags in (("pty_forcado_-t_-t", ["-t", "-t"]), ("sem_pty", []), ("pty_-t_-t_com_kill9_do_script", ["-t", "-t"])):
        A.guard()
        p = ensure_running()
        A.sh("rm -rf %s/%s; mkdir -p %s" % (REMOTE, label, REMOTE))
        maxf = 3 if "kill9" in label else 2
        cmd = "SNAP_LAB=1 SNAP_LAB_HOLD=8 sh %s %s %s %s/%s %d" % (SCRIPT, PKG, DB, REMOTE, label, maxf)
        t_stop_seen = None
        proc = __import__("subprocess").Popen(A.cmd("shell", *flags, cmd), stdin=__import__("subprocess").PIPE, stdout=__import__("subprocess").PIPE,
                                              stderr=__import__("subprocess").PIPE)
        stopped = False
        for _ in range(40):
            time.sleep(0.15)
            if wstate(p) == "T":
                stopped = True
                t_stop_seen = time.time()
                break
        script_pid = ""
        if "kill9" in label:                              # script morto por SIGKILL (nao pode rodar trap) + sessao adb caida: so o vigia (setsid) resta
            script_pid = A.sh("for d in /proc/[0-9]*; do tr '\\0' ' ' < $d/cmdline 2>/dev/null | grep -q '^sh /data/local/tmp/legacy_snapshot' && echo ${d#/proc/}; done 2>/dev/null | head -1").strip()
            A.sh("kill -9 %s" % script_pid)
        t_kill = time.time()
        proc.kill()                                      # mata o `adb shell` do HOST: adbd fecha o pty/sessao no aparelho
        proc.wait()
        resumed_s = None
        for _ in range(120):
            if wstate(p) != "T":
                resumed_s = round(time.time() - t_kill, 2)
                break
            time.sleep(0.1)
        time.sleep(1)
        ps = A.sh("ps | grep -E 'legacy_snapshot|sleep' | grep -v grep").strip().replace("\n", " | ")
        man = A.sh("ls %s/%s 2>&1; grep -E 'result|reason' %s/%s/manifest.txt 2>&1" % (REMOTE, label, REMOTE, label)).strip().replace("\n", " | ")
        out[label] = {"escritor_parou": stopped, "pid_script_morto_com_kill9": script_pid, "maxf": maxf, "s_desde_pausa_ate_kill_do_adb": round(t_kill - t_stop_seen, 2) if t_stop_seen else None, "retomou_em_s_apos_kill_do_adb_host": resumed_s, "estado_final": wstate(p), "ps_restante": ps[-200:], "manifesto": man[-200:]}
        time.sleep(7)                                    # deixa o vigia terminar os 6 CONT
    return out


def phase_toybox() -> dict:
    A.guard()
    p = ensure_running()
    r: dict = {}
    r["sh"] = A.sh("ls -l /system/bin/sh; echo KSH=${KSH_VERSION:-sem}; sh -c 'echo $KSH_VERSION'; echo $0").strip().replace("\n", " | ")
    r["toybox_version"] = A.sh("toybox --version").strip()
    r["read_proc_stat_campo22"] = A.sh("read -r l < /proc/%s/stat; r=${l##*) }; set -- $r; shift 19; echo starttime=$1 nfields=$#" % p).strip()
    r["ls_l_proc_fd"] = A.sh("ls -l /proc/[0-9]*/fd 2>/dev/null | grep -c mytrips; ls -l /proc/%s/fd | grep 'mytrips.db$' | head -1" % p).strip().replace("\n", " | ")
    r["setsid_bg"] = A.sh("setsid sh -c 'sleep 2' </dev/null >/dev/null 2>&1 & echo started=$!; sleep 0.3; ps | grep 'sleep 2' | grep -v grep | wc -l").strip().replace("\n", " | ")
    r["grep_F_l_maps"] = A.sh("grep -l -F mytrips.db /proc/[0-9]*/maps 2>/dev/null | head -3").strip().replace("\n", " ")
    r["sleep_fracionario"] = A.sh("sleep 0.2; echo rc=$?").strip().replace("\n", " ")
    r["pwd_P"] = A.sh("cd /data/user/0 && pwd -P").strip()
    r["command_v_setsid"] = A.sh("command -v setsid; echo rc=$?").strip().replace("\n", " ")
    r["ls_A"] = A.sh("mkdir -p %s/e; ls -A %s/e | wc -l" % (REMOTE, REMOTE)).strip()
    r["nota"] = "AVD x86_64 (toybox 0.7.0 AOSP) NAO prova o toybox/sh da NWD (ARMv7, binarios de outro build); so valida sintaxe/semantica de referencia"
    return r


def main() -> int:
    phase = sys.argv[1] if len(sys.argv) > 1 else "todas"
    out = Path(sys.argv[2]) if len(sys.argv) > 2 else None
    A.guard()
    import hashlib
    res: dict = {"script_sha256": hashlib.sha256((ROOT / "tools" / "legacy_snapshot.sh").read_bytes()).hexdigest(), "avd": "os308_t3_71 emulator-5554 Android 7.1.1 API25 x86_64", "escritor": PKG, "sintetico": True, "simulated_real_data": False}
    todas = phase == "todas"
    if todas or phase == "positivo":
        res["positivo_max_freeze_s_2"] = phase_positivo(20, 2)
        res["positivo_max_freeze_s_3"] = phase_positivo(20, 3)
    if todas or phase == "threads":
        res["threads_A6_08"] = phase_threads()
    if todas or phase == "anr":
        res["anr_A6_11"] = phase_anr()
    if todas or phase == "pty":
        res["pty_A6_01"] = phase_pty()
    if todas or phase == "toybox":
        res["toybox_mksh"] = phase_toybox()
    txt = json.dumps(res, indent=1, ensure_ascii=False)
    if out:
        out.write_text(txt, encoding="utf-8")
    print(txt)
    return 0


if __name__ == "__main__":
    sys.exit(main())
