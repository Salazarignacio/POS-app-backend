package com.salazarignacio.pos.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BackupServiceTest {

    // 10/12/2026 a las 22:00 en Argentina
    private final Clock reloj = Clock.fixed(Instant.parse("2026-12-11T01:00:00Z"), ZoneOffset.ofHours(-3));

    @TempDir
    Path carpeta;

    private BackupService servicio() {
        return new BackupService(carpeta.toString(), reloj);
    }

    private void estado(String contenido) throws Exception {
        Files.writeString(carpeta.resolve("estado.json"), contenido);
    }

    @Test
    void sinCarpetaConfiguradaNoHayNadaQueAvisar() {
        BackupService.EstadoBackup e = new BackupService("", reloj).estado();
        assertFalse(e.configurado());
        assertTrue(e.alDia());
    }

    @Test
    void conCarpetaPeroSinCopiasAvisa() {
        BackupService.EstadoBackup e = servicio().estado();
        assertTrue(e.configurado());
        assertFalse(e.alDia());
        assertTrue(e.error().contains("ninguna copia"));
    }

    @Test
    void unaCopiaDeAnocheEstaAlDia() throws Exception {
        estado("{\"ultimaOk\":\"2026-12-09T23:00:05-03:00\",\"archivo\":\"pos-2026-12-09_2300.zip\",\"bytes\":52344,"
                + "\"copiaExterna\":true,\"error\":null}");
        BackupService.EstadoBackup e = servicio().estado();
        assertTrue(e.alDia());
        assertNull(e.error());
        assertEquals(52344L, e.bytes());
    }

    @Test
    void unaCopiaViejaAvisaAunqueNoHayaError() throws Exception {
        estado("{\"ultimaOk\":\"2026-12-08T23:00:05-03:00\"}");
        BackupService.EstadoBackup e = servicio().estado();
        assertFalse(e.alDia());
        assertTrue(e.error().contains("más de un día"));
    }

    @Test
    void siFalloElUltimoIntentoAvisaConElError() throws Exception {
        estado("{\"ultimaOk\":\"2026-12-10T21:00:00-03:00\",\"error\":\"mysqldump: Access denied\"}");
        BackupService.EstadoBackup e = servicio().estado();
        assertFalse(e.alDia());
        assertEquals("mysqldump: Access denied", e.error());
    }

    @Test
    void siNoSePudoCopiarFueraDeLaComputadoraAvisa() throws Exception {
        estado("{\"ultimaOk\":\"2026-12-10T21:00:00-03:00\",\"copiaExterna\":false,\"errorExterna\":\"no existe E:\\\\\"}");
        BackupService.EstadoBackup e = servicio().estado();
        assertFalse(e.alDia());
        assertTrue(e.error().endsWith("no existe E:\\"));
    }

    @Test
    void unEstadoIlegibleAvisa() throws Exception {
        estado("esto no es json");
        BackupService.EstadoBackup e = servicio().estado();
        assertFalse(e.alDia());
        assertTrue(e.error().startsWith("No se pudo leer"));
    }
}
