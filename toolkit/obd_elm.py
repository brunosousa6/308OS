"""Provider OBD-II real (ELM327) — somente leitura, modo 01. Stdlib apenas (pyserial opcional).

Estado de verificação (CLAUDE.md, regra 3):
  - confirmado : fórmulas SAE J1979 (iguais ao Obd2Decoder.java); sequência de init ELM327 padrão; guarda; replay.
  - NÃO VERIFICADO: qualquer comportamento em hardware (TCP 192.168.0.10:35000, serial, adaptadores clone).
    Nenhuma conexão real foi feita nesta fase; os testes usam ReplayTransport e um servidor falso em loopback.

Segurança (ADR-004): `check_obd_command` é a ÚNICA porta para o fio. Permite apenas
  - AT de inicialização: ATZ ATE0 ATL0 ATS0 ATH0 ATSP0
  - modo 01 com PIDs que o decodificador conhece (Obd2Provider.PIDS).
Todo o resto (04 apagar DTC, 08, 2F, 3B, 22, 10, qualquer escrita) é recusado antes de qualquer E/S.
Nenhum PID proprietário PSA é usado.

Nenhuma conexão é aberta na construção; só `open()` / primeiro `snapshot()` conectam.
"""
from __future__ import annotations

import re
import socket
import time
from pathlib import Path

from .vehicle import SIGNAL_IDS, Obd2Provider, alerts

DEFAULT_HOST = "192.168.0.10"   # padrão típico de adaptadores ELM327 Wi-Fi — não verificado
DEFAULT_PORT = 35000
INIT_SEQUENCE = ("ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATAT0", "ATST7D", "ATSP0")
ALLOWED_AT = frozenset(INIT_SEQUENCE) | {"ATDPN"}  # ATDPN: só lê o protocolo do adaptador (reinit), espelho do ObdGuard.java
# PIDs consultados pelo toolkit (transcritos de simulação gravados com este conjunto). O decodificador conhece
# mais PIDs (paridade de fórmulas com o Obd2Decoder Java, 2026-12-01); a descoberta 0100/0120/0140, a rotação
# rápida/lenta e o modo 03 existem só no app (ObdGuard/Obd2VehicleProvider Java).
POLL_PIDS = (0x04, 0x05, 0x0C, 0x0D, 0x0F, 0x10, 0x11, 0x2F, 0x42, 0x46)
ALLOWED_COMMANDS = frozenset(ALLOWED_AT | {f"01{p:02X}" for p in POLL_PIDS})
PID_LEN = dict(Obd2Provider.PID_LEN)   # bytes de dados por PID (mesmo mapa do Obd2Decoder Java)
SIMULATION_DIR = Path(__file__).resolve().parent.parent / "simulation" / "obd"


class ObdError(Exception):
    pass


class BlockedObdCommand(ObdError):
    pass


class ObdTransportError(ObdError):
    pass


class ObdTimeout(ObdError):
    pass


class ReplayError(ObdError):
    pass


def check_obd_command(cmd: str) -> str:
    """Valida e normaliza (maiúsculas, sem espaços). Levanta BlockedObdCommand se não estiver na lista permitida."""
    if not isinstance(cmd, str) or not cmd.strip():
        raise BlockedObdCommand(f"comando vazio/inválido: {cmd!r}")
    if any(ord(c) < 32 or ord(c) > 126 for c in cmd):   # barra \r, \n e comandos encadeados
        raise BlockedObdCommand(f"caracteres de controle no comando: {cmd!r}")
    norm = cmd.replace(" ", "").upper()
    if norm not in ALLOWED_COMMANDS:
        raise BlockedObdCommand(f"comando OBD não permitido (somente leitura, modo 01): {cmd!r}")
    return norm


# --------------------------------------------------------------------------- transportes
class ElmTransport:
    """Transporte abstrato. `send_line` passa SEMPRE pela guarda; subclasses só implementam E/S crua."""
    simulated = False   # True apenas em transportes que não tocam hardware (replay)
    kind = "abstract"

    def open(self) -> None:
        raise NotImplementedError

    def close(self) -> None:
        raise NotImplementedError

    def _write(self, data: bytes) -> None:
        raise NotImplementedError

    def _read(self, timeout: float) -> bytes:
        """Bloqueia até `timeout` s; devolve b'' se nada chegou (timeout)."""
        raise NotImplementedError

    def _drain(self) -> None:
        pass

    def describe(self) -> str:
        return self.kind

    def send_line(self, cmd: str) -> str:
        norm = check_obd_command(cmd)
        self._drain()
        self._write(norm.encode("ascii") + b"\r")
        return norm

    def read(self, timeout: float) -> bytes:
        return self._read(max(0.0, timeout))

    def __enter__(self):
        self.open()
        return self

    def __exit__(self, *exc):
        self.close()


class TcpTransport(ElmTransport):
    kind = "tcp"

    def __init__(self, host: str = DEFAULT_HOST, port: int = DEFAULT_PORT, connect_timeout: float = 5.0) -> None:
        self.host, self.port, self.connect_timeout = host, port, connect_timeout
        self._sock: socket.socket | None = None

    def describe(self) -> str:
        return f"tcp:{self.host}:{self.port}"

    def open(self) -> None:
        if self._sock:
            return
        try:
            self._sock = socket.create_connection((self.host, self.port), timeout=self.connect_timeout)
        except OSError as ex:
            raise ObdTransportError(f"não foi possível conectar a {self.host}:{self.port}: {ex}") from ex

    def close(self) -> None:
        if self._sock:
            try:
                self._sock.close()
            finally:
                self._sock = None

    def _need(self) -> socket.socket:
        if not self._sock:
            raise ObdTransportError("transporte TCP fechado")
        return self._sock

    def _write(self, data: bytes) -> None:
        try:
            self._need().sendall(data)
        except OSError as ex:
            raise ObdTransportError(f"falha de escrita: {ex}") from ex

    def _read(self, timeout: float) -> bytes:
        s = self._need()
        try:
            s.settimeout(max(timeout, 0.001))
            data = s.recv(512)
        except socket.timeout:
            return b""
        except OSError as ex:
            raise ObdTransportError(f"falha de leitura: {ex}") from ex
        if not data:
            raise ObdTransportError("conexão encerrada pelo adaptador")
        return data

    def _drain(self) -> None:
        s = self._sock
        if not s:
            return
        try:
            s.settimeout(0.01)
            while s.recv(512):
                pass
        except (socket.timeout, OSError):
            pass


class SerialTransport(ElmTransport):
    """Serial/Bluetooth-SPP via pyserial — dependência OPCIONAL, importada só em open()."""
    kind = "serial"

    def __init__(self, port: str, baud: int = 38400) -> None:
        self.port, self.baud = port, baud
        self._ser = None

    def describe(self) -> str:
        return f"serial:{self.port}@{self.baud}"

    @staticmethod
    def available() -> bool:
        try:
            import serial  # noqa: F401
            return True
        except ImportError:
            return False

    def open(self) -> None:
        if self._ser:
            return
        try:
            import serial
        except ImportError as ex:
            raise ObdTransportError("pyserial não instalado — transporte serial indisponível") from ex
        try:
            self._ser = serial.Serial(self.port, self.baud, timeout=0)
        except Exception as ex:  # noqa: BLE001
            raise ObdTransportError(f"não foi possível abrir {self.port}: {ex}") from ex

    def close(self) -> None:
        if self._ser:
            try:
                self._ser.close()
            finally:
                self._ser = None

    def _need(self):
        if not self._ser:
            raise ObdTransportError("transporte serial fechado")
        return self._ser

    def _write(self, data: bytes) -> None:
        try:
            self._need().write(data)
        except Exception as ex:  # noqa: BLE001
            raise ObdTransportError(f"falha de escrita: {ex}") from ex

    def _read(self, timeout: float) -> bytes:
        ser = self._need()
        try:
            ser.timeout = max(timeout, 0.001)
            b = ser.read(1)
            if b:
                b += ser.read(ser.in_waiting)
            return b
        except Exception as ex:  # noqa: BLE001
            raise ObdTransportError(f"falha de leitura: {ex}") from ex

    def _drain(self) -> None:
        if self._ser:
            try:
                self._ser.reset_input_buffer()
            except Exception:  # noqa: BLE001
                pass


class ReplayTransport(ElmTransport):
    """Reproduz transcrições simuladas (simulation/obd/*.txt). Nunca toca hardware (simulated=True).

    Formato (texto):
      # SIMULADO ...           <- 1ª linha não vazia DEVE começar com '# SIMULADO' (senão ReplayError)
      @ <comando>              <- inicia um bloco de resposta ao comando (guarda aplicada ao carregar)
      <linhas>                 <- corpo; linhas unidas por \\r; '\\r\\r>' é acrescentado ao fim
      --                       <- limite de fragmento: o corpo chega em várias leituras, sem quebra de linha
      [NORESPONSE]             <- (sozinho no corpo) adaptador não responde: leitura expira
      [NOPROMPT]               <- (linha do corpo) não acrescenta o prompt '>' ao fim
    Blocos repetidos do mesmo comando são consumidos em ordem; o último se repete. Comando sem bloco: 'NO DATA'
    (modo 01) ou '?' (demais), registrado em `unmatched`.
    """
    kind = "replay"
    simulated = True

    def __init__(self, text: str, name: str = "replay") -> None:
        self.name = name
        self.blocks: dict[str, list[list[str] | None]] = {}
        self.unmatched: list[str] = []
        self.sent: list[str] = []
        self._pending: list[bytes] = []
        self._used: dict[str, int] = {}
        self._parse(text)

    @classmethod
    def from_file(cls, path) -> "ReplayTransport":
        p = Path(path)
        try:
            text = p.read_text(encoding="utf-8")
        except OSError as ex:
            raise ReplayError(f"transcrição ilegível: {p}: {ex}") from ex
        return cls(text, name=p.name)

    def describe(self) -> str:
        return f"replay:{self.name}"

    def _parse(self, text: str) -> None:
        first = next((ln.strip() for ln in text.splitlines() if ln.strip()), "")
        if not first.upper().startswith("# SIMULADO"):
            raise ReplayError("transcrição sem cabeçalho '# SIMULADO' na primeira linha")
        cur: str | None = None
        body: list[str] = []

        def flush() -> None:
            if cur is None:
                return
            lines = [b for b in body]
            if lines == ["[NORESPONSE]"]:
                self.blocks.setdefault(cur, []).append(None)
                return
            prompt = True
            if "[NOPROMPT]" in lines:
                prompt = False
                lines = [b for b in lines if b != "[NOPROMPT]"]
            chunks: list[list[str]] = [[]]
            for ln in lines:
                if ln == "--":
                    chunks.append([])
                else:
                    chunks[-1].append(ln)
            frags = ["\r".join(c) for c in chunks]
            if prompt:
                frags[-1] += "\r\r>"
            self.blocks.setdefault(cur, []).append(frags)  # type: ignore[arg-type]

        for raw in text.splitlines():
            ln = raw.rstrip("\r\n")
            if ln.lstrip().startswith("#"):
                continue
            if ln.startswith("@"):
                flush()
                cmd = ln[1:].strip()
                try:
                    cur = check_obd_command(cmd)
                except BlockedObdCommand as ex:
                    raise ReplayError(f"transcrição contém comando proibido: {ex}") from ex
                body = []
            elif cur is not None and ln.strip():
                body.append(ln.strip())
            elif ln.strip():
                raise ReplayError(f"linha fora de bloco: {ln!r}")
        flush()

    def open(self) -> None:
        pass

    def close(self) -> None:
        self._pending = []

    def _write(self, data: bytes) -> None:
        cmd = data.decode("ascii").strip()
        self.sent.append(cmd)
        self._pending = []
        seq = self.blocks.get(cmd)
        if not seq:
            self.unmatched.append(cmd)
            self._pending = [("NO DATA" if cmd.startswith("01") else "?").encode() + b"\r\r>"]
            return
        i = self._used.get(cmd, 0)
        self._used[cmd] = i + 1
        blk = seq[min(i, len(seq) - 1)]
        if blk is not None:
            self._pending = [f.encode("ascii", "replace") for f in blk]

    def _read(self, timeout: float) -> bytes:
        return self._pending.pop(0) if self._pending else b""


# --------------------------------------------------------------------------- parsing
_HEX = re.compile(r"^[0-9A-F]+$")
_STATUS_ORDER = (
    ("UNABLE TO CONNECT", "UNABLE TO CONNECT"), ("NO DATA", "NO DATA"), ("STOPPED", "STOPPED"),
    ("BUFFER FULL", "BUFFER FULL"), ("CAN ERROR", "ERROR"), ("BUS ERROR", "ERROR"), ("DATA ERROR", "ERROR"),
    ("ERROR", "ERROR"),
)


class Reply:
    """Resposta limpa: `lines` sem eco/prompt/SEARCHING; `status` = 'DATA' | 'OK' | erro classificado | 'EMPTY'."""

    def __init__(self, cmd: str, lines: list[str], status: str) -> None:
        self.cmd, self.lines, self.status = cmd, lines, status

    def __repr__(self) -> str:
        return f"Reply({self.cmd!r}, {self.lines!r}, {self.status!r})"


def parse_reply(raw: str, cmd: str) -> Reply:
    raw = raw.replace("\x00", "")
    lines = []
    for ln in re.split(r"[\r\n]+", raw.replace(">", "\r")):
        ln = ln.strip()
        if not ln or ln.upper().replace(" ", "") == cmd or ln.upper().startswith("SEARCHING"):
            continue
        lines.append(ln)
    if not lines:
        return Reply(cmd, lines, "EMPTY")
    if cmd.startswith("01"):
        pid = int(cmd[2:], 16)
        pref = f"41{pid:02X}"
        for ln in lines:
            h = re.sub(r"\s+", "", ln).upper()   # tolera ATS0 (sem espaços) e com espaços
            if _HEX.match(h) and len(h) % 2 == 0 and h.startswith(pref):
                if len(h) // 2 - 2 >= PID_LEN.get(pid, 1):
                    return Reply(cmd, lines, "DATA")
                return Reply(cmd, lines, "ERROR")   # curta demais
    up = " | ".join(lines).upper()
    for key, status in _STATUS_ORDER:
        if key in up:
            return Reply(cmd, lines, status)
    if any(ln == "?" for ln in lines):
        return Reply(cmd, lines, "?")
    if any(ln.upper() == "OK" for ln in lines):
        return Reply(cmd, lines, "OK")
    return Reply(cmd, lines, "OTHER")


def decode_pid_reply(reply: Reply) -> tuple[str, float] | None:
    """Reply(status=='DATA') -> (sinal, valor) usando as fórmulas de Obd2Provider.PIDS (iguais ao Java)."""
    if reply.status != "DATA":
        return None
    pid = int(reply.cmd[2:], 16)
    pref = f"41{pid:02X}"
    for ln in reply.lines:
        h = re.sub(r"\s+", "", ln).upper()
        if _HEX.match(h) and len(h) % 2 == 0 and h.startswith(pref):
            data = bytes.fromhex(h[4:])
            if len(data) >= PID_LEN.get(pid, 1):
                name, f = Obd2Provider.PIDS[pid]
                return name, round(f(data), 2)
    return None


# --------------------------------------------------------------------------- sessão
class ElmSession:
    def __init__(self, transport: ElmTransport, timeout: float = 2.0, retries: int = 2, init_timeout: float = 5.0) -> None:
        self.transport, self.timeout, self.retries, self.init_timeout = transport, timeout, retries, init_timeout
        self.adapter_id: str | None = None
        self.init_warnings: list[str] = []

    def send(self, cmd: str, timeout: float | None = None, retries: int | None = None) -> Reply:
        norm = check_obd_command(cmd)          # guarda antes de qualquer E/S
        tmo = self.timeout if timeout is None else timeout
        attempts = 1 + (self.retries if retries is None else retries)
        last = "sem resposta"
        for n in range(attempts):
            self.transport.send_line(norm)
            buf = b""
            deadline = time.monotonic() + tmo
            complete = False
            while True:
                rem = deadline - time.monotonic()
                if rem <= 0:
                    break
                chunk = self.transport.read(rem)
                if not chunk:
                    break                      # leitura expirou
                buf += chunk
                if buf.rstrip(b"\x00 \r\n\t").endswith(b">"):
                    complete = True
                    break
            if not complete:
                last = "prompt '>' não recebido" if buf else "sem resposta"
                continue
            reply = parse_reply(buf.decode("ascii", "replace"), norm)
            if reply.status == "STOPPED" and n < attempts - 1:
                continue
            return reply
        raise ObdTimeout(f"{norm}: {last} após {attempts} tentativa(s)")

    def init(self) -> None:
        self.init_warnings = []
        for cmd in INIT_SEQUENCE:
            r = self.send(cmd, timeout=self.init_timeout)
            if cmd == "ATZ":
                ident = next((ln for ln in r.lines if "ELM" in ln.upper()), None)
                if ident:
                    self.adapter_id = ident
                elif r.status in ("?", "ERROR"):
                    self.init_warnings.append(f"ATZ: {r.status}")
            elif r.status != "OK":
                self.init_warnings.append(f"{cmd}: {r.status} {r.lines}")


# --------------------------------------------------------------------------- provider
class ElmObdProvider(Obd2Provider):
    """Provider OBD-II sobre ElmTransport. `simulated` = transport.simulated (False só em transporte real)."""

    def __init__(self, transport: ElmTransport, timeout: float = 2.0, retries: int = 2) -> None:
        self.transport = transport
        self.session = ElmSession(transport, timeout=timeout, retries=retries)
        self._ready = False
        self.source = "obd2_elm327_replay" if transport.simulated else "obd2_elm327"

    @property
    def simulated(self) -> bool:
        return bool(self.transport.simulated)

    def close(self) -> None:
        self._ready = False
        self.transport.close()

    def _ensure_ready(self) -> None:
        if self._ready:
            return
        self.transport.open()
        self.session.init()
        self._ready = True

    def snapshot(self, now: float | None = None) -> dict:
        values: dict[str, float] = {}
        failed: dict[str, str] = {}
        status, detail = "ok", None
        try:
            self._ensure_ready()
            for pid in POLL_PIDS:
                key = f"01{pid:02X}"
                try:
                    reply = self.session.send(key)
                except ObdTimeout as ex:
                    failed[key], status, detail = "TIMEOUT", "no_response", str(ex)
                    self._ready = False        # reinicializa no próximo ciclo
                    break
                dec = decode_pid_reply(reply)
                if dec:
                    values[dec[0]] = dec[1]
                    continue
                failed[key] = reply.status
                if reply.status == "UNABLE TO CONNECT":
                    status = "no_ecu"
                    break                      # barramento sem ECU: não insistir nos demais PIDs
        except ObdTimeout as ex:               # init sem resposta
            status, detail, self._ready = "no_response", str(ex), False
        except ObdTransportError as ex:
            status, detail = "transport_error", str(ex)
            self.close()
        if status == "ok" and failed:
            status = "partial" if values else "no_data"
        elif status in ("no_response", "no_ecu") and values:
            pass                               # mantém o motivo; valores parciais ficam
        t = time.time() if now is None else now
        snap: dict = {k: None for k in SIGNAL_IDS}
        snap.update({
            "timestamp_ms": int(t * 1000), "source": self.source, "simulated": self.simulated,
            "gear": "?", "doors": {k: None for k in ("front_left", "front_right", "rear_left", "rear_right", "trunk", "hood")},
            "lights": {"headlights": None, "illumination": None},
        })
        snap.update(values)
        snap["alerts"] = alerts(snap)
        snap["obd"] = {
            "transport": self.transport.describe(), "status": status, "detail": detail,
            "adapter": self.session.adapter_id, "pids_ok": sorted(values), "pids_failed": failed,
            "init_warnings": list(self.session.init_warnings),
        }
        return snap


def make_obd_provider(replay: str | None = None, host: str | None = None, port: int = DEFAULT_PORT,
                      serial_port: str | None = None) -> ElmObdProvider | None:
    """Fábrica para o CLI/servidor. Retorna None se nenhuma opção OBD foi pedida. Não conecta."""
    chosen = [x for x in (replay, host, serial_port) if x]
    if len(chosen) > 1:
        raise ObdError("use apenas uma fonte OBD (--obd-replay ou --obd-host; serial só pela API Python, sem flag no CLI)")
    if replay:
        return ElmObdProvider(ReplayTransport.from_file(replay))
    if host:
        return ElmObdProvider(TcpTransport(host, port))
    if serial_port:
        return ElmObdProvider(SerialTransport(serial_port))
    return None
