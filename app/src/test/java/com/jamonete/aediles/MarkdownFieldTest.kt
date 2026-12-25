package com.jamonete.aediles

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jamonete.aediles.ui.common.MarkdownField
import com.jamonete.aediles.ui.theme.AedilesTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en")
class MarkdownFieldTest {
    @get:Rule val compose = createComposeRule()
    private var value by mutableStateOf(TextFieldValue("a", TextRange(1)))

    /** Los botones trabajan sobre lo último escrito: con el texto de antes, borraban lo demás. */
    @Test
    fun `los botones no pierden lo que se acaba de escribir`() {
        compose.setContent { AedilesTheme("light") { MarkdownField(value, { value = it }) } }
        val field = compose.onNode(hasSetTextAction())
        field.performTextInput("\n\n")
        compose.onNodeWithContentDescription("Bulleted list").performScrollTo().performClick()
        field.performTextInput("one")
        field.performTextInput("\n")
        field.performTextInput("two")
        compose.onNodeWithContentDescription("Bold").performScrollTo().performClick()
        compose.runOnIdle { assertEquals("a\n\n- one\n- **two**", value.text) }
    }

    @Test
    fun `la barra de los comentarios sale al escribir`() {
        value = TextFieldValue("")
        compose.setContent { AedilesTheme("light") { MarkdownField(value, { value = it }, toolbarWhileWriting = true) } }
        compose.onNodeWithContentDescription("Bold").assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performTextInput("x")
        compose.onNodeWithContentDescription("Bold").assertExists()
    }
}
