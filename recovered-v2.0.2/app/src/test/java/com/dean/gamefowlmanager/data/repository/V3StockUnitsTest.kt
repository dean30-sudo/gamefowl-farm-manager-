package com.dean.gamefowlmanager.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.math.BigDecimal

class V3StockUnitsTest {
    @Test fun convertsExactQuantitiesToBaseUnits() {
        assertEquals(1250L, V3StockUnits.toBaseUnits(BigDecimal("1.250"), 1000L))
    }

    @Test fun rejectsPrecisionNotRepresentableByBaseUnitScale() {
        assertThrows(ArithmeticException::class.java) {
            V3StockUnits.toBaseUnits(BigDecimal("1.251"), 100L)
        }
    }

    @Test fun roundTripsUsingDecimalContext() {
        assertEquals(BigDecimal("1.25"), V3StockUnits.fromBaseUnits(1250L, 1000L).stripTrailingZeros())
    }

    @Test fun rejectsInvalidScaleAndNegativeQuantity() {
        assertThrows(IllegalArgumentException::class.java) {
            V3StockUnits.toBaseUnits(BigDecimal.ONE, 0L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            V3StockUnits.toBaseUnits(BigDecimal("-1"), 100L)
        }
    }
}
