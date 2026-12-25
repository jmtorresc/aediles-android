package com.jamonete.aediles.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.net.toUri
import com.jamonete.aediles.R
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.ResponseTypeValues
import okhttp3.HttpUrl
import okhttp3.OkHttpClient

/**
 * Inicio de sesión con OAuth 2 (Authorization Code + PKCE S256) en una pestaña personalizada
 * del navegador (AppAuth). La aplicación nunca ve la contraseña. La redirección vuelve por el
 * esquema propio `com.jamonete.aediles:/oauth/callback`, protegido por PKCE y por `state`.
 */
class Auth(private val context: Context, private val http: OkHttpClient) {
    private val service = AuthorizationService(context)

    data class Pending(val server: HttpUrl, val clientId: String, val request: AuthorizationRequest)

    /** Prepara la autorización: obtiene el cliente público del servidor y construye la petición. */
    suspend fun prepare(server: HttpUrl, language: String, register: Boolean): Pending {
        val config = serverConfig(http, server)
        val clientId = config.oauthClients.android ?: throw ApiException.Http(0, context.getString(R.string.login_not_supported))
        val configuration = AuthorizationServiceConfiguration(
            server.resolve("oauth/authorize").toString().toUri(),
            server.resolve("oauth/token").toString().toUri(),
        )
        val request = AuthorizationRequest.Builder(configuration, clientId, ResponseTypeValues.CODE, REDIRECT_URI.toUri())
            .setUiLocales(language)
            .apply { if (register) setPrompt("create") }
            .build()
        return Pending(server, clientId, request)
    }

    fun intent(pending: Pending): Intent {
        // Solo en depuración y qa (nunca en publicación): permite completar el inicio de sesión en pruebas automáticas
        if (com.jamonete.aediles.BuildConfig.LOG_AUTH_URL) android.util.Log.d("AedilesAuth", "authorize ${pending.request.toUri()}")
        return service.getAuthorizationRequestIntent(pending.request)
    }

    /** Canjea el código por los tokens (con OkHttp: admite el servidor de desarrollo sin TLS). */
    suspend fun exchange(pending: Pending, response: AuthorizationResponse): Tokens {
        val code = response.authorizationCode ?: throw ApiException.Http(0, "missing code")
        return tokenRequest(
            http, pending.server,
            mapOf(
                "grant_type" to "authorization_code",
                "client_id" to pending.clientId,
                "code" to code,
                "redirect_uri" to REDIRECT_URI,
                "code_verifier" to (pending.request.codeVerifier ?: ""),
                "device_name" to deviceName(),
            ),
        )
    }

    fun dispose() = service.dispose()

    /** Nombre de este dispositivo en la lista de sesiones abiertas. */
    fun deviceName(): String = context.getString(R.string.device_name, "${Build.MANUFACTURER} ${Build.MODEL}".trim())

    companion object {
        const val REDIRECT_URI = "com.jamonete.aediles:/oauth/callback"
    }
}
