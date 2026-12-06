package app.finanzas.export

import org.dhatim.fastexcel.Workbook
import org.dhatim.fastexcel.Worksheet
import java.io.OutputStream
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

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

/** Los movimientos de un día, lo gastado ese día y el saldo total de las cuentas al acabar (null si no se conoce). */
data class DayGroup(val date: LocalDate, val rows: List<MovementRow>, val spentCents: Long, val endBalanceCents: Long?)

private val HEADERS = listOf("Fecha", "Concepto", "Categoría", "Tipo", "Método", "Cuenta", "Importe (€)")
private val DAY_TITLE = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM 'de' yyyy", Locale.forLanguageTag("es-ES"))
private const val EUROS = "#,##0.00"
private const val DAY_FILL = "E3EFE9" // verde suave de la app

/**
 * Hoja "Movimientos" agrupada por día (del más reciente al más antiguo): cabecera con la fecha, sus movimientos,
 * el total gastado y el saldo total al final del día. Fechas e importes son números de verdad, para sumar y filtrar.
 */
fun exportXlsx(days: List<DayGroup>, out: OutputStream) {
    val wb = Workbook(out, "Kalmo", "1.0")
    val ws = wb.newWorksheet("Movimientos")
    HEADERS.forEachIndexed { c, h -> ws.value(0, c, h) }
    ws.range(0, 0, 0, HEADERS.lastIndex).style().bold().set()
    var row = 1
    for (day in days) {
        ws.value(row, 0, day.date.format(DAY_TITLE).replaceFirstChar { it.uppercase() })
        ws.range(row, 0, row, HEADERS.lastIndex).style().bold().fillColor(DAY_FILL).set()
        row++
        for (r in day.rows) {
            ws.value(row, 0, r.date)
            ws.style(row, 0).format("dd/mm/yyyy").set()
            ws.value(row, 1, r.concept)
            ws.value(row, 2, r.category)
            ws.value(row, 3, r.kind)
            ws.value(row, 4, r.method)
            ws.value(row, 5, r.account)
            money(ws, row, r.amountCents, bold = false)
            row++
        }
        ws.value(row, 1, "Total gastado")
        ws.style(row, 1).bold().set()
        money(ws, row, -day.spentCents, bold = true)
        row++
        day.endBalanceCents?.let {
            ws.value(row, 1, "Saldo total al final del día")
            ws.style(row, 1).bold().set()
            money(ws, row, it, bold = true)
            row++
        }
    }
    ws.width(0, 30.0); ws.width(1, 30.0); ws.width(2, 18.0); ws.width(6, 14.0)
    wb.finish()
}

private fun money(ws: Worksheet, row: Int, cents: Long, bold: Boolean) {
    ws.value(row, 6, BigDecimal.valueOf(cents, 2))
    ws.style(row, 6).format(EUROS).let { if (bold) it.bold() else it }.set()
}
