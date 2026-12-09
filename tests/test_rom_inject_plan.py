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
        self.assertIn("RC=6", CK)                                          # código 6 (allowlist/build.prop/conteúdo) decidido no fim do script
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


HOME = [("persist.nwd.launcher.default", "br.os308.shell")]       # exigido pelo checklist de essenciais (rombuilder)


class TestSetPropAllowlist(unittest.TestCase):
    """O-04(a): set_prop só persist.nwd.launcher.default (= pacote do add_app) e ro.308os.rom (^7\\.1-[0-9.]+-[a-z]+$)."""

    def setUp(self):
        self.t = tempfile.TemporaryDirectory()
        self.d = Path(self.t.name)
        (self.d / "a.apk").write_bytes(b"apk")

    def tearDown(self):
        self.t.cleanup()

    def plan(self, props):
        rec = {"name": "t", "image": {"orig_sha256": "00" * 32, "output": "o.img"},
               "operations": [{"op": "add_app", "name": "Os308Shell", "package": "br.os308.shell", "priv": False, "src": str(self.d / "a.apk"),
                               "sha256": sha(self.d / "a.apk"), "meta": {"mode": "0644", "uid": 0, "gid": 0}}]
                             + [{"op": "set_prop", "key": k, "value": v} for k, v in HOME + list(props)]}
        f = self.d / "r.json"
        f.write_text(json.dumps(rec), encoding="utf-8")
        return ip.plan(str(f), str(ROOT), str(self.d / "w"), ())

    def test_chaves_permitidas(self):
        r = self.plan([("ro.308os.rom", "7.1-0.4-minimo")])
        self.assertEqual(len(r["props"]), 2)
        self.plan([("ro.308os.rom", "7.1-12.3.4-conservador")])

    def test_chaves_fora_da_allowlist_sao_recusadas(self):
        for k, v in (("ro.secure", "0"), ("persist.sys.x", "1"), ("ro.build.fingerprint", "x"), ("ro.debuggable", "1"),
                     ("ro.adb.secure", "0"), ("persist.sys.usb.config", "adb"), ("ro.308os.rom.extra", "7.1-0.4-x")):
            with self.assertRaises(SystemExit, msg=k) as c:
                self.plan([(k, v)])
            self.assertIn(k, str(c.exception))

    def test_valor_da_home_precisa_ser_o_pacote_do_add_app(self):
        rec = {"name": "t", "image": {"orig_sha256": "00" * 32, "output": "o.img"},
               "operations": [{"op": "add_app", "name": "Os308Shell", "package": "br.os308.shell", "priv": False, "src": str(self.d / "a.apk"),
                               "sha256": sha(self.d / "a.apk"), "meta": {"mode": "0644", "uid": 0, "gid": 0}},
                              {"op": "set_prop", "key": "persist.nwd.launcher.default", "value": "com.evil.launcher"}]}
        (self.d / "r.json").write_text(json.dumps(rec), encoding="utf-8")
        with self.assertRaises(SystemExit) as c:
            ip.plan(str(self.d / "r.json"), str(ROOT), str(self.d / "w"), ())
        self.assertIn("persist.nwd.launcher.default", str(c.exception))

    def test_regex_do_rotulo_da_rom(self):
        for bad in ("t-e2e", "7.1-0.4-Minimo", "7.1--x", "8.0-0.4-x", "7.1-0.4-min1", "7.1-0.4-x\nro.secure=0", "7.1-0.4-x\n", " 7.1-0.4-x"):
            with self.assertRaises(SystemExit, msg=repr(bad)):
                self.plan([("ro.308os.rom", bad)])

    def test_chave_duplicada_recusada(self):
        with self.assertRaises(SystemExit) as c:
            self.plan([("ro.308os.rom", "7.1-0.4-a"), ("ro.308os.rom", "7.1-0.5-b")])
        self.assertIn("duplicado", str(c.exception))

    def test_receitas_construiveis_hoje(self):
        """0.4 e as históricas 0.2/0.3 (ro.308os.rom sem sufixo de perfil, opcional na regex) continuam construíveis."""
        for p in ("minimo", "conservador", "experimental"):
            ip.plan(str(ROOT / f"rom/308os-7.1-0.4-{p}.json"), str(ROOT), str(self.d / p), ())
        for v in ("0.2", "0.3"):
            ip.plan(str(ROOT / f"rom/308os-7.1-{v}.json"), str(ROOT), str(self.d / v), ())

    def test_regex_aceita_rotulo_sem_perfil(self):
        for ok in ("7.1-0.2", "7.1-0.4-minimo"):
            self.plan([("ro.308os.rom", ok)])


class TestEssenciaisFalhaFechada(unittest.TestCase):
    """O-04(b): romprofiles indisponível/vazio => falha (antes: `except Exception: pass` seguia sem a guarda)."""

    def setUp(self):
        self.t = tempfile.TemporaryDirectory()
        self.d = Path(self.t.name)
        (self.d / "a.apk").write_bytes(b"apk")
        self.rec = {"name": "t", "image": {"orig_sha256": "00" * 32, "output": "o.img"},
                    "operations": [{"op": "add_app", "name": "Os308Shell", "package": "br.os308.shell", "priv": False, "src": str(self.d / "a.apk"),
                                    "sha256": sha(self.d / "a.apk"), "meta": {"mode": "0644", "uid": 0, "gid": 0}},
                                   {"op": "set_prop", "key": "persist.nwd.launcher.default", "value": "br.os308.shell"},
                                   {"op": "set_prop", "key": "ro.308os.rom", "value": "7.1-0.4-minimo"}]}
        (self.d / "r.json").write_text(json.dumps(self.rec), encoding="utf-8")

    def tearDown(self):
        self.t.cleanup()

    def plan(self):
        return ip.plan(str(self.d / "r.json"), str(ROOT), str(self.d / "w"), ())

    def test_funciona_com_romprofiles_normal(self):
        self.assertEqual(len(self.plan()["props"]), 2)

    def test_essential_set_levantando_erro_recusa(self):
        from unittest import mock
        with mock.patch("toolkit.romprofiles.essential_set", side_effect=RuntimeError("grafo indisponivel")):
            with self.assertRaises(SystemExit) as c:
                self.plan()
        self.assertIn("falha fechada", str(c.exception))
        self.assertIn("grafo indisponivel", str(c.exception))

    def test_essential_set_vazio_recusa(self):
        from unittest import mock
        with mock.patch("toolkit.romprofiles.essential_set", return_value={}):
            with self.assertRaises(SystemExit) as c:
                self.plan()
        self.assertIn("vazio", str(c.exception))

    def test_import_de_romprofiles_falhando_recusa(self):
        from unittest import mock
        import builtins
        real = builtins.__import__

        def fake(name, g=None, l=None, fromlist=(), level=0):
            if name == "toolkit" and fromlist and "romprofiles" in fromlist:
                raise ImportError("sem romprofiles")
            return real(name, g, l, fromlist, level)
        with mock.patch("builtins.__import__", side_effect=fake):
            with self.assertRaises(SystemExit) as c:
                self.plan()
        self.assertIn("romprofiles indisponível", str(c.exception))

    def test_codigo_fonte_sem_except_pass(self):
        src = (ROOT / "rom" / "inject_plan.py").read_text(encoding="utf-8")
        self.assertNotIn("except Exception:\n        pass", src)


class TestApkMeasure(unittest.TestCase):
    """O-03: parse do apksigner (saídas canned), comparação medido x receita e ordem das etapas no inject.sh."""

    @classmethod
    def setUpClass(cls):
        import importlib.util
        spec = importlib.util.spec_from_file_location("apk_measure", ROOT / "rom" / "apk_measure.py")
        cls.am = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(cls.am)

    ONE = ("Signer #1 certificate DN: C=US, O=Android, CN=Android Debug\n"
           "Signer #1 certificate SHA-256 digest: " + "7b" * 32 + "\nSigner #1 certificate SHA-1 digest: " + "00" * 20 + "\n")
    TWO = ONE + "Signer #2 certificate SHA-256 digest: " + "cd" * 32 + "\n"

    def run_signer(self, out, rc=0):
        from unittest import mock
        cp = subprocess.CompletedProcess([], rc, out, "")
        with mock.patch.object(self.am.subprocess, "run", return_value=cp):
            return self.am.signer_certs("x.apk", ("java", "a.jar", None, "t"))

    def test_um_signatario(self):
        certs, _ = self.run_signer(self.ONE)
        self.assertEqual(certs, ["7b" * 32])

    def test_dois_signatarios_ficam_visiveis_para_a_comparacao_recusar(self):
        certs, _ = self.run_signer(self.TWO)
        self.assertEqual(len(certs), 2)
        m = dict(self.GOOD, signer_count=2, signer_sha256=None)
        self.assertTrue(any("signatários" in b for b in self.am.compare(m, self.APP)))

    def test_apksigner_rc_diferente_de_zero_recusa(self):
        with self.assertRaises(self.am.Mismatch):
            self.run_signer("", rc=1)

    GOOD = {"package": "br.os308.shell", "versionCode": 33, "versionName": "0.8.3-alpha", "minSdk": 25, "signer_count": 1,
            "signer_sha256": "7b" * 32, "home_activity": "br.os308.shell.MainActivity"}
    APP = {"package": "br.os308.shell", "versionCode": 33, "versionName": "0.8.3-alpha", "minSdk": 25, "signer_sha256": "7B" * 32}

    def test_comparacao(self):
        self.assertEqual(self.am.compare(self.GOOD, self.APP), [])
        for k, v, frag in (("versionCode", 34, "versionCode"), ("versionName", "x", "versionName"), ("package", "a.b", "package"),
                           ("minSdk", 26, "minSdk"), ("signer_sha256", "00" * 32, "signer_sha256"), ("home_activity", None, "HOME")):
            self.assertTrue(any(frag in b for b in self.am.compare(dict(self.GOOD, **{k: v}), self.APP)), k)

    def test_receita_sem_campos_medidos_e_recusada(self):
        for k in ("versionCode", "versionName", "signer_sha256"):
            app = dict(self.APP); app.pop(k)
            self.assertTrue(self.am.compare(self.GOOD, app), k)

    def test_fixture_exige_out_root_ou_dry_run(self):
        import os
        from unittest import mock
        with tempfile.TemporaryDirectory() as t:
            j = Path(t) / "m.json"; j.write_text(json.dumps(self.GOOD), encoding="utf-8")
            with mock.patch.dict(os.environ, {}, clear=False):
                os.environ.pop("INJECT_OUT_ROOT", None); os.environ.pop("DRY_RUN", None)
                with self.assertRaises(self.am.Unavailable):
                    self.am.fixture(f"fixture:{j}")
                os.environ["DRY_RUN"] = "1"
                m = self.am.fixture(f"fixture:{j}")
                self.assertFalse(m["real"])
                self.assertIn("fixture", m["tool"])

    def test_ferramenta_ausente_sai_2_antes_de_inspecionar(self):
        with tempfile.TemporaryDirectory() as t:
            rec = {"operations": [{"op": "add_app", **self.APP}]}
            (Path(t) / "r.json").write_text(json.dumps(rec), encoding="utf-8")
            (Path(t) / "a.apk").write_bytes(b"nao e apk")
            env = {k: v for k, v in __import__("os").environ.items() if k not in ("INJECT_APK_MEASURE", "INJECT_JAVA", "ANDROID_SDK_ROOT", "ANDROID_HOME", "ANDROID_SDK", "LOCALAPPDATA", "PATH")}
            env["INJECT_APKSIGNER_JAR"] = str(Path(t) / "nao_existe.jar")
            o = subprocess.run([sys.executable, "-I", str(ROOT / "rom" / "apk_measure.py"), "--apk", str(Path(t) / "a.apk"), "--recipe", str(Path(t) / "r.json"),
                                "--root", str(ROOT), "--out", str(Path(t) / "o.json")], capture_output=True, text=True, env=env)
            self.assertEqual(o.returncode, 2, o.stdout + o.stderr)
            self.assertIn("INDISPONIVEL", o.stderr)
            self.assertFalse((Path(t) / "o.json").exists())

    def test_medicao_real_na_maquina_do_projeto(self):
        apk = ROOT / "backups" / "apk" / "33_launcher_1ab4e749d71c.apk"
        if not apk.exists() or sys.platform != "win32":
            self.skipTest("APK real ausente ou não é Windows")
        with tempfile.TemporaryDirectory() as t:
            env = {k: v for k, v in __import__("os").environ.items() if k != "INJECT_APK_MEASURE"}
            o = subprocess.run([sys.executable, "-I", str(ROOT / "rom" / "apk_measure.py"), "--apk", str(apk),
                                "--recipe", str(ROOT / "rom" / "308os-7.1-0.4-minimo.json"), "--root", str(ROOT), "--out", str(Path(t) / "o.json")],
                               capture_output=True, text=True, env=env)
            if o.returncode == 2:
                self.skipTest("apksigner/JDK 17 indisponível: " + o.stderr[-200:])
            self.assertEqual(o.returncode, 0, o.stdout + o.stderr)
            m = json.loads((Path(t) / "o.json").read_text(encoding="utf-8"))
            self.assertTrue(m["real"])
            self.assertEqual(m["signer_sha256"], "7b38b249a5eca4351a00e3dd94ab6513a80bc0beae6cd6fec02b1d71239eb681")
            self.assertEqual((m["versionCode"], m["minSdk"]), (33, 25))

    def test_inject_mede_antes_de_qualquer_copia_e_manifesto_usa_medidos(self):
        i = SH.index('python3 "$SCRIPT_DIR/apk_measure.py"')
        self.assertGreater(i, SH.index('[ "$(sha_of "$WORK/apk.bin")" = "$APK_SHA" ]'))          # mede o apk.bin já conferido por SHA
        self.assertLess(i, SH.index("PART_CREATED=1"))
        self.assertLess(i, SH.index('cp "$ORIG" "$OUT.part"'))
        self.assertLess(i, SH.index('[ "${DRY_RUN:-0}" = 1 ]'))                                  # vale também em DRY_RUN
        self.assertIn('exit "$MEAS_RC"', SH)
        self.assertIn('meas.get("versionCode")', SH)
        self.assertNotIn('app.get("versionCode")', SH)                                            # o manifesto não copia mais da receita
        self.assertNotIn('app.get("signer_sha256")', SH)


class TestCheckImagesEstatico(unittest.TestCase):
    CK = (ROOT / "rom" / "check_images.sh").read_text(encoding="utf-8")

    def test_gate_de_conteudo_e_resumo(self):
        for needle in ("rdump / ", "content=", "NAO_AVALIADO", "APROVAVEL=", "CONTENT_TMPDIR", "CONTENT_CACHE_DIR", "content_manifests",
                       "readlink", "followlinks=False", "MemAvailable", "espaco insuficiente", "trap cleanup EXIT", "rm -rf -- \"$CONTENT_WORK\"",
                       "CONTEUDO DIFERENTE", "/mnt"):
            self.assertIn(needle, self.CK, needle)
        self.assertNotIn("rdump -p", self.CK)
        self.assertNotIn("debugfs -w", self.CK)
        self.assertNotIn("dd of=", self.CK)
        self.assertNotIn("\r", self.CK)

    def test_aprovavel_so_no_fim_e_so_com_receita(self):
        self.assertGreater(self.CK.index("APROVAVEL=$APROV"), self.CK.index("e2fsck_candidata="))
        self.assertIn("APROV=SIM; fi", self.CK)
        self.assertIn('[ -n "$RECIPE" ]', self.CK)
