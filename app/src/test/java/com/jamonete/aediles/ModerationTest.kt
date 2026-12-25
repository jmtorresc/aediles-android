package com.jamonete.aediles

import com.jamonete.aediles.core.AppJson
import com.jamonete.aediles.core.Comment
import com.jamonete.aediles.core.Me
import com.jamonete.aediles.core.Moderation
import com.jamonete.aediles.core.RealtimeConfig
import com.jamonete.aediles.core.ReportReason
import com.jamonete.aediles.core.ReportSubject
import com.jamonete.aediles.core.ServerConfig
import com.jamonete.aediles.core.UserSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Moderación (docs/moderacion.md): cuándo se piden los términos, qué se denuncia y a quién se bloquea. */
class ModerationTest {
    private val realtime = RealtimeConfig("k", "localhost", 8080, "http")
    private val ana = UserSummary("u1", "Ana", "ana")
    private val berta = UserSummary("u2", "Berta", "berta")

    @Test
    fun `los términos se piden solo si el servidor los tiene y la cuenta no los ha aceptado`() {
        val withTerms = ServerConfig(realtime = realtime, termsVersion = "2026-12-25")
        val old = ServerConfig(realtime = realtime)
        assertTrue(Moderation.termsPending(withTerms, Me("u1", termsAccepted = false)))
        assertFalse(Moderation.termsPending(withTerms, Me("u1", termsAccepted = true)))
        // Una cuenta guardada antes de que existieran: no se sabe, no se piden
        assertFalse(Moderation.termsPending(withTerms, Me("u1")))
        // Un servidor anterior no los trae
        assertFalse(Moderation.termsPending(old, Me("u1", termsAccepted = false)))
        assertFalse(Moderation.termsPending(ServerConfig(realtime = realtime, termsVersion = ""), Me("u1", termsAccepted = false)))
        // Al arrancar, antes de leer la configuración, vale lo que se sabía de la cuenta
        assertTrue(Moderation.termsPending(null, Me("u1", termsAccepted = false)))
        assertFalse(Moderation.termsPending(null, Me("u1", termsAccepted = true)))
        assertFalse(Moderation.termsPending(null, Me("u1")))
        assertFalse(Moderation.termsPending(withTerms, null))
    }

    @Test
    fun `la configuración y la cuenta traen los términos y los bloqueos, o no`() {
        val config = AppJson.decodeFromString(
            ServerConfig.serializer(),
            """{"realtime":{"key":"k","host":"h","port":1,"scheme":"https"},"terms_url":"https://a.example/terminos","privacy_url":"https://a.example/privacidad","terms_version":"2026-12-25"}""",
        )
        assertEquals("https://a.example/terminos", config.termsUrl)
        assertEquals("https://a.example/privacidad", config.privacyUrl)
        assertEquals("2026-12-25", config.termsVersion)
        val old = AppJson.decodeFromString(ServerConfig.serializer(), """{"realtime":{"key":"k","host":"h","port":1,"scheme":"https"}}""")
        assertNull(old.termsUrl)
        assertNull(old.privacyUrl)
        assertNull(old.termsVersion)

        val me = AppJson.decodeFromString(Me.serializer(), """{"id":"u1","terms_accepted":false,"blocked_user_ids":["u2","u3"]}""")
        assertEquals(false, me.termsAccepted)
        assertEquals(listOf("u2", "u3"), me.blockedUserIds)
        val before = AppJson.decodeFromString(Me.serializer(), """{"id":"u1","name":"Ana"}""")
        assertNull(before.termsAccepted)
        assertEquals(emptyList<String>(), before.blockedUserIds)
        // Tal como se guarda con el perfil, se recupera
        assertEquals(me, AppJson.decodeFromString(Me.serializer(), AppJson.encodeToString(Me.serializer(), me)))
    }

    @Test
    fun `bloquear y desbloquear apunta a la persona una sola vez`() {
        val me = Me("u1")
        val blocked = Moderation.withBlocked(me, "u2", true)
        assertEquals(listOf("u2"), blocked.blockedUserIds)
        assertEquals(listOf("u2"), Moderation.withBlocked(blocked, "u2", true).blockedUserIds)
        assertTrue(Moderation.isBlocked(blocked, "u2"))
        assertFalse(Moderation.isBlocked(blocked, "u3"))
        assertFalse(Moderation.isBlocked(blocked, null))
        assertFalse(Moderation.isBlocked(null, "u2"))
        assertEquals(emptyList<String>(), Moderation.withBlocked(blocked, "u2", false).blockedUserIds)
        assertEquals(emptyList<String>(), Moderation.withBlocked(me, "u2", false).blockedUserIds)
    }

    @Test
    fun `no se denuncia lo propio ni a uno mismo`() {
        val own = Comment("c1", "k1", user = ana, body = "Hola")
        val other = Comment("c2", "k1", user = berta, body = "Hola")
        val orphan = Comment("c3", "k1", user = null, body = "Hola")
        assertNull(ReportSubject.comment(own, "u1"))
        assertEquals(ReportSubject(ReportSubject.Type.Comment, "c2", berta), ReportSubject.comment(other, "u1"))
        // De una cuenta eliminada: se denuncia, pero no hay a quién bloquear
        assertEquals(ReportSubject(ReportSubject.Type.Comment, "c3", null), ReportSubject.comment(orphan, "u1"))
        assertNull(ReportSubject.user(ana, "u1"))
        assertEquals(ReportSubject(ReportSubject.Type.User, "u2", berta), ReportSubject.user(berta, "u1"))
    }

    @Test
    fun `los motivos y los tipos van a la API con sus nombres`() {
        assertEquals(listOf("spam", "harassment", "hate", "sexual", "violence", "illegal", "other"), ReportReason.entries.map { it.wire })
        assertEquals(listOf("card", "comment", "attachment", "board", "user"), ReportSubject.Type.entries.map { it.wire })
    }

    @Test
    fun `la explicación va recortada y, vacía, no va`() {
        assertNull(Moderation.details("  \n "))
        assertEquals("Insiste", Moderation.details("  Insiste \n"))
        assertEquals(Moderation.MAX_DETAILS, Moderation.details("a".repeat(2500))?.length)
    }
}
