package com.jamonete.aediles.core

import java.time.Instant
import java.time.OffsetDateTime
import kotlinx.serialization.Serializable

/**
 * Invitaciones a un tablero (docs/notificaciones.md#invitaciones): a quién se invita, un correo o
 * un nombre de usuario de Aediles en un solo campo, y en qué está la de un aviso.
 */
sealed interface Invitee {
    data class Email(val address: String) : Invitee
    data class Username(val name: String) : Invitee

    companion object {
        private val EMAIL = Regex("^[^\\s@]+@[^\\s@]+$")
        private val USERNAME = Regex("^[a-z0-9_]{3,32}$")

        /** `ana@example.org` es un correo; `@ana` o `ana`, un nombre de usuario. `null`: ninguno de los dos. */
        fun parse(text: String): Invitee? {
            val value = text.trim()
            if (EMAIL.matches(value)) return Email(value)
            val username = value.removePrefix("@").lowercase()
            return if (USERNAME.matches(username)) Username(username) else null
        }
    }
}

/** La invitación de un aviso (`board.invited`, `workspace.invited`). */
@Serializable
data class InvitationRef(
    val id: String,
    val targetName: String = "",
    val role: String = "member",
    val status: String = "",
    val expiresAt: String? = null,
) {
    enum class State { Pending, Accepted, Declined, Revoked, Expired }

    fun state(now: Instant = Instant.now()): State = when (status) {
        "pending" -> {
            val expires = expiresAt?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() }
            if (expires != null && expires > now) State.Pending else State.Expired
        }
        "accepted" -> State.Accepted
        "declined" -> State.Declined
        else -> State.Revoked
    }
}
