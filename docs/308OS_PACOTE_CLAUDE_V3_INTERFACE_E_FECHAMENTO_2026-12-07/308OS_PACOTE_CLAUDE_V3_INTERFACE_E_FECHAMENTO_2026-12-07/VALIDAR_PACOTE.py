#!/usr/bin/env python3
"""Verificação somente leitura do pacote de instruções; não testa o app."""

import argparse
import csv
import hashlib
import json
from pathlib import Path
import re
import sys


def validate(root):
    errors = []
    root = root.resolve()
    hashes = {}
    manifest_path = root / "SHA256SUMS.txt"
    if not manifest_path.is_file():
        return ["SHA256SUMS.txt ausente"], {}
    for line in manifest_path.read_text(encoding="utf-8").splitlines():
        match = re.fullmatch(r"([0-9a-f]{64})  (.+)", line)
        if not match:
            errors.append("Linha inválida na lista de hashes")
            continue
        digest, name = match.groups()
        path = Path(name)
        if path.is_absolute() or ".." in path.parts or name in hashes:
            errors.append("Caminho inválido ou duplicado: " + name)
            continue
        hashes[name] = digest
        file = root / path
        if file.is_symlink() or not file.is_file():
            errors.append("Arquivo ausente ou link simbólico: " + name)
        elif hashlib.sha256(file.read_bytes()).hexdigest() != digest:
            errors.append("Hash divergente: " + name)

    actual = {p.relative_to(root).as_posix() for p in root.rglob("*")
              if p.is_file() and p != manifest_path}
    for name in sorted(actual - set(hashes)):
        errors.append("Arquivo fora da lista de hashes: " + name)
    for path in root.rglob("*"):
        if path.is_symlink():
            errors.append("Link simbólico não permitido: " + str(path))

    required = ["00_LEIA_PRIMEIRO.md", "01_INSTRUCOES_MESTRAS.md",
                "02_AGENTES_E_ESFORCO.md", "03_CORRECOES_DE_CONFIABILIDADE.md",
                "04_ESPECIFICACAO_FRONTEND.md", "05_VALIDACAO_VISUAL_E_FUNCIONAL.md",
                "06_SKILLS_FERRAMENTAS_E_REPOSITORIOS.md", "07_ATUALIZACAO_E_VISITA.md",
                "08_BACKLOG.csv", "09_MANIFESTO_DA_REVISAO.json",
                "10_MATRIZ_VISUAL.csv", "PROMPT_INICIAL.txt"]
    for name in required:
        if not (root / name).is_file():
            errors.append("Documento obrigatório ausente: " + name)

    parsed = {}
    for path in root.rglob("*.json"):
        try:
            parsed[path.relative_to(root).as_posix()] = json.loads(path.read_text(encoding="utf-8-sig"))
        except (UnicodeError, ValueError) as exc:
            errors.append("JSON inválido: " + path.name + " — " + str(exc))

    def table(name):
        try:
            with (root / name).open(encoding="utf-8-sig", newline="") as handle:
                rows = list(csv.DictReader(handle, delimiter=";"))
            if any(None in row for row in rows):
                errors.append("CSV com colunas excedentes: " + name)
            return rows
        except (OSError, UnicodeError, csv.Error) as exc:
            errors.append("CSV inválido: " + name + " — " + str(exc))
            return []

    tasks = table("08_BACKLOG.csv")
    visuals = table("10_MATRIZ_VISUAL.csv")
    ids = [r.get("id", "") for r in tasks]
    expected = ["V3-" + str(i).zfill(2) for i in range(18)]
    if sorted(ids) != expected:
        errors.append("Backlog deve conter V3-00 a V3-17 uma vez cada")
    graph = {r.get("id", ""): [d.strip() for d in r.get("dependencias", "").split(",") if d.strip()]
             for r in tasks}
    color = {}

    def visit(node):
        if color.get(node) == 1:
            errors.append("Ciclo no backlog: " + node)
            return
        if color.get(node) == 2:
            return
        color[node] = 1
        for dependency in graph[node]:
            if dependency not in graph:
                errors.append("Dependência ausente: " + dependency)
            else:
                visit(dependency)
        color[node] = 2

    for node in graph:
        visit(node)
    if sorted(r.get("id", "") for r in visuals) != ["UI-" + str(i).zfill(2) for i in range(1, 21)]:
        errors.append("Matriz deve conter UI-01 a UI-20 uma vez cada")
    for row in visuals:
        if row.get("api_alvo") != "API25" or row.get("proveniencia") != "SIMULADO":
            errors.append("API/proveniência incorretas: " + row.get("id", "?"))
        if row.get("resultado_inicial") != "nao_executado":
            errors.append("Resultado inicial não pode antecipar execução: " + row.get("id", "?"))
    briefs = list((root / "agentes").glob("*.md"))
    if len(briefs) != 12:
        errors.append("Esperados 12 contratos individuais de agentes")

    for path in root.rglob("*.md"):
        body = path.read_text(encoding="utf-8")
        for target in re.findall(r"\[[^\]]+\]\(([^)]+)\)", body):
            if "://" in target or target.startswith(("#", "mailto:", "sandbox:")):
                continue
            local = target.split("#", 1)[0]
            if local and not (path.parent / local).exists():
                errors.append("Referência local ausente em " + path.name + ": " + local)

    manifest = parsed.get("09_MANIFESTO_DA_REVISAO.json", {})
    if manifest.get("repository", {}).get("reviewed_sha") != "c3c0155ec207bb8475184ba84f7733df869a63a0":
        errors.append("Base de revisão diferente da identidade deste pacote")
    return errors, {"arquivos_com_hash": len(hashes), "tarefas": len(tasks),
                    "cenarios_visuais": len(visuals), "contratos_agentes": len(briefs)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parent)
    args = parser.parse_args()
    try:
        errors, counts = validate(args.root)
    except (OSError, UnicodeError, ValueError) as exc:
        errors, counts = [str(exc)], {}
    if errors:
        print("PACOTE COM INCONSISTÊNCIAS")
        for error in errors:
            print("- " + error)
        return 1
    print("PACOTE ÍNTEGRO — hashes e estrutura conferidos")
    print(json.dumps(counts, ensure_ascii=False))
    print("Esta verificação não testa o aplicativo nem valida a central.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
