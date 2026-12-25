"""Recovery Manager — catálogo de backups, validação, comparação firmware × hardware e instruções.

NÃO executa flash em nenhuma hipótese nesta fase.
"""
from __future__ import annotations

from pathlib import Path

from . import backup
from .fwlib import props as propslib

EXPECTED = {"device": "t3-k2001-nwd", "hardware": "sun8iw11p1", "platform": "t3", "abi": "armeabi-v7a"}

# Escala R0–R4 ÚNICA, definida em docs/recovery/RECOVERY_CHECKLIST.md (RECOVERY_PLAN.md só mapeia falha -> nível).
# Atualização de MCU não é nível: é PROIBIDA (sem procedimento conhecido).
PROCEDURES = [
    {"id": "R0", "name": "Backup B3 íntegro em 2 cópias (pré-requisito de todos os níveis)", "risk": "baixo", "status": "parcial",
     "requires": ["backup by-name com SHA-256", "2ª cópia em outro meio (offline)"],
     "steps": [], "note": "integridade de arquivos NÃO prova restauração"},
    {"id": "R1", "name": "Reinstalar APK/launcher 308 OS (camada app)", "risk": "baixo", "status": "disponível",
     "requires": ["ADB"], "steps": ["adb install -r -d <APK anterior>; ou escolher outro HOME em Configurações (adb uninstall só em último caso: apaga viagens, abastecimentos e ajustes)"]},
    {"id": "R2", "name": "Restaurar system pelo recovery NWD (ou atualização oficial por pendrive)", "risk": "alto", "status": "não verificado",
     "requires": ["R0 comprovado", "recovery acessível (ADB por USB/console; sem Wi-Fi)", "firmware oficial NWD K2001N com checksum ou system.img do backup",
                  "remount rw via ADB root é PROIBIDO nesta fase (não é rota de recuperação)"], "steps": []},
    {"id": "R3", "name": "Restaurar eMMC por bancada: FEL/sunxi-fel, PhoenixSuit/PhoenixCard", "risk": "alto", "status": "não verificado",
     "requires": ["imagem IMAGEWTY compatível com a placa ou backup de partições verificado",
                  "FEL é recurso da família Allwinner (provável; 1f3a:efe8) e depende de acesso a USB OTG e da placa: porta OTG AINDA NÃO identificada nesta central (cabo A–A falhou)",
                  "ou boot por SD (não verificado)", "procedimento testado em bancada (2ª unidade/placa de mesmo SoC)"], "steps": []},
    {"id": "R4", "name": "Unidade sem boot, sem recovery e sem FEL (inclui falha de MCU)", "risk": "alto", "status": "sem procedimento",
     "requires": ["R3 comprovado em bancada ou unidade sobressalente idêntica", "documentação do fabricante NWD (inexistente no repositório)",
                  "atualização de MCU permanece PROIBIDA"], "steps": []},
]


# Fatos de armazenamento relevantes à recuperação (fonte: coleta real, sessão session_20261127_121524_full; ignorada pelo Git)
STORAGE_FACTS = [
    {"fact": "eMMC mmcblk0 com mmcblk0boot0 e mmcblk0boot1 (4 MiB cada) e mmcblk0p3 (1 KiB; provável contêiner de partição estendida)",
     "status": "confirmado", "source": "partitions/proc_partitions.txt:6,21-22"},
    {"fact": "by-name com 16 partições (bootloader p2, env p5, boot p6, nwdprivate p7, carconfig p8, Reserve0 p9, persistent p10, "
             "nwdconfig p11, system p12, misc p13, recovery p14, cache p15, metadata p16, private p17, alog p18, UDISK p1)",
     "status": "confirmado", "source": "partitions/byname.txt; kernel/cmdline.txt (partitions=)"},
    {"fact": "carconfig (p8) montada rw em /nwdappconfig (ext4); NÃO é /system — qualquer escrita nela é fora do escopo desta fase",
     "status": "confirmado", "source": "partitions/mounts.txt:15"},
    {"fact": "kernel 3.10.65 sem SELinux compilado (config.gz: '# CONFIG_SECURITY is not set', sem linhas SELINUX) e SELinux Disabled "
             "(getenforce, ro.boot.selinux=disabled): contextos SELinux em overlays são metadado inerte",
     "status": "confirmado", "source": "kernel/config.gz:3368; kernel/selinux.txt:1; hardware/getprop.txt:177"},
    {"fact": "FEL (BootROM Allwinner, USB 1f3a:efe8) é recurso da família; acesso depende de USB OTG e da placa — porta OTG da central "
             "ainda NÃO identificada; cabo A–A falhou",
     "status": "provável (família) / não verificado (esta placa)", "source": "docs/hardware/HARDWARE.md:42,55"},
]


def check_compat(fw_props: dict[str, str], device: dict | None = None) -> dict:
    """Compara propriedades de um firmware com o hardware esperado (ou o identificado)."""
    ident = propslib.android_identity(fw_props)
    target = dict(EXPECTED)
    if device:
        target.update({k: v for k, v in {"device": device.get("device"), "hardware": device.get("hardware"),
                                         "platform": device.get("platform")}.items() if v})
    checks = {
        "device": fw_props.get("ro.product.device") == target["device"],
        "hardware": fw_props.get("ro.hardware") == target["hardware"],
        "platform": fw_props.get("ro.board.platform") == target["platform"],
        "abi": target["abi"] in (fw_props.get("ro.product.cpu.abilist") or fw_props.get("ro.product.cpu.abi") or ""),
        "android_consistent": ident["consistent"] is not False,
    }
    verdict = "compatível (mesma identidade)" if all(checks.values()) else (
        "INCOMPATÍVEL" if not checks["hardware"] or not checks["abi"] else "não verificado — identidade de placa diferente")
    return {"checks": checks, "identity": ident, "verdict": verdict,
            "note": "Mesmo SoC não implica compatibilidade: placa, MCU, tela e áudio também precisam bater."}


def catalog_and_validate() -> list[dict]:
    out = []
    for c in backup.catalog():
        v = backup.verify(Path(c["path"]))
        c["verified"] = v["all_ok"]
        c["status"] = v["status"]
        c["coverage"] = (v.get("coverage") or {}).get("text")
        c["algos"] = sorted({str(i.get("remote_algo")) for i in v["items"] if i.get("remote_algo")})
        # política de hash (D1 pendente) e recuperação são campos SEPARADOS: a verificação padrão nunca aceita sha1-origin+sha256 como ÍNTEGRO
        c["hash_policies"] = sorted({str(i.get("hash_policy")) for i in v["items"] if i.get("hash_policy")})
        c["scope_coverage"] = (v.get("scope_coverage") or {}).get("text")
        c["recovery_status"] = (v.get("recovery_status") or {}).get("status", "não verificado")
        c["problems"] = [i["item"] for i in v["items"] if not i["ok"]] + v["partials"]
        out.append(c)
    return out


def instructions() -> str:
    cat = catalog_and_validate()
    lines = ["# Instruções de recuperação — geradas pelo 308 OS Toolkit", "",
             "> Nenhum procedimento abaixo é executado automaticamente. Flash está DESABILITADO nesta fase.", "",
             "## Backups disponíveis"]
    if not cat:
        lines.append("- Nenhum backup encontrado em backups/. **Sem backup não há recuperação possível.**")
    for c in cat:
        tag = " (SIMULADO)" if c["simulated"] else ""
        lines.append(f"- `{c['name']}`{tag}: {c['kind']}, {c['items']} itens, verificado={c['verified']} ({c['status']}"
                     + (f", cobertura {c['coverage']}, hash remoto {'/'.join(c['algos']) or 'n/d'}" if c["coverage"] else "")
                     + (f", escopo declarado {c['scope_coverage']}" if c.get("scope_coverage") else "")
                     + f", recuperação: {c.get('recovery_status', 'não verificado')}" + ")"
                     + (f", problemas: {', '.join(c['problems'])}" if c["problems"] else ""))
    lines += ["", "## Fatos de armazenamento (coleta real)", ""]
    for f in STORAGE_FACTS:
        lines.append(f"- [{f['status']}] {f['fact']} (fonte: `{f['source']}`)")
    lines += ["", "## Procedimentos conhecidos", "", "| ID | Procedimento | Risco | Status | Pré-requisitos |", "|---|---|---|---|---|"]
    for p in PROCEDURES:
        lines.append(f"| {p['id']} | {p['name']} | {p['risk']} | {p['status']} | {'; '.join(p['requires'])} |")
    real_ok = [c for c in cat if c["verified"] and not c["simulated"] and c["kind"] == "partitions"]
    lines += ["", "## Situação", "",
              "- Recuperação de partições: **" + ("backup real íntegro existe (cobertura completa, sha256sum), mas a RESTAURAÇÃO continua NÃO VERIFICADA" if real_ok else "NÃO DISPONÍVEL") + "**",
              "- Nenhum firmware pode ser considerado pronto para instalação sem um procedimento de recuperação TESTADO (docs/recovery/RECOVERY_PLAN.md)."]
    return "\n".join(lines) + "\n"
