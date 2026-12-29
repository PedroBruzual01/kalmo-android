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

private fun MovementEntity.signed(): Long = if (direction == Direction.IN) amountCents else -amountCents

/**
 * Saldo de una cuenta en el instante `t` (incluido): desde el último saldo conocido, hacia delante sumando lo movido
 * hasta `t`, o hacia atrás deshaciendo lo movido entre `t` y ese saldo. Null si la cuenta no tiene saldo.
 */
fun balanceAt(a: AccountEntity, movements: List<MovementEntity>, t: java.time.Instant): Long? {
    val base = a.balanceCents ?: return null
    val since = a.balanceAt ?: java.time.Instant.MIN
    val mine = movements.filter { it.account == a.key && it.status != Status.DISCARDED }
    return if (t >= since) base + mine.filter { it.occurredAt > since && it.occurredAt <= t }.sumOf { it.signed() }
    else base - mine.filter { it.occurredAt > t && it.occurredAt <= since }.sumOf { it.signed() }
}

/** Suma de los saldos de las cuentas con saldo en el instante `t`; null si ninguna tiene saldo. */
fun totalBalanceAt(accounts: List<AccountEntity>, movements: List<MovementEntity>, t: java.time.Instant): Long? =
    accounts.mapNotNull { balanceAt(it, movements, t) }.takeIf { it.isNotEmpty() }?.sum()

/**
 * Saldo escrito a mano: es el de ahora y lo anterior ya está dentro. Salvo una cuenta nueva a 0: empieza vacía y suma
 * todo lo que se le apunte, aunque lleve fecha de antes de crearla en Kalmo.
 */
fun AccountEntity.withTypedBalance(cents: Long, isNew: Boolean, now: java.time.Instant): AccountEntity =
    copy(balanceCents = cents, balanceAt = now.takeUnless { isNew && cents == 0L })
