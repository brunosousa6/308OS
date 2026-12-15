"""BT01/BT02 (ROM09 nativeexp): reexecuta a emulacao real (C1..C7) sobre original e candidato, gera o candidato
`firmware/modified/rom09-nativeexp/gocsdk_xr829` com o CONSTRUTOR EXISTENTE (emulate_104f0.patched: 30 bytes em VA/offset 0x104f6)
e escreve o relatorio BEFORE/AFTER ao lado dele (fora do Git).

SIMULADO / ARM_EMULATED: funcao isolada emulada; nao e o daemon, nem a central, nem campo. NAO e BT_PATCH_PROVEN.
Nao ha byte cosmetico: o candidato tem exatamente os bytes do passe duplo de BT_ROOT_CAUSE.md 9.5 (mesmo sha do artefato de lab).
Nao toca imagem, dispositivo ou rede. Uso (venv com unicorn+pyelftools):
  python -I tools/re/gocsdk/build_nativeexp_candidate.py [--orig <gocsdk_xr829>] [--out-dir firmware/modified/rom09-nativeexp]
"""
import argparse
import hashlib
import importlib.util
import json
import os
import sys
import time

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(os.path.dirname(HERE)))
DEFAULT_ORIG = os.path.join(ROOT, "firmware", "extracted", "S212101", "system", "bin", "gocsdk_xr829")
DEFAULT_OUT = os.path.join(ROOT, "firmware", "modified", "rom09-nativeexp")
NAME = "gocsdk_xr829"
EXPECTED_NEW = "13d8414120ec3929aa8a1d6e72da619e7cd2d10f023e246d987d75c9668d20db"


def _load(path, name):
    spec = importlib.util.spec_from_file_location(name, path)
    m = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(m)
    return m


def sha(b):
    return hashlib.sha256(b).hexdigest()


def build_report(orig_path, out_dir):
    emu = _load(os.path.join(HERE, "emulate_104f0.py"), "emulate_104f0")
    sys.path.insert(0, os.path.join(ROOT, "rom"))
    import inject_plan  # noqa: E402  (parser ELF so stdlib)
    with open(orig_path, "rb") as f:
        orig = f.read()
    segs, off = emu.check_original(orig)           # sha do original + bytes "antes" conferidos (ValueError se divergir)
    cand, off2 = emu.patched(orig)
    assert off == off2 == 0x104F6
    diff = [i for i in range(len(orig)) if orig[i] != cand[i]]
    window = range(off, off + 30)
    # reversao: reaplicar ORIG30 sobre o candidato tem de devolver o original byte a byte
    rev = bytearray(cand)
    rev[off:off + 30] = emu.ORIG30
    # idempotencia: reaplicar PATCH30 sobre o candidato nao muda nada
    again = bytearray(cand)
    again[off:off + 30] = emu.PATCH30
    rows, ok_all = emu.run_all(orig, cand)
    cases = []
    for cid, desc, spp, ro, rp, eo, ep, good in rows:
        cases.append({"id": cid, "desc": desc, "spp_num": spp, "orig_closes": ro.closes, "patch_closes": rp.closes,
                      "expected_orig": eo, "expected_patch": ep, "regs_ok_orig": ro.regs_ok, "regs_ok_patch": rp.regs_ok,
                      "bad_writes_orig": ro.bad_writes, "bad_writes_patch": rp.bad_writes, "ok": bool(good)})
    oe, ne = inject_plan.parse_elf32_arm(orig), inject_plan.parse_elf32_arm(cand)
    rel = emu.relocs_in_window(orig, 0x104F0, 0x10598)
    rep = {
        "schema": "308os-nativeexp-bt-report/1",
        "generated_utc": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        "evidence_class": "ARM_EMULATED",
        "hardware_field_proven": False,
        "BT_PATCH_PROVEN": 0,
        "tool": "tools/re/gocsdk/build_nativeexp_candidate.py (usa emulate_104f0.patched)",
        "original": {"path": os.path.relpath(orig_path, ROOT).replace("\\", "/"), "sha256": sha(orig), "size": len(orig)},
        "candidate": {"path": f"firmware/modified/rom09-nativeexp/{NAME}", "sha256": sha(cand), "size": len(cand)},
        "same_size": len(orig) == len(cand),
        "patch_window": {"va": hex(emu.PATCH_VA), "file_offset": hex(off), "length": 30, "last_byte": hex(off + 29),
                         "before_hex": emu.ORIG30.hex(), "after_hex": emu.PATCH30.hex(),
                         "bytes_differing_in_window": len(diff), "first_diff": hex(diff[0]), "last_diff": hex(diff[-1]),
                         "diff_outside_window": [hex(i) for i in diff if i not in window]},
        "reverse_patch_to_original_sha256": sha(bytes(rev)),
        "reverse_matches_original": bytes(rev) == orig,
        "idempotent_reapply": bytes(again) == cand,
        "elf": {"interp_equal": oe["interp"] == ne["interp"], "needed_equal": oe["needed"] == ne["needed"], "interp": ne["interp"],
                "needed": ne["needed"]},
        "relocs_in_0x104f0_0x10598": rel,
        "emulation": {"engine": "unicorn ARM Thumb (codigo real de sub_104f0)", "cases": cases, "all_ok": bool(ok_all),
                      "note": "funcao isolada, sem threads/corrida; nao e o daemon rodando"},
    }
    problems = []
    if rep["candidate"]["sha256"] != EXPECTED_NEW:
        problems.append(f"sha do candidato {rep['candidate']['sha256']} != esperado {EXPECTED_NEW}")
    if rep["patch_window"]["diff_outside_window"]:
        problems.append("diferenca fora da janela")
    if not (rep["same_size"] and rep["reverse_matches_original"] and rep["idempotent_reapply"] and rep["elf"]["interp_equal"]
            and rep["elf"]["needed_equal"] and not rel and ok_all):
        problems.append("verificacao reprovada (tamanho/reversao/idempotencia/ELF/relocs/emulacao)")
    return rep, cand, problems


def main(argv=None):
    ap = argparse.ArgumentParser()
    ap.add_argument("--orig", default=DEFAULT_ORIG)
    ap.add_argument("--out-dir", default=DEFAULT_OUT)
    a = ap.parse_args(argv)
    out_dir = os.path.abspath(a.out_dir)
    if os.path.islink(out_dir):
        raise SystemExit(f"out-dir e symlink: {out_dir}")
    rep, cand, problems = build_report(a.orig, out_dir)
    if problems:
        for p in problems:
            print("FALHOU:", p, file=sys.stderr)
        return 1
    os.makedirs(out_dir, exist_ok=True)
    dst = os.path.join(out_dir, NAME)
    if os.path.islink(dst):
        raise SystemExit(f"destino e symlink: {dst}")
    part = dst + ".part"
    with open(part, "wb") as f:
        f.write(cand)
    os.replace(part, dst)
    with open(dst, "rb") as f:
        assert sha(f.read()) == rep["candidate"]["sha256"]       # releitura do que foi gravado
    with open(dst + ".sha256", "w", newline="\n") as f:
        f.write("%s *%s\n" % (rep["candidate"]["sha256"], NAME))
    with open(os.path.join(out_dir, "BT_REPORT.json"), "w", encoding="utf-8", newline="\n") as f:
        json.dump(rep, f, indent=2, ensure_ascii=False)
        f.write("\n")
    pw = rep["patch_window"]
    print("original  %s (%d B)" % (rep["original"]["sha256"], rep["original"]["size"]))
    print("candidato %s (%d B) -> %s" % (rep["candidate"]["sha256"], rep["candidate"]["size"], dst))
    print("janela    VA/offset %s..%s (30 B); diferem %d; fora da janela: %s" % (pw["file_offset"], pw["last_byte"], pw["bytes_differing_in_window"], pw["diff_outside_window"] or "nenhum"))
    print("antes     %s\ndepois    %s" % (pw["before_hex"], pw["after_hex"]))
    print("reversao candidato->original sha=%s (%s)" % (rep["reverse_patch_to_original_sha256"], "OK" if rep["reverse_matches_original"] else "FALHOU"))
    print("emulacao  C1..C7 %d casos: %s (ARM_EMULATED, NAO e prova de campo)" % (len(rep["emulation"]["cases"]), "TODOS OK" if rep["emulation"]["all_ok"] else "FALHAS"))
    return 0


if __name__ == "__main__":
    sys.exit(main())
