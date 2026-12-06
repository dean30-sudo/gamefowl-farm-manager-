package com.dean.gamefowlmanager.feature.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dean.gamefowlmanager.R
import com.dean.gamefowlmanager.ui.components.*
import com.dean.gamefowlmanager.ui.theme.GfmRadius
import com.dean.gamefowlmanager.ui.theme.GfmSpacing
import java.util.Locale

@Composable
fun HomeScreen(
    onNavigateBirds: () -> Unit,
    onNavigateBreeding: () -> Unit,
    onNavigateHatch: () -> Unit,
    onNavigateHealth: () -> Unit,
    onNavigateInventory: () -> Unit,
    onNavigateFeeding: () -> Unit,
    onNavigateReports: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var farmName by remember { mutableStateOf("") }
    var farmLocation by remember { mutableStateOf("") }
    var ownerName by remember { mutableStateOf("") }
    var setupError by remember { mutableStateOf<String?>(null) }
    var isCreatingFarm by remember { mutableStateOf(false) }
    var reminderError by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(GfmSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(GfmSpacing.md)
    ) {
        if (state.isLoading) {
            GfmLoadingState()
            return@Column
        }

        if (!state.hasFarm) {
            GfmSectionHeader(
                title = "Welcome to Gamefowl Farm Manager",
                subtitle = "Offline-first farm operations workspace. Initialize your farm and owner identity to begin."
            )
            GfmCard {
                Text("Initialize Local Farm Workspace", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = farmName,
                    onValueChange = { farmName = it },
                    label = { Text("Farm Name *") },
                    placeholder = { Text("e.g., Highland Heritage Yard") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = farmLocation,
                    onValueChange = { farmLocation = it },
                    label = { Text("Location / Province (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = ownerName,
                    onValueChange = { ownerName = it },
                    label = { Text("Primary Farm Owner Name *") },
                    placeholder = { Text("Used for C-07 & C-10 approvals") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                setupError?.let { GfmBanner("Workspace Setup Error", it, StatusTone.CRITICAL) }
                Button(
                    onClick = {
                        isCreatingFarm = true
                        viewModel.initializeFarm(farmName, farmLocation, ownerName) { err ->
                            isCreatingFarm = false
                            setupError = err
                        }
                    },
                    enabled = !isCreatingFarm && farmName.isNotBlank() && ownerName.isNotBlank(),
                    shape = RoundedCornerShape(GfmRadius.sm),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isCreatingFarm) "Creating..." else "Create Farm & Owner Profile")
                }
            }
            return@Column
        }

        // 1. Single-farm Command Center Header
        GfmSectionHeader(
            title = "Farm Command Center",
            subtitle = "${state.activeFarmName}${if (state.activeFarmLocation.isNotBlank()) " · ${state.activeFarmLocation}" else ""}"
        )


        // 2. Global Offline Search across Birds, Health Cases, and Inventory SKUs
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            label = { Text("Search birds, health cases, inventory SKUs") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = "Search") },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        val trimmedQuery = searchQuery.trim()
        if (trimmedQuery.isNotEmpty()) {
            val matchedBirds = remember(state.birds, trimmedQuery) {
                state.birds.filter {
                    it.wingBand.contains(trimmedQuery, true) ||
                        it.callName.contains(trimmedQuery, true) ||
                        it.legBand.contains(trimmedQuery, true)
                }.take(4)
            }
            val matchedHealth = remember(state.healthCases, trimmedQuery) {
                state.healthCases.filter {
                    it.title.contains(trimmedQuery, true) || it.notes.contains(trimmedQuery, true)
                }.take(4)
            }
            val matchedItems = remember(state.itemBalances, trimmedQuery) {
                state.itemBalances.filter {
                    it.sku.contains(trimmedQuery, true) || it.name.contains(trimmedQuery, true)
                }.take(4)
            }
            val totalMatches = matchedBirds.size + matchedHealth.size + matchedItems.size

            GfmCard(tonal = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Offline Search Results ($totalMatches shown)", style = MaterialTheme.typography.titleMedium)
                    GfmStatusText("LOCAL INDEX", StatusTone.NOMINAL)
                }
                if (totalMatches == 0) {
                    Text(
                        "No local Room records match '$trimmedQuery'.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    if (matchedBirds.isNotEmpty()) {
                        SearchResultGroupHeader("Birds (${matchedBirds.size})", "Open Birds", onNavigateBirds)
                        matchedBirds.forEach { b ->
                            Text("• ${b.wingBand} · ${b.callName} (${b.sex})", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (matchedHealth.isNotEmpty()) {
                        SearchResultGroupHeader("Health Cases (${matchedHealth.size})", "Open Health", onNavigateHealth)
                        matchedHealth.forEach { hc ->
                            Text("• ${hc.title} [${hc.status} · ${hc.severity}]", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (matchedItems.isNotEmpty()) {
                        SearchResultGroupHeader("Inventory (${matchedItems.size})", "Open Stock", onNavigateInventory)
                        matchedItems.forEach { item ->
                            Text(
                                "• ${item.sku} · ${item.name} (${String.format(Locale.US, "%.1f", item.onHandQty)} ${item.unit})",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        }

        // 3. Priority Attention Queue (shown only when real operational alerts exist)
        val hasPriorityAlerts = state.unresolvedCorrectionCount > 0 ||
            state.criticalHealthCases.isNotEmpty() ||
            state.lowStockItems.isNotEmpty()

        if (hasPriorityAlerts) {
            if (state.criticalHealthCases.isNotEmpty()) {
                GfmBanner(
                    title = "Isolated / High-Severity Health Alerts (${state.criticalHealthCases.size})",
                    message = state.criticalHealthCases.take(2).joinToString(" · ") { "${it.title} (${it.status})" },
                    tone = StatusTone.CRITICAL,
                    actionLabel = "Inspect",
                    onAction = onNavigateHealth
                )
            }
            if (state.unresolvedCorrectionCount > 0) {
                GfmBanner(
                    title = "C-07 Correction Cases Pending (${state.unresolvedCorrectionCount})",
                    message = "Last valid bird status remains projected until an independent reviewer resolves pending correction cases.",
                    tone = StatusTone.WARNING,
                    actionLabel = "Review",
                    onAction = onNavigateBirds
                )
            }
            if (state.lowStockItems.isNotEmpty()) {
                GfmBanner(
                    title = "Low-Stock Threshold Alerts (${state.lowStockItems.size})",
                    message = state.lowStockItems.take(3).joinToString(" · ") { "${it.sku}: ${it.onHandQty} ${it.unit}" },
                    tone = StatusTone.WARNING,
                    actionLabel = "Restock",
                    onAction = onNavigateInventory
                )
            }
        }

        // 4. Primary 2x2 Operational KPI Grid
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GfmSpacing.md)
        ) {
            GfmStatTile(
                label = "Registered Flock",
                value = state.birdCount.toString(),
                supporting = "${state.activeBirdCount} active · ${state.unresolvedCorrectionCount} C-07 open",
                tone = if (state.unresolvedCorrectionCount > 0) StatusTone.WARNING else StatusTone.NOMINAL,
                modifier = Modifier.weight(1f)
            )
            GfmStatTile(
                label = "Breeding Pairings",
                value = state.pairingCount.toString(),
                supporting = "${state.activePairingCount} planned/in-progress",
                tone = StatusTone.NOMINAL,
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GfmSpacing.md)
        ) {
            GfmStatTile(
                label = "Unidentified Chicks",
                value = state.unidentifiedChickCount.toString(),
                supporting = "${state.activeIncubationCount} incubating · ${String.format(Locale.US, "%.1f", state.hatchRatePercent)}% hatch",
                tone = StatusTone.NOMINAL,
                modifier = Modifier.weight(1f)
            )
            GfmStatTile(
                label = "Open Health Cases",
                value = state.openHealthCaseCount.toString(),
                supporting = "${state.lowStockItems.size} low-stock items",
                tone = when {
                    state.criticalHealthCases.isNotEmpty() -> StatusTone.CRITICAL
                    state.openHealthCaseCount > 0 || state.lowStockItems.isNotEmpty() -> StatusTone.WARNING
                    else -> StatusTone.NOMINAL
                },
                modifier = Modifier.weight(1f)
            )
        }

        // 5. Flock Effective Status Distribution (C-07 derived)
        if (state.birdStatuses.isNotEmpty()) {
            val activeOrBreeding = state.birdStatuses.count { it.effectiveStatus == "ACTIVE" || it.effectiveStatus == "BREEDING" }
            val quarantine = state.birdStatuses.count { it.effectiveStatus == "QUARANTINE" }
            val loss = state.birdStatuses.count { it.effectiveStatus == "DECEASED" || it.effectiveStatus == "MISSING" }
            val exited = state.birdStatuses.count { it.effectiveStatus == "SOLD" || it.effectiveStatus == "TRANSFERRED" }
            GfmStackedDistributionBar(
                title = "Flock Status Distribution (C-07)",
                segments = listOf(
                    Triple("Active / Breeding", activeOrBreeding, StatusTone.NOMINAL),
                    Triple("Quarantine", quarantine, StatusTone.WARNING),
                    Triple("Deceased / Missing", loss, StatusTone.CRITICAL),
                    Triple("Sold / Transferred", exited, StatusTone.RESTRICTED)
                )
            )
        }

        // 6. Egg, Incubation & Hatch Pipeline Card
        GfmCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Incubation & Hatch Pipeline", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onNavigateHatch) { Text("Open Hatch") }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(GfmSpacing.md)
            ) {
                PipelineMetric("Active Cycles", state.activeIncubationCount.toString(), Modifier.weight(1f))
                PipelineMetric("Fertility", "${String.format(Locale.US, "%.1f", state.candlingFertilityPercent)}%", Modifier.weight(1f))
                PipelineMetric("Hatch Rate", "${String.format(Locale.US, "%.1f", state.hatchRatePercent)}%", Modifier.weight(1f))
                PipelineMetric("Fully Classified", state.completedAssignmentCount.toString(), Modifier.weight(1f))
            }
        }

        // 7. Quick Actions with Material Icons across all 7 Non-Finance Modules
        GfmCard {
            Text("Module Quick Launch", style = MaterialTheme.typography.titleMedium)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(GfmSpacing.sm)
            ) {
                QuickActionButton("Birds", Icons.Outlined.Pets, onNavigateBirds, Modifier.weight(1f))
                QuickActionButton("Breeding", Icons.Outlined.AccountTree, onNavigateBreeding, Modifier.weight(1f))
                QuickActionButton("Hatch", Icons.Outlined.Egg, onNavigateHatch, Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(GfmSpacing.sm)
            ) {
                QuickActionButton("Health", Icons.Outlined.MedicalServices, onNavigateHealth, Modifier.weight(1f))
                QuickActionButton("Stock", Icons.Outlined.Inventory2, onNavigateInventory, Modifier.weight(1f))
                QuickActionButton(stringResource(R.string.module_feeding), Icons.Outlined.Restaurant, onNavigateFeeding, Modifier.weight(1f))
            }
            OutlinedButton(
                onClick = onNavigateReports,
                shape = RoundedCornerShape(GfmRadius.sm),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Outlined.Assessment, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(GfmSpacing.sm))
                Text("Non-Financial Reports & Audit Trail")
            }
        }

        // 8. Vaccination & Booster Reminders
        if (state.pendingVaccinationReminders.isNotEmpty()) {
            GfmCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Vaccination Reminders", style = MaterialTheme.typography.titleMedium)
                    GfmStatusText("${state.pendingVaccinationReminders.size} PENDING", StatusTone.NOMINAL)
                }
                state.pendingVaccinationReminders.forEach { reminder ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(reminder.title, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Due: ${reminder.dueAtUtc}",
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = {
                            viewModel.dismissReminder(reminder.reminderId) { err ->
                                reminderError = err
                            }
                        }) {
                            Text("Complete")
                        }
                    }
                }
                reminderError?.let { err ->
                    GfmBanner("Reminder Action Blocked", err, StatusTone.CRITICAL)
                }
            }
        }

        // 9. Empty State vs Module Record Distribution Chart
        if (state.birdCount == 0 && state.pairingCount == 0 && state.unidentifiedChickCount == 0 && state.inventoryItemCount == 0) {
            GfmEmptyState(
                title = "No Farm Records Recorded Yet",
                message = "Statistics remain at zero until you record birds, pairings, hatches, health cases, or stock.",
                actionLabel = "Register First Bird",
                onAction = onNavigateBirds
            )
        } else {
            GfmBarChart(
                title = "Module Record Distribution (Non-Financial)",
                bars = listOf(
                    "Registered Birds" to state.birdCount,
                    "Pairings" to state.pairingCount,
                    "Unidentified Chicks" to state.unidentifiedChickCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                    "Open Health" to state.openHealthCaseCount,
                    "Inventory SKUs" to state.inventoryItemCount,
                )
            )
        }

        // 10. Recent Farm Activity
        if (state.recentActivities.isNotEmpty()) {
            GfmCard {
                Text("Recent Farm Activity", style = MaterialTheme.typography.titleMedium)
                state.recentActivities.forEach { act ->
                    Text(
                        "[${act.moduleName}] ${act.summary}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchResultGroupHeader(
    title: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        TextButton(onClick = onAction, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
            Text(actionLabel)
        }
    }
}

@Composable
private fun PipelineMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(
                fontFamily = FontFamily.Monospace,
                fontFeatureSettings = "tnum"
            )
        )
    }
}

@Composable
private fun QuickActionButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FilledTonalButton(
        onClick = onClick,
        shape = RoundedCornerShape(GfmRadius.sm),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
        modifier = modifier
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
