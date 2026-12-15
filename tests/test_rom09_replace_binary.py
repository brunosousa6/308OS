"""R09-09: operação replace_system_binary (rom/inject_plan.py). OFFLINE; ELFs sintéticos mínimos; nenhuma imagem é criada."""
import copy
import hashlib
import json
import os
import struct
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "rom"))
import inject_plan as ip  # noqa: E402

TARGET = "system/bin/gocsdk_xr829"
NEEDED = ("libc.so", "libm.so")


def sha(b):
    return hashlib.sha256(b).hexdigest()


def make_elf(machine=40, ei_class=1, ei_data=1, interp="/system/bin/linker", needed=NEEDED, extra=b""):
    """ELF32 LE mínimo: ehdr + 3 phdrs (LOAD, INTERP, DYNAMIC) + interp + dynstr + dynamic. vaddr == offset."""
    interp_b = interp.encode() + b"\0"
    strtab = b"\0"
    offs = []
    for n in needed:
        offs.append(len(strtab))
        strtab += n.encode() + b"\0"
    off_interp = 52 + 3 * 32
    off_str = off_interp + len(interp_b)
    off_dyn = (off_str + len(strtab) + 3) & ~3
    dyn = b"".join(struct.pack("<iI", 1, o) for o in offs) + struct.pack("<iI", 5, off_str) + struct.pack("<iI", 0, 0)
    body_len = off_dyn + len(dyn)
    total = body_len + len(extra)
    ident = b"\x7fELF" + bytes([ei_class, ei_data, 1]) + b"\0" * 9
    ehdr = ident + struct.pack("<HHIIIIIHHHHHH", 3, machine, 1, 0, 52, 0, 0, 52, 32, 3, 40, 0, 0)
    ph = (struct.pack("<8I", 1, 0, 0, 0, total, total, 5, 0x1000)
          + struct.pack("<8I", 3, off_interp, off_interp, off_interp, len(interp_b), len(interp_b), 4, 1)
          + struct.pack("<8I", 2, off_dyn, off_dyn, off_dyn, len(dyn), len(dyn), 6, 4))
    blob = ehdr + ph + interp_b + strtab
    blob += b"\0" * (off_dyn - len(blob)) + dyn + extra
    return blob


class Base(unittest.TestCase):
    def setUp(self):
        self.t = tempfile.TemporaryDirectory()
        self.d = Path(self.t.name)
        self.orig = make_elf(extra=b"ORIG-CODE")
        self.new = make_elf(extra=b"NEW-CODE!!")
        (self.d / "tree" / "system" / "bin").mkdir(parents=True)
        (self.d / "tree" / TARGET).write_bytes(self.orig)
        (self.d / "new.bin").write_bytes(self.new)
        (self.d / "a.apk").write_bytes(b"apk")
        self.man = {"BT_PATCH_PROVEN": 1, "evidence": ["20 reconexoes OK (simulado em teste)"], "new_sha256": sha(self.new)}
        self.write_manifest(self.man)
        self.rec = {
            "name": "t", "image": {"orig_sha256": "00" * 32, "output": "o.img"},
            "operations": [
                {"op": "add_app", "name": "Os308Shell", "package": "br.os308.shell", "priv": False, "src": str(self.d / "a.apk"),
                 "sha256": sha(b"apk"), "meta": {"mode": "0644", "uid": 0, "gid": 0}},
                {"op": "set_prop", "key": "persist.nwd.launcher.default", "value": "br.os308.shell"},
                self.op(),
            ]}
        p = mock.patch.dict(ip.KNOWN_BASES, {TARGET: sha(self.orig)})
        p.start()
        self.addCleanup(p.stop)

    def tearDown(self):
        self.t.cleanup()

    def write_manifest(self, man):
        raw = json.dumps(man).encode()
        (self.d / "man.json").write_bytes(raw)
        self.man_sha = sha(raw)

    def op(self, **kw):
        o = {"op": "replace_system_binary", "path": TARGET, "src_sha256": sha(self.orig), "orig_tree": str(self.d / "tree"),
             "new_file": str(self.d / "new.bin"), "new_sha256": sha(self.new), "max_bytes": 4096,
             "meta": {"mode": "0755", "uid": 0, "gid": 2000}, "orig_meta": {"mode": "0755", "uid": 0, "gid": 2000},
             "selinux_label": "u:object_r:system_file:s0", "orig_selinux_label": "u:object_r:system_file:s0",
             "evidence_manifest": str(self.d / "man.json"), "evidence_manifest_sha256": self.man_sha}
        o.update(kw)
        return o

    def plan(self, rec=None, enable=True):
        f = self.d / "r.json"
        f.write_text(json.dumps(rec or self.rec), encoding="utf-8")
        return ip.plan(str(f), str(ROOT), str(self.d / "w"), (), enable)

    def refuses(self, mutate, frag="", enable=True):
        rec = copy.deepcopy(self.rec)
        mutate(rec["operations"][2])
        with self.assertRaises(SystemExit) as c:
            self.plan(rec, enable)
        self.assertNotIn(c.exception.code, (0, None))
        self.assertIn(frag, str(c.exception))
        self.assertFalse((self.d / "w" / "replace_binary.tsv").exists() and (self.d / "w" / "replace_binary.tsv").stat().st_size)


class TestReplaceBinaryRecusas(Base):
    def test_desligada_por_padrao(self):
        self.refuses(lambda o: None, "DESLIGADA", enable=False)

    def test_caminho_fora_da_allowlist(self):
        for bad in ("system/bin/sh", "system/bin/gocsdk_xr829x", "system/bin/../bin/gocsdk_xr829", "system/lib/libc.so", "bin/gocsdk_xr829",
                    "system/bin/gocsdk_xr829/"):
            self.refuses(lambda o, b=bad: o.update(path=b), "allowlist")

    def test_hash_de_origem_errado(self):
        self.refuses(lambda o: o.update(src_sha256="ab" * 32), "base conhecida")

    def test_hash_de_origem_diverge_da_arvore(self):
        (self.d / "tree" / TARGET).write_bytes(self.orig + b"x")     # arquivo da árvore mudou; hash da receita = base conhecida
        self.refuses(lambda o: None, "não confere com o arquivo da árvore")

    def test_new_sha256_errado(self):
        self.refuses(lambda o: o.update(new_sha256="cd" * 32), "new_sha256")

    def test_artefato_de_lab_nunca_vira_native(self):
        """P2-6: new_file sob firmware/lab/ (qualquer grafia/normalização) ou new_sha256 do artefato de lab = recusa, antes de ler arquivo."""
        for nf in ("firmware/lab/rom09/gocsdk_xr829.dualpass", "./firmware/lab/x.bin", "ev/../firmware/lab/x.bin", "FIRMWARE\\Lab\\x.bin",
                   "/abs/firmware/lab/x.bin", str(self.d / "firmware" / "lab" / "x.bin")):
            self.refuses(lambda o, n=nf: o.update(new_file=n), "laboratório")
        self.refuses(lambda o: o.update(new_sha256=ip.LAB_NEW_SHA256), "laboratório")
        self.refuses(lambda o: o.update(new_sha256=ip.LAB_NEW_SHA256.upper()), "laboratório")

    def test_elf_x86_e_arm64_e_big_endian_e_32bit_errado(self):
        for name, blob, frag in (("x86", make_elf(machine=3), "e_machine=3"), ("arm64", make_elf(machine=183, ei_class=2), "EI_CLASS=2"),
                                 ("bigendian", make_elf(ei_data=2), "EI_DATA=2"), ("sem magic", b"\x00" * 200, "magic")):
            (self.d / "new.bin").write_bytes(blob)
            self.refuses(lambda o, b=blob: o.update(new_sha256=sha(b)), frag)

    def test_arquivo_truncado(self):
        blob = self.new[:60]
        (self.d / "new.bin").write_bytes(blob)
        self.refuses(lambda o: o.update(new_sha256=sha(blob)), "ELF")

    def test_dt_needed_diferente(self):
        blob = make_elf(needed=("libc.so", "libm.so", "libssl.so"))
        (self.d / "new.bin").write_bytes(blob)
        self.refuses(lambda o: o.update(new_sha256=sha(blob)), "DT_NEEDED")

    def test_interpretador_diferente(self):
        blob = make_elf(interp="/system/bin/linker64")
        (self.d / "new.bin").write_bytes(blob)
        self.refuses(lambda o: o.update(new_sha256=sha(blob)), "interpretador")

    def test_excede_max_bytes(self):
        self.refuses(lambda o: o.update(max_bytes=len(self.new) - 1), "max_bytes")
        self.refuses(lambda o: o.update(max_bytes=0), "max_bytes")
        self.refuses(lambda o: o.update(max_bytes=True), "max_bytes")
        self.refuses(lambda o: o.update(max_bytes=ip.RSB_HARD_MAX_BYTES + 1), "max_bytes")

    def test_sem_evidence_manifest(self):
        self.refuses(lambda o: o.pop("evidence_manifest"), "evidence_manifest")
        self.refuses(lambda o: o.pop("evidence_manifest_sha256"), "evidence_manifest_sha256")

    def test_flag_sozinha_no_plano_nao_basta(self):
        self.refuses(lambda o: (o.pop("evidence_manifest"), o.pop("evidence_manifest_sha256"), o.update(BT_PATCH_PROVEN=1)), "evidence_manifest")

    def test_manifesto_com_hash_divergente(self):
        self.refuses(lambda o: o.update(evidence_manifest_sha256="ef" * 32), "diverge do declarado")

    def test_bt_patch_proven_zero_ou_booleano(self):
        for v in (0, "1", True, None):
            self.write_manifest(dict(self.man, BT_PATCH_PROVEN=v))
            self.refuses(lambda o: o.update(evidence_manifest_sha256=self.man_sha), "BT_PATCH_PROVEN")

    def test_evidencias_vazias(self):
        for ev in ([], None, [""], "texto"):
            self.write_manifest(dict(self.man, evidence=ev))
            self.refuses(lambda o: o.update(evidence_manifest_sha256=self.man_sha), "evidence")

    def test_manifesto_nao_referencia_o_binario_novo(self):
        self.write_manifest(dict(self.man, new_sha256="12" * 32))
        self.refuses(lambda o: o.update(evidence_manifest_sha256=self.man_sha), "new_sha256")

    def test_manifesto_nao_json(self):
        (self.d / "man.json").write_bytes(b"nao json")
        self.refuses(lambda o: o.update(evidence_manifest_sha256=sha(b"nao json")), "JSON")

    def test_meta_modo_uid_gid_label(self):
        self.refuses(lambda o: o.update(meta={"mode": "4755", "uid": 0, "gid": 2000}), "mode")
        self.refuses(lambda o: o.update(meta={"mode": "0644", "uid": 0, "gid": 2000}), "mode")
        self.refuses(lambda o: o.update(meta={"mode": "0755", "uid": 0, "gid": 0}), "diferem do original")
        self.refuses(lambda o: o.update(meta={"mode": "0755", "uid": "0", "gid": 2000}), "uid")
        self.refuses(lambda o: o.update(selinux_label="u:object_r:shell_data_file:s0"), "SELinux")
        self.refuses(lambda o: o.pop("orig_selinux_label"), "orig_selinux_label")
        self.refuses(lambda o: o.pop("orig_meta"), "orig_meta")

    def test_alvos_proibidos_no_mesmo_plano(self):
        extras = [{"op": "add_file", "to": "system/etc/init.rc"}, {"op": "add_file", "to": "system/etc/init.nwd.rc"},
                  {"op": "add_file", "to": "system/framework/framework.jar"}, {"op": "add_file", "to": "boot.img"},
                  {"op": "add_file", "to": "recovery.img"}, {"op": "add_file", "to": "env.img"}, {"op": "add_file", "to": "carconfig/x"},
                  {"op": "add_file", "to": "system/dev/x"}, {"op": "remove_app", "apk_path": "mcu/x.apk"},
                  {"op": "modify_boot"}, {"op": "flash_mcu"}, {"op": "x", "partition": "recovery"}]
        for e in extras:
            rec = copy.deepcopy(self.rec)
            rec["operations"].append(e)
            with self.assertRaises(SystemExit, msg=str(e)) as c:
                self.plan(rec)
            self.assertRegex(str(c.exception), "proibido|checklist|não suportada", str(e))   # a guarda antiga pode recusar antes

    def test_duas_ocorrencias(self):
        rec = copy.deepcopy(self.rec)
        rec["operations"].append(self.op())
        with self.assertRaises(SystemExit):
            self.plan(rec)

    def test_original_ausente_ou_symlink_new_file(self):
        (self.d / "tree" / TARGET).unlink()
        self.refuses(lambda o: None, "original não encontrado")


class TestReplaceBinaryFelizEAntigas(Base):
    def test_caso_feliz_preserva_modo_e_relatorio(self):
        r = self.plan()
        rb = r["replace_binary"]
        self.assertEqual((rb["mode"], rb["uid"], rb["gid"]), ("0755", 0, 2000))
        self.assertEqual((rb["src_sha256"], rb["new_sha256"]), (sha(self.orig), sha(self.new)))
        self.assertEqual(rb["size_before"], len(self.orig))
        self.assertEqual(rb["size_after"], len(self.new))
        self.assertEqual(rb["size_diff"], len(self.new) - len(self.orig))
        self.assertEqual(rb["bytes_differing"], sum(a != b for a, b in zip(self.orig, self.new)) + abs(len(self.orig) - len(self.new)))
        self.assertGreater(rb["bytes_differing"], 0)
        self.assertEqual(rb["elf"]["needed"], sorted(NEEDED))
        self.assertFalse(rb["applied_by_inject_sh"])
        tsv = (self.d / "w" / "replace_binary.tsv").read_text().strip().split("\t")
        self.assertEqual((tsv[0], tsv[2], tsv[3], tsv[4]), ("bin/gocsdk_xr829", "0755", "0", "2000"))
        rep = json.loads((self.d / "w" / "replace_binary_report.json").read_text(encoding="utf-8"))
        self.assertEqual(rep["new_sha256"], sha(self.new))
        self.assertEqual((self.d / "w" / "files.tsv").read_text(), "")            # não vaza para add_file
        self.assertEqual(r["files"], [])
        self.assertEqual((self.d / "tree" / TARGET).read_bytes(), self.orig)      # árvore de origem intocada

    def test_op_ausente_nao_gera_nada(self):
        rec = copy.deepcopy(self.rec)
        rec["operations"].pop()
        r = self.plan(rec, enable=False)
        self.assertIsNone(r["replace_binary"])
        self.assertEqual((self.d / "w" / "replace_binary.tsv").read_text(), "")
        self.assertFalse((self.d / "w" / "replace_binary_report.json").exists())

    def test_cli_desligado_por_padrao_e_ligado_por_env(self):
        f = self.d / "r.json"
        f.write_text(json.dumps(self.rec), encoding="utf-8")
        env = {k: v for k, v in os.environ.items() if k != "INJECT_ENABLE_REPLACE_BINARY"}
        cmd = [sys.executable, "-I", str(ROOT / "rom" / "inject_plan.py"), str(f), str(ROOT), str(self.d / "c")]
        o = subprocess.run(cmd, capture_output=True, text=True, env=env)
        self.assertNotEqual(o.returncode, 0)
        self.assertIn("DESLIGADA", o.stderr)
        # ligada pelo env, mas a base conhecida real (KNOWN_BASES) não bate com o ELF sintético => ainda recusa
        o = subprocess.run(cmd, capture_output=True, text=True, env=dict(env, INJECT_ENABLE_REPLACE_BINARY="1"))
        self.assertNotEqual(o.returncode, 0)
        self.assertIn("base conhecida", o.stderr)

    def test_base_conhecida_real_esta_fixada(self):
        src = (ROOT / "rom" / "inject_plan.py").read_text(encoding="utf-8")
        self.assertIn("3586625bc5b2c3530451a8e104e09c6152f53c838f8026c560fb1269209b9b17", src)
        self.assertEqual(ip.RSB_ALLOWLIST, (TARGET,))
        self.assertEqual(list(ip.KNOWN_BASES), [TARGET])

    def test_inject_sh_recusa_plano_com_replace_binary(self):
        sh = (ROOT / "rom" / "inject.sh").read_text(encoding="utf-8")
        self.assertIn('[ ! -s "$WORK/replace_binary.tsv" ]', sh)
        self.assertLess(sh.index("replace_binary.tsv"), sh.index('cp "$ORIG" "$OUT.part"'))
        for banned in ("replace_binary_report", "gocsdk"):
            self.assertNotIn(banned, sh)


class TestParserElf(unittest.TestCase):
    def test_parser_le_interp_e_needed(self):
        e = ip.parse_elf32_arm(make_elf(needed=("libz.so", "liba.so")))
        self.assertEqual((e["interp"], e["needed"], e["machine"]), ("/system/bin/linker", ["liba.so", "libz.so"], 40))

    def test_parser_sem_dinamico(self):
        e = ip.parse_elf32_arm(make_elf(needed=()))
        self.assertEqual(e["needed"], [])

    def test_forbidden_target(self):
        for ok in ("system/etc/hosts", "system/bin/gocsdk_xr829", "system/app/Chrome/Chrome.apk", "system/etc/permissions/privapp.xml"):
            self.assertFalse(ip.forbidden_target(ok), ok)
        for bad in ("boot.img", "system/etc/init.rc", "init.nwd.rc", "system/framework/framework.jar", "dev/null", "carconfig/a", "mcu/fw"):
            self.assertTrue(ip.forbidden_target(bad), bad)


if __name__ == "__main__":
    unittest.main()
