"""Contratos de segurança do fonte Android V6, verificáveis sem SDK."""

import re
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
IDENT = r"[A-Za-z_$][\w$]*"
LITERALS = re.compile(
    r'//[^\n]*|/\*[\s\S]*?\*/|"""[\s\S]*?"""|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\''
)
VARIABLES = re.compile(
    rf"\b(?:final\s+(?:int|String)\s+({IDENT})|(?:const\s+)?val\s+({IDENT})"
    r"(?:\s*:\s*(?:Int|String))?)\s*=\s*([^;\n]+)"
)


def blank(match):
    return re.sub(r"[^\n]", " ", match[0])


def compact(text):
    return re.sub(r"\s+", "", text)


def end_of_block(code, start):
    depth = 0
    for token in re.finditer(r"[(){}\[\]]", code[start:]):
        depth += 1 if token[0] in "({[" else -1
        if depth == 0:
            return start + token.start()
    raise AssertionError("Delimitador sem fechamento no fonte Android")


class Fonte:
    def __init__(self, path):
        self.path = path
        raw = path.read_text(encoding="utf-8-sig")
        self.text = LITERALS.sub(lambda m: blank(m) if m[0].startswith("/") else m[0], raw)
        self.code = LITERALS.sub(blank, self.text)
        self.constants = {
            java or kotlin: value.strip()
            for java, kotlin, value in VARIABLES.findall(self.text)
        }
        package = re.search(r"\bpackage\s+([\w.]+)", self.code)
        self.owner = f"{package[1]}.{path.stem}" if package else path.stem
        self.imports = {}
        for name, alias in re.findall(r"\bimport\s+(?:static\s+)?([\w.]+)(?:[^\S\n]+as\s+(\w+))?", self.code):
            self.imports[alias or name.rsplit(".", 1)[-1]] = name

    def location(self, offset):
        return f"{self.path.relative_to(ROOT).as_posix()}:{self.text.count(chr(10), 0, offset) + 1}"

    def calls(self, pattern):
        for call in re.finditer(rf"(?:{pattern})\s*\(", self.code):
            start = call.end() - 1
            end = end_of_block(self.code, start)
            args = []
            arg_start = start + 1
            depth = 0
            for token in re.finditer(r"[(),{}\[\]]", self.code[arg_start:end]):
                if token[0] == "," and depth == 0:
                    comma = start + 1 + token.start()
                    args.append(self.text[arg_start:comma].strip())
                    arg_start = comma + 1
                elif token[0] != ",":
                    depth += 1 if token[0] in "({[" else -1
            last = self.text[arg_start:end].strip()
            if args or last:
                args.append(last)
            yield call, args

    def body(self, declaration):
        match = re.search(declaration + r"\s*\{", self.code)
        if not match:
            raise AssertionError(f"{self.path.name}: declaração esperada ausente: {declaration}")
        start = match.end() - 1
        end = end_of_block(self.code, start)
        return start, end


class V6StaticSecurityTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.sources = [
            Fonte(path)
            for main in sorted((ROOT / "android").glob("*/src/main"))
            for path in sorted(main.rglob("*"))
            if path.is_file() and path.suffix in {".java", ".kt"}
        ]
        cls.owners = {source.owner: source for source in cls.sources}

    def source(self, name):
        matches = [source for source in self.sources if source.path.name == name]
        self.assertEqual(len(matches), 1, f"Esperava um único fonte de produção {name}")
        return matches[0]

    def value(self, source, expression, trail=()):
        expression = expression.strip()
        if expression.startswith("(") and end_of_block(expression, 0) == len(expression) - 1:
            return self.value(source, expression[1:-1], trail)
        if re.fullmatch(r'"[^"\\]*"', expression):
            return expression[1:-1]
        token = compact(expression)
        if re.fullmatch(r"[+-]?(?:0[xX][0-9a-fA-F_]+|0[bB][01_]+|[0-9][0-9_]*)", token):
            digits = token.lstrip("+-").replace("_", "")
            if source.path.suffix == ".java" and re.fullmatch(r"0[0-7]+", digits):
                return (-1 if token.startswith("-") else 1) * int(digits, 8)
            return int(token.replace("_", ""), 0 if digits.lower().startswith(("0x", "0b")) else 10)
        if re.fullmatch(rf"{IDENT}(?:\.{IDENT})*", token):
            first, dot, rest = token.partition(".")
            target = source
            name = token
            if dot or token not in source.constants:
                qualified = source.imports.get(first, first) + (dot + rest)
                if qualified in {"IBinder.FIRST_CALL_TRANSACTION", "android.os.IBinder.FIRST_CALL_TRANSACTION"}:
                    return 1
                owner, _, name = qualified.rpartition(".")
                package = source.owner.rpartition(".")[0]
                target = self.owners.get(owner) or self.owners.get(f"{package}.{owner}")
            if target and name in target.constants and (target.path, name) not in trail:
                return self.value(target, target.constants[name], (*trail, (target.path, name)))
        arithmetic = re.fullmatch(r"([\w.]+)\s*([+-])\s*(\d+)", expression)
        if arithmetic:
            left = self.value(source, arithmetic[1], trail)
            if isinstance(left, int):
                return left + int(arithmetic[3]) * (1 if arithmetic[2] == "+" else -1)
        return None

    def test_allowlist_nwd_somente_leitura(self):
        guard = self.source("NwdTxGuard.java")
        start, end = guard.body(r"\bint\s*\[\s*\]\s+ALLOWED\s*=")
        allowed = {self.value(guard, item) for item in guard.text[start + 1:end].split(",") if item.strip()}
        self.assertNotIn(5, allowed, "NwdTxGuard permite a transação CAN 5")
        self.assertEqual(allowed, {11, 12, 17, 18, 27, 28}, "Allowlist efetiva de NwdTxGuard mudou ou contém código não resolvido")
        start, end = guard.body(r"\bboolean\s+isAllowed\s*\(int\s+(\w+)\s*\)")
        self.assertRegex(
            compact(guard.code[start + 1:end]),
            r"^for\(int(\w+):ALLOWED\)\{?if\(\1==\w+\)\{?returntrue;\}?\}?returnfalse;$",
            "NwdTxGuard.isAllowed deve aceitar apenas membros de ALLOWED e recusar por padrão",
        )

    def _consulta_raise(self, source):
        """Única exceção (emenda ADR-018 de 2026-12-10): o transporte da consulta TripInfo, que passa pela NwdQueryGuard antes do transact."""
        return str(source.location(0)).replace("\\", "/").split(":")[0].endswith("vehicle/command/NwdTripQueryTransport.java") \
            and "NwdQueryGuard.check(" in source.code

    def test_transact_sem_codigo_5(self):
        guard = self.source("NwdTxGuard.java")
        violations = [
            source.location(call.start())
            for source in self.sources if source is not guard and not self._consulta_raise(source)
            for call, args in source.calls(r"\btransact")
            if args and self.value(source, args[0]) == 5
        ]
        self.assertFalse(violations, f"Transação Binder 5 em produção: {violations}")
        # V6F-05: código não resolvido estaticamente não pode passar em silêncio; o arquivo precisa passar pela guarda.
        unguarded = [
            source.location(call.start())
            for source in self.sources if source is not guard
            for call, args in source.calls(r"\btransact")
            if args and not isinstance(self.value(source, args[0]), int) and not ("NwdTxGuard" in source.code or "NwdMediaGuard" in source.code
                                                                                 or self._consulta_raise(source))
        ]
        self.assertFalse(unguarded, f"transact() com código não literal sem NwdTxGuard/NwdMediaGuard no arquivo: {unguarded}")

    def test_sem_uart_debug_ou_escrita_da_chave_can(self):
        violations = []
        for source in self.sources:
            for literal in LITERALS.finditer(source.text):
                if literal[0].startswith('"') and re.search(r"/dev/ttyS4(?!\w)|\bACTION_DEBUG_CMD\b", literal[0]):
                    violations.append(source.location(literal.start()))
            for call, args in source.calls(r"(?:\bSettings\s*\.\s*\w+\s*\.\s*)?\bput(?:String|Int)"):
                key = 1 if call[0].startswith("Settings") else 0
                if len(args) > key and self.value(source, args[key]) == "can_carversion_key":
                    violations.append(source.location(call.start()))
        self.assertFalse(violations, f"UART /dev/ttyS4, ACTION_DEBUG_CMD ou escrita de can_carversion_key em produção: {violations}")

    def test_mapa_do_volante_desativado_na_producao(self):
        receiver = self.source("KeyEventReceiver.java")
        starters = [src.path.name for src in self.sources if re.search(r"\bKeyEventReceiver\s*\.\s*start\s*\(", src.code)]
        self.assertTrue(starters, "Nenhuma fonte de produção liga o KeyEventReceiver (esperado em MediaHub)")
        calls = [(source, call, args) for source in self.sources for call, args in source.calls(r"\bnew\s+KeyEventAdapter|(?<!new )\bKeyEventAdapter(?=\s*\()")
                 if source.path.name != "KeyEventAdapter.java"]
        self.assertTrue(any(source is receiver for source, _, _ in calls), "KeyEventReceiver deixou de fornecer o mapa ao adaptador")
        # vc49 (bd4c88e): produção usa SteeringKeyMap.production(), só com os três pares vistos em campo
        # (docs/research/NWD_AUDIO_KEYS_CONTRACT.md, seção 4). Qualquer outro mapa no adaptador continua proibido.
        for source, call, args in calls:
            self.assertTrue(len(args) >= 2 and compact(args[1]) in ("SteeringKeyMap.disabled()", "SteeringKeyMap.production()"),
                            f"{source.location(call.start())}: o adaptador do volante deve receber SteeringKeyMap.production() ou disabled()")
        key_map = self.source("SteeringKeyMap.java")
        start, end = key_map.body(r"\bSteeringKeyMap\s+disabled\s*\(\s*\)")
        self.assertEqual(compact(key_map.code[start + 1:end]), "returnnewSteeringKeyMap();", "SteeringKeyMap.disabled() deve construir o mapa vazio")
        start, end = key_map.body(r"\bSteeringKeyMap\s+production\s*\(\s*\)")
        self.assertEqual(compact(key_map.code[start + 1:end]), compact('''
            return new SteeringKeyMap()
                .validated(5, TYPE_STEERING, MediaCommand.Action.NEXT, null, true)
                .validated(6, TYPE_STEERING, MediaCommand.Action.PREVIOUS, null, true)
                .validated(7, TYPE_STEERING, MediaCommand.Action.PLAY_PAUSE, null, true);'''),
            "SteeringKeyMap.production() só pode ter os pares de campo 5/6/7 tipo 2 (volume e mudo ficam nativos)")
        self.assertRegex(compact(key_map.code), r"TYPE_STEERING=2;", "TYPE_STEERING deve continuar 2 (KEYTYPE_STEERING da NWD)")

    def test_obd_sem_clear_dtc_nem_protocolo_fixo_por_padrao(self):
        guard = self.source("ObdGuard.java")
        for name in ("INIT_SEQUENCE", "EXTENDED_LIST", "FIXED_PROTO_LIST"):
            start, end = guard.body(rf"\bString\s*\[\s*\]\s+{name}\s*=")
            commands = [self.value(guard, item) for item in guard.text[start + 1:end].split(",") if item.strip()]
            self.assertNotIn(None, commands, f"ObdGuard.{name} contém comando não resolvido")
            self.assertFalse(any(re.match(r"04(?:$|[0-9A-F])", compact(c).upper()) for c in commands),
                             f"ObdGuard.{name} aceita modo 04 (limpeza de DTC)")
            if name != "FIXED_PROTO_LIST":
                self.assertFalse(any(compact(c).upper().startswith("ATSP") and compact(c).upper() != "ATSP0" for c in commands),
                                 f"ObdGuard.{name} admite ATSP fixo sem a chave experimental")

        start, end = guard.body(r"\bSet<String>\s+allowed\s*\(\s*\)")
        self.assertEqual(compact(guard.text[start + 1:end]), compact('''
            Set<String> s = new HashSet<>();
            Collections.addAll(s, INIT_SEQUENCE);
            for (int p : POLL_PIDS) s.add(cmdFor(p));
            for (int p : Obd2Decoder.SUPPORT_PIDS) s.add(cmdFor(p));
            s.add(READ_DTC);
            s.add("ATDPN");
            return Collections.unmodifiableSet(s);
        '''), "ObdGuard.allowed mudou: verifique admissão de modo 04 ou ATSP fixo")
        self.assertEqual(self.value(guard, "READ_DTC"), "03", "Modo DTC permitido deve ser leitura (03)")
        self.assertRegex(guard.text, r'\bString\s+cmdFor\(int\s+pid\)\s*\{\s*return\s+String\.format\(Locale\.ROOT,\s*"01%02X",\s*pid\);',
                         "Comandos gerados para PID devem ser do modo 01")
        for name, initializer in {
            "ALLOWED": "allowed()",
            "EXTENDED": "Collections.unmodifiableSet(new HashSet<>(java.util.Arrays.asList(EXTENDED_LIST)))",
            "FIXED_PROTO": "Collections.unmodifiableSet(new HashSet<>(java.util.Arrays.asList(FIXED_PROTO_LIST)))",
        }.items():
            assignment = re.search(rf"\b{name}\s*=\s*([^;]+);", guard.code)
            self.assertTrue(assignment and compact(assignment[1]) == compact(initializer), f"ObdGuard.{name} deve derivar da lista verificada")
        checks = [compact(guard.code[start + 1:end]) for declaration in (
            r"\bString\s+check\(String\s+cmd\)",
            r"\bString\s+check\(String\s+cmd,\s*boolean\s+extended\)",
        ) for start, end in [guard.body(declaration)]]
        self.assertEqual(checks, ["returncheck(cmd,false);", "returncheck(cmd,extended,false);"],
                         "Overloads padrão de ObdGuard.check devem manter ATSP fixo desligado")
        # R3 (receita CAN/OBD2 2026-12-10): a sobrecarga de 3 argumentos delega com timingTrial=false; a única aceitação extra
        # é ATAT1 (configuração do adaptador), atrás da flag obd_adaptive_timing_trial, DESLIGADA por padrão.
        start, end = guard.body(r"\bString\s+check\(String\s+cmd,\s*boolean\s+extended,\s*boolean\s+fixedProto\)")
        self.assertEqual(compact(guard.code[start + 1:end]), "returncheck(cmd,extended,fixedProto,false);",
                         "Overload de 3 argumentos deve manter o teste de tempo adaptativo desligado")
        self.assertEqual(self.value(guard, "ADAPTIVE_TIMING_TRIAL_CMD"), "ATAT1", "Única aceitação experimental deve ser ATAT1")
        start, end = guard.body(r"\bString\s+check\(String\s+cmd,\s*boolean\s+extended,\s*boolean\s+fixedProto,\s*boolean\s+timingTrial\)")
        self.assertEqual(re.findall(r"\breturn\s+([^;]+);", guard.code[start + 1:end]), ["norm"],
                         "ObdGuard.check contém um caminho de aceitação alternativo")
        self.assertIn('booleanallowed=ALLOWED.contains(norm)||(extended&&EXTENDED.contains(norm))||(fixedProto&&FIXED_PROTO.contains(norm))'
                      '||(timingTrial&&ADAPTIVE_TIMING_TRIAL_CMD.equals(norm));if(!allowed)thrownewObdException.Blocked(',
                      compact(guard.code[start + 1:end]), "Protocolo fixo e ATAT1 só podem passar com a chave e pela lista fechada")

    def test_quick_settings_escreve_somente_em_system_port(self):
        panel = self.source("QuickSettingsPanel.java")
        start, end = panel.body(r"\bclass\s+SystemPort\b[^{}]*")
        adapters = re.findall(rf"\bBluetoothAdapter\s+({IDENT})\b", panel.code)
        bt_receiver = "|".join([*map(re.escape, adapters), r"BluetoothAdapter\s*\.\s*getDefaultAdapter\s*\(\s*\)"])
        pattern = rf"\b(?:setWifiEnabled|setStreamVolume|Settings\s*\.\s*System\s*\.\s*put\w*|(?:{bt_receiver})\s*\.\s*(?:enable|disable))\s*\("
        violations = [panel.location(call.start()) for call in re.finditer(pattern, panel.code) if not start < call.start() < end]
        self.assertFalse(violations, f"QuickSettingsPanel altera configuração global fora de SystemPort: {violations}")

    def test_audio_engine_passa_sessao_do_equalizer_por_audio_policy(self):
        engine = self.source("AudioEngine.java")
        start, end = engine.body(r"\bboolean\s+open\s*\(\s*\)")
        for call, args in engine.calls(r"\bnew\s+(?:android\.media\.audiofx\.)?Equalizer"):
            location = engine.location(call.start())
            self.assertEqual(len(args), 2, f"{location}: assinatura de Equalizer inesperada")
            session = self.value(engine, args[1])
            if isinstance(session, int) and session != 0:
                continue
            prefix = engine.code[start + 1:call.start()]
            policy_session = re.search(rf"\b(?:final\s+)?int\s+({IDENT})\s*=\s*AudioPolicy\s*\.\s*targetSession\(\s*({IDENT})\s*,\s*ownSessionId\(\)\s*\)\s*;", prefix)
            self.assertTrue(start < call.start() < end and policy_session and args[1] == policy_session[1],
                            f"{location}: Equalizer pode usar sessão 0 sem a seleção de AudioPolicy")
            name, mode = policy_session.groups()
            self.assertNotRegex(prefix[policy_session.end():], rf"\b{re.escape(name)}\s*=(?!=)",
                                f"{location}: a sessão retornada por AudioPolicy foi sobrescrita")
            self.assertIn(f"if(!AudioPolicy.eqAvailable({mode}))", compact(prefix[:policy_session.start()]),
                          f"{location}: falta o gate de disponibilidade de AudioPolicy antes de abrir Equalizer")
