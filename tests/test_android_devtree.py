import re, unittest
from pathlib import Path
D = Path(__file__).resolve().parents[1] / "rom/a10/android/device/nwd/k2001n"
KNOWN = {"boot", "system", "vendor", "data", "cache", "misc", "recovery", "frp", "nwdprivate"}

class AndroidDevtree(unittest.TestCase):
    def test_files_present(self):
        for n in ("BoardConfig.mk", "device.mk", "fstab.k2001n", "init.k2001n.rc", "manifest.xml", "hals/README.md"):
            self.assertTrue((D / n).is_file(), n)

    def test_boardconfig_arm32(self):
        t = (D / "BoardConfig.mk").read_text()
        self.assertIn("TARGET_ARCH := arm\n", t)
        self.assertNotIn("arm64", t)
        self.assertIn("TARGET_SCREEN_DENSITY := 160", t)

    def test_fstab_partitions_known(self):
        names = re.findall(r"/dev/block/by-name/(\w+)", (D / "fstab.k2001n").read_text())
        self.assertTrue(names)
        self.assertLessEqual(set(names), KNOWN)

    def test_device_mk_references_exist(self):
        t = (D / "device.mk").read_text()
        for src in re.findall(r"device/nwd/k2001n/(\S+?):", t):
            self.assertTrue((D / src).is_file(), src)

    def test_vehicle_stub_has_todo_no_protocol(self):
        t = (D / "hals/README.md").read_text()
        self.assertIn("TODO", t)
        self.assertIn("NAO inventar", t)
