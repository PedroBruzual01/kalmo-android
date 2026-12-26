package app.finanzas.budget

import app.finanzas.data.DebtEntity
import app.finanzas.data.MovementEntity
import app.finanzas.domain.Kind
import app.finanzas.domain.Status
import app.finanzas.domain.stripAccents

/** Una deuda sin saldar, con el gasto del que sale y lo que falta por pagar. */
data class OpenDebt(val debt: DebtEntity, val expense: MovementEntity, val leftCents: Long)

/** Lo que me deben, lo más antiguo primero. Si el gasto se descarta o deja de ser gasto, ya no se debe. */
fun openDebts(debts: List<DebtEntity>, movements: List<MovementEntity>): List<OpenDebt> {
    val live = movements.filter { it.status != Status.DISCARDED }
    val expenses = live.filter { it.kind == Kind.EXPENSE }.associateBy { it.id }
    val paid = live.filter { it.kind == Kind.REFUND && it.debtId != null }.groupBy { it.debtId }.mapValues { (_, ms) -> ms.sumOf { it.amountCents } }
    return debts.mapNotNull { d -> expenses[d.expenseId]?.let { OpenDebt(d, it, d.amountCents - (paid[d.id] ?: 0)) } }
        .filter { it.leftCents > 0 }.sortedBy { it.expense.occurredAt }
}

private fun firstName(s: String) = stripAccents(s.trim().lowercase()).substringBefore(' ')

/** La deuda que parece pagar un dinero recibido: por el nombre de pila de quien envía o, si no, por el importe si solo una encaja. */
fun matchDebt(open: List<OpenDebt>, sender: String?, cents: Long): OpenDebt? {
    val byName = open.filter { !sender.isNullOrBlank() && firstName(it.debt.person) == firstName(sender) }
    return byName.firstOrNull { it.leftCents == cents } ?: byName.firstOrNull() ?: open.singleOrNull { it.leftCents == cents }
}
