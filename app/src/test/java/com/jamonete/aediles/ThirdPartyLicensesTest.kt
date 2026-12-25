package com.jamonete.aediles

import android.content.Context
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jamonete.aediles.core.ThirdPartyLicenses
import com.jamonete.aediles.ui.settings.LicensesScreen
import com.jamonete.aediles.ui.theme.AedilesTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * El inventario de licencias de terceros que viaja en la aplicación (build-aux/licenses.py). Que
 * corresponde a las dependencias actuales lo comprueba Gradle antes de compilar
 * (`verifyThirdPartyLicenses`); aquí, que está entero y que la pantalla lo enseña.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en")
class ThirdPartyLicensesTest {
    @get:Rule val compose = createComposeRule()

    private val licenses: ThirdPartyLicenses by lazy {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ThirdPartyLicenses.parse(context.assets.open(ThirdPartyLicenses.ASSET).bufferedReader().use { it.readText() })
    }

    @Test
    fun `cada biblioteca lleva su licencia, sus componentes y su texto`() {
        assertTrue(licenses.libraries.isNotEmpty())
        for (library in licenses.libraries) {
            assertTrue(library.name, library.name.isNotBlank() && library.license.isNotBlank())
            assertTrue(library.name, library.artifacts.isNotEmpty())
            assertTrue(library.name, library.artifacts.all { it.split(':').size == 3 })
            // Ninguna clave sin texto, y al menos el de la licencia
            assertEquals(library.name, library.texts.size, licenses.textsOf(library).size)
            assertTrue(library.name, licenses.textsOf(library).isNotEmpty())
            assertTrue(library.name, licenses.textsOf(library).all { it.text.length > 500 })
        }
        // Ningún componente repetido entre bibliotecas, ni textos sin usar
        val artifacts = licenses.libraries.flatMap { it.artifacts }
        assertEquals(artifacts.size, artifacts.toSet().size)
        assertEquals(licenses.texts.keys, licenses.libraries.flatMap { it.texts }.toSet())
    }

    @Test
    fun `las licencias con aviso propio lo conservan`() {
        // Apache-2.0: el texto, una sola vez
        val apache = licenses.texts["Apache-2.0"]
        assertNotNull(apache)
        assertTrue(apache!!.text.contains("TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION"))
        // Las BSD van con el fichero de la propia biblioteca, que lleva su copyright
        val commonmark = licenses.libraries.single { it.name == "commonmark-java" }
        assertEquals("BSD-2-Clause", commonmark.license)
        assertTrue(licenses.textsOf(commonmark).single().text.startsWith("Copyright (c) 2015, Atlassian Pty Ltd"))
        // Las que obligan a decir dónde está el código fuente, lo dicen
        for (library in licenses.libraries.filter { it.license.contains("MPL") || it.license.contains("LGPL") }) {
            assertFalse(library.name, library.source.isNullOrBlank())
        }
    }

    @Test
    fun `la pantalla lista las bibliotecas y enseña el texto de la elegida`() {
        compose.setContent { AedilesTheme("light") { LicensesScreen(onBack = {}) } }
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Accompanist")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Aediles uses these free software libraries. Thanks to the people who make them.").assertExists()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("commonmark-java"))
        compose.onNodeWithText("0.33.0 · BSD-2-Clause").assertExists()
        compose.onNodeWithText("commonmark-java").performClick()
        compose.onNodeWithText("BSD 2-Clause License").assertExists()
        compose.onNodeWithText("Copyright (c) 2015, Atlassian Pty Ltd", substring = true).assertExists()
        compose.onNodeWithText("Project page").assertExists()
    }

    @Test
    fun `el texto de una licencia se lee sin los cortes a 80 columnas`() {
        val text = ThirdPartyLicenses.Text(
            "Apache License 2.0",
            "                 Apache License\n           Version 2.0, January 2004\n\n   1. Definitions.\n\n" +
                "      \"License\" shall mean the terms and conditions for use, reproduction,\n      and distribution.\n",
        )
        assertEquals(
            "Apache License Version 2.0, January 2004\n\n1. Definitions.\n\n" +
                "\"License\" shall mean the terms and conditions for use, reproduction, and distribution.",
            text.readable(),
        )
    }
}
