package com.jamonete.aediles.data

import com.jamonete.aediles.BuildConfig
import com.jamonete.aediles.core.Activity
import com.jamonete.aediles.core.AppJson
import com.jamonete.aediles.core.Attachment
import com.jamonete.aediles.core.Automation
import com.jamonete.aediles.core.AutomationRun
import com.jamonete.aediles.core.BoardBootstrap
import com.jamonete.aediles.core.BoardMember
import com.jamonete.aediles.core.BoardStats
import com.jamonete.aediles.core.BoardTemplate
import com.jamonete.aediles.core.Bootstrap
import com.jamonete.aediles.core.DeletedBoard
import com.jamonete.aediles.core.DeletedCard
import com.jamonete.aediles.core.DeletedCardsPage
import com.jamonete.aediles.core.Delta
import com.jamonete.aediles.core.DescriptionVersion
import com.jamonete.aediles.core.Device
import com.jamonete.aediles.core.GalleryBackground
import com.jamonete.aediles.core.ImportJob
import com.jamonete.aediles.core.Invitee
import com.jamonete.aediles.core.OpsResponse
import com.jamonete.aediles.core.PresenceViewer
import com.jamonete.aediles.core.ReportReason
import com.jamonete.aediles.core.ReportSubject
import com.jamonete.aediles.core.SavedSearch
import com.jamonete.aediles.core.ServerConfig
import com.jamonete.aediles.core.UserSummary
import com.jamonete.aediles.core.WireOp
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/** Error de la API con el mensaje (ya traducido por el servidor) o de red. */
sealed class ApiException(message: String) : Exception(message) {
    class Network(cause: IOException) : ApiException(cause.message ?: "network error")
    /** [fromApi]: la respuesta traía mensaje de la API (si no, la cortó algo que hay delante, como un proxy). */
    class Http(
        val status: Int,
        message: String,
        val errors: Map<String, String> = emptyMap(),
        val fromApi: Boolean = true,
        /** Código de la API para los errores que la aplicación trata aparte (`terms_required`). */
        val code: String? = null,
    ) : ApiException(errors.values.firstOrNull() ?: message)
    /** La sesión ya no es válida: hay que volver a iniciar sesión. */
    class Unauthorized : ApiException("unauthorized")

    /** Fallo transitorio que justifica reintentar más tarde. */
    val isTransient: Boolean get() = this is Network || (this is Http && (status >= 500 || status == 429 || status == 408))

    /**
     * Subida rechazada por tamaño antes de llegar a la API: un 413 sin mensaje suyo, típico de un
     * nginx con `client_max_body_size` bajo (docs/despliegue.md). Su texto («Payload Too Large»)
     * no le dice nada a nadie: las pantallas lo explican.
     */
    val isTooLarge: Boolean get() = this is Http && status == 413 && !fromApi

    /**
     * Escritura rechazada porque la cuenta no ha aceptado los términos de uso vigentes
     * (docs/moderacion.md): no es un rechazo de lo enviado, que se reintenta al aceptarlos.
     */
    val isTermsRequired: Boolean get() = this is Http && status == 403 && code == "terms_required"
}

/** Tokens de la sesión. Solo se guardan cifrados ([SecureStore]); nunca en registros. */
@kotlinx.serialization.Serializable
data class Tokens(val accessToken: String, val refreshToken: String, val expiresAt: Long) {
    val expiresSoon: Boolean get() = System.currentTimeMillis() / 1000 > expiresAt - 60
    override fun toString() = "Tokens(expiresAt=$expiresAt)"
}

@kotlinx.serialization.Serializable
data class StoredSession(val server: String, val clientId: String, val tokens: Tokens)

private val JSON_TYPE = "application/json".toMediaType()
private val GZIP_TYPE = "application/gzip".toMediaType()
private val BINARY_TYPE = "application/octet-stream".toMediaType()

/** Segmento de ruta de la API: una palabra («cards») o un identificador (UUID, token). */
private val SAFE_SEGMENT = Regex("[A-Za-z0-9_-]+")

/** Identificador de la API (UUID). Lo que llega de fuera de la aplicación se comprueba con esto. */
/** Miembro de tablero a partir de la respuesta de la API: la persona y, al mismo nivel, su rol y su alta. */
internal fun boardMember(boardId: String, data: JsonObject): BoardMember = BoardMember(
    boardId = boardId,
    user = AppJson.decodeFromJsonElement(UserSummary.serializer(), JsonObject(data - "role" - "joined_at")),
    role = data["role"]?.jsonPrimitive?.contentOrNull ?: "member",
    joinedAt = data["joined_at"]?.jsonPrimitive?.contentOrNull,
)

fun isApiId(value: String?): Boolean = value != null && UUID_PATTERN.matches(value)

private val UUID_PATTERN = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")

fun httpClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .followRedirects(false)
    .addInterceptor { chain ->
        chain.proceed(chain.request().newBuilder().header("User-Agent", "Aediles/${BuildConfig.VERSION_NAME} (Android)").build())
    }
    .build()

/** Normaliza la dirección del servidor (`aediles.example.org` → `https://…/`). Sin cifrar solo en el propio equipo. */
fun normalizeServer(input: String): HttpUrl? {
    val trimmed = input.trim().trimEnd('/')
    if (trimmed.isEmpty()) return null
    val url = (if ("://" in trimmed) trimmed else "https://$trimmed").toHttpUrlOrNull() ?: return null
    val local = url.host == "localhost" || url.host == "127.0.0.1" || url.host == "10.0.2.2" || url.host.endsWith(".localhost")
    if (url.scheme == "http" && !local) return null
    return url.newBuilder().query(null).fragment(null).build().let {
        if (it.encodedPath.endsWith("/")) it else it.newBuilder().addPathSegment("").build()
    }
}

/**
 * Hace la petición fuera del hilo principal. Si quien la pidió ya no la espera (se cerró la
 * pantalla, la tarjeta salió de la vista), se cancela; y si la respuesta llega tarde, se cierra:
 * sin esto seguiría ocupando una conexión hasta el final.
 */
private suspend fun OkHttpClient.execute(request: Request): Response = suspendCancellableCoroutine { continuation ->
    val call = newCall(request)
    continuation.invokeOnCancellation { call.cancel() }
    Dispatchers.IO.asExecutor().execute {
        try {
            val response = call.execute()
            continuation.resume(response) { _, late, _ -> late.close() }
        } catch (e: IOException) {
            continuation.resumeWithException(ApiException.Network(e))
        } catch (e: RuntimeException) {
            continuation.resumeWithException(e)
        }
    }
}

/** El cuerpo como texto, fuera del hilo principal. Un corte a mitad de respuesta es un fallo de red. */
private suspend fun Response.text(): String = withContext(Dispatchers.IO) {
    try {
        use { it.body.string() }
    } catch (e: IOException) {
        throw ApiException.Network(e)
    }
}

/** Una imagen descargada, como mucho [MAX_IMAGE_BYTES]. */
private suspend fun Response.imageBytes(): ByteArray = withContext(Dispatchers.IO) {
    try {
        use {
            val source = it.body.source()
            if (source.request(MAX_IMAGE_BYTES + 1)) throw ApiException.Http(413, "image too large", fromApi = false)
            source.readByteArray()
        }
    } catch (e: IOException) {
        throw ApiException.Network(e)
    }
}

/**
 * Lo que se saca de una respuesta. Si no es lo que manda la API (la página de un proxy con un
 * 200, un cuerpo vacío o cortado), es un fallo pasajero como un 502: se reintenta, y ni cierra la
 * aplicación ni se toma por un rechazo del servidor.
 */
private inline fun <T> decoding(block: () -> T): T = try {
    block()
} catch (e: IllegalArgumentException) {
    throw invalidResponse()
} catch (e: NoSuchElementException) {
    throw invalidResponse()
} catch (e: NullPointerException) {
    throw invalidResponse()
}

private fun invalidResponse() = ApiException.Http(502, "invalid response", fromApi = false)

/**
 * La respuesta si es correcta o, si no, su error. El cuerpo del error se lee fuera del hilo
 * principal: el de un proxy (un 413 cortando una subida) puede no haber llegado aún.
 */
private suspend fun check(response: Response): Response {
    if (response.isSuccessful) return response
    val body = withContext(Dispatchers.IO) { runCatching { response.body.string() }.getOrDefault("").also { response.close() } }
    if (response.code == 401) throw ApiException.Unauthorized()
    val json = runCatching { AppJson.parseToJsonElement(body).jsonObject }.getOrNull()
    val apiMessage = json?.get("message")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
    val errors = json?.get("errors")?.let { e ->
        (e as? JsonObject)?.mapNotNull { (field, value) ->
            runCatching { field to value.jsonArray.first().jsonPrimitive.content }.getOrNull()
        }?.toMap()
    } ?: emptyMap()
    val code = (json?.get("code") as? JsonPrimitive)?.contentOrNull
    throw ApiException.Http(response.code, apiMessage ?: response.message, errors, fromApi = apiMessage != null || errors.isNotEmpty(), code = code)
}

/** Si ya está comprimido con gzip (por su firma). */
fun isGzip(bytes: ByteArray): Boolean = bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()

/**
 * Nombre con el que se sube un fichero que se va a importar, terminado en `.gz`: sin rutas,
 * comillas ni caracteres de control, y como mucho 100 caracteres.
 */
fun uploadName(fileName: String): String {
    val clean = fileName.substringAfterLast('/').filter { it.isLetterOrDigit() || it in " ._-()" }.trim().take(100).ifBlank { "board" }
    return if (clean.endsWith(".gz", ignoreCase = true)) clean else "$clean.gz"
}

/** Comprime con gzip (la exportación de Trello ocupa así unas diez veces menos). */
fun gzip(bytes: ByteArray): ByteArray =
    ByteArrayOutputStream(bytes.size / 8 + 64).also { out -> GZIPOutputStream(out).use { it.write(bytes) } }.toByteArray()

/** Como mucho lo que puede ocupar una imagen de fondo descargada (el servidor las deja en unos cientos de KB). */
private const val MAX_IMAGE_BYTES = 16L * 1024 * 1024

/** Configuración pública del servidor (`GET /api/v1/config`). */
suspend fun serverConfig(http: OkHttpClient, server: HttpUrl): ServerConfig {
    val url = server.resolve("api/v1/config") ?: throw ApiException.Http(0, "invalid address")
    val response = check(http.execute(Request.Builder().url(url).header("Accept", "application/json").build()))
    val text = response.text()
    return decoding { AppJson.decodeFromString(ServerConfig.serializer(), text) }
}

/** Petición al endpoint de tokens (canje del código o renovación). */
suspend fun tokenRequest(http: OkHttpClient, server: HttpUrl, params: Map<String, String>): Tokens {
    val url = server.resolve("oauth/token") ?: throw ApiException.Http(0, "invalid address")
    val body = FormBody.Builder().apply { params.forEach { (k, v) -> add(k, v) } }.build()
    val response = http.execute(Request.Builder().url(url).post(body).header("Accept", "application/json").build())
    if (!response.isSuccessful) {
        val code = response.code
        val text = withContext(Dispatchers.IO) { runCatching { response.body.string() }.getOrDefault("").also { response.close() } }
        val message = runCatching {
            AppJson.parseToJsonElement(text).jsonObject.let { (it["error_description"] ?: it["message"])?.jsonPrimitive?.content }
        }.getOrNull() ?: "token request failed"
        throw ApiException.Http(code, message)
    }
    val text = response.text()
    return decoding {
        val json = AppJson.parseToJsonElement(text).jsonObject
        Tokens(
            accessToken = json.getValue("access_token").jsonPrimitive.content,
            refreshToken = json.getValue("refresh_token").jsonPrimitive.content,
            expiresAt = System.currentTimeMillis() / 1000 + (json["expires_in"]?.jsonPrimitive?.content?.toLongOrNull() ?: 900),
        )
    }
}

/**
 * Cliente de la API v1 con el token Bearer de la sesión. El token se renueva antes de caducar
 * y, si la API responde 401, una vez más; las renovaciones van de una en una porque el
 * servidor rota el *refresh token* y revoca la sesión si ve uno reutilizado.
 */
class Api(
    private val http: OkHttpClient,
    val server: HttpUrl,
    private val clientId: String,
    tokens: Tokens,
    /** Recibe los tokens nuevos tras cada renovación (`null`: la sesión ya no es válida). */
    private val onTokens: (Tokens?) -> Unit,
) {
    private var tokens: Tokens? = tokens
    private val refreshLock = Mutex()
    @Volatile var language: String = "en"
    /** Se llama cuando una escritura se rechaza por no haber aceptado los términos de uso vigentes. */
    @Volatile var onTermsRequired: (() -> Unit)? = null

    /**
     * URL de la API v1. La ruta solo admite palabras e identificadores (sin «..», «?» ni «#») y la
     * consulta va aparte: un id que llegue de fuera (un intent de otra aplicación) no puede
     * llevar la petición, con el token, a otra ruta ni añadirle parámetros.
     */
    private fun url(path: String, query: Map<String, String> = emptyMap()): HttpUrl {
        val segments = path.trim('/').split('/')
        require(segments.all { SAFE_SEGMENT.matches(it) }) { "Ruta de la API no válida" }
        return server.resolve("api/v1/")!!.newBuilder()
            .apply { segments.forEach { addPathSegment(it) } }
            .apply { query.forEach { (key, value) -> addQueryParameter(key, value) } }
            .build()
    }

    private suspend fun accessToken(force: Boolean): String = refreshLock.withLock {
        val current = tokens ?: throw ApiException.Unauthorized()
        if (!force && !current.expiresSoon) return current.accessToken
        try {
            val fresh = tokenRequest(
                http, server,
                mapOf("grant_type" to "refresh_token", "client_id" to clientId, "refresh_token" to current.refreshToken),
            )
            tokens = fresh
            onTokens(fresh)
            fresh.accessToken
        } catch (e: ApiException.Http) {
            if (e.status == 400 || e.status == 401) {
                tokens = null
                onTokens(null)
                throw ApiException.Unauthorized()
            }
            throw e
        }
    }

    private suspend fun send(build: (String) -> Request): Response {
        var forced = false
        while (true) {
            val token = accessToken(forced)
            val request = build(token).newBuilder()
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/json")
                .header("Accept-Language", language)
                .build()
            try {
                return check(http.execute(request))
            } catch (e: ApiException.Unauthorized) {
                if (forced) throw e
                forced = true
            } catch (e: ApiException.Http) {
                if (e.isTermsRequired) onTermsRequired?.invoke()
                throw e
            }
        }
    }

    private suspend fun json(method: String, path: String, body: JsonElement? = null, query: Map<String, String> = emptyMap()): JsonElement? {
        val response = send { _ ->
            Request.Builder().url(url(path, query)).method(method, body?.toString()?.toRequestBody(JSON_TYPE)
                ?: if (method == "GET" || method == "DELETE") null else "{}".toRequestBody(JSON_TYPE)).build()
        }
        val text = response.text()
        return if (text.isBlank()) null else decoding { AppJson.parseToJsonElement(text) }
    }

    private suspend fun <T> get(path: String, serializer: KSerializer<T>, query: Map<String, String> = emptyMap()): T {
        val element = json("GET", path, query = query)
        return decoding { AppJson.decodeFromJsonElement(serializer, element!!) }
    }

    /** La respuesta en `data` o, si no la envuelve, tal cual. */
    private fun unwrap(element: JsonElement?): JsonObject =
        ((element as? JsonObject)?.get("data") as? JsonObject) ?: (element as? JsonObject) ?: JsonObject(emptyMap())

    private fun page(element: JsonElement?): List<JsonObject> =
        decoding { ((element as? JsonObject)?.get("data") ?: element)?.jsonArray?.map { it.jsonObject } } ?: emptyList()

    // ---- Sincronización ----
    suspend fun bootstrap(): Bootstrap = get("sync/bootstrap", Bootstrap.serializer())
    suspend fun bootstrapBoard(boardId: String): BoardBootstrap = get("sync/bootstrap/boards/$boardId", BoardBootstrap.serializer())
    suspend fun delta(cursor: Long): Delta = get("sync", Delta.serializer(), mapOf("cursor" to cursor.toString(), "limit" to "500"))
    suspend fun ops(ops: List<WireOp>): OpsResponse {
        val body = buildJsonObject { put("ops", AppJson.encodeToJsonElement(ListSerializer(WireOp.serializer()), ops)) }
        val element = json("POST", "sync/ops", body)
        return decoding { AppJson.decodeFromJsonElement(OpsResponse.serializer(), element!!) }
    }

    // ---- Lecturas bajo demanda ----
    suspend fun comments(cardId: String): List<JsonObject> = page(json("GET", "cards/$cardId/comments"))
    suspend fun card(cardId: String): JsonObject = unwrap(json("GET", "cards/$cardId"))
    /** Versiones anteriores de la descripción, de la más reciente a la más antigua (docs/personalizacion.md). */
    suspend fun descriptionVersions(cardId: String): List<DescriptionVersion> =
        page(json("GET", "cards/$cardId/description-versions")).mapNotNull { runCatching { AppJson.decodeFromJsonElement(DescriptionVersion.serializer(), it) }.getOrNull() }
    suspend fun cardActivity(cardId: String): List<Activity> =
        page(json("GET", "cards/$cardId/activity")).mapNotNull { runCatching { AppJson.decodeFromJsonElement(Activity.serializer(), it) }.getOrNull() }
    suspend fun notifications(): List<JsonObject> = page(json("GET", "notifications"))
    suspend fun readNotification(id: String?) {
        json("POST", if (id == null) "notifications/read" else "notifications/$id/read")
    }
    /** Descarta (borra) un aviso o todos los de la cuenta (`null`). */
    suspend fun dismissNotification(id: String?) {
        json("DELETE", if (id == null) "notifications" else "notifications/$id")
    }
    suspend fun archived(boardId: String, what: String): List<JsonObject> = page(json("GET", "boards/$boardId/archived-$what"))

    // ---- Cuenta y sesiones ----
    suspend fun me(): JsonObject = unwrap(json("GET", "me"))
    suspend fun updateMe(changes: JsonObject): JsonObject = unwrap(json("PATCH", "me", changes))
    suspend fun devices(): List<Device> =
        page(json("GET", "me/devices")).map { AppJson.decodeFromJsonElement(Device.serializer(), it) }
    suspend fun revokeDevice(id: String) { json("DELETE", "me/devices/$id") }
    suspend fun registerDevice(name: String) {
        json("PUT", "me/devices/current", buildJsonObject { put("name", name); put("platform", "android") })
    }
    /** Cierra la sesión de este dispositivo en el servidor (revoca sus tokens). */
    suspend fun logout() {
        try {
            json("DELETE", "me/devices/current")
        } finally {
            tokens = null
        }
    }

    // ---- Moderación (docs/moderacion.md): términos de uso, bloqueos y denuncias ----

    /** Acepta los términos de uso vigentes ([version], la de `/config`); devuelve la cuenta. */
    suspend fun acceptTerms(version: String): JsonObject = unwrap(json("POST", "me/terms", buildJsonObject { put("version", version) }))

    /** Personas bloqueadas por la cuenta. */
    suspend fun blocks(): List<UserSummary> =
        page(json("GET", "me/blocks")).map { decoding { AppJson.decodeFromJsonElement(UserSummary.serializer(), it) } }

    /** Bloquea a una persona (no pasa nada si ya lo estaba); la devuelve. */
    suspend fun block(userId: String): UserSummary {
        require(isApiId(userId)) { "Identificador no válido" }
        val data = unwrap(json("PUT", "me/blocks/$userId"))
        return decoding { AppJson.decodeFromJsonElement(UserSummary.serializer(), data) }
    }

    suspend fun unblock(userId: String) {
        require(isApiId(userId)) { "Identificador no válido" }
        json("DELETE", "me/blocks/$userId")
    }

    /** Denuncia una tarjeta, un comentario, un adjunto, un tablero o a una persona ante quien administra el servidor. */
    suspend fun report(subject: ReportSubject, reason: ReportReason, details: String?) {
        require(isApiId(subject.id)) { "Identificador no válido" }
        json("POST", "reports", buildJsonObject {
            put("subject_type", subject.type.wire)
            put("subject_id", subject.id)
            put("reason", reason.wire)
            details?.let { put("details", it) }
        })
    }

    // ---- Operaciones que necesitan conexión (REST) ----
    suspend fun createWorkspace(name: String): JsonObject = unwrap(json("POST", "workspaces", buildJsonObject { put("name", name) }))
    /**
     * Crea un tablero en blanco o, con [source] (tablero de partida y si se copian sus
     * tarjetas), a partir de una plantilla o de otro tablero. Sin [background] se conserva el
     * del tablero de partida (docs/personalizacion.md).
     */
    suspend fun createBoard(
        workspaceId: String,
        name: String,
        background: String?,
        source: Pair<String, Boolean>? = null,
        template: String? = null,
    ): JsonObject = unwrap(
        json("POST", "boards", buildJsonObject {
            put("workspace_id", workspaceId); put("name", name)
            background?.let { put("background", buildJsonObject { put("type", "color"); put("value", it) }) }
            source?.let { (boardId, keepCards) -> put("source_board_id", boardId); put("keep_cards", keepCards) }
            // Plantilla incluida: sin fondo propio, el tablero estrena la ilustración de la plantilla
            template?.let { put("template", it) }
        }),
    )

    /** Plantillas de tablero incluidas, en el idioma de la cuenta (docs/personalizacion.md#plantillas-incluidas). */
    suspend fun boardTemplates(): List<BoardTemplate> =
        page(json("GET", "board-templates")).map { AppJson.decodeFromJsonElement(BoardTemplate.serializer(), it) }
    suspend fun updateBoard(boardId: String, changes: JsonObject): JsonObject = unwrap(json("PATCH", "boards/$boardId", changes))
    /**
     * Añade al tablero, como miembro, a alguien de su espacio de trabajo (quien puede invitar).
     * La API devuelve los datos de la persona con su rol al mismo nivel.
     */
    suspend fun addBoardMember(boardId: String, userId: String): BoardMember {
        require(isApiId(boardId) && isApiId(userId)) { "Identificador no válido" }
        val body = buildJsonObject { put("user_id", userId); put("role", "member") }
        return boardMember(boardId, unwrap(json("POST", "boards/$boardId/members", body)))
    }

    /**
     * Invita a un tablero por correo o por nombre de usuario: la persona recibe un enlace para
     * unirse, válido 7 días, y un aviso si ya tiene cuenta. Si es del espacio de trabajo y se
     * invita por su nombre de usuario, entra directamente: entonces la devuelve.
     */
    suspend fun inviteToBoard(boardId: String, invitee: Invitee, role: String): BoardMember? {
        require(isApiId(boardId)) { "Identificador no válido" }
        val body = buildJsonObject {
            when (invitee) {
                is Invitee.Email -> put("email", invitee.address)
                is Invitee.Username -> put("username", invitee.name)
            }
            put("role", role)
        }
        val member = unwrap(json("POST", "boards/$boardId/invitations", body))["member"] as? JsonObject
        return member?.let { boardMember(boardId, it) }
    }

    /** Acepta o rechaza una invitación propia. Al aceptar la de un tablero, devuelve su id. */
    suspend fun answerInvitation(id: String, accept: Boolean): String? {
        require(isApiId(id)) { "Identificador no válido" }
        val result = unwrap(json("POST", "invitations/$id/${if (accept) "accept" else "decline"}"))
        return result["id"]?.jsonPrimitive?.contentOrNull?.takeIf { result["type"]?.jsonPrimitive?.contentOrNull == "board" }
    }

    suspend fun deleteBoard(boardId: String, name: String) {
        json("DELETE", "boards/$boardId", buildJsonObject { put("confirm", name) })
    }
    /** Borra el espacio de trabajo y sus tableros; `confirm` es su nombre, como en la web. Solo sus administradores. */
    suspend fun deleteWorkspace(workspaceId: String, name: String) {
        json("DELETE", "workspaces/$workspaceId", buildJsonObject { put("confirm", name) })
    }
    suspend fun deleteAttachment(id: String) { json("DELETE", "attachments/$id") }

    // ---- Papelera y exportación de tableros (docs/personalizacion.md) ----

    /** Tableros borrados del espacio que la cuenta puede restaurar (los más recientes primero). */
    suspend fun deletedBoards(workspaceId: String): List<DeletedBoard> =
        page(json("GET", "workspaces/$workspaceId/deleted-boards")).map { AppJson.decodeFromJsonElement(DeletedBoard.serializer(), it) }

    /** Devuelve un tablero borrado; quienes tenían acceso lo reciben por la sincronización. */
    suspend fun restoreBoard(boardId: String): JsonObject = unwrap(json("POST", "boards/$boardId/restore"))

    /**
     * Papelera de tarjetas de un tablero (docs/personalizacion.md#papelera-de-tarjetas), para quien
     * puede editarlo: una página, las más recientes primero.
     */
    suspend fun deletedCards(boardId: String, cursor: String? = null): DeletedCardsPage {
        val body = json("GET", "boards/$boardId/deleted-cards", query = cursor?.let { mapOf("cursor" to it) } ?: emptyMap()) as? JsonObject
        val cards = page(body).map { AppJson.decodeFromJsonElement(DeletedCard.serializer(), it) }
        val next = (body?.get("next_cursor") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }
        return DeletedCardsPage(cards, next)
    }

    /** Devuelve una tarjeta borrada (la tarjeta); lo que cuelga de ella llega por la sincronización. */
    suspend fun restoreCard(cardId: String): JsonObject {
        require(isApiId(cardId)) { "Identificador no válido" }
        return unwrap(json("POST", "cards/$cardId/restore"))
    }

    /**
     * Exporta el tablero (`json` o `csv`) directamente a [out], por trozos: un tablero grande no
     * se carga entero en memoria.
     */
    suspend fun exportBoard(boardId: String, format: String, out: OutputStream) {
        require(format == "json" || format == "csv") { "Formato no válido" }
        val response = send { _ -> Request.Builder().url(url("boards/$boardId/export", mapOf("format" to format))).build() }
        withContext(Dispatchers.IO) {
            try {
                response.use { it.body.byteStream().copyTo(out) }
            } catch (e: IOException) {
                throw ApiException.Network(e)
            }
        }
    }

    /**
     * Pone una imagen de fondo (docs/personalizacion.md#fondos-de-tablero): el servidor la
     * recodifica y devuelve el tablero con el fondo nuevo.
     */
    suspend fun uploadBackground(boardId: String, fileName: String, bytes: ByteArray, mime: String): JsonObject {
        val response = send { _ ->
            val form = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("image", fileName, bytes.toRequestBody(mime.toMediaTypeOrNull() ?: BINARY_TYPE))
                .build()
            Request.Builder().url(url("boards/$boardId/background")).post(form).build()
        }
        val text = response.text()
        return unwrap(decoding { AppJson.parseToJsonElement(text) })
    }

    /** Descarga la miniatura de la portada de imagen de una tarjeta con el token de la sesión. */
    suspend fun coverImage(cardId: String, attachmentId: String): ByteArray = image("cards/$cardId/cover/$attachmentId")

    /**
     * Miniatura de una imagen adjunta para mostrarla dentro del texto de su tarjeta
     * (docs/personalizacion.md#imágenes-en-el-texto), con el token de la sesión.
     */
    suspend fun cardImage(cardId: String, attachmentId: String): ByteArray = image("cards/$cardId/images/$attachmentId")

    private suspend fun image(path: String): ByteArray {
        val response = send { _ -> Request.Builder().url(url(path)).build() }
        // Lee como mucho el límite: una miniatura de Aediles ocupa mucho menos
        return response.imageBytes()
    }

    /**
     * Descarga un adjunto con su URL firmada, sin el token. Dura 5 minutos: si ya ha caducado (la
     * tarjeta lleva un rato abierta), pide otra.
     */
    suspend fun downloadAttachment(attachment: Attachment, target: File) {
        try {
            downloadSigned(attachment.downloadUrl, target)
        } catch (e: ApiException.Http) {
            if (e.status != 403) throw e
            val current = card(attachment.cardId)["attachments"]?.jsonArray.orEmpty()
                .map { AppJson.decodeFromJsonElement(Attachment.serializer(), it) }
                .firstOrNull { it.id == attachment.id }
            downloadSigned(current?.downloadUrl, target)
        }
    }

    private suspend fun downloadSigned(signed: String?, target: File) {
        val url = signed?.toHttpUrlOrNull()
        // Solo del propio servidor
        if (url == null || url.scheme != server.scheme || url.host != server.host || url.port != server.port) {
            throw ApiException.Http(404, "not found", fromApi = false)
        }
        val response = check(http.execute(Request.Builder().url(url).build()))
        withContext(Dispatchers.IO) {
            try {
                response.use { it.body.byteStream().use { input -> target.outputStream().use { output -> input.copyTo(output) } } }
            } catch (e: IOException) {
                target.delete()
                throw ApiException.Network(e)
            }
        }
    }

    /** Descarga la imagen de fondo (o su miniatura) con el token de la sesión. */
    suspend fun backgroundImage(boardId: String, name: String, thumbnail: Boolean): ByteArray {
        val query = if (thumbnail) mapOf("size" to "thumbnail") else emptyMap()
        val response = send { _ -> Request.Builder().url(url("boards/$boardId/background/$name", query)).build() }
        // Lee como mucho el límite: si queda más, no es una imagen de fondo de Aediles
        return response.imageBytes()
    }

    /**
     * Sube un adjunto (fichero o enlace). La clave de idempotencia evita duplicados al reintentar.
     * [inline]: una imagen que se sube para verla dentro del texto (docs/personalizacion.md#imágenes-en-el-texto),
     * que no pasa a ser la portada aunque sea la primera de la tarjeta.
     */
    suspend fun uploadAttachment(
        cardId: String,
        file: Triple<String, ByteArray, String>?,
        link: Pair<String, String>?,
        key: String,
        inline: Boolean = false,
    ): JsonObject {
        val response = send { _ ->
            val form = MultipartBody.Builder().setType(MultipartBody.FORM)
            // El tipo lo dice la aplicación de la que viene el fichero: si no es un tipo MIME, va como binario
            file?.let { (name, bytes, mime) -> form.addFormDataPart("file", name, bytes.toRequestBody(mime.toMediaTypeOrNull() ?: BINARY_TYPE)) }
            if (inline) form.addFormDataPart("inline", "1")
            link?.let { (name, url) -> form.addFormDataPart("url", url); if (name.isNotBlank()) form.addFormDataPart("name", name) }
            Request.Builder().url(url("cards/$cardId/attachments")).post(form.build() as RequestBody).header("Idempotency-Key", key).build()
        }
        val text = response.text()
        return unwrap(decoding { AppJson.parseToJsonElement(text) })
    }

    // ---- Automatizaciones (docs/automatizaciones.md): se ven, se activan y se borran ----

    suspend fun automations(boardId: String): List<Automation> =
        page(json("GET", "boards/$boardId/automations")).map { AppJson.decodeFromJsonElement(Automation.serializer(), it) }
    suspend fun setAutomationEnabled(id: String, enabled: Boolean): Automation =
        AppJson.decodeFromJsonElement(Automation.serializer(), unwrap(json("PATCH", "automations/$id", buildJsonObject { put("enabled", enabled) })))
    suspend fun deleteAutomation(id: String) { json("DELETE", "automations/$id") }
    suspend fun automationRuns(id: String): List<AutomationRun> =
        page(json("GET", "automations/$id/runs")).map { AppJson.decodeFromJsonElement(AutomationRun.serializer(), it) }

    /**
     * Pulsa un botón (docs/automatizaciones.md#botones): el de tarjeta, sobre [cardId]; el de
     * tablero, sobre las tarjetas de su lista. Devuelve en cuántas tarjetas se ha ejecutado.
     */
    suspend fun pressAutomation(id: String, cardId: String?): Int {
        val body = buildJsonObject { cardId?.let { put("card_id", it) } }
        return (json("POST", "automations/$id/press", body) as? JsonObject)?.get("runs")?.jsonPrimitive?.intOrNull ?: 0
    }

    // ---- Presencia (docs/sincronizacion.md#presencia) ----

    /** Avisa de que se ve el tablero (y la tarjeta); devuelve quién más lo ve y cada cuánto avisar. */
    suspend fun presence(boardId: String, cardId: String?, editing: String?): Pair<List<PresenceViewer>, Int> {
        val body = buildJsonObject {
            put("card_id", cardId)
            put("editing", editing)
        }
        val response = json("POST", "boards/$boardId/presence", body) as? JsonObject
        val viewers = page(response).map { AppJson.decodeFromJsonElement(PresenceViewer.serializer(), it) }
        return viewers to (response?.get("heartbeat")?.jsonPrimitive?.intOrNull ?: 25)
    }

    suspend fun leavePresence(boardId: String) { json("DELETE", "boards/$boardId/presence") }

    // ---- Galería de fondos (docs/personalizacion.md#galería-de-fondos) ----

    /** Estadísticas del tablero (docs/personalizacion.md#estadísticas). */
    suspend fun boardStats(boardId: String): BoardStats =
        AppJson.decodeFromJsonElement(BoardStats.serializer(), unwrap(json("GET", "boards/$boardId/stats")))

    suspend fun gallery(): List<GalleryBackground> =
        page(json("GET", "board-backgrounds/gallery")).map { AppJson.decodeFromJsonElement(GalleryBackground.serializer(), it) }

    /** Pone de fondo una ilustración de la galería; devuelve el tablero con el fondo nuevo. */
    suspend fun setGalleryBackground(boardId: String, id: String): JsonObject =
        unwrap(json("POST", "boards/$boardId/background", buildJsonObject { put("gallery", id) }))

    /** Guarda la lista entera de búsquedas (docs/busqueda.md#búsquedas-guardadas); devuelve la cuenta. */
    suspend fun saveSearches(searches: List<SavedSearch>): JsonObject =
        unwrap(json("PATCH", "me", buildJsonObject { put("saved_searches", AppJson.encodeToJsonElement(ListSerializer(SavedSearch.serializer()), searches)) }))

    // ---- Importación de tableros: Trello, Aediles o CSV (docs/importacion.md) ----

    /**
     * Sube el fichero (exportación JSON de Trello o de Aediles, o un CSV), comprimido con gzip
     * para que pase por los proxies con límite de tamaño (docs/importacion.md), y devuelve el
     * resumen para confirmar. El servidor reconoce el formato por el contenido; del nombre
     * ([fileName]) solo toma, en un CSV, el del tablero. Si ya viene comprimido no se vuelve a
     * comprimir.
     */
    suspend fun uploadImport(workspaceId: String, bytes: ByteArray, fileName: String = "trello.json"): ImportJob {
        val compressed = if (isGzip(bytes)) bytes else withContext(Dispatchers.Default) { gzip(bytes) }
        val name = uploadName(fileName)
        val response = send { _ ->
            val form = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("file", name, compressed.toRequestBody(GZIP_TYPE))
                .build()
            Request.Builder().url(url("workspaces/$workspaceId/imports")).post(form).build()
        }
        val text = response.text()
        return decoding { importJob(AppJson.parseToJsonElement(text)) }
    }

    /** Confirma la importación con el nombre, la asignación de miembros y las opciones. */
    suspend fun startImport(id: String, body: JsonObject): ImportJob = importJob(json("POST", "imports/$id/start", body))
    suspend fun importStatus(id: String): ImportJob = importJob(json("GET", "imports/$id"))
    suspend fun discardImport(id: String) { json("DELETE", "imports/$id") }

    private fun importJob(element: JsonElement?): ImportJob = decoding { AppJson.decodeFromJsonElement(ImportJob.serializer(), unwrap(element)) }

    /** Firma de la suscripción al canal privado del usuario (`POST /broadcasting/auth`). */
    suspend fun broadcastingAuth(socketId: String, channel: String): String {
        val response = send { _ ->
            Request.Builder().url(server.resolve("broadcasting/auth")!!)
                .post(buildJsonObject { put("socket_id", socketId); put("channel_name", channel) }.toString().toRequestBody(JSON_TYPE))
                .build()
        }
        val text = response.text()
        return decoding { AppJson.parseToJsonElement(text).jsonObject["auth"]?.jsonPrimitive?.content }
            ?: throw ApiException.Http(0, "missing channel signature")
    }
}
