"""`python -m toolkit recovery lab-check <dir_backup>` — validador SOMENTE LEITURA dos níveis de recuperação R0–R4.

Confere o backup (manifesto + SHA-256 de cada artefato, via `backup.verify`), cópias adicionais do backup e a imagem
candidata (manifest.json + SHA256SUMS + <img>.sha256). Não escreve nada, não usa ADB, não faz flash/OTA/FEL.

Regra de honestidade: o validador só prova INTEGRIDADE DE ARQUIVOS. Restauração por recovery, por FEL/bancada e em unidade sem
boot NUNCA foi comprovada (docs/recovery/RECOVERY_PLAN.md); por isso R2–R4 saem sempre como "não comprovado", mesmo com todos
os artefatos íntegros. A escala R0–R4 é única (definida em docs/recovery/RECOVERY_CHECKLIST.md; RECOVERY_PLAN.md e `recovery.PROCEDURES` seguem a mesma).
"""
from __future__ import annotations

import hashlib
import json
import re
from pathlib import Path

from . import backup

SCHEMA = "308os.recovery-lab-check/1"
ROOT = Path(__file__).resolve().parent.parent
DEFAULT_CANDIDATE = ROOT / "firmware" / "builds" / "308os-7.1-0.2"
B3_ITEMS = ("system", "vendor")           # B3 = system (e vendor, se existir) — BACKUP_PLAN.md
R2_ITEMS = ("boot", "recovery", "env", "misc", "bootloader")

# Evidência estática por nível (classe + fonte). Nada aqui é inferido do conteúdo do diretório.
LEVELS = {
    "R0": {
        "name": "Backup B3 íntegro e em 2 cópias",
        "preconditions": ["backup by-name com SHA-256 e remote_algo sha256sum", "2ª cópia em outro meio (offline)"],
        "artifacts": ["backups/<sessão>/manifest.json", "system.img (B3)", "tools/copy_backup.py -> SHA256SUMS + COPY_VERIFY.json"],
        "evidence": [
            {"class": "confirmado", "fact": "backup de partições coletado e verificado por SHA-256 (sessão session_20261127_175531)",
             "source": "lab-check real somente leitura em 2026-12-05 (arquivo, tamanho e SHA-256 do system do backup conferidos; candidata input.sha256 = system.img); STATUS.md, Diário 2026-11-27/30 (coleta e análise offline do backup)"},
            {"class": "não verificado", "fact": "integridade do backup NÃO comprova restauração (recovery_status)",
             "source": "toolkit/backup.py RECOVERY_NOTE"}],
        "stop": "qualquer divergência de SHA-256, item ausente ou menos de 2 cópias verificadas: parar; nenhum nível acima vale sem R0.",
    },
    "R1": {
        "name": "Reinstalar o app (camada app, ADB)",
        "preconditions": ["ADB utilizável (hoje Wi-Fi intermitente)", "APK anterior arquivado em backups/apk/ com hash"],
        "artifacts": ["backups/apk/*.apk (versões com SHA-256)", "docs/RELEASE.md §4 (install -r / -d)", "docs/RUNBOOK_CENTRAL.md reversão"],
        "evidence": [
            {"class": "confirmado", "fact": "instalação/atualização do APK próprio por ADB executada em campo (0.5.0 -> 0.5.1) e desinstalação do eval/HUR",
             "source": "STATUS.md, Diário 2026-12-05 10:10-10:45 'CAMPO ... 0.5.0 -> 0.5.1 instalada' e linha 'Instalado: launcher 0.4.2-alpha ... eval e HUR desinstalados'"},
            {"class": "não verificado", "fact": "recuperar um HOME travado SEM acesso ADB (tela inutilizável) nunca foi exercitado",
             "source": "docs/recovery/RECOVERY_PLAN.md:9"}],
        "stop": "se o ADB não responder ou o app não for o próprio (br.os308.*): parar; não tocar em pacotes NWD; não subir de nível sem autorização.",
    },
    "R2": {
        "name": "Restaurar system por recovery",
        "preconditions": ["recovery NWD acessível (tecla ADC/`adb reboot recovery`) com ADB autorizado ou console UART",
                          "R0 comprovado", "/cache/recovery/command e BCB de misc sem argumentos pendentes (update.zip/onlywipedata não são gatilhos de entrada) e nenhum pendrive ligado"],
        "artifacts": ["system.img do backup (sha1/sha256 conferidos)", "partições boot/recovery/env/misc do backup",
                      "ROLLBACK.md da candidata"],
        "evidence": [
            {"class": "NÃO COMPROVADO", "fact": "o recovery nunca foi aberto na central; restauração nunca testada", "source": "docs/recovery/RECOVERY_PLAN.md:11,60-62"},
            {"class": "provável", "fact": "o recovery não tem Wi-Fi (só adb por USB / console serial): sem porta USB OTG identificada não há acesso",
             "source": "docs/recovery/RECOVERY_PLAN.md:54"},
            {"class": "confirmado", "fact": "o recovery NÃO reage a /cache/update.zip, onlywipedata nem otaupdateandwipedata como gatilho de entrada (desmontagem, 2026-12-09); gatilhos = argumentos (command, BCB, nwd_update_param.xml, --update_usb); aceitação de pacote assinado: não verificada",
             "source": "docs/recovery/RECOVERY_PLAN.md:55,62; docs/recovery/CACHE_UPDATE_ZIP_RE.md"}],
        "stop": "recovery não aparecer, ADB `unauthorized`/ausente, ou qualquer arquivo de gatilho em /cache: parar; nada de dd/flash sem ADR e sem ensaio em bancada.",
    },
    "R3": {
        "name": "Restaurar eMMC por bancada/FEL",
        "preconditions": ["porta USB OTG/ponto de teste localizado e `sunxi-fel ver` respondendo", "backup incluindo mmcblk0boot0/1 e áreas antes da 1ª partição",
                          "ensaio prévio em 2ª unidade K2001 ou placa de mesmo SoC"],
        "artifacts": ["imagens by-name do backup", "boot_regions (scripts/11; mmcblk0boot0/1, setores 16 e 256)", "docs/recovery/FEL_RESEARCH.md"],
        "evidence": [
            {"class": "NÃO COMPROVADO", "fact": "FEL nunca respondeu nesta placa; porta OTG não identificada; cabo A-A falhou", "source": "docs/hardware/HARDWARE.md:42,55; docs/recovery/RECOVERY_PLAN.md:12"},
            {"class": "provável", "fact": "FEL é recurso da família Allwinner (USB 1f3a:efe8)", "source": "docs/recovery/FEL_RESEARCH.md"},
            {"class": "não verificado", "fact": "boot0/boot1 do eMMC e head 64 MiB (boot0/TOC1) não estão no by-name, mas foram lidos em 2026-11-30 (backups/boot_regions_*); resta mmcblk0p3 e cópia independente", "source": "docs/recovery/RECOVERY_READINESS.md §5-6"}],
        "stop": "sem FEL respondendo em bancada, não há R3. Não improvisar com a unidade do carro.",
    },
    "R4": {
        "name": "Unidade sem boot (sem recovery e sem ADB)",
        "preconditions": ["R3 comprovado em bancada, ou unidade/placa sobressalente idêntica", "fonte de imagem íntegra (R0)"],
        "artifacts": ["backup R0 em 2 cópias", "documentação do fabricante NWD (inexistente no repositório)"],
        "evidence": [
            {"class": "NÃO COMPROVADO", "fact": "não existe procedimento conhecido nem testado", "source": "docs/recovery/RECOVERY_PLAN.md:13-19"}],
        "stop": "sem R3 comprovado, a decisão é do usuário (assistência/fabricante); o toolkit não executa nada.",
    },
}

_SUMS_RE = re.compile(r"^([0-9a-fA-F]{64}) [ *](.+)$")


def _sha256(p: Path) -> str:
    h = hashlib.sha256()
    with p.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def _load_json(p: Path) -> tuple[dict | None, str | None]:
    try:
        data = json.loads(p.read_text(encoding="utf-8"))
    except FileNotFoundError:
        return None, f"ausente: {p.name}"
    except (OSError, ValueError) as ex:
        return None, f"ilegível: {p.name} ({type(ex).__name__})"
    return (data, None) if isinstance(data, dict) else (None, f"{p.name}: JSON não é objeto")


def _chk(check: str, ok: bool | None, detail: str = "") -> dict:
    return {"check": check, "ok": ok, "detail": detail}


def parse_sums(text: str) -> tuple[dict[str, str], list[str]]:
    """SHA256SUMS -> ({caminho_relativo: sha256}, problemas). Ignora '#' e linhas vazias; aceita CRLF e o marcador '*';
    recusa caminho absoluto, com unidade, `..` ou duplicado (não são abertos)."""
    sums, problems = {}, []
    for n, line in enumerate(text.splitlines(), 1):
        line = line.strip("\r\n")
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        m = _SUMS_RE.match(line)
        if not m:
            problems.append(f"linha {n}: formato inválido")
            continue
        rel = m.group(2).replace("\\", "/")
        if rel.startswith("/") or re.match(r"^[A-Za-z]:", rel) or ".." in rel.split("/") or "\x00" in rel:
            problems.append(f"linha {n}: caminho recusado {rel!r}")
            continue
        if rel in sums:
            problems.append(f"linha {n}: duplicado {rel!r}")
            continue
        sums[rel] = m.group(1).lower()
    return sums, problems


def _side_hashes(side: Path, img: str) -> list[str]:
    """Hashes do arquivo `<img>.sha256` (formato sha256sum, possivelmente várias linhas e caminhos de outro SO) cujo nome-base é `img`."""
    out = []
    for ln in side.read_text(encoding="utf-8", errors="replace").splitlines():
        m = _SUMS_RE.match(ln.strip())
        if m and m.group(2).replace("\\", "/").rsplit("/", 1)[-1] == img:
            out.append(m.group(1).lower())
    return out


def _manifest_items(m: dict) -> dict[str, dict]:
    items = m.get("items", {})
    if isinstance(items, list):
        items = {i["name"]: i for i in items if isinstance(i, dict) and i.get("name") and i.get("status") != "absent"}
    return items if isinstance(items, dict) else {}


def check_backup(bdir: Path) -> dict:
    out = {"path": str(bdir), "exists": bdir.is_dir(), "problems": []}
    if not out["exists"]:
        out["problems"].append("diretório do backup não existe")
        return out
    m, err = _load_json(bdir / "manifest.json")
    if err:
        out["problems"].append(err)
        return out
    out["simulated"] = bool(m.get("simulated"))
    out["kind"] = "partitions" if "map_hash" in m else m.get("kind", "files")
    try:
        v = backup.verify(bdir)          # política padrão: NÃO aceita sha1-origin+sha256 (D1 pendente)
    except (OSError, ValueError, KeyError) as ex:
        out["problems"].append(f"verify falhou: {type(ex).__name__}: {ex}")
        return out
    out["status"] = v.get("status")
    out["coverage"] = (v.get("coverage") or {}).get("text")
    out["recovery_status"] = (v.get("recovery_status") or {}).get("status", "não verificado")
    out["items"] = {}
    for r in v["items"]:
        out["items"][r["item"]] = {"verdict": r.get("verdict", "OK" if r.get("ok") else "FAIL"), "ok": bool(r.get("ok")),
                                   "size_ok": r["size_ok"], "sha_ok": r["sha_ok"], "exists": r["exists"]}
    out["partials"] = v["partials"]
    out["manifest_items"] = {k: {"sha256": it.get("sha256"), "size": it.get("size", it.get("expected_size")),
                                 "file": it.get("local") or f"{k}.img"} for k, it in _manifest_items(m).items()}
    out["regions_outside_by_name"] = m.get("regions_outside_by_name", [])
    if out["simulated"]:
        out["problems"].append("backup SIMULADO: não conta como evidência real")
    return out


def check_copy(cdir: Path, primary: dict) -> dict:
    """Confere os itens B3 do backup primário na cópia (SHA-256 do arquivo == manifesto do primário)."""
    res = {"path": str(cdir), "exists": cdir.is_dir(), "items": {}, "ok": False, "problems": []}
    if not res["exists"]:
        res["problems"].append("diretório da cópia não existe")
        return res
    names = [n for n in B3_ITEMS if n in primary.get("manifest_items", {})]
    if not names:
        res["problems"].append("backup primário sem item B3 (system) para comparar")
        return res
    for n in names:
        it = primary["manifest_items"][n]
        f = cdir / it["file"]
        if not f.is_file():
            res["items"][n] = {"ok": False, "detail": "ausente na cópia"}
            continue
        if it.get("size") is not None and f.stat().st_size != int(it["size"]):
            res["items"][n] = {"ok": False, "detail": f"tamanho {f.stat().st_size} != {it['size']}"}
            continue
        got = _sha256(f)
        res["items"][n] = {"ok": got == it.get("sha256"), "detail": "SHA-256 confere" if got == it.get("sha256") else f"SHA-256 diverge ({got[:12]}...)"}
    res["ok"] = all(i["ok"] for i in res["items"].values())
    return res


def check_candidate(cdir: Path, backup_system_sha: str | None) -> dict:
    out = {"path": str(cdir), "exists": cdir.is_dir(), "checks": [], "problems": []}
    if not out["exists"]:
        out["problems"].append("diretório da candidata não existe")
        return out
    m, err = _load_json(cdir / "manifest.json")
    if err:
        out["problems"].append(err)
        return out
    out["name"] = m.get("name")
    out["flags"] = {k: m.get(k) for k in ("simulated", "installed", "validated_on_hardware", "flash_blocked")}
    sums_p = cdir / "SHA256SUMS"
    if not sums_p.is_file():
        out["problems"].append("ausente: SHA256SUMS")
        return out
    sums, sp = parse_sums(sums_p.read_text(encoding="utf-8", errors="replace"))
    out["problems"] += [f"SHA256SUMS {p}" for p in sp]
    cache: dict[str, str | None] = {}
    for rel, want in sums.items():
        f = cdir / rel
        if not f.is_file():
            out["checks"].append(_chk(f"SHA256SUMS:{rel}", False, "arquivo ausente"))
            cache[rel] = None
            continue
        cache[rel] = _sha256(f)
        out["checks"].append(_chk(f"SHA256SUMS:{rel}", cache[rel] == want, "" if cache[rel] == want else "hash diverge"))
    for rel, want in (m.get("files_sha256") or {}).items():
        if rel not in sums:
            out["checks"].append(_chk(f"manifest.files_sha256:{rel}", False, "fora do SHA256SUMS"))
        else:
            out["checks"].append(_chk(f"manifest.files_sha256:{rel}", str(want).lower() == sums[rel], "manifest x SHA256SUMS"))
    cand = m.get("candidate") or {}
    img = Path(cand.get("path", "")).name
    if img:
        want = str(cand.get("sha256", "")).lower()
        out["checks"].append(_chk("candidate.sha256 x SHA256SUMS", sums.get(img) == want, img))
        side = cdir / (img + ".sha256")
        if side.is_file():
            # formato sha256sum com possível lista de vários arquivos (ex.: insumo e APK) e caminhos de outro SO: casa pelo nome-base
            found = _side_hashes(side, img)
            out["checks"].append(_chk("candidate.sha256 x <img>.sha256", bool(found) and all(h.lower() == want for h in found),
                                      side.name if found else f"{side.name}: sem linha para {img}"))
        else:
            out["checks"].append(_chk("candidate.sha256 x <img>.sha256", False, "ausente"))
        if img in cache:
            out["checks"].append(_chk("imagem recalculada x candidate.sha256", cache[img] == want, "SHA-256 recalculado"))
    else:
        out["checks"].append(_chk("candidate.path", False, "ausente no manifest"))
    inp = str((m.get("input") or {}).get("sha256", "")).lower()
    if backup_system_sha:
        out["checks"].append(_chk("input.sha256 x backup system.sha256", inp == backup_system_sha.lower(), "insumo da candidata = system do backup"))
    else:
        out["checks"].append(_chk("input.sha256 x backup system.sha256", None, "backup sem system.sha256 para cruzar (não verificado)"))
    out["apk"] = m.get("apk") if isinstance(m.get("apk"), dict) else None
    out["rollback_present"] = (cdir / "ROLLBACK.md").is_file()
    out["ok"] = not out["problems"] and all(c["ok"] is not False for c in out["checks"])
    return out


BOOT_REGIONS_HEAD = "mmcblk0_head_64MiB"


def check_boot_regions(bdir: Path) -> dict:
    """Procura `boot_regions_*` ao lado do backup (scripts/11): a cobertura só vale se o manifesto for real/somente-leitura,
    o item `mmcblk0_head_64MiB` (boot0 eGON.BT0 em 0x2000/0x20000 e TOC1/U-Boot, fora de qualquer by-name) existir com
    tamanho e SHA-256 conferidos. Só lê."""
    out = {"covered": False, "dir": None, "detail": "nenhum backups/boot_regions_* ao lado do backup"}
    parent = bdir.parent
    if not parent.is_dir():
        return out
    for d in sorted(parent.glob("boot_regions_*"), reverse=True):
        m, err = _load_json(d / "manifest.json")
        if m is None:
            out["detail"] = f"{d.name}: manifesto ilegível ({err})"
            continue
        if m.get("simulated") or m.get("simulated") is None:
            out["detail"] = f"{d.name}: manifesto simulado ou sem a marca simulated=false (não conta)"
            continue
        items = {it.get("name"): it for it in m.get("items", []) if isinstance(it, dict)}
        it = items.get(BOOT_REGIONS_HEAD)
        f = d / f"{BOOT_REGIONS_HEAD}.img"
        if not it or it.get("status") != "ok" or not f.is_file():
            out["detail"] = f"{d.name}: item {BOOT_REGIONS_HEAD} ausente, sem status ok ou sem arquivo"
            continue
        if f.stat().st_size != it.get("size") or _sha256(f) != str(it.get("sha256", "")).lower():
            out["detail"] = f"{d.name}: {BOOT_REGIONS_HEAD} diverge do manifesto (tamanho/SHA-256)"
            continue
        return {"covered": True, "dir": d.name, "detail": f"{d.name}: {BOOT_REGIONS_HEAD} conferido (tamanho + SHA-256)"}
    return out


def lab_check(backup_dir: str | Path, candidate_dir: str | Path | None = None, copies: list[str | Path] | tuple = ()) -> dict:
    """Só lê. Devolve o relatório R0–R4. `fail` = algum artefato presente está corrompido/diverge (exit 1)."""
    bdir = Path(backup_dir)
    b = check_backup(bdir)
    cand_dir = Path(candidate_dir) if candidate_dir else DEFAULT_CANDIDATE
    sys_item = (b.get("manifest_items") or {}).get("system") or {}
    cand = check_candidate(cand_dir, sys_item.get("sha256"))
    cps = [check_copy(Path(c), b) for c in copies] if b.get("manifest_items") else []
    distinct = {str(Path(c["path"]).resolve()) for c in cps if c["ok"]} - {str(bdir.resolve())}

    levels = {}
    bi = b.get("items", {})
    sys_files_ok = bool(bi.get("system", {}).get("exists") and bi["system"].get("size_ok") and bi["system"].get("sha_ok")) and not b.get("simulated")
    primary_ok = sys_files_ok and all(bi[n]["ok"] for n in B3_ITEMS if n in bi)
    ncopies = (1 if sys_files_ok else 0) + len(distinct)
    r0_status = "comprovado" if primary_ok and ncopies >= 2 else ("parcial" if sys_files_ok else "não comprovado")
    levels["R0"] = {"status": r0_status, "checks": [
        _chk("backup real (não simulado)", None if "simulated" not in b else not b["simulated"]),
        _chk("item system: arquivo, tamanho e SHA-256 conferem", sys_files_ok, f"status geral do backup: {b.get('status')}, cobertura {b.get('coverage')}"),
        _chk("verdict OK (algoritmo remoto sha256sum, sem opt-in D1)", primary_ok if sys_files_ok else False,
             "" if primary_ok else "PARCIAL/FAIL pela política de hash (D1) ou item B3 não OK"),
        _chk("cópias verificadas (incluindo o original)", ncopies >= 2, f"{ncopies} cópia(s) íntegra(s); independência física do meio NÃO verificável aqui")]}
    # ---- R1
    apk = cand.get("apk")
    apk_chk = _chk("APK da candidata arquivado com SHA-256 conferido", None, "candidata sem bloco apk (não verificado)")
    if apk and apk.get("path"):
        base = bdir.resolve().parent.parent
        rel = str(apk["path"]).replace("\\", "/")
        f = base / rel
        if ".." in rel.split("/") or rel.startswith("/") or not f.is_file():
            apk_chk = _chk("APK da candidata arquivado com SHA-256 conferido", None, f"{rel}: não encontrado a partir de {base} (não verificado)")
        else:
            apk_chk = _chk("APK da candidata arquivado com SHA-256 conferido", _sha256(f) == str(apk.get("sha256", "")).lower(), rel)
    r1_status = "comprovado (instalação/atualização por ADB; HOME travado sem ADB: não verificado)"
    if apk_chk["ok"] is False:
        r1_status = "parcial (APK arquivado diverge do SHA-256 declarado: reinstalação NÃO é segura)"
    levels["R1"] = {"status": r1_status, "checks": [apk_chk]}
    # ---- R2 / R3 / R4: só pré-condições de artefato
    def files_ok(it: dict) -> bool:
        return bool(it.get("exists") and it.get("size_ok") and it.get("sha_ok"))
    have = {n: files_ok(b.get("items", {}).get(n, {})) for n in R2_ITEMS}
    levels["R2"] = {"status": "não comprovado", "checks": [
        _chk(f"artefato {n} do backup: arquivo, tamanho e SHA-256 conferem", have[n], "" if n in b.get("items", {}) else "ausente no backup") for n in R2_ITEMS] + [
        _chk("ROLLBACK.md da candidata presente", cand.get("rollback_present"), "")]}
    boot_regions = any(isinstance(r, dict) and r.get("boot_like") and r.get("included") for r in b.get("regions_outside_by_name", []))         or any("boot0" in k or "boot1" in k for k in b.get("items", {}))
    br = check_boot_regions(bdir)
    boot_regions = boot_regions or br["covered"]
    levels["R3"] = {"status": "não comprovado", "checks": [
        _chk("regiões fora do by-name (mmcblk0boot0/1, setores 16/256) cobertas", boot_regions, ("lacuna conhecida (RECOVERY_PLAN.md:63); " + br["detail"]) if not boot_regions else (br["detail"] if br["covered"] else "")),
        _chk("FEL respondendo em bancada", False, "nunca comprovado")]}
    levels["R4"] = {"status": "não comprovado", "checks": [_chk("procedimento conhecido e testado", False, "inexistente")]}
    for k, lv in levels.items():
        lv.update({kk: LEVELS[k][kk] for kk in ("name", "preconditions", "artifacts", "evidence", "stop")})

    fail, warn = [], []
    for n, it in (b.get("items") or {}).items():
        if not (it["exists"] and it["size_ok"] and it["sha_ok"]) or it["verdict"] == "FAIL":
            fail.append(f"backup:{n}")
        elif not it["ok"]:
            warn.append(f"backup:{n}: {it['verdict']} (política de hash/D1; arquivo íntegro)")
    fail += [f"backup:{p}" for p in b.get("partials", [])]
    fail += [f"copia:{c['path']}:{n}" for c in cps for n, i in c["items"].items() if not i["ok"]]
    fail += [f"copia:{c['path']}:{p}" for c in cps for p in c["problems"]]
    if cand.get("exists"):
        fail += [f"candidata:{c['check']}" for c in cand.get("checks", []) if c["ok"] is False]
        fail += [f"candidata:{p}" for p in cand.get("problems", [])]
    if apk_chk["ok"] is False:
        fail.append(f"apk:{apk_chk['detail']}")
    fail += [f"backup:{p}" for p in b.get("problems", []) if "SIMULADO" not in p]
    warn += [f"backup:{p}" for p in b.get("problems", []) if "SIMULADO" in p]
    return {"schema": SCHEMA, "read_only": True,
            "note": "valida integridade de ARQUIVOS; restauração (R2-R4) nunca foi comprovada. Nada foi escrito, nenhum comando enviado à central.",
            "backup": {k: v for k, v in b.items() if k not in ("manifest_items",)}, "copies": cps, "candidate": cand,
            "levels": levels, "fail": fail, "warnings": warn, "ok": not fail}


def format_text(r: dict) -> str:
    lines = ["# lab-check (somente leitura)", f"backup: {r['backup']['path']} — {r['backup'].get('status', 'n/d')}"
             f" (cobertura {r['backup'].get('coverage')}, recuperação: {r['backup'].get('recovery_status')})",
             f"candidata: {r['candidate']['path']} — " + ("íntegra" if r["candidate"].get("ok") else ("ausente" if not r["candidate"].get("exists") else "COM PROBLEMAS")), ""]
    for k, lv in r["levels"].items():
        lines.append(f"{k} {lv['name']}: {lv['status']}")
        lines += [f"   [{'ok' if c['ok'] else ('?' if c['ok'] is None else 'não')}] {c['check']}" + (f" — {c['detail']}" if c["detail"] else "") for c in lv["checks"]]
    lines += ["", "('não' = condição não atendida/não comprovada; só 'FALHAS' abaixo indicam artefato corrompido ou divergente)"]
    lines += [f"AVISO: {w}" for w in r.get("warnings", [])]
    lines += ["RESULTADO: " + ("sem divergência de integridade" if r["ok"] else "FALHAS: " + "; ".join(r["fail"]))]
    return "\n".join(lines)
