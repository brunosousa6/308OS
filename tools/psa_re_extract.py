#!/usr/bin/env python3
"""Extrator determinístico do PSA-RE (prototux/PSA-RE, Apache-2.0) para o 308 OS.

Lê um clone LOCAL do PSA-RE (somente leitura de arquivos YAML; nunca executa nada de dentro dele, nunca usa a rede)
e gera dois JSON pequenos e versionáveis:

  vehicle/psa/aee2004ev_signals.json   barramentos, nós, herança resolvida e sinais candidatos (CAN)
  vehicle/psa/me749_ec5_diag.json      inventário de diagnóstico da ECU (somente leitura; escrita = "forbidden")

Somente stdlib. O PSA-RE usa um subconjunto simples de YAML; `yaml_lite` (abaixo) cobre esse subconjunto e FALHA
com arquivo:linha em qualquer construção fora dele (nada é interpretado em silêncio).

Confiança de TUDO o que sai daqui: "documentado no PSA-RE; não validado no veículo". Existir no PSA-RE não significa
que a central NWD enxergue o dado: a central recebe um fluxo próprio traduzido pela caixa Raise (IDs Raise != IDs CAN PSA).

Uso:
  python -I tools/psa_re_extract.py <clone do PSA-RE> --out vehicle/psa/
  opções: --car T7 --code T71 --variant AEE2004.ev --ecu CMM/ME749_EC5 --buses HS.IS LS.CONF LS.CAR
          --date AAAA-MM-DD  --commit <sha>  (a data usa SOURCE_DATE_EPOCH se definida)
"""
from __future__ import annotations

import argparse
import datetime as _dt
import json
import os
import re
import sys
from pathlib import Path

SCHEMA_VERSION = 1
SOURCE_URL = "https://github.com/prototux/PSA-RE"
LICENSE_ID = "Apache-2.0"
ATTRIBUTION = "PSA-RE by prototux and contributors"
CONFIDENCE = "documentado no PSA-RE; não validado no veículo"
DEFAULT_BUSES = ("HS.IS", "LS.CONF", "LS.CAR")
DEFAULT_ECU = "CMM/ME749_EC5"


# ======================================================================================================================
# YAML mínimo (subconjunto do PSA-RE)
# ======================================================================================================================

class YamlLiteError(ValueError):
    """Construção YAML fora do subconjunto suportado (mensagem no formato arquivo:linha: motivo)."""


_RE_INT_DEC = re.compile(r"^[-+]?(0|[1-9][0-9_]*)$")
_RE_INT_HEX = re.compile(r"^[-+]?0x[0-9a-fA-F_]+$")
_RE_INT_OCT = re.compile(r"^[-+]?0[0-7_]+$")
_RE_INT_BIN = re.compile(r"^[-+]?0b[01_]+$")
_RE_FLOAT = re.compile(r"^[-+]?([0-9][0-9_]*)\.[0-9_]*([eE][-+][0-9]+)?$|^[-+]?\.[0-9_]+([eE][-+][0-9]+)?$")
_RE_SEXAGESIMAL = re.compile(r"^[-+]?[0-9][0-9_]*(:[0-5]?[0-9])+(\.[0-9_]*)?$")
_RE_DATE = re.compile(r"^\d{4}-\d{1,2}-\d{1,2}")
_TRUE = {"true", "True", "TRUE", "yes", "Yes", "YES", "on", "On", "ON"}
_FALSE = {"false", "False", "FALSE", "no", "No", "NO", "off", "Off", "OFF"}
_NULL = {"", "~", "null", "Null", "NULL"}
_STR_KEYS = {"bits"}  # sempre texto: '8.0' é byte 8, bit 0 (nunca float)


def _is_open_quote(prev_sig: str, ch: str) -> bool:
    return ch in "'\"" and (prev_sig == "" or prev_sig in ":,[{-")


def _strip_comment(line: str) -> str:
    """Remove '# comentário' (início de linha ou após espaço) fora de aspas."""
    quote = ""
    prev_sig = ""
    i, n = 0, len(line)
    while i < n:
        ch = line[i]
        if quote == "'":
            if ch == "'":
                if i + 1 < n and line[i + 1] == "'":
                    i += 2
                    continue
                quote = ""
                prev_sig = "x"
        elif quote == '"':
            if ch == "\\":
                i += 2
                continue
            if ch == '"':
                quote = ""
                prev_sig = "x"
        else:
            if ch == "#" and (i == 0 or line[i - 1] in " \t"):
                return line[:i]
            if _is_open_quote(prev_sig, ch):
                quote = ch
            elif ch not in " \t":
                prev_sig = ch
        i += 1
    return line


_ESC = {"n": "\n", "t": "\t", "r": "\r", "0": "\0", "\\": "\\", '"': '"', "/": "/", " ": " ", "a": "\a", "b": "\b",
        "e": "\x1b", "f": "\f", "v": "\v", "N": "\x85", "_": "\xa0", "L": " ", "P": " "}


def _parse_quoted(text: str, pos: int = 0):
    """Lê um escalar entre aspas a partir de `pos`. Retorna (valor, posição_após_aspas) ou None se não fechou."""
    q = text[pos]
    i, n = pos + 1, len(text)
    out = []
    if q == "'":
        while i < n:
            ch = text[i]
            if ch == "'":
                if i + 1 < n and text[i + 1] == "'":
                    out.append("'")
                    i += 2
                    continue
                return "".join(out), i + 1
            out.append(ch)
            i += 1
        return None
    while i < n:
        ch = text[i]
        if ch == '"':
            return "".join(out), i + 1
        if ch == "\\":
            if i + 1 >= n:
                return None
            e = text[i + 1]
            if e in "xuU":
                size = {"x": 2, "u": 4, "U": 8}[e]
                hexs = text[i + 2:i + 2 + size]
                if len(hexs) != size or not re.fullmatch(r"[0-9a-fA-F]+", hexs):
                    raise ValueError("escape \\" + e + " inválido")
                out.append(chr(int(hexs, 16)))
                i += 2 + size
                continue
            if e not in _ESC:
                raise ValueError("escape \\" + e + " não suportado")
            out.append(_ESC[e])
            i += 2
            continue
        out.append(ch)
        i += 1
    return None


def _resolve_plain(text: str):
    """Escalar sem aspas, com as mesmas regras do PyYAML (YAML 1.1) para o que o PSA-RE usa."""
    if text in _NULL:
        return None
    if text in _TRUE:
        return True
    if text in _FALSE:
        return False
    if _RE_INT_HEX.match(text):
        return int(text.replace("_", ""), 16)
    if _RE_INT_BIN.match(text):
        return int(text.replace("_", ""), 2)
    if _RE_INT_DEC.match(text):
        return int(text.replace("_", ""))
    if _RE_INT_OCT.match(text):
        return int(text.replace("_", ""), 8)
    if _RE_FLOAT.match(text):
        return float(text.replace("_", ""))
    if text in (".inf", ".Inf", ".INF", "+.inf", "-.inf"):
        return float("-inf") if text.startswith("-") else float("inf")
    if text in (".nan", ".NaN", ".NAN"):
        return float("nan")
    if _RE_SEXAGESIMAL.match(text) or _RE_DATE.match(text):
        raise ValueError(f"escalar {text!r} (sexagesimal/data) fora do subconjunto suportado")
    if text[0] in "&*!%@`":
        raise ValueError(f"escalar {text!r}: âncoras/tags/diretivas não suportadas")
    return text


def _split_key(s: str):
    """'chave: valor' -> (texto_da_chave, texto_do_valor) ou None se não for um par chave/valor."""
    if not s or s[0] in "[{|>":
        return None
    if s[0] in "'\"":
        try:
            r = _parse_quoted(s, 0)
        except ValueError:
            return None
        if r is None:
            return None
        rest = s[r[1]:].lstrip(" ")
        if rest == ":" or rest.startswith(": "):
            return s[:r[1]], rest[1:].strip()
        return None
    m = re.search(r":(\s|$)", s)
    if not m or m.start() == 0:
        return None
    return s[:m.start()].strip(), s[m.end():].strip()


class _Parser:
    def __init__(self, text: str, src: str):
        self.src = src
        if text.startswith("﻿"):
            text = text[1:]
        self.lines = text.replace("\r\n", "\n").replace("\r", "\n").split("\n")
        self.n = len(self.lines)
        self.i = 0

    # ---- utilidades -------------------------------------------------------------------------------------------
    def error(self, msg: str, i: int | None = None):
        raise YamlLiteError(f"{self.src}:{(self.i if i is None else i) + 1}: {msg}")

    def _line(self, j: int):
        s = self.lines[j]
        lead = s[:len(s) - len(s.lstrip(" \t"))]
        c = _strip_comment(s).rstrip()
        if not c.strip():
            return None
        if "\t" in lead:
            self.error("tabulação na indentação não é suportada", j)
        return len(c) - len(c.lstrip(" ")), c.strip()

    def _next(self):
        while self.i < self.n:
            line = self._line(self.i)
            if line:
                return line
            self.i += 1
        return None

    # ---- estrutura --------------------------------------------------------------------------------------------
    def document(self):
        line = self._next()
        if line and line[1] == "---":
            self.i += 1
            line = self._next()
        if line is None:
            return None
        node = self._block(line[0])
        extra = self._next()
        if extra is not None:
            if extra[1] == "...":
                return node
            self.error("conteúdo inesperado após o documento (indentação inconsistente?)")
        return node

    @staticmethod
    def _is_seq(content: str) -> bool:
        return content == "-" or content.startswith("- ")

    def _block(self, indent: int):
        line = self._next()
        return self._seq(indent) if self._is_seq(line[1]) else self._map(indent)

    def _seq(self, indent: int):
        items = []
        while True:
            line = self._next()
            if line is None or not self._is_seq(line[1]) or line[0] < indent:
                break
            if line[0] > indent:
                self.error("indentação inesperada em lista")
            rest = line[1][1:]
            stripped = rest.lstrip(" ")
            if not stripped:
                self.i += 1
                nxt = self._next()
                items.append(self._block(nxt[0]) if nxt and nxt[0] > indent else None)
                continue
            offset = indent + 1 + (len(rest) - len(stripped))
            if self._is_seq(stripped) or _split_key(stripped) is not None:
                self.lines[self.i] = " " * offset + stripped  # linha virtual: o item vira um bloco indentado
                items.append(self._block(offset))
            else:
                self.i += 1
                items.append(self._value(stripped, indent, False))
        return items

    def _map(self, indent: int):
        out: dict = {}
        while True:
            line = self._next()
            if line is None or line[0] < indent:
                break
            if line[0] > indent:
                self.error("indentação inesperada em mapeamento")
            if self._is_seq(line[1]):
                break
            kv = _split_key(line[1])
            if kv is None:
                self.error(f"esperado 'chave: valor', encontrado {line[1][:60]!r}")
            ktext, vtext = kv
            key = self._key(ktext)
            if key in out:
                self.error(f"chave duplicada {key!r}")
            self.i += 1
            out[key] = self._value(vtext, indent, True, key_text=key if isinstance(key, str) else None)
        return out

    def _key(self, ktext: str):
        try:
            if ktext[0] in "'\"":
                r = _parse_quoted(ktext, 0)
                return r[0]
            return _resolve_plain(ktext)
        except ValueError as exc:
            self.error(str(exc), self.i)

    # ---- valores ----------------------------------------------------------------------------------------------
    def _value(self, text: str, pind: int, in_map: bool, key_text: str | None = None):
        ln = self.i - 1  # linha do valor (já consumida)
        if text == "":
            line = self._next()
            if line is None:
                return None
            if line[0] > pind:
                return self._block(line[0])
            if in_map and line[0] == pind and self._is_seq(line[1]):
                return self._seq(pind)
            return None
        if text[0] in "|>":
            return self._block_scalar(text, pind, ln)
        if text[0] in "[{":
            return self._flow(text, ln)
        try:
            if text[0] in "'\"":
                text = self._complete_quoted(text, ln)
                r = _parse_quoted(text, 0)
                if text[r[1]:].strip():
                    self.error("texto após o escalar entre aspas", ln)
                return r[0]
            if key_text in _STR_KEYS:
                self._reject_continuation(pind, ln)
                return text
            self._reject_continuation(pind, ln)
            return _resolve_plain(text)
        except ValueError as exc:
            if isinstance(exc, YamlLiteError):
                raise
            self.error(str(exc), ln)

    def _reject_continuation(self, pind: int, ln: int):
        line = self._next()
        if line is not None and line[0] > pind:
            self.error("escalar simples em várias linhas não é suportado", ln)

    def _complete_quoted(self, text: str, ln: int) -> str:
        while _parse_quoted(text, 0) is None:
            if self.i >= self.n:
                self.error("aspas não fechadas", ln)
            nxt = _strip_comment(self.lines[self.i]).strip()
            self.i += 1
            text = text + (" " + nxt if nxt else "\n")
        return text

    def _block_scalar(self, header: str, pind: int, ln: int):
        m = re.fullmatch(r"([|>])([-+]?)([1-9]?)", header)
        if not m:
            self.error(f"cabeçalho de bloco inválido {header!r}", ln)
        style, chomp, _ = m.groups()
        raw = []
        while self.i < self.n:
            s = self.lines[self.i]
            if s.strip() == "":
                raw.append("")
                self.i += 1
                continue
            ind = len(s) - len(s.lstrip(" "))
            if ind <= pind:
                break
            raw.append(s)
            self.i += 1
        while raw and raw[-1] == "":
            raw.pop()
        if not raw:
            return ""
        bi = min(len(s) - len(s.lstrip(" ")) for s in raw if s)
        body = [s[bi:] if s else "" for s in raw]
        if style == "|":
            text = "\n".join(body)
        else:
            parts, prev_blank = [], True
            for s in body:
                if s == "":
                    parts.append("\n")
                    prev_blank = True
                else:
                    if not prev_blank:
                        parts.append(" ")
                    parts.append(s)
                    prev_blank = False
            text = "".join(parts)
        return text if chomp == "-" else text + "\n"

    # ---- fluxo ([...] e {...}) ------------------------------------------------------------------------------
    def _flow(self, text: str, ln: int):
        def depth(s):
            d, q, i = 0, "", 0
            while i < len(s):
                ch = s[i]
                if q == "'":
                    if ch == "'":
                        if s[i + 1:i + 2] == "'":
                            i += 1
                        else:
                            q = ""
                elif q == '"':
                    if ch == "\\":
                        i += 1
                    elif ch == '"':
                        q = ""
                elif ch in "'\"":
                    q = ch
                elif ch in "[{":
                    d += 1
                elif ch in "]}":
                    d -= 1
                i += 1
            return d
        while depth(text) > 0:
            if self.i >= self.n:
                self.error("lista/mapa em fluxo não fechado", ln)
            text += " " + _strip_comment(self.lines[self.i]).strip()
            self.i += 1
        pos, val = self._flow_node(text, 0, ln)
        if text[pos:].strip():
            self.error("texto após a estrutura em fluxo", ln)
        return val

    def _flow_node(self, s: str, pos: int, ln: int):
        n = len(s)
        while pos < n and s[pos] == " ":
            pos += 1
        if pos >= n:
            self.error("fluxo truncado", ln)
        ch = s[pos]
        if ch == "[":
            items, pos = [], pos + 1
            while True:
                while pos < n and s[pos] == " ":
                    pos += 1
                if pos >= n:
                    self.error("lista em fluxo não fechada", ln)
                if s[pos] == "]":
                    return pos + 1, items
                pos, v = self._flow_node(s, pos, ln)
                items.append(v)
                while pos < n and s[pos] == " ":
                    pos += 1
                if pos < n and s[pos] == ",":
                    pos += 1
        if ch == "{":
            out, pos = {}, pos + 1
            while True:
                while pos < n and s[pos] == " ":
                    pos += 1
                if pos >= n:
                    self.error("mapa em fluxo não fechado", ln)
                if s[pos] == "}":
                    return pos + 1, out
                pos, k = self._flow_scalar(s, pos, ln, stop=":,}")
                while pos < n and s[pos] == " ":
                    pos += 1
                if pos < n and s[pos] == ":":
                    pos += 1
                    pos, v = self._flow_node(s, pos, ln)
                else:
                    v = None
                out[k] = v
                while pos < n and s[pos] == " ":
                    pos += 1
                if pos < n and s[pos] == ",":
                    pos += 1
        return self._flow_scalar(s, pos, ln, stop=",]}")

    def _flow_scalar(self, s: str, pos: int, ln: int, stop: str):
        n = len(s)
        try:
            if s[pos] in "'\"":
                r = _parse_quoted(s, pos)
                if r is None:
                    self.error("aspas não fechadas em fluxo", ln)
                return r[1], r[0]
            j = pos
            while j < n and s[j] not in stop:
                if s[j] == ":" and ":" not in stop:
                    break
                j += 1
            return j, _resolve_plain(s[pos:j].strip())
        except ValueError as exc:
            if isinstance(exc, YamlLiteError):
                raise
            self.error(str(exc), ln)


def loads(text: str, src: str = "<texto>"):
    """Interpreta YAML do subconjunto do PSA-RE. Levanta YamlLiteError (arquivo:linha) fora dele."""
    return _Parser(text, src).document()


def load_file(path):
    p = Path(path)
    return loads(p.read_text(encoding="utf-8-sig"), str(p))


# ======================================================================================================================
# Bits, fatores e faixas físicas
# ======================================================================================================================

_RE_BITS_RANGE = re.compile(r"^(\d+)\.([0-7])-(\d+)\.([0-7])$")
_RE_BITS_SINGLE = re.compile(r"^(\d+)\.([0-7])$")


class BitsError(ValueError):
    """Formato de `bits` fora do que o PSA-RE documenta (byte.bit[-byte.bit], bytes de 1, bits 7..0)."""


def bits_width(bits) -> int:
    """Largura em bits de '<byte>.<bit>' ou '<byte>.<bit>-<byte>.<bit>' (ordem de transmissão, big endian)."""
    if not isinstance(bits, str):
        raise BitsError(f"bits deve ser texto, recebido {bits!r}")
    m = _RE_BITS_SINGLE.match(bits)
    if m:
        if int(m.group(1)) < 1:
            raise BitsError(f"byte < 1 em {bits!r}")
        return 1
    m = _RE_BITS_RANGE.match(bits)
    if not m:
        raise BitsError(f"formato de bits não reconhecido: {bits!r}")
    b1, k1, b2, k2 = (int(x) for x in m.groups())
    if b1 < 1 or b2 < b1:
        raise BitsError(f"intervalo de bytes inválido em {bits!r}")
    width = (b2 - b1) * 8 + k1 - k2 + 1
    if width < 1:
        raise BitsError(f"largura <= 0 em {bits!r}")
    return width


def _clean(x):
    """Número JSON estável: inteiro quando exato, senão float arredondado a 9 casas."""
    if isinstance(x, bool) or x is None:
        return x
    if isinstance(x, int):
        return x
    r = round(float(x), 9)
    return int(r) if r == int(r) and abs(r) < 1e15 else r


def raw_to_physical(raw: int, factor=None, offset=None):
    """físico = bruto * fator + offset (fator padrão 1, offset padrão 0)."""
    return _clean(raw * (1 if factor is None else factor) + (0 if offset is None else offset))


def physical_range(width: int, factor=None, offset=None, signed: bool = False):
    """(mín, máx) físicos a partir da largura em bits. Só tem sentido para tipos numéricos (uint/sint)."""
    lo, hi = (-(1 << (width - 1)), (1 << (width - 1)) - 1) if signed else (0, (1 << width) - 1)
    a, b = raw_to_physical(lo, factor, offset), raw_to_physical(hi, factor, offset)
    return (min(a, b), max(a, b))


def describe_signal(name: str, sd: dict) -> dict:
    """Registro compacto de um sinal (campos do PSA-RE preservados; faixa calculada só quando ausente)."""
    sd = sd or {}
    bits = sd.get("bits")
    width = bits_width(bits)
    typ = sd.get("type") or "uint"
    rec: dict = {"name": name, "bits": bits, "width_bits": width, "type": typ}
    if sd.get("byte_order"):
        rec["byte_order"] = sd["byte_order"]
    rec["factor"] = _clean(sd["factor"]) if sd.get("factor") is not None else 1
    rec["offset"] = _clean(sd["offset"]) if sd.get("offset") is not None else 0
    if sd.get("units") is not None:
        rec["units"] = str(sd["units"])
    numeric = typ in ("uint", "sint", "float")
    if sd.get("min") is not None or sd.get("max") is not None:
        rec["min"], rec["max"] = _clean(sd.get("min")), _clean(sd.get("max"))
        rec["range_source"] = "documented"
    elif numeric and typ != "float" and width <= 32:
        rec["min"], rec["max"] = physical_range(width, sd.get("factor"), sd.get("offset"), signed=(typ == "sint"))
        rec["range_source"] = "computed"
    if sd.get("invalid") is not None:
        rec["invalid"] = sd["invalid"] if isinstance(sd["invalid"], (list, int)) else str(sd["invalid"])
    comment = sd.get("comment")
    if isinstance(comment, dict):
        if comment.get("en"):
            rec["comment_en"] = " ".join(str(comment["en"]).split())
        if comment.get("pt"):
            rec["comment_pt"] = " ".join(str(comment["pt"]).split())
    values = sd.get("values")
    if isinstance(values, dict) and typ in ("enum", "bool"):
        vv = {}
        for k in sorted(values, key=lambda z: (isinstance(z, str), z)):
            v = values[k]
            if isinstance(v, dict) and v.get("unused"):
                continue
            txt = v.get("en") if isinstance(v, dict) else v
            if txt is not None:
                vv[f"0x{k:02X}" if isinstance(k, int) else str(k)] = " ".join(str(txt).split())
        if vv:
            rec["values"] = vv
    if sd.get("alternatives"):
        rec["has_alternatives"] = True
    return rec


# ======================================================================================================================
# Candidatos (categorias de interesse)
# ======================================================================================================================
# (id, rótulo pt-BR, regex de nome do sinal, regex de comentário en, regex de exclusão (nome), regex de quadro (inclui todos
#  os sinais do quadro), regex de exclusão de quadro). Casamento sempre com re.IGNORECASE.

CATEGORIES = [
    ("engine_rpm", "RPM", r"ENGINE_SPEED|ENGINE_RPM|^RPM$", None, r"SETPOINT|TARGET|TAKEOFF|COMPLEMENT|THRESHOLD|CUTOFF|AT_MAX|IDLE|GEARBOX|SHAFT|LOW_BYTE", None, None),
    ("coolant_temp", "temperatura do líquido", r"COOLANT_TEMP|WATER_TEMP", None, r"SETPOINT|ALERT|THRESHOLD|FAULT|FLOW|INDICATOR_", None, None),
    ("intake_air_temp", "temperatura de admissão", r"INTAKE_AIR_TEMP|AIR_INTAKE_TEMP|INLET_AIR_TEMP|^AIR_TEMPERATURE$", None, r"BLOWN|CABIN|EXTERNAL|OUTSIDE|EVAPORATOR", None, None),
    ("oil_temp", "temperatura do óleo", r"OIL_TEMP", None, r"GEARBOX|TRANSMISSION|ALERT|INDICATOR_", None, None),
    ("map", "MAP (pressão do coletor)", r"MANIFOLD_PRESSURE|^MAP$", None, r"REFERENCE", None, None),
    ("atmospheric_pressure", "pressão atmosférica", r"ATMOSPHERIC_PRESSURE|BAROMETRIC|AMBIENT_PRESSURE", None, None, None, None),
    ("engine_load", "carga do motor", r"ENGINE_LOAD|CALCULATED_LOAD|^INFORMATION_ENGINE_LOAD", None, r"SHEDDING|SETPOINT|REQUEST", None, None),
    ("throttle", "borboleta", r"THROTTLE", None, r"PROGRAMMING|LIMP_HOME|LEARNING|FAULT|LIMITS", None, None),
    ("accelerator", "acelerador", r"ACCELERATOR_(PEDAL_POSITION|POSITION)|GAS_PEDAL", None, r"CLUTCH|BRAKE|PROGRAMMING|MIN_POSITION", None, None),
    ("ignition_advance", "avanço de ignição", r"IGNITION_ADVANCE|SPARK_ADVANCE", None, r"DELTA|TORQUE", None, None),
    ("injection_time", "tempo de injeção", r"INJECTION_(TIME|DURATION|PULSE)|INJECTOR_(PULSE|TIME)|PULSE_WIDTH", None, r"CUT", None, None),
    ("battery_voltage", "tensão da bateria", r"(^|_)BATTERY_(OPEN_CIRCUIT_|MIN_)?VOLTAGE$|^SUPPLY_VOLTAGE$|^ALTERNATOR_VOLTAGE$", None, r"UC_BRAKE|SENSOR_FAULT|PREDICTED", None, None),
    ("ethanol_percent", "% de etanol", r"ETHANOL|ALCOHOL|FLEX_?FUEL|E85|FUEL_TYPE|FUEL_QUALITY|BIOFUEL", None, None, None, None),
    ("fuel_consumption_instant", "consumo instantâneo", r"INSTANT.*CONSUMPTION|^FUEL_CONSUMPTION$|^PSEUDO_FUEL_CONSUMPTION$", None, r"HV_|ELECTRIC|ENERGY", None, None),
    ("fuel_consumption_average", "consumo médio", r"MEAN_CONSUMPTION|AVERAGE_FUEL_CONSUMPTION|AVERAGE_CONSUMPTION", None, None, None, r"HYBRID_INFO"),
    ("range_autonomy", "autonomia", r"(^|_)AUTONOMY$|FUEL_RANGE|DISTANCE_TO_EMPTY|REMAINING_(RANGE|DISTANCE)|TRIP_DIST_LEFT", None, r"UREA|REQUEST|CHECK_", None, None),
    ("trip", "trip A/B", r"TRIP", None, r"RESET|PAGE_DISPLAYED|PUSH_BUTTON|TRIPLE", r"^TRIP_(GENERAL|FIRST|SECOND)_INFOS$", None),
    ("average_speed", "velocidade média", r"AVERAGE_SPEED|MEAN_SPEED|AVG_SPEED", None, r"CRASH|WHEEL|ROTATION", None, None),
    ("odometer", "odômetro", r"ODOMETER|MILEAGE|TOTAL_DISTANCE|DISTANCE_COUNTER|DISTANCE_TRAVELLED", None, r"STATUS$|PARTIAL_RESET|RESET", None, None),
    ("fuel_level", "nível de combustível", r"FUEL_LEVEL|FUEL_GAUGE|FUEL_LOW|^FILTERED_FUEL_LEVEL", None, r"LPG|REQUEST|FAULT|LEAK|DIAGNOSTIC", None, None),
    ("distance", "distância", r"DISTANCE", None, r"INTER_VEHICLE|ARTIV|RADAR|SENSOR|OBSTACLE|DESTINATION|MANEUVER|THRESHOLD|INCREMENT|DECREMENT|LOCKING|KEY_|UNIT|SYMBOL|BLINKING", None, None),
    ("trip_time", "tempo de viagem", r"TOTAL_TIME|TRIP_(TIME|DURATION)|DRIVING_TIME|TRAVEL_TIME|JOURNEY", None, None, None, None),
    ("fuel_used", "combustível consumido", r"FUEL_(USED|CONSUMED|VOLUME|AMOUNT)|CONSUMED_FUEL|ADDED_FUEL", None, r"COUNTER", None, None),
    ("doors", "portas", r"DOOR", None, r"SLIDING|MIRROR|MIX_DOOR|REMOTE|BEEP|COMMAND|LOCK_REQ|OBSTACLE|CHAIN|HANDLE|CHILD_LOCK|ALERT|PANEL_LIGHT|UNLOCKING_MODE|LOCK_PUSH|KEY", r"^DOOR_STATUS$", None),
    ("trunk", "porta-malas", r"TRUNK|TAILGATE|BOOT_(OPEN|LID|STATE)|(^|_)BOOT($|_)(?!LOADER)|LIFTGATE", None, r"HEIGHT|PUSH|SELECTOR|BUTTON|HANDSFREE|WAKEUP|REMOTE|SAFETY|BTE_", None, None),
    ("hood", "capô", r"HOOD|BONNET", None, r"ACTIVE_HOOD", None, None),
    ("headlights", "faróis", r"HEADLIGHT|HEADLAMP|DIPPED|MAIN_BEAM|HIGH_BEAM|LOW_BEAM|FOG_LIGHT|DAYTIME_RUNNING", None, r"WASHER|INHIBIT|CONTROL$|SELECT|FLASH|CORRECTOR|TELLTALE|DIRECTIONAL", None, None),
    ("lights", "lanternas", r"SIDE_?LIGHT|PARKING_LIGHT|POSITION_LIGHT|TAIL_?LIGHT|REAR_FOG|LICENSE_PLATE|REVERSE_LAMP|BRAKE_LIGHT|STOP_LIGHT|LIGHTS_(ON|STATE|STATUS)", None, r"WARNING_LIGHTS|CONTROL$|INHIBIT|HEADLIGHTS", None, None),
    ("turn_signals", "setas", r"TURN_(SIGNAL|INDICATOR|LIGHT)|DIRECTION_(INDICATOR|LIGHT)|BLINKER|HAZARD|(LEFT|RIGHT)_INDICATOR", None, r"CONTROL$|BUTTON_LAMP", None, None),
    ("parking_brake", "freio de estacionamento", r"PARKING_BRAKE|HANDBRAKE|HAND_BRAKE|^EPB_(STATUS|SWITCH_STATE)|PARK_BRAKE", None, r"REMINDER|DESACTIVATED|VERSION|INDICATOR_", None, None),
    ("reverse_gear", "marcha à ré", r"REVERSE_(GEAR|STATUS|LAMP)|BACKUP", None, r"WIPER|INDEXING|OPTION|REQUEST|REVERSER", None, None),
    ("ignition", "ignição", r"^IGNITION_(ON|SWITCH_ON|SWITCH_START|KEY|STATE|STATUS)|OBD_IGNITION_CONTACT|^MAIN_STATUS$|^ENGINE_RUNNING$|STARTER_COMMAND_FEEDBACK|^APC_LINE_STATUS$|POWER_MODE", None, r"ADVANCE|DELTA|DIAG|SUPPLY", None, None),
    ("steering_wheel_controls", "comandos do volante", r"STEERING_WHEEL_(NAV|VALIDATION|ESCAPE|MENU|MODE|LEFT|VOICE|TELEPHONE|VOLUME|MEDIA|SOURCE|PUSH)|VOLUME_(UP|DOWN)|RADIO_(SRC|SOURCE|SEEK|VOL)", None, r"ANGLE|ROTATION|CALIBRATION|WIPER|LOCK", r"^(STEERING_WHEEL_COMMANDS|RADIO_COMMANDS_3)$", None),
    ("outside_temp", "temperatura externa", r"EXTERNAL_(FILTERED_)?TEMP|OUTSIDE_TEMP|OUTDOOR|AMBIENT_TEMP|EXTERIOR_TEMP", None, r"RAW|DIAG|SENSOR", None, None),
    ("climate", "climatização", r"^(AC|CLIMATE|HVAC)_(?!.*(HV_|POWER|THERMAL|SAFETY|MECHANICAL|ACTUATOR|INHIBIT))|AIR_CONDITION|BLOWER|RECIRC|DEFROST|DEMIST", None, r"HV_|_POWER$|THERMAL|SAFETY|ACTUATOR|INHIBIT|ELECTRIC|SHOWROOM|LCD|MIX_DOOR|AUXILIARY|MAX_CAPACITY|FORCE|DUAL|OFF_MODE|CUTOFF|ENGAGEMENT|FAN_PROPORTIONAL|WATTAGE", None, None),
    ("parking_aid", "estacionamento (assistente)", r"PARK_ASSIST_STATUS|PARKING_AID_(STATUS|STATE)|PARKING_SENSOR|PDC", None, r"BEEP|SETUP|INHIBIT|PUSH", None, None),
    ("vehicle_speed", "velocidade do veículo (extra)", r"^VEHICLE_SPEED(_WHEEL_SENSORS)?$|^SPEED$", None, r"LIMIT|SETPOINT|VALIDITY|THRESHOLD|WAKEUP|REQUEST", None, None),
]
CATEGORY_IDS = [c[0] for c in CATEGORIES]
REQUESTED_CATEGORY_IDS = [c for c in CATEGORY_IDS if c != "vehicle_speed"]

# Exclusões globais (ruído que casa por acaso em qualquer categoria).
_GLOBAL_EXCLUDE = re.compile(
    r"CHECKSUM|_COUNTER$|_COUNT(_\d+)?$|_PRESENCE$|MENU|_SETUP$|WIPER|WASHER|BEEP|CRASH|UREA|LPG|(^|_)HV_|OPTION_|_OPTION$"
    r"|_DIAG$|_FAULT(Y)?$|_FAULT_|WAKEUP_CAUSE|(^|_)AUTOMATIC_|(^|_)RESTART_|_COMMAND$",
    re.IGNORECASE)


def _compile(pattern):
    return re.compile(pattern, re.IGNORECASE) if pattern else None


_COMPILED = [(cid, label, _compile(n), _compile(c), _compile(x), _compile(f), _compile(fx))
             for cid, label, n, c, x, f, fx in CATEGORIES]


def match_categories(frame_name: str, sig_name: str, comment_en: str = ""):
    """Lista de (categoria, motivo) em que o sinal se enquadra. motivo = name | comment | frame."""
    if _GLOBAL_EXCLUDE.search(sig_name):
        return []
    out = []
    for cid, _label, n_re, c_re, x_re, f_re, fx_re in _COMPILED:
        if fx_re and fx_re.search(frame_name or ""):
            continue
        if x_re and x_re.search(sig_name):
            continue
        if n_re and n_re.search(sig_name):
            out.append((cid, "name"))
        elif c_re and comment_en and c_re.search(comment_en):
            out.append((cid, "comment"))
        elif f_re and f_re.search(frame_name or ""):
            out.append((cid, "frame"))
    return out


# ======================================================================================================================
# Repositório PSA-RE (herança do repo: architectures.yml `parent`, espelhando dbmuxev/database.py)
# ======================================================================================================================

class PsaRepoError(RuntimeError):
    pass


def hex_id(value: int, extended: bool = False) -> str:
    return f"{value:08X}" if extended else f"{value:03X}"


class PsaRepo:
    """Leitura somente-leitura de um clone do PSA-RE. Regras de herança (mesmas de dbmuxev/database.py):

    - cadeia = [variante, pai, avô...] por `parent` em architectures.yml;
    - barramentos: o filho sobrescreve o pai (update na ordem avô -> filho);
    - quadros: por NOME DE ARQUIVO (ex.: '208' ou '208_ALT'), o filho substitui o pai; nome só do pai é herdado;
    - nós: primeiro vence (filho antes do pai); atributos None são preenchidos pelo pai; a lista `bus` é a união;
    - diagnóstico: usa o primeiro diretório diag/<variante>/<NÓ>/<ECU> encontrado ao longo da cadeia.
    """

    def __init__(self, root):
        self.root = Path(root)
        if not (self.root / "architectures.yml").is_file():
            raise PsaRepoError(f"{self.root} não parece um clone do PSA-RE (sem architectures.yml)")
        self._cache: dict = {}

    def _load(self, *parts):
        p = self.root.joinpath(*parts)
        key = str(p)
        if key not in self._cache:
            data = load_file(p)
            if not isinstance(data, dict):
                raise PsaRepoError(f"{p}: esperado um mapeamento YAML, obtido {type(data).__name__} "
                                   "(symlink do Git sem suporte no Windows? o arquivo contém só um caminho)")
            self._cache[key] = data
        return self._cache[key]

    # ---- git (somente leitura de arquivos; nada é executado) --------------------------------------------------
    def git_head(self):
        git = self.root / ".git"
        try:
            head = (git / "HEAD").read_text(encoding="utf-8").strip()
            if head.startswith("ref:"):
                ref = head.split(None, 1)[1].strip()
                ref_file = git / Path(*ref.split("/"))
                if ref_file.is_file():
                    return ref_file.read_text(encoding="utf-8").strip()
                packed = git / "packed-refs"
                if packed.is_file():
                    for line in packed.read_text(encoding="utf-8").splitlines():
                        if line.endswith(" " + ref):
                            return line.split()[0]
                return None
            return head if re.fullmatch(r"[0-9a-f]{40}", head) else None
        except OSError:
            return None

    # ---- arquitetura -----------------------------------------------------------------------------------------
    def variant(self, full_name: str) -> dict:
        arch, _, var = full_name.partition(".")
        data = self._load("architectures.yml")
        try:
            v = data[arch][var]
        except (KeyError, TypeError):
            raise PsaRepoError(f"variante {full_name!r} não existe em architectures.yml") from None
        return v or {}

    def chain(self, full_name: str) -> list:
        out, cur = [], full_name
        while cur and cur not in out:
            out.append(cur)
            parent = self.variant(cur).get("parent")
            cur = f"{cur.partition('.')[0]}.{parent}" if parent else None
        return out

    def buses(self, full_name: str) -> dict:
        """{'HS.IS': {protocol, bitrate_kbps, display_name_en, defined_in}} com herança."""
        out = {}
        for v in reversed(self.chain(full_name)):
            for net, buses in sorted((self.variant(v).get("networks") or {}).items()):
                for name, b in sorted((buses or {}).items()):
                    b = b or {}
                    dn = b.get("display_name")
                    out[f"{net}.{name}"] = {
                        "protocol": b.get("protocol", "CAN"),
                        "bitrate_kbps": _clean(b.get("bitrate")),
                        "display_name_en": dn.get("en") if isinstance(dn, dict) else None,
                        "defined_in": v,
                    }
        return dict(sorted(out.items()))

    def nodes(self, full_name: str) -> dict:
        """{nome: dict} no estilo merge_nodes: primeiro vence; atributos None herdados; `bus` em união."""
        out: dict = {}
        for v in self.chain(full_name):
            path = self.root / "nodes" / f"{v}.yml"
            if not path.is_file():
                continue
            for name, nd in sorted(self._load("nodes", f"{v}.yml").items()):
                nd = dict(nd or {})
                nd["_defined_in"] = [v]
                if name not in out:
                    out[name] = nd
                    continue
                merged = out[name]
                merged["bus"] = list(dict.fromkeys(list(merged.get("bus") or []) + list(nd.get("bus") or [])))
                for attr in ("id", "alt", "name", "comment", "released", "diag"):
                    if merged.get(attr) is None:
                        merged[attr] = nd.get(attr)
                merged["_defined_in"].append(v)
        return out

    # ---- quadros ---------------------------------------------------------------------------------------------
    def frames(self, full_name: str, bus: str) -> dict:
        """{chave_do_arquivo: {'defined_in': variante, 'overrides_parent': bool, 'data': dict}} com herança."""
        out: dict = {}
        for v in reversed(self.chain(full_name)):
            d = self.root / "buses" / v / bus
            if not d.is_dir():
                continue
            for f in sorted(d.glob("*.yml")):
                key = f.stem
                data = self._load("buses", v, bus, f.name)
                out[key] = {"defined_in": v, "overrides_parent": key in out, "data": data}
        return dict(sorted(out.items()))

    # ---- carro -----------------------------------------------------------------------------------------------
    def car_version(self, car: str, code: str | None = None, variant: str | None = None):
        data = self._load("cars", f"{car}.yml")
        for vname, v in sorted((data.get("versions") or {}).items()):
            v = v or {}
            if (code and code in (v.get("codes") or [])) or (variant and not code and v.get("architecture") == variant):
                return vname, v
        raise PsaRepoError(f"cars/{car}.yml: nenhuma versão com código {code!r}")

    # ---- diagnóstico -----------------------------------------------------------------------------------------
    def diag_dir(self, full_name: str, node: str, ecu: str):
        for v in self.chain(full_name):
            d = self.root / "diag" / v / node / ecu
            if d.is_dir():
                return v, d
        raise PsaRepoError(f"diag/<{full_name} e pais>/{node}/{ecu} não existe")

    def protocol(self, name: str) -> dict:
        p = self.root / "diag" / "protocols" / f"{name}.yml"
        return self._load("diag", "protocols", f"{name}.yml") if p.is_file() else {}


# ======================================================================================================================
# Extração: sinais CAN
# ======================================================================================================================

def _en(d, key="en"):
    return " ".join(str(d[key]).split()) if isinstance(d, dict) and d.get(key) else None


def _t7_node_names(version: dict) -> set:
    names = set()
    for lst in (version.get("nodes") or {}).values():
        names.update(lst or [])
    return names


def hex_if_int(x, width=2):
    return f"0x{x:0{width}X}" if isinstance(x, int) and not isinstance(x, bool) else x


def build_signals_doc(repo: PsaRepo, meta: dict, car: str, code: str, variant: str | None, buses, ecu: str):
    vname, version = repo.car_version(car, code=code, variant=variant)
    arch_variant = variant or version.get("architecture")
    chain = repo.chain(arch_variant)
    all_nodes = repo.nodes(arch_variant)
    t7_names = _t7_node_names(version)
    alias = {}
    for n, nd in all_nodes.items():
        alias[n] = n
        for a in nd.get("alt") or []:
            alias.setdefault(a, n)

    # nós
    nodes_out = []
    for name in sorted(n for n in all_nodes if n in t7_names):
        nd = all_nodes[name]
        diag = nd.get("diag") or {}
        nodes_out.append({
            "name": name,
            "name_en": _en(nd.get("name")),
            "buses": sorted(nd.get("bus") or []),
            "ids": {k: hex_if_int(v) for k, v in sorted((nd.get("id") or {}).items())} or None,
            "alt": sorted(nd.get("alt") or []) or None,
            "diag_request_id": hex_if_int(diag.get("request_id"), 3) if diag else None,
            "diag_response_id": hex_if_int(diag.get("response_id"), 3) if diag else None,
            "defined_in": nd["_defined_in"],
        })
    declared_missing = sorted(n for n in t7_names if n not in all_nodes)

    bus_info = repo.buses(arch_variant)
    cat_labels = {c[0]: c[1] for c in CATEGORIES}
    coverage_can = {cid: {"signals": 0, "buses": {}} for cid in CATEGORY_IDS}
    buses_out = {}
    excluded_foreign = 0

    for bus in buses:
        frames = repo.frames(arch_variant, bus)
        info = dict(bus_info.get(bus) or {"protocol": None, "bitrate_kbps": None, "display_name_en": None})
        stats = {"messages_total": len(frames),
                 "messages_from_parent": sum(1 for f in frames.values() if f["defined_in"] != arch_variant),
                 "messages_overriding_parent": sum(1 for f in frames.values() if f["overrides_parent"])}
        msgs = []
        for key, fr in frames.items():
            d = fr["data"]
            fname = str(d.get("name", key))
            senders = [str(s) for s in (d.get("senders") or [])]
            resolved = {alias.get(s, s) for s in senders}
            in_t7 = None if not senders else bool(resolved & t7_names)
            sigs = []
            for sname, sd in (d.get("signals") or {}).items():
                sd = sd or {}
                if sd.get("unused"):
                    continue
                comment = _en(sd.get("comment")) or ""
                cats = match_categories(fname, str(sname), comment)
                if not cats:
                    continue
                if in_t7 is False:
                    excluded_foreign += 1
                    continue
                rec = describe_signal(str(sname), sd)
                rec["categories"] = [c for c, _ in cats]
                matched = sorted({m for _, m in cats})
                if matched != ["name"]:
                    rec["matched_by"] = matched  # omitido quando só o nome casou
                sigs.append(rec)
                for c, _ in cats:
                    coverage_can[c]["signals"] += 1
                    coverage_can[c]["buses"][bus] = coverage_can[c]["buses"].get(bus, 0) + 1
            if not sigs:
                continue
            ext = bool(d.get("extended"))
            msgs.append({
                "id": f"0x{hex_id(d['id'], ext)}",
                "key": key,
                "name": fname,
                "type": d.get("type"),
                **({"extended": True} if ext else {}),
                "length": d.get("length"),
                "period": [str(p) for p in (d.get("periodicity") or [])],
                "senders": senders,
                "sender_in_t7": in_t7,
                "defined_in": fr["defined_in"],
                "overrides_parent": fr["overrides_parent"],
                "signals": sigs,
            })
        buses_out[bus] = {**info, **stats, "candidate_messages": len(msgs),
                          "candidate_signals": sum(len(m["signals"]) for m in msgs), "messages": msgs}

    return {
        "_meta": meta,
        "architecture": {
            "car": car, "car_version": vname, "code": code,
            "variant": arch_variant,
            "inheritance": {
                "parent_field": repo.variant(arch_variant).get("parent"),
                "chain": chain,
                "rule": "frames por nome de arquivo (filho substitui pai); barramentos: filho sobrescreve; nós: filho primeiro, "
                        "atributos nulos preenchidos pelo pai, lista de barramentos em união (espelha dbmuxev/database.py)",
            },
            "years": version.get("years"),
            "all_buses": bus_info,
            "t7_nodes_by_network": {k: list(v) for k, v in sorted((version.get("nodes") or {}).items())},
            "optional_nodes": sorted(version.get("optional_nodes") or []),
            "ecu_models": {k: list(v) for k, v in sorted((version.get("ecu_models") or {}).items())},
            "nodes": nodes_out,
            "nodes_declared_but_without_definition": declared_missing,
            "nodes_defined_in_chain_total": len(all_nodes),
            "ecu_of_interest": ecu,
        },
        "filter": {
            "note": "sinais filtrados por regex de nome/comentário/quadro (tools/psa_re_extract.py::CATEGORIES); "
                    "'candidato' = nome compatível, NÃO garantia de semântica. Quadros enviados só por nós fora do T7 são descartados.",
            "excluded_signals_foreign_senders": excluded_foreign,
        },
        "coverage": _coverage(coverage_can, cat_labels),
        "buses": buses_out,
    }


def _coverage(coverage_can: dict, labels: dict) -> dict:
    out = {}
    for cid, v in coverage_can.items():
        rec = {"label": labels[cid]}
        if cid == "vehicle_speed":
            rec["extra"] = True
        rec.update({"can_signals": v["signals"], "can_buses": dict(sorted(v["buses"].items())),
                    "diag_params": [], "status": "missing"})
        out[cid] = rec
    return out


def merge_coverage(sig: dict, diag: dict) -> dict:
    """Acrescenta ao cobertura CAN os parâmetros de diagnóstico (LIDs) e o status por candidato."""
    cov = sig["coverage"]
    for lid in diag["read_parameters"]["lids"]:
        for p in lid["params"]:
            for cid in p.get("categories", []):
                cov[cid]["diag_params"].append(f"{lid['lid']}:{p['name']}")
    for rec in cov.values():
        rec["diag_params"].sort()
        can, dg = rec["can_signals"] > 0, bool(rec["diag_params"])
        rec["status"] = "can+diag" if can and dg else "can" if can else "diag" if dg else "missing"
    requested = [c for c in REQUESTED_CATEGORY_IDS]
    summary = {
        "requested_total": len(requested),
        "found_any": sum(1 for c in requested if cov[c]["status"] != "missing"),
        "found_can": sum(1 for c in requested if cov[c]["can_signals"] > 0),
        "found_diag": sum(1 for c in requested if cov[c]["diag_params"]),
        "missing": [c for c in requested if cov[c]["status"] == "missing"],
        "only_diag": [c for c in requested if cov[c]["status"] == "diag"],
    }
    sig["coverage_summary"] = summary
    return summary


# ======================================================================================================================
# Extração: diagnóstico (ME749_EC5)
# ======================================================================================================================

# Lista branca de serviços (padrão = proibido). Códigos KWP2000/KWP-PSA2000/UDS.
READ_SERVICES = {0x12, 0x13, 0x17, 0x18, 0x19, 0x1A, 0x21, 0x22}
SESSION_SERVICES = {0x3E, 0x81, 0x82}
_FORBIDDEN_REASON = {
    0x10: "troca de sessão de diagnóstico (pode abrir sessão de programação)",
    0x11: "reset de ECU",
    0x14: "limpeza de DTC",
    0x20: "encerra sessão de diagnóstico",
    0x23: "leitura de memória por endereço (fora do escopo de parâmetros)",
    0x27: "security access (seed/key) - precursor de operações privilegiadas",
    0x28: "controle de comunicação",
    0x2C: "definição dinâmica de identificador",
    0x2E: "escrita por identificador",
    0x2F: "controle de E/S por identificador",
    0x30: "controle de E/S por identificador local (atuação)",
    0x31: "rotina (atuação/teste)",
    0x32: "parada de rotina",
    0x33: "resultado de rotina",
    0x34: "request download (programação)",
    0x35: "request upload",
    0x36: "transfer data (programação)",
    0x37: "transfer exit (programação)",
    0x3B: "escrita por identificador local",
    0x3D: "escrita de memória",
    0x83: "temporização de acesso",
    0x85: "controle de configuração de DTC",
}


def classify_service(sid: int) -> dict:
    """Lista branca: leitura / sessão / proibido (padrão). Serviço desconhecido SEMPRE sai proibido."""
    if sid in READ_SERVICES:
        return {"status": "read", "read_only": True, "usable": True}
    if sid in SESSION_SERVICES:
        return {"status": "session", "read_only": True, "usable": True,
                "note": "gerenciamento de sessão/keep-alive; não lê nem escreve dados"}
    return {"status": "forbidden", "read_only": False, "usable": False,
            "reason": _FORBIDDEN_REASON.get(sid, "serviço não classificado: proibido por padrão")}


def _service_catalog(repo: PsaRepo, declared_protocols=None):
    # Ordem de busca dos nomes: o conjunto de serviços da ECU é KWP (0x21/0x30/0x31); UDS só como último recurso.
    names = ("KWP-PSA2000", "KWP2000", "UDS")
    cat = {}
    for pn in names:
        proto = repo.protocol(pn)
        for sid, sd in sorted((proto.get("services") or {}).items()):
            if isinstance(sid, int) and sid not in cat:
                cat[sid] = {"name": (sd or {}).get("name"), "request": (sd or {}).get("request"),
                            "response": (sd or {}).get("response"), "protocol_source": pn}
    return cat


def _lid_params(x: dict, lid: int):
    params = []
    for pname, pd in (x.get("params") or {}).items():
        rec = describe_signal(str(pname), pd)
        cats = match_categories("", str(pname), rec.get("comment_en", ""))
        if cats:
            rec["categories"] = [c for c, _ in cats]
        params.append(rec)
    return params


def build_diag_doc(repo: PsaRepo, meta: dict, car: str, code: str, variant: str | None, ecu: str):
    node, _, model = ecu.partition("/")
    if not model:
        raise PsaRepoError(f"--ecu deve ser NÓ/MODELO (ex.: CMM/ME749_EC5), recebido {ecu!r}")
    _vname, version = repo.car_version(car, code=code, variant=variant)
    arch_variant = variant or version.get("architecture")
    where, d = repo.diag_dir(arch_variant, node, model)
    ecu_doc = load_file(d / "ecu.yml")
    declared = list(ecu_doc.get("protocols") or [])
    catalog = _service_catalog(repo, declared)

    services = []
    for sid in sorted(ecu_doc.get("services") or []):
        c = classify_service(sid)
        cat = catalog.get(sid, {})
        rec = {"id": f"0x{sid:02X}", "name": cat.get("name"), "request": cat.get("request"),
               "response": cat.get("response"), "protocol_source": cat.get("protocol_source"), **c}
        services.append(rec)

    lids, forbidden_lids = [], []
    for f in sorted((d / "lids").glob("*.yml")) if (d / "lids").is_dir() else []:
        x = load_file(f)
        lid = x["lid"]
        access = x.get("access", "read")
        rec = {"lid": f"0x{lid:02X}", "name": x.get("name"), "kind": x.get("kind"), "access": access,
               "length_bytes": x.get("length"), "read_request": f"21 {lid:02X}",
               "title_en": _en(x.get("display_name")), "params": _lid_params(x, lid)}
        if access != "read":
            rec["write_forbidden"] = True
            forbidden_lids.append({"lid": rec["lid"], "name": rec["name"], "reason": f"access={access}: escrita (0x3B) proibida"})
        lids.append(rec)

    def listing(sub, idkey):
        out = []
        folder = d / sub
        for f in sorted(folder.glob("*.yml")) if folder.is_dir() else []:
            x = load_file(f)
            out.append({"id": f"0x{x[idkey]:02X}" if x[idkey] < 0x100 else f"0x{x[idkey]:04X}", "name": x.get("name"),
                        "title_en": _en(x.get("display_name")), "comment_en": _en(x.get("comment"))})
        return out

    dtc_entries = []
    dtc_path = d / "dtcs.yml"
    if dtc_path.is_file():
        for code_key, v in load_file(dtc_path).items():
            if code_key == "failure_types" or not isinstance(v, dict):
                continue
            dtc_entries.append({"code": str(code_key), "raw": str(v.get("raw")) if v.get("raw") is not None else None,
                                "name_en": _en(v.get("display_name"))})
    dtc_entries.sort(key=lambda e: e["code"])

    t7_variants = []
    for vn, vd in sorted((ecu_doc.get("variants") or {}).items()):
        if car in ((vd or {}).get("cars") or []):
            t7_variants.append({"variant": vn, "parts": [str(p) for p in (vd.get("parts") or [])]})

    addressing = []
    for a in ecu_doc.get("addressing") or []:
        addressing.append({"transport": a.get("transport"), "bus": a.get("bus"), "protocol_declared": a.get("protocol"),
                           "request_id": hex_if_int(a.get("request_id"), 3), "response_id": hex_if_int(a.get("response_id"), 3),
                           "comment_en": _en(a.get("comment"))})

    forbidden = {
        "services": [{"id": s["id"], "name": s["name"], "reason": s["reason"]} for s in services if s["status"] == "forbidden"],
        "security_access": [{"level": hex_if_int(s.get("level")), "reason": "security access: não usar"}
                            for s in (ecu_doc.get("security_access") or [])],
        "resets": [{"id": hex_if_int(k), "name": _en(v)} for k, v in sorted((ecu_doc.get("resets") or {}).items())],
        "ioctls": listing("ioctls", "ioctl"),
        "routines": listing("routines", "routine"),
        "write_lids": forbidden_lids,
        "dtc_clear": "serviço 0x14 (limpeza de DTC) proibido",
        "note": "itens listados só para documentação; NUNCA utilizáveis pelo 308 OS (guarda destrutiva do projeto).",
    }

    ident = ecu_doc.get("identification") or {}
    return {
        "_meta": meta,
        "ecu": {
            "node": ecu_doc.get("node"), "model": ecu_doc.get("model"), "title_en": _en(ecu_doc.get("display_name")),
            "variant_dir": where, "found_via_chain": repo.chain(arch_variant),
            "protocols_declared": declared,
            "protocol_consistency": "NÃO VERIFICADO: o PSA-RE declara addressing 'UDS' (CAN-TP, req/resp abaixo) mas o conjunto de "
                                    "serviços e os identificadores são KWP2000/KWP-PSA2000 (21 <LID>). Não se resolve aqui.",
            "addressing": addressing,
            "tester_present": ecu_doc.get("tester_present"),
            "identification": {"request": ident.get("request"), "part_number_bytes": ident.get("part_number"),
                               "comment_en": _en(ident.get("comment"))} if ident else None,
            "cars": sorted(ecu_doc.get("cars") or []),
            "variants_for_car": t7_variants,
            "variants_total": len(ecu_doc.get("variants") or {}),
        },
        "services": services,
        "read_parameters": {"lids": lids, "lid_count": len(lids),
                            "live_lid_count": sum(1 for x in lids if x["kind"] == "live"),
                            "param_count": sum(len(x["params"]) for x in lids)},
        "forbidden": forbidden,
        "dtcs": {"count": len(dtc_entries), "note": "leitura (0x17) apenas; limpeza (0x14) proibida", "entries": dtc_entries},
        "not_documented": [
            "algoritmo de seed/key do security access (não lido nem usado)",
            "mapeamento entre estes LIDs e os sinais que a central NWD recebe da caixa Raise",
            "se a ECU responde com o mesmo protocolo/IDs na unidade brasileira (EC5 Flex) - não validado no veículo",
            "formato real de resposta de erro/timeout (só o catálogo de respostas negativas do protocolo)",
        ],
    }


# ======================================================================================================================
# Saída determinística
# ======================================================================================================================

def dumps(obj, depth: int = 4, _level: int = 0, indent: int = 1) -> str:
    """JSON determinístico: estrutura expandida até `depth` níveis; abaixo disso, uma linha por objeto (pequeno e diff-ável)."""
    if _level >= depth or not isinstance(obj, (dict, list)) or not obj:
        return json.dumps(obj, ensure_ascii=False, separators=(", ", ": "))
    pad, pad_in = " " * (indent * _level), " " * (indent * (_level + 1))
    if isinstance(obj, dict):
        body = [f"{pad_in}{json.dumps(str(k), ensure_ascii=False)}: {dumps(v, depth, _level + 1, indent)}" for k, v in obj.items()]
        return "{\n" + ",\n".join(body) + f"\n{pad}}}"
    body = [f"{pad_in}{dumps(v, depth, _level + 1, indent)}" for v in obj]
    return "[\n" + ",\n".join(body) + f"\n{pad}]"


def _generation_date(arg: str | None) -> str:
    if arg:
        _dt.date.fromisoformat(arg)
        return arg
    epoch = os.environ.get("SOURCE_DATE_EPOCH")
    if epoch and epoch.isdigit():
        return _dt.datetime.fromtimestamp(int(epoch), _dt.timezone.utc).date().isoformat()
    return _dt.date.today().isoformat()


def make_meta(commit, date, tree=None, script="tools/psa_re_extract.py") -> dict:
    meta = {
        "schema_version": SCHEMA_VERSION,
        "source": SOURCE_URL,
        "commit": commit or "desconhecido",
    }
    if tree:
        meta["tree"] = tree
    meta.update({
        "license": LICENSE_ID,
        "attribution": ATTRIBUTION,
        "license_file": "vehicle/psa/LICENSE-PSA-RE",
        "generated": date,
        "generator": script,
        "confidence": CONFIDENCE,
        "simulated": False,
        "disclaimer": "Dados de documentação de terceiros (engenharia reversa do PSA-RE). Existir aqui NÃO significa que a central "
                      "NWD os receba: ela vê quadros próprios traduzidos pela caixa Raise (IDs Raise != IDs CAN PSA).",
    })
    return meta


def extract(clone, out_dir, car="T7", code="T71", variant=None, ecu=DEFAULT_ECU, buses=DEFAULT_BUSES,
            date=None, commit=None, tree=None):
    repo = PsaRepo(clone)
    commit = commit or repo.git_head()
    meta = make_meta(commit, _generation_date(date), tree)
    sig = build_signals_doc(repo, meta, car, code, variant, list(buses), ecu)
    diag = build_diag_doc(repo, meta, car, code, variant, ecu)
    merge_coverage(sig, diag)
    out = Path(out_dir)
    out.mkdir(parents=True, exist_ok=True)
    paths = {}
    for fname, doc in (("aee2004ev_signals.json", sig), ("me749_ec5_diag.json", diag)):
        p = out / fname
        p.write_text(dumps(doc) + "\n", encoding="utf-8", newline="\n")
        paths[fname] = p
    return sig, diag, paths


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(description="Extrai sinais AEE2004.ev e diagnóstico ME749_EC5 de um clone local do PSA-RE.")
    ap.add_argument("clone", help="caminho do clone do PSA-RE (somente leitura)")
    ap.add_argument("--out", default="vehicle/psa/", help="pasta de saída (padrão vehicle/psa/)")
    ap.add_argument("--car", default="T7")
    ap.add_argument("--code", default="T71", help="código de carroceria dentro de cars/<car>.yml (T71 = 308 hatch 5 portas)")
    ap.add_argument("--variant", default=None, help="força a variante (padrão: a da versão do carro, ex.: AEE2004.ev)")
    ap.add_argument("--ecu", default=DEFAULT_ECU, help="NÓ/MODELO do diagnóstico (padrão CMM/ME749_EC5)")
    ap.add_argument("--buses", nargs="+", default=list(DEFAULT_BUSES))
    ap.add_argument("--date", default=None, help="AAAA-MM-DD (padrão: SOURCE_DATE_EPOCH ou hoje)")
    ap.add_argument("--commit", default=None, help="SHA do commit (padrão: lido de <clone>/.git sem executar git)")
    ap.add_argument("--tree", default=None, help="SHA da árvore (opcional, só registrado)")
    args = ap.parse_args(argv)
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    try:
        sig, diag, paths = extract(args.clone, args.out, args.car, args.code, args.variant, args.ecu, args.buses,
                                   args.date, args.commit, args.tree)
    except (PsaRepoError, YamlLiteError, BitsError) as exc:
        print(f"ERRO: {exc}", file=sys.stderr)
        return 2
    for name, b in sig["buses"].items():
        print(f"{name}: {b['messages_total']} mensagens resolvidas, {b['candidate_messages']} com candidatos, "
              f"{b['candidate_signals']} sinais candidatos")
    cs = sig["coverage_summary"]
    print(f"candidatos: {cs['found_any']}/{cs['requested_total']} achados (CAN {cs['found_can']}, diagnóstico {cs['found_diag']}); "
          f"ausentes: {', '.join(cs['missing']) or '-'}")
    rp = diag["read_parameters"]
    print(f"{diag['ecu']['model']}: {len(diag['services'])} serviços, {rp['lid_count']} LIDs de leitura, {rp['param_count']} parâmetros, "
          f"{diag['dtcs']['count']} DTCs")
    for p in paths.values():
        print(f"gerado: {p}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
