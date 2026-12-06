"""Perfis de otimização da ROM 0.4 (toolkit/romprofiles.py): regra dura, determinismo, lista do fabricante, hashes.
Amostras sintéticas (grafo montado à mão); o teste de dados reais só roda se os insumos locais existirem."""
import copy
import hashlib
import json
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))

from toolkit import nwddeps, romprofiles as rp, rombuilder  # noqa: E402

CAN, UPD, MCU = "com.nwd.can.setting", "com.nwd.update", "com.nwd.kernel"


def mkgraph(edges):
    g = nwddeps.Graph()
    for s, d, t, ev in edges:
        for p in (s, d):
            g.node(f"pkg:{p}", "package")
        g.edge(f"pkg:{s}", f"pkg:{d}", t, "confirmado", ev)
    return g


def row(p, cat=nwddeps.CATS[3], risco="médio"):
    return {"package": p, "categoria": cat, "risco": risco, "grau": "provável", "funcao": None}


def rom(*pkgs, uid=None):
    return {p: {"path": f"system/app/{p}/{p}.apk", "sha256": "ab" * 32, "versionCode": 1, "sharedUserId": (uid or {}).get(p)} for p in pkgs}


def ctx_for(edges, pkgs, vendor=(), uid=None, declared=(), extra_rows=(), strict=False, g=None):
    g = g or mkgraph(edges)
    rows = [row(p) for p in pkgs] + list(extra_rows)
    ctx = rp.build_context(g, rows, [{"package": p, "line": i + 2} for i, p in enumerate(vendor)], rom(*pkgs, uid=uid), strict_weak=strict)
    for p in declared:
        ctx["user_declared"][p] = "teste"
        ctx["rows"].setdefault(p, row(p))
        ctx["rows"][p]["risco"] = "baixo"
    return ctx


class TestHardRule(unittest.TestCase):
    def test_direto_duro_nunca_conservador(self):
        ctx = ctx_for([(CAN, "x.cand", "binds", "A.java:1")], ["x.cand"], vendor=["x.cand"], declared=["x.cand"])
        it = rp.classify_item("x.cand", ctx)
        self.assertEqual(it["perfil"], "excluido")          # item da lista do fabricante dependente de essencial
        self.assertIn(CAN, it["dependentes"]["essenciais_duros"])

    def test_indireto_duro_nunca_conservador(self):
        ctx = ctx_for([(CAN, "x.mid", "starts", "A.java:1"), ("x.mid", "x.cand", "uses-iface", "B.java:2")], ["x.mid", "x.cand"],
                      vendor=["x.cand"], declared=["x.cand"])
        it = rp.classify_item("x.cand", ctx)
        self.assertNotEqual(it["perfil"], "conservador")
        self.assertEqual([d["pacote"] for d in it["dependentes"]["diretos"]], ["x.mid"])
        self.assertEqual([d["pacote"] for d in it["dependentes"]["indiretos"]], [CAN])

    def test_suave_de_essencial_vai_para_experimental(self):
        ctx = ctx_for([(CAN, "x.cand", "references-package", "com/x/CanConstant.java:41")], ["x.cand"], vendor=["x.cand"], declared=["x.cand"])
        it = rp.classify_item("x.cand", ctx)
        self.assertEqual(it["perfil"], "experimental")
        self.assertTrue(it["pre_condicoes"])

    def test_catalogo_do_fabricante_nao_e_dependencia_mas_estrito_rebaixa(self):
        e = [(MCU, "x.cand", "references-package", "jadx/p/FactorySettingManager.java:9"),
             (MCU, "x.cand", "vendor-uninstall-list", "jadx/p/FactorySettingManager.java:9")]
        ctx = ctx_for(e, ["x.cand"], vendor=["x.cand"], declared=["x.cand"])
        self.assertEqual(rp.classify_item("x.cand", ctx)["perfil"], "conservador")
        self.assertEqual(rp.check_hard_rule(rp.build_profiles(ctx), ctx), [])
        ctx2 = ctx_for(e, ["x.cand"], vendor=["x.cand"], declared=["x.cand"], strict=True)
        self.assertEqual(rp.classify_item("x.cand", ctx2)["perfil"], "experimental")

    def test_check_hard_rule_pega_violacao_injetada(self):
        ctx = ctx_for([(CAN, "x.cand", "broadcast-to", "A.java:3")], ["x.cand"], declared=["x.cand"])
        prof = rp.build_profiles(ctx)
        self.assertNotIn("x.cand", prof["perfis"]["conservador"]["remove"])
        bad = copy.deepcopy(prof)
        bad["perfis"]["conservador"]["remove"].append("x.cand")
        self.assertTrue(rp.check_hard_rule(bad, ctx))
        bad["perfis"]["conservador"]["remove"] = [UPD]
        self.assertTrue(rp.check_hard_rule(bad, ctx))      # o próprio essencial também viola

    def test_shared_uid_de_plataforma_exclui(self):
        ctx = ctx_for([], ["x.tv"], vendor=["x.tv"], declared=["x.tv"], uid={"x.tv": "android.uid.systemui"})
        it = rp.classify_item("x.tv", ctx)
        self.assertEqual(it["perfil"], "excluido")
        self.assertIn("sharedUserId", it["motivo"])


class TestWebViewEAssinante(unittest.TestCase):
    def test_provedor_de_webview_e_essencial(self):
        g = mkgraph([])
        ctx = rp.build_context(g, [row("x.wv", risco="baixo")], [{"package": "x.wv", "line": 2}], rom("x.wv"),
                               essential_extra={"x.wv": "provedor de WebView do sistema"})
        ctx["user_declared"]["x.wv"] = "teste"
        it = rp.classify_item("x.wv", ctx)
        self.assertEqual(it["perfil"], "excluido")
        self.assertIn("WebView", it["motivo"])

    def test_sem_framework_res_nao_inventa(self):
        with tempfile.TemporaryDirectory() as d:
            self.assertEqual(rp.read_webview_providers(d), [])

    @unittest.skipUnless((ROOT / rp.D_ROM / "system/framework/framework-res.apk").is_file(), "firmware extraído ausente")
    def test_webview_real_chrome_nao_e_provedor(self):
        names = [w["package"] for w in rp.read_webview_providers(ROOT)]
        self.assertIn("com.android.webview", names)
        self.assertNotIn("com.android.chrome", names)
        self.assertIn("com.android.webview", rp.essential_set([]))

    def test_assinante_medido_so_para_apk_listado(self):
        self.assertEqual(rp.MEASURED_SIGNERS["23aa1e2542c16304ff74d0e20ce84165ee1d33716bd8bb7f46215854cd755cae"][:8], "7b38b249")


class TestListaDoFabricante(unittest.TestCase):
    def test_lista_nao_autoriza(self):
        ctx = ctx_for([], ["com.nwd.update", "com.nwd.dvr.front", "com.google.android.gms", "x.livre"],
                      vendor=["com.nwd.update", "com.nwd.dvr.front", "com.google.android.gms", "x.livre", "x.ausente"])
        for p in ("com.nwd.update", "com.nwd.dvr.front", "com.google.android.gms"):
            self.assertEqual(rp.classify_item(p, ctx)["perfil"], "excluido", p)
        self.assertEqual(rp.classify_item("x.ausente", ctx)["perfil"], "excluido")       # fora da ROM
        livre = rp.classify_item("x.livre", ctx)
        self.assertEqual(livre["perfil"], "experimental")                                 # só a lista: sem declaração do usuário
        self.assertTrue(livre["na_lista_fabricante"])
        self.assertIn("FEATURE_SWITCH", livre["motivo"])

    def test_perfis_cumulativos_e_minimo_sem_remocao(self):
        ctx = ctx_for([], ["x.a", "x.b"], vendor=["x.a", "x.b"], declared=["x.a"])
        prof = rp.build_profiles(ctx)["perfis"]
        self.assertEqual(prof["minimo"]["remove"], [])
        self.assertEqual(prof["conservador"]["remove"], ["x.a"])
        self.assertEqual(prof["experimental"]["remove"], ["x.a", "x.b"])
        self.assertTrue(set(prof["conservador"]["remove"]) <= set(prof["experimental"]["remove"]))

    def test_parse_carkit_gbk_comentarios_e_duplicatas(self):
        with tempfile.TemporaryDirectory() as d:
            f = Path(d) / "Carkit_Uninstall.ini"
            f.write_bytes("#默认不安装应用的包名\r\ncom.a.b\r\n\r\ncom.c.d\r\ncom.a.b\r\n".encode("gbk"))
            r = rp.parse_carkit_list(f)
        self.assertEqual([(x["package"], x["line"]) for x in r], [("com.a.b", 2), ("com.c.d", 4), ("com.a.b", 5)])
        self.assertEqual(rp.parse_carkit_list(Path("nao_existe.ini")), [])


class TestDeterminismoEHashes(unittest.TestCase):
    def test_determinismo_ordem_de_entrada(self):
        e = [(CAN, "x.a", "broadcast-to", "A.java:1"), ("x.b", "x.c", "binds", "B.java:2")]
        a = rp.build_profiles(ctx_for(e, ["x.a", "x.b", "x.c"], vendor=["x.c", "x.a", "x.b"], declared=["x.a"]))
        b = rp.build_profiles(ctx_for(list(reversed(e)), ["x.c", "x.b", "x.a"], vendor=["x.b", "x.a", "x.c"], declared=["x.a"]))
        for r in (a, b):
            for it in r["itens"]:
                it["evidencia"].sort(key=lambda x: (x["fonte"], x["linha"]))   # a linha do .ini depende da posição na lista (esperado)
                it["evidencia"] = [{k: v for k, v in x.items() if k != "linha"} for x in it["evidencia"]]
        self.assertEqual(json.dumps(a, sort_keys=True), json.dumps(b, sort_keys=True))
        self.assertEqual(json.dumps(rp.build_profiles(ctx_for(e, ["x.a"], declared=["x.a"])), sort_keys=True),
                         json.dumps(rp.build_profiles(ctx_for(e, ["x.a"], declared=["x.a"])), sort_keys=True))

    def test_hosts_overlay_deterministico_e_hash(self):
        t1 = rp.hosts_overlay_text("127.0.0.1 localhost\r\n::1 ip6-localhost\r\n")
        self.assertEqual(t1, rp.hosts_overlay_text("127.0.0.1 localhost\n::1 ip6-localhost"))
        for h in rp.HOSTS_BLOCK:
            self.assertIn(f"0.0.0.0         {h}", t1)
        self.assertNotIn("\r", t1)
        self.assertEqual(rp.sha256_text(t1), hashlib.sha256(t1.encode()).hexdigest())

    def test_sha256_file(self):
        with tempfile.TemporaryDirectory() as d:
            f = Path(d) / "a.bin"
            f.write_bytes(b"308os")
            self.assertEqual(rp.sha256_file(f), hashlib.sha256(b"308os").hexdigest())
            self.assertIsNone(rp.sha256_file(Path(d) / "x"))

    def _base(self):
        return json.loads((ROOT / rp.BASE_RECIPE).read_text(encoding="utf-8"))

    def test_receita_hashes_diff_e_compat(self):
        ctx = ctx_for([], ["x.a"], vendor=["x.a"], declared=["x.a"])
        rep = rp.build_profiles(ctx)
        rep["privacidade"] = rp.PRIVACY_ITEMS
        base = self._base()
        shell = {"src": "backups/apk/x.apk", "sha256": "cd" * 32, "versionCode": 20, "versionName": "0.5.7-alpha", "signer_sha256": "ef" * 32}
        inputs = {"shell_apk": shell["sha256"], "hosts_overlay": "12" * 32}
        rec = {p: rp.make_recipe(p, rep, base, shell, inputs, inputs["hosts_overlay"]) for p in rp.PROFILES}
        for p, r in rec.items():
            self.assertEqual(r["inputs_sha256"]["shell_apk"], "cd" * 32)
            app = [o for o in r["operations"] if o["op"] == "add_app"][0]
            self.assertEqual((app["sha256"], app["versionCode"]), ("cd" * 32, 20))
            self.assertEqual([o["value"] for o in r["operations"] if o.get("key") == "ro.308os.rom"], [f"7.1-0.4-{p}"])
        self.assertTrue(rec["minimo"]["inject_sh_compat"])
        self.assertTrue(rec["conservador"]["inject_sh_compat"])   # inject.sh estendido (ADR-017)
        d = rp.logical_diff(base, rec["minimo"])
        self.assertEqual(d["adicionadas"], [])
        self.assertEqual(d["removidas"], [])
        self.assertEqual({c["campo"] for c in d["alteradas"]}, {"sha256", "src", "versionCode", "versionName", "signer_sha256", "value"})
        self.assertEqual([x["alvo"] for x in rp.logical_diff(base, rec["conservador"])["adicionadas"]], ["system/etc/hosts", "system/etc/permissions/privapp-permissions-br.os308.shell.xml", "x.a"])

    def test_rombuilder_recusa_remover_essencial(self):
        r = rombuilder.Recipe("t", str(ROOT), [{"op": "remove_app", "package": MCU, "apk_path": "system/app/x/x.apk", "mode": "disable", "evidence": "x"}])
        self.assertFalse(rombuilder.validate(r)["ok"])
        self.assertIn(UPD, rp.essential_set([]))
        self.assertIn(UPD, rombuilder.PROTECTED)     # guarda do rombuilder também protege o update (fechado na 0.4)


@unittest.skipUnless((ROOT / "rom" / "308os-7.1-0.4-conservador.json").is_file(), "receitas 0.4 não geradas")
class TestReceitasVersionadas(unittest.TestCase):
    def load(self, p):
        return json.loads((ROOT / rp.RECIPE_FMT.format(p)).read_text(encoding="utf-8"))

    def test_minimo_so_shell(self):
        r = self.load("minimo")
        self.assertEqual({o["op"] for o in r["operations"]}, {"add_app", "set_prop"})
        self.assertTrue(r["inject_sh_compat"])
        self.assertIn("NÃO INSTALADA", r["_label"])

    def test_conservador_regra_dura_e_hash_do_apk(self):
        ess = rp.essential_set([])
        for p in ("minimo", "conservador", "experimental"):
            r = self.load(p)
            for o in r["operations"]:
                if o["op"] == "remove_app" and r["name"].endswith("conservador"):
                    self.assertNotIn(o["package"], ess)
                if o["op"] == "remove_app":
                    self.assertNotIn(o["package"], rombuilder.PROTECTED)
                    self.assertEqual(o["mode"], "disable")      # nunca delete físico
            apk = ROOT / [o for o in r["operations"] if o["op"] == "add_app"][0]["src"]
            if apk.is_file():
                self.assertEqual(rp.sha256_file(apk), r["inputs_sha256"]["shell_apk"])
            self.assertTrue(r["consistencia"]["rombuilder_validate_ok"], r["consistencia"]["errors"])
        self.assertTrue(set(o["package"] for o in self.load("conservador")["operations"] if o["op"] == "remove_app")
                        <= set(o["package"] for o in self.load("experimental")["operations"] if o["op"] == "remove_app"))

    def test_hosts_overlay_confere_com_hash_da_receita(self):
        f = ROOT / rp.HOSTS_OVERLAY
        self.assertEqual(rp.sha256_file(f), self.load("conservador")["inputs_sha256"]["hosts_overlay"])


if __name__ == "__main__":
    unittest.main()
