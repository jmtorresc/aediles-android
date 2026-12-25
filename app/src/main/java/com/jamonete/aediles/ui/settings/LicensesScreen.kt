package com.jamonete.aediles.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.jamonete.aediles.R
import com.jamonete.aediles.core.ThirdPartyLicenses
import com.jamonete.aediles.ui.common.SectionHeader
import com.jamonete.aediles.ui.common.readableWidth
import com.jamonete.aediles.ui.moderation.openWebPage
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException

/**
 * Licencias de terceros (Ajustes → Acerca de): las bibliotecas que van en la aplicación y, al
 * tocar una, el texto de su licencia con sus avisos, como piden. El inventario lo genera
 * `build-aux/licenses.py` y viaja en los recursos de la aplicación.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    // null: leyendo; un inventario vacío: no se ha podido leer
    val licenses by produceState<ThirdPartyLicenses?>(null) {
        value = withContext(Dispatchers.IO) {
            try {
                ThirdPartyLicenses.parse(context.assets.open(ThirdPartyLicenses.ASSET).bufferedReader().use { it.readText() })
            } catch (_: IOException) {
                ThirdPartyLicenses()
            } catch (_: SerializationException) {
                ThirdPartyLicenses()
            }
        }
    }
    // La biblioteca abierta, por su posición en el inventario
    var open by rememberSaveable { mutableStateOf<Int?>(null) }
    val library = open?.let { licenses?.libraries?.getOrNull(it) }
    // Atrás vuelve primero a la lista
    BackHandler(enabled = library != null) { open = null }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = { if (library != null) open = null else onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                },
                title = { Text(library?.name ?: stringResource(R.string.third_party_licenses), maxLines = 1) },
            )
        },
    ) { padding ->
        val all = licenses
        when {
            all == null -> Unit
            all.libraries.isEmpty() -> Text(
                stringResource(R.string.third_party_licenses_failed),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(padding).padding(16.dp),
            )
            library != null -> LibraryLicense(all, library, Modifier.padding(padding))
            else -> LazyColumn(Modifier.padding(padding).fillMaxSize().readableWidth()) {
                item {
                    Text(
                        stringResource(R.string.third_party_licenses_intro),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
                items(all.libraries.size, key = { all.libraries[it].name + all.libraries[it].license }) { index ->
                    val item = all.libraries[index]
                    val count = item.artifacts.size
                    ListItem(
                        headlineContent = { Text(item.name) },
                        supportingContent = {
                            Text(
                                stringResource(
                                    R.string.third_party_version_license,
                                    item.version ?: pluralStringResource(R.plurals.third_party_components, count, count),
                                    item.license,
                                ),
                            )
                        },
                        modifier = Modifier.clickable(role = Role.Button) { open = index },
                    )
                }
            }
        }
    }
}

/** Una biblioteca: su licencia, su página, sus avisos, el texto completo y los componentes que se usan. */
@Composable
private fun LibraryLicense(licenses: ThirdPartyLicenses, library: ThirdPartyLicenses.Library, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val texts = licenses.textsOf(library)
    LazyColumn(modifier.fillMaxSize().readableWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val count = library.artifacts.size
                Text(
                    stringResource(
                        R.string.third_party_version_license,
                        library.version ?: pluralStringResource(R.plurals.third_party_components, count, count),
                        library.license,
                    ),
                    style = MaterialTheme.typography.titleMedium,
                )
                library.copyright?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                if (library.url.isNotBlank()) {
                    WebChip(stringResource(R.string.third_party_project_page)) { openWebPage(context, library.url) }
                }
                // MPL y LGPL: hay que decir dónde está el código fuente de la biblioteca
                library.source?.let { source -> WebChip(stringResource(R.string.third_party_source_code)) { openWebPage(context, source) } }
            }
        }
        items(texts) { text ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
                    SelectionContainer {
                        Text(text.readable(), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        item { SectionHeader(stringResource(R.string.third_party_components_heading), Modifier.padding(top = 8.dp)) }
        items(library.artifacts) { artifact ->
            Text(
                artifact,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )
        }
        item { Column(Modifier.padding(bottom = 16.dp)) {} }
    }
}

@Composable
private fun WebChip(label: String, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        label = { Text(label) },
        trailingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.padding(start = 2.dp)) },
    )
}
