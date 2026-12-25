package com.jamonete.aediles

import com.jamonete.aediles.core.FractionalIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** Vectores compartidos con la API, la web y el escritorio (docs/sincronizacion.md#posiciones). */
class FractionalIndexTest {
    @Test
    fun matchesTheSharedVectors() {
        val cases = listOf(
            Triple(null, null, "a0"), Triple(null, "a0", "Zz"), Triple(null, "Zz", "Zy"), Triple("a0", null, "a1"),
            Triple("a1", null, "a2"), Triple("a0", "a1", "a0V"), Triple("a1", "a2", "a1V"), Triple("a0V", "a1", "a0l"),
            Triple("Zz", "a0", "ZzV"), Triple("Zz", "a1", "a0"), Triple(null, "Y00", "Xzzz"), Triple("bzz", null, "c000"),
            Triple("a0", "a0V", "a0G"), Triple("a0", "a0G", "a08"), Triple("b125", "b129", "b127"), Triple("a0", "a1V", "a1"),
            Triple("Zz", "a01", "a0"), Triple(null, "a0V", "a0"), Triple(null, "b999", "b99"),
        )
        for ((a, b, expected) in cases) assertEquals("between($a, $b)", expected, FractionalIndex.between(a, b))
    }

    @Test
    fun rejectsInvalidKeys() {
        assertThrows(FractionalIndex.InvalidKey::class.java) { FractionalIndex.between("a00", null) }
        assertThrows(FractionalIndex.InvalidKey::class.java) { FractionalIndex.between("a1", "a0") }
    }

    @Test
    fun keepsOrderAfterManyInsertions() {
        val keys = mutableListOf(FractionalIndex.between(null, null))
        repeat(50) {
            keys.add(0, FractionalIndex.between(null, keys.first()))
            keys.add(FractionalIndex.between(keys.last(), null))
            val middle = keys.size / 2
            keys.add(middle, FractionalIndex.between(keys[middle - 1], keys[middle]))
        }
        assertEquals(keys.sorted(), keys)
    }

    @Test
    fun fallsBackAfterCollisions() {
        assertEquals("a2", FractionalIndex.positionBetween("a1", "a1"))
    }
}
