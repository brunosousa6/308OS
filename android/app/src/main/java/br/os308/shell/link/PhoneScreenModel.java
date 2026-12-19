package br.os308.shell.link;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import br.os308.shell.core.KeyValueStore;
import br.os308.shell.link.LinkController.State;

/**
 * Modelo puro da tela Celular (C13): textos de estado em português claro, regra de quando se pode parear, opções e guia curto.
 * Sem Android, para testar na JVM. Nenhum nome, número ou texto de mensagem passa por aqui; só o nome do aparelho do celular
 * (exibição na tela) e o código de pareamento.
 */
public final class PhoneScreenModel {
    private PhoneScreenModel() { }

    // ---- opções (todas dentro da chave geral "Celular (ponte)", que nasce desligada) ----
    public static final String KEY_TEXT_PARKED = "phonelink_text_parked", KEY_VOICE = "phonelink_voice",
            KEY_FORGOTTEN_ALERT = "phonelink_forgotten_alert", KEY_REPLIES = "phonelink_replies";
    public static final int MAX_REPLIES = 4, MAX_REPLY_LEN = 60;
    static final List<String> DEFAULT_REPLIES = Arrays.asList("Estou dirigindo, respondo já.", "Chego em 10 minutos.",
            "Ok, combinado.", "Não posso falar agora.");

    /** Mostrar o texto da mensagem (só parado; em movimento o cartão mostra apenas quem escreveu). Padrão: ligado. */
    public static boolean textParked(KeyValueStore s) { return s.getBool(KEY_TEXT_PARKED, true); }

    /** Ler a mensagem em voz alta. Padrão: desligado. */
    public static boolean voice(KeyValueStore s) { return s.getBool(KEY_VOICE, br.os308.shell.core.Prefs.FACTORY_ON); }

    /** Avisar quando o celular parece ter ficado no carro. Padrão: desligado. */
    public static boolean forgottenAlert(KeyValueStore s) { return s.getBool(KEY_FORGOTTEN_ALERT, br.os308.shell.core.Prefs.FACTORY_ON); }

    /** Respostas prontas (até 4, 60 caracteres cada). Sem nada gravado, as quatro padrão. */
    public static List<String> replies(KeyValueStore s) {
        String raw = s.getString(KEY_REPLIES, null);
        if (raw == null) return new ArrayList<>(DEFAULT_REPLIES);
        return sanitizeReplies(Arrays.asList(raw.split("\n", -1)));
    }

    public static void setReplies(KeyValueStore.Writable s, List<String> replies) {
        StringBuilder b = new StringBuilder();
        for (String r : sanitizeReplies(replies)) { if (b.length() > 0) b.append('\n'); b.append(r); }
        s.putString(KEY_REPLIES, b.toString());
    }

    /** Tira vazias, controles e quebras de linha; corta em 60 e em 4 itens. */
    public static List<String> sanitizeReplies(List<String> in) {
        List<String> out = new ArrayList<>();
        if (in == null) return out;
        for (String r : in) {
            if (r == null) continue;
            String t = MessageInbox.clean(r, MAX_REPLY_LEN);
            if (t.isEmpty()) continue;
            out.add(t);
            if (out.size() == MAX_REPLIES) break;
        }
        return out;
    }

    // ---- voz em português (C15): resultado da medição do motor de voz do Android ----

    /** Frase da tela Celular para a medição do motor de voz (D2: sem pt-BR, o botão vira "Abrir no Android Auto"). */
    public static String voiceText(MessageSpeaker.Voice v) {
        switch (v) {
            case INICIANDO: return "Voz em português: medindo...";
            case PRONTA: return "Voz em português: disponível. O botão Ouvir lê a mensagem.";
            case SO_IDIOMA_GERAL: return "Voz em português: só o idioma geral, sem o Brasil. O botão Ouvir lê assim mesmo.";
            case SEM_PTBR: return "Voz em português: indisponível nesta central. O botão Ouvir vira Abrir no Android Auto.";
            case SEM_MOTOR: return "Voz: esta central não tem motor de voz. O botão Ouvir vira Abrir no Android Auto.";
            default: return "Voz em português: ainda não medida. Ligue a chave Celular (ponte).";
        }
    }

    // ---- pareamento só com o carro parado ----

    public enum PairGate { PODE, DESLIGADA, EM_MOVIMENTO, SEM_WIFI, JA_PAREADO, EM_CURSO }

    public static PairGate pairGate(LinkController c, boolean moving) {
        if (!c.enabled()) return PairGate.DESLIGADA;
        if (c.paired()) return PairGate.JA_PAREADO;
        if (c.pairingWanted() || c.sessionPairing()) return PairGate.EM_CURSO;
        if (moving) return PairGate.EM_MOVIMENTO;
        if (!c.wifiUp()) return PairGate.SEM_WIFI;
        return PairGate.PODE;
    }

    public static String pairLabel(PairGate g) {
        switch (g) {
            case PODE: return "Parear celular";
            case EM_CURSO: return "Pareando...";
            case JA_PAREADO: return "Celular pareado";
            case EM_MOVIMENTO: return "Parear (só com o carro parado)";
            case SEM_WIFI: return "Parear (falta o Wi-Fi)";
            default: return "Parear (ligue a chave)";
        }
    }

    // ---- estado em português ----

    /** Linha principal do estado. */
    public static String headline(LinkController c) {
        if (!c.enabled()) return "Celular desligado";
        State s = c.state();
        switch (s) {
            case CONECTADO: return c.phoneName().isEmpty() ? "Conectado ao celular" : "Conectado: " + c.phoneName();
            case CONECTANDO: return c.sessionPairing() ? "Pareando com o celular..." : "Conectando ao celular...";
            case AGUARDANDO_WIFI: return "Aguardando o Wi-Fi";
            case ESPERA: return "Celular não encontrado. Tentando de novo em " + ((c.waitLeftMs() + 999) / 1000) + " s";
            default: return c.paired() ? "Pausado" : "Nenhum celular pareado";
        }
    }

    /** Segunda linha: o que fazer ou o que houve. Sempre uma frase pronta, nunca texto de exceção. */
    public static String detail(LinkController c) {
        if (!c.enabled()) return "Ligue a chave Celular (ponte) para receber o WhatsApp do celular no carro.";
        LinkFailure f = c.failure();
        State s = c.state();
        if (s == State.CONECTADO) return "Tudo certo. O cartão do WhatsApp aparece na Home quando chegar mensagem.";
        if (f != LinkFailure.NENHUMA) return f.frase + " " + f.acao;
        switch (s) {
            case CONECTANDO:
                return c.sessionPairing() ? "Compare o código com o do celular e aceite o pedido no KDE Connect."
                        : "Procurando o celular. Mantenha o KDE Connect aberto e o hotspot ligado.";
            case AGUARDANDO_WIFI: return LinkFailure.SEM_WIFI.frase + " " + LinkFailure.SEM_WIFI.acao;
            case ESPERA: return "Confira se o hotspot do celular está ligado e o KDE Connect aberto.";
            default: return c.paired() ? "Pausado." : LinkFailure.NAO_PAREADO.acao;
        }
    }

    /** Código de 8 caracteres para comparar com o celular, em grupos de 4 ("1A2B 3C4D"); vazio fora do pareamento. */
    public static String codeText(LinkController c) {
        String code = c.pairCode();
        if (code.length() != 8) return code;
        return code.substring(0, 4) + " " + code.substring(4);
    }

    public static final String GUIDE = "1. No celular, instale o KDE Connect (Play Store ou F-Droid).\n"
            + "2. Abra o app e libere o acesso às notificações. Nas notificações do plugin, permita só o WhatsApp.\n"
            + "3. Ligue o hotspot do celular, conecte a central nele e toque em Parear celular, com o carro parado.";

    public static final String FORGET_NOTE = "Esquecer apaga na hora o pareamento, o nome do celular e as mensagens guardadas.";
}
