package app.finanzas.capture

import app.finanzas.domain.Account
import app.finanzas.domain.Direction
import app.finanzas.domain.Method
import app.finanzas.domain.ParsedEvent
import app.finanzas.domain.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

private val T0 = Instant.parse("2026-12-04T09:40:00Z")

fun event(
    source: Source = Source.WALLET,
    account: Account? = null,
    direction: Direction = Direction.OUT,
    amount: Long = 250,
    merchant: String? = "Starbucks",
    at: Instant = T0,
    key: String = "k-$source-$at",
    transfer: Boolean = false,
) = ParsedEvent(source, account, direction, amount, merchant, Method.CARD, transfer, at, key)

class MatchingTest {
    @Test
    fun walletAndRevolutOneMinuteApartAreSamePaymentAndWalletWins() {
        val wallet = event(Source.WALLET, merchant = "Starbucks")
        val revolut = event(Source.REVOLUT, Account.REVOLUT, merchant = null, at = T0 + Duration.ofMinutes(1))
        assertTrue(isSamePayment(wallet, revolut))
        assertEquals(wallet, preferred(wallet, revolut))
        assertEquals(wallet, preferred(revolut, wallet))
    }

    @Test
    fun bankNameBeatsWalletNameWhenBothHaveOne() {
        val wallet = event(Source.WALLET, merchant = "EL HORNO CC CENTRO")
        val revolut = event(Source.REVOLUT, Account.REVOLUT, merchant = "El Horno Pan y Café")
        assertEquals(revolut, preferred(wallet, revolut))
        assertEquals(revolut, preferred(revolut, wallet))
    }

    @Test
    fun merchantBeatsWalletWhenWalletHasNone() {
        val wallet = event(Source.WALLET, merchant = null)
        val revolut = event(Source.REVOLUT, Account.REVOLUT, merchant = "Starbucks")
        assertEquals(revolut, preferred(wallet, revolut))
    }

    @Test
    fun sixMinutesApartAreDifferent() =
        assertFalse(isSamePayment(event(Source.WALLET), event(Source.REVOLUT, at = T0 + Duration.ofMinutes(6))))

    @Test
    fun differentAmountsAreDifferent() =
        assertFalse(isSamePayment(event(Source.WALLET, amount = 250), event(Source.REVOLUT, amount = 260)))

    @Test
    fun sameSourceIsNeverADuplicate() =
        assertFalse(isSamePayment(event(Source.WALLET), event(Source.WALLET, at = T0 + Duration.ofSeconds(30))))

    @Test
    fun incomingIsNeverADuplicatePayment() =
        assertFalse(isSamePayment(event(Source.WALLET), event(Source.REVOLUT, direction = Direction.IN)))

    @Test
    fun revolutOutAndSabadellInTwoHoursLaterIsTransfer() {
        val out = event(Source.REVOLUT, Account.REVOLUT, amount = 30000)
        val inc = event(Source.SABADELL, Account.SABADELL, Direction.IN, 30000, at = T0 + Duration.ofHours(2))
        assertTrue(isTransferPair(out, inc))
    }

    @Test
    fun sameAccountIsNotTransfer() {
        val out = event(Source.REVOLUT, Account.REVOLUT, amount = 30000)
        val inc = event(Source.REVOLUT, Account.REVOLUT, Direction.IN, 30000, at = T0 + Duration.ofHours(2))
        assertFalse(isTransferPair(out, inc))
    }

    @Test
    fun incomingBeforeOutgoingIsNotTransfer() {
        val out = event(Source.REVOLUT, Account.REVOLUT, amount = 30000)
        val inc = event(Source.SABADELL, Account.SABADELL, Direction.IN, 30000, at = T0 - Duration.ofMinutes(5))
        assertFalse(isTransferPair(out, inc))
    }

    @Test
    fun beyond72HoursIsNotTransfer() {
        val out = event(Source.REVOLUT, Account.REVOLUT, amount = 30000)
        val inc = event(Source.SABADELL, Account.SABADELL, Direction.IN, 30000, at = T0 + Duration.ofHours(73))
        assertFalse(isTransferPair(out, inc))
    }
}
