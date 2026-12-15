#!/usr/bin/env python3
"""Readonly preflight for 308OS local developer PC. Never modifies a firmware file.

Usage:
  python FERRAMENTAS/preflight_nativeexp.py --repo-root C:\\308OS
  python FERRAMENTAS/preflight_nativeexp.py --repo-root C:\\308OS --candidate firmware/modified/rom09-nativeexp/gocsdk_xr829
"""
import argparse
import hashlib
import json
from pathlib import Path
import sys

ORIG_SHA = "3586625bc5b2c3530451a8e104e09c6152f53c838f8026c560fb1269209b9b17"
PLO_SHA = "13d8414120ec3929aa8a1d6e72da619e7cd2d10f023e246d987d75c9668d20db"
IMG_SHA = "ed8562d88fa4d2c7982b99d1408e97c39ab5464d9acefa9bf2210198079bda49"
PATCH_LO = 0x104F6
PATCH_HI = 0x10513 + 1


def digest(p):
    h = hashlib.sha256()
    with p.open('rb') as f:
        for block in iter(lambda: f.read(1024 * 1024), b''):
            h.update(block)
    return h.hexdigest()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--repo-root', required=True)
    ap.add_argument('--candidate')
    args = ap.parse_args()
    root = Path(args.repo_root).resolve()
    original = root / 'firmware/extracted/S212101/system/bin/gocsdk_xr829'
    image = root / 'backups/session_20261127_175531/system.img'
    files = [('goc_original', original, ORIG_SHA), ('system_original', image, IMG_SHA)]
    result = {}
    ok = True
    for name, f, expected in files:
        if not f.is_file():
            result[name] = {'status': 'MISSING', 'expected_sha256': expected}
            ok = False
            continue
        got = digest(f)
        result[name] = {'status': 'OK' if got == expected else 'SHA_MISMATCH', 'sha256': got, 'size': f.stat().st_size}
        ok = ok and got == expected
    if args.candidate:
        c = Path(args.candidate)
        if not c.is_absolute():
            c = root / c
        if not c.is_file() or not original.is_file():
            result['candidate'] = {'status': 'MISSING_ORIGINAL_OR_CANDIDATE'}
            ok = False
        else:
            a, b = original.read_bytes(), c.read_bytes()
            changed = [i for i in range(min(len(a), len(b))) if a[i] != b[i]]
            changed.extend(range(min(len(a), len(b)), max(len(a), len(b))))
            got = digest(c)
            win = bool(changed) and all(PATCH_LO <= i < PATCH_HI for i in changed)
            valid = len(a) == len(b) and win and got == PLO_SHA
            result['candidate'] = {
                'status': 'OK' if valid else 'INVALID',
                'sha256': got,
                'size': len(b),
                'changed_byte_count': len(changed),
                'changed_min': hex(min(changed)) if changed else None,
                'changed_max': hex(max(changed)) if changed else None,
                'within_patch_window': win,
            }
            ok = ok and valid
    print(json.dumps(result, indent=2, sort_keys=True))
    return 0 if ok else 2


if __name__ == '__main__':
    sys.exit(main())
