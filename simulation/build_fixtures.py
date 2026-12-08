"""Gera simulation/fixtures/ (idempotente).

Valores reais vêm de docs/diagnostico_inicial.md. Tudo que está marcado SIMULATED/placeholder
(nomes de partição, kernel, UARTs, HALs) é inventado só para exercitar os parsers.
Uso: python simulation/build_fixtures.py
"""
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent / "fixtures"

SHELL = {
"getprop.txt": r"""[dalvik.vm.heapsize]: [384m]
[persist.sys.backcar.di.enable]: [0]
[ro.board.platform]: [t3]
[ro.boot.serialno]: [SIM0000000000]
[ro.build.date]: [Mon Feb 20 09:29:23 CST 2023]
[ro.build.display.id]: [K2001N_LTDZ_S212101.20230220.092923]
[ro.build.fingerprint]: [Allwinner/t3_k2001_nwd/t3-k2001-nwd:7.1.1/NMF27D/20221228:user/test-keys]
[ro.build.id]: [NMF27D]
[ro.build.type]: [user]
[ro.build.tags]: [test-keys]
[ro.build.version.release]: [7.1.1]
[ro.build.version.sdk]: [25]
[ro.build.version.security_patch]: [2017-03-05]
[ro.debuggable]: [1]
[ro.hardware]: [sun8iw11p1]
[ro.nwd.internal.path]: [/mnt/media_rw/sdcard]
[ro.nwd.mapcard.path]: [/mnt/media_rw/mapcard]
[ro.nwd.mediacard.path]: [/mnt/media_rw/card]
[ro.product.board]: [exdroid]
[ro.product.brand]: [Allwinner]
[ro.product.cpu.abi]: [armeabi-v7a]
[ro.product.cpu.abilist]: [armeabi-v7a,armeabi]
[ro.product.device]: [t3-k2001-nwd]
[ro.product.manufacturer]: [Allwinner]
[ro.product.model]: [QUAD-CORE T3 k2001-nwd]
[ro.recovery.mode]: [mcu]
[ro.secure]: [1]
[ro.serialno]: [SIM0000000000]
[ro.sf.lcd_density]: [160]
[sys.nwd.mcu.state]: [1]
[sys.nwd.support.carplay]: [false]
[sys.nwd.support.hicar]: [false]
[wifi.interface.mac]: [02:00:00:aa:bb:cc]
[wlan.hardware.info]: [xradio:xr829]
""",
"cpuinfo.txt": "".join(
    f"processor\t: {i}\nmodel name\t: ARMv7 Processor rev 5 (v7l)\nFeatures\t: half thumb fastmult vfp edsp neon vfpv3 tls vfpv4 idiva idivt vfpd32 lpae evtstrm\nCPU implementer\t: 0x41\nCPU architecture: 7\nCPU part\t: 0xc07\nCPU revision\t: 5\n\n"
    for i in range(4)) + "Hardware\t: sun8iw11p1\nRevision\t: 0000\nSerial\t\t: 0000000000000000SIMULATED\n",
"meminfo.txt": "MemTotal:        2097152 kB\nMemFree:          612400 kB\nBuffers:           41200 kB\nCached:           702300 kB\nSwapTotal:             0 kB\n",
"partitions.txt": """major minor  #blocks  name

  93        0      16384 nanda
  93        8      16384 nandb
  93       16      32768 nandc
  93       24    2097152 nandd
  93       32      16384 nande
  93       40      32768 nandf
  93       48     524288 nandg
  93       56      16384 nandh
  93       64      16384 nandi
  93       72   26214400 nandj
 179        0   30535680 mmcblk0
""",
"byname.txt": "".join(
    f"lrwxrwxrwx root     root              1970-01-01 00:00 {n} -> /dev/block/{d}\n" for n, d in [
        ("boot-resource", "nanda"), ("env", "nandb"), ("boot", "nandc"), ("system", "nandd"), ("misc", "nande"),
        ("recovery", "nandf"), ("cache", "nandg"), ("private", "nandh"), ("frp", "nandi"), ("UDISK", "nandj")]),
"mounts.txt": """rootfs / rootfs ro,seclabel 0 0
/dev/block/by-name/system /system ext4 ro,seclabel,noatime,nodiratime 0 0
/dev/block/by-name/UDISK /data ext4 rw,seclabel,nosuid,nodev,noatime 0 0
/dev/block/by-name/cache /cache ext4 rw,seclabel,nosuid,nodev,noatime 0 0
""",
"packages_system.txt": "".join(f"package:/system/{p}.apk={n}\n" for p, n in [
    ("priv-app/NwdKernel/NwdKernel", "com.nwd.kernel"), ("app/NwdMyCar/NwdMyCar", "com.nwd.mycar"),
    ("app/CanSetting/CanSetting", "com.nwd.can.setting"), ("app/CanHelp/CanHelp", "com.nwd.can.help"),
    ("app/AudioSet/AudioSet", "com.nwd.audioset"), ("app/Radio/Radio", "com.nwd.radio"),
    ("app/RadioService/RadioService", "com.nwd.radio.service"), ("app/BtMusic/BtMusic", "com.nwd.bt.music"),
    ("app/NwdPhone/NwdPhone", "com.nwd.android.phone"), ("app/BackCar/BackCar", "com.nwd.backcar"),
    ("priv-app/SettingService/SettingService", "com.nwd.setting.service"),
    ("app/FactorySetting/FactorySetting", "com.nwd.factory.setting"),
    ("app/WholeMachine/WholeMachine", "com.nwd.whole.machine"), ("app/CarSetting/CarSetting", "com.android.car.setting"),
    ("app/Launcher2/Launcher2", "com.android.launcher"), ("priv-app/Settings/Settings", "com.android.settings")]),
"packages_3rd.txt": "".join(f"package:/data/app/{n}-1/base.apk={n}\n" for n in [
    "com.spotify.music", "com.google.android.apps.maps", "gb.xxy.hr", "com.pittvandewitt.viperfx", "org.prowl.torque"]),
"df.txt": """Filesystem            1K-blocks    Used Available Use% Mounted on
/dev/block/by-name/system  1998672 1296120    702552  65% /system
/dev/block/by-name/UDISK  26214400 8703180  17511220  34% /data
/dev/block/by-name/cache    507904   12340    495564   3% /cache
""",
"ls_system_lib_hw.txt": "".join(f"-rw-r--r-- root root 4096 2023-02-20 09:29 {f}\n" for f in [
    "audio.primary.exdroid.so", "gralloc.sun8iw11p1.so", "hwcomposer.sun8iw11p1.so", "lights.sun8iw11p1.so"]),
"tty_drivers.txt": """/dev/tty             /dev/tty        5       0 system:/dev/tty
/dev/console         /dev/console    5       1 system:console
uart                 /dev/ttyS       4 64-71 serial
pty_slave            /dev/pts      136 0-1048575 pty:slave
""",
"dev_tty.txt": "".join(f"/dev/ttyS{i}\n" for i in range(5)),
"modules.txt": "xradio_wlan 262144 0 - Live 0x00000000\nxradio_core 524288 1 xradio_wlan, Live 0x00000000\n",
"dumpsys_package.txt": """SIMULATED dumpsys output - the real structure (activities, services, receivers, permissions)
of NWD packages is UNKNOWN until collected from the head unit. No intents/actions are invented here.
Packages:
  Package [SIMULATED]
    versionName=SIMULATED
""",
# 14_deploy_apk -Simulate: versionCode instalado e INVENTADO (placeholder), so exercita o fluxo do script.
"dumpsys_package_os308_eval.txt": """SIMULATED dumpsys output - versionCode is a PLACEHOLDER, not read from the head unit.
Packages:
  Package [br.os308.shell.eval] (SIMULATED):
    versionCode=32 minSdk=25 targetSdk=25
    versionName=SIMULATED
""",
"dumpsys_package_os308_launcher.txt": """SIMULATED dumpsys output - versionCode is a PLACEHOLDER, not read from the head unit.
Packages:
  Package [br.os308.shell] (SIMULATED):
    versionCode=32 minSdk=25 targetSdk=25
    versionName=SIMULATED
""",
}

ENTRIES = [
    {"exact": "adb devices -l", "text": "List of devices attached\nSIM-10.218.76.34:5555 device product:K2001N_LTDZ_S212101 model:QUAD_CORE_T3_k2001_nwd device:t3-k2001-nwd transport_id:1\n"},
    {"regex": r"^adb connect ", "text": "connected to SIM-10.218.76.34:5555\n"},
    {"regex": r"^adb (disconnect|start-server|reconnect)", "text": ""},
    {"exact": "adb get-state", "text": "device\n"},
    {"exact": "id", "text": "uid=0(root) gid=0(root) groups=0(root),1004(input),1007(log),1011(adb),1015(sdcard_rw),3002(net_bt),3003(inet),3009(readproc) context=u:r:su:s0\n"},
    {"exact": "getprop", "file": "getprop.txt"},
    {"regex": r"^getprop ro\.product\.device$", "text": "t3-k2001-nwd\n"},
    {"regex": r"^getprop ro\.build\.version\.sdk$", "text": "25\n"},
    {"exact": "cat /proc/cpuinfo", "file": "cpuinfo.txt"},
    {"exact": "cat /proc/meminfo", "file": "meminfo.txt"},
    {"exact": "uname -a", "text": "Linux localhost 3.10.65 #1 SMP PREEMPT SIMULATED armv7l\n"},
    {"exact": "cat /proc/version", "text": "Linux version 3.10.65 (SIMULATED@builder) (gcc version 4.9 SIMULATED) #1 SMP PREEMPT\n"},
    {"exact": "wm size", "text": "Physical size: 1024x600\n"},
    {"exact": "wm density", "text": "Physical density: 160\n"},
    {"exact": "df", "file": "df.txt"},
    {"exact": "cat /proc/partitions", "file": "partitions.txt"},
    {"regex": r"^ls -d /dev/block/by-name", "text": "/dev/block/by-name\n"},
    {"regex": r"^ls -l /dev/block/.*by-name", "file": "byname.txt"},
    {"exact": "cat /proc/mounts", "file": "mounts.txt"},
    {"exact": "cat /proc/cmdline", "text": "console=ttyS0,115200 init=/init androidboot.hardware=sun8iw11p1 androidboot.serialno=SIM000 SIMULATED\n"},
    {"regex": r"^cat /proc/mtd", "text": ""},
    {"regex": r"^getenforce", "text": "Permissive\n"},
    {"exact": "pm list packages -f -s", "file": "packages_system.txt"},
    {"exact": "pm list packages -f -3", "file": "packages_3rd.txt"},
    {"regex": r"^dumpsys package br\.os308\.shell\.eval$", "file": "dumpsys_package_os308_eval.txt"},
    {"regex": r"^dumpsys package br\.os308\.shell$", "file": "dumpsys_package_os308_launcher.txt"},
    # 14_deploy_apk -Simulate: chave = "adb install -r [-d] <nome do apk>"; nome com 'incompatible' simula assinatura divergente.
    {"regex": r"^adb install -r (-d )?\S*incompatible\S*$", "text": "Performing Streamed Install\nadb: failed to install SIMULATED.apk: Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE: Package br.os308.shell signatures do not match the previously installed version; ignoring!]\n"},
    {"regex": r"^adb install -r (-d )?\S+$", "text": "Performing Streamed Install\nSuccess\n"},
    {"regex": r"^dumpsys package ", "file": "dumpsys_package.txt"},
    {"regex": r"^cmd package resolve-activity", "text": "priority=0 preferredOrder=0 match=0x108000 specificIndex=-1 isDefault=true\ncom.android.launcher/com.android.launcher2.Launcher\n"},
    {"regex": r"^ls -l /system/lib/hw", "file": "ls_system_lib_hw.txt"},
    {"regex": r"^ls -l /(system|vendor)/", "text": "-rw-r--r-- root root 1234 2023-02-20 09:29 SIMULATED.file\n"},
    {"regex": r"^ls /(system|vendor)/", "text": "/system/SIMULATED.file\n"},
    {"exact": "cat /proc/tty/drivers", "file": "tty_drivers.txt"},
    {"regex": r"^ls /dev/tty", "file": "dev_tty.txt"},
    {"exact": "cat /proc/modules", "file": "modules.txt"},
    {"regex": r"^ls -l /proc/config\.gz", "text": "-r--r--r-- root root 0 1970-01-01 00:00 /proc/config.gz\n"},
    {"regex": r"^dmesg", "text": "[    0.000000] SIMULATED dmesg line\n"},
    {"regex": r"^(sha256sum|sha1sum|md5sum) ", "text": ""},
    {"regex": r"^ls -l /dev/block$", "text": "SIMULATED\n"},
    {"regex": r"^ls -lR ", "text": "-rw-r--r-- root root 1234 2023-02-20 09:29 SIMULATED.file\n"},
    {"exact": "ls /", "text": "default.prop\ninit.rc\ninit.sun8iw11p1.rc\nueventd.rc\nsystem\nvendor\ndata\n"},
    {"regex": r"^find /system/lib ", "text": "/system/lib/hw/audio.primary.exdroid.so\n/system/lib/hw/hwcomposer.sun8iw11p1.so\n/system/lib/egl/libGLES_mali.so\n/system/lib/libSIMULATED_nwd_jni.so\n/system/lib/libc.so\n"},
    {"regex": r"^find /system/etc ", "text": "/system/etc/audio_policy.conf\n/system/etc/permissions/platform.xml\n/system/etc/hosts\n"},
    {"regex": r"^find ", "text": ""},
    {"regex": r"^cat /proc/bus/input/devices", "text": "I: Bus=0019 Vendor=0001 Product=0001 Version=0100\nN: Name=\"SIMULATED-keys\"\n"},
    {"regex": r"^ls /proc/device-tree", "text": ""},
    {"regex": r"^ls -l /sys/class/tty", "text": "SIMULATED\n"},
]

PROFILE = {
    "simulated": True,
    "source": "docs/diagnostico_inicial.md (2026-11-26); campos 'placeholder' são inventados para teste",
    "model": "QUAD-CORE T3 k2001-nwd", "device": "t3-k2001-nwd", "board": "exdroid", "platform": "t3",
    "hardware": "sun8iw11p1", "abi": ["armeabi-v7a", "armeabi"], "android": "7.1.1", "sdk": 25,
    "build": "K2001N_LTDZ_S212101.20230220.092923",
    "fingerprint": "Allwinner/t3_k2001_nwd/t3-k2001-nwd:7.1.1/NMF27D/20221228:user/test-keys",
    "security_patch": "2017-03-05", "build_type": "user", "debuggable": True, "adb_root": True,
    "screen": {"width": 1024, "height": 600, "density": 160}, "ram_kb": 2097152,
    "storage": {"data_gb": 25, "data_free_gb": 17, "system_gb": 1.9, "system_free_mb": 686},
    "wifi": "xradio:xr829", "last_known_ip": "10.218.76.34",
    "kernel": "placeholder: 3.10.65",
    "third_party_apps": ["com.spotify.music", "com.google.android.apps.maps", "gb.xxy.hr",
                         "com.pittvandewitt.viperfx", "org.prowl.torque"],
}


def main() -> None:
    (ROOT / "shell").mkdir(parents=True, exist_ok=True)
    (ROOT / "files" / "system").mkdir(parents=True, exist_ok=True)
    for name, text in SHELL.items():
        (ROOT / "shell" / name).write_text(text, encoding="utf-8", newline="\n")
    (ROOT / "files" / "system" / "build.prop").write_text(
        "# SIMULATED build.prop\n" + "\n".join(
            l[1:].replace("]: [", "=").rstrip("]") for l in SHELL["getprop.txt"].splitlines() if l.startswith("[ro.")) + "\n",
        encoding="utf-8", newline="\n")
    (ROOT / "shell_map.json").write_text(json.dumps({
        "_comment": "Mapa comando->fixture do modo simulação. PLACEHOLDERS não são verdade sobre a central.",
        "entries": ENTRIES}, indent=2, ensure_ascii=False), encoding="utf-8")
    (ROOT / "device_profile.json").write_text(json.dumps(PROFILE, indent=2, ensure_ascii=False), encoding="utf-8")
    print(f"fixtures geradas em {ROOT}")


if __name__ == "__main__":
    main()
