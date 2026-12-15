"""Esteira de receitas da ROM 0.9 (make_recipe_09, recipe_guard_09, negative_cases_09, build_09.sh, negative_control_09.sh, stage_09). OFFLINE.
Tudo sintético em tempdir (APK = zip falso, ELF falso, medição simulada). Nada toca imagem, central ou binário real; o único arquivo real lido
é a receita compat versionada (se existir) e hashes de arquivos do repositório."""
import copy
import hashlib
import json
import posixpath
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
            feats = dict(d["features"])
            if v == "nativeexp":
                # pacote NATIVEEXP C-01: consultas 0x33/34/35 em piloto real só nesta variante (consentimento local segue OFF)
                self.assertEqual(feats.pop("raise_trip_query_real"), "on")
                self.assertEqual(feats.pop("raise_trip_query"), "pilot")
                feats["raise_trip_query"] = "off"
            self.assertEqual(feats, f8["features"])
            self.assertEqual(feats["raise_trip_query"], "off")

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
    """stage_09.approved_image: receita + imagem + provenance (P1-2). ROOT falso em tempdir; leitor de debugfs trocado por patch (offline)."""

    BD = "firmware/builds/308os-7.1-0.9-compat"

    def setUp(self):
        self.t = tempfile.mkdtemp()
        self.addCleanup(shutil.rmtree, self.t, True)
        for p in (mock.patch.object(stage_09, "ROOT", self.t), mock.patch.object(stage_09, "SIZE", 1)):
            p.start()
            self.addCleanup(p.stop)
        self.compat = {"name": "308os-7.1-0.9-compat", "image": {"orig_sha256": G.ORIG_SHA, "orig_manifest": G.ORIG_MANIFEST,
                                                                 "build_dir": self.BD, "output": "s.img"},
                       "operations": [{"op": "add_app", "package": G.SHELL_PKG, "priv": False, "versionCode": 50, "signer_sha256": G.SIGNER},
                                      {"op": "add_file", "to": G.FLAGS_DST},
                                      {"op": "set_prop", "key": "persist.nwd.launcher.default", "value": G.SHELL_PKG},
                                      {"op": "set_prop", "key": "ro.308os.rom", "value": "7.1-0.9-compat"}]}

    def build_dir(self, recipe=None, resumo="allowlist=OK content=OK\nAPROVAVEL=SIM\n", prov=True, sub=None, gocsdk=G.BASE_GOCSDK_SHA):
        d = os.path.join(self.t, sub or self.BD)
        os.makedirs(os.path.join(d, "checks"))
        Path(d, "checks", "SUMMARY.txt").write_text(resumo, encoding="utf-8")
        Path(d, "s.img").write_bytes(b"x")
        Path(d, "s.img.sha256").write_text(hashlib.sha256(b"x").hexdigest())
        if recipe is not None:
            Path(d, "recipe.json").write_text(json.dumps(recipe), encoding="utf-8")
            if prov:   # o que build_09.sh grava (make_provenance real, leitor de debugfs simulado)
                pv = G.make_provenance(os.path.join(d, "recipe.json"), os.path.join(d, "s.img"), reader=lambda i: gocsdk)
                Path(d, "provenance.json").write_text(json.dumps(pv), encoding="utf-8")
        return d

    def approve(self, d, gocsdk=G.BASE_GOCSDK_SHA):
        with mock.patch.object(stage_09, "read_gocsdk_sha", lambda i: gocsdk):
            return stage_09.approved_image(d)

    def refuses(self, d, frag, gocsdk=G.BASE_GOCSDK_SHA):
        with self.assertRaises(SystemExit) as c:
            self.approve(d, gocsdk)
        self.assertIn(frag, str(c.exception))

    def edit_prov(self, d, **kw):
        p = Path(d, "provenance.json")
        pv = json.loads(p.read_text(encoding="utf-8"))
        pv.update(kw)
        p.write_text(json.dumps(pv), encoding="utf-8")

    def test_stage_recusa_lab_native_e_sem_receita(self):
        lab = copy.deepcopy(self.compat)
        lab.update(name="308os-7.1-0.9-lab", lab_only=True, install=False)
        lab["image"]["build_dir"] = "firmware/builds/308os-7.1-0.9-lab"
        nat = copy.deepcopy(self.compat)
        nat["name"] = "308os-7.1-0.9-native"
        nat["operations"].append({"op": "replace_system_binary", "path": ip.RSB_ALLOWLIST[0]})
        for nome, rec in (("lab", lab), ("native", nat), ("sem recipe.json", None)):
            d = self.build_dir(rec)
            with self.assertRaises(SystemExit, msg=nome):
                self.approve(d)
            with self.assertRaises(SystemExit, msg=nome):
                stage_09.approved_recipe(d)
            shutil.rmtree(d)

    def test_stage_aceita_compat_com_provenance_valida(self):
        d = self.build_dir(self.compat)
        self.assertEqual(self.approve(d)[1], hashlib.sha256(b"x").hexdigest())

    def test_stage_recusa_diretorio_montado_a_mao_sem_provenance(self):
        """Antes (P1-2) este caso PASSAVA: recipe.json compat copiado à mão + SUMMARY escrito à mão. Agora recusa por falta de provenance."""
        d = self.build_dir(self.compat, prov=False)
        self.refuses(d, "provenance.json ausente")

    def test_stage_recusa_provenance_que_nao_confere(self):
        casos = (("receita adulterada", lambda d: Path(d, "recipe.json").write_text(json.dumps(dict(self.compat, extra=1)), encoding="utf-8"),
                  "recipe_sha256"),
                 ("imagem trocada", lambda d: (Path(d, "s.img").write_bytes(b"y"), Path(d, "s.img.sha256").write_text(hashlib.sha256(b"y").hexdigest())),
                  "image_sha256"),
                 ("variante native no provenance", lambda d: self.edit_prov(d, variant="7.1-0.9-native"), "variante não é compat"),
                 ("variante lab no provenance", lambda d: self.edit_prov(d, variant="7.1-0.9-lab"), "variante não é compat"),
                 ("gocsdk do provenance diferente", lambda d: self.edit_prov(d, gocsdk_sha256="ab" * 32), "gocsdk_sha256"),
                 ("schema desconhecido", lambda d: self.edit_prov(d, schema=2), "schema"),
                 ("build_dir do provenance diferente", lambda d: self.edit_prov(d, build_dir="firmware/builds/308os-7.1-0.9-outro"), "build_dir"))
        for nome, mut, frag in casos:
            d = self.build_dir(self.compat)
            mut(d)
            self.refuses(d, frag)
            shutil.rmtree(d)

    def test_stage_recusa_gocsdk_de_lab_ou_alterado_dentro_da_imagem(self):
        for nome, h in (("lab", G.LAB_GOCSDK_SHA), ("outro", "cd" * 32)):
            d = self.build_dir(self.compat)
            self.refuses(d, "difere do original NWD", gocsdk=h)
            shutil.rmtree(d)

    def test_stage_recusa_gocsdk_de_lab_ja_gravado_no_provenance(self):
        """build_09.sh nem grava provenance de compat com gocsdk != original; e o stage releia a imagem de qualquer jeito."""
        with self.assertRaises(SystemExit):
            self.build_dir(self.compat, gocsdk=G.LAB_GOCSDK_SHA)

    def test_stage_recusa_sem_debugfs_falha_fechada(self):
        d = self.build_dir(self.compat)
        with mock.patch.object(G.shutil, "which", lambda n: None):          # sem debugfs e sem wsl (leitor real, sem patch do stage)
            with self.assertRaises(SystemExit) as c:
                stage_09.approved_image(d)
        self.assertIn("debugfs indisponível", str(c.exception))

    def test_stage_recusa_build_dir_e_output_diferentes_da_receita(self):
        d = self.build_dir(self.compat, sub="firmware/builds/308os-7.1-0.9-copia")       # mesma receita, outro diretório
        self.refuses(d, "build_dir real")
        shutil.rmtree(d)
        outra = copy.deepcopy(self.compat)
        outra["image"]["output"] = "outro.img"
        d = self.build_dir(outra)
        self.refuses(d, "recipe.image.output")

    def test_stage_recusa_imagem_sem_aprovacao_e_hashes_anteriores(self):
        for s in ("allowlist=OK content=OK\nAPROVAVEL=NAO\n", "allowlist=VIOLACOES(1) content=OK\nAPROVAVEL=SIM\n", ""):
            with self.assertRaises(SystemExit):
                self.approve(self.build_dir(self.compat, s))
            shutil.rmtree(os.path.join(self.t, self.BD))
        h = hashlib.sha256(b"x").hexdigest()
        self.assertEqual("96a64a1b17f1098aeb4644fcfd7b74ebaffc84da3844fa7da65131976233a796", stage_09.ROM08_SHA)
        self.assertEqual("ed8562d8", stage_09.ORIG_SHA[:8])
        for nome in ("ORIG_SHA", "ROM04_SHA", "ROM05_SHA", "ROM06_SHA", "ROM07_SHA", "ROM08_SHA"):
            d = self.build_dir(self.compat)
            with mock.patch.object(stage_09, nome, h):
                with self.assertRaises(SystemExit, msg=nome) as c:
                    self.approve(d)
            self.assertIn("não é uma ROM 0.9", str(c.exception), nome)           # recusou pelo hash, não por falta de provenance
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


class TestProvenanceELeitorDebugfs(unittest.TestCase):
    """read_image_file_sha256 / make_provenance / CLI `provenance`, com subprocess simulado (sem debugfs real)."""

    def fake_run(self, content=b"BIN", rc=0, write=True):
        def run(cmd, **kw):
            self.cmd = cmd
            if write and rc == 0:
                dst = cmd[2].split(" ", 2)[2]
                Path(dst).write_bytes(content)
            return subprocess.CompletedProcess(cmd, rc, "", "")
        return run

    def test_leitor_usa_debugfs_somente_leitura_e_devolve_o_sha(self):
        with mock.patch.object(G.shutil, "which", lambda n: "/usr/sbin/debugfs"), mock.patch.object(G.subprocess, "run", self.fake_run(b"BIN")):
            self.assertEqual(G.read_image_file_sha256("img.img"), hashlib.sha256(b"BIN").hexdigest())
        self.assertEqual(self.cmd[:2], ["debugfs", "-R"])
        self.assertNotIn("-w", self.cmd)
        self.assertTrue(self.cmd[2].startswith("dump /bin/gocsdk_xr829 "))

    def test_leitor_recusa_arquivo_ausente_vazio_ou_erro(self):
        for kw in (dict(write=False), dict(content=b""), dict(rc=1)):
            with mock.patch.object(G.shutil, "which", lambda n: "/usr/sbin/debugfs"), mock.patch.object(G.subprocess, "run", self.fake_run(**kw)):
                with self.assertRaises(SystemExit, msg=str(kw)):
                    G.read_image_file_sha256("img.img")

    def test_leitor_sem_debugfs_nem_wsl_recusa(self):
        with mock.patch.object(G.shutil, "which", lambda n: None):
            with self.assertRaises(SystemExit) as c:
                G.read_image_file_sha256("img.img")
        self.assertIn("falha fechada", str(c.exception))

    def test_leitor_via_wsl(self):
        h = "ab" * 32
        run = lambda cmd, **kw: subprocess.CompletedProcess(cmd, 0, h + "\n", "")
        with mock.patch.object(G.shutil, "which", lambda n: "wsl.exe" if n == "wsl" else None), mock.patch.object(G.subprocess, "run", run):
            self.assertEqual(G.read_image_file_sha256("C:\\x\\img.img"), h)
        bad = lambda cmd, **kw: subprocess.CompletedProcess(cmd, 0, "lixo", "")
        with mock.patch.object(G.shutil, "which", lambda n: "wsl.exe" if n == "wsl" else None), mock.patch.object(G.subprocess, "run", bad):
            with self.assertRaises(SystemExit):
                G.read_image_file_sha256("C:\\x\\img.img")
        self.assertEqual(G._wsl_path("C:\\x\\img.img"), "/mnt/c/x/img.img")

    def test_wsl_path_portavel_no_linux(self):
        # CI Linux: os.path é posixpath; abspath("C:\\x") viraria /home/runner/.../C:\\x. A letra de unidade vem antes.
        with mock.patch.object(G.os, "path", posixpath):
            self.assertEqual(G._wsl_path("C:\\x\\img.img"), "/mnt/c/x/img.img")
            self.assertEqual(G._wsl_path("D:/a/b/../img.img"), "/mnt/d/a/img.img")
            self.assertEqual(G._wsl_path("/mnt/c/x/img.img"), "/mnt/c/x/img.img")
        self.assertEqual(G._wsl_path("C:/308OS/firmware/x.img"), "/mnt/c/308OS/firmware/x.img")

    def test_cli_provenance_grava_e_nao_sobrescreve(self):
        with tempfile.TemporaryDirectory() as t:
            rec = Path(t, "r.json")
            rec.write_text(json.dumps({"image": {"build_dir": "firmware/builds/308os-7.1-0.9-compat"},
                                       "operations": [{"op": "set_prop", "key": "ro.308os.rom", "value": "7.1-0.9-compat"}]}), encoding="utf-8")
            img, out = Path(t, "i.img"), Path(t, "provenance.json")
            img.write_bytes(b"IMG")
            with mock.patch.object(G, "read_image_file_sha256", lambda i: G.BASE_GOCSDK_SHA):
                self.assertEqual(G.main(["provenance", str(rec), str(img), str(out)]), 0)
                self.assertEqual(G.main(["provenance", str(rec), str(img), str(out)]), 3)       # já existe
            pv = json.loads(out.read_text(encoding="utf-8"))
            self.assertEqual((pv["recipe_sha256"], pv["image_sha256"], pv["variant"], pv["gocsdk_sha256"]),
                             (hashlib.sha256(rec.read_bytes()).hexdigest(), hashlib.sha256(b"IMG").hexdigest(), "7.1-0.9-compat", G.BASE_GOCSDK_SHA))
            out.unlink()
            with mock.patch.object(G, "read_image_file_sha256", lambda i: G.LAB_GOCSDK_SHA):
                with self.assertRaises(SystemExit):
                    G.main(["provenance", str(rec), str(img), str(out)])
            self.assertFalse(out.exists())


def _find_bash():
    """Git Bash (Windows) ou bash do PATH; nunca o bash.exe do WSL (System32/WindowsApps: outro sistema de arquivos)."""
    for c in (r"C:\Program Files\Git\bin\bash.exe", r"C:\Program Files\Git\usr\bin\bash.exe"):
        if os.path.isfile(c):
            return c
    w = shutil.which("bash")
    if w and not any(x in w.lower() for x in ("system32", "windowsapps")):
        return w
    return None


class ShellBase(unittest.TestCase):
    """Executa rom/build_09.sh de verdade, mas numa RAIZ FALSA em tempdir (cópia do .sh + guarda + stubs de inject/check). Nunca escreve no repositório."""
    SUMMARY_OK = "allowlist=OK content=OK\nAPROVAVEL=SIM\n"

    def setUp(self):
        self.bash = _find_bash()
        if not self.bash:
            self.skipTest("bash indisponível (precisa de Git Bash ou bash fora do WSL); só a parte Python da guarda é exercitada")
        self.t = tempfile.TemporaryDirectory()
        self.addCleanup(self.t.cleanup)
        self.root = Path(self.t.name, "raiz")
        (self.root / "rom").mkdir(parents=True)
        shutil.copyfile(ROOT / "rom/build_09.sh", self.root / "rom/build_09.sh")
        shutil.copyfile(ROOT / "rom/recipe_guard_09.py", self.root / "rom/recipe_guard_09.py")
        self.envdump = Path(self.t.name, "envdump")
        self.stub("inject.sh", f'env | grep -E "^(INJECT_|DRY_RUN)" > "{self.envdump.as_posix()}" || true\nexit 9\n')
        shim = Path(self.t.name, "bin")
        shim.mkdir()
        (shim / "python3").write_bytes(f'#!/bin/sh\nexec "{Path(sys.executable).as_posix()}" "$@"\n'.encode())
        bd = Path(self.bash).parent
        path = os.pathsep.join([str(shim), str(bd), str(bd.parent / "usr" / "bin"), str(Path(sys.executable).parent)]) if os.name == "nt" \
            else str(shim) + os.pathsep + os.environ["PATH"]
        self.env = dict(os.environ, PATH=path, PYTHONIOENCODING="utf-8")
        for k in ("INJECT_OUT_ROOT", "INJECT_APK_MEASURE", "DRY_RUN", "INJECT_ENABLE_REPLACE_BINARY", "INJECT_OPTIONAL"):
            self.env.pop(k, None)
        r = subprocess.run([self.bash, "-c", 'python3 -c "import sys" && command -v realpath && mapfile -t a < /dev/null'], env=self.env,
                           capture_output=True, text=True, timeout=120)
        if r.returncode != 0:
            self.skipTest(f"bash sem python3/realpath/mapfile utilizáveis: {r.stderr.strip()[-120:]}")

    def stub(self, name, body):
        (self.root / "rom" / name).write_bytes(("#!/usr/bin/env bash\n" + body).encode())

    def recipe(self, **img):
        d = {"name": "308os-7.1-0.9-compat",
             "image": {"orig_sha256": G.ORIG_SHA, "orig_manifest": G.ORIG_MANIFEST, "build_dir": "firmware/builds/308os-7.1-0.9-t1", "output": "x.img"},
             "operations": [{"op": "add_app", "package": G.SHELL_PKG, "priv": False, "versionCode": 50, "signer_sha256": G.SIGNER},
                            {"op": "add_file", "to": G.FLAGS_DST},
                            {"op": "set_prop", "key": "persist.nwd.launcher.default", "value": G.SHELL_PKG},
                            {"op": "set_prop", "key": "ro.308os.rom", "value": "7.1-0.9-compat"}]}
        d["image"].update(img)
        p = Path(self.t.name, "r.json")
        p.write_text(json.dumps(d), encoding="utf-8")
        return p

    def run_build(self, recipe, extra_env=None):
        env = dict(self.env, **(extra_env or {}))
        return subprocess.run([self.bash, (self.root / "rom/build_09.sh").as_posix(), recipe.as_posix()], env=env, capture_output=True,
                              text=True, encoding="utf-8", errors="replace", timeout=300)

    def tree(self):
        return sorted(p.relative_to(self.root).as_posix() for p in self.root.rglob("*") if p.is_file() or p.is_dir())

    def assert_nada_criado(self):
        self.assertFalse((self.root / "firmware").exists(), self.tree())
        self.assertEqual([x for x in os.listdir(Path(self.t.name)) if x not in ("raiz", "bin", "r.json", "envdump")], [])


class TestBuild09Executado(ShellBase):
    def test_guarda_roda_antes_de_escrever_lab_e_base_errada_saem_4(self):
        lab = json.loads(self.recipe().read_text(encoding="utf-8"))
        lab.update(name="308os-7.1-0.9-lab", lab_only=True, install=False)
        lab["image"]["build_dir"] = "firmware/builds/308os-7.1-0.9-lab"
        bad = json.loads(self.recipe().read_text(encoding="utf-8"))
        bad["image"]["orig_sha256"] = "00" * 32
        for nome, d in (("lab", lab), ("base errada", bad)):
            p = Path(self.t.name, "r.json")
            p.write_text(json.dumps(d), encoding="utf-8")
            r = self.run_build(p)
            self.assertEqual(r.returncode, 4, f"{nome}: {r.stderr[-300:]}")
            self.assert_nada_criado()

    def test_build_dir_e_output_perigosos_saem_4_sem_criar_nada(self):
        for bd, out in (("firmware/builds/308os-7.1-0.9-a/../../escape", "x.img"), ("firmware/builds/308os-7.1-0.9-../x", "x.img"),
                        ("/tmp/firmware/builds/308os-7.1-0.9-a", "x.img"), ("firmware/builds/308os-7.1-0.9-a/sub", "x.img"),
                        ("firmware/builds/308os-7.1-0.9-a", "../x.img"), ("firmware/builds/308os-7.1-0.9-a", "a/x.img"),
                        ("firmware\\builds\\308os-7.1-0.9-a", "x.img"), ("C:/firmware/builds/308os-7.1-0.9-a", "x.img")):
            r = self.run_build(self.recipe(build_dir=bd, output=out))
            self.assertEqual(r.returncode, 4, f"{bd!r} {out!r}: {r.stderr[-300:]}")
            self.assert_nada_criado()
            self.assertFalse(Path(self.t.name, "escape").exists())

    def test_checagem_realpath_do_proprio_sh_recusa_mesmo_sem_a_guarda_python(self):
        """Defesa em profundidade: com a guarda trocada por um stub que aceita tudo, o .sh sozinho (case + realpath -m + prefixo) recusa com exit 2."""
        (self.root / "rom/recipe_guard_09.py").write_text("import sys\nsys.exit(0)\n", encoding="utf-8")
        for bd, out in (("firmware/builds/308os-7.1-0.9-a/../../escape", "x.img"), ("firmware/builds/308os-7.1-0.9-a/sub", "x.img"),
                        ("/tmp/firmware/builds/308os-7.1-0.9-a", "x.img"), ("firmware/builds/308os-7.1-0.9-a", "../x.img"),
                        ("firmware/builds/308os-7.1-0.9-a", "a/x.img"), ("firmware/builds/308os-7.1-0.9-a", "")):
            r = self.run_build(self.recipe(build_dir=bd, output=out))
            self.assertEqual(r.returncode, 2, f"{bd!r} {out!r}: {r.stderr[-300:]}")
            self.assert_nada_criado()
            self.assertFalse(Path(self.t.name, "escape").exists())

    def test_ambiente_do_chamador_nao_chega_ao_inject(self):
        extra = {"INJECT_OUT_ROOT": "/tmp/fora", "INJECT_APK_MEASURE": "fixture:x.json", "DRY_RUN": "1", "INJECT_ENABLE_REPLACE_BINARY": "1",
                 "INJECT_OPTIONAL": "1"}
        r = self.run_build(self.recipe(), extra)
        self.assertEqual(r.returncode, 9, r.stderr[-300:])                       # chegou ao inject (stub) e ele saiu 9
        self.assertEqual(self.envdump.read_text(encoding="utf-8"), "")           # nenhuma das variáveis sobreviveu
        self.assertTrue((self.root / "firmware/builds/308os-7.1-0.9-t1/recipe.json").is_file())

    def test_sem_debugfs_nao_grava_provenance_e_falha_fechada(self):
        self.stub("inject.sh", 'OUT="$3"; printf IMG > "$OUT"; sha256sum "$OUT" | cut -d" " -f1 > "$OUT.sha256"; exit 0\n')
        self.stub("check_images.sh", 'D="$3"; mkdir -p "$D"; printf "allowlist=OK content=OK\\nAPROVAVEL=SIM\\n" > "$D/SUMMARY.txt"; exit 0\n')
        r = self.run_build(self.recipe())
        d = self.root / "firmware/builds/308os-7.1-0.9-t1"
        self.assertEqual(r.returncode, 7, r.stdout[-300:] + r.stderr[-300:])
        self.assertTrue((d / "x.img").is_file())
        self.assertFalse((d / "provenance.json").exists())
        self.assertIn("provenance não gravada", r.stderr)


class TestScriptsEControleNegativo(unittest.TestCase):
    """Parte estática (sem CRLF, sem comandos proibidos) + execução real da guarda/controle negativo. O comportamento do build_09.sh está em TestBuild09Executado."""
    B = (ROOT / "rom/build_09.sh").read_text(encoding="utf-8")
    N = (ROOT / "rom/negative_control_09.sh").read_text(encoding="utf-8")

    def test_scripts_09_sem_crlf_sem_versoes_antigas_e_sem_comandos_proibidos(self):
        for t in (self.B, self.N):
            self.assertNotIn("\r", t)
            for velho in ("0.5", "0.6", "0.7", "0.8", "_05", "_06", "_07", "_08"):
                self.assertNotIn(velho, t)
        self.assertNotIn("INJECT_ENABLE_REPLACE_BINARY=1", self.B + self.N)
        for proibido in ("dd of=", "mkfs", "fastboot", "adb ", "mount -o rw", "remount", "setprop"):
            self.assertNotIn(proibido, self.B + self.N)
        self.assertIn("unset INJECT_OUT_ROOT INJECT_APK_MEASURE DRY_RUN INJECT_ENABLE_REPLACE_BINARY", self.B)   # o comportamento é provado em TestBuild09Executado

    def test_inject_sh_continua_recusando_replace_binary(self):
        t = (ROOT / "rom/inject.sh").read_text(encoding="utf-8")
        self.assertIn('[ ! -s "$WORK/replace_binary.tsv" ]', t)

    def test_negative_control_09_parte_plano_e_script_executa(self):
        b = _find_bash()
        rec = ROOT / "rom/308os-7.1-0.9-compat.json"
        if not b or not rec.exists():
            self.skipTest("bash ou receita compat versionada ausente")
        shim = tempfile.mkdtemp()
        self.addCleanup(shutil.rmtree, shim, True)
        Path(shim, "python3").write_bytes(f'#!/bin/sh\nexec "{Path(sys.executable).as_posix()}" "$@"\n'.encode())
        bd = Path(b).parent
        path = os.pathsep.join([shim, str(bd), str(bd.parent / "usr" / "bin"), str(Path(sys.executable).parent)]) if os.name == "nt" \
            else shim + os.pathsep + os.environ["PATH"]
        env = dict(os.environ, PATH=path, PLAN_ONLY="1", PYTHONIOENCODING="utf-8")
        if subprocess.run([b, "-c", 'python3 -c "import sys" && command -v mktemp'], env=env, capture_output=True, timeout=120).returncode:
            self.skipTest("bash sem python3 utilizável")
        before = set(os.listdir(ROOT / "firmware/builds")) if (ROOT / "firmware/builds").is_dir() else set()
        r = subprocess.run([b, (ROOT / "rom/negative_control_09.sh").as_posix(), rec.as_posix()], env=env, capture_output=True, text=True,
                           encoding="utf-8", errors="replace", timeout=600)
        self.assertEqual(r.returncode, 0, r.stdout[-400:] + r.stderr[-400:])
        self.assertIn("build_09.sh recusou lab e base errada", r.stdout)
        self.assertIn("PLAN_ONLY=1", r.stdout)
        after = set(os.listdir(ROOT / "firmware/builds")) if (ROOT / "firmware/builds").is_dir() else set()
        self.assertEqual(before, after)                                                        # nenhuma pasta criada pelas receitas recusadas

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


class TestGuardaDeCaminhoELab(Tmp):
    """P2-5 / P2-6 na lógica Python (sempre roda, com ou sem bash)."""

    def test_build_dir_e_output_so_firmware_builds_nome(self):
        base = self.gen()
        for bd in ("firmware/builds/308os-7.1-0.9-a/../../x", "firmware/builds/308os-7.1-0.9-../x", "/firmware/builds/308os-7.1-0.9-a",
                   "/tmp/firmware/builds/308os-7.1-0.9-a", "C:/firmware/builds/308os-7.1-0.9-a", "firmware\\builds\\308os-7.1-0.9-a",
                   "firmware/builds/308os-7.1-0.9-a/sub", "firmware/builds/308os-7.1-0.9-", "x/firmware/builds/308os-7.1-0.9-a", None, 5):
            r = copy.deepcopy(base)
            r["image"]["build_dir"] = bd
            self.assertTrue(G.guard(r, "build") and G.guard(r, "stage"), repr(bd))
        for out in ("../x.img", "a/x.img", "a\\x.img", "", ".oculto", None, "x img"):
            r = copy.deepcopy(base)
            r["image"]["output"] = out
            self.assertTrue(G.guard(r, "build"), repr(out))
        self.assertEqual(G.guard(base, "build"), [])
        r = copy.deepcopy(base)
        r["image"]["build_dir"] = "firmware/builds/308os-7.1-0.9-dryrun"
        self.assertEqual(G.guard(r, "build"), [])

    def test_native_nao_aceita_artefato_de_lab_por_hash_ou_caminho(self):
        d = self.gen("native", ev=str(self.r / "ev/man.json"))
        self.assertEqual(G.guard(d, "build"), [])
        for mut in (lambda o: o.update(new_sha256=G.LAB_GOCSDK_SHA), lambda o: o.update(new_sha256=G.LAB_GOCSDK_SHA.upper()),
                    lambda o: o.update(new_file=G.LAB_GOCSDK), lambda o: o.update(new_file="x/../firmware/lab/y.bin"),
                    lambda o: o.update(new_file="FIRMWARE\\lab\\y.bin"), lambda o: o.update(new_file="/abs/firmware/lab/y.bin")):
            r = copy.deepcopy(d)
            mut(r["operations"][4])
            bad = G.guard(r, "build")
            self.assertTrue(any("laboratório" in b for b in bad), bad)

    def test_make_recipe_native_recusa_manifesto_apontando_para_lab(self):
        lab = self.r / "firmware/lab/rom09"
        lab.mkdir(parents=True)
        (lab / "x.bin").write_bytes(self.new)
        p = self.manifest({"BT_PATCH_PROVEN": 1, "evidence": ["x"], "new_sha256": sha(self.new), "new_file": "firmware/lab/rom09/x.bin"})
        with self.assertRaises(SystemExit) as c:
            self.gen("native", ev=p)
        self.assertIn("laboratório", str(c.exception))
        with mock.patch.object(G, "LAB_GOCSDK_SHA", sha(self.new)):
            with self.assertRaises(SystemExit) as c:
                self.gen("native", ev=str(self.r / "ev/man.json"))
        self.assertIn("laboratório", str(c.exception))

    def test_lab_relabel_para_native_e_recusado(self):
        (self.r / "firmware/lab/rom09").mkdir(parents=True)
        labbin = nc.make_elf(extra=b"LABDUAL")
        (self.r / G.LAB_GOCSDK).write_bytes(labbin)
        with mock.patch.object(G, "LAB_GOCSDK_SHA", sha(labbin)):
            d = self.gen("lab")
            self.assertTrue(G.guard(d, "build"))                                           # lab: recusada por ser lab
            r = copy.deepcopy(d)                                                           # troca de rótulo: tira todas as marcas lab
            for k in ("lab_only", "install"):
                r.pop(k, None)
                r["operations"][-1].pop(k, None)
            r["name"] = "308os-7.1-0.9-native"
            r["image"].update(build_dir="firmware/builds/308os-7.1-0.9-native", output="system_308os-7.1-0.9-native.img")
            r["operations"][3]["value"] = "7.1-0.9-native"
            self.assertFalse(G._is_lab(r))
            bad = G.guard(r, "build")
            self.assertTrue(any("laboratório" in b for b in bad), bad)
            r["operations"][-1]["new_file"] = "ev/outra_copia.bin"                          # mesmo hash em outro caminho: ainda recusa
            self.assertTrue(any("laboratório" in b for b in G.guard(r, "build")))

    def test_constantes_do_inject_plan_espelham_as_da_guarda(self):
        self.assertEqual(ip.LAB_NEW_SHA256, G.LAB_GOCSDK_SHA)
        self.assertEqual(ip.LAB_NEW_PREFIX, G.LAB_GOCSDK_PREFIX)
        self.assertTrue(G.LAB_GOCSDK.startswith(G.LAB_GOCSDK_PREFIX))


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
