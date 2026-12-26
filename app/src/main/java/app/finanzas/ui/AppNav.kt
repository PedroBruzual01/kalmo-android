package app.finanzas.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.finanzas.capture.Extras
import app.finanzas.data.MovementEntity
import app.finanzas.domain.Kind
import app.finanzas.ui.components.LocalContainer
import app.finanzas.ui.components.Motion
import app.finanzas.ui.components.navEnter
import app.finanzas.ui.components.navExit
import app.finanzas.ui.components.navPopEnter
import app.finanzas.ui.components.navPopExit
import app.finanzas.ui.components.pressScale
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.graphicsLayer
import app.finanzas.ui.entry.EntryScreen
import app.finanzas.domain.Method
import androidx.navigation.NavType
import androidx.navigation.navArgument
import app.finanzas.ui.home.HomeScreen
import app.finanzas.ui.limits.LimitsScreen
import app.finanzas.ui.settings.SettingsScreen
import app.finanzas.ui.stats.StatsScreen
import androidx.compose.foundation.layout.ColumnScope
import app.finanzas.ui.debts.DebtsScreen
import app.finanzas.ui.movements.DiscardedScreen
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import app.finanzas.ui.movements.EditMovementSheet
import app.finanzas.ui.movements.MovementsScreen
import app.finanzas.ui.review.ReviewScreen
import app.finanzas.ui.theme.Calma

/** Petición de apertura desde un aviso o el botón del panel (qué pantalla, qué movimiento). */
data class OpenRequest(val open: String?, val movementId: Long?, val nonce: Long = System.nanoTime())

object Routes {
    const val HOME = "home"
    const val MOVEMENTS = "movements"
    const val LIMITS = "limits"
    const val STATS = "stats"
    const val SETTINGS = "settings"
    const val REVIEW = "review"
    const val DISCARDED = "discarded"
    const val DEBTS = "debts"
    const val ENTRY = "entry?method={method}"
    fun entry(method: Method = Method.CARD) = "entry?method=${method.name}"
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab(Routes.HOME, "Inicio", Icons.Outlined.Home),
    Tab(Routes.MOVEMENTS, "Movimientos", Icons.AutoMirrored.Outlined.ReceiptLong),
    Tab(Routes.LIMITS, "Límites", Icons.Outlined.TrackChanges),
    Tab(Routes.STATS, "Estadísticas", Icons.Outlined.BarChart),
)

@Composable
fun AppRoot(
    request: OpenRequest?,
    onExport: () -> Unit = {},
    settingsExtra: @Composable ColumnScope.() -> Unit = {},
) {
    val container = LocalContainer.current
    val nav = rememberNavController()
    val home by remember { container.homeState() }.collectAsState(initial = null)
    val categoryList by container.db.categories().observeAll().collectAsState(initial = emptyList())
    val categories = remember(categoryList) { categoryList.associateBy { it.id } }
    var editing by remember { mutableStateOf<Pair<Long, Kind?>?>(null) }

    LaunchedEffect(request) {
        val r = request ?: return@LaunchedEffect
        when {
            r.open == Extras.OPEN_REVIEW -> nav.navigate(Routes.REVIEW) { launchSingleTop = true }
            r.open == Extras.OPEN_ENTRY -> nav.navigate(Routes.entry()) { launchSingleTop = true }
            r.open == Extras.OPEN_INCOME && r.movementId != null -> editing = r.movementId to Kind.REFUND
            r.movementId != null -> editing = r.movementId to null
        }
    }

    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val openEdit: (MovementEntity, Kind?) -> Unit = { m, k -> editing = m.id to k }

    val debts by remember { container.openDebts() }.collectAsState(initial = emptyList())
    val prepaid by remember { container.prepaidMatcher() }.collectAsState(initial = { null })
    val openDebts = { nav.navigate(Routes.DEBTS) { launchSingleTop = true } }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val onUndoable: Undoable = { message, undo ->
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            if (snackbar.showSnackbar(message, "Deshacer", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) container.change(undo)
        }
    }

    Scaffold(
        containerColor = Calma.background,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = { if (TABS.any { it.route == route }) BottomBar(route, nav) { nav.navigate(Routes.entry()) } },
    ) { padding ->
        val isTab: (String?) -> Boolean = { r -> TABS.any { it.route == r } }
        NavHost(
            nav, startDestination = Routes.HOME, Modifier.fillMaxSize(),
            enterTransition = { navEnter(isTab) }, exitTransition = { navExit(isTab) },
            popEnterTransition = { navPopEnter(isTab) }, popExitTransition = { navPopExit(isTab) },
        ) {
            composable(Routes.HOME) {
                HomeScreen(home, categories, onReview = { nav.navigate(Routes.REVIEW) }, onOpenMovement = { openEdit(it, null) }, onSettings = { nav.navigate(Routes.SETTINGS) }, debts = debts, onDebts = openDebts, contentPadding = padding)
            }
            composable(Routes.MOVEMENTS) { MovementsScreen(categories, { openEdit(it, null) }, openDebts, { nav.navigate(Routes.DISCARDED) { launchSingleTop = true } }, padding, home?.cycle) }
            composable(Routes.DEBTS) { DebtsScreen(debts, { openEdit(it, null) }, onUndoable, onBack = { nav.popBackStack() }, contentPadding = padding) }
            composable(Routes.DISCARDED) { DiscardedScreen(onBack = { nav.popBackStack() }, contentPadding = padding) }
            composable(Routes.REVIEW) {
                ReviewScreen(home, categories, onBack = { nav.popBackStack() }, onEdit = openEdit, onAdd = { nav.navigate(Routes.entry(it)) }, onUndoable = onUndoable, debts = debts, prepaid = prepaid, contentPadding = padding)
            }
            composable(Routes.LIMITS) { LimitsScreen(home, categoryList, padding) }
            composable(Routes.STATS) { StatsScreen(categoryList, onExport, padding) }
            composable(Routes.SETTINGS) { SettingsScreen(padding, onBack = { nav.popBackStack() }, extraSections = settingsExtra) }
            composable(Routes.ENTRY, arguments = listOf(navArgument("method") { type = NavType.StringType; defaultValue = Method.CARD.name })) { entry ->
                val method = runCatching { Method.valueOf(entry.arguments?.getString("method").orEmpty()) }.getOrDefault(Method.CARD)
                EntryScreen(method) { nav.popBackStack() }
            }
        }
    }

    editing?.let { (id, kind) -> EditMovementSheet(id, categoryList, kind, onUndoable) { editing = null } }
}

@Composable
private fun BottomBar(route: String?, nav: NavHostController, onAdd: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Calma.surface).navigationBarsPadding()) {
        HorizontalDivider(color = Calma.line)
        Row(Modifier.fillMaxWidth().height(72.dp), verticalAlignment = Alignment.CenterVertically) {
            TABS.take(2).forEach { TabItem(it, route == it.route, nav) }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                val press = remember { MutableInteractionSource() }
                FloatingActionButton(
                    onClick = onAdd, shape = CircleShape, containerColor = Calma.accent, contentColor = Color.White, interactionSource = press,
                    elevation = FloatingActionButtonDefaults.elevation(2.dp), modifier = Modifier.size(58.dp).offset(y = (-14).dp).pressScale(press, 0.9f),
                ) { Icon(Icons.Outlined.Add, contentDescription = "Añadir gasto", Modifier.size(28.dp)) }
            }
            TABS.drop(2).forEach { TabItem(it, route == it.route, nav) }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.TabItem(tab: Tab, selected: Boolean, nav: NavHostController) {
    val color by animateColorAsState(if (selected) Calma.accent else Calma.muted, tween(Motion.MEDIUM), label = "tabColor")
    val lift by animateFloatAsState(if (selected) 1.12f else 1f, Motion.soft(), label = "tabIcon")
    Column(
        Modifier.weight(1f).height(72.dp).selectable(selected = selected, role = Role.Tab) {
            nav.navigate(tab.route) {
                popUpTo(Routes.HOME) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        Icon(tab.icon, contentDescription = null, tint = color, modifier = Modifier.graphicsLayer { scaleX = lift; scaleY = lift })
        Text(tab.label, color = color, style = MaterialTheme.typography.labelSmall, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}
