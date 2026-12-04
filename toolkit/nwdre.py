"""Engenharia reversa dos APKs NWD — inventário em lote (análise local, sem instalar nada na central).

Entrada: diretório com APKs extraídos (ex.: diagnostics/session_X/apks, gerado por scripts/04).
Etapas por APK (estado em <saida>/progress.json; cada uma = ok | partial | failed | skipped + motivo):
  inspect  manifest binário, componentes, processos, permissões, strings DEX               — sempre
  elf      cada .so dentro do APK (lib/*, res/raw/*, assets/*): arquitetura, NEEDED, Java_*, /dev/  — sempre
  jadx     decompilação (tools/bin/jadx.cmd), com tempo limite por APK                     — opcional (--jadx)
  scan     padrões de interesse na árvore jadx (localizador arquivo:linha + símbolo)       — com jadx
Saídas (tudo em pasta ignorada pelo Git, ex.: diagnostics/nwd_re/<sessão>/):
  raw/<apk>.json          bruto COM trechos de código (nunca compartilhar)
  nwd_catalog.json        catálogo compartilhável, esquema "308os.nwd-catalog/1" (sem trechos de código)
  NWD_APK_REPORT.md       relatório compartilhável (totais, processos, achados por localizador)
  progress.json, logs/    estado reaproveitável (--resume) e logs de ferramentas

Os padrões abaixo localizam PONTOS DE INTERESSE; não definem protocolo. Toda conclusão sobre o protocolo
NWD/MCU deve citar o localizador de origem e ser classificada (confirmado/provável/não verificado).
Nível de evidência no catálogo: manifest/ELF/hashes = confirmado (fato do arquivo); achados de código = provável
(heurística por padrão); papel funcional/protocolo = não verificado.
"""
from __future__ import annotations

import datetime as _dt
import glob
import hashlib
import json
import ntpath
import os
import re
import shutil
import struct
import subprocess
import sys
import tempfile
import time
import zipfile
from pathlib import Path

from . import apkinspect
from .device import redact

ROOT = Path(__file__).resolve().parent.parent
JADX = ROOT / "tools" / "bin" / "jadx.cmd"
APKTOOL = ROOT / "tools" / "bin" / "apktool.cmd"
SCHEMA = "308os.nwd-catalog/1"
PROGRESS_SCHEMA = "308os.nwd-progress/1"
STAGES = ("inspect", "elf", "jadx", "scan")
DEFAULT_TIMEOUT = 600
HITS_LIMIT = 200
NOT_REQUESTED = "jadx não solicitado"
ODEX_REASON = "odex não coletado"
SKIP_PREFIXES = ("android/", "androidx/", "com/google/", "kotlin/", "okhttp3/", "org/", "java/", "javax/")

EVIDENCE = {
    "manifest": "confirmado (fato do arquivo APK)",
    "elf": "confirmado (fato do arquivo .so)",
    "dex_strings": "provável (strings do DEX; não prova uso)",
    "code_findings": "provável (heurística por padrão sobre código jadx)",
    "role_protocol": "não verificado",
}

SOURCE_PATTERNS = {
    "broadcast_send": r"sendBroadcast\w*\(|sendStickyBroadcast\(",
    "broadcast_receive": r"registerReceiver\(|extends BroadcastReceiver",
    "intent_action_literal": r"\"(com\.nwd\.[\w\.]+|android\.intent\.action\.[\w\.]+)\"",
    "binder_service": r"ServiceManager\.(?:getService|addService)\(|\.Stub\b|asInterface\(",
    "aidl": r"interface\s+I\w+\s+extends\s+IInterface",
    "serial_port": r"/dev/tty\w+|\bSerialPort\b|setBaudrate|\bbaud\w*",
    "jni": r"System\.loadLibrary\(|native\s+\w+\s+\w+\(",
    "system_properties": r"SystemProperties\.(?:get|set)\w*\(\"([\w\.]+)\"",
    "settings_keys": r"Settings\.(?:System|Global|Secure)\.(?:get|put)\w*\([^,]+,\s*\"([\w\.]+)\"",
    "key_events": r"KeyEvent\.KEYCODE_\w+|dispatchKeyEvent|injectInputEvent",
    "reverse_camera": r"(?i)\bbackcar\w*|\breverse\w*|camera\.open|\btvin\b|\bcvbs\b",
    "audio_control": r"\bsetParameters\(|\bAudioSystem\.|\b(?i:eq|fader|balance|loudness)(?:_\w{0,20}|[A-Z]\w{0,20})?\b",
    "power": r"(?i)\bacc_?(?:on|off)\b|PowerManager|goToSleep|wakeUp|\bshutdown\b",
}
_METHOD_RX = re.compile(r"^\s{4}(?:(?:public|private|protected|static|final|synchronized|native|abstract)\s+)+[\w<>\[\],.? ]+?\s+(\w+)\s*\(")
_DEV_RX = re.compile(rb"/dev/[A-Za-z0-9_/.\-]{2,60}")


# --------------------------------------------------------------------------- utilidades

def _now() -> str:
    return _dt.datetime.now().replace(microsecond=0).isoformat()


def _rel(p: str | Path) -> str:
    """Caminho relativo à raiz do repositório (posix); fora dela, caminho absoluto."""
    pp = Path(p).resolve()
    try:
        return pp.relative_to(ROOT).as_posix()
    except ValueError:
        return _scrub_paths(str(pp).replace("\\", "/"))


def _write_json(path: Path, obj) -> None:
    """Escrita atômica: arquivo temporário + os.replace (queda no meio não corrompe o estado)."""
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_name(path.name + ".tmp")
    tmp.write_text(json.dumps(obj, indent=2, ensure_ascii=False), encoding="utf-8")
    os.replace(tmp, path)


def _stage(status: str, reason: str = "", **extra) -> dict:
    d = {"status": status, "reason": reason}
    d.update({k: v for k, v in extra.items() if v is not None})
    return d


_NO_REDACT_KEYS = {"sha256", "sha1", "remote_sha1", "magic_hex"}   # hashes: _IMEI (15 dígitos) poderia corromper


_HOME_RX = re.compile(r"(?i)(?:[A-Za-z]:)?[\\/]+(?:Users|home)[\\/]+[^\\/]+")


def _scrub_paths(s: str) -> str:
    """Troca o diretório do usuário (nome de conta) por %USERPROFILE%: saídas compartilháveis não levam dado pessoal."""
    s = _HOME_RX.sub("%USERPROFILE%", s)
    home = os.path.expanduser("~")   # POSIX (ex.: /root no CI) não casa com _HOME_RX
    if home and home not in ("/", "~") and not re.match(r"(?i)^[a-z]:", home):
        s = re.sub(re.escape(home) + r"(?=[\\/]|$)", "%USERPROFILE%", s)
    for var in ("LOCALAPPDATA", "APPDATA", "USERPROFILE"):
        v = os.environ.get(var)
        if v:
            s = re.sub(re.escape(v.replace("\\", "/")), f"%{var}%", s.replace(v, f"%{var}%"), flags=re.I)
    return s


def _redact_obj(o, key=None):
    """Redação do projeto (device.redact) + remoção do diretório do usuário em todas as strings (exceto hashes)."""
    if isinstance(o, str):
        return o if key in _NO_REDACT_KEYS else _scrub_paths(redact(o))
    if isinstance(o, list):
        return [_redact_obj(x, key) for x in o]
    if isinstance(o, dict):
        return {k: _redact_obj(v, k) for k, v in o.items()}
    return o


def _strip_code(o):
    """Remove recursivamente qualquer chave 'code' (trecho de código) — garantia do catálogo compartilhável."""
    if isinstance(o, list):
        return [_strip_code(x) for x in o]
    if isinstance(o, dict):
        return {k: _strip_code(v) for k, v in o.items() if k != "code"}
    return o


# --------------------------------------------------------------------------- execução de ferramentas externas

def _kill_tree(proc: subprocess.Popen) -> None:
    """jadx.cmd -> cmd -> java: matar só o filho deixa o java órfão; no Windows usa taskkill /T."""
    try:
        if os.name == "nt":
            subprocess.run(["taskkill", "/F", "/T", "/PID", str(proc.pid)], capture_output=True, timeout=30)
        else:
            proc.kill()
    except Exception:  # noqa: BLE001
        try:
            proc.kill()
        except Exception:  # noqa: BLE001
            pass


def _run_tool(cmd: list[str], timeout: float, log: Path | None = None) -> dict:
    """Executa ferramenta com tempo limite. Saída vai para arquivo (sem pipes: evita bloqueio com java órfão).

    Retorna {rc, timed_out, elapsed_s, error?, log?}. Nunca levanta TimeoutExpired/OSError.
    """
    t0 = time.monotonic()
    own_tmp = None
    if log is None:
        fd, own_tmp = tempfile.mkstemp(prefix="nwdre_", suffix=".log")
        os.close(fd)
        log = Path(own_tmp)
    log.parent.mkdir(parents=True, exist_ok=True)
    res: dict = {"rc": None, "timed_out": False, "log": str(log)}
    try:
        with open(log, "wb") as fh:
            try:
                proc = subprocess.Popen(cmd, stdout=fh, stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL)
            except OSError as ex:
                res["error"] = f"não executou: {ex}"
            else:
                try:
                    res["rc"] = proc.wait(timeout=timeout)
                except subprocess.TimeoutExpired:
                    res["timed_out"] = True
                    _kill_tree(proc)
                    try:
                        proc.wait(timeout=30)
                    except subprocess.TimeoutExpired:
                        pass
    finally:
        res["elapsed_s"] = round(time.monotonic() - t0, 1)
    if own_tmp:
        try:
            res["output"] = Path(own_tmp).read_text(encoding="utf-8", errors="replace")
        except OSError:
            res["output"] = ""
        try:
            Path(own_tmp).unlink()
        except OSError:
            pass
        res.pop("log", None)
    return res


def find_readelf() -> Path | None:
    env = os.environ.get("NWD_LLVM_READELF")
    if env and Path(env).exists():
        return Path(env)
    local = os.environ.get("LOCALAPPDATA")
    if local:
        c = sorted(glob.glob(str(Path(local) / "Android" / "Sdk" / "ndk" / "*" / "toolchains" / "llvm" / "prebuilt" / "*" / "bin" / "llvm-readelf*")))
        c = [x for x in c if not x.endswith(".txt")]
        if c:
            return Path(c[-1])
    w = shutil.which("llvm-readelf")
    return Path(w) if w else None


def tool_versions(readelf: Path | None) -> dict:
    def first_line(cmd):
        r = _run_tool(cmd, 120)
        out = (r.get("output") or "").strip().splitlines()
        if r.get("timed_out"):
            return "timeout"
        if r.get("error"):
            return "indisponível"
        return (out[0] if out else f"rc={r.get('rc')}")[:160]
    v = {"python": sys.version.split()[0]}
    v["jadx"] = first_line([str(JADX), "--version"]) if JADX.exists() else "indisponível"
    v["apktool"] = first_line([str(APKTOOL), "--version"]) if APKTOOL.exists() else "indisponível"
    if readelf:
        r = _run_tool([str(readelf), "--version"], 60)
        lines = (r.get("output") or "").splitlines()
        ver = next((x.strip() for x in lines if "version" in x.lower()), lines[0].strip() if lines else "?")
        v["llvm-readelf"] = ver[:160] + f" ({_rel(readelf)})"
    else:
        v["llvm-readelf"] = "indisponível (usando parser ELF stdlib)"
    return v


# --------------------------------------------------------------------------- ELF (stdlib + llvm-readelf)

E_MACHINE = {3: "x86", 8: "MIPS", 20: "PowerPC", 40: "ARM", 62: "x86-64", 183: "AArch64", 243: "RISC-V"}
E_TYPE = {1: "REL", 2: "EXEC", 3: "DYN", 4: "CORE"}
DT_NULL, DT_NEEDED, DT_HASH, DT_STRTAB, DT_SYMTAB, DT_STRSZ, DT_SONAME = 0, 1, 4, 5, 6, 10, 14
LIST_CAP = 1000
FILE_MAGICS = [(b"7z\xbc\xaf\x27\x1c", "7-Zip"), (b"PK\x03\x04", "ZIP"), (b"\x1f\x8b", "gzip"), (b"dex\n", "DEX")]


def scan_dev_strings(data: bytes) -> list[str]:
    """Strings '/dev/...' em qualquer binário (scanner stdlib por regex sobre bytes ASCII)."""
    return sorted({m.group(0).decode("ascii", "replace") for m in _DEV_RX.finditer(data)})[:LIST_CAP]


def parse_elf(data: bytes) -> dict:
    """Parser mínimo de ELF32/ELF64 (LE/BE): cabeçalho, DT_NEEDED/SONAME e símbolos dinâmicos exportados.

    DT_NEEDED via PT_DYNAMIC (vaddr→offset por PT_LOAD), sem depender de section headers.
    Levanta ValueError se não for ELF ou estiver truncado/corrompido.
    """
    if len(data) < 52 or data[:4] != b"\x7fELF":
        raise ValueError("não é ELF")
    cls, enc = data[4], data[5]
    if cls not in (1, 2) or enc not in (1, 2):
        raise ValueError(f"EI_CLASS/EI_DATA inválidos ({cls}/{enc})")
    e = "<" if enc == 1 else ">"
    is64 = cls == 2
    try:
        if is64:
            e_type, e_machine, _v, _entry, e_phoff, e_shoff, _fl, _eh, e_phentsize, e_phnum, e_shentsize, e_shnum, e_shstrndx = \
                struct.unpack_from(e + "HHIQQQIHHHHHH", data, 16)
        else:
            e_type, e_machine, _v, _entry, e_phoff, e_shoff, _fl, _eh, e_phentsize, e_phnum, e_shentsize, e_shnum, e_shstrndx = \
                struct.unpack_from(e + "HHIIIIIHHHHHH", data, 16)
    except struct.error as ex:
        raise ValueError(f"cabeçalho truncado: {ex}") from ex
    info: dict = {"class": 64 if is64 else 32, "endian": "little" if enc == 1 else "big", "type": E_TYPE.get(e_type, str(e_type)),
                  "machine": E_MACHINE.get(e_machine, f"e_machine={e_machine}"), "needed": [], "soname": None,
                  "exports_total": 0, "java_symbols": [], "jni_symbols": [], "symbols_method": None, "warnings": []}
    # program headers
    loads: list[tuple[int, int, int]] = []   # (vaddr, offset, filesz)
    dyn_off = dyn_sz = None
    for i in range(e_phnum):
        o = e_phoff + i * e_phentsize
        try:
            if is64:
                p_type, _fl, p_offset, p_vaddr, _pa, p_filesz, _ms, _al = struct.unpack_from(e + "IIQQQQQQ", data, o)
            else:
                p_type, p_offset, p_vaddr, _pa, p_filesz, _ms, _fl, _al = struct.unpack_from(e + "IIIIIIII", data, o)
        except struct.error:
            info["warnings"].append("program headers truncados")
            break
        if p_type == 1:
            loads.append((p_vaddr, p_offset, p_filesz))
        elif p_type == 2:
            dyn_off, dyn_sz = p_offset, p_filesz

    def v2o(vaddr: int) -> int | None:
        for va, off, sz in loads:
            if va <= vaddr < va + max(sz, 1):
                return vaddr - va + off
        return None

    def cstr(off: int) -> str:
        if off < 0 or off >= len(data):
            return ""
        end = data.find(b"\0", off)
        return data[off:end if end >= 0 else len(data)].decode("utf-8", "replace")

    dyn: list[tuple[int, int]] = []
    if dyn_off is not None:
        esz = 16 if is64 else 8
        for o in range(dyn_off, min(dyn_off + (dyn_sz or 0), len(data) - esz + 1), esz):
            tag, val = struct.unpack_from(e + ("qQ" if is64 else "iI"), data, o)
            if tag == DT_NULL:
                break
            dyn.append((tag, val))
    else:
        info["warnings"].append("sem PT_DYNAMIC (não é objeto dinâmico?)")
    d = {}
    for tag, val in dyn:
        d.setdefault(tag, val)
    strtab = v2o(d[DT_STRTAB]) if DT_STRTAB in d else None
    if strtab is not None:
        for tag, val in dyn:
            if tag == DT_NEEDED:
                info["needed"].append(cstr(strtab + val))
            elif tag == DT_SONAME:
                info["soname"] = cstr(strtab + val)
    elif dyn:
        info["warnings"].append("DT_STRTAB não mapeável por PT_LOAD")
    # símbolos dinâmicos: SHT_DYNSYM se houver, senão DT_HASH (nchain), senão distância symtab→strtab
    symoff = nsyms = None
    syment = 24 if is64 else 16
    if e_shoff and e_shnum and e_shentsize:
        for i in range(e_shnum):
            o = e_shoff + i * e_shentsize
            try:
                if is64:
                    _n, sh_type, _f, _a, sh_off, sh_size, sh_link, _i, _al, sh_ent = struct.unpack_from(e + "IIQQQQIIQQ", data, o)
                else:
                    _n, sh_type, _f, _a, sh_off, sh_size, sh_link, _i, _al, sh_ent = struct.unpack_from(e + "IIIIIIIIII", data, o)
            except struct.error:
                break
            if sh_type == 11:   # SHT_DYNSYM
                symoff, nsyms, syment = sh_off, sh_size // (sh_ent or syment), (sh_ent or syment)
                info["symbols_method"] = "SHT_DYNSYM"
                break
    if symoff is None and DT_SYMTAB in d:
        symoff = v2o(d[DT_SYMTAB])
        if symoff is not None:
            ho = v2o(d[DT_HASH]) if DT_HASH in d else None
            if ho is not None and ho + 8 <= len(data):
                nsyms = struct.unpack_from(e + "II", data, ho)[1]
                info["symbols_method"] = "DT_HASH.nchain"
            elif strtab is not None and strtab > symoff:
                nsyms = (strtab - symoff) // syment
                info["symbols_method"] = "distância symtab→strtab"
    if symoff is not None and nsyms and strtab is not None:
        names: list[str] = []
        for i in range(min(nsyms, 200000)):
            o = symoff + i * syment
            if o + syment > len(data):
                info["warnings"].append("tabela de símbolos truncada")
                break
            if is64:
                st_name, _info, _oth, st_shndx = struct.unpack_from(e + "IBBH", data, o)
            else:
                st_name, _val, _sz, _info, _oth, st_shndx = struct.unpack_from(e + "IIIBBH", data, o)
            if st_name and st_shndx != 0:   # definido (exportado)
                names.append(cstr(strtab + st_name))
        info["exports_total"] = len(names)
        info["java_symbols"] = sorted(n for n in names if n.startswith("Java_"))[:LIST_CAP]
        info["jni_symbols"] = sorted(n for n in names if n.startswith("JNI_"))[:LIST_CAP]
    return info


def _parse_llvm_readelf(text: str) -> dict:
    r = {"machine": None, "class": None, "needed": [], "java_symbols": [], "jni_symbols": []}
    for ln in text.splitlines():
        m = re.match(r"\s*Machine:\s+(.+)", ln)
        if m:
            r["machine"] = m[1].strip()
        m = re.match(r"\s*Class:\s+ELF(\d+)", ln)
        if m:
            r["class"] = int(m[1])
        m = re.search(r"\(NEEDED\)\s+Shared library: \[(.+?)\]", ln)
        if m:
            r["needed"].append(m[1])
        parts = ln.split()
        if len(parts) >= 8 and parts[0].rstrip(":").isdigit() and parts[6] != "UND":
            n = parts[7].split("@")[0]
            if n.startswith("Java_"):
                r["java_symbols"].append(n)
            elif n.startswith("JNI_"):
                r["jni_symbols"].append(n)
    r["java_symbols"].sort()
    r["jni_symbols"].sort()
    return r


def analyze_so(name: str, data: bytes, readelf: Path | None, work: Path | None, timeout: float = 120) -> dict:
    """Análise de um .so: nunca levanta; devolve status ok|partial|failed + motivo."""
    out: dict = {"path": name, "size": len(data), "sha256": hashlib.sha256(data).hexdigest(), "status": "ok", "reason": ""}
    try:
        out["dev_refs"] = scan_dev_strings(data)
        if data[:4] != b"\x7fELF":
            sig = next((n for m, n in FILE_MAGICS if data.startswith(m)), None)
            out.update(kind="não-ELF", magic_hex=data[:6].hex(),
                       note="não é ELF; " + (f"assinatura de arquivo {sig} (pelos magic bytes); " if sig else "") + "conteúdo não verificado (nada inferido)")
            return out
        out["kind"] = "ELF"
        info = parse_elf(data)
        out.update(arch=info["machine"], elf_class=info["class"], endian=info["endian"], elf_type=info["type"],
                   needed=info["needed"], soname=info["soname"], java_symbols=info["java_symbols"],
                   jni_symbols=info["jni_symbols"], exports_total=info["exports_total"], method="stdlib")
        if info["warnings"]:
            out["status"], out["reason"] = "partial", "; ".join(info["warnings"])
        if readelf and work is not None:
            work.mkdir(parents=True, exist_ok=True)
            tmp = work / f"_elf_{out['sha256'][:12]}.so"
            tmp.write_bytes(data)
            try:
                r = _run_tool([str(readelf), "--file-header", "--dynamic-table", "--dyn-syms", "--wide", str(tmp)], timeout)
            finally:
                try:
                    tmp.unlink()
                except OSError:
                    pass
            if r.get("timed_out") or r.get("rc") not in (0, None) or r.get("error"):
                out["crosscheck"] = f"llvm-readelf indisponível/falhou (rc={r.get('rc')})"
            else:
                try:
                    txt = Path(r["log"]).read_text(encoding="utf-8", errors="replace") if r.get("log") else r.get("output", "")
                except OSError:
                    txt = ""
                lr = _parse_llvm_readelf(txt)
                diffs = []
                if lr["needed"] != info["needed"]:
                    diffs.append(f"NEEDED stdlib={info['needed']} llvm={lr['needed']}")
                if lr["java_symbols"] != info["java_symbols"]:
                    diffs.append(f"Java_* stdlib={len(info['java_symbols'])} llvm={len(lr['java_symbols'])}")
                out["method"] = "stdlib+llvm-readelf"
                out["llvm_machine"] = lr["machine"]
                out["crosscheck"] = "coincide" if not diffs else "diverge: " + " | ".join(diffs)
                if diffs:
                    out["status"], out["reason"] = "partial", "divergência stdlib x llvm-readelf"
    except Exception as ex:  # noqa: BLE001
        out["status"], out["reason"] = "partial", f"erro ao analisar ELF: {type(ex).__name__}: {ex}"
    return out


def _elf_stage(apk: Path, readelf: Path | None, work: Path) -> tuple[dict, list[dict]]:
    libs: list[dict] = []
    with zipfile.ZipFile(apk) as z:
        names = sorted(n for n in z.namelist() if n.endswith(".so"))
        for n in names:
            try:
                data = z.read(n)
            except Exception as ex:  # noqa: BLE001
                libs.append({"path": n, "status": "failed", "reason": f"leitura falhou: {ex}"})
                continue
            libs.append(analyze_so(n, data, readelf, work))
    if not libs:
        return _stage("skipped", "sem .so no APK"), libs
    bad = [x for x in libs if x["status"] != "ok"]
    if any(x["status"] == "failed" for x in bad) and len(bad) == len(libs):
        return _stage("failed", "todas as bibliotecas falharam"), libs
    if bad:
        return _stage("partial", "; ".join(f"{x['path']}: {x['reason']}" for x in bad)[:300]), libs
    return _stage("ok"), libs


# --------------------------------------------------------------------------- jadx + varredura de código

def _count_java(src: Path) -> int:
    try:
        return sum(1 for _ in src.rglob("*.java"))
    except OSError:
        return 0


def _jadx_error_count(log: Path) -> int | None:
    """Erros de decompilação: 'finished with errors, count: N' (jadx) ou, na falta, linhas com ERROR."""
    try:
        t = log.read_text(encoding="utf-8", errors="replace")
    except OSError:
        return None
    m = re.findall(r"finished with errors, count: (\d+)", t)
    if m:
        return int(m[-1])
    return sum(1 for ln in t.splitlines() if "ERROR" in ln)


def _jadx_stage(apk: Path, dst: Path, log: Path, timeout: float, has_dex: bool) -> dict:
    if not has_dex:
        return _stage("partial", ODEX_REASON, note="sem classes*.dex: jadx não executado")
    if not JADX.exists():
        return _stage("failed", "jadx indisponível (tools/bin/jadx.cmd)")
    shutil.rmtree(dst, ignore_errors=True)   # nunca reaproveitar árvore parcial de execução anterior
    dst.mkdir(parents=True, exist_ok=True)
    r = _run_tool([str(JADX), "--no-res", "--show-bad-code", "-d", str(dst), str(apk)], timeout, log)
    n = _count_java(dst / "sources")
    errs = _jadx_error_count(log)
    common = dict(rc=r.get("rc"), elapsed_s=r.get("elapsed_s"), timeout_s=timeout, java_files=n, log_errors=errs, log=_rel(log))
    if r.get("error"):
        return _stage("failed", r["error"], **common)
    if r.get("timed_out"):
        st = "partial" if n else "failed"
        return _stage(st, f"timeout após {timeout:g}s" + ("; árvore incompleta" if n else ""), timed_out=True, **common)
    if n == 0:
        return _stage("failed", f"jadx rc={r.get('rc')} sem fontes", **common)
    if r.get("rc") != 0:
        return _stage("partial", f"jadx rc={r.get('rc')}: {errs} erro(s) de decompilação reportados; fontes geradas", **common)
    return _stage("ok", "", **common)


def _scan_sources(src: Path, deadline: float | None = None, limit_per_pattern: int = HITS_LIMIT) -> tuple[dict, dict]:
    """Varre a árvore jadx. Retorna (hits, meta). Cada hit: file, line, class, method (heurístico), symbol, code (SÓ bruto)."""
    hits = {k: [] for k in SOURCE_PATTERNS}
    totals = {k: 0 for k in SOURCE_PATTERNS}
    rx = {k: re.compile(v) for k, v in SOURCE_PATTERNS.items()}
    files = 0
    interrupted = False
    for f in sorted(src.rglob("*.java")):
        if deadline is not None and time.monotonic() > deadline:
            interrupted = True
            break
        rel = f.relative_to(src).as_posix()
        if rel.startswith(SKIP_PREFIXES):
            continue
        try:
            lines = f.read_text(encoding="utf-8", errors="replace").splitlines()
        except OSError:
            continue
        files += 1
        cls = rel[:-5].replace("/", ".")
        method = None
        for i, line in enumerate(lines, 1):
            if len(line) < 4:
                continue
            mm = _METHOD_RX.match(line)
            if mm:
                method = mm[1]
            for k, r in rx.items():
                m = r.search(line)
                if not m:
                    continue
                totals[k] += 1
                if len(hits[k]) < limit_per_pattern:
                    grp = next((g for g in reversed(m.groups()) if g), None)
                    hits[k].append({"file": rel, "line": i, "class": cls, "method": method,
                                    "symbol": (grp or m.group(0)).strip()[:120], "code": line.strip()[:200]})
    return hits, {"files_scanned": files, "totals": totals, "limit_per_pattern": limit_per_pattern, "interrupted": interrupted}


# --------------------------------------------------------------------------- sessão (cruzamento de hashes)

def load_session(apk_dir: Path, session_path: str | Path | None = None) -> dict | None:
    """Lê o manifesto da coleta (packages.json: data.collected[].pull.{sha256,remote_hash,remote_algo})."""
    cands = []
    if session_path:
        sp = Path(session_path)
        cands.append(sp / "packages.json" if sp.is_dir() else sp)
    cands.append(apk_dir.parent / "packages.json")
    for c in cands:
        if c.is_file():
            try:
                j = json.loads(c.read_text(encoding="utf-8"))
            except (OSError, ValueError):
                continue
            by_file = {}
            for it in (j.get("data") or {}).get("collected", []) or []:
                loc = (it.get("pull") or {}).get("local")
                if loc:
                    by_file[ntpath.basename(loc)] = it
            return {"path": _rel(c), "simulated": bool(j.get("simulated")), "mode": j.get("mode"),
                    "generated": j.get("generated"), "by_file": by_file}
    return None


def session_check(sess: dict | None, apk_name: str, sha256: str, sha1: str, size: int) -> dict:
    if sess is None:
        return {"status": "sem manifesto da sessão"}
    it = sess["by_file"].get(apk_name)
    if not it:
        return {"status": "não listado no manifesto", "manifest": sess["path"]}
    pull = it.get("pull") or {}
    c: dict = {"manifest": sess["path"], "package": it.get("package"), "remote_path": pull.get("remote") or it.get("apk"),
               "pull_status": pull.get("status"), "versionName": it.get("versionName"),
               "oat_dir_on_device": bool(re.search(r"(^|\s)oat(\s|$)|/oat:", it.get("dir_listing") or "", re.M))}
    c["sha256_match"] = (pull.get("sha256") == sha256) if pull.get("sha256") else None
    if pull.get("remote_algo") == "sha1sum" and pull.get("remote_hash"):
        c["sha1_match"] = pull["remote_hash"].lower() == sha1
        c["remote_sha1"] = pull["remote_hash"].lower()
    else:
        c["sha1_match"] = None
    c["size_match"] = (pull.get("size") == size) if pull.get("size") is not None else None
    oks = [x for x in (c["sha256_match"], c["sha1_match"], c["size_match"]) if x is not None]
    c["status"] = "confere" if oks and all(oks) else ("DIVERGE" if oks else "sem hash no manifesto")
    c["simulated"] = bool(pull.get("simulated")) or bool(sess.get("simulated"))
    return c


# --------------------------------------------------------------------------- pipeline por APK

def _needs_run(prev: dict | None, opts: dict, stage: str) -> bool:
    """Decide se a etapa roda de novo (--resume). Resultado determinístico não repete; timeout só com limite maior."""
    if prev is None:
        return True
    st = prev.get("status")
    if st == "ok":
        return False
    if stage in ("jadx", "scan") and opts["jadx"] and prev.get("reason") == NOT_REQUESTED:
        return True
    if st == "skipped":
        return False
    if prev.get("timed_out"):
        return opts["timeout"] > float(prev.get("timeout_s") or 0)
    if st == "partial":
        return False
    return True   # failed sem timeout: tenta de novo


def _skip_reason_stage(reason: str) -> dict:
    return _stage("skipped", reason)


def process_apk(apk: Path, out: Path, opts: dict, prev_entry: dict | None, readelf: Path | None, sess: dict | None) -> dict:
    """Processa um APK. Nunca levanta: qualquer exceção vira etapa failed + motivo. Devolve a entrada de progresso + 'raw'."""
    stem = apk.stem
    raw_path = out / "raw" / f"{stem}.json"
    entry: dict = {"apk": apk.name, "path": _rel(apk), "stages": {}}
    raw: dict = {}
    try:
        data = apk.read_bytes()
        entry["sha256"], entry["sha1"], entry["size"] = hashlib.sha256(data).hexdigest(), hashlib.sha1(data).hexdigest(), len(data)
        del data
    except OSError as ex:
        entry["stages"]["inspect"] = _stage("failed", f"leitura do APK falhou: {ex}")
        entry["overall"] = "failed"
        return {"entry": entry, "raw": {}}
    prev_ok = prev_entry is not None and opts["resume"] and prev_entry.get("sha256") == entry["sha256"] and raw_path.exists()
    if prev_ok:
        try:
            raw = json.loads(raw_path.read_text(encoding="utf-8"))
        except (OSError, ValueError):
            prev_ok = False
            raw = {}
    pst = (prev_entry or {}).get("stages", {}) if prev_ok else {}
    stages = entry["stages"]

    def run_stage(name, fn, force=False):
        if prev_ok and not force and not _needs_run(pst.get(name), opts, name):
            stages[name] = dict(pst[name], reused=True)
            return False
        t0 = time.monotonic()
        try:
            fn()
        except zipfile.BadZipFile as ex:
            stages[name] = _stage("failed", f"zip inválido: {ex}")
        except Exception as ex:  # noqa: BLE001
            stages[name] = _stage("failed", f"{type(ex).__name__}: {ex}")
        stages[name].setdefault("elapsed_s", round(time.monotonic() - t0, 1))
        return True

    # inspect
    def do_inspect():
        r = apkinspect.inspect_apk(apk)
        raw["inspect"] = r
        reasons = []
        if not r["dex_files"]:
            reasons.append(ODEX_REASON)
        if r.get("manifest_error"):
            reasons.append(f"manifest ilegível: {r['manifest_error']}")
        stages["inspect"] = _stage("partial" if reasons else "ok", "; ".join(reasons))
    run_stage("inspect", do_inspect)
    ins = raw.get("inspect") or {}
    has_dex = bool(ins.get("dex_files"))

    # elf
    def do_elf():
        st, libs = _elf_stage(apk, readelf, out / "work")
        raw["elf"] = libs
        stages["elf"] = st
    run_stage("elf", do_elf)

    # jadx + scan
    if not opts["jadx"]:
        stages["jadx"] = _skip_reason_stage(NOT_REQUESTED)
        stages["scan"] = _skip_reason_stage(NOT_REQUESTED)
        raw.pop("source_hits", None)
        raw.pop("scan_meta", None)
    else:
        dst = out / "jadx" / stem

        def do_jadx():
            stages["jadx"] = _jadx_stage(apk, dst, out / "logs" / f"{stem}.jadx.log", opts["timeout"], has_dex)

        jadx_ran = run_stage("jadx", do_jadx)

        def do_scan():
            j = stages["jadx"]
            raw.pop("source_hits", None)
            raw.pop("scan_meta", None)
            if j.get("status") not in ("ok", "partial") or not (dst / "sources").exists():
                stages["scan"] = _skip_reason_stage(j.get("reason") or "sem fontes jadx")
                return
            deadline = time.monotonic() + opts["timeout"]
            hits, meta = _scan_sources(dst / "sources", deadline)
            raw["source_hits"], raw["scan_meta"] = hits, meta
            if meta["interrupted"]:
                stages["scan"] = _stage("partial", f"varredura interrompida por tempo ({opts['timeout']:g}s)", timed_out=True,
                                        timeout_s=opts["timeout"], files_scanned=meta["files_scanned"])
            elif j["status"] == "partial":
                stages["scan"] = _stage("partial", f"árvore jadx parcial: {j['reason']}", files_scanned=meta["files_scanned"])
            else:
                stages["scan"] = _stage("ok", "", files_scanned=meta["files_scanned"])
        run_stage("scan", do_scan, force=jadx_ran)

    # estado geral: só conta etapas solicitadas
    active = [s for s in stages.values() if s["status"] != "skipped"]
    if any(s["status"] == "failed" for s in active):
        entry["overall"] = "failed"
    elif any(s["status"] == "partial" for s in active):
        entry["overall"] = "partial"
    else:
        entry["overall"] = "ok"
    entry["jadx_requested"] = bool(opts["jadx"])
    entry["session_check"] = session_check(sess, apk.name, entry["sha256"], entry["sha1"], entry["size"])
    raw["session_check"] = entry["session_check"]
    entry["updated"] = _now()
    return {"entry": entry, "raw": raw}


# --------------------------------------------------------------------------- catálogo (compartilhável)

def catalog_entry(entry: dict, raw: dict) -> dict:
    """Entrada do catálogo: só fatos e localizadores. Jamais inclui 'code'."""
    ins = raw.get("inspect") or {}
    m = ins.get("manifest") or {}
    app = m.get("application") or {}
    pkg = m.get("package")
    comps = []
    for c in m.get("components", []):
        comps.append({"type": c["type"], "name": c["name"], "exported_effective": c.get("exported_effective"),
                      "exported_attr": c.get("exported"), "permission": c.get("permission"),
                      "process_attr": c.get("process"), "process_effective": c.get("process_effective"),
                      "authorities": c.get("authorities"),
                      "intent_filters": [{"actions": f["actions"], "categories": f["categories"]} for f in c["intent_filters"]]})
    hints = ins.get("hints") or {}
    libs = []
    for x in raw.get("elf") or []:
        libs.append({k: x.get(k) for k in ("path", "size", "sha256", "kind", "arch", "elf_class", "endian", "elf_type", "needed", "soname",
                                              "java_symbols", "jni_symbols", "exports_total", "dev_refs", "method", "crosscheck",
                                              "magic_hex", "note", "status", "reason") if x.get(k) not in (None, [], "")})
    hits = raw.get("source_hits")
    meta = raw.get("scan_meta") or {}
    findings = None
    if hits is not None:
        findings = {"evidence": EVIDENCE["code_findings"], "limit_per_pattern": meta.get("limit_per_pattern"),
                    "files_scanned": meta.get("files_scanned"), "totals": meta.get("totals"), "interrupted": meta.get("interrupted"),
                    "items": {k: [{"locator": f"{h['file']}:{h['line']}", "class": h["class"], "method": h.get("method"),
                                   "symbol": h["symbol"]} for h in v] for k, v in hits.items() if v}}
    return {
        "apk": entry["apk"], "path": entry["path"], "size": entry.get("size"), "sha256": entry.get("sha256"), "sha1": entry.get("sha1"),
        "status": entry["overall"], "stages": {k: {kk: vv for kk, vv in v.items() if kk in ("status", "reason", "rc", "elapsed_s", "timeout_s", "timed_out", "java_files", "log_errors", "files_scanned", "reused")} for k, v in entry["stages"].items()},
        "session_check": entry.get("session_check"),
        "manifest": {
            "evidence": EVIDENCE["manifest"], "package": pkg, "versionName": m.get("versionName"), "versionCode": m.get("versionCode"),
            "sharedUserId": m.get("sharedUserId"), "minSdk": m.get("minSdk"), "targetSdk": m.get("targetSdk"),
            "application": {"name": app.get("name"), "process_attr": app.get("process"),
                            "process_effective": apkinspect.resolve_process(pkg or "", app.get("process")),
                            "persistent": app.get("persistent"), "debuggable": app.get("debuggable")} if m else None,
            "uses_permissions": m.get("uses_permissions", []), "declared_permissions": m.get("permissions", []),
            "uses_libraries": m.get("uses_libraries", []), "components": comps,
        },
        "native": {"evidence": EVIDENCE["elf"], "abis": ins.get("abis", []), "libs": libs},
        "dex": {"evidence": EVIDENCE["dex_strings"], "dex_files": ins.get("dex_files", []), "has_dex": bool(ins.get("dex_files")),
                "has_aidl_files": ins.get("has_aidl"), "string_count": ins.get("dex_string_count"),
                "intent_actions": hints.get("intent_actions", []), "device_nodes": hints.get("device_nodes", []),
                "sys_paths": hints.get("sys_paths", []), "props": hints.get("props", []),
                "aidl_interfaces": hints.get("aidl_interfaces", []), "load_library_candidates": ins.get("load_library_candidates", [])},
        "code_findings": findings,
    }


def _name_index(apks: list[dict]) -> dict:
    """Índice nome -> papéis (package / sharedUserId / process). Permite atribuir ex.: processo 'com.nwd.kernel.setting'."""
    idx: dict[str, list[dict]] = {}

    def add(name, role, a, detail=None):
        if name:
            idx.setdefault(name, []).append({"role": role, "apk": a["apk"], "package": a["manifest"]["package"], **({"detail": detail} if detail else {})})
    for a in apks:
        m = a["manifest"]
        add(m["package"], "package", a)
        add(m.get("sharedUserId"), "sharedUserId", a)
        app = m.get("application") or {}
        if app.get("process_attr"):
            add(app["process_effective"], "application.process", a, app["process_attr"])
        for c in m["components"]:
            if c.get("process_attr"):
                add(c["process_effective"], "component.process", a, f"{c['type']} {c['name']}")
    # só nomes com mais de um papel/APK interessam como "atribuição"; mantém tudo, o relatório filtra
    return idx


def build_catalog(entries: list[dict], raws: dict, meta: dict, loose: list[dict] | None = None) -> dict:
    apks = [catalog_entry(e, raws.get(e["apk"], {})) for e in entries]
    tot = {"encontrados": meta["found"], "processados": len(entries),
           "completos": sum(1 for e in entries if e["overall"] == "ok"),
           "parciais": sum(1 for e in entries if e["overall"] == "partial"),
           "falhos": sum(1 for e in entries if e["overall"] == "failed")}
    cat = {"schema": SCHEMA, "generated": _now(), "simulated": bool(meta.get("simulated")),
           "banner": "SIMULADO — não é dado real da central" if meta.get("simulated") else None,
           "source": {"apk_dir": meta["apk_dir"], "session_manifest": (meta.get("session") or {}).get("path"),
                      "session_generated": (meta.get("session") or {}).get("generated")},
           "options": {"jadx": meta["jadx"], "timeout_s": meta["timeout"]}, "tools": meta["tools"], "evidence_levels": EVIDENCE,
           "totals": tot, "name_index": _name_index(apks), "apks": apks}
    if loose is not None:
        cat["loose_libs"] = loose
    return _redact_obj(_strip_code(cat))


def to_markdown(cat: dict) -> str:
    t = cat["totals"]
    L = ["# Relatório de APKs NWD (gerado)", ""]
    if cat.get("simulated"):
        L += ["> **SIMULADO** — dados não reais.", ""]
    L += [f"Gerado em {cat['generated']} · esquema `{cat['schema']}` · origem `{cat['source']['apk_dir']}`", "",
          "> Pontos de interesse automáticos. Manifest/ELF/hashes = confirmado (fato do arquivo); achados de código = provável (heurística); "
          "papel funcional e protocolo = não verificado.", "",
          "## Totais", "",
          f"- encontrados: {t['encontrados']} · processados: {t['processados']} · **completos: {t['completos']}** · "
          f"parciais: {t['parciais']} · falhos: {t['falhos']}",
          f"- jadx solicitado: {cat['options']['jadx']} · limite por APK: {cat['options']['timeout_s']:g}s",
          "- ferramentas: " + "; ".join(f"{k}: {v}" for k, v in cat["tools"].items()), ""]
    L += ["## Atribuição de nomes (package / sharedUserId / process)", "",
          "Nomes com mais de um papel ou presentes em `android:process`/`sharedUserId` (atribuição de processos observados, ex. em `ttyS3`):", ""]
    for name, roles in sorted(cat["name_index"].items()):
        if any(r["role"] != "package" for r in roles):
            L.append(f"- `{name}`: " + "; ".join(f"{r['role']} em `{r['apk']}`" + (f" ({r['detail']})" if r.get("detail") else "") for r in roles))
    L += ["", "## Resumo por APK", "", "| APK | pacote | versão | sharedUserId | status | etapas | hashes sessão |", "|---|---|---|---|---|---|---|"]
    for a in cat["apks"]:
        m = a["manifest"]
        st = ", ".join(f"{k}={v['status']}" for k, v in a["stages"].items())
        sc = (a.get("session_check") or {}).get("status", "-")
        L.append(f"| `{a['apk']}` | {m['package']} | {m.get('versionName')} | {m.get('sharedUserId') or '-'} | **{a['status']}** | {st} | {sc} |")
    problems = [a for a in cat["apks"] if a["status"] != "ok" or any(v["status"] in ("partial", "failed") for v in a["stages"].values())]
    if problems:
        L += ["", "## Parciais e falhas (motivos)", ""]
        for a in problems:
            for k, v in a["stages"].items():
                if v["status"] in ("partial", "failed"):
                    L.append(f"- `{a['apk']}` / {k}: **{v['status']}** — {v.get('reason') or '-'}")
    L += ["", "## Detalhe por APK", ""]
    for a in cat["apks"]:
        m = a["manifest"]
        L += [f"### {m['package'] or a['apk']}", f"- APK: `{a['path']}` · sha256 `{a['sha256']}` · sha1 `{a['sha1']}` · {a['size']} B",
              f"- versão {m.get('versionName')} ({m.get('versionCode')}) · sharedUserId `{m.get('sharedUserId')}` · minSdk {m.get('minSdk')} · targetSdk {m.get('targetSdk')}"]
        app = m.get("application") or {}
        if app:
            L.append(f"- application: process attr `{app.get('process_attr')}` → efetivo `{app.get('process_effective')}`")
        exp = [c for c in m["components"] if c.get("exported_effective")]
        L.append(f"- componentes: {len(m['components'])} ({len(exp)} exportados efetivos); permissões usadas: {len(m['uses_permissions'])}; uses-library: {len(m['uses_libraries'])}")
        for c in exp:
            acts = sorted({x for f in c["intent_filters"] for x in f["actions"]})
            L.append(f"  - `{c['type']}` {c['name']}" + (f" — actions: {', '.join(acts)}" if acts else "") +
                     (f" — perm: {c['permission']}" if c.get("permission") else "") + (f" — process: {c['process_effective']}" if c.get("process_attr") else ""))
        for lib in a["native"]["libs"]:
            L.append(f"- .so `{lib['path']}` {lib.get('arch') or lib.get('kind')} · NEEDED {', '.join(lib.get('needed', [])) or '-'}"
                     f" · Java_* {len(lib.get('java_symbols', []))} · /dev: {', '.join(lib.get('dev_refs', [])[:6]) or '-'}")
        d = a["dex"]
        for k in ("intent_actions", "device_nodes", "aidl_interfaces"):
            if d.get(k):
                L.append(f"- {k} ({len(d[k])}): " + ", ".join(f"`{x}`" for x in d[k][:25]))
        f = a.get("code_findings")
        if f:
            L.append("- código-fonte (jadx, localizadores):")
            for k, lst in f["items"].items():
                tot = (f.get("totals") or {}).get(k, len(lst))
                L.append(f"  - **{k}** ({tot}): " + "; ".join(f"`{h['locator']}` {h['symbol'][:40]}" for h in lst[:5]))
        L.append("")
    if cat.get("loose_libs"):
        L += ["## .so soltos (--so-dir)", ""]
        for lib in cat["loose_libs"]:
            L.append(f"- `{lib['path']}` {lib.get('arch') or lib.get('kind')} · NEEDED {', '.join(lib.get('needed', [])) or '-'} · Java_* {len(lib.get('java_symbols', []))} · /dev: {', '.join(lib.get('dev_refs', [])[:6]) or '-'}")
        L.append("")
    return "\n".join(L)   # construído só a partir do catálogo já redigido


# --------------------------------------------------------------------------- orquestração

def analyze_dir(apk_dir: str | Path, out_dir: str | Path, use_jadx: bool = False, *, timeout: float = DEFAULT_TIMEOUT,
                resume: bool = False, only: list[str] | None = None, session: str | Path | None = None,
                so_dir: str | Path | None = None, use_readelf: bool = True, log=print) -> dict:
    apk_dir, out = Path(apk_dir), Path(out_dir)
    out.mkdir(parents=True, exist_ok=True)
    apks = sorted(apk_dir.glob("*.apk"))
    found = len(apks)
    if only:
        sel = {o if o.endswith(".apk") else o + ".apk" for o in only}
        apks = [a for a in apks if a.name in sel]
    opts = {"jadx": bool(use_jadx), "timeout": float(timeout), "resume": bool(resume)}
    readelf = find_readelf() if use_readelf else None
    prog_path = out / "progress.json"
    prog: dict = {"schema": PROGRESS_SCHEMA, "apks": {}}
    if resume and prog_path.exists():
        try:
            prog = json.loads(prog_path.read_text(encoding="utf-8"))
            if prog.get("schema") != PROGRESS_SCHEMA:
                prog = {"schema": PROGRESS_SCHEMA, "apks": {}}
        except (OSError, ValueError):
            prog = {"schema": PROGRESS_SCHEMA, "apks": {}}
    tools = prog.get("tools") if (resume and prog.get("tools")) else None
    if tools is None:
        tools = tool_versions(readelf)
    prog.update(tools=tools, options=opts, source=str(apk_dir), started=prog.get("started") or _now())
    sess = load_session(apk_dir, session)
    raws: dict[str, dict] = {}
    entries: list[dict] = []
    for i, apk in enumerate(apks, 1):
        prev = prog["apks"].get(apk.name)
        log(f"[{i}/{len(apks)}] {apk.name}")
        try:
            res = process_apk(apk, out, opts, prev, readelf, sess)
        except Exception as ex:  # noqa: BLE001   (rede de segurança final: nunca derruba o lote)
            res = {"entry": {"apk": apk.name, "path": _rel(apk), "sha256": "", "sha1": "", "size": 0, "overall": "failed",
                             "stages": {"inspect": _stage("failed", f"{type(ex).__name__}: {ex}")}}, "raw": {}}
        e, raw = res["entry"], res["raw"]
        if e.get("sha256"):
            _write_json(out / "raw" / f"{apk.stem}.json", raw)
        prog["apks"][apk.name] = e
        prog["updated"] = _now()
        _write_json(prog_path, prog)
        entries.append(e)
        raws[apk.name] = raw
        log("    -> " + e["overall"] + " " + ", ".join(f"{k}={v['status']}" for k, v in e["stages"].items()))
    # catálogo = todos os APKs da pasta (os não processados nesta chamada vêm do progresso + raw/)
    if only:
        done = {e["apk"] for e in entries}
        for apk in sorted(apk_dir.glob("*.apk")):
            pe = prog["apks"].get(apk.name)
            if apk.name in done or not pe:
                continue
            try:
                raws[apk.name] = json.loads((out / "raw" / f"{apk.stem}.json").read_text(encoding="utf-8"))
            except (OSError, ValueError):
                continue
            entries.append(pe)
        entries.sort(key=lambda e: e["apk"])
    loose = None
    if so_dir:
        loose = []
        for f in sorted(Path(so_dir).rglob("*.so")):
            try:
                x = analyze_so(_rel(f), f.read_bytes(), readelf, out / "work")
            except OSError as ex:
                x = {"path": _rel(f), "status": "failed", "reason": str(ex)}
            loose.append({k: v for k, v in x.items() if v not in (None, [], "")})
    meta = {"found": found, "apk_dir": _rel(apk_dir), "jadx": opts["jadx"], "timeout": opts["timeout"], "tools": tools,
            "session": sess, "simulated": bool(sess and sess.get("simulated")) or any((e.get("session_check") or {}).get("simulated") for e in entries)}
    cat = build_catalog(entries, raws, meta, loose)
    _write_json(out / "nwd_catalog.json", cat)
    (out / "NWD_APK_REPORT.md").write_text(to_markdown(cat), encoding="utf-8")
    shutil.rmtree(out / "work", ignore_errors=True)
    t = cat["totals"]
    return {"count": t["processados"], "found": t["encontrados"], "complete": t["completos"], "partial": t["parciais"],
            "failed": t["falhos"], "out": str(out), "catalog": str(out / "nwd_catalog.json"), "report": str(out / "NWD_APK_REPORT.md")}
