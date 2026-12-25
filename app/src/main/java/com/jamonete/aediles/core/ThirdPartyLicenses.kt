package com.jamonete.aediles.core

import kotlinx.serialization.Serializable

/**
 * Inventario de las bibliotecas de terceros que van en la aplicación, con sus licencias. Lo
 * genera `build-aux/licenses.py` a partir de las dependencias de publicación y viaja en
 * `assets/third_party_licenses.json` (Ajustes → Acerca de → Licencias de terceros).
 */
@Serializable
data class ThirdPartyLicenses(
    val libraries: List<Library> = emptyList(),
    /** Textos de licencia y avisos (NOTICE), una sola vez cada uno, por su clave. */
    val texts: Map<String, Text> = emptyMap(),
) {
    @Serializable
    data class Library(
        val name: String,
        /** Si todos sus componentes llevan la misma; si no, cada uno dice la suya en [artifacts]. */
        val version: String? = null,
        /** Identificador SPDX de su licencia. */
        val license: String,
        val url: String = "",
        /** Los componentes del proyecto que usa la aplicación: `grupo:artefacto:versión`. */
        val artifacts: List<String> = emptyList(),
        /** Claves en [ThirdPartyLicenses.texts]: la licencia y, si los trae, sus avisos. */
        val texts: List<String> = emptyList(),
        /** Aviso de copyright que el texto de la licencia no lleva dentro. */
        val copyright: String? = null,
        /** Dónde está su código fuente, cuando la licencia obliga a decirlo (MPL, LGPL). */
        val source: String? = null,
    )

    @Serializable
    data class Text(val title: String, val text: String) {
        /**
         * El texto para leerlo en una pantalla estrecha: las licencias vienen cortadas a 80 columnas
         * y sangradas, y así cada línea se partía en dos. Une las líneas de cada párrafo; los
         * párrafos (separados por una línea en blanco) se conservan.
         */
        fun readable(): String = text.trim().split(Regex("\\n[ \\t]*\\n+"))
            .map { paragraph -> paragraph.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ") }
            .filter { it.isNotEmpty() }
            .joinToString("\n\n")
    }

    /** Los textos de una biblioteca, en su orden. */
    fun textsOf(library: Library): List<Text> = library.texts.mapNotNull { texts[it] }

    companion object {
        const val ASSET = "third_party_licenses.json"

        fun parse(json: String): ThirdPartyLicenses = AppJson.decodeFromString(serializer(), json)
    }
}
