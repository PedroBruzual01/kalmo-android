package app.finanzas.export

import org.dhatim.fastexcel.Workbook
import java.io.OutputStream
import java.math.BigDecimal
import java.time.LocalDate

/** Una fila del Excel. El importe va con signo: negativo = gasto. */
data class MovementRow(
    val date: LocalDate,
    val concept: String,
    val category: String,
    val kind: String,
    val method: String,
    val account: String,
    val amountCents: Long,
)

private val HEADERS = listOf("Fecha", "Concepto", "Categoría", "Tipo", "Método", "Cuenta", "Importe (€)")

/** Hoja "Movimientos" con fechas e importes como números de verdad, para poder sumar y filtrar en Excel. */
fun exportXlsx(rows: List<MovementRow>, out: OutputStream) {
    val wb = Workbook(out, "Finanzas", "1.0")
    val ws = wb.newWorksheet("Movimientos")
    HEADERS.forEachIndexed { c, h -> ws.value(0, c, h) }
    ws.range(0, 0, 0, HEADERS.lastIndex).style().bold().set()
    rows.forEachIndexed { i, r ->
        val row = i + 1
        ws.value(row, 0, r.date)
        ws.style(row, 0).format("dd/mm/yyyy").set()
        ws.value(row, 1, r.concept)
        ws.value(row, 2, r.category)
        ws.value(row, 3, r.kind)
        ws.value(row, 4, r.method)
        ws.value(row, 5, r.account)
        ws.value(row, 6, BigDecimal.valueOf(r.amountCents, 2))
        ws.style(row, 6).format("#,##0.00").set()
    }
    ws.width(0, 12.0); ws.width(1, 28.0); ws.width(2, 18.0); ws.width(6, 14.0)
    wb.finish()
}
