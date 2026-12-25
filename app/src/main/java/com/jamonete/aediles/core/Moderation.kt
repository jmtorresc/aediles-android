package com.jamonete.aediles.core

/**
 * Moderación (docs/moderacion.md): términos de uso, denuncias y bloqueos. Aquí, lo que no depende
 * de Android: qué se puede denunciar, por qué motivos y cuándo hay que pedir los términos.
 */
object Moderation {
    /** Longitud máxima de la explicación de una denuncia (la que admite la API). */
    const val MAX_DETAILS = 2000

    /**
     * Si hay que pedir los términos antes de seguir: el servidor dijo que la cuenta no ha aceptado
     * los vigentes. Vale también al arrancar sin haber leído aún la configuración ([config] `null`):
     * la puerta sale desde el principio. Con un servidor anterior (sin versión de los términos) o
     * sin saber si los aceptó (una cuenta guardada antes de que existieran), no se piden.
     */
    fun termsPending(config: ServerConfig?, me: Me?): Boolean =
        me?.termsAccepted == false && (config == null || !config.termsVersion.isNullOrBlank())

    /** Si [me] tiene bloqueada a esa persona. */
    fun isBlocked(me: Me?, userId: String?): Boolean = userId != null && me != null && userId in me.blockedUserIds

    /** La cuenta con esa persona bloqueada o desbloqueada (sin repetirla). */
    fun withBlocked(me: Me, userId: String, blocked: Boolean): Me =
        me.copy(blockedUserIds = if (blocked) (me.blockedUserIds + userId).distinct() else me.blockedUserIds - userId)

    /** Lo que se escribe en «Cuéntanos más», como va a la API: recortado, o nada si queda vacío. */
    fun details(text: String): String? = text.trim().take(MAX_DETAILS).takeIf { it.isNotEmpty() }
}

/** Motivo de una denuncia, con el valor que espera la API. */
enum class ReportReason(val wire: String) {
    Spam("spam"),
    Harassment("harassment"),
    Hate("hate"),
    Sexual("sexual"),
    Violence("violence"),
    Illegal("illegal"),
    Other("other"),
}

/**
 * Lo que se denuncia: su tipo e id para la API y, si se sabe quién lo hizo y no es quien denuncia,
 * su [author], a quien se ofrece bloquear a la vez.
 */
data class ReportSubject(val type: Type, val id: String, val author: UserSummary? = null) {
    enum class Type(val wire: String) { Card("card"), Comment("comment"), Attachment("attachment"), Board("board"), User("user") }

    companion object {
        /** Un comentario ajeno (los propios no se denuncian): `null` si es de [meId]. */
        fun comment(comment: Comment, meId: String?): ReportSubject? =
            if (meId != null && comment.user?.id == meId) null else ReportSubject(Type.Comment, comment.id, comment.user)

        /** Otra persona (a uno mismo no se le denuncia): `null` si es [meId]. */
        fun user(user: UserSummary, meId: String?): ReportSubject? =
            if (user.id == meId) null else ReportSubject(Type.User, user.id, user)
    }
}
