package com.dean.gamefowlmanager.feature.birds

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
import com.dean.gamefowlmanager.domain.policy.BirdStatus
import com.dean.gamefowlmanager.domain.policy.CorrectionCaseState
import com.dean.gamefowlmanager.ui.components.*
import com.dean.gamefowlmanager.ui.theme.GfmSpacing
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import javax.inject.Inject

data class BirdsUiState(
    val isLoading: Boolean = false,
    val hasFarm: Boolean = false,
    val farmId: String? = null,
    val activePersonId: String? = null,
    val birds: List<BirdEntity> = emptyList(),
    val effectiveStatuses: Map<String, BirdEffectiveStatusProjection> = emptyMap(),
    val breeds: List<BreedEntity> = emptyList(),
    val bloodlines: List<BloodlineEntity> = emptyList(),
    val correctionCases: List<BirdCorrectionCaseEntity> = emptyList(),
    val staff: List<FarmStaffProjection> = emptyList(),
    val hatchSourceLinks: List<BirdHatchSourceLinkEntity> = emptyList()
)

data class BirdDetailState(
    val statusEvents: List<BirdStatusEventEntity> = emptyList(),
    val bloodlineAssignments: List<BirdBloodlineAssignmentEntity> = emptyList(),
    val attachments: List<AttachmentEntity> = emptyList()
)

enum class BirdSortMode(val label: String) {
    NEWEST("Newest"),
    WING_BAND("Wing Band"),
    CALL_NAME("Call Name")
}

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class BirdsViewModel @Inject constructor(
    private val sessionManager: FarmSessionManager,
    private val coreRepository: CoreRepository,
    private val birdRepository: BirdRepository,
    private val hatchRepository: HatchRepository
) : ViewModel() {

    private val selectedBirdId = MutableStateFlow<String?>(null)

    private val resolvedSession = combine(
        sessionManager.session,
        coreRepository.observeFarms()
    ) { session, farms ->
        val farm = farms.find { it.farmId == session.farmId }
        farm?.farmId to session.personId
    }.flatMapLatest { (farmId, personId) ->
        if (farmId == null) flowOf(Triple<String?, String?, List<FarmStaffProjection>>(null, null, emptyList()))
        else coreRepository.observeStaffMembers(farmId).map { staff ->
            val resolvedPerson = staff.find { it.personId == personId && it.isActive == 1 }?.personId
            Triple(farmId, resolvedPerson, staff)
        }
    }

    val uiState: StateFlow<BirdsUiState> = resolvedSession.flatMapLatest { (farmId, personId, staff) ->
        if (farmId == null) {
            flowOf(BirdsUiState(hasFarm = false))
        } else {
            val f1 = combine(
                birdRepository.observeBirds(farmId),
                birdRepository.observeBirdEffectiveStatuses(farmId),
                birdRepository.observeBreeds(farmId)
            ) { birds, eff, breeds -> Triple(birds, eff, breeds) }

            val f2 = combine(
                birdRepository.observeBloodlines(farmId),
                birdRepository.observeCorrectionCases(farmId)
            ) { bloodlines, cases -> bloodlines to cases }
            val f3 = hatchRepository.observeBirdHatchSourceLinks(farmId)

            combine(f1, f2, f3) { (birds, eff, breeds), (bloodlines, cases), hatchSourceLinks ->
                BirdsUiState(
                    isLoading = false,
                    hasFarm = true,
                    farmId = farmId,
                    activePersonId = personId,
                    birds = birds,
                    effectiveStatuses = eff.associateBy { it.birdId },
                    breeds = breeds,
                    bloodlines = bloodlines,
                    correctionCases = cases,
                    staff = staff,
                    hatchSourceLinks = hatchSourceLinks
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BirdsUiState(isLoading = true))

    val detailState: StateFlow<BirdDetailState> = combine(
        resolvedSession,
        selectedBirdId
    ) { (farmId, _, _), birdId ->
        farmId to birdId
    }.flatMapLatest { (farmId, birdId) ->
        if (farmId == null || birdId == null) {
            flowOf(BirdDetailState())
        } else {
            combine(
                birdRepository.observeStatusEvents(farmId, birdId),
                birdRepository.observeBloodlineAssignments(farmId, birdId),
                birdRepository.observeAttachments(farmId, birdId)
            ) { events, bloodlines, attachments ->
                BirdDetailState(events, bloodlines, attachments)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BirdDetailState())

    fun selectBird(birdId: String?) {
        selectedBirdId.value = birdId
    }

    fun registerBird(
        wingBand: String,
        callName: String,
        sex: String,
        legBand: String,
        breedId: String?,
        sireBirdId: String?,
        damBirdId: String?,
        plumageColor: String,
        combType: String,
        notes: String,
        idempotencyKey: String? = null,
        onResult: (String?) -> Unit
    ) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("Initialize farm workspace first")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching {
                birdRepository.registerBird(
                    farmId = farmId,
                    wingBand = wingBand,
                    callName = callName,
                    sex = sex,
                    recordedByPersonId = actorId,
                    legBand = legBand,
                    breedId = breedId,
                    sireBirdId = sireBirdId,
                    damBirdId = damBirdId,
                    plumageColor = plumageColor,
                    combType = combType,
                    notes = notes,
                    idempotencyKey = idempotencyKey
                )
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Registration failed") }
        }
    }

    fun updateBirdNotes(
        bird: BirdEntity,
        legBand: String,
        plumage: String,
        comb: String,
        notes: String,
        onResult: (String?) -> Unit
    ) {
        val actorId = uiState.value.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching {
                birdRepository.updateBirdProfile(
                    farmId = bird.farmId,
                    birdId = bird.birdId,
                    actorPersonId = actorId,
                    legBand = legBand,
                    hatchDateUtc = bird.hatchDateUtc,
                    breedId = bird.breedId,
                    plumageColor = plumage,
                    combType = comb,
                    notes = notes
                )
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Update failed") }
        }
    }

    fun createBreed(name: String, onResult: (String?) -> Unit) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching { birdRepository.createBreed(farmId, name, actorId) }
                .onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Failed to create breed") }
        }
    }

    fun createBloodline(breedId: String?, name: String, lineageNote: String, onResult: (String?) -> Unit) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching { birdRepository.createBloodline(farmId, breedId, name, actorId, lineageNote) }
                .onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Failed to create bloodline") }
        }
    }

    fun assignBloodline(birdId: String, bloodlineId: String, percentage: Double, onResult: (String?) -> Unit) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching { birdRepository.assignBloodline(farmId, birdId, bloodlineId, percentage, actorId) }
                .onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Failed to assign bloodline") }
        }
    }

    fun openCorrectionCase(
        birdId: String,
        sourceEventId: String,
        proposedStatus: BirdStatus,
        reason: String,
        onResult: (String?) -> Unit
    ) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching {
                birdRepository.openCorrectionCase(
                    farmId = farmId,
                    birdId = birdId,
                    sourceEventId = sourceEventId,
                    proposedStatus = proposedStatus,
                    reason = reason,
                    requestedByPersonId = actorId
                )
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Correction request failed") }
        }
    }

    fun reviewCorrectionCase(
        caseId: String,
        decision: CorrectionCaseState,
        reviewNote: String,
        onResult: (String?) -> Unit
    ) {
        val actorId = uiState.value.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching {
                birdRepository.reviewCorrectionCase(caseId, actorId, decision, reviewNote)
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Review failed") }
        }
    }

    fun attachPhoto(birdId: String, uri: Uri, sha256Hex: String, mimeType: String, onResult: (String?) -> Unit) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching {
                birdRepository.addBirdPhotoAttachment(farmId, birdId, uri.toString(), sha256Hex, mimeType, actorId)
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Failed to attach photo") }
        }
    }
}

@Composable
fun BirdsScreen(
    onNavigateHome: () -> Unit,
    viewModel: BirdsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val detailState by viewModel.detailState.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var sexFilter by remember { mutableStateOf("ALL") }
    var statusFilter by remember { mutableStateOf("ALL") }
    var sortMode by remember { mutableStateOf(BirdSortMode.NEWEST) }
    var showCreate by remember { mutableStateOf(false) }
    var inspectedBirdId by remember { mutableStateOf<String?>(null) }

    var wingBand by remember { mutableStateOf("") }
    var legBand by remember { mutableStateOf("") }
    var callName by remember { mutableStateOf("") }
    var sex by remember { mutableStateOf("MALE") }
    var selectedBreed by remember { mutableStateOf<BreedEntity?>(null) }
    var newBreedName by remember { mutableStateOf("") }
    var selectedSire by remember { mutableStateOf<BirdEntity?>(null) }
    var selectedDam by remember { mutableStateOf<BirdEntity?>(null) }
    var plumage by remember { mutableStateOf("") }
    var combType by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }
    var regIdempotencyKey by remember { mutableStateOf(UUID.randomUUID().toString()) }

    LaunchedEffect(inspectedBirdId) {
        viewModel.selectBird(inspectedBirdId)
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

    val breedById = remember(state.breeds) { state.breeds.associateBy { it.breedId } }

    val inspectedBird = state.birds.find { it.birdId == inspectedBirdId }
    if (inspectedBird != null) {
        BirdDetailView(
            bird = inspectedBird,
            allBirds = state.birds,
            breeds = state.breeds,
            bloodlines = state.bloodlines,
            effectiveStatus = state.effectiveStatuses[inspectedBird.birdId],
            cases = state.correctionCases.filter { it.birdId == inspectedBird.birdId },
            hatchSourceLink = state.hatchSourceLinks.firstOrNull { it.birdId == inspectedBird.birdId },
            detailState = detailState,
            onBack = { inspectedBirdId = null },
            onSaveNotes = { lb, pl, cb, nt, cbk -> viewModel.updateBirdNotes(inspectedBird, lb, pl, cb, nt, cbk) },
            onCreateBloodline = { brId, nm, ln, cbk -> viewModel.createBloodline(brId, nm, ln, cbk) },
            onAssignBloodline = { blId, pct, cbk -> viewModel.assignBloodline(inspectedBird.birdId, blId, pct, cbk) },
            onOpenCorrection = { srcId, status, reason, cbk ->
                viewModel.openCorrectionCase(inspectedBird.birdId, srcId, status, reason, cbk)
            },
            onReviewCorrection = { caseId, dec, note, cbk ->
                viewModel.reviewCorrectionCase(caseId, dec, note, cbk)
            },
            onAttachPhoto = { uri, sha, mime, cbk -> viewModel.attachPhoto(inspectedBird.birdId, uri, sha, mime, cbk) }
        )
        return
    }

    val filtered = remember(state.birds, state.effectiveStatuses, query, sexFilter, statusFilter, sortMode) {
        val matching = state.birds.filter { bird ->
            val eff = state.effectiveStatuses[bird.birdId]?.effectiveStatus ?: "ACTIVE"
            val matchesQuery = query.isBlank() ||
                bird.wingBand.contains(query, ignoreCase = true) ||
                bird.callName.contains(query, ignoreCase = true) ||
                bird.legBand.contains(query, ignoreCase = true)
            val matchesSex = sexFilter == "ALL" || bird.sex == sexFilter
            val matchesStatus = statusFilter == "ALL" || eff == statusFilter
            matchesQuery && matchesSex && matchesStatus
        }
        when (sortMode) {
            BirdSortMode.NEWEST -> matching
            BirdSortMode.WING_BAND -> matching.sortedBy { it.wingBand.lowercase(Locale.US) }
            BirdSortMode.CALL_NAME -> matching.sortedBy { it.callName.lowercase(Locale.US) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(GfmSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(GfmSpacing.md)
    ) {
        GfmSectionHeader(
            title = "Bird Management (C-07)",
            subtitle = "${state.birds.size} registered Â· Effective status from append-only events",
            action = {
                Button(onClick = { showCreate = !showCreate }) {
                    Text(if (showCreate) "Close" else "+ Bird")
                }
            }
        )

        if (showCreate) {
            GfmCard(modifier = Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                Text("Register Bird (Initial ACTIVE Event)", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(value = wingBand, onValueChange = { wingBand = it }, label = { Text("Wing Band *") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = callName, onValueChange = { callName = it }, label = { Text("Call Name *") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = legBand, onValueChange = { legBand = it }, label = { Text("Leg Band") }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.sm)) {
                    listOf("MALE", "FEMALE", "UNKNOWN").forEach { option ->
                        FilterChip(selected = sex == option, onClick = { sex = option }, label = { Text(option) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.sm)) {
                    OutlinedTextField(
                        value = newBreedName,
                        onValueChange = { newBreedName = it },
                        label = { Text("Add Breed") },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = {
                            viewModel.createBreed(newBreedName) { err ->
                                errorMsg = err
                                if (err == null) newBreedName = ""
                            }
                        },
                        enabled = newBreedName.isNotBlank()
                    ) { Text("Add") }
                }
                if (state.breeds.isNotEmpty()) {
                    GfmDropdownSelector(
                        label = "Breed (Optional)",
                        options = state.breeds,
                        selected = selectedBreed,
                        optionLabel = { it.name },
                        onSelected = { selectedBreed = it }
                    )
                    if (selectedBreed != null) {
                        TextButton(onClick = { selectedBreed = null }) { Text("Clear Breed") }
                    }
                }
                val maleBirds = state.birds.filter { it.sex == "MALE" }
                val femaleBirds = state.birds.filter { it.sex == "FEMALE" }
                if (maleBirds.isNotEmpty()) {
                    GfmDropdownSelector(
                        label = "Sire (Optional)",
                        options = maleBirds,
                        selected = selectedSire,
                        optionLabel = { "${it.wingBand} Â· ${it.callName}" },
                        onSelected = { selectedSire = it }
                    )
                    if (selectedSire != null) {
                        TextButton(onClick = { selectedSire = null }) { Text("Clear Sire") }
                    }
                }
                if (femaleBirds.isNotEmpty()) {
                    GfmDropdownSelector(
                        label = "Dam (Optional)",
                        options = femaleBirds,
                        selected = selectedDam,
                        optionLabel = { "${it.wingBand} Â· ${it.callName}" },
                        onSelected = { selectedDam = it }
                    )
                    if (selectedDam != null) {
                        TextButton(onClick = { selectedDam = null }) { Text("Clear Dam") }
                    }
                }
                OutlinedTextField(value = plumage, onValueChange = { plumage = it }, label = { Text("Plumage Color") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = combType, onValueChange = { combType = it }, label = { Text("Comb Type") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
                errorMsg?.let { GfmBanner("Registration Error", it, StatusTone.CRITICAL) }
                Button(
                    onClick = {
                        isSubmitting = true
                        viewModel.registerBird(
                            wingBand, callName, sex, legBand,
                            selectedBreed?.breedId, selectedSire?.birdId, selectedDam?.birdId,
                            plumage, combType, notes,
                            idempotencyKey = regIdempotencyKey
                        ) { err ->
                            isSubmitting = false
                            errorMsg = err
                            if (err == null) {
                                wingBand = ""; legBand = ""; callName = ""; plumage = ""; combType = ""; notes = ""
                                selectedBreed = null; selectedSire = null; selectedDam = null
                                regIdempotencyKey = UUID.randomUUID().toString()
                                showCreate = false
                            }
                        }
                    },
                    enabled = !isSubmitting && wingBand.isNotBlank() && callName.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (isSubmitting) "Saving..." else "Save Bird & Initial Status Event") }
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Search wing band, leg band, or name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        LazyRow(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
            items(BirdSortMode.entries) { mode ->
                FilterChip(
                    selected = sortMode == mode,
                    onClick = { sortMode = mode },
                    label = { Text("Sort: ${mode.label}") }
                )
            }
            items(listOf("ALL", "MALE", "FEMALE", "UNKNOWN")) { option ->
                FilterChip(selected = sexFilter == option, onClick = { sexFilter = option }, label = { Text(option) })
            }
            items(listOf("ALL", "ACTIVE", "BREEDING", "QUARANTINE", "DECEASED")) { st ->
                FilterChip(selected = statusFilter == st, onClick = { statusFilter = st }, label = { Text("Status: $st") })
            }
        }

        if (filtered.isEmpty()) {
            GfmEmptyState(
                title = "No Birds Matching Filter",
                message = "Register a bird to initialize its append-only C-07 status event ledger."
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(GfmSpacing.sm)
            ) {
                items(filtered, key = { it.birdId }) { bird ->
                    val proj = state.effectiveStatuses[bird.birdId]
                    val effStatus = proj?.effectiveStatus ?: "ACTIVE"
                    val unresolved = proj?.unresolvedCaseCount ?: 0
                    val breedLabel = bird.breedId?.let { breedById[it]?.name } ?: "Unassigned Breed"
                    GfmCard(modifier = Modifier.clickable { inspectedBirdId = bird.birdId }) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${bird.wingBand} Â· ${bird.callName}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            GfmStatusText(
                                label = effStatus,
                                tone = when (effStatus) {
                                    "DECEASED", "MISSING" -> StatusTone.CRITICAL
                                    "QUARANTINE" -> StatusTone.WARNING
                                    else -> StatusTone.NOMINAL
                                }
                            )
                        }
                        Text(
                            "Sex: ${bird.sex} Â· $breedLabel Â· Leg: ${bird.legBand.ifBlank { "â" }}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        state.hatchSourceLinks.firstOrNull { it.birdId == bird.birdId }?.let { source ->
                            Text("Hatch source · Assignment ${source.assignmentId}", style = MaterialTheme.typography.bodySmall)
                        }
                        if (unresolved > 0) {
                            GfmStatusText("C-07 Conflict Open ($unresolved pending)", StatusTone.WARNING)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BirdDetailView(
    bird: BirdEntity,
    allBirds: List<BirdEntity>,
    breeds: List<BreedEntity>,
    bloodlines: List<BloodlineEntity>,
    effectiveStatus: BirdEffectiveStatusProjection?,
    cases: List<BirdCorrectionCaseEntity>,
    hatchSourceLink: BirdHatchSourceLinkEntity?,
    detailState: BirdDetailState,
    onBack: () -> Unit,
    onSaveNotes: (String, String, String, String, (String?) -> Unit) -> Unit,
    onCreateBloodline: (String?, String, String, (String?) -> Unit) -> Unit,
    onAssignBloodline: (String, Double, (String?) -> Unit) -> Unit,
    onOpenCorrection: (String, BirdStatus, String, (String?) -> Unit) -> Unit,
    onReviewCorrection: (String, CorrectionCaseState, String, (String?) -> Unit) -> Unit,
    onAttachPhoto: (Uri, String, String, (String?) -> Unit) -> Unit
) {
    val context = LocalContext.current
    var legBand by remember(bird.birdId) { mutableStateOf(bird.legBand) }
    var plumage by remember(bird.birdId) { mutableStateOf(bird.plumageColor) }
    var comb by remember(bird.birdId) { mutableStateOf(bird.combType) }
    var notes by remember(bird.birdId) { mutableStateOf(bird.notes) }
    var proposedStatus by remember { mutableStateOf(BirdStatus.QUARANTINE) }
    var correctionReason by remember { mutableStateOf("") }
    val reviewNotes = remember(bird.birdId) { mutableStateMapOf<String, String>() }
    var pendingDeceasedApproval by remember { mutableStateOf<BirdCorrectionCaseEntity?>(null) }

    var newBloodlineName by remember { mutableStateOf("") }
    var newBloodlineNote by remember { mutableStateOf("") }
    var selectedBloodline by remember(bloodlines) { mutableStateOf(bloodlines.firstOrNull()) }
    var bloodlinePctText by remember { mutableStateOf("50.0") }

    var feedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    val photoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val bytes = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull() ?: ByteArray(0)
            val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            val mime = context.contentResolver.getType(uri) ?: "image/*"
            onAttachPhoto(uri, sha, mime) { err ->
                feedback = if (err != null) err to true else "Saved offline photo URI + SHA-256" to false
            }
        }
    }

    val sire = allBirds.find { it.birdId == bird.sireBirdId }
    val dam = allBirds.find { it.birdId == bird.damBirdId }
    val breed = breeds.find { it.breedId == bird.breedId }
    val bloodlineById = remember(bloodlines) { bloodlines.associateBy { it.bloodlineId } }

    pendingDeceasedApproval?.let { pendingCase ->
        val noteForCase = reviewNotes[pendingCase.caseId].orEmpty().ifBlank { "Verified by Farm Owner" }
        GfmConfirmDialog(
            title = "Confirm Terminal DECEASED Approval",
            message = "Approving this C-07 case appends an immutable DECEASED status event (${pendingCase.reservedSuccessorEventId.take(14)}) and requires an active FARM_OWNER.",
            confirmLabel = "Approve DECEASED",
            isDestructive = true,
            onConfirm = {
                pendingDeceasedApproval = null
                onReviewCorrection(pendingCase.caseId, CorrectionCaseState.APPROVED, noteForCase) { err ->
                    feedback = if (err != null) err to true else "Correction APPROVED & DECEASED successor written" to false
                }
            },
            onDismiss = { pendingDeceasedApproval = null }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(GfmSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(GfmSpacing.md)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(modifier = Modifier.weight(1f)) {
                Text("${bird.wingBand} Â· ${bird.callName}", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Effective Status: ${effectiveStatus?.effectiveStatus ?: "ACTIVE"} Â· Breed: ${breed?.name ?: "Unassigned"}",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            OutlinedButton(onClick = onBack) { Text("Back to Roster") }
        }

        feedback?.let { (msg, isError) ->
            GfmBanner(
                title = if (isError) "Policy / Validation Error" else "Update",
                message = msg,
                tone = if (isError) StatusTone.CRITICAL else StatusTone.NOMINAL
            )
        }

        GfmCard {
            Text("Pedigree & Lineage", style = MaterialTheme.typography.titleMedium)
            Text("Sire: ${sire?.let { "${it.wingBand} (${it.callName})" } ?: "Foundation / Unknown"}", style = MaterialTheme.typography.bodyMedium)
            Text("Dam: ${dam?.let { "${it.wingBand} (${it.callName})" } ?: "Foundation / Unknown"}", style = MaterialTheme.typography.bodyMedium)
            if (hatchSourceLink != null) {
                Text("Hatch Source Assignment: ${hatchSourceLink.assignmentId}", style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(onClick = { photoLauncher.launch("image/*") }) {
                Text("Attach Offline Photo (${detailState.attachments.size})")
            }
            detailState.attachments.forEach { att ->
                Text("Photo SHA-256: ${att.sha256Hex.take(16)}...", style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace))
            }
        }

        GfmCard {
            Text("Bloodlines & Lineage Composition", style = MaterialTheme.typography.titleMedium)
            if (detailState.bloodlineAssignments.isEmpty()) {
                Text("No bloodlines assigned to this bird yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                detailState.bloodlineAssignments.forEach { bba ->
                    val blName = bloodlineById[bba.bloodlineId]?.name ?: bba.bloodlineId
                    Text(
                        "â¢ $blName: ${String.format(Locale.US, "%.1f", bba.percentage)}%",
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                OutlinedTextField(
                    value = newBloodlineName,
                    onValueChange = { newBloodlineName = it },
                    label = { Text("New Bloodline") },
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = newBloodlineNote,
                    onValueChange = { newBloodlineNote = it },
                    label = { Text("Origin Note") },
                    modifier = Modifier.weight(1f)
                )
            }
            OutlinedButton(
                onClick = {
                    onCreateBloodline(bird.breedId, newBloodlineName, newBloodlineNote) { err ->
                        if (err != null) feedback = err to true else {
                            feedback = "Created bloodline '${newBloodlineName.trim()}'" to false
                            newBloodlineName = ""; newBloodlineNote = ""
                        }
                    }
                },
                enabled = newBloodlineName.isNotBlank()
            ) { Text("Create Bloodline") }

            if (bloodlines.isNotEmpty()) {
                HorizontalDivider()
                val activeBl = selectedBloodline ?: bloodlines.first()
                GfmDropdownSelector(
                    label = "Select Bloodline",
                    options = bloodlines,
                    selected = activeBl,
                    optionLabel = { it.name },
                    onSelected = { selectedBloodline = it }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                    OutlinedTextField(
                        value = bloodlinePctText,
                        onValueChange = { bloodlinePctText = it },
                        label = { Text("Share % (0-100)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            val pct = bloodlinePctText.toDoubleOrNull() ?: -1.0
                            onAssignBloodline(activeBl.bloodlineId, pct) { err ->
                                feedback = if (err != null) err to true else "Assigned ${activeBl.name} ($pct%)" to false
                            }
                        },
                        enabled = (bloodlinePctText.toDoubleOrNull() ?: 0.0) > 0.0
                    ) { Text("Assign") }
                }
            }
        }

        GfmCard {
            Text("Profile Traits & Notes (Non-Status)", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(value = legBand, onValueChange = { legBand = it }, label = { Text("Leg Band") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = plumage, onValueChange = { plumage = it }, label = { Text("Plumage") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = comb, onValueChange = { comb = it }, label = { Text("Comb Type") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = {
                onSaveNotes(legBand, plumage, comb, notes) { err ->
                    feedback = if (err != null) err to true else "Profile notes updated" to false
                }
            }) { Text("Save Profile Metadata") }
        }

        GfmCard {
            Text("C-07 Status Correction Workflow", style = MaterialTheme.typography.titleMedium)
            val latestEvent = detailState.statusEvents.firstOrNull()
            if (latestEvent != null) {
                GfmDropdownSelector(
                    label = "Proposed New Status",
                    options = BirdStatus.entries,
                    selected = proposedStatus,
                    optionLabel = { it.name },
                    onSelected = { proposedStatus = it }
                )
                OutlinedTextField(
                    value = correctionReason,
                    onValueChange = { correctionReason = it },
                    label = { Text("Correction Reason *") },
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        onOpenCorrection(latestEvent.eventId, proposedStatus, correctionReason) { err ->
                            if (err != null) feedback = err to true else {
                                feedback = "Opened C-07 correction case" to false
                                correctionReason = ""
                            }
                        }
                    },
                    enabled = correctionReason.isNotBlank()
                ) { Text("Request Status Correction") }
            }

            if (cases.isNotEmpty()) {
                HorizontalDivider()
                Text("Correction Cases (${cases.size})", style = MaterialTheme.typography.labelMedium)
                cases.forEach { c ->
                    val noteValue = reviewNotes[c.caseId] ?: ""
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "${c.proposedStatus} Â· State: ${c.caseState} Â· Reserved: ${c.reservedSuccessorEventId.take(14)}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text("Reason: ${c.reason}", style = MaterialTheme.typography.bodyMedium)
                        if (c.caseState == "OPEN" || c.caseState == "CONFLICT_ESCALATED") {
                            OutlinedTextField(
                                value = noteValue,
                                onValueChange = { reviewNotes[c.caseId] = it },
                                label = { Text("Review Note for Case ${c.caseId.take(8)}") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.sm)) {
                                Button(onClick = {
                                    if (c.proposedStatus == BirdStatus.DECEASED.name) {
                                        pendingDeceasedApproval = c
                                    } else {
                                        onReviewCorrection(c.caseId, CorrectionCaseState.APPROVED, noteValue.ifBlank { "Verified" }) { err ->
                                            feedback = if (err != null) err to true else "Correction APPROVED & successor event written" to false
                                        }
                                    }
                                }) { Text("Approve") }
                                OutlinedButton(onClick = {
                                    onReviewCorrection(c.caseId, CorrectionCaseState.REJECTED, noteValue.ifBlank { "Rejected" }) { err ->
                                        feedback = if (err != null) err to true else "Correction REJECTED" to false
                                    }
                                }) { Text("Reject") }
                            }
                        }
                    }
                }
            }
        }

        GfmCard {
            Text("Append-Only Status Event History (${detailState.statusEvents.size})", style = MaterialTheme.typography.titleMedium)
            detailState.statusEvents.forEach { ev ->
                Text(
                    "${ev.status} Â· ${ev.effectiveAtUtc}${if (ev.isCorrectionSuccessor == 1) " [C-07 Successor]" else ""}",
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(ev.reason, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
