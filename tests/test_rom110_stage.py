"""ROM 1.1.0: staging (rom/ota/stage_110.py). OFFLINE; tudo sintetico em tempdir (APK, CanAllInOne, imagem, aprovacao e zips falsos)."""
import json
import os
import sys
import unittest
import zipfile
from pathlib import Path
from unittest import mock

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = Path(HERE).parent
sys.path.insert(0, HERE)
for _s in ("rom", "rom/ota", "."):
    sys.path.insert(0, str(ROOT / _s))
import make_recipe_100 as mr100  # noqa: E402
import nativeexp_approval as NX  # noqa: E402
import recipe_guard_09 as G  # noqa: E402
import stage_09  # noqa: E402
import stage_100  # noqa: E402
import stage_110  # noqa: E402
from test_rom09_nativeexp import APPROVAL_REL  # noqa: E402
from test_rom09_recipes import AA_ARGS  # noqa: E402
from test_rom110_pipeline import BD, L110, P110, TALK_REL, sha  # noqa: E402  (P110: fixture 1.1 sintetica, sem testes proprios)

ZIPS = ["1_TESTE_nao_grava_1.1.0.zip", "2_INSTALAR_rom_1.1.0.zip", "3_RESTAURAR_original.zip"]


def daemon(rec):
    """sha do daemon que a receita promete (nunca um literal: sobrevive a troca do daemon do perfil)."""
    return next(o for o in rec["operations"] if o["op"] == "replace_system_binary")["new_sha256"]


class TestStage110(P110):
    def setUp(self):
        super().setUp()
        (self.r / "orig.img").write_bytes(b"o")
        for p in (mock.patch.object(stage_09, "ORIG", "orig.img"), mock.patch.object(stage_09, "ORIG_SHA", sha(b"o")),
                  mock.patch.object(stage_09, "need_openssl"), mock.patch.object(stage_09.build_ota, "main", self.fake_ota),
                  mock.patch.object(stage_09, "check_package", lambda *a, **k: [])):
            p.start()
            self.addCleanup(p.stop)

    @staticmethod
    def fake_ota():
        a = sys.argv
        get = lambda k: a[a.index(k) + 1]  # noqa: E731
        with zipfile.ZipFile(os.path.join(get("--out-dir"), get("--name")), "w") as z:
            z.writestr("308os/config", f"MODE={get('--mode')}\nIMG={get('--img-usb')}\nSHA256={get('--sha256')}\nSIZE=1\nSECTORS=0\nMB=0")

    def build_dir(self, rec, sub=BD, read=None):
        d = self.r / sub
        (d / "checks").mkdir(parents=True)
        (d / "checks/SUMMARY.txt").write_text("allowlist=OK content=OK\nAPROVAVEL=SIM\n", encoding="utf-8")
        for n in ("build_prop_cand.txt", "build_prop_orig.txt"):
            (d / "checks" / n).write_text("ro.x=1\n", encoding="utf-8")
        img = rec["image"]["output"]
        (d / img).write_bytes(b"x")
        (d / (img + ".sha256")).write_text(sha(b"x"))
        (d / "recipe.json").write_text(json.dumps(rec), encoding="utf-8")
        pv = G.make_provenance(str(d / "recipe.json"), str(d / img), reader=lambda i: read or daemon(rec), root=str(self.r))
        (d / "provenance.json").write_text(json.dumps(pv), encoding="utf-8")
        return d

    def run_stage(self, mod, argv, read):
        with mock.patch.object(stage_09, "read_gocsdk_sha", lambda i: read):
            return mod.main(argv)

    def test_gera_tres_pacotes_em_pasta_propria_e_verify(self):
        rec = self.r110()
        self.assertEqual(daemon(rec), NX.spec_for(L110).new_sha)                     # fonte unica do perfil
        self.build_dir(rec)
        outra = self.r / "firmware/builds/usb_ROM_100/308OS_STAGING/ROM_100_NATIVE"
        outra.mkdir(parents=True)
        (outra / "intocado").write_bytes(b"1.0")
        self.assertEqual(self.run_stage(stage_110, ["build", "--build-dir", BD], daemon(rec)), 0)
        out = self.r / "firmware/builds/usb_ROM_110/308OS_STAGING/ROM_110_CONECTADA"
        self.assertEqual(sorted(p.name for p in out.glob("*.zip")), ZIPS)
        self.assertEqual(sorted(p.name for p in outra.iterdir()), ["intocado"])
        for z in out.glob("*.zip"):
            self.assertIn("IMG=/usbhost/308OS_STAGING/ROM_110_CONECTADA/", zipfile.ZipFile(z).read("308os/config").decode())
        cfg = zipfile.ZipFile(out / ZIPS[2]).read("308os/config").decode()
        for linha in ("MODE=write", f"SHA256={sha(b'o')}", "/ORIGINAL/system_original.img"):
            self.assertIn(linha, cfg)
        man = json.loads((out / "MANIFEST_RELEASE.json").read_text(encoding="utf-8"))
        self.assertEqual((man["rom"], man["rom_product_version"], man["perfil"], man["status"], man["usb_dir"]),
                         ("7.1-1.1.0-conectada", "1.1.0", "1.1", "NOT_RELEASED", "ROM_110_CONECTADA"))
        self.assertTrue(man["estado"].startswith("CANDIDATA_1_1_0_OFFLINE"))
        self.assertEqual((man["gocsdk_novo_sha256"], man["simulated"]), (daemon(rec), True))
        self.assertEqual(stage_110.main(["verify", "--dir", str(out)]), 0)
        with self.assertRaises(SystemExit):                                          # nunca sobrescreve
            self.run_stage(stage_110, ["build", "--build-dir", BD], daemon(rec))
        (out / ZIPS[0]).write_bytes(b"adulterado")
        self.assertEqual(stage_110.main(["verify", "--dir", str(out)]), 1)

    def test_recusas(self):
        rec = self.r110()
        d = self.build_dir(rec)
        argv = ["build", "--build-dir", BD, "--out", str(self.r / "s")]
        with self.assertRaises(SystemExit):                                          # daemon da 1.0 dentro da imagem
            self.run_stage(stage_110, argv, NX.NEW_SHA)
        for extra in (["--profile", "1.0"], ["--profile=1.0"], ["--nativeexp-approved", APPROVAL_REL], ["--nativeexp-approved=" + APPROVAL_REL]):
            with self.assertRaises(SystemExit):
                self.run_stage(stage_110, argv + extra, daemon(rec))
        with self.assertRaises(SystemExit):                                          # stage 1.0 recusa receita 1.1
            self.run_stage(stage_100, argv, daemon(rec))
        os.remove(d / "provenance.json")
        with self.assertRaises(SystemExit):
            self.run_stage(stage_110, argv, daemon(rec))
        self.assertFalse((self.r / "s").exists())

    def test_recusa_receita_100(self):
        rec = mr100.recipe_100(AA_ARGS, APPROVAL_REL)
        sub = "firmware/builds/308os-7.1-1.0.0-native"
        self.build_dir(rec, sub=sub)
        with self.assertRaises(SystemExit):
            self.run_stage(stage_110, ["build", "--build-dir", sub, "--out", str(self.r / "s")], daemon(rec))
        self.assertFalse((self.r / "s").exists())

    def test_recusa_flags_de_outro_perfil_e_canallinone_no_100(self):
        rec = self.r110()
        flags = next(o for o in rec["operations"] if o["op"] == "add_file" and o["to"] != G.CAI_DST)
        flags["src"] = flags["src"].replace("overlay110/conectada", "overlay100/native")
        d = self.r / "so_receita"
        d.mkdir()
        (d / "recipe.json").write_text(json.dumps(rec), encoding="utf-8")
        with mock.patch.object(G, "guard", lambda *a, **k: []):                      # isola a checagem propria do stage
            with self.assertRaisesRegex(SystemExit, "rom/overlay110/"):
                stage_09.approved_recipe(str(d), TALK_REL, "1.1")
            (d / "recipe.json").write_text(json.dumps(self.r110()), encoding="utf-8")
            self.assertTrue(stage_09.approved_recipe(str(d), TALK_REL, "1.1"))
            with self.assertRaisesRegex(SystemExit, "CanAllInOne"):
                stage_09.approved_recipe(str(d), TALK_REL, "1.0")

    def test_wrapper_sem_hash_literal(self):
        src = (ROOT / "rom/ota/stage_110.py").read_text(encoding="utf-8")
        self.assertNotRegex(src, r"[0-9a-f]{32,}")


if __name__ == "__main__":
    unittest.main()
