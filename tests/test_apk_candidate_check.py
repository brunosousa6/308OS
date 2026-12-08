"""B3 (V6): apk_candidate_check com subprocess mockado (aapt/apksigner nao sao executados)."""
import json
import shutil
import subprocess
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path
from types import SimpleNamespace
from unittest import mock

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))
import apk_candidate_check as acc  # noqa: E402

SIGNER = "7b38b249a5eca4351a00e3dd94ab6513a80bc0beae6cd6fec02b1d71239eb681"
CI = "aa" * 32


def badging(pkg="br.os308.shell.eval", vc=32, sdk=25, abis=("armeabi-v7a",)):
    s = "package: name='%s' versionCode='%d' versionName='0.8.2-alpha' platformBuildVersionName='16'\nsdkVersion:'%d'\n" % (pkg, vc, sdk)
    if abis:
        s += "native-code: " + " ".join("'%s'" % a for a in abis) + "\n"
    return s


def signer_out(fp=SIGNER, n=1):
    return "Verifies\nNumber of signers: %d\nSigner #1 certificate DN: CN=Android Debug\nSigner #1 certificate SHA-256 digest: %s\n" % (n, fp)


class Fake:
    def __init__(self, bad=None, sig=None, sig_rc=0):
        self.bad, self.sig, self.sig_rc, self.calls = bad or badging(), sig or signer_out(), sig_rc, []

    def __call__(self, cmd, **kw):
        self.calls.append(cmd)
        if "badging" in cmd:
            return SimpleNamespace(returncode=0, stdout=self.bad, stderr="")
        return SimpleNamespace(returncode=self.sig_rc, stdout=self.sig, stderr="")


class T(unittest.TestCase):
    def setUp(self):
        self.td = Path(tempfile.mkdtemp(prefix="apkc_"))
        self.addCleanup(shutil.rmtree, self.td, True)
        sdk = self.td / "sdk" / "build-tools" / "36.0.0"
        sdk.mkdir(parents=True)
        for n in ("aapt.exe", "apksigner.bat"):
            (sdk / n).write_text("")
        self.sdk = str(self.td / "sdk")
        self.apk = self.make_apk("a.apk")

    def make_apk(self, name, marca=True):
        p = self.td / name
        with zipfile.ZipFile(p, "w") as z:
            z.writestr("classes.dex", b"dex")
            if marca:
                z.writestr("assets/marca/carro_home.png", b"png")
        return p

    def run_check(self, fake, installed=31, apk=None, signer=SIGNER, **kw):
        return acc.check_apk(apk or self.apk, signer, installed, self.sdk, run=fake, **kw)

    def test_ok_eval(self):
        f = Fake()
        m = self.run_check(f)
        self.assertTrue(m["ok"], m)
        self.assertEqual((m["flavor"], m["versionCode"], m["abi"], m["minSdk"], m["signer"]), ("eval", 32, ["armeabi-v7a"], 25, SIGNER))
        self.assertIsNone(m["git_sha"])
        self.assertEqual(len(m["sha256"]), 64)
        self.assertEqual(m["file"], "a.apk")                      # so nome, sem caminho
        self.assertNotIn(str(self.td), json.dumps(m))
        self.assertTrue(all(isinstance(c, list) for c in f.calls))  # sem shell=True

    def test_ok_launcher_with_colon_fingerprint(self):
        fp = ":".join(SIGNER[i:i + 2] for i in range(0, 64, 2)).upper()
        m = self.run_check(Fake(bad=badging(pkg="br.os308.shell")), installed=27, signer=fp)
        self.assertTrue(m["ok"], m)
        self.assertEqual(m["flavor"], "launcher")

    def test_ci_signer_refused(self):
        m = self.run_check(Fake(sig=signer_out(CI)))
        self.assertFalse(m["ok"])
        self.assertTrue(any("RECUSADO" in x for x in m["violations"]), m["violations"])

    def test_two_signers_refused(self):
        m = self.run_check(Fake(sig=signer_out(SIGNER, n=2)))
        self.assertFalse(m["ok"])

    def test_signature_invalid_rc(self):
        m = self.run_check(Fake(sig=signer_out(), sig_rc=1))
        self.assertTrue(any("apksigner verify rc=1" in x for x in m["violations"]))

    def test_versioncode_equal_or_lower(self):
        for vc in (32, 33 - 3, 5):
            m = self.run_check(Fake(bad=badging(vc=vc)), installed=32)
            self.assertFalse(m["ok"], vc)
            self.assertTrue(any("nao e maior" in x for x in m["violations"]))

    def test_abi_x86_and_missing_and_extra(self):
        for abis in (("x86",), (), ("armeabi-v7a", "x86"), ("arm64-v8a",)):
            m = self.run_check(Fake(bad=badging(abis=abis)))
            self.assertFalse(m["ok"], abis)
            self.assertTrue(any(x.startswith("ABI") for x in m["violations"]))

    def test_min_sdk(self):
        m = self.run_check(Fake(bad=badging(sdk=26)))
        self.assertTrue(any("minSdk" in x for x in m["violations"]))

    def test_no_marca(self):
        m = self.run_check(Fake(), apk=self.make_apk("b.apk", marca=False))
        self.assertFalse(m["ok"])
        self.assertTrue(any("assets/marca" in x for x in m["violations"]))

    def test_unknown_package(self):
        m = self.run_check(Fake(bad=badging(pkg="com.exemplo.outro")))
        self.assertFalse(m["ok"])
        self.assertIsNone(m["flavor"])

    def test_git_sha_only_if_informed(self):
        self.assertEqual(self.run_check(Fake(), git_sha="4ba07e4")["git_sha"], "4ba07e4")

    def test_bad_signer_arg_and_missing_tool(self):
        with self.assertRaises(acc.ToolError):
            self.run_check(Fake(), signer="abc")
        with mock.patch.dict("os.environ", {"ANDROID_HOME": "", "ANDROID_SDK_ROOT": "", "LOCALAPPDATA": ""}):
            with self.assertRaises(acc.ToolError):
                acc.check_apk(self.apk, SIGNER, 1, str(self.td / "vazio"), run=Fake())

    def test_cli_rc(self):
        import io
        import contextlib
        orig = acc.subprocess.run
        acc.subprocess.run = Fake(sig=signer_out(CI))
        try:
            buf = io.StringIO()
            with contextlib.redirect_stdout(buf):
                rc = acc.main([str(self.apk), "--signer", SIGNER, "--installed-vc", "31", "--sdk", self.sdk])
        finally:
            acc.subprocess.run = orig
        self.assertEqual(rc, 1)
        self.assertFalse(json.loads(buf.getvalue())["ok"])


if __name__ == "__main__":
    unittest.main()
