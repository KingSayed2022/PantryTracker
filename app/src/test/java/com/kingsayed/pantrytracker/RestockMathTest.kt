package com.kingsayed.pantrytracker

import org.junit.Assert.assertEquals
import org.junit.Test

class RestockMathTest {
    @Test
    fun restockCountIsZeroAboveThreshold() {
        assertEquals(0, packsToRestock(quantity = 4, reorderAt = 2))
    }

    @Test
    fun restockCountBringsStockAboveThreshold() {
        assertEquals(2, packsToRestock(quantity = 0, reorderAt = 1))
    }
}
