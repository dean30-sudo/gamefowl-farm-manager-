package com.dean.gamefowlmanager.feature.reports

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dean.gamefowlmanager.data.local.*
import com.dean.gamefowlmanager.data.repository.*
import com.dean.gamefowlmanager.domain.policy.GfmBusinessRules
import com.dean.gamefowlmanager.domain.policy.NonFinancialReportFormatter
import com.dean.gamefowlmanager.ui.components.*
import com.dean.gamefowlmanager.ui.theme.GfmSpacing
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import javax.inject.Inject

data class ReportsUiState(
    val isLoading: Boolean = false,
    val hasFarm: Boolean = false,
    val farmName: String = "",
    val statusDistribution: List<Pair<String, Int>> = emptyList(),
    val moduleTotals: List<Pair<String, Int>> = emptyList(),
    val markdownSummary: String = "",
    val jsonSnapshot: String = "",
    val recentAudits: List<AuditLogEntity> = emptyList()
)

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class ReportsViewModel @Inject constructor(
    private val sessionManager: FarmSessionManager,
    private val coreRepository: CoreRepository,
    private val birdRepository: BirdRepository,
    private val breedingRepository: BreedingRepository,
    private val hatchRepository: HatchRepository,
    private val healthRepository: HealthRepository,
    private val inventoryRepository: InventoryRepository,
) : ViewModel() {

    val uiState: StateFlow<ReportsUiState> = combine(
        sessionManager.session,
        coreRepository.observeFarms()
    ) { session, farms ->
        farms.find { it.farmId == session.farmId } ?: farms.firstOrNull()
    }.flatMapLatest { farm ->
        if (farm == null) {
            flowOf(ReportsUiState(hasFarm = false))
        } else {
            val farmId = farm.farmId
            val f1 = combine(
                birdRepository.observeBirdEffectiveStatuses(farmId),
                breedingRepository.observePairings(farmId),
                hatchRepository.observeHatchBatches(farmId),
                hatchRepository.observeCohortCounts(farmId)
            ) { birds, pairings, batches, cohorts ->
                Quad(birds, pairings, batches, cohorts)
            }
            val f2 = combine(
                healthRepository.observeHealthCases(farmId),
                inventoryRepository.observeItemBalances(farmId),
                coreRepository.observeAuditLogs(farmId)
            ) { cases, items, audits ->
                Triple(cases, items, audits)
            }
            combine(f1, f2) { a, b ->
                val birdStatuses = a.first
                val pairings = a.second
                val batches = a.third
                val cohorts = a.fourth
                val cases = b.first
                val balances = b.second
                val audits = b.third

                val generatedUtc = Instant.now().toString()
                val statusCounts = birdStatuses.groupingBy { it.effectiveStatus }.eachCount()
                    .entries.sortedByDescending { it.value }.map { it.key to it.value }
                val activeCount = birdStatuses.count { it.effectiveStatus == "ACTIVE" || it.effectiveStatus == "BREEDING" }
                val openCases = cases.count { it.status !in listOf("CLOSED", "VOIDED") }
                val lowStockItems = balances.filter { it.onHandQty <= it.reorderThreshold }
                val chicks = cohorts.sumOf { it.currentCount }
                val hatchRate = GfmBusinessRules.calculateHatchRatePercent(
                    batches.sumOf { it.chicksHatched },
                    batches.sumOf { it.eggsSet }
                )
                val md = NonFinancialReportFormatter.buildMarkdownSummary(
                    farmName = farm.name,
                    generatedAtUtc = generatedUtc,
                    birdCount = birdStatuses.size,
                    activeBirds = activeCount,
                    pairingCount = pairings.size,
                    activeChicksInCohorts = chicks,
                    openHealthCases = openCases,
                    lowStockItemCount = lowStockItems.size,
                    hatchRatePercent = hatchRate
                )
                val jsonSnapshot = buildNonFinancialJsonSnapshot(
                    farmId = farm.farmId,
                    farmName = farm.name,
                    generatedUtc = generatedUtc,
                    statusCounts = statusCounts,
                    birdCount = birdStatuses.size,
                    pairingCount = pairings.size,
                    chicksInCohorts = chicks,
                    hatchRatePercent = hatchRate,
                    openHealthCases = openCases,
                    lowStockItems = lowStockItems
                )
                ReportsUiState(
                    isLoading = false,
                    hasFarm = true,
                    farmName = farm.name,
                    statusDistribution = statusCounts,
                    moduleTotals = listOf(
                        "Birds" to birdStatuses.size,
                        "Pairings" to pairings.size,
                        "Cohort Chicks" to chicks,
                        "Open Health" to openCases,
                        "Low Stock" to lowStockItems.size
                    ),
                    markdownSummary = md,
                    jsonSnapshot = jsonSnapshot,
                    recentAudits = audits.take(15)
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReportsUiState(isLoading = true))

    private fun buildNonFinancialJsonSnapshot(
        farmId: String,
        farmName: String,
        generatedUtc: String,
        statusCounts: List<Pair<String, Int>>,
        birdCount: Int,
        pairingCount: Int,
        chicksInCohorts: Int,
        hatchRatePercent: Double,
        openHealthCases: Int,
        lowStockItems: List<InventoryBalanceProjection>
    ): String {
        val root = JSONObject().apply {
            put("schemaVersion", "GFM-2.0.2-NON-FINANCIAL-SNAPSHOT")
            put("farmId", farmId)
            put("farmName", farmName)
            put("generatedAtUtc", generatedUtc)
            put(
                "totals",
                JSONObject().apply {
                    put("registeredBirds", birdCount)
                    put("breedingPairings", pairingCount)
                    put("chicksInCohorts", chicksInCohorts)
                    put("overallHatchRatePercent", hatchRatePercent)
                    put("openHealthCases", openHealthCases)
                    put("lowStockAlertCount", lowStockItems.size)
                }
            )
            put(
                "birdEffectiveStatusBreakdown",
                JSONObject().apply {
                    statusCounts.forEach { (status, count) -> put(status, count) }
                }
            )
            put(
                "lowStockItems",
                JSONArray().apply {
                    lowStockItems.forEach { item ->
                        put(
                            JSONObject().apply {
                                put("sku", item.sku)
                                put("name", item.name)
                                put("onHandQty", item.onHandQty)
                                put("reorderThreshold", item.reorderThreshold)
                                put("unit", item.unit)
                            }
                        )
                    }
                }
            )
        }
        return root.toString(2)
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}

@Composable
fun ReportsScreen(
    onNavigateHome: () -> Unit,
    viewModel: ReportsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var exportNotice by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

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
            GfmNoFarmWorkspaceState(onNavigateHome = onNavigateHome)
            return@Column
        }

        GfmSectionHeader(
            title = "Non-Financial Reports",
            subtitle = "Derived strictly from local Room ledgers. Derived from local records; no financial data is included.",
            action = {
                Button(onClick = {
                    runCatching {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "GFM Non-Financial Report — ${state.farmName}")
                            putExtra(Intent.EXTRA_TEXT, state.markdownSummary)
                        }
                        context.startActivity(Intent.createChooser(intent, "Share Offline Farm Report"))
                    }.onFailure {
                        exportNotice = "No share handler available offline; use Copy Markdown or Copy JSON instead." to true
                    }
                }) {
                    Text("Share")
                }
            }
        )

        exportNotice?.let { (msg, isError) ->
            GfmBanner(
                title = if (isError) "Export Notice" else "Copied Offline Snapshot",
                message = msg,
                tone = if (isError) StatusTone.WARNING else StatusTone.NOMINAL
            )
        }

        GfmBarChart(title = "Farm Operational Totals", bars = state.moduleTotals)
        GfmBarChart(title = "Bird Effective Status Breakdown (C-07)", bars = state.statusDistribution)

        GfmCard {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Offline Export & Portability", style = MaterialTheme.typography.titleMedium)
                GfmStatusText("NO CLOUD SYNC", StatusTone.RESTRICTED)
            }
            Text(
                "Android Auto Backup is disabled (allowBackup=\"false\") to prevent unintentional unencrypted cloud copies of farm ledgers. Copy Markdown or JSON snapshots below for offline recordkeeping.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.sm)) {
                OutlinedButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(state.markdownSummary))
                        exportNotice = "Copied Non-Financial Markdown report to clipboard." to false
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Copy Markdown") }
                OutlinedButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(state.jsonSnapshot))
                        exportNotice = "Copied Non-Financial JSON snapshot to clipboard." to false
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Copy JSON") }
            }
        }

        GfmCard {
            Text("Markdown Summary Preview", style = MaterialTheme.typography.titleMedium)
            Text(state.markdownSummary, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace))
        }

        GfmCard {
            Text("Recent Append-Only Audit Logs (${state.recentAudits.size})", style = MaterialTheme.typography.titleMedium)
            if (state.recentAudits.isEmpty()) {
                Text("No audit entries recorded yet.", style = MaterialTheme.typography.bodyMedium)
            } else {
                state.recentAudits.forEach { aud ->
                    Text(
                        "${aud.entityType} · ${aud.action} · ${aud.createdAtUtc}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
                    )
                }
            }
        }
    }
}

