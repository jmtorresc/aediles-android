package com.jamonete.aediles.ui.login

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jamonete.aediles.AppGraph
import com.jamonete.aediles.BuildConfig
import com.jamonete.aediles.R
import com.jamonete.aediles.data.ApiException
import com.jamonete.aediles.data.Auth
import com.jamonete.aediles.data.StoredSession
import com.jamonete.aediles.data.normalizeServer
import com.jamonete.aediles.data.serverConfig
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import okhttp3.HttpUrl.Companion.toHttpUrl

/** Bienvenida e inicio de sesión: dirección del servidor y OAuth en una pestaña del navegador. */
@Composable
fun LoginScreen(graph: AppGraph, reason: AppGraph.Reason?) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val auth = remember { Auth(context, graph.http) }
    // AppAuth enlaza el servicio de pestañas del navegador: se suelta al salir de esta pantalla
    DisposableEffect(auth) { onDispose { auth.dispose() } }
    var server by rememberSaveable { mutableStateOf("") }
    var busy by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    // Petición pendiente (con el verificador PKCE), conservada si Android recrea la actividad
    var pendingRequest by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingServer by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingClient by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        if (server.isEmpty()) server = graph.settings.server() ?: BuildConfig.DEFAULT_SERVER
    }
    LaunchedEffect(reason) {
        if (reason == AppGraph.Reason.Expired) error = resources.getString(R.string.session_ended)
    }
    // Si el servidor no admite altas, no se ofrece «Crear una cuenta» (se mira al escribirlo)
    var registrationClosed by remember { mutableStateOf(false) }
    LaunchedEffect(server) {
        registrationClosed = false
        val url = normalizeServer(server) ?: return@LaunchedEffect
        delay(600)
        registrationClosed = runCatching { serverConfig(graph.http, url).registrationClosed }.getOrDefault(false)
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        val request = pendingRequest?.let { AuthorizationRequest.jsonDeserialize(it) }
        val response = data?.let { AuthorizationResponse.fromIntent(it) }
        val failure = data?.let { AuthorizationException.fromIntent(it) }
        val serverUrl = pendingServer
        val clientId = pendingClient
        pendingRequest = null
        if (result.resultCode != Activity.RESULT_OK || response == null || request == null || serverUrl == null || clientId == null) {
            busy = false
            error = when {
                failure?.error == "access_denied" -> resources.getString(R.string.sign_in_cancelled)
                failure != null && failure.type != AuthorizationException.TYPE_GENERAL_ERROR ->
                    resources.getString(R.string.sign_in_failed, failure.errorDescription ?: failure.error ?: "")
                else -> null
            }
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            try {
                val pending = Auth.Pending(serverUrl.toHttpUrl(), clientId, request)
                val tokens = auth.exchange(pending, response)
                graph.settings.setServer(serverUrl)
                graph.signedIn(StoredSession(serverUrl, clientId, tokens))
            } catch (e: ApiException) {
                busy = false
                error = resources.getString(R.string.sign_in_failed, e.message ?: "")
            }
        }
    }

    fun start(register: Boolean) {
        error = null
        val url = normalizeServer(server)
        if (url == null) {
            error = resources.getString(R.string.invalid_server)
            return
        }
        busy = true
        scope.launch {
            try {
                val pending = auth.prepare(url, graph.language(), register)
                pendingRequest = pending.request.jsonSerializeString()
                pendingServer = url.toString()
                pendingClient = pending.clientId
                launcher.launch(auth.intent(pending))
            } catch (e: ApiException) {
                busy = false
                error = if (e.isTransient) resources.getString(R.string.server_unreachable) else e.message ?: resources.getString(R.string.not_an_aediles_server)
            } catch (e: Exception) {
                busy = false
                error = resources.getString(R.string.sign_in_failed, e.message ?: "")
            }
        }
    }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(painterResource(R.mipmap.ic_launcher_foreground), contentDescription = null, modifier = Modifier.size(160.dp))
        Text(stringResource(R.string.welcome_title), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.size(8.dp))
        Text(
            stringResource(R.string.welcome_description),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.size(32.dp))
        Column(Modifier.widthIn(max = 420.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = server,
                onValueChange = { server = it; error = null },
                label = { Text(stringResource(R.string.server_address)) },
                supportingText = { Text(error ?: stringResource(R.string.server_address_help)) },
                isError = error != null,
                singleLine = true,
                enabled = !busy,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { start(false) }),
                modifier = Modifier.fillMaxWidth(),
            )
            if (busy) {
                CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                Text(
                    stringResource(R.string.continue_in_browser),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(onClick = { busy = false; pendingRequest = null }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.cancel))
                }
            } else {
                Button(onClick = { start(false) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.sign_in)) }
                if (registrationClosed) {
                    Text(
                        stringResource(R.string.registration_closed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    OutlinedButton(onClick = { start(true) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.create_account)) }
                }
            }
        }
    }
}
