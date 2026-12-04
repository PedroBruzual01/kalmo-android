package app.finanzas.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyTest {
    @Test
    fun parsesSpanishFormats() {
        assertEquals(250L, parseEuroAmount("2,50"))
        assertEquals(250L, parseEuroAmount("2.50"))
        assertEquals(4000L, parseEuroAmount("40"))
        assertEquals(123456L, parseEuroAmount("1.234,56"))
        assertEquals(123456L, parseEuroAmount("1.234,56 €"))
        assertEquals(120000L, parseEuroAmount("1.200"))
        assertEquals(250L, parseEuroAmount("€2.50"))
        assertNull(parseEuroAmount("abc"))
        assertNull(parseEuroAmount(""))
    }

    @Test
    fun formats() {
        assertEquals("1.234,56 €", formatEuros(123456))
        assertEquals("−2,50 €", formatEuros(-250))
        assertEquals("642 €", formatEuros(64200, decimals = false))
        assertEquals("0,05 €", formatEuros(5))
    }
}
