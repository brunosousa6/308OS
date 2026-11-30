"""Impressão digital do certificado de assinatura de um APK (esquema v1, ``META-INF/*.RSA|DSA|EC``).

Equivale a ``keytool -printcert -jarfile`` para o SHA-256, em Python puro e sem JVM.
O bloco ``META-INF/CERT.RSA`` é um PKCS#7 ``SignedData`` (DER); o primeiro certificado
do campo ``certificates [0]`` é o certificado do signatário no padrão Android/jarsigner.
Só leitura. APK assinado exclusivamente com v2/v3 (sem ``META-INF/*.RSA``) devolve ``None``:
nesse caso use ``apksigner verify --print-certs`` fora daqui.
"""
from __future__ import annotations

import hashlib
import zipfile
from pathlib import Path

OID_CN = bytes.fromhex("550403")
OID_O = bytes.fromhex("55040a")


def _tlv(buf: bytes, off: int) -> tuple[int, int, int, int]:
    """Devolve (tag, início do conteúdo, fim do conteúdo, fim do TLV). Levanta ValueError se truncado."""
    if off + 2 > len(buf):
        raise ValueError("DER truncado")
    tag = buf[off]
    ln = buf[off + 1]
    pos = off + 2
    if ln & 0x80:
        n = ln & 0x7F
        if n == 0 or n > 4 or pos + n > len(buf):
            raise ValueError("comprimento DER inválido")
        ln = int.from_bytes(buf[pos:pos + n], "big")
        pos += n
    end = pos + ln
    if end > len(buf):
        raise ValueError("DER truncado")
    return tag, pos, end, end


def _children(buf: bytes, start: int, end: int) -> list[tuple[int, int, int, int, int]]:
    out = []
    off = start
    while off < end:
        tag, cs, ce, te = _tlv(buf, off)
        out.append((tag, cs, ce, off, te))
        off = te
    return out


def _dn_value(buf: bytes, s: int, e: int, oid: bytes) -> str | None:
    i = buf.find(b"\x06" + bytes([len(oid)]) + oid, s, e)
    if i < 0:
        return None
    try:
        _t, cs, ce, _te = _tlv(buf, i + 2 + len(oid))
    except ValueError:
        return None
    return buf[cs:ce].decode("utf-8", "replace")


def parse_pkcs7_cert(block: bytes) -> dict:
    """Extrai o primeiro certificado de um PKCS#7 SignedData. Levanta ValueError se não achar."""
    tag, cs, ce, _ = _tlv(block, 0)                      # ContentInfo
    if tag != 0x30:
        raise ValueError("ContentInfo não é SEQUENCE")
    ci = _children(block, cs, ce)                        # OID, [0] EXPLICIT
    if len(ci) < 2 or ci[1][0] != 0xA0:
        raise ValueError("sem conteúdo SignedData")
    sd = _children(block, ci[1][1], ci[1][2])[0]         # SignedData SEQUENCE
    items = _children(block, sd[1], sd[2])
    certs = next((it for it in items if it[0] == 0xA0), None)   # certificates [0] IMPLICIT
    if certs is None:
        raise ValueError("sem campo certificates")
    first = _children(block, certs[1], certs[2])[0]
    der = block[first[3]:first[4]]
    # TBSCertificate: [0] version, serial, sigAlg, issuer, validity, subject, ...
    cert_seq = _children(der, _tlv(der, 0)[1], _tlv(der, 0)[2])
    tbs = _children(der, cert_seq[0][1], cert_seq[0][2])
    k = 1 if tbs and tbs[0][0] == 0xA0 else 0
    issuer, subject = tbs[k + 2], tbs[k + 4]
    return {
        "sha256": hashlib.sha256(der).hexdigest(),
        "subject_cn": _dn_value(der, subject[1], subject[2], OID_CN),
        "subject_o": _dn_value(der, subject[1], subject[2], OID_O),
        "issuer_cn": _dn_value(der, issuer[1], issuer[2], OID_CN),
        "self_signed": der[issuer[3]:issuer[4]] == der[subject[3]:subject[4]],
    }


def apk_cert(path: str | Path) -> dict | None:
    """Certificado v1 do APK ou ``None`` (sem META-INF/*.RSA|DSA|EC ou ZIP inválido)."""
    try:
        with zipfile.ZipFile(path) as z:
            names = [n for n in z.namelist()
                     if n.upper().startswith("META-INF/") and n.upper().endswith((".RSA", ".DSA", ".EC"))]
            if not names:
                return None
            return parse_pkcs7_cert(z.read(sorted(names)[0]))
    except (zipfile.BadZipFile, OSError, ValueError, IndexError):
        return None
