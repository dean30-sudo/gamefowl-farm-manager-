package com.dean.gamefowlmanager.feature.health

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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dean.gamefowlmanager.data.local.*
import com.dean.gamefowlmanager.data.repository.BirdRepository
import com.dean.gamefowlmanager.data.repository.CoreRepository
import com.dean.gamefowlmanager.data.repository.HatchRepository
import com.dean.gamefowlmanager.data.repository.HealthRepository
import com.dean.gamefowlmanager.domain.policy.HealthCaseStatus
import com.dean.gamefowlmanager.ui.components.*
import com.dean.gamefowlmanager.ui.theme.GfmSpacing
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

private data class HealthHatchSourceSnapshot(
    val assignments: List<IncubationAssignmentEntity>,
    val outcomes: List<HatchOutcomeEntity>,
    val chickEvents: List<HatchChickEventEntity>,
    val legacyCohorts: List<ChickCohortEntity>
)

private data class HealthHatchSnapshot(
    val assignments: List<IncubationAssignmentEntity>,
    val outcomes: List<HatchOutcomeEntity>,
    val chickEvents: List<HatchChickEventEntity>,
    val legacyCohorts: List<ChickCohortEntity>,
    val programs: List<VaccinationProgramEntity>,
    val vaccinations: List<VaccinationRecordEntity>
)

data class HealthUiState(
    val isLoading: Boolean = false,
    val hasFarm: Boolean = false,
    val farmId: String? = null,
    val activePersonId: String? = null,
    val cases: List<HealthCaseEntity> = emptyList(),
    val subjects: List<HealthSubjectEntity> = emptyList(),
    val birds: List<BirdEntity> = emptyList(),
    val assignments: List<IncubationAssignmentEntity> = emptyList(),
    val outcomes: List<HatchOutcomeEntity> = emptyList(),
    val chickEvents: List<HatchChickEventEntity> = emptyList(),
    val legacyCohorts: List<ChickCohortEntity> = emptyList(),
    val programs: List<VaccinationProgramEntity> = emptyList(),
    val vaccinations: List<VaccinationRecordEntity> = emptyList(),
    val selectedCaseId: String? = null,
    val observations: List<HealthObservationEntity> = emptyList(),
    val treatments: List<TreatmentAdministrationEntity> = emptyList()
)

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class HealthViewModel @Inject constructor(
    private val sessionManager: FarmSessionManager,
    private val coreRepository: CoreRepository,
    private val healthRepository: HealthRepository,
    private val birdRepository: BirdRepository,
    private val hatchRepository: HatchRepository
) : ViewModel() {

    private val selectedCaseId = MutableStateFlow<String?>(null)

    private val resolvedSession = combine(
        sessionManager.session,
        coreRepository.observeFarms()
    ) { session, farms ->
        val farm = farms.find { it.farmId == session.farmId }
        farm?.farmId to session.personId
    }.flatMapLatest { (farmId, personId) ->
        if (farmId == null) flowOf(null to null)
        else coreRepository.observeStaffMembers(farmId).map { staff ->
            farmId to staff.find { it.personId == personId && it.isActive == 1 }?.personId
        }
    }

    private val selectedCaseDetails = combine(resolvedSession, selectedCaseId) { (farmId, _), caseId ->
        farmId to caseId
    }.flatMapLatest { (farmId, caseId) ->
        if (farmId == null || caseId == null) {
            flowOf(Triple<String?, List<HealthObservationEntity>, List<TreatmentAdministrationEntity>>(caseId, emptyList(), emptyList()))
        } else {
            combine(
                healthRepository.observeObservations(farmId, caseId),
                healthRepository.observeTreatments(farmId, caseId)
            ) { obs, trt ->
                Triple(caseId, obs, trt)
            }
        }
    }

    val uiState: StateFlow<HealthUiState> = resolvedSession.flatMapLatest { (farmId, personId) ->
        if (farmId == null) flowOf(HealthUiState(hasFarm = false))
        else {
            val base1 = combine(
                healthRepository.observeHealthCases(farmId),
                healthRepository.observeHealthSubjects(farmId),
                birdRepository.observeBirds(farmId)
            ) { cases, subjects, birds -> Triple(cases, subjects, birds) }

            val hatchFlow = combine(
                hatchRepository.observeAssignments(farmId),
                hatchRepository.observeOutcomes(farmId),
                hatchRepository.observeHatchChickEvents(farmId),
                hatchRepository.observeCohorts(farmId)
            ) { assignments, outcomes, chickEvents, legacyCohorts ->
                HealthHatchSourceSnapshot(assignments, outcomes, chickEvents, legacyCohorts)
            }
            val vaccinationFlow = combine(
                healthRepository.observeVaccinationPrograms(farmId),
                healthRepository.observeVaccinationRecords(farmId)
            ) { programs, vaccinations -> programs to vaccinations }
            val base2 = combine(hatchFlow, vaccinationFlow) { hatch, vaccination ->
                HealthHatchSnapshot(
                    hatch.assignments,
                    hatch.outcomes,
                    hatch.chickEvents,
                    hatch.legacyCohorts,
                    vaccination.first,
                    vaccination.second
                )
            }

            combine(base1, base2, selectedCaseDetails) { (cases, subjects, birds), hatch, (selCaseId, obs, trt) ->
                HealthUiState(
                    isLoading = false,
                    hasFarm = true,
                    farmId = farmId,
                    activePersonId = personId,
                    cases = cases,
                    subjects = subjects,
                    birds = birds,
                    assignments = hatch.assignments,
                    outcomes = hatch.outcomes,
                    chickEvents = hatch.chickEvents,
                    legacyCohorts = hatch.legacyCohorts,
                    programs = hatch.programs,
                    vaccinations = hatch.vaccinations,
                    selectedCaseId = selCaseId,
                    observations = obs,
                    treatments = trt
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HealthUiState(isLoading = true))

    fun selectCase(caseId: String?) {
        selectedCaseId.value = if (selectedCaseId.value == caseId) null else caseId
    }

    fun openHealthCase(
        subjectType: String,
        birdId: String?,
        cohortId: String?,
        assignmentId: String?,
        title: String,
        severity: String,
        notes: String,
        onResult: (String?) -> Unit
    ) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching {
                healthRepository.openHealthCase(
                    farmId = farmId,
                    subjectType = subjectType,
                    birdId = birdId,
                    cohortId = cohortId,
                    assignmentId = assignmentId,
                    title = title,
                    severity = severity,
                    notes = notes,
                    actorPersonId = actorId
                )
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Failed to open health case") }
        }
    }

    fun transitionCase(caseId: String, target: HealthCaseStatus, onResult: (String?) -> Unit) {
        val actorId = uiState.value.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching { healthRepository.transitionCaseStatus(caseId, target, actorId) }
                .onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Status transition rejected") }
        }
    }

    fun recordObservation(caseId: String, symptoms: String, tempText: String, notes: String, onResult: (String?) -> Unit) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        val parsedTemp = tempText.trim().takeIf { it.isNotEmpty() }?.let {
            it.toDoubleOrNull() ?: run {
                onResult("Temperature must be a valid decimal in °C.")
                return
            }
        }
        viewModelScope.launch {
            runCatching {
                healthRepository.recordObservation(farmId, caseId, symptoms, parsedTemp, actorId, notes)
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Observation log failed") }
        }
    }

    fun recordTreatment(caseId: String, medication: String, dosage: String, onResult: (String?) -> Unit) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching {
                healthRepository.recordTreatment(farmId, caseId, medication, dosage, actorId)
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Treatment log failed") }
        }
    }

    fun createProgram(name: String, targetDisease: String, recommendedAgeDays: Int, onResult: (String?) -> Unit) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching {
                healthRepository.createVaccinationProgram(farmId, name, targetDisease, recommendedAgeDays, actorId)
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Failed to create vaccination program") }
        }
    }

    fun recordVaccination(
        programId: String,
        subjectType: String,
        birdId: String?,
        cohortId: String?,
        assignmentId: String?,
        lotNumber: String,
        nextDueUtc: String?,
        onResult: (String?) -> Unit
    ) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching {
                healthRepository.recordVaccination(
                    farmId = farmId,
                    programId = programId,
                    subjectType = subjectType,
                    birdId = birdId,
                    cohortId = cohortId,
                    assignmentId = assignmentId,
                    administeredByPersonId = actorId,
                    lotNumber = lotNumber,
                    nextDueAtUtc = nextDueUtc
                )
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Failed to record vaccination") }
        }
    }
}

@Composable
fun HealthScreen(
    onNavigateHome: () -> Unit,
    viewModel: HealthViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var activeTab by remember { mutableIntStateOf(0) }
    var feedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    // Case creation state
    var showCaseForm by remember { mutableStateOf(false) }
    var subjectType by remember { mutableStateOf("BIRD") }
    var selectedBird by remember { mutableStateOf<BirdEntity?>(null) }
    var selectedAssignment by remember { mutableStateOf<IncubationAssignmentEntity?>(null) }
    var caseTitle by remember { mutableStateOf("") }
    var caseSeverity by remember { mutableStateOf("MODERATE") }
    var caseNotes by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("ALL") }
    var pendingTerminalTransition by remember { mutableStateOf<Pair<HealthCaseEntity, HealthCaseStatus>?>(null) }

    // Vaccination tab inputs
    var progName by remember { mutableStateOf("") }
    var progDisease by remember { mutableStateOf("") }
    var progAgeDays by remember { mutableStateOf("7") }
    var vacProgram by remember { mutableStateOf<VaccinationProgramEntity?>(null) }
    var vacSubjectType by remember { mutableStateOf("BIRD") }
    var vacBird by remember { mutableStateOf<BirdEntity?>(null) }
    var vacAssignment by remember { mutableStateOf<IncubationAssignmentEntity?>(null) }
    var vacLot by remember { mutableStateOf("") }
    var vacNextDue by remember { mutableStateOf("") }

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

    val birdById = remember(state.birds) { state.birds.associateBy { it.birdId } }
    val cohortById = remember(state.legacyCohorts) { state.legacyCohorts.associateBy { it.cohortId } }
    val eligibleChickAssignments = remember(state.assignments, state.outcomes, state.chickEvents) {
        val outcomesByAssignment = state.outcomes.groupBy { it.assignmentId }
        val eventsByAssignment = state.chickEvents.groupBy { it.assignmentId }
        state.assignments.mapNotNull { assignment ->
            val hatched = outcomesByAssignment[assignment.assignmentId].orEmpty().sumOf { it.hatchedCount.toLong() }
            val remaining = hatched + eventsByAssignment[assignment.assignmentId].orEmpty().sumOf { it.deltaCount.toLong() }
            if (remaining > 0L) assignment to remaining else null
        }
    }
    val subjectById = remember(state.subjects) { state.subjects.associateBy { it.subjectId } }
    val programById = remember(state.programs) { state.programs.associateBy { it.programId } }
    val todayIso = remember { LocalDate.now().toString() }

    fun describeSubject(subjectId: String): String {
        val sub = subjectById[subjectId] ?: return "Subject $subjectId"
        return when (sub.subjectType) {
            "BIRD" -> {
                val b = sub.birdId?.let { birdById[it] }
                if (b != null) "Bird ${b.wingBand} (${b.callName})" else "Bird ${sub.birdId}"
            }
            "HATCH_ASSIGNMENT" -> "Unidentified Chicks · Assignment ${sub.assignmentId?.take(8)}"
            else -> {
                val c = sub.cohortId?.let { cohortById[it] }
                if (c != null) "Cohort ${c.cohortLabel}" else "Cohort ${sub.cohortId}"
            }
        }
    }

    pendingTerminalTransition?.let { (healthCase, targetStatus) ->
        GfmConfirmDialog(
            title = "Confirm Terminal Case Lock (${targetStatus.name})",
            message = "Transitioning '${healthCase.title}' to ${targetStatus.name} permanently locks the case via SQLite trigger (trg_health_case_no_reopen). It cannot be reopened.",
            confirmLabel = "Lock as ${targetStatus.name}",
            isDestructive = true,
            onConfirm = {
                pendingTerminalTransition = null
                viewModel.transitionCase(healthCase.caseId, targetStatus) { err ->
                    feedback = if (err != null) err to true else "Case permanently locked as ${targetStatus.name}" to false
                }
            },
            onDismiss = { pendingTerminalTransition = null }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(GfmSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(GfmSpacing.md)
    ) {
        GfmSectionHeader(
            title = "Health & Vaccination",
            subtitle = "Bird and active Hatch Assignment subjects. CLOSED & VOIDED cases cannot reopen.",
            action = {
                if (activeTab == 0) {
                    Button(onClick = { showCaseForm = !showCaseForm }) {
                        Text(if (showCaseForm) "Close" else "+ Open Case")
                    }
                }
            }
        )

        GfmSegmentTabs(
            tabs = listOf("Health Cases", "Vaccinations"),
            selectedIndex = activeTab,
            onSelect = { activeTab = it }
        )

        feedback?.let { (msg, isError) ->
            GfmBanner(
                title = if (isError) "Policy / Validation Error" else "Health Update",
                message = msg,
                tone = if (isError) StatusTone.CRITICAL else StatusTone.NOMINAL
            )
        }

        if (activeTab == 0) {
            if (showCaseForm) {
                GfmCard(modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    Text("Open New Health Case (XOR Subject)", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                        listOf("BIRD", "HATCH_ASSIGNMENT").forEach { type ->
                            FilterChip(
                                selected = subjectType == type,
                                onClick = { subjectType = type },
                                label = { Text(if (type == "BIRD") "Individual Bird" else "Unidentified Chicks") }
                            )
                        }
                    }

                    if (subjectType == "BIRD") {
                        if (state.birds.isEmpty()) {
                            GfmBanner(
                                title = "No Registered Birds",
                                message = "Register a bird on the Birds tab or switch subject type to Chick Cohort.",
                                tone = StatusTone.WARNING
                            )
                        } else {
                            GfmDropdownSelector(
                                label = "Select Bird *",
                                options = state.birds,
                                selected = selectedBird ?: state.birds.firstOrNull(),
                                optionLabel = { "${it.wingBand} · ${it.callName} (${it.sex})" },
                                onSelected = { selectedBird = it }
                            )
                        }
                    } else {
                        if (eligibleChickAssignments.isEmpty()) {
                            GfmBanner(
                                title = "No Unidentified Hatched Chicks",
                                message = "Record aggregate hatch outcomes first. Only chicks still unidentified on an active farm assignment can receive group health records.",
                                tone = StatusTone.WARNING
                            )
                        } else {
                            GfmDropdownSelector(
                                label = "Select Hatch Assignment *",
                                options = eligibleChickAssignments,
                                selected = eligibleChickAssignments.firstOrNull { it.first.assignmentId == selectedAssignment?.assignmentId } ?: eligibleChickAssignments.firstOrNull(),
                                optionLabel = { "${it.first.assignmentId.take(8)} · ${it.second} unidentified chicks" },
                                onSelected = { selectedAssignment = it.first }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = caseTitle,
                        onValueChange = { caseTitle = it },
                        label = { Text("Case Title *") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Severity", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                        listOf("LOW", "MODERATE", "HIGH", "CRITICAL").forEach { sev ->
                            FilterChip(selected = caseSeverity == sev, onClick = { caseSeverity = sev }, label = { Text(sev) })
                        }
                    }
                    OutlinedTextField(
                        value = caseNotes,
                        onValueChange = { caseNotes = it },
                        label = { Text("Initial Clinical Notes") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    val resolvedBirdId = if (subjectType == "BIRD") (selectedBird ?: state.birds.firstOrNull())?.birdId else null
                    val resolvedAssignmentId = if (subjectType == "HATCH_ASSIGNMENT") (eligibleChickAssignments.firstOrNull { it.first.assignmentId == selectedAssignment?.assignmentId } ?: eligibleChickAssignments.firstOrNull())?.first?.assignmentId else null
                    val canSubmit = caseTitle.isNotBlank() &&
                        ((subjectType == "BIRD" && resolvedBirdId != null) || (subjectType == "HATCH_ASSIGNMENT" && resolvedAssignmentId != null))

                    Button(
                        onClick = {
                            viewModel.openHealthCase(
                                subjectType = subjectType,
                                birdId = resolvedBirdId,
                                cohortId = null,
                                assignmentId = resolvedAssignmentId,
                                title = caseTitle,
                                severity = caseSeverity,
                                notes = caseNotes
                            ) { err ->
                                if (err != null) {
                                    feedback = err to true
                                } else {
                                    feedback = "Opened health case '${caseTitle.trim()}'" to false
                                    caseTitle = ""
                                    caseNotes = ""
                                    showCaseForm = false
                                }
                            }
                        },
                        enabled = canSubmit
                    ) { Text("Save Health Case") }
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = { Text("Search health cases by title or notes") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)
            ) {
                listOf("ALL", "OPEN", "MONITORING", "ISOLATED", "CLOSED", "VOIDED").forEach { st ->
                    FilterChip(selected = statusFilter == st, onClick = { statusFilter = st }, label = { Text(st) })
                }
            }

            val filteredCases = remember(state.cases, searchQuery, statusFilter) {
                state.cases.filter { c ->
                    val matchesStatus = statusFilter == "ALL" || c.status == statusFilter
                    val q = searchQuery.trim()
                    val matchesQuery = q.isEmpty() || c.title.contains(q, true) || c.notes.contains(q, true)
                    matchesStatus && matchesQuery
                }
            }

            if (filteredCases.isEmpty()) {
                GfmEmptyState(
                    title = "No Matching Health Cases",
                    message = "Health observations, treatments, isolation cases, and terminal lock rules are tracked here."
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(GfmSpacing.sm)
                ) {
                    items(filteredCases, key = { it.caseId }) { item ->
                        val isTerminal = item.status == "CLOSED" || item.status == "VOIDED"
                        val isExpanded = state.selectedCaseId == item.caseId
                        val sevTone = when (item.severity) {
                            "CRITICAL", "HIGH" -> StatusTone.CRITICAL
                            "MODERATE" -> StatusTone.WARNING
                            else -> StatusTone.NOMINAL
                        }
                        val stTone = when (item.status) {
                            "CLOSED", "VOIDED" -> StatusTone.RESTRICTED
                            "ISOLATED" -> StatusTone.CRITICAL
                            "MONITORING" -> StatusTone.WARNING
                            else -> StatusTone.NOMINAL
                        }

                        GfmCard {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(item.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                GfmStatusText(item.status, stTone)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(describeSubject(item.subjectId), style = MaterialTheme.typography.bodyMedium)
                                GfmStatusText("${item.severity} SEVERITY", sevTone)
                            }
                            Text(
                                text = "Opened ${item.openedAtUtc}" + (item.closedAtUtc?.let { " · Closed $it" } ?: ""),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (item.notes.isNotBlank()) {
                                Text(item.notes, style = MaterialTheme.typography.bodyMedium)
                            }
                            OutlinedButton(onClick = { viewModel.selectCase(item.caseId) }) {
                                Text(if (isExpanded) "Hide Clinical Log" else "Open Case Details & Treatments")
                            }

                            if (isExpanded) {
                                HorizontalDivider()
                                if (isTerminal) {
                                    GfmBanner(
                                        title = "Terminal Case Lock (${item.status})",
                                        message = "CLOSED and VOIDED health cases are permanently locked by SQLite triggers and business policy.",
                                        tone = StatusTone.RESTRICTED
                                    )
                                } else {
                                    var obsSymptoms by remember(item.caseId) { mutableStateOf("") }
                                    var obsTemp by remember(item.caseId) { mutableStateOf("") }
                                    var obsNotes by remember(item.caseId) { mutableStateOf("") }
                                    var trtMed by remember(item.caseId) { mutableStateOf("") }
                                    var trtDosage by remember(item.caseId) { mutableStateOf("") }

                                    Text("Transition Case Status", style = MaterialTheme.typography.labelMedium)
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)
                                    ) {
                                        listOf(
                                            HealthCaseStatus.MONITORING,
                                            HealthCaseStatus.ISOLATED,
                                            HealthCaseStatus.CLOSED,
                                            HealthCaseStatus.VOIDED
                                        ).filter { it.name != item.status }.forEach { target ->
                                            OutlinedButton(
                                                onClick = {
                                                    if (target == HealthCaseStatus.CLOSED || target == HealthCaseStatus.VOIDED) {
                                                        pendingTerminalTransition = item to target
                                                    } else {
                                                        viewModel.transitionCase(item.caseId, target) { err ->
                                                            feedback = if (err != null) err to true else "Case moved to ${target.name}" to false
                                                        }
                                                    }
                                                }
                                            ) { Text(target.name) }
                                        }
                                    }

                                    Text("Record Clinical Observation", style = MaterialTheme.typography.labelMedium)
                                    OutlinedTextField(
                                        value = obsSymptoms,
                                        onValueChange = { obsSymptoms = it },
                                        label = { Text("Symptoms *") },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                                        OutlinedTextField(
                                            value = obsTemp,
                                            onValueChange = { obsTemp = it },
                                            label = { Text("Temp °C") },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedTextField(
                                            value = obsNotes,
                                            onValueChange = { obsNotes = it },
                                            label = { Text("Note") },
                                            modifier = Modifier.weight(2f)
                                        )
                                    }
                                    Button(
                                        onClick = {
                                            viewModel.recordObservation(item.caseId, obsSymptoms, obsTemp, obsNotes) { err ->
                                                if (err != null) feedback = err to true else {
                                                    feedback = "Recorded health observation" to false
                                                    obsSymptoms = ""; obsTemp = ""; obsNotes = ""
                                                }
                                            }
                                        },
                                        enabled = obsSymptoms.isNotBlank()
                                    ) { Text("Save Observation") }

                                    HorizontalDivider()
                                    Text("Record Treatment Administration", style = MaterialTheme.typography.labelMedium)
                                    Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                                        OutlinedTextField(
                                            value = trtMed,
                                            onValueChange = { trtMed = it },
                                            label = { Text("Medication *") },
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedTextField(
                                            value = trtDosage,
                                            onValueChange = { trtDosage = it },
                                            label = { Text("Dosage *") },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Button(
                                        onClick = {
                                            viewModel.recordTreatment(item.caseId, trtMed, trtDosage) { err ->
                                                if (err != null) feedback = err to true else {
                                                    feedback = "Recorded treatment administration" to false
                                                    trtMed = ""; trtDosage = ""
                                                }
                                            }
                                        },
                                        enabled = trtMed.isNotBlank() && trtDosage.isNotBlank()
                                    ) { Text("Save Treatment") }
                                }

                                if (state.observations.isNotEmpty()) {
                                    Text("Observations (${state.observations.size})", style = MaterialTheme.typography.labelMedium)
                                    state.observations.forEach { obs ->
                                        val tempLabel = obs.temperatureC?.let { " · ${it}°C" } ?: ""
                                        Text(
                                            "• ${obs.symptoms}$tempLabel (${obs.observedAtUtc})",
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                }
                                if (state.treatments.isNotEmpty()) {
                                    Text("Treatments (${state.treatments.size})", style = MaterialTheme.typography.labelMedium)
                                    state.treatments.forEach { trt ->
                                        Text(
                                            "• ${trt.medicationName} — ${trt.dosage} (${trt.administeredAtUtc})",
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(GfmSpacing.md)
            ) {
                GfmCard {
                    Text("Create Vaccination Program", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(value = progName, onValueChange = { progName = it }, label = { Text("Program Name *") }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                        OutlinedTextField(value = progDisease, onValueChange = { progDisease = it }, label = { Text("Target Disease *") }, modifier = Modifier.weight(2f))
                        OutlinedTextField(
                            value = progAgeDays,
                            onValueChange = { progAgeDays = it },
                            label = { Text("Age (days)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Button(
                        onClick = {
                            val age = progAgeDays.toIntOrNull() ?: -1
                            viewModel.createProgram(progName, progDisease, age) { err ->
                                if (err != null) feedback = err to true else {
                                    feedback = "Added vaccination program '${progName.trim()}'" to false
                                    progName = ""; progDisease = ""
                                }
                            }
                        },
                        enabled = progName.isNotBlank() && progDisease.isNotBlank() && (progAgeDays.toIntOrNull() ?: -1) >= 0
                    ) { Text("Save Vaccination Program") }
                }

                GfmCard {
                    Text("Record Vaccination Administration", style = MaterialTheme.typography.titleMedium)
                    if (state.programs.isEmpty()) {
                        GfmBanner(
                            title = "Program Required",
                            message = "Create at least one vaccination program above before logging doses.",
                            tone = StatusTone.WARNING
                        )
                    } else {
                        val activeProgram = vacProgram ?: state.programs.first()
                        GfmDropdownSelector(
                            label = "Vaccination Program *",
                            options = state.programs,
                            selected = activeProgram,
                            optionLabel = { "${it.name} (${it.targetDisease}, Day ${it.recommendedAgeDays})" },
                            onSelected = { vacProgram = it }
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                            listOf("BIRD", "HATCH_ASSIGNMENT").forEach { t ->
                                FilterChip(
                                    selected = vacSubjectType == t,
                                    onClick = { vacSubjectType = t },
                                    label = { Text(if (t == "BIRD") "Individual Bird" else "Unidentified Chicks") }
                                )
                            }
                        }
                        if (vacSubjectType == "BIRD") {
                            if (state.birds.isNotEmpty()) {
                                GfmDropdownSelector(
                                    label = "Select Bird *",
                                    options = state.birds,
                                    selected = vacBird ?: state.birds.firstOrNull(),
                                    optionLabel = { "${it.wingBand} · ${it.callName}" },
                                    onSelected = { vacBird = it }
                                )
                            } else {
                                Text("No registered birds found.", style = MaterialTheme.typography.bodyMedium)
                            }
                        } else {
                            if (eligibleChickAssignments.isNotEmpty()) {
                                GfmDropdownSelector(
                                    label = "Select Hatch Assignment *",
                                    options = eligibleChickAssignments,
                                    selected = eligibleChickAssignments.firstOrNull { it.first.assignmentId == vacAssignment?.assignmentId } ?: eligibleChickAssignments.firstOrNull(),
                                    optionLabel = { "${it.first.assignmentId.take(8)} · ${it.second} unidentified chicks" },
                                    onSelected = { vacAssignment = it.first }
                                )
                            } else {
                                Text("No unidentified hatched chicks available.", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                            OutlinedTextField(
                                value = vacLot,
                                onValueChange = { vacLot = it },
                                label = { Text("Vaccine Lot #") },
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = vacNextDue,
                                onValueChange = { vacNextDue = it },
                                label = { Text("Next Booster (YYYY-MM-DD)") },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        val targetBirdId = if (vacSubjectType == "BIRD") (vacBird ?: state.birds.firstOrNull())?.birdId else null
                        val targetAssignmentId = if (vacSubjectType == "HATCH_ASSIGNMENT") (eligibleChickAssignments.firstOrNull { it.first.assignmentId == vacAssignment?.assignmentId } ?: eligibleChickAssignments.firstOrNull())?.first?.assignmentId else null
                        Button(
                            onClick = {
                                viewModel.recordVaccination(
                                    programId = activeProgram.programId,
                                    subjectType = vacSubjectType,
                                    birdId = targetBirdId,
                                    cohortId = null,
                                    assignmentId = targetAssignmentId,
                                    lotNumber = vacLot,
                                    nextDueUtc = vacNextDue.takeIf { it.isNotBlank() }
                                ) { err ->
                                    if (err != null) feedback = err to true else {
                                        feedback = "Recorded vaccination (and booster reminder if set)" to false
                                        vacLot = ""; vacNextDue = ""
                                    }
                                }
                            },
                            enabled = (vacSubjectType == "BIRD" && targetBirdId != null) || (vacSubjectType == "HATCH_ASSIGNMENT" && targetAssignmentId != null)
                        ) { Text("Record Vaccination") }
                    }
                }

                if (state.vaccinations.isEmpty()) {
                    GfmEmptyState(
                        title = "No Vaccinations Administered",
                        message = "Vaccination records and automatic booster reminders will list here."
                    )
                } else {
                    state.vaccinations.forEach { rec ->
                        val prog = programById[rec.programId]
                        val dueDate = rec.nextDueAtUtc?.take(10)
                        val boosterBadge: Pair<String, StatusTone>? = when {
                            dueDate == null -> null
                            dueDate < todayIso -> "BOOSTER OVERDUE ($dueDate)" to StatusTone.CRITICAL
                            dueDate == todayIso -> "BOOSTER DUE TODAY" to StatusTone.WARNING
                            else -> "NEXT BOOSTER: $dueDate" to StatusTone.NOMINAL
                        }
                        GfmCard {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    text = prog?.name ?: "Program ${rec.programId.take(8)}",
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                boosterBadge?.let { (label, tone) ->
                                    GfmStatusText(label, tone)
                                }
                            }
                            Text(
                                text = "${describeSubject(rec.subjectId)} · Lot ${rec.lotNumber.ifBlank { "N/A" }}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "Given: ${rec.administeredAtUtc}" + (rec.nextDueAtUtc?.let { " · Next due: $it" } ?: ""),
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
