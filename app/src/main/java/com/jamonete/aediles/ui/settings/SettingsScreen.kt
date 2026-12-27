package com.jamonete.aediles.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as SystemSettings
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jamonete.aediles.AppGraph
import com.jamonete.aediles.BuildConfig
import com.jamonete.aediles.R
import com.jamonete.aediles.core.AppJson
import com.jamonete.aediles.core.Device
import com.jamonete.aediles.core.Me
import com.jamonete.aediles.data.ApiException
import com.jamonete.aediles.data.Session
import com.jamonete.aediles.ui.LocalActions
import com.jamonete.aediles.ui.LocalSnackbar
import com.jamonete.aediles.ui.common.ConfirmDialog
import com.jamonete.aediles.ui.common.SectionHeader
import com.jamonete.aediles.ui.common.TextDialog
import com.jamonete.aediles.ui.common.UserAvatar
import com.jamonete.aediles.ui.common.readableWidth
import com.jamonete.aediles.ui.common.relativeTime
import com.jamonete.aediles.ui.moderation.BlockedPeopleDialog
import com.jamonete.aediles.ui.moderation.openWebPage
import com.jamonete.aediles.ui.rememberRevision
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Ajustes: cuenta, apariencia, avisos, idioma, sesiones abiertas y «Acerca de». */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(graph: AppGraph, session: Session, onLicenses: () -> Unit, onBack: () -> Unit) {
    val revision = session.rememberRevision()
    val me = remember(revision) { session.me } ?: return
    val context = LocalContext.current
    val resources = LocalResources.current
    val actions = LocalActions.current
    val scope = rememberCoroutineScope()
    val deviceNotifications by graph.settings.notifications.collectAsStateWithLifecycle(true)
    val tintBoards by graph.settings.tintBoards.collectAsStateWithLifecycle(false)
    val listTabs by graph.settings.listTabs.collectAsStateWithLifecycle(true)
    val lockEnabled by graph.appLock.enabled.collectAsStateWithLifecycle()
    val lockAvailable = remember { graph.appLock.available() }
    val config by session.configState.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var signingOut by rememberSaveable { mutableStateOf(false) }
    var whatsNew by rememberSaveable { mutableStateOf(false) }
    var blockedPeople by rememberSaveable { mutableStateOf(false) }
    var devices by remember { mutableStateOf<List<Device>?>(null) }
    var devicesFailed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        try {
            devices = session.api.devices()
        } catch (_: ApiException) {
            devicesFailed = true
        }
    }

    /** Guarda cambios del perfil en el servidor (necesita conexión). */
    fun update(field: String, value: JsonElement) {
        scope.launch {
            try {
                val updated = session.api.updateMe(JsonObject(mapOf(field to value)))
                session.apply { setMe(AppJson.decodeFromJsonElement(Me.serializer(), updated)) }
            } catch (e: ApiException) {
                actions.showMessage(if (e.isTransient) resources.getString(R.string.needs_connection) else e.message ?: "", null)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                title = { Text(stringResource(R.string.settings)) },
            )
        },
        snackbarHost = { SnackbarHost(LocalSnackbar.current) },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize().readableWidth()) {
            item {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    UserAvatar(me.summary(), size = 64.dp, decorative = true)
                    Column(Modifier.padding(start = 16.dp)) {
                        Text(me.name, style = MaterialTheme.typography.titleLarge)
                        Text(me.email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item { SectionHeader(stringResource(R.string.profile)) }
            item { Setting(stringResource(R.string.name), me.name) { editing = "name" } }
            item { Setting(stringResource(R.string.username), "@" + me.username) { editing = "username" } }
            item { Setting(stringResource(R.string.about_you), me.bio?.takeIf { it.isNotBlank() } ?: stringResource(R.string.not_set)) { editing = "bio" } }
            session.config?.accountUrl?.let { url ->
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.password_security)) },
                        supportingContent = { Text(stringResource(R.string.password_security_description)) },
                        trailingContent = { Icon(Icons.AutoMirrored.Filled.OpenInNew, null) },
                        modifier = Modifier.clickable { CustomTabsIntent.Builder().build().launchUrl(context, url.toUri()) },
                    )
                }
                // En la web, con la contraseña (Google Play exige poder pedirlo desde la aplicación):
                // borrar los datos sin cerrar la cuenta, o eliminarla entera
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.erase_data), color = MaterialTheme.colorScheme.error) },
                        supportingContent = { Text(stringResource(R.string.erase_data_description)) },
                        trailingContent = { Icon(Icons.AutoMirrored.Filled.OpenInNew, null) },
                        modifier = Modifier.clickable {
                            CustomTabsIntent.Builder().build().launchUrl(context, "$url#borrar-datos".toUri())
                        },
                    )
                }
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.delete_account), color = MaterialTheme.colorScheme.error) },
                        supportingContent = { Text(stringResource(R.string.delete_account_description)) },
                        trailingContent = { Icon(Icons.AutoMirrored.Filled.OpenInNew, null) },
                        modifier = Modifier.clickable {
                            CustomTabsIntent.Builder().build().launchUrl(context, "$url#eliminar-cuenta".toUri())
                        },
                    )
                }
            }

            item { SectionHeader(stringResource(R.string.appearance)) }
            val themes = listOf("system" to R.string.theme_system, "light" to R.string.theme_light, "dark" to R.string.theme_dark)
            themes.forEach { (value, label) ->
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(label)) },
                        leadingContent = { RadioButton(selected = me.theme == value, onClick = null) },
                        modifier = Modifier.selectable(selected = me.theme == value, role = Role.RadioButton) {
                            session.apply { setMe(me.copy(theme = value)) }
                            update("theme", JsonPrimitive(value))
                        },
                    )
                }
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.label_names)) },
                    supportingContent = { Text(stringResource(R.string.label_names_description)) },
                    trailingContent = { Switch(checked = me.colorblindMode, onCheckedChange = null) },
                    modifier = Modifier.toggleable(value = me.colorblindMode, role = Role.Switch) { update("colorblind_mode", JsonPrimitive(it)) },
                )
            }
            item {
                // Del dispositivo, no de la cuenta: como la ventana teñida del escritorio
                ListItem(
                    headlineContent = { Text(stringResource(R.string.tint_boards)) },
                    supportingContent = { Text(stringResource(R.string.tint_boards_description)) },
                    trailingContent = { Switch(checked = tintBoards, onCheckedChange = null) },
                    modifier = Modifier.toggleable(value = tintBoards, role = Role.Switch) { scope.launch { graph.settings.setTintBoards(it) } },
                )
            }
            item {
                // Del dispositivo: solo cambia el tablero en el móvil (en columnas no hay pestañas)
                ListItem(
                    headlineContent = { Text(stringResource(R.string.list_tabs)) },
                    supportingContent = { Text(stringResource(R.string.list_tabs_description)) },
                    trailingContent = { Switch(checked = listTabs, onCheckedChange = null) },
                    modifier = Modifier.toggleable(value = listTabs, role = Role.Switch) { scope.launch { graph.settings.setListTabs(it) } },
                )
            }
            if (Build.VERSION.SDK_INT >= 33) {
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.language)) },
                        supportingContent = { Text(stringResource(R.string.language_description)) },
                        modifier = Modifier.clickable {
                            context.startActivity(Intent(SystemSettings.ACTION_APP_LOCALE_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                        },
                    )
                }
            }

            item { SectionHeader(stringResource(R.string.notifications)) }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.device_notifications)) },
                    supportingContent = { Text(stringResource(R.string.device_notifications_description)) },
                    trailingContent = { Switch(checked = deviceNotifications, onCheckedChange = null) },
                    modifier = Modifier.toggleable(value = deviceNotifications, role = Role.Switch) { scope.launch { graph.settings.setNotifications(it) } },
                )
            }
            val frequencies = listOf("never" to R.string.email_never, "periodic" to R.string.email_periodic, "instant" to R.string.email_instant)
            item { Text(stringResource(R.string.email_notifications), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
            frequencies.forEach { (value, label) ->
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(label)) },
                        leadingContent = { RadioButton(selected = me.emailNotifications == value, onClick = null) },
                        modifier = Modifier.selectable(selected = me.emailNotifications == value, role = Role.RadioButton) {
                            update("email_notifications", JsonPrimitive(value))
                        },
                    )
                }
            }

            item { SectionHeader(stringResource(R.string.security)) }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.app_lock)) },
                    supportingContent = { Text(stringResource(if (lockAvailable) R.string.app_lock_description else R.string.app_lock_unavailable)) },
                    trailingContent = { Switch(checked = lockEnabled && lockAvailable, onCheckedChange = null, enabled = lockAvailable) },
                    modifier = Modifier.toggleable(value = lockEnabled && lockAvailable, enabled = lockAvailable, role = Role.Switch) { graph.appLock.setEnabled(it) },
                )
            }

            // Moderación (docs/moderacion.md): a quién se tiene bloqueado
            item { SectionHeader(stringResource(R.string.privacy_and_safety)) }
            item {
                val count = me.blockedUserIds.size
                Setting(
                    stringResource(R.string.blocked_people),
                    if (count == 0) stringResource(R.string.blocked_people_none) else pluralStringResource(R.plurals.blocked_people_count, count, count),
                ) { blockedPeople = true }
            }

            item { SectionHeader(stringResource(R.string.open_sessions)) }
            when {
                devicesFailed -> item { Text(stringResource(R.string.sessions_need_connection), modifier = Modifier.padding(16.dp)) }
                devices == null -> item { Text(stringResource(R.string.loading), modifier = Modifier.padding(16.dp)) }
                else -> devices.orEmpty().forEach { device ->
                    item(key = "device-" + device.id) {
                        val platform = when (device.platform) {
                            "desktop" -> stringResource(R.string.platform_desktop)
                            "android" -> stringResource(R.string.platform_android)
                            "web" -> stringResource(R.string.platform_web)
                            // El conector MCP: Claude u otro asistente con acceso a la cuenta (docs/mcp.md)
                            "mcp" -> stringResource(R.string.platform_mcp)
                            else -> ""
                        }
                        ListItem(
                            leadingContent = { Icon(platformIcon(device.platform), contentDescription = null) },
                            headlineContent = { Text(device.name ?: stringResource(R.string.unknown_device)) },
                            supportingContent = {
                                Text(
                                    if (device.current) stringResource(R.string.this_device)
                                    else listOf(platform, stringResource(R.string.last_used, relativeTime(device.lastSeenAt))).filter { it.isNotBlank() }.joinToString(" · "),
                                )
                            },
                            trailingContent = {
                                if (!device.current) {
                                    TextButton(onClick = {
                                        scope.launch {
                                            try {
                                                session.api.revokeDevice(device.id)
                                                devices = devices?.filter { it.id != device.id }
                                                actions.showMessage(resources.getString(R.string.session_closed), null)
                                            } catch (e: ApiException) {
                                                actions.showMessage(e.message ?: "", null)
                                            }
                                        }
                                    }) { Text(stringResource(R.string.sign_out), color = MaterialTheme.colorScheme.error) }
                                }
                            },
                        )
                    }
                }
            }

            item { SectionHeader(stringResource(R.string.about)) }
            item { Setting(stringResource(R.string.whats_new), stringResource(R.string.version, BuildConfig.VERSION_NAME)) { whatsNew = true } }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.server)) },
                    supportingContent = {
                        val host = session.api.server.host
                        Text(config?.serverVersion?.let { stringResource(R.string.server_version, it, host) } ?: host)
                    },
                )
            }
            item { ListItem(headlineContent = { Text(stringResource(R.string.license)) }, supportingContent = { Text("GPL-3.0-or-later") }) }
            // GPL: quien recibe la aplicación tiene que saber dónde está su código
            item { WebPage(stringResource(R.string.source_code)) { openWebPage(context, SOURCE_CODE_URL) } }
            // Las bibliotecas que van dentro, con los textos y avisos que piden sus licencias
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.third_party_licenses)) },
                    modifier = Modifier.clickable(role = Role.Button, onClick = onLicenses),
                )
            }
            // Páginas del propio servidor (Google Play exige enlazar la política de privacidad desde la aplicación)
            config?.termsUrl?.let { url -> item { WebPage(stringResource(R.string.terms_of_use)) { openWebPage(context, url) } } }
            config?.privacyUrl?.let { url -> item { WebPage(stringResource(R.string.privacy_policy)) { openWebPage(context, url) } } }
            item {
                HorizontalDivider()
                Button(
                    onClick = { signingOut = true },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer),
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                ) { Text(stringResource(R.string.sign_out)) }
            }
        }
    }

    editing?.let { field ->
        val (title, initial) = when (field) {
            "name" -> stringResource(R.string.name) to me.name
            "username" -> stringResource(R.string.username) to me.username
            else -> stringResource(R.string.about_you) to me.bio.orEmpty()
        }
        TextDialog(
            title = title,
            label = title,
            initial = initial,
            confirm = stringResource(R.string.save),
            multiline = field == "bio",
            onConfirm = { update(field, JsonPrimitive(it)) },
            onDismiss = { editing = null },
        )
    }
    if (signingOut) {
        ConfirmDialog(
            title = stringResource(R.string.sign_out_question),
            text = stringResource(R.string.sign_out_description),
            confirm = stringResource(R.string.sign_out),
            onConfirm = graph::signOut,
            onDismiss = { signingOut = false },
        )
    }
    if (blockedPeople) BlockedPeopleDialog(session) { blockedPeople = false }
    if (whatsNew) {
        AlertDialog(
            onDismissRequest = { whatsNew = false },
            title = { Text(stringResource(R.string.whats_new)) },
            text = {
                // Historial completo, como la sección Novedades de la aplicación de GNOME
                val dates = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RELEASES.forEachIndexed { index, release ->
                        item(key = release.version) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(top = if (index > 0) 16.dp else 0.dp),
                            ) {
                                Text(
                                    stringResource(R.string.version_date, release.version, dates.format(release.date)),
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.semantics { heading() },
                                )
                                Text(stringResource(release.notes))
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { whatsNew = false }) { Text(stringResource(R.string.close)) } },
        )
    }
}

/** Icono de la plataforma de una sesión abierta. */
private fun platformIcon(platform: String?): ImageVector = when (platform) {
    "desktop" -> Icons.Outlined.Computer
    "android" -> Icons.Outlined.PhoneAndroid
    "web" -> Icons.Outlined.Language
    "mcp" -> Icons.Outlined.SmartToy
    else -> Icons.Outlined.Devices
}

/** Página que se abre en el navegador. */
@Composable
private fun WebPage(title: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.OpenInNew, null) },
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
    )
}

@Composable
private fun Setting(title: String, value: String, onClick: () -> Unit) {
    ListItem(headlineContent = { Text(title) }, supportingContent = { Text(value) }, modifier = Modifier.clickable(onClick = onClick))
}

/** El código de esta aplicación (GPL-3.0-or-later). */
private const val SOURCE_CODE_URL = "https://github.com/jmtorresc/aediles-android"
