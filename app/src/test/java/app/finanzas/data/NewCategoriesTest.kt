package app.finanzas.data

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NewCategoriesTest {
    private val added = listOf("Ropa", "Mascotas", "Viajes")

    @Test
    fun freshInstallHasTheNewCategoriesBeforeOtros() = runTest {
        val db = testDb(); Seed.populate(db)
        assertEquals(added + "Otros", db.categories().all().sortedBy { it.sortOrder }.map { it.name }.takeLast(4))
        db.close()
    }

    @Test
    fun upgradeAddsThemOnceAndKeepsWhatTheUserHas() = runTest {
        val db = testDb()
        // Una instalación de antes: las 10 de siempre, una renombrada por el usuario.
        db.categories().insertAll(Seed.categories().filter { it.name !in added && it.name != "Combustible" }.map { if (it.name == "Ocio") it.copy(name = "Planes") else it })
        repeat(2) { MIGRATION_3_4.migrate(db.openHelper.writableDatabase) }
        val names = db.categories().all().sortedBy { it.sortOrder }.map { it.name }
        assertEquals(13, names.size)
        assertEquals(added + "Otros", names.takeLast(4))
        assertEquals(true, "Planes" in names && "Ocio" !in names)
        db.close()
    }
}

@RunWith(RobolectricTestRunner::class)
class FuelCategoryTest {
    @Test
    fun freshInstallHasFuelRightAfterTransportWithItsIcons() = runTest {
        val db = testDb(); Seed.populate(db)
        val cats = db.categories().all().sortedBy { it.sortOrder }
        val i = cats.indexOfFirst { it.name == "Transporte" }
        assertEquals("Combustible", cats[i + 1].name)
        assertEquals("LocalGasStation", cats[i + 1].iconKey)
        assertEquals("DirectionsBus", cats[i].iconKey)
        db.close()
    }

    @Test
    fun upgradeAddsFuelAfterTransportOnceAndChangesTheTransportIcon() = runTest {
        val db = testDb()
        // Instalación de antes: Transporte con el icono del surtidor.
        val before = listOf("Supermercado" to "ShoppingCart", "Transporte" to "LocalGasStation", "Hogar" to "Home", "Otros" to "MoreHoriz")
        db.categories().insertAll(before.mapIndexed { i, (n, ic) -> CategoryEntity(name = n, iconKey = ic, sortOrder = i) })
        repeat(2) { MIGRATION_4_5.migrate(db.openHelper.writableDatabase) }
        val cats = db.categories().all().sortedBy { it.sortOrder }
        assertEquals(listOf("Supermercado", "Transporte", "Combustible", "Hogar", "Otros"), cats.map { it.name })
        assertEquals(listOf("ShoppingCart", "DirectionsBus", "LocalGasStation", "Home", "MoreHoriz"), cats.map { it.iconKey })
        db.close()
    }

    @Test
    fun upgradeKeepsATransportIconTheUserChose() = runTest {
        val db = testDb()
        db.categories().insertAll(listOf(CategoryEntity(name = "Transporte", iconKey = "Train", sortOrder = 0)))
        MIGRATION_4_5.migrate(db.openHelper.writableDatabase)
        assertEquals("Train", db.categories().findByName("Transporte")!!.iconKey)
        db.close()
    }
}
