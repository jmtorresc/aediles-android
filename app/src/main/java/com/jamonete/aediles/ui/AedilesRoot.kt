package com.jamonete.aediles.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jamonete.aediles.AppGraph
import com.jamonete.aediles.R
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.ui.common.EmptyState
import com.jamonete.aediles.ui.login.LoginScreen
import com.jamonete.aediles.ui.terms.TermsScreen
import com.jamonete.aediles.ui.theme.AedilesTheme

val LocalSnackbar = staticCompositionLocalOf { SnackbarHostState() }

@Composable
fun AedilesRoot(graph: AppGraph, incoming: MainActivity.Incoming?, onIncomingHandled: () -> Unit, onUnlock: () -> Unit) {
    val state by graph.state.collectAsStateWithLifecycle()
    val locked by graph.appLock.locked.collectAsStateWithLifecycle()
    // Mientras está bloqueada no se compone nada de la sesión; su estado (navegación, tarjeta
    // abierta…) se guarda y vuelve al desbloquear
    val saved = rememberSaveableStateHolder()
    val session = (state as? AppGraph.State.Ready)?.session
    val revision = session?.revision?.collectAsStateWithLifecycle()?.value
    val theme = remember(session, revision) { session?.me?.theme ?: "system" }
    val termsPending = session?.termsPending?.collectAsStateWithLifecycle()?.value == true
    AedilesTheme(theme) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            CompositionLocalProvider(LocalSnackbar provides remember { SnackbarHostState() }) {
                when (val current = state) {
                    AppGraph.State.Loading -> Box(Modifier.fillMaxSize())
                    is AppGraph.State.SignedOut -> LoginScreen(graph, current.reason)
                    is AppGraph.State.Failed -> FailedScreen(graph, current.message)
                    is AppGraph.State.Ready -> when {
                        locked -> LockScreen(onUnlock)
                        // Sin aceptar los términos de uso vigentes no se entra (docs/moderacion.md); lo que
                        // se estuviera haciendo se guarda y vuelve al aceptarlos
                        termsPending -> TermsScreen(current.session, onSignOut = graph::signOut)
                        else -> saved.SaveableStateProvider("main") { MainScreen(graph, current.session, incoming, onIncomingHandled) }
                    }
                }
            }
        }
    }
}

@Composable
private fun FailedScreen(graph: AppGraph, message: String?) {
    EmptyState(
        icon = Icons.Outlined.CloudOff,
        title = stringResource(R.string.could_not_connect),
        description = stringResource(R.string.first_time_needs_connection) + (message?.let { "\n\n$it" } ?: ""),
    ) {
        Button(onClick = graph::retry) { Text(stringResource(R.string.try_again)) }
        OutlinedButton(onClick = graph::signOut) { Text(stringResource(R.string.sign_out)) }
    }
}

/** Aediles bloqueada (AppLock): nada de la sesión a la vista hasta desbloquearla. */
@Composable
private fun LockScreen(onUnlock: () -> Unit) {
    val activity = LocalActivity.current
    // Atrás no lleva a nada de lo de debajo: sale de la aplicación
    BackHandler { activity?.moveTaskToBack(true) }
    EmptyState(
        icon = Icons.Outlined.Lock,
        title = stringResource(R.string.locked_title),
        description = stringResource(R.string.locked_description),
    ) {
        Button(onClick = onUnlock) { Text(stringResource(R.string.unlock)) }
    }
}

/** Ámbito para recordar la sesión en las pantallas (sus datos cambian con [Session.revision]). */
@Composable
fun Session.rememberRevision(): Long = revision.collectAsStateWithLifecycle().value
