package app.finanzas.data

import app.finanzas.domain.Account

object Seed {
    /** Categorías iniciales (docs/producto.md §3). `iconKey` es el nombre de un icono de Material. */
    fun categories(): List<CategoryEntity> = listOf(
        "Supermercado" to "ShoppingCart",
        "Comer fuera" to "Restaurant",
        "Transporte" to "DirectionsBus",
        "Combustible" to "LocalGasStation",
        "Hogar" to "Home",
        "Ocio" to "Celebration",
        "Compras" to "ShoppingBag",
        "Salud y deporte" to "FitnessCenter",
        "Suscripciones" to "Subscriptions",
        "Regalos" to "CardGiftcard",
        "Ropa" to "Checkroom",
        "Mascotas" to "Pets",
        "Viajes" to "Flight",
        "Otros" to "MoreHoriz",
    ).mapIndexed { i, (name, icon) -> CategoryEntity(name = name, iconKey = icon, sortOrder = i) }

    /** Las cuentas del usuario al empezar: la nómina llega a Revolut. */
    fun accounts(): List<AccountEntity> = listOf(
        AccountEntity(Account.REVOLUT, "Revolut", "com.revolut.revolut", salary = true, sortOrder = 0),
        AccountEntity(Account.SABADELL, "Sabadell", "net.inverline.bancosabadell.officelocator.android", sortOrder = 1),
        AccountEntity(Account.CASH, "Efectivo", null, sortOrder = 2),
    )

    /** Solo siembra si la base está vacía, para no duplicar al reabrir la app. */
    suspend fun populate(db: AppDatabase) {
        if (db.categories().all().isEmpty()) db.categories().insertAll(categories())
        if (db.accounts().all().isEmpty()) db.accounts().insertAll(accounts())
    }
}
