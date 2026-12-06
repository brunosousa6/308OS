"""Grafo de dependências dos apps/serviços NWD (análise ESTÁTICA, somente leitura; stdlib).

Entradas (nada é executado nem enviado a rede):
  - árvores de app: <raiz>/<pacote>/resources/AndroidManifest.xml + <raiz>/<pacote>/sources/** (saída do jadx) ou
    qualquer árvore com AndroidManifest.xml (XML texto) + fontes .java/.kt (ex.: o Shell em android/app/src/main);
  - init.rc (service/class/oneshot/disabled/socket e gatilhos start);
  - diretórios de bibliotecas nativas (lib*.so) para casar System.loadLibrary.

Graus (cada aresta carrega o seu): confirmado = literal/constante resolvida na MESMA instrução da chamada (ou
declaração direta no manifesto/init.rc); provável = ligação inferida pelo arquivo (variável/ação no mesmo arquivo)
ou por casamento de nomes entre pacotes; não verificado nunca vira aresta (vai para `lacunas`).
Não inventa protocolo NWD/MCU/CAN: só relaciona nomes de componente, ação, interface e biblioteca.
"""
from __future__ import annotations

import json
import re
import xml.etree.ElementTree as ET
from collections import defaultdict
from pathlib import Path

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"
SKIP_DIRS = ("android/support", "androidx", "kotlin/", "kotlinx/")
CALLS = ("bindService", "startService", "stopService", "sendBroadcast", "sendOrderedBroadcast", "sendStickyBroadcast",
         "registerReceiver", "startActivity", "startActivityForResult")
CALL_RE = re.compile(r"\b(" + "|".join(CALLS) + r")\s*\(")
CONST_RE = re.compile(r'\b(?:static\s+)?final\s+String\s+(\w+)\s*=\s*"([^"\n]*)"\s*;')
STR_RE = re.compile(r'"([^"\\\n]*)"')
LOADLIB_RE = re.compile(r'System\.loadLibrary\(\s*"([^"]+)"\s*\)')
LOAD_RE = re.compile(r'System\.load\(\s*"([^"]+)"\s*\)')
SM_GET_RE = re.compile(r'ServiceManager\.(getService|checkService|addService)\(\s*"([^"]+)"')
STUB_RE = re.compile(r'\b((?:[A-Za-z_]\w*\.)*I[A-Z]\w*)\.Stub\b(\.asInterface)?')
AIDL_EXT_RE = re.compile(r'\bclass\s+\w+\s+extends\s+((?:[A-Za-z_]\w*\.)*I[A-Z]\w*)\.Stub\b')
IMPORT_RE = re.compile(r'^import\s+([\w.]+)\s*;', re.M)
PKG_LIT_RE = re.compile(r'"((?:com|br|org)\.[a-z0-9_]+(?:\.[a-z0-9_]+)+)"')
PLATFORM_ACTION_PREFIXES = ("android.", "com.android.", "com.google.")


def _line_of(text: str, idx: int) -> int:
    return text.count("\n", 0, idx) + 1


# ------------------------------------------------------------------ manifesto
def parse_manifest(path: Path, package_hint: str | None = None) -> dict:
    root = ET.parse(path).getroot()
    pkg = root.get("package") or package_hint or ""
    a = lambda e, k: e.get(ANDROID_NS + k)
    m = {"package": pkg, "sharedUserId": a(root, "sharedUserId"), "uses_permissions": [], "permissions": [],
         "components": [], "uses_libraries": [], "persistent": None, "home": False}
    for e in root.findall("uses-permission"):
        if a(e, "name"):
            m["uses_permissions"].append(a(e, "name"))
    for e in root.findall("permission"):
        if a(e, "name"):
            m["permissions"].append({"name": a(e, "name"), "protectionLevel": a(e, "protectionLevel")})
    app = root.find("application")
    if app is None:
        return m
    m["persistent"] = a(app, "persistent")
    for e in app.findall("uses-library"):
        if a(e, "name"):
            m["uses_libraries"].append(a(e, "name"))
    for tag in ("activity", "activity-alias", "service", "receiver", "provider"):
        for e in app.findall(tag):
            name = a(e, "name") or ""
            if name.startswith("."):
                name = pkg + name
            elif name and "." not in name:
                name = pkg + "." + name
            filters = []
            for f in e.findall("intent-filter"):
                filters.append({"actions": [a(x, "name") for x in f.findall("action") if a(x, "name")],
                                "categories": [a(x, "name") for x in f.findall("category") if a(x, "name")]})
            exp = a(e, "exported")
            exported = (exp == "true") if exp is not None else bool(filters) or tag == "provider"
            comp = {"kind": tag, "name": name, "exported": exported, "filters": filters, "permission": a(e, "permission"),
                    "authorities": a(e, "authorities"), "process": a(e, "process")}
            m["components"].append(comp)
            if any("android.intent.category.HOME" in f["categories"] for f in filters):
                m["home"] = True
    return m


# ------------------------------------------------------------------ fontes
def _source_files(src_dir: Path):
    for p in sorted(src_dir.rglob("*")):
        if p.suffix not in (".java", ".kt") or not p.is_file():
            continue
        rel = p.relative_to(src_dir).as_posix()
        if any(rel.startswith(s) or ("/" + s) in "/" + rel for s in SKIP_DIRS):
            continue
        yield p, rel


def collect_constants(files: list[tuple[str, str]]) -> dict[str, str]:
    """NOME ou Classe.NOME -> valor, só quando inequívoco dentro do pacote."""
    seen: dict[str, set] = defaultdict(set)
    for rel, text in files:
        cls = Path(rel).stem
        for n, v in CONST_RE.findall(text):
            seen[n].add(v)
            seen[cls + "." + n].add(v)
    return {k: next(iter(v)) for k, v in seen.items() if len(v) == 1}


def _resolve(expr: str, consts: dict[str, str]) -> str | None:
    expr = expr.strip()
    m = re.fullmatch(r'"([^"\\\n]*)"', expr)
    if m:
        return m.group(1)
    parts = [p for p in re.split(r"\.", expr) if p]
    if parts and all(re.fullmatch(r"\w+", p) for p in parts):
        for key in (".".join(parts[-2:]), parts[-1]):
            if key in consts:
                return consts[key]
    return None


def _stmt(text: str, idx: int) -> tuple[str, int]:
    start = max(text.rfind(";", 0, idx), text.rfind("{", 0, idx), text.rfind("}", 0, idx)) + 1
    end = text.find(";", idx)
    end = len(text) if end < 0 else end
    return text[start:end], start


def _first_arg(stmt: str, call: str) -> str:
    i = stmt.find(call + "(")
    if i < 0:
        return ""
    j = i + len(call) + 1
    depth, k = 0, j
    while k < len(stmt):
        c = stmt[k]
        if c in "([":
            depth += 1
        elif c in ")]":
            if depth == 0:
                break
            depth -= 1
        elif c == "," and depth == 0:
            break
        k += 1
    return stmt[j:k].strip()


def _actions_in(chunk: str, consts: dict[str, str]) -> list[str]:
    out = []
    for rx in (r"\bnew\s+Intent\(\s*([^,)]+)\s*[,)]", r"\bsetAction\(\s*([^)]+)\)", r"\bIntentFilter\(\s*([^,)]+)\s*[,)]",
               r"\baddAction\(\s*([^)]+)\)"):
        for m in re.finditer(rx, chunk):
            v = _resolve(m.group(1), consts)
            if v and "." in v and " " not in v:
                out.append(v)
    return out


def _explicit_in(chunk: str, consts: dict[str, str]) -> list[tuple[str, str | None]]:
    out = []
    for m in re.finditer(r'\bsetClassName\(\s*([^,)]+)\s*,\s*([^)]+)\)|\bnew\s+ComponentName\(\s*([^,)]+)\s*,\s*([^)]+)\)', chunk):
        p = _resolve(m.group(1) or m.group(3), consts)
        c = _resolve(m.group(2) or m.group(4), consts)
        if p:
            out.append((p, c))
    for m in re.finditer(r'\bsetPackage\(\s*([^)]+)\)', chunk):
        p = _resolve(m.group(1), consts)
        if p:
            out.append((p, None))
    return out


def scan_sources(pkg: str, src_dir: Path, base_rel: str) -> dict:
    """Extrai chamadas Binder/intent/broadcast/loadLibrary de um pacote."""
    files = []
    for p, rel in _source_files(src_dir):
        try:
            files.append((rel, p.read_text(encoding="utf-8", errors="replace")))
        except OSError:
            continue
    consts = collect_constants(files)
    r = {"calls": [], "libs": [], "sm": [], "aidl_impl": [], "aidl_use": [], "pkg_refs": [], "uninstall": [], "files": len(files)}
    for rel, text in files:
        ev = lambda idx: f"{base_rel}/{rel}:{_line_of(text, idx)}"
        file_actions = None
        for m in CALL_RE.finditer(text):
            call = m.group(1)
            stmt, off = _stmt(text, m.start())
            acts = _actions_in(stmt, consts)
            expl = _explicit_in(stmt, consts)
            grau = "confirmado"
            if not acts and not expl:
                arg = _first_arg(stmt, call) if call != "registerReceiver" else ""
                var = re.fullmatch(r"\w+", arg) and arg
                if call == "registerReceiver":
                    # IntentFilter var: addAction no arquivo (provável)
                    acts = _filter_actions_for_receiver(text, consts)
                    grau = "provável"
                elif var:
                    for vm in re.finditer(r"\b" + re.escape(var) + r"\b[^;]{0,80}?(?:=\s*new\s+Intent\(|\.setAction\()\s*([^,)]+)", text):
                        v = _resolve(vm.group(1), consts)
                        if v and "." in v:
                            acts.append(v)
                    for vm in re.finditer(r"\b" + re.escape(var) + r"\.(?:setClassName|setPackage|setComponent)\(", text):
                        st2, _ = _stmt(text, vm.start())
                        expl += _explicit_in(st2, consts)
                    grau = "provável"
                if not acts and not expl:
                    if file_actions is None:
                        file_actions = sorted(set(_actions_in(text, consts)))
                    acts = file_actions
                    grau = "provável"
            r["calls"].append({"call": call, "actions": sorted(set(acts)), "explicit": expl, "grau": grau,
                               "evidence": ev(m.start()), "fallback": grau == "provável" and not _actions_in(stmt, consts)})
        for m in LOADLIB_RE.finditer(text):
            r["libs"].append({"lib": m.group(1), "evidence": ev(m.start())})
        for m in LOAD_RE.finditer(text):
            r["libs"].append({"lib": Path(m.group(1)).name, "path": m.group(1), "evidence": ev(m.start())})
        for m in SM_GET_RE.finditer(text):
            r["sm"].append({"op": m.group(1), "name": m.group(2), "evidence": ev(m.start())})
        imports = {i.rsplit(".", 1)[1]: i for i in IMPORT_RE.findall(text)}
        for m in AIDL_EXT_RE.finditer(text):
            r["aidl_impl"].append({"iface": _fq(m.group(1), imports), "evidence": ev(m.start())})
        for m in STUB_RE.finditer(text):
            if m.group(2):
                r["aidl_use"].append({"iface": _fq(m.group(1), imports), "evidence": ev(m.start())})
        um = re.search(r"\bstatic\s+void\s+saveUnInstallConfig\s*\(", text)
        if um:
            end = re.search(r"\n    (?:public|private|protected)\s", text[um.end():])
            region = text[um.start(): um.end() + (end.start() if end else 20000)]
            r["uninstall"].append({"region": region, "line0": _line_of(text, um.start()), "rel": f"{base_rel}/{rel}"})
        for m in PKG_LIT_RE.finditer(text):
            r["pkg_refs"].append({"pkg": m.group(1), "evidence": ev(m.start())})
    return r


def _fq(name: str, imports: dict[str, str]) -> str:
    return name if "." in name else imports.get(name, name)


def _filter_actions_for_receiver(text: str, consts: dict[str, str]) -> list[str]:
    out = []
    for rx in (r"\bIntentFilter\(\s*([^,)]+)\s*[,)]", r"\baddAction\(\s*([^)]+)\)"):
        for m in re.finditer(rx, text):
            v = _resolve(m.group(1), consts)
            if v and "." in v and " " not in v:
                out.append(v)
    return sorted(set(out))


# ------------------------------------------------------------------ init.rc
def parse_init_rc(path: Path, base_rel: str) -> list[dict]:
    svcs, cur, trig, out = [], None, None, []
    for n, raw in enumerate(path.read_text(encoding="utf-8", errors="replace").splitlines(), 1):
        line = raw.split("#", 1)[0].strip()
        if not line:
            continue
        w = line.split()
        if w[0] == "service" and len(w) >= 3:
            cur = {"name": w[1], "path": w[2], "args": w[3:], "class": None, "oneshot": False, "disabled": False,
                   "user": None, "sockets": [], "file": base_rel, "line": n}
            svcs.append(cur)
            trig = None
        elif w[0] == "on":
            cur, trig = None, " ".join(w[1:])
        elif cur is not None:
            if w[0] == "class" and len(w) > 1:
                cur["class"] = w[1]
            elif w[0] in ("oneshot", "disabled"):
                cur[w[0]] = True
            elif w[0] == "user" and len(w) > 1:
                cur["user"] = w[1]
            elif w[0] == "socket" and len(w) > 1:
                cur["sockets"].append(w[1])
        elif trig is not None and w[0] in ("start", "stop") and len(w) > 1:
            out.append({"op": w[0], "svc": w[1], "trigger": trig, "evidence": f"{base_rel}:{n}"})
    return [{"svc": s, "starts": []} for s in svcs] + [{"start_cmd": o} for o in out]


# ------------------------------------------------------------------ grafo
class Graph:
    def __init__(self):
        self.nodes: dict[str, dict] = {}
        self.edges: list[dict] = []
        self._seen: set = set()
        self.lacunas: list[str] = []

    def node(self, nid: str, kind: str, **attrs):
        n = self.nodes.setdefault(nid, {"id": nid, "kind": kind})
        for k, v in attrs.items():
            if v is not None and v != [] and v != "":
                n.setdefault(k, v)
        return n

    def edge(self, src: str, dst: str, typ: str, grau: str, evidence: str, **extra):
        key = (src, dst, typ, evidence)
        if key in self._seen or src == dst:
            return
        self._seen.add(key)
        self.edges.append({"src": src, "dst": dst, "type": typ, "grau": grau, "evidence": evidence, **extra})


def pkg_of(nid: str) -> str | None:
    if nid.startswith("pkg:"):
        return nid[4:]
    if nid.startswith("cmp:"):
        return nid[4:].split("/", 1)[0]
    return None


def build_graph(app_trees: list[dict], init_rc_files: list[tuple[Path, str]] = (), lib_dirs: list[Path] = (),
                known_packages: set[str] = frozenset()) -> Graph:
    """app_trees: [{package, manifest(Path), sources(Path|None), rel(str), role?}]"""
    g = Graph()
    scans: dict[str, dict] = {}
    manifests: dict[str, dict] = {}
    for t in app_trees:
        mp = Path(t["manifest"])
        try:
            man = parse_manifest(mp, t.get("package"))
        except (ET.ParseError, OSError) as ex:
            g.lacunas.append(f"manifesto ilegível em {t['rel']}: {type(ex).__name__}")
            continue
        pkg = t.get("package") or man["package"]
        man["package"] = pkg
        manifests[pkg] = man
        g.node(f"pkg:{pkg}", "package", sharedUserId=man["sharedUserId"], persistent=man["persistent"], home=man["home"] or None,
               manifest=f"{t['rel']}/AndroidManifest.xml", role=t.get("role"))
        if t.get("sources") and Path(t["sources"]).is_dir():
            scans[pkg] = scan_sources(pkg, Path(t["sources"]), t["rel"] + "/sources" if "sources" in t["rel"] else t["rel"])
        else:
            g.lacunas.append(f"{pkg}: sem fontes descompiladas; só manifesto")
    known = set(manifests) | set(known_packages)
    for p in known - set(manifests):
        g.node(f"pkg:{p}", "package", manifest=None)

    # manifestos
    action_to_services: dict[str, list[str]] = defaultdict(list)
    action_receivers: dict[str, list[str]] = defaultdict(list)
    perm_decl: dict[str, str] = {}
    for pkg, man in manifests.items():
        pid = f"pkg:{pkg}"
        mev = f"{g.nodes[pid]['manifest']}"
        if man["sharedUserId"]:
            uid = f"uid:{man['sharedUserId']}"
            g.node(uid, "sharedUserId")
            g.edge(pid, uid, "shares-uid", "confirmado", mev)
        for p in man["permissions"]:
            perm_decl[p["name"]] = pkg
            g.node(f"perm:{p['name']}", "permission", protectionLevel=p["protectionLevel"])
            g.edge(pid, f"perm:{p['name']}", "declares-permission", "confirmado", mev)
        for c in man["components"]:
            cid = f"cmp:{pkg}/{c['name']}"
            g.node(cid, c["kind"], exported=c["exported"], permission=c["permission"], authorities=c["authorities"],
                   process=c["process"])
            g.edge(pid, cid, "declares", "confirmado", mev)
            for f in c["filters"]:
                for act in f["actions"]:
                    aid = f"act:{act}"
                    g.node(aid, "action")
                    g.edge(cid, aid, "handles-action", "confirmado", mev)
                    if c["kind"] == "service":
                        action_to_services[act].append(cid)
                    elif c["kind"] == "receiver":
                        action_receivers[act].append(cid)
    for pkg, man in manifests.items():
        for p in man["uses_permissions"]:
            if p in perm_decl:
                g.edge(f"pkg:{pkg}", f"perm:{p}", "uses-permission", "confirmado", g.nodes[f"pkg:{pkg}"]["manifest"])
    # permissões custom usadas mas declaradas fora da amostra: lacuna
    for pkg, man in manifests.items():
        for p in man["uses_permissions"]:
            if not p.startswith(("android.", "com.android.", "com.google.")) and p not in perm_decl:
                g.nodes.setdefault(f"perm:{p}", {"id": f"perm:{p}", "kind": "permission", "declared_in_sample": False})
                g.edge(f"pkg:{pkg}", f"perm:{p}", "uses-permission", "confirmado", g.nodes[f"pkg:{pkg}"]["manifest"])

    # fontes
    iface_impl: dict[str, list[tuple[str, str]]] = defaultdict(list)
    sm_add: dict[str, list[str]] = defaultdict(list)
    for pkg, sc in scans.items():
        pid = f"pkg:{pkg}"
        for c in sc["calls"]:
            call = c["call"]
            if call in ("bindService", "startService", "stopService"):
                typ = "binds" if call == "bindService" else "starts"
                for act in c["actions"]:
                    if act in action_to_services:
                        for sid in action_to_services[act]:
                            g.edge(pid, sid, typ, c["grau"], c["evidence"], via=act)
                    elif c["grau"] == "confirmado" and not act.startswith(PLATFORM_ACTION_PREFIXES):
                        g.node(f"act:{act}", "action")
                        g.edge(pid, f"act:{act}", typ + "-action", "confirmado", c["evidence"])
                for tp, tc in c["explicit"]:
                    tid = f"cmp:{tp}/{tc}" if tc and f"cmp:{tp}/{tc}" in g.nodes else f"pkg:{tp}"
                    if tid in g.nodes or f"pkg:{tp}" in g.nodes:
                        g.edge(pid, tid, typ, "confirmado", c["evidence"], via="componente explícito")
            elif call.startswith(("sendBroadcast", "sendOrdered", "sendSticky")):
                for act in c["actions"]:
                    if c["fallback"] and act not in action_receivers:
                        continue
                    if act.startswith("android.") and act not in action_receivers:
                        continue
                    g.node(f"act:{act}", "action")
                    g.edge(pid, f"act:{act}", "sends-broadcast", c["grau"], c["evidence"])
                for tp, _ in c["explicit"]:
                    if f"pkg:{tp}" in g.nodes:
                        g.edge(pid, f"pkg:{tp}", "sends-broadcast", "confirmado", c["evidence"], via="pacote explícito")
            elif call == "registerReceiver":
                for act in c["actions"]:
                    if act.startswith("android.") and act not in action_receivers and act not in action_to_services:
                        continue
                    g.node(f"act:{act}", "action")
                    g.edge(pid, f"act:{act}", "listens-action", c["grau"], c["evidence"])
            elif call.startswith("startActivity"):
                for tp, _ in c["explicit"]:
                    if f"pkg:{tp}" in g.nodes:
                        g.edge(pid, f"pkg:{tp}", "starts-activity", "confirmado", c["evidence"])
        for l in sc["libs"]:
            lid = "lib:lib" + l["lib"] + ".so" if not l["lib"].endswith(".so") else "lib:" + l["lib"]
            g.node(lid, "native-lib")
            g.edge(pid, lid, "loads-lib", "confirmado", l["evidence"])
        for s in sc["sm"]:
            sid = f"sm:{s['name']}"
            g.node(sid, "servicemanager")
            if s["op"] == "addService":
                sm_add[s["name"]].append(pkg)
                g.edge(pid, sid, "registers-service", "confirmado", s["evidence"])
            else:
                g.edge(pid, sid, "uses-service", "confirmado", s["evidence"])
        for a in sc["aidl_impl"]:
            if not a["iface"].startswith(("android.", "com.android.internal")):
                g.node(f"iface:{a['iface']}", "binder-interface")
                g.edge(pid, f"iface:{a['iface']}", "implements-iface", "confirmado", a["evidence"])
                iface_impl[a["iface"].rsplit(".", 1)[-1]].append((pkg, a["evidence"]))
        for a in sc["aidl_use"]:
            if not a["iface"].startswith(("android.", "com.android.internal")):
                g.node(f"iface:{a['iface']}", "binder-interface")
                g.edge(pid, f"iface:{a['iface']}", "uses-iface", "confirmado", a["evidence"])
        for r in sc["pkg_refs"]:
            if r["pkg"] in known and r["pkg"] != pkg:
                g.edge(pid, f"pkg:{r['pkg']}", "references-package", "confirmado", r["evidence"])

    for pkg, sc in scans.items():
        for u in sc["uninstall"]:
            for kp in sorted(known):
                if kp == pkg:
                    continue
                for m in re.finditer(r"(?:(?<![\w.])|(?<=\\n))" + re.escape(kp) + r"(?![\w.]*\w)", u["region"]):
                    g.edge(f"pkg:{pkg}", f"pkg:{kp}", "vendor-uninstall-list", "confirmado",
                           f"{u['rel']}:{u['line0'] + u['region'].count(chr(10), 0, m.start())}", via="saveUnInstallConfig -> /cache/Carkit_Uninstall.ini")
    # arestas derivadas entre pacotes por casamento de nomes (grau provável)
    sends: dict[str, list[dict]] = defaultdict(list)
    for e in g.edges:
        if e["type"] in ("sends-broadcast", "listens-action") and e["dst"].startswith("act:"):
            sends[e["dst"]].append(e)
    for aid, es in sends.items():
        act = aid[4:]
        for e in es:
            if e["type"] != "sends-broadcast":
                continue
            for rid in action_receivers.get(act, []):
                g.edge(e["src"], rid, "broadcast-to", "provável" if e["grau"] != "confirmado" else "confirmado",
                       e["evidence"], via=act)
            for l in es:
                if l["type"] == "listens-action":
                    g.edge(e["src"], l["src"], "broadcast-to", "provável", e["evidence"], via=act)
    for e in list(g.edges):
        if e["type"] == "uses-iface":
            for p2, ev in iface_impl.get(e["dst"][6:].rsplit(".", 1)[-1], []):
                g.edge(e["src"], f"pkg:{p2}", "binder-iface-dep", "provável", e["evidence"], via=e["dst"][6:])
        elif e["type"] == "uses-service":
            for p2 in sm_add.get(e["dst"][3:], []):
                g.edge(e["src"], f"pkg:{p2}", "servicemanager-dep", "provável", e["evidence"], via=e["dst"][3:])

    # libs nativas presentes na ROM
    present: dict[str, str] = {}
    for d in lib_dirs:
        d = Path(d)
        if d.is_dir():
            for f in d.rglob("lib*.so"):
                present.setdefault(f.name, f.parent.as_posix())
    for nid, n in g.nodes.items():
        if n["kind"] == "native-lib":
            n["present_in_rom"] = n["id"][4:] in present
    # init.rc
    svc_nodes = {}
    for path, rel in init_rc_files:
        for item in parse_init_rc(Path(path), rel):
            if "svc" in item:
                s = item["svc"]
                nid = f"init:{s['name']}"
                svc_nodes[s["name"]] = nid
                g.node(nid, "init-service", binary=s["path"], cls=s["class"], oneshot=s["oneshot"] or None,
                       disabled=s["disabled"] or None, user=s["user"], sockets=s["sockets"], file=rel)
        for item in parse_init_rc(Path(path), rel):
            if "start_cmd" in item:
                o = item["start_cmd"]
                if o["svc"] in svc_nodes:
                    g.nodes[svc_nodes[o["svc"]]].setdefault("triggers", []).append(f"{o['op']}@{o['trigger']} ({o['evidence']})")
    missing = sorted(n["id"][4:] for n in g.nodes.values() if n["kind"] == "native-lib" and not n.get("present_in_rom"))
    if missing and lib_dirs:
        g.lacunas.append("System.loadLibrary sem .so nos diretórios de lib informados (podem estar embutidas no APK ou ser código morto; não verificado): " + ", ".join(missing))
    # init services -> binário/lib que carrega nome de pacote? (não inferido; lacuna)
    if init_rc_files:
        g.lacunas.append("init.rc: serviços nativos não são ligados a pacotes APK (nenhuma evidência estática de link; sockets/binários só listados)")
    return g


# ------------------------------------------------------------------ consultas
def reverse_index(g: Graph, collapse_to_packages: bool = True) -> dict[str, list[dict]]:
    rev: dict[str, list[dict]] = defaultdict(list)
    for e in g.edges:
        if e["type"] in ("declares", "handles-action"):
            continue
        s, d = e["src"], e["dst"]
        if collapse_to_packages:
            d = ("pkg:" + pkg_of(d)) if pkg_of(d) else d
            s = ("pkg:" + pkg_of(s)) if pkg_of(s) else s
            if s == d:
                continue
        rev[d].append({"from": s, "type": e["type"], "grau": e["grau"], "evidence": e["evidence"], **({"via": e["via"]} if "via" in e else {})})
    return rev


WEAK_TYPES = ("references-package", "vendor-uninstall-list")


def package_dependents(g: Graph, weak: bool = True) -> dict[str, dict[str, set]]:
    """pkg -> {pkg_dependente: {tipos}} considerando só arestas entre pacotes (diretas ou via componente/ação/iface)."""
    out: dict[str, dict[str, set]] = defaultdict(lambda: defaultdict(set))
    for e in g.edges:
        s, d = pkg_of(e["src"]), pkg_of(e["dst"])
        if s and d and s != d and e["type"] not in ("declares",) and (weak or e["type"] not in WEAK_TYPES):
            out[d][s].add(e["type"])
    return out


# ------------------------------------------------------------------ classificação
CATS = ("essencial", "função protegida", "candidato a desativar", "desconhecido (preservar)")
PLATFORM = {"android", "com.android.systemui", "com.android.settings", "com.android.providers.settings", "com.android.providers.media",
            "com.android.providers.contacts", "com.android.providers.downloads", "com.android.providers.telephony",
            "com.android.externalstorage", "com.android.defcontainer", "com.android.packageinstaller", "com.android.shell",
            "com.android.keychain", "com.android.inputdevices", "com.android.location.fused", "com.android.storagemanager",
            "com.android.phone", "com.android.server.telecom", "com.google.android.webview", "com.android.bluetooth"}
# Função protegida por pacote (nomes; hipótese de função = provável salvo nota). Fonte: ROM71_DEPENDENCY_MAP.md + manifestos/fontes.
FUNCTIONS = {
    "com.nwd.backcar": "câmera de ré", "com.nwd.auxin.rear": "câmera de ré/entrada AUX traseira", "com.nwd.dvr.front": "câmera frontal/DVR",
    "com.nwd.radio.service": "rádio", "com.nwd.radio": "rádio (UI)", "com.nwd.can.setting": "CAN / configuração do veículo",
    "com.nwd.can.help": "CAN (ajuda)", "com.nwd.mycar": "configuração/estado do veículo", "com.nwd.kernel": "MCU / roteamento de fontes",
    "com.nwd.setting.service": "configuração do sistema / veículo", "com.nwd.audioset": "áudio", "com.nwd.bt.music": "Bluetooth (música)",
    "com.bt.bc03": "Bluetooth (BC03)", "com.nwd.android.phone": "Bluetooth (telefone)", "com.nwd.android.music.ui": "música/áudio",
    "com.nwd.android.video.ui": "vídeo", "com.nwd.auxin": "entrada AUX", "com.nwd.media.scanner": "mídia", "com.nwd.filemanager": "arquivos",
    "com.nwd.voice.analyze": "voz", "com.nwd.factory.setting": "configuração de fábrica/ré", "com.nwd.whole.machine": "teste de fábrica",
    "com.nwd.carad.service": "propaganda/loja (hipótese)", "com.nwd.carstore.service": "loja (hipótese)", "com.nwd.guidebookskin": "manual (hipótese)",
    "com.android.car.setting": "configuração do veículo", "com.android.launcher": "HOME de contingência NWD (NUNCA remover)",
    "com.android.setting.gps.monitor": "GPS (monitor)", "br.os308.shell": "HOME alternativo 308 OS",
    "com.google.android.projection.gearhead": "Android Auto", "com.google.android.gms": "Google Play services (base do Android Auto)",
}
OPTIONAL_USER_DECLARED = {"com.android.chrome": "usuário não usa; só desativação reversível", "com.google.android.youtube": "usuário não usa; só desativação reversível"}
# pacotes que o fabricante exclui via saveUnInstallConfig por FEATURE_SWITCH (evidência: FactorySettingManager.java) e que não estão na guarda
VENDOR_OPTIONAL = {"com.nwd.dvd": "fonte DVD (FEATURE bit 4)", "com.nwd.tv": "fonte TV (FEATURE_TV 8192)",
                   "com.nwd.preview360": "360 (excluído por FEATURE do fabricante)", "com.nwd.hdback.catchpic": "câmera HD de ré/captura (excluído por FEATURE do fabricante)",
                   "com.nwd.360perview": "360 (excluído por FEATURE do fabricante)"}
NEVER_REMOVE = {"com.android.launcher", "br.os308.shell"}


def classify(g: Graph, guard: set[str], extra_known: dict[str, str] | None = None) -> list[dict]:
    deps = package_dependents(g)
    fdeps = package_dependents(g, weak=False)
    vend = {e["dst"][4:] for e in g.edges if e["type"] == "vendor-uninstall-list"}
    rows = []
    pkgs = sorted(n["id"][4:] for n in g.nodes.values() if n["kind"] == "package")
    for p in pkgs:
        node = g.nodes[f"pkg:{p}"]
        inbound = sorted(deps.get(p, {}))
        finbound = sorted(fdeps.get(p, {}))
        in_types = sorted({t for d in deps.get(p, {}).values() for t in d})
        has_manifest = bool(node.get("manifest"))
        ev = []
        if inbound:
            ev.append(f"dependentes: {', '.join(inbound[:6])}{'…' if len(inbound) > 6 else ''} [{', '.join(in_types)}]")
        func = FUNCTIONS.get(p)
        if p in PLATFORM or p == "android":
            cat, risk, why = CATS[0], "alto", "plataforma Android 7.1 (papel AOSP, não verificado no código)"
        elif p in NEVER_REMOVE:
            cat, risk, why = CATS[0], "crítico", func or "HOME"
        elif p in guard or func:
            cat, risk, why = CATS[1], "alto" if inbound else "médio", f"guarda do toolkit; função: {func or 'não verificada'}"
        elif p in OPTIONAL_USER_DECLARED or (p in vend and p in VENDOR_OPTIONAL):
            base = OPTIONAL_USER_DECLARED.get(p) or VENDOR_OPTIONAL[p]
            if finbound:
                cat, risk, why = CATS[3], "médio", "candidato, MAS há dependentes funcionais no grafo: preservar até análise"
            else:
                cat, risk = CATS[2], "baixo" if p in OPTIONAL_USER_DECLARED else "médio"
                why = base + ("; o próprio firmware NWD o exclui via saveUnInstallConfig conforme FEATURE_SWITCH" if p in vend else "") \
                    + "; só referências fracas (constantes/lista de desinstalação), sem bind/broadcast/iface/explicit"
        else:
            cat, risk, why = CATS[3], "não avaliado", "sem manifesto/fontes analisados no grafo" if not has_manifest else "sem classificação"
            if finbound:
                cat, risk, why = CATS[1], "médio", "dependentes funcionais no grafo"
            elif inbound:
                cat, risk, why = CATS[3], "não avaliado", "só referências fracas (nome em constante) e sem manifesto/fontes: preservar"
        if p in guard and p not in NEVER_REMOVE and cat == CATS[3]:
            cat = CATS[1]
        grau = "confirmado" if (p in guard or p in PLATFORM or p in NEVER_REMOVE) else ("provável" if inbound else "não verificado")
        if cat == CATS[2]:
            grau = "provável"
        if p in vend and p in guard:
            ev.append("fabricante pode excluir por FEATURE_SWITCH (valor nesta central: não verificado)")
        rows.append({"package": p, "categoria": cat, "risco": risk, "evidencia": "; ".join([why] + ev), "grau": grau,
                     "funcao": func, "manifest": has_manifest, "dependentes": inbound})
    return rows


# ------------------------------------------------------------------ saída
def summary(g: Graph) -> dict:
    kinds: dict[str, int] = defaultdict(int)
    for n in g.nodes.values():
        kinds[n["kind"]] += 1
    etypes: dict[str, int] = defaultdict(int)
    for e in g.edges:
        etypes[e["type"]] += 1
    return {"nodes": len(g.nodes), "edges": len(g.edges), "nodes_por_tipo": dict(sorted(kinds.items())),
            "edges_por_tipo": dict(sorted(etypes.items()))}


def to_json(g: Graph, rows: list[dict]) -> dict:
    rev = reverse_index(g, True)
    return {"summary": summary(g), "nodes": list(g.nodes.values()), "edges": g.edges, "reverse": rev, "classification": rows,
            "lacunas": g.lacunas}


def _esc(s: str) -> str:
    return str(s).replace("|", "\\|").replace("\n", " ")


def to_markdown(g: Graph, rows: list[dict], title: str = "Grafo de dependências NWD (B2)", max_rev: int = 12) -> str:
    sm = summary(g)
    L = [f"# {title}", "",
         "Gerado por `python -m toolkit nwd-deps` (análise estática, somente leitura; nada executado na central). Sanitizado: só nomes de pacote/componente/ação e caminhos relativos `arquivo:linha`.",
         "Graus: **confirmado** = literal/constante na mesma instrução ou declaração direta (manifesto/init.rc); **provável** = inferido por arquivo/nome; **não verificado** nunca vira aresta.", "",
         f"## Contagens", f"- Nós: **{sm['nodes']}**; arestas: **{sm['edges']}**.",
         "- Nós por tipo: " + ", ".join(f"{k}={v}" for k, v in sm["nodes_por_tipo"].items()),
         "- Arestas por tipo: " + ", ".join(f"{k}={v}" for k, v in sm["edges_por_tipo"].items()), "",
         "## Classificação por pacote",
         "Regra: desconhecido ⇒ preservar. Candidato a desativar exige declaração do usuário e zero dependentes no grafo (e continua só *desativação reversível*; qualquer remoção em imagem exige ADR).", "",
         "| Pacote | Categoria | Grau | Risco | Evidência |", "|---|---|---|---|---|"]
    for r in rows:
        L.append(f"| `{r['package']}` | {r['categoria']} | {r['grau']} | {r['risco']} | {_esc(r['evidencia'])} |")
    cands = [r for r in rows if r["categoria"] == CATS[2]]
    L += ["", "## Candidatos a desativar (resumo)",
          "Só **desativação reversível** na central, nunca remoção de imagem sem ADR; todos exigem teste na central (não feito: fase offline).", "",
          "| Pacote | Grau | Evidência principal |", "|---|---|---|"]
    for r in cands:
        L.append(f"| `{r['package']}` | {r['grau']} | {_esc(r['evidencia'].split('; dependentes')[0])} |")
    if not cands:
        L.append("| — | — | nenhum |")
    L += ["", "## Funções protegidas por área"]
    byf = defaultdict(list)
    for r in rows:
        if r.get("funcao"):
            byf[r["funcao"]].append(r["package"])
    for f, ps in sorted(byf.items()):
        L.append(f"- {f}: " + ", ".join(f"`{p}`" for p in sorted(ps)))
    L += ["", "## Quem depende de X (arestas inversas, colapsadas ao pacote)"]
    rev = reverse_index(g, True)
    deps = package_dependents(g)
    for r in rows:
        key = f"pkg:{r['package']}"
        items = rev.get(key, [])
        if not items:
            continue
        L.append(f"### `{r['package']}`" + (f" — {r['funcao']}" if r.get("funcao") else ""))
        grp: dict = {}
        for it in items:
            k = (it["from"], it["type"], it["grau"], it.get("via"))
            if k not in grp:
                grp[k] = [0, it["evidence"]]
            grp[k][0] += 1
        order = sorted(grp.items(), key=lambda kv: (kv[0][1] in WEAK_TYPES, kv[0][0]))
        for (frm, typ, grau, via), (n, ev) in order[:max_rev]:
            L.append(f"- `{frm[4:] if frm.startswith('pkg:') else frm}` — {typ} ({grau}){' via `' + via + '`' if via else ''}{' x' + str(n) if n > 1 else ''} — ex.: `{ev}`")
        if len(order) > max_rev:
            L.append(f"- … +{len(order) - max_rev} relações (ver JSON)")
    L += ["", "## Serviços exportados (manifestos analisados)", "| Componente | Tipo | Ações |", "|---|---|---|"]
    acts = defaultdict(list)
    for e in g.edges:
        if e["type"] == "handles-action":
            acts[e["src"]].append(e["dst"][4:])
    for n in g.nodes.values():
        if n["kind"] in ("service", "receiver", "provider") and n.get("exported"):
            L.append(f"| `{n['id'][4:]}` | {n['kind']} | {_esc(', '.join(sorted(acts.get(n['id'], []))[:4]) or '—')} |")
    L += ["", "## sharedUserId"]
    byuid = defaultdict(list)
    for e in g.edges:
        if e["type"] == "shares-uid":
            byuid[e["dst"][4:]].append(e["src"][4:])
    for u, ps in sorted(byuid.items()):
        L.append(f"- `{u}`: {len(ps)} pacotes — " + ", ".join(f"`{p}`" for p in sorted(ps)))
    L += ["", "## Bibliotecas nativas (System.loadLibrary)", "| Lib | Presente na ROM | Carregada por |", "|---|---|---|"]
    loads = defaultdict(list)
    for e in g.edges:
        if e["type"] == "loads-lib":
            loads[e["dst"]].append(e["src"][4:])
    for n in g.nodes.values():
        if n["kind"] == "native-lib":
            L.append(f"| `{n['id'][4:]}` | {n.get('present_in_rom')} | {', '.join(f'`{p}`' for p in sorted(set(loads[n['id']])))} |")
    L += ["", "## Serviços init.rc (service/class/oneshot)", "| Serviço | Binário | class | flags | Origem |", "|---|---|---|---|---|"]
    for n in g.nodes.values():
        if n["kind"] == "init-service":
            fl = ",".join(k for k in ("oneshot", "disabled") if n.get(k))
            L.append(f"| `{n['id'][5:]}` | `{_esc(n.get('binary'))}` | {n.get('cls') or '—'} | {fl or '—'} | `{n.get('file')}` |")
    L += ["", "## Lacunas"] + [f"- {x}" for x in sorted(set(g.lacunas))]
    return "\n".join(L) + "\n"


# ------------------------------------------------------------------ descoberta
def discover_jadx_root(root: Path) -> list[dict]:
    trees = []
    for d in sorted(Path(root).iterdir()):
        mf = d / "resources" / "AndroidManifest.xml"
        if mf.is_file():
            trees.append({"package": d.name, "manifest": mf, "sources": d / "sources", "rel": f"{Path(root).name}/{d.name}"})
    return trees


def run(jadx_roots: list[str], trees: list[str], init_dirs: list[str], lib_dirs: list[str], extra_known: list[str],
        guard: set[str] | None = None) -> tuple[Graph, list[dict]]:
    ts = []
    for r in jadx_roots:
        ts += discover_jadx_root(Path(r))
    for t in trees:
        p = Path(t)
        mf = p / "AndroidManifest.xml"
        src = p / "java"
        try:
            man = parse_manifest(mf)
        except (OSError, ET.ParseError):
            continue
        ts.append({"package": man["package"] or "br.os308.shell", "manifest": mf, "sources": src if src.is_dir() else p,
                   "rel": p.as_posix().split("308OS/")[-1], "role": "shell"})
    rcs = []
    for d in init_dirs:
        for f in sorted(Path(d).glob("*.rc")):
            rcs.append((f, f.as_posix().split("S212101/")[-1] if "S212101/" in f.as_posix() else f.name))
    if guard is None:
        from .fwlib.required import REQUIRED_PACKAGES
        guard = set(REQUIRED_PACKAGES)
    g = build_graph(ts, rcs, [Path(x) for x in lib_dirs], set(extra_known) | set(guard) | set(PLATFORM) | set(OPTIONAL_USER_DECLARED) | set(FUNCTIONS))
    g.lacunas += [
        "Só os 28 APKs NWD (jadx) + o Shell têm manifesto/fontes no grafo; os demais pacotes da ROM (GMS, Play, Chrome, YouTube, dvd, tv, preview360, provision…) entram só como nós por nome (sem manifesto: AXML binário não é lido por esta ferramenta).",
        "Referências por nome em strings de classes NWD compartilhadas (SourceConstant, FactorySettingManager) copiadas em cada APK são evidência FRACA (aresta references-package), não dependência funcional.",
        "Valor de FEATURE_SWITCH desta central (decide o que saveUnInstallConfig exclui) não foi coletado: a exclusão pelo fabricante é provável, não confirmada para esta unidade.",
        "Android Auto (gearhead) não está na ROM nem nos manifestos analisados; a dependência de GMS é inferida do nome, não verificada.",
        "Ligação MCU/CAN: apenas bibliotecas/serviços nomeados (ex.: libserial_port_nwd.so); protocolo e formato dos quadros NÃO foram reconstruídos aqui.",
        "Binder: só interfaces AIDL (X.Stub) e ServiceManager por nome literal; transações e códigos não foram analisados.",
        "Nenhuma execução na central: comportamento em runtime (bind real, ordem de boot) não verificado.",
    ]
    return g, classify(g, guard)
