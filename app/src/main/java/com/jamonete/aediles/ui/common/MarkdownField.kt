package com.jamonete.aediles.ui.common

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.FormatStrikethrough
import androidx.compose.material.icons.outlined.FormatUnderlined
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.jamonete.aediles.R
import com.jamonete.aediles.core.FormattedText
import com.jamonete.aediles.core.TextFormat
import com.jamonete.aediles.core.TextFormatter

/**
 * Campo de texto con Markdown para descripciones y comentarios
 * (docs/personalizacion.md#editor-de-texto): una barra de botones para quien no lo conoce y el
 * formato a la vista mientras se escribe. El texto sigue siendo Markdown, así que también se puede
 * escribir a mano.
 *
 * Con [toolbarWhileWriting], la barra solo sale con el foco o con texto (la caja de comentario).
 */
@Composable
fun MarkdownField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    toolbarWhileWriting: Boolean = false,
    minLines: Int = 1,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    // El mismo texto, solo pintado: las posiciones no cambian
    val transformation = remember(colors.primary, colors.onSurfaceVariant) {
        VisualTransformation { text ->
            TransformedText(Markdown.highlight(text.text, colors.primary, colors.onSurfaceVariant.copy(alpha = 0.6f)), OffsetMapping.Identity)
        }
    }
    // Siempre sobre lo último escrito: con el valor de cuando se pintó la barra, un botón deshacía
    // lo que se hubiera escrito después
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onValueChange)
    val format = remember {
        { format: TextFormat -> change(TextFormatter.apply(current.text, current.selection.start, current.selection.end, format).toFieldValue()) }
    }
    Column(modifier) {
        if (!toolbarWhileWriting || focused || value.text.isNotEmpty()) FormatBar(format)
        OutlinedTextField(
            value = value,
            onValueChange = { new -> onValueChange(continueList(value, new)) },
            label = label,
            placeholder = placeholder,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            minLines = minLines,
            visualTransformation = transformation,
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused }
                .onPreviewKeyEvent { event -> shortcut(event)?.let { if (event.type == KeyEventType.KeyDown) format(it); true } ?: false },
        )
    }
}

/** Como `TextDialog`, para un texto con Markdown. */
@Composable
fun MarkdownDialog(title: String, label: String, initial: String, confirm: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(initial, TextRange(initial.length))) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { MarkdownField(text, { text = it }, minLines = 3, label = { Text(label) }) },
        confirmButton = {
            TextButton(enabled = text.text.isNotBlank(), onClick = { onConfirm(text.text.trim()); onDismiss() }) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private fun FormattedText.toFieldValue() = TextFieldValue(text, TextRange(start, end))

/** Si lo último ha sido un Intro en una lista o una cita, la continúa (o la termina). */
internal fun continueList(old: TextFieldValue, new: TextFieldValue): TextFieldValue {
    val cursor = new.selection.start
    val newLine = old.selection.collapsed && new.selection.collapsed && new.text.length == old.text.length + 1 &&
        cursor > 0 && new.text[cursor - 1] == '\n' && new.text.removeRange(cursor - 1, cursor) == old.text
    return if (newLine) TextFormatter.continueList(old.text, cursor - 1)?.toFieldValue() ?: new else new
}

/** Atajos con teclado físico, los mismos que en el escritorio. */
private fun shortcut(event: KeyEvent): TextFormat? = if (!event.isCtrlPressed) null else when (event.key) {
    Key.B -> TextFormat.Bold
    Key.I -> TextFormat.Italic
    Key.U -> TextFormat.Underline
    Key.K -> TextFormat.Link
    else -> null
}

@Composable
private fun FormatBar(onFormat: (TextFormat) -> Unit) {
    @Composable
    fun button(icon: ImageVector, name: Int, format: TextFormat) {
        IconButton(onClick = { onFormat(format) }) { Icon(icon, stringResource(name)) }
    }

    @Composable
    fun divider() = VerticalDivider(Modifier.height(24.dp).padding(horizontal = 4.dp))

    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            var open by remember { mutableStateOf(false) }
            IconButton(onClick = { open = true }) { Icon(Icons.Outlined.Title, stringResource(R.string.format_heading)) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                val levels = listOf(1 to R.string.format_heading_1, 2 to R.string.format_heading_2, 3 to R.string.format_heading_3, 0 to R.string.format_normal)
                levels.forEach { (level, name) ->
                    DropdownMenuItem(text = { Text(stringResource(name)) }, onClick = { open = false; onFormat(TextFormat.Heading(level)) })
                }
            }
        }
        button(Icons.Outlined.FormatBold, R.string.format_bold, TextFormat.Bold)
        button(Icons.Outlined.FormatItalic, R.string.format_italic, TextFormat.Italic)
        button(Icons.Outlined.FormatUnderlined, R.string.format_underline, TextFormat.Underline)
        button(Icons.Outlined.FormatStrikethrough, R.string.format_strikethrough, TextFormat.Strikethrough)
        divider()
        button(Icons.AutoMirrored.Outlined.FormatListBulleted, R.string.format_bullets, TextFormat.Bullets)
        button(Icons.Outlined.FormatListNumbered, R.string.format_numbers, TextFormat.Numbers)
        button(Icons.Outlined.Checklist, R.string.format_tasks, TextFormat.Tasks)
        button(Icons.Outlined.FormatQuote, R.string.format_quote, TextFormat.Quote)
        divider()
        button(Icons.Outlined.Link, R.string.format_link, TextFormat.Link)
        button(Icons.Outlined.Code, R.string.format_code, TextFormat.Code)
    }
}
