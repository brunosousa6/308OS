"""ROM 1.1.0 (perfil 1.1, derivado da 1.0.0): receita/guarda/scripts por PERFIL; nenhum binário de sistema muda nesta versão.
OFFLINE; tudo sintético em tempdir (APK = zip falso, ELF falso, constantes de rom/nativeexp_approval.py trocadas por mock só no processo,
como nos testes 0.9/1.0). Nenhum build real, nenhuma imagem real, nenhum pendrive. Staging 1.1 não tem wrapper ainda (falta stage_110)."""
import copy
import hashlib
import json
import os
import shutil
import subprocess
import sys
import unittest
from pathlib import Path
from unittest import mock

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = Path(HERE).parent
sys.path.insert(0, HERE)
for _s in ("rom", "rom/ota", "."):
    sys.path.insert(0, str(ROOT / _s))
import make_recipe_100 as mr100  # noqa: E402
import make_recipe_110 as mr110  # noqa: E402
import inject_plan as ip  # noqa: E402
import nativeexp_approval as NX  # noqa: E402
import recipe_guard_09 as G  # noqa: E402
import stage_09  # noqa: E402
from test_rom09_nativeexp import NXTmp, APPROVAL_REL, CAND_REL  # noqa: E402
from test_rom09_recipes import AA_ARGS  # noqa: E402

BD = "firmware/builds/308os-7.1-1.1.0-conectada"
FLAGS_110 = "rom/overlay110/conectada/308os_rom_features.json"


def sha(b):
    return hashlib.sha256(b).hexdigest()


class P110(NXTmp):
    def setUp(self):
        super().setUp()
        shutil.copytree(ROOT / "rom/overlay100", self.r / "rom/overlay100")
        shutil.copytree(ROOT / "rom/overlay110", self.r / "rom/overlay110")
        # ADR-028: o APK real fica fora do Git; aqui um fixture sintetico e o SHA-256 esperado trocado por mock SO neste processo de teste
        self.cai = b"FIXTURE-SINTETICO-nao-e-o-CanAllInOne-real"
        (self.r / G.CAI_SRC).parent.mkdir(parents=True, exist_ok=True)
        (self.r / G.CAI_SRC).write_bytes(self.cai)
        pcai = mock.patch.object(G, "CAI_SHA", sha(self.cai))
        pcai.start()
        self.addCleanup(pcai.stop)
        for p in (mock.patch.object(G, "ROOT_DIR", str(self.r)), mock.patch.object(stage_09, "ROOT", str(self.r)), mock.patch.object(stage_09, "SIZE", 1)):
            p.start()
            self.addCleanup(p.stop)

    def r110(self):
        return mr110.recipe_110(AA_ARGS, APPROVAL_REL)

    def g(self, r, ctx="build_nativeexp", approval=APPROVAL_REL, profile="1.1"):
        return G.guard(r, ctx, root=str(self.r), approval=approval, profile=profile)


class TestPerfis110(unittest.TestCase):
    def test_rotulos_coerentes_e_sem_hash_duplicado(self):
        self.assertEqual((mr110.PROFILE, mr110.LABEL_110, mr110.VERSION_110), ("1.1", "7.1-1.1.0-conectada", "1.1.0"))
        self.assertEqual(G.PROFILES["1.1"]["label"], mr110.LABEL_110)
        self.assertEqual(mr110.NAME_110, "308os-7.1-1.1.0-conectada")
        self.assertEqual(mr110.BUILD_DIR_110, BD)
        self.assertEqual(NX.LABELS, tuple(p["label"] for p in G.PROFILES.values()))       # 0.9, 1.0 e 1.1: mesma op de 30 bytes
        self.assertEqual(G.NX_LABELS, NX.LABELS)
        self.assertEqual(G.DEFAULT_PROFILE, "0.9")
        self.assertEqual(G.PROFILES["1.1"]["usb_dir"], "ROM_110_CONECTADA")
        for f in ("rom/make_recipe_110.py", "rom/build_110.sh"):
            src = (ROOT / f).read_text(encoding="utf-8")
            for h in (G.ORIG_SHA, G.BASE_GOCSDK_SHA, NX.NEW_SHA, NX.ORIG30.hex(), NX.PATCH30.hex()):
                self.assertNotIn(h, src, f)

    def test_canallinone_constantes_fixas_e_sem_copia(self):
        self.assertEqual(G.CAI_SHA, "5d5eb076a125f1b5d172e458a1929074b26870635fb74ba1c296fc809e7087a1")
        self.assertEqual((G.CAI_DST, G.CAI_SRC), ("system/config/app/.app/CanAllInOne.apk", "backups/canallinone_26.10.30A/CanAllInOne.apk"))
        self.assertEqual(G.CAI_META, {"mode": "0644", "uid": 0, "gid": 0})
        self.assertNotIn(G.CAI_SHA, (ROOT / "rom/make_recipe_110.py").read_text(encoding="utf-8"))          # fonte unica: recipe_guard_09
        gi = (ROOT / ".gitignore").read_text(encoding="utf-8")
        self.assertIn("backups/", gi)                                                                         # origem fora do Git
        real = ROOT / G.CAI_SRC
        if real.is_file():                                                                                    # sem depender dele: so confere se existir
            self.assertEqual(sha(real.read_bytes()), G.CAI_SHA)

    def test_perfil_desconhecido_aborta(self):
        with self.assertRaises(SystemExit):
            G.get_profile("2.0")
        with self.assertRaises(SystemExit):
            G.guard({}, "build_nativeexp", profile="1.2")


class TestMakeRecipe110(P110):
    def test_receita_110_com_apk_ficticio(self):
        r = self.r110()
        self.assertEqual((r["name"], r["image"]["build_dir"], r["rom_product_version"]), ("308os-7.1-1.1.0-conectada", BD, "1.1.0"))
        self.assertEqual(G.recipe_label(r), "7.1-1.1.0-conectada")
        self.assertEqual(self.g(r), [])
        self.assertEqual(mr110.problems_110(r), [])
        rsb = [o for o in r["operations"] if o["op"] == "replace_system_binary"]
        self.assertEqual((len(rsb), rsb[0]["new_sha256"], rsb[0]["src_sha256"]), (1, NX.NEW_SHA, G.BASE_GOCSDK_SHA))
        self.assertEqual(r["image"]["orig_sha256"], G.ORIG_SHA)
        self.assertEqual(r["operations"][0]["src"], AA_ARGS)
        self.assertNotIn(str(self.r), json.dumps(r))
        self.assertNotIn("lab_only", r)

    def test_diferenca_para_a_100_so_apk_identificacao_e_flags(self):
        r100 = mr100.recipe_100(AA_ARGS, APPROVAL_REL)
        r110 = self.r110()
        # identificacao da ROM (aceite: nome/rotulo/versao)
        self.assertEqual((r110["name"], r110["image"]["build_dir"], r110["image"]["output"], r110["rom_product_version"]),
                         ("308os-7.1-1.1.0-conectada", BD, "system_308os-7.1-1.1.0-conectada.img", "1.1.0"))
        self.assertEqual(r110["derived_from"], {"recipe": "rom/308os-7.1-1.0.0-native.json", "label": "7.1-1.0.0-native"})
        # mesmas ops, na mesma ordem; com o MESMO apk, add_app e identica (na producao muda so src/sha/vc/versao do APK novo)
        self.assertEqual([o["op"] for o in r110["operations"]], [o["op"] for o in r100["operations"]] + ["add_file"])       # + CanAllInOne (ADR-028)
        self.assertEqual(r110["operations"][-1]["to"], G.CAI_DST)
        self.assertEqual(r110["operations"][0], r100["operations"][0])
        # flags (arquivo de recursos): so src e sha256 diferem
        a100, a110 = r100["operations"][1], r110["operations"][1]
        self.assertEqual({k: v for k, v in a110.items() if k not in ("src", "sha256")},
                         {k: v for k, v in a100.items() if k not in ("src", "sha256")})
        self.assertEqual((a110["src"], a100["src"]), (FLAGS_110, "rom/overlay100/native/308os_rom_features.json"))
        # set_prop do launcher identico; ro.308os.rom so o valor
        self.assertEqual(r110["operations"][2], r100["operations"][2])
        self.assertEqual((r110["operations"][3]["value"], r100["operations"][3]["value"]), ("7.1-1.1.0-conectada", "7.1-1.0.0-native"))
        # op gocsdk EXATAMENTE a mesma: nenhum binario de sistema muda nesta versao
        self.assertEqual(r110["operations"][4], r100["operations"][4])
        for k in ("orig_sha256", "orig_manifest"):
            self.assertEqual(r110["image"][k], r100["image"][k])

    def test_imagem_110_nao_carrega_flags_100_nem_09(self):
        r = self.r110()
        af = [o for o in r["operations"] if o["op"] == "add_file" and o["to"] != G.CAI_DST]
        self.assertEqual(len(af), 1)
        self.assertEqual(af[0]["src"], FLAGS_110)
        raw = (ROOT / af[0]["src"]).read_bytes()
        self.assertEqual(af[0]["sha256"], sha(raw))
        self.assertNotIn(b"\r", raw)
        self.assertNotIn(b"0.9", raw)
        fl = json.loads(raw)
        self.assertEqual(fl["rom"], "7.1-1.1.0-conectada")
        f100 = json.loads((ROOT / "rom/overlay100/native/308os_rom_features.json").read_bytes())
        self.assertEqual(fl["features"], f100["features"])                       # so o rotulo muda
        self.assertNotEqual(af[0]["sha256"], sha((ROOT / "rom/overlay100/native/308os_rom_features.json").read_bytes()))
        self.assertNotEqual(af[0]["sha256"], sha((ROOT / "rom/overlay09/nativeexp/308os_rom_features.json").read_bytes()))

    def test_guardas_09_e_100_recusam_receita_110(self):
        r = self.r110()
        self.assertTrue(G.guard(r, "build_nativeexp", root=str(self.r), approval=APPROVAL_REL))              # sem perfil = 0.9
        self.assertTrue(G.guard(r, "build", root=str(self.r)))
        self.assertTrue(G.guard(r, "stage", root=str(self.r)))
        self.assertTrue(G.guard(r, "build_nativeexp", root=str(self.r), approval=APPROVAL_REL, profile="1.0"))   # 1.0 exige o rotulo 1.0

    def test_apk_recusado(self):
        self.write_apk(self.apk, names=("classes.dex",))                                            # sem .so ARMv7 (emu)
        with self.assertRaises(SystemExit):
            self.r110()
        self.write_apk(self.apk)
        with self.assertRaises(SystemExit):
            mr110.recipe_110(str(self.r.parent / "fora.apk"), APPROVAL_REL)                          # fora do projeto

    def test_main_exige_out_e_nao_sobrescreve(self):
        out = self.r / "saida_110.json"
        with self.assertRaises(SystemExit):
            mr110.main(["--shell-apk", AA_ARGS])                                                     # --out obrigatorio (argparse)
        mr110.main(["--shell-apk", AA_ARGS, "--out", "saida_110.json"])
        self.assertEqual(self.g(json.loads(out.read_text(encoding="utf-8"))), [])
        with self.assertRaises(SystemExit):
            mr110.main(["--shell-apk", AA_ARGS, "--out", "saida_110.json"])


class TestNegativos110(P110):
    def aborts(self, mutate, msg, **kw):
        r = copy.deepcopy(self.r110())
        mutate(r)
        out = self.g(r, **kw) + mr110.problems_110(r)
        self.assertTrue(out, msg)

    def test_perfil_110_sobre_imagem_nao_original(self):
        self.aborts(lambda r: r["image"].update(orig_sha256="ab" * 32), "orig_sha256")
        self.aborts(lambda r: r["image"].update(orig_manifest="backups/outra/manifest.json"), "orig_manifest")

    def test_janela_alterada_fora_dos_30_bytes(self):
        rec = self.r110()                                                                            # receita valida gerada ANTES de adulterar os arquivos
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
        for v in ("7.1-1.0.0-native", "7.1-1.1.0-compat", "7.1-1.1.1-conectada", "7.1-0.9-nativeexp", "7.1-0.9-compat", ""):
            self.aborts(prop(v), v)
        self.aborts(lambda r: r["image"].update(build_dir="firmware/builds/308os-7.1-1.0.0-native"), "build_dir 1.0")
        self.aborts(lambda r: r["image"].update(build_dir="firmware/builds/outro"), "build_dir outro")
        self.aborts(lambda r: r["image"].update(build_dir="firmware/builds/308os-7.1-1.1.0-conectada/../x"), "build_dir ..")
        self.aborts(lambda r: r["image"].update(build_dir="/abs/308os-7.1-1.1.0-conectada"), "build_dir abs")
        self.aborts(lambda r: r.update(name="308os-7.1-1.0.0-native"), "name 1.0")
        self.aborts(lambda r: r.update(name="outro"), "name outro")
        self.aborts(lambda r: r["image"].update(output="../x.img"), "output")
        self.aborts(lambda r: r.update(rom_product_version="1.0.0"), "versao 1.0.0")
        self.aborts(lambda r: r.update(rom_product_version="1.1.1"), "versao 1.1.1")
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
        r = self.r110()
        for ctx in ("build", "stage"):
            self.assertTrue(self.g(r, ctx=ctx), ctx)
        self.assertTrue(self.g(r, approval=None))
        self.assertTrue(self.g(r, approval="rom/nao_existe.json"))
        self.assertTrue(self.g(r, ctx="stage_nativeexp", profile="0.9"))
        self.assertTrue(self.g(r, ctx="stage_nativeexp", profile="1.0"))

    def test_cli_guarda_com_e_sem_perfil(self):
        f = self.r / "r110.json"
        f.write_text(json.dumps(self.r110()), encoding="utf-8")
        self.assertEqual(G.main(["check", str(f), "build_nativeexp", APPROVAL_REL, "--profile", "1.1"]), 0)
        self.assertEqual(G.main(["check", str(f), "build_nativeexp", APPROVAL_REL]), 4)
        self.assertEqual(G.main(["check", str(f), "build", "--profile", "1.1"]), 2)
        with self.assertRaises(SystemExit):
            G.main(["check", str(f), "build_nativeexp", APPROVAL_REL, "--profile", "9.9"])


class TestCanAllInOne110(P110):
    """ADR-028: receita 1.1 aceita SO o CanAllInOne.apk original em system/config/app/.app/ com SHA-256 fixo, e SO no perfil 1.1."""

    def cai_op(self, r):
        return [o for o in r["operations"] if o["op"] == "add_file" and o["to"] == G.CAI_DST][0]

    def refused(self, mutate, frag="", profile="1.1"):
        r = copy.deepcopy(self.r110())
        mutate(r)
        bad = self.g(r, profile=profile)
        self.assertTrue(bad, frag)
        self.assertTrue(any(frag in m for m in bad), (frag, bad))

    def test_positivo_perfil_110_com_hash_certo(self):
        r = self.r110()
        op = self.cai_op(r)
        self.assertEqual((op["src"], op["sha256"], op["meta"]), (G.CAI_SRC, sha(self.cai), {"mode": "0644", "uid": 0, "gid": 0}))
        self.assertEqual(sum(1 for o in r["operations"] if o["op"] == "add_file"), 2)                        # flags + CanAllInOne
        self.assertEqual(self.g(r), [])
        self.assertEqual(self.g(r, ctx="generate"), [])

    def test_destino_diferente_recusado(self):
        for dst in ("system/config/app/.app/Outro.apk", "system/config/app/CanAllInOne.apk", "system/config/app/.app/canallinone.apk",
                    "system/config/app/.app/CanAllInOne.APK", "system/app/CanAllInOne/CanAllInOne.apk", "system/config/app/x/CanAllInOne.apk",
                    "system/bin/CanAllInOne.apk", "/system/config/app/.app/CanAllInOne.apk", "system/config/app/.app/CanAllInOne.apk ",
                    "system\\config\\app\\.app\\CanAllInOne.apk"):
            self.refused(lambda r, d=dst: self.cai_op(r).update(to=d), "add_file só pode gravar")

    def test_path_traversal_recusado(self):
        for dst in ("system/config/app/.app/../.app/CanAllInOne.apk", "system/config/app/.app/../../app/.app/CanAllInOne.apk",
                    "system/etc/../config/app/.app/CanAllInOne.apk", "system/config/app/.app/../CanAllInOne.apk",
                    "system/config/app/.app/CanAllInOne.apk/../../../../bin/sh", "../system/config/app/.app/CanAllInOne.apk"):
            self.refused(lambda r, d=dst: self.cai_op(r).update(to=d), "add_file só pode gravar")

    def test_mesmo_caminho_outro_hash_recusado(self):
        self.refused(lambda r: self.cai_op(r).update(sha256="ab" * 32), "sha256 deve ser")
        self.refused(lambda r: self.cai_op(r).update(sha256=sha(self.cai).upper()), "sha256 deve ser")
        self.refused(lambda r: self.cai_op(r).pop("sha256"), "sha256 deve ser")
        self.refused(lambda r: self.cai_op(r).update(sha256="a7f72eb844e668e9f6409333cb720b84e0d62237a5cdd1d92ec5d02702ea39fe"), "sha256 deve ser")  # APK de fabrica 22.12.29A

    def test_src_meta_e_flags_recusados(self):
        self.refused(lambda r: self.cai_op(r).update(src="backups/outro/CanAllInOne.apk"), "src deve ser")
        self.refused(lambda r: self.cai_op(r).update(src="../CanAllInOne.apk"), "src deve ser")
        self.refused(lambda r: self.cai_op(r).update(meta={"mode": "0777", "uid": 0, "gid": 0}), "meta deve ser")
        self.refused(lambda r: self.cai_op(r).update(meta={"mode": "0644", "uid": 1000, "gid": 1000}), "meta deve ser")
        self.refused(lambda r: self.cai_op(r).update(optional=True, id="x"), "opcional")

    def test_exatamente_uma_entrada_no_perfil_110(self):
        self.refused(lambda r: r["operations"].append(copy.deepcopy(self.cai_op(r))), "exatamente 1 add_file")
        self.refused(lambda r: r["operations"].remove(self.cai_op(r)), "exatamente 1 add_file")

    def test_outro_add_file_fora_de_etc_continua_recusado(self):
        for dst in ("system/bin/sh", "system/app/x.apk", "system/lib/libc.so", "system/config/app/AppConfig.xml", "system/config/app/.app/x.apk"):
            self.refused(lambda r, d=dst: r["operations"].append(dict(self.cai_op(r), to=d)), "add_file só pode gravar")
            self.refused(lambda r, d=dst: r["operations"].append({"op": "add_file", "to": d, "src": FLAGS_110, "sha256": "00" * 32}), "add_file só pode gravar")

    def test_perfis_09_e_10_recusam_a_entrada(self):
        r100 = mr100.recipe_100(AA_ARGS, APPROVAL_REL)
        op = copy.deepcopy(self.cai_op(self.r110()))
        r100["operations"].append(op)
        self.assertEqual(G.guard(mr100.recipe_100(AA_ARGS, APPROVAL_REL), "build_nativeexp", root=str(self.r), approval=APPROVAL_REL, profile="1.0"), [])  # 1.0 sem a entrada: ok (identica)
        bad = G.guard(r100, "build_nativeexp", root=str(self.r), approval=APPROVAL_REL, profile="1.0")
        self.assertTrue(any("só existe no perfil 1.1.0" in m for m in bad), bad)
        r90 = copy.deepcopy(r100)
        bad = G.guard(r90, "build_nativeexp", root=str(self.r), approval=APPROVAL_REL, profile="0.9")
        self.assertTrue(any("só existe no perfil 1.1.0" in m for m in bad), bad)
        r110 = self.r110()                                                                                    # receita 1.1 inteira sob 1.0 e 0.9: recusada
        self.assertTrue(any("só existe no perfil 1.1.0" in m for m in G.guard(r110, "build_nativeexp", root=str(self.r), approval=APPROVAL_REL, profile="1.0")))
        self.assertTrue(G.guard(r110, "build_nativeexp", root=str(self.r), approval=APPROVAL_REL, profile="0.9"))

    def test_apk_ausente_ou_hash_diferente_aborta_o_build(self):
        (self.r / G.CAI_SRC).write_bytes(self.cai + b"!")
        with self.assertRaises(SystemExit) as c:
            self.r110()
        self.assertIn("SHA-256", str(c.exception))
        (self.r / G.CAI_SRC).unlink()
        with self.assertRaises(SystemExit) as c:
            self.r110()
        self.assertIn("ausente", str(c.exception))
        out = self.r / "saida_110.json"
        with self.assertRaises(SystemExit):
            mr110.main(["--shell-apk", AA_ARGS, "--out", "saida_110.json"])
        self.assertFalse(out.exists())                                                                         # nada escrito quando o build para
        (self.r / G.CAI_SRC).write_bytes(self.cai)
        self.assertEqual(self.g(self.r110()), [])

    def _plan(self, rec, work="w"):
        ab = copy.deepcopy(rec)
        ab["operations"][0]["src"] = str(self.apk)
        ab["operations"][0]["sha256"] = sha(self.apk.read_bytes())
        f = self.r / "p110.json"
        f.write_text(json.dumps(ab), encoding="utf-8")
        return ip.plan(str(f), str(self.r), str(self.r / work), (), False, APPROVAL_REL)

    def test_plano_do_inject_aceita_so_a_entrada_certa(self):
        r = self._plan(self.r110())
        self.assertEqual([f[0] for f in r["files"]], ["etc/308os_rom_features.json", "config/app/.app/CanAllInOne.apk"])
        self.assertEqual([f[2:] for f in r["files"]][1], ("0644", 0, 0))
        self.assertEqual((self.r / "w" / "mkdirs.tsv").read_text(), "config/app/.app\tconfig/app\n")
        # plano sem a entrada: mkdirs.tsv vazio (perfis 0.9/1.0 inalterados)
        r100 = mr100.recipe_100(AA_ARGS, APPROVAL_REL)
        self._plan(r100, "w100")
        self.assertEqual((self.r / "w100" / "mkdirs.tsv").read_text(), "")

    def test_plano_do_inject_recusa_desvios(self):
        def refuses(mutate, frag):
            rec = copy.deepcopy(self.r110())
            mutate(rec)
            with self.assertRaises(SystemExit) as c:
                self._plan(rec)
            self.assertIn(frag, str(c.exception))
        refuses(lambda r: self.cai_op(r).update(sha256="ab" * 32), "CanAllInOne")
        refuses(lambda r: self.cai_op(r).update(to="system/config/app/.app/Outro.apk"), "fora de system/etc")
        refuses(lambda r: self.cai_op(r).update(to="system/config/app/.app/../.app/CanAllInOne.apk"), "")
        refuses(lambda r: [o.update(value="7.1-1.0.0-native") for o in r["operations"] if o.get("key") == "ro.308os.rom"], "só na receita 7.1-1.1.0-conectada")
        refuses(lambda r: self.cai_op(r).update(meta={"mode": "0644", "uid": 1000, "gid": 1000}), "meta deve ser")
        stale = self.r110()
        (self.r / G.CAI_SRC).write_bytes(self.cai + b"!")                                                      # arquivo mudou depois da receita
        with self.assertRaises(SystemExit):
            self._plan(stale)

    def test_scripts_so_liberam_o_caminho_fixo(self):
        sh = (ROOT / "rom/inject.sh").read_text(encoding="utf-8")
        ck = (ROOT / "rom/check_images.sh").read_text(encoding="utf-8")
        self.assertIn("mkdirs.tsv", sh)
        self.assertIn("diretório novo", sh)
        self.assertIn("cai_problems", ck)                                                                      # check_images chama a guarda unica
        self.assertIn("add_file fora de /etc/", ck)
        self.assertNotIn("5d5eb076", sh + ck)                                                                  # hash mora so em recipe_guard_09 (fonte unica)
        self.assertNotIn("system/config/app/.app/CanAllInOne.apk", ck)


class TestScripts110(unittest.TestCase):
    @staticmethod
    def _bash():
        """Bash para a checagem de sintaxe. O bash.EXE do System32 é o lançador do WSL: com a VM fria ele trava a suíte inteira,
        então é ignorado em favor de um bash nativo (Git). No CI (Linux) o `which` resolve /bin/bash direto."""
        b = shutil.which("bash") or ""
        if b and os.path.normcase(b) != os.path.normcase(r"C:\Windows\system32\bash.exe"):
            return b
        for p in (r"C:\Program Files\Git\bin\bash.exe", r"C:\Program Files\Git\usr\bin\bash.exe"):
            if os.path.isfile(p):
                return p
        return None

    def test_build_110_so_chama_build_09_com_perfil_1_1(self):
        s = (ROOT / "rom/build_110.sh").read_text(encoding="utf-8")
        self.assertIn("build_09.sh", s)
        self.assertIn("--profile 1.1 --nativeexp-approved rom/rom09_nativeexp_approval.json", s)
        b = (ROOT / "rom/build_09.sh").read_text(encoding="utf-8")
        self.assertIn('PROFILE="0.9"', b)                                   # padrao 0.9
        self.assertIn('1.1) PFX="firmware/builds/308os-7.1-1.1.0-"', b)     # e o case novo so acrescenta o 1.1
        self.assertIn('"$PFX"', b)
        self.assertNotIn("INJECT_ENABLE_REPLACE_BINARY=1", b + s)
        bash = self._bash()
        if bash:                                                            # so sintaxe (-n): nada e executado
            for f in ("rom/build_110.sh", "rom/build_09.sh", "rom/build_100.sh"):
                r = subprocess.run([bash, "-n", str(ROOT / f)], capture_output=True, text=True)
                self.assertEqual(r.returncode, 0, r.stderr)

    def test_check_images_aceita_os_tres_rotulos(self):
        self.assertIn("in NX.LABELS", (ROOT / "rom/check_images.sh").read_text(encoding="utf-8"))


if __name__ == "__main__":
    unittest.main()
