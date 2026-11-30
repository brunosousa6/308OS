"""Gerador dos blocos tabulares de ``docs/firmware/A10_REUSE_MATRIX.md`` (somente leitura, offline).

Lê a árvore extraída (``firmware/extracted/S212101``, fora do Git) e escreve, entre marcadores
``<!-- BEGIN GENERATED:nome -->`` / ``<!-- END GENERATED:nome -->``, as tabelas de:
módulos de kernel, HALs (``lib/hw``), binários/serviços nativos NWD/BSP, famílias de bibliotecas e APKs.

Fatos vêm dos próprios arquivos (ELF: ``DT_NEEDED``/``.modinfo``; APK: manifesto e certificado v1).
A classificação reaproveitar/adaptar/substituir é *julgamento* declarado nas tabelas ``*_META`` abaixo e
deve ser revisada pelo arquiteto; nada aqui executa, carrega ou grava imagens.

Uso (a partir da raiz do repo)::

    python -m toolkit.fwlib.reuse --root firmware/extracted/S212101 --doc docs/firmware/A10_REUSE_MATRIX.md
"""
from __future__ import annotations

import argparse
import hashlib
import re
import sys
from pathlib import Path

from . import apkcert, elfinfo

# bibliotecas que todo binário Android puxa; omitidas das colunas de dependência para reduzir ruído
CORE_LIBS = {"libc.so", "libm.so", "libdl.so", "liblog.so", "libcutils.so", "libutils.so", "libstdc++.so", "libc++.so"}
KERNEL_VERMAGIC = "3.10.65"

# --------------------------------------------------------------------------------------------
# Módulos de kernel: nome -> (função, solução no kernel novo, classe, nota)
# classe: reaproveitar | adaptar | substituir | descartar
# --------------------------------------------------------------------------------------------
KO_META: dict[str, tuple[str, str, str, str]] = {
    "mali": ("GPU Mali-400 (kernel do blob ARM, out-of-tree)", "DRM `lima` (drivers/gpu/drm/lima, compat `arm,mali-400`) + Mesa", "substituir",
             "o blob `libGLES_mali.so` só fala com este módulo; não serve ao kernel novo"),
    "gpio-sunxi": ("acesso GPIO por usuário (debug)", "pinctrl-sunxi + gpiolib (chardev)", "descartar", "ferramenta de bancada do BSP"),
    "nwd_ad_key": ("teclas AD do volante/painel (GPADC)", "sem equivalente pronto: `sun4i-lradc-keys` não lista o R40", "adaptar",
                   "escrever driver/binding mínimo ou portar o módulo (fonte GPL não obtida)"),
    "gt9xx_ts": ("toque Goodix GT9xx (único com input device)", "`goodix.c` (mainline, `goodix,gt9*`)", "substituir",
                 "endereço I2C/IRQ/reset vêm do DT da placa (não verificado)"),
    "hyn_cst3xx_ts": ("toque Hynitron CST3xx (variante)", "`hynitron_cstxxx.c` cobre CST3xx: não verificado", "descartar",
                      "carregado, mas não criou input: SKU diferente (provável)"),
    "semi_touch_driver": ("toque (variante, fabricante não identificado)", "nenhum", "descartar", "carregado, sem input device"),
    "gt82x": ("toque Goodix GT82x (variante)", "`goodix.c`", "descartar", "só no ramdisk; sem input device"),
    "cyttsp5": ("toque Parade TrueTouch (variante)", "`cyttsp5.c` (mainline)", "descartar", "só carregado com `touch_chip_type=1`"),
    "cyttsp5_device_access": ("ferramenta Parade", "nenhum", "descartar", ""),
    "cyttsp5_loader": ("loader de firmware Parade", "nenhum", "descartar", ""),
    "xr829_core": ("Wi-Fi XRadio XR829 (core)", "sem driver mainline (verificado na árvore v6.12.120: nenhum `xr8*`)", "adaptar",
                   "portar o driver GPL do BSP (fonte não obtida) para o kernel novo; firmware `*_xr829*.bin` à parte"),
    "xr829_mac": ("Wi-Fi XRadio XR829 (mac80211 embutido)", "idem", "adaptar", "pilha mac80211 própria do BSP"),
    "xr829_wlan": ("Wi-Fi XRadio XR829 (wlan)", "idem", "adaptar", ""),
    "xradio_core": ("XRadio (variante de nome alternativo)", "idem", "adaptar", "carregado só com `persist.sys.goc=1`"),
    "xradio_mac": ("XRadio (variante)", "idem", "adaptar", ""),
    "xradio_wlan": ("XRadio (variante)", "idem", "adaptar", ""),
    "si4754": ("sintonizador/rádio Si475x", "`radio-si476x.c`/`si476x.c` cobrem outra família: não verificado", "adaptar",
               "chip presente na placa: **não verificado**; carregado incondicionalmente pelo init"),
    "tef6851": ("sintonizador NXP TEF6851", "`tef6862.c` é outra peça: sem driver", "adaptar", "presença não verificada"),
    "tda7703": ("processador de áudio/sintonizador TDA7703", "nenhum (há `tda7419.c`, outra peça)", "adaptar", "presença não verificada"),
    "rda5807m": ("rádio FM RDA5807M", "nenhum no mainline (verificado)", "adaptar", "presença não verificada"),
    "pt2313": ("processador de áudio PT2313 (I2C; sysfs volume/bass/treble)", "nenhum (há `tda7432` em media/i2c; outra peça)", "adaptar",
               "presença não verificada; interface misc `audioctrl`"),
    "qn8035": ("FM QN8035 (provável transmissor)", "nenhum", "descartar", "carregado por `touch_driver_insmod.sh`; função na placa: não verificado"),
    "ss": ("engine de criptografia Allwinner SS", "`sun4i-ss`/crypto do R40 (nó `sun8i-r40-crypto` no dtsi)", "substituir", ""),
    "sw-device": ("detecção de dispositivos I2C (CTP) via DT do BSP", "DT estático da placa", "descartar", "só ramdisk/recovery"),
    "nand": ("driver NAND/NFTL Allwinner", "n/a: a placa usa eMMC", "descartar", "só ramdisk"),
    "mdio-sun4i": ("MDIO do EMAC", "`mdio-sun4i` (mainline)", "descartar", "sem Ethernet usada na central"),
    "af_alg": ("AF_ALG (crypto userspace)", "config do kernel novo", "substituir", ""),
    "algif_hash": ("AF_ALG hash", "config do kernel novo", "substituir", ""),
    "algif_rng": ("AF_ALG rng", "config do kernel novo", "substituir", ""),
    "algif_skcipher": ("AF_ALG skcipher", "config do kernel novo", "substituir", ""),
    "gspca_main": ("webcam USB gspca", "`gspca` mainline", "descartar", ""),
    "ion-kernel-use-demo": ("demo ION", "n/a", "descartar", ""),
    "sunxi_timer_test": ("teste de timer", "n/a", "descartar", ""),
}
for _n in ("8189es", "8189fs", "8723bs", "8723bu", "bcmdhd"):
    KO_META[_n] = ("Wi-Fi/BT de outra SKU (Realtek/Broadcom)", "n/a", "descartar", "o chip real é XR829 (SDIO 0A9E:2282 no dmesg)")
for _n in ("ar0330", "gt2005", "hi253", "imx214", "t8et5"):
    KO_META[_n] = ("sensor de câmera CSI (BSP)", "n/a", "descartar", "a câmera de ré é PR2000 (decodificador AHD), não sensor CMOS")
for _n in ("ad5820_act", "dw9714_act"):
    KO_META[_n] = ("atuador VCM de foco", "n/a", "descartar", "sem câmera com foco")

# --------------------------------------------------------------------------------------------
# HALs (lib/hw): arquivo -> (papel, solução A10, classe, nota)
# --------------------------------------------------------------------------------------------
HAL_META: dict[str, tuple[str, str, str, str]] = {
    "audio.primary.t3.so": ("HAL de áudio legado (`audio_hw_device`, tinyalsa + AEC/denoise NWD)", "`android.hardware.audio@x.0` com HAL próprio sobre ALSA/tinyalsa", "adaptar",
                            "lógica de rotas/mic (`codec_paths*.xml`, `lib_aec`, `libAwDenoise`) vale como referência; blob 32-bit ligado à API 25"),
    "audio.primary.default.so": ("áudio stub AOSP", "AOSP", "substituir", ""),
    "audio.a2dp.default.so": ("A2DP AOSP", "AOSP/BT próprio", "substituir", ""),
    "audio.r_submix.default.so": ("r_submix AOSP", "AOSP", "substituir", ""),
    "audio.usb.default.so": ("áudio USB AOSP", "AOSP", "substituir", ""),
    "audio_policy.default.so": ("audio policy legado", "`audio_policy_configuration.xml` (AOSP 10)", "substituir", ""),
    "bluetooth.default.so": ("Bluedroid AOSP 7.1", "Bluetooth do AOSP 10 (+ vendor lib HCI UART)", "substituir",
                             "o BT real roda em `gocsdk_xr829` (pilha NWD/GOC fora do Bluedroid)"),
    "camera.t3.so": ("câmera Allwinner (VFE/ISP, encoder, face)", "câmera de ré via V4L2 próprio", "substituir",
                     "a ré é PR2000/AHD comandada pela NWD; HAL de sensor CMOS não se aplica"),
    "display.t3.so": ("display HAL BSP (disp2)", "DRM/KMS + `drm_hwcomposer`", "substituir", ""),
    "hwcomposer.t3.so": ("HWC Allwinner (disp2/ION/sync)", "`drm_hwcomposer` ou `hwcomposer.drm`", "substituir", "depende de `/dev/disp` e do blob Mali"),
    "gralloc.sun8iw11p1.so": ("gralloc Allwinner (ION)", "gralloc do Mesa/`minigbm` sobre DRM/GEM (o ION do BSP não existe no kernel novo)", "substituir", ""),
    "gralloc.default.so": ("gralloc AOSP", "AOSP", "substituir", ""),
    "lights.t3.so": ("backlight (PWM1, provável)", "`backlight`/`pwm-backlight` + HAL lights AOSP", "adaptar", "mapeamento do PWM: não verificado"),
    "power.default.so": ("power HAL AOSP", "AOSP", "substituir", ""),
    "local_time.default.so": ("local_time AOSP", "AOSP", "substituir", ""),
    "keystore.default.so": ("keymaster soft AOSP", "AOSP 10 keymaster", "substituir", ""),
    "keystore.exdroid.so": ("keystore com crypto Allwinner (`libsunxi_crypto`)", "keymaster software do AOSP 10", "substituir", "sem TEE no R40 (não verificado)"),
    "gps.zkwAT6558R.so": ("GNSS ZKW AT6558R (UART `ttyS2`) — o chip desta placa", "`android.hardware.gnss@1.x` (impl. NMEA) sobre `ttyS2`", "adaptar",
                          "a função é só abrir a UART e ler NMEA: reescrever é barato; a HAL legada não carrega no A10 sem passthrough"),
    "gps.4752.so": ("GNSS (outra SKU)", "n/a", "descartar", ""),
    "gps.47531.so": ("GNSS (outra SKU)", "n/a", "descartar", ""),
    "gps.hxxtUC62XX.so": ("GNSS (outra SKU)", "n/a", "descartar", ""),
    "gps.td1030.so": ("GNSS (outra SKU)", "n/a", "descartar", ""),
    "gps.zs1011.so": ("GNSS (outra SKU)", "n/a", "descartar", ""),
}

# --------------------------------------------------------------------------------------------
# Binários não-AOSP: nome -> (papel, device nodes/interfaces, solução A10, classe)
# --------------------------------------------------------------------------------------------
BIN_META: dict[str, tuple[str, str, str, str]] = {
    "gocsdk_xr829": ("pilha Bluetooth GOC para XR829 (`/dev/ttyS1` a 1,5 Mbaud, tinyalsa p/ SCO)", "ttyS1, ALSA", "substituir por BlueZ/Bluedroid + `hci_uart` (firmware `fw_xr829_bt*.bin`)", "substituir"),
    "gocsdk": ("pilha Bluetooth GOC (variante 500 kbaud)", "ttyS1", "n/a (outra SKU)", "descartar"),
    "hd_camera": ("controle da câmera HD PR2000 (`hd_camera -d`)", "I2C/CSI (interface exata: não verificada)", "daemon próprio sobre V4L2 + driver PR2000 (não existe no mainline)", "substituir"),
    "checkGps": ("detecção do GNSS", "`/sys/devices/platform/sw-board-ctrl/hw_ver`", "n/a", "descartar"),
    "glgps": ("daemon Broadcom GPS (hw v2.0)", "ttyS2", "n/a (placa tem ZKW AT6558R)", "descartar"),
    "glgps_31": ("daemon Broadcom GPS (hw v3.0)", "ttyS2", "n/a", "descartar"),
    "gpslogd": ("log de GPS", "—", "n/a", "descartar"),
    "supl-client": ("A-GPS SUPL (libtdsupl/tdssl)", "rede", "n/a", "descartar"),
    "ipod": ("daemon iPod/MFi (`/dev/nwd_ipod`)", "nwd_ipod", "n/a (Android Auto/HUR substituem)", "descartar"),
    "mfi_det": ("detecção MFi", "—", "n/a", "descartar"),
    "bdcl": ("Baidu CarLife (cliente)", "rede/USB", "n/a", "descartar"),
    "bdcf": ("config Baidu CarLife (texto)", "—", "n/a", "descartar"),
    "didisrv": ("serviço DiDi/MiuDrive", "—", "n/a", "descartar"),
    "startmiudrive": ("script MiuDrive", "—", "n/a", "descartar"),
    "z-link": ("Z-Link (CarPlay/CarLife de terceiros)", "USB", "n/a (Android Auto via HUR)", "descartar"),
    "z-mdnsd": ("Z-Link mDNS", "rede", "n/a", "descartar"),
    "z-usbmuxd": ("Z-Link usbmuxd (iOS)", "USB", "n/a", "descartar"),
    "tve_control": ("saída de TV (CVBS) do BSP", "`/dev/disp`", "DRM (TCON-TV) se a saída CVBS for mantida", "substituir"),
    "uevents": ("ferramenta de uevents NWD", "—", "n/a", "descartar"),
    "leserver": ("servidor BLE NWD", "—", "n/a", "descartar"),
    "tianetd": ("daemon de rede de terceiros", "—", "n/a", "descartar"),
    "cpu_monitor": ("monitor de CPU", "—", "n/a", "descartar"),
    "memtester_nwd": ("teste de memória de fábrica", "—", "n/a", "descartar"),
    "rild": ("RIL AOSP (modem 3G/4G USB)", "ttyUSB*", "n/a (central usa Wi-Fi/hotspot)", "descartar"),
    "rild_sim": ("RIL SIMCom", "ttyUSB*", "n/a", "descartar"),
}

# --------------------------------------------------------------------------------------------
# Famílias de bibliotecas: (regex do nome em lib/) -> (rótulo, origem, solução A10, classe)
# --------------------------------------------------------------------------------------------
LIB_FAMILIES: list[tuple[str, str, str, str, str]] = [
    (r"^lib(aw|cdx|awplayer|MemAdapter|VE|vdecoder|vencoder|videoengine|xplayer|cdc_base|OmxCore|OmxVenc|adecoder|subdecoder|xmetadata)", "CedarX/Allwinner (codecs HW e players)",
     "BSP Allwinner (proprietário)", "decodificação via `cedrus` (V4L2 stateless) + MediaCodec `v4l2_codec2`; sem reaproveitar o stack CedarX", "substituir"),
    (r"^(libGLES_mali|libEGL_mali)", "Mali userspace", "ARM (proprietário)", "Mesa `lima`", "substituir"),
    (r"^lib(serial_port|serial_port_nwd|vehicle|Ecar)", "NWD/serial", "NWD (proprietário)", "reaproveitar só como referência de protocolo; reescrever sobre a Vehicle API (ADR-004/006)", "adaptar"),
    (r"^lib(ipod|iPod|usbaudio|hidcommand|usbconfig)", "iPod/USB-áudio NWD", "NWD/terceiros", "n/a", "descartar"),
    (r"^lib(kw|msc|locSDK|didi|Didi|DnsProxy|tun2socks|ping|leveldb|qpic)", "terceiros embutidos (Kuwo, iFlytek, Baidu, DiDi, proxy/túnel)", "terceiros", "n/a", "descartar"),
    (r"^(libr2_t3-ril|libsoftwinner-ril|libreference-ril)", "RIL de modem", "BSP/terceiros", "n/a", "descartar"),
    (r"^lib(sunxi_crypto|ion)\.so$", "crypto/ION Allwinner", "BSP Allwinner", "alocação via gralloc sobre DRM/GEM (minigbm/Mesa); o ION do BSP não existe no kernel 6.12 (ver A10_REUSE_MATRIX §1)", "substituir"),
    (r"^lib(_aec|AwDenoise|wapm|vadLib|VoiceChange|Whisper|sonic)", "DSP de voz/AEC", "terceiros/BSP", "referência; avaliar `webrtc`/AEC do AOSP 10", "adaptar"),
    (r"^lib(Qt5|stlport|apperceivepeople|facedetection|SmileEye|hdr|bitmaps|checkfile|water_mark|proc|fftEm|FFTEm|calsig|cshell|binary_parse)", "ISP/visão/Qt/diversos BSP", "BSP/terceiros", "n/a", "descartar"),
]


def sha256_file(p: Path) -> str:
    h = hashlib.sha256()
    with p.open("rb") as f:
        for ch in iter(lambda: f.read(1 << 20), b""):
            h.update(ch)
    return h.hexdigest()


def _noncore(needed: list[str]) -> list[str]:
    return [n for n in needed if n not in CORE_LIBS]


def _md(s: object) -> str:
    return str(s).replace("|", "\\|").replace("\n", " ")


def _table(header: list[str], rows: list[list[object]]) -> str:
    out = ["| " + " | ".join(header) + " |", "|" + "|".join("---" for _ in header) + "|"]
    for r in rows:
        out.append("| " + " | ".join(_md(c) for c in r) + " |")
    return "\n".join(out)


# --------------------------------------------------------------------------------------------
def block_modules(root: Path, lsmod_live: set[str]) -> str:
    rows = []
    paths = sorted((root / "system/vendor/modules").glob("*.ko")) + [root / "boot/rd" / n for n in ("nand.ko", "gt82x.ko", "sw-device.ko")]
    seen = set()
    for p in paths:
        if not p.exists():
            continue
        info = elfinfo.parse_file(p)
        if not info:
            continue
        name = p.stem
        where = "vendor/modules" if "vendor" in str(p).replace("\\", "/") else "ramdisk"
        if (name, where) in seen:
            continue
        seen.add((name, where))
        s = elfinfo.modinfo_summary(info)
        meta = KO_META.get(name, ("(não classificado)", "?", "?", ""))
        vm = "3.10.65 ok" if s["vermagic"].startswith(KERNEL_VERMAGIC) else s["vermagic"][:20]
        rows.append([f"`{name}.ko`", where, f"{p.stat().st_size // 1024} KiB", s["license"] or "-", vm, ",".join(s["depends"]) or "-",
                     "sim" if name in lsmod_live else "não", meta[0], meta[1], f"**{meta[2]}**", meta[3]])
    return _table(["módulo", "onde", "tam.", "MODULE_LICENSE", "vermagic", "depends", "lsmod (coleta)", "função", "solução no kernel novo", "classe", "nota"], rows)


def block_hals(root: Path) -> str:
    rows = []
    for p in sorted((root / "system/lib/hw").glob("*.so")):
        info = elfinfo.parse_file(p)
        if not info:
            continue
        meta = HAL_META.get(p.name, ("(não classificado)", "?", "?", ""))
        rows.append([f"`{p.name}`", f"{p.stat().st_size // 1024} KiB", f"{info['bits']}-bit {info['machine']}", sha256_file(p)[:12],
                     ", ".join(_noncore(info["needed"])) or "(só core)", meta[0], meta[1], f"**{meta[2]}**", meta[3]])
    return _table(["HAL", "tam.", "ABI", "sha256[:12]", "DT_NEEDED (fora do core)", "papel", "solução A10", "classe", "nota"], rows)


def block_bins(root: Path) -> str:
    rows = []
    for name, (papel, nodes, sol, cls) in sorted(BIN_META.items()):
        p = root / "system/bin" / name
        if not p.exists() or p.is_symlink():
            continue
        info = elfinfo.parse_file(p)
        abi = f"{info['bits']}-bit {info['machine']}" if info else "script/texto"
        need = ", ".join(_noncore(info["needed"])) if info else "—"
        rows.append([f"`{name}`", f"{p.stat().st_size // 1024} KiB", abi, sha256_file(p)[:12], need or "(só core)", papel, nodes, sol, f"**{cls}**"])
    return _table(["binário", "tam.", "ABI", "sha256[:12]", "DT_NEEDED (fora do core)", "papel", "nós/interfaces", "solução A10", "classe"], rows)


def block_libs(root: Path) -> str:
    fam: dict[str, dict] = {}
    unclassified = 0
    for p in sorted((root / "system/lib").glob("*.so")):
        if p.is_symlink():
            continue
        for rx, label, origem, sol, cls in LIB_FAMILIES:
            if re.search(rx, p.name):
                d = fam.setdefault(label, {"origem": origem, "sol": sol, "cls": cls, "n": 0, "bytes": 0, "ex": []})
                d["n"] += 1
                d["bytes"] += p.stat().st_size
                if len(d["ex"]) < 4:
                    d["ex"].append(p.name)
                break
        else:
            unclassified += 1
    rows = [[k, v["origem"], v["n"], f"{v['bytes'] // 1024} KiB", ", ".join(f"`{e}`" for e in v["ex"]), v["sol"], f"**{v['cls']}**"] for k, v in fam.items()]
    rows.append(["restante de `lib/` (AOSP 7.1, GMS/WebView e JNI de apps)", "AOSP/Google/apps", unclassified, "—", "—",
                 "substituído pelo AOSP 10 / pelos apps escolhidos", "**substituir**"])
    return _table(["família", "origem", "arquivos", "tamanho", "exemplos", "solução A10", "classe"], rows)


# --------------------------------------------------------------------------------------------
def _apk_class(pkg: str, path: str, cert: str | None, nwd_cert: str, ) -> tuple[str, str, str]:
    """(origem, classe, justificativa) por pacote."""
    if pkg.startswith(("com.google.android.", "com.android.vending", "com.android.chrome")):
        return "Google (GMS/Play/Chrome/YouTube)", "descartar", "não redistribuível; instalação pelo proprietário (GApps) fica fora da imagem"
    if pkg.startswith("com.android.webview"):
        return "AOSP/Chromium", "substituir", "WebView do AOSP 10"
    if pkg in ("com.nwd.kernel", "com.nwd.setting.service"):
        return "NWD", "adaptar", "ponte MCU (ttyS3) e configurações; ver ADR-006..009 (leitura por callback)"
    if pkg in ("com.nwd.radio.service", "com.nwd.radio", "com.nwd.can.setting", "com.nwd.can.help", "com.nwd.backcar", "com.nwd.audioset", "com.bt.bc03", "com.nwd.bt.music"):
        return "NWD", "adaptar", "fonte de rádio/CAN/ré/áudio/BT; só rodam com a camada NWD e permissões de plataforma"
    if pkg.startswith("com.nwd."):
        return "NWD", "substituir", "UI/atalho que o Shell do 308 OS substitui, ou utilitário de fábrica"
    if pkg in ("com.android.launcher", "com.android.car.setting"):
        return "NWD (launcher/ajustes)", "substituir", "Shell do 308 OS é o HOME"
    if pkg.startswith("com.android.setting.gps"):
        return "NWD (monitor GPS)", "descartar", "utilitário de fábrica"
    return "AOSP 7.1", "substituir", "equivalente no AOSP 10"


def block_apks(root: Path) -> str:
    from .. import apkinspect  # import tardio: apkinspect fica em toolkit/

    items = []
    for p in sorted(list((root / "system/app").rglob("*.apk")) + list((root / "system/priv-app").rglob("*.apk"))):
        r = apkinspect.inspect_apk(p, with_strings=False)
        m = r["manifest"] if isinstance(r["manifest"], dict) else {}
        c = apkcert.apk_cert(p) or {}
        items.append((p, r, m, c))
    groups: dict[str, str] = {}
    for _p, _r, _m, c in items:
        sha = c.get("sha256")
        if sha and sha not in groups:
            groups[sha] = f"C{len(groups) + 1}"
    nwd_cert = next((c.get("sha256") for _p, _r, m, c in items if m.get("package") == "com.nwd.radio.service"), "")
    rows = []
    for p, r, m, c in items:
        pkg = m.get("package") or "?"
        origem, cls, why = _apk_class(pkg, str(p), c.get("sha256"), nwd_cert or "")
        sha = c.get("sha256")
        sui = m.get("sharedUserId") or ""
        priv = "sim" if "/priv-app/" in str(p).replace("\\", "/") else "não"
        # sharedUserId `android.uid.*` só é concedido se o cert bater com o da plataforma
        plat = f"sim ({sui})" if sui.startswith("android.uid.") else ("só entre apps NWD" if sui else "não")
        rows.append([f"`{pkg}`", r["size"] // 1024 and f"{r['size'] // 1024} KiB", m.get("versionCode"), sui or "-",
                     f"{m.get('minSdk') or '-'}/{m.get('targetSdk') or '-'}", ",".join(r["abis"]) or "-",
                     groups.get(sha, "sem v1") if sha else "sem v1", priv, plat, origem, f"**{cls}**", why])
    legend = ["", "Certificados (SHA-256 do certificado de assinatura v1, `META-INF/*.RSA`):", ""]
    cnt = {}
    for _p, _r, _m, c in items:
        if c.get("sha256"):
            cnt[c["sha256"]] = cnt.get(c["sha256"], 0) + 1
    subj = {c["sha256"]: f"CN={c.get('subject_cn')}, O={c.get('subject_o')}" for _p, _r, _m, c in items if c.get("sha256")}
    for sha, g in groups.items():
        legend.append(f"- **{g}** `{sha}` — {subj[sha]}; {cnt[sha]} APK(s)")
    return _table(["pacote", "tam.", "versionCode", "sharedUserId", "min/target SDK", "ABIs nativas", "cert", "priv-app?", "cert de plataforma (via sharedUserId)", "origem", "classe", "justificativa"], rows) + "\n" + "\n".join(legend)


# --------------------------------------------------------------------------------------------
def replace_block(doc: str, name: str, body: str) -> str:
    pat = re.compile(rf"(<!-- BEGIN GENERATED:{re.escape(name)} -->\n).*?(\n<!-- END GENERATED:{re.escape(name)} -->)", re.S)
    if not pat.search(doc):
        raise SystemExit(f"marcador GENERATED:{name} ausente em {doc[:40]!r}...")
    return pat.sub(lambda m: m.group(1) + body + m.group(2), doc)


def live_modules(modules_txt: Path) -> set[str]:
    if not modules_txt.exists():
        return set()
    return {ln.split()[0] for ln in modules_txt.read_text(errors="replace").splitlines() if ln.strip()}


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--root", default="firmware/extracted/S212101")
    ap.add_argument("--doc", default="docs/firmware/A10_REUSE_MATRIX.md")
    ap.add_argument("--modules-txt", default="diagnostics/session_20261127_121524_full/kernel/modules.txt")
    a = ap.parse_args(argv)
    root, doc_path = Path(a.root), Path(a.doc)
    if not (root / "system").is_dir():
        print(f"árvore extraída ausente: {root}", file=sys.stderr)
        return 2
    live = live_modules(Path(a.modules_txt))
    doc = doc_path.read_text(encoding="utf-8")
    for name, fn in (("modules", lambda: block_modules(root, live)), ("hals", lambda: block_hals(root)),
                     ("bins", lambda: block_bins(root)), ("libs", lambda: block_libs(root)), ("apks", lambda: block_apks(root))):
        doc = replace_block(doc, name, fn())
    doc_path.write_text(doc, encoding="utf-8", newline="\n")
    print(f"ok: {doc_path}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
