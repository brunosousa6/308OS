"""Esteira de receitas da ROM 0.9 (make_recipe_09, recipe_guard_09, negative_cases_09, build_09.sh, negative_control_09.sh, stage_09). OFFLINE.
Tudo sintético em tempdir (APK = zip falso, ELF falso, medição simulada). Nada toca imagem, central ou binário real; o único arquivo real lido
é a receita compat versionada (se existir) e hashes de arquivos do repositório."""
import copy
import hashlib
import json
import os
import shutil
import subprocess
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest import mock

ROOT = Path(__file__).resolve().parent.parent
for sub in ("rom", "rom/ota"):
    sys.path.insert(0, str(ROOT / sub))
import inject_plan as ip  # noqa: E402
import make_recipe_09 as mr  # noqa: E402
import negative_cases_09 as nc  # noqa: E402
import recipe_guard_09 as G  # noqa: E402
import stage_09  # noqa: E402

AA_ARGS = "backups/apk/50_launcher_x.apk"


def sha(b):
    return hashlib.sha256(b).hexdigest()


def measure_ok(vc=50, **kw):
    m = {"real": False, "package": G.SHELL_PKG, "versionCode": vc, "versionName": "9.9.9-teste", "minSdk": 25, "home_activity": "x.Home",
         "signer_count": 1, "signer_sha256": G.SIGNER, "signer_sha256_all": [G.SIGNER], "apk_sha256": "00"}
    m.update(kw)
    return lambda apk, root: m


class Tmp(unittest.TestCase):
    """ROOT falso: overlay09, APK sintético (zip), árvore original sintética, binário novo sintético e manifesto."""

    def setUp(self):
        self.t = tempfile.TemporaryDirectory()
        self.addCleanup(self.t.cleanup)
        self.r = Path(self.t.name)
        shutil.copytree(ROOT / "rom/overlay09", self.r / "rom/overlay09")
        (self.r / "backups/apk").mkdir(parents=True)
        self.apk = self.r / AA_ARGS
        self.write_apk(self.apk)
        self.orig = nc.make_elf(extra=b"ORIG")
        self.new = nc.make_elf(extra=b"NEW!!")
        (self.r / G.ORIG_TREE / "system/bin").mkdir(parents=True)
        (self.r / G.ORIG_TREE / ip.RSB_ALLOWLIST[0]).write_bytes(self.orig)
        (self.r / "ev").mkdir()
        (self.r / "ev/new.bin").write_bytes(self.new)
        self.manifest({"BT_PATCH_PROVEN": 1, "evidence": ["20 reconexões (SINTÉTICO)"], "new_sha256": sha(self.new), "new_file": "ev/new.bin"})
        for p in (mock.patch.object(mr, "ROOT", str(self.r)), mock.patch.dict(ip.KNOWN_BASES, {ip.RSB_ALLOWLIST[0]: sha(self.orig)}),
                  mock.patch.object(mr.apk_measure, "measure", measure_ok())):
            p.start()
            self.addCleanup(p.stop)

    @staticmethod
    def write_apk(path, names=("lib/armeabi-v7a/libusb1.0.so", "classes.dex")):
        with zipfile.ZipFile(path, "w") as z:
            for n in names:
                z.writestr(n, b"x")

    def manifest(self, man, name="ev/man.json"):
        (self.r / name).write_text(json.dumps(man), encoding="utf-8")
        return str(self.r / name)

    def gen(self, variant="compat", ev=None, build=None):
        return mr.recipe(AA_ARGS, build or f"308os-{G.LABELS[variant]}", variant, ev)


class TestCompat(Tmp):
    def test_compat_gerada_sem_replace_system_binary_e_so_ops_da_08(self):
        d = self.gen()
        self.assertEqual([o["op"] for o in d["operations"]], ["add_app", "add_file", "set_prop", "set_prop"])
        self.assertNotIn("replace_system_binary", json.dumps(d))
        self.assertNotIn("remove_app", json.dumps(d))
        self.assertNotIn("lab_only", d)
        self.assertEqual({o["key"]: o["value"] for o in d["operations"][2:]},
                         {"persist.nwd.launcher.default": "br.os308.shell", "ro.308os.rom": "7.1-0.9-compat"})
        self.assertEqual(d["image"]["orig_sha256"], G.ORIG_SHA)
        self.assertEqual(d["image"]["build_dir"], "firmware/builds/308os-7.1-0.9-compat")
        self.assertEqual(G.guard(d, "build"), [])
        self.assertEqual(G.guard(d, "stage"), [])

    def test_receita_so_tem_caminhos_relativos(self):
        d = self.gen()
        for o in d["operations"]:
            for k in ("src", "to"):
                if k in o:
                    self.assertFalse(os.path.isabs(o[k]) or ":" in o[k], o[k])
        self.assertNotIn(str(self.r), json.dumps(d))

    def test_vc_menor_que_50_recusa(self):
        for vc in (38, 49):
            with mock.patch.object(mr.apk_measure, "measure", measure_ok(vc)):
                with self.assertRaises(SystemExit) as c:
                    self.gen()
            self.assertIn(f"vc{vc}", str(c.exception))
        with mock.patch.object(mr.apk_measure, "measure", measure_ok(50)):
            self.assertEqual(self.gen()["operations"][0]["versionCode"], 50)
        with mock.patch.object(mr.apk_measure, "measure", measure_ok(51)):
            self.assertEqual(self.gen()["operations"][0]["versionCode"], 51)

    def test_assinante_pacote_e_home_recusados(self):
        for kw in ({"signer_sha256": "ab" * 32}, {"package": "com.outro.app"}, {"home_activity": None}, {"signer_count": 2}, {"minSdk": 26}):
            with mock.patch.object(mr.apk_measure, "measure", measure_ok(50, **kw)):
                with self.assertRaises(SystemExit, msg=str(kw)):
                    self.gen()

    def test_variante_emu_recusada(self):
        self.write_apk(self.apk, names=("classes.dex",))                          # -Pemu: sem lib/**
        with self.assertRaises(SystemExit) as c:
            self.gen()
        self.assertIn("emu", str(c.exception))
        self.write_apk(self.apk, names=("lib/x86_64/libx.so", "classes.dex"))     # só x86
        with self.assertRaises(SystemExit):
            self.gen()
        self.write_apk(self.apk, names=("lib/armeabi-v7a/libx.so", "lib/x86/libx.so"))   # mistura
        with self.assertRaises(SystemExit):
            self.gen()
        emu = self.r / "backups/apk/50_emu_x.apk"
        self.write_apk(emu)
        with self.assertRaises(SystemExit):
            mr.recipe("backups/apk/50_emu_x.apk", "308os-7.1-0.9-compat")

    def test_flags_iguais_as_da_08_so_o_rotulo_muda(self):
        f8 = json.loads((ROOT / "rom/overlay08/308os_rom_features.json").read_text(encoding="utf-8"))
        for v, label in G.LABELS.items():
            raw = (ROOT / f"rom/overlay09/{v}/308os_rom_features.json").read_bytes()
            self.assertNotIn(b"\r", raw)
            d = json.loads(raw)
            self.assertEqual(d["rom"], label)
            self.assertEqual(d["features"], f8["features"])
            self.assertEqual(d["features"]["raise_trip_query"], "off")

    def test_protegidos_nao_sao_removidos_e_o_checklist_passa(self):
        from toolkit import rombuilder, romprofiles
        d = self.gen()
        chk = rombuilder.essential_checklist(d, romprofiles.essential_set([]))
        self.assertTrue(chk["ok"], chk["errors"])
        for pkg in G.NEVER_REMOVE:
            self.assertIn(pkg, set(rombuilder.PROTECTED) | set(romprofiles.essential_set([])))
        # remover qualquer protegido por receita: guarda 0.9 E checklist/inject_plan recusam
        for pkg in G.NEVER_REMOVE:
            r = copy.deepcopy(d)
            r["operations"].append({"op": "remove_app", "package": pkg, "mode": "disable", "evidence": "x", "reversal": "x",
                                    "apk_path": "system/app/X/X.apk"})
            self.assertTrue(G.guard(r, "build"), pkg)
            self.assertFalse(rombuilder.essential_checklist(r, romprofiles.essential_set([]))["ok"], pkg)

    def test_guarda_recusa_base_errada_alvos_e_ops_estranhas(self):
        d = self.gen()
        casos = []
        r = copy.deepcopy(d); r["image"]["orig_sha256"] = "00" * 32; casos.append(r)
        r = copy.deepcopy(d); r["image"]["build_dir"] = "firmware/builds/308os-7.1-0.8-integrado"; casos.append(r)
        r = copy.deepcopy(d); r["operations"][0]["versionCode"] = 49; casos.append(r)
        r = copy.deepcopy(d); r["operations"][0]["signer_sha256"] = "ab" * 32; casos.append(r)
        r = copy.deepcopy(d); r["operations"][1]["to"] = "system/bin/gocsdk_xr829"; casos.append(r)
        r = copy.deepcopy(d); r["operations"][1]["to"] = "system/etc/init.nwd.rc"; casos.append(r)
        r = copy.deepcopy(d); r["operations"].append({"op": "flash", "target": "boot.img"}); casos.append(r)
        r = copy.deepcopy(d); r["operations"][3]["value"] = "7.1-0.8-integrado"; casos.append(r)
        r = copy.deepcopy(d); r["operations"].append({"op": "set_prop", "key": "ro.product.model", "value": "x"}); casos.append(r)
        r = copy.deepcopy(d); r["operations"].append({"op": "replace_system_binary", "path": ip.RSB_ALLOWLIST[0]}); casos.append(r)  # compat não leva
        for i, r in enumerate(casos):
            self.assertTrue(G.guard(r, "build"), i)


class TestNative(Tmp):
    def test_native_sem_manifesto_recusa(self):
        with self.assertRaises(SystemExit) as c:
            self.gen("native")
        self.assertIn("evidence-manifest", str(c.exception))
        with self.assertRaises(SystemExit):
            self.gen("native", ev=str(self.r / "nao-existe.json"))

    def test_manifesto_so_vale_com_native(self):
        for v in ("compat", "lab"):
            with self.assertRaises(SystemExit):
                self.gen(v, ev=str(self.r / "ev/man.json"))

    def test_native_com_bt_patch_proven_invalido_recusa(self):
        base = {"evidence": ["x"], "new_sha256": sha(self.new), "new_file": "ev/new.bin"}
        for proven in (0, False, True, "1", None, 2):
            p = self.manifest(dict(base, BT_PATCH_PROVEN=proven))
            with self.assertRaises(SystemExit, msg=repr(proven)):
                self.gen("native", ev=p)
        with self.assertRaises(SystemExit):
            self.gen("native", ev=self.manifest(base))                                  # sem a chave
        for bad in ({"evidence": []}, {"evidence": [""]}, {"new_sha256": "zz"}, {"new_file": ""}):
            with self.assertRaises(SystemExit, msg=str(bad)):
                self.gen("native", ev=self.manifest(dict(base, BT_PATCH_PROVEN=1, **bad)))
        (self.r / "ev/lixo.json").write_text("{nao json", encoding="utf-8")
        with self.assertRaises(SystemExit):
            self.gen("native", ev=str(self.r / "ev/lixo.json"))

    def test_native_com_binario_ruim_recusa(self):
        for kw in (dict(machine=3), dict(machine=183, ei_class=2), dict(ei_data=2)):
            bad = nc.make_elf(extra=b"X", **kw)
            (self.r / "ev/new.bin").write_bytes(bad)
            p = self.manifest({"BT_PATCH_PROVEN": 1, "evidence": ["x"], "new_sha256": sha(bad), "new_file": "ev/new.bin"})
            with self.assertRaises(SystemExit, msg=str(kw)):
                self.gen("native", ev=p)
        (self.r / "ev/new.bin").write_bytes(self.new)                                    # sha diferente do manifesto
        p = self.manifest({"BT_PATCH_PROVEN": 1, "evidence": ["x"], "new_sha256": "ab" * 32, "new_file": "ev/new.bin"})
        with self.assertRaises(SystemExit):
            self.gen("native", ev=p)
        (self.r / G.ORIG_TREE / ip.RSB_ALLOWLIST[0]).write_bytes(nc.make_elf(extra=b"OUTRO"))   # original da árvore diverge da base
        with self.assertRaises(SystemExit):
            self.gen("native", ev=self.manifest({"BT_PATCH_PROVEN": 1, "evidence": ["x"], "new_sha256": sha(self.new), "new_file": "ev/new.bin"}))

    def test_native_com_manifesto_valido_emite_a_op_mas_o_plano_a_mantem_desligada(self):
        d = self.gen("native", ev=str(self.r / "ev/man.json"))
        ops = d["operations"]
        self.assertEqual([o["op"] for o in ops], ["add_app", "add_file", "set_prop", "set_prop", "replace_system_binary"])
        self.assertEqual({o["key"]: o["value"] for o in ops[2:4]}["ro.308os.rom"], "7.1-0.9-native")
        op = ops[4]
        self.assertEqual(op["path"], "system/bin/gocsdk_xr829")
        self.assertEqual(op["new_sha256"], sha(self.new))
        self.assertEqual(op["evidence_manifest"], "ev/man.json")
        self.assertEqual(op["evidence_manifest_sha256"], sha((self.r / "ev/man.json").read_bytes()))
        for k in ("src_sha256", "orig_tree", "new_file", "max_bytes", "meta", "orig_meta", "selinux_label", "orig_selinux_label"):
            self.assertIn(k, op)
        self.assertEqual((op["meta"]["mode"], op["meta"]["uid"], op["meta"]["gid"]), ("0755", 0, 2000))
        self.assertEqual(G.guard(d, "build"), [])
        self.assertTrue(G.guard(d, "stage"))                                              # staging recusa native (sem ADR)
        self.assertNotIn(str(self.r), json.dumps(d))
        # o plano valida a op mas só com enable; sem enable fecha ("DESLIGADA"); inject.sh nunca a aplica (exit 3)
        ab = copy.deepcopy(d)
        ab["operations"][0]["src"] = str(self.apk)
        ab["operations"][0]["sha256"] = sha(self.apk.read_bytes())
        ab["operations"][1]["src"] = str(self.r / ab["operations"][1]["src"])
        op = ab["operations"][4]
        op.update(orig_tree=str(self.r / op["orig_tree"]), new_file=str(self.r / op["new_file"]), evidence_manifest=str(self.r / op["evidence_manifest"]))
        f = self.r / "n.json"
        f.write_text(json.dumps(ab), encoding="utf-8")
        with self.assertRaises(SystemExit) as c:
            ip.plan(str(f), str(ROOT), str(self.r / "w0"), (), False)
        self.assertIn("DESLIGADA", str(c.exception))
        rep = ip.plan(str(f), str(ROOT), str(self.r / "w1"), (), True)["replace_binary"]
        self.assertFalse(rep["applied_by_inject_sh"])


class TestLab(Tmp):
    def setUp(self):
        super().setUp()
        (self.r / "firmware/lab/rom09").mkdir(parents=True)
        self.labbin = nc.make_elf(extra=b"LABDUAL")
        (self.r / G.LAB_GOCSDK).write_bytes(self.labbin)
        p = mock.patch.object(G, "LAB_GOCSDK_SHA", sha(self.labbin))
        p.start()
        self.addCleanup(p.stop)

    def test_lab_marcada_lab_only_e_sem_instalar(self):
        d = self.gen("lab")
        op = d["operations"][-1]
        self.assertIs(d["lab_only"], True)
        self.assertIs(d["install"], False)
        self.assertIs(op["lab_only"], True)
        self.assertIs(op["install"], False)
        self.assertEqual(op["new_file"], "firmware/lab/rom09/gocsdk_xr829.dualpass")
        self.assertEqual(op["evidence_manifest"], "")                                     # sem evidência: inject_plan fecha
        self.assertEqual(d["image"]["build_dir"], "firmware/builds/308os-7.1-0.9-lab")

    def test_build_e_staging_recusam_lab(self):
        d = self.gen("lab")
        self.assertTrue(G.guard(d, "build"))
        self.assertTrue(G.guard(d, "stage"))
        # sinal único basta: nome, marca de receita, marca de op, install=false
        base = self.gen()
        for mut in (lambda r: r.update(name="308os-7.1-0.9-lab"), lambda r: r.update(lab_only=True), lambda r: r.update(install=False),
                    lambda r: r["operations"][0].update(lab_only=True), lambda r: r["image"].update(build_dir="firmware/builds/308os-7.1-0.9-lab"),
                    lambda r: r["operations"][3].update(value="7.1-0.9-lab")):
            r = copy.deepcopy(base)
            mut(r)
            self.assertTrue(G.guard(r, "build") and G.guard(r, "stage"))

    def test_lab_com_arquivo_adulterado_nao_gera(self):
        (self.r / G.LAB_GOCSDK).write_bytes(self.labbin + b"!")
        with self.assertRaises(SystemExit):
            self.gen("lab")


class TestConstantes(unittest.TestCase):
    def test_constantes_reais_batem_com_o_repositorio(self):
        self.assertEqual(G.BASE_GOCSDK_SHA, ip.KNOWN_BASES[ip.RSB_ALLOWLIST[0]])
        self.assertEqual(G.BASE_GOCSDK_SHA, "3586625bc5b2c3530451a8e104e09c6152f53c838f8026c560fb1269209b9b17")
        self.assertEqual(G.LAB_GOCSDK_SHA, "13d8414120ec3929aa8a1d6e72da619e7cd2d10f023e246d987d75c9668d20db")
        real = ROOT / G.LAB_GOCSDK
        if real.exists():
            self.assertEqual(hashlib.sha256(real.read_bytes()).hexdigest(), G.LAB_GOCSDK_SHA)
        self.assertEqual(G.MIN_VC, 50)
        self.assertEqual(G.SIGNER, "7b38b249a5eca4351a00e3dd94ab6513a80bc0beae6cd6fec02b1d71239eb681")


class TestStage09(unittest.TestCase):
    def setUp(self):
        self.t = tempfile.mkdtemp()
        self.addCleanup(shutil.rmtree, self.t, True)
        self.compat = {"name": "308os-7.1-0.9-compat", "image": {"orig_sha256": G.ORIG_SHA, "orig_manifest": G.ORIG_MANIFEST,
                                                                 "build_dir": "firmware/builds/308os-7.1-0.9-compat", "output": "s.img"},
                       "operations": [{"op": "add_app", "package": G.SHELL_PKG, "priv": False, "versionCode": 50, "signer_sha256": G.SIGNER},
                                      {"op": "add_file", "to": G.FLAGS_DST},
                                      {"op": "set_prop", "key": "persist.nwd.launcher.default", "value": G.SHELL_PKG},
                                      {"op": "set_prop", "key": "ro.308os.rom", "value": "7.1-0.9-compat"}]}

    def build_dir(self, recipe=None, resumo="allowlist=OK content=OK\nAPROVAVEL=SIM\n"):
        d = os.path.join(self.t, "b")
        os.makedirs(os.path.join(d, "checks"))
        Path(d, "checks", "SUMMARY.txt").write_text(resumo, encoding="utf-8")
        Path(d, "s.img").write_bytes(b"x")
        Path(d, "s.img.sha256").write_text(hashlib.sha256(b"x").hexdigest())
        if recipe is not None:
            Path(d, "recipe.json").write_text(json.dumps(recipe), encoding="utf-8")
        return d

    def test_stage_recusa_lab_native_e_sem_receita(self):
        lab = copy.deepcopy(self.compat)
        lab.update(name="308os-7.1-0.9-lab", lab_only=True, install=False)
        lab["image"]["build_dir"] = "firmware/builds/308os-7.1-0.9-lab"
        nat = copy.deepcopy(self.compat)
        nat["name"] = "308os-7.1-0.9-native"
        nat["operations"].append({"op": "replace_system_binary", "path": ip.RSB_ALLOWLIST[0]})
        for nome, rec in (("lab", lab), ("native", nat), ("sem recipe.json", None)):
            d = self.build_dir(rec)
            with mock.patch.object(stage_09, "SIZE", 1):
                with self.assertRaises(SystemExit, msg=nome):
                    stage_09.approved_image(d)
                with self.assertRaises(SystemExit, msg=nome):
                    stage_09.approved_recipe(d)
            shutil.rmtree(d)

    def test_stage_aceita_compat_aprovada(self):
        d = self.build_dir(self.compat)
        with mock.patch.object(stage_09, "SIZE", 1):
            self.assertEqual(stage_09.approved_image(d)[1], hashlib.sha256(b"x").hexdigest())

    def test_stage_recusa_imagem_sem_aprovacao_e_hashes_anteriores(self):
        for s in ("allowlist=OK content=OK\nAPROVAVEL=NAO\n", "allowlist=VIOLACOES(1) content=OK\nAPROVAVEL=SIM\n", ""):
            with self.assertRaises(SystemExit):
                stage_09.approved_image(self.build_dir(self.compat, s))
            shutil.rmtree(os.path.join(self.t, "b"))
        h = hashlib.sha256(b"x").hexdigest()
        self.assertEqual("96a64a1b17f1098aeb4644fcfd7b74ebaffc84da3844fa7da65131976233a796", stage_09.ROM08_SHA)
        self.assertEqual("ed8562d8", stage_09.ORIG_SHA[:8])
        for nome in ("ORIG_SHA", "ROM04_SHA", "ROM05_SHA", "ROM06_SHA", "ROM07_SHA", "ROM08_SHA"):
            d = self.build_dir(self.compat)
            with mock.patch.object(stage_09, "SIZE", 1), mock.patch.object(stage_09, nome, h):
                with self.assertRaises(SystemExit, msg=nome):
                    stage_09.approved_image(d)
            shutil.rmtree(d)

    def test_nomes_e_pasta_da_09(self):
        self.assertEqual("/usbhost/308OS_STAGING/ROM_09", stage_09.USB)
        src = (ROOT / "rom/ota/stage_09.py").read_text(encoding="utf-8")
        for n in ("1_TESTE_nao_grava_0.9.zip", "2_INSTALAR_rom_0.9.zip", "3_RESTAURAR_original.zip"):
            self.assertIn(n, src)
        for velho in ("0.8.zip", "ROM_08", "build_08"):
            self.assertNotIn(velho, src)
        self.assertIn('f"{USB}/ORIGINAL/system_original.img"', src)
        self.assertIn('os.path.join(ROOT, a.out, "308OS_STAGING", "ROM_09")', src)
        self.assertIn("recipe_guard_09.guard(d, \"stage\")", src)

    def test_cp_verify_mutacao(self):
        src, dst = os.path.join(self.t, "src"), os.path.join(self.t, "dst")
        os.makedirs(src)
        Path(src, "a.bin").write_bytes(b"abc")
        stage_09.write_sums(src)
        self.assertEqual(stage_09.main(["copy", "--dir", src, "--dest", dst]), 0)
        Path(dst, "a.bin").write_bytes(b"abd")
        self.assertEqual(stage_09.main(["verify", "--dir", dst]), 1)


class TestScriptsEControleNegativo(unittest.TestCase):
    B = (ROOT / "rom/build_09.sh").read_text(encoding="utf-8")
    N = (ROOT / "rom/negative_control_09.sh").read_text(encoding="utf-8")

    def test_scripts_09_so_aceitam_pastas_09_e_sem_crlf(self):
        self.assertIn("firmware/builds/308os-7.1-0.9-*)", self.B)
        self.assertIn("firmware/builds/308os-7.1-0.9-dryrun)", self.N)
        for t in (self.B, self.N):
            self.assertNotIn("\r", t)
            for velho in ("0.5", "0.6", "0.7", "0.8", "_05", "_06", "_07", "_08"):
                self.assertNotIn(velho, t)

    def test_build_09_recusa_lab_e_nao_liga_replace_binary(self):
        self.assertIn("recipe_guard_09.py check", self.B)
        self.assertIn("*lab*)", self.B)
        self.assertIn("unset INJECT_ENABLE_REPLACE_BINARY", self.B)
        self.assertNotIn("INJECT_ENABLE_REPLACE_BINARY=1", self.B)
        self.assertNotIn("INJECT_ENABLE_REPLACE_BINARY=1", self.N)
        # a guarda roda ANTES de qualquer mkdir/escrita
        self.assertLess(self.B.index("recipe_guard_09.py check"), self.B.index("mkdir -p"))
        self.assertLess(self.B.index("*lab*)"), self.B.index("mkdir -p"))
        self.assertIn('cp "$RECIPE" "$DIR/recipe.json"', self.B)                         # o staging relê esta cópia
        for proibido in ("dd of=", "mkfs", "fastboot", "adb ", "mount -o rw", "remount", "setprop"):
            self.assertNotIn(proibido, self.B + self.N)

    def test_negative_control_09_cobre_os_casos_exigidos(self):
        self.assertIn("recipe_guard_09.py negative", self.N)
        self.assertIn("PLAN_ONLY", self.N)
        for f in ("lab.json", "base_errada.json", "debugfs", 'check_images.sh "$ORIG" "$IMG"'):
            self.assertIn(f, self.N)
        self.assertIn("[ \"$RC\" = 6 ]", self.N)

    def test_inject_sh_continua_recusando_replace_binary(self):
        t = (ROOT / "rom/inject.sh").read_text(encoding="utf-8")
        self.assertIn('[ ! -s "$WORK/replace_binary.tsv" ]', t)

    def test_casos_de_plano_todos_abortam_e_o_controle_positivo_passa(self):
        self.assertTrue(nc.positive_control())
        res = nc.cases()
        self.assertGreaterEqual(len(res), 35)
        nomes = " | ".join(n for n, _, _ in res)
        for frag in ("hash de base errado", "fora da allowlist (system/bin/su)", "ELF x86", "ELF ARM64", "com.nwd.audioset", "boot.img", "recovery.img",
                     "env.img", "carconfig", "native sem manifesto", "BT_PATCH_PROVEN=0", "lab em build", "lab em staging"):
            self.assertIn(frag, nomes)
        for n, ok, msg in res:
            self.assertTrue(ok, f"{n}: {msg}")

    def test_cli_negative_sai_zero(self):
        env = dict(os.environ, PYTHONIOENCODING="utf-8")
        r = subprocess.run([sys.executable, "-X", "utf8", str(ROOT / "rom/recipe_guard_09.py"), "negative"], capture_output=True, text=True,
                           encoding="utf-8", env=env)
        self.assertEqual(r.returncode, 0, r.stderr[-500:])
        self.assertIn("todos abortaram", r.stdout)

    def test_cli_check_recusa_lab_com_exit_4(self):
        with tempfile.TemporaryDirectory() as t:
            p = Path(t, "lab.json")
            p.write_text(json.dumps({"name": "308os-7.1-0.9-lab", "lab_only": True, "install": False, "image": {}, "operations": []}), encoding="utf-8")
            for ctx in ("build", "stage"):
                r = subprocess.run([sys.executable, "-I", str(ROOT / "rom/recipe_guard_09.py"), "check", str(p), ctx], capture_output=True)
                self.assertEqual(r.returncode, 4)


class TestReceitaVersionada(unittest.TestCase):
    P = ROOT / "rom/308os-7.1-0.9-compat.json"

    @unittest.skipUnless(P.exists(), "receita compat 0.9 ainda não gerada")
    def test_compat_versionada(self):
        d = json.loads(self.P.read_text(encoding="utf-8"))
        ops = d["operations"]
        self.assertEqual([o["op"] for o in ops], ["add_app", "add_file", "set_prop", "set_prop"])
        self.assertEqual(G.guard(d, "build"), [])
        self.assertEqual(G.guard(d, "stage"), [])
        self.assertGreaterEqual(ops[0]["versionCode"], 50)
        self.assertEqual(ops[0]["signer_sha256"], G.SIGNER)
        self.assertEqual(d["image"]["orig_sha256"], stage_09.ORIG_SHA)
        self.assertEqual(ops[1]["src"], "rom/overlay09/compat/308os_rom_features.json")
        raw = (ROOT / ops[1]["src"]).read_bytes()
        self.assertEqual(hashlib.sha256(raw).hexdigest(), ops[1]["sha256"])
        self.assertEqual({o["key"]: o["value"] for o in ops[2:]}, {"persist.nwd.launcher.default": "br.os308.shell", "ro.308os.rom": "7.1-0.9-compat"})
        self.assertNotIn("replace_system_binary", json.dumps(d))
        self.assertNotIn(":\\", json.dumps(d))                                              # só caminhos relativos
        self.assertNotIn("\\\\", json.dumps(d))

    @unittest.skipUnless(P.exists() and any((ROOT / "backups/apk").glob("50_launcher_*.apk")), "receita ou APK de campo ausente")
    def test_compat_versionada_passa_no_inject_plan_com_o_apk_de_campo(self):
        with tempfile.TemporaryDirectory() as w:
            r = ip.plan(str(self.P), str(ROOT), w, (), False)
        self.assertEqual(len(r["files"]), 1)
        self.assertIsNone(r["replace_binary"])
        self.assertEqual(r["removes"], [])


if __name__ == "__main__":
    unittest.main()
