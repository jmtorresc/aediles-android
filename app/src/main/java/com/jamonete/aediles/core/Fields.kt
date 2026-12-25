package com.jamonete.aediles.core

import kotlin.math.abs
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/*
 * Campos personalizados (docs/personalizacion.md): lectura de lo que escribe el usuario y
 * presentación de los valores. La API valida de nuevo cada valor. Son las mismas reglas que
 * `Web/src/lib/customFields.ts` y `Desktop/core/src/fields.rs`.
 */
object Fields {
    /** Tipos de campo, en el orden en que se ofrecen. */
    val TYPES = listOf("text", "number", "date", "checkbox", "list")
    const val MAX_TEXT = 1000
    private const val MAX_NUMBER = 1e15

    /**
     * Número escrito con el separador decimal del idioma (`,` o `.`); el otro signo se toma
     * como separador de miles. `null` si no es un número admitido.
     */
    fun parseNumber(input: String, decimal: Char): Double? {
        val group = if (decimal == ',') '.' else ','
        val normalized = input.trim()
            .filter { it != group && !it.isWhitespace() && it != ' ' }
            .map { if (it == decimal) '.' else it }
            .joinToString("")
        if (!Regex("^[+-]?(\\d+\\.?\\d*|\\.\\d+)$").matches(normalized)) return null
        val value = normalized.toDoubleOrNull() ?: return null
        return value.takeIf { it.isFinite() && abs(it) <= MAX_NUMBER }
    }

    /** Número con el separador decimal del idioma y sin decimales sobrantes (`2.50` → `2,5`). */
    fun formatNumber(value: Double, decimal: Char): String {
        val text = if (value % 1.0 == 0.0 && abs(value) < MAX_NUMBER) {
            value.toLong().toString()
        } else {
            java.math.BigDecimal(value).setScale(10, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
        }
        return if (decimal == '.') text else text.replace('.', decimal)
    }

    /** Valor JSON de un número: entero si no tiene decimales (como lo escribiría la API). */
    fun numberValue(value: Double): JsonPrimitive =
        if (value % 1.0 == 0.0 && abs(value) < 9e15) JsonPrimitive(value.toLong()) else JsonPrimitive(value)

    fun asNumber(value: JsonElement?): Double? = (value as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.toDoubleOrNull() }

    fun isChecked(value: JsonElement?): Boolean = (value as? JsonPrimitive)?.booleanOrNull == true

    /** Texto de un valor; las fechas las formatea [formatDate] (la interfaz conoce el idioma). */
    fun formatValue(field: CustomField, value: JsonElement, decimal: Char, formatDate: (String) -> String): String {
        val text = (value as? JsonPrimitive)?.contentOrNull
        return when (field.type) {
            "number" -> asNumber(value)?.let { formatNumber(it, decimal) } ?: ""
            "date" -> text?.let(formatDate) ?: ""
            "checkbox" -> field.name
            "list" -> field.options.firstOrNull { it.id == text }?.name ?: ""
            else -> text ?: ""
        }
    }

    /** Campos con valor que se ven en el frontal, en el orden del tablero. */
    fun frontFields(card: Card, fields: List<CustomField>): List<Pair<CustomField, JsonElement>> =
        fields.filter { it.showOnFront }.mapNotNull { field ->
            card.fieldValue(field.id)?.takeIf { (it as? JsonPrimitive)?.contentOrNull != null }?.let { field to it }
        }

    /** Color de la opción elegida en un campo de tipo lista. */
    fun optionColor(field: CustomField, value: JsonElement): String? {
        val id = (value as? JsonPrimitive)?.contentOrNull ?: return null
        return field.options.firstOrNull { it.id == id }?.color
    }
}
