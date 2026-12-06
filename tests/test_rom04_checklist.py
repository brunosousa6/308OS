"""Checklist de essenciais da ROM 7.1-0.4 (offline): falha se um perfil tirar algo essencial ou tocar a recuperação."""
import copy
import json
import unittest
from pathlib import Path

from toolkit import rombuilder, romprofiles as rp

ROOT = Path(__file__).resolve().parent.parent
PERFIS = ("minimo", "conservador", "experimental")
EXTRA = rp.essential_set([])


def load(p):
    return json.loads((ROOT / f"rom/308os-7.1-0.4-{p}.json").read_text(encoding="utf-8"))


class TestChecklistSintetico(unittest.TestCase):
    base = {"operations": [
        {"op": "add_app", "name": "Os308Shell", "package": "br.os308.shell", "priv": True},
        {"op": "set_prop", "key": "persist.nwd.launcher.default", "value": "br.os308.shell"}],
        "system_integration": {"reversal": {"R_a": "x"}}, "image": {"output": "system_x.img"}}

    def chk(self, extra_ops=(), mutate=None):
        r = copy.deepcopy(self.base)
        r["operations"] += list(extra_ops)
        if mutate:
            mutate(r)
        return rombuilder.essential_checklist(r, EXTRA)

    def test_base_ok(self):
        self.assertTrue(self.chk()["ok"])

    def test_falha_remover_cada_categoria_essencial(self):
        for cat, pkgs in rombuilder.ESSENTIAL_CATEGORIES.items():
            for p in pkgs:
                r = self.chk([{"op": "remove_app", "package": p, "mode": "disable", "reversal": "x"}])
                self.assertFalse(r["ok"], f"{cat}/{p}")

    def test_falha_essencial_do_grafo(self):
        p = sorted(EXTRA)[0]
        self.assertFalse(self.chk([{"op": "remove_app", "package": p, "mode": "disable", "reversal": "x"}])["ok"])

    def test_falha_remocao_sem_reversao_ou_delete(self):
        self.assertFalse(self.chk([{"op": "remove_app", "package": "x.y", "mode": "disable"}])["ok"])
        self.assertFalse(self.chk([{"op": "remove_app", "package": "x.y", "mode": "delete", "reversal": "x"}])["ok"])

    def test_falha_toca_recuperacao(self):
        for path in rombuilder.RECOVERY_PATHS:
            self.assertFalse(self.chk([{"op": "add_file", "to": path}])["ok"], path)
        self.assertFalse(self.chk([{"op": "remove_app", "package": "x.y", "apk_path": "system/bin/install-recovery.sh",
                                    "mode": "disable", "reversal": "x"}])["ok"])
        self.assertFalse(self.chk(mutate=lambda r: r["image"].update(output="recovery.img"))["ok"])

    def test_falha_op_bloqueada(self):
        for op in rombuilder.BLOCKED_OPS:
            self.assertFalse(self.chk([{"op": op}])["ok"], op)

    def test_falha_shell_sem_home_ou_sem_reversao(self):
        self.assertFalse(self.chk(mutate=lambda r: r["operations"].pop())["ok"])
        self.assertFalse(self.chk(mutate=lambda r: r.pop("system_integration"))["ok"])

    def test_categorias_cobertas_pela_guarda(self):
        for cat, pkgs in rombuilder.ESSENTIAL_CATEGORIES.items():
            self.assertTrue(pkgs, cat)
            self.assertTrue(set(pkgs) <= rombuilder.PROTECTED, cat)


@unittest.skipUnless((ROOT / "rom/308os-7.1-0.4-experimental.json").is_file(), "receitas 0.4 ausentes")
class TestPerfis04(unittest.TestCase):
    def test_tres_perfis_passam(self):
        for p in PERFIS:
            r = rombuilder.essential_checklist(load(p), EXTRA)
            self.assertTrue(r["ok"], (p, r["errors"]))

    def test_shell_priv_home_e_reversao(self):
        for p in PERFIS:
            r = load(p)
            app = [o for o in r["operations"] if o["op"] == "add_app"][0]
            self.assertFalse(app["priv"])      # decisão do arquiteto: /system/app
            si = r["system_integration"]
            self.assertEqual(si["install_path"], "system/app/Os308Shell/Os308Shell.apk")
            self.assertEqual(si["home_default"]["value"], "br.os308.shell")
            self.assertIn("recovery_original", si["reversal"])
            self.assertTrue(r["consistencia"]["rombuilder_validate_ok"])

    def test_minimo_continua_compativel_com_inject_sh(self):
        r = load("minimo")
        self.assertTrue(r["inject_sh_compat"])
        self.assertEqual({o["op"] for o in r["operations"]}, {"add_app", "set_prop"})

    def test_conservador_e_experimental_construiveis_pelo_inject_sh(self):
        for p in ("conservador", "experimental"):
            self.assertTrue(load(p)["inject_sh_compat"])

    def test_whitelist_xml_hash_e_inerte_documentado(self):
        x = ROOT / rp.PRIVAPP_XML
        self.assertEqual(rp.sha256_file(x), load("conservador")["inputs_sha256"]["privapp_xml"])
        txt = x.read_text(encoding="utf-8")
        self.assertIn("INERTE", txt)
        for p in ("conservador", "experimental"):   # existe como opção, mas só entra com INJECT_OPTIONAL
            ops = [o for o in load(p)["operations"] if o.get("id") == "privapp:whitelist"]
            self.assertTrue(ops and ops[0]["optional"])
        self.assertIn("android.permission.READ_LOGS", txt)

    def test_perfis_nao_removem_essenciais_regra_dura(self):
        for p in PERFIS:
            for o in load(p)["operations"]:
                if o["op"] == "remove_app":
                    self.assertNotIn(o["package"], EXTRA)
                    self.assertNotIn(o["package"], rombuilder.PROTECTED)


if __name__ == "__main__":
    unittest.main()
