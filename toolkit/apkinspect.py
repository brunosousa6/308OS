"""Inspeção estática de APKs (sem instalar, sem executar).

- Manifest binário (AXML) → pacote, versão, sdk, permissões, componentes, intent-filters, exported
- DEX → tabela de strings; filtra pistas relevantes (intents, broadcasts, /dev/tty*, serial, CAN, MCU, AIDL)
- Bibliotecas nativas (ABIs) e .so referenciadas
Uso típico: python -m toolkit apk <arquivo.apk> [--json]
"""
from __future__ import annotations

import hashlib
import re
import struct
import zipfile
from pathlib import Path

ANDROID_NS = "http://schemas.android.com/apk/res/android"
# resource IDs de atributos android: (quando o nome no pool vem vazio, comum em APKs ofuscados)
# IDs conferidos contra Android SDK platforms/android-36/data/res/values/public-final.xml (process = 0x01010011)
ATTR_IDS = {0x01010003: "name", 0x0101021b: "versionCode", 0x0101021c: "versionName", 0x0101020c: "minSdkVersion",
            0x01010270: "targetSdkVersion", 0x01010010: "exported", 0x01010006: "permission",
            0x01010018: "authorities", 0x0101000e: "enabled", 0x01010011: "process", 0x01010001: "label",
            0x0101000b: "sharedUserId", 0x01010009: "protectionLevel", 0x0101000d: "persistent",
            0x0101000f: "debuggable", 0x01010271: "maxSdkVersion"}

RES_STRING_POOL, RES_XML, RES_XML_START_NS, RES_XML_END_NS = 0x0001, 0x0003, 0x0100, 0x0101
RES_XML_START_EL, RES_XML_END_EL, RES_XML_RESMAP = 0x0102, 0x0103, 0x0180
TYPE_STRING, TYPE_INT_DEC, TYPE_INT_HEX, TYPE_BOOL, TYPE_REF = 0x03, 0x10, 0x11, 0x12, 0x01


def _string_pool(data: bytes, off: int) -> list[str]:
    _t, hsize, size, count, _styles, flags, strings_start, _styles_start = struct.unpack_from("<HHIIIIII", data, off)
    utf8 = bool(flags & 0x100)
    offsets = struct.unpack_from(f"<{count}I", data, off + hsize)
    base = off + strings_start
    out = []
    for o in offsets:
        p = base + o
        if utf8:
            n = data[p]; p += 1
            if n & 0x80:
                p += 1
            ln = data[p]; p += 1
            if ln & 0x80:
                ln = ((ln & 0x7F) << 8) | data[p]; p += 1
            out.append(data[p:p + ln].decode("utf-8", "replace"))
        else:
            ln = struct.unpack_from("<H", data, p)[0]; p += 2
            if ln & 0x8000:
                ln = ((ln & 0x7FFF) << 16) | struct.unpack_from("<H", data, p)[0]; p += 2
            out.append(data[p:p + ln * 2].decode("utf-16-le", "replace"))
    return out


def parse_axml(data: bytes) -> list[dict]:
    """Retorna eventos [{'event':'start'|'end','tag':..,'attrs':{..},'depth':n}]."""
    t, hsize, total = struct.unpack_from("<HHI", data, 0)
    if t != RES_XML:
        raise ValueError("não é AXML")
    off = hsize
    strings: list[str] = []
    resmap: list[int] = []
    events = []
    depth = 0
    while off < min(total, len(data)):
        ctype, chsize, csize = struct.unpack_from("<HHI", data, off)
        if csize == 0:
            break
        if ctype == RES_STRING_POOL:
            strings = _string_pool(data, off)
        elif ctype == RES_XML_RESMAP:
            n = (csize - chsize) // 4
            resmap = list(struct.unpack_from(f"<{n}I", data, off + chsize))
        elif ctype == RES_XML_START_EL:
            ns, name, attr_start, attr_size, attr_count = struct.unpack_from("<iiHHH", data, off + 16)
            tag = strings[name] if 0 <= name < len(strings) else "?"
            attrs = {}
            p = off + 16 + attr_start
            for _ in range(attr_count):
                ans, aname, araw, _sz, _r, dtype, dval = struct.unpack_from("<iiiHBBi", data, p)
                key = strings[aname] if 0 <= aname < len(strings) else ""
                if not key and 0 <= aname < len(resmap):
                    key = ATTR_IDS.get(resmap[aname], f"0x{resmap[aname]:08x}")
                if dtype == TYPE_STRING:
                    val = strings[dval] if 0 <= dval < len(strings) else ""
                elif araw >= 0 and araw < len(strings):
                    val = strings[araw]
                elif dtype == TYPE_BOOL:
                    val = dval != 0
                elif dtype in (TYPE_INT_DEC,):
                    val = dval
                elif dtype == TYPE_INT_HEX:
                    val = hex(dval & 0xFFFFFFFF)
                elif dtype == TYPE_REF:
                    val = f"@0x{dval & 0xFFFFFFFF:08x}"
                else:
                    val = dval
                attrs[key] = val
                p += attr_size
            events.append({"event": "start", "tag": tag, "attrs": attrs, "depth": depth})
            depth += 1
        elif ctype == RES_XML_END_EL:
            depth -= 1
            events.append({"event": "end", "depth": depth})
        off += csize
    return events


def summarize_manifest(events: list[dict]) -> dict:
    m = {"package": None, "versionCode": None, "versionName": None, "sharedUserId": None, "minSdk": None,
         "targetSdk": None, "uses_permissions": [], "permissions": [], "components": [], "uses_libraries": [],
         "application": None}
    stack: list[dict] = []
    current = None
    current_filter = None
    for e in events:
        if e["event"] == "end":
            if stack:
                popped = stack.pop()
                if popped is current_filter:
                    current_filter = None
                if popped is current:
                    current = None
            continue
        tag, a = e["tag"], e["attrs"]
        node = {"tag": tag}
        if tag == "manifest":
            m["package"] = a.get("package"); m["versionCode"] = a.get("versionCode"); m["versionName"] = a.get("versionName")
            m["sharedUserId"] = a.get("sharedUserId")
        elif tag == "uses-sdk":
            m["minSdk"] = a.get("minSdkVersion"); m["targetSdk"] = a.get("targetSdkVersion")
        elif tag == "application":
            m["application"] = {"name": a.get("name"), "process": a.get("process"), "persistent": a.get("persistent"),
                                "debuggable": a.get("debuggable"), "permission": a.get("permission")}
        elif tag in ("uses-permission", "uses-permission-sdk-23"):
            m["uses_permissions"].append(a.get("name"))
        elif tag == "permission":
            m["permissions"].append({"name": a.get("name"), "protectionLevel": a.get("protectionLevel")})
        elif tag == "uses-library":
            m["uses_libraries"].append(a.get("name"))
        elif tag in ("activity", "activity-alias", "service", "receiver", "provider"):
            current = {"type": tag, "name": a.get("name"), "exported": a.get("exported"), "permission": a.get("permission"),
                       "process": a.get("process"), "authorities": a.get("authorities"), "intent_filters": []}
            m["components"].append(current)
            node = current
        elif tag == "intent-filter" and current is not None:
            current_filter = {"actions": [], "categories": [], "data": []}
            current["intent_filters"].append(current_filter)
            node = current_filter
        elif tag == "action" and current_filter is not None:
            current_filter["actions"].append(a.get("name"))
        elif tag == "category" and current_filter is not None:
            current_filter["categories"].append(a.get("name"))
        elif tag == "data" and current_filter is not None:
            current_filter["data"].append({k: v for k, v in a.items()})
        stack.append(node)
    pkg = m["package"] or ""
    app_proc = (m["application"] or {}).get("process")
    m["uses_permissions"] = list(dict.fromkeys(x for x in m["uses_permissions"] if x))
    for c in m["components"]:
        if c["name"] and c["name"].startswith("."):
            c["name"] = pkg + c["name"]
        # processo efetivo: componente > application > pacote; ":x" = processo privado "<pacote>:x"
        raw = c.get("process") or app_proc
        c["process_effective"] = resolve_process(pkg, raw)
        # regra do Android <= 11: exported implícito se houver intent-filter
        if c["exported"] is None:
            c["exported_effective"] = bool(c["intent_filters"])
        else:
            c["exported_effective"] = bool(c["exported"])
    return m


def resolve_process(pkg: str, raw: str | None) -> str | None:
    """Nome efetivo de processo conforme o Android: ausente = pacote; ':x' = '<pacote>:x'; senão literal."""
    if not raw:
        return pkg or None
    if isinstance(raw, str) and raw.startswith(":"):
        return f"{pkg}{raw}"
    return raw


def dex_strings(data: bytes) -> list[str]:
    if not data.startswith(b"dex\n"):
        return []
    count, off = struct.unpack_from("<II", data, 56)
    out = []
    for i in range(count):
        sdo = struct.unpack_from("<I", data, off + i * 4)[0]
        p = sdo
        # uleb128 (utf16 length) — ignorado
        while data[p] & 0x80:
            p += 1
        p += 1
        end = data.index(b"\0", p)
        out.append(data[p:end].decode("utf-8", "replace"))   # MUTF-8 ~ UTF-8 para ASCII
    return out


HINT_PATTERNS = {
    "intent_actions": re.compile(r"^(android\.intent\.action\.|com\.nwd\.|nwd\.|com\.android\.car\.)[\w\.]+$"),
    "device_nodes": re.compile(r"^/dev/[\w/\-\.]+$"),
    "sys_paths": re.compile(r"^/(sys|proc)/[\w/\-\.]+$"),
    "aidl_interfaces": re.compile(r"^L[\w/\$]*(I[A-Z]\w*|Stub|Binder)[\w\$]*;$"),
    "props": re.compile(r"^(ro|sys|persist)\.[\w\.]+$"),
    "keywords": re.compile(r"(?i)(serial|uart|baud|mcu|canbus|can_|backcar|reverse|steer|swc|key_?code|amp|eq_|fader|balance|illum|acc_?on|power)"),
}


def _hints(strings: list[str]) -> dict:
    h = {k: set() for k in HINT_PATTERNS}
    for s in strings:
        if len(s) > 200:
            continue
        for k, rx in HINT_PATTERNS.items():
            if rx.search(s) if k == "keywords" else rx.match(s):
                h[k].add(s)
    return {k: sorted(v)[:500] for k, v in h.items()}


def inspect_apk(path: str | Path, with_strings: bool = True) -> dict:
    p = Path(path)
    raw = p.read_bytes()
    sha = hashlib.sha256(raw).hexdigest()
    res: dict = {"path": str(p), "size": p.stat().st_size, "sha256": sha, "sha1": hashlib.sha1(raw).hexdigest()}
    del raw
    with zipfile.ZipFile(p) as z:
        names = z.namelist()
        res["entries"] = len(names)
        res["dex_files"] = [n for n in names if re.match(r"^classes\d*\.dex$", n)]
        res["abis"] = sorted({n.split("/")[1] for n in names if n.startswith("lib/") and n.count("/") >= 2})
        res["native_libs"] = sorted(n for n in names if n.startswith("lib/") and n.endswith(".so"))
        res["embedded_so"] = sorted(n for n in names if n.endswith(".so") and not n.startswith("lib/"))   # ex.: res/raw/libarm.so
        res["signature_files"] = [n for n in names if n.startswith("META-INF/") and n.split(".")[-1] in ("RSA", "DSA", "EC")]
        res["has_aidl"] = any(n.endswith(".aidl") for n in names)
        res["odex_needed"] = not res["dex_files"]   # app de sistema "odexado": dex está em oat/arm/*.odex
        try:
            res["manifest"] = summarize_manifest(parse_axml(z.read("AndroidManifest.xml")))
        except Exception as ex:  # noqa: BLE001
            res["manifest_error"] = str(ex)
        if with_strings:
            allstr: list[str] = []
            for d in res["dex_files"]:
                allstr += dex_strings(z.read(d))
            res["dex_string_count"] = len(allstr)
            res["hints"] = _hints(allstr)
            res["load_library_candidates"] = sorted({s for s in allstr if re.fullmatch(r"[a-z][a-z0-9_\-]{2,40}", s)
                                                     and any(f"lib{s}.so" in n for n in names)})
    return res


def format_report(r: dict) -> str:
    m = r.get("manifest", {})
    lines = [f"APK: {r['path']}", f"  sha256: {r['sha256']}  tamanho: {r['size']}",
             f"  pacote: {m.get('package')}  versão: {m.get('versionName')} ({m.get('versionCode')})  sharedUserId: {m.get('sharedUserId')}",
             f"  minSdk/targetSdk: {m.get('minSdk')}/{m.get('targetSdk')}  ABIs: {', '.join(r['abis']) or '-'}  dex: {len(r['dex_files'])}"]
    if r.get("odex_needed"):
        lines.append("  ! sem classes.dex: app odexado — coletar oat/arm/*.odex junto (scripts/04 lista o diretório)")
    lines.append(f"  permissões usadas: {len(m.get('uses_permissions', []))}")
    for c in m.get("components", []):
        flag = "EXPORTED" if c.get("exported_effective") else "interno"
        lines.append(f"  [{c['type']}] {c['name']} ({flag}){' perm=' + str(c['permission']) if c.get('permission') else ''}")
        for f in c["intent_filters"]:
            for a in f["actions"]:
                lines.append(f"      action: {a}")
    for k, v in (r.get("hints") or {}).items():
        if v:
            lines.append(f"  pistas/{k}: {', '.join(v[:15])}{' …' if len(v) > 15 else ''}")
    return "\n".join(lines)
