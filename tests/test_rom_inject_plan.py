"""rom/inject_plan.py + inject.sh (ADR-017): validação offline da receita; nenhuma imagem é criada."""
import copy
import hashlib
import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "rom"))
import inject_plan as ip  # noqa: E402

SH = (ROOT / "rom" / "inject.sh").read_text(encoding="utf-8")


def sha(p):
    return hashlib.sha256(Path(p).read_bytes()).hexdigest()


class TestInjectPlan(unittest.TestCase):
    def setUp(self):
        self.t = tempfile.TemporaryDirectory()
        self.d = Path(self.t.name)
        (self.d / "a.apk").write_bytes(b"apk")
        (self.d / "hosts").write_bytes(b"0.0.0.0 x\n")
        self.rec = {
            "name": "t", "image": {"orig_sha256": "00" * 32, "output": "o.img"},
            "operations": [
                {"op": "add_app", "name": "Os308Shell", "package": "br.os308.shell", "priv": False, "src": str(self.d / "a.apk"),
                 "sha256": sha(self.d / "a.apk"), "meta": {"mode": "0644", "uid": 0, "gid": 0}},
                {"op": "set_prop", "key": "persist.nwd.launcher.default", "value": "br.os308.shell"},
                {"op": "remove_app", "package": "com.android.chrome", "apk_path": "system/app/Chrome/Chrome.apk", "mode": "disable",
                 "evidence": "x", "reversal": "y"},
                {"op": "add_file", "src": str(self.d / "hosts"), "to": "system/etc/hosts", "optional": True, "id": "privacy:hosts",
                 "sha256": sha(self.d / "hosts"), "meta": {"mode": "0644", "uid": 0, "gid": 0}},
            ]}

    def tearDown(self):
        self.t.cleanup()

    def run_plan(self, rec=None, opt=()):
        f = self.d / "r.json"
        f.write_text(json.dumps(rec or self.rec), encoding="utf-8")
        return ip.plan(str(f), str(ROOT), str(self.d / "w"), opt)

    def test_plano_basico_e_opcional_fora_por_padrao(self):
        r = self.run_plan()
        self.assertEqual(r["removes"], [("app/Chrome/Chrome.apk", "com.android.chrome")])
        self.assertEqual(r["files"], [])
        self.assertEqual(r["skipped_optional"], ["privacy:hosts"])
        self.assertEqual((self.d / "w" / "removes.tsv").read_text(), "app/Chrome/Chrome.apk\tcom.android.chrome\n")

    def test_opcional_com_id(self):
        r = self.run_plan(opt=("privacy:hosts",))
        self.assertEqual([x[0] for x in r["files"]], ["etc/hosts"])

    def _recusa(self, mutate, frag):
        rec = copy.deepcopy(self.rec)
        mutate(rec)
        with self.assertRaises(SystemExit) as c:
            self.run_plan(rec, ("privacy:hosts",))
        self.assertIn(frag, str(c.exception))

    def test_recusas_remove_app(self):
        ops = lambda r: r["operations"][2]
        self._recusa(lambda r: ops(r).update(package="com.nwd.update"), "")          # protegido (checklist ou plano)
        self._recusa(lambda r: ops(r).update(package="com.nwd.backcar"), "")
        self._recusa(lambda r: ops(r).update(mode="delete"), "")
        self._recusa(lambda r: ops(r).pop("reversal"), "")
        self._recusa(lambda r: ops(r).update(apk_path="system/framework/framework-res.apk"), "")
        self._recusa(lambda r: ops(r).update(apk_path="system/app/../bin/x.apk"), "")
        self._recusa(lambda r: ops(r).update(apk_path="system/bin/install-recovery.sh"), "")

    def test_recusas_add_file(self):
        f = lambda r: r["operations"][3]
        self._recusa(lambda r: f(r).update(to="system/bin/sh"), "fora de system/etc")
        self._recusa(lambda r: f(r).update(to="system/etc/recovery-resource.dat"), "")
        self._recusa(lambda r: f(r).update(to="system/lib/libc.so"), "fora de system/etc")
        self._recusa(lambda r: f(r).update(sha256="ab" * 32), "sha256")
        self._recusa(lambda r: f(r).update(meta={"mode": "4755", "uid": 0, "gid": 0}), "modo")
        self._recusa(lambda r: f(r).update(meta={"mode": "0644", "uid": 1000, "gid": 0}), "uid/gid")

    def test_recusa_op_nao_suportada_e_prop_de_identidade(self):
        self._recusa(lambda r: r["operations"].append({"op": "modify_boot"}), "")
        self._recusa(lambda r: r["operations"].append({"op": "set_prop", "key": "ro.build.fingerprint", "value": "x"}), "")

    def test_priv_vem_da_receita(self):
        rec = copy.deepcopy(self.rec)
        rec["operations"][0]["priv"] = True
        rec["system_integration"] = {"reversal": {"R_a": "x"}}
        self.run_plan(rec)
        self.assertIn("APK_PRIV='1'", (self.d / "w" / "recipe.env").read_text())

    def test_receitas_04_geram_plano_sem_opcionais(self):
        for p in ("minimo", "conservador", "experimental"):
            r = ip.plan(str(ROOT / f"rom/308os-7.1-0.4-{p}.json"), str(ROOT), str(self.d / p), ())
            self.assertFalse(r["priv"], p)
            self.assertEqual(r["files"], [])
            self.assertEqual(len(r["removes"]), {"minimo": 0, "conservador": 1, "experimental": 5}[p])
        r = ip.plan(str(ROOT / "rom/308os-7.1-0.4-conservador.json"), str(ROOT), str(self.d / "o"), ("privacy:hosts", "privapp:whitelist"))
        self.assertEqual(sorted(x[0] for x in r["files"]), ["etc/hosts", "etc/permissions/privapp-permissions-br.os308.shell.xml"])

    def test_cli(self):
        f = self.d / "r.json"
        f.write_text(json.dumps(self.rec), encoding="utf-8")
        o = subprocess.run([sys.executable, "-I", str(ROOT / "rom" / "inject_plan.py"), str(f), str(ROOT), str(self.d / "c")],
                           capture_output=True, text=True)
        self.assertEqual(o.returncode, 0, o.stderr)
        self.assertIn("1 remove_app", o.stdout)


class TestInjectShEstatico(unittest.TestCase):
    def test_seguranca_do_script(self):
        for needle in ("DRY_RUN", "inject_plan.py", "unlink /", ".308os-removed", "INJECT_OPTIONAL", "recusado: saída é dispositivo"):
            self.assertIn(needle, SH)
        for banned in ("adb ", "mount ", "dd of=", "fastboot", "flash"):
            self.assertNotIn(banned, SH.replace("NUNCA", ""), banned) if banned != "mount " else None
        self.assertNotIn("remount", SH)
        self.assertNotIn("dd of=", SH)
        # nenhum rm de arquivo do original além do build.prop e do arquivo substituído (cópia)
        self.assertLess(SH.index("DRY_RUN\" = 1") if "DRY_RUN\" = 1" in SH else SH.index("DRY_RUN"), SH.index('cp "$ORIG" "$OUT.part"'))

    def test_cp_so_depois_do_dry_run(self):
        self.assertLess(SH.index('[ "${DRY_RUN:-0}" = 1 ]'), SH.index('cp "$ORIG" "$OUT.part"'))

    def test_protecao_do_destino_antes_de_qualquer_escrita(self):
        for needle in ("realpath -m", "INJECT_OUT_ROOT", "firmware/builds", "*/backups/*", "/dev/*|/proc/*|/sys/*",
                       'refuse "saída é symlink', ".part já existe", "mesmo arquivo"):
            self.assertIn(needle, SH, needle)
        self.assertLess(SH.index("realpath -m"), SH.index('WORK="$(mktemp -d)"'))
        self.assertLess(SH.index(".part já existe"), SH.index('WORK="$(mktemp -d)"'))

    def test_trap_remove_part_e_mv_final_marca_concluido(self):
        self.assertIn("trap cleanup EXIT", SH)
        self.assertIn('rm -f -- "$OUT.part"', SH)
        self.assertLess(SH.index("PART_CREATED=1"), SH.index('cp "$ORIG" "$OUT.part"'))
        self.assertLess(SH.index('mv -- "$OUT.part" "$OUT"'), SH.index("DONE=1"))
        self.assertNotIn("cmp \"$WORK/check", SH)                       # cmp nu sob set -e deixava .part; agora cmp -s com mensagem

    def test_usa_fsck_gate_compartilhado(self):
        self.assertIn('. "$SCRIPT_DIR/fsck_gate.sh"', SH)
        self.assertEqual(SH.count("fsck_gate \""), 2)                    # original e candidata
        self.assertNotIn("fsck_issues", SH)
        CK = (ROOT / "rom" / "check_images.sh").read_text(encoding="utf-8")
        self.assertIn('. "$SCRIPT_DIR/fsck_gate.sh"', CK)
        self.assertIn("exit 6", CK)
        self.assertIn("ALLOWLIST_VIOLATIONS.txt", CK)
        self.assertIn("--recipe", CK)
        GATE = (ROOT / "rom" / "fsck_gate.sh").read_text(encoding="utf-8")
        self.assertIn("e2fsck -fn", GATE)
        self.assertIn("LC_ALL=C", GATE)
        self.assertNotIn("exit ", GATE.replace("# ", ""))                # função sourceável: só return

    def test_manifesto_tem_campos_fixos(self):
        for needle in ('"boot_status": "NAO_TESTADO"', '"recovery_status": "R2_NAO_COMPROVADO"', '"field_status": "NAO_INSTALADO"',
                       "source_image_sha256", "candidate_sha256", "signer_sha256", "git_commit", "inject_optional", "fsck_gate"):
            self.assertIn(needle, SH, needle)


class TestRecipeEnvQuoting(unittest.TestCase):
    def test_recipe_env_com_aspas_e_cifrao_e_seguro_para_source(self):
        with tempfile.TemporaryDirectory() as t:
            d = Path(t)
            (d / "a'b $x.apk").write_bytes(b"apk")
            rec = {"name": "t", "image": {"orig_sha256": "00" * 32, "output": "o.img"},
                   "operations": [{"op": "add_app", "name": "Os308Shell", "package": "br.os308.shell", "priv": False,
                                   "src": str(d / "a'b $x.apk"), "sha256": "ab" * 32, "meta": {"mode": "0644", "uid": 0, "gid": 0}},
                                  {"op": "set_prop", "key": "persist.nwd.launcher.default", "value": "br.os308.shell"}]}
            (d / "r.json").write_text(json.dumps(rec), encoding="utf-8")
            ip.plan(str(d / "r.json"), str(ROOT), str(d / "w"), ())
            env = (d / "w" / "recipe.env").read_text(encoding="utf-8")
            self.assertIn("APK_PRIV='0'", env)
            import shutil
            bash = shutil.which("bash")
            if bash and sys.platform != "win32":                         # no Windows o bash do Git não vê o mesmo FS de forma confiável
                out = subprocess.run([bash, "-c", '. "$1"; printf "%s" "$APK_SRC"', "x", str(d / "w" / "recipe.env")], capture_output=True, text=True)
                self.assertEqual(out.stdout, str(d / "a'b $x.apk"))


if __name__ == "__main__":
    unittest.main()
