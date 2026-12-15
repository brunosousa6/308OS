#!/usr/bin/env python3
"""Controle negativo de PLANO da ROM 0.9 (sem imagem, sem WSL, sem APK real). OFFLINE.

Cada caso monta uma receita/entrada sintética (ELF e árvore falsos em tempdir) e exige que a validação ABORTE (SystemExit != 0).
Um caso que NÃO aborta reprova o controle (exit 1). Chamado por `python3 rom/recipe_guard_09.py negative` (rom/negative_control_09.sh)
e pelo teste tests/test_rom09_recipes.py (mesma função: o .sh e o unittest provam a mesma coisa).
Dado sintético: nada aqui é binário real da central; KNOWN_BASES é trocado só dentro do processo, só para o ELF falso.
"""
import copy
import hashlib
import json
import os
import struct
import sys
import tempfile
from unittest import mock

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
sys.path.insert(0, HERE)
import inject_plan as ip  # noqa: E402
import nativeexp_approval as NX  # noqa: E402
import recipe_guard_09 as G  # noqa: E402

TARGET = ip.RSB_ALLOWLIST[0]


def sha(b):
    return hashlib.sha256(b).hexdigest()


def make_elf(machine=40, ei_class=1, ei_data=1, interp="/system/bin/linker", needed=("libc.so", "libm.so"), extra=b""):
    """ELF32 LE mínimo e SINTÉTICO (ehdr + LOAD/INTERP/DYNAMIC). Só para teste do validador."""
    interp_b = interp.encode() + b"\0"
    strtab, offs = b"\0", []
    for n in needed:
        offs.append(len(strtab))
        strtab += n.encode() + b"\0"
    off_interp = 52 + 3 * 32
    off_str = off_interp + len(interp_b)
    off_dyn = (off_str + len(strtab) + 3) & ~3
    dyn = b"".join(struct.pack("<iI", 1, o) for o in offs) + struct.pack("<iI", 5, off_str) + struct.pack("<iI", 0, 0)
    total = off_dyn + len(dyn) + len(extra)
    ident = b"\x7fELF" + bytes([ei_class, ei_data, 1]) + b"\0" * 9
    ehdr = ident + struct.pack("<HHIIIIIHHHHHH", 3, machine, 1, 0, 52, 0, 0, 52, 32, 3, 40, 0, 0)
    ph = (struct.pack("<8I", 1, 0, 0, 0, total, total, 5, 0x1000)
          + struct.pack("<8I", 3, off_interp, off_interp, off_interp, len(interp_b), len(interp_b), 4, 1)
          + struct.pack("<8I", 2, off_dyn, off_dyn, off_dyn, len(dyn), len(dyn), 6, 4))
    blob = ehdr + ph + interp_b + strtab
    return blob + b"\0" * (off_dyn - len(blob)) + dyn + extra


class Fx:
    """Fixture em tempdir: árvore original falsa, binário novo, manifesto válido e receita-modelo com a op."""

    def __init__(self, d):
        self.d = d
        self.orig = make_elf(extra=b"ORIG-CODE")
        self.new = make_elf(extra=b"NEW-CODE!!")
        os.makedirs(os.path.join(d, "tree", "system", "bin"))
        for rel, b in (("tree/" + TARGET, self.orig), ("new.bin", self.new), ("a.apk", b"apk")):
            with open(os.path.join(d, rel), "wb") as f:
                f.write(b)
        self.manifest({"BT_PATCH_PROVEN": 1, "evidence": ["sintético (teste)"], "new_sha256": sha(self.new)})

    def manifest(self, man):
        raw = json.dumps(man).encode()
        with open(os.path.join(self.d, "man.json"), "wb") as f:
            f.write(raw)
        self.man_sha = sha(raw)

    def op(self, **kw):
        o = {"op": "replace_system_binary", "path": TARGET, "src_sha256": sha(self.orig), "orig_tree": os.path.join(self.d, "tree"),
             "new_file": os.path.join(self.d, "new.bin"), "new_sha256": sha(self.new), "max_bytes": 4096,
             "meta": {"mode": "0755", "uid": 0, "gid": 2000}, "orig_meta": {"mode": "0755", "uid": 0, "gid": 2000},
             "selinux_label": "u:object_r:system_file:s0", "orig_selinux_label": "u:object_r:system_file:s0",
             "evidence_manifest": os.path.join(self.d, "man.json"), "evidence_manifest_sha256": self.man_sha}
        o.update(kw)
        return o

    def recipe(self, *extra_ops, op=None):
        return {"name": "t", "image": {"orig_sha256": "00" * 32, "output": "o.img"},
                "operations": [
                    {"op": "add_app", "name": "Os308Shell", "package": "br.os308.shell", "priv": False,
                     "src": os.path.join(self.d, "a.apk"), "sha256": sha(b"apk"), "meta": {"mode": "0644", "uid": 0, "gid": 0}},
                    {"op": "set_prop", "key": "persist.nwd.launcher.default", "value": "br.os308.shell"},
                    op or self.op(), *extra_ops]}

    def plan(self, rec, enable=True):
        f = os.path.join(self.d, "r.json")
        with open(f, "w", encoding="utf-8") as fh:
            json.dump(rec, fh)
        w = os.path.join(self.d, "w")
        with mock.patch.dict(ip.KNOWN_BASES, {TARGET: sha(self.orig)}):
            r = ip.plan(f, ROOT, w, (), enable)
        return r


def _aborts(fn):
    """(abortou?, mensagem). Abortar = SystemExit com código != 0/None."""
    try:
        fn()
    except SystemExit as e:
        return e.code not in (0, None), str(e.code)[:110]
    return False, "executou sem abortar"


def cases():
    """Gera (nome, abortou, mensagem). Tudo em tempdir descartável."""
    import make_recipe_09 as mr
    out = []

    def add(name, fn):
        ok, msg = _aborts(fn)
        out.append((name, ok, msg))

    with tempfile.TemporaryDirectory() as t:
        n = [0]

        def fx():
            n[0] += 1
            p = os.path.join(t, f"f{n[0]}")
            os.makedirs(p)
            return Fx(p)

        f = fx()
        add("sanidade: op desligada por padrão", lambda: f.plan(f.recipe(), enable=False))
        f = fx()
        add("hash de base errado (src_sha256 != base conhecida)", lambda: f.plan(f.recipe(op=f.op(src_sha256="11" * 32))))
        f = fx()
        add("base real: binário da árvore diverge do hash declarado", lambda: ip.plan(
            _w(f, f.recipe(op=f.op(src_sha256=G.BASE_GOCSDK_SHA))), ROOT, os.path.join(f.d, "w"), (), True))
        for p in ("system/bin/su", "system/bin/sh", "system/xbin/su", "system/bin/gocsdk_xr829x", "system/lib/libc.so", "system/framework/framework.jar"):
            f = fx()
            add(f"arquivo fora da allowlist ({p})", lambda f=f, p=p: f.plan(f.recipe(op=f.op(path=p))))
        f = fx()
        add("add_file em system/bin (fora de system/etc/)", lambda: f.plan(f.recipe({
            "op": "add_file", "src": os.path.join(f.d, "a.apk"), "to": "system/bin/gocsdk_xr829", "sha256": sha(b"apk"), "meta": {"mode": "0755"}},
            op=f.op())))
        for nome, kw in (("ELF x86 (e_machine=3)", dict(machine=3)), ("ELF ARM64 (e_machine=183, classe 64)", dict(machine=183, ei_class=2)),
                         ("ELF ARM big-endian", dict(ei_data=2)), ("ELF 64 bits", dict(ei_class=2))):
            f = fx()
            bad = make_elf(extra=b"NEW-CODE!!", **kw)
            with open(os.path.join(f.d, "new.bin"), "wb") as fh:
                fh.write(bad)
            f.manifest({"BT_PATCH_PROVEN": 1, "evidence": ["x"], "new_sha256": sha(bad)})
            add(nome, lambda f=f, bad=bad: f.plan(f.recipe(op=f.op(new_sha256=sha(bad), evidence_manifest_sha256=f.man_sha))))
        f = fx()
        add("remover com.nwd.audioset via receita", lambda: f.plan(f.recipe({
            "op": "remove_app", "package": "com.nwd.audioset", "mode": "disable", "evidence": "x", "reversal": "pm enable",
            "apk_path": "system/app/AudioSet/AudioSet.apk"})))
        f = fx()
        add("remover com.nwd.setting.service via receita", lambda: f.plan(f.recipe({
            "op": "remove_app", "package": "com.nwd.setting.service", "mode": "disable", "evidence": "x", "reversal": "pm enable",
            "apk_path": "system/priv-app/SettingService/SettingService.apk"})))
        for alvo in ("boot.img", "recovery.img", "env.img", "carconfig", "system/etc/init.rc", "system/framework/framework.jar", "/dev/block/mcu"):
            f = fx()
            add(f"alvo proibido no plano ({alvo})", lambda f=f, alvo=alvo: f.plan(f.recipe({"op": "add_file", "target": alvo})))
        for alvo in ("system/etc/recovery-resource.dat", "system/etc/init.nwd.rc"):
            f = fx()
            add(f"add_file em alvo de recuperação/init ({alvo})", lambda f=f, alvo=alvo: f.plan(f.recipe({
                "op": "add_file", "src": os.path.join(f.d, "a.apk"), "to": alvo, "sha256": sha(b"apk"), "meta": {"mode": "0644"}})))
        # guarda 0.9 (receitas sem imagem): remove_app e alvo inválido
        base = _recipe_ok()
        r = copy.deepcopy(base)
        r["operations"].append({"op": "remove_app", "package": "com.nwd.audioset", "mode": "disable", "evidence": "x", "reversal": "x",
                                "apk_path": "system/app/A/A.apk"})
        add("guarda 0.9: remove_app (audioset) na receita", lambda: _need(G.guard(r, "build")))
        r = copy.deepcopy(base)
        r["image"]["orig_sha256"] = "00" * 32
        add("guarda 0.9: hash de base errado na receita", lambda: _need(G.guard(r, "build")))
        r = copy.deepcopy(base)
        r["operations"][0]["versionCode"] = 49
        add("guarda 0.9: APK vc49 (< vc50)", lambda: _need(G.guard(r, "build")))
        # variante native sem manifesto válido
        add("native sem manifesto", lambda: mr.recipe("backups/apk/inexistente.apk", "308os-7.1-0.9-native", "native", None))
        for nome, man in (("native com BT_PATCH_PROVEN=0", {"BT_PATCH_PROVEN": 0, "evidence": ["x"], "new_sha256": "ab" * 32, "new_file": "x"}),
                          ("native com BT_PATCH_PROVEN=true (booleano)", {"BT_PATCH_PROVEN": True, "evidence": ["x"], "new_sha256": "ab" * 32, "new_file": "x"}),
                          ("native sem BT_PATCH_PROVEN", {"evidence": ["x"], "new_sha256": "ab" * 32, "new_file": "x"}),
                          ("native com evidence vazia", {"BT_PATCH_PROVEN": 1, "evidence": [], "new_sha256": "ab" * 32, "new_file": "x"})):
            p = os.path.join(t, "m.json")
            with open(p, "w", encoding="utf-8") as fh:
                json.dump(man, fh)
            add(nome, lambda p=p: mr.load_evidence(p))
        # variante nativeexp (EXPERIMENTO; ARM_EMULATED): aprovação inválida/ausente e uso sem seleção explícita (dado sintético; constantes reais)
        for nome, kw in (("BT_PATCH_PROVEN=1 falsificado", {"BT_PATCH_PROVEN": 1}), ("BT_PATCH_PROVEN=true", {"BT_PATCH_PROVEN": True}),
                         ("hardware_field_proven=true", {"hardware_field_proven": True}), ("evidence_class de campo", {"evidence_class": "FIELD_PROVEN"}),
                         ("outro sha novo", {"new_sha256": "ab" * 32}), ("outra base", {"original_sha256": "cd" * 32}),
                         ("outro offset da janela", {"patch_window_offset_hex": "0x10500..0x1051d"}),
                         ("candidato sob firmware/lab", {"candidate_file": "firmware/lab/rom09/gocsdk_xr829.dualpass"}),
                         ("install_experimental=false", {"install_experimental": False})):
            add("nativeexp: " + nome, lambda kw=kw: _need(NX.approval_problems(_nx_man(**kw))))
        add("nativeexp: JSON da aprovação inexistente", lambda: _need(NX.read_approval(os.path.join(t, "nao-existe.json"))[2]))
        add("nativeexp sem --approval-manifest", lambda: mr.recipe("backups/apk/inexistente.apk", "308os-7.1-0.9-nativeexp", "nativeexp", None, None))
        add("--approval-manifest em variante compat", lambda: mr.recipe("backups/apk/inexistente.apk", "308os-7.1-0.9-compat", "compat", None, "rom/x.json"))
        nxr = copy.deepcopy(base)
        nxr.update(name="308os-7.1-0.9-nativeexp")
        nxr["image"]["build_dir"] = "firmware/builds/308os-7.1-0.9-nativeexp"
        nxr["operations"][3]["value"] = G.LABELS["nativeexp"]
        add("nativeexp em build sem seleção explícita (guarda)", lambda: _need(G.guard(nxr, "build")))
        add("nativeexp em staging sem seleção explícita (guarda)", lambda: _need(G.guard(nxr, "stage")))
        add("contexto nativeexp com receita compat", lambda: _need(G.guard(base, "build_nativeexp", approval="rom/rom09_nativeexp_approval.json")))
        nxc = copy.deepcopy(base)
        nxc["operations"].append({"op": "replace_system_binary", "path": TARGET, "variant": "nativeexp", "experimental": True})
        add("op nativeexp dentro de receita compat", lambda: _need(G.guard(nxc, "build")))
        f = fx()
        add("plano nativeexp sem --nativeexp-approved (variável de ambiente não habilita)",
            lambda: f.plan(f.recipe(op={"op": "replace_system_binary", "variant": "nativeexp"}), enable=True))
        # variante lab em build e em staging
        lab = copy.deepcopy(base)
        lab.update({"name": "308os-7.1-0.9-lab", "lab_only": True, "install": False})
        lab["image"]["build_dir"] = "firmware/builds/308os-7.1-0.9-lab"
        r = copy.deepcopy(base)
        r["operations"].append({"op": "add_file", "src": "x", "to": "system/etc/init.nwd.rc"})
        add("guarda 0.9: add_file init*.rc", lambda: _need(G.guard(r, "build")))
        r = copy.deepcopy(base)
        r["operations"].append({"op": "add_file", "src": "x", "to": "system/bin/gocsdk_xr829"})
        add("guarda 0.9: add_file em system/bin", lambda: _need(G.guard(r, "build")))
        add("lab em build (guarda)", lambda: _need(G.guard(lab, "build")))
        add("lab em staging (guarda)", lambda: _need(G.guard(lab, "stage")))
        lab2 = copy.deepcopy(base)                 # lab disfarçada de compat: só a marca lab_only no op já basta
        lab2["operations"].append({"op": "replace_system_binary", "path": TARGET, "lab_only": True, "install": False})
        add("lab disfarçada (op lab_only dentro de receita compat) em staging", lambda: _need(G.guard(lab2, "stage")))
        stage = _load_stage()
        bd = os.path.join(t, "bd")
        os.makedirs(bd)
        with open(os.path.join(bd, "recipe.json"), "w", encoding="utf-8") as fh:
            json.dump(lab, fh)
        add("lab em staging (stage_09.approved_recipe)", lambda: stage.approved_recipe(bd))
    return out




def _nx_man(**kw):
    m = {"schema": NX.SCHEMA, "release_variant": "nativeexp", "approval_id": "NATIVEEXP-NEG-01", "EXPERIMENTAL_APPROVED": 1,
         "approved_by_owner": "2026-12-15: sintético", "evidence_class": "ARM_EMULATED", "hardware_field_proven": False,
         "field_validated": False, "install_experimental": True, "nwd_version": NX.NWD_VERSION, "target": NX.TARGET,
         "candidate_file": NX.CANDIDATE_REL, "original_sha256": NX.BASE_SHA, "new_sha256": NX.NEW_SHA, "expected_patch_sha256": NX.NEW_SHA,
         "size_before": 1010096, "size_after": 1010096, "patch_window_offset_hex": NX.window_hex(), "patch_window_length": 30,
         "diff": [{"offset": NX.WINDOW_OFF, "length": 30, "before_hex": NX.ORIG30.hex(), "after_hex": NX.PATCH30.hex(),
                   "bytes_differing": NX.bytes_differing()}], "original_image_sha256": NX.IMAGE_ORIG_SHA,
         "rollback_image_sha256": NX.IMAGE_ORIG_SHA, "evidence": ["x"], "test_results": {"x": 1}}
    m.update(kw)
    return m


def _load_stage():
    import importlib.util
    sp = importlib.util.spec_from_file_location("stage_09", os.path.join(HERE, "ota", "stage_09.py"))
    m = importlib.util.module_from_spec(sp)
    sys.path.insert(0, os.path.join(HERE, "ota"))
    sp.loader.exec_module(m)
    return m


def positive_control():
    """Controle POSITIVO: a mesma fixture, sem mutação, tem de ser aceita (senão os 'abortou' poderiam ser defeito da fixture)."""
    with tempfile.TemporaryDirectory() as t:
        f = Fx(t)
        r = f.plan(f.recipe())
        return bool(r.get("replace_binary")) and r["replace_binary"]["applied_by_inject_sh"] is False and not NX.approval_problems(_nx_man())


def _w(fx, rec):
    f = os.path.join(fx.d, "r.json")
    with open(f, "w", encoding="utf-8") as fh:
        json.dump(rec, fh)
    return f


def _need(bad):
    """Converte 'guarda devolveu motivos' em SystemExit(4), como o build_09.sh faz."""
    if bad:
        raise SystemExit(4)


def _recipe_ok():
    """Receita compat mínima e VÁLIDA para a guarda (sem APK/imagem): base para as mutações."""
    return {"name": "308os-7.1-0.9-compat", "image": {"orig_sha256": G.ORIG_SHA, "orig_manifest": G.ORIG_MANIFEST,
                                                       "build_dir": "firmware/builds/308os-7.1-0.9-compat", "output": "system_x.img"},
            "operations": [
                {"op": "add_app", "name": "Os308Shell", "priv": False, "package": G.SHELL_PKG, "src": "backups/apk/50_launcher_x.apk",
                 "versionCode": 50, "signer_sha256": G.SIGNER},
                {"op": "add_file", "src": "rom/overlay09/compat/308os_rom_features.json", "to": "system/etc/308os_rom_features.json"},
                {"op": "set_prop", "key": "persist.nwd.launcher.default", "value": G.SHELL_PKG},
                {"op": "set_prop", "key": "ro.308os.rom", "value": G.LABELS["compat"]}]}


def main():
    sane = _recipe_ok()
    if G.guard(sane, "build") or G.guard(sane, "stage"):
        print("FALHA: a receita-modelo válida foi recusada pela guarda; controle inconclusivo", file=sys.stderr)
        return 1
    try:
        okpos = positive_control()
    except SystemExit as e:
        okpos = False
        print(f"controle positivo abortou: {e}", file=sys.stderr)
    if not okpos:
        print("FALHA: controle positivo (fixture válida) não foi aceita; controle negativo inconclusivo", file=sys.stderr)
        return 1
    res = cases()
    fails = [n for n, ok, _ in res if not ok]
    for n, ok, m in res:
        print(("ABORTOU (ok)   " if ok else "NAO ABORTOU   ") + n + ("" if ok else "  <<< FALHA") + f"  [{m}]")
    if fails:
        print(f"FALHA: {len(fails)} caso(s) NÃO abortaram: {fails}", file=sys.stderr)
        return 1
    print(f"CONTROLE NEGATIVO 0.9 (plano) OK: {len(res)} casos, todos abortaram")
    return 0


if __name__ == "__main__":
    sys.exit(main())
