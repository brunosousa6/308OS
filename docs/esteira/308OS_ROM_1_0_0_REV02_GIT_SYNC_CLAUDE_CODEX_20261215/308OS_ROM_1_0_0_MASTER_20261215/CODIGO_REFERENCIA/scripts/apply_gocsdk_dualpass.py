# EXEMPLO HISTORICO; nao usar como pipeline real: em 2026-12-15 o repo ja tem rom/nativeexp_approval.py + rom/inject.sh.
#!/usr/bin/env python3
"""308OS v1.0: verified 30-byte GOC dual-pass patch. OFFLINE FILES ONLY.

Source: docs/rom09/BT_ROOT_CAUSE.md sections 9.5 and 10.2, baseline 2026-12-15.
This never writes a device, filesystem image or Git. It only makes a NEW copy
of the file with a precise, verified 30-byte replacement when --write is set.
"""
from __future__ import annotations
import argparse
import hashlib
import json
import os
from pathlib import Path
import struct
import tempfile

BASE_SHA = '3586625bc5b2c3530451a8e104e09c6152f53c838f8026c560fb1269209b9b17'
PATCHED_SHA = '13d8414120ec3929aa8a1d6e72da619e7cd2d10f023e246d987d75c9668d20db'
OFFSET = 0x104f6
OLD = bytes.fromhex('1a78012a0ad093f82440012c07d093f84830012b08bf022423d100e00024')
NEW = bytes.fromhex('00241a7812b11a7a824208d024330134032cf6d16c3bff2823d0ff20f0e7')
EXPECTED_SIZE = 1_010_096
assert len(OLD) == len(NEW) == 30


def sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def elf_check(data: bytes) -> None:
    if len(data) != EXPECTED_SIZE:
        raise ValueError('unexpected binary length; refuse new firmware variant')
    if data[:4] != b'\x7fELF' or data[4] != 1 or data[5] != 1:
        raise ValueError('not little-endian ELF32')
    if struct.unpack_from('<H', data, 18)[0] != 40:
        raise ValueError('not ARM ELF (EM_ARM=40)')


def patched(data: bytes, verify_full_sha: bool = True) -> bytes:
    elf_check(data)
    if verify_full_sha and sha(data) != BASE_SHA:
        raise ValueError('wrong original sha256')
    if data[OFFSET:OFFSET+len(OLD)] != OLD:
        raise ValueError('original patch-window bytes diverge')
    result = data[:OFFSET] + NEW + data[OFFSET+len(OLD):]
    changed = [i for i, (a, b) in enumerate(zip(data, result)) if a != b]
    if not changed or min(changed) < OFFSET or max(changed) >= OFFSET + 30:
        raise ValueError('out-of-window modification')
    if len(result) != len(data):
        raise ValueError('length changed')
    if verify_full_sha and sha(result) != PATCHED_SHA:
        raise ValueError('patched sha256 unexpected')
    return result


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument('--src', type=Path, required=True, help='original gocsdk_xr829')
    ap.add_argument('--out', type=Path, required=True, help='new COPY, must not exist')
    ap.add_argument('--write', action='store_true', help='write file; without this run read-only verification')
    a = ap.parse_args()
    src = a.src.resolve(strict=True)
    out = a.out.resolve(strict=False)
    if src == out:
        ap.error('--out must differ from --src')
    if out.exists():
        ap.error('--out already exists (do not overwrite)')
    source = src.read_bytes()
    result = patched(source)
    print('BASE_SHA', sha(source))
    print('PATCHED_SHA', sha(result))
    print('DIFF_BYTES', sum(x != y for x, y in zip(source, result)))
    print('PATCH_WINDOW', hex(OFFSET), len(OLD))
    if not a.write:
        print('DRY_RUN_OK: add --write to create a new offline copy')
        return
    out.parent.mkdir(parents=True, exist_ok=True)
    fd, tmp = tempfile.mkstemp(prefix='.goc_patch_', dir=out.parent)
    try:
        with os.fdopen(fd, 'wb') as f:
            f.write(result)
            f.flush()
            os.fsync(f.fileno())
        os.replace(tmp, out)
        if sha(out.read_bytes()) != PATCHED_SHA:
            raise ValueError('post-write readback sha mismatch')
        manifest = {
            'schema': 1, 'status': 'PATCHED_OFFLINE_NOT_FIELD_VALIDATED',
            'source_sha256': BASE_SHA, 'candidate_sha256': PATCHED_SHA,
            'offset_hex': hex(OFFSET), 'length': 30,
            'new_file': str(out), 'field': 'PENDING',
        }
        meta_path = Path(str(out)+'.manifest.json')
        if meta_path.exists():
            raise ValueError('manifest already exists')
        meta_path.write_text(json.dumps(manifest, indent=2, sort_keys=True)+'\n', encoding='utf-8')
        print('WRITTEN', out)
        print('MANIFEST', meta_path)
    finally:
        if os.path.exists(tmp):
            os.unlink(tmp)


if __name__ == '__main__':
    main()
