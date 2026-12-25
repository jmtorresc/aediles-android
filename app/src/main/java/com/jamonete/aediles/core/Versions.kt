package com.jamonete.aediles.core

/**
 * Versiones `MAYOR.MENOR.PARCHE` (docs/personalizacion.md#versiones-de-las-aplicaciones). Lo que
 * no es número (un sufijo `-debug`, por ejemplo) no cuenta.
 */
object Versions {
    private fun parts(version: String): List<Int> =
        version.trim().substringBefore('-').substringBefore('+').split('.').map { part -> part.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }

    /** Negativo si [a] es anterior a [b], cero si son iguales y positivo si es posterior. */
    fun compare(a: String, b: String): Int {
        val x = parts(a)
        val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val diff = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return 0
    }

    /** La aplicación es más antigua que la mínima que admite el servidor (sin mínima, nunca). */
    fun isOutdated(current: String, minimum: String?): Boolean =
        !minimum.isNullOrBlank() && minimum.any(Char::isDigit) && compare(current, minimum) < 0
}
