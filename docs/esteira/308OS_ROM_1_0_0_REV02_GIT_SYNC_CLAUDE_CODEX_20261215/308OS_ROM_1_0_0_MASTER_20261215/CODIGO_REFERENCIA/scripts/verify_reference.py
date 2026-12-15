#!/usr/bin/env python3
"""Run isolated Java policy tests and offline BT patch window tests; no device access."""
from pathlib import Path
import importlib.util
import shutil
import subprocess
import sys
import tempfile

BASE=Path(__file__).resolve().parents[1]
def run(cmd):
    print('+',' '.join(map(str,cmd)), flush=True)
    subprocess.run(list(map(str,cmd)),check=True)

def main():
    javac=shutil.which('javac');java=shutil.which('java')
    if not javac or not java:raise SystemExit('JDK required to run pure Java policy tests')
    src=BASE/'java'
    with tempfile.TemporaryDirectory(prefix='308os_ref_tests_') as temp:
        run([javac,'-d',temp]+list(src.glob('*.java')))
        for name in ('WheelRoutePolicy308SelfTest','BlackBoxRing308SelfTest',
                     'SmartVolumePolicy308SelfTest','OemFuelWindow308SelfTest'):
            run([java,'-cp',temp,name])
    p=BASE/'scripts'/'apply_gocsdk_dualpass.py'
    spec=importlib.util.spec_from_file_location('goc_patcher',p)
    # Keep the distributed package clean of generated __pycache__ files.
    sys.dont_write_bytecode = True
    mod=importlib.util.module_from_spec(spec);spec.loader.exec_module(mod)
    assert len(mod.NEW)==len(mod.OLD)==30
    # Synthetic tests only: production generator always demands known SHA/ELF and full length.
    data=bytearray(mod.EXPECTED_SIZE)
    data[0:20]=b'\x7fELF'+bytes([1,1,1])+bytes(9)+bytes(2)+bytes([40,0])
    data[mod.OFFSET:mod.OFFSET+30]=mod.OLD
    result=mod.patched(bytes(data),verify_full_sha=False)
    assert result[mod.OFFSET:mod.OFFSET+30]==mod.NEW
    assert len(result)==len(data)
    assert result[:mod.OFFSET]==data[:mod.OFFSET]
    assert result[mod.OFFSET+30:]==data[mod.OFFSET+30:]
    try:
        mod.patched(bytes(data[:100]),verify_full_sha=False)
    except ValueError:pass
    else:raise AssertionError('bad ELF/length should fail')
    print('GOC patcher: PASS 5 synthetic window/ELF checks; no original binary was used')
    print('ALL REFERENCE TESTS PASSED; production integration/field NOT tested')

if __name__=='__main__':main()
