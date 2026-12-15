#!/usr/bin/env python3
"""Generate an offline file-hash manifest of an already built ROM release directory.

The script reads an existing directory, refuses symlinks and self-hashing targets,
never patches, installs, mounts or flashes any image or device. Output is a NEW JSON.
"""
from __future__ import annotations
import argparse
import hashlib
import json
from pathlib import Path
import os
from datetime import datetime, timezone


def hash_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open('rb') as stream:
        for part in iter(lambda: stream.read(2 * 1024 * 1024), b''):
            h.update(part)
    return h.hexdigest()


def list_artifacts(root: Path, out: Path):
    if not root.is_dir() or root.is_symlink():
        raise ValueError('release root must be a real directory')
    items = []
    for path in sorted(root.rglob('*')):
        if path.is_symlink():
            raise ValueError(f'symlink forbidden in artifact set: {path}')
        if not path.is_file():
            continue
        if path == out:
            raise ValueError('output manifest cannot already be inside input artifact set')
        rel = path.relative_to(root).as_posix()
        if rel.startswith('../') or not rel:
            raise ValueError('invalid relative artifact path')
        st0 = path.stat()
        digest = hash_file(path)
        st1 = path.stat()
        if (st0.st_size, st0.st_mtime_ns) != (st1.st_size, st1.st_mtime_ns):
            raise ValueError(f'file changed while hashing: {rel}')
        items.append({'path': rel, 'bytes': st1.st_size, 'sha256': digest})
    return items


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument('--root', type=Path, required=True, help='already built ROM/USB release directory')
    ap.add_argument('--out', type=Path, required=True, help='new manifest JSON (must not exist)')
    ap.add_argument('--git-sha', default='', help='actual git sha, not guessed')
    ap.add_argument('--status', default='UNVERIFIED_FIELD', help='FIELD passed only after measured field record')
    args = ap.parse_args()
    root = args.root.resolve(strict=True)
    out = args.out.resolve(strict=False)
    if out.exists():
        ap.error('refusing to overwrite an existing manifest')
    if args.status == 'FIELD_PASS':
        ap.error('do not label field PASS using an offline file-hash script')
    try:
        items = list_artifacts(root, out)
    except (ValueError, OSError) as e:
        ap.error(str(e))
    report = {'schema': 1, 'kind': '308OS_ROM_FILE_PROVENANCE',
              'generated_at_utc': datetime.now(timezone.utc).isoformat(),
              'status': args.status, 'git_sha': args.git_sha, 'root': str(root),
              'artifact_count': len(items), 'artifacts': items}
    out.parent.mkdir(parents=True, exist_ok=True)
    with out.open('x', encoding='utf-8') as stream:
        json.dump(report, stream, indent=2, ensure_ascii=False, sort_keys=True)
        stream.write('\n')
    print(f'CREATED {out}; {len(items)} files verified, no firmware writes')


if __name__ == '__main__':
    main()
