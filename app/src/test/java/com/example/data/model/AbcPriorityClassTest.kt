package com.example.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AbcPriorityClassTest {

    @Test
    fun `fromRaw defaults blank null or unknown values to class B`() {
        assertEquals(AbcPriorityClass.B, AbcPriorityClass.fromRaw(null))
        assertEquals(AbcPriorityClass.B, AbcPriorityClass.fromRaw(""))
        assertEquals(AbcPriorityClass.B, AbcPriorityClass.fromRaw("   "))
        assertEquals(AbcPriorityClass.B, AbcPriorityClass.fromRaw("Z"))
    }

    @Test
    fun `fromRaw parses A B and C case-insensitively`() {
        assertEquals(AbcPriorityClass.A, AbcPriorityClass.fromRaw("a"))
        assertEquals(AbcPriorityClass.A, AbcPriorityClass.fromRaw(" A "))
        assertEquals(AbcPriorityClass.B, AbcPriorityClass.fromRaw("b"))
        assertEquals(AbcPriorityClass.C, AbcPriorityClass.fromRaw("c"))
        assertEquals(AbcPriorityClass.C, AbcPriorityClass.fromRaw(" C "))
    }

    @Test
    fun `fromRawOrNull returns null only for unset or unknown values`() {
        assertNull(AbcPriorityClass.fromRawOrNull(null))
        assertNull(AbcPriorityClass.fromRawOrNull(""))
        assertNull(AbcPriorityClass.fromRawOrNull("D"))
        assertEquals(AbcPriorityClass.A, AbcPriorityClass.fromRawOrNull("A"))
        assertEquals(AbcPriorityClass.B, AbcPriorityClass.fromRawOrNull("b"))
        assertEquals(AbcPriorityClass.C, AbcPriorityClass.fromRawOrNull("C"))
    }

    @Test
    fun `inventory item resolvedAbcClass defaults to B when abcClass is unset`() {
        val defaultItem = InventoryItem(id = "item1", sku = "AER00001")
        assertEquals(AbcPriorityClass.B, defaultItem.resolvedAbcClass)

        val classAItem = defaultItem.copy(abcClass = "A")
        assertEquals(AbcPriorityClass.A, classAItem.resolvedAbcClass)

        val classCItem = defaultItem.copy(abcClass = "c")
        assertEquals(AbcPriorityClass.C, classCItem.resolvedAbcClass)
    }
}
