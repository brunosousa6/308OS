"""ROM 1.1.0 (perfil 1.1, derivado da 1.0.0): receita/guarda/scripts por PERFIL; o gocsdk_xr829 leva 30 B + 2 B (ADR-031), so na 1.1.
OFFLINE; tudo sintético em tempdir (APK = zip falso, ELF falso, constantes de rom/nativeexp_approval.py trocadas por mock só no processo,
como nos testes 0.9/1.0). Nenhum build real, nenhuma imagem real, nenhum pendrive. O staging (stage_110) é testado em tests/test_rom110_stage.py."""
import copy
import hashlib
import json
import os
import shlex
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
import make_recipe_09 as mr  # noqa: E402
import test_rom_e2e_wsl as E  # noqa: E402  (so o modulo: nao traz as classes de teste para este namespace)
import test_rom09_nativeexp_e2e_wsl as E9  # noqa: E402
from test_rom09_nativeexp import NXTmp, APPROVAL_REL, CAND_REL  # noqa: E402
from test_rom09_recipes import AA_ARGS  # noqa: E402

BD = "firmware/builds/308os-7.1-1.1.0-conectada"
TALK_REL = NX.TALK_APPROVAL_REL
CAND110 = NX.TALK_CANDIDATE_REL
L09, L100, L110 = NX.LABELS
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
        # segunda janela SINTETICA (nao sobrepoe a de 30 bytes) e candidato/manifesto 1.1
        self.off2 = len(self.orig) - 10
        b2 = self.orig[self.off2:self.off2 + 2]
        a2 = bytes(x ^ 0x33 for x in b2)
        self.new110 = self.new[:self.off2] + a2 + self.new[self.off2 + 2:]
        for p in (mock.patch.object(NX, "TALK_OFF", self.off2), mock.patch.object(NX, "TALK_BEFORE", b2),
                  mock.patch.object(NX, "TALK_AFTER", a2), mock.patch.object(NX, "TALK_NEW_SHA", sha(self.new110))):
            p.start()
            self.addCleanup(p.stop)
        (self.r / CAND110).parent.mkdir(parents=True)
        (self.r / CAND110).write_bytes(self.new110)
        self.write_approval(self.approval110(), TALK_REL)

    def approval110(self, **kw):
        sp = NX.spec_for(L110)
        man = self.approval(schema=sp.schema, evidence_class=sp.evidence_class, candidate_file=CAND110, new_sha256=sp.new_sha,
                            expected_patch_sha256=sp.new_sha, patch_window_offset_hex=NX.window_hex(sp), patch_window_length=32,
                            diff=[{"offset": o, "length": len(a), "before_hex": b.hex(), "after_hex": a.hex(),
                                   "bytes_differing": sum(x != y for x, y in zip(b, a))} for o, b, a in sp.windows])
        man.update(kw)
        return man

    def r110(self):
        return mr110.recipe_110(AA_ARGS, TALK_REL)

    def g(self, r, ctx="build_nativeexp", approval=TALK_REL, profile="1.1"):
        return G.guard(r, ctx, root=str(self.r), approval=approval, profile=profile)


class TestPerfis110(unittest.TestCase):
    def test_rotulos_coerentes_e_sem_hash_duplicado(self):
        self.assertEqual((mr110.PROFILE, mr110.LABEL_110, mr110.VERSION_110), ("1.1", "7.1-1.1.0-conectada", "1.1.0"))
        self.assertEqual(G.PROFILES["1.1"]["label"], mr110.LABEL_110)
        self.assertEqual(mr110.NAME_110, "308os-7.1-1.1.0-conectada")
        self.assertEqual(mr110.BUILD_DIR_110, BD)
        self.assertEqual(NX.LABELS, tuple(p["label"] for p in G.PROFILES.values()))       # 0.9, 1.0 e 1.1: variante nativeexp
        self.assertEqual(G.NX_LABELS, NX.LABELS)
        self.assertEqual(G.DEFAULT_PROFILE, "0.9")
        self.assertEqual(G.PROFILES["1.1"]["usb_dir"], "ROM_110_CONECTADA")
        for f in ("rom/make_recipe_110.py", "rom/build_110.sh"):
            src = (ROOT / f).read_text(encoding="utf-8")
            for h in (G.ORIG_SHA, G.BASE_GOCSDK_SHA, NX.NEW_SHA, NX.TALK_NEW_SHA, NX.ORIG30.hex(), NX.PATCH30.hex()):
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
        self.assertEqual((len(rsb), rsb[0]["new_sha256"], rsb[0]["src_sha256"]), (1, NX.TALK_NEW_SHA, G.BASE_GOCSDK_SHA))
        self.assertEqual(r["image"]["orig_sha256"], G.ORIG_SHA)
        self.assertEqual(r["operations"][0]["src"], AA_ARGS)
        self.assertNotIn(str(self.r), json.dumps(r))
        self.assertNotIn("lab_only", r)

    def test_diferenca_para_a_100_apk_identificacao_flags_e_daemon(self):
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
        # op gocsdk: muda SO o candidato/aprovacao/evidencia; base, caminho e metadados identicos
        d110, d100 = r110["operations"][4], r100["operations"][4]
        self.assertEqual({k for k in set(d110) | set(d100) if d110.get(k) != d100.get(k)},
                         {"new_file", "new_sha256", "approval_manifest", "approval_manifest_sha256", "approval_id", "evidence_class", "note"}
                         - ({"approval_id"} if d110["approval_id"] == d100["approval_id"] else set()))
        self.assertEqual((d100["new_sha256"], d110["new_sha256"]), (NX.NEW_SHA, NX.TALK_NEW_SHA))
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
            mr110.recipe_110(str(self.r.parent / "fora.apk"), TALK_REL)                          # fora do projeto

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

    def test_janela_alterada_fora_das_janelas(self):
        rec = self.r110()                                                                            # receita valida gerada ANTES de adulterar os arquivos
        self.assertEqual(self.g(rec), [])
        (self.r / CAND110).write_bytes(bytes([self.new110[0] ^ 1]) + self.new110[1:])                 # 1 byte fora das janelas
        self.assertTrue(self.g(rec))
        (self.r / CAND110).write_bytes(self.new110)
        self.assertEqual(self.g(rec), [])
        hexw = NX.window_hex(NX.spec_for(L110))
        for kw in ({"patch_window_offset_hex": hexw.split(",")[0]}, {"patch_window_length": 33}, {"diff": self.approval()["diff"]}):
            self.write_approval(self.approval110(**kw), TALK_REL)
            self.assertTrue(self.g(rec), kw)
        self.write_approval(self.approval110(), TALK_REL)
        self.assertEqual(self.g(rec), [])

    def test_byte_extra_recusado_mesmo_com_o_hash_certo(self):
        extra = bytes([self.new110[0] ^ 1]) + self.new110[1:]
        with mock.patch.object(NX, "TALK_NEW_SHA", sha(extra)):                                      # isola a checagem de bytes da de hash
            bad = NX.binary_problems(self.orig, extra, L110)
        self.assertEqual(bad, ["ha diferenca FORA das janelas do perfil"])

    def test_hash_novo_recusado_na_09_e_100_e_antigo_na_110(self):
        self.assertEqual(NX.binary_problems(self.orig, self.new110, L110), [])
        self.assertEqual(NX.binary_problems(self.orig, self.new, L100), [])
        for label in (L09, L100):
            self.assertTrue(NX.binary_problems(self.orig, self.new110, label), label)
        self.assertTrue(NX.binary_problems(self.orig, self.new110))                                   # omitido = regra de 30 B
        self.assertTrue(NX.binary_problems(self.orig, self.new, L110))
        r100 = mr100.recipe_100(AA_ARGS, APPROVAL_REL)
        op110 = [o for o in self.r110()["operations"] if o["op"] == "replace_system_binary"][0]
        op100 = [o for o in r100["operations"] if o["op"] == "replace_system_binary"][0]
        for prof, lab in (("1.0", L100), ("0.9", L09)):
            r = copy.deepcopy(r100)
            r["operations"] = [op110 if o["op"] == "replace_system_binary" else o for o in r["operations"]]
            self.assertTrue(self.g(r, approval=TALK_REL, profile=prof), prof)
            self.assertTrue(NX.op_problems(op110, str(self.r), None, label=lab), lab)
        r = self.r110()
        r["operations"] = [op100 if o["op"] == "replace_system_binary" else o for o in r["operations"]]
        self.assertTrue(self.g(r, approval=APPROVAL_REL))
        self.assertTrue(NX.op_problems(op100, str(self.r), None, label=L110))

    def test_manifesto_trocado_recusado(self):
        self.assertTrue(NX.approval_problems(self.approval(), L110))                                  # antigo no perfil 1.1
        for lab in (L09, L100):
            self.assertTrue(NX.approval_problems(self.approval110(), lab), lab)
        self.assertTrue(NX.approval_problems(self.approval110()))
        with self.assertRaises(SystemExit):
            mr110.recipe_110(AA_ARGS, APPROVAL_REL)
        with self.assertRaises(SystemExit):
            mr100.recipe_100(AA_ARGS, TALK_REL)

    def test_perfil_ausente_ou_desconhecido_recusado(self):
        for lab in (None, "", "7.1-2.0.0", "7.1-0.9-compat"):
            self.assertIsNone(NX.spec_for(lab), lab)
            self.assertTrue(NX.binary_problems(self.orig, self.new110, lab), lab)
            self.assertTrue(NX.binary_problems(self.orig, self.new, lab), lab)
            self.assertTrue(NX.approval_problems(self.approval110(), lab), lab)
            self.assertTrue(NX.op_problems({"op": "replace_system_binary"}, str(self.r), label=lab), lab)
        o, n = self.r / "o.bin", self.r / "n.bin"
        o.write_bytes(self.orig)
        n.write_bytes(self.new110)
        self.assertEqual(NX.main(["check-binaries", str(o), str(n), "--label", L110]), 0)
        for extra in ([], ["--label", ""], ["--label", "x"], ["--label", L100]):
            self.assertEqual(NX.main(["check-binaries", str(o), str(n)] + extra), 4, extra)

    def test_plano_sem_rotulo_e_rota_native_recusam(self):
        r = self.r110()
        r["operations"] = [o for o in r["operations"] if o.get("key") != "ro.308os.rom" and o.get("to") != G.CAI_DST]
        op = [o for o in r["operations"] if o["op"] == "replace_system_binary"][0]
        with self.assertRaises(SystemExit) as c:
            ip.validate_nativeexp(op, r["operations"], str(self.r), TALK_REL)
        self.assertIn("perfil ausente", str(c.exception))
        with self.assertRaises(SystemExit) as c:
            ip.validate_replace_binary(dict(op, variant="native"), r["operations"], str(self.r), True)
        self.assertIn("ADR-031", str(c.exception))
        self.assertTrue(G.lab_artifact_problems(dict(op, variant="native")))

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
        self.assertEqual(G.main(["check", str(f), "build_nativeexp", TALK_REL, "--profile", "1.1"]), 0)
        self.assertEqual(G.main(["check", str(f), "build_nativeexp", APPROVAL_REL, "--profile", "1.1"]), 4)
        self.assertEqual(G.main(["check", str(f), "build_nativeexp", APPROVAL_REL]), 4)
        self.assertEqual(G.main(["check", str(f), "build", "--profile", "1.1"]), 2)
        with self.assertRaises(SystemExit):
            G.main(["check", str(f), "build_nativeexp", TALK_REL, "--profile", "9.9"])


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
        label = G.recipe_label(rec)
        return ip.plan(str(f), str(self.r), str(self.r / work), (), False, APPROVAL_REL if label == L100 else TALK_REL)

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
        def rotulo_100(r):
            for o in r["operations"]:
                if o.get("key") == "ro.308os.rom":
                    o["value"] = L100
        refuses(rotulo_100, "nativeexp recusada")                                        # daemon 1.1 sob rotulo 1.0
        op100 = [o for o in mr100.recipe_100(AA_ARGS, APPROVAL_REL)["operations"] if o["op"] == "replace_system_binary"][0]

        def tudo_100(r):
            rotulo_100(r)
            r["operations"] = [op100 if o["op"] == "replace_system_binary" else o for o in r["operations"]]
        refuses(tudo_100, "só na receita 7.1-1.1.0-conectada")                           # CanAllInOne continua so na 1.1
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


class TestProvenance110(P110):
    """provenance por perfil, com leitor de imagem FALSO (sem debugfs)."""

    def test_grava_e_verifica_so_com_o_hash_110(self):
        r = self.r110()
        bd = self.r / BD
        bd.mkdir(parents=True)
        rec = bd / "recipe.json"
        rec.write_text(json.dumps(r), encoding="utf-8")
        img = bd / r["image"]["output"]
        img.write_bytes(b"IMAGEM-SINTETICA")
        with self.assertRaises(SystemExit):
            G.make_provenance(str(rec), str(img), reader=lambda i: NX.NEW_SHA, root=str(self.r))
        pv = G.make_provenance(str(rec), str(img), reader=lambda i: NX.TALK_NEW_SHA, root=str(self.r))
        self.assertEqual((pv["gocsdk_new_sha256"], pv["evidence_class"]), (NX.TALK_NEW_SHA, NX.TALK_EVIDENCE_CLASS))
        (bd / G.PROVENANCE).write_text(json.dumps(pv), encoding="utf-8")

        def verify(got, profile="1.1"):
            return G.verify_provenance_nativeexp(str(bd), r, str(img), sha(img.read_bytes()), str(self.r), reader=lambda i: got, profile=profile)
        self.assertEqual(verify(NX.TALK_NEW_SHA), [])
        self.assertTrue(verify(NX.NEW_SHA))
        self.assertTrue(verify(NX.TALK_NEW_SHA, "1.0"))


CAND110_REAL = ROOT / NX.TALK_CANDIDATE_REL


@unittest.skipUnless(E9.ORIG_BIN.is_file() and E9.CAND_BIN.is_file() and CAND110_REAL.is_file(), "firmware/candidatos ausentes (fora do Git)")
class TestE2E110(E.E2EBase):
    """inject.sh e check_images.sh REAIS (WSL) sobre mini-imagem, com os binarios reais. Nenhum build da ROM, nenhuma imagem real."""

    @classmethod
    def setUpClass(cls):
        if not E.wsl_available():
            raise unittest.SkipTest("WSL/e2fsprogs indisponivel")
        r = E.wsl(E9.NX_FIXTURE, timeout=300)
        if r.returncode != 0:
            raise unittest.SkipTest(f"fixture nao pode ser criada (WSL): {r.stderr[-400:]}")
        cls.W = r.stdout.strip().splitlines()[-1]
        op09 = mr._nativeexp_op(NX.APPROVAL_REL)
        box = {"operations": [dict(op09)]}
        mr110._use_daemon_talking(box, TALK_REL)
        for name, label, op in (("r09", L09, op09), ("r110", L110, box["operations"][0])):
            mk = E9.MK_RECIPE.replace("308os-7.1-0.9-nativeexp", "308os-" + label).replace('"7.1-0.9-nativeexp"', f'"{label}"')
            mk = mk.replace("/nx_recipe.json", f"/{name}.json").replace("/nx_op.json", f"/{name}_op.json")
            r = E.wsl(f"cat > {shlex.quote(cls.W)}/{name}_op.json <<'EOF'\n{json.dumps(op)}\nEOF\n"
                      f"W={shlex.quote(cls.W)} python3 - <<'PY'\n{mk}\nPY\n")
            if r.returncode != 0:
                raise AssertionError(f"receita {name} nao pode ser criada: {r.stderr[-400:]}")

    def inject(self, recipe, approval, out):
        r = self.sh(f'cd "$ROOT"; INJECT_OUT_ROOT="$W/out" bash "$ROOT/rom/inject.sh" --nativeexp-approved "{approval}" "$W/{recipe}.json" '
                    f'"$W/orig/system.img" "$W/out/{out}" "$ROOT"')
        self.assertEqual(r.returncode, 0, r.stdout[-800:] + r.stderr[-800:])

    def check(self, img, recipe):
        return self.sh(f'bash "$ROOT/rom/check_images.sh" "$W/orig/system.img" "$W/out/{img}" "$W/rep_{img}_{recipe}" --recipe "$W/{recipe}.json"')

    def test_imagem_110_aceita_e_cruzamentos_recusados(self):
        self.inject("r110", TALK_REL, "a.img")
        got = self.sh('debugfs -R "dump /bin/gocsdk_xr829 $W/_x.bin" "$W/out/a.img" 2>/dev/null; sha256sum "$W/_x.bin" | cut -d" " -f1').stdout.strip()
        self.assertEqual(got, NX.TALK_NEW_SHA)
        man = json.loads(self.cat('"$W/out/a.img.manifest.json"'))
        op = [o for o in man["operations"] if o["op"] == "replace_system_binary"][0]
        self.assertEqual((op["new_sha256"], op["evidence_class"]), (NX.TALK_NEW_SHA, NX.TALK_EVIDENCE_CLASS))
        c = self.check("a.img", "r110")
        self.assertEqual(c.returncode, 0, c.stdout[-900:] + c.stderr[-600:])
        self.assertIn("APROVAVEL=SIM", c.stdout)
        c = self.check("a.img", "r09")                                       # imagem 1.1 com receita 0.9
        self.assertEqual(c.returncode, 6, c.stdout[-600:] + c.stderr[-600:])
        self.inject("r09", APPROVAL_REL, "b.img")
        c = self.check("b.img", "r110")                                      # daemon da 1.0 com receita 1.1
        self.assertEqual(c.returncode, 6, c.stdout[-600:] + c.stderr[-600:])
        self.assertIn("APROVAVEL=NAO", c.stdout)

    def troca_daemon(self, img, out, binario):
        """Copia a imagem e troca SO o conteudo do daemon (mesmos modo, dono e rotulo SELinux): rotulo do build.prop fica intacto."""
        r = self.sh(f'''set -e
cp "$W/out/{img}" "$W/out/{out}"
[ ! -f "$W/out/{img}.manifest.json" ] || cp "$W/out/{img}.manifest.json" "$W/out/{out}.manifest.json"
cat > "$W/{out}.dbg" <<EOF
rm /bin/gocsdk_xr829
write {shlex.quote(binario)} /bin/gocsdk_xr829
sif /bin/gocsdk_xr829 mode 0100755
sif /bin/gocsdk_xr829 uid 0
sif /bin/gocsdk_xr829 gid 2000
ea_set /bin/gocsdk_xr829 security.selinux u:object_r:system_file:s0\\\\000
EOF
debugfs -w -f "$W/{out}.dbg" "$W/out/{out}" >/dev/null 2>&1
debugfs -R "dump /bin/gocsdk_xr829 $W/_t.bin" "$W/out/{out}" 2>/dev/null; sha256sum "$W/_t.bin" | cut -d" " -f1''')
        self.assertEqual(r.returncode, 0, r.stdout[-400:] + r.stderr[-400:])
        return r.stdout.strip()

    def test_so_o_daemon_trocado_e_recusado_pelo_hash(self):
        """Isola a checagem do daemon: o build.prop continua o da receita, so o binario e o do outro perfil."""
        self.inject("r110", TALK_REL, "p110.img")
        self.inject("r09", APPROVAL_REL, "p09.img")
        self.sh(f'cp "$ROOT/{NX.TALK_CANDIDATE_REL}" "$W/novo.bin"; cp "$ROOT/{NX.CANDIDATE_REL}" "$W/antigo.bin"')
        for img, recipe, binario, esperado in (("p110.img", "r110", "antigo.bin", NX.NEW_SHA), ("p09.img", "r09", "novo.bin", NX.TALK_NEW_SHA)):
            with self.subTest(recipe=recipe):
                self.assertEqual(self.troca_daemon(img, "x_" + img, f"{self.W}/{binario}"), esperado)
                c = self.check("x_" + img, recipe)
                self.assertEqual(c.returncode, 6, c.stdout[-600:] + c.stderr[-600:])
                self.assertIn("candidato com sha256 diferente", c.stdout + c.stderr)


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
        self.assertIn("--profile 1.1 --nativeexp-approved rom/rom110_talking_approval.json", s)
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
