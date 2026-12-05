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
        db.categories().insertAll(Seed.categories().filter { it.name !in added }.map { if (it.name == "Ocio") it.copy(name = "Planes") else it })
        repeat(2) { MIGRATION_3_4.migrate(db.openHelper.writableDatabase) }
        val names = db.categories().all().sortedBy { it.sortOrder }.map { it.name }
        assertEquals(13, names.size)
        assertEquals(added + "Otros", names.takeLast(4))
        assertEquals(true, "Planes" in names && "Ocio" !in names)
        db.close()
    }
}
