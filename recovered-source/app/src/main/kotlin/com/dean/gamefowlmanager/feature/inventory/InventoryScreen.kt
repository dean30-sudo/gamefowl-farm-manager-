package com.dean.gamefowlmanager.feature.inventory

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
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
import com.dean.gamefowlmanager.data.repository.CoreRepository
import com.dean.gamefowlmanager.data.repository.InventoryRepository
import com.dean.gamefowlmanager.domain.policy.FarmRole
import com.dean.gamefowlmanager.domain.policy.StockMovementType
import com.dean.gamefowlmanager.ui.components.*
import com.dean.gamefowlmanager.ui.theme.GfmSpacing
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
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
    val feedingRecords: List<FeedingRecordEntity> = emptyList()
)

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class InventoryViewModel @Inject constructor(
    private val sessionManager: FarmSessionManager,
    private val coreRepository: CoreRepository,
    private val inventoryRepository: InventoryRepository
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

            combine(f1, f2, f3) { (staff, cats, balances), (lots, movs, revs), (formulations, feedings) ->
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
                    feedingRecords = feedings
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

    fun createItem(categoryId: String, sku: String, name: String, unit: String, threshold: Double, onResult: (String?) -> Unit) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching { inventoryRepository.createItem(farmId, categoryId, sku, name, unit, threshold, actorId) }
                .onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Failed to create item") }
        }
    }

    fun receiveLot(itemId: String, lotCode: String, expiryUtc: String?, qty: Double, note: String, onResult: (String?) -> Unit) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching {
                inventoryRepository.receiveLotAndStock(farmId, itemId, lotCode, expiryUtc, qty, actorId, note = note)
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Failed to receive stock lot") }
        }
    }

    fun recordMovement(
        lotId: String,
        type: StockMovementType,
        qty: Double,
        referenceId: String,
        note: String,
        idempotencyKey: String? = null,
        onResult: (String?) -> Unit
    ) {
        val state = uiState.value
        val farmId = state.farmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching {
                inventoryRepository.recordStockMovement(
                    farmId = farmId,
                    lotId = lotId,
                    movementType = type,
                    absoluteQuantity = qty,
                    actorPersonId = actorId,
                    referenceId = referenceId,
                    note = note,
                    idempotencyKey = idempotencyKey
                )
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Stock movement rejected") }
        }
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
    viewModel: InventoryViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var activeTab by remember { mutableIntStateOf(0) }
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
    var isSubmitting by remember { mutableStateOf(false) }
    var movIdempotencyKey by remember { mutableStateOf(UUID.randomUUID().toString()) }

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(GfmSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(GfmSpacing.md)
    ) {
        GfmSectionHeader(
            title = "Inventory & Stock (C-10)",
            subtitle = "Append-only stock ledger & 3-person separated vaccination reversals.",
            action = {
                if (activeTab == 0) {
                    Button(onClick = { showCreateForms = !showCreateForms }) {
                        Text(if (showCreateForms) "Close" else "+ Stock / Item")
                    }
                }
            }
        )

        GfmSegmentTabs(
            tabs = listOf("Stock & Lots", "Movements & C-10", "Feed Rations"),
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
                    GfmCard {
                        Text("Record Stock Movement", style = MaterialTheme.typography.titleMedium)
                        if (state.lotBalances.isEmpty()) {
                            GfmBanner(
                                title = "No Lots Available",
                                message = "Receive a stock lot on the Stock & Lots tab before recording usage.",
                                tone = StatusTone.WARNING
                            )
                        } else {
                            val activeLot = movLot ?: state.lotBalances.first()
                            val lotItem = itemById[activeLot.itemId]
                            GfmDropdownSelector(
                                label = "Inventory Lot *",
                                options = state.lotBalances,
                                selected = activeLot,
                                optionLabel = {
                                    val i = itemById[it.itemId]
                                    "${it.lotCode} â ${i?.name ?: it.itemId} (${it.onHandQty} ${i?.unit ?: ""})"
                                },
                                onSelected = { movLot = it }
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)
                            ) {
                                listOf(
                                    StockMovementType.VACCINATION_USAGE,
                                    StockMovementType.CONSUMPTION
                                ).forEach { t ->
                                    FilterChip(selected = movType == t, onClick = { movType = t }, label = { Text(t.name) })
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                                OutlinedTextField(
                                    value = movQty,
                                    onValueChange = { movQty = it },
                                    label = { Text("Qty (${lotItem?.unit ?: "units"}) *") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = movRef,
                                    onValueChange = { movRef = it },
                                    label = { Text("Reference ID") },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            OutlinedTextField(
                                value = movNote,
                                onValueChange = { movNote = it },
                                label = { Text("Movement Note") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    val qty = movQty.toDoubleOrNull() ?: 0.0
                                    isSubmitting = true
                                    viewModel.recordMovement(
                                        lotId = activeLot.lotId,
                                        type = movType,
                                        qty = qty,
                                        referenceId = movRef,
                                        note = movNote,
                                        idempotencyKey = movIdempotencyKey
                                    ) { err ->
                                        isSubmitting = false
                                        if (err != null) feedback = err to true else {
                                            feedback = "Recorded ${movType.name} ($qty)" to false
                                            movQty = ""; movRef = ""; movNote = ""
                                            movIdempotencyKey = UUID.randomUUID().toString()
                                        }
                                    }
                                },
                                enabled = !isSubmitting && (movQty.toDoubleOrNull() ?: 0.0) > 0.0
                            ) { Text(if (isSubmitting) "Committing..." else "Commit Ledger Entry") }
                        }
                    }

                    // C-10 3-Person Vaccination Usage Reversal
                    val eligibleMovements = remember(state.movements, reversedOrigIds) {
                        state.movements.filter {
                            it.movementType == StockMovementType.VACCINATION_USAGE.name &&
                                it.quantityDelta < 0.0 &&
                                !reversedOrigIds.contains(it.movementId)
                        }
                    }
                    GfmCard {
                        Text("C-10 Vaccination Reversal (3-Person Separation)", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Requires 3 distinct active staff members: Actor, Approver (FARM_OWNER or MANAGER), and Physical Verifier.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (eligibleMovements.isEmpty()) {
                            Text("No un-reversed VACCINATION_USAGE movements available.", style = MaterialTheme.typography.bodyMedium)
                        } else if (state.staff.size < 3) {
                            GfmBanner(
                                title = "3 Distinct Staff Required",
                                message = "Currently ${state.staff.size} staff member(s) registered. Add additional staff in More -> Staff & Roles to test C-10.",
                                tone = StatusTone.WARNING
                            )
                        } else {
                            val selectedOrig = revMovement ?: eligibleMovements.first()
                            LaunchedEffect(selectedOrig.movementId) {
                                if (revQty.isBlank()) {
                                    revQty = kotlin.math.abs(selectedOrig.quantityDelta).toString()
                                }
                            }
                            GfmDropdownSelector(
                                label = "Original VACCINATION_USAGE Movement *",
                                options = eligibleMovements,
                                selected = selectedOrig,
                                optionLabel = { m ->
                                    val i = itemById[m.itemId]
                                    "${i?.name ?: m.itemId} (${m.quantityDelta}) Â· ${m.occurredAtUtc}"
                                },
                                onSelected = {
                                    revMovement = it
                                    revQty = kotlin.math.abs(it.quantityDelta).toString()
                                }
                            )
                            val actorPick = revActor ?: state.staff.find { it.personId == state.activePersonId } ?: state.staff.first()
                            val approverPick = revApprover ?: state.staff.find {
                                it.isActive == 1 && (it.role == FarmRole.FARM_OWNER.name || it.role == FarmRole.MANAGER.name)
                            } ?: state.staff.first()
                            val verifierPick = revVerifier ?: state.staff.last()

                            GfmDropdownSelector(
                                label = "Actor (Initiator)",
                                options = state.staff,
                                selected = actorPick,
                                optionLabel = { "${it.fullName} (${it.role}${if (it.isActive == 0) ", INACTIVE" else ""})" },
                                onSelected = { revActor = it }
                            )
                            GfmDropdownSelector(
                                label = "Approver (FARM_OWNER / MANAGER)",
                                options = state.staff,
                                selected = approverPick,
                                optionLabel = { "${it.fullName} (${it.role}${if (it.isActive == 0) ", INACTIVE" else ""})" },
                                onSelected = { revApprover = it }
                            )
                            GfmDropdownSelector(
                                label = "Physical Verifier",
                                options = state.staff,
                                selected = verifierPick,
                                optionLabel = { "${it.fullName} (${it.role}${if (it.isActive == 0) ", INACTIVE" else ""})" },
                                onSelected = { revVerifier = it }
                            )

                            val distinctThree = setOf(actorPick.personId, approverPick.personId, verifierPick.personId).size == 3
                            val approverOk = approverPick.isActive == 1 &&
                                (approverPick.role == FarmRole.FARM_OWNER.name || approverPick.role == FarmRole.MANAGER.name)
                            val maxRevQty = kotlin.math.abs(selectedOrig.quantityDelta)
                            val parsedRevQty = revQty.toDoubleOrNull() ?: 0.0
                            val qtyValid = parsedRevQty > 0.0 && parsedRevQty <= maxRevQty

                            if (!distinctThree || !approverOk) {
                                GfmBanner(
                                    title = "C-10 Policy Gate Check",
                                    message = buildString {
                                        if (!distinctThree) append("Actor, Approver, and Verifier must be 3 distinct people. ")
                                        if (!approverOk) append("Approver must be an active FARM_OWNER or MANAGER.")
                                    },
                                    tone = StatusTone.WARNING
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)) {
                                OutlinedTextField(
                                    value = revQty,
                                    onValueChange = { revQty = it },
                                    label = { Text("Reversed Qty (<= $maxRevQty) *") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            OutlinedTextField(
                                value = revReason,
                                onValueChange = { revReason = it },
                                label = { Text("Reversal Reason *") },
                                modifier = Modifier.fillMaxWidth()
                            )

                            if (showReversalConfirm) {
                                GfmConfirmDialog(
                                    title = "Confirm Atomic C-10 Reversal",
                                    message = "Commit +$parsedRevQty REVERSAL_INBOUND ledger entry with Actor ${actorPick.fullName}, Approver ${approverPick.fullName}, and Verifier ${verifierPick.fullName}? Append-only entries cannot be edited or deleted.",
                                    confirmLabel = "Commit C-10 Reversal",
                                    onConfirm = {
                                        showReversalConfirm = false
                                        isSubmitting = true
                                        viewModel.reverseVaccination(
                                            originalMovementId = selectedOrig.movementId,
                                            reversedQuantity = parsedRevQty,
                                            actorPersonId = actorPick.personId,
                                            approverPersonId = approverPick.personId,
                                            verifierPersonId = verifierPick.personId,
                                            reason = revReason
                                        ) { err ->
                                            isSubmitting = false
                                            if (err != null) feedback = err to true else {
                                                feedback = "Committed atomic C-10 reversal (+$parsedRevQty inbound)" to false
                                                revQty = ""; revReason = ""
                                            }
                                        }
                                    },
                                    onDismiss = { showReversalConfirm = false }
                                )
                            }

                            Button(
                                onClick = { showReversalConfirm = true },
                                enabled = !isSubmitting && revReason.isNotBlank() && qtyValid
                            ) { Text("Execute C-10 Reversal") }
                        }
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

            else -> {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(GfmSpacing.md)
                ) {
                    GfmCard {
                        Text("Create Feed Formulation", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(value = formName, onValueChange = { formName = it }, label = { Text("Formulation Name *") }, modifier = Modifier.fillMaxWidth())
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(GfmSpacing.xs)
                        ) {
                            listOf("CHICK", "GROWER", "BREEDER", "CONDITIONING").forEach { stage ->
                                FilterChip(selected = formStage == stage, onClick = { formStage = stage }, label = { Text(stage) })
                            }
                        }
                        OutlinedTextField(value = formIngredients, onValueChange = { formIngredients = it }, label = { Text("Ingredients Summary") }, modifier = Modifier.fillMaxWidth())
                        Button(
                            onClick = {
                                viewModel.createFormulation(formName, formStage, formIngredients) { err ->
                                    if (err != null) feedback = err to true else {
                                        feedback = "Saved feed formulation '${formName.trim()}'" to false
                                        formName = ""; formIngredients = ""
                                    }
                                }
                            },
                            enabled = formName.isNotBlank()
                        ) { Text("Save Formulation") }
                    }

                    GfmCard {
                        Text("Log Feeding & Atomically Deduct Stock", style = MaterialTheme.typography.titleMedium)
                        if (state.formulations.isEmpty() || state.lotBalances.isEmpty()) {
                            Text(
                                "Ensure at least one feed formulation and one inventory stock lot exist.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        } else {
                            val activeForm = feedFormulation ?: state.formulations.first()
                            val activeLot = feedLot ?: state.lotBalances.first()
                            GfmDropdownSelector(
                                label = "Feed Formulation *",
                                options = state.formulations,
                                selected = activeForm,
                                optionLabel = { "${it.name} (${it.targetStage})" },
                                onSelected = { feedFormulation = it }
                            )
                            GfmDropdownSelector(
                                label = "Source Stock Lot *",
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
                                label = { Text("Quantity Fed *") },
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
                                            feedback = "Logged feeding (-$q from ${activeLot.lotCode})" to false
                                            feedQty = ""
                                        }
                                    }
                                },
                                enabled = !isSubmitting && (feedQty.toDoubleOrNull() ?: 0.0) > 0.0
                            ) { Text("Record Feeding & Deduct Lot") }
                        }
                    }

                    if (state.feedingRecords.isNotEmpty()) {
                        Text("Feeding History (${state.feedingRecords.size})", style = MaterialTheme.typography.titleMedium)
                        state.feedingRecords.forEach { fr ->
                            val f = formById[fr.formulationId]
                            val l = lotById[fr.lotId]
                            GfmCard {
                                Text("${f?.name ?: fr.formulationId} Â· Qty ${fr.quantityFed}", style = MaterialTheme.typography.titleMedium)
                                Text("Lot ${l?.lotCode ?: fr.lotId} Â· ${fr.fedAtUtc}", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

