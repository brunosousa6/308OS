"""ROM 1.0.0: guarda/stage/receita por PERFIL (perfil 0.9 = padrao inalterado). OFFLINE; tudo sintetico em tempdir (APK = zip falso, ELF falso,
constantes de rom/nativeexp_approval.py trocadas por mock so no processo, como nos testes 0.9). Nenhum build real, nenhuma imagem real, nenhum pendrive."""
import copy
import hashlib
import json
import os
import shutil
import subprocess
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
import rom100_delta as D  # noqa: E402
import stage_09  # noqa: E402
import stage_100  # noqa: E402
from test_rom09_nativeexp import NXTmp, APPROVAL_REL, CAND_REL  # noqa: E402
from test_rom09_recipes import AA_ARGS  # noqa: E402

BD = "firmware/builds/308os-7.1-1.0.0-native"


def sha(b):
    return hashlib.sha256(b).hexdigest()


class P100(NXTmp):
    def setUp(self):
        super().setUp()
        shutil.copytree(ROOT / "rom/overlay100", self.r / "rom/overlay100")
        for p in (mock.patch.object(G, "ROOT_DIR", str(self.r)), mock.patch.object(stage_09, "ROOT", str(self.r)), mock.patch.object(stage_09, "SIZE", 1)):
            p.start()
            self.addCleanup(p.stop)

    def r100(self):
        return mr100.recipe_100(AA_ARGS, APPROVAL_REL)

    def g(self, r, ctx="build_nativeexp", approval=APPROVAL_REL, profile="1.0"):
        return G.guard(r, ctx, root=str(self.r), approval=approval, profile=profile)


class TestPerfis(unittest.TestCase):
    def test_rotulos_coerentes_e_sem_hash_duplicado(self):
        self.assertEqual(G.PROFILES["0.9"]["label"], NX.LABEL)
        self.assertEqual(G.PROFILES["1.0"]["label"], D.LABEL_100)
        self.assertEqual(NX.LABELS, tuple(p["label"] for p in G.PROFILES.values()))
        self.assertEqual(G.NX_LABELS, NX.LABELS)
        self.assertEqual(G.DEFAULT_PROFILE, "0.9")
        self.assertEqual(G.PROFILES["1.0"]["usb_dir"], "ROM_100_NATIVE")
        for f in ("rom/make_recipe_100.py", "rom/ota/stage_100.py", "rom/build_100.sh"):
            src = (ROOT / f).read_text(encoding="utf-8")
            for h in (G.ORIG_SHA, G.BASE_GOCSDK_SHA, NX.NEW_SHA, NX.ORIG30.hex(), NX.PATCH30.hex()):
                self.assertNotIn(h, src, f)

    def test_perfil_desconhecido_aborta(self):
        with self.assertRaises(SystemExit):
            G.get_profile("2.0")
        with self.assertRaises(SystemExit):
            G.guard({}, "build_nativeexp", profile="0.8")


class TestMakeRecipe100(P100):
    def test_receita_100_com_apk_ficticio(self):
        r = self.r100()
        self.assertEqual((r["name"], r["image"]["build_dir"], r["rom_product_version"]), ("308os-7.1-1.0.0-native", BD, "1.0.0"))
        self.assertEqual(G.recipe_label(r), "7.1-1.0.0-native")
        self.assertEqual(self.g(r), [])
        self.assertEqual(D.problems_100(r, root=str(self.r), approval=APPROVAL_REL), [])
        rsb = [o for o in r["operations"] if o["op"] == "replace_system_binary"]
        self.assertEqual((len(rsb), rsb[0]["new_sha256"], rsb[0]["src_sha256"]), (1, NX.NEW_SHA, G.BASE_GOCSDK_SHA))
        self.assertEqual(r["image"]["orig_sha256"], G.ORIG_SHA)
        self.assertEqual(r["operations"][0]["src"], AA_ARGS)
        self.assertNotIn(str(self.r), json.dumps(r))
        self.assertNotIn("lab_only", r)

    def test_imagem_100_nao_carrega_flags_09(self):
        r = self.r100()
        af = [o for o in r["operations"] if o["op"] == "add_file"]
        self.assertEqual(len(af), 1)
        self.assertEqual(af[0]["src"], "rom/overlay100/native/308os_rom_features.json")
        raw = (ROOT / af[0]["src"]).read_bytes()
        self.assertEqual(af[0]["sha256"], sha(raw))
        fl = json.loads(raw)
        self.assertEqual(fl["rom"], "7.1-1.0.0-native")
        self.assertNotIn(b"0.9", raw)
        f09 = json.loads((ROOT / "rom/overlay09/nativeexp/308os_rom_features.json").read_bytes())
        self.assertEqual(fl["features"], f09["features"])                       # so o rotulo muda
        self.assertNotEqual(af[0]["sha256"], sha((ROOT / "rom/overlay09/nativeexp/308os_rom_features.json").read_bytes()))
        # recipe com flags 0.9 e recusada no stage
        d = self.r / "firmware/builds/308os-7.1-1.0.0-native"
        d.mkdir(parents=True)
        r09f = copy.deepcopy(r)
        [o.update(src="rom/overlay09/nativeexp/308os_rom_features.json") for o in r09f["operations"] if o["op"] == "add_file"]
        (d / "recipe.json").write_text(json.dumps(r09f), encoding="utf-8")
        with self.assertRaises(SystemExit) as c:
            stage_09.approved_recipe(str(d), APPROVAL_REL, "1.0")
        self.assertIn("overlay100", str(c.exception))

    def test_guarda_09_padrao_recusa_receita_100(self):
        r = self.r100()
        self.assertTrue(G.guard(r, "build_nativeexp", root=str(self.r), approval=APPROVAL_REL))        # sem perfil = 0.9
        self.assertTrue(G.guard(r, "build", root=str(self.r)))
        self.assertTrue(G.guard(r, "stage", root=str(self.r)))

    def test_apk_recusado(self):
        self.write_apk(self.apk, names=("classes.dex",))                                            # sem .so ARMv7 (emu)
        with self.assertRaises(SystemExit):
            self.r100()
        self.write_apk(self.apk)
        with self.assertRaises(SystemExit):
            mr100.recipe_100(str(self.r.parent / "fora.apk"), APPROVAL_REL)                          # fora do projeto

    def test_main_exige_out_e_nao_sobrescreve(self):
        out = self.r / "saida_100.json"
        with self.assertRaises(SystemExit):
            mr100.main(["--shell-apk", AA_ARGS])                                                     # --out obrigatorio (argparse)
        mr100.main(["--shell-apk", AA_ARGS, "--out", "saida_100.json"])
        self.assertEqual(self.g(json.loads(out.read_text(encoding="utf-8"))), [])
        with self.assertRaises(SystemExit):
            mr100.main(["--shell-apk", AA_ARGS, "--out", "saida_100.json"])


class TestNegativos100(P100):
    def aborts(self, mutate, msg, **kw):
        r = copy.deepcopy(self.r100())
        mutate(r)
        out = self.g(r, **kw) + D.problems_100(r, root=str(self.r), approval=APPROVAL_REL)
        self.assertTrue(out, msg)

    def test_perfil_100_sobre_imagem_nao_original(self):
        self.aborts(lambda r: r["image"].update(orig_sha256="ab" * 32), "orig_sha256")
        self.aborts(lambda r: r["image"].update(orig_manifest="backups/outra/manifest.json"), "orig_manifest")

    def test_janela_alterada_fora_dos_30_bytes(self):
        rec = self.r100()                                                                            # receita valida gerada ANTES de adulterar os arquivos
        self.assertEqual(self.g(rec), [])
        (self.r / CAND_REL).write_bytes(bytes([self.new[0] ^ 1]) + self.new[1:])                      # 1 byte fora da janela
        self.assertTrue(self.g(rec))
        (self.r / CAND_REL).write_bytes(self.new)
        self.assertEqual(self.g(rec), [])
        self.write_approval(self.approval(patch_window_offset_hex="0x%x..0x%x" % (self.off + 1, self.off + 30)))      # janela deslocada no manifesto
        self.assertTrue(self.g(rec))
        self.write_approval(self.approval(patch_window_length=31))
        self.assertTrue(self.g(rec))
        self.write_approval(self.approval())
        self.assertEqual(self.g(rec), [])

    def test_label_prefixo_e_versao_errados(self):
        def prop(v):
            return lambda r: [o.update(value=v) for o in r["operations"] if o.get("key") == "ro.308os.rom"]
        for v in ("7.1-0.9-nativeexp", "7.1-1.0.0-compat", "7.1-1.0.1-native", "7.1-0.9-compat", ""):
            self.aborts(prop(v), v)
        self.aborts(lambda r: r["image"].update(build_dir="firmware/builds/308os-7.1-0.9-nativeexp"), "build_dir 0.9")
        self.aborts(lambda r: r["image"].update(build_dir="firmware/builds/outro"), "build_dir outro")
        self.aborts(lambda r: r["image"].update(build_dir="firmware/builds/308os-7.1-1.0.0-native/../x"), "build_dir ..")
        self.aborts(lambda r: r["image"].update(build_dir="/abs/308os-7.1-1.0.0-native"), "build_dir abs")
        self.aborts(lambda r: r.update(name="308os-7.1-0.9-nativeexp"), "name")
        self.aborts(lambda r: r.update(name="outro"), "name outro")
        self.aborts(lambda r: r["image"].update(output="../x.img"), "output")
        self.aborts(lambda r: r.update(rom_product_version="0.9"), "versao 0.9")
        self.aborts(lambda r: r.update(rom_product_version="1.0.1"), "versao 1.0.1")
        self.aborts(lambda r: r.update(lab_only=True), "lab")

    def test_ops_proibidas_e_gocsdk_errado(self):
        self.aborts(lambda r: r["operations"].append({"op": "remove_app", "package": "com.nwd.audioset"}), "remove_app")
        self.aborts(lambda r: r["operations"].append({"op": "set_prop", "key": "ro.debuggable", "value": "1"}), "set_prop")
        self.aborts(lambda r: [o.update(new_sha256="ab" * 32) for o in r["operations"] if o["op"] == "replace_system_binary"], "new_sha256")
        self.aborts(lambda r: [o.update(src_sha256="ab" * 32) for o in r["operations"] if o["op"] == "replace_system_binary"], "src_sha256")
        self.aborts(lambda r: r["operations"].append(copy.deepcopy([o for o in r["operations"] if o["op"] == "replace_system_binary"][0])), "2 ops")
        self.aborts(lambda r: [o.update(hardware_field_proven=True) for o in r["operations"] if o["op"] == "replace_system_binary"], "campo")
        self.aborts(lambda r: r["operations"][0].update(versionCode=49), "vc49")

    def test_contextos_sem_selecao_explicita_e_sem_aprovacao(self):
        r = self.r100()
        for ctx in ("build", "stage"):
            self.assertTrue(self.g(r, ctx=ctx), ctx)
        self.assertTrue(self.g(r, approval=None))
        self.assertTrue(self.g(r, approval="rom/nao_existe.json"))
        self.assertTrue(self.g(r, ctx="stage_nativeexp", profile="0.9"))

    def test_cli_guarda_com_e_sem_perfil(self):
        f = self.r / "r100.json"
        f.write_text(json.dumps(self.r100()), encoding="utf-8")
        self.assertEqual(G.main(["check", str(f), "build_nativeexp", APPROVAL_REL, "--profile", "1.0"]), 0)
        self.assertEqual(G.main(["check", str(f), "build_nativeexp", APPROVAL_REL]), 4)
        self.assertEqual(G.main(["check", str(f), "build", "--profile", "1.0"]), 2)
        with self.assertRaises(SystemExit):
            G.main(["check", str(f), "build_nativeexp", APPROVAL_REL, "--profile", "9.9"])


class TestStage100(P100):
    def build_dir(self, rec=None, gocsdk=None, sub=BD):
        d = self.r / sub
        (d / "checks").mkdir(parents=True)
        (d / "checks/SUMMARY.txt").write_text("allowlist=OK content=OK\nAPROVAVEL=SIM\n", encoding="utf-8")
        for n in ("build_prop_cand.txt", "build_prop_orig.txt"):
            (d / "checks" / n).write_text("ro.x=1\n", encoding="utf-8")
        rec = rec or self.r100()
        img = rec["image"]["output"]
        (d / img).write_bytes(b"x")
        (d / (img + ".sha256")).write_text(sha(b"x"))
        (d / "recipe.json").write_text(json.dumps(rec), encoding="utf-8")
        pv = G.make_provenance(str(d / "recipe.json"), str(d / img), reader=lambda i: gocsdk or NX.NEW_SHA, root=str(self.r))
        (d / "provenance.json").write_text(json.dumps(pv), encoding="utf-8")
        return d

    @staticmethod
    def fake_ota():
        a = sys.argv
        get = lambda k: a[a.index(k) + 1]  # noqa: E731
        with zipfile.ZipFile(os.path.join(get("--out-dir"), get("--name")), "w") as z:
            z.writestr("308os/config", f"MODE={get('--mode')}\nIMG={get('--img-usb')}\nSHA256={get('--sha256')}\nSIZE=1\nSECTORS=0\nMB=0")

    def run_stage(self, argv, gocsdk=None, real_size=None):
        (self.r / "orig.img").write_bytes(b"o")
        ps = [mock.patch.object(stage_09, "need_openssl"), mock.patch.object(stage_09, "ORIG", "orig.img"), mock.patch.object(stage_09, "ORIG_SHA", sha(b"o")),
              mock.patch.object(stage_09.build_ota, "main", self.fake_ota), mock.patch.object(stage_09, "check_package", lambda *a, **k: []),
              mock.patch.object(stage_09, "read_gocsdk_sha", lambda i: gocsdk or NX.NEW_SHA)]
        if real_size is not None:
            ps.append(mock.patch.object(stage_09, "REAL_SIZE", real_size))
        for p in ps:
            p.start()
        try:
            return stage_100.main(argv)
        finally:
            for p in reversed(ps):
                p.stop()

    def test_stage_gera_pacotes_manifesto_e_sums(self):
        self.build_dir()
        self.assertEqual(self.run_stage(["build", "--build-dir", BD, "--out", str(self.r / "saida")]), 0)
        out = self.r / "saida/308OS_STAGING/ROM_100_NATIVE"
        self.assertEqual(sorted(p.name for p in out.glob("*.zip")), ["1_TESTE_nao_grava_1.0.0.zip", "2_INSTALAR_rom_1.0.0.zip", "3_RESTAURAR_original.zip"])
        for outra in ("ROM_09", "ROM_09_NATIVEEXP"):
            self.assertFalse((self.r / "saida/308OS_STAGING" / outra).exists())
        man = json.loads((out / "MANIFEST_RELEASE.json").read_text(encoding="utf-8"))
        self.assertEqual((man["rom"], man["rom_product_version"], man["perfil"], man["status"]), ("7.1-1.0.0-native", "1.0.0", "1.0", "NOT_RELEASED"))
        self.assertEqual((man["build_real_declared"], man["simulated"], man["hardware_field_proven"], man["gocsdk_novo_sha256"]), (False, True, False, NX.NEW_SHA))
        self.assertEqual(man["original_sha256"], sha(b"o"))
        for z in out.glob("*.zip"):
            cfg = zipfile.ZipFile(z).read("308os/config").decode()
            self.assertIn("/usbhost/308OS_STAGING/ROM_100_NATIVE/", cfg)
            self.assertNotIn("ROM_09", cfg)
        self.assertIn("system_original.img", (out / "SHA256SUMS.txt").read_text(encoding="utf-8"))
        self.assertEqual(stage_09.main(["verify", "--dir", str(out)]), 0)
        with self.assertRaises(SystemExit):                                                          # nao sobrescreve
            self.run_stage(["build", "--build-dir", BD, "--out", str(self.r / "saida")])

    def test_build_real_declarado_so_com_imagem_real(self):
        self.build_dir()
        self.run_stage(["build", "--build-dir", BD, "--out", str(self.r / "real")], real_size=1)       # imagem de tamanho "real" (mock): declara
        man = json.loads((self.r / "real/308OS_STAGING/ROM_100_NATIVE/MANIFEST_RELEASE.json").read_text(encoding="utf-8"))
        self.assertEqual((man["build_real_declared"], man["simulated"]), (True, False))

    def test_stage_recusas(self):
        d = self.build_dir()
        with self.assertRaises(SystemExit):                                                          # gocsdk errado dentro da imagem
            self.run_stage(["build", "--build-dir", BD, "--out", str(self.r / "a")], gocsdk=NX.BASE_SHA)
        for flag in (["--profile", "0.9"], ["--nativeexp-approved", APPROVAL_REL]):                  # perfil/aprovacao sao fixos no wrapper
            with self.assertRaises(SystemExit):
                self.run_stage(["build", "--build-dir", BD, "--out", str(self.r / "b")] + flag)
        with self.assertRaises(SystemExit):                                                          # stage_09 padrao (0.9) recusa receita 1.0
            self.run_stage_09(["build", "--build-dir", BD, "--out", str(self.r / "c"), "--nativeexp-approved", APPROVAL_REL])
        with self.assertRaises(SystemExit):                                                          # perfil 1.0 sem aprovacao
            self.run_stage_09(["build", "--build-dir", BD, "--out", str(self.r / "d"), "--profile", "1.0"])
        with self.assertRaises(SystemExit):                                                          # sem provenance
            os.remove(d / "provenance.json")
            self.run_stage(["build", "--build-dir", BD, "--out", str(self.r / "e")])
        self.assertFalse((self.r / "saida").exists())

    def run_stage_09(self, argv):
        (self.r / "orig.img").write_bytes(b"o")
        with mock.patch.object(stage_09, "need_openssl"), mock.patch.object(stage_09, "ORIG", "orig.img"), mock.patch.object(stage_09, "ORIG_SHA", sha(b"o")), \
                mock.patch.object(stage_09.build_ota, "main", self.fake_ota), mock.patch.object(stage_09, "check_package", lambda *a, **k: []), \
                mock.patch.object(stage_09, "read_gocsdk_sha", lambda i: NX.NEW_SHA):
            return stage_09.main(argv)

    def test_stage_recusa_receita_09_com_perfil_100(self):
        r09 = self.gen_nx()
        self.build_dir(rec=r09, sub="firmware/builds/308os-7.1-0.9-nativeexp")
        with self.assertRaises(SystemExit):
            self.run_stage(["build", "--build-dir", "firmware/builds/308os-7.1-0.9-nativeexp", "--out", str(self.r / "x")])

    def test_copy_so_para_a_pasta_do_perfil(self):
        src = self.r / "src"
        src.mkdir()
        (src / "a.bin").write_bytes(b"abc")
        (src / "MANIFEST_RELEASE.json").write_text(json.dumps({"variante": "nativeexp", "perfil": "1.0"}), encoding="utf-8")
        stage_09.write_sums(str(src))
        ok = self.r / "usb" / "308OS_STAGING" / "ROM_100_NATIVE"
        self.assertEqual(stage_09.main(["copy", "--dir", str(src), "--dest", str(ok)]), 0)
        for ruim in (self.r / "u2" / "308OS_STAGING" / "ROM_09_NATIVEEXP", self.r / "u3" / "308OS_STAGING" / "ROM_09", self.r / "u4" / "ROM_100_NATIVE"):
            with self.assertRaises(SystemExit):
                stage_09.main(["copy", "--dir", str(src), "--dest", str(ruim)])
            self.assertFalse(ruim.exists())


class TestScripts100(unittest.TestCase):
    def test_build_100_so_chama_build_09_com_perfil_1_0(self):
        s = (ROOT / "rom/build_100.sh").read_text(encoding="utf-8")
        self.assertIn("build_09.sh", s)
        self.assertIn("--profile 1.0 --nativeexp-approved rom/rom09_nativeexp_approval.json", s)
        b = (ROOT / "rom/build_09.sh").read_text(encoding="utf-8")
        self.assertIn('PROFILE="0.9"', b)                                   # padrao 0.9
        self.assertIn('"$PFX"', b)
        self.assertNotIn("INJECT_ENABLE_REPLACE_BINARY=1", b + s)
        for f in ("rom/build_100.sh", "rom/build_09.sh"):
            bash = shutil.which("bash")
            if bash:                                                         # so sintaxe (-n): nada e executado
                r = subprocess.run([bash, "-n", str(ROOT / f)], capture_output=True, text=True)
                self.assertEqual(r.returncode, 0, r.stderr)

    def test_check_images_aceita_os_dois_rotulos(self):
        self.assertIn("in NX.LABELS", (ROOT / "rom/check_images.sh").read_text(encoding="utf-8"))


if __name__ == "__main__":
    unittest.main()
