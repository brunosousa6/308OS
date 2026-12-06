"""Correlação offline dos quadros Raise 0x33/0x34/0x35 (logcat da NWD) com anotações do painel (frente A4).

Fluxo: `python -m toolkit raise-correlate <logcat.txt> [--annotations painel.csv|json]`.

O QUE É (e o que não é):
- Os quadros vêm da caixa CAN Raise via UART para a central NWD (NÃO são IDs CAN PSA brutos). O formato foi deduzido por análise
  ESTÁTICA: `2E tipo 06 d0..d5 chk`, big-endian, `chk = (soma(tipo..d5) & 0xFF) ^ 0xFF`. Unidades e disponibilidade reais NÃO
  estão confirmadas: este módulo existe para confirmá-las (ou refutá-las) com a captura de campo.
- O parser é um PORTE FIEL de `NwdTripFrame.java` (android/app/src/main/java/br/os308/shell/vehicle/), linhas citadas abaixo.
  Ele guarda o u16 BRUTO de cada slot e, separado, o valor "decodificado pela regra da NWD" (o que o Shell exibiria).
- Somente leitura de arquivos de texto do PC. Nunca fala com a central, o ADB nem a caixa CAN.
- Dado de fixture SINTÉTICO é marcado `simulated: true` e faixa SIMULADO: nunca é evidência do carro (regra 3).

Graus (mesma escala do projeto): confirmado / provável / não verificado.
  confirmado     >= 2 amostras INDEPENDENTES do painel (valores anotados distintos E u16 distintos), todas dentro da tolerância
                 (meia resolução do que foi anotado), uma única hipótese (endian, forma, escala) encaixa, o endian é o do Java
                 (BE) e, no consumo, a unidade do painel foi informada.
  provável       encaixa em tudo, mas falta uma das condições acima (1 valor só, empate de hipóteses, LE, unidade do painel
                 ausente) ou só há amostras da tela da NWD (prova paridade de decodificação, NÃO a unidade física).
  não verificado nada encaixa, não há amostra, não há hora no log ou o campo não tem slot nos quadros.
"""
from __future__ import annotations

import csv
import datetime as dt
import hashlib
import io
import json
import re
import statistics
import unicodedata
from collections import Counter
from pathlib import Path

from .device import MAC, redact
from .fwlib import pathguard

ROOT = Path(__file__).resolve().parent.parent

# ---- constantes copiadas de NwdTripFrame.java:14-16
INSTANT, TRIP_A, TRIP_B = 0x33, 0x34, 0x35
MARK = "distribution--"
PAYLOAD = 6
SRC = "DataHandler.java"
TYPE_LABEL = {INSTANT: "0x33 instantâneo/autonomia", TRIP_A: "0x34 Trip A", TRIP_B: "0x35 Trip B"}
SLOT_NAMES = ("oil", "second", "third")
# Java String.trim(): remove tudo <= U+0020
_JTRIM = "".join(chr(i) for i in range(33))
_HEXCH = set("0123456789abcdefABCDEF")

# ---- sanitização
_IPV4 = re.compile(r"(?<![\d.])(?:(?:25[0-5]|2[0-4]\d|1?\d?\d)\.){3}(?:25[0-5]|2[0-4]\d|1?\d?\d)(?::\d{1,5})?(?![\d.])")
_PHONE = re.compile(r"(?<![\d.])(?:\+\d{1,3}[ -]?)?\(?\d{2}\)?[ -]?9?\d{4}[ -]?\d{4}(?![\d.])")
_SSID = re.compile(r"(?i)(\bssid\b\s*[=:]?\s*)(\"[^\"]*\"|'[^']*'|\S+)")
_BSSID_ETC = re.compile(r"(?i)\b(bssid|wifimac|btaddr)\b\s*[=:]\s*\S+")


def scrub_strict(text: str) -> str:
    """Seguro para o texto inteiro (não casa hex dos quadros): MAC, IPv4, SSID."""
    text = MAC.sub("XX:XX:XX:XX:XX:XX", text)
    text = _IPV4.sub("<IP>", text)
    text = _BSSID_ETC.sub(lambda m: f"{m.group(1)}=<REDACTED>", text)
    return _SSID.sub(lambda m: f"{m.group(1)}<SSID>", text)


def sanitize(text: str) -> str:
    """Texto livre (notas, origens, nomes, mensagens de erro): strict + telefone + redact() do device."""
    return _PHONE.sub("<TEL>", redact(scrub_strict(str(text))))


# ======================================================================================= quadro (porte NwdTripFrame.java)

def extract_hex(line: str) -> str | None:
    """NwdTripFrame.fromLog (NwdTripFrame.java:36-41): exige `distribution--` e depois `------` e `DataHandler.java` na linha."""
    if line is None:
        return None
    m = line.find(MARK)
    at = -1 if m < 0 else line.find("------", m)
    if at < 0:
        return None
    hexs = line[at + 6:].strip(_JTRIM)
    if hexs[:2].upper() == "FD":                       # formato FD confirmado em campo (2026-12-06): sem DataHandler.java
        return hexs
    return hexs if SRC in line else None


def decode_hex(hexs: str) -> tuple[dict | None, str | None]:
    """NwdTripFrame.parse (NwdTripFrame.java:43-59). Devolve (quadro, None) ou (None, motivo).

    Motivos (todos viram null no Java): truncado, longo, outro_comprimento, hex_invalido, outro_quadro, checksum.
    A ordem das checagens é a do Java: comprimento (45), hex (47-51), cabeçalho/tipo/tamanho (52), checksum (53-55).

    Formato FD (campo 2026-12-06): `FD len tipo payload ck`, len = bytes após o FD, ck = soma(len..payload) & 0xFF (sem XOR);
    consumo bruto = L/100 km x 10 (km/L = 1000/bruto). Devolve também `"fd": True`."""
    if hexs[:2].upper() == "FD":
        return _decode_fd(hexs)
    if len(hexs) != (PAYLOAD + 4) * 2:                                   # java:45
        pre = hexs[:4].upper()
        if pre in ("2E33", "2E34", "2E35"):
            return None, "truncado" if len(hexs) < 20 else "longo"
        return None, "outro_comprimento"
    if any(c not in _HEXCH for c in hexs):                               # java:47-51
        return None, "hex_invalido"
    b = [int(hexs[i * 2:i * 2 + 2], 16) for i in range(10)]
    if b[0] != 0x2E or b[1] < INSTANT or b[1] > TRIP_B or b[2] != PAYLOAD:   # java:52
        return None, "outro_quadro"
    s = sum(b[1:9])                                                      # java:53-54 (i = 1 .. n-2)
    if ((s & 255) ^ 255) != b[9]:                                        # java:55
        return None, "checksum"
    raw = [b[3] << 8 | b[4], b[5] << 8 | b[6], b[7] << 8 | b[8]]         # java:57-58, big-endian
    return {"type": b[1], "hex": hexs.upper(), "raw": raw}, None


def _decode_fd(hexs: str) -> tuple[dict | None, str | None]:
    if len(hexs) % 2 or len(hexs) < 20:
        return None, "truncado"
    if any(c not in _HEXCH for c in hexs):
        return None, "hex_invalido"
    b = [int(hexs[i * 2:i * 2 + 2], 16) for i in range(len(hexs) // 2)]
    if b[2] < INSTANT or b[2] > TRIP_B:
        return None, "outro_quadro"
    if b[1] != len(b) - 1:
        return None, "outro_comprimento"
    if (sum(b[1:-1]) & 255) != b[-1]:
        return None, "checksum"
    raw = [b[3] << 8 | b[4], b[5] << 8 | b[6], b[7] << 8 | b[8]]
    return {"type": b[2], "hex": hexs.upper(), "raw": raw, "fd": True}, None


def _fd_decoded(type_: int, raw: list[int]) -> dict:
    inst = type_ == INSTANT
    def ok(v, mx):
        return None if v in (0xFFFF, 0x1999) or v > mx else float(v)
    return {"oil": None if raw[0] in (0, 0xFFFF) else round(raw[0] / 10, 4),   # L/100 km; km/L = 1000/bruto
            "second": ok(raw[1], 2000 if inst else 250), "third": ok(raw[2], 6000 if inst else 9999)}


def nwd_decoded(type_: int, raw: list[int], fd: bool = False) -> dict:
    if fd:
        return _fd_decoded(type_, raw)
    """Valor que o decodificador da NWD/Java produziria (NwdTripFrame.java:33,57-58): null quando acima do limite."""
    inst = type_ == INSTANT
    out = {}
    for name, v, mx, scale in (("oil", raw[0], 300.0, 10.0), ("second", raw[1], 2000.0 if inst else 250.0, 1.0),
                               ("third", raw[2], 6000.0 if inst else 9999.0, 1.0)):
        val = v / scale
        out[name] = None if val > mx else round(val, 4)
    return out


def swap16(v: int) -> int:
    return (v & 255) << 8 | v >> 8


# ======================================================================================= leitura do logcat

_TIME = re.compile(r"^(?:(?P<y>\d{4})-)?(?P<mo>\d\d)-(?P<d>\d\d)\s+(?P<h>\d\d):(?P<mi>\d\d):(?P<s>\d\d)(?:\.(?P<ms>\d{1,6}))?")
_CHATTY = re.compile(r"(?i)\b(expire|identical)\s+(\d+)\s+lines?")


def _read_text(path: Path) -> str:
    data = path.read_bytes()
    if data[:2] in (b"\xff\xfe", b"\xfe\xff"):
        return data.decode("utf-16", errors="replace")
    return data.decode("utf-8-sig", errors="replace")


def _line_time(line: str, year: int | None) -> tuple[dt.datetime | None, bool]:
    """(hora, tinha_ano). Formatos: `-v time`/`threadtime` (MM-DD hh:mm:ss.mmm), `-v year` (AAAA-MM-DD ...). `-v brief`: sem hora."""
    m = _TIME.match(line)
    if not m:
        return None, False
    y = int(m["y"]) if m["y"] else (year if year is not None else 2000)
    try:
        ms = int((m["ms"] or "0").ljust(6, "0")[:6])
        return dt.datetime(y, int(m["mo"]), int(m["d"]), int(m["h"]), int(m["mi"]), int(m["s"]), ms), bool(m["y"])
    except ValueError:
        return None, False


def is_synthetic_text(text: str, name: str = "") -> bool:
    head = "\n".join(text.splitlines()[:20]).upper()
    return "SINTÉTICO" in head or "SINTETICO" in head or "SINTETIC" in name.upper().replace("É", "E")


def parse_log(text: str, year: int | None = None) -> dict:
    """Extrai os quadros Raise. Nunca guarda a linha crua (só hex, hora e contadores)."""
    stats: Counter = Counter()
    rej: Counter = Counter()
    frames: list[dict] = []
    chatty: list[dict] = []
    seen: set = set()
    last_hex: dict[int, str] = {}
    has_time = False
    year_seen = False
    for n, line in enumerate(text.splitlines(), 1):
        stats["linhas"] += 1
        hx = extract_hex(line)
        if hx is None:
            stats["linhas_nao_raise"] += 1
            cm = _CHATTY.search(line)
            if cm and "chatty" in line.lower():
                t, _ = _line_time(line, year)
                chatty.append({"linha": n, "tipo": cm.group(1).lower(), "n": int(cm.group(2)),
                               "nwd_can": ("nwd.can" in line.lower() or "can.setting" in line.lower()), "t": t})
            continue
        stats["linhas_candidatas"] += 1
        f, why = decode_hex(hx)
        if f is None:
            rej[why] += 1
            continue
        t, had_year = _line_time(line, year)
        year_seen = year_seen or had_year
        has_time = has_time or t is not None
        f["linha"] = n
        f["t"] = t
        if t is not None:
            key = (t, f["type"], f["hex"])
            if key in seen:                                   # mesma hora+tipo+hex: arquivo sobreposto / captura dupla
                stats["duplicatas_removidas"] += 1
                continue
            seen.add(key)
        if last_hex.get(f["type"]) == f["hex"]:
            stats["repetidos_consecutivos"] += 1              # estado inalterado: informativo, NÃO é descartado
        last_hex[f["type"]] = f["hex"]
        stats["quadros_validos"] += 1
        frames.append(f)
    return {"stats": stats, "rejeitados": rej, "frames": frames, "chatty": chatty, "has_time": has_time, "year_in_log": year_seen}


def _gaps(frames: list[dict]) -> dict:
    """Perda de sequência: o quadro não tem contador; só dá para inferir por lacunas de tempo por tipo."""
    out = {}
    for ty in (INSTANT, TRIP_A, TRIP_B):
        ts = sorted(f["t"] for f in frames if f["type"] == ty and f["t"] is not None)
        if len(ts) < 4:
            continue
        d = [(b - a).total_seconds() for a, b in zip(ts, ts[1:])]
        med = statistics.median(d)
        thr = max(5 * med, 10.0)
        big = [{"de": _fmt(a), "ate": _fmt(b), "s": round(x, 3)} for (a, b), x in zip(zip(ts, ts[1:]), d) if x > thr]
        out[f"0x{ty:02X}"] = {"mediana_s": round(med, 3), "limiar_s": round(thr, 3), "lacunas": big[:20], "n_lacunas": len(big)}
    return out


def _fmt(t: dt.datetime | None) -> str | None:
    return None if t is None else t.strftime("%m-%d %H:%M:%S.") + f"{t.microsecond // 1000:03d}"


def frame_summary(frames: list[dict], cap: int = 400) -> dict:
    """Por tipo: contagens, faixa de cada slot e execuções de estado (estado = u16 inalterado), sem linhas cruas."""
    out = {}
    for ty in (INSTANT, TRIP_A, TRIP_B):
        fs = [f for f in frames if f["type"] == ty]
        if not fs:
            out[f"0x{ty:02X}"] = {"quadros": 0}
            continue
        runs: list[dict] = []
        for f in fs:
            if runs and runs[-1]["hex"] == f["hex"]:
                runs[-1]["n"] += 1
                runs[-1]["ate"] = _fmt(f["t"])
                continue
            runs.append({"hex": f["hex"], "de": _fmt(f["t"]), "ate": _fmt(f["t"]), "n": 1, "raw": f["raw"],
                         "nwd": nwd_decoded(ty, f["raw"], f.get("fd", False))})
        slots = {}
        for i, nm in enumerate(SLOT_NAMES):
            vs = [f["raw"][i] for f in fs]
            slots[nm] = {"min": min(vs), "max": max(vs), "distintos": len(set(vs)), "sentinela_ffff": sum(1 for v in vs if v == 0xFFFF),
                         "invalido_regra_nwd": sum(1 for f in fs if nwd_decoded(ty, f["raw"], f.get("fd", False))[nm] is None)}
        out[f"0x{ty:02X}"] = {"quadros": len(fs), "estados_distintos": len({f["hex"] for f in fs}), "slots_u16": slots,
                              "execucoes": runs[:cap], "execucoes_truncadas": len(runs) > cap}
    return out


# ======================================================================================= anotações do painel

# campo canônico -> (tipo do quadro, slot, grandeza)
FIELD_SLOT = {
    "trip_a_km": (TRIP_A, 2, "dist"), "trip_a_velocidade": (TRIP_A, 1, "vel"), "trip_a_consumo": (TRIP_A, 0, "cons"),
    "trip_b_km": (TRIP_B, 2, "dist"), "trip_b_velocidade": (TRIP_B, 1, "vel"), "trip_b_consumo": (TRIP_B, 0, "cons"),
    "autonomia": (INSTANT, 1, "dist"), "consumo_instantaneo": (INSTANT, 0, "cons"),
}
NO_SLOT = {"hodometro": "hodômetro não tem slot: 0x33/0x34/0x35 só carregam 3 x u16 (<= 65535) e o Java limita a distância a 9999"}


def _norm(s: str) -> str:
    s = unicodedata.normalize("NFKD", s or "").encode("ascii", "ignore").decode().lower()
    return re.sub(r"[^a-z0-9]+", " ", s).strip()


def canonical_field(campo: str) -> tuple[str | None, tuple | None]:
    """Nome livre -> (canônico, slot explícito). `0x34.third` (ou `34 third`) força um slot (exploratório)."""
    n = _norm(campo)
    m = re.fullmatch(r"(?:0x)?(33|34|35) ?(oil|second|third)", n)
    if m:
        return f"slot_0x{m[1]}_{m[2]}", (int(m[1], 16), SLOT_NAMES.index(m[2]), "livre")
    if "hod" in n or "odo" in n:
        return "hodometro", None
    if "autonom" in n or "range" in n or "restante" in n:
        return "autonomia", None
    trip = re.search(r"(?:trip|viagem|parcial|tripmeter) ?([ab])\b", n) or re.search(r"\btrip([ab])\b", n)
    if trip:
        t = trip.group(1)
        if re.search(r"vel|speed|km h|kmh", n):
            return f"trip_{t}_velocidade", None
        if re.search(r"cons|l 100|l100|litros|media|medio|km l", n):
            return f"trip_{t}_consumo", None
        if re.search(r"km|dist|percorr", n) or n.endswith(t):
            return f"trip_{t}_km", None
    if "inst" in n and ("cons" in n or "l 100" in n):
        return "consumo_instantaneo", None
    return None, None


def parse_number(s) -> tuple[float | None, int]:
    """'5,2' -> (5.2, 1); '127.324' -> (127324.0, 0); devolve (valor, casas decimais)."""
    if isinstance(s, (int, float)) and not isinstance(s, bool):
        txt = repr(s)
        return float(s), (len(txt.split(".")[1]) if "." in txt and not txt.endswith(".0") else 0)
    t = str(s or "").strip().replace(" ", "")
    if re.fullmatch(r"\d{1,3}(\.\d{3})+(,\d+)?", t):
        t = t.replace(".", "")
    t = t.replace(",", ".")
    if not re.fullmatch(r"[+-]?\d+(\.\d+)?", t):
        return None, 0
    return float(t), (len(t.split(".")[1]) if "." in t else 0)


def parse_ts(s, year_hint: int | None = None) -> dt.datetime | None:
    s = str(s or "").strip().replace("T", " ").rstrip("Z")
    s = re.sub(r"([+-]\d\d:?\d\d)$", "", s).strip()
    for fmt in ("%Y-%m-%d %H:%M:%S.%f", "%Y-%m-%d %H:%M:%S", "%Y-%m-%d %H:%M", "%d/%m/%Y %H:%M:%S", "%d/%m/%Y %H:%M"):
        try:
            return dt.datetime.strptime(s, fmt)
        except ValueError:
            pass
    for fmt in ("%m-%d %H:%M:%S.%f", "%m-%d %H:%M:%S", "%m-%d %H:%M"):
        try:
            return dt.datetime.strptime(f"{year_hint or 2000} {s}", "%Y " + fmt)
        except ValueError:
            pass
    for fmt in ("%H:%M:%S", "%H:%M"):
        try:
            tm = dt.datetime.strptime(s, fmt)
            return tm                                               # só hora (ano 1900): ganha o dia do log depois
        except ValueError:
            pass
    return None


_ORIGIN = (("painel", ("painel", "cluster", "instrument", "visor", "mostrador", "quadro de instrumentos")),
           ("tela_nwd", ("nwd", "tela", "central", "head unit", "headunit")))


def origin_class(o: str) -> str:
    n = _norm(o)
    for cls, keys in _ORIGIN:
        if any(k in n for k in keys):
            return cls
    return "painel" if not n else "outro"


def load_annotations(path: Path, year_hint: int | None = None) -> tuple[list[dict], list[str], bool]:
    """CSV (`timestamp,campo,valor,unidade,origem[,nota]`; `#` = comentário) ou JSON (lista ou {"anotacoes": [...]})."""
    text = _read_text(path)
    problems: list[str] = []
    rows: list[dict] = []
    if path.suffix.lower() == ".json" or text.lstrip().startswith(("[", "{")):
        obj = json.loads(text)
        if isinstance(obj, dict):
            rows = obj.get("anotacoes") or obj.get("annotations") or obj.get("rows") or []
        else:
            rows = obj
        rows = [dict(r) for r in rows if isinstance(r, dict)]
    else:
        body = "\n".join(ln for ln in text.splitlines() if ln.strip() and not ln.lstrip().startswith("#"))
        rows = [dict(r) for r in csv.DictReader(io.StringIO(body), dialect=csv.Sniffer().sniff(body.splitlines()[0], ",;\t") if body else csv.excel)] if body else []
    out = []
    for i, r in enumerate(rows, 1):
        g = {_norm(k).replace(" ", "_"): v for k, v in r.items() if k is not None}
        val, dec = parse_number(g.get("valor", g.get("value")))
        ts = parse_ts(g.get("timestamp", g.get("hora", g.get("t"))), year_hint)
        campo = str(g.get("campo", g.get("field", "")))
        canon, explicit = canonical_field(campo)
        if val is None or ts is None:
            problems.append(f"anotação {i}: valor ou timestamp ilegível ({sanitize(campo)!r})")
            continue
        out.append({"i": i, "t": ts, "campo": sanitize(campo), "canon": canon, "slot": explicit, "valor": val, "casas": dec,
                    "unidade": sanitize(g.get("unidade", g.get("unit", "")) or ""),
                    "origem": sanitize(g.get("origem", g.get("origin", "")) or ""),
                    "classe": origin_class(str(g.get("origem", g.get("origin", "")) or "")),
                    "nota": sanitize(g.get("nota", g.get("note", "")) or "")})
    return out, problems, is_synthetic_text(text, path.name)


# ======================================================================================= ajuste

LIN_SCALES = (1.0, 0.1, 0.5, 0.01, 0.05, 0.2, 0.25, 2.0, 10.0, 0.001)
RECIP_SCALES = (0.1, 1.0, 0.01)          # consumo: v = 100 / (k * raw)  (L/100km <-> km/L)
_PREF = {k: i for i, k in enumerate(LIN_SCALES)}


def _cons_unit(u: str) -> str:
    n = _norm(u).replace(" ", "")
    if "kml" in n or "kmpl" in n or "kmlitro" in n:
        return "km/L"
    if "100" in n or "l100" in n:
        return "L/100km"
    return ""


def hypotheses(kind: str) -> list[dict]:
    hs = []
    for end in ("BE", "LE"):
        for k in LIN_SCALES:
            hs.append({"endian": end, "forma": "linear", "k": k})
        if kind == "cons":
            for k in RECIP_SCALES:
                hs.append({"endian": end, "forma": "reciproca", "k": k})
    return hs


def predict(h: dict, raw_be: int) -> float | None:
    r = raw_be if h["endian"] == "BE" else swap16(raw_be)
    if h["forma"] == "linear":
        return r * h["k"]
    return None if r == 0 else 100.0 / (r * h["k"])


def _hyp_label(h: dict) -> str:
    f = f"valor = u16 x {h['k']:g}" if h["forma"] == "linear" else f"valor = 100 / (u16 x {h['k']:g})"
    return f"{h['endian']}: {f}"


def _fit(samples: list[dict], kind: str) -> dict:
    res = []
    for h in hypotheses(kind):
        errs, ok = [], 0
        for s in samples:
            p = predict(h, s["raw"])
            e = None if p is None else abs(p - s["valor"])
            errs.append(e)
            if e is not None and e <= s["tol"]:
                ok += 1
        good = [e for e in errs if e is not None]
        res.append({"h": h, "ok": ok, "max_err": max(errs, key=lambda x: 1e18 if x is None else x) if good else None,
                    "mean_err": statistics.fmean(good) if good else None, "err_none": sum(1 for e in errs if e is None)})
    res.sort(key=lambda r: (-r["ok"], r["mean_err"] if r["mean_err"] is not None else 1e18, r["h"]["endian"] != "BE",
                            r["h"]["forma"] != "linear", _PREF.get(r["h"]["k"], 99)))
    return {"best": res[0], "all_fit": [r for r in res if r["ok"] == len(samples)], "tested": len(res)}


def _nearest(frames_t: list[dict], t: dt.datetime, window: float) -> tuple[dict | None, int]:
    best, bd, near = None, None, set()
    for f in frames_t:
        d = abs((f["t"] - t).total_seconds())
        if d <= window:
            near.add(f["hex"])
            if bd is None or d < bd:
                best, bd = f, d
    return best, len(near)


def correlate(frames: list[dict], anns: list[dict], offset: float = 0.0, window: float = 15.0, has_time: bool = True) -> dict:
    out = {}
    by_field: dict[str, list[dict]] = {}
    for a in anns:
        by_field.setdefault(a["canon"] or f"?{a['campo']}", []).append(a)
    day = next((f["t"] for f in frames if f["t"] is not None), None)
    for name, rows in sorted(by_field.items()):
        entry = {"amostras_anotadas": len(rows)}
        slot = FIELD_SLOT.get(name) or next((r["slot"] for r in rows if r["slot"]), None)
        if name in NO_SLOT:
            entry.update(grau="não verificado", motivo=NO_SLOT[name], slot=None)
            out[name] = entry
            continue
        if name.startswith("?") or slot is None:
            entry.update(grau="não verificado", motivo="campo não reconhecido (use nomes como 'Trip A km', 'Trip B consumo', 'autonomia')", slot=None)
            out[name] = entry
            continue
        ty, si, kind = slot
        entry["slot"] = f"0x{ty:02X}.{SLOT_NAMES[si]}"
        if not has_time:
            entry.update(grau="não verificado", motivo="o log não tem hora (-v brief): sem correlação temporal; recapture com `logcat -v time` ou `-v threadtime`")
            out[name] = entry
            continue
        ft = [f for f in frames if f["type"] == ty and f["t"] is not None]
        if not ft:
            entry.update(grau="não verificado", motivo=f"nenhum quadro 0x{ty:02X} íntegro no log")
            out[name] = entry
            continue
        used: dict[str, list[dict]] = {"painel": [], "tela_nwd": [], "outro": []}
        excl, unmatched = [], 0
        for a in rows:
            t = a["t"]
            if t.year == 1900 and day is not None:
                t = t.replace(year=day.year, month=day.month, day=day.day)
            t = t + dt.timedelta(seconds=offset)
            f, nraw = _nearest(ft, t, window)
            if f is None:
                unmatched += 1
                excl.append({"i": a["i"], "motivo": f"sem quadro 0x{ty:02X} em ±{window:g} s"})
                continue
            raw = f["raw"][si]
            if raw == 0xFFFF:
                excl.append({"i": a["i"], "motivo": "sentinela 0xFFFF no quadro"})
                continue
            if kind == "cons" and raw == 0:
                excl.append({"i": a["i"], "motivo": "consumo 0 no quadro (RaiseTrip.java:163 trata como sem valor)"})
                continue
            tol = 0.5 * 10 ** (-a["casas"]) + 1e-9
            used[a["classe"]].append({"i": a["i"], "valor": a["valor"], "raw": raw, "tol": tol, "unidade": a["unidade"], "hex": f["hex"],
                                      "raws_na_janela": nraw, "fora_regra_nwd": nwd_decoded(ty, f["raw"], f.get("fd", False))[SLOT_NAMES[si]] is None})
        entry["excluidas"] = excl
        pan = used["painel"]
        grade_set, cls = (pan, "painel") if pan else ((used["outro"], "outro") if used["outro"] else (used["tela_nwd"], "tela_nwd"))
        entry["amostras_usadas"] = {k: len(v) for k, v in used.items()}
        if not grade_set:
            entry.update(grau="não verificado", motivo="nenhuma amostra casou com quadro (hora/offset/janela?)")
            out[name] = entry
            continue
        pu = ""
        if kind == "cons":
            units = {_cons_unit(s["unidade"]) for s in grade_set}
            pu = units.pop() if len(units) == 1 else ""
        fit = _fit(grade_set, kind)
        best = fit["best"]
        entry["hipoteses_testadas"] = fit["tested"]
        entry["melhor"] = {"hipotese": _hyp_label(best["h"]), **best["h"], "acertos": f"{best['ok']}/{len(grade_set)}",
                           "erro_max": None if best["max_err"] is None else round(best["max_err"], 4),
                           "erro_medio": None if best["mean_err"] is None else round(best["mean_err"], 4)}
        if kind == "cons":
            lin = best["h"]["forma"] == "linear"
            entry["unidade_do_quadro"] = ("indeterminada (unidade do painel não informada)" if not pu else
                                          (pu if lin else ("km/L" if pu == "L/100km" else "L/100km")))
        entry["amostras"] = grade_set
        dv = len({round(s["valor"], 6) for s in grade_set})
        dr = len({s["raw"] for s in grade_set})
        motivos = []
        if best["ok"] < len(grade_set):
            entry.update(grau="não verificado", motivo=f"nenhuma hipótese encaixa em todas as amostras (melhor {best['ok']}/{len(grade_set)})")
            out[name] = entry
            continue
        if cls != "painel":
            motivos.append(f"só amostras de origem '{cls}': prova paridade de decodificação, não a unidade física")
        if dv < 2 or dr < 2:
            motivos.append("menos de 2 amostras independentes (valores anotados e u16 distintos)")
        if len(fit["all_fit"]) > 1:
            motivos.append(f"{len(fit['all_fit'])} hipóteses encaixam (empate): " + "; ".join(_hyp_label(r["h"]) for r in fit["all_fit"][:4]))
        if best["h"]["endian"] != "BE":
            motivos.append("o melhor ajuste é little-endian, contra o Java (big-endian): investigar antes de usar")
        if kind == "cons" and not pu:
            motivos.append("unidade do consumo no painel não informada (L/100km ou km/L)")
        if any(s["fora_regra_nwd"] for s in grade_set):
            motivos.append("amostra(s) fora da faixa válida da NWD (o Shell descartaria esse valor)")
        entry["grau"] = "provável" if motivos else "confirmado"
        entry["motivos"] = motivos
        out[name] = entry
    return out


# ======================================================================================= relatório

def analyze(log_path: str | Path, ann_path: str | Path | None = None, offset: float = 0.0, window: float = 15.0,
            year: int | None = None) -> dict:
    lp = Path(log_path)
    text = _read_text(lp)
    synth = is_synthetic_text(text, lp.name)
    anns, problems, asyn = ([], [], False)
    if ann_path:
        anns, problems, asyn = load_annotations(Path(ann_path), year)
        synth = synth or asyn
        if year is None:
            year = next((a["t"].year for a in anns if a["t"].year not in (1900, 2000)), None)
    parsed = parse_log(text, year)
    frames = parsed["frames"]
    st = parsed["stats"]
    chatty = parsed["chatty"]
    rep = {
        "ferramenta": "toolkit raise-correlate", "simulated": synth,
        "aviso": ("SIMULADO: entrada marcada como SINTÉTICA; não é captura do carro." if synth else
                  "Dado do arquivo informado; unidades e disponibilidade seguem NÃO confirmadas até a regra de promoção do RAISE_CAPTURE_ANALYSIS.md."),
        "entrada": {"log": sanitize(lp.name), "sha256": hashlib.sha256(lp.read_bytes()).hexdigest(),
                    "anotacoes": sanitize(Path(ann_path).name) if ann_path else None},
        "parametros": {"offset_s": offset, "janela_s": window, "ano": year},
        "linhas": {"total": st["linhas"], "nao_raise_removidas": st["linhas_nao_raise"], "candidatas_raise": st["linhas_candidatas"]},
        "quadros": {"validos": st["quadros_validos"], "duplicatas_removidas": st["duplicatas_removidas"],
                    "repetidos_consecutivos": st["repetidos_consecutivos"], "rejeitados": dict(parsed["rejeitados"]),
                    "por_tipo": {f"0x{t:02X}": sum(1 for f in frames if f["type"] == t) for t in (INSTANT, TRIP_A, TRIP_B)}},
        "tempo": {"log_com_hora": parsed["has_time"], "log_com_ano": parsed["year_in_log"]},
        "sequencia": {"contador_no_quadro": False,
                      "nota": "o quadro Raise não tem contador: perda só é inferida por lacunas de tempo e por linhas chatty do logd",
                      "lacunas": _gaps(frames),
                      "chatty": {"linhas": len(chatty), "linhas_elididas": sum(c["n"] for c in chatty),
                                 "relacionadas_nwd_can": sum(1 for c in chatty if c["nwd_can"])}},
        "resumo_quadros": frame_summary(frames),
        "anotacoes": {"lidas": len(anns), "problemas": problems},
        "campos": {},
        "notas": [],
    }
    if not parsed["has_time"]:
        rep["notas"].append("log sem hora (formato -v brief, o de NwdTripLog.java:36): correlação temporal impossível; usar -v time/threadtime na captura")
    if st["quadros_validos"] == 0:
        rep["notas"].append("nenhum quadro 0x33/0x34/0x35 íntegro: a caixa pode não enviar espontaneamente, canapp_debug pode não ter valido (chave lida só no init do processo) ou o log estourou o buffer de 1 MB")
    if parsed["rejeitados"].get("checksum"):
        rep["notas"].append(f"{parsed['rejeitados']['checksum']} quadro(s) com checksum inválido descartados (regra do Java)")
    if chatty:
        rep["notas"].append("linhas chatty presentes: parte dos quadros foi elidida pelo logd (não é perda da caixa)")
    if not anns:
        rep["notas"].append("nenhuma anotação do painel: só estatística dos quadros; nada foi correlacionado nem promovido")
    else:
        rep["campos"] = correlate(frames, anns, offset, window, parsed["has_time"])
    return _scrub_obj(json.loads(json.dumps(rep, ensure_ascii=False, default=str)))


def _scrub_obj(o):
    if isinstance(o, str):
        return scrub_strict(o)
    if isinstance(o, list):
        return [_scrub_obj(x) for x in o]
    if isinstance(o, dict):
        return {k: _scrub_obj(v) for k, v in o.items()}
    return o


def to_markdown(r: dict) -> str:
    L = []
    if r["simulated"]:
        L += ["> **SIMULADO / SINTÉTICO** — entrada de teste; nada aqui é medição do carro.", ""]
    L += ["# Correlação Raise 0x33/0x34/0x35", "", f"_{r['aviso']}_", "",
          f"- log: `{r['entrada']['log']}` (sha256 `{r['entrada']['sha256'][:16]}…`)",
          f"- anotações: `{r['entrada']['anotacoes']}` ({r['anotacoes']['lidas']} lidas)",
          f"- parâmetros: offset {r['parametros']['offset_s']:g} s · janela ±{r['parametros']['janela_s']:g} s · ano {r['parametros']['ano']}",
          f"- linhas: {r['linhas']['total']} (não-Raise removidas do relatório: {r['linhas']['nao_raise_removidas']}; candidatas: {r['linhas']['candidatas_raise']})",
          f"- quadros íntegros: {r['quadros']['validos']} {r['quadros']['por_tipo']} · duplicatas removidas: {r['quadros']['duplicatas_removidas']} · "
          f"estado repetido (mantido): {r['quadros']['repetidos_consecutivos']} · rejeitados: {r['quadros']['rejeitados'] or 'nenhum'}",
          f"- hora no log: {'sim' if r['tempo']['log_com_hora'] else 'NÃO'} · chatty: {r['sequencia']['chatty']['linhas']} linha(s), "
          f"{r['sequencia']['chatty']['linhas_elididas']} elidida(s)", ""]
    for n in r["notas"]:
        L.append(f"> {n}")
    if r["notas"]:
        L.append("")
    L += ["## Quadros", "", "| tipo | quadros | estados | u16 oil (min–max) | u16 second | u16 third | FFFF | inválidos pela regra NWD |", "|---|---|---|---|---|---|---|---|"]
    for k, v in r["resumo_quadros"].items():
        if not v["quadros"]:
            L.append(f"| {k} | 0 | | | | | | |")
            continue
        s = v["slots_u16"]
        L.append(f"| {k} | {v['quadros']} | {v['estados_distintos']} | {s['oil']['min']}–{s['oil']['max']} | {s['second']['min']}–{s['second']['max']} | "
                 f"{s['third']['min']}–{s['third']['max']} | {sum(x['sentinela_ffff'] for x in s.values())} | {sum(x['invalido_regra_nwd'] for x in s.values())} |")
    for k, g in r["sequencia"]["lacunas"].items():
        L.append(f"\nLacunas {k}: mediana {g['mediana_s']} s, limiar {g['limiar_s']} s, {g['n_lacunas']} lacuna(s)")
    L += ["", "## Campos do painel", ""]
    if not r["campos"]:
        L += ["_Sem correlação (ver notas)._", ""]
    else:
        L += ["| campo | slot | amostras (painel/NWD/outro) | melhor ajuste | acertos | erro máx | grau |", "|---|---|---|---|---|---|---|"]
        for k, c in r["campos"].items():
            m = c.get("melhor") or {}
            au = c.get("amostras_usadas", {})
            L.append(f"| {k} | {c.get('slot') or '—'} | {au.get('painel', 0)}/{au.get('tela_nwd', 0)}/{au.get('outro', 0)} | {m.get('hipotese', '—')} | "
                     f"{m.get('acertos', '—')} | {m.get('erro_max', '—')} | **{c['grau']}** |")
        L.append("")
        for k, c in r["campos"].items():
            why = c.get("motivos") or ([c["motivo"]] if c.get("motivo") else [])
            if c.get("unidade_do_quadro"):
                why = [f"unidade do quadro (se o ajuste valer): {c['unidade_do_quadro']}"] + why
            if why:
                L.append(f"- **{k}** ({c['grau']}): " + " | ".join(why))
        L.append("")
    L += ["## Limites", "",
          "- Ajuste por escala/endian tem risco de coincidência com poucas amostras: por isso o grau `confirmado` exige valores distintos e hipótese única.",
          "- `confirmado` aqui vale para o par (quadro, painel) desta captura; promover o sinal no perfil segue o `RAISE_CAPTURE_ANALYSIS.md`.",
          "- Relógio da central sem rede pode divergir do relógio do anotador: use `--offset`.", ""]
    return "\n".join(L)


def write_report(rep: dict, out_dir: str | Path, log_path: str | Path | None = None) -> dict:
    out = pathguard.check_output(out_dir, input_path=log_path)
    out.mkdir(parents=True, exist_ok=True)
    md, js = out / "raise_correlate.md", out / "raise_correlate.json"
    md.write_text(scrub_strict(to_markdown(rep)), encoding="utf-8")
    js.write_text(json.dumps(rep, indent=2, ensure_ascii=False, default=str), encoding="utf-8")
    return {"md": str(md), "json": str(js)}


def default_out(log_path: str | Path) -> Path:
    stem = re.sub(r"[^A-Za-z0-9_.-]+", "_", Path(log_path).stem)[:60] or "log"
    return ROOT / "diagnostics" / "raise_correlate" / stem
