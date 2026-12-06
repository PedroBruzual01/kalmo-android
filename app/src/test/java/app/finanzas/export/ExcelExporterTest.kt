package app.finanzas.export

import org.dhatim.fastexcel.reader.ReadableWorkbook
import org.dhatim.fastexcel.reader.Row
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.time.LocalDate

class ExcelExporterTest {
    private fun read(days: List<DayGroup>): List<Row> {
        val out = ByteArrayOutputStream()
        exportXlsx(days, out)
        return ReadableWorkbook(ByteArrayInputStream(out.toByteArray())).use { wb ->
            assertEquals("Movimientos", wb.firstSheet.name)
            wb.firstSheet.read()
        }
    }

    private fun Row.text(c: Int) = getCellText(c).orEmpty()
    private fun Row.euros(c: Int) = getCellAsNumber(c).get().stripTrailingZeros().toPlainString()

    @Test
    fun groupsByDayWithItsTotalAndTheBalanceAtTheEnd() {
        val d6 = LocalDate.of(2026, 12, 6)
        val d5 = LocalDate.of(2026, 12, 5)
        val rows = read(
            listOf(
                DayGroup(
                    d6,
                    listOf(
                        MovementRow(d6, "Vending Centro", "Comer fuera", "Gasto", "Tarjeta", "Revolut", -220),
                        MovementRow(d6, "TIENDA SOL", "Ocio", "Gasto", "Tarjeta", "Sabadell", -800),
                    ),
                    spentCents = 1020, endBalanceCents = 170000,
                ),
                DayGroup(d5, listOf(MovementRow(d5, "Nómina", "", "Ingreso", "Transferencia", "Revolut", 195000)), spentCents = 0, endBalanceCents = null),
            ),
        )
        assertEquals(listOf("Fecha", "Concepto", "Categoría", "Tipo", "Método", "Cuenta", "Importe (€)"), (0 until 7).map { rows[0].text(it) })
        // Día 6: cabecera, 2 movimientos, total gastado y saldo al final.
        assertEquals("Domingo 6 de diciembre de 2026", rows[1].text(0))
        assertEquals("Vending Centro", rows[2].text(1))
        assertEquals("-2.2", rows[2].euros(6))
        assertEquals("TIENDA SOL", rows[3].text(1))
        assertEquals("Total gastado", rows[4].text(1))
        assertEquals("-10.2", rows[4].euros(6))
        assertEquals("Saldo total al final del día", rows[5].text(1))
        assertEquals("1700", rows[5].euros(6))
        // Día 5: sin saldo conocido, no hay fila de saldo; el total gastado es 0.
        val d5Header = rows.indexOfFirst { it.text(0) == "Sábado 5 de diciembre de 2026" }
        assertEquals("Nómina", rows[d5Header + 1].text(1))
        assertEquals("1950", rows[d5Header + 1].euros(6))
        assertEquals("Total gastado", rows[d5Header + 2].text(1))
        assertEquals("0", rows[d5Header + 2].euros(6))
        assertEquals(d5Header + 3, rows.size)
    }
}
