package br.os308.shell.keys;

import br.os308.shell.media.MediaCommand;

import java.util.HashMap;
import java.util.Map;

/**
 * Mapa (código, tipo) -> ação de mídia. Só entram pares vistos em campo no 308; sem entrada, o evento é apenas registrado.
 *
 * <p>{@link #production()} (vc49): 5 = próxima, 6 = anterior, 7 = play/pausa, sempre com tipo 2 (volante). Os códigos vêm da tabela
 * {@code McuKeyValue} da NWD e os três pares aparecem nos logs da central (docs/research/NWD_AUDIO_KEYS_CONTRACT.md, seção 4).
 * A NWD já executa essas teclas no Bluetooth e no rádio; por isso {@link MediaSourcePolicy#resolveSteering} só encaminha ao Android
 * Auto, a fonte que ela não atende. Volume (14/15) e mudo continuam nativos e ficam fora do mapa.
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

    /** Tipo 2 = tecla do volante (KEYTYPE_STEERING da NWD). */
    public static final int TYPE_STEERING = 2;

    /** Mapa de produção: os três pares confirmados em campo. */
    public static SteeringKeyMap production() {
        return new SteeringKeyMap()
                .validated(5, TYPE_STEERING, MediaCommand.Action.NEXT, null, true)
                .validated(6, TYPE_STEERING, MediaCommand.Action.PREVIOUS, null, true)
                .validated(7, TYPE_STEERING, MediaCommand.Action.PLAY_PAUSE, null, true);
    }

    /** Mapa vazio (desligado): nada é encaminhado. */
    public static SteeringKeyMap disabled() { return new SteeringKeyMap(); }

    /** Habilita UM par (código, tipo); em produção, só com captura de campo. */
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
