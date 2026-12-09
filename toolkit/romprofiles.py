"""Perfis de otimização da ROM 7.1 baseados em evidências (Marco D parcial, Frente B) — OFFLINE, SOMENTE PLANEJAMENTO.

Cruza (1) a lista de pacotes que o fabricante NÃO instala (Carkit_Uninstall.ini), (2) o grafo de dependências
estático (toolkit/nwddeps.py), (3) o índice de APKs da ROM e (4) a guarda do toolkit, e gera 3 perfis:

  minimo        só a integração do Shell (add_app + set_prop); nada da NWD é tocado.
  conservador   minimo + itens de baixo risco com evidência e reversão + item de privacidade (hosts, opcional).
  experimental  conservador + itens que dependem de validação na central (nunca aplicados sem decisão do arquiteto).

REGRA DURA (testada): um pacote que é dependência (direta OU indireta) de um serviço essencial (CAN/canprovider, MCU,
BT GOC, rádio, câmera de ré, com.nwd.update, launcher de contingência, SystemUI, plataforma, guarda do toolkit)
NUNCA entra em 'conservador'. A lista do fabricante NÃO é autorização automática: ela só gera candidatos.

Este módulo não constrói imagem, não toca em dispositivo e não executa nada na central. As receitas geradas
(rom/308os-7.1-0.4-*.json) seguem o formato de toolkit/rombuilder.py; rom/inject.sh (o único construtor real) recusa
qualquer operação além de add_app/set_prop, então apenas o perfil 'minimo' é construível hoje.
"""
from __future__ import annotations

import hashlib
import json
from collections import defaultdict
from pathlib import Path

from . import nwddeps
from .fwlib.required import REQUIRED_PACKAGES

ROOT = Path(__file__).resolve().parent.parent
SCHEMA = "308os.rom-profiles/1"
PROFILES = ("minimo", "conservador", "experimental")
RECIPE_FMT = "rom/308os-7.1-0.4-{}.json"
BASE_RECIPE = "rom/308os-7.1-0.3.json"

# insumos (relativos à raiz do projeto; ficam fora do Git: diagnostics/, firmware/, backups/)
D_CARKIT = "diagnostics/session_20261127_175531/vendor_files/nwdappconfig/app/Carkit_Uninstall.ini"
D_CARKIT_CACHE_GLOB = "diagnostics/session_2026120*"   # procurada por nome: cópia de /cache/Carkit_Uninstall.ini
D_FACTORY_RULE = "diagnostics/session_20261127_175531/vendor_files/nwdappconfig/app/FactoryRuleConfig.xml"
D_JADX = "diagnostics/nwd_re/session_20261127_121524_full/jadx"
D_ROM = "firmware/extracted/S212101"
D_GRAPH_MD = "docs/firmware/NWD_DEPENDENCY_GRAPH.md"
D_PS = "diagnostics/session_20261129_122525/nwd/ps.txt"
HOSTS_OVERLAY = "rom/overlay/hosts_308os-0.4"
PRIVAPP_XML = "rom/overlay/privapp-permissions-br.os308.shell.xml"
HOSTS_BLOCK = ("www.nwdcloud.com", "www.nowada.com")

# Tipos de aresta: dependência dura (binder/bind/start/lib/uid) × suave (broadcast/ação/referência fora do catálogo)
HARD_TYPES = frozenset({"binds", "binds-action", "starts", "starts-action", "starts-activity", "uses-service", "uses-iface",
                        "binder-iface-dep", "implements-iface", "loads-lib", "shares-uid"})
WEAK_TYPES = frozenset(nwddeps.WEAK_TYPES)          # references-package, vendor-uninstall-list
# Referência por nome em código de catálogo do fabricante copiado em cada APK NWD: NÃO é dependência funcional
CATALOG_FILES = frozenset({"FactorySettingManager.java", "SourceConstant.java"})
IGNORED_TYPES = frozenset({"declares", "declares-permission", "handles-action"})

# Serviços/áreas essenciais pedidos pelo arquiteto (rótulo humano por pacote). Soma-se a plataforma, guarda e grafo.
ESSENTIAL_AREAS = {
    "com.nwd.can.setting": "CAN / canprovider (CanService)", "com.nwd.can.help": "CAN (ajuda)", "com.nwd.mycar": "veículo (mycar)",
    "com.nwd.kernel": "MCU / roteamento de fontes", "com.nwd.setting.service": "MCU/configuração do sistema",
    "com.bt.bc03": "Bluetooth GOC (BC03)", "com.nwd.bt.music": "Bluetooth (música)", "com.nwd.android.phone": "Bluetooth (telefone)",
    "com.nwd.radio.service": "rádio", "com.nwd.radio": "rádio (UI)", "com.nwd.backcar": "câmera de ré",
    "com.nwd.auxin.rear": "câmera de ré/AUX traseira", "com.nwd.dvr.front": "câmera frontal",
    "com.nwd.update": "atualização NWD (com.nwd.update)", "com.android.launcher": "launcher de contingência (HOME NWD)",
    "com.android.webview": "WebView do sistema (config_webview_packages.xml)", "com.android.systemui": "SystemUI", "br.os308.shell": "Shell 308 OS", "android": "framework",
    "com.nwd.audioset": "áudio", "com.nwd.factory.setting": "configuração de fábrica / saveUnInstallConfig",
}
# Necessário ao 308 OS por decisão do usuário (Play, Android Auto, teclado): nunca entra em perfil
NEEDED_308 = {
    "com.google.android.gms": "Play services / base do Android Auto", "com.google.android.gsf": "Google Services Framework",
    "com.google.android.gsf.login": "login Google", "com.android.vending": "Play Store",
    "com.google.android.inputmethod.latin": "teclado", "com.google.android.tts": "TTS (Android Auto)",
}
# Declarado pelo usuário como não usado (ROM71_DEPENDENCY_MAP.md:20; spec 2026-12-02): só desativação reversível
USER_DECLARED_UNUSED = dict(nwddeps.OPTIONAL_USER_DECLARED)
# Evidência extra fixa (caminhos fora do Git; linhas conferidas em 2026-12-06)
EXTRA_EVIDENCE = {
    "com.android.chrome": [
        {"fonte": D_PS, "linha": 167, "grau": "confirmado", "nota": "processo ativo, RSS 83392 kB (+ sandboxed_process1 linha 121: 44520 kB) em 2026-11-29"},
        {"fonte": "docs/firmware/ROM71_DEPENDENCY_MAP.md", "linha": 20, "grau": "confirmado", "nota": "usuário declara não usar"}],
    "com.google.android.youtube": [
        {"fonte": D_PS, "linha": 135, "grau": "confirmado", "nota": "processo ativo, RSS 120008 kB em 2026-11-29"},
        {"fonte": "docs/firmware/ROM71_DEPENDENCY_MAP.md", "linha": 38, "grau": "confirmado",
         "nota": "único elo: can.setting pergunta se o YouTube está no topo (DeviceManager.java:151/274/523); efeito não verificado"}],
}
NOT_RUNNING = frozenset({"com.nwd.dvd", "com.nwd.tv", "com.nwd.preview360", "com.nwd.hdback.catchpic"})
FOLDER_NAMES ={"com.nwd.360perview": "pasta system/app/com.nwd.360perview; o pacote real é com.nwd.preview360 (apkinspect)"}
NO_PROCESS_NOTE ={"fonte": D_PS, "linha": 0, "grau": "confirmado",
                   "nota": "nenhum processo deste pacote na captura de 175 linhas de 2026-11-29: remover não libera RAM medida"}
# Assinante medido com `apksigner verify --print-certs` (build-tools 36.0.0, 2026-12-06), somente leitura. APK não listado = herdado da 0.3.
# vc23 (482694…) e vc33 (1ab4e749…, HOME aprovado em campo 2026-12-08) medidos em 2026-12-09 (auditoria ROM). Chave = Android Debug.
MEASURED_SIGNERS = {"23aa1e2542c16304ff74d0e20ce84165ee1d33716bd8bb7f46215854cd755cae":
                    "7b38b249a5eca4351a00e3dd94ab6513a80bc0beae6cd6fec02b1d71239eb681",
                    "482694394cbfaecd17b89e1d1c7f34a25b7d642a62447365484ceaad9316b766":
                    "7b38b249a5eca4351a00e3dd94ab6513a80bc0beae6cd6fec02b1d71239eb681",
                    "1ab4e749d71c44c0414a81fa86ed1b900198bb8ba1979b9a1e4c715ea03e7fe6":
                    "7b38b249a5eca4351a00e3dd94ab6513a80bc0beae6cd6fec02b1d71239eb681"}
SHELL_APK_DEFAULT = "backups/apk/33_launcher_1ab4e749d71c.apk"   # 0.8.3-alpha vc33, flavor launcher (HOME), PASSOU_CAMPO 2026-12-08
WEBVIEW_XML = "res/xml/config_webview_packages.xml"
PRIVACY_ITEMS = [
    {"id": "privacy:nwdcloud", "host": "www.nwdcloud.com", "pacote": "com.nwd.can.setting",
     "descricao": "ALog do can.setting: LogInitProvider -> NetWorkHelper.startUpload (+60 s do início do processo) -> UploadTask; envia log com "
                  "DeviceId = CID do eMMC (ro.boot.emmc.cid.value) por HTTP sem TLS, no mínimo 1x/24 h",
     "evidencia": [{"fonte": "docs/research/NWD_CANSETTING_RE_2.md", "linha": 94, "grau": "confirmado (código) / provável (execução)",
                    "nota": "A/network/UploadTask.java:56,273; A/LogInitProvider.java:43; A/utils/DevicesUtils.java:21-24"}]},
    {"id": "privacy:nowada", "host": "www.nowada.com:8100", "pacote": "com.nwd.can.help",
     "descricao": "can.help consulta o servidor (requestReportError) com rede+ACC e ExecFunction trata comandos recebidos: envio de log, "
                  "INSTALAÇÃO DE APK e reinício; receiver ACTION_OPEN_CLOSE_FEEDBACK exportado sem permissão. Fluxo servidor->comando não lido por completo",
     "evidencia": [{"fonte": "docs/research/NWD_CANSETTING_RE_2.md", "linha": 101, "grau": "confirmado (código) / provável (só age com feedback aberto)",
                    "nota": "H/can/help/constant/NetConst.java:19; H/can/help/protocal/ExecFunction.java"}]},
]


# ------------------------------------------------------------------ utilitários
def sha256_file(path: Path | str) -> str | None:
    p = Path(path)
    if not p.is_file():
        return None
    h = hashlib.sha256()
    with p.open("rb") as f:
        for b in iter(lambda: f.read(1 << 20), b""):
            h.update(b)
    return h.hexdigest()


def sha256_text(t: str) -> str:
    return hashlib.sha256(t.encode("utf-8")).hexdigest()


def parse_carkit_list(path: Path | str) -> list[dict]:
    """[{package, line}] na ordem do arquivo. O .ini do fabricante está em GBK/ASCII; comentários começam com '#'."""
    p = Path(path)
    if not p.is_file():
        return []
    out = []
    for i, raw in enumerate(p.read_bytes().decode("gbk", errors="replace").splitlines(), 1):
        s = raw.strip().lstrip("﻿")
        if s and not s.startswith("#"):
            out.append({"package": s, "line": i})
    return out


def find_cache_copies(root: Path | str) -> list[str]:
    """Cópias coletadas de /cache/Carkit_Uninstall.ini (nome idêntico) fora da cópia de /nwdappconfig."""
    r = Path(root)
    return sorted(p.relative_to(r).as_posix() for p in (r / "diagnostics").glob("session_2026*/**/Carkit_Uninstall.ini"))


def read_webview_providers(root: Path | str) -> list[dict]:
    """Provedores de WebView declarados em framework-res.apk (res/xml/config_webview_packages.xml) + overlays de vendor. Dependência dura
    da plataforma que o grafo NÃO vê (não lê o framework-res). [] se o arquivo não existir."""
    import zipfile
    from . import apkinspect
    fr = Path(root) / D_ROM / "system/framework/framework-res.apk"
    if not fr.is_file():
        return []
    try:
        ev = apkinspect.parse_axml(zipfile.ZipFile(fr).read(WEBVIEW_XML))
    except (KeyError, OSError, zipfile.BadZipFile, ValueError):
        return []
    return [{"package": e["attrs"].get("packageName"), "fallback": e["attrs"].get("isFallback"),
             "fonte": f"{D_ROM}/system/framework/framework-res.apk!{WEBVIEW_XML}"}
            for e in ev if e.get("event") == "start" and e.get("tag") == "webviewprovider" and e["attrs"].get("packageName")]


def hosts_overlay_text(base_text: str) -> str:
    """hosts original + bloqueio dos 2 hosts (determinístico; fim de linha LF)."""
    base = base_text.replace("\r\n", "\n").rstrip("\n")
    lines = [base, "", "# 308 OS 0.4 (conservador, OPCIONAL): privacidade — ver docs/firmware/ROM71_CANDIDATE_0.4_PLAN.md"]
    lines += [f"0.0.0.0         {h}" for h in HOSTS_BLOCK]
    return "\n".join(lines) + "\n"


# ------------------------------------------------------------------ dependências (diretas e indiretas)
def _classify_edge(e: dict) -> str:
    """'hard' | 'soft' | 'catalog' | 'ignore'."""
    t = e["type"]
    if t in IGNORED_TYPES:
        return "ignore"
    if t in HARD_TYPES:
        return "hard"
    if t in WEAK_TYPES:
        f = str(e.get("evidence", "")).split(":")[0].replace("\\", "/").rsplit("/", 1)[-1]
        return "catalog" if (t == "vendor-uninstall-list" or f in CATALOG_FILES) else "soft"
    return "soft"


def package_edges(g: nwddeps.Graph) -> list[dict]:
    """Arestas entre pacotes distintos: {src,dst,type,grau,evidence,cls}. src depende de dst."""
    out = []
    for e in g.edges:
        s, d = nwddeps.pkg_of(e["src"]), nwddeps.pkg_of(e["dst"])
        if s and d and s != d:
            c = _classify_edge(e)
            if c != "ignore":
                out.append({"src": s, "dst": d, "type": e["type"], "grau": e["grau"], "evidence": e["evidence"], "cls": c})
    return out


def uid_groups(g: nwddeps.Graph) -> dict[str, set]:
    grp: dict[str, set] = defaultdict(set)
    for e in g.edges:
        if e["type"] == "shares-uid":
            grp[e["dst"][4:] if e["dst"].startswith("uid:") else e["dst"]].add(nwddeps.pkg_of(e["src"]))
    return grp


_LEVELS = {"hard": ("hard",), "soft": ("hard", "soft"), "catalog": ("hard", "soft", "catalog")}


def dependents_of(pkg: str, edges: list[dict], level: str = "catalog") -> tuple[set, set]:
    """(diretos, indiretos): pacotes que dependem de `pkg` (fecho transitivo reverso) usando arestas do nível dado."""
    allowed = _LEVELS[level]
    rev: dict[str, set] = defaultdict(set)
    for e in edges:
        if e["cls"] in allowed:
            rev[e["dst"]].add(e["src"])
    direct = set(rev.get(pkg, ()))
    seen, stack = set(direct), list(direct)
    while stack:
        x = stack.pop()
        for y in rev.get(x, ()):
            if y not in seen and y != pkg:
                seen.add(y)
                stack.append(y)
    return direct, seen - direct


def essential_set(rows: list[dict], extra: dict | None = None) -> dict[str, str]:
    """pacote -> motivo. Soma ESSENCIAIS pedidos + plataforma + guarda do toolkit/rombuilder + categorias essenciais do grafo."""
    from .rombuilder import PROTECTED
    ess: dict[str, str] = {}
    for p in nwddeps.PLATFORM:
        ess[p] = "plataforma Android 7.1"
    for p in nwddeps.NEVER_REMOVE:
        ess[p] = "HOME (nunca remover)"
    for p in set(REQUIRED_PACKAGES) | set(PROTECTED):
        ess[p] = "guarda do toolkit (REQUIRED_PACKAGES/PROTECTED)"
    for r in rows:
        if r["categoria"] in (nwddeps.CATS[0], nwddeps.CATS[1]):
            ess.setdefault(r["package"], f"grafo: {r['categoria']}" + (f" ({r['funcao']})" if r.get("funcao") else ""))
    ess.update(ESSENTIAL_AREAS)
    if extra:
        ess.update(extra)
    return ess


# ------------------------------------------------------------------ classificação de itens
def _vendor_evidence(pkg: str, vlines: list[dict], g_edges: list[dict], ini_rel: str) -> list[dict]:
    ev = [{"fonte": ini_rel, "linha": v["line"], "grau": "confirmado",
           "nota": "lista padrão do fabricante (pacotes que NÃO são instalados no boot); não é autorização"} for v in vlines]
    seen = []
    for e in g_edges:
        if e["dst"] == pkg and e["type"] == "vendor-uninstall-list" and e["evidence"] not in seen:
            seen.append(e["evidence"])
    for s in seen[:2]:
        f, _, ln = s.rpartition(":")
        ev.append({"fonte": f, "linha": int(ln) if ln.isdigit() else 0, "grau": "confirmado",
                   "nota": "saveUnInstallConfig grava /cache/Carkit_Uninstall.ini conforme FEATURE_SWITCH (valor desta central não coletado)"})
    return ev


def _dep_view(pkg: str, edges: list[dict], ess: dict) -> dict:
    d_all, i_all = dependents_of(pkg, edges, "catalog")
    hard_d, hard_i = dependents_of(pkg, edges, "hard")
    soft_d, soft_i = dependents_of(pkg, edges, "soft")
    by: dict[str, set] = defaultdict(set)
    for e in edges:
        if e["dst"] == pkg:
            by[e["src"]].add(f"{e['type']}[{e['cls']}]")
    return {
        "diretos": [{"pacote": p, "relacoes": sorted(by[p]), "essencial": p in ess} for p in sorted(d_all)],
        "indiretos": [{"pacote": p, "essencial": p in ess} for p in sorted(i_all)],
        "essenciais_duros": sorted((hard_d | hard_i) & set(ess)),
        "essenciais_suaves": sorted(((soft_d | soft_i) & set(ess)) - ((hard_d | hard_i) & set(ess))),
        "essenciais_catalogo": sorted(((d_all | i_all) & set(ess)) - ((soft_d | soft_i) & set(ess))),
    }


def classify_item(pkg: str, ctx: dict) -> dict:
    """Decide o perfil de UM pacote (conservador | experimental | excluido). Pura: tudo vem de ctx."""
    ess, needed = ctx["essential"], ctx["needed"]
    row = ctx["rows"].get(pkg, {})
    info = ctx["rom_index"].get(pkg) or {}
    dv = _dep_view(pkg, ctx["edges"], ess)
    ev = _vendor_evidence(pkg, ctx["vendor"].get(pkg, []), ctx["g_edges"], ctx["ini_rel"]) + list(EXTRA_EVIDENCE.get(pkg, []))         + list(ctx.get("extra_ev", {}).get(pkg, []))
    if pkg in NOT_RUNNING:
        ev.append(dict(NO_PROCESS_NOTE))
    declared = pkg in ctx["user_declared"]
    uid =info.get("sharedUserId")
    uid_members = ctx["uid_groups"].get(uid, set()) if uid else set()
    uid_block = bool(uid) and (uid.startswith("android.uid.") or bool(uid_members & set(ess) - {pkg}))
    risco = row.get("risco") or "não avaliado"
    item = {"package": pkg, "perfil": None, "motivo": "", "risco": risco, "grau": row.get("grau") or "não verificado",
            "evidencia": ev, "dependentes": dv, "na_lista_fabricante": pkg in ctx["vendor"], "declarado_pelo_usuario": declared,
            "na_rom": bool(info), "apk_path": info.get("path"), "apk_sha256": info.get("sha256"), "versionCode": info.get("versionCode"),
            "sharedUserId": uid, "reversao": "", "pre_condicoes": []}
    if pkg in ess:
        item.update(perfil="excluido", motivo=f"essencial: {ess[pkg]} (a lista do fabricante não autoriza)", risco="crítico")
        return item
    if pkg in needed:
        item.update(perfil="excluido", motivo=f"necessário ao 308 OS por decisão do usuário: {needed[pkg]}", risco="alto")
        return item
    if pkg in FOLDER_NAMES:
        item.update(perfil="excluido", motivo=f"nome de pasta, não é pacote ({FOLDER_NAMES[pkg]})", risco="n/a")
        return item
    if not info:
        item.update(perfil="excluido", motivo="ausente de /system/app e /system/priv-app do S212101 (nada a fazer na ROM)", risco="n/a")
        return item
    item["reversao"] = ("imagem: remove_app mode=disable preserva o APK na imagem; volta regravando a imagem anterior (R2, não comprovado) — "
                        "antes: teste em tempo de execução com `pm disable-user`/`pm enable` na central (Tipo B, só com autorização)")
    if dv["essenciais_duros"] or uid_block:
        why = []
        if dv["essenciais_duros"]:
            why.append("dependência DURA (bind/start/iface/lib/uid) de essencial(is): " + ", ".join(dv["essenciais_duros"]))
        if uid_block:
            why.append(f"sharedUserId {uid} compartilhado com plataforma/essencial")
        item.update(perfil="excluido", motivo="; ".join(why), risco="alto")
        return item
    if dv["essenciais_suaves"]:
        item.update(perfil="experimental", risco=risco if risco != "baixo" else "médio",
                    motivo="referência/broadcast NÃO-catálogo de essencial(is): " + ", ".join(dv["essenciais_suaves"]) + "; exige análise e teste na central")
        item["pre_condicoes"] = ["teste em tempo de execução (pm disable-user) com CAN/rádio/BT/ré/MCU conferidos", "decisão do arquiteto"]
        return item
    strict = ctx.get("strict_weak") and dv["essenciais_catalogo"]
    if declared and risco == "baixo" and not strict:
        item.update(perfil="conservador",
                    motivo="declarado como não usado pelo usuário + risco baixo no grafo; só referências de catálogo do fabricante "
                           "(FactorySettingManager/SourceConstant), sem bind/broadcast/iface/uid")
        item["pre_condicoes"] = ["`pm path` na central: se houver cópia em /data (atualização), o remove_app do system NÃO remove o app (ver pesquisa PackageManager)"]
        return item
    why = []
    if not declared:
        why.append("sem declaração de não-uso do usuário (só a lista do fabricante)")
    if risco != "baixo":
        why.append(f"risco {risco} no grafo")
    if strict:
        why.append("modo estrito: referência de catálogo por essencial(is)")
    item.update(perfil="experimental", motivo="; ".join(why) + "; FEATURE_SWITCH desta central não coletado (a exclusão pelo fabricante é provável, não confirmada)")
    item["pre_condicoes"] = ["coletar FEATURE_SWITCH (Tipo B) e conferir a feature do item", "teste em tempo de execução reversível", "decisão do arquiteto"]
    return item


def build_context(g: nwddeps.Graph, rows: list[dict], vendor_list: list[dict], rom_index: dict, ini_rel: str = D_CARKIT,
                  essential_extra: dict | None = None, strict_weak: bool = False) -> dict:
    vendor: dict[str, list] = defaultdict(list)
    for v in vendor_list:
        vendor[v["package"]].append(v)
    return {"rows": {r["package"]: r for r in rows}, "essential": essential_set(rows, essential_extra), "extra_ev": {}, "needed": dict(NEEDED_308),
            "user_declared": dict(USER_DECLARED_UNUSED), "vendor": dict(vendor), "rom_index": rom_index, "edges": package_edges(g),
            "g_edges": g.edges, "uid_groups": uid_groups(g), "ini_rel": ini_rel, "strict_weak": strict_weak}


def universe(ctx: dict) -> list[str]:
    u = set(ctx["vendor"]) | set(ctx["user_declared"]) | set(nwddeps.VENDOR_OPTIONAL)
    u |= {p for p, r in ctx["rows"].items() if r["categoria"] == nwddeps.CATS[2]}
    u |= {e["dst"][4:] for e in ctx["g_edges"] if e["type"] == "vendor-uninstall-list" and e["dst"].startswith("pkg:")}
    return sorted(u)


# ------------------------------------------------------------------ perfis e receitas
def build_profiles(ctx: dict) -> dict:
    items = [classify_item(p, ctx) for p in universe(ctx)]
    by = {"conservador": [], "experimental": [], "excluido": []}
    for it in items:
        by[it["perfil"]].append(it["package"])
    return {
        "schema": SCHEMA, "offline": True, "aplicado": False,
        "_label": "PERFIS OFFLINE — NADA APLICADO, NENHUMA IMAGEM GERADA, NENHUMA INSTALAÇÃO AUTORIZADA",
        "itens": items,
        "perfis": {
            "minimo": {"descricao": "só integração do Shell (add_app + set_prop); nada da NWD removido ou desativado",
                       "remove": [], "privacidade": []},
            "conservador": {"descricao": "minimo + baixo risco com evidência e reversão + privacidade por hosts (opcional)",
                            "remove": sorted(by["conservador"]), "privacidade": [x["id"] for x in PRIVACY_ITEMS]},
            "experimental": {"descricao": "conservador + itens que dependem de validação na central",
                             "remove": sorted(by["conservador"] + by["experimental"]), "privacidade": [x["id"] for x in PRIVACY_ITEMS]},
        },
        "excluidos": sorted(by["excluido"]),
    }


def check_hard_rule(profiles: dict, ctx: dict) -> list[str]:
    """Violações da regra dura no perfil conservador (lista vazia = OK). Reavalia do zero, sem confiar em classify_item."""
    bad = []
    ess = ctx["essential"]
    for p in profiles["perfis"]["conservador"]["remove"]:
        d, i = dependents_of(p, ctx["edges"], "soft")
        if p in ess or (d | i) & set(ess):
            bad.append(f"{p}: essencial ou dependência (direta/indireta) de {sorted((d | i) & set(ess)) or sorted([p])}")
    return bad


def _shell_ops(base: dict, shell: dict, rom_tag: str) -> list[dict]:
    ops = json.loads(json.dumps(base["operations"]))
    for o in ops:
        if o["op"] == "add_app":
            o["priv"] = False   # 0.4: /system/app (ADR-010 emenda, menor privilégio; decisão do arquiteto 2026-12-06). priv-app = opção documentada
            o.update({k: shell[k] for k in ("src", "sha256", "versionCode", "versionName", "signer_sha256", "signer_note") if shell.get(k) is not None})
        elif o["op"] == "set_prop" and o["key"] == "ro.308os.rom":
            o["value"] = rom_tag
    return ops


def make_recipe(profile: str, report: dict, base: dict, shell: dict, inputs: dict, hosts_sha: str | None = None,
                privapp_sha: str | None = None) -> dict:
    tag = f"7.1-0.4-{profile}"
    ops = _shell_ops(base, shell, tag)
    inv = {}
    items = {i["package"]: i for i in report["itens"]}
    for p in report["perfis"][profile]["remove"]:
        it = items[p]
        ops.append({"op": "remove_app", "package": p, "apk_path": it["apk_path"], "mode": "disable", "profile": it["perfil"],
                    "evidence": "; ".join(f"{e['fonte']}:{e['linha']}" for e in it["evidencia"][:3]) + f" | {it['motivo']}",
                    "risk": it["risco"], "reversal": it["reversao"], "gate": "ADR-017 permite construir; NÃO promover sem R0 em campo (pm disable-user reversível, medição PSS antes/depois) — auditoria 2026-12-09 item 9"})
        inv[p] = it["apk_path"]
    if report["perfis"][profile]["privacidade"]:
        ops.append({"op": "add_file", "src": HOSTS_OVERLAY, "to": "system/etc/hosts", "optional": True, "id": "privacy:hosts", "sha256": hosts_sha,
                    "meta": {"mode": "0644", "uid": 0, "gid": 0},
                    "evidence": "docs/research/NWD_CANSETTING_RE_2.md:94,101", "risk": "baixo-médio (desliga recursos online da NWD: não usados pelo usuário)",
                    "reversal": "restaurar o hosts original (2 linhas; sha256 em inputs_sha256.hosts_original); gate: decisão D do arquiteto"})
    if profile != "minimo":   # no minimo o add_file quebraria a compatibilidade com inject.sh; o XML é inerte no 7.1.1
        ops.append({"op": "add_file", "src": PRIVAPP_XML, "to": "system/etc/permissions/privapp-permissions-br.os308.shell.xml", "optional": True, "id": "privapp:whitelist",
                    "sha256": privapp_sha, "meta": {"mode": "0644", "uid": 0, "gid": 0},
                    "evidence": "framework 7.1.1 sem parser de privapp-permissions (services.odex); formato do Android 8+",
                    "risk": "nenhum (inerte no 7.1.1, provável)", "reversal": "remover o arquivo"})
    return {
        "name": f"308os-7.1-0.4-{profile}", "base": base["base"],
        "system_integration": {
            "shell_package": "br.os308.shell", "install_path": "system/app/Os308Shell/Os308Shell.apk", "priv": False,
            "read_logs": "READ_LOGS não concedida em /system/app; conceder por `pm grant br.os308.shell android.permission.READ_LOGS` (Tipo B, só com a central ligada)",
            "priv_app_option": "OPCIONAL, desligada: copiar a receita, trocar add_app.priv para true e injetar com INJECT_OPTIONAL=privapp:whitelist (XML inerte no 7.1.1); reversão = priv:false/regravar imagem anterior",
            "home_default": {"prop": "persist.nwd.launcher.default", "value": "br.os308.shell",
                             "manifest": "APK vc19: MainActivity com category.HOME+DEFAULT (confirmado, apkinspect); launcher NWD com.android.launcher permanece instalado como contingência",
                             "grau": "mecanismo da prop = herdado da 0.2 (provável); efeito com 2 candidatos a HOME = provável, não verificado em hardware"},
            "privileged_permissions_requested": ["android.permission.READ_LOGS"],
            "privapp_whitelist": {"file": PRIVAPP_XML, "injetado_por_padrao": False, "grau": "inerte no 7.1.1 (provável): parser só existe no Android 8+"},
            "reversal": {"R_a": "se priv-app foi ativado: priv:false e regenerar (volta a /system/app, como a 0.3)",
                         "R_b": "regravar system.img original (sha ed8562d8…bda49) ou a 0.3 pelo recovery",
                         "recovery_original": "recovery.img/boot.img NÃO são tocados por nenhuma operação (BLOCKED_OPS)"},
            "gate": "decisão do arquiteto 2026-12-06: /system/app (ADR-010 emenda); priv-app só como opção explícita",
        },
        "_label": "RECEITA OFFLINE — NÃO INSTALADA, NÃO TESTADA NO CARRO, FLASH BLOQUEADO (estado da imagem: docs/reviews/APPROVAL_OFFLINE_0.4-minimo.md)",
        "_comment": f"Perfil {profile} da ROM 0.4 gerado por toolkit/romprofiles.py (python -m toolkit rom-profiles). "
                    "rom/inject.sh aceita add_app/set_prop/remove_app(disable)/add_file (ADR-017); só 'minimo' tem imagem aprovada offline. "
                    "APK = vc33 0.8.3-alpha (HOME aprovado em campo 2026-12-08); o versionCode do APK do system vira piso de versão.",
        "image": {"orig_sha256": base["image"]["orig_sha256"], "orig_manifest": base["image"]["orig_manifest"],
                  "build_dir": f"firmware/builds/308os-7.1-0.4-{profile}", "output": f"system_308os-7.1-0.4-{profile}.img"},
        "inventory": inv, "operations": ops, "inputs_sha256": inputs,
        "inject_sh_compat": all(o["op"] in ("add_app", "set_prop", "remove_app", "add_file") for o in ops)   # inject.sh estendido (ADR-017),
    }


def _op_key(o: dict) -> tuple:
    return (o["op"], o.get("name") or o.get("package") or o.get("key") or o.get("to"))


def logical_diff(old: dict, new: dict) -> dict:
    a = {_op_key(o): o for o in old["operations"]}
    b = {_op_key(o): o for o in new["operations"]}
    skip = {"evidence", "risk", "reversal", "gate", "profile"}
    changed = []
    for k in sorted(a.keys() & b.keys(), key=str):
        for f in sorted((set(a[k]) | set(b[k])) - skip):
            if a[k].get(f) != b[k].get(f):
                changed.append({"op": k[0], "alvo": k[1], "campo": f, "de": a[k].get(f), "para": b[k].get(f)})
    return {"base": old["name"], "adicionadas": [{"op": k[0], "alvo": k[1]} for k in sorted(b.keys() - a.keys(), key=str)],
            "removidas": [{"op": k[0], "alvo": k[1]} for k in sorted(a.keys() - b.keys(), key=str)], "alteradas": changed}


def consistency(recipe: dict, root: Path, ctx: dict | None = None) -> dict:
    """Dry-run do rombuilder (validate + plan) com caminhos absolutos; não aplica nada. Se a base/insumos não existirem, marca indisponível."""
    from . import rombuilder
    r = json.loads(json.dumps(recipe))
    base = (root / r["base"])
    for o in r["operations"]:
        if o.get("src"):
            o["src"] = str(root / o["src"])
    rec = rombuilder.Recipe(r["name"], str(base), r["operations"], r.get("inventory", {}))
    v = rombuilder.validate(rec)
    steps = rombuilder.plan(rec) if v["ok"] else []
    out = {"rombuilder_validate_ok": v["ok"], "errors": v["errors"], "warnings": v["warnings"], "plan_passos": len(steps),
           "base_existe": base.is_dir()}
    if ctx is not None:
        ess = set(ctx["essential"])
        out["remove_app_essencial"] = sorted(o["package"] for o in r["operations"] if o["op"] == "remove_app" and o["package"] in ess)
    return out


# ------------------------------------------------------------------ montagem a partir do disco
def scan_rom(root: Path) -> dict:
    """pacote -> {path, sha256, versionCode, sharedUserId} para APKs de system/app e priv-app (só manifesto; sem strings DEX)."""
    from . import apkinspect
    base = root / D_ROM / "system"
    idx = {}
    for sub in ("app", "priv-app"):
        d = base / sub
        if not d.is_dir():
            continue
        for apk in sorted(d.rglob("*.apk")):
            try:
                r = apkinspect.inspect_apk(apk, with_strings=False)
            except Exception:  # APK ilegível: ignora (não inventar)
                continue
            m = r.get("manifest") or {}
            if m.get("package"):
                idx[m["package"]] = {"path": apk.relative_to(root / D_ROM).as_posix(), "sha256": r.get("sha256"),
                                     "versionCode": m.get("versionCode"), "sharedUserId": m.get("sharedUserId")}
    return idx


def load_graph(root: Path, graph_json: str | None = None) -> tuple[nwddeps.Graph, list[dict]]:
    """Reconstrói o grafo com os mesmos parâmetros da geração de docs/firmware/NWD_DEPENDENCY_GRAPH.md (497 nós / 2111 arestas)."""
    e = root / D_ROM
    known = ["com.android.managedprovisioning", "com.android.provision", "com.android.vending", "com.google.android.gsf",
             "com.nwd.360perview", "com.nwd.dvd", "com.nwd.hdback.catchpic", "com.nwd.preview360", "com.nwd.tv"]
    return nwddeps.run([str(root / D_JADX)], [str(root / "android/app/src/main")], [str(e / "boot/rd"), str(e / "system/etc/init")],
                       [str(e / "system/lib")], known)


def generate(root: Path = ROOT, shell_apk: str = SHELL_APK_DEFAULT, strict_weak: bool = False,
             graph: tuple | None = None, rom_index: dict | None = None) -> dict:
    """Relatório + receitas (dict). Única escrita: o overlay de hosts (artefato textual determinístico, necessário ao dry-run do rombuilder)."""
    from . import apkinspect
    g, rows = graph if graph else load_graph(root)
    vlist = parse_carkit_list(root / D_CARKIT)
    idx = rom_index if rom_index is not None else scan_rom(root)
    wv = read_webview_providers(root)
    ctx = build_context(g, rows, vlist, idx, essential_extra={w["package"]: "provedor de WebView do sistema (config_webview_packages.xml)" for w in wv},
                        strict_weak=strict_weak)
    if wv:
        names = sorted(w["package"] for w in wv)
        ctx["extra_ev"]["com.android.chrome"] = [{"fonte": wv[0]["fonte"], "linha": 0, "grau": "confirmado",
                                                    "nota": f"provedores de WebView declarados: {', '.join(names)}; Chrome NÃO é provedor; sem overlay em system/vendor/overlay"
                                                            + ("" if "com.android.chrome" not in names else " — MAS É PROVEDOR: essencial")}]
    report = build_profiles(ctx)
    base = json.loads((root / BASE_RECIPE).read_text(encoding="utf-8"))
    old_add = [o for o in base["operations"] if o["op"] == "add_app"][0]
    apk = root / shell_apk
    man = (apkinspect.inspect_apk(apk, with_strings=False).get("manifest") or {})
    apk_sha = sha256_file(apk)
    measured = MEASURED_SIGNERS.get(apk_sha)
    shell = {"src": shell_apk, "sha256": apk_sha, "versionCode": man.get("versionCode"), "versionName": man.get("versionName"),
             "signer_sha256": measured or old_add.get("signer_sha256"),
             "signer_note": "medido: apksigner verify --print-certs (build-tools 36.0.0); certificado Android Debug" if measured
             else "HERDADO da 0.3, NÃO reconferido neste APK"}
    hosts_src = root / D_ROM / "system/etc/hosts"
    hosts_orig = hosts_src.read_text(encoding="utf-8", errors="replace") if hosts_src.is_file() else "127.0.0.1       localhost\n::1             ip6-localhost\n"
    hosts_text = hosts_overlay_text(hosts_orig)
    ov = root / HOSTS_OVERLAY
    ov.parent.mkdir(parents=True, exist_ok=True)
    ov.write_text(hosts_text, encoding="utf-8", newline="\n")
    inputs = {
        "system_img_original": base["image"]["orig_sha256"], "recipe_0.3": sha256_file(root / BASE_RECIPE),
        "shell_apk": shell["sha256"], "carkit_uninstall_ini": sha256_file(root / D_CARKIT),
        "factory_rule_config_xml": sha256_file(root / D_FACTORY_RULE), "graph_doc": sha256_file(root / D_GRAPH_MD),
        "hosts_original": sha256_file(hosts_src) or sha256_text(hosts_orig), "hosts_overlay": sha256_text(hosts_text),
        "privapp_xml": sha256_file(root / PRIVAPP_XML),
    }
    recipes = {p: make_recipe(p, report, base, shell, inputs, inputs["hosts_overlay"], inputs["privapp_xml"]) for p in PROFILES}
    for p, r in recipes.items():
        r["diff_vs_0.3"] = logical_diff(base, r)
        r["consistencia"] = consistency(r, root, ctx)
    cache = find_cache_copies(root)
    report["fontes"] = {
        "carkit_uninstall_ini": {"arquivo": D_CARKIT, "origem_remota": "/nwdappconfig/app/Carkit_Uninstall.ini", "sha256": inputs["carkit_uninstall_ini"],
                                 "pacotes": len({v["package"] for v in vlist}), "linhas": len(vlist)},
        "copia_cache": {"encontradas": [c for c in cache if c != D_CARKIT], "nota":
                        "cópia de /cache/Carkit_Uninstall.ini NÃO coletada: comparação impossível; /cache é gerado em execução por saveUnInstallConfig "
                        "(FactorySettingManager.java:268,2873) a partir de FEATURE_SWITCH; a lista de /nwdappconfig é o padrão de fábrica (linha 3023 lê /system/config/app)"},
        "feature_switch": {"coletado": False, "dica_nao_verificada": "FactoryRuleConfig.xml:10 feature_settings=110105 (máscara de EXIBIÇÃO de itens, não o FEATURE_SWITCH)"},
    }
    report["privacidade"] = PRIVACY_ITEMS
    report["hosts_overlay_text"] = hosts_text
    report["regra_dura_violacoes"] = check_hard_rule(report, ctx)
    report["lacunas"] = [
        "FEATURE_SWITCH desta central e a cópia de /cache/Carkit_Uninstall.ini não foram coletados (Tipo B)",
        "nwddeps.PLATFORM cita com.google.android.webview, mas o APK da ROM (system/app/webview) é com.android.webview (apkinspect); tratado como essencial aqui",
        "só 28 APKs NWD + Shell têm manifesto/fontes no grafo; dependências dos demais entram por nome (referência fraca)",
        "relação MCU/CAN não reconstruída; protocolo não inventado",
        "se Chrome/YouTube foram atualizados em /data (Play), remover o APK do system não remove o app (ver pesquisa PackageManager)",
    ]
    return {"report": report, "recipes": recipes, "ctx_essential": ctx["essential"]}


def write_all(res: dict, root: Path = ROOT) -> list[str]:
    out = []
    for p, r in res["recipes"].items():
        f = root / RECIPE_FMT.format(p)
        f.write_text(json.dumps(r, indent=2, ensure_ascii=False) + "\n", encoding="utf-8", newline="\n")
        out.append(f.relative_to(root).as_posix())
    h = root / HOSTS_OVERLAY
    h.parent.mkdir(parents=True, exist_ok=True)
    h.write_text(res["report"]["hosts_overlay_text"], encoding="utf-8", newline="\n")
    out.append(h.relative_to(root).as_posix())
    rep = {k: v for k, v in res["report"].items() if k != "hosts_overlay_text"}
    f = root / "rom/profiles/rom71_0.4_profiles.json"
    f.write_text(json.dumps(rep, indent=1, ensure_ascii=False) + "\n", encoding="utf-8", newline="\n")
    out.append(f.relative_to(root).as_posix())
    return out


def to_markdown(report: dict) -> str:
    L = ["| Pacote | Perfil | Risco | Dependentes (dir/indir; essenciais duros/suaves/catálogo) | Motivo |", "|---|---|---|---|---|"]
    for it in report["itens"]:
        d = it["dependentes"]
        L.append(f"| `{it['package']}` | {it['perfil']} | {it['risco']} | {len(d['diretos'])}/{len(d['indiretos'])}; "
                 f"{len(d['essenciais_duros'])}/{len(d['essenciais_suaves'])}/{len(d['essenciais_catalogo'])} | {it['motivo'].replace('|', '/')} |")
    return "\n".join(L) + "\n"


def summary_text(res: dict) -> str:
    r = res["report"]
    L = ["ROM 7.1 0.4 — perfis OFFLINE (nada aplicado, nenhuma imagem)"]
    for p in PROFILES:
        pr = r["perfis"][p]
        L.append(f"  {p:12s} remove_app={len(pr['remove'])} {pr['remove']} privacidade={len(pr['privacidade'])}")
    L.append(f"  excluidos ({len(r['excluidos'])}): {', '.join(r['excluidos'])}")
    L.append(f"  regra dura: {'OK' if not r['regra_dura_violacoes'] else r['regra_dura_violacoes']}")
    for p, rec in res["recipes"].items():
        c = rec["consistencia"]
        L.append(f"  receita {p}: rombuilder.validate={'OK' if c['rombuilder_validate_ok'] else c['errors']} passos={c['plan_passos']} inject.sh={'sim' if rec['inject_sh_compat'] else 'NAO (op não suportada)'}")
    return "\n".join(L)
