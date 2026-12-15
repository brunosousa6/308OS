# EXEMPLO HISTORICO; nao usar como pipeline real: em 2026-12-15 o repo ja tem rom/nativeexp_approval.py + rom/inject.sh.
#!/usr/bin/env python3
"""Read-only check of gocsdk_xr829 embedded in a built ext4 system.img.

Requires debugfs from e2fsprogs. Does not modify any image or device.
"""
from __future__ import annotations
import argparse
import hashlib
import json
from pathlib import Path
import subprocess
import tempfile

EXPECTED_GOC='13d8414120ec3929aa8a1d6e72da619e7cd2d10f023e246d987d75c9668d20db'
EXPECTED_BYTES=2_147_483_648

def sha_file(p):
    h=hashlib.sha256()
    with p.open('rb') as f:
        for chunk in iter(lambda:f.read(1024*1024),b''):
            h.update(chunk)
    return h.hexdigest()

def dump(debugfs, img, src, out):
    cmd=[debugfs,'-R',f'dump {src} {out}',str(img)]
    proc=subprocess.run(cmd,stdout=subprocess.PIPE,stderr=subprocess.PIPE,text=True,timeout=300)
    if proc.returncode!=0 or not out.exists() or out.stat().st_size==0:
        raise RuntimeError('debugfs read-back failed '+proc.stderr[-700:])

def main():
    ap=argparse.ArgumentParser(description=__doc__)
    ap.add_argument('--img',type=Path,required=True)
    ap.add_argument('--debugfs',default='debugfs')
    ap.add_argument('--expected-goc-sha',default=EXPECTED_GOC)
    ap.add_argument('--min-img-bytes',type=int,default=EXPECTED_BYTES)
    ap.add_argument('--report',type=Path)
    a=ap.parse_args(); img=a.img.resolve(strict=True)
    if img.stat().st_size!=a.min_img_bytes:
        raise SystemExit(f'IMAGE_SIZE_BAD {img.stat().st_size} expected {a.min_img_bytes}')
    with tempfile.TemporaryDirectory(prefix='308os_goc_check_') as d:
        tmp=Path(d)
        goc=tmp/'gocsdk_xr829'; prop=tmp/'build.prop'
        dump(a.debugfs,img,'/bin/gocsdk_xr829',goc)
        dump(a.debugfs,img,'/build.prop',prop)
        got=sha_file(goc)
        label=[v for v in prop.read_text(errors='replace').splitlines() if v.startswith('ro.308os.rom=')]
        report={'schema':1,'status':'PASS' if got.lower()==a.expected_goc_sha.lower() else 'FAIL',
                'img':str(img),'img_sha256':sha_file(img),'img_size':img.stat().st_size,
                'goc_sha256_read_from_image':got,'expected_goc_sha256':a.expected_goc_sha,
                'rom_label':label[-1] if label else None,'readback':'DEBUGFS_READ_ONLY'}
        print(json.dumps(report,sort_keys=True,indent=2))
        if a.report:
            if a.report.exists(): raise SystemExit('report already exists')
            a.report.parent.mkdir(parents=True,exist_ok=True)
            a.report.write_text(json.dumps(report,sort_keys=True,indent=2)+'\n')
        if report['status']!='PASS':raise SystemExit('gocsdk sha mismatch')

if __name__=='__main__':main()
