package app.finanzas.budget

import app.finanzas.data.AccountEntity
import app.finanzas.data.MovementEntity
import app.finanzas.domain.Direction
import app.finanzas.domain.Status

data class AccountBalance(val key: String, val name: String, val cents: Long)

/**
 * Saldo de cada cuenta que tiene uno conocido: el último saldo fijado más lo que entró y menos lo que salió
 * de esa cuenta después (lo del mismo instante ya está dentro). Las cuentas sin saldo no se muestran.
 */
fun accountBalances(accounts: List<AccountEntity>, movements: List<MovementEntity>): List<AccountBalance> =
    accounts.filter { it.balanceCents != null }.sortedBy { it.sortOrder }.map { a ->
        val after = movements.filter {
            it.account == a.key && it.status != Status.DISCARDED && (a.balanceAt == null || it.occurredAt > a.balanceAt)
        }
        AccountBalance(a.key, a.name, a.balanceCents!! + after.sumOf { if (it.direction == Direction.IN) it.amountCents else -it.amountCents })
    }
