"""Testes dos parsers da matriz de hardware/reaproveitamento (fixtures sintéticas, sem dados reais)."""
from __future__ import annotations

import hashlib
import struct
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

from toolkit.fwlib import apkcert, elfinfo  # noqa: E402


def _build_so(needed: list[str], soname: str, interp: str | None = None, big: bool = False) -> bytes:
    """ELF32 ARM mínimo (ET_DYN) com PT_LOAD + PT_DYNAMIC (+ PT_INTERP) e .dynstr via vaddr == offset."""
    e = ">" if big else "<"
    strtab = b"\x00" + b"".join(n.encode() + b"\x00" for n in needed) + soname.encode() + b"\x00"
    offs, pos = [], 1
    for n in needed:
        offs.append(pos)
        pos += len(n) + 1
    so_off = pos
    dyn = b"".join(struct.pack(e + "iI", 1, o) for o in offs)
    dyn += struct.pack(e + "iI", 14, so_off)           # DT_SONAME
    interp_b = (interp.encode() + b"\x00") if interp else b""
    n_ph = 2 + (1 if interp else 0)
    hdr_len = 52 + 32 * n_ph
    interp_off = hdr_len
    strtab_off = interp_off + len(interp_b)
    dyn_off = strtab_off + len(strtab)
    dyn += struct.pack(e + "iI", 5, strtab_off)        # DT_STRTAB (vaddr == offset neste fixture)
    dyn += struct.pack(e + "iI", 0, 0)
    total = dyn_off + len(dyn)
    ident = b"\x7fELF" + bytes([1, 2 if big else 1, 1]) + b"\x00" * 9
    head = ident + struct.pack(e + "HHIIIIIHHHHHH", 3, 40, 1, 0, 52, 0, 0, 52, 32, n_ph, 40, 0, 0)
    phs = struct.pack(e + "IIIIIIII", 1, 0, 0, 0, total, total, 5, 4)   # PT_LOAD cobrindo o arquivo todo
    if interp:
        phs += struct.pack(e + "IIIIIIII", 3, interp_off, interp_off, interp_off, len(interp_b), len(interp_b), 4, 1)
    phs += struct.pack(e + "IIIIIIII", 2, dyn_off, dyn_off, dyn_off, len(dyn), len(dyn), 6, 4)
    return head + phs + interp_b + strtab + dyn


def _build_ko(modinfo: dict[str, str], comment: str) -> bytes:
    """ELF32 ARM ET_REL com seções .modinfo, .comment e .shstrtab."""
    mi = b"".join(f"{k}={v}".encode() + b"\x00" for k, v in modinfo.items())
    cm = comment.encode() + b"\x00"
    shstr = b"\x00.modinfo\x00.comment\x00.shstrtab\x00"
    n_mi, n_cm, n_ss = 1, 10, 19
    body = mi + cm + shstr
    base = 52
    mi_off, cm_off, ss_off = base, base + len(mi), base + len(mi) + len(cm)
    sh_off = base + len(body)
    def sh(name, typ, off, size):
        return struct.pack("<IIIIIIIIII", name, typ, 0, 0, off, size, 0, 0, 1, 0)
    shs = sh(0, 0, 0, 0) + sh(n_mi, 1, mi_off, len(mi)) + sh(n_cm, 1, cm_off, len(cm)) + sh(n_ss, 3, ss_off, len(shstr))
    ident = b"\x7fELF" + bytes([1, 1, 1]) + b"\x00" * 9
    head = ident + struct.pack("<HHIIIIIHHHHHH", 1, 40, 1, 0, 0, sh_off, 0, 52, 0, 0, 40, 4, 3)
    return head + body + shs


def _der(tag: int, content: bytes) -> bytes:
    n = len(content)
    if n < 0x80:
        ln = bytes([n])
    else:
        b = n.to_bytes((n.bit_length() + 7) // 8, "big")
        ln = bytes([0x80 | len(b)]) + b
    return bytes([tag]) + ln + content


def _build_pkcs7() -> tuple[bytes, bytes]:
    """PKCS#7 SignedData sintético com 1 certificado X.509 sintético (não é um cert real)."""
    def name(cn: str, o: str) -> bytes:
        def rdn(oid_hex: str, val: str) -> bytes:
            return _der(0x31, _der(0x30, _der(0x06, bytes.fromhex(oid_hex)) + _der(0x0C, val.encode())))
        return _der(0x30, rdn("550403", cn) + rdn("55040a", o))
    sigalg = _der(0x30, _der(0x06, bytes.fromhex("2a864886f70d01010b")) + _der(0x05, b""))
    validity = _der(0x30, _der(0x17, b"200101000000Z") + _der(0x17, b"400101000000Z"))
    tbs = _der(0x30, _der(0xA0, _der(0x02, b"\x02")) + _der(0x02, b"\x01") + sigalg
               + name("Sintetico", "308OS-Teste") + validity + name("Sintetico", "308OS-Teste")
               + _der(0x30, b""))
    cert = _der(0x30, tbs + sigalg + _der(0x03, b"\x00" + b"\x11" * 16))
    signed = _der(0x30, _der(0x02, b"\x01") + _der(0x31, b"") + _der(0x30, _der(0x06, bytes.fromhex("2a864886f70d010701")))
                  + _der(0xA0, cert) + _der(0x31, b""))
    block = _der(0x30, _der(0x06, bytes.fromhex("2a864886f70d010702")) + _der(0xA0, signed))
    return block, cert


class TestElfInfo(unittest.TestCase):
    def test_shared_object_needed_soname_interp(self):
        info = elfinfo.parse(_build_so(["libc.so", "liblog.so", "libhardware.so"], "audio.primary.t3.so", "/system/bin/linker"))
        self.assertEqual((info["bits"], info["endian"], info["machine"], info["type"]), (32, "little", "arm", "dyn"))
        self.assertEqual(info["needed"], ["libc.so", "liblog.so", "libhardware.so"])
        self.assertEqual(info["soname"], "audio.primary.t3.so")
        self.assertEqual(info["interp"], "/system/bin/linker")

    def test_big_endian(self):
        info = elfinfo.parse(_build_so(["libm.so"], "x.so", big=True))
        self.assertEqual(info["endian"], "big")
        self.assertEqual(info["needed"], ["libm.so"])

    def test_kernel_module_modinfo_and_comment(self):
        ko = _build_ko({"license": "GPL", "vermagic": "3.10.65 SMP preempt mod_unload ARMv7 p2v8 ",
                        "depends": "xr829_core", "description": "teste", "parm": "debug:nivel"},
                       "GCC: (crosstool-NG linaro-1.13.1-2012.02-20120222 - Linaro GCC 2012.02) 4.6.3")
        info = elfinfo.parse(ko)
        self.assertEqual(info["type"], "rel")
        s = elfinfo.modinfo_summary(info)
        self.assertEqual(s["license"], "GPL")
        self.assertTrue(s["vermagic"].startswith("3.10.65"))
        self.assertEqual(s["depends"], ["xr829_core"])
        self.assertEqual(s["parm"], ["debug"])
        self.assertIn("Linaro GCC 2012.02", info["comment"][0])

    def test_not_elf_and_truncated(self):
        with self.assertRaises(elfinfo.ElfError):
            elfinfo.parse(b"MZ" + b"\x00" * 100)
        with self.assertRaises(elfinfo.ElfError):
            elfinfo.parse(b"\x7fELF\x01\x01")
        with tempfile.TemporaryDirectory() as td:
            p = Path(td) / "x.txt"
            p.write_text("nada")
            self.assertIsNone(elfinfo.parse_file(p))
            self.assertIsNone(elfinfo.parse_file(Path(td) / "ausente"))


class TestApkCert(unittest.TestCase):
    def test_pkcs7_fingerprint_and_subject(self):
        block, cert = _build_pkcs7()
        r = apkcert.parse_pkcs7_cert(block)
        self.assertEqual(r["sha256"], hashlib.sha256(cert).hexdigest())
        self.assertEqual(r["subject_cn"], "Sintetico")
        self.assertEqual(r["subject_o"], "308OS-Teste")
        self.assertTrue(r["self_signed"])

    def test_apk_cert_from_zip_and_missing_signature(self):
        block, cert = _build_pkcs7()
        with tempfile.TemporaryDirectory() as td:
            ok = Path(td) / "ok.apk"
            with zipfile.ZipFile(ok, "w") as z:
                z.writestr("AndroidManifest.xml", b"x")
                z.writestr("META-INF/CERT.RSA", block)
            self.assertEqual(apkcert.apk_cert(ok)["sha256"], hashlib.sha256(cert).hexdigest())
            nosig = Path(td) / "nosig.apk"
            with zipfile.ZipFile(nosig, "w") as z:
                z.writestr("AndroidManifest.xml", b"x")
            self.assertIsNone(apkcert.apk_cert(nosig))
            bad = Path(td) / "bad.apk"
            bad.write_bytes(b"nao e zip")
            self.assertIsNone(apkcert.apk_cert(bad))


if __name__ == "__main__":
    unittest.main()
