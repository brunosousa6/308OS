package br.os308.shell.vehicle.command;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Catálogo FECHADO e imutável de comandos. Conteúdo inicial: as 3 consultas Raise (bytes capturados do próprio carro: no máximo
 * SIMULATOR_VERIFIED aqui) e 3 ideias de conforto SEM payload (nenhum byte inventado). Não existe injetor, acelerador, freio,
 * direção, airbag, imobilizador nem partida remota, e não existe API para registrar comando em tempo de execução.
 */
public final class VehicleCommandCatalog {
    private static final String NWD_VERSION = "NWD com.nwd.can.setting CanAllInOne.apk sha256 351d63fcca19e0c51f08bb775d3c985c979d07de40f4cad7a183066bfc9bcfc3; "
            + "firmware K2001N_LTDZ_S212101.20230220.092923; Raise peugeot_3008 (FD)";
    private static final String NAO_VERIFICADO = "NÃO VERIFICADO";

    /**
     * Maturidade do trio no catálogo padrão: PARKED_PILOT_APPROVED por DECISÃO HUMANA D6 do Bruno (2026-12-19, "sim só para o provado em
     * campo"). Evidência de campo: TX do próprio carro {@code FD048F33C6 / FD048F34C7 / FD048F35C8} (3 quadros em <= 1 ms, tag
     * nwdapp_UartCommunication, 2026-12-06 10:33:32.960-.961) em {@code diagnostics/session_20261206_101445/raise_logcat.txt:16339-16341}
     * (arquivo de campo fora do Git), com as respostas FD 0E 33 / FD 09 34 / FD 09 35 (+16 ms); citado em
     * docs/decisions/ADR-018-consulta-ativa-tripinfo-proposta.md §2 e ADR-018-emenda-20261210.md. SÓ o trio sobe: as ideias e o
     * TRIP_A_RESET ficam em IDEA (sem payload, sem execução). Promover maturidade NÃO abre o modo real: isso exige {@link RealModeGate}.
     */
    private static final VehicleCommandCatalog DEFAULT = build(CommandMaturity.PARKED_PILOT_APPROVED);

    private final Map<CommandId, CommandCapability> caps;

    private VehicleCommandCatalog(Map<CommandId, CommandCapability> caps) { this.caps = Collections.unmodifiableMap(caps); }

    public static VehicleCommandCatalog standard() { return DEFAULT; }

    /** Só testes: mesmo catálogo com a maturidade das consultas Raise trocada (para exercitar o caminho real em fake). */
    static VehicleCommandCatalog forTestWithRaiseMaturity(CommandMaturity m) { return build(m); }

    private static Set<Precondition> raisePreconditions() { return EnumSet.allOf(Precondition.class); }

    private static CommandContract raise(CommandId id, RaiseTripQuery q, String nome, CommandMaturity m) {
        String payload = RaiseTripQueryFrames.binderHex(q), wire = RaiseTripQueryFrames.wireHex(q);
        return new CommandContract(id, "Consulta informativa " + nome + " à caixa Raise pelo serviço CAN da NWD (leitura de Info Car)",
                "CONSULTA_INFORMATIVA", CommandContract.Target.RAISE, NWD_VERSION,
                "ADR-018 §1.2/§1.5; captura de campo 2026-12-06 raise_logcat.txt:16339-16341 (TX do próprio carro); modelos/RAISE_ACTIVE_CONTRACT.json",
                "Binder tx 5 ICanRemote4OuterFeature (escrita com soma de verificação); NWD escreve na UART da Raise (FD); sem segunda UART",
                payload, "a NWD reescreve o último byte (soma dos bytes 1..len-2); quadro esperado na UART " + wire,
                raisePreconditions(), "SIMULADOR (padrão); REAL só com permissão local do botão D6 (chave de Ajustes + identidade do APK da NWD) ou ROM nativeexp, mais maturidade >= PARKED_PILOT_APPROVED",
                1000, "RX FD len " + String.format(java.util.Locale.ROOT, "%02X", q.type()) + " ... no log da NWD (canapp_debug=1), janela de 1 s, associação só temporal"
                + (q == RaiseTripQuery.TRIP_A ? "; 0x34 pode ser espontâneo (AMBIGUO)" : ""),
                "idempotente (leitura); orçamento global <=3 quadros por 10 s; somente como trio", -1,
                "CommandAudit: instante, id, hash sha256 do contrato, evento",
                "nenhum no carro; atualiza o computador de bordo exibido", "não aplicável (leitura); EmergencyStop interrompe novas TX",
                "quadro inesperado na caixa se o buffer divergir (mitigado por NwdQueryGuard); TX só é enfileirada pela NWD; Binder return não prova escrita; "
                        + "RX depende de canapp_debug/READ_LOGS", m);
    }

    private static CommandContract idea(CommandId id, String desc, String alvoTxt, CommandContract.Target alvo, String risco) {
        return new CommandContract(id, desc, "ESCRITA_CONFORTO (pesquisa)", alvo, NAO_VERIFICADO, "nenhuma (apenas intenção de pesquisa, spec 15)",
                NAO_VERIFICADO + " (" + alvoTxt + ")", null, NAO_VERIFICADO, raisePreconditions(), "NENHUM: sem payload, não executável",
                0, NAO_VERIFICADO, NAO_VERIFICADO, 0, "n/a", NAO_VERIFICADO, NAO_VERIFICADO, risco, CommandMaturity.IDEA);
    }

    private static VehicleCommandCatalog build(CommandMaturity raiseMaturity) {
        List<CommandContract> l = new ArrayList<>();
        l.add(raise(CommandId.RAISE_TRIP_INSTANT_QUERY, RaiseTripQuery.TRIP_INSTANT, "Trip instantâneo/autonomia (0x33)", raiseMaturity));
        l.add(raise(CommandId.RAISE_TRIP_A_QUERY, RaiseTripQuery.TRIP_A, "Trip A (0x34)", raiseMaturity));
        l.add(raise(CommandId.RAISE_TRIP_B_QUERY, RaiseTripQuery.TRIP_B, "Trip B (0x35)", raiseMaturity));
        l.add(idea(CommandId.BSI_DOOR_LOCK_IDEA, "Travamento/destravamento de portas", "BSI", CommandContract.Target.BSI,
                "usuário preso/sem chave; nunca automação remota desassistida; exige validar origem, estado da porta e reversão"));
        l.add(idea(CommandId.COURTESY_LIGHTING_IDEA, "Iluminação de cortesia", "BSI", CommandContract.Target.BSI,
                "módulo/endereço errado; piloto só estacionado, com retorno ao estado anterior e observador"));
        l.add(idea(CommandId.BSI_COMFORT_SETTINGS_IDEA, "Ajustes de conforto da BSI", "BSI", CommandContract.Target.BSI,
                "telecodificação/EEPROM fica fora do cockpit: exige projeto específico, backup e autorização separada"));
        Map<CommandId, CommandCapability> m = new EnumMap<>(CommandId.class);
        l.add(new CommandContract(CommandId.TRIP_A_RESET, "Reset da Trip A", "RESET_TRIP_A",
                CommandContract.Target.RAISE, NAO_VERIFICADO, NAO_VERIFICADO, NAO_VERIFICADO,
                null, NAO_VERIFICADO, raisePreconditions(), "RESET_CAN_PENDENTE",
                0, "Trip A <= 1 km e Trip B inalterada", "Uma tentativa por trip_id", 0,
                "Registro por trip_id", "Zerar Trip A", NAO_VERIFICADO,
                "Reset indevido da Trip B", CommandMaturity.IDEA));
        for (CommandContract c : l) m.put(c.id, new CommandCapability(c));
        return new VehicleCommandCatalog(m);
    }

    public CommandCapability capability(CommandId id) { return caps.get(id); }

    public List<CommandCapability> all() {
        List<CommandCapability> o = new ArrayList<>();
        for (CommandId id : CommandId.values()) o.add(caps.get(id));
        return Collections.unmodifiableList(o);
    }
}
