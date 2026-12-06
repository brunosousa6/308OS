"""Testes do laboratorio QEMU R40 (rom/a10/qemu): gerador de initramfs, parser do console, relatorio/comparacao e
build_poc --initramfs. Stdlib apenas; NAO exige QEMU nem BusyBox (usa ELF ARM sintetico e console de exemplo)."""
from __future__ import annotations

import gzip
import importlib.util
import json
import re
import struct
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
QDIR = ROOT / "rom" / "a10" / "qemu"
sys.path.insert(0, str(ROOT))
sys.path.insert(0, str(QDIR))


def _load(name: str, path: Path):
    spec = importlib.util.spec_from_file_location(name, path)
    mod = importlib.util.module_from_spec(spec)
    sys.modules[name] = mod
    spec.loader.exec_module(mod)
    return mod


mki = _load("mkinitramfs", QDIR / "mkinitramfs.py")
lab = _load("run_lab", QDIR / "run_lab.py")


def fake_busybox(machine: int = 40, size: int = 256) -> bytes:
    """ELF32 LE sintetico (so cabecalho valido) -- nao e um BusyBox real."""
    h = bytearray(size)
    h[:4] = b"\x7fELF"
    h[4], h[5], h[6] = 1, 1, 1
    struct.pack_into("<HH", h, 16, 2, machine)
    return bytes(h)


SAMPLE_CONSOLE = (
    "[    0.000000] Booting Linux on physical CPU 0x0\r\n"
    "[    2.053031] Run /init as init process\r\n"
    "@@308OS:BOOT_START\r\n"
    "@@308OS:uname:Linux (none) 6.12.120-dirty #1 SMP armv7l GNU/Linux\r\n"
    "@@308OS:cpu_count:4\r\n"
    "@@308OS:memtotal_kb:1023580\r\n"
    "@@308OS:iomem:40000000-7fffffff : System RAM\r\n"
    "@@308OS:iomem:  40008000-40ffffff : Kernel code\r\n"
    "[    2.9] ruido do kernel colado @@308OS:bus_device:platform:1c20000.pinctrl\r\n"
    "@@308OS:bus_device:platform:1c28000.serial\r\n"
    "@@308OS:bus_driver:platform:dw-apb-uart\r\n"
    "@@308OS:driver_bound:platform:dw-apb-uart:1c28000.serial\r\n"
    "@@308OS:interrupts: 38:   123   45   GIC  62 Level  1c28000.serial\r\n"
    "@@308OS:dmesg_problem:[    1.818109] mmc0: Failed to initialize a non-removable card\r\n"
    "@@308OS:dmesg_lines:259\r\n"
    "@@308OS:dmesg_problems:1\r\n"
    "linha sem marcador\r\n"
    "@@308OS:chave com espaco:ignorada\r\n"
    "@@308OS:BOOT_OK\r\n"
    "[    6.172248] reboot: Power down\r\n"
)


class InitramfsTests(unittest.TestCase):
    def setUp(self):
        self.blob = mki.build_initramfs(fake_busybox())
        self.raw = gzip.decompress(self.blob)
        self.ents = {e["name"]: e for e in mki.parse_cpio_newc(self.raw)}

    def test_estrutura_cpio(self):
        self.assertEqual(self.blob[:2], b"\x1f\x8b")
        self.assertEqual(self.raw[:6], b"070701")
        self.assertEqual(len(self.raw) % 4, 0)
        for n in ("init", "bin/busybox", "bin/sh", "dev/console", "dev/null", "proc", "sys", "tmp", "dev"):
            self.assertIn(n, self.ents)
        self.assertEqual(self.raw.count(b"TRAILER!!!"), 1)
        self.assertTrue(all(e["uid"] == 0 and e["gid"] == 0 and e["mtime"] == 0 for e in self.ents.values()))

    def test_init_executavel_e_shebang(self):
        init = self.ents["init"]
        self.assertEqual(init["mode"], 0o100755)
        self.assertTrue(init["data"].startswith(b"#!/bin/busybox sh\n"))
        self.assertEqual(self.ents["bin/busybox"]["mode"], 0o100755)

    def test_nos_e_symlinks(self):
        self.assertEqual(self.ents["dev/console"]["mode"], 0o020600)
        self.assertEqual(self.ents["dev/console"]["rdev"], (5, 1))
        self.assertEqual(self.ents["dev/null"]["rdev"], (1, 3))
        self.assertEqual(self.ents["bin/sh"]["mode"], 0o120777)
        self.assertEqual(self.ents["bin/sh"]["data"], b"busybox")
        self.assertEqual(self.ents["tmp"]["mode"], 0o041777)

    def test_deterministico(self):
        self.assertEqual(self.blob, mki.build_initramfs(fake_busybox()))

    def test_recusa_busybox_invalido(self):
        for bad in (b"#!/bin/sh\n" + b"x" * 100, fake_busybox(machine=62), fake_busybox()[:10]):
            with self.assertRaises(mki.InitramfsError):
                mki.build_initramfs(bad)
        e = bytearray(fake_busybox())
        e[4] = 2   # ELF64
        with self.assertRaises(mki.InitramfsError):
            mki.build_initramfs(bytes(e))

    def test_init_so_monta_pseudo_fs(self):
        src = mki.INIT_SCRIPT
        types = re.findall(r"^\s*mount\b.*?-t\s+(\S+)", src, re.M)
        self.assertGreaterEqual(len(types), 4)
        self.assertEqual(set(types), {"proc", "sysfs", "devtmpfs", "tmpfs"})
        for ln in src.splitlines():
            if re.match(r"^\s*mount\b", ln):
                self.assertNotRegex(ln, r"-o\s*\S*\brw\b|remount|/dev/(mmcblk|sd|mtd|nand|block)")

    def test_init_nao_toca_bloco_nem_escreve_em_armazenamento(self):
        src = mki.INIT_SCRIPT
        for bad in ("mmcblk", "/dev/sd", "/dev/mtd", "/dev/nand", "/dev/block", "remount", "mkfs", "fsck", "losetup", "flash", "erase", "of=",
                    "switch_root", "pivot_root", "chroot"):
            self.assertNotIn(bad, src, bad)
        self.assertNotRegex(src, r"(^|[;&|\s])dd\s")
        # unico redirecionamento de escrita para /proc/sys (printk) e /dev/null; fora isso so stdout (marcadores)
        for ln in src.splitlines():
            for tgt in re.findall(r">>?\s*(/\S+)", ln):
                self.assertIn(tgt, ("/dev/null", "/proc/sys/kernel/printk"), ln)

    def test_init_termina_com_boot_ok_e_poweroff(self):
        lines = mki.INIT_SCRIPT.splitlines()
        i_ok = next(i for i, ln in enumerate(lines) if 'echo "$M:BOOT_OK"' in ln)
        i_off = next(i for i, ln in enumerate(lines) if ln.strip() == "poweroff -f")
        self.assertLess(i_ok, i_off)
        self.assertEqual(mki.MARK, "@@308OS")
        self.assertIn('M="@@308OS"', mki.INIT_SCRIPT)
        for key in ("uname", "cpuinfo", "meminfo", "iomem", "interrupts", "bus_device", "bus_driver", "driver_bound", "dmesg_"):
            self.assertIn(key, mki.INIT_SCRIPT)

    def test_applets_usados_existem_como_link(self):
        used = {"mount", "uname", "grep", "cut", "tr", "head", "ls", "wc", "dmesg", "poweroff", "sleep", "sync", "echo"}
        builtin = {"echo"}
        self.assertTrue((used - builtin) <= set(mki.APPLETS), (used - builtin) - set(mki.APPLETS))

    def test_check_gzip_cpio(self):
        mki.check_gzip_cpio(self.blob)
        with self.assertRaises(mki.InitramfsError):
            mki.check_gzip_cpio(b"nao-gzip")
        with self.assertRaises(mki.InitramfsError):
            mki.check_gzip_cpio(gzip.compress(b"texto qualquer"))
        sem_init = gzip.compress(mki.cpio_newc([{"name": "x", "mode": 0o100644, "data": b"1"}]))
        with self.assertRaises(mki.InitramfsError):
            mki.check_gzip_cpio(sem_init)

    def test_cpio_roundtrip(self):
        ents = [{"name": "a", "mode": 0o100644, "data": b"12345"}, {"name": "d", "mode": 0o040755, "nlink": 2},
                {"name": "n", "mode": 0o020600, "rdev": (5, 1)}]
        out = mki.parse_cpio_newc(mki.cpio_newc(ents))
        self.assertEqual([e["name"] for e in out], ["a", "d", "n"])
        self.assertEqual(out[0]["data"], b"12345")
        self.assertEqual(out[2]["rdev"], (5, 1))


class ConsoleParserTests(unittest.TestCase):
    def test_parse_marcadores(self):
        p = lab.parse_console(SAMPLE_CONSOLE)
        m = p["markers"]
        self.assertTrue(p["boot_start"] and p["boot_ok"])
        self.assertEqual(m["cpu_count"], ["4"])
        self.assertEqual(m["uname"][0].split()[0], "Linux")
        self.assertEqual(m["BOOT_OK"], [""])
        self.assertEqual(len(m["iomem"]), 2)
        self.assertNotIn("chave com espaco", m)
        self.assertNotIn("\r", "".join(v for vs in m.values() for v in vs))

    def test_marcador_colado_em_ruido_do_kernel(self):
        m = lab.parse_console(SAMPLE_CONSOLE)["markers"]
        self.assertEqual(m["bus_device"], ["platform:1c20000.pinctrl", "platform:1c28000.serial"])

    def test_sem_boot_ok(self):
        p = lab.parse_console("@@308OS:BOOT_START\n@@308OS:uname:x\nKernel panic - not syncing\n")
        self.assertTrue(p["boot_start"])
        self.assertFalse(p["boot_ok"])
        self.assertEqual(lab.parse_console("")["marker_lines"], 0)

    def test_resumo(self):
        s = lab.summarize(lab.parse_console(SAMPLE_CONSOLE)["markers"])
        self.assertEqual((s["cpu_count"], s["memtotal_kb"], s["bus_devices"], s["bus_drivers"], s["drivers_bound"]), (4, 1023580, 2, 1, 1))
        self.assertEqual(s["iomem_system_ram"], ["40000000-7fffffff : System RAM"])
        self.assertEqual(s["dmesg_problems"], 1)


class ReportTests(unittest.TestCase):
    def _report(self, text: str, label: str) -> dict:
        p = lab.parse_console(text)
        return {"label": label, "boot_ok": p["boot_ok"], "markers": p["markers"], "summary": lab.summarize(p["markers"]), "run": {}}

    def test_argv_e_lista_sem_disco_nem_rede(self):
        a = lab.build_argv("C:/Program Files/qemu/q.exe", kernel="C:/x y/zImage", console="out/c.log", ram="1G", dtb="d.dtb",
                           initrd="i.gz", append="a b")
        self.assertIsInstance(a, list)
        self.assertEqual(a[:5], ["C:/Program Files/qemu/q.exe", "-M", "bpim2u", "-m", "1G"])
        self.assertIn("C:/x y/zImage", a)
        for flag in ("-nic", "-no-reboot", "-display"):
            self.assertIn(flag, a)
        for forbidden in ("-drive", "-hda", "-sd", "-mtdblock", "-pflash", "-usb", "-netdev"):
            self.assertNotIn(forbidden, a)
        b = lab.build_argv("q", kernel="k", console="c", ram="1G", loader=("r.gz", 0x43000000))
        self.assertIn("loader,file=r.gz,addr=0x43000000,force-raw=on", b)

    def test_comparacao_identica_e_diferente(self):
        a = self._report(SAMPLE_CONSOLE, "a")
        same = self._report(SAMPLE_CONSOLE.replace("[    1.818109]", "[    9.999999]").replace("123   45", "999   77"), "b")
        c = lab.compare_reports(a, same)
        self.assertTrue(c["identical"], c["differences"])   # timestamps e contagens de IRQ nao contam
        diff = self._report(SAMPLE_CONSOLE.replace("cpu_count:4", "cpu_count:1")
                            .replace("@@308OS:bus_device:platform:1c28000.serial\r\n", "@@308OS:bus_device:platform:1c28400.serial\r\n"), "c")
        c2 = lab.compare_reports(a, diff)
        self.assertFalse(c2["identical"])
        self.assertEqual(c2["differences"]["scalars"]["cpu_count"], {"a": 4, "b": 1})
        self.assertEqual(c2["differences"]["sets"]["bus_device"]["only_a"], ["platform:1c28000.serial"])
        self.assertEqual(c2["differences"]["sets"]["bus_device"]["only_b"], ["platform:1c28400.serial"])
        self.assertIn("Identicas", lab.render_compare_md(c2))
        c3 = lab.compare_reports(a, self._report("@@308OS:BOOT_START\n", "d"))
        self.assertIn("boot_ok", c3["differences"]["scalars"])

    def test_make_report_e_md(self):
        with tempfile.TemporaryDirectory() as td:
            con = Path(td) / "c.log"
            con.write_text(SAMPLE_CONSOLE, encoding="utf-8")
            k = Path(td) / "k"
            k.write_bytes(b"k")
            rep = lab.make_report("t", "direct-kernel", "1G", ["q"], {"how": "qemu_saiu_sozinho", "returncode": 0, "duration_s": 1.0,
                                                                         "boot_ok_after_s": 0.5, "qemu_stderr": ""},
                                  con, {"kernel": lab.art(k)}, Path(sys.executable))
            self.assertTrue(rep["simulated"] and rep["emulator_only"] and rep["boot_ok"])
            self.assertIn("NAO validado no carro", rep["classification"])
            self.assertEqual(rep["console"]["marker_lines"], 15)
            md = lab.render_md(rep)
            self.assertIn("BOOT_OK: SIM", md)
            json.dumps(rep)

    def test_parse_ram(self):
        self.assertEqual(lab.parse_ram("1G"), 1 << 30)
        self.assertEqual(lab.parse_ram("512M"), 512 << 20)
        with self.assertRaises(SystemExit):
            lab.parse_ram("1.5G")

    def _bootimg(self, mem):
        from test_toolkit import _fdt, _zimage
        from toolkit.fwlib import bootchain as bc
        dtb = _fdt({"compatible": b"allwinner,sun8i-r40\0", "memory": mem, "chosen": {}})
        rd = mki.build_initramfs(fake_busybox())
        return bc.build_bootimg(_zimage(dtb=dtb), rd, kernel_addr=0x42000000, ramdisk_addr=0x43000000), rd

    def test_extract_bootimg_ajusta_memoria_so_na_copia(self):
        img, rd = self._bootimg((0x40000000, 0x80000000))
        with tempfile.TemporaryDirectory() as td:
            info = lab.extract_bootimg(img, Path(td), 1 << 30)
            k = info["kernel_file"].read_bytes()
            self.assertIn(bytes.fromhex("4000000040000000"), k)
            self.assertNotIn(bytes.fromhex("4000000080000000"), k)
            self.assertEqual(info["ramdisk_file"].read_bytes(), rd)
            self.assertEqual(info["ramdisk_addr"], 0x43000000)
            self.assertEqual(info["kernel_addr_in_header"], 0x42000000)
            self.assertIn("0x40000000", info["dtb_patch"]["memory_reg"])
        self.assertIn(bytes.fromhex("4000000080000000"), img)   # imagem original intacta

    def test_extract_bootimg_sem_padrao_nao_ajusta(self):
        img, _ = self._bootimg((0x40000000, 0x40000000))
        with tempfile.TemporaryDirectory() as td:
            info = lab.extract_bootimg(img, Path(td), 1 << 30)
            self.assertIn("nao ajustado", info["dtb_patch"]["memory_reg"])


class BuildPocInitramfsTests(unittest.TestCase):
    def test_build_poc_com_initramfs(self):
        from test_toolkit import _fdt, _zimage
        from toolkit.fwlib import bootchain as bc
        poc = _load("build_poc", ROOT / "rom" / "a10" / "bootchain" / "build_poc.py")
        dtb = _fdt({"compatible": b"allwinner,sun8i-r40\0", "memory": (0x40000000, 0x80000000), "chosen": {}})
        with tempfile.TemporaryDirectory() as td:
            t = Path(td)
            (t / "z").write_bytes(_zimage())
            (t / "d").write_bytes(dtb)
            (t / "r.gz").write_bytes(mki.build_initramfs(fake_busybox()))
            out = t / "boot.img"
            old = sys.argv
            sys.argv = ["build_poc", "--zimage", str(t / "z"), "--dtb", str(t / "d"), "--initramfs", str(t / "r.gz"), "--out", str(out)]
            try:
                rc = poc.main()
            finally:
                sys.argv = old
            self.assertEqual(rc, 0)
            img = out.read_bytes()
            h = bc.parse_android(img)
            rd = img[h["ramdisk_off"]:h["ramdisk_off"] + h["ramdisk_size"]]
            self.assertEqual(rd, (t / "r.gz").read_bytes())
            mki.check_gzip_cpio(rd)
            r = bc.verify_bootimg(img)
            self.assertTrue(r["ok"], r["findings"])
            # initramfs invalido e recusado antes de gerar imagem
            (t / "bad.gz").write_bytes(b"nao e gzip")
            sys.argv = ["build_poc", "--zimage", str(t / "z"), "--dtb", str(t / "d"), "--initramfs", str(t / "bad.gz"), "--out", str(t / "o2.img")]
            try:
                self.assertEqual(poc.main(), 2)
            finally:
                sys.argv = old
            self.assertFalse((t / "o2.img").exists())

    def test_init_e_initramfs_sao_exclusivos(self):
        poc = _load("build_poc2", ROOT / "rom" / "a10" / "bootchain" / "build_poc.py")
        old = sys.argv
        sys.argv = ["build_poc", "--zimage", "z", "--dtb", "d", "--init", "i", "--initramfs", "r", "--out", "o"]
        try:
            with self.assertRaises(SystemExit):
                poc.main()
        finally:
            sys.argv = old


if __name__ == "__main__":
    unittest.main()
