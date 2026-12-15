"""ROM 0.9 nativeexp (EXPERIMENTO autorizado; ARM_EMULATED; NAO e BT_PATCH_PROVEN): aprovacao, guarda, plano, receita, provenance e staging.

OFFLINE. ELF/janela SINTETICOS em tempdir: as constantes de rom/nativeexp_approval.py (sha da base/candidato, janela, bytes) sao trocadas por
mock SO dentro do processo para casar com o binario sintetico; os testes que usam os valores REAIS (manifesto versionado, constantes) estao
em TestAprovacaoVersionada. Negativos: lab renomeado, JSON trocado, outro sha/offset, base errada, BT_PATCH_PROVEN falsificado,
variavel de ambiente sem manifesto.
"""
import copy
import hashlib
import json
import os
import runpy
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest import mock

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = Path(HERE).parent
sys.path.insert(0, HERE)
sys.path.insert(0, str(ROOT / "rom"))
sys.path.insert(0, str(ROOT / "rom" / "ota"))
sys.path.insert(0, str(ROOT))
import inject_plan as ip  # noqa: E402
import make_recipe_09 as mr  # noqa: E402
import negative_cases_09 as nc  # noqa: E402
import nativeexp_approval as NX  # noqa: E402
import recipe_guard_09 as G  # noqa: E402
import stage_09  # noqa: E402
import toolkit.rombuilder  # noqa: E402,F401  (inject_plan.plan faz `from toolkit import ...` com a raiz falsa: pre-importa da raiz real)
import toolkit.romprofiles  # noqa: E402,F401
from test_rom09_recipes import Tmp, measure_ok, AA_ARGS  # noqa: E402,F401

APPROVAL_REL = NX.APPROVAL_REL
CAND_REL = NX.CANDIDATE_REL


def sha(b):
    return hashlib.sha256(b).hexdigest()


class NXTmp(Tmp):
    """Raiz falsa com original sintetico, candidato sintetico (janela de 30 bytes) e manifesto de aprovacao valido (constantes mockadas)."""

    def setUp(self):
        super().setUp()
        self.orig = nc.make_elf(extra=b"A" * 80)
        self.off = len(self.orig) - 50
        self.o30 = self.orig[self.off:self.off + 30]
        self.p30 = bytes(b ^ 0x5A for b in self.o30)
        self.new = self.orig[:self.off] + self.p30 + self.orig[self.off + 30:]
        for p in (mock.patch.object(NX, "BASE_SHA", sha(self.orig)), mock.patch.object(NX, "NEW_SHA", sha(self.new)),
                  mock.patch.object(NX, "WINDOW_OFF", self.off), mock.patch.object(NX, "ORIG30", self.o30),
                  mock.patch.object(NX, "PATCH30", self.p30), mock.patch.object(G, "BASE_GOCSDK_SHA", sha(self.orig)),
                  mock.patch.dict(ip.KNOWN_BASES, {ip.RSB_ALLOWLIST[0]: sha(self.orig)})):
            p.start()
            self.addCleanup(p.stop)
        (self.r / G.ORIG_TREE / ip.RSB_ALLOWLIST[0]).write_bytes(self.orig)
        (self.r / "firmware/modified/rom09-nativeexp").mkdir(parents=True)
        (self.r / CAND_REL).write_bytes(self.new)
        (self.r / "rom").mkdir(exist_ok=True)
        self.write_approval(self.approval())

    def approval(self, **kw):
        man = {"schema": NX.SCHEMA, "release_variant": "nativeexp", "approval_id": "NATIVEEXP-TESTE-01", "EXPERIMENTAL_APPROVED": 1,
               "approved_by_owner": "2026-12-15: teste sintetico", "evidence_class": "ARM_EMULATED", "hardware_field_proven": False,
               "field_validated": False, "install_experimental": True, "nwd_version": NX.NWD_VERSION, "target": NX.TARGET,
               "candidate_file": CAND_REL, "original_sha256": NX.BASE_SHA, "new_sha256": NX.NEW_SHA, "expected_patch_sha256": NX.NEW_SHA,
               "size_before": len(self.orig), "size_after": len(self.new), "patch_window_offset_hex": NX.window_hex(), "patch_window_length": 30,
               "diff": [{"offset": self.off, "length": 30, "before_hex": self.o30.hex(), "after_hex": self.p30.hex(),
                         "bytes_differing": NX.bytes_differing()}],
               "original_image_sha256": NX.IMAGE_ORIG_SHA, "rollback_image_sha256": NX.IMAGE_ORIG_SHA,
               "evidence": ["emulacao SINTETICA (teste)"], "test_results": {"sintetico": True}}
        man.update(kw)
        return man

    def write_approval(self, man, rel=APPROVAL_REL):
        p = self.r / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(json.dumps(man), encoding="utf-8")
        return str(p)

    def gen_nx(self, build=None):
        return mr.recipe(AA_ARGS, build or "308os-7.1-0.9-nativeexp", "nativeexp", None, APPROVAL_REL)

    def abs_plan_recipe(self, d):
        """receita com caminhos absolutos do add_app/add_file (como nos outros testes) para o ip.plan com raiz falsa."""
        ab = copy.deepcopy(d)
        ab["operations"][0]["src"] = str(self.apk)
        ab["operations"][0]["sha256"] = sha(self.apk.read_bytes())
        ab["operations"][1]["src"] = str(self.r / ab["operations"][1]["src"])
        f = self.r / "nx.json"
        f.write_text(json.dumps(ab), encoding="utf-8")
        return str(f)


class TestAprovacao(NXTmp):
    def test_manifesto_valido_e_recusas_de_campos(self):
        self.assertEqual(NX.approval_problems(self.approval()), [])
        self.assertEqual(NX.approval_problems(self.approval(BT_PATCH_PROVEN=0)), [])       # 0 inteiro e tolerado (nunca escrito por nos)
        casos = {"approved_int": dict(EXPERIMENTAL_APPROVED=True), "approved_zero": dict(EXPERIMENTAL_APPROVED=0), "approved_str": dict(EXPERIMENTAL_APPROVED="1"),
                 "proven_1": dict(BT_PATCH_PROVEN=1), "proven_true": dict(BT_PATCH_PROVEN=True), "proven_str": dict(BT_PATCH_PROVEN="1"),
                 "hw_true": dict(hardware_field_proven=True), "hw_ausente": dict(hardware_field_proven=None),
                 "field_true": dict(field_validated=True), "class_antiga": dict(evidence_class="ARM_EMULATION_ONLY"),
                 "class_campo": dict(evidence_class="FIELD_PROVEN"), "install_false": dict(install_experimental=False),
                 "data": dict(approved_by_owner="sem data"), "id_curto": dict(approval_id="x"), "schema": dict(schema="outro"),
                 "variante": dict(release_variant="native"), "base": dict(original_sha256="ab" * 32), "novo": dict(new_sha256="ab" * 32),
                 "img": dict(original_image_sha256="ab" * 32), "rollback": dict(rollback_image_sha256="ab" * 32),
                 "janela_off": dict(patch_window_offset_hex="0x10500..0x1051d"), "janela_len": dict(patch_window_length=31),
                 "candidato_lab": dict(candidate_file="firmware/lab/rom09/gocsdk_xr829.dualpass"),
                 "candidato_outro": dict(candidate_file="firmware/modified/outro/gocsdk_xr829"), "target": dict(target="system/bin/su"),
                 "tamanhos": dict(size_after=len(self.new) + 1), "evidencia_vazia": dict(evidence=[]), "sem_testes": dict(test_results={}),
                 "prova_nova": dict(field_proven_xyz=True), "diff_vazio": dict(diff=[]),
                 "diff_off": dict(diff=[{"offset": self.off + 1, "length": 30, "before_hex": self.o30.hex(), "after_hex": self.p30.hex(),
                                         "bytes_differing": NX.bytes_differing()}]),
                 "diff_depois": dict(diff=[{"offset": self.off, "length": 30, "before_hex": self.o30.hex(), "after_hex": self.o30.hex(),
                                            "bytes_differing": NX.bytes_differing()}])}
        for nome, kw in casos.items():
            self.assertTrue(NX.approval_problems(self.approval(**kw)), nome)
        for nome in ("EXPERIMENTAL_APPROVED", "evidence_class", "install_experimental", "approval_id", "diff", "patch_window_offset_hex"):
            m = self.approval()
            del m[nome]
            self.assertTrue(NX.approval_problems(m), nome)
        self.assertTrue(NX.approval_problems([1]))

    def test_leitor_recusa_symlink_inexistente_e_json_invalido(self):
        self.assertIsNone(NX.read_approval("nao-existe.json", str(self.r))[0])
        (self.r / "lixo.json").write_text("{nao json", encoding="utf-8")
        self.assertTrue(NX.read_approval("lixo.json", str(self.r))[2])
        man, msha, bad = NX.read_approval(APPROVAL_REL, str(self.r))
        self.assertEqual((bad, msha), ([], sha((self.r / APPROVAL_REL).read_bytes())))


class TestBytes(NXTmp):
    def test_par_valido_e_recusas(self):
        self.assertEqual(NX.binary_problems(self.orig, self.new), [])
        casos = {}
        d = bytearray(self.new); d[5] ^= 1                                              # byte fora da janela (hash tambem muda)
        casos["fora_da_janela"] = (self.orig, bytes(d))
        d = bytearray(self.orig); d[self.off + 30] ^= 1                                 # patch aplicado deslocado (outro offset)
        casos["outro_offset"] = (self.orig, self.orig[:self.off + 1] + self.p30 + self.orig[self.off + 31:])
        casos["tamanho"] = (self.orig, self.new + b"\0")
        casos["base_errada"] = (bytes(d), self.new)
        casos["candidato_igual_ao_original"] = (self.orig, self.orig)
        casos["antes_diferente"] = (self.orig[:self.off] + b"\1" + self.orig[self.off + 1:], self.new)
        for nome, (o, n) in casos.items():
            self.assertTrue(NX.binary_problems(o, n), nome)

    def test_cli_check_binaries(self):
        o, n = self.r / "o.bin", self.r / "n.bin"
        o.write_bytes(self.orig)
        n.write_bytes(self.new)
        self.assertEqual(NX.main(["check-binaries", str(o), str(n)]), 0)
        n.write_bytes(self.new + b"x")
        self.assertEqual(NX.main(["check-binaries", str(o), str(n)]), 4)


class TestOpEGuarda(NXTmp):
    def test_receita_nativeexp_gerada_e_guarda_so_com_selecao_explicita(self):
        d = self.gen_nx()
        op = d["operations"][-1]
        self.assertEqual([o["op"] for o in d["operations"]], ["add_app", "add_file", "set_prop", "set_prop", "replace_system_binary"])
        self.assertEqual((op["variant"], op["new_file"], op["evidence_class"], op["hardware_field_proven"], op["experimental"]),
                         ("nativeexp", CAND_REL, "ARM_EMULATED", False, True))
        self.assertNotIn("BT_PATCH_PROVEN", json.dumps(d))
        self.assertNotIn("lab_only", json.dumps(d))
        self.assertFalse(G._is_lab(d))
        self.assertEqual({o["key"]: o["value"] for o in d["operations"][2:4]}["ro.308os.rom"], "7.1-0.9-nativeexp")
        self.assertEqual(G.guard(d, "build_nativeexp", root=str(self.r), approval=APPROVAL_REL), [])
        self.assertEqual(G.guard(d, "stage_nativeexp", root=str(self.r), approval=APPROVAL_REL), [])
        # sem selecao explicita: build/stage recusam; sem manifesto no contexto nativeexp tambem
        self.assertTrue(G.guard(d, "build", root=str(self.r)))
        self.assertTrue(G.guard(d, "stage", root=str(self.r)))
        self.assertTrue(G.guard(d, "build_nativeexp", root=str(self.r)))
        self.assertTrue(G.guard(copy.deepcopy(self.gen()), "build_nativeexp", root=str(self.r), approval=APPROVAL_REL))   # compat nao usa o contexto
        self.assertNotIn(str(self.r), json.dumps(d))

    def test_gerador_exige_manifesto_e_so_para_nativeexp(self):
        with self.assertRaises(SystemExit):
            mr.recipe(AA_ARGS, "308os-7.1-0.9-nativeexp", "nativeexp", None, None)
        for v in ("compat", "native", "lab"):
            with self.assertRaises(SystemExit, msg=v):
                mr.recipe(AA_ARGS, f"308os-7.1-0.9-{v}", v, None, APPROVAL_REL)
        with self.assertRaises(SystemExit):
            mr.recipe(AA_ARGS, "308os-7.1-0.9-nativeexp", "nativeexp", str(self.r / "ev/man.json"), APPROVAL_REL)   # evidence-manifest e do native

    def test_json_trocado_outro_sha_offset_base_e_proven_falsificado_no_gerador(self):
        for nome, kw in (("proven", dict(BT_PATCH_PROVEN=1)), ("sha", dict(new_sha256="ab" * 32)), ("offset", dict(patch_window_offset_hex="0x1..0x1e")),
                         ("base", dict(original_sha256="cd" * 32)), ("candidato_lab", dict(candidate_file="firmware/lab/rom09/gocsdk_xr829.dualpass"))):
            self.write_approval(self.approval(**kw))
            with self.assertRaises(SystemExit, msg=nome):
                self.gen_nx()
        self.write_approval(self.approval())
        d = self.gen_nx()                                                              # restaurado: volta a passar
        self.assertTrue(d)

    def test_base_errada_e_candidato_adulterado_no_gerador(self):
        (self.r / G.ORIG_TREE / ip.RSB_ALLOWLIST[0]).write_bytes(self.orig + b"!")      # original da arvore nao e a base
        with self.assertRaises(SystemExit):
            self.gen_nx()
        (self.r / G.ORIG_TREE / ip.RSB_ALLOWLIST[0]).write_bytes(self.orig)
        d = bytearray(self.new); d[3] ^= 1
        (self.r / CAND_REL).write_bytes(bytes(d))                                       # candidato com byte fora da janela
        with self.assertRaises(SystemExit):
            self.gen_nx()
        (self.r / CAND_REL).unlink()
        with self.assertRaises(SystemExit):
            self.gen_nx()

    def test_json_trocado_depois_de_gerada_a_receita(self):
        d = self.gen_nx()
        # manifesto trocado por outro valido (outro approval_id): sha declarado na op diverge
        self.write_approval(self.approval(approval_id="OUTRO-ID-01"))
        self.assertTrue(G.guard(d, "build_nativeexp", root=str(self.r), approval=APPROVAL_REL))
        self.write_approval(self.approval())
        self.assertEqual(G.guard(d, "build_nativeexp", root=str(self.r), approval=APPROVAL_REL), [])
        # --nativeexp-approved apontando OUTRO arquivo (mesmo conteudo) nao vale: tem de ser o declarado na op
        self.write_approval(self.approval(), "rom/copia.json")
        self.assertTrue(G.guard(d, "build_nativeexp", root=str(self.r), approval="rom/copia.json"))

    def test_mutacoes_da_op_e_da_receita_sao_recusadas(self):
        base = self.gen_nx()
        muts = {
            "lab_renomeado_por_caminho": lambda r: r["operations"][-1].update(new_file="firmware/lab/rom09/gocsdk_xr829.dualpass"),
            "lab_renomeado_por_pasta": lambda r: r["operations"][-1].update(new_file="firmware/modified/rom09-lab/gocsdk_xr829"),
            "caminho_absoluto": lambda r: r["operations"][-1].update(new_file=str(self.r / CAND_REL)),
            "outro_sha": lambda r: r["operations"][-1].update(new_sha256="ab" * 32),
            "outra_base": lambda r: r["operations"][-1].update(src_sha256="ab" * 32),
            "outro_alvo": lambda r: r["operations"][-1].update(path="system/bin/su"),
            "sem_variant": lambda r: r["operations"][-1].pop("variant"),
            "sem_experimental": lambda r: r["operations"][-1].update(experimental=False),
            "hw_proven_true": lambda r: r["operations"][-1].update(hardware_field_proven=True),
            "classe": lambda r: r["operations"][-1].update(evidence_class="FIELD_PROVEN"),
            "op_lab_only": lambda r: r["operations"][-1].update(lab_only=True),
            "op_install_false": lambda r: r["operations"][-1].update(install=False),
            "receita_lab_only": lambda r: r.update(lab_only=True),
            "nome_nao_nativeexp": lambda r: r.update(name="308os-7.1-0.9-compat"),
            "build_dir_nao_nativeexp": lambda r: r["image"].update(build_dir="firmware/builds/308os-7.1-0.9-x", output="x.img"),
            "duas_ops": lambda r: r["operations"].append(copy.deepcopy(r["operations"][-1])),
            "sem_op": lambda r: r["operations"].pop(),
            "approval_sha_errado": lambda r: r["operations"][-1].update(approval_manifest_sha256="00" * 32),
            "approval_id_errado": lambda r: r["operations"][-1].update(approval_id="OUTRO-ID-02"),
            "remove_app": lambda r: r["operations"].append({"op": "remove_app", "package": "com.nwd.audioset"}),
            "base_da_imagem": lambda r: r["image"].update(orig_sha256="00" * 32),
        }
        for nome, mut in muts.items():
            r = copy.deepcopy(base)
            mut(r)
            self.assertTrue(G.guard(r, "build_nativeexp", root=str(self.r), approval=APPROVAL_REL), nome)
        # op nativeexp dentro de receita compat/native: nunca
        for label in ("7.1-0.9-compat", "7.1-0.9-native"):
            r = copy.deepcopy(base)
            r["operations"][3]["value"] = label
            r["name"] = "308os-" + label
            r["image"]["build_dir"] = "firmware/builds/308os-" + label
            for ctx in ("build", "stage", "build_nativeexp"):
                self.assertTrue(G.guard(r, ctx, root=str(self.r), approval=APPROVAL_REL), (label, ctx))
        # a decisao depende do ROTULO, nao do nome: nome 'nativeexp' com rotulo native e sha de lab continua recusado
        r = copy.deepcopy(base)
        r["operations"][3]["value"] = "7.1-0.9-native"
        r["operations"][-1].pop("variant")
        r["operations"][-1]["new_sha256"] = G.LAB_GOCSDK_SHA
        self.assertTrue(G.guard(r, "build"))

    def test_native_com_sha_de_lab_segue_recusado(self):
        """A excecao e SO do nativeexp: o sha do lab (== candidato) com rotulo native, por qualquer caminho, continua vetado."""
        self.assertTrue(G.lab_artifact_problems({"new_sha256": G.LAB_GOCSDK_SHA}))
        self.assertTrue(G.lab_artifact_problems({"new_file": "firmware/lab/rom09/gocsdk_xr829.dualpass"}))
        self.assertEqual(ip.LAB_NEW_SHA256, G.LAB_GOCSDK_SHA)
        # receita de rotulo native com o caminho/sha do candidato nativeexp (== sha de lab nos valores reais): recusada
        with mock.patch.object(G, "LAB_GOCSDK_SHA", NX.NEW_SHA):
            r = copy.deepcopy(self.gen_nx())
            r["operations"][3]["value"] = "7.1-0.9-native"
            r["name"] = "308os-7.1-0.9-native"
            r["image"]["build_dir"] = "firmware/builds/308os-7.1-0.9-native"
            r["operations"][-1].pop("variant")
            for ctx in ("build", "build_nativeexp"):
                self.assertTrue(G.guard(r, ctx, root=str(self.r), approval=APPROVAL_REL), ctx)


class TestPlano(NXTmp):
    def plan(self, rec_path, manifest=None, enable=False, work="w"):
        return ip.plan(rec_path, str(self.r), str(self.r / work), (), enable, manifest)

    def test_sem_manifesto_nem_com_variavel_de_ambiente(self):
        f = self.abs_plan_recipe(self.gen_nx())
        for enable in (False, True):
            with self.assertRaises(SystemExit) as c:
                self.plan(f, None, enable)
            self.assertIn("--nativeexp-approved", str(c.exception))
        # CLI real (__main__) com INJECT_ENABLE_REPLACE_BINARY=1 e sem --nativeexp-approved
        with mock.patch.dict(os.environ, {"INJECT_ENABLE_REPLACE_BINARY": "1"}), \
                mock.patch.object(sys, "argv", ["inject_plan.py", f, str(self.r), str(self.r / "wcli")]):
            with self.assertRaises(SystemExit) as c:
                runpy.run_path(str(ROOT / "rom/inject_plan.py"), run_name="__main__")
        self.assertIn("--nativeexp-approved", str(c.exception))
        self.assertFalse((self.r / "wcli/replace_binary.tsv").exists() and (self.r / "wcli/replace_binary.tsv").read_text())

    def test_com_manifesto_valida_e_emite_tsv_nativeexp(self):
        f = self.abs_plan_recipe(self.gen_nx())
        r = self.plan(f, APPROVAL_REL)
        rb = r["replace_binary"]
        self.assertEqual((rb["variant"], rb["src_sha256"], rb["new_sha256"], rb["evidence_class"], rb["hardware_field_proven"]),
                         ("nativeexp", NX.BASE_SHA, NX.NEW_SHA, "ARM_EMULATED", False))
        self.assertEqual((rb["size_diff"], rb["bytes_differing"]), (0, NX.bytes_differing_actual(self.orig, self.new)))
        self.assertFalse(rb["applied_by_inject_sh"])
        cols = (self.r / "w/replace_binary.tsv").read_text().strip().split("\t")
        self.assertEqual((cols[0], cols[2], cols[3], cols[4], cols[5], cols[6], cols[7]), ("bin/gocsdk_xr829", "0755", "0", "2000", "nativeexp", NX.NEW_SHA, NX.BASE_SHA))
        self.assertEqual((self.r / "w/files.tsv").read_text().count("gocsdk"), 0)     # nao vaza para add_file
        with mock.patch.object(sys, "argv", ["inject_plan.py", f, str(self.r), str(self.r / "wcli"), "--nativeexp-approved", APPROVAL_REL]), \
                mock.patch.dict(os.environ, {}, clear=False):
            runpy.run_path(str(ROOT / "rom/inject_plan.py"), run_name="__main__")
        self.assertTrue((self.r / "wcli/replace_binary.tsv").read_text().strip())

    def test_plano_recusa_manifesto_trocado_outro_arquivo_e_op_native(self):
        d = self.gen_nx()
        f = self.abs_plan_recipe(d)
        self.write_approval(self.approval(BT_PATCH_PROVEN=1))                           # falsificado depois de gerada a receita
        with self.assertRaises(SystemExit):
            self.plan(f, APPROVAL_REL)
        self.write_approval(self.approval())
        self.write_approval(self.approval(), "rom/copia.json")
        with self.assertRaises(SystemExit):
            self.plan(f, "rom/copia.json")                                              # outro arquivo != o declarado na op
        d2 = copy.deepcopy(d)
        d2["operations"][-1].pop("variant")                                             # op sem variant nao e nativeexp: caminho native recusa sem BT_PATCH_PROVEN
        f2 = self.abs_plan_recipe(d2)
        for enable in (False, True):
            with self.assertRaises(SystemExit):
                self.plan(f2, APPROVAL_REL, enable)
        d3 = copy.deepcopy(d)
        del d3["operations"][-1]
        with self.assertRaises(SystemExit):                                              # flag sem op
            self.plan(self.abs_plan_recipe(d3), APPROVAL_REL)

    def test_base_errada_no_plano(self):
        f = self.abs_plan_recipe(self.gen_nx())
        (self.r / G.ORIG_TREE / ip.RSB_ALLOWLIST[0]).write_bytes(self.orig + b"!")
        with self.assertRaises(SystemExit):
            self.plan(f, APPROVAL_REL)


class TestProvenanceEStage(NXTmp):
    BD = "firmware/builds/308os-7.1-0.9-nativeexp"

    def setUp(self):
        super().setUp()
        for p in (mock.patch.object(stage_09, "ROOT", str(self.r)), mock.patch.object(stage_09, "SIZE", 1), mock.patch.object(G, "ROOT_DIR", str(self.r))):
            p.start()
            self.addCleanup(p.stop)
        self.recipe = self.gen_nx()

    def build_dir(self, recipe=None, prov=True, gocsdk=None, sub=None):
        d = self.r / (sub or self.BD)
        (d / "checks").mkdir(parents=True)
        (d / "checks/SUMMARY.txt").write_text("allowlist=OK content=OK\nAPROVAVEL=SIM\n", encoding="utf-8")
        rec = recipe or self.recipe
        img = rec["image"]["output"]
        (d / img).write_bytes(b"x")
        (d / (img + ".sha256")).write_text(sha(b"x"))
        (d / "recipe.json").write_text(json.dumps(rec), encoding="utf-8")
        if prov:
            pv = G.make_provenance(str(d / "recipe.json"), str(d / img), reader=lambda i: gocsdk or NX.NEW_SHA, root=str(self.r))
            (d / "provenance.json").write_text(json.dumps(pv), encoding="utf-8")
        return str(d)

    def approve(self, d, nx=APPROVAL_REL, gocsdk=None):
        with mock.patch.object(stage_09, "read_gocsdk_sha", lambda i: gocsdk or NX.NEW_SHA):
            return stage_09.approved_image(d, nx)

    def refuses(self, d, frag=None, **kw):
        with self.assertRaises(SystemExit) as c:
            self.approve(d, **kw)
        if frag:
            self.assertIn(frag, str(c.exception))

    def test_provenance_tem_sha_original_e_novo_e_so_aceita_o_candidato(self):
        d = self.build_dir()
        pv = json.loads(Path(d, "provenance.json").read_text(encoding="utf-8"))
        self.assertEqual((pv["variant"], pv["gocsdk_original_sha256"], pv["gocsdk_new_sha256"], pv["gocsdk_sha256"]),
                         ("7.1-0.9-nativeexp", NX.BASE_SHA, NX.NEW_SHA, NX.NEW_SHA))
        self.assertEqual((pv["evidence_class"], pv["hardware_field_proven"], pv["rollback_image_sha256"]), ("ARM_EMULATED", False, NX.IMAGE_ORIG_SHA))
        self.assertEqual(self.approve(d)[1], sha(b"x"))
        with self.assertRaises(SystemExit):                                              # build_09 nem grava provenance com o original dentro da imagem
            G.make_provenance(str(Path(d, "recipe.json")), str(Path(d, self.recipe["image"]["output"])), reader=lambda i: NX.BASE_SHA, root=str(self.r))

    def test_stage_recusa_gocsdk_errado_dentro_da_imagem_e_provenance_adulterada(self):
        d = self.build_dir()
        self.refuses(d, "difere do candidato aprovado", gocsdk=NX.BASE_SHA)
        self.refuses(d, "difere do candidato aprovado", gocsdk="ab" * 32)
        for campo, valor in (("gocsdk_new_sha256", "ab" * 32), ("gocsdk_original_sha256", "ab" * 32), ("variant", "7.1-0.9-compat"),
                             ("evidence_class", "FIELD_PROVEN"), ("hardware_field_proven", True), ("approval_id", "OUTRO"),
                             ("approval_manifest_sha256", "00" * 32), ("gocsdk_sha256", "ab" * 32), ("recipe_sha256", "00" * 32),
                             ("rollback_image_sha256", "ab" * 32), ("schema", 2)):
            p = Path(d, "provenance.json")
            pv = json.loads(p.read_text(encoding="utf-8"))
            ok = dict(pv)
            pv[campo] = valor
            p.write_text(json.dumps(pv), encoding="utf-8")
            self.refuses(d, None)
            p.write_text(json.dumps(ok), encoding="utf-8")
        self.assertTrue(self.approve(d))

    def test_stage_sem_flag_ou_flag_em_receita_compat_ou_sem_provenance(self):
        d = self.build_dir()
        with self.assertRaises(SystemExit):
            stage_09.approved_image(d)                                                  # receita nativeexp sem --nativeexp-approved
        with self.assertRaises(SystemExit):
            stage_09.approved_recipe(d)
        import shutil
        shutil.rmtree(d)
        self.refuses(self.build_dir(prov=False), "provenance.json ausente")
        shutil.rmtree(Path(d))
        compat = {"name": "308os-7.1-0.9-compat", "image": {"orig_sha256": G.ORIG_SHA, "orig_manifest": G.ORIG_MANIFEST, "build_dir": "firmware/builds/308os-7.1-0.9-compat",
                                                            "output": "s.img"}, "operations": copy.deepcopy(self.gen()["operations"])}
        dc = self.build_dir(compat, prov=True, gocsdk=G.BASE_GOCSDK_SHA, sub="firmware/builds/308os-7.1-0.9-compat")
        with mock.patch.object(stage_09, "read_gocsdk_sha", lambda i: G.BASE_GOCSDK_SHA):
            self.assertTrue(stage_09.approved_image(dc))                                 # compat segue igual
            with self.assertRaises(SystemExit):
                stage_09.approved_image(dc, APPROVAL_REL)                                # flag nativeexp em receita compat

    def test_build_nativeexp_monta_pasta_e_pacotes_distintos(self):
        d = self.build_dir()
        orig = self.r / "orig.img"
        orig.write_bytes(b"o")

        def fake_ota():                                           # build_ota.main simulado: grava o zip so com o 308os/config (assinatura nao e o alvo aqui)
            a = sys.argv
            get = lambda k: a[a.index(k) + 1]  # noqa: E731
            with zipfile.ZipFile(os.path.join(get("--out-dir"), get("--name")), "w") as z:
                z.writestr("308os/config", f"MODE={get('--mode')}\nIMG={get('--img-usb')}\nSHA256={get('--sha256')}\nSIZE=1\nSECTORS=0\nMB=0")

        args = mock.Mock(build_dir=self.BD, out="saida", doc=None, nativeexp_approved=APPROVAL_REL)
        with mock.patch.object(stage_09, "need_openssl"), mock.patch.object(stage_09, "ORIG", "orig.img"), \
                mock.patch.object(stage_09, "ORIG_SHA", sha(b"o")), mock.patch.object(stage_09.build_ota, "main", fake_ota), \
                mock.patch.object(stage_09, "check_package", lambda *a, **k: []), mock.patch.object(stage_09, "read_gocsdk_sha", lambda i: NX.NEW_SHA):
            stage_09.build(args)
            out = self.r / "saida/308OS_STAGING/ROM_09_NATIVEEXP"
            self.assertEqual(sorted(p.name for p in out.glob("*.zip")),
                             ["1_TESTE_nao_grava_0.9_nativeexp.zip", "2_INSTALAR_rom_0.9_nativeexp.zip", "3_RESTAURAR_original.zip"])
            self.assertFalse((self.r / "saida/308OS_STAGING/ROM_09").exists())
            man = json.loads((out / "MANIFEST_RELEASE.json").read_text(encoding="utf-8"))
            self.assertEqual((man["variante"], man["evidence_class"], man["hardware_field_proven"], man["gocsdk_original_sha256"], man["gocsdk_novo_sha256"]),
                             ("nativeexp", "ARM_EMULATED", False, NX.BASE_SHA, NX.NEW_SHA))
            self.assertEqual(man["rom"], "7.1-0.9-nativeexp")
            for z in out.glob("*.zip"):
                with zipfile.ZipFile(z) as zz:
                    cfg = zz.read("308os/config").decode()
                self.assertIn(stage_09.USB_NATIVEEXP, cfg)
                self.assertNotIn("/ROM_09/", cfg)
            self.assertTrue((out / "SHA256SUMS.txt").is_file())
            self.assertTrue((out / "ORIGINAL/system_original.img").is_file())
            # sem a opcao, a mesma pasta de build e recusada (compat nunca monta nativeexp)
            with self.assertRaises(SystemExit):
                stage_09.build(mock.Mock(build_dir=self.BD, out="saida2", doc=None, nativeexp_approved=None))

    def test_copy_nativeexp_so_para_a_pasta_ROM_09_NATIVEEXP(self):
        src = self.r / "src"
        src.mkdir()
        (src / "a.bin").write_bytes(b"abc")
        (src / "MANIFEST_RELEASE.json").write_text(json.dumps({"variante": "nativeexp"}), encoding="utf-8")
        stage_09.write_sums(str(src))
        ok = self.r / "usb" / "308OS_STAGING" / "ROM_09_NATIVEEXP"
        self.assertEqual(stage_09.main(["copy", "--dir", str(src), "--dest", str(ok)]), 0)
        self.assertEqual((ok / "a.bin").read_bytes(), b"abc")
        for ruim in (self.r / "usb2" / "308OS_STAGING" / "ROM_09", self.r / "usb3" / "ROM_09_NATIVEEXP", self.r / "usb4" / "308OS_STAGING" / "OUTRA"):
            with self.assertRaises(SystemExit, msg=str(ruim)):
                stage_09.main(["copy", "--dir", str(src), "--dest", str(ruim)])
            self.assertFalse(ruim.exists())
        # compat (sem manifesto nativeexp): destino livre como antes
        (src / "MANIFEST_RELEASE.json").write_text(json.dumps({"rom": "7.1-0.9-compat"}), encoding="utf-8")
        stage_09.write_sums(str(src))
        self.assertEqual(stage_09.main(["copy", "--dir", str(src), "--dest", str(self.r / "usb5" / "308OS_STAGING" / "ROM_09")]), 0)

    def test_pacote_3_precisa_restaurar_o_original(self):
        def zipcfg(cfg):
            p = self.r / "z.zip"
            with zipfile.ZipFile(p, "w") as z:
                z.writestr("308os/config", "\n".join(f"{k}={v}" for k, v in cfg.items()))
            return str(p)
        ok = {"MODE": "write", "IMG": f"{stage_09.USB_NATIVEEXP}/ORIGINAL/system_original.img", "SHA256": stage_09.ORIG_SHA}
        stage_09.check_restore_package(zipcfg(ok), stage_09.ORIG_SHA)
        for mut in (dict(SHA256=NX.NEW_SHA), dict(MODE="verify"), dict(IMG=f"{stage_09.USB_NATIVEEXP}/CANDIDATE/system_x.img")):
            with self.assertRaises(SystemExit):
                stage_09.check_restore_package(zipcfg(dict(ok, **mut)), stage_09.ORIG_SHA)

    def test_pasta_e_usb_distintos_da_compat(self):
        self.assertEqual(stage_09.USB, "/usbhost/308OS_STAGING/ROM_09")
        self.assertEqual(stage_09.USB_NATIVEEXP, "/usbhost/308OS_STAGING/ROM_09_NATIVEEXP")
        src = (ROOT / "rom/ota/stage_09.py").read_text(encoding="utf-8")
        for t in ('"ROM_09_NATIVEEXP"', "--nativeexp-approved", "1_TESTE_nao_grava_0.9_nativeexp.zip", "2_INSTALAR_rom_0.9_nativeexp.zip",
                  "3_RESTAURAR_original.zip"):
            self.assertIn(t, src)


class TestAprovacaoVersionada(unittest.TestCase):
    """Valores REAIS: constantes do codigo x manifesto versionado em rom/ x (se presentes) bytes reais do firmware."""

    def test_constantes_reais(self):
        self.assertEqual(NX.BASE_SHA, G.BASE_GOCSDK_SHA)
        self.assertEqual(NX.NEW_SHA, G.LAB_GOCSDK_SHA)                                  # mesmos 30 bytes; o que distingue e caminho+manifesto+rotulo
        self.assertEqual((NX.WINDOW_OFF, NX.WINDOW_LEN, len(NX.ORIG30), len(NX.PATCH30)), (0x104F6, 30, 30, 30))
        self.assertEqual(NX.bytes_differing(), 29)
        self.assertEqual(NX.IMAGE_ORIG_SHA, G.ORIG_SHA)
        self.assertEqual(NX.LABEL, G.LABELS["nativeexp"])
        self.assertEqual(NX.CANDIDATE_REL, "firmware/modified/rom09-nativeexp/gocsdk_xr829")

    def test_manifesto_versionado_valido_e_nunca_prova(self):
        man, msha, bad = NX.read_approval(NX.APPROVAL_REL, str(ROOT))
        self.assertEqual(bad, [])
        self.assertEqual((man["EXPERIMENTAL_APPROVED"], man["evidence_class"], man["hardware_field_proven"], man["install_experimental"]),
                         (1, "ARM_EMULATED", False, True))
        self.assertNotIn("BT_PATCH_PROVEN", man)
        raw = (ROOT / NX.APPROVAL_REL).read_text(encoding="utf-8")
        self.assertNotIn('"BT_PATCH_PROVEN": 1', raw)
        self.assertNotIn("\r", raw)

    def test_bytes_reais_do_firmware_quando_presentes(self):
        o = ROOT / "firmware/extracted/S212101/system/bin/gocsdk_xr829"
        n = ROOT / NX.CANDIDATE_REL
        if not (o.is_file() and n.is_file()):
            self.skipTest("firmware/candidato fora do Git ausentes")
        self.assertEqual(NX.binary_problems(o.read_bytes(), n.read_bytes()), [])
        self.assertTrue(NX.binary_problems(o.read_bytes(), o.read_bytes()))             # original nao e o candidato

    def test_versionados_nao_afirmam_prova_nem_habilitam_por_ambiente(self):
        for rel in ("rom/rom09_nativeexp_approval.json", "rom/build_09.sh", "rom/inject.sh", "rom/recipe_guard_09.py", "rom/nativeexp_approval.py"):
            self.assertNotIn('"BT_PATCH_PROVEN": 1', (ROOT / rel).read_text(encoding="utf-8"), rel)
        b = (ROOT / "rom/build_09.sh").read_text(encoding="utf-8")
        self.assertIn("unset INJECT_OUT_ROOT INJECT_APK_MEASURE DRY_RUN INJECT_ENABLE_REPLACE_BINARY", b)
        self.assertIn("--nativeexp-approved", b)
        sh = (ROOT / "rom/inject.sh").read_text(encoding="utf-8")
        self.assertIn('[ ! -s "$WORK/replace_binary.tsv" ] || [ -n "$NX_MANIFEST" ]', sh)
        self.assertNotIn("INJECT_ENABLE_REPLACE_BINARY", sh)                             # nenhuma variavel de ambiente liga a escrita
        self.assertNotIn("INJECT_NATIVEEXP", sh + b)

    def test_overlay_nativeexp_so_muda_o_rotulo(self):
        a = json.loads((ROOT / "rom/overlay09/compat/308os_rom_features.json").read_text(encoding="utf-8"))
        b = json.loads((ROOT / "rom/overlay09/nativeexp/308os_rom_features.json").read_text(encoding="utf-8"))
        self.assertEqual(b.pop("rom"), "7.1-0.9-nativeexp")
        a.pop("rom")
        # única diferença de flags: piloto real das consultas de trip (C-01); nenhuma TX/escrita liberada
        self.assertEqual(b["features"].pop("raise_trip_query_real"), "on")
        self.assertEqual(b["features"].pop("raise_trip_query"), "pilot")
        a["features"].pop("raise_trip_query")
        self.assertEqual(a, b)
        self.assertEqual(json.loads((ROOT / "rom/overlay09/nativeexp/308os_rom_features.json").read_text(encoding="utf-8"))["features"]["raise_tx"], "off")


if __name__ == "__main__":
    unittest.main()
