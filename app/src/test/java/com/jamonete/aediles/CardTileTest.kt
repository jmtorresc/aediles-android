package com.jamonete.aediles

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jamonete.aediles.core.Badges
import com.jamonete.aediles.core.Card
import com.jamonete.aediles.core.Label
import com.jamonete.aediles.core.UserSummary
import com.jamonete.aediles.ui.common.CardTile
import com.jamonete.aediles.ui.common.TileContext
import com.jamonete.aediles.ui.common.UserAvatar
import com.jamonete.aediles.ui.theme.AedilesTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Lo que leen los lectores de pantalla de una tarjeta y de un avatar. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en")
class CardTileTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `la tarjeta se resume en una frase`() {
        val card = Card(
            id = "c1", title = "Write the install guide", position = "a0",
            completedAt = "2026-12-01T10:00:00Z", labelIds = listOf("l1", "l2"), memberIds = listOf("u1"),
            badges = Badges(comments = 1, checklistItems = 3, checklistItemsChecked = 1),
        )
        val context = TileContext(
            labels = mapOf(
                "l1" to Label("l1", "b1", null, "green", "a0"),
                "l2" to Label("l2", "b1", "Docs", "blue", "a1"),
            ),
            members = mapOf("u1" to UserSummary("u1", "Ana Pérez")),
        )
        compose.setContent { AedilesTheme("light") { CardTile(card, context) } }
        compose.onNodeWithContentDescription(
            "Write the install guide. Labels: Green, Docs. Completed. 1 comment. 1 of 3 checklist items done. Members: Ana Pérez",
        ).assertExists()
    }

    @Test
    fun `una tarjeta vencida o que vence pronto lo dice, no solo su color`() {
        val past = java.time.Instant.now().minus(java.time.Duration.ofDays(2)).toString()
        val soon = java.time.Instant.now().plus(java.time.Duration.ofHours(3)).toString()
        compose.setContent {
            AedilesTheme("light") {
                androidx.compose.foundation.layout.Column {
                    CardTile(Card(id = "c1", title = "Late", position = "a0", dueAt = past), TileContext())
                    CardTile(Card(id = "c2", title = "Soon", position = "a1", dueAt = soon), TileContext(watches = setOf("c2")))
                }
            }
        }
        compose.onNodeWithContentDescription("Late. Overdue, it was due", substring = true).assertExists()
        compose.onNodeWithContentDescription("Soon. Due soon,", substring = true).assertExists()
        compose.onNodeWithContentDescription("You watch this card", substring = true).assertExists()
    }

    @Test
    fun `el avatar es un solo elemento con el nombre, o ninguno si es decorativo`() {
        compose.setContent {
            AedilesTheme {
                androidx.compose.foundation.layout.Row {
                    UserAvatar(UserSummary("u1", "Usuaria de pruebas"))
                    UserAvatar(UserSummary("u2", "Ana Pérez"), decorative = true)
                }
            }
        }
        compose.onNodeWithContentDescription("Usuaria de pruebas").assertExists()
        // Las iniciales se dibujan, pero no se leen aparte del nombre
        compose.onNodeWithText("UP").assertDoesNotExist()
        compose.onNodeWithContentDescription("Ana Pérez").assertDoesNotExist()
        compose.onNodeWithText("AP").assertDoesNotExist()
    }
}
