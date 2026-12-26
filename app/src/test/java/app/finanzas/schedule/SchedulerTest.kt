package app.finanzas.schedule

import android.app.AlarmManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

private val MADRID = ZoneId.of("Europe/Madrid")
private fun at(y: Int, m: Int, d: Int, h: Int, min: Int = 0) = ZonedDateTime.of(y, m, d, h, min, 0, 0, MADRID)

class NextTriggerTest {
    @Test fun beforeTimeIsToday() = assertEquals(at(2026, 12, 4, 22), nextTrigger(at(2026, 12, 4, 21), LocalTime.of(22, 0)))
    @Test fun afterTimeIsTomorrow() = assertEquals(at(2026, 12, 5, 22), nextTrigger(at(2026, 12, 4, 23), LocalTime.of(22, 0)))
    @Test fun exactlyAtTimeIsTomorrow() = assertEquals(at(2026, 12, 5, 22), nextTrigger(at(2026, 12, 4, 22), LocalTime.of(22, 0)))

    @Test fun weeklyFromWednesdayIsThisSunday() =
        assertEquals(at(2026, 12, 6, 21, 30), nextTrigger(at(2026, 12, 2, 10), LocalTime.of(21, 30), DayOfWeek.SUNDAY))

    @Test fun weeklyFromSundayNightIsNextSunday() =
        assertEquals(at(2026, 12, 13, 21, 30), nextTrigger(at(2026, 12, 6, 22), LocalTime.of(21, 30), DayOfWeek.SUNDAY))

    @Test fun summerTimeChangeKeepsLocalTime() {
        val next = nextTrigger(at(2027, 3, 27, 23), LocalTime.of(22, 0))
        assertEquals(LocalTime.of(22, 0), next.toLocalTime())
        assertEquals(28, next.dayOfMonth)
    }
}

class StreakTest {
    private val today = java.time.LocalDate.of(2026, 12, 4)
    @Test fun closedYesterdayAddsOne() = assertEquals(13, nextStreak(today.minusDays(1), today, 12))
    @Test fun gapResetsToOne() = assertEquals(1, nextStreak(today.minusDays(2), today, 12))
    @Test fun alreadyClosedTodayKeeps() = assertEquals(12, nextStreak(today, today, 12))
    @Test fun firstEverIsOne() = assertEquals(1, nextStreak(null, today, 0))
}

class TextsTest {
    @Test fun reviewText() = assertEquals(
        "3 gastos registrados y 2 por revisar. ¿Has enviado algún Bizum o pagado en efectivo?",
        reviewText(3, 2),
    )

    @Test fun reviewMentionsChargesToConfirm() {
        assertEquals("1 gasto registrado. Tienes 2 cobros por confirmar. ¿Has enviado algún Bizum o pagado en efectivo?", reviewText(1, 0, 2))
        assertEquals("1 cobro por confirmar y 3 movimientos por revisar", reviewTitle(3, 1))
        assertEquals("1 movimiento por revisar", reviewTitle(1, 0))
    }

    @Test fun reviewTextSingularAndNoPending() = assertEquals(
        "1 gasto registrado. ¿Has enviado algún Bizum o pagado en efectivo?",
        reviewText(1, 0),
    )

    @Test fun weeklyText() {
        assertEquals("Tu semana: 186 €" to "20 € menos que la anterior. Lo que más: Supermercado.", weeklyText(18600, 20600, "Supermercado"))
        assertEquals("Tu semana: 50 €" to "10 € más que la anterior.", weeklyText(5000, 4000, null))
        assertEquals("Tu semana: 0 €" to "Igual que la anterior.", weeklyText(0, 0, null))
    }
}

@RunWith(RobolectricTestRunner::class)
class AlarmSchedulingTest {
    @Test
    fun schedulesReviewAndWeeklyAlarms() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        Scheduler(ctx).schedule(LocalTime.of(22, 0), DayOfWeek.SUNDAY to LocalTime.of(21, 30), at(2026, 12, 4, 21))
        val alarms = shadowOf(ctx.getSystemService(AlarmManager::class.java)).scheduledAlarms
        assertEquals(
            setOf(at(2026, 12, 4, 22).toInstant().toEpochMilli(), at(2026, 12, 6, 21, 30).toInstant().toEpochMilli()),
            alarms.map { it.triggerAtTime }.toSet(),
        )
    }
}
