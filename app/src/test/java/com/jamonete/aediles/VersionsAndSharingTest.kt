package com.jamonete.aediles

import com.jamonete.aediles.core.Versions
import com.jamonete.aediles.data.AppLock
import com.jamonete.aediles.data.SharedFiles
import com.jamonete.aediles.ui.board.exportFileName
import com.jamonete.aediles.ui.common.daysLeft
import com.jamonete.aediles.ui.common.parseInstant
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Versiones mínimas, bloqueo, ficheros compartidos y exportación (docs/personalizacion.md). */
class VersionsAndSharingTest {
    @Test
    fun `compara versiones por sus números`() {
        assertTrue(Versions.compare("0.2.0", "0.10.0") < 0)
        assertTrue(Versions.compare("1.0", "0.9.9") > 0)
        assertEquals(0, Versions.compare("0.2.0-debug", "0.2"))
        assertTrue(Versions.isOutdated("0.1.0", "0.2.0"))
        assertFalse(Versions.isOutdated("0.2.0", "0.2.0"))
        assertFalse(Versions.isOutdated("0.3.0", "0.2.0"))
        // Sin mínima (servidor antiguo) o con una que no es versión, nunca se pide actualizar
        assertFalse(Versions.isOutdated("0.1.0", null))
        assertFalse(Versions.isOutdated("0.1.0", "x"))
    }

    @Test
    fun `se bloquea al volver solo tras unos minutos y si está activado`() {
        assertFalse(AppLock.shouldLock(true, 30_000))
        assertTrue(AppLock.shouldLock(true, AppLock.LOCK_AFTER_MS))
        assertFalse(AppLock.shouldLock(false, AppLock.LOCK_AFTER_MS * 10))
    }

    @Test
    fun `solo lee lo compartido por otras aplicaciones con content`() {
        val own = "com.jamonete.aediles"
        assertTrue(SharedFiles.acceptable("content", "com.android.providers.media.documents", own))
        assertTrue(SharedFiles.acceptable("CONTENT", "media", own))
        // Un file:// o un proveedor propio harían leer y subir ficheros privados de Aediles
        assertFalse(SharedFiles.acceptable("file", "", own))
        assertFalse(SharedFiles.acceptable("file", null, own))
        assertFalse(SharedFiles.acceptable("content", own, own))
        assertFalse(SharedFiles.acceptable("content", "$own.androidx-startup", own))
        // Android quita «usuario@» al buscar el proveedor: así se colaría uno propio
        assertFalse(SharedFiles.acceptable("content", "0@$own.files", own))
        assertFalse(SharedFiles.acceptable("content", "0@media", own))
        assertFalse(SharedFiles.acceptable("content", "", own))
        assertFalse(SharedFiles.acceptable("http", "example.org", own))
    }

    @Test
    fun `propone un nombre de fichero para la exportación`() {
        val date = LocalDate.of(2026, 12, 16)
        assertEquals("aediles-lanzamiento-web-2027-2026-12-16.json", exportFileName("Lanzamiento   web 2027", "json", date))
        assertEquals("aediles-diseno-y-cafe-2026-12-16.csv", exportFileName("¡Diseño y café!", "csv", date))
        assertEquals("aediles-tablero-2026-12-16.csv", exportFileName("📋", "csv", date))
    }

    @Test
    fun `cuenta los días hasta la purga con fechas con desfase`() {
        val now = Instant.parse("2026-12-16T12:00:00Z")
        assertNotNull(parseInstant("2027-03-16T12:00:00+00:00"))
        assertEquals(90, daysLeft("2027-03-16T12:00:00+00:00", now))
        assertEquals(1, daysLeft("2026-12-16T13:00:00Z", now))
        assertEquals(0, daysLeft("2026-12-15T12:00:00Z", now))
        assertEquals(0, daysLeft(null, now))
    }
}
