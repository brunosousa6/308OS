"""B3 — parsers de imagem (boot v0-v2, ext4 raw/sparse, Android sparse, IMAGEWTY) e guarda de caminho de saída.

Tudo com fixtures ARTIFICIAIS geradas em tempo de teste (toolkit.fwlib.fixtures ou bytes montados aqui por struct direto).
Nenhuma imagem real, nenhum dispositivo, nenhum ADB.
"""
from __future__ import annotations

import collections
import hashlib
import os
import struct
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from toolkit import rombuilder as rb  # noqa: E402
from toolkit.fwlib import awimage, bootimg, ext4, fixtures, lab, pathguard, sparse  # noqa: E402
from toolkit.fwlib.pathguard import PathGuardError  # noqa: E402

DU = collections.namedtuple("DU", "total used free")


def sha(b: bytes) -> str:
    return hashlib.sha256(b).hexdigest()


class Tmp(unittest.TestCase):
    def setUp(self):
        self._t = tempfile.TemporaryDirectory(prefix="308-imglab-")
        self.tmp = Path(self._t.name)
        self.addCleanup(self._t.cleanup)

    def w(self, name: str, data: bytes) -> Path:
        p = self.tmp / name
        p.write_bytes(data)
        return p


# ------------------------------------------------------------------ boot v0-v2
class TestBootImage(Tmp):
    def test_v0_offsets_sizes_and_layout(self):
        data = fixtures.build_bootimg(0)
        h = bootimg.parse_header(data)
        self.assertEqual((h["kernel_size"], h["ramdisk_size"], h["second_size"], h["page_size"]), (5000, 3000, 0, 2048))
        comps, end = bootimg.layout(data, h)
        # kernel 5000 B -> 3 páginas (6144); ramdisk começa em 2048 + 6144
        self.assertEqual(comps[:2], [("kernel", 2048, 5000), ("ramdisk", 8192, 3000)])
        self.assertEqual(end, 8192 + 4096)
        self.assertEqual(len(data), end)

    def test_checksum_id_detects_content_change(self):
        data = fixtures.build_bootimg(0)
        p = self.w("boot.img", data)
        self.assertTrue(bootimg.inspect(p)["id_matches_content"])
        bad = bytearray(data)
        bad[8192 + 10] ^= 0xFF                     # 1 byte do ramdisk
        info = bootimg.inspect(self.w("bad.img", bytes(bad)))
        self.assertFalse(info["id_matches_content"])
        self.assertNotEqual(info["components"]["ramdisk"]["sha256"], bootimg.inspect(p)["components"]["ramdisk"]["sha256"])
        self.assertEqual(info["components"]["kernel"]["sha256"], bootimg.inspect(p)["components"]["kernel"]["sha256"])

    def test_unpack_pack_roundtrip_is_byte_identical_v0_v1_v2(self):
        for v in (0, 1, 2):
            src = self.w(f"b{v}.img", fixtures.build_bootimg(v, tail=b"SIGNATURE" if v == 2 else b""))
            h = bootimg.unpack(src, self.tmp / f"x{v}")
            self.assertEqual(h["header_version"], v)
            bootimg.repack(self.tmp / f"x{v}", self.tmp / f"r{v}.img")
            self.assertEqual((self.tmp / f"r{v}.img").read_bytes(), src.read_bytes(), f"v{v}")

    def test_modified_ramdisk_changes_only_ramdisk(self):
        src = self.w("b.img", fixtures.build_bootimg(0))
        bootimg.unpack(src, self.tmp / "x")
        (self.tmp / "x" / "ramdisk").write_bytes(fixtures.blob("novo", 3300))
        bootimg.repack(self.tmp / "x", self.tmp / "m.img")
        a, b = bootimg.inspect(src), bootimg.inspect(self.tmp / "m.img")
        self.assertEqual(a["components"]["kernel"], b["components"]["kernel"])
        self.assertNotEqual(a["components"]["ramdisk"], b["components"]["ramdisk"])
        self.assertEqual(b["components"]["ramdisk"]["size"], 3300)
        self.assertFalse(b["id_matches_content"])      # repack preserva o id original: não bate mais com o conteúdo

    def test_corrupted_header(self):
        good = fixtures.build_bootimg(0)
        with self.assertRaises(ValueError):
            bootimg.parse_header(b"ANDROIX!" + good[8:])
        for page, label in ((0, "zero"), (3000, "não potência de 2"), (1 << 24, "enorme"), (512, "menor que o cabeçalho")):
            bad = bytearray(good)
            struct.pack_into("<I", bad, 36, page)
            with self.assertRaises(ValueError, msg=label):
                bootimg.parse_header(bytes(bad))
        bad = bytearray(good)
        struct.pack_into("<I", bad, 40, 3)         # header_version 3: não suportado
        with self.assertRaises(ValueError):
            bootimg.parse_header(bytes(bad))

    def test_truncation_never_leaks_struct_error(self):
        data = fixtures.build_bootimg(0)
        content_end = 8192 + 3000                  # fim do conteúdo; só o preenchimento final pode faltar
        for cut in sorted({0, 1, 7, 8, 100, 1631, 1632, 2047, 2048, 2049, 5000, 8191, 8192, 10000, content_end - 1}):
            p = self.w("t.img", data[:cut])
            with self.assertRaises(ValueError, msg=f"corte {cut}"):
                bootimg.inspect(p)
            with self.assertRaises(ValueError, msg=f"corte {cut}"):
                bootimg.unpack(p, self.tmp / f"o{cut}")
            self.assertFalse((self.tmp / f"o{cut}").exists(), "nada criado quando a imagem é inválida")
        bootimg.inspect(self.w("ok.img", data[:content_end]))   # só sem padding final: aceito

    def test_v1_v2_truncated_extended_header(self):
        data = fixtures.build_bootimg(2)
        for cut in (1632, 1640, 1647, 1655, 1659):
            with self.assertRaises(ValueError, msg=cut):
                bootimg.parse_header(data[:cut])

    def test_payload_outside_limits(self):
        data = bytearray(fixtures.build_bootimg(0))
        struct.pack_into("<I", data, 8, 10 ** 8)   # kernel_size gigante
        p = self.w("b.img", bytes(data))
        with self.assertRaisesRegex(ValueError, "fora dos limites"):
            bootimg.inspect(p)
        with self.assertRaisesRegex(ValueError, "fora dos limites"):
            bootimg.unpack(p, self.tmp / "x")
        self.assertFalse((self.tmp / "x").exists())

    def test_repack_rejects_bad_page_in_json(self):
        src = self.w("b.img", fixtures.build_bootimg(0))
        bootimg.unpack(src, self.tmp / "x")
        meta = (self.tmp / "x" / "bootimg.json").read_text(encoding="utf-8").replace('"page_size": 2048', '"page_size": 0')
        (self.tmp / "x" / "bootimg.json").write_text(meta, encoding="utf-8")
        with self.assertRaises(ValueError):
            bootimg.repack(self.tmp / "x", self.tmp / "r.img")


# ------------------------------------------------------------------ Android sparse
def sparse_bytes(chunks, blk=4096, total_blks=None, fh=28, ch=12, major=1, nchunks=None):
    total = total_blks if total_blks is not None else sum(c[1] for c in chunks if c[0] != 0xCAC4)
    out = struct.pack("<IHHHHIIII", 0xED26FF3A, major, 0, fh, ch, blk, total, len(chunks) if nchunks is None else nchunks, 0)
    for t, n, payload, *tot in chunks:
        out += struct.pack("<HHII", t, 0, n, tot[0] if tot else 12 + len(payload)) + payload
    return out


class TestSparse(Tmp):
    def setUp(self):
        super().setUp()
        self.sp, self.raw = fixtures.build_sparse()

    def test_scan_offsets_and_blocks(self):
        info = sparse.scan(self.w("s.img", self.sp))
        self.assertEqual((info["blk_sz"], info["total_blks"], info["raw_size"], info["total_chunks"]), (4096, 5, 20480, 4))
        self.assertEqual([c["raw_offset"] for c in info["chunks"]], [0, 4096, 12288, 16384])
        self.assertEqual([c["type"] for c in info["chunks"]], [0xCAC1, 0xCAC2, 0xCAC3, 0xCAC1])
        self.assertEqual(info["trailing_bytes"], 0)
        self.assertFalse(info["crc_verified"])            # CRC32 de libsparse: não verificado (declarado)

    def test_sparse_to_raw_matches_independent_raw_and_checksum(self):
        s = self.w("s.img", self.sp)
        h = sparse.sparse_to_raw(s, self.tmp / "o.raw")
        self.assertEqual(h["raw_size"], len(self.raw))
        self.assertEqual(sha((self.tmp / "o.raw").read_bytes()), sha(self.raw))

    def test_roundtrip_raw_sparse_raw(self):
        raw = (fixtures.blob("a", 4096) + bytes(8192) + b"\x11\x22\x33\x44" * 1024 * 3 + fixtures.blob("b", 4096) + bytes(4096))
        r = self.w("in.raw", raw)
        sparse.raw_to_sparse(r, self.tmp / "m.sparse")
        sparse.sparse_to_raw(self.tmp / "m.sparse", self.tmp / "out.raw")
        self.assertEqual((self.tmp / "out.raw").read_bytes(), raw)
        self.assertLess((self.tmp / "m.sparse").stat().st_size, len(raw))

    def test_read_logical_across_chunks(self):
        s = self.w("s.img", self.sp)
        for off, n in ((0, 10), (4090, 20), (4096 + 2, 4098), (12280, 30), (16384, 4096), (0, len(self.raw)), (4097, 3)):
            self.assertEqual(sparse.read_logical(s, off, n), self.raw[off:off + n], (off, n))
        with self.assertRaises(sparse.SparseError):
            sparse.read_logical(s, len(self.raw) - 1, 2)

    def test_corrupted_header(self):
        r1 = (0xCAC1, 1, bytes(4096))
        cases = {
            "magic": b"\x00" + self.sp[1:],
            "major": sparse_bytes([r1], major=2),
            "blk_sz 0": sparse_bytes([r1], blk=0),
            "blk_sz não múltiplo de 4": sparse_bytes([(0xCAC1, 1, bytes(6))], blk=6),
            "file_hdr_sz < 28": sparse_bytes([r1], fh=20),
            "chunk_hdr_sz < 12": sparse_bytes([r1], ch=8),
        }
        for label, data in cases.items():
            with self.assertRaises(sparse.SparseError, msg=label):
                sparse.scan(self.w("c.img", data))

    def test_chunk_inconsistencies(self):
        blk = 4096
        cases = {
            "RAW com tamanho diferente": sparse_bytes([(0xCAC1, 2, bytes(blk))], total_blks=2),
            "FILL com corpo 8": sparse_bytes([(0xCAC2, 1, bytes(8))], total_blks=1),
            "DONT_CARE com corpo": sparse_bytes([(0xCAC3, 1, bytes(4))], total_blks=1),
            "CRC32 com corpo 8": sparse_bytes([(0xCAC4, 0, bytes(8))], total_blks=0),
            "tipo desconhecido": sparse_bytes([(0xCAC9, 1, b"")], total_blks=1),
            "total_blks diverge da soma": sparse_bytes([(0xCAC3, 1, b"")], total_blks=7),
            "total_sz < chunk_hdr_sz": sparse_bytes([(0xCAC3, 1, b"", 4)], total_blks=1),
            "corpo fora do arquivo": sparse_bytes([(0xCAC1, 1, bytes(10), 12 + blk)], total_blks=1),
            "mais chunks declarados que presentes": sparse_bytes([(0xCAC3, 1, b"")], total_blks=1, nchunks=2),
        }
        for label, data in cases.items():
            with self.assertRaises(sparse.SparseError, msg=label):
                sparse.scan(self.w("c.img", data))

    def test_truncation_every_cut_raises_valueerror(self):
        for cut in list(range(0, 90)) + list(range(90, len(self.sp), 97)) + [len(self.sp) - 1]:
            with self.assertRaises(ValueError, msg=f"corte {cut}"):     # nunca struct.error
                sparse.scan(self.w("t.img", self.sp[:cut]))

    def test_failed_conversion_leaves_no_output(self):
        s = self.w("t.img", self.sp[:-100])
        with self.assertRaises(sparse.SparseError):
            sparse.sparse_to_raw(s, self.tmp / "o.raw")
        self.assertFalse((self.tmp / "o.raw").exists())

    def test_huge_declared_size_refused_before_writing(self):
        data = sparse_bytes([(0xCAC3, 0xFFFFFFF0, b"")], blk=4096, total_blks=0xFFFFFFF0)   # ~16 TiB de DONT_CARE
        s = self.w("big.img", data)
        with self.assertRaises(PathGuardError) as cm:
            sparse.sparse_to_raw(s, self.tmp / "o.raw")
        self.assertEqual(cm.exception.code, "no-space")
        self.assertFalse((self.tmp / "o.raw").exists())

    def test_input_hash_checked_by_producers(self):
        s = self.w("s.img", self.sp)
        good, bad = sha(self.sp), sha(b"outro")
        sparse.sparse_to_raw(s, self.tmp / "ok.raw", input_sha256=good)
        with self.assertRaises(PathGuardError) as cm:
            sparse.sparse_to_raw(s, self.tmp / "no.raw", input_sha256=bad)
        self.assertEqual(cm.exception.code, "input-hash")
        self.assertFalse((self.tmp / "no.raw").exists())
        b = self.w("b.img", fixtures.build_bootimg(0))
        with self.assertRaises(PathGuardError):
            bootimg.unpack(b, self.tmp / "xb", input_sha256=bad)
        self.assertFalse((self.tmp / "xb").exists())
        bootimg.unpack(b, self.tmp / "xb", input_sha256=sha(b.read_bytes()))
        raw = self.w("r.raw", bytes(8192))
        with self.assertRaises(PathGuardError):
            sparse.raw_to_sparse(raw, self.tmp / "o.sp", input_sha256=bad)
        w = self.tmp / "w.img"
        fixtures.build_imagewty(w)
        with self.assertRaises(PathGuardError):
            awimage.extract(w, self.tmp / "xw", input_sha256=bad)
        self.assertFalse((self.tmp / "xw").exists())

    def test_raw_to_sparse_rejects_bad_block_size(self):
        r = self.w("r.raw", bytes(4096))
        for blk in (0, 6, -4):
            with self.assertRaises(sparse.SparseError):
                sparse.raw_to_sparse(r, self.tmp / "o.sp", blk)


# ------------------------------------------------------------------ ext4
class TestExt4(Tmp):
    def test_superblock_fields_raw(self):
        r = ext4.read_superblock(self.w("e.img", fixtures.build_ext4_stub()))
        self.assertEqual((r["block_size"], r["blocks"], r["container"], r["truncated"], r["volume_name"]), (4096, 4, "raw", False, "lab-stub"))
        self.assertTrue(r["has_journal"] and r["extents"])

    def test_truncated_copy_is_flagged_and_short_file_refused(self):
        stub = fixtures.build_ext4_stub()
        self.assertTrue(ext4.read_superblock(self.w("t.img", stub[:8192]))["truncated"])
        for cut in (0, 100, 1024, 1500, 2047):
            with self.assertRaises(ValueError, msg=cut):
                ext4.read_superblock(self.w("s.img", stub[:cut]))

    def test_corrupt_superblock(self):
        stub = bytearray(fixtures.build_ext4_stub())
        bad = bytearray(stub); bad[1024 + 56] = 0
        with self.assertRaises(ValueError):
            ext4.read_superblock(self.w("m.img", bytes(bad)))
        bad = bytearray(stub); struct.pack_into("<I", bad, 1024 + 24, 7)       # log_block_size 7
        with self.assertRaisesRegex(ValueError, "log_block_size"):
            ext4.read_superblock(self.w("l.img", bytes(bad)))
        bad = bytearray(stub); struct.pack_into("<I", bad, 1024 + 4, 0)        # 0 blocos
        with self.assertRaises(ValueError):
            ext4.read_superblock(self.w("z.img", bytes(bad)))

    def test_sparse_container_without_converting_everything(self):
        stub = fixtures.build_ext4_stub()
        raw = self.w("e.raw", stub)
        sparse.raw_to_sparse(raw, self.tmp / "e.sparse")
        a, b = ext4.read_superblock(raw), ext4.read_superblock(self.tmp / "e.sparse")
        self.assertEqual(b["container"], "sparse")
        self.assertEqual({k: v for k, v in a.items() if k not in ("container",)}, {k: v for k, v in b.items() if k not in ("container",)})
        sp = (self.tmp / "e.sparse").read_bytes()
        with self.assertRaises(ValueError):                                   # sparse truncada
            ext4.read_superblock(self.w("cut.sparse", sp[:-50]))

    def test_crc32c_known_vector_and_superblock_checksum_detection(self):
        self.assertEqual(ext4.crc32c(b"123456789") ^ 0xFFFFFFFF, 0xE3069283)  # vetor padrão CRC-32C
        stub = bytearray(fixtures.build_ext4_stub())
        struct.pack_into("<III", stub, 1024 + 92, 0x4 | 0x20, 0x2 | 0x40, 0x1 | 0x2 | 0x400)   # liga metadata_csum
        struct.pack_into("<I", stub, 1024 + 0x3FC, ext4.crc32c(bytes(stub[1024:1024 + 0x3FC])))
        self.assertTrue(ext4.read_superblock(self.w("c.img", bytes(stub)))["superblock_csum"]["ok"])
        stub[1024 + 130] ^= 1
        r = ext4.read_superblock(self.w("c2.img", bytes(stub)))
        self.assertFalse(r["superblock_csum"]["ok"])
        self.assertIn("provável", r["superblock_csum"]["status"])             # algoritmo não verificado em imagem real


# ------------------------------------------------------------------ IMAGEWTY
class TestImageWty(Tmp):
    def setUp(self):
        super().setUp()
        self.p = self.tmp / "a.img"
        self.data = fixtures.build_imagewty(self.p)

    def test_parse_offsets_sizes(self):
        info = awimage.parse(self.p)
        self.assertEqual((info["num_files"], info["table_end"], info["image_size_matches_file"]), (3, 1024 + 3 * 1024, True))
        self.assertEqual([f["filename"] for f in info["files"]], ["BOOT_00000000.fex", "SYSTEM_000000.fex", "SYS_CONFIG100000.fex"])
        for f in info["files"]:
            self.assertGreaterEqual(f["offset"], info["table_end"])
            self.assertLessEqual(f["offset"] + f["stored_length"], len(self.data))
        self.assertEqual(info["files"][0]["offset"], 4096)
        self.assertEqual(info["files"][2]["original_length"], len(b"[lab]\nfixture=1\n"))

    def test_extract_roundtrip_with_checksums(self):
        out = awimage.extract(self.p, self.tmp / "x")
        self.assertEqual([e["status"] for e in out], ["ok"] * 3)
        for e in out:
            got = (self.tmp / "x" / e["extracted_as"]).read_bytes()
            self.assertEqual(sha(got), e["sha256"])
            self.assertEqual(self.data[e["offset"]:e["offset"] + e["original_length"]], got)
        self.assertEqual((self.tmp / "x" / "SYS_CONFIG100000").read_bytes(), b"[lab]\nfixture=1\n")

    def test_image_size_field_mismatch_reported(self):
        info = awimage.parse(self.w("j.img", self.data + b"junk"))
        self.assertFalse(info["image_size_matches_file"])

    def test_corrupted_header_and_truncation(self):
        bad = bytearray(self.data); bad[:8] = b"IMAGEWTX"
        self.assertTrue(awimage.parse(self.w("m.img", bytes(bad)))["encrypted"])    # sem magic: tratado como criptografada
        with self.assertRaises(ValueError):
            awimage.extract(self.tmp / "m.img", self.tmp / "o")
        for cut in (0, 1, 8, 500, 1023):
            with self.assertRaises(ValueError, msg=cut):
                awimage.parse(self.w("t.img", self.data[:cut]))
        for cut in (1024, 1500, 2048, 3000, 4095):                                   # tabela de 3 entradas termina em 4096
            with self.assertRaises(ValueError, msg=cut):
                awimage.parse(self.w("t.img", self.data[:cut]))
        self.assertFalse((self.tmp / "o").exists())

    def test_payload_cut_inside_data_marks_out_of_bounds(self):
        cut = self.w("c.img", self.data[:4096 + 100])      # tabela intacta, conteúdo truncado
        out = awimage.extract(cut, self.tmp / "x")
        self.assertEqual([e["status"] for e in out], ["fora-dos-limites"] * 3)
        self.assertEqual(list((self.tmp / "x").iterdir()), [])

    def test_entry_offset_out_of_bounds_and_overlapping_table(self):
        info = awimage.parse(self.p)
        bad = bytearray(self.data)
        struct.pack_into("<I", bad, 1024 + 32 + 12, len(self.data) + 100)           # offset da 1ª entrada (layout v1: +32 unk,+36 stored,+40 orig,+44 offset)
        struct.pack_into("<I", bad, 1024 + 32 + 12 + 1024 * 1, 0)                   # 2ª: offset 0 (dentro do cabeçalho)
        out = awimage.extract(self.w("o.img", bytes(bad)), self.tmp / "x")
        self.assertEqual(info["num_files"], 3)
        self.assertEqual([e["status"] for e in out], ["fora-dos-limites", "sobrepoe-cabecalho", "ok"])

    def test_implausible_file_count_refused(self):
        bad = bytearray(self.data)
        struct.pack_into("<I", bad, 56, 100000)
        with self.assertRaises(ValueError):
            awimage.extract(self.w("n.img", bytes(bad)), self.tmp / "x")

    def test_hostile_and_duplicate_member_names_stay_inside_outdir(self):
        p = self.tmp / "h.img"
        awimage.build_synthetic(p, [("A", "../../evil", b"1"), ("A", "..\\..\\e2", b"2"), ("A", "CON", b"3"), ("A", "DUP", b"4"), ("A", "DUP", b"5")])
        out = awimage.extract(p, self.tmp / "x")
        names = [e["extracted_as"] for e in out]
        self.assertEqual(len(set(n.lower() for n in names)), 5, names)             # duplicados não se sobrescrevem
        for n in names:
            self.assertEqual(Path(n).name, n)
        self.assertEqual(sorted(x.name for x in (self.tmp / "x").iterdir()), sorted(names))
        self.assertFalse((self.tmp / "evil").exists())

    def test_extract_refuses_device_destination(self):
        with self.assertRaises(PathGuardError):
            awimage.extract(self.p, "/dev/sda")
        with self.assertRaises(PathGuardError):
            awimage.build_synthetic("\\\\.\\PhysicalDrive0", [("A", "B", b"x")])


# ------------------------------------------------------------------ guarda de caminho
class TestPathGuard(Tmp):
    def setUp(self):
        super().setUp()
        self.lab = self.tmp / "lab"
        self.lab.mkdir()
        self.roots = [self.lab]

    def code(self, dst, **kw):
        kw.setdefault("roots", self.roots)
        with self.assertRaises(PathGuardError) as cm:
            pathguard.check_output(dst, **kw)
        return cm.exception.code

    def test_accepts_path_inside_lab_and_returns_resolved(self):
        r = pathguard.check_output(self.lab / "sub" / "out.img", need_bytes=1024, roots=self.roots)
        self.assertEqual(os.path.normcase(str(r)), os.path.normcase(os.path.realpath(self.lab / "sub" / "out.img")))

    def test_refuses_devices(self):
        for d in ("/dev/sda", "/dev", "/DEV/mmcblk0", "/dev/block/by-name/system", "\\\\.\\PhysicalDrive0", "\\\\.\\C:", "//./PhysicalDrive1",
                  "\\\\?\\C:\\x\\y.img", "//?/C:/x", str(self.lab / "PhysicalDrive2")):
            self.assertEqual(self.code(d), "device", d)
        self.assertEqual(self.code("/dev/sda", roots=pathguard.ANY_ROOT), "device")   # ANY_ROOT não relaxa dispositivos

    def test_refuses_dotdot(self):
        for d in (str(self.lab / ".." / "x.img"), str(self.lab) + "\\..\\x.img", "a/../b", "../x"):
            self.assertEqual(self.code(d), "dotdot", d)

    def test_refuses_dangerous_names(self):
        for n in ("con", "NUL.img", "aux.txt", "COM1", "lpt9.bin", "a:b", "x.", "x ", "a*b", "a?b", "a|b", "a<b", 'a"b', "a\x01b", "a\x00b"):
            self.assertEqual(self.code(str(self.lab / n)), "bad-name", repr(n))

    def test_refuses_disk_root_as_lab_root(self):
        anchor = Path(self.lab).anchor
        self.assertEqual(self.code(self.lab / "x", roots=[anchor]), "bad-root")

    def test_refuses_outside_lab(self):
        other = self.tmp / "other"
        self.assertEqual(self.code(other / "out.img"), "outside-lab")
        self.assertEqual(self.code(self.tmp / "lab2" / "x"), "outside-lab")          # prefixo textual igual, outro diretório
        self.assertEqual(self.code(self.lab.parent / "x"), "outside-lab")
        with mock.patch.dict(os.environ, {}, clear=False):
            self.assertEqual(self.code(pathguard.ROOT / "toolkit" / "x.img", roots=None), "outside-lab")   # raízes padrão

    def test_refuses_symlink_escape(self):
        outside = self.tmp / "outside"
        outside.mkdir()
        link = self.lab / "link"
        try:
            os.symlink(outside, link, target_is_directory=True)
        except (OSError, NotImplementedError, AttributeError):
            if os.name != "nt":
                self.skipTest("sem privilégio para criar link simbólico")
            # Windows sem privilégio de symlink: junção de diretório (mklink /J) não exige privilégio e também deve ser recusada
            r = subprocess.run(["cmd", "/c", "mklink", "/J", str(link), str(outside)], capture_output=True)
            if r.returncode != 0:
                self.skipTest("não foi possível criar link simbólico nem junção")
        self.assertEqual(self.code(link / "out.img"), "symlink-escape")
        self.assertFalse((outside / "out.img").exists())

    def test_refuses_insufficient_space_with_margin(self):
        with mock.patch("toolkit.fwlib.pathguard.shutil.disk_usage", return_value=DU(10**12, 10**12 - 1000, 1000)):
            self.assertEqual(self.code(self.lab / "o.img", need_bytes=900), "no-space")        # cabe só sem a margem
        need = 10 * 1024 * 1024
        margin = pathguard.MIN_MARGIN
        with mock.patch("toolkit.fwlib.pathguard.shutil.disk_usage", return_value=DU(0, 0, need + margin)):
            pathguard.check_output(self.lab / "o.img", need_bytes=need, roots=self.roots)     # exatamente com margem: aceita
        with mock.patch("toolkit.fwlib.pathguard.shutil.disk_usage", return_value=DU(0, 0, need + margin - 1)):
            self.assertEqual(self.code(self.lab / "o.img", need_bytes=need), "no-space")

    def test_refuses_input_hash_mismatch_and_same_as_input(self):
        src = self.w("in.bin", b"insumo")
        good = sha(b"insumo")
        pathguard.check_output(self.lab / "o.img", roots=self.roots, input_path=src, input_sha256=good)
        self.assertEqual(self.code(self.lab / "o.img", input_path=src, input_sha256=sha(b"outro")), "input-hash")
        self.assertEqual(self.code(src, roots=[self.tmp], input_path=src), "same-as-input")

    def test_env_var_adds_root(self):
        extra = self.tmp / "extra"
        with mock.patch.dict(os.environ, {pathguard.ENV_DIRS: ""}):
            self.assertNotIn(extra, pathguard.default_roots())
        with mock.patch.dict(os.environ, {pathguard.ENV_DIRS: str(extra)}):
            self.assertIn(extra, pathguard.default_roots())
            self.assertIn(Path(tempfile.gettempdir()), pathguard.default_roots())

    def test_safe_member_name(self):
        used: set[str] = set()
        n = pathguard.safe_member_name("../../x", used)
        self.assertTrue(n and ".." not in n and "/" not in n and "\\" not in n, n)
        self.assertEqual(pathguard.safe_member_name("a/b\\c:d"), "a_b_c_d")
        self.assertEqual(pathguard.safe_member_name("NUL"), "_NUL")
        self.assertEqual(pathguard.safe_member_name(""), "file")
        u: set[str] = set()
        self.assertEqual([pathguard.safe_member_name("x", u) for _ in range(3)], ["x", "x_2", "x_3"])

    # -- ligação nos produtores de imagem: recusa antes de qualquer escrita
    def test_producers_use_the_guard(self):
        src = self.w("b.img", fixtures.build_bootimg(0))
        sp = self.w("s.img", fixtures.build_sparse()[0])
        raw = self.w("r.raw", bytes(8192))
        for label, fn in {
            "bootimg.unpack": lambda d: bootimg.unpack(src, d),
            "sparse_to_raw": lambda d: sparse.sparse_to_raw(sp, d),
            "raw_to_sparse": lambda d: sparse.raw_to_sparse(raw, d),
            "lab.run_lab": lambda d: lab.run_lab(d),
            "awimage.build_synthetic": lambda d: awimage.build_synthetic(d, [("A", "B", b"x")]),
        }.items():
            for bad in ("/dev/sda", "\\\\.\\PhysicalDrive0", str(self.tmp / "a" / ".." / "x")):
                with self.assertRaises(PathGuardError, msg=f"{label} {bad}"):
                    fn(bad)
        self.assertEqual(sorted(p.name for p in self.tmp.iterdir()), sorted(["lab", "b.img", "s.img", "r.raw"]))
        with self.assertRaises(PathGuardError):
            sparse.sparse_to_raw(sp, sp)                                   # nunca sobrescreve o insumo
        bootimg.unpack(src, self.tmp / "u")
        for bad in ("/dev/sda", "//./PhysicalDrive0", str(self.tmp / "q" / ".." / "r.img")):
            with self.assertRaises(PathGuardError, msg=f"repack {bad}"):
                bootimg.repack(self.tmp / "u", bad)
        from toolkit import firmware
        for bad in ("/dev/sdb", "//./PhysicalDrive1", str(self.tmp / "q" / ".." / "fw")):
            with self.assertRaises(PathGuardError, msg=f"fw extract {bad}"):
                firmware.extract(src, bad)
        self.assertEqual(sparse.scan(sp)["raw_size"], 20480)

    def test_rombuilder_apply_and_copy_backup_use_the_guard(self):
        import importlib.util
        import types
        base = self.tmp / "base"
        base.mkdir()
        (base / "f").write_bytes(b"x")
        rc = types.SimpleNamespace(base=str(base), name="x")
        with mock.patch.object(rb, "validate", return_value={"ok": True}):
            for bad in ("/dev/sdc", "//./PhysicalDrive0", str(self.tmp / "z" / ".." / "w")):
                with self.assertRaises(PathGuardError, msg=bad):
                    rb.apply(rc, bad)
        spec = importlib.util.spec_from_file_location("copy_backup", Path(__file__).resolve().parent.parent / "tools" / "copy_backup.py")
        cb = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(cb)
        src = self.tmp / "bk"
        src.mkdir()
        (src / "system.img").write_bytes(b"abc")
        (src / "manifest.json").write_text('{"items": {"system": {"sha256": "%s"}}}' % sha(b"abc"), encoding="utf-8")
        for bad in ("//./PhysicalDrive0", "/dev/sdd", str(self.tmp / "q" / ".." / "d")):
            with self.assertRaises(PathGuardError, msg=bad):
                cb.main(str(src), bad)
        with self.assertRaises(PathGuardError):
            cb.main(str(src), str(src))                                        # destino = origem
        self.assertEqual(sorted(p.name for p in src.iterdir()), ["manifest.json", "system.img"])
        with mock.patch("toolkit.fwlib.pathguard.shutil.disk_usage", return_value=DU(0, 0, 10)), self.assertRaises(PathGuardError) as cm:
            cb.main(str(src), str(self.tmp / "dest"))
        self.assertEqual(cm.exception.code, "no-space")

    def test_blocked_ops_still_blocked(self):
        for op in ("rebuild_imagewty", "rebuild_system_image", "sign_ota", "modify_boot", "modify_bootloader", "update_mcu"):
            self.assertIn(op, rb.BLOCKED_OPS)


if __name__ == "__main__":
    unittest.main()
