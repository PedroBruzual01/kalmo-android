package app.finanzas.entry

import org.junit.Test

class AmountInputTest {
    @Test
    fun acceptsWhatAPersonTypesForAnAmount() {
        for (ok in listOf("", "1", "12", "12,", "12,5", "12,50", "0,99", "1250.5", "1234567")) org.junit.Assert.assertTrue(ok, isAmountInput(ok))
    }

    @Test
    fun rejectsWhatWouldBeMisread() {
        for (bad in listOf("12,567", "1,2,3", "1.234,56", "-5", "5€", "abc", "12345678")) org.junit.Assert.assertFalse(bad, isAmountInput(bad))
    }

    @Test
    fun convertsToCents() {
        org.junit.Assert.assertEquals(125050L, amountInputCents("1250.5"))
        org.junit.Assert.assertEquals(1250L, amountInputCents("12,5"))
        org.junit.Assert.assertEquals(99L, amountInputCents("0,99"))
        org.junit.Assert.assertEquals(1200L, amountInputCents("12,"))
        org.junit.Assert.assertEquals(null, amountInputCents(""))
        org.junit.Assert.assertEquals(null, amountInputCents("0"))
        org.junit.Assert.assertEquals(null, amountInputCents(","))
    }
}
