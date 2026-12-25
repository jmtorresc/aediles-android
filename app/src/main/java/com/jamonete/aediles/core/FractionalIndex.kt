package com.jamonete.aediles.core

/**
 * Índices fraccionarios en base 62, compatibles con rocicorp/fractional-indexing y con la API,
 * la web y el escritorio. Vectores de prueba en docs/sincronizacion.md#posiciones.
 */
object FractionalIndex {
    private const val DIGITS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
    private val SMALLEST_INTEGER = "A" + "0".repeat(26)

    class InvalidKey(message: String) : IllegalArgumentException(message)

    private fun integerLength(head: Char): Int = when (head) {
        in 'a'..'z' -> head - 'a' + 2
        in 'A'..'Z' -> 'Z' - head + 2
        else -> throw InvalidKey("head $head")
    }

    private fun integerPart(key: String): String {
        if (key.isEmpty()) throw InvalidKey(key)
        val length = integerLength(key[0])
        if (length > key.length) throw InvalidKey(key)
        return key.substring(0, length)
    }

    private fun validate(key: String) {
        if (key == SMALLEST_INTEGER || key.any { it !in DIGITS }) throw InvalidKey(key)
        val integer = integerPart(key)
        if (key.substring(integer.length).endsWith('0')) throw InvalidKey(key)
    }

    private fun midpoint(a: String, b: String?): String {
        if (b != null && a >= b) throw InvalidKey("$a >= $b")
        if (a.endsWith('0') || (b != null && b.endsWith('0'))) throw InvalidKey("trailing zero")
        if (b != null) {
            var n = 0
            while (n < b.length && (a.getOrNull(n) ?: '0') == b[n]) n++
            if (n > 0) return b.substring(0, n) + midpoint(if (n < a.length) a.substring(n) else "", b.substring(n))
        }
        val digitA = if (a.isNotEmpty()) DIGITS.indexOf(a[0]) else 0
        val digitB = if (b != null && b.isNotEmpty()) DIGITS.indexOf(b[0]) else DIGITS.length
        if (digitB - digitA > 1) return DIGITS[(digitA + digitB + 1) / 2].toString()
        if (b != null && b.length > 1) return b.substring(0, 1)
        return DIGITS[digitA] + midpoint(if (a.length > 1) a.substring(1) else "", null)
    }

    private fun increment(x: String): String? {
        val head = x[0]
        val digits = x.substring(1).toCharArray().toMutableList()
        var carry = true
        var i = digits.size - 1
        while (carry && i >= 0) {
            val next = DIGITS.indexOf(digits[i]) + 1
            if (next == DIGITS.length) digits[i] = '0' else { digits[i] = DIGITS[next]; carry = false }
            i--
        }
        if (!carry) return head + digits.joinToString("")
        return when (head) {
            'Z' -> "a0"
            'z' -> null
            else -> {
                val h = head + 1
                if (h > 'a') digits.add('0') else digits.removeAt(digits.size - 1)
                h + digits.joinToString("")
            }
        }
    }

    private fun decrement(x: String): String? {
        val head = x[0]
        val digits = x.substring(1).toCharArray().toMutableList()
        var borrow = true
        var i = digits.size - 1
        while (borrow && i >= 0) {
            val prev = DIGITS.indexOf(digits[i]) - 1
            if (prev == -1) digits[i] = 'z' else { digits[i] = DIGITS[prev]; borrow = false }
            i--
        }
        if (!borrow) return head + digits.joinToString("")
        return when (head) {
            'a' -> "Zz"
            'A' -> null
            else -> {
                val h = head - 1
                if (h < 'Z') digits.add('z') else digits.removeAt(digits.size - 1)
                h + digits.joinToString("")
            }
        }
    }

    /** Clave estrictamente entre [a] y [b] (`null` = extremo abierto). */
    fun between(a: String?, b: String?): String {
        a?.let(::validate)
        b?.let(::validate)
        if (a != null && b != null && a >= b) throw InvalidKey("$a >= $b")
        if (a == null) {
            if (b == null) return "a0"
            val ib = integerPart(b)
            val fb = b.substring(ib.length)
            if (ib == SMALLEST_INTEGER) return ib + midpoint("", fb)
            if (ib < b) return ib
            return decrement(ib) ?: throw InvalidKey("cannot decrement")
        }
        if (b == null) {
            val ia = integerPart(a)
            return increment(ia) ?: (ia + midpoint(a.substring(ia.length), null))
        }
        val ia = integerPart(a)
        val ib = integerPart(b)
        if (ia == ib) return ia + midpoint(a.substring(ia.length), b.substring(ib.length))
        val i = increment(ia) ?: throw InvalidKey("cannot increment")
        return if (i < b) i else ia + midpoint(a.substring(ia.length), null)
    }

    /** Posición entre dos vecinos; si chocan (inserciones simultáneas), justo después del anterior. */
    fun positionBetween(prev: String?, next: String?): String =
        runCatching { between(prev, next) }.recoverCatching { between(prev, null) }.getOrDefault("a0")

    /** Orden como la base de datos (byte a byte) y por id al empatar. */
    fun compare(aPosition: String, aId: String, bPosition: String, bId: String): Int {
        val byPosition = aPosition.compareTo(bPosition)
        return if (byPosition != 0) byPosition else aId.compareTo(bId)
    }
}
