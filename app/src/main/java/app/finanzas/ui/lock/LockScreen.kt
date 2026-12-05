package app.finanzas.ui.lock

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.finanzas.security.Pin
import app.finanzas.security.lockoutRemaining
import app.finanzas.ui.components.LocalContainer
import app.finanzas.ui.components.Motion
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import app.finanzas.ui.theme.Calma
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant

/** Seis puntos y un teclado numérico grande. `onComplete` recibe el PIN al llegar a 6 dígitos. */
@Composable
fun PinPad(title: String, subtitle: String?, error: String?, enabled: Boolean = true, onComplete: (String) -> Unit) {
    var digits by remember { mutableStateOf("") }
    LaunchedEffect(error) { if (error != null) digits = "" }
    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Calma.muted, textAlign = TextAlign.Center)
        // PIN incorrecto: los puntos tiemblan de lado a lado.
        val shake = remember { Animatable(0f) }
        LaunchedEffect(error) {
            if (error != null) shake.animateTo(0f, keyframes { durationMillis = 420; 0f at 0; -14f at 60; 12f at 120; -10f at 180; 8f at 240; -4f at 300; 0f at 420 })
        }
        Row(
            Modifier.graphicsLayer { translationX = shake.value * density }.semantics { contentDescription = "${digits.length} de 6 dígitos" },
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            repeat(6) { i ->
                val filled = i < digits.length
                val fill by animateColorAsState(if (filled) Calma.accent else Calma.surface, tween(Motion.SHORT), label = "dot")
                val edge by animateColorAsState(if (filled) Calma.accent else Calma.line, tween(Motion.SHORT), label = "dotEdge")
                val scale by animateFloatAsState(if (filled) 1f else 0.85f, Motion.soft(), label = "dotScale")
                Box(Modifier.size(14.dp).graphicsLayer { scaleX = scale; scaleY = scale }.clip(CircleShape).background(fill).border(1.5.dp, edge, CircleShape))
            }
        }
        Text(error ?: " ", color = Calma.warnText, style = MaterialTheme.typography.bodySmall)
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "<")
        keys.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                row.forEach { k ->
                    Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                        when (k) {
                            "" -> Unit
                            "<" -> TextButton(onClick = { digits = digits.dropLast(1) }, enabled = enabled, modifier = Modifier.size(72.dp)) {
                                Icon(Icons.AutoMirrored.Outlined.Backspace, contentDescription = "Borrar", tint = Calma.ink)
                            }
                            else -> TextButton(
                                onClick = {
                                    if (digits.length < 6) digits += k
                                    // Se vacía al completar: el siguiente paso (repetir, PIN nuevo) empieza en blanco.
                                    if (digits.length == 6) { val pin = digits; digits = ""; onComplete(pin) }
                                },
                                enabled = enabled, modifier = Modifier.size(72.dp).clip(CircleShape).background(Calma.surface),
                            ) { Text(k, style = MaterialTheme.typography.titleLarge, color = Calma.ink) }
                        }
                    }
                }
            }
        }
    }
}

/** Pantalla de bloqueo: pide el PIN; tras 5 fallos, espera de 30 s. */
@Composable
fun LockScreen(onUnlocked: () -> Unit) {
    val c = LocalContainer.current
    val stored by c.settings.pinHash.collectAsState(initial = null)
    var failures by remember { mutableIntStateOf(0) }
    var lastFailure by remember { mutableStateOf(Instant.EPOCH) }
    var error by remember { mutableStateOf<String?>(null) }
    var waitSeconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(failures) {
        var left = lockoutRemaining(failures, lastFailure, Instant.now())
        while (!left.isZero) {
            waitSeconds = left.toSeconds().toInt().coerceAtLeast(1)
            delay(1000)
            left = lockoutRemaining(failures, lastFailure, Instant.now())
        }
        waitSeconds = 0
    }
    var checking by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(checking) {
        val pin = checking ?: return@LaunchedEffect
        val ok = stored?.let { s -> withContext(Dispatchers.Default) { Pin.verify(pin, s) } } ?: false
        if (ok) onUnlocked() else {
            failures++; lastFailure = Instant.now(); error = "PIN incorrecto"
        }
        checking = null
    }
    Column(Modifier.fillMaxSize().background(Calma.background).systemBarsPadding(), verticalArrangement = Arrangement.Center) {
        PinPad(
            title = "Kalmo",
            subtitle = if (waitSeconds > 0) "Demasiados intentos. Espera $waitSeconds s." else "Introduce tu PIN",
            error = error,
            enabled = waitSeconds == 0 && checking == null,
        ) { pin -> error = null; checking = pin }
        Spacer(Modifier.height(24.dp))
    }
}
