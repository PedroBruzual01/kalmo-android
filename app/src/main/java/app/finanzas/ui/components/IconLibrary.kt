package app.finanzas.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.finanzas.ui.theme.Calma

/**
 * Biblioteca de iconos para categorías (nombres de Material Icons, estilo de trazo).
 * Los que no existan en la versión instalada se descartan solos.
 */
val ICON_NAMES = listOf(
    "ShoppingCart", "LocalGroceryStore", "Storefront", "BakeryDining", "Restaurant", "RestaurantMenu", "LocalDining",
    "LunchDining", "DinnerDining", "RamenDining", "LocalPizza", "Fastfood", "Tapas", "SetMeal", "LocalCafe", "Icecream",
    "Cake", "LocalBar", "SportsBar", "WineBar", "Liquor", "Nightlife", "LocalGasStation", "EvStation", "DirectionsCar",
    "CarRepair", "LocalParking", "LocalTaxi", "DirectionsBus", "Train", "Subway", "Tram", "Flight", "TwoWheeler",
    "PedalBike", "ElectricScooter", "Home", "House", "Apartment", "Cottage", "Key", "Chair", "Bed", "Kitchen",
    "LocalLaundryService", "CleaningServices", "Yard", "Build", "Handyman", "Plumbing", "ElectricalServices", "Lightbulb",
    "WaterDrop", "Bolt", "LocalFireDepartment", "Wifi", "Router", "Phone", "PhoneIphone", "SimCard", "Celebration",
    "Movie", "TheaterComedy", "MusicNote", "Headphones", "SportsEsports", "Casino", "LocalActivity", "ConfirmationNumber",
    "Tv", "Palette", "Brush", "CameraAlt", "Photo", "MenuBook", "LibraryBooks", "School", "ShoppingBag", "LocalMall",
    "Checkroom", "Diamond", "Watch", "Laptop", "Computer", "Print", "FitnessCenter", "SportsSoccer", "SportsTennis",
    "Pool", "Hiking", "DirectionsRun", "SelfImprovement", "Spa", "ContentCut", "Face", "LocalHospital", "LocalPharmacy",
    "MedicalServices", "Healing", "Vaccines", "Psychology", "Subscriptions", "Cloud", "Receipt", "Description",
    "CardGiftcard", "Redeem", "LocalFlorist", "VolunteerActivism", "Favorite", "Pets", "ChildCare", "Toys",
    "BeachAccess", "Luggage", "Hotel", "Map", "Public", "Park", "Savings", "AccountBalance", "AccountBalanceWallet",
    "CreditCard", "Payments", "RequestQuote", "Euro", "TrendingUp", "ShowChart", "Percent", "Work", "BusinessCenter",
    "Gavel", "Policy", "Security", "Shield", "Umbrella", "LocalShipping", "Inventory", "LocalPostOffice", "Mail",
    "Event", "CalendarMonth", "Schedule", "Alarm", "Star", "EmojiEvents", "Construction", "Agriculture", "Church",
    "MoreHoriz",
)

private val SEARCH_HINTS = mapOf(
    "comida" to listOf("Restaurant", "LocalDining", "Fastfood", "LunchDining", "DinnerDining", "LocalPizza", "BakeryDining"),
    "cafe" to listOf("LocalCafe"), "bar" to listOf("LocalBar", "SportsBar", "WineBar", "Liquor", "Nightlife"),
    "coche" to listOf("DirectionsCar", "CarRepair", "LocalGasStation", "LocalParking", "EvStation"),
    "casa" to listOf("Home", "House", "Apartment", "Cottage", "Key", "Chair", "Bed", "Kitchen"),
    "salud" to listOf("LocalHospital", "LocalPharmacy", "MedicalServices", "Healing", "Vaccines", "Psychology"),
    "deporte" to listOf("FitnessCenter", "SportsSoccer", "SportsTennis", "Pool", "Hiking", "DirectionsRun"),
    "viaje" to listOf("Flight", "Luggage", "Hotel", "BeachAccess", "Map", "Public"),
    "dinero" to listOf("Savings", "AccountBalance", "AccountBalanceWallet", "CreditCard", "Payments", "Euro"),
    "regalo" to listOf("CardGiftcard", "Redeem", "LocalFlorist", "Celebration"),
    "ropa" to listOf("Checkroom", "ShoppingBag", "LocalMall", "Diamond", "Watch"),
    "ocio" to listOf("Movie", "TheaterComedy", "MusicNote", "SportsEsports", "Celebration", "LocalActivity", "Casino"),
)

@Composable
fun IconPickerDialog(current: String?, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    val available = remember { ICON_NAMES.filter { iconFor(it) !== iconFor(null) || it == "MoreHoriz" } }
    val q = app.finanzas.domain.stripAccents(query.trim().lowercase())
    val shown = if (q.isEmpty()) available else {
        val hinted = SEARCH_HINTS.filterKeys { it.startsWith(q) || q.startsWith(it) }.values.flatten()
        available.filter { it.lowercase().contains(q) || it in hinted }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Calma.surface,
        title = { Text("Elige un icono") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text("Buscar: comida, coche, casa…") }, singleLine = true, shape = RoundedCornerShape(14.dp))
                LazyVerticalGrid(GridCells.Adaptive(52.dp), Modifier.fillMaxWidth().height(320.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(shown) { name ->
                        val selected = name == current
                        Box(
                            Modifier.size(52.dp).clip(RoundedCornerShape(12.dp))
                                .background(if (selected) Calma.accentSoft else Calma.background)
                                .border(if (selected) 2.dp else 0.dp, if (selected) Calma.accent else Calma.background, RoundedCornerShape(12.dp))
                                .clickable { onPick(name); onDismiss() }
                                .semantics { contentDescription = name },
                            contentAlignment = Alignment.Center,
                        ) { Icon(iconFor(name), contentDescription = null, tint = Calma.accent) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}
