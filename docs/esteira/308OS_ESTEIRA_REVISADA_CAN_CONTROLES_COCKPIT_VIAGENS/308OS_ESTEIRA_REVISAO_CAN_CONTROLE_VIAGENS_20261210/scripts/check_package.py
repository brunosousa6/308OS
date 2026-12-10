#!/usr/bin/env python3
"""Sanity checks for the instruction package; NEVER validates actual firmware."""
import hashlib
import json
import pathlib
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
EXPECTED = [
    "LEIA_PRIMEIRO.md", "00_PROMPT_MESTRE_CLAUDE.md", "01_BASE_E_DECISOES.md",
    "02_RAISE_CONSULTA_ATIVA.md", "03_TANQUE_BSI.md", "04_ETANOL_ECU.md",
    "05_CONSUMO_E_CONFIANCA.md", "06_COCKPIT_V2_EXECUCAO.md",
    "07_ROM_06_E_OTA.md", "08_AGENTES_SKILLS_E_ECONOMIA.md",
    "09_ENSAIO_CAMPO_ATIVO.md", "10_TESTES_GATES_ENTREGA.md",
    "11_REFERENCIAS_VERIFICADAS.md", "TAREFAS.csv",
    "FONTES_ORIGINAIS/308OS_PROMPT_COCKPIT_V2_CLAUDE_ORIGINAL.md",
    "modelos/RAISE_ACTIVE_CONTRACT.json", "modelos/RAISE_ENSAIO.csv",
    "modelos/MATRIZ_FONTES_TANQUE_ETANOL.csv", "modelos/gates_06_TEMPLATE.json",
    "modelos/NEXT_TASK_TEMPLATE.md", "modelos/RELATORIO_FINAL_TEMPLATE.md",
    "scripts/check_gates.py", "scripts/check_package.py", "scripts/test_check_gates.py",
    "scripts/iniciar_claude.ps1",
]
ORIGINAL_SHA = "2aa3e560932b6635247d914a42cd13fa056c8954d946b1739194e137b59f4204"


def run():
    err = []
    for p in EXPECTED:
        f = ROOT / p
        if not f.is_file() or f.stat().st_size <= 0:
            err.append(f"missing-or-empty: {p}")
    src = ROOT / "FONTES_ORIGINAIS" / "308OS_PROMPT_COCKPIT_V2_CLAUDE_ORIGINAL.md"
    if src.is_file():
        h = hashlib.sha256(src.read_bytes()).hexdigest()
        if h != ORIGINAL_SHA:
            err.append(f"cockpit-original-SHA-mismatch: {h}")
    for p in ["modelos/RAISE_ACTIVE_CONTRACT.json", "modelos/gates_06_TEMPLATE.json"]:
        try:
            json.loads((ROOT / p).read_text(encoding="utf-8"))
        except Exception as e:
            err.append(f"invalid-JSON: {p}: {e}")
    if err:
        print("ERROS DO PACOTE (nao do firmware):\n" + "\n".join(err))
        return 1
    print(f"PACOTE OK: {len(EXPECTED)} arquivos obrigatorios; cockpit original SHA verificado")
    return 0


if __name__ == "__main__":
    sys.exit(run())
