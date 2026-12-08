"""A6-29/A6-30: guarda do wrapper de laboratorio AVD (sem executar adb: subprocess mockado) e isolamento do labwriter do Shell."""
import subprocess
import sys
import unittest
from pathlib import Path
from unittest import mock

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))
import avd_adb as A  # noqa: E402


def fake_run(devices_out: str):
    calls = []

    def run(cmdline, *a, **k):
        calls.append(list(cmdline))
        return subprocess.CompletedProcess(cmdline, 0, stdout=devices_out, stderr="")
    return run, calls


class AvdAdbGuardTests(unittest.TestCase):
    def test_forbidden_args_anywhere_raise_and_never_spawn(self):
        for bad in ("connect", "disconnect", "tcpip", "-e", "-d", "-H", "pair"):
            for args in ((bad,), ("shell", "ls", bad), ("push", "a", "b", bad), (bad, "192.0.2.1:5555")):
                with self.subTest(bad=bad, args=args), mock.patch("subprocess.run") as r, mock.patch("subprocess.Popen") as p:
                    with self.assertRaises(ValueError):
                        A.cmd(*args)
                    with self.assertRaises(ValueError):
                        A.adb(*args)
                    r.assert_not_called()
                    p.assert_not_called()

    def test_empty_args_and_explicit_dash_s_rejected(self):
        with self.assertRaises(ValueError):
            A.cmd()
        with self.assertRaises(ValueError):
            A.cmd("-s", "192.168.0.10:5555", "shell", "id")

    def test_serial_must_be_emulator(self):
        with mock.patch.object(A, "SERIAL", "192.168.0.10:5555"):
            with self.assertRaises(ValueError):
                A.cmd("shell", "id")
        with mock.patch.object(A, "SERIAL", "ABC123"):
            with self.assertRaises(ValueError):
                A.cmd("shell", "id")

    def test_valid_command_always_carries_dash_s_emulator(self):
        c = A.cmd("shell", "id")
        self.assertEqual(c[1:3], ["-s", "emulator-5554"])
        self.assertEqual(c[3:], ["shell", "id"])

    def test_guard_aborts_on_non_emulator_serial(self):
        run, calls = fake_run("List of devices attached\nemulator-5554\tdevice\n192.168.0.10:5555\tdevice\n")
        with mock.patch("subprocess.run", run):
            with self.assertRaises(SystemExit):
                A.guard()
            with self.assertRaises(SystemExit):
                A.adb("shell", "id")
        self.assertTrue(all(c[1:] == ["devices"] for c in calls), calls)   # so `adb devices`, nada alem

    def test_guard_ok_then_adb_runs_with_serial(self):
        run, calls = fake_run("List of devices attached\nemulator-5554\tdevice\n")
        with mock.patch("subprocess.run", run):
            A.adb("shell", "id")
        self.assertEqual(calls[0][1:], ["devices"])
        self.assertEqual(calls[1][1:4], ["-s", "emulator-5554", "shell"])

    def test_validation_is_not_an_assert(self):
        src = (ROOT / "tools" / "avd_adb.py").read_text(encoding="utf-8")
        self.assertNotIn("assert ", src)


class LabwriterIsolationTests(unittest.TestCase):
    def test_settings_gradle_does_not_include_labwriter(self):
        files = sorted((ROOT / "android").glob("settings.gradle*"))
        self.assertTrue(files, "android/settings.gradle* nao encontrado")
        for f in files:
            self.assertNotIn("labwriter", f.read_text(encoding="utf-8", errors="replace").lower(), f.name)

    def test_labwriter_is_not_inside_app_module_or_uses_shell_package(self):
        self.assertFalse((ROOT / "android" / "app" / "src" / "main" / "java" / "br" / "os308" / "lab").exists())
        for f in (ROOT / "android" / "app").glob("*.gradle*"):
            self.assertNotIn("labwriter", f.read_text(encoding="utf-8", errors="replace").lower(), str(f))


if __name__ == "__main__":
    unittest.main()
