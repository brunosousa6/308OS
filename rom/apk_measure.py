#!/usr/bin/env python3
"""Medição do APK para rom/inject.sh (O-03). OFFLINE: só lê o APK; não toca imagem nem dispositivo.

Mede (não copia da receita) package/versionCode/versionName/minSdk/categoria HOME via toolkit.apkinspect.inspect_apk e o
certificado do signatário via `apksigner verify --print-certs` (build-tools do Android SDK + JDK 17), compara com o add_app da
receita e grava o JSON MEDIDO. Divergência => saída 3 (inject.sh recusa antes de qualquer cópia); ferramenta indisponível => 2
(falha fechada). Nada é presumido: sem apksigner utilizável NÃO há medição.

Uso: apk_measure.py --apk <arquivo.apk> --recipe <receita.json> --root <raiz_do_projeto> --out <medicao.json>
Saídas: 0 conferido · 2 ferramenta/uso (inclusive escape de teste recusado) · 3 divergência medido x receita.

Descoberta do apksigner (em ordem; o primeiro que existir):
  INJECT_APKSIGNER_JAR (+ INJECT_JAVA)  ->  `apksigner` no PATH (Linux)  ->  <SDK>/build-tools/<maior>/lib/apksigner.jar com o java abaixo.
  SDK: ANDROID_SDK_ROOT | ANDROID_HOME | ANDROID_SDK | %LOCALAPPDATA%/Android/Sdk (Windows) | /mnt/c/Users/*/AppData/Local/Android/Sdk (WSL).
  java: INJECT_JAVA | JAVA_HOME/bin/java | Eclipse Adoptium jdk-17* (Windows ou /mnt/c no WSL) | java do PATH (pode ser 1.8: não serve p/ build-tools 36).
  No WSL o java.exe do Windows é chamado por interop (caminhos convertidos com `wslpath -w`).
Escape SÓ PARA TESTES: INJECT_APK_MEASURE=fixture:<json> usa a medição do JSON (marcada tool=fixture, real=false). É recusado a
menos que INJECT_OUT_ROOT (saída de teste) ou DRY_RUN=1 esteja definido, para nunca produzir uma imagem de verdade com medição falsa.
"""
import argparse
import glob
import json
import os
import re
import shutil
import subprocess
import sys

MIN_SDK = 25
CERT_RE = re.compile(r"^Signer #(\d+) certificate SHA-256 digest:\s*([0-9a-fA-F]{64})\s*$", re.M)


class Unavailable(Exception):
    """Ferramenta de medição indisponível (saída 2)."""


class Mismatch(Exception):
    """Medido x receita divergem (saída 3)."""


def _is_wsl():
    return sys.platform.startswith("linux") and os.path.isdir("/mnt/c") and shutil.which("wslpath") is not None


def _sdk_roots():
    roots = [os.environ.get(k) for k in ("ANDROID_SDK_ROOT", "ANDROID_HOME", "ANDROID_SDK")]
    if os.environ.get("LOCALAPPDATA"):
        roots.append(os.path.join(os.environ["LOCALAPPDATA"], "Android", "Sdk"))
    roots += sorted(glob.glob("/mnt/c/Users/*/AppData/Local/Android/Sdk"))
    return [r for r in roots if r and os.path.isdir(r)]


def _vkey(p):
    return [int(x) if x.isdigit() else 0 for x in re.split(r"[.\-]", os.path.basename(os.path.dirname(os.path.dirname(p))))]


def find_jar():
    j = os.environ.get("INJECT_APKSIGNER_JAR")
    if j:
        if not os.path.isfile(j):
            raise Unavailable(f"INJECT_APKSIGNER_JAR inexistente: {j}")
        return j
    for r in _sdk_roots():
        cands = sorted(glob.glob(os.path.join(r, "build-tools", "*", "lib", "apksigner.jar")), key=_vkey)
        if cands:
            return cands[-1]
    return None


def find_java():
    j = os.environ.get("INJECT_JAVA")
    if j:
        if not os.path.isfile(j):
            raise Unavailable(f"INJECT_JAVA inexistente: {j}")
        return j
    jh = os.environ.get("JAVA_HOME")
    exe = "java.exe" if (os.name == "nt" or _is_wsl()) else "java"
    if jh and os.path.isfile(os.path.join(jh, "bin", exe)):
        return os.path.join(jh, "bin", exe)
    pats = ["C:/Program Files/Eclipse Adoptium/jdk-17*/bin/java.exe", "/mnt/c/Program Files/Eclipse Adoptium/jdk-17*/bin/java.exe"]
    for pat in pats:
        c = sorted(glob.glob(pat))
        if c:
            return c[-1]
    return shutil.which("java")


def _winpath(p):
    """No WSL com java.exe: caminho do Windows (inclui \\\\wsl.localhost\\... para /tmp). Fora disso devolve igual."""
    r = subprocess.run(["wslpath", "-w", p], capture_output=True, text=True)
    if r.returncode != 0 or not r.stdout.strip():
        raise Unavailable(f"wslpath -w falhou para {p}")
    return r.stdout.strip()


def resolve_signer():
    """(java|None, jar|None, exe|None, descrição) ou levanta Unavailable. Chamado ANTES de inspecionar o APK (falha fechada)."""
    jar = find_jar()
    if jar is None:
        exe = shutil.which("apksigner")
        if not exe:
            raise Unavailable("apksigner indisponível (sem INJECT_APKSIGNER_JAR, sem apksigner no PATH, sem Android SDK build-tools)")
        return None, None, exe, f"apksigner ({exe})"
    java = find_java()
    if not java:
        raise Unavailable("java indisponível para o apksigner (defina INJECT_JAVA ou JAVA_HOME = JDK 17)")
    return java, jar, None, f"apksigner.jar ({jar}) via {java}"


def signer_certs(apk, tool_info):
    """(lista de SHA-256 dos signatários, descrição da ferramenta). Exige rc==0 do apksigner (assinatura válida)."""
    java, jar, exe, tool = tool_info
    if jar is None:
        cmd = [exe, "verify", "--print-certs", apk]
    else:
        wsl_exe = java.lower().endswith(".exe") and _is_wsl()
        a_jar, a_apk = (_winpath(jar), _winpath(apk)) if wsl_exe else (jar, apk)
        cmd = [java, "-jar", a_jar, "verify", "--print-certs", a_apk]
    try:
        r = subprocess.run(cmd, capture_output=True, text=True, errors="replace", timeout=180)
    except (OSError, subprocess.SubprocessError) as ex:
        raise Unavailable(f"falha ao executar o apksigner: {ex}") from ex
    if r.returncode != 0:
        raise Mismatch(f"apksigner verify falhou (rc={r.returncode}): {(r.stderr or r.stdout).strip()[:300]}")
    return [m.group(2).lower() for m in CERT_RE.finditer(r.stdout)], tool


def home_activity(manifest):
    """Nome da activity com action MAIN + category HOME, ou None."""
    for c in manifest.get("components", []):
        if c.get("type") != "activity":
            continue
        for f in c.get("intent_filters", []):
            if "android.intent.action.MAIN" in f.get("actions", []) and "android.intent.category.HOME" in f.get("categories", []):
                return c.get("name")
    return None


def measure(apk, root):
    """Medição real do APK (dict). Levanta Unavailable/Mismatch."""
    tool_info = resolve_signer()          # ferramenta ausente => Unavailable (2) antes de qualquer outra coisa
    sys.path.insert(0, root)
    try:
        from toolkit.apkinspect import inspect_apk
    except Exception as ex:  # noqa: BLE001
        raise Unavailable(f"toolkit.apkinspect indisponível: {ex}") from ex
    try:
        r = inspect_apk(apk, with_strings=False)
    except Exception as ex:  # noqa: BLE001
        raise Mismatch(f"APK ilegível pelo inspetor: {ex}") from ex
    m = r.get("manifest")
    if not m:
        raise Mismatch(f"manifest do APK ilegível: {r.get('manifest_error')}")
    certs, tool = signer_certs(apk, tool_info)
    return {
        "real": True, "tool": f"toolkit.apkinspect.inspect_apk + {tool}", "apk_sha256": r["sha256"],
        "package": m.get("package"), "versionCode": m.get("versionCode"), "versionName": m.get("versionName"),
        "minSdk": m.get("minSdk"), "home_activity": home_activity(m),
        "signer_count": len(certs), "signer_sha256": certs[0] if len(certs) == 1 else None, "signer_sha256_all": certs,
    }


def fixture(spec):
    if not (os.environ.get("INJECT_OUT_ROOT") or os.environ.get("DRY_RUN") == "1"):
        raise Unavailable("INJECT_APK_MEASURE=fixture só é aceito com INJECT_OUT_ROOT (saída de teste) ou DRY_RUN=1")
    path = spec[len("fixture:"):]
    try:
        with open(path, encoding="utf-8") as fh:
            m = json.load(fh)
    except (OSError, ValueError) as ex:
        raise Unavailable(f"fixture de medição ilegível: {ex}") from ex
    m.update({"real": False, "tool": "fixture (somente testes; NAO e medicao real)"})
    return m


def compare(m, app):
    """Lista de divergências medido x add_app da receita (vazia = ok)."""
    bad = []
    def eq(name, got, want):
        if want is None or got is None or got != want:
            bad.append(f"{name}: medido {got!r} != receita {want!r}")
    eq("package", m.get("package"), app.get("package"))
    eq("versionCode", m.get("versionCode"), app.get("versionCode"))
    eq("versionName", m.get("versionName"), app.get("versionName"))
    want_sdk = app.get("minSdk", MIN_SDK)
    if m.get("minSdk") != MIN_SDK:
        bad.append(f"minSdk: medido {m.get('minSdk')!r} != {MIN_SDK} (exigido para a central)")
    if want_sdk != m.get("minSdk"):
        bad.append(f"minSdk: medido {m.get('minSdk')!r} != receita {want_sdk!r}")
    if m.get("signer_count") != 1:
        bad.append(f"signatários medidos: {m.get('signer_count')!r} (exigido exatamente 1)")
    ws = str(app.get("signer_sha256") or "").lower()
    if not ws or m.get("signer_sha256") != ws:
        bad.append(f"signer_sha256: medido {m.get('signer_sha256')!r} != receita {ws or None!r}")
    if not m.get("home_activity"):
        bad.append("HOME: nenhuma activity com MAIN+category.HOME no manifest medido")
    return bad


def main(argv):
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--apk", required=True); ap.add_argument("--recipe", required=True)
    ap.add_argument("--root", required=True); ap.add_argument("--out", required=True)
    a = ap.parse_args(argv)
    try:
        app = next(o for o in json.load(open(a.recipe, encoding="utf-8"))["operations"] if o.get("op") == "add_app")
    except (OSError, ValueError, KeyError, StopIteration) as ex:
        print(f"apk_measure: receita sem add_app legível: {ex}", file=sys.stderr); return 3
    spec = os.environ.get("INJECT_APK_MEASURE", "")
    try:
        if spec.startswith("fixture:"):
            m = fixture(spec)
        elif spec:
            raise Unavailable(f"INJECT_APK_MEASURE desconhecido: {spec!r} (só fixture:<json>)")
        else:
            m = measure(a.apk, a.root)
    except Unavailable as ex:
        print(f"apk_measure: FERRAMENTA INDISPONIVEL (falha fechada): {ex}", file=sys.stderr); return 2
    except Mismatch as ex:
        print(f"apk_measure: APK reprovado: {ex}", file=sys.stderr); return 3
    bad = compare(m, app)
    m["recipe_declared"] = {k: app.get(k) for k in ("package", "versionCode", "versionName", "minSdk", "signer_sha256")}
    m["compare"] = "OK" if not bad else bad
    with open(a.out, "w", encoding="utf-8") as f:
        json.dump(m, f, indent=2, ensure_ascii=False); f.write("\n")
    if bad:
        print("apk_measure: APK medido DIVERGE da receita:\n  " + "\n  ".join(bad), file=sys.stderr); return 3
    print(f"APK medido ok: {m['package']} vc{m['versionCode']} {m['versionName']} minSdk={m['minSdk']} HOME={m['home_activity']} "
          f"signer={m['signer_sha256']} [{'REAL' if m['real'] else 'FIXTURE'}]")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
