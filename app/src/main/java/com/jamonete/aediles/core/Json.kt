package com.jamonete.aediles.core

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy

/**
 * JSON de la API: nombres en snake_case, campos desconocidos ignorados y `null` donde se
 * espera un valor por defecto (p. ej. `starred: null`) tratado como ese valor.
 */
@OptIn(ExperimentalSerializationApi::class)
val AppJson: Json = Json {
    namingStrategy = JsonNamingStrategy.SnakeCase
    ignoreUnknownKeys = true
    explicitNulls = false
    coerceInputValues = true
    encodeDefaults = true
}
