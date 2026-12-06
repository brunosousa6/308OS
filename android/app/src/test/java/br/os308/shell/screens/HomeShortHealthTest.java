package br.os308.shell.screens;

import static org.junit.Assert.*;

import org.junit.Test;

public class HomeShortHealthTest {
    @Test public void shortTexts() {
        assertEquals("Portas: sem leitura recente", HomeScreen.shortHealth("DESATUALIZADO (sem atualização no prazo): velocidade"));
        assertEquals("", HomeScreen.shortHealth(""));
        assertTrue(HomeScreen.shortHealth("x".repeat(80)).length() <= 40);
        // largura: ~6,5 dp por caractere a 12 sp; o espaço livre ao lado do chip (>= 260 dp) comporta o texto curto
        assertTrue("Portas: sem leitura recente".length() * 6.5 < 260);
    }
}
