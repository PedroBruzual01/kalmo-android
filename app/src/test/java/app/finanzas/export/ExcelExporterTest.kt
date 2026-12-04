package app.finanzas.export

import org.dhatim.fastexcel.reader.ReadableWorkbook
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.time.LocalDate

class ExcelExporterTest {
    @Test
    fun writesHeaderAndNumericAmounts() {
        val rows = listOf(
            MovementRow(LocalDate.of(2026, 12, 4), "Starbucks", "Comer fuera", "Gasto", "Tarjeta", "Revolut", -250),
            MovementRow(LocalDate.of(2026, 11, 28), "Nómina", "", "Ingreso", "Transferencia", "Revolut", 195000),
        )
        val out = ByteArrayOutputStream()
        exportXlsx(rows, out)
        ReadableWorkbook(ByteArrayInputStream(out.toByteArray())).use { wb ->
            val sheet = wb.firstSheet
            assertEquals("Movimientos", sheet.name)
            val read = sheet.read()
            assertEquals(3, read.size)
            assertEquals(listOf("Fecha", "Concepto", "Categoría", "Tipo", "Método", "Cuenta", "Importe (€)"), (0 until 7).map { read[0].getCellText(it) })
            assertEquals(BigDecimal("-2.5"), read[1].getCellAsNumber(6).get().stripTrailingZeros())
            assertEquals(BigDecimal("1950"), read[2].getCellAsNumber(6).get().stripTrailingZeros().toPlainString().toBigDecimal())
        }
    }
}
