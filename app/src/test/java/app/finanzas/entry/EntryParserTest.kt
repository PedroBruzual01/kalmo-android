package app.finanzas.entry

import app.finanzas.domain.Method
import app.finanzas.domain.keywordCategory
import org.junit.Assert.assertEquals
import org.junit.Test

class EntryParserTest {
    @Test
    fun twoItems() = assertEquals(
        listOf(
            EntryDraft("Cena con Ana", 1500, Method.BIZUM, "Comer fuera"),
            EntryDraft("Pan", 120, Method.CASH, "Supermercado"),
        ),
        parseEntry("bizum 15 cena con Ana, efectivo pan 1,20", ::keywordCategory),
    )

    @Test
    fun decimalCommaIsNotSeparator() = assertEquals(1, parseEntry("pan 1,20", ::keywordCategory).size)

    @Test
    fun itemWithoutAmountIsDropped() = assertEquals(1, parseEntry("pan, café 1,80", ::keywordCategory).size)

    @Test
    fun euroSignAndUnknown() = assertEquals(
        EntryDraft("Lavadora", 1999, Method.CARD, "Otros"),
        parseEntry("19,99€ lavadora", ::keywordCategory).single(),
    )

    @Test
    fun ySeparatesItems() = assertEquals(2, parseEntry("café 1,80 y gasolina 40", ::keywordCategory).size)

    @Test
    fun zeroAndEmptyAreIgnored() {
        assertEquals(0, parseEntry("", ::keywordCategory).size)
        assertEquals(0, parseEntry("pan 0", ::keywordCategory).size)
    }

    @Test
    fun amountOnlyGetsGenericName() =
        assertEquals("Gasto", parseEntry("bizum 15", ::keywordCategory).single().name)
}
