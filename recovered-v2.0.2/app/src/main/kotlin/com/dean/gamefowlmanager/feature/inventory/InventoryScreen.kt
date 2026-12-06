package com.dean.gamefowlmanager.feature.inventory

import android.content.Intent
import android.net.Uri

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dean.gamefowlmanager.R
import com.dean.gamefowlmanager.data.local.*
import com.dean.gamefowlmanager.data.repository.CoreRepository
import com.dean.gamefowlmanager.data.repository.InventoryRepository
import com.dean.gamefowlmanager.data.repository.V3StockRepository
import com.dean.gamefowlmanager.data.repository.V3StockMovementCommand
import com.dean.gamefowlmanager.data.repository.V3StockReversalCommand
import com.dean.gamefowlmanager.data.repository.V3StockUnits
import com.dean.gamefowlmanager.domain.policy.FarmRole
import com.dean.gamefowlmanager.domain.policy.StockMovementType
import com.dean.gamefowlmanager.ui.components.*
import com.dean.gamefowlmanager.ui.theme.GfmSpacing
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.security.MessageDigest
import java.time.Instant
import java.util.Locale
import java.util.UUID
import javax.inject.Inject

data class InventoryUiState(
    val isLoading: Boolean = false,
    val hasFarm: Boolean = false,
    val farmId: String? = null,
    val activePersonId: String? = null,
    val staff: List<FarmStaffProjection> = emptyList(),
    val categories: List<InventoryCategoryEntity> = emptyList(),
    val itemBalances: List<InventoryBalanceProjection> = emptyList(),
    val lotBalances: List<LotBalanceProjection> = emptyList(),
    val movements: List<InventoryStockMovementEntity> = emptyList(),
    val reversals: List<StockReversalRequestEntity> = emptyList(),
    val formulations: List<FeedFormulationEntity> = emptyList(),
    val feedingRecords: List<FeedingRecordEntity> = emptyList(),
    val v3Items: List<V3InventoryItemEntity> = emptyList(),
    val v3Lots: List<V3InventoryLotEntity> = emptyList(),
    val v3Movements: List<V3StockMovementEntity> = emptyList(),
    val v3ReversalCases: List<V3StockReversalCaseEntity> = emptyList()
)

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class InventoryViewModel @Inject constructor(
    private val sessionManager: FarmSessionManager,
    private val coreRepository: CoreRepository,
    private val inventoryRepository: InventoryRepository,
    private val v3StockRepository: V3StockRepository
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
            farmId to staff.find { it.personId == personId && it.isActive == 1 }?.personId
        }
    }

    val uiState: StateFlow<InventoryUiState> = resolvedSession.flatMapLatest { (farmId, personId) ->
        if (farmId == null) flowOf(InventoryUiState(hasFarm = false))
        else {
            val f1 = combine(
                coreRepository.observeStaffMembers(farmId),
                inventoryRepository.observeCategories(farmId),
                inventoryRepository.observeItemBalances(farmId)
            ) { staff, cats, balances -> Triple(staff, cats, balances) }

            val f2 = combine(
                inventoryRepository.observeLotBalances(farmId),
                inventoryRepository.observeMovements(farmId),
                inventoryRepository.observeReversalRequests(farmId)
            ) { lots, movs, revs -> Triple(lots, movs, revs) }

            val f3 = combine(
                inventoryRepository.observeFeedFormulations(farmId),
                inventoryRepository.observeFeedingRecords(farmId)
            ) { formulations, feedings -> formulations to feedings }

            val f4 = combine(
                v3StockRepository.observeItems(farmId),
                v3StockRepository.observeLots(farmId),
                v3StockRepository.observeMovements(farmId),
                v3StockRepository.observeReversalCases(farmId)
            ) { items, lots, movements, reversalCases -> listOf(items, lots, movements, reversalCases) }

            combine(f1, f2, f3, f4) { a, b, c3, d ->
                val (staff, cats, balances) = a
                val (lots, movs, revs) = b
                val (formulations, feedings) = c3
                @Suppress("UNCHECKED_CAST")
                val v3Items = d[0] as List<V3InventoryItemEntity>
                @Suppress("UNCHECKED_CAST")
                val v3Lots = d[1] as List<V3InventoryLotEntity>
                @Suppress("UNCHECKED_CAST")
                val v3Movements = d[2] as List<V3StockMovementEntity>
                @Suppress("UNCHECKED_CAST")
                val v3ReversalCases = d[3] as List<V3StockReversalCaseEntity>
                InventoryUiState(
                    isLoading = false,
                    hasFarm = true,
                    farmId = farmId,
                    activePersonId = personId,
                    staff = staff,
                    categories = cats,
                    itemBalances = balances,
                    lotBalances = lots,
                    movements = movs,
                    reversals = revs,
                    formulations = formulations,
                    feedingRecords = feedings,
                    v3Items = v3Items,
                    v3Lots = v3Lots,
                    v3Movements = v3Movements,
                    v3ReversalCases = v3ReversalCases
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InventoryUiState(isLoading = true))

    fun createCategory(name: String, onResult: (String?) -> Unit) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching { inventoryRepository.createCategory(farmId, name, actorId) }
                .onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Failed to create category") }
        }
    }

    @Deprecated("Legacy REAL stock writes are disabled; use the v3 integer ledger.")
    fun createItem(categoryId: String, sku: String, name: String, unit: String, threshold: Double, onResult: (String?) -> Unit) {
        onResult("Legacy REAL stock writes are read-only. Use the Integer Ledger v3 tab.")
    }

    @Deprecated("Legacy REAL stock writes are disabled; use the v3 integer ledger.")
    fun receiveLot(itemId: String, lotCode: String, expiryUtc: String?, qty: Double, note: String, onResult: (String?) -> Unit) {
        onResult("Legacy REAL stock writes are read-only. Create lots in the Integer Ledger v3 tab.")
    }

    @Deprecated("Legacy REAL stock writes are disabled; use the v3 integer ledger.")
    fun recordMovement(
        lotId: String,
        type: StockMovementType,
        qty: Double,
        referenceId: String,
        note: String,
        idempotencyKey: String? = null,
        onResult: (String?) -> Unit
    ) {
        onResult("Legacy REAL stock writes are read-only. Record movements in the Integer Ledger v3 tab.")
    }

    fun reverseVaccination(
        originalMovementId: String,
        reversedQuantity: Double,
        actorPersonId: String,
        approverPersonId: String,
        verifierPersonId: String,
        reason: String,
        onResult: (String?) -> Unit
    ) {
        val farmId = uiState.value.farmId ?: return onResult("No active farm")
        viewModelScope.launch {
            runCatching {
                inventoryRepository.reverseVaccinationUsage(
                    farmId = farmId,
                    originalMovementId = originalMovementId,
                    reversedQuantity = reversedQuantity,
                    actorPersonId = actorPersonId,
                    approverPersonId = approverPersonId,
                    verifierPersonId = verifierPersonId,
                    reason = reason
                )
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "C-10 reversal rejected") }
        }
    }



    fun reverseV3Movement(
        originalMovementId: String, reversedQuantity: String, physicalCount: String,
        physicalCondition: String, inspectionMethod: String, inspectedAtUtc: String, evidenceReference: String,
        evidenceSha256: String, evidenceMimeType: String, approverPersonId: String, verifierPersonId: String,
        reason: String, idempotencyKey: String, onResult: (String?) -> Unit
    ) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        val quantity = runCatching { BigDecimal(reversedQuantity.trim()) }.getOrElse {
            return onResult("Enter a valid reversal quantity")
        }
        val count = runCatching { BigDecimal(physicalCount.trim()) }.getOrElse {
            return onResult("Enter a valid physical count")
        }
        viewModelScope.launch {
            runCatching {
                v3StockRepository.reverseMovement(
                    V3StockReversalCommand(
                        farmId = farmId, originalMovementId = originalMovementId,
                        reversedQuantity = quantity, physicalCount = count,
                        physicalCondition = physicalCondition, inspectionMethod = inspectionMethod,
                        inspectedAtUtc = inspectedAtUtc, evidenceReference = evidenceReference,
                        evidenceSha256 = evidenceSha256, evidenceMimeType = evidenceMimeType, actorPersonId = actorId,
                        approverPersonId = approverPersonId, verifierPersonId = verifierPersonId,
                        reason = reason, idempotencyKey = idempotencyKey
                    )
                )
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "C-10 reversal rejected") }
        }
    }

    fun createV3Item(
        name: String, categoryCode: String, unitCode: String, unitScale: Long,
        onResult: (String?) -> Unit
    ) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching {
                v3StockRepository.createItem(farmId, actorId, name, categoryCode, unitCode, unitScale)
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Failed to create integer-ledger item") }
        }
    }

    fun createV3Lot(
        itemId: String, lotCode: String, expiryDate: String?, qualityState: String,
        onResult: (String?) -> Unit
    ) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching {
                v3StockRepository.createLot(farmId, actorId, itemId, lotCode, expiryDate, qualityState)
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Failed to create integer-ledger lot") }
        }
    }

    fun recordV3Movement(
        itemId: String, lotId: String?, movementType: String, quantity: String,
        sourceId: String, idempotencyKey: String, onResult: (String?) -> Unit
    ) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        val amount = runCatching { BigDecimal(quantity.trim()) }.getOrElse {
            return onResult("Enter a valid decimal quantity")
        }
        viewModelScope.launch {
            runCatching {
                v3StockRepository.recordMovement(
                    V3StockMovementCommand(
                        farmId = farmId,
                        itemId = itemId,
                        lotId = lotId,
                        movementType = movementType,
                        quantity = amount,
                        occurredAtUtc = Instant.now().toString(),
                        recordedByPersonId = actorId,
                        sourceType = "MANUAL",
                        sourceId = sourceId.ifBlank { idempotencyKey },
                        idempotencyKey = idempotencyKey
                    )
                )
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Integer-ledger movement rejected") }
        }
    }

    fun issueFeedConsumption(
        itemId: String, lotId: String, quantity: String, reference: String,
        idempotencyKey: String, onResult: (String?) -> Unit
    ) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        val amount = runCatching { BigDecimal(quantity.trim()) }.getOrElse {
            return onResult("Enter a valid feed quantity")
        }
        viewModelScope.launch {
            runCatching {
                v3StockRepository.issueFeedConsumption(
                    farmId = farmId,
                    itemId = itemId,
                    lotId = lotId,
                    quantity = amount,
                    actorPersonId = actorId,
                    feedingReference = reference,
                    idempotencyKey = idempotencyKey
                )
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Feed stock issue rejected") }
        }
    }

    fun createFormulation(name: String, targetStage: String, ingredients: String, onResult: (String?) -> Unit) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching { inventoryRepository.createFeedFormulation(farmId, name, targetStage, ingredients, actorId) }
                .onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Failed to create feed formulation") }
        }
    }

    fun recordFeeding(formulationId: String, lotId: String, qty: Double, onResult: (String?) -> Unit) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching { inventoryRepository.recordFeeding(farmId, formulationId, lotId, qty, actorId) }
                .onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Failed to record feeding") }
        }
    }
}

@Composable
fun InventoryScreen(
    onNavigateHome: () -> Unit,
    initialTab: Int = 0,
    viewModel: InventoryViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var activeTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 3)) }
    var feedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    // Tab 0: Catalog & Lots
    var searchQuery by remember { mutableStateOf("") }
    var lowStockOnly by remember { mutableStateOf(false) }
    var showCreateForms by remember { mutableStateOf(false) }
    var catName by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<InventoryCategoryEntity?>(null) }
    var itemSku by remember { mutableStateOf("") }
    var itemName by remember { mutableStateOf("") }
    var itemUnit by remember { mutableStateOf("kg") }
    var itemThreshold by remember { mutableStateOf("10") }

    var receiveItem by remember { mutableStateOf<InventoryBalanceProjection?>(null) }
    var receiveLotCode by remember { mutableStateOf("") }
    var receiveExpiry by remember { mutableStateOf("") }
    var receiveQty by remember { mutableStateOf("") }
    var receiveNote by remember { mutableStateOf("") }

    // Tab 1: Movements & C-10 Reversal
    var movLot by remember { mutableStateOf<LotBalanceProjection?>(null) }
    var movType by remember { mutableStateOf(StockMovementType.VACCINATION_USAGE) }
    var movQty by remember { mutableStateOf("") }
    var movRef by remember { mutableStateOf("") }
    var movNote by remember { mutableStateOf("") }

    var revMovement by remember { mutableStateOf<InventoryStockMovementEntity?>(null) }
    var revQty by remember { mutableStateOf("") }
    var revActor by remember { mutableStateOf<FarmStaffProjection?>(null) }
    var revApprover by remember { mutableStateOf<FarmStaffProjection?>(null) }
    var revVerifier by remember { mutableStateOf<FarmStaffProjection?>(null) }
    var revReason by remember { mutableStateOf("") }
    var showReversalConfirm by remember { mutableStateOf(false) }

    // Tab 2: Feed Rations
    var formName by remember { mutableStateOf("") }
    var formStage by remember { mutableStateOf("GROWER") }
    var formIngredients by remember { mutableStateOf("") }
    var feedFormulation by remember { mutableStateOf<FeedFormulationEntity?>(null) }
    var feedLot by remember { mutableStateOf<LotBalanceProjection?>(null) }
    var feedQty by remember { mutableStateOf("") }
    var v3FeedItem by remember { mutableStateOf<V3InventoryItemEntity?>(null) }
    var v3FeedLot by remember { mutableStateOf<V3InventoryLotEntity?>(null) }
    var v3FeedIssueQty by remember { mutableStateOf("") }
    var v3FeedReference by remember { mutableStateOf("") }
    var v3FeedIssueKey by remember { mutableStateOf(UUID.randomUUID().toString()) }
    var isSubmitting by remember { mutableStateOf(false) }
    val feedFormulationSavedMessage = stringResource(R.string.feed_formulation_saved_format, formName.trim())
    val feedingObservationSavedMessage = stringResource(R.string.feeding_observation_saved)
    val feedIssueQuantityPositiveError = stringResource(R.string.feed_issue_quantity_positive_error)
    val feedIssueReferenceRequiredError = stringResource(R.string.feed_issue_reference_required_error)
    val feedIssuePostedMessage = stringResource(R.string.feed_issue_posted)
    var movIdempotencyKey by remember { mutableStateOf(UUID.randomUUID().toString()) }

    // v3 integer-base-unit stock ledger
    var showV3Forms by remember { mutableStateOf(true) }
    var v3ItemName by remember { mutableStateOf("") }
    var v3CategoryCode by remember { mutableStateOf("FEED") }
    var v3UnitCode by remember { mutableStateOf("GRAM") }
    var v3UnitScale by remember { mutableStateOf("1000") }
    var v3SelectedItem by remember { mutableStateOf<V3InventoryItemEntity?>(null) }
    var v3LotCode by remember { mutableStateOf("") }
    var v3ExpiryDate by remember { mutableStateOf("") }
    var v3QualityState by remember { mutableStateOf("USABLE") }
    var v3SelectedLot by remember { mutableStateOf<V3InventoryLotEntity?>(null) }
    var v3MovementType by remember { mutableStateOf("GOODS_RECEIPT") }
    var v3MovementQty by remember { mutableStateOf("") }
    var v3MovementSourceId by remember { mutableStateOf("") }
    var v3IdempotencyKey by remember { mutableStateOf(UUID.randomUUID().toString()) }

    var c10OriginalMovement by remember { mutableStateOf<V3StockMovementEntity?>(null) }
    var c10Quantity by remember { mutableStateOf("") }
    var c10PhysicalCount by remember { mutableStateOf("") }
    var c10Condition by remember { mutableStateOf("USABLE") }
    var c10InspectionMethod by remember { mutableStateOf("PHYSICAL_COUNT") }
    var c10InspectedAtUtc by remember { mutableStateOf(Instant.now().toString()) }
    var c10EvidenceReference by remember { mutableStateOf("") }
    var c10EvidenceSha256 by remember { mutableStateOf("") }
    var c10EvidenceMimeType by remember { mutableStateOf("") }
    var c10Approver by remember { mutableStateOf<FarmStaffProjection?>(null) }
    var c10Verifier by remember { mutableStateOf<FarmStaffProjection?>(null) }
    var c10Reason by remember { mutableStateOf("") }
    var c10IdempotencyKey by remember { mutableStateOf(UUID.randomUUID().toString()) }

    val context = LocalContext.current
    val c10EvidencePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val permissionGranted = runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.isSuccess
            if (!permissionGranted) {
                feedback = "The selected evidence provider did not grant persistent read access." to true
            } else runCatching {
                val digest = MessageDigest.getInstance("SHA-256")
                val input = context.contentResolver.openInputStream(uri)
                    ?: error("Unable to open selected evidence file")
                input.use { stream ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val count = stream.read(buffer)
                        if (count < 0) break
                        digest.update(buffer, 0, count)
                    }
                }
                digest.digest().joinToString("") { "%02x".format(it) }
            }.onSuccess { hash ->
                c10EvidenceReference = uri.toString()
                c10EvidenceSha256 = hash
                c10EvidenceMimeType = context.contentResolver.getType(uri) ?: "application/octet-stream"
            }.onFailure { error ->
                feedback = (error.message ?: "Could not read the evidence file") to true
            }
        }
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

    val itemById = remember(state.itemBalances) { state.itemBalances.associateBy { it.itemId } }
    val lotById = remember(state.lotBalances) { state.lotBalances.associateBy { it.lotId } }
    val staffById = remember(state.staff) { state.staff.associateBy { it.personId } }
    val formById = remember(state.formulations) { state.formulations.associateBy { it.formulationId } }
    val reversedOrigIds = remember(state.reversals) { state.reversals.map { it.originalMovementId }.toSet() }
    val lowStockCount = remember(state.itemBalances) { state.itemBalances.count { it.onHandQty <= it.reorderThreshold } }

    val v3ItemBalanceBase = remember(state.v3Items, state.v3Movements) {
        state.v3Items.associate { item ->
            item.itemId to state.v3Movements
                .filter { it.itemId == item.itemId }
                .sumOf { it.quantityDeltaBaseUnits }
        }
    }
    val v3LotBalanceBase = remember(state.v3Lots, state.v3Movements) {
        state.v3Lots.associate { lot ->
            lot.lotId to state.v3Movements
                .filter { it.lotId == lot.lotId }
                .sumOf { it.quantityDeltaBaseUnits }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(GfmSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(GfmSpacing.md)
    ) {
        GfmSectionHeader(
            title = "Inventory & Stock",
            subtitle = "Legacy REAL records are read-only; new stock entries use the v3 integer-base-unit ledger.",
            action = {
                if (activeTab == 3) {
                    Button(onClick = { showV3Forms = !showV3Forms }) {
                        Text(if (showV3Forms) "Hide Forms" else "+ Integer Stock")
                    }
                }
            }
        )

        GfmSegmentTabs(
            tabs = listOf("Legacy Stock", "Legacy Movements", "Feed Rations", "Integer Ledger v3"),
            selectedIndex = activeTab,
            onSelect = { activeTab = it }
        )

        feedback?.let { (msg, isError) ->
            GfmBanner(
                title = if (isError) "Ledger / C-10 Rejection" else "Inventory Update",
                message = msg,
                tone = if (isError) StatusTone.CRITICAL else StatusTone.NOMINAL
            )
        }

        when (activeTab) {
            0 -> {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(GfmSpacing.md)
                ) {
                    if (lowStockCount > 0) {
                        GfmBanner(
                            title = "Low-Stock Alert ($lowStockCount)",
                            message = "$lowStockCount inventory item(s) are at or below reorder threshold.",
                            tone = StatusTone.WARNING
                        )
                    }

                    if (showCreateForms) {
                        GfmCard {
                            Text("1. Create Category", style = MaterialTheme.typography.titleMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                                OutlinedTextField(
                                    value = catName,
                                    onValueChange = { catName = it },
                                    label = { Text("Category Name (e.g. Vaccines, Feed) *") },
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = {
                                        viewModel.createCategory(catName) { err ->
                                            if (err != null) feedback = err to true else {
                                                feedback = "Added category '${catName.trim()}'" to false
                                                catName = ""
                                            }
                                        }
                                    },
                                    enabled = catName.isNotBlank()
                                ) { Text("Add") }
                            }

                            HorizontalDivider()
                            Text("2. Create Inventory Item", style = MaterialTheme.typography.titleMedium)
                            if (state.categories.isEmpty()) {
                                Text("Add a category first.", style = MaterialTheme.typography.bodyMedium)
                            } else {
                                val cat = selectedCategory ?: state.categories.first()
                                GfmDropdownSelector(
                                    label = "Category *",
                                    options = state.categories,
                                    selected = cat,
                                    optionLabel = { it.name },
                                    onSelected = { selectedCategory = it }
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                                    OutlinedTextField(value = itemSku, onValueChange = { itemSku = it }, label = { Text("SKU *") }, modifier = Modifier.weight(1f))
                                    OutlinedTextField(value = itemName, onValueChange = { itemName = it }, label = { Text("Item Name *") }, modifier = Modifier.weight(2f))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                                    OutlinedTextField(value = itemUnit, onValueChange = { itemUnit = it }, label = { Text("Unit *") }, modifier = Modifier.weight(1f))
                                    OutlinedTextField(
                                        value = itemThreshold,
                                        onValueChange = { itemThreshold = it },
                                        label = { Text("Reorder Alert") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Button(
                                    onClick = {
                                        val thr = itemThreshold.toDoubleOrNull() ?: 0.0
                                        viewModel.createItem(cat.categoryId, itemSku, itemName, itemUnit, thr) { err ->
                                            if (err != null) feedback = err to true else {
                                                feedback = "Created inventory item ${itemSku.trim().uppercase()}" to false
                                                itemSku = ""; itemName = ""
                                            }
                                        }
                                    },
                                    enabled = itemSku.isNotBlank() && itemName.isNotBlank() && itemUnit.isNotBlank()
                                ) { Text("Save Inventory Item") }
                            }

                            HorizontalDivider()
                            Text("3. Receive Stock Lot (GOODS_RECEIPT)", style = MaterialTheme.typography.titleMedium)
                            if (state.itemBalances.isEmpty()) {
                                Text("Create an inventory item first.", style = MaterialTheme.typography.bodyMedium)
                            } else {
                                val rItem = receiveItem ?: state.itemBalances.first()
                                GfmDropdownSelector(
                                    label = "Inventory Item *",
                                    options = state.itemBalances,
                                    selected = rItem,
                                    optionLabel = { "${it.sku} Â· ${it.name} (${it.onHandQty} ${it.unit})" },
                                    onSelected = { receiveItem = it }
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                                    OutlinedTextField(value = receiveLotCode, onValueChange = { receiveLotCode = it }, label = { Text("Lot Code *") }, modifier = Modifier.weight(1f))
                                    OutlinedTextField(
                                        value = receiveQty,
                                        onValueChange = { receiveQty = it },
                                        label = { Text("Qty *") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                                    OutlinedTextField(value = receiveExpiry, onValueChange = { receiveExpiry = it }, label = { Text("Expiry (YYYY-MM-DD)") }, modifier = Modifier.weight(1f))
                                    OutlinedTextField(value = receiveNote, onValueChange = { receiveNote = it }, label = { Text("Receipt Note") }, modifier = Modifier.weight(1f))
                                }
                                Button(
                                    onClick = {
                                        val qty = receiveQty.toDoubleOrNull() ?: 0.0
                                        isSubmitting = true
                                        viewModel.receiveLot(rItem.itemId, receiveLotCode, receiveExpiry, qty, receiveNote) { err ->
                                            isSubmitting = false
                                            if (err != null) feedback = err to true else {
                                                feedback = "Received +$qty ${rItem.unit} into lot $receiveLotCode" to false
                                                receiveLotCode = ""; receiveQty = ""; receiveExpiry = ""; receiveNote = ""
                                            }
                                        }
                                    },
                                    enabled = !isSubmitting && receiveLotCode.isNotBlank() && (receiveQty.toDoubleOrNull() ?: 0.0) > 0.0
                                ) { Text("Receive Stock Lot") }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = { Text("Search items by SKU or name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                        FilterChip(
                            selected = !lowStockOnly,
                            onClick = { lowStockOnly = false },
                            label = { Text("All Items (${state.itemBalances.size})") }
                        )
                        FilterChip(
                            selected = lowStockOnly,
                            onClick = { lowStockOnly = true },
                            label = { Text("Low-Stock Only ($lowStockCount)") }
                        )
                    }

                    val filteredItems = remember(state.itemBalances, searchQuery, lowStockOnly) {
                        val q = searchQuery.trim()
                        state.itemBalances.filter { item ->
                            val matchesSearch = q.isEmpty() || item.sku.contains(q, true) || item.name.contains(q, true)
                            val matchesLow = !lowStockOnly || item.onHandQty <= item.reorderThreshold
                            matchesSearch && matchesLow
                        }
                    }

                    if (filteredItems.isEmpty()) {
                        GfmEmptyState(
                            title = "No Inventory Items Found",
                            message = "Tap '+ Stock / Item' to configure categories, items, and receive initial stock lots."
                        )
                    } else {
                        filteredItems.forEach { item ->
                            val isLow = item.onHandQty <= item.reorderThreshold
                            val itemLots = state.lotBalances.filter { it.itemId == item.itemId }
                            GfmCard {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${item.sku} Â· ${item.name}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                    GfmStatusText(
                                        label = if (isLow) "LOW STOCK" else "IN STOCK",
                                        tone = if (isLow) StatusTone.WARNING else StatusTone.NOMINAL
                                    )
                                }
                                Text(
                                    text = "On hand: ${String.format(Locale.US, "%.2f", item.onHandQty)} ${item.unit} Â· Reorder <= ${item.reorderThreshold}",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
                                )
                                if (itemLots.isNotEmpty()) {
                                    Text("Lots (${itemLots.size}):", style = MaterialTheme.typography.labelMedium)
                                    itemLots.forEach { lot ->
                                        val exp = lot.expiryDateUtc?.let { " Â· Exp $it" } ?: ""
                                        Text(
                                            text = "â¢ ${lot.lotCode}: ${String.format(Locale.US, "%.2f", lot.onHandQty)} ${item.unit}$exp",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(GfmSpacing.md)
                ) {
                    GfmBanner(
                        title = "Legacy REAL movement ledger — read-only",
                        message = "New stock movements must be recorded in the v3 Integer Ledger tab. Existing REAL-valued movements remain available below for historical review.",
                        tone = StatusTone.WARNING
                    )
                    GfmCard {
                        Text("Legacy REAL Stock Reversal — Disabled", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "The historical REAL-valued reversal path is read-only. New integer-ledger reversals are also disabled until the product owner approves independent actor enrollment, credential verification and re-authentication. Existing reversal history remains readable.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }


                    if (state.reversals.isNotEmpty()) {
                        Text("Committed Reversal Requests (${state.reversals.size})", style = MaterialTheme.typography.titleMedium)
                        state.reversals.forEach { r ->
                            GfmCard {
                                Text("Reversed +${r.reversedQuantity} Â· ${r.reason}", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Actor: ${staffById[r.actorPersonId]?.fullName ?: r.actorPersonId} Â· Approver: ${staffById[r.approverPersonId]?.fullName ?: r.approverPersonId} Â· Verifier: ${staffById[r.verifierPersonId]?.fullName ?: r.verifierPersonId}",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }

                    Text("Recent Stock Movements (${state.movements.size})", style = MaterialTheme.typography.titleMedium)
                    state.movements.take(25).forEach { m ->
                        val item = itemById[m.itemId]
                        val lot = lotById[m.lotId]
                        val sign = if (m.quantityDelta >= 0) "+" else ""
                        GfmCard {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${m.movementType} Â· ${item?.name ?: m.itemId}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                GfmStatusText(
                                    label = "$sign${m.quantityDelta} ${item?.unit ?: ""}",
                                    tone = if (m.quantityDelta >= 0) StatusTone.NOMINAL else StatusTone.WARNING
                                )
                            }
                            Text(
                                "Lot ${lot?.lotCode ?: m.lotId} Â· ${m.occurredAtUtc}" + (if (m.note.isNotBlank()) " Â· ${m.note}" else ""),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }

            2 -> {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(GfmSpacing.md)
                ) {
                    GfmBanner(
                        title = stringResource(R.string.feeding_observation_only_title),
                        message = stringResource(R.string.feeding_observation_only_message),
                        tone = StatusTone.WARNING
                    )
                    GfmCard {
                        Text(stringResource(R.string.feed_formulation_create_title), style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(value = formName, onValueChange = { formName = it }, label = { Text(stringResource(R.string.feed_formulation_name_hint)) }, modifier = Modifier.fillMaxWidth())
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)
                        ) {
                            listOf("CHICK", "GROWER", "BREEDER", "CONDITIONING").forEach { stage ->
                                val stageLabel = when (stage) {
                                    "CHICK" -> stringResource(R.string.feed_stage_chick)
                                    "GROWER" -> stringResource(R.string.feed_stage_grower)
                                    "BREEDER" -> stringResource(R.string.feed_stage_breeder)
                                    else -> stringResource(R.string.feed_stage_conditioning)
                                }
                                FilterChip(selected = formStage == stage, onClick = { formStage = stage }, label = { Text(stageLabel) })
                            }
                        }
                        OutlinedTextField(value = formIngredients, onValueChange = { formIngredients = it }, label = { Text(stringResource(R.string.feed_formulation_ingredients_hint)) }, modifier = Modifier.fillMaxWidth())
                        Button(
                            onClick = {
                                viewModel.createFormulation(formName, formStage, formIngredients) { err ->
                                    if (err != null) feedback = err to true else {
                                        feedback = feedFormulationSavedMessage to false
                                        formName = ""; formIngredients = ""
                                    }
                                }
                            },
                            enabled = formName.isNotBlank()
                        ) { Text(stringResource(R.string.feed_formulation_save)) }
                    }

                    GfmCard {
                        Text(stringResource(R.string.feeding_observation_title), style = MaterialTheme.typography.titleMedium)
                        if (state.formulations.isEmpty() || state.lotBalances.isEmpty()) {
                            Text(
                                stringResource(R.string.feeding_observation_prerequisite),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        } else {
                            val activeForm = feedFormulation ?: state.formulations.first()
                            val activeLot = feedLot ?: state.lotBalances.first()
                            GfmDropdownSelector(
                                label = stringResource(R.string.feeding_formulation_label),
                                options = state.formulations,
                                selected = activeForm,
                                optionLabel = { "${it.name} (${it.targetStage})" },
                                onSelected = { feedFormulation = it }
                            )
                            GfmDropdownSelector(
                                label = stringResource(R.string.feeding_source_lot_label),
                                options = state.lotBalances,
                                selected = activeLot,
                                optionLabel = {
                                    val i = itemById[it.itemId]
                                    "${it.lotCode} â ${i?.name ?: it.itemId} (${it.onHandQty} ${i?.unit ?: ""})"
                                },
                                onSelected = { feedLot = it }
                            )
                            OutlinedTextField(
                                value = feedQty,
                                onValueChange = { feedQty = it },
                                label = { Text(stringResource(R.string.feeding_quantity_fed_label)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    val q = feedQty.toDoubleOrNull() ?: 0.0
                                    isSubmitting = true
                                    viewModel.recordFeeding(activeForm.formulationId, activeLot.lotId, q) { err ->
                                        isSubmitting = false
                                        if (err != null) feedback = err to true else {
                                            feedback = feedingObservationSavedMessage to false
                                            feedQty = ""
                                        }
                                    }
                                },
                                enabled = !isSubmitting && (feedQty.toDoubleOrNull() ?: 0.0) > 0.0
                            ) { Text(stringResource(R.string.feeding_observation_record)) }
                        }
                    }

                    GfmCard {
                        Text(stringResource(R.string.feed_stock_issue_title), style = MaterialTheme.typography.titleMedium)
                        GfmBanner(
                            title = stringResource(R.string.feed_stock_issue_separate_title),
                            message = stringResource(R.string.feed_stock_issue_separate_message),
                            tone = StatusTone.WARNING
                        )
                        val feedItems = state.v3Items.filter { it.categoryCode.equals("FEED", ignoreCase = true) }
                        val chosenFeedItem = v3FeedItem?.takeIf { selected -> feedItems.any { it.itemId == selected.itemId } }
                            ?: feedItems.firstOrNull()
                        val feedLots = chosenFeedItem?.let { item -> state.v3Lots.filter { it.itemId == item.itemId } }.orEmpty()
                        val chosenFeedLot = v3FeedLot?.takeIf { selected -> feedLots.any { it.lotId == selected.lotId } }
                            ?: feedLots.firstOrNull()
                        if (chosenFeedItem == null) {
                            Text(stringResource(R.string.feed_item_create_prerequisite))
                        } else {
                            GfmDropdownSelector(
                                label = stringResource(R.string.feed_item_label),
                                options = feedItems,
                                selected = chosenFeedItem,
                                optionLabel = { "${it.name} · ${it.baseUnitCode}" },
                                onSelected = { v3FeedItem = it; v3FeedLot = null }
                            )
                            if (feedLots.isEmpty()) {
                                Text(stringResource(R.string.feed_lot_create_prerequisite))
                            } else {
                                GfmDropdownSelector(
                                    label = stringResource(R.string.feed_lot_label),
                                    options = feedLots,
                                    selected = chosenFeedLot,
                                    optionLabel = { lot ->
                                        val balance = v3LotBalanceBase[lot.lotId] ?: 0L
                                        val item = feedItems.first { it.itemId == lot.itemId }
                                        val quantity = V3StockUnits.fromBaseUnits(balance, item.unitScale).stripTrailingZeros().toPlainString()
                                        "${lot.lotCode} · ${quantity} ${item.baseUnitCode} · ${lot.qualityState}"
                                    },
                                    onSelected = { v3FeedLot = it }
                                )
                                val selectedBalance = v3LotBalanceBase[chosenFeedLot?.lotId] ?: 0L
                                val available = V3StockUnits.fromBaseUnits(selectedBalance, chosenFeedItem.unitScale)
                                Text(stringResource(R.string.feed_available_format, available.stripTrailingZeros().toPlainString(), chosenFeedItem.baseUnitCode))
                                OutlinedTextField(
                                    value = v3FeedIssueQty,
                                    onValueChange = { v3FeedIssueQty = it },
                                    label = { Text(stringResource(R.string.feed_actual_quantity_issued_format, chosenFeedItem.baseUnitCode)) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = v3FeedReference,
                                    onValueChange = { v3FeedReference = it },
                                    label = { Text(stringResource(R.string.feed_reference_label)) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = {
                                        val amount = v3FeedIssueQty.toBigDecimalOrNull()
                                        if (amount == null || amount.signum() <= 0) {
                                            feedback = feedIssueQuantityPositiveError to true
                                        } else if (v3FeedReference.isBlank()) {
                                            feedback = feedIssueReferenceRequiredError to true
                                        } else {
                                            isSubmitting = true
                                            viewModel.issueFeedConsumption(
                                                chosenFeedItem.itemId,
                                                requireNotNull(chosenFeedLot).lotId,
                                                v3FeedIssueQty,
                                                v3FeedReference,
                                                v3FeedIssueKey
                                            ) { err ->
                                                isSubmitting = false
                                                if (err != null) feedback = err to true else {
                                                    feedback = feedIssuePostedMessage to false
                                                    v3FeedIssueQty = ""
                                                    v3FeedReference = ""
                                                    v3FeedIssueKey = UUID.randomUUID().toString()
                                                }
                                            }
                                        }
                                    },
                                    enabled = !isSubmitting && chosenFeedLot != null &&
                                        (v3FeedIssueQty.toBigDecimalOrNull()?.signum() ?: 0) > 0 &&
                                        v3FeedReference.isNotBlank()
                                ) { Text(stringResource(R.string.feed_issue_confirm)) }
                            }
                        }
                    }

                    if (state.feedingRecords.isNotEmpty()) {
                        Text(stringResource(R.string.feeding_history_count_format, state.feedingRecords.size), style = MaterialTheme.typography.titleMedium)
                        state.feedingRecords.forEach { fr ->
                            val f = formById[fr.formulationId]
                            val l = lotById[fr.lotId]
                            GfmCard {
                                Text(stringResource(R.string.feeding_history_quantity_format, f?.name ?: fr.formulationId, fr.quantityFed), style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(R.string.feeding_history_lot_format, l?.lotCode ?: fr.lotId, fr.fedAtUtc), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }

            3 -> {
                Column(
                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(GfmSpacing.md)
                ) {
                    GfmBanner(
                        title = "Canonical integer-base-unit ledger",
                        message = "New stock entries use signed 64-bit integer base units. Legacy REAL stock is historical and read-only. New V3 stock reversals are disabled pending explicit product-owner security approval; existing reversal history remains readable.",
                        tone = StatusTone.NOMINAL
                    )

                    GfmCard {
                        Text("C-10 · Evidence-backed stock reversal", style = MaterialTheme.typography.titleMedium)
                        GfmBanner(
                            title = stringResource(com.dean.gamefowlmanager.R.string.stock_reversal_security_gate_title),
                            message = stringResource(com.dean.gamefowlmanager.R.string.stock_reversal_security_gate_message),
                            tone = StatusTone.WARNING
                        )
                        val eligibleOriginals = state.v3Movements.filter {
                            it.quantityDeltaBaseUnits < 0L &&
                                it.movementType in setOf("STOCK_ISSUE", "VACCINATION_USAGE", "ADJUSTMENT_OUT") &&
                                it.lotId != null
                        }
                        if (eligibleOriginals.isEmpty()) {
                            Text("No eligible lot-linked outbound integer-ledger movement is available to reverse.")
                        } else {
                            val chosenOriginal = c10OriginalMovement?.takeIf { selected ->
                                eligibleOriginals.any { it.movementId == selected.movementId }
                            } ?: eligibleOriginals.first()
                            GfmDropdownSelector(
                                label = "Original outbound movement *", options = eligibleOriginals,
                                selected = chosenOriginal,
                                optionLabel = { m ->
                                    val item = state.v3Items.firstOrNull { it.itemId == m.itemId }
                                    val lot = state.v3Lots.firstOrNull { it.lotId == m.lotId }
                                    "${m.movementType} · ${item?.name ?: m.itemId} · ${lot?.lotCode ?: m.lotId} · ${m.quantityDeltaBaseUnits}"
                                },
                                onSelected = { c10OriginalMovement = it }
                            )
                            val originalItem = state.v3Items.firstOrNull { it.itemId == chosenOriginal.itemId }
                            Text("Original quantity: ${V3StockUnits.fromBaseUnits(-chosenOriginal.quantityDeltaBaseUnits, originalItem?.unitScale ?: 1L).stripTrailingZeros().toPlainString()} ${originalItem?.baseUnitCode ?: "base units"}",
                                style = MaterialTheme.typography.bodySmall)
                            Text("All quantities below use ${originalItem?.baseUnitCode ?: "base units"}.", style = MaterialTheme.typography.bodySmall)
                            OutlinedTextField(value = c10Quantity, onValueChange = { c10Quantity = it },
                                label = { Text("Proposed reversal quantity *") }, modifier = Modifier.fillMaxWidth(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                            OutlinedTextField(value = c10PhysicalCount, onValueChange = { c10PhysicalCount = it },
                                label = { Text("Physical count after inspection *") },
                                supportingText = { Text("Must reconcile exactly: current ledger lot balance + reversal quantity.") },
                                modifier = Modifier.fillMaxWidth(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                            OutlinedTextField(value = c10InspectedAtUtc, onValueChange = { c10InspectedAtUtc = it },
                                label = { Text("Physical inspection time (ISO-8601 UTC) *") },
                                modifier = Modifier.fillMaxWidth())
                            Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                                listOf("USABLE", "DAMAGED", "QUARANTINED", "EXPIRED").forEach { condition ->
                                    FilterChip(selected = c10Condition == condition,
                                        onClick = { c10Condition = condition }, label = { Text(condition) })
                                }
                            }
                            Text(
                                "Returned stock must match the original lot quality; if the lot expiry date is before inspection, select EXPIRED. Different conditions must not be mixed in one lot.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                                listOf("PHYSICAL_COUNT", "WEIGH_SCALE", "SEALED_PACKAGE_COUNT", "OTHER").forEach { method ->
                                    FilterChip(selected = c10InspectionMethod == method,
                                        onClick = { c10InspectionMethod = method }, label = { Text(method) })
                                }
                            }
                            val approvers = state.staff.filter {
                                it.isActive == 1 && it.personId != state.activePersonId &&
                                    it.role in setOf(FarmRole.FARM_OWNER.name, FarmRole.MANAGER.name)
                            }
                            val selectedApproverId = c10Approver?.takeIf { selected -> approvers.any { it.personId == selected.personId } }?.personId
                            val verifiers = state.staff.filter {
                                it.isActive == 1 && it.personId != state.activePersonId &&
                                    it.personId != selectedApproverId
                            }
                            if (approvers.isNotEmpty()) {
                                val selectedApprover = c10Approver?.takeIf { a -> approvers.any { it.personId == a.personId } }
                                GfmDropdownSelector(label = "Independent Owner / Manager approver *",
                                    options = approvers, selected = selectedApprover,
                                    optionLabel = { "${it.fullName} · ${it.role}" },
                                    onSelected = { c10Approver = it })
                            } else Text("No separate active FARM_OWNER or MANAGER account is available.")
                            if (verifiers.isNotEmpty()) {
                                val selectedVerifier = c10Verifier?.takeIf { v -> verifiers.any { it.personId == v.personId } }
                                GfmDropdownSelector(label = "Third-person physical verifier *",
                                    options = verifiers, selected = selectedVerifier,
                                    optionLabel = { "${it.fullName} · ${it.role}" },
                                    onSelected = { c10Verifier = it })
                            } else Text("No third active member account is available.")
                            Button(onClick = { c10EvidencePicker.launch(arrayOf("*/*")) }) {
                                Text(if (c10EvidenceReference.isBlank()) "Attach Physical Inspection Evidence" else "Replace Evidence File")
                            }
                            Text(if (c10EvidenceReference.isBlank()) "No evidence file attached" else "Attached: $c10EvidenceReference",
                                style = MaterialTheme.typography.bodySmall)
                            if (c10EvidenceSha256.isNotBlank()) {
                                Text("SHA-256: $c10EvidenceSha256 · MIME: $c10EvidenceMimeType",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            OutlinedTextField(value = c10Reason, onValueChange = { c10Reason = it },
                                label = { Text("Reason for reversal *") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                            Button(
                                onClick = {
                                    val approver = c10Approver?.takeIf { a -> approvers.any { it.personId == a.personId } }
                                    val verifier = c10Verifier?.takeIf { v -> verifiers.any { it.personId == v.personId } }
                                    if (approver == null || verifier == null || approver.personId == verifier.personId) {
                                        feedback = "Choose three distinct active account identities." to true
                                    } else {
                                        isSubmitting = true
                                        viewModel.reverseV3Movement(
                                            chosenOriginal.movementId, c10Quantity, c10PhysicalCount,
                                            c10Condition, c10InspectionMethod, c10InspectedAtUtc, c10EvidenceReference,
                                            c10EvidenceSha256, c10EvidenceMimeType, approver.personId, verifier.personId,
                                            c10Reason, c10IdempotencyKey
                                        ) { err ->
                                            isSubmitting = false
                                            if (err != null) feedback = err to true else {
                                                feedback = "C-10 reversal and physical reconciliation committed." to false
                                                c10Quantity = ""
                                                c10PhysicalCount = ""
                                                c10EvidenceReference = ""
                                                c10EvidenceSha256 = ""
                                                c10EvidenceMimeType = ""
                                                c10InspectedAtUtc = Instant.now().toString()
                                                c10Reason = ""
                                                c10IdempotencyKey = UUID.randomUUID().toString()
                                            }
                                        }
                                    }
                                },
                                enabled = false
                            ) { Text(stringResource(com.dean.gamefowlmanager.R.string.stock_reversal_disabled_action)) }
                            Text("Existing reversal records remain readable. New reversal movements cannot be posted until the security approval gate is cleared.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (state.v3ReversalCases.isNotEmpty()) {
                        Text("C-10 Reversal Audit Trail", style = MaterialTheme.typography.titleMedium)
                        state.v3ReversalCases.forEach { c ->
                            GfmCard {
                                Text("Reversed ${c.reversedQuantityBaseUnits} base units · ${c.physicalCondition}",
                                    style = MaterialTheme.typography.titleSmall)
                                Text("Physical count: ${c.physicalCountBaseUnits} base units · recorded ${c.createdAtUtc}",
                                    style = MaterialTheme.typography.bodySmall)
                                Text("Original: ${c.originalMovementId} · Inbound: ${c.inboundMovementId}",
                                    style = MaterialTheme.typography.bodySmall)
                                Text("Actor: ${c.actorPersonId} · Approver: ${c.approverPersonId} · Verifier: ${c.verifierPersonId}",
                                    style = MaterialTheme.typography.bodySmall)
                                Text("Inspection: ${c.inspectionMethod} at ${c.inspectedAtUtc}",
                                    style = MaterialTheme.typography.bodySmall)
                                Text("Evidence: ${c.evidenceReference} · ${c.evidenceMimeType}",
                                    style = MaterialTheme.typography.bodySmall)
                                Text("SHA-256: ${c.evidenceSha256}", style = MaterialTheme.typography.bodySmall)
                                Text("Reason: ${c.reason}", style = MaterialTheme.typography.bodySmall)
                                Button(onClick = {
                                    val evidenceIntent = Intent(Intent.ACTION_VIEW)
                                        .setDataAndType(Uri.parse(c.evidenceReference), c.evidenceMimeType)
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    runCatching { context.startActivity(Intent.createChooser(evidenceIntent, "Open C-10 evidence")) }
                                        .onFailure { feedback = "Evidence cannot be opened on this device: ${it.message}" to true }
                                }) { Text("Open evidence") }
                            }
                        }
                    }

                    if (showV3Forms) {
                        GfmCard {
                            Text("1. Create Integer-Ledger Item", style = MaterialTheme.typography.titleMedium)
                            OutlinedTextField(value = v3ItemName, onValueChange = { v3ItemName = it },
                                label = { Text("Item name *") }, modifier = Modifier.fillMaxWidth())
                            Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                                OutlinedTextField(value = v3CategoryCode, onValueChange = { v3CategoryCode = it.uppercase() },
                                    label = { Text("Category code *") }, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = v3UnitCode, onValueChange = { v3UnitCode = it.uppercase() },
                                    label = { Text("Base unit code *") }, modifier = Modifier.weight(1f))
                            }
                            OutlinedTextField(value = v3UnitScale,
                                onValueChange = { v3UnitScale = it.filter(Char::isDigit).take(18) },
                                label = { Text("Integer precision scale *") },
                                supportingText = { Text("Example: 1000 stores 0.001 base-unit precision. Quantities are entered in the declared base unit.") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth())
                            Button(onClick = {
                                val scale = v3UnitScale.toLongOrNull() ?: 0L
                                viewModel.createV3Item(v3ItemName, v3CategoryCode, v3UnitCode, scale) { err ->
                                    if (err != null) feedback = err to true else {
                                        feedback = "Created integer-ledger item '${v3ItemName.trim()}'" to false
                                        v3ItemName = ""
                                    }
                                }
                            }, enabled = v3ItemName.isNotBlank() && v3CategoryCode.isNotBlank() &&
                                v3UnitCode.isNotBlank() && (v3UnitScale.toLongOrNull() ?: 0L) > 0L
                            ) { Text("Create Integer Item") }

                            HorizontalDivider()
                            Text("2. Create Stock Lot", style = MaterialTheme.typography.titleMedium)
                            if (state.v3Items.isEmpty()) {
                                Text("Create an integer-ledger item first.", style = MaterialTheme.typography.bodyMedium)
                            } else {
                                val chosenItem = v3SelectedItem?.takeIf { selected ->
                                    state.v3Items.any { it.itemId == selected.itemId }
                                } ?: state.v3Items.first()
                                GfmDropdownSelector(label = "Integer-ledger item *", options = state.v3Items,
                                    selected = chosenItem, optionLabel = { "${it.name} · ${it.baseUnitCode}" },
                                    onSelected = { v3SelectedItem = it })
                                OutlinedTextField(value = v3LotCode, onValueChange = { v3LotCode = it },
                                    label = { Text("Lot code *") }, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(value = v3ExpiryDate, onValueChange = { v3ExpiryDate = it },
                                    label = { Text("Expiry date (YYYY-MM-DD, optional)") }, modifier = Modifier.fillMaxWidth())
                                Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                                    listOf("USABLE", "DAMAGED", "QUARANTINED", "EXPIRED").forEach { quality ->
                                        FilterChip(selected = v3QualityState == quality,
                                            onClick = { v3QualityState = quality }, label = { Text(quality) })
                                    }
                                }
                                Button(onClick = {
                                    viewModel.createV3Lot(chosenItem.itemId, v3LotCode, v3ExpiryDate.ifBlank { null }, v3QualityState) { err ->
                                        if (err != null) feedback = err to true else {
                                            feedback = "Created lot '${v3LotCode.trim()}'" to false
                                            v3LotCode = ""
                                        }
                                    }
                                }, enabled = v3LotCode.isNotBlank()) { Text("Create Integer Stock Lot") }
                            }
                        }
                    }
                    if (state.v3Lots.isNotEmpty()) {
                        GfmCard {
                            Text("3. Record Integer Stock Movement", style = MaterialTheme.typography.titleMedium)
                            val chosenLot = v3SelectedLot?.takeIf { selected ->
                                state.v3Lots.any { it.lotId == selected.lotId }
                            } ?: state.v3Lots.first()
                            GfmDropdownSelector(label = "Stock lot *", options = state.v3Lots,
                                selected = chosenLot,
                                optionLabel = { lot ->
                                    val item = state.v3Items.firstOrNull { it.itemId == lot.itemId }
                                    "${lot.lotCode} · ${item?.name ?: lot.itemId} · ${lot.qualityState}"
                                },
                                onSelected = { v3SelectedLot = it })
                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                                listOf("GOODS_RECEIPT", "STOCK_ISSUE", "VACCINATION_USAGE", "ADJUSTMENT_IN", "ADJUSTMENT_OUT").forEach { type ->
                                    FilterChip(selected = v3MovementType == type, onClick = { v3MovementType = type },
                                        label = { Text(type) })
                                }
                            }
                            val chosenItem = state.v3Items.firstOrNull { it.itemId == chosenLot.itemId }
                            OutlinedTextField(value = v3MovementQty, onValueChange = { v3MovementQty = it },
                                label = { Text("Absolute quantity (${chosenItem?.baseUnitCode ?: "base units"}) *") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = v3MovementSourceId, onValueChange = { v3MovementSourceId = it },
                                label = { Text("Source / reference ID") }, modifier = Modifier.fillMaxWidth())
                            Text("Idempotency key: $v3IdempotencyKey", style = MaterialTheme.typography.bodySmall)
                            Button(onClick = {
                                isSubmitting = true
                                viewModel.recordV3Movement(chosenLot.itemId, chosenLot.lotId, v3MovementType,
                                    v3MovementQty, v3MovementSourceId, v3IdempotencyKey) { err ->
                                    isSubmitting = false
                                    if (err != null) feedback = err to true else {
                                        feedback = "Integer stock movement committed" to false
                                        v3MovementQty = ""
                                        v3MovementSourceId = ""
                                        v3IdempotencyKey = UUID.randomUUID().toString()
                                    }
                                }
                            }, enabled = !isSubmitting && (v3MovementQty.toBigDecimalOrNull()?.signum() ?: 0) > 0
                            ) { Text("Commit Integer Ledger Entry") }
                        }
                    } else {
                        GfmEmptyState(title = "No Integer Stock Lots",
                            message = "Create an integer-ledger item and stock lot above before recording a movement.")
                    }
                    Text("Integer-Ledger Balances", style = MaterialTheme.typography.titleMedium)
                    state.v3Items.forEach { item ->
                        val balance = v3ItemBalanceBase[item.itemId] ?: 0L
                        GfmCard {
                            Text(item.name, style = MaterialTheme.typography.titleMedium)
                            Text("On hand: ${V3StockUnits.fromBaseUnits(balance, item.unitScale).stripTrailingZeros().toPlainString()} ${item.baseUnitCode} · scale ${item.unitScale}",
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace))
                            state.v3Lots.filter { it.itemId == item.itemId }.forEach { lot ->
                                val lotBalance = v3LotBalanceBase[lot.lotId] ?: 0L
                                Text("Lot ${lot.lotCode}: ${V3StockUnits.fromBaseUnits(lotBalance, item.unitScale).stripTrailingZeros().toPlainString()} ${item.baseUnitCode} · ${lot.qualityState}" +
                                    (lot.expiryDate?.let { " · Exp $it" } ?: ""), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    Text("Recent Integer Movements (${state.v3Movements.size})", style = MaterialTheme.typography.titleMedium)
                    state.v3Movements.take(30).forEach { movement ->
                        val item = state.v3Items.firstOrNull { it.itemId == movement.itemId }
                        val qty = item?.let { V3StockUnits.fromBaseUnits(movement.quantityDeltaBaseUnits, it.unitScale)
                            .stripTrailingZeros().toPlainString() } ?: movement.quantityDeltaBaseUnits.toString()
                        GfmCard {
                            Text("${movement.movementType} · ${item?.name ?: movement.itemId} · $qty ${item?.baseUnitCode ?: "base units"}",
                                style = MaterialTheme.typography.titleSmall)
                            Text("${movement.occurredAtUtc} · ${movement.sourceType}:${movement.sourceId} · by ${movement.recordedByPersonId}",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
