"""Monta e assina (whole-file, estilo signapk -w) pacotes do instalador 308 OS para o recovery NWD da K2001N.

O pacote NÃO contém a imagem: contém o update-binary (rom/ota/update-binary.sh), o metadata exigido pela checagem de data
da NWD, um system/build.prop (checagem de display id) e 308os/config (MODE/IMG/SHA256/SIZE). A imagem fica solta no pendrive
e é conferida por SHA-256 e tamanho pelo update-binary antes de qualquer escrita.

Uso:
  python rom/ota/build_ota.py --name <saida.zip> --mode verify|write --img-usb </usbhost/...img> --sha256 <hex> --size <bytes>
       --build-prop <arquivo> --key <testkey.pem> --cert <testkey.x509.pem> --res-keys <recovery res/keys> --out-dir <dir>
Requer openssl no PATH. Assinatura: PKCS#7 SHA-1 sem atributos (chave v1 = RSA-2048, e=3, SHA-1), verificada aqui contra res/keys.
"""
import argparse
import hashlib
import io
import os
import re
import subprocess
import sys
import tempfile
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))


def build_zip(mode, img, sha, size, build_prop_bytes):
    with open(os.path.join(HERE, "update-binary.sh"), "rb") as f:
        ub = f.read().replace(b"\r\n", b"\n")
    meta = (b"ota-type=FILE\npost-timestamp=1672200737\npre-device=t3-k2001-nwd\n"
            b"post-build=Allwinner/t3_k2001_nwd/t3-k2001-nwd:7.1.1/NMF27D/20221228:user/test-keys\n")
    assert size % 1048576 == 0, "tamanho deve ser múltiplo de 1 MiB"
    cfg = f"MODE={mode}\nIMG={img}\nSHA256={sha}\nSIZE={size}\nSECTORS={size // 512}\nMB={size // 1048576}\n".encode()
    script = b"# 308 OS: a instalacao e feita pelo update-binary (busybox sh); este arquivo e so informativo.\n"
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w", zipfile.ZIP_STORED) as z:
        for name, data in (("META-INF/com/google/android/update-binary", ub),
                           ("META-INF/com/google/android/updater-script", script),
                           ("META-INF/com/android/metadata", meta),
                           ("system/build.prop", build_prop_bytes),
                           ("308os/config", cfg)):
            zi = zipfile.ZipInfo(name, date_time=(2026, 12, 9, 0, 0, 0))
            zi.external_attr = (0o100755 if name.endswith("update-binary") else 0o100644) << 16
            zi.create_system = 3
            z.writestr(zi, data)
    raw = buf.getvalue()
    assert raw[-22:-18] == b"PK\x05\x06" and raw[-2:] == b"\x00\x00", "EOCD inesperado (comentário deve estar vazio)"
    return raw


def sign_whole_file(raw, key, cert):
    signed = raw[:-2]  # tudo menos o campo de tamanho do comentário (como signapk -w)
    with tempfile.TemporaryDirectory() as t:
        dp = os.path.join(t, "data"); sp = os.path.join(t, "sig.der")
        open(dp, "wb").write(signed)
        subprocess.run(["openssl", "cms", "-sign", "-binary", "-noattr", "-nosmimecap", "-md", "sha1", "-outform", "DER",
                        "-in", dp, "-signer", cert, "-inkey", key, "-out", sp], check=True)
        sig = open(sp, "rb").read()
    total = len(sig) + 6
    if total > 0xFFFF:
        raise SystemExit("assinatura grande demais")
    footer = (total).to_bytes(2, "little") + b"\xff\xff" + (total).to_bytes(2, "little")
    comment = sig + footer
    if b"PK\x05\x06" in comment:
        raise SystemExit("assinatura contém marcador EOCD; reassinar")
    return signed + len(comment).to_bytes(2, "little") + comment


def parse_res_keys_v1(path):
    t = open(path).read().strip()
    m = re.match(r"^\{(\d+),(0x[0-9a-fA-F]+),\{([\d,]+)\},\{([\d,]+)\}\}", t)
    if not m:
        raise SystemExit("res/keys não é v1 (RSA e=3 SHA-1)")
    words = [int(x) for x in m.group(3).split(",")]
    n = 0
    for i, w in enumerate(words):
        n |= w << (32 * i)
    return n


def verify_like_recovery(pkg, cert, res_keys):
    """Repete as checagens do verifier do recovery 7.1: rodapé, EOCD, PKCS#7 SHA-1 e módulo da chave."""
    L = len(pkg)
    f = pkg[-6:]
    if f[2:4] != b"\xff\xff":
        return "rodapé sem 0xffff"
    sig_start = int.from_bytes(f[0:2], "little"); csize = int.from_bytes(f[4:6], "little")
    eocd = L - csize - 22
    if pkg[eocd:eocd + 4] != b"PK\x05\x06":
        return "EOCD fora da posição"
    if pkg[eocd:].count(b"PK\x05\x06") != 1:
        return "marcador EOCD duplicado no comentário"
    signed_len = L - csize - 2
    sig = pkg[L - sig_start:L - 6]
    with tempfile.TemporaryDirectory() as t:
        dp = os.path.join(t, "data"); sp = os.path.join(t, "sig.der")
        open(dp, "wb").write(pkg[:signed_len]); open(sp, "wb").write(sig)
        r = subprocess.run(["openssl", "cms", "-verify", "-binary", "-inform", "DER", "-in", sp, "-content", dp,
                            "-noverify", "-out", os.path.join(t, "out")], capture_output=True, text=True)
        if r.returncode != 0:
            return "PKCS#7 não verifica: " + r.stderr.strip()[:200]
        asn = subprocess.run(["openssl", "asn1parse", "-inform", "DER", "-in", sp], capture_output=True, text=True).stdout
        if "sha1" not in asn:
            return "digest não é SHA-1"
    mod_cert = subprocess.run(["openssl", "x509", "-in", cert, "-noout", "-modulus"], capture_output=True, text=True).stdout
    n_cert = int(mod_cert.strip().split("=", 1)[1], 16)
    if n_cert != parse_res_keys_v1(res_keys):
        return "módulo do certificado != res/keys do recovery"
    return None


def main():
    ap = argparse.ArgumentParser()
    for a in ("--name", "--mode", "--img-usb", "--sha256", "--size", "--build-prop", "--key", "--cert", "--res-keys", "--out-dir"):
        ap.add_argument(a, required=True)
    a = ap.parse_args()
    if a.mode not in ("verify", "write"):
        raise SystemExit("mode inválido")
    if not re.fullmatch(r"/usbhost/[A-Za-z0-9_./-]+\.img", a.img_usb) or ".." in a.img_usb:
        raise SystemExit(f"--img-usb deve ser caminho do recovery /usbhost/...img (recebido {a.img_usb!r}; Git Bash converte /caminhos: use MSYS_NO_PATHCONV=1)")
    if not re.fullmatch(r"[0-9a-f]{64}", a.sha256):
        raise SystemExit("sha256 inválido")
    bp = open(a.build_prop, "rb").read()
    if b"ro.build.display.id=K2001N_LTDZ_S212101" not in bp:
        raise SystemExit("build.prop sem o display id LTDZ_S212101 (checagem guonei/haiwai do recovery)")
    pkg = sign_whole_file(build_zip(a.mode, a.img_usb, a.sha256, int(a.size), bp), a.key, a.cert)
    err = verify_like_recovery(pkg, a.cert, a.res_keys)
    if err:
        raise SystemExit("REPROVADO na verificação local: " + err)
    zipfile.ZipFile(io.BytesIO(pkg)).testzip()
    out = os.path.join(a.out_dir, a.name)
    open(out, "wb").write(pkg)
    print(f"OK {a.name} modo={a.mode} bytes={len(pkg)} sha256={hashlib.sha256(pkg).hexdigest()}")


if __name__ == "__main__":
    main()
