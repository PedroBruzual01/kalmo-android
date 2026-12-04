package app.finanzas

import androidx.compose.ui.graphics.Color
import app.finanzas.ui.theme.Calma
import org.junit.Assert.assertEquals
import org.junit.Test

class SmokeTest {
    @Test
    fun accentIsCalmaGreen() {
        assertEquals(Color(0xFF1E6B52), Calma.accent)
    }
}
