"""Recovery Manager — catálogo de backups, validação, comparação firmware × hardware e instruções.

NÃO executa flash em nenhuma hipótese nesta fase.
"""
from __future__ import annotations

from pathlib import Path

from . import backup
from .fwlib import props as propslib

EXPECTED = {"device": "t3-k2001-nwd", "hardware": "sun8iw11p1", "platform": "t3", "abi": "armeabi-v7a"}

PROCEDURES = [
    {"id": "R0", "name": "Reinstalar APK/launcher 308 OS (camada app)", "risk": "baixo", "status": "disponível",
     "requires": ["ADB"], "steps": ["adb uninstall br.os308.shell (ou desativar como HOME em Configurações)"]},
    {"id": "R1", "name": "Restaurar arquivos de /system a partir de backup de arquivos", "risk": "médio", "status": "bloqueado",
     "requires": ["ADB root", "backup verificado", "autorização"], "steps": ["remount rw — proibido nesta fase"]},
    {"id": "R2", "name": "Atualização NWD por pendrive (menu Sistema → Atualização)", "risk": "alto", "status": "não verificado",
     "requires": ["firmware oficial NWD K2001N com checksum", "procedimento confirmado pelo fabricante"], "steps": []},
    {"id": "R3", "name": "PhoenixSuit / PhoenixCard (modo FEL ou cartão SD)", "risk": "alto", "status": "não verificado",
     "requires": ["imagem IMAGEWTY compatível com a placa", "acesso a FEL (botão/ponto de teste) ou boot por SD"], "steps": []},
    {"id": "R4", "name": "Restaurar partições do backup próprio via FEL/sunxi-fel", "risk": "alto", "status": "pesquisa",
     "requires": ["backup de partições verificado", "FEL funcional", "procedimento testado em bancada"], "steps": []},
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
    lines += ["", "## Procedimentos conhecidos", "", "| ID | Procedimento | Risco | Status | Pré-requisitos |", "|---|---|---|---|---|"]
    for p in PROCEDURES:
        lines.append(f"| {p['id']} | {p['name']} | {p['risk']} | {p['status']} | {'; '.join(p['requires'])} |")
    real_ok = [c for c in cat if c["verified"] and not c["simulated"] and c["kind"] == "partitions"]
    lines += ["", "## Situação", "",
              "- Recuperação de partições: **" + ("backup real íntegro existe (cobertura completa, sha256sum), mas a RESTAURAÇÃO continua NÃO VERIFICADA" if real_ok else "NÃO DISPONÍVEL") + "**",
              "- Nenhum firmware pode ser considerado pronto para instalação sem um procedimento de recuperação TESTADO (docs/recovery/RECOVERY_PLAN.md)."]
    return "\n".join(lines) + "\n"
