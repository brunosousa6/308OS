"""Testes de rom/patch_can_bc56.py. Rodam sem o APK proprietario (smali sintetico)."""
import importlib.util
import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("patch_can_bc56", ROOT / "rom" / "patch_can_bc56.py")
mod = importlib.util.module_from_spec(spec)
sys.modules["patch_can_bc56"] = mod
spec.loader.exec_module(mod)

SYNTH = """.method public handleKeyEvent(BBB)V
    .locals 7
    :cond_16
    const/16 p2, 0x38

    .line 285
    .line 286
    if-ne p1, p2, :cond_18

    .line 287
    .line 288
    if-ne p3, v0, :cond_17

    .line 289
    .line 290
    iget-object p1, p0, Lcom/nwd/can/service/impl/manager/CarKeyEventManager;->mContext:Landroid/content/Context;

    .line 291
    .line 292
    invoke-static {p1}, Lcom/nwd/can/service/util/AppStartHelper;->startCanApp(Landroid/content/Context;)V

    .line 293
    :cond_17
    return-void
    :cond_18
    const/16 p2, 0x62
.end method
"""
REAL = ROOT / "firmware" / "extracted" / "S212101" / "carconfig" / "app" / ".app" / "CanAllInOne.apk"


class PatchSmaliTests(unittest.TestCase):
    def test_guard_inserted_before_start(self):
        new, diff = mod.patch_smali_text(SYNTH)
        self.assertIn('const-string v1, "308os_bc_keep_shell"', new)
        self.assertIn("if-eq p2, v1, :cond_17", new)
        self.assertLess(new.index("Settings$System;->getInt"), new.index("AppStartHelper;->startCanApp"))
        self.assertEqual(new.count("AppStartHelper;->startCanApp"), 1)
        self.assertIn("+    invoke-static {p2, v1, v2}", diff)

    def test_idempotent_refused(self):
        new, _ = mod.patch_smali_text(SYNTH)
        with self.assertRaises(mod.PatchError):
            mod.patch_smali_text(new)

    def test_unknown_smali_refused(self):
        with self.assertRaises(mod.PatchError):
            mod.patch_smali_text(SYNTH.replace("0x38", "0x39"))

    def test_registers_within_locals(self):
        new, _ = mod.patch_smali_text(SYNTH)
        self.assertIn(".locals 7", new)  # v1,v2 < 7


@unittest.skipUnless(REAL.exists() and mod.APKTOOL_JAR.exists(), "APK proprietario/apktool ausente")
class RealApkTests(unittest.TestCase):
    def test_hash_fixed(self):
        self.assertEqual(mod.sha256_file(REAL), mod.EXPECTED_SHA256)

    def test_dry_run(self):
        self.assertEqual(mod.main(["--dry-run"]), 0)


if __name__ == "__main__":
    unittest.main()
