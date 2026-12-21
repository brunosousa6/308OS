package br.os308.shell.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Pilha de telas do conteúdo (F18, campo 2026-12: troca de tela com p99 de 44 a 48 ms). As telas das abas principais,
 * depois da primeira visita, continuam filhas do container: saem com GONE e voltam com VISIBLE, sem novo attach nem
 * primeira montagem. As demais (Ajustes, diagnósticos etc.) continuam sendo retiradas, para não segurar memória na
 * central de 2 GB. Quem chama cuida de onShow/onHide: tela oculta não recebe onVehicle.
 * Atenção: tela retida não recebe onDetachedFromWindow ao sair; o que ela anima tem de parar em onHide ou com GONE.
 *
 * Sem android.*: o MainActivity entrega o {@link Port}; os testes entregam um falso.
 */
public final class ScreenDeck<V> {
    public interface Port<V> {
        int count();
        V childAt(int i);
        /** Põe no fim do container (retirando de outro pai, se houver). */
        void add(V v);
        void remove(V v);
        void setVisible(V v, boolean visible);
        /** Passa uma filha para cima das outras (ordem Z). */
        void toFront(V v);
        /** Estado final limpo: sem animação nem camada, opaca, em zero. */
        void clean(V v);
    }

    private final Port<V> port;
    private final List<V> kept = new ArrayList<>(4);

    public ScreenDeck(Port<V> port) { this.port = port; }

    /** Só as abas Início, Carro (computador de bordo), Mídia e Apps. */
    public static boolean retains(String key) {
        return "home".equals(key) || "bordo".equals(key) || "music".equals(key) || "apps".equals(key);
    }

    /** A tela que entra: visível, limpa e por cima. Não mexe nas outras (no cruzamento a antiga segue por baixo). */
    public void bring(V v, String key) {
        if (retains(key) && !kept.contains(v)) kept.add(v);
        int at = indexOf(v);
        if (at < 0) port.add(v);
        port.setVisible(v, true);
        if (at >= 0 && at != port.count() - 1) port.toFront(v);
        port.clean(v);
    }

    /** A tela que saiu: retida fica GONE; as outras deixam o container. */
    public void retire(V v) {
        if (kept.contains(v)) port.setVisible(v, false);
        else port.remove(v);
        port.clean(v);
    }

    /** Troca direta: tudo que não é {@code v} sai de cena. */
    public void retireOthers(V v) {
        for (int i = port.count() - 1; i >= 0; i--) {
            V other = port.childAt(i);
            if (other != v) retire(other);
        }
    }

    private int indexOf(V v) {
        for (int i = port.count() - 1; i >= 0; i--) if (port.childAt(i) == v) return i;
        return -1;
    }
}
