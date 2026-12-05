package app.finanzas.ui.components

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import app.finanzas.domain.formatEuros
import kotlinx.coroutines.delay

/**
 * Movimiento de la app: rápido y suave, nunca decorativo. Las duraciones pasan por la escala de animación
 * del sistema, así que si el usuario las quita en Android, aquí también desaparecen.
 */
object Motion {
    const val SHORT = 180
    const val MEDIUM = 320
    const val LONG = 700
    val easing = FastOutSlowInEasing
    fun <T> soft() = spring<T>(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)

    // Pantallas de las pestañas: fundido con un leve zoom. Pantallas que se abren encima (repaso, ajustes): entran desde la derecha.
    fun tabEnter(): EnterTransition = fadeIn(tween(MEDIUM, easing = easing)) + scaleIn(tween(MEDIUM, easing = easing), initialScale = 0.97f)
    fun tabExit(): ExitTransition = fadeOut(tween(SHORT))
    fun pushEnter(): EnterTransition = slideInHorizontally(tween(MEDIUM, easing = easing)) { it / 3 } + fadeIn(tween(MEDIUM))
    fun pushExit(): ExitTransition = slideOutHorizontally(tween(MEDIUM, easing = easing)) { -it / 8 } + fadeOut(tween(SHORT))
    fun popEnter(): EnterTransition = slideInHorizontally(tween(MEDIUM, easing = easing)) { -it / 8 } + fadeIn(tween(MEDIUM))
    fun popExit(): ExitTransition = slideOutHorizontally(tween(MEDIUM, easing = easing)) { it / 3 } + fadeOut(tween(SHORT))
}

/** Entre pestañas se funde; hacia una pantalla "encima" se desliza. */
fun AnimatedContentTransitionScope<NavBackStackEntry>.navEnter(isTab: (String?) -> Boolean): EnterTransition =
    if (isTab(targetState.destination.route) && isTab(initialState.destination.route)) Motion.tabEnter() else Motion.pushEnter()

fun AnimatedContentTransitionScope<NavBackStackEntry>.navExit(isTab: (String?) -> Boolean): ExitTransition =
    if (isTab(targetState.destination.route) && isTab(initialState.destination.route)) Motion.tabExit() else Motion.pushExit()

/** Al volver atrás, lo mismo al revés. */
fun AnimatedContentTransitionScope<NavBackStackEntry>.navPopEnter(isTab: (String?) -> Boolean): EnterTransition =
    if (isTab(targetState.destination.route) && isTab(initialState.destination.route)) Motion.tabEnter() else Motion.popEnter()

fun AnimatedContentTransitionScope<NavBackStackEntry>.navPopExit(isTab: (String?) -> Boolean): ExitTransition =
    if (isTab(targetState.destination.route) && isTab(initialState.destination.route)) Motion.tabExit() else Motion.popExit()

/** Al tocar, el elemento se hunde un poco y vuelve con un pequeño rebote. */
fun Modifier.pressScale(interaction: InteractionSource, pressed: Float = 0.96f): Modifier = composed {
    val isPressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (isPressed) pressed else 1f, Motion.soft(), label = "press")
    graphicsLayer { scaleX = scale; scaleY = scale }
}

/**
 * Aparece subiendo y fundiéndose, escalonado por `index`. Solo la primera vez: al volver a la pantalla
 * o al girar el móvil no se repite.
 */
fun Modifier.appear(index: Int = 0): Modifier = composed {
    var played by rememberSaveable { mutableStateOf(false) }
    val progress = remember { Animatable(if (played) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!played) {
            delay(index * 60L)
            progress.animateTo(1f, tween(Motion.MEDIUM + 80, easing = Motion.easing))
            played = true
        }
    }
    graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 16.dp.toPx()
    }
}

/** Importe que cuenta hasta su valor: desde 0 la primera vez, y desde el anterior cuando cambia. */
@Composable
fun AnimatedEuros(cents: Long, style: TextStyle, color: Color, decimals: Boolean = true, modifier: Modifier = Modifier) {
    var from by remember { mutableLongStateOf(0L) }
    var shown by remember { mutableLongStateOf(0L) }
    val t = remember { Animatable(0f) }
    LaunchedEffect(cents) {
        from = shown
        t.snapTo(0f)
        t.animateTo(1f, tween(Motion.LONG, easing = Motion.easing)) { shown = from + ((cents - from) * value).toLong() }
        shown = cents
    }
    // El lector de pantalla oye el importe final, no la cuenta.
    Text(formatEuros(shown, decimals), modifier.clearAndSetSemantics { contentDescription = formatEuros(cents, decimals) }, style = style, color = color)
}
