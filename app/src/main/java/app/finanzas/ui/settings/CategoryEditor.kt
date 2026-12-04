package app.finanzas.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.finanzas.data.CategoryEntity
import app.finanzas.ui.change
import app.finanzas.ui.components.CategoryIcon
import app.finanzas.ui.components.IconPickerDialog
import app.finanzas.ui.components.LocalContainer
import app.finanzas.ui.theme.Calma

/** Lista de categorías: tocar para renombrar o cambiar el icono; también crear y archivar. */
@Composable
fun CategoryEditor(onDismiss: () -> Unit) {
    val c = LocalContainer.current
    val cats by c.db.categories().observeAll().collectAsState(initial = emptyList())
    var editing by remember { mutableStateOf<CategoryEntity?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Calma.surface,
        title = { Text("Categorías") },
        text = {
            LazyColumn(Modifier.heightIn(max = 440.dp)) {
                items(cats, key = { it.id }) { cat ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { editing = cat }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CategoryIcon(cat.iconKey)
                        Text(cat.name, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { editing = CategoryEntity(name = "", iconKey = "MoreHoriz", sortOrder = (cats.maxOfOrNull { it.sortOrder } ?: 0) + 1) }) { Text("+ Nueva") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
    editing?.let { EditCategory(it, canArchive = it.id != 0L && cats.size > 1) { editing = null } }
}

@Composable
private fun EditCategory(cat: CategoryEntity, canArchive: Boolean, onDismiss: () -> Unit) {
    val c = LocalContainer.current
    var name by remember { mutableStateOf(cat.name) }
    var icon by remember { mutableStateOf(cat.iconKey) }
    var picking by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Calma.surface,
        title = { Text(if (cat.id == 0L) "Nueva categoría" else "Editar categoría") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CategoryIcon(icon, Modifier.clickable { picking = true })
                    TextButton(onClick = { picking = true }) { Text("Cambiar icono") }
                }
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Nombre") }, singleLine = true, shape = RoundedCornerShape(14.dp))
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { c.change { db.categories().upsert(cat.copy(name = name.trim(), iconKey = icon)) }; onDismiss() }) { Text("Guardar") }
        },
        dismissButton = {
            if (canArchive) TextButton(onClick = { c.change { db.categories().upsert(cat.copy(archived = true)) }; onDismiss() }) { Text("Archivar", color = Calma.warnText) }
            else TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
    if (picking) IconPickerDialog(icon, { picking = false }) { icon = it }
}
