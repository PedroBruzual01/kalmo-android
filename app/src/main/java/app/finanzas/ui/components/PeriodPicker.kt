package app.finanzas.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.finanzas.budget.CycleRange
import app.finanzas.ui.theme.Calma
import java.time.LocalDate

/** «‹ 27 nov – 28 dic ›»: el periodo que se mira y flechas al de antes y al de después (null = no hay más). */
@Composable
fun PeriodPicker(period: CycleRange, isCurrent: Boolean, onPrevious: (() -> Unit)?, onNext: (() -> Unit)?) {
    val year = LocalDate.now().year
    fun label(d: LocalDate) = shortDate(d) + if (d.year != year) " ${d.year}" else ""
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onPrevious?.invoke() }, enabled = onPrevious != null) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Periodo anterior") }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${label(period.start)} – ${label(period.endInclusive)}", style = MaterialTheme.typography.titleSmall)
            if (isCurrent) Text("Periodo actual", style = MaterialTheme.typography.bodySmall, color = Calma.muted)
        }
        IconButton(onClick = { onNext?.invoke() }, enabled = onNext != null) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Periodo siguiente") }
    }
}
