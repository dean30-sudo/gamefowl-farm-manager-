package com.dean.gamefowlmanager.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dean.gamefowlmanager.data.local.*
import com.dean.gamefowlmanager.data.repository.*
import com.dean.gamefowlmanager.domain.policy.GfmBusinessRules
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val isLoading: Boolean = false,
    val hasFarm: Boolean = false,
    val allFarms: List<FarmEntity> = emptyList(),
    val activeFarmId: String? = null,
    val activePersonId: String? = null,
    val activeFarmName: String = "",
    val activeFarmLocation: String = "",
    val activeOperatorName: String = "",
    val birdCount: Int = 0,
    val activeBirdCount: Int = 0,
    val unresolvedCorrectionCount: Int = 0,
    val birdStatuses: List<BirdEffectiveStatusProjection> = emptyList(),
    val birds: List<BirdEntity> = emptyList(),
    val pairingCount: Int = 0,
    val activePairingCount: Int = 0,
    val activeIncubationCount: Int = 0,
    val completedAssignmentCount: Int = 0,
    val unidentifiedChickCount: Long = 0L,
    val hatchRatePercent: Double = 0.0,
    val candlingFertilityPercent: Double = 0.0,
    val openHealthCaseCount: Int = 0,
    val criticalHealthCases: List<HealthCaseEntity> = emptyList(),
    val healthCases: List<HealthCaseEntity> = emptyList(),
    val pendingVaccinationReminders: List<ReminderEntity> = emptyList(),
    val inventoryItemCount: Int = 0,
    val itemBalances: List<InventoryBalanceProjection> = emptyList(),
    val lowStockItems: List<InventoryBalanceProjection> = emptyList(),
    val recentActivities: List<ActivityLogEntity> = emptyList()
)

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel @Inject constructor(
    private val sessionManager: FarmSessionManager,
    private val coreRepository: CoreRepository,
    private val birdRepository: BirdRepository,
    private val breedingRepository: BreedingRepository,
    private val hatchRepository: HatchRepository,
    private val healthRepository: HealthRepository,
    private val inventoryRepository: InventoryRepository
) : ViewModel() {

    private data class ResolvedFarmContext(
        val allFarms: List<FarmEntity>,
        val activeFarm: FarmEntity?,
        val personId: String?,
        val staff: List<FarmStaffProjection>
    )

    private val resolvedFarmFlow: Flow<ResolvedFarmContext> = combine(
        sessionManager.session,
        coreRepository.observeFarms()
    ) { session, farms ->
        Triple(farms, farms.find { it.farmId == session.farmId }, session.personId)
    }.flatMapLatest { (farms, farm, personId) ->
        if (farm == null) {
            flowOf(ResolvedFarmContext(farms, null, null, emptyList()))
        } else {
            coreRepository.observeStaffMembers(farm.farmId).map { staff ->
                val resolvedPerson = staff.find { it.personId == personId && it.isActive == 1 }?.personId
                ResolvedFarmContext(farms, farm, resolvedPerson, staff)
            }
        }
    }

    val uiState: StateFlow<HomeUiState> = resolvedFarmFlow.flatMapLatest { ctx ->
        val farm = ctx.activeFarm
        if (farm == null) {
            flowOf(HomeUiState(hasFarm = false, allFarms = ctx.allFarms))
        } else {
            val farmId = farm.farmId
            val operatorName = ctx.staff.find { it.personId == ctx.personId }?.let { "${it.fullName} (${it.role})" } ?: ""

            val birdFlow = combine(
                birdRepository.observeBirds(farmId),
                birdRepository.observeBirdEffectiveStatuses(farmId)
            ) { birds, birdStatuses -> birds to birdStatuses }

            val hatchSourceFlow = combine(
                hatchRepository.observeAssignments(farmId),
                hatchRepository.observeOutcomes(farmId),
                hatchRepository.observeHatchChickEvents(farmId)
            ) { assignments, outcomes, chickEvents -> Triple(assignments, outcomes, chickEvents) }
            val hatchBreedingFlow = combine(
                breedingRepository.observePairings(farmId),
                hatchRepository.observeIncubationCycles(farmId),
                hatchRepository.observeCandlingSessions(farmId),
                hatchSourceFlow
            ) { pairings, cycles, candling, hatchSource ->
                HatchBreedingSnapshot(pairings, cycles, candling, hatchSource.first, hatchSource.second, hatchSource.third)
            }

            val careAndSupplyFlow = combine(
                healthRepository.observeHealthCases(farmId),
                coreRepository.observeReminders(farmId),
                inventoryRepository.observeItemBalances(farmId),
                coreRepository.observeActivityLogs(farmId)
            ) { healthCases, reminders, balances, activities ->
                CareSupplySnapshot(healthCases, reminders, balances, activities)
            }

            combine(birdFlow, hatchBreedingFlow, careAndSupplyFlow) { (birds, birdStatuses), ops, care ->
                val totalEggsSet = ops.assignments.sumOf { it.quantitySet.toLong() }
                val totalHatched = ops.outcomes.sumOf { it.hatchedCount.toLong() }
                val unidentifiedChicks = totalHatched + ops.chickEvents.sumOf { it.deltaCount.toLong() }
                val classifiedByAssignment = ops.outcomes.groupBy { it.assignmentId }
                val completedAssignments = ops.assignments.count { assignment ->
                    classifiedByAssignment[assignment.assignmentId].orEmpty().sumOf {
                        it.hatchedCount.toLong() + it.failedCount.toLong() + it.infertileCount.toLong() + it.unknownCount.toLong()
                    } >= assignment.quantitySet.toLong()
                }
                val totalFertile = ops.candling.sumOf { it.fertileCount }
                val totalInfertile = ops.candling.sumOf { it.infertileCount }
                val totalEarlyDead = ops.candling.sumOf { it.earlyDeadCount }

                HomeUiState(
                    isLoading = false,
                    hasFarm = true,
                    allFarms = ctx.allFarms,
                    activeFarmId = farmId,
                    activePersonId = ctx.personId,
                    activeFarmName = farm.name,
                    activeFarmLocation = farm.location,
                    activeOperatorName = operatorName,
                    birdCount = birdStatuses.size,
                    activeBirdCount = birdStatuses.count { it.effectiveStatus == "ACTIVE" || it.effectiveStatus == "BREEDING" },
                    unresolvedCorrectionCount = birdStatuses.sumOf { it.unresolvedCaseCount },
                    birdStatuses = birdStatuses,
                    birds = birds,
                    pairingCount = ops.pairings.size,
                    activePairingCount = ops.pairings.count { it.status == "IN_PROGRESS" || it.status == "PLANNED" },
                    activeIncubationCount = ops.cycles.count { it.status == "ACTIVE" || it.status == "LOCKDOWN" },
                    completedAssignmentCount = completedAssignments,
                    unidentifiedChickCount = unidentifiedChicks,
                    hatchRatePercent = GfmBusinessRules.calculateHatchRatePercent(totalHatched, totalEggsSet),
                    candlingFertilityPercent = GfmBusinessRules.calculateFertilityRatePercent(
                        totalFertile,
                        totalInfertile,
                        totalEarlyDead
                    ),
                    openHealthCaseCount = care.healthCases.count { it.status !in listOf("CLOSED", "VOIDED") },
                    criticalHealthCases = care.healthCases.filter {
                        it.status !in listOf("CLOSED", "VOIDED") &&
                            (it.status == "ISOLATED" || it.severity == "CRITICAL" || it.severity == "HIGH")
                    },
                    healthCases = care.healthCases,
                    pendingVaccinationReminders = care.reminders.filter { it.status == "PENDING" }.take(5),
                    inventoryItemCount = care.balances.size,
                    itemBalances = care.balances,
                    lowStockItems = care.balances.filter { it.onHandQty <= it.reorderThreshold },
                    recentActivities = care.activities.take(6)
                )
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(isLoading = true)
    )

    fun selectFarm(farmId: String) {
        val target = uiState.value.allFarms.find { it.farmId == farmId } ?: return
        viewModelScope.launch {
            val staff = coreRepository.observeStaffMembers(target.farmId).first()
            val currentPersonId = sessionManager.session.value.personId
            val retainedOperator = staff.find {
                it.personId == currentPersonId && it.isActive == 1
            }?.personId
            // Selecting a farm must not silently select another human operator.
            sessionManager.setSession(target.farmId, retainedOperator)
        }
    }

    fun initializeFarm(
        farmName: String,
        location: String,
        ownerName: String,
        onResult: (String?) -> Unit
    ) {
        viewModelScope.launch {
            runCatching {
                coreRepository.createFarmWithOwner(farmName, location, ownerName)
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Failed to create farm workspace") }
        }
    }

    fun dismissReminder(reminderId: String, onResult: (String?) -> Unit = {}) {
        val state = uiState.value
        val farmId = state.activeFarmId ?: return onResult("No active farm")
        val actorId = state.activePersonId ?: return onResult("No active operator")
        viewModelScope.launch {
            runCatching {
                coreRepository.markReminderStatus(farmId, reminderId, "COMPLETED", actorId)
            }.onSuccess { onResult(null) }
                .onFailure { onResult(it.message ?: "Failed to update reminder") }
        }
    }

    private data class HatchBreedingSnapshot(
        val pairings: List<PairingEntity>,
        val cycles: List<IncubationCycleEntity>,
        val candling: List<CandlingSessionEntity>,
        val assignments: List<IncubationAssignmentEntity>,
        val outcomes: List<HatchOutcomeEntity>,
        val chickEvents: List<HatchChickEventEntity>
    )

    private data class CareSupplySnapshot(
        val healthCases: List<HealthCaseEntity>,
        val reminders: List<ReminderEntity>,
        val balances: List<InventoryBalanceProjection>,
        val activities: List<ActivityLogEntity>
    )
}
