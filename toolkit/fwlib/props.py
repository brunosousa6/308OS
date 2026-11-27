"""Parser de build.prop / default.prop / getprop."""
from __future__ import annotations

import re

_GETPROP = re.compile(r"^\[(?P<k>[^\]]+)\]:\s*\[(?P<v>.*)\]$")
ANDROID_BY_SDK = {19: "4.4", 21: "5.0", 22: "5.1", 23: "6.0", 24: "7.0", 25: "7.1", 26: "8.0", 27: "8.1",
                  28: "9", 29: "10", 30: "11", 31: "12", 32: "12L", 33: "13", 34: "14", 35: "15", 36: "16"}


def parse(text: str) -> dict[str, str]:
    props: dict[str, str] = {}
    for line in text.splitlines():
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        m = _GETPROP.match(line)
        if m:
            props[m["k"]] = m["v"]
        elif "=" in line:
            k, v = line.split("=", 1)
            props[k.strip()] = v.strip()
    return props


def android_identity(props: dict[str, str]) -> dict:
    """Versão anunciada x evidência de API. Detecta inconsistência típica de build.prop adulterado."""
    release = props.get("ro.build.version.release")
    sdk = props.get("ro.build.version.sdk")
    expected = ANDROID_BY_SDK.get(int(sdk)) if sdk and sdk.isdigit() else None
    consistent = None
    if release and expected:
        consistent = release.startswith(expected.split("L")[0])
    fp = props.get("ro.build.fingerprint", "")
    return {
        "release": release, "sdk": sdk, "release_expected_from_sdk": expected,
        "consistent": consistent, "fingerprint": fp,
        "fingerprint_release": fp.split(":")[1].split("/")[0] if fp.count(":") >= 2 else None,
        "device": props.get("ro.product.device"), "platform": props.get("ro.board.platform"),
        "hardware": props.get("ro.hardware"), "build_id": props.get("ro.build.display.id"),
        "tags": props.get("ro.build.tags"), "type": props.get("ro.build.type"),
    }
