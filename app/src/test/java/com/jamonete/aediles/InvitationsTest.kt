package com.jamonete.aediles

import com.jamonete.aediles.core.InvitationRef
import com.jamonete.aediles.core.Invitee
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Invitaciones (docs/notificaciones.md#invitaciones): a quién y en qué está la de un aviso. */
class InvitationsTest {
    @Test
    fun `distingue un correo de un nombre de usuario`() {
        assertEquals(Invitee.Email("ana@example.org"), Invitee.parse(" ana@example.org "))
        assertEquals(Invitee.Username("ana_garcia"), Invitee.parse("@Ana_Garcia"))
        assertEquals(Invitee.Username("ana_garcia"), Invitee.parse("ana_garcia"))
        for (text in listOf("", "@", "@an", "ana garcia", "ana@", "@ana@example.org", "ana.garcia", "a".repeat(33))) {
            assertNull("«$text»", Invitee.parse(text))
        }
    }

    @Test
    fun `solo está pendiente mientras no se responda ni caduque`() {
        val now = Instant.parse("2026-12-22T10:00:00Z")
        fun state(status: String, expiresAt: String?) = InvitationRef("i1", status = status, expiresAt = expiresAt).state(now)
        assertEquals(InvitationRef.State.Pending, state("pending", "2026-12-29T10:00:00+00:00"))
        assertEquals(InvitationRef.State.Expired, state("pending", "2026-12-22T09:59:00+00:00"))
        assertEquals(InvitationRef.State.Accepted, state("accepted", "2026-12-22T09:59:00+00:00"))
        assertEquals(InvitationRef.State.Revoked, state("revoked", null))
    }
}
