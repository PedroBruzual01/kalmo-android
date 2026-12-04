package app.finanzas.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.finanzas.R

/** Tokens de la dirección visual "Calma" (docs/producto.md §6). Solo tema claro en la v1. */
object Calma {
    val background = Color(0xFFF6F5F2)
    val surface = Color(0xFFFFFFFF)
    val ink = Color(0xFF15171C)
    val muted = Color(0xFF5D626C)
    val line = Color(0xFFE6E4DF)
    val track = Color(0xFFECEAE5)
    val accent = Color(0xFF1E6B52)
    val accentDark = Color(0xFF14503D)
    val accentSoft = Color(0xFFE3EFE9)
    val warnText = Color(0xFF9A4508)
    val warnBar = Color(0xFFC2600F)
    val warnSoft = Color(0xFFFBEBDD)
}

@OptIn(ExperimentalTextApi::class)
private fun inter(weight: Int) = Font(
    R.font.inter_variable,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

val Inter = FontFamily(inter(400), inter(500), inter(600), inter(700))

/** Cifras con ancho fijo para que los importes no "bailen" al cambiar. */
val Numbers = TextStyle(fontFamily = Inter, fontFeatureSettings = "tnum")

private val typography = Typography().run {
    copy(
        displayLarge = displayLarge.copy(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 56.sp, letterSpacing = (-1.5).sp),
        headlineSmall = headlineSmall.copy(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 26.sp),
        titleLarge = titleLarge.copy(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 22.sp),
        titleMedium = titleMedium.copy(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 17.sp),
        titleSmall = titleSmall.copy(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
        bodyLarge = bodyLarge.copy(fontFamily = Inter, fontSize = 16.sp),
        bodyMedium = bodyMedium.copy(fontFamily = Inter, fontSize = 15.sp),
        bodySmall = bodySmall.copy(fontFamily = Inter, fontSize = 13.sp),
        labelLarge = labelLarge.copy(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
        labelMedium = labelMedium.copy(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
        labelSmall = labelSmall.copy(fontFamily = Inter, fontSize = 11.sp),
    )
}

@Composable
fun CalmaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Calma.accent,
            onPrimary = Color.White,
            primaryContainer = Calma.accentSoft,
            onPrimaryContainer = Calma.accentDark,
            background = Calma.background,
            onBackground = Calma.ink,
            surface = Calma.surface,
            onSurface = Calma.ink,
            surfaceVariant = Calma.background,
            onSurfaceVariant = Calma.muted,
            outline = Calma.line,
            outlineVariant = Calma.line,
            error = Calma.warnText,
            errorContainer = Calma.warnSoft,
        ),
        typography = typography,
        content = content,
    )
}
