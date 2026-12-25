package com.jamonete.aediles.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Palette as PaletteIcon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import coil3.compose.AsyncImage
import com.jamonete.aediles.R
import com.jamonete.aediles.core.Board
import com.jamonete.aediles.data.BackgroundImages
import java.io.File
import kotlin.math.roundToInt

/** Imágenes de fondo de la sesión abierta (las pone la pantalla principal). */
val LocalBackgroundImages = staticCompositionLocalOf<BackgroundImages?> { null }

/**
 * Imagen de fondo del tablero, a todo el tamaño de la caja que la contiene, recortada para
 * llenarla. Coil la decodifica al tamaño en que se pinta. Mientras se descarga, o si no se puede,
 * se ve el color de la caja ([Palette.background], el tono medio de la imagen).
 */
@Composable
fun BoxScope.BoardImage(board: Board, thumbnail: Boolean = false) {
    val name = board.background.image ?: return
    val images = LocalBackgroundImages.current ?: return
    val file by produceState<File?>(null, board.id, name, thumbnail) { value = images.file(board.id, name, thumbnail) }
    file?.let { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize()) }
}

/** Fondo de la paleta o de un color personalizado: lo que el selector puede elegir sin subir nada. */
fun isColorBackground(value: String): Boolean = value in Palette.backgrounds || Palette.hex(value) != null

/**
 * Imagen propia en el selector de fondo: lo que se ve en su muestra (un fichero, una Uri o nada),
 * si es la elegida, si se está subiendo y qué hacer al pulsarla (elegir una imagen).
 */
class ImageChoice(val preview: Any?, val selected: Boolean, val busy: Boolean, val onPick: () -> Unit)

/**
 * Selector de fondo de tablero (docs/personalizacion.md#fondos-de-tablero): los colores y
 * degradados de la paleta, un color personalizado y, si se da [image], una imagen propia.
 * [selected] es la clave o el `#rrggbb` elegido.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackgroundPicker(selected: String, image: ImageChoice? = null, onSelect: (String) -> Unit) {
    val resources = LocalResources.current
    var customizing by rememberSaveable { mutableStateOf(false) }
    val custom = Palette.hex(selected)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Palette.backgrounds.forEach { key ->
            Swatch(
                selected = key == selected && image?.selected != true,
                description = backgroundName(resources, key),
                fill = Palette.background(key),
                onClick = { onSelect(key) },
            )
        }
        // Color personalizado: muestra el elegido o, si no hay, el círculo de tonos
        Swatch(
            selected = custom != null && image?.selected != true,
            description = if (custom != null) resources.getString(R.string.custom_color_named, selected) else resources.getString(R.string.custom_color),
            fill = custom?.let { SolidColor(it) } ?: Brush.sweepGradient(HUES),
            onClick = { customizing = true },
        ) {
            if (custom == null) Icon(Icons.Outlined.PaletteIcon, null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        if (image != null) {
            Swatch(
                selected = image.selected,
                description = resources.getString(if (image.preview != null) R.string.background_image else R.string.choose_background_image),
                fill = SolidColor(MaterialTheme.colorScheme.surfaceContainerHighest),
                onClick = { if (!image.busy) image.onPick() },
                role = Role.Button,
            ) {
                if (image.preview != null) {
                    AsyncImage(model = image.preview, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(Icons.Outlined.AddPhotoAlternate, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
                if (image.busy) CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
            }
        }
    }
    if (customizing) {
        CustomColorDialog(
            initial = custom ?: Palette.backgroundColor(selected),
            onDismiss = { customizing = false },
            onChoose = { customizing = false; onSelect(it) },
        )
    }
}

@Composable
private fun Swatch(
    selected: Boolean,
    description: String,
    fill: Brush,
    onClick: () -> Unit,
    role: Role = Role.RadioButton,
    content: @Composable BoxScope.() -> Unit = {},
) {
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(fill)
            .then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier)
            .clickable(role = role, onClick = onClick)
            .semantics { contentDescription = description; this.selected = selected },
        contentAlignment = Alignment.Center,
    ) {
        content()
        if (selected) {
            Box(Modifier.size(24.dp).clip(CircleShape).background(Color(0x66000000)), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
    }
}

private val HUES = listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)

/**
 * Color personalizado: tono, saturación y luminosidad, o el código `#rrggbb` escrito. Devuelve el
 * código en minúsculas, que es lo que guarda la API.
 */
@Composable
fun CustomColorDialog(initial: Color, onDismiss: () -> Unit, onChoose: (String) -> Unit) {
    val start = FloatArray(3).also { ColorUtils.colorToHSL(initial.toArgb(), it) }
    var hue by rememberSaveable { mutableFloatStateOf(start[0]) }
    var saturation by rememberSaveable { mutableFloatStateOf(start[1]) }
    var lightness by rememberSaveable { mutableFloatStateOf(start[2]) }
    var code by rememberSaveable { mutableStateOf(Palette.toHex(initial)) }
    // El código escrito manda (exacto); las barras lo recalculan al moverse
    val typed = Palette.hex(normalizeHex(code))
    val color = typed ?: Color(ColorUtils.HSLToColor(floatArrayOf(hue, saturation, lightness)))

    fun fromSliders(h: Float = hue, s: Float = saturation, l: Float = lightness) {
        hue = h; saturation = s; lightness = l
        code = Palette.toHex(Color(ColorUtils.HSLToColor(floatArrayOf(h, s, l))))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.custom_color)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                val hex = Palette.toHex(color)
                val preview = stringResource(R.string.color_preview, hex)
                Box(
                    Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(16.dp)).background(color)
                        .semantics { contentDescription = preview },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(hex, color = if (Palette.isLight(color)) Color(0xDE000000) else Color.White, style = MaterialTheme.typography.titleMedium)
                }
                ColorSlider(
                    label = stringResource(R.string.hue),
                    value = hue,
                    range = 0f..360f,
                    valueText = "${hue.roundToInt()}°",
                    track = Brush.horizontalGradient(HUES),
                ) { fromSliders(h = it) }
                ColorSlider(
                    label = stringResource(R.string.saturation),
                    value = saturation,
                    range = 0f..1f,
                    valueText = "${(saturation * 100).roundToInt()} %",
                    track = Brush.horizontalGradient(
                        listOf(Color(ColorUtils.HSLToColor(floatArrayOf(hue, 0f, lightness))), Color(ColorUtils.HSLToColor(floatArrayOf(hue, 1f, lightness)))),
                    ),
                ) { fromSliders(s = it) }
                ColorSlider(
                    label = stringResource(R.string.lightness),
                    value = lightness,
                    range = 0f..1f,
                    valueText = "${(lightness * 100).roundToInt()} %",
                    track = Brush.horizontalGradient(listOf(Color.Black, Color(ColorUtils.HSLToColor(floatArrayOf(hue, saturation, 0.5f))), Color.White)),
                ) { fromSliders(l = it) }
                OutlinedTextField(
                    value = code,
                    onValueChange = { text ->
                        code = text.trim().take(7)
                        Palette.hex(normalizeHex(code))?.let { parsed ->
                            val hsl = FloatArray(3).also { ColorUtils.colorToHSL(parsed.toArgb(), it) }
                            hue = hsl[0]; saturation = hsl[1]; lightness = hsl[2]
                        }
                    },
                    label = { Text(stringResource(R.string.hex_code)) },
                    singleLine = true,
                    isError = typed == null,
                    supportingText = if (typed == null) {
                        { Text(stringResource(R.string.hex_code_format)) }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = typed != null, onClick = { onChoose(Palette.toHex(color)) }) { Text(stringResource(R.string.choose)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** «3A7BD5» o «#3a7bd5» → «#3a7bd5». */
fun normalizeHex(text: String): String = "#" + text.trim().removePrefix("#").lowercase()

@Composable
private fun ColorSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, valueText: String, track: Brush, onChange: (Float) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // La barra enseña los colores que se recorren; la del control queda transparente encima
        Box(contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 2.dp).height(12.dp).clip(RoundedCornerShape(6.dp)).background(track))
            Slider(
                value = value,
                onValueChange = onChange,
                valueRange = range,
                colors = SliderDefaults.colors(
                    activeTrackColor = Color.Transparent,
                    inactiveTrackColor = Color.Transparent,
                    activeTickColor = Color.Transparent,
                    inactiveTickColor = Color.Transparent,
                ),
                modifier = Modifier.semantics { contentDescription = label; stateDescription = valueText },
            )
        }
    }
}
