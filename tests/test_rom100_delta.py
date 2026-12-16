"""ROM 1.0.0 delta (OFFLINE, sem imagem): perfil derivado da 0.9 nativeexp, guarda 0.9 reusada, manifesto de release com provenance."""
import copy
import json
import os
import sys
import tempfile
import unittest

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(ROOT, "rom"))
import nativeexp_approval as NX  # noqa: E402
import recipe_guard_09 as G  # noqa: E402
import rom100_delta as D  # noqa: E402

ORIG_TREE = os.path.join(ROOT, "firmware", "extracted", "S212101")


def load(rel):
    return json.load(open(os.path.join(ROOT, rel), encoding="utf-8"))


class TestPerfil100(unittest.TestCase):
    def setUp(self):
        self.r09 = load(D.SRC_PROFILE_09)
        self.r100 = D.derive_recipe_100(self.r09)

    def test_versioned_profile_equals_derivation(self):
        self.assertEqual(load(D.PROFILE_100), self.r100)

    def test_label_and_paths(self):
        self.assertEqual(G.recipe_label(self.r100), "7.1-1.0.0-native")
        self.assertEqual(self.r100["image"]["build_dir"], "firmware/builds/308os-7.1-1.0.0-native")
        self.assertEqual(self.r100["rom_product_version"], "1.0.0")

    def test_ops_identical_except_label(self):
        a, b = copy.deepcopy(self.r09["operations"]), copy.deepcopy(self.r100["operations"])
        for ops, lab in ((a, G.LABELS["nativeexp"]), (b, D.LABEL_100)):
            for o in ops:
                if o.get("key") == "ro.308os.rom":
                    self.assertEqual(o["value"], lab)
                    o["value"] = "X"
        self.assertEqual(a, b)

    def test_hashes_come_from_existing_sources(self):
        rsb = [o for o in self.r100["operations"] if o["op"] == "replace_system_binary"][0]
        self.assertEqual(rsb["new_sha256"], NX.NEW_SHA)
        self.assertEqual(rsb["src_sha256"], G.BASE_GOCSDK_SHA)
        self.assertEqual(self.r100["image"]["orig_sha256"], G.ORIG_SHA)
        self.assertFalse(rsb["hardware_field_proven"])

    def test_no_hash_literal_duplicated_in_module(self):
        src = open(os.path.join(ROOT, "rom", "rom100_delta.py"), encoding="utf-8").read()
        for h in (NX.NEW_SHA, G.BASE_GOCSDK_SHA, G.ORIG_SHA):
            self.assertNotIn(h, src)

    def test_window_30_bytes_untouched(self):
        self.assertEqual((NX.WINDOW_LEN, len(NX.ORIG30), len(NX.PATCH30)), (30, 30, 30))

    def test_accepted_by_09_guard(self):
        self.assertEqual(D.problems_100(self.r100, require_original=False), [])

    @unittest.skipUnless(
        any(os.path.isfile(os.path.join(ORIG_TREE, target)) for target in (NX.TARGET, NX.TARGET_IN_IMAGE.lstrip("/"))),
        "firmware original proprietario ausente (fora do Git)",
    )
    def test_original_bytes_when_present(self):
        self.assertEqual(D.problems_100(self.r100, require_original=True), [])


class TestNegativos100(unittest.TestCase):
    def setUp(self):
        self.r = D.derive_recipe_100(load(D.SRC_PROFILE_09))

    def bad(self, edit):
        r = copy.deepcopy(self.r)
        edit(r)
        out = D.problems_100(r)
        self.assertTrue(out)
        return " | ".join(out)

    def test_label_09_refused(self):
        self.bad(lambda r: [o.update(value=D.LABEL_09) for o in r["operations"] if o.get("key") == "ro.308os.rom"])

    def test_wrong_base(self):
        self.assertIn("base", self.bad(lambda r: r["image"].update(orig_sha256="0" * 64)))

    def test_other_candidate_sha(self):
        def e(r):
            [o.update(new_sha256="1" * 64) for o in r["operations"] if o["op"] == "replace_system_binary"]
        self.bad(e)

    def test_field_proven_forged(self):
        def e(r):
            [o.update(hardware_field_proven=True) for o in r["operations"] if o["op"] == "replace_system_binary"]
        self.bad(e)

    def test_remove_app_refused(self):
        self.bad(lambda r: r["operations"].append({"op": "remove_app", "package": "com.nwd.kernel"}))

    def test_lab_refused(self):
        self.bad(lambda r: r.update(lab_only=True, install=False))

    def test_wrong_version_and_path(self):
        self.bad(lambda r: r.update(rom_product_version="0.9.0"))
        self.bad(lambda r: r["image"].update(build_dir="firmware/builds/../x"))

    def test_09_guard_unchanged_still_refuses_100_label_directly(self):
        self.assertTrue(G.guard(self.r, "build_nativeexp", approval=D.APPROVAL_09))


class TestManifesto100(unittest.TestCase):
    def setUp(self):
        self.p = D.derive_recipe_100(load(D.SRC_PROFILE_09))

    def test_no_image_is_simulated_not_real(self):
        m = D.build_manifest(self.p, system_img=None, git="a" * 40)
        self.assertTrue(m["provenance"]["simulated"])
        self.assertFalse(m["provenance"]["build_real_declared"])
        self.assertIn("build real NAO declarado", m["provenance"]["note"])
        self.assertEqual(m["artifacts"]["system_image_sha256"], "NOT_BUILT")
        self.assertTrue(all(v == "NOT_RUN" for v in m["gates"].values()))
        self.assertEqual(m["status"], "NOT_RELEASED")
        self.assertEqual(D.manifest_problems(m), [])

    def test_with_mock_image_hashes_but_never_declares_real(self):
        with tempfile.TemporaryDirectory() as t:
            p = os.path.join(t, "system.img")
            open(p, "wb").write(b"mock")
            m = D.build_manifest(self.p, system_img=p, git="b" * 40)
        self.assertEqual(len(m["artifacts"]["system_image_sha256"]), 64)
        self.assertFalse(m["provenance"]["simulated"])
        self.assertFalse(m["provenance"]["build_real_declared"])

    def test_contradictory_manifest_refused(self):
        m = D.build_manifest(self.p, git="c" * 40)
        m["provenance"]["build_real_declared"] = True
        self.assertTrue(D.manifest_problems(m))
        m = D.build_manifest(self.p, git="")
        self.assertTrue(D.manifest_problems(m))

    def test_hash_divergence_refused(self):
        m = D.build_manifest(self.p, git="d" * 40)
        m["patch"]["gocsdk_candidate_sha256"] = "2" * 64
        self.assertTrue(D.manifest_problems(m))

    def test_git_sha_shape(self):
        s = D.git_sha()
        self.assertTrue(s == "UNKNOWN" or len(s) == 40)


if __name__ == "__main__":
    unittest.main()
