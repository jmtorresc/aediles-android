package com.jamonete.aediles

import com.jamonete.aediles.ui.boards.confirmsWorkspaceName
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Confirmación de borrar un espacio de trabajo: hay que escribir su nombre. */
class WorkspaceDeletionTest {
    @Test
    fun `solo confirma con el nombre exacto, sin contar los espacios de los lados`() {
        assertTrue(confirmsWorkspaceName("Lumen Studio", "Lumen Studio"))
        assertTrue(confirmsWorkspaceName("  Lumen Studio ", "Lumen Studio"))
        assertFalse(confirmsWorkspaceName("lumen studio", "Lumen Studio"))
        assertFalse(confirmsWorkspaceName("Lumen", "Lumen Studio"))
        assertFalse(confirmsWorkspaceName("", ""))
    }
}
