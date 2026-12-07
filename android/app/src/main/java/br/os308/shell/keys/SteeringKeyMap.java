package br.os308.shell.keys;

import br.os308.shell.media.MediaCommand;

import java.util.HashMap;
import java.util.Map;

/**
 * Mapa (código, tipo) -> ação de mídia. NASCE VAZIO E DESLIGADO: nenhum código foi validado fisicamente no 308 (o OHU upstream lê
 * só {@code extra_key_value} e trata tudo como clique; o {@code extra_key_type} da NWD ainda não tem semântica confirmada).
 * Sem entrada validada, nada é encaminhado ao roteador: o evento só é registrado.
 *
 * <p>Hipóteses NÃO VERIFICADAS (documentadas, não habilitadas): códigos 5/6/7/-108/-107 convertidos em MEDIA_BUTTON pelo receptor
 * nativo da NWD (docs/architecture/ANDROID_AUTO.md) e quadro CAN com próxima 0x05, anterior 0x11, fonte 0x07
 * (docs/testing/VALIDACAO_FISICA_T71.md C3). As duas tabelas divergem entre si. Habilitar um código exige captura física com o evento
 * observado e a conferência de que a NWD nativa não executa a mesma ação (senão haveria comando duplicado).
 */
public final class SteeringKeyMap {
    /** Ação no primeiro evento da pressão e (opcional) uma ação única na pressão longa. */
    public static final class Mapping {
        public final MediaCommand.Action click;
        public final MediaCommand.Action longPress;
        /**
         * true: eventos REPEAT da mesma pressão não geram nova ação (tecla que auto-repete). false (padrão): cada evento fora da
         * janela de entrega dupla é um clique próprio, para nunca engolir dois toques legítimos. Pressão longa implica true.
         */
        public final boolean suppressRepeats;

        Mapping(MediaCommand.Action click, MediaCommand.Action longPress, boolean suppressRepeats) {
            this.click = click;
            this.longPress = longPress;
            this.suppressRepeats = suppressRepeats || longPress != null;
        }
    }

    private final Map<String, Mapping> map = new HashMap<>();

    /** Mapa de produção: vazio (desligado). */
    public static SteeringKeyMap disabled() { return new SteeringKeyMap(); }

    /** Só para testes e para quando houver captura validada: habilita UM par (código, tipo). */
    public SteeringKeyMap validated(int code, Integer type, MediaCommand.Action click, MediaCommand.Action longPress,
                                    boolean suppressRepeats) {
        map.put(key(code, type), new Mapping(click, longPress, suppressRepeats));
        return this;
    }

    public boolean enabled() { return !map.isEmpty(); }

    public Mapping lookup(Integer code, Integer type) {
        if (code == null) return null;
        return map.get(key(code, type));
    }

    static String key(int code, Integer type) { return code + "/" + (type == null ? "-" : type.toString()); }
}
