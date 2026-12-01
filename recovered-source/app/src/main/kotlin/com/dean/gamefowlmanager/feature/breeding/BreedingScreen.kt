package com.dean.gamefowlmanager.feature.breeding

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dean.gamefowlmanager.data.local.*
import com.dean.gamefowlmanager.data.repository.BirdRepository
import com.dean.gamefowlmanager.data.repository.BreedingRepository
import com.dean.gamefowlmanager.data.repository.CoreRepository
import com.dean.gamefowlmanager.domain.policy.PairingStatus
import com.dean.gamefowlmanager.ui.components.*
import com.dean.gamefowlmanager.ui.theme.GfmSpacing
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

data class BreedingUiState(
    val isLoading: Boolean = false,
    val hasFarm: Boolean = false,
    val farmId: String? = null,
    val activePersonId: String? = null,
    val birds: List<BirdEntity> = emptyList(),
    val pairings: List<PairingEntity> = emptyList(),
    val observedEvents: List<ObservedBreedingEventEntity> = emptyList(),
    val parentageAssertions: List<ParentageAssertionEntity> = emptyList(),
    val coiSnapshots: List<CoiSnapshotEntity> = emptyList()
)

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class BreedingViewModel @Inject constructor(
    private val sessionManager: FarmSessionManager,
    private val coreRepository: CoreRepository,
    private val birdRepository: BirdRepository,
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

    val uiState: StateFlow<BreedingUiState> = resolvedSession.flatMapLatest { (farmId, personId) ->
        if (farmId == null) flowOf(BreedingUiState(hasFarm = false))
        else combine(
            birdRepository.observeBirds(farmId),
            breedingRepository.observePairings(farmId),
            breedingRepository.observeAllEvents(farmId),
            breedingRepository.observeParentageAssertions(farmId),
            breedingRepository.observeCoiSnapshots(farmId)
        ) { birds, pairings, events, parentage, coi ->
            BreedingUiState(
                isLoading = false,
                hasFarm = true,
                farmId = farmId,
                activePersonId = personId,
                birds = birds,
                pairings = pairings,
                observedEvents = events,
                parentageAssertions = parentage,
                coiSnapshots = coi
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BreedingUiState(isLoading = true))

    suspend fun previewOverlaps(sireId: String, damId: String): Int {
        val farmId = uiState.value.farmId ?: return 0
        return breedingRepository.countActiveOverlaps(farmId, sireId, damId)
    }

    fun createPairing(
        sireId: String,
        damId: String,
        penLabel: String,
        ackOverlap: Boolean,
        notes: String,
        onResult: (String?) -> Unit
    ) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching {
                breedingRepository.createPairing(farmId, sireId, damId, penLabel, ackOverlap, actorId, notes)
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Failed to create pairing") }
        }
    }

    fun transitionPairing(pairingId: String, status: PairingStatus, onResult: (String?) -> Unit) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching {
                breedingRepository.transitionPairingStatus(farmId, pairingId, status, actorId)
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Failed to update pairing status") }
        }
    }

    fun logObservedEvent(pairingId: String, note: String, onResult: (String?) -> Unit) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching {
                breedingRepository.recordObservedBreedingEvent(farmId, pairingId, actorId, note)
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Failed to record event") }
        }
    }

    fun assertParentage(
        birdId: String,
        sireId: String?,
        damId: String?,
        evidenceType: String,
        onResult: (String?) -> Unit
    ) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching {
                breedingRepository.recordParentageAssertion(farmId, birdId, sireId, damId, evidenceType, actorId)
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Parentage assertion failed") }
        }
    }

    fun calculateCoi(sireId: String, damId: String, onResult: (Double?, String?) -> Unit) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult(null, "No active farm")
        val actorId = state.activePersonId ?: return onResult(null, "No active operator")
        viewModelScope.launch {
            runCatching {
                breedingRepository.calculateAndSaveCoiSnapshot(
                    farmId = farmId,
                    sireBirdId = sireId,
                    damBirdId = damId,
                    birds = state.birds,
                    actorPersonId = actorId,
                    parentageAssertions = state.parentageAssertions
                )
            }.onSuccess { pct -> onResult(pct, null) }
                .onFailure { onResult(null, it.message ?: "COI calculation failed") }
        }
    }
}

@Composable
fun BreedingScreen(
    onNavigateHome: () -> Unit,
    viewModel: BreedingViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var activeTab by remember { mutableIntStateOf(0) }
    var showCreate by remember { mutableStateOf(false) }

    // Isolated Tab 0 (+Pair) selection state
    var selectedSire by remember { mutableStateOf<BirdEntity?>(null) }
    var selectedDam by remember { mutableStateOf<BirdEntity?>(null) }
    var penLabel by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var overlapCount by remember { mutableIntStateOf(0) }
    var ackOverlap by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var eventTargetPairingId by remember { mutableStateOf<String?>(null) }
    var eventNote by remember { mutableStateOf("") }
    var pendingTransition by remember { mutableStateOf<Pair<PairingEntity, PairingStatus>?>(null) }

    // Isolated Tab 1 (Parentage Assertion) selection state
    var targetOffspring by remember { mutableStateOf<BirdEntity?>(null) }
    var parentSire by remember { mutableStateOf<BirdEntity?>(null) }
    var parentDam by remember { mutableStateOf<BirdEntity?>(null) }
    var parentEvidenceType by remember { mutableStateOf("PEDIGREE_RECORD") }

    // Isolated Tab 2 (COI Calculator) selection state
    var coiSire by remember { mutableStateOf<BirdEntity?>(null) }
    var coiDam by remember { mutableStateOf<BirdEntity?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }

    LaunchedEffect(selectedSire, selectedDam) {
        ackOverlap = false
        val s = selectedSire
        val d = selectedDam
        overlapCount = if (s != null && d != null && s.birdId != d.birdId) {
            viewModel.previewOverlaps(s.birdId, d.birdId)
        } else 0
    }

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

    val birdsById = remember(state.birds) { state.birds.associateBy { it.birdId } }

    pendingTransition?.let { (pairing, targetStatus) ->
        GfmConfirmDialog(
            title = "Confirm Pairing Status Change",
            message = "Mark pairing in Pen ${pairing.penLabel.ifBlank { pairing.pairingId.take(8) }} as ${targetStatus.name}?",
            confirmLabel = targetStatus.name,
            isDestructive = targetStatus == PairingStatus.CANCELLED,
            onConfirm = {
                pendingTransition = null
                viewModel.transitionPairing(pairing.pairingId, targetStatus) { err ->
                    feedback = if (err != null) err to true else "Pairing moved to ${targetStatus.name}" to false
                }
            },
            onDismiss = { pendingTransition = null }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(GfmSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(GfmSpacing.md)
    ) {
        GfmSectionHeader(
            title = "Breeding & Pairing (PO-06)",
            subtitle = "Distinct Sire & Dam required. Observed events never auto-mutate parentage.",
            action = {
                Button(onClick = { showCreate = !showCreate }) {
                    Text(if (showCreate) "Close" else "+ Pair")
                }
            }
        )

        GfmSegmentTabs(
            tabs = listOf("Pairings", "Parentage", "COI Calc"),
            selectedIndex = activeTab,
            onSelect = { activeTab = it }
        )

        feedback?.let { (msg, isError) ->
            GfmBanner(
                title = if (isError) "PO-06 / Validation Error" else "Breeding Update",
                message = msg,
                tone = if (isError) StatusTone.CRITICAL else StatusTone.NOMINAL
            )
        }

        if (showCreate) {
            GfmCard(modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                Text("New Sire / Dam Pairing", style = MaterialTheme.typography.titleMedium)
                val males = state.birds.filter { it.sex == "MALE" }
                val females = state.birds.filter { it.sex == "FEMALE" }
                GfmDropdownSelector(
                    label = "Sire (Male)",
                    options = males,
                    selected = selectedSire,
                    optionLabel = { "${it.wingBand} · ${it.callName}" },
                    onSelected = { selectedSire = it }
                )
                GfmDropdownSelector(
                    label = "Dam (Female)",
                    options = females,
                    selected = selectedDam,
                    optionLabel = { "${it.wingBand} · ${it.callName}" },
                    onSelected = { selectedDam = it }
                )
                OutlinedTextField(value = penLabel, onValueChange = { penLabel = it }, label = { Text("Pen / Yard Label") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Pairing Notes") }, modifier = Modifier.fillMaxWidth())

                if (overlapCount > 0) {
                    GfmBanner(
                        title = "PO-06 Overlap Warning ($overlapCount active pairing(s))",
                        message = "Selected Sire or Dam already participates in an active PLANNED/IN_PROGRESS pairing.",
                        tone = StatusTone.WARNING
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = ackOverlap, onCheckedChange = { ackOverlap = it })
                        Text("Acknowledge overlapping breeding window", style = MaterialTheme.typography.bodyMedium)
                    }
                }

                Button(
                    onClick = {
                        val s = selectedSire ?: return@Button
                        val d = selectedDam ?: return@Button
                        isSubmitting = true
                        viewModel.createPairing(s.birdId, d.birdId, penLabel, ackOverlap, notes) { err ->
                            isSubmitting = false
                            if (err != null) feedback = err to true else {
                                feedback = "Pairing created" to false
                                penLabel = ""; notes = ""; ackOverlap = false; showCreate = false
                            }
                        }
                    },
                    enabled = !isSubmitting && selectedSire != null && selectedDam != null && (overlapCount == 0 || ackOverlap),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Create Pairing") }
            }
        }

        when (activeTab) {
            0 -> {
                if (state.pairings.isEmpty()) {
                    GfmEmptyState(
                        title = "No Breeding Pairings Recorded",
                        message = "Register Sire and Dam birds first, then create a pairing."
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(GfmSpacing.sm)
                    ) {
                        items(state.pairings, key = { it.pairingId }) { pairing ->
                            val sire = birdsById[pairing.sireBirdId]
                            val dam = birdsById[pairing.damBirdId]
                            val events = state.observedEvents.filter { it.pairingId == pairing.pairingId }
                            val pairingTone = when (pairing.status) {
                                "IN_PROGRESS" -> StatusTone.NOMINAL
                                "PLANNED" -> StatusTone.WARNING
                                else -> StatusTone.RESTRICTED
                            }
                            GfmCard {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Pen ${pairing.penLabel.ifBlank { "Unassigned" }}", style = MaterialTheme.typography.titleMedium)
                                    GfmStatusText(pairing.status, pairingTone)
                                }
                                Text(
                                    "Sire: ${sire?.wingBand ?: pairing.sireBirdId} × Dam: ${dam?.wingBand ?: pairing.damBirdId}",
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                Text("Observed mating events: ${events.size}", style = MaterialTheme.typography.bodyMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                                    if (pairing.status == "PLANNED") {
                                        OutlinedButton(onClick = {
                                            viewModel.transitionPairing(pairing.pairingId, PairingStatus.IN_PROGRESS) { err ->
                                                feedback = if (err != null) err to true else "Pairing started" to false
                                            }
                                        }) { Text("Start") }
                                        OutlinedButton(onClick = { pendingTransition = pairing to PairingStatus.CANCELLED }) {
                                            Text("Cancel")
                                        }
                                    }
                                    if (pairing.status == "IN_PROGRESS") {
                                        OutlinedButton(onClick = { pendingTransition = pairing to PairingStatus.COMPLETED }) {
                                            Text("Complete")
                                        }
                                        OutlinedButton(onClick = { pendingTransition = pairing to PairingStatus.CANCELLED }) {
                                            Text("Cancel")
                                        }
                                    }
                                    TextButton(onClick = {
                                        eventTargetPairingId = if (eventTargetPairingId == pairing.pairingId) null else pairing.pairingId
                                    }) { Text("+ Log Observation") }
                                }
                                if (eventTargetPairingId == pairing.pairingId) {
                                    OutlinedTextField(
                                        value = eventNote,
                                        onValueChange = { eventNote = it },
                                        label = { Text("Observed Event Note (Non-inferential)") },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Button(
                                        onClick = {
                                            viewModel.logObservedEvent(pairing.pairingId, eventNote) { err ->
                                                if (err != null) feedback = err to true else {
                                                    feedback = "Observed breeding event saved" to false
                                                    eventNote = ""; eventTargetPairingId = null
                                                }
                                            }
                                        },
                                        enabled = eventNote.isNotBlank()
                                    ) { Text("Save Observation") }
                                }
                            }
                        }
                    }
                }
            }
            1 -> {
                Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(GfmSpacing.md)) {
                    GfmCard {
                        Text("Verified Parentage Assertion (PO-06)", style = MaterialTheme.typography.titleMedium)
                        GfmDropdownSelector(
                            label = "Offspring Bird",
                            options = state.birds,
                            selected = targetOffspring,
                            optionLabel = { "${it.wingBand} · ${it.callName}" },
                            onSelected = { targetOffspring = it }
                        )
                        GfmDropdownSelector(
                            label = "Verified Sire (Optional)",
                            options = state.birds.filter { it.sex == "MALE" },
                            selected = parentSire,
                            optionLabel = { "${it.wingBand} · ${it.callName}" },
                            onSelected = { parentSire = it }
                        )
                        if (parentSire != null) {
                            TextButton(onClick = { parentSire = null }) { Text("Clear Sire") }
                        }
                        GfmDropdownSelector(
                            label = "Verified Dam (Optional)",
                            options = state.birds.filter { it.sex == "FEMALE" },
                            selected = parentDam,
                            optionLabel = { "${it.wingBand} · ${it.callName}" },
                            onSelected = { parentDam = it }
                        )
                        if (parentDam != null) {
                            TextButton(onClick = { parentDam = null }) { Text("Clear Dam") }
                        }
                        GfmDropdownSelector(
                            label = "Evidence Type",
                            options = listOf("PEDIGREE_RECORD", "DNA_TEST", "CONTROLLED_PEN_RECORD"),
                            selected = parentEvidenceType,
                            optionLabel = { it },
                            onSelected = { parentEvidenceType = it }
                        )
                        Button(
                            onClick = {
                                val off = targetOffspring ?: return@Button
                                viewModel.assertParentage(off.birdId, parentSire?.birdId, parentDam?.birdId, parentEvidenceType) { err ->
                                    feedback = if (err != null) err to true else "Saved verified parentage assertion" to false
                                }
                            },
                            enabled = targetOffspring != null
                        ) { Text("Save Parentage Assertion") }
                    }
                    state.parentageAssertions.forEach { pa ->
                        GfmCard {
                            Text("Bird: ${birdsById[pa.birdId]?.wingBand ?: pa.birdId}", style = MaterialTheme.typography.titleMedium)
                            Text("Evidence: ${pa.evidenceType} · Sire: ${birdsById[pa.sireBirdId]?.wingBand ?: "—"} · Dam: ${birdsById[pa.damBirdId]?.wingBand ?: "—"}", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            else -> {
                Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(GfmSpacing.md)) {
                    GfmCard {
                        Text("Offline Pedigree COI Calculator", style = MaterialTheme.typography.titleMedium)
                        GfmDropdownSelector(
                            label = "Candidate Sire",
                            options = state.birds.filter { it.sex == "MALE" },
                            selected = coiSire,
                            optionLabel = { "${it.wingBand} · ${it.callName}" },
                            onSelected = { coiSire = it }
                        )
                        GfmDropdownSelector(
                            label = "Candidate Dam",
                            options = state.birds.filter { it.sex == "FEMALE" },
                            selected = coiDam,
                            optionLabel = { "${it.wingBand} · ${it.callName}" },
                            onSelected = { coiDam = it }
                        )
                        Button(
                            onClick = {
                                val s = coiSire ?: return@Button
                                val d = coiDam ?: return@Button
                                isSubmitting = true
                                viewModel.calculateCoi(s.birdId, d.birdId) { pct, err ->
                                    isSubmitting = false
                                    feedback = if (err != null || pct == null) {
                                        (err ?: "COI calculation failed") to true
                                    } else {
                                        "Calculated 5-gen COI: ${String.format(Locale.US, "%.2f", pct)}% (${coiRiskLabel(pct)})" to false
                                    }
                                }
                            },
                            enabled = !isSubmitting && coiSire != null && coiDam != null
                        ) { Text("Compute & Save 5-Generation COI") }
                    }
                    state.coiSnapshots.forEach { snap ->
                        val riskTone = when {
                            snap.coiPercentage >= 12.5 -> StatusTone.CRITICAL
                            snap.coiPercentage >= 6.25 -> StatusTone.WARNING
                            else -> StatusTone.NOMINAL
                        }
                        GfmCard {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    "${birdsById[snap.sireBirdId]?.wingBand ?: snap.sireBirdId} × ${birdsById[snap.damBirdId]?.wingBand ?: snap.damBirdId}",
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                GfmStatusText(coiRiskLabel(snap.coiPercentage), riskTone)
                            }
                            Text(
                                "COI: ${String.format(Locale.US, "%.2f", snap.coiPercentage)}% (${snap.generationsEvaluated} gen)",
                                style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun coiRiskLabel(coiPercent: Double): String = when {
    coiPercent >= 12.5 -> "ELEVATED (>=12.5%)"
    coiPercent >= 6.25 -> "MODERATE (6.25-12.5%)"
    else -> "LOW RISK (<6.25%)"
}

