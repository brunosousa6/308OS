"""Engenharia reversa dos APKs NWD — relatório em lote (análise local, sem instalar nada na central).

Entrada: diretório com APKs extraídos (ex.: diagnostics/session_X/apks, gerado por scripts/04).
Etapas:
  1. inspeção estática (manifest binário, componentes exportados, intents, strings DEX)  — sempre
  2. decompilação com jadx (tools/bin/jadx.cmd) e busca de padrões no código-fonte       — opcional (--jadx)
Saída: <saida>/NWD_APK_REPORT.md + nwd_apk_report.json

Os padrões abaixo localizam PONTOS DE INTERESSE; não definem protocolo. Toda conclusão sobre o protocolo
NWD/MCU deve citar o arquivo/linha de origem no relatório e ser classificada (confirmado/provável/não verificado).
"""
from __future__ import annotations

import json
import re
import shutil
import subprocess
from pathlib import Path

from . import apkinspect

ROOT = Path(__file__).resolve().parent.parent
JADX = ROOT / "tools" / "bin" / "jadx.cmd"

SOURCE_PATTERNS = {
    "broadcast_send": r"sendBroadcast\w*\(|sendStickyBroadcast\(",
    "broadcast_receive": r"registerReceiver\(|extends BroadcastReceiver",
    "intent_action_literal": r"\"(com\.nwd\.[\w\.]+|android\.intent\.action\.[\w\.]+)\"",
    "binder_service": r"ServiceManager\.(getService|addService)\(|IBinder|\.Stub\b|asInterface\(",
    "aidl": r"interface\s+I\w+\s+extends\s+IInterface",
    "serial_port": r"/dev/tty\w+|SerialPort|setBaudrate|baud",
    "jni": r"System\.loadLibrary\(|native\s+\w+\s+\w+\(",
    "system_properties": r"SystemProperties\.(get|set)\w*\(\"([\w\.]+)\"",
    "settings_keys": r"Settings\.(System|Global|Secure)\.(get|put)\w*\([^,]+,\s*\"([\w\.]+)\"",
    "key_events": r"KeyEvent\.KEYCODE_\w+|dispatchKeyEvent|injectInputEvent",
    "reverse_camera": r"(?i)backcar|reverse|camera\.open|tvin|cvbs",
    "audio_control": r"(?i)setParameters\(|AudioSystem\.|eq_?|fader|balance|loudness",
    "power": r"(?i)acc_?(on|off)|PowerManager|goToSleep|wakeUp|shutdown",
}


def _decompile(apk: Path, out: Path) -> bool:
    if not JADX.exists():
        return False
    out.mkdir(parents=True, exist_ok=True)
    r = subprocess.run([str(JADX), "--no-res", "--show-bad-code", "-d", str(out), str(apk)], capture_output=True, timeout=1800)
    return (out / "sources").exists()


def _scan_sources(src: Path, limit_per_pattern: int = 60) -> dict:
    hits = {k: [] for k in SOURCE_PATTERNS}
    rx = {k: re.compile(v) for k, v in SOURCE_PATTERNS.items()}
    for f in src.rglob("*.java"):
        rel = str(f.relative_to(src)).replace("\\", "/")
        if rel.startswith(("android/", "androidx/", "com/google/", "kotlin/", "okhttp3/", "org/")):
            continue
        try:
            lines = f.read_text(encoding="utf-8", errors="replace").splitlines()
        except OSError:
            continue
        for i, line in enumerate(lines, 1):
            for k, r in rx.items():
                if len(hits[k]) < limit_per_pattern and r.search(line):
                    hits[k].append({"file": rel, "line": i, "code": line.strip()[:200]})
    return hits


def analyze_dir(apk_dir: str | Path, out_dir: str | Path, use_jadx: bool = False) -> dict:
    apk_dir, out = Path(apk_dir), Path(out_dir)
    out.mkdir(parents=True, exist_ok=True)
    results = []
    for apk in sorted(apk_dir.glob("*.apk")):
        r = apkinspect.inspect_apk(apk)
        entry = {"apk": apk.name, "sha256": r["sha256"], "manifest": r.get("manifest"), "hints": r.get("hints"),
                 "odex_needed": r.get("odex_needed"), "native_libs": r.get("native_libs")}
        if use_jadx:
            dst = out / "jadx" / apk.stem
            if _decompile(apk, dst):
                entry["source_hits"] = _scan_sources(dst / "sources")
            else:
                entry["source_hits"] = None
                entry["jadx_error"] = "jadx indisponível ou falhou (APK odexado? coletar oat/*.odex)"
        results.append(entry)
    report = {"apk_dir": str(apk_dir), "count": len(results), "apks": results}
    (out / "nwd_apk_report.json").write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
    (out / "NWD_APK_REPORT.md").write_text(to_markdown(report), encoding="utf-8")
    return report


def to_markdown(rep: dict) -> str:
    L = ["# Relatório de APKs NWD (gerado)", "", f"Origem: `{rep['apk_dir']}` · {rep['count']} APKs", "",
         "> Pontos de interesse automáticos. Nada aqui é protocolo confirmado até revisão manual.", ""]
    for a in rep["apks"]:
        m = a.get("manifest") or {}
        L += [f"## {m.get('package') or a['apk']}", f"- APK: `{a['apk']}` sha256 `{a['sha256'][:16]}…` · versão {m.get('versionName')}"
              f" · sharedUserId `{m.get('sharedUserId')}` · odex necessário: {a.get('odex_needed')}"]
        if a.get("native_libs"):
            L.append(f"- libs nativas: {', '.join(a['native_libs'])}")
        exp = [c for c in m.get("components", []) if c.get("exported_effective")]
        if exp:
            L.append("- componentes exportados:")
            for c in exp:
                acts = sorted({x for f in c["intent_filters"] for x in f["actions"]})
                L.append(f"  - `{c['type']}` {c['name']}" + (f" — actions: {', '.join(acts)}" if acts else "") +
                         (f" — perm: {c['permission']}" if c.get("permission") else ""))
        for k in ("intent_actions", "device_nodes", "props", "aidl_interfaces"):
            v = (a.get("hints") or {}).get(k) or []
            if v:
                L.append(f"- {k} ({len(v)}): " + ", ".join(f"`{x}`" for x in v[:25]))
        hits = a.get("source_hits")
        if hits:
            L.append("- código-fonte (jadx):")
            for k, lst in hits.items():
                if lst:
                    L.append(f"  - **{k}** ({len(lst)}): " + "; ".join(f"`{h['file']}:{h['line']}`" for h in lst[:6]))
        L.append("")
    return "\n".join(L)
