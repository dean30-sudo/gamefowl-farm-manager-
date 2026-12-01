package com.dean.gamefowlmanager.feature.hatch

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dean.gamefowlmanager.data.local.*
import com.dean.gamefowlmanager.data.repository.BreedingRepository
import com.dean.gamefowlmanager.data.repository.CoreRepository
import com.dean.gamefowlmanager.data.repository.HatchRepository
import com.dean.gamefowlmanager.domain.policy.GfmBusinessRules
import com.dean.gamefowlmanager.ui.components.*
import com.dean.gamefowlmanager.ui.theme.GfmSpacing
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID
import javax.inject.Inject

data class HatchUiState(
    val isLoading: Boolean = false,
    val hasFarm: Boolean = false,
    val farmId: String? = null,
    val activePersonId: String? = null,
    val cohorts: List<CohortCurrentCountProjection> = emptyList(),
    val eggLots: List<EggCollectionLotEntity> = emptyList(),
    val cycles: List<IncubationCycleEntity> = emptyList(),
    val assignments: List<IncubationAssignmentEntity> = emptyList(),
    val outcomes: List<HatchOutcomeEntity> = emptyList(),
    val candlingSessions: List<CandlingSessionEntity> = emptyList(),
    val batches: List<HatchBatchEntity> = emptyList(),
    val pairings: List<PairingEntity> = emptyList()
)

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class HatchViewModel @Inject constructor(
    private val sessionManager: FarmSessionManager,
    private val coreRepository: CoreRepository,
    private val hatchRepository: HatchRepository,
    private val breedingRepository: BreedingRepository
) : ViewModel() {

    private val resolvedSession = combine(
        sessionManager.session,
        coreRepository.observeFarms()
    ) { session, farms ->
        val farm = farms.find { it.farmId == session.farmId }
        farm?.farmId to session.personId
    }.flatMapLatest { (farmId, personId) ->
        if (farmId == null) flowOf(null to null)
        else coreRepository.observeStaffMembers(farmId).map { staff ->
            farmId to (staff.find { it.personId == personId && it.isActive == 1 }?.personId
                ?: staff.firstOrNull { it.isActive == 1 }?.personId
                ?: staff.firstOrNull { it.isActive == 1 }?.personId)
        }
    }

    val uiState: StateFlow<HatchUiState> = resolvedSession.flatMapLatest { (farmId, personId) ->
        if (farmId == null) flowOf(HatchUiState(hasFarm = false))
        else {
            val f1 = combine(
                hatchRepository.observeCohortCounts(farmId),
                hatchRepository.observeEggLots(farmId),
                hatchRepository.observeIncubationCycles(farmId)
            ) { cohorts, lots, cycles -> Triple(cohorts, lots, cycles) }

            val f2 = combine(
                hatchRepository.observeCandlingSessions(farmId),
                hatchRepository.observeHatchBatches(farmId),
                breedingRepository.observePairings(farmId)
            ) { candling, batches, pairings -> Triple(candling, batches, pairings) }

            val f3 = combine(
                hatchRepository.observeAssignments(farmId),
                hatchRepository.observeOutcomes(farmId)
            ) { assignments, outcomes -> assignments to outcomes }

            combine(f1, f2, f3) { (cohorts, lots, cycles), (candling, batches, pairings), (assignments, outcomes) ->
                HatchUiState(
                    isLoading = false,
                    hasFarm = true,
                    farmId = farmId,
                    activePersonId = personId,
                    cohorts = cohorts,
                    eggLots = lots,
                    cycles = cycles,
                    assignments = assignments,
                    outcomes = outcomes,
                    candlingSessions = candling,
                    batches = batches,
                    pairings = pairings
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HatchUiState(isLoading = true))

    fun createEggLot(pairingId: String?, count: Int, location: String, notes: String, onResult: (String?) -> Unit) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching { hatchRepository.createEggCollectionLot(farmId, pairingId, count, location, notes, actorId) }
                .onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Failed to add egg lot") }
        }
    }

    fun assignEggLot(lotId: String, cycleId: String, quantity: Int, onResult: (String?) -> Unit) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching { hatchRepository.assignEggLot(farmId, cycleId, lotId, quantity, actorId) }
                .onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Aggregate egg assignment failed") }
        }
    }

    fun recordAggregateOutcome(
        assignmentId: String,
        hatched: Int,
        failed: Int,
        infertile: Int,
        unknown: Int,
        note: String,
        onResult: (String?) -> Unit
    ) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching {
                hatchRepository.recordAggregateOutcome(farmId, assignmentId, hatched, failed, infertile, unknown, note, actorId)
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Aggregate hatch outcome failed") }
        }
    }

    fun startCycle(incubator: String, expectedUtc: String, onResult: (String?) -> Unit) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching { hatchRepository.startIncubationCycle(farmId, incubator, expectedUtc, actorId) }
                .onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Failed to start incubation") }
        }
    }

    fun transitionCycle(cycleId: String, status: String, onResult: (String?) -> Unit) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching { hatchRepository.transitionIncubationCycle(farmId, cycleId, status, actorId) }
                .onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Cycle status update failed") }
        }
    }

    fun recordCandling(cycleId: String, fertile: Int, infertile: Int, earlyDead: Int, notes: String, onResult: (String?) -> Unit) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching { hatchRepository.recordCandlingSession(farmId, cycleId, fertile, infertile, earlyDead, notes, actorId) }
                .onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Candling log failed") }
        }
    }

    fun recordHatchBatch(
        cycleId: String,
        eggsSet: Int,
        chicksHatched: Int,
        unhatched: Int,
        cohortLabel: String,
        idempotencyKey: String? = null,
        onResult: (String?) -> Unit
    ) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching {
                hatchRepository.recordHatchBatchWithCohort(
                    farmId = farmId,
                    cycleId = cycleId,
                    eggsSet = eggsSet,
                    chicksHatched = chicksHatched,
                    unhatchedCount = unhatched,
                    cohortLabel = cohortLabel,
                    actorPersonId = actorId,
                    idempotencyKey = idempotencyKey
                )
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Hatch batch failed") }
        }
    }

    fun recordMortality(cohortId: String, count: Int, note: String, onResult: (String?) -> Unit) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching {
                hatchRepository.recordCohortCountDelta(farmId, cohortId, "MORTALITY", -kotlin.math.abs(count), note, actorId)
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Mortality log failed") }
        }
    }

    fun identifyChick(cohortId: String, wingBand: String, callName: String, sex: String, onResult: (String?) -> Unit) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching {
                hatchRepository.identifyChickAsBird(farmId, cohortId, wingBand, callName, sex, actorId)
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Chick identification failed") }
        }
    }
}

@Composable
fun HatchScreen(
    onNavigateHome: () -> Unit,
    viewModel: HatchViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var activeTab by remember { mutableIntStateOf(0) }
    var feedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    var identifyTargetCohortId by remember { mutableStateOf<String?>(null) }
    var idWingBand by remember { mutableStateOf("") }
    var idCallName by remember { mutableStateOf("") }
    var idSex by remember { mutableStateOf("UNKNOWN") }
    var mortalityTargetCohortId by remember { mutableStateOf<String?>(null) }
    var mortalityQty by remember { mutableStateOf("1") }
    var mortalityNote by remember { mutableStateOf("") }

    var eggCount by remember { mutableStateOf("") }
    var eggLocation by remember { mutableStateOf("") }
    var selectedPairing by remember { mutableStateOf<PairingEntity?>(null) }
    var selectedAggregateLot by remember { mutableStateOf<EggCollectionLotEntity?>(null) }
    var selectedAggregateCycle by remember { mutableStateOf<IncubationCycleEntity?>(null) }
    var aggregateSetQuantity by remember { mutableStateOf("") }
    var selectedAggregateAssignmentId by remember { mutableStateOf<String?>(null) }
    var aggregateHatched by remember { mutableStateOf("") }
    var aggregateFailed by remember { mutableStateOf("") }
    var aggregateInfertile by remember { mutableStateOf("") }
    var aggregateUnknown by remember { mutableStateOf("") }
    var aggregateOutcomeNote by remember { mutableStateOf("") }

    var incubatorName by remember { mutableStateOf("") }
    var expectedHatch by remember { mutableStateOf("2026-12-14") }
    var selectedCycle by remember { mutableStateOf<IncubationCycleEntity?>(null) }
    var fertileTxt by remember { mutableStateOf("") }
    var infertileTxt by remember { mutableStateOf("") }
    var earlyDeadTxt by remember { mutableStateOf("") }

    var hatchEggsSet by remember { mutableStateOf("") }
    var hatchChicks by remember { mutableStateOf("") }
    var hatchUnhatched by remember { mutableStateOf("") }
    var hatchCohortLabel by remember { mutableStateOf("") }
    var isSubmittingHatch by remember { mutableStateOf(false) }
    var hatchIdempotencyKey by remember { mutableStateOf(UUID.randomUUID().toString()) }

    var pendingCycleTransition by remember { mutableStateOf<Pair<IncubationCycleEntity, String>?>(null) }

    if (state.isLoading) {
        Column(modifier = Modifier.fillMaxSize().padding(GfmSpacing.lg)) {
            GfmLoadingState()
        }
        return
    }

    if (!state.hasFarm) {
        Column(modifier = Modifier.fillMaxSize().padding(GfmSpacing.lg)) {
            GfmNoFarmWorkspaceState(onNavigateHome = onNavigateHome)
        }
        return
    }

    val cycleById = remember(state.cycles) { state.cycles.associateBy { it.cycleId } }

    pendingCycleTransition?.let { (cycle, targetStatus) ->
        GfmConfirmDialog(
            title = "Update Incubation Cycle Status",
            message = "Mark cycle '${cycle.incubatorName}' as $targetStatus?",
            confirmLabel = targetStatus,
            isDestructive = targetStatus == "ABORTED",
            onConfirm = {
                pendingCycleTransition = null
                viewModel.transitionCycle(cycle.cycleId, targetStatus) { err ->
                    feedback = if (err != null) err to true else "Cycle '${cycle.incubatorName}' marked $targetStatus" to false
                }
            },
            onDismiss = { pendingCycleTransition = null }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(GfmSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(GfmSpacing.md)
    ) {
        GfmSectionHeader(
            title = "Egg & Hatch Management",
            subtitle = "Append-only chick_cohort_count_events ledger & atomic chick identification."
        )

        GfmSegmentTabs(
            tabs = listOf("Cohorts", "Egg Lots", "Incubation"),
            selectedIndex = activeTab,
            onSelect = { activeTab = it }
        )

        feedback?.let { (msg, isError) ->
            GfmBanner(
                title = if (isError) "Hatch Validation Error" else "Hatch Update",
                message = msg,
                tone = if (isError) StatusTone.CRITICAL else StatusTone.NOMINAL
            )
        }

        when (activeTab) {
            0 -> {
                if (state.cohorts.isEmpty()) {
                    GfmEmptyState(
                        title = "No Chick Cohorts Recorded",
                        message = "Start an incubation cycle and record a hatch batch to initialize chick cohorts."
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(GfmSpacing.sm)
                    ) {
                        items(state.cohorts, key = { it.cohortId }) { cohort ->
                            GfmCard {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(cohort.cohortLabel, style = MaterialTheme.typography.titleMedium)
                                    GfmStatusText(
                                        "${cohort.currentCount} chicks remaining",
                                        if (cohort.currentCount > 0) StatusTone.NOMINAL else StatusTone.RESTRICTED
                                    )
                                }
                                Text("Created: ${cohort.createdAtUtc}", style = MaterialTheme.typography.bodyMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.sm)) {
                                    Button(
                                        onClick = {
                                            identifyTargetCohortId = if (identifyTargetCohortId == cohort.cohortId) null else cohort.cohortId
                                        },
                                        enabled = cohort.currentCount > 0
                                    ) { Text("Identify Chick -> Bird") }
                                    OutlinedButton(
                                        onClick = {
                                            mortalityTargetCohortId = if (mortalityTargetCohortId == cohort.cohortId) null else cohort.cohortId
                                        },
                                        enabled = cohort.currentCount > 0
                                    ) { Text("Log Mortality") }
                                }

                                if (identifyTargetCohortId == cohort.cohortId) {
                                    LaunchedEffect(cohort.cohortId) {
                                        idWingBand = ""; idCallName = ""; idSex = "UNKNOWN"
                                    }
                                    OutlinedTextField(value = idWingBand, onValueChange = { idWingBand = it }, label = { Text("New Wing Band *") }, modifier = Modifier.fillMaxWidth())
                                    OutlinedTextField(value = idCallName, onValueChange = { idCallName = it }, label = { Text("Call Name *") }, modifier = Modifier.fillMaxWidth())
                                    Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                                        listOf("MALE", "FEMALE", "UNKNOWN").forEach { s ->
                                            FilterChip(selected = idSex == s, onClick = { idSex = s }, label = { Text(s) })
                                        }
                                    }
                                    Button(
                                        onClick = {
                                            viewModel.identifyChick(cohort.cohortId, idWingBand, idCallName, idSex) { err ->
                                                if (err != null) feedback = err to true else {
                                                    feedback = "Atomically created Bird + membership + -1 cohort event" to false
                                                    idWingBand = ""; idCallName = ""; identifyTargetCohortId = null
                                                }
                                            }
                                        },
                                        enabled = idWingBand.isNotBlank() && idCallName.isNotBlank()
                                    ) { Text("Confirm Atomic Chick Promotion") }
                                }

                                if (mortalityTargetCohortId == cohort.cohortId) {
                                    LaunchedEffect(cohort.cohortId) {
                                        mortalityQty = "1"; mortalityNote = ""
                                    }
                                    OutlinedTextField(
                                        value = mortalityQty,
                                        onValueChange = { mortalityQty = it },
                                        label = { Text("Loss Count") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(value = mortalityNote, onValueChange = { mortalityNote = it }, label = { Text("Reason *") }, modifier = Modifier.fillMaxWidth())
                                    Button(
                                        onClick = {
                                            val qty = mortalityQty.toIntOrNull() ?: 0
                                            viewModel.recordMortality(cohort.cohortId, qty, mortalityNote) { err ->
                                                if (err != null) feedback = err to true else {
                                                    feedback = "Recorded cohort mortality event" to false
                                                    mortalityNote = ""; mortalityTargetCohortId = null
                                                }
                                            }
                                        },
                                        enabled = (mortalityQty.toIntOrNull() ?: 0) > 0 && mortalityNote.isNotBlank()
                                    ) { Text("Save Mortality Ledger Entry") }
                                }
                            }
                        }
                    }
                }
            }
            1 -> {
                Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(GfmSpacing.md)) {
                    GfmCard {
                        Text("Log Egg Collection Lot", style = MaterialTheme.typography.titleMedium)
                        if (state.pairings.isNotEmpty()) {
                            GfmDropdownSelector(
                                label = "Source Pairing (Optional)",
                                options = state.pairings,
                                selected = selectedPairing,
                                optionLabel = { "Pen ${it.penLabel.ifBlank { it.pairingId.take(8) }} Â· ${it.status}" },
                                onSelected = { selectedPairing = it }
                            )
                        }
                        OutlinedTextField(
                            value = eggCount,
                            onValueChange = { eggCount = it },
                            label = { Text("Egg Count *") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(value = eggLocation, onValueChange = { eggLocation = it }, label = { Text("Storage Location") }, modifier = Modifier.fillMaxWidth())
                        Button(
                            onClick = {
                                val cnt = eggCount.toIntOrNull() ?: -1
                                viewModel.createEggLot(selectedPairing?.pairingId, cnt, eggLocation, "") { err ->
                                    if (err != null) feedback = err to true else {
                                        feedback = "Saved egg collection lot" to false
                                        eggCount = ""; eggLocation = ""
                                    }
                                }
                            },
                            enabled = (eggCount.toIntOrNull() ?: 0) > 0
                        ) { Text("Save Egg Lot") }
                    }
                    state.eggLots.forEach { lot ->
                        GfmCard {
                            Text("${lot.eggCount} eggs Â· ${lot.storageLocation.ifBlank { "Storage" }}", style = MaterialTheme.typography.titleMedium)
                            Text("Collected: ${lot.collectedDateUtc}", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            else -> {
                Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(GfmSpacing.md)) {
                    GfmCard {
                        Text("Start Incubation Cycle", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(value = incubatorName, onValueChange = { incubatorName = it }, label = { Text("Incubator Name *") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = expectedHatch, onValueChange = { expectedHatch = it }, label = { Text("Expected Hatch Date (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth())
                        Button(
                            onClick = {
                                viewModel.startCycle(incubatorName, expectedHatch) { err ->
                                    if (err != null) feedback = err to true else {
                                        feedback = "Started incubation cycle" to false
                                        incubatorName = ""
                                    }
                                }
                            },
                            enabled = incubatorName.isNotBlank()
                        ) { Text("Start Cycle") }
                    }

                    if (state.cycles.isNotEmpty()) {
                        Text("Incubation Cycles (${state.cycles.size})", style = MaterialTheme.typography.titleMedium)
                        state.cycles.forEach { cyc ->
                            val cycTone = when (cyc.status) {
                                "ACTIVE" -> StatusTone.NOMINAL
                                "LOCKDOWN" -> StatusTone.WARNING
                                "ABORTED" -> StatusTone.CRITICAL
                                else -> StatusTone.RESTRICTED
                            }
                            GfmCard {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(cyc.incubatorName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                    GfmStatusText(cyc.status, cycTone)
                                }
                                Text(
                                    "Started: ${cyc.startedAtUtc.take(10)} Â· Expected hatch: ${cyc.expectedHatchUtc}",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                if (cyc.status == "ACTIVE" || cyc.status == "LOCKDOWN") {
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)
                                    ) {
                                        if (cyc.status == "ACTIVE") {
                                            OutlinedButton(onClick = {
                                                viewModel.transitionCycle(cyc.cycleId, "LOCKDOWN") { err ->
                                                    feedback = if (err != null) err to true else "Cycle moved to LOCKDOWN" to false
                                                }
                                            }) { Text("Lockdown") }
                                        }
                                        OutlinedButton(onClick = { pendingCycleTransition = cyc to "COMPLETED" }) {
                                            Text("Complete")
                                        }
                                        OutlinedButton(onClick = { pendingCycleTransition = cyc to "ABORTED" }) {
                                            Text("Abort")
                                        }
                                    }
                                }
                            }
                        }

                        val eligibleCycles = remember(state.cycles) { state.cycles.filter { it.status != "ABORTED" } }
                        if (eligibleCycles.isNotEmpty()) {
                            GfmCard {
                                Text("Candling Session & Hatch Outcome", style = MaterialTheme.typography.titleMedium)
                                val resolvedCycle = selectedCycle?.takeIf { c -> eligibleCycles.any { it.cycleId == c.cycleId } }
                                    ?: eligibleCycles.first()
                                GfmDropdownSelector(
                                    label = "Select Incubation Cycle",
                                    options = eligibleCycles,
                                    selected = resolvedCycle,
                                    optionLabel = { "${it.incubatorName} (${it.status})" },
                                    onSelected = { selectedCycle = it }
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                                    OutlinedTextField(
                                        value = fertileTxt,
                                        onValueChange = { fertileTxt = it },
                                        label = { Text("Fertile") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = infertileTxt,
                                        onValueChange = { infertileTxt = it },
                                        label = { Text("Infertile") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = earlyDeadTxt,
                                        onValueChange = { earlyDeadTxt = it },
                                        label = { Text("Early Dead") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Button(onClick = {
                                    viewModel.recordCandling(
                                        resolvedCycle.cycleId,
                                        fertileTxt.toIntOrNull() ?: 0,
                                        infertileTxt.toIntOrNull() ?: 0,
                                        earlyDeadTxt.toIntOrNull() ?: 0,
                                        ""
                                    ) { err ->
                                        if (err != null) feedback = err to true else {
                                            feedback = "Logged candling session" to false
                                            fertileTxt = ""; infertileTxt = ""; earlyDeadTxt = ""
                                        }
                                    }
                                }) { Text("Save Candling Session") }

                                HorizontalDivider()
                                Text("Legacy cohort initialization (separate workflow)", style = MaterialTheme.typography.labelMedium)
                                Text("This older hatch-batch ledger initializes a chick cohort; it is not linked to aggregate assignments/outcomes above.", style = MaterialTheme.typography.bodySmall)
                                OutlinedTextField(value = hatchCohortLabel, onValueChange = { hatchCohortLabel = it }, label = { Text("Cohort Label *") }, modifier = Modifier.fillMaxWidth())
                                Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                                    OutlinedTextField(
                                        value = hatchEggsSet,
                                        onValueChange = { hatchEggsSet = it },
                                        label = { Text("Eggs Set *") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = hatchChicks,
                                        onValueChange = { hatchChicks = it },
                                        label = { Text("Hatched *") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = hatchUnhatched,
                                        onValueChange = { hatchUnhatched = it },
                                        label = { Text("Unhatched *") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                val eggsSetVal = hatchEggsSet.toIntOrNull()
                                val hatchedVal = hatchChicks.toIntOrNull()
                                val unhatchedVal = hatchUnhatched.toIntOrNull()
                                val countsConsistent = eggsSetVal != null && hatchedVal != null && unhatchedVal != null &&
                                    eggsSetVal > 0 && hatchedVal >= 0 && unhatchedVal >= 0 &&
                                    (hatchedVal + unhatchedVal <= eggsSetVal)
                                if (hatchEggsSet.isNotBlank() && hatchChicks.isNotBlank() && hatchUnhatched.isNotBlank() && !countsConsistent) {
                                    GfmBanner(
                                        title = "Invalid Hatch Counts",
                                        message = "Hatched + Unhatched cannot exceed Eggs Set, and Eggs Set must be > 0.",
                                        tone = StatusTone.CRITICAL
                                    )
                                }
                                Button(
                                    onClick = {
                                        isSubmittingHatch = true
                                        viewModel.recordHatchBatch(
                                            resolvedCycle.cycleId,
                                            eggsSetVal ?: 0,
                                            hatchedVal ?: 0,
                                            unhatchedVal ?: 0,
                                            hatchCohortLabel,
                                            idempotencyKey = hatchIdempotencyKey
                                        ) { err ->
                                            isSubmittingHatch = false
                                            if (err != null) feedback = err to true else {
                                                feedback = "Recorded hatch batch & initialized chick cohort" to false
                                                hatchEggsSet = ""; hatchChicks = ""; hatchUnhatched = ""; hatchCohortLabel = ""
                                                hatchIdempotencyKey = UUID.randomUUID().toString()
                                            }
                                        }
                                    },
                                    enabled = !isSubmittingHatch && hatchCohortLabel.isNotBlank() && countsConsistent
                                ) { Text(if (isSubmittingHatch) "Recording..." else "Record Legacy Hatch & Create Cohort") }
                            }
                        }
                    }

                    val assignedByLot = remember(state.assignments) {
                        state.assignments.groupBy { it.sourceLotId }
                            .mapValues { (_, assignments) -> assignments.sumOf { it.quantitySet } }
                    }
                    val lotsWithCapacity = remember(state.eggLots, assignedByLot) {
                        state.eggLots.map { lot -> lot to (lot.eggCount - (assignedByLot[lot.lotId] ?: 0)) }
                            .filter { (_, remaining) -> remaining > 0 }
                    }
                    val aggregateCycles = remember(state.cycles) { state.cycles.filter { it.status != "ABORTED" } }
                    val chosenLot = selectedAggregateLot?.let { selected -> lotsWithCapacity.firstOrNull { it.first.lotId == selected.lotId } }
                        ?: lotsWithCapacity.firstOrNull()
                    val chosenAggregateCycle = selectedAggregateCycle?.let { selected -> aggregateCycles.firstOrNull { it.cycleId == selected.cycleId } }
                        ?: aggregateCycles.firstOrNull()
                    val outcomesByAssignment = remember(state.outcomes) { state.outcomes.groupBy { it.assignmentId } }
                    val aggregateAssignmentsWithCapacity = remember(state.assignments, state.outcomes) {
                        state.assignments.filter { assignment ->
                            val used = state.outcomes.filter { it.assignmentId == assignment.assignmentId }
                                .sumOf { it.hatchedCount + it.failedCount + it.infertileCount + it.unknownCount }
                            used < assignment.quantitySet
                        }
                    }
                    val chosenAggregateAssignment = selectedAggregateAssignmentId?.let { id ->
                        aggregateAssignmentsWithCapacity.firstOrNull { it.assignmentId == id }
                    } ?: aggregateAssignmentsWithCapacity.firstOrNull()

                    GfmCard {
                        Text("Aggregate incubation & hatch (V1)", style = MaterialTheme.typography.titleMedium)
                        Text("Record egg quantities by lot and incubation cycle, then append aggregate outcomes. No per-egg records are created.", style = MaterialTheme.typography.bodyMedium)

                        Text("Assign egg lot to cycle", style = MaterialTheme.typography.labelLarge)
                        if (chosenLot != null && chosenAggregateCycle != null) {
                            GfmDropdownSelector(
                                label = "Source egg lot",
                                options = lotsWithCapacity,
                                selected = chosenLot,
                                optionLabel = { (lot, remaining) -> "${lot.storageLocation.ifBlank { lot.lotId.take(8) }} Â· $remaining available" },
                                onSelected = { selectedAggregateLot = it.first }
                            )
                            GfmDropdownSelector(
                                label = "Incubation cycle",
                                options = aggregateCycles,
                                selected = chosenAggregateCycle,
                                optionLabel = { "${it.incubatorName} Â· ${it.status}" },
                                onSelected = { selectedAggregateCycle = it }
                            )
                            Text("Available in selected lot: ${chosenLot?.second ?: 0} eggs", style = MaterialTheme.typography.bodySmall)
                            OutlinedTextField(
                                value = aggregateSetQuantity,
                                onValueChange = { aggregateSetQuantity = it },
                                label = { Text("Aggregate eggs set *") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth()
                            )
                            val requestedAssignmentQuantity = aggregateSetQuantity.toIntOrNull() ?: 0
                            Button(
                                onClick = {
                                    val lot = chosenLot?.first ?: return@Button
                                    val cycle = chosenAggregateCycle ?: return@Button
                                    viewModel.assignEggLot(lot.lotId, cycle.cycleId, requestedAssignmentQuantity) { err ->
                                        if (err != null) feedback = err to true else {
                                            feedback = "Saved aggregate incubation assignment" to false
                                            aggregateSetQuantity = ""
                                            selectedAggregateLot = null
                                        }
                                    }
                                },
                                enabled = requestedAssignmentQuantity > 0 && requestedAssignmentQuantity <= chosenLot.second
                            ) { Text("Save Aggregate Assignment") }
                        } else {
                            Text("Add an egg collection lot with unassigned quantity and start an incubation cycle first.", style = MaterialTheme.typography.bodySmall)
                        }

                        HorizontalDivider()
                        Text("Append aggregate outcome", style = MaterialTheme.typography.labelLarge)
                        if (aggregateAssignmentsWithCapacity.isNotEmpty() && chosenAggregateAssignment != null) {
                            GfmDropdownSelector(
                                label = "Incubation assignment",
                                options = aggregateAssignmentsWithCapacity,
                                selected = chosenAggregateAssignment,
                                optionLabel = { assignment ->
                                    val lotName = state.eggLots.firstOrNull { it.lotId == assignment.sourceLotId }
                                        ?.storageLocation?.ifBlank { assignment.sourceLotId.take(8) } ?: assignment.sourceLotId.take(8)
                                    "$lotName Â· ${assignment.quantitySet} set"
                                },
                                onSelected = { selectedAggregateAssignmentId = it.assignmentId }
                            )
                            val previousOutcomes = outcomesByAssignment[chosenAggregateAssignment.assignmentId].orEmpty()
                            val usedOutcomeCount = previousOutcomes.sumOf { it.hatchedCount + it.failedCount + it.infertileCount + it.unknownCount }
                            val remainingOutcomeCount = chosenAggregateAssignment.quantitySet - usedOutcomeCount
                            Text("Unclassified outcome capacity: $remainingOutcomeCount eggs", style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                                OutlinedTextField(value = aggregateHatched, onValueChange = { aggregateHatched = it }, label = { Text("Hatched") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                                OutlinedTextField(value = aggregateFailed, onValueChange = { aggregateFailed = it }, label = { Text("Failed") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                                OutlinedTextField(value = aggregateInfertile, onValueChange = { aggregateInfertile = it }, label = { Text("Infertile") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                                OutlinedTextField(value = aggregateUnknown, onValueChange = { aggregateUnknown = it }, label = { Text("Unknown") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                            }
                            OutlinedTextField(value = aggregateOutcomeNote, onValueChange = { aggregateOutcomeNote = it }, label = { Text("Observation note (optional)") }, modifier = Modifier.fillMaxWidth())
                            val aggregateCounts = listOf(aggregateHatched, aggregateFailed, aggregateInfertile, aggregateUnknown).map { it.toIntOrNull() ?: 0 }
                            val aggregateTotal = aggregateCounts.sum()
                            Button(
                                onClick = {
                                    viewModel.recordAggregateOutcome(
                                        chosenAggregateAssignment.assignmentId,
                                        aggregateCounts[0], aggregateCounts[1], aggregateCounts[2], aggregateCounts[3], aggregateOutcomeNote
                                    ) { err ->
                                        if (err != null) feedback = err to true else {
                                            feedback = "Saved aggregate hatch outcome" to false
                                            aggregateHatched = ""; aggregateFailed = ""; aggregateInfertile = ""; aggregateUnknown = ""; aggregateOutcomeNote = ""
                                        }
                                    }
                                },
                                enabled = aggregateCounts.all { it >= 0 } && aggregateTotal > 0 && aggregateTotal <= remainingOutcomeCount
                            ) { Text("Save Aggregate Outcome") }
                        } else {
                            Text("Assign eggs to a cycle before entering aggregate outcomes.", style = MaterialTheme.typography.bodySmall)
                        }

                        if (state.assignments.isNotEmpty()) {
                            HorizontalDivider()
                            Text("Aggregate assignments and outcomes", style = MaterialTheme.typography.labelLarge)
                            state.assignments.forEach { assignment ->
                                val cycleName = state.cycles.firstOrNull { it.cycleId == assignment.cycleId }?.incubatorName ?: assignment.cycleId
                                val outcomes = outcomesByAssignment[assignment.assignmentId].orEmpty()
                                val classified = outcomes.sumOf { it.hatchedCount + it.failedCount + it.infertileCount + it.unknownCount }
                                Text("$cycleName Â· ${assignment.quantitySet} eggs assigned Â· $classified classified", style = MaterialTheme.typography.bodyMedium)
                                outcomes.forEach { outcome ->
                                    Text("${outcome.hatchedCount} hatched Â· ${outcome.failedCount} failed Â· ${outcome.infertileCount} infertile Â· ${outcome.unknownCount} unknown Â· ${outcome.recordedAtUtc.take(10)}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }

                    if (state.batches.isNotEmpty()) {
                        Text("Recorded Hatch Batches (${state.batches.size})", style = MaterialTheme.typography.titleMedium)
                        state.batches.forEach { batch ->
                            val rate = GfmBusinessRules.calculateHatchRatePercent(batch.chicksHatched, batch.eggsSet)
                            val incName = cycleById[batch.cycleId]?.incubatorName ?: batch.cycleId
                            GfmCard {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Batch Â· $incName", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                    GfmStatusText("${String.format(Locale.US, "%.1f", rate)}% Hatch", StatusTone.NOMINAL)
                                }
                                Text(
                                    "Eggs set: ${batch.eggsSet} Â· Hatched: ${batch.chicksHatched} Â· Unhatched: ${batch.unhatchedCount}",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
                                )
                            }
                        }
                    }

                    state.candlingSessions.forEach { cs ->
                        val rate = GfmBusinessRules.calculateFertilityRatePercent(cs.fertileCount, cs.infertileCount, cs.earlyDeadCount)
                        GfmCard {
                            Text("Candling Â· Fertility ${String.format(Locale.US, "%.1f", rate)}%", style = MaterialTheme.typography.titleMedium)
                            Text("Fertile: ${cs.fertileCount} Â· Infertile: ${cs.infertileCount} Â· Early Dead: ${cs.earlyDeadCount}", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}

