"""Laboratório de ROM: ciclo inventariar -> extrair -> modificar -> reconstruir -> comparar com fixtures ARTIFICIAIS.

REGRAS (ADR-001; CLAUDE.md):
  * `run_lab` NÃO aceita imagens externas: só gera as próprias fixtures (fwlib/fixtures.py) em `workdir`.
  * Nada aqui grava em dispositivo, partição ou imagem real; "reconstrói" significa produzir um arquivo de
    laboratório novo a partir de uma fixture. Habilitar reconstrução de imagem REAL exige ADR (BLOCKED_OPS permanece).
  * Nenhum checksum/assinatura é substituído; nada é declarado "boot validado".
  * Resultado determinístico (sem timestamps nem caminhos absolutos), exceto o campo `env` (depende da máquina).
"""
from __future__ import annotations

import hashlib
import json
import shutil
from pathlib import Path

from . import awimage, bootimg, detect, ext4, fixtures, fsmanifest, pathguard, sparse

SCHEMA = "308os.romlab/1"


def _sha(b: bytes) -> str:
    return hashlib.sha256(b).hexdigest()


def _fsha(p: Path) -> str:
    return _sha(p.read_bytes())


def _firmware():
    from .. import firmware   # import tardio: firmware importa fwlib
    return firmware


def _support(key: str) -> dict:
    from .. import rombuilder
    return rombuilder.FORMAT_SUPPORT[key]


# ------------------------------------------------------------------------------------------------ boot.img
def lab_boot(root: Path, version: int) -> dict:
    fw = _firmware()
    d = root / f"boot_v{version}"
    for s in ("in", "x", "out"):
        (d / s).mkdir(parents=True)
    tail = fixtures.blob("sig", 64) if version == 2 else b""   # 'assinatura' ARTIFICIAL (não é BootSignature/AVB)
    src = d / "in" / "boot.img"
    src.write_bytes(fixtures.build_bootimg(version, tail=tail))
    ident = fw.identify(src)                                   # inventariar (Firmware Explorer)
    inv = bootimg.inspect(src)
    ex = fw.extract(src, d / "x")                              # extrair
    rt = d / "out" / "roundtrip.img"
    bootimg.repack(d / "x", rt)                                # reconstruir sem modificar
    # modificar: ramdisk (blob opaco; sem cpio) + cmdline (editar cmdline_main/extra_cmdline; `repack` ignora a chave 'cmdline')
    (d / "x" / "ramdisk").write_bytes(fixtures.blob(f"ramdisk-mod{version}", 3300))
    meta = json.loads((d / "x" / "bootimg.json").read_text(encoding="utf-8"))
    meta["cmdline_main"] = meta["cmdline_main"] + " lab=modificado"
    (d / "x" / "bootimg.json").write_text(json.dumps(meta), encoding="utf-8")
    mod = d / "out" / "modified.img"
    bootimg.repack(d / "x", mod)
    new = bootimg.inspect(mod)                                 # comparar
    changed = sorted(n for n in inv["components"] if inv["components"][n] != new["components"].get(n))
    return {
        "support": _support(f"android-bootimg-v{version}")["support"],
        "fixture_sha256": inv["file_sha256"],
        "inventory": {"detected": ident["format"], "header_version": inv["header_version"], "page_size": inv["page_size"],
                      "cmdline": inv["cmdline"], "header_id": inv["header_id"], "id_matches_content": inv["id_matches_content"],
                      "components": inv["components"], "tail": inv["tail"]},
        "extract": {"files": sorted(ex["header"]["files"]), "tail_extracted": (d / "x" / "tail").exists()},
        "roundtrip_identical": rt.read_bytes() == src.read_bytes(),
        "modified": {
            "file_sha256": new["file_sha256"], "changed_components": changed, "cmdline": new["cmdline"],
            "header_id_unchanged": new["header_id"] == inv["header_id"],       # repack preserva o id do original
            "id_matches_content": new["id_matches_content"],                  # False: id ficou DESATUALIZADO (nada recalculado/substituído)
            "recomputed_id_aosp": new["recomputed_id_aosp"],
            "tail_preserved": new["tail"] == inv["tail"],
            "note": "tail/assinatura preservado byte a byte mas NÃO revalidado: qualquer alteração o invalida. Chaves não substituídas; boot NÃO validado.",
        },
    }


def lab_boot_unsupported(root: Path) -> dict:
    fw = _firmware()
    d = root / "boot_unsupported"
    d.mkdir(parents=True)
    v3 = d / "boot_v3.img"
    v3.write_bytes(fixtures.build_bootimg_v3())
    vb = d / "vendor_boot.img"
    vb.write_bytes(b"VNDRBOOT" + bytes(4088))
    r3, rb = fw.identify(v3), fw.identify(vb)
    try:
        fw.extract(vb, d / "xvb")
        vb_extract = "extraiu (inesperado)"
    except ValueError as ex:
        vb_extract = str(ex)
    return {
        "android-bootimg-v3+": {"support": _support("android-bootimg-v3+")["support"], "detected": r3["format"],
                                "parse_error": r3.get("error"), "fixture_sha256": _fsha(v3)},
        "android-vendor-bootimg": {"support": _support("android-vendor-bootimg")["support"], "detected": rb["format"],
                                   "extract_error": vb_extract, "fixture_sha256": _fsha(vb)},
    }


# ------------------------------------------------------------------------------------------------ sparse
def lab_sparse(root: Path) -> dict:
    fw = _firmware()
    d = root / "sparse"
    d.mkdir(parents=True)
    sp, raw = fixtures.build_sparse()
    src = d / "system.sparse.img"
    src.write_bytes(sp)
    ident = fw.identify(src)
    ex = fw.extract(src, d)                                    # sparse -> raw
    raw_p = Path(ex["out"])
    rt = d / "roundtrip.sparse.img"
    sparse.raw_to_sparse(raw_p, rt)                            # reconstruir sem modificar
    mod_raw = bytearray(raw)
    mod_raw[10] ^= 0xFF                                        # bloco 0 (RAW)
    mod_raw[4096:3 * 4096] = (0x01010101).to_bytes(4, "little") * (2 * 4096 // 4)   # blocos 1-2 (FILL)
    mraw = d / "modified.raw.img"
    mraw.write_bytes(bytes(mod_raw))
    msp = d / "modified.sparse.img"
    sparse.raw_to_sparse(mraw, msp)                            # reconstruir modificado
    back = d / "modified.back.raw.img"
    sparse.sparse_to_raw(msp, back)
    cmp_ = fw.compare_images(raw_p, mraw, block=4096)
    return {
        "support": _support("android-sparse")["support"],
        "fixture_sha256": _sha(sp), "raw_sha256": _sha(raw),
        "inventory": {"detected": ident["format"], "blk_sz": ident["sparse"]["blk_sz"], "total_blks": ident["sparse"]["total_blks"],
                      "total_chunks": ident["sparse"]["total_chunks"], "raw_size": ident["sparse"]["raw_size"]},
        "extract": {"raw_matches_expected": raw_p.read_bytes() == raw},
        "roundtrip_sparse_identical": rt.read_bytes() == sp,       # depende da escolha de chunks; não é garantia geral
        "modified": {"sparse_sha256": _fsha(msp), "raw_sha256": _fsha(mraw), "sparse_to_raw_matches": back.read_bytes() == mraw.read_bytes(),
                     "different_blocks_4k": cmp_["different_blocks"], "first_blocks": cmp_["first_blocks"]},
        "checksums": "sem CRC32 de arquivo (campo crc do cabeçalho = 0); nenhum checksum a preservar nesta fixture",
    }


# ------------------------------------------------------------------------------------------------ ext4
def lab_ext4(root: Path) -> dict:
    fw = _firmware()
    d = root / "ext4"
    d.mkdir(parents=True)
    data = fixtures.build_ext4_stub()
    a = d / "stub.ext4.img"
    a.write_bytes(data)
    ident = fw.identify(a)
    try:
        fw.extract(a, d / "x")
        ext = "extraiu (inesperado)"
    except ValueError as ex:
        ext = str(ex)
    b1 = bytearray(data)
    b1[9000] ^= 0xFF                                           # bloco de dados
    b1p = d / "data_changed.ext4.img"
    b1p.write_bytes(bytes(b1))
    b2 = bytearray(data)
    b2[1024 + 120:1024 + 128] = b"RENAMED\0"                   # rótulo no superblock
    b2p = d / "label_changed.ext4.img"
    b2p.write_bytes(bytes(b2))
    sa, sb = ext4.read_superblock(a), ext4.read_superblock(b2p)
    return {
        "support": _support("ext4")["support"],
        "fixture_sha256": _sha(data),
        "inventory": {"detected": ident["format"], "superblock": ident["ext4"]},
        "extract": {"supported": False, "error": ext},
        "rebuild": {"attempted": False, "reason": "make_ext4fs/e2fsdroid + contextos SELinux não implementados (WSL); inspeção apenas"},
        "compare": {"data_changed_blocks_4k": fw.compare_images(a, b1p, block=4096)["different_blocks"],
                    "label_changed": {"a": sa["volume_name"], "b": sb["volume_name"]},
                    "superblock_changed_fields": sorted(k for k in sa if sa[k] != sb[k])},
        "checksums": "metadata_csum=" + str(sa["metadata_csum"]) + " (somente flag lida do superblock; checksums internos NÃO verificados)",
    }


# ------------------------------------------------------------------------------------------------ IMAGEWTY
def lab_imagewty(root: Path) -> dict:
    fw = _firmware()
    d = root / "imagewty"
    d.mkdir(parents=True)
    a, b = d / "a.img", d / "b_modified_boot.img"
    fixtures.build_imagewty(a)
    fixtures.build_imagewty(b, modified=True)                  # imagem B artificial (NÃO é reconstrução)
    ident = fw.identify(a)
    ex_a = fw.extract(a, d / "xa")
    fw.extract(b, d / "xb")
    entries = []
    for e in ex_a["files"]:
        p = d / "xa" / e["extracted_as"]
        entries.append({"subtype": e["subtype"], "maintype": e["maintype"], "length": e["original_length"], "sha256": _fsha(p),
                        "detected": detect.detect_file(p)["format"]})
    boot_entry = d / "xa" / "BOOT_00000000"
    cmp_ = fw.compare_dirs(d / "xa", d / "xb")
    enc = d / "encrypted.img"
    enc.write_bytes(fixtures.build_imagewty_encrypted())
    enc_info = awimage.parse(enc)
    try:
        awimage.extract(enc, d / "xe")
        enc_extract = "extraiu (inesperado)"
    except ValueError as ex:
        enc_extract = str(ex)
    return {
        "allwinner-imagewty": {
            "support": _support("allwinner-imagewty")["support"],
            "fixture_sha256": _fsha(a), "fixture_b_sha256": _fsha(b),
            "inventory": {"detected": ident["format"], "num_files": ident["imagewty"]["num_files"], "header_version": ident["imagewty"]["header_version"],
                          "entries": entries, "boot_entry_inspect": {k: bootimg.inspect(boot_entry)[k] for k in ("header_version", "id_matches_content", "tail")}},
            "extract": {"entries_ok": sorted(e["extracted_as"] for e in ex_a["files"] if e["status"] == "ok")},
            "rebuild": {"attempted": False, "reason": "rebuild_imagewty permanece em BLOCKED_OPS; layout real não validado"},
            "compare": {"changed_entries": [c["path"] for c in cmp_["changed"]], "identical_entries": cmp_["identical"]},
            "checksums": "NÃO VERIFICADO: o parser não lê nenhum campo de checksum/verify da IMAGEWTY; os sha256 acima são calculados pelo laboratório, não são checksums da imagem",
        },
        "allwinner-imagewty-encrypted": {
            "support": _support("allwinner-imagewty-encrypted")["support"], "fixture_sha256": _fsha(enc),
            "detected_by_magic": detect.detect_file(enc)["format"],   # 'unknown': magic ausente em claro
            "parse": {"encrypted": enc_info["encrypted"]}, "extract_error": enc_extract,
        },
    }


# ------------------------------------------------------------------------------------------------ diretório extraído + overlay
def lab_directory(root: Path) -> dict:
    from .. import rombuilder as rb
    from . import required
    d = root / "directory"
    base = d / "base"
    base.mkdir(parents=True)
    inv = fixtures.build_system_tree(base)
    art = d / "art"
    (art / "assets" / "icons").mkdir(parents=True)
    shell_apk = art / "Os308Shell.apk"
    shell_apk.write_bytes(b"PK\x03\x04lab-apk:br.os308.shell")
    anim = art / "bootanimation.zip"
    anim.write_bytes(b"PK\x03\x04lab-bootanimation")
    (art / "assets" / "logo.txt").write_bytes(b"308 OS\n")
    (art / "assets" / "icons" / "i.bin").write_bytes(fixtures.blob("icon", 32))
    extra = art / "Extra.apk"
    extra.write_bytes(b"PK\x03\x04lab-apk:br.os308.extra")
    before = fsmanifest.build(base)
    ov = rb.Overlay("lab-overlay", str(base), [
        {"kind": "launcher", "name": "Os308Shell", "package": "br.os308.shell", "src": str(shell_apk),
         "meta": {"mode": "0644", "uid": 0, "gid": 0, "selinux_context": "u:object_r:system_file:s0"}},
        {"kind": "bootanimation", "src": str(anim)},
        {"kind": "assets", "src": str(art / "assets"), "to": "system/media/308os"},
        {"kind": "app", "name": "Extra", "package": "br.os308.extra", "src": str(extra), "meta": {"mode": "0640", "uid": 1000, "gid": 1000}},
        {"kind": "remove_app", "package": "com.example.junk", "apk_path": "/" + inv["com.example.junk"], "evidence": "fixture: pacote dispensável artificial"},
    ], inv)
    v = rb.validate_overlay(ov)
    man = rb.apply_overlay(ov, d / "work")
    after = fsmanifest.build(d / "work")
    df = fsmanifest.diff(before, after)
    new_apk = "system/priv-app/Os308Shell/Os308Shell.apk"
    sym = before.get("system/bin/helper-link", {})
    refused = lab_overlay_refusals(d, base, inv, shell_apk)
    return {
        "support": _support("directory")["support"],
        "env": fsmanifest.probe_support(),
        "overlay": {"validate_ok": v["ok"], "warnings": v["warnings"], "changes": len(man["changes"]),
                    "required_preserved": len(man["required_components"]["preserved"]),
                    "required_unverified": len(man["required_components"]["unverified_no_inventory"])},
        "diff": {"added": df["added"], "removed": df["removed"], "content_changed": df["content_changed"],
                 "meta_changed": df["meta_changed"]},
        "metadata": {
            "new_apk": {k: after[new_apk].get(k) for k in ("mode", "uid", "gid", "selinux", "meta_source")},
            "extra_app": {k: after["system/app/Extra/Extra.apk"].get(k) for k in ("mode", "uid", "gid")},
            "untouched_helper": {k: after["system/bin/helper"].get(k) for k in ("mode", "uid", "gid", "xattrs")},
            "symlink": {"entry": {k: sym.get(k) for k in ("type", "link", "declared_only")},
                        "preserved": after.get("system/bin/helper-link", {}).get("link") == sym.get("link")},
        },
        "refusals": refused,
        "required_count": len(required.REQUIRED_PACKAGES),
    }


def lab_overlay_refusals(d: Path, base: Path, inv: dict, apk: Path) -> list[dict]:
    """Cada caso DEVE ser recusado por `validate_overlay` (e nada é criado)."""
    from .. import rombuilder as rb
    assets = str(apk.parent / "assets")
    cases = {
        "remove componente NWD obrigatório (pacote)": {"kind": "remove_app", "package": "com.nwd.backcar", "evidence": "x"},
        "remove launcher original (com.android.launcher)": {"kind": "remove_app", "package": "com.android.launcher", "evidence": "x"},
        "remove framework (pacote android)": {"kind": "remove_app", "package": "android", "evidence": "x"},
        "pacote inócuo apontando para APK obrigatório": {"kind": "remove_app", "package": "com.example.junk", "evidence": "x",
                                                         "apk_path": "/" + inv["com.nwd.kernel"]},
        "remove arquivo de system/framework": {"kind": "remove_app", "package": "com.example.junk", "evidence": "x",
                                               "apk_path": "/system/framework/services.jar"},
        "remove sem evidência": {"kind": "remove_app", "package": "com.example.junk"},
        "launcher substitui com.android.launcher": {"kind": "launcher", "name": "Os308Shell", "package": "com.android.launcher", "src": str(apk)},
        "app sobrescreve APK obrigatório (mesmo caminho)": {"kind": "app", "name": "Lab00", "package": "br.x", "src": str(apk)},
        "assets escrevem em system/framework": {"kind": "assets", "src": assets, "to": "system/framework"},
        "destino com .. escapando da raiz": {"kind": "assets", "src": assets, "to": "../../fora"},
        "setuid em overlay": {"kind": "app", "name": "Suid", "package": "br.x", "src": str(apk), "meta": {"mode": "4755"}},
    }
    out = []
    for name, comp in cases.items():
        r = rb.validate_overlay(rb.Overlay("refusal", str(base), [comp], inv))
        out.append({"case": name, "refused": not r["ok"], "error": (r["errors"] or [""])[0]})
    return out


def run_lab(workdir: str | Path) -> dict:
    pathguard.check_output(workdir, need_bytes=64 << 20)
    root = Path(workdir)
    if root.exists() and any(root.iterdir()):
        raise FileExistsError(f"workdir do laboratório precisa estar vazio: {root}")
    root.mkdir(parents=True, exist_ok=True)
    fm = {}
    for v in (0, 1, 2):
        fm[f"android-bootimg-v{v}"] = lab_boot(root, v)
    fm.update(lab_boot_unsupported(root))
    fm["android-sparse"] = lab_sparse(root)
    fm["ext4"] = lab_ext4(root)
    fm.update(lab_imagewty(root))
    fm["directory"] = lab_directory(root)
    fixtures_sha = {
        k: v["fixture_sha256"] for k, v in fm.items() if "fixture_sha256" in v
    }
    return {"schema": SCHEMA, "synthetic": True, "real_images": False, "formats": fm, "fixtures_sha256": fixtures_sha,
            "limits": "fixtures artificiais; nenhuma imagem real; nenhum boot validado; nenhuma chave/assinatura substituída"}


def cleanup(workdir: str | Path) -> None:
    shutil.rmtree(workdir, ignore_errors=True)
