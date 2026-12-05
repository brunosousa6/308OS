"""Guarda única de caminho de SAÍDA para tudo que gera imagem/artefato no laboratório (B3). Offline; nunca toca dispositivo.

`check_output(dst, need_bytes=..., ...)` devolve o caminho já resolvido ou levanta `PathGuardError` (subclasse de ValueError)
com `.code` estável:

  device          /dev/*, \\\\.\\PhysicalDriveN, \\\\.\\X:, \\\\?\\..., //./...  (dispositivo ou namespace de dispositivo)
  dotdot          componente `..`
  bad-name        NUL/controle, caracteres proibidos no Windows, nomes reservados (CON, NUL, COMn...), ponto/espaço no fim
  bad-root        raiz de laboratório inválida (raiz de disco)
  outside-lab     fora dos diretórios de laboratório permitidos
  symlink-escape  caminho dentro do laboratório por texto, mas link simbólico/junção leva para fora
  same-as-input   a saída seria o próprio insumo
  input-hash      SHA-256 do insumo diverge do esperado
  no-space        shutil.disk_usage: livre < necessário + margem

Raízes permitidas (padrão): <repo>/firmware, <repo>/lab, <repo>/diagnostics, tempfile.gettempdir() e as listadas em
OS308_LAB_DIRS (separadas por os.pathsep). Decisão registrada: o diretório temporário entra no padrão porque a suíte de testes
e `run_lab` geram fixtures ali; para produção use um diretório explícito (`roots=[...]`). `roots=ANY_ROOT` (só para cópia de backup
para disco externo) mantém todas as outras recusas.
"""
from __future__ import annotations

import hashlib
import os
import re
import shutil
import tempfile
from pathlib import Path
from typing import Iterable

ROOT = Path(__file__).resolve().parent.parent.parent
ENV_DIRS = "OS308_LAB_DIRS"
ANY_ROOT = object()                 # sentinela: não restringe diretório (demais recusas continuam)
MIN_MARGIN = 64 * 1024 * 1024       # margem mínima de espaço livre
MARGIN_FRACTION = 0.05

_RESERVED = {"CON", "PRN", "AUX", "NUL", *(f"COM{i}" for i in range(1, 10)), *(f"LPT{i}" for i in range(1, 10))}
_BAD_CHARS = re.compile(r'[<>:"|?*\x00-\x1f]')


class PathGuardError(ValueError):
    def __init__(self, code: str, msg: str) -> None:
        super().__init__(f"[{code}] {msg}")
        self.code = code


def default_roots() -> list[Path]:
    roots = [ROOT / "firmware", ROOT / "lab", ROOT / "diagnostics", Path(tempfile.gettempdir())]
    extra = os.environ.get(ENV_DIRS, "")
    roots += [Path(p) for p in extra.split(os.pathsep) if p.strip()]
    return roots


def sha256_file(p: str | Path) -> str:
    h = hashlib.sha256()
    with open(p, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def _norm(p: str | Path) -> str:
    return os.path.normcase(os.path.abspath(os.fspath(p)))


def _within(child: str, parent: str) -> bool:
    return child == parent or child.startswith(parent.rstrip("\\/") + os.sep)


def _text_checks(raw: str) -> None:
    if "\x00" in raw:
        raise PathGuardError("bad-name", "byte NUL no caminho")
    fwd = raw.replace("\\", "/")
    low = fwd.lower()
    if low.startswith(("//./", "//?/")) or low in ("//.", "//?"):
        raise PathGuardError("device", f"namespace de dispositivo recusado: {raw!r}")
    if re.match(r"^/dev(/|$)", low):
        raise PathGuardError("device", f"/dev/* recusado: {raw!r}")
    parts = [c for c in fwd.split("/") if c]
    for i, c in enumerate(parts):
        if c == "..":
            raise PathGuardError("dotdot", f"componente '..' recusado: {raw!r}")
        if "physicaldrive" in c.lower():
            raise PathGuardError("device", f"PhysicalDrive recusado: {raw!r}")
        if i == 0 and re.fullmatch(r"[A-Za-z]:", c):
            continue                                  # letra de unidade
        if c == ".":
            continue
        if _BAD_CHARS.search(c):
            raise PathGuardError("bad-name", f"caractere proibido em {c!r}")
        if c.rstrip(". ") != c:
            raise PathGuardError("bad-name", f"nome termina com ponto/espaço: {c!r}")
        if c.split(".")[0].strip().upper() in _RESERVED:
            raise PathGuardError("bad-name", f"nome reservado: {c!r}")


def _validate_roots(roots: Iterable[str | Path]) -> list[Path]:
    out = []
    for r in roots:
        p = Path(os.path.abspath(os.fspath(r)))
        if p.parent == p:
            raise PathGuardError("bad-root", f"raiz de laboratório não pode ser raiz de disco: {p}")
        out.append(p)
    return out


def _nearest_existing(p: str) -> str:
    cur = p
    while not os.path.exists(cur):
        nxt = os.path.dirname(cur)
        if nxt == cur:
            break
        cur = nxt
    return cur


def check_output(dst: str | Path, *, need_bytes: int = 0, roots=None, input_path: str | Path | None = None,
                 input_sha256: str | None = None) -> Path:
    """Valida um destino de escrita ANTES de abrir/criar qualquer coisa. Devolve o caminho resolvido."""
    raw = os.fspath(dst)
    _text_checks(raw)
    absd = os.path.abspath(raw)
    real = os.path.realpath(absd)
    if roots is not ANY_ROOT:
        rs = _validate_roots(default_roots() if roots is None else roots)
        lex, rl = _norm(absd), _norm(real)
        in_lex = any(_within(lex, _norm(r)) or _within(lex, _norm(os.path.realpath(r))) for r in rs)
        in_real = any(_within(rl, _norm(os.path.realpath(r))) for r in rs)
        if not in_lex and not in_real:
            raise PathGuardError("outside-lab", f"fora dos diretórios de laboratório permitidos: {raw!r}")
        if in_lex and not in_real:
            raise PathGuardError("symlink-escape", f"link simbólico/junção leva para fora do laboratório: {raw!r} -> {real!r}")
    else:
        # sem raiz, mas link no caminho que muda o destino para um dispositivo continua recusado
        _text_checks(real)
    if input_path is not None:
        ip = Path(input_path)
        if _norm(os.path.realpath(ip)) == _norm(real):
            raise PathGuardError("same-as-input", f"a saída é o próprio insumo: {raw!r}")
        if input_sha256 is not None:
            got = sha256_file(ip)
            if got.lower() != input_sha256.lower():
                raise PathGuardError("input-hash", f"SHA-256 do insumo diverge: esperado {input_sha256}, obtido {got}")
    if need_bytes:
        anc = _nearest_existing(absd)
        free = shutil.disk_usage(anc).free
        margin = max(MIN_MARGIN, int(need_bytes * MARGIN_FRACTION))
        if free < need_bytes + margin:
            raise PathGuardError("no-space", f"espaço insuficiente em {anc}: livre {free} < {need_bytes} + margem {margin}")
    return Path(real)


def safe_member_name(name: str, used: set[str] | None = None, default: str = "file") -> str:
    """Nome de arquivo extraído de uma imagem (nome vem de dados não confiáveis): um componente, sem separadores,
    sem `..`, sem nomes reservados do Windows, sem colisão com `used` (acrescenta _N)."""
    s = re.sub(r'[\\/:<>"|?*\x00-\x1f]', "_", name or "").replace("..", "_").strip(". ")
    if not s or s.split(".")[0].upper() in _RESERVED:
        s = "_" + s if s else default
    if used is not None:
        base, n = s, 1
        while s.lower() in used:
            n += 1
            s = f"{base}_{n}"
        used.add(s.lower())
    return s
