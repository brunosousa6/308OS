package br.os308.shell;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import br.os308.shell.core.AaTcView;

/** Cockpit V3 (etapa 4): padrão "viagem" e migração ÚNICA de aa_tc_view (flag aa_tc_rev); depois, a escolha manual persiste. */
public class AaTcViewPrefsTest {
    @Test public void instalacaoNovaComecaEmViagem() {
        Onda4aTestStore s = new Onda4aTestStore();
        assertEquals("viagem", AaTcView.read(s));
        assertEquals(1, s.getInt(AaTcView.KEY_REV, 0));
    }

    @Test public void valorAntigoViraViagemUmaVezSo() {
        Onda4aTestStore s = new Onda4aTestStore();
        s.putString(AaTcView.KEY, "bordo");   // preferência de versões anteriores (sem aa_tc_rev)
        assertEquals("viagem", AaTcView.read(s));
        assertEquals("viagem", AaTcView.read(s));   // leitura repetida não migra de novo
    }

    @Test public void motorAntigoTambemMigra() {
        Onda4aTestStore s = new Onda4aTestStore();
        s.putString(AaTcView.KEY, "motor");
        assertEquals("viagem", AaTcView.read(s));
    }

    @Test public void escolhaManualDepoisDaMigracaoPersiste() {
        Onda4aTestStore s = new Onda4aTestStore();
        s.putString(AaTcView.KEY, "bordo");
        AaTcView.read(s);   // migra
        AaTcView.write(s, "bordo");
        assertEquals("bordo", AaTcView.read(s));
        assertEquals("bordo", AaTcView.read(s));
        AaTcView.write(s, "motor");
        assertEquals("motor", AaTcView.read(s));
    }

    @Test public void escolhaManualAntesDaPrimeiraLeituraNaoEPerdida() {
        Onda4aTestStore s = new Onda4aTestStore();
        s.putString(AaTcView.KEY, "bordo");
        AaTcView.write(s, "motor");   // o usuário escolheu antes de qualquer leitura: já marca a revisão
        assertEquals("motor", AaTcView.read(s));
    }

    @Test public void valorInvalidoValeViagem() {
        Onda4aTestStore s = new Onda4aTestStore();
        AaTcView.write(s, "xyz");
        assertEquals("viagem", AaTcView.read(s));
        assertEquals("viagem", AaTcView.sanitize(null));
    }
}
