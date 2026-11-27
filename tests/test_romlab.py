"""Laboratório de ROM (E7): ciclo inventariar -> extrair -> modificar -> reconstruir -> comparar com fixtures ARTIFICIAIS.

Tudo é gerado em pasta temporária; nenhum teste lê diagnostics/ (ignorado pelo Git) nem imagens reais.
Nada aqui valida boot, substitui chave/assinatura ou escreve em dispositivo.
"""
from __future__ import annotations

import json
import os
import shutil
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

from toolkit import rombuilder as rb  # noqa: E402
from toolkit.fwlib import bootimg, fixtures, fsmanifest, required  # noqa: E402

PINNED = {   # SHA-256 das fixtures (bytes escritos deterministicamente; qualquer mudança no gerador precisa ser deliberada)
    "android-bootimg-v0": "ff50639ff8c172a8695d80de81689bd4ff955f5205420dbc30673025729c261f",
    "android-bootimg-v1": "7e37363040742973a4f5f077aff5ea9dad7a65cfac2c01516b7bad85cc80ce99",
    "android-bootimg-v2": "c989e4630664e679aed8ec58094ddc35d3f73888839e83bbd1b973a35067e93d",
    "android-sparse": "13f4db75ed9483fb70591ae78b2181827154e22d0a4ade7e787f77028a5e4ba2",
    "ext4": "afa17c5ffed9c95ab85480f1bc8fe4974bd3fc956dab6f1e52c637c65e9bb919",
    "allwinner-imagewty": "9be9fca297c99ac794307fcbe3a51bfd4c7aa873016034de7bf847e717cba40e",
    "allwinner-imagewty-encrypted": "bf3c22e115d0a1ddd49324e1810fc5c7aefb81736dd2962748f97c6f3863431f",
}
IS_POSIX = os.name == "posix"


class LabCase(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls._td = tempfile.TemporaryDirectory()
        cls.root = Path(cls._td.name)
        cls.res = rb.run_lab(cls.root / "lab")
        cls.fm = cls.res["formats"]

    @classmethod
    def tearDownClass(cls):
        cls._td.cleanup()


class TestLabCycle(LabCase):
    def test_result_is_marked_synthetic_and_deterministic(self):
        self.assertTrue(self.res["synthetic"])
        self.assertFalse(self.res["real_images"])
        with tempfile.TemporaryDirectory() as t:
            again = rb.run_lab(Path(t) / "x")

        def strip(r):
            r = json.loads(json.dumps(r))
            r["formats"]["directory"].pop("env")   # depende da máquina
            return r
        self.assertEqual(strip(self.res), strip(again))

    def test_fixture_checksums_are_pinned(self):
        for k, v in PINNED.items():
            self.assertEqual(self.res["fixtures_sha256"][k], v, k)

    def test_lab_has_no_external_input_and_needs_empty_workdir(self):
        import inspect
        self.assertEqual(list(inspect.signature(rb.run_lab).parameters), ["workdir"])
        with self.assertRaises(FileExistsError):
            rb.run_lab(self.root / "lab")

    def test_support_table_matches_lab_rows(self):
        self.assertEqual(set(self.fm), set(rb.FORMAT_SUPPORT))
        for k, sup in rb.FORMAT_SUPPORT.items():
            self.assertEqual(self.fm[k]["support"], sup["support"], k)
            if sup["support"].startswith("inspeção apenas"):
                self.assertFalse(sup["rebuild"] or sup["modify"], k)
        self.assertEqual(sorted(k for k, s in rb.FORMAT_SUPPORT.items() if s["rebuild"]),
                         ["android-bootimg-v0", "android-bootimg-v1", "android-bootimg-v2", "android-sparse"])


class TestBootImg(LabCase):
    def test_each_version_roundtrip_modify_compare(self):
        for v in (0, 1, 2):
            b = self.fm[f"android-bootimg-v{v}"]
            self.assertEqual(b["inventory"]["detected"], "android-bootimg")
            self.assertEqual(b["inventory"]["header_version"], v)
            self.assertTrue(b["inventory"]["id_matches_content"], f"v{v}: fixture id segue o algoritmo AOSP")
            self.assertTrue(b["roundtrip_identical"], f"v{v}: repack sem modificação deve ser byte-idêntico")
            m = b["modified"]
            self.assertEqual(m["changed_components"], ["ramdisk"])
            self.assertTrue(m["cmdline"].endswith("lab=modificado"))
            self.assertTrue(m["header_id_unchanged"], "repack preserva o id do original")
            self.assertFalse(m["id_matches_content"], "id fica DESATUALIZADO após modificar (não é recalculado)")
            self.assertTrue(m["tail_preserved"])
            self.assertIn("NÃO validado", m["note"])
        self.assertEqual(self.fm["android-bootimg-v0"]["extract"]["files"], ["kernel", "ramdisk"])
        self.assertIn("recovery_dtbo", self.fm["android-bootimg-v1"]["extract"]["files"])
        self.assertIn("dtb", self.fm["android-bootimg-v2"]["extract"]["files"])
        self.assertNotIn("dtb", self.fm["android-bootimg-v1"]["extract"]["files"])

    def test_tail_only_in_v2_fixture_and_preserved(self):
        self.assertEqual(self.fm["android-bootimg-v2"]["inventory"]["tail"]["size"], 64)
        self.assertTrue(self.fm["android-bootimg-v2"]["extract"]["tail_extracted"])
        self.assertEqual(self.fm["android-bootimg-v1"]["inventory"]["tail"]["size"], 0)

    def test_fixture_parsed_by_library_matches_independent_builder(self):
        for v in (0, 1, 2):
            data = fixtures.build_bootimg(v)
            h = bootimg.parse_header(data)
            self.assertEqual((h["header_version"], h["page_size"], h["os_version_str"]), (v, 2048, "7.1.1"))
            self.assertEqual(h["os_patch_level"], "2020-06")
            self.assertEqual(len(data) % 2048, 0)

    def test_modified_cmdline_must_use_cmdline_main(self):
        with tempfile.TemporaryDirectory() as t:
            d = Path(t)
            src = d / "b.img"
            src.write_bytes(fixtures.build_bootimg(1))
            bootimg.unpack(src, d / "x")
            j = json.loads((d / "x" / "bootimg.json").read_text(encoding="utf-8"))
            j["cmdline"] = "ignorada"           # a chave combinada NÃO é usada por repack
            (d / "x" / "bootimg.json").write_text(json.dumps(j), encoding="utf-8")
            bootimg.repack(d / "x", d / "o.img")
            self.assertEqual(src.read_bytes(), (d / "o.img").read_bytes())

    def test_v3_and_vendor_boot_are_unsupported(self):
        v3 = self.fm["android-bootimg-v3+"]
        self.assertEqual(v3["detected"], "android-bootimg")
        self.assertIn("não suportado", v3["parse_error"])
        vb = self.fm["android-vendor-bootimg"]
        self.assertEqual(vb["detected"], "android-vendor-bootimg")
        self.assertIn("não suportada", vb["extract_error"])


class TestSparse(LabCase):
    def test_cycle(self):
        s = self.fm["android-sparse"]
        self.assertEqual((s["inventory"]["total_blks"], s["inventory"]["total_chunks"]), (5, 4))
        self.assertTrue(s["extract"]["raw_matches_expected"])
        self.assertTrue(s["roundtrip_sparse_identical"])
        m = s["modified"]
        self.assertTrue(m["sparse_to_raw_matches"])
        self.assertEqual((m["different_blocks_4k"], m["first_blocks"]), (3, [0, 1, 2]))
        self.assertIn("sem CRC32", s["checksums"])


class TestInspectionOnly(LabCase):
    def test_ext4_is_inspection_only(self):
        e = self.fm["ext4"]
        self.assertEqual(e["support"], "inspeção apenas")
        self.assertEqual(e["inventory"]["superblock"]["volume_name"], "lab-stub")
        self.assertFalse(e["extract"]["supported"])
        self.assertFalse(e["rebuild"]["attempted"])
        self.assertEqual(e["compare"]["data_changed_blocks_4k"], 1)
        self.assertEqual(e["compare"]["superblock_changed_fields"], ["volume_name"])

    def test_imagewty_is_inspection_only_and_checksum_not_verified(self):
        w = self.fm["allwinner-imagewty"]
        self.assertEqual(w["support"], "inspeção apenas")
        self.assertEqual(w["inventory"]["num_files"], 3)
        self.assertEqual([e["detected"] for e in w["inventory"]["entries"]], ["android-bootimg", "android-sparse", "unknown"])
        self.assertEqual(w["compare"]["changed_entries"], ["BOOT_00000000"])
        self.assertFalse(w["rebuild"]["attempted"])
        self.assertIn("NÃO VERIFICADO", w["checksums"])
        self.assertTrue(w["inventory"]["boot_entry_inspect"]["id_matches_content"])
        # a entrada extraída é idêntica ao boot da fixture (conteúdo preservado, container não reconstruído)
        self.assertEqual(w["inventory"]["entries"][0]["sha256"], PINNED["android-bootimg-v2"])
        self.assertEqual(w["inventory"]["entries"][1]["sha256"], PINNED["android-sparse"])

    def test_imagewty_rebuild_stays_blocked(self):
        self.assertIn("rebuild_imagewty", rb.BLOCKED_OPS)
        self.assertIn("rebuild_system_image", rb.BLOCKED_OPS)
        v = rb.validate(rb.Recipe("t", str(self.root), [{"op": "rebuild_imagewty"}, {"op": "modify_boot"}]))
        self.assertFalse(v["ok"])
        self.assertEqual(len(v["errors"]), 2)
        self.assertTrue(all("BLOQUEADO" in e for e in v["errors"]))

    def test_encrypted_imagewty_only_reported(self):
        e = self.fm["allwinner-imagewty-encrypted"]
        self.assertTrue(e["parse"]["encrypted"])
        self.assertEqual(e["detected_by_magic"], "unknown")   # limitação: sem magic em claro, detect não reconhece
        self.assertIn("criptografada", e["extract_error"])


class TestRequiredList(unittest.TestCase):
    def test_list(self):
        self.assertEqual(len(required.NWD_COLLECTED_28), 28)
        self.assertEqual(len(set(required.NWD_COLLECTED_28)), 28)
        self.assertEqual(len([p for p in required.NWD_COLLECTED_28 if p.startswith("com.nwd.")]), 24)
        self.assertIn("com.android.launcher", required.REQUIRED_PACKAGES)
        self.assertIn("android", required.REQUIRED_PACKAGES)
        self.assertEqual(len(required.REQUIRED_PACKAGES), 29)
        self.assertTrue(required.REQUIRED_PACKAGES <= rb.PROTECTED)
        self.assertIn("com.android.systemui", rb.PROTECTED)
        self.assertFalse(required.PROVENANCE["simulated"])

    def test_compare_with_collection_file_uses_only_names(self):
        with tempfile.TemporaryDirectory() as t:
            p = Path(t) / "packages.json"
            data = {"simulated": False, "mode": "Live", "generated": "x",
                    "data": {"collected": [{"package": n, "apk": "/x"} for n in required.NWD_COLLECTED_28]}}
            p.write_text(json.dumps(data), encoding="utf-8")
            self.assertTrue(required.compare_with_packages_json(p)["ok"])
            data["data"]["collected"].pop()
            p.write_text(json.dumps(data), encoding="utf-8")
            r = required.compare_with_packages_json(p)
            self.assertFalse(r["ok"])
            self.assertEqual(r["missing_in_module"], [])
            self.assertEqual(r["missing_in_collection"], ["com.nwd.carad.service"])

    def test_path_helpers(self):
        self.assertTrue(required.touches_framework("/system/framework/x.jar"))
        self.assertTrue(required.touches_framework("system/app/../framework/x.jar"))
        self.assertFalse(required.touches_framework("system/frameworkish/x"))


class TestOverlay(LabCase):
    def setUp(self):
        self.d = self.root / "lab" / "directory"
        self.base = self.d / "base"
        self.inv = fixtures.build_system_tree(self.root / f"inv_{self._testMethodName}")   # inventário de nomes (mesmo gerador)

    def test_overlay_accepted_and_required_components_preserved(self):
        o = self.fm["directory"]["overlay"]
        self.assertTrue(o["validate_ok"])
        self.assertEqual((o["required_preserved"], o["required_unverified"]), (29, 0))
        work = self.d / "work"
        # componentes obrigatórios idênticos à base (inclui com.android.launcher e framework)
        for pkg in required.REQUIRED_PACKAGES:
            rel = self.inv[pkg]
            self.assertEqual((work / rel).read_bytes(), (self.base / rel).read_bytes(), pkg)
        for rel in fixtures.FIXTURE_FRAMEWORK:
            self.assertEqual((work / rel).read_bytes(), (self.base / rel).read_bytes(), rel)
        # launcher novo ADICIONADO como HOME; o original permanece
        self.assertTrue((work / "system/priv-app/Os308Shell/Os308Shell.apk").exists())
        self.assertTrue((work / self.inv["com.android.launcher"]).exists())
        # dispensável removido (movido, reversível) e base intocada
        self.assertFalse((work / self.inv["com.example.junk"]).exists())
        self.assertTrue((work / "system/.308os-removed" / self.inv["com.example.junk"]).exists())
        self.assertTrue((self.base / self.inv["com.example.junk"]).exists())

    def test_every_refusal_case_refused(self):
        r = self.fm["directory"]["refusals"]
        self.assertGreaterEqual(len(r), 11)
        self.assertTrue(all(x["refused"] for x in r), [x["case"] for x in r if not x["refused"]])
        by = {x["case"]: x["error"] for x in r}
        self.assertIn("com.android.launcher", by["remove launcher original (com.android.launcher)"])
        self.assertIn("com.nwd.kernel", by["pacote inócuo apontando para APK obrigatório"])

    def test_apply_refuses_and_creates_nothing(self):
        work = self.root / "should_not_exist"
        ov = rb.Overlay("bad", str(self.base), [{"kind": "remove_app", "package": "com.nwd.mycar", "evidence": "x"}], self.inv)
        with self.assertRaises(ValueError):
            rb.apply_overlay(ov, work)
        self.assertFalse(work.exists())

    def test_one_error_per_offending_op(self):
        # com.nwd.backcar está em PROTECTED e em REQUIRED: continua sendo UM erro
        v = rb.validate(rb.Recipe("t", str(self.base), [{"op": "remove_app", "package": "com.nwd.backcar", "evidence": "x"}]))
        self.assertEqual(len(v["errors"]), 1)
        v = rb.validate(rb.Recipe("t", str(self.base), [{"op": "remove_app", "evidence": "x"}]))   # sem package
        self.assertEqual(len(v["errors"]), 1)
        self.assertIn("package", v["errors"][0])

    def test_path_to_package_limitation_is_reported_without_inventory(self):
        v = rb.validate(rb.Recipe("t", str(self.base), [
            {"op": "remove_app", "package": "com.example.junk", "evidence": "x", "apk_path": "/system/app/Lab00/Lab00.apk"}]))
        self.assertTrue(v["ok"])   # sem inventário não há como mapear caminho->pacote: limitação declarada, não resolvida
        self.assertTrue(any("NÃO é verificável" in w for w in v["warnings"]))
        v = rb.validate(rb.Recipe("t", str(self.base), [
            {"op": "remove_app", "package": "com.example.junk", "evidence": "x", "apk_path": "/system/app/Lab00/Lab00.apk"}], self.inv))
        self.assertFalse(v["ok"])

    def test_post_check_catches_tampering(self):
        recipe = rb.Recipe("t", str(self.base), [], self.inv)
        with tempfile.TemporaryDirectory() as t:
            w = Path(t) / "w"
            shutil.copytree(self.base, w)
            self.assertEqual(rb._post_check(recipe, self.base, w)["problems"], [])
            (w / self.inv["com.nwd.radio"]).unlink()
            (w / "system/framework/services.jar").write_bytes(b"x")
            p = rb._post_check(recipe, self.base, w)["problems"]
            self.assertEqual(len(p), 2)

    def test_overlay_schema_and_unknown_kind(self):
        with tempfile.TemporaryDirectory() as t:
            f = Path(t) / "o.json"
            f.write_text(json.dumps({"schema": "x/1", "name": "n", "base": "b"}), encoding="utf-8")
            with self.assertRaises(ValueError):
                rb.Overlay.load(f)
            f.write_text(json.dumps({"schema": rb.OVERLAY_SCHEMA, "name": "n", "base": str(self.base),
                                     "components": [{"kind": "kernel_swap"}]}), encoding="utf-8")
            ov = rb.Overlay.load(f)
            v = rb.validate_overlay(ov)
            self.assertFalse(v["ok"])
            self.assertIn("kind desconhecido", v["errors"][0])

    def test_absolute_destinations_stay_inside_workdir(self):
        with tempfile.TemporaryDirectory() as t:
            parent = Path(t)
            src = parent / "src.txt"
            src.write_bytes(b"x")
            w = parent / "w"
            rb.apply(rb.Recipe("t", str(self.base), [
                {"op": "add_file", "src": str(src), "to": "/system/etc/x.txt"},
                {"op": "add_file", "src": str(src), "to": "//srv/share/y.txt"},
                {"op": "set_prop", "key": "persist.308os.abs", "value": "1", "file": "/system/build.prop"}]), w)
            self.assertEqual((w / "system/etc/x.txt").read_bytes(), b"x")
            self.assertEqual((w / "srv/share/y.txt").read_bytes(), b"x")
            self.assertIn(b"persist.308os.abs=1\n", (w / "system/build.prop").read_bytes())
            self.assertEqual(sorted(p.name for p in parent.iterdir()), ["src.txt", "w"], "nada pode aparecer fora do workdir")
            for bad in ("C:/x/y.txt", "..\\fora.txt", "a/../../fora.txt"):
                v = rb.validate(rb.Recipe("t", str(self.base), [{"op": "add_file", "src": str(src), "to": bad}]))
                self.assertFalse(v["ok"], bad)

    def test_set_prop_writes_lf_only(self):
        with tempfile.TemporaryDirectory() as t:
            w = Path(t) / "w"
            m = rb.apply(rb.Recipe("t", str(self.base), [{"op": "set_prop", "key": "persist.308os.v", "value": "1"}]), w)
            raw = (w / "system/build.prop").read_bytes()
            self.assertNotIn(b"\r", raw)
            self.assertIn(b"persist.308os.v=1\n", raw)
            self.assertTrue(m["metadata"]["format"].startswith("308os-internal"))


class TestMetadata(LabCase):
    def test_probe_reports_environment(self):
        p = fsmanifest.probe_support()
        for k in ("os", "symlink", "mode_bits", "chown", "xattr", "selinux", "notes"):
            self.assertIn(k, p)
        if os.name == "nt":
            self.assertFalse(p["mode_bits"] or p["chown"] or p["xattr"] or p["selinux"])
            self.assertTrue(any("Windows" in n for n in p["notes"]))

    def test_declared_metadata_roundtrip_and_diff(self):
        base = self.root / "lab" / "directory" / "base"
        m = fsmanifest.build(base)
        self.assertEqual(m["system/bin/helper"]["mode"], "0755")
        self.assertEqual((m["system/bin/helper"]["uid"], m["system/bin/helper"]["gid"]), (0, 2000))
        self.assertEqual(m["system/bin/helper"]["xattrs"], {"user.lab": "1"})
        self.assertEqual(m["system/bin/helper-link"]["type"], "symlink")
        self.assertEqual(m["system/bin/helper-link"]["link"], "helper")
        self.assertNotIn("308os_fsmeta.json", m)
        with tempfile.TemporaryDirectory() as t:
            w = Path(t) / "w"
            shutil.copytree(base, w, symlinks=True)
            side = fsmanifest.load_meta(w)
            side["system/bin/helper"]["mode"] = "4755"
            side["system/bin/helper"]["selinux"] = "u:object_r:system_file:s0"
            side["system/build.prop"]["uid"] = 1000
            fsmanifest.save_meta(w, side)
            d = fsmanifest.diff(m, fsmanifest.build(w))
            fields = {(x["path"], x["field"]) for x in d["meta_changed"]}
            self.assertEqual(fields, {("system/bin/helper", "mode"), ("system/bin/helper", "selinux"), ("system/build.prop", "uid")})
            self.assertEqual((d["added"], d["removed"], d["content_changed"]), ([], [], []))

    def test_lab_metadata_for_overlay_files(self):
        md = self.fm["directory"]["metadata"]
        self.assertEqual(md["new_apk"]["mode"], "0644")
        self.assertEqual(md["new_apk"]["selinux"], "u:object_r:system_file:s0")   # inerte: SELinux Disabled na central
        self.assertEqual((md["extra_app"]["mode"], md["extra_app"]["uid"], md["extra_app"]["gid"]), ("0640", 1000, 1000))
        self.assertEqual(md["untouched_helper"]["gid"], 2000)
        self.assertTrue(md["symlink"]["preserved"])
        self.assertTrue(any("selinux_context" in w for w in self.fm["directory"]["overlay"]["warnings"]))
        if os.name == "nt":   # no Windows os metadados vêm só do sidecar; nada deve divergir nos arquivos intocados
            self.assertEqual(self.fm["directory"]["diff"]["meta_changed"], [])
            self.assertEqual(self.fm["directory"]["diff"]["content_changed"], [])

    def test_overlay_meta_validation(self):
        self.assertTrue(rb._validate_meta({"mode": "4755"}))
        self.assertTrue(rb._validate_meta({"mode": "99"}))
        self.assertTrue(rb._validate_meta({"uid": -1}))
        self.assertEqual(rb._validate_meta({"mode": "0644", "uid": 0, "gid": 1000}), [])

    @unittest.skipUnless(IS_POSIX, "POSIX: modo/symlink reais (Windows: registrado em probe_support/notes, não testável aqui)")
    def test_posix_real_mode_and_symlink(self):
        with tempfile.TemporaryDirectory() as t:
            r = Path(t)
            (r / "f").write_bytes(b"x")
            os.chmod(r / "f", 0o751)
            os.symlink("f", r / "l")
            m = fsmanifest.build(r)
            self.assertEqual(m["f"]["mode"], "0751")
            self.assertEqual(m["l"]["type"], "symlink")
            self.assertEqual(m["f"]["meta_source"], "stat")
            w = r.parent / (r.name + "_copy")
            try:
                shutil.copytree(r, w, symlinks=True)
                self.assertTrue((w / "l").is_symlink())
                self.assertEqual(fsmanifest.diff(m, fsmanifest.build(w))["identical"], True)
            finally:
                shutil.rmtree(w, ignore_errors=True)

    @unittest.skipUnless(IS_POSIX and hasattr(os, "setxattr"), "xattr real só em Linux com fs que aceite user.*")
    def test_posix_xattr(self):
        if not fsmanifest.probe_support()["xattr"]:
            self.skipTest("fs sem suporte a xattr user.*")
        with tempfile.TemporaryDirectory() as t:
            f = Path(t) / "f"
            f.write_bytes(b"x")
            os.setxattr(f, "user.lab", b"1")
            self.assertEqual(fsmanifest.build(t)["f"]["xattrs"], {"user.lab": "1"})


class TestRecoveryFacts(unittest.TestCase):
    def test_fel_is_family_level_and_dependent_on_otg(self):
        from toolkit import recovery
        procs = {p["id"]: p for p in recovery.PROCEDURES}
        for pid in ("R3", "R4"):
            self.assertEqual(procs[pid]["steps"], [], "nenhum passo executável (flash desabilitado)")
            self.assertNotEqual(procs[pid]["status"], "disponível")
        self.assertIn("OTG", " ".join(procs["R3"]["requires"]))
        self.assertIn("A–A falhou", " ".join(procs["R3"]["requires"]))
        txt = recovery.instructions()
        self.assertIn("Flash está DESABILITADO", txt)
        for needle in ("mmcblk0boot1", "by-name com 16 partições", "/nwdappconfig", "SELinux Disabled", "OTG"):
            self.assertIn(needle, txt)
        self.assertTrue(all(f["status"] and f["source"] for f in recovery.STORAGE_FACTS))


if __name__ == "__main__":
    unittest.main()
