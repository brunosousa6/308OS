package br.os308.shell;

import static org.junit.Assert.assertEquals;

import br.os308.shell.projection.AaViewport;
import org.junit.Test;

public class AaViewportTest {
    @Test public void recorteDoMioloCentrado() {
        AaViewport v = AaViewport.fit(1280, 720, 1024, 600);
        assertEquals(1280, v.width); assertEquals(720, v.height);
        assertEquals(-128, v.left); assertEquals(-60, v.top);
        assertEquals(1024, v.boxW); assertEquals(600, v.boxH);
    }

    @Test public void conteinerMenorQueOVideoTambemRecorta() {
        AaViewport v = AaViewport.fit(1280, 720, 996, 424);
        assertEquals(-142, v.left); assertEquals(-148, v.top);
    }

    @Test public void conteinerMaiorPreencheSemDeslocar() {
        AaViewport v = AaViewport.fit(1280, 720, 1920, 1080);
        assertEquals(1920, v.width); assertEquals(1080, v.height); assertEquals(0, v.left); assertEquals(0, v.top);
        AaViewport z = AaViewport.fit(1280, 720, 0, 0);
        assertEquals(0, z.width); assertEquals(0, z.left);
    }

    @Test public void toqueVoltaParaCoordenadaDeTela() {
        AaViewport v = AaViewport.fit(1280, 720, 1024, 600);
        assertEquals(0f, AaViewport.toBox(128f, v.left, v.boxW), 0f);      // borda esquerda da tela
        assertEquals(512f, AaViewport.toBox(640f, v.left, v.boxW), 0f);    // centro do vídeo = centro da tela
        assertEquals(300f, AaViewport.toBox(360f, v.top, v.boxH), 0f);
        assertEquals(1024f, AaViewport.toBox(1279f, v.left, v.boxW), 0f);  // clamp
        assertEquals(0f, AaViewport.toBox(5f, v.left, v.boxW), 0f);
    }
}
