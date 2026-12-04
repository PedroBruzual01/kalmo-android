package app.finanzas.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class KeywordsTest {
    @Test
    fun guessesCategoryFromWords() {
        assertEquals("Comer fuera", keywordCategory("Cena con Ana"))
        assertEquals("Comer fuera", keywordCategory("STARBUCKS 0123"))
        assertEquals("Supermercado", keywordCategory("pan"))
        assertEquals("Transporte", keywordCategory("Repsol"))
        assertEquals("Otros", keywordCategory("lavadora"))
    }

    @Test
    fun normalizesMerchantNames() {
        assertEquals("starbucks", normalizeMerchant("STARBUCKS 0123"))
        assertEquals("cafe pepe", normalizeMerchant("Café  Pepe #12"))
    }
}
