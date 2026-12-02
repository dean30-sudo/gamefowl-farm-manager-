package com.dean.gamefowlmanager.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

data class FarmStaffProjection(
    val farmId: String,
    val personId: String,
    val fullName: String,
    val role: String,
    val isActive: Int,
    val assignedAtUtc: String
)

data class BirdEffectiveStatusProjection(
    val farmId: String,
    val birdId: String,
    val wingBand: String,
    val callName: String,
    val effectiveStatus: String,
    val unresolvedCaseCount: Int
)

data class CohortCurrentCountProjection(
    val farmId: String,
    val cohortId: String,
    val batchId: String,
    val cohortLabel: String,
    val createdAtUtc: String,
    val currentCount: Int
)

data class InventoryBalanceProjection(
    val farmId: String,
    val itemId: String,
    val categoryId: String,
    val sku: String,
    val name: String,
    val unit: String,
    val reorderThreshold: Double,
    val onHandQty: Double
)

data class LotBalanceProjection(
    val farmId: String,
    val lotId: String,
    val itemId: String,
    val lotCode: String,
    val receivedAtUtc: String,
    val expiryDateUtc: String?,
    val onHandQty: Double
)

@Dao
interface CoreDao {
    @Query("SELECT * FROM farms ORDER BY name ASC")
    fun observeFarms(): Flow<List<FarmEntity>>

    @Query("SELECT * FROM farms WHERE farm_id = :farmId LIMIT 1")
    suspend fun getFarm(farmId: String): FarmEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertFarm(farm: FarmEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPerson(person: PersonEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertFarmPersonLink(link: FarmPersonLinkEntity)

    @Query("UPDATE farm_person_links SET is_active = :isActive WHERE farm_id = :farmId AND person_id = :personId")
    suspend fun updateFarmPersonActive(farmId: String, personId: String, isActive: Int)

    @Query(
        """
        SELECT fpl.farm_id AS farmId, fpl.person_id AS personId, p.full_name AS fullName,
               fpl.role AS role, fpl.is_active AS isActive, fpl.assigned_at_utc AS assignedAtUtc
        FROM farm_person_links fpl
        INNER JOIN persons p ON p.person_id = fpl.person_id
        WHERE fpl.farm_id = :farmId
        ORDER BY fpl.assigned_at_utc ASC
        """
    )
    fun observeStaffMembers(farmId: String): Flow<List<FarmStaffProjection>>

    @Query("SELECT * FROM farm_person_links WHERE farm_id = :farmId AND person_id = :personId LIMIT 1")
    suspend fun getMembership(farmId: String, personId: String): FarmPersonLinkEntity?

    @Query("SELECT COUNT(*) FROM farm_person_links WHERE farm_id = :farmId AND role = 'FARM_OWNER' AND is_active = 1")
    suspend fun countActiveOwners(farmId: String): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertIdempotencyRecord(record: IdempotencyRecordEntity)

    @Query("SELECT * FROM idempotency_records WHERE farm_id = :farmId AND idempotency_key = :key LIMIT 1")
    suspend fun getIdempotencyRecord(farmId: String, key: String): IdempotencyRecordEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAttachment(attachment: AttachmentEntity)

    @Query("SELECT * FROM attachments WHERE farm_id = :farmId AND entity_type = :entityType AND entity_id = :entityId ORDER BY created_at_utc DESC")
    fun observeAttachments(farmId: String, entityType: String, entityId: String): Flow<List<AttachmentEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertActivityLog(activity: ActivityLogEntity)

    @Query("SELECT * FROM activity_logs WHERE farm_id = :farmId ORDER BY occurred_at_utc DESC LIMIT 50")
    fun observeActivityLogs(farmId: String): Flow<List<ActivityLogEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAuditLog(log: AuditLogEntity)

    @Query("SELECT * FROM audit_logs WHERE farm_id = :farmId ORDER BY created_at_utc DESC LIMIT 100")
    fun observeAuditLogs(farmId: String): Flow<List<AuditLogEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertReminder(reminder: ReminderEntity)

    @Query("SELECT * FROM reminders WHERE farm_id = :farmId ORDER BY due_at_utc ASC")
    fun observeReminders(farmId: String): Flow<List<ReminderEntity>>

    @Query("UPDATE reminders SET status = :status WHERE farm_id = :farmId AND reminder_id = :reminderId")
    suspend fun updateReminderStatus(farmId: String, reminderId: String, status: String)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertReminderDelivery(delivery: ReminderDeliveryEntity)
}

@Dao
interface BirdDao {
    @Query("SELECT * FROM breeds WHERE farm_id = :farmId ORDER BY name ASC")
    fun observeBreeds(farmId: String): Flow<List<BreedEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBreed(breed: BreedEntity)

    @Query("SELECT * FROM bloodlines WHERE farm_id = :farmId ORDER BY name ASC")
    fun observeBloodlines(farmId: String): Flow<List<BloodlineEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBloodline(bloodline: BloodlineEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBloodlineAssignment(assignment: BirdBloodlineAssignmentEntity)

    @Query("SELECT * FROM bird_bloodline_assignments WHERE farm_id = :farmId AND bird_id = :birdId")
    fun observeBloodlineAssignments(farmId: String, birdId: String): Flow<List<BirdBloodlineAssignmentEntity>>

    @Query("SELECT * FROM birds WHERE farm_id = :farmId ORDER BY created_at_utc DESC")
    fun observeBirds(farmId: String): Flow<List<BirdEntity>>

    @Query("SELECT * FROM birds WHERE farm_id = :farmId AND bird_id = :birdId LIMIT 1")
    suspend fun getBird(farmId: String, birdId: String): BirdEntity?

    @Query(
        """
        SELECT b.farm_id AS farmId, b.bird_id AS birdId, b.wing_band AS wingBand, b.call_name AS callName,
               COALESCE(
                   (SELECT bse.status FROM bird_status_events bse
                    WHERE bse.farm_id = b.farm_id AND bse.bird_id = b.bird_id
                    ORDER BY bse.effective_at_utc DESC, bse.event_id DESC LIMIT 1),
                   'ACTIVE'
               ) AS effectiveStatus,
               (SELECT COUNT(*) FROM bird_correction_cases bcc
                WHERE bcc.farm_id = b.farm_id AND bcc.bird_id = b.bird_id
                  AND bcc.case_state IN ('OPEN', 'CONFLICT_ESCALATED')) AS unresolvedCaseCount
        FROM birds b
        WHERE b.farm_id = :farmId
        ORDER BY b.created_at_utc DESC
        """
    )
    fun observeBirdEffectiveStatuses(farmId: String): Flow<List<BirdEffectiveStatusProjection>>

    @Query(
        """
        UPDATE birds
        SET leg_band = :legBand, hatch_date_utc = :hatchDateUtc, breed_id = :breedId,
            plumage_color = :plumageColor, comb_type = :combType, notes = :notes
        WHERE farm_id = :farmId AND bird_id = :birdId
        """
    )
    suspend fun updateBirdProfile(
        farmId: String,
        birdId: String,
        legBand: String,
        hatchDateUtc: String?,
        breedId: String?,
        plumageColor: String,
        combType: String,
        notes: String
    )

    @Query("SELECT * FROM bird_status_events WHERE farm_id = :farmId AND bird_id = :birdId ORDER BY effective_at_utc DESC")
    fun observeStatusEvents(farmId: String, birdId: String): Flow<List<BirdStatusEventEntity>>

    @Query("SELECT * FROM bird_status_events WHERE farm_id = :farmId AND bird_id = :birdId AND event_id = :eventId LIMIT 1")
    suspend fun getStatusEvent(farmId: String, birdId: String, eventId: String): BirdStatusEventEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM bird_status_events WHERE event_id = :eventId)")
    suspend fun isEventIdUsed(eventId: String): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM bird_correction_cases WHERE reserved_successor_event_id = :eventId)")
    suspend fun isSuccessorEventIdReserved(eventId: String): Boolean

    @Query("SELECT * FROM bird_correction_cases WHERE farm_id = :farmId ORDER BY requested_at_utc DESC")
    fun observeCorrectionCases(farmId: String): Flow<List<BirdCorrectionCaseEntity>>

    @Query("SELECT COUNT(*) FROM bird_correction_cases WHERE farm_id = :farmId AND bird_id = :birdId AND case_state IN ('OPEN', 'CONFLICT_ESCALATED')")
    suspend fun countActiveCorrectionCases(farmId: String, birdId: String): Int

    @Query("SELECT * FROM bird_correction_cases WHERE case_id = :caseId LIMIT 1")
    suspend fun getCorrectionCase(caseId: String): BirdCorrectionCaseEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBird(bird: BirdEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertStatusEvent(event: BirdStatusEventEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCorrectionCase(caseEntity: BirdCorrectionCaseEntity)

    @Update
    suspend fun updateCorrectionCase(caseEntity: BirdCorrectionCaseEntity)
}

@Dao
interface BreedingDao {
    @Query("SELECT * FROM pairings WHERE farm_id = :farmId ORDER BY start_date_utc DESC")
    fun observePairings(farmId: String): Flow<List<PairingEntity>>

    @Query("SELECT * FROM pairings WHERE farm_id = :farmId AND pairing_id = :pairingId LIMIT 1")
    suspend fun getPairing(farmId: String, pairingId: String): PairingEntity?

    @Query("UPDATE pairings SET status = :status, end_date_utc = :endDateUtc WHERE farm_id = :farmId AND pairing_id = :pairingId")
    suspend fun updatePairingStatus(farmId: String, pairingId: String, status: String, endDateUtc: String?)

    @Query("SELECT COUNT(*) FROM pairings WHERE farm_id = :farmId AND status IN ('PLANNED', 'IN_PROGRESS') AND (sire_bird_id = :sireId OR dam_bird_id = :damId)")
    suspend fun countActiveOverlaps(farmId: String, sireId: String, damId: String): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPairing(pairing: PairingEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertObservedBreedingEvent(event: ObservedBreedingEventEntity)

    @Query("SELECT * FROM observed_breeding_events WHERE farm_id = :farmId ORDER BY observed_at_utc DESC")
    fun observeAllEvents(farmId: String): Flow<List<ObservedBreedingEventEntity>>

    @Query("SELECT * FROM observed_breeding_events WHERE farm_id = :farmId AND pairing_id = :pairingId ORDER BY observed_at_utc DESC")
    fun observeEventsForPairing(farmId: String, pairingId: String): Flow<List<ObservedBreedingEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertParentageAssertion(assertion: ParentageAssertionEntity)

    @Query("SELECT * FROM parentage_assertions WHERE farm_id = :farmId ORDER BY verified_at_utc DESC")
    fun observeParentageAssertions(farmId: String): Flow<List<ParentageAssertionEntity>>

    @Query("SELECT * FROM parentage_assertions WHERE farm_id = :farmId")
    suspend fun getParentageAssertions(farmId: String): List<ParentageAssertionEntity>

    @Query("SELECT * FROM parentage_assertions WHERE farm_id = :farmId AND bird_id = :birdId LIMIT 1")
    suspend fun getParentageAssertion(farmId: String, birdId: String): ParentageAssertionEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCoiSnapshot(snapshot: CoiSnapshotEntity)

    @Query("SELECT * FROM coi_snapshots WHERE farm_id = :farmId ORDER BY calculated_at_utc DESC")
    fun observeCoiSnapshots(farmId: String): Flow<List<CoiSnapshotEntity>>
}

@Dao
interface HatchDao {
    @Query("SELECT * FROM egg_collection_lots WHERE farm_id = :farmId ORDER BY collected_date_utc DESC")
    fun observeEggLots(farmId: String): Flow<List<EggCollectionLotEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEggCollectionLot(lot: EggCollectionLotEntity)
    @Query("SELECT * FROM egg_collection_lots WHERE farm_id = :farmId AND lot_id = :lotId LIMIT 1")
    suspend fun getEggLot(farmId: String, lotId: String): EggCollectionLotEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAssignment(assignment: IncubationAssignmentEntity)

    @Query("SELECT * FROM incubation_assignments WHERE farm_id = :farmId ORDER BY assigned_at_utc DESC")
    fun observeAssignments(farmId: String): Flow<List<IncubationAssignmentEntity>>

    @Query("SELECT COALESCE(SUM(quantity_set), 0) FROM incubation_assignments WHERE farm_id = :farmId AND source_lot_id = :lotId")
    suspend fun assignedQuantityForLot(farmId: String, lotId: String): Long

    @Query("SELECT * FROM incubation_assignments WHERE farm_id = :farmId AND assignment_id = :assignmentId LIMIT 1")
    suspend fun getAssignment(farmId: String, assignmentId: String): IncubationAssignmentEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOutcome(outcome: HatchOutcomeEntity)

    @Query("SELECT * FROM hatch_outcomes WHERE farm_id = :farmId ORDER BY recorded_at_utc DESC")
    fun observeOutcomes(farmId: String): Flow<List<HatchOutcomeEntity>>

    @Query("SELECT COALESCE(SUM(hatched_count + failed_count + infertile_count + unknown_count), 0) FROM hatch_outcomes WHERE farm_id = :farmId AND assignment_id = :assignmentId")
    suspend fun cumulativeOutcomeQuantity(farmId: String, assignmentId: String): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertHatchChickEvent(event: HatchChickEventEntity)

    @Query("SELECT * FROM hatch_chick_events WHERE farm_id = :farmId ORDER BY occurred_at_utc DESC")
    fun observeHatchChickEvents(farmId: String): Flow<List<HatchChickEventEntity>>

    @Query("SELECT * FROM hatch_chick_events WHERE farm_id=:farmId AND idempotency_key=:key LIMIT 1")
    suspend fun getHatchChickEventByIdempotencyKey(farmId: String, key: String): HatchChickEventEntity?

    @Query("""
        SELECT COALESCE((SELECT SUM(hatched_count) FROM hatch_outcomes WHERE farm_id=:farmId AND assignment_id=:assignmentId),0)
             + COALESCE((SELECT SUM(delta_count) FROM hatch_chick_events WHERE farm_id=:farmId AND assignment_id=:assignmentId),0)
    """)
    suspend fun getAssignmentAvailableChicks(farmId: String, assignmentId: String): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBirdHatchSourceLink(link: BirdHatchSourceLinkEntity)

    @Query("SELECT * FROM bird_hatch_source_links WHERE farm_id=:farmId ORDER BY linked_at_utc DESC")
    fun observeBirdHatchSourceLinks(farmId: String): Flow<List<BirdHatchSourceLinkEntity>>

    @Query("SELECT * FROM bird_hatch_source_links WHERE farm_id=:farmId AND idempotency_key=:key LIMIT 1")
    suspend fun getBirdHatchSourceLinkByIdempotencyKey(farmId: String, key: String): BirdHatchSourceLinkEntity?

    @Query("SELECT * FROM incubation_cycles WHERE farm_id = :farmId ORDER BY started_at_utc DESC")
    fun observeIncubationCycles(farmId: String): Flow<List<IncubationCycleEntity>>

    @Query("SELECT * FROM incubation_cycles WHERE farm_id = :farmId AND cycle_id = :cycleId LIMIT 1")
    suspend fun getCycle(farmId: String, cycleId: String): IncubationCycleEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertIncubationCycle(cycle: IncubationCycleEntity)

    @Query("UPDATE incubation_cycles SET status = :status WHERE farm_id = :farmId AND cycle_id = :cycleId")
    suspend fun updateIncubationCycleStatus(farmId: String, cycleId: String, status: String)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCandlingSession(session: CandlingSessionEntity)

    @Query("SELECT * FROM candling_sessions WHERE farm_id = :farmId ORDER BY candled_at_utc DESC")
    fun observeAllCandlingSessions(farmId: String): Flow<List<CandlingSessionEntity>>

    @Query("SELECT * FROM hatch_batches WHERE farm_id = :farmId ORDER BY hatched_at_utc DESC")
    fun observeHatchBatches(farmId: String): Flow<List<HatchBatchEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertHatchBatch(batch: HatchBatchEntity)

    @Query("SELECT * FROM chick_cohorts WHERE farm_id = :farmId ORDER BY created_at_utc DESC")
    fun observeCohorts(farmId: String): Flow<List<ChickCohortEntity>>

    @Query(
        """
        SELECT cc.farm_id AS farmId, cc.cohort_id AS cohortId, cc.batch_id AS batchId,
               cc.cohort_label AS cohortLabel, cc.created_at_utc AS createdAtUtc,
               COALESCE(SUM(cce.delta_count), 0) AS currentCount
        FROM chick_cohorts cc
        LEFT JOIN chick_cohort_count_events cce
               ON cce.farm_id = cc.farm_id AND cce.cohort_id = cc.cohort_id
        WHERE cc.farm_id = :farmId
        GROUP BY cc.farm_id, cc.cohort_id, cc.batch_id, cc.cohort_label, cc.created_at_utc
        ORDER BY cc.created_at_utc DESC
        """
    )
    fun observeCohortCounts(farmId: String): Flow<List<CohortCurrentCountProjection>>

    @Query("SELECT * FROM chick_cohorts WHERE farm_id = :farmId AND cohort_id = :cohortId LIMIT 1")
    suspend fun getCohort(farmId: String, cohortId: String): ChickCohortEntity?

    @Query("SELECT COALESCE(SUM(delta_count), 0) FROM chick_cohort_count_events WHERE farm_id = :farmId AND cohort_id = :cohortId")
    suspend fun getCohortCount(farmId: String, cohortId: String): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCohort(cohort: ChickCohortEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCohortCountEvent(event: ChickCohortCountEventEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBirdCohortMembership(membership: BirdCohortMembershipEntity)

    @Query("SELECT * FROM bird_cohort_memberships WHERE farm_id = :farmId AND bird_id = :birdId LIMIT 1")
    suspend fun getCohortMembershipByBird(farmId: String, birdId: String): BirdCohortMembershipEntity?
}

@Dao
interface HealthDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertHealthSubject(subject: HealthSubjectEntity)

    @Query("SELECT * FROM health_subjects WHERE farm_id = :farmId")
    fun observeHealthSubjects(farmId: String): Flow<List<HealthSubjectEntity>>

    @Query("SELECT * FROM health_subjects WHERE farm_id = :farmId AND subject_id = :subjectId LIMIT 1")
    suspend fun getHealthSubject(farmId: String, subjectId: String): HealthSubjectEntity?

    @Query("SELECT * FROM health_subjects WHERE farm_id = :farmId AND subject_type = 'BIRD' AND bird_id = :birdId LIMIT 1")
    suspend fun getHealthSubjectByBird(farmId: String, birdId: String): HealthSubjectEntity?

    @Query("SELECT * FROM health_subjects WHERE farm_id = :farmId AND subject_type = 'CHICK_COHORT' AND cohort_id = :cohortId LIMIT 1")
    suspend fun getHealthSubjectByCohort(farmId: String, cohortId: String): HealthSubjectEntity?

    @Query("SELECT * FROM health_subjects WHERE farm_id = :farmId AND subject_type = 'HATCH_ASSIGNMENT' AND assignment_id = :assignmentId LIMIT 1")
    suspend fun getHealthSubjectByAssignment(farmId: String, assignmentId: String): HealthSubjectEntity?

    @Query("SELECT * FROM health_cases WHERE farm_id = :farmId ORDER BY opened_at_utc DESC")
    fun observeHealthCases(farmId: String): Flow<List<HealthCaseEntity>>

    @Query("SELECT * FROM health_cases WHERE case_id = :caseId LIMIT 1")
    suspend fun getCase(caseId: String): HealthCaseEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertHealthCase(caseEntity: HealthCaseEntity)

    @Update
    suspend fun updateHealthCase(caseEntity: HealthCaseEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertHealthObservation(observation: HealthObservationEntity)

    @Query("SELECT * FROM health_observations WHERE farm_id = :farmId AND case_id = :caseId ORDER BY observed_at_utc DESC")
    fun observeObservations(farmId: String, caseId: String): Flow<List<HealthObservationEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTreatmentAdministration(treatment: TreatmentAdministrationEntity)

    @Query("SELECT * FROM treatment_administrations WHERE farm_id = :farmId AND case_id = :caseId ORDER BY administered_at_utc DESC")
    fun observeTreatments(farmId: String, caseId: String): Flow<List<TreatmentAdministrationEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertVaccinationProgram(program: VaccinationProgramEntity)

    @Query("SELECT * FROM vaccination_programs WHERE farm_id = :farmId ORDER BY recommended_age_days ASC")
    fun observeVaccinationPrograms(farmId: String): Flow<List<VaccinationProgramEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertVaccinationRecord(record: VaccinationRecordEntity)

    @Query("SELECT * FROM vaccination_records WHERE farm_id = :farmId ORDER BY administered_at_utc DESC")
    fun observeVaccinationRecords(farmId: String): Flow<List<VaccinationRecordEntity>>
}

@Dao
interface InventoryDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCategory(category: InventoryCategoryEntity)

    @Query("SELECT * FROM inventory_categories WHERE farm_id = :farmId ORDER BY name ASC")
    fun observeCategories(farmId: String): Flow<List<InventoryCategoryEntity>>

    @Query("SELECT * FROM inventory_items WHERE farm_id = :farmId ORDER BY name ASC")
    fun observeItems(farmId: String): Flow<List<InventoryItemEntity>>

    @Query(
        """
        SELECT i.farm_id AS farmId, i.item_id AS itemId, i.category_id AS categoryId,
               i.sku AS sku, i.name AS name, i.unit AS unit, i.reorder_threshold AS reorderThreshold,
               COALESCE(SUM(m.quantity_delta), 0.0) AS onHandQty
        FROM inventory_items i
        LEFT JOIN inventory_stock_movements m
               ON m.farm_id = i.farm_id AND m.item_id = i.item_id
        WHERE i.farm_id = :farmId
        GROUP BY i.farm_id, i.item_id, i.category_id, i.sku, i.name, i.unit, i.reorder_threshold
        ORDER BY i.name ASC
        """
    )
    fun observeItemBalances(farmId: String): Flow<List<InventoryBalanceProjection>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertLot(lot: InventoryLotEntity)

    @Query("SELECT * FROM inventory_lots WHERE farm_id = :farmId AND item_id = :itemId ORDER BY received_at_utc DESC")
    fun observeLotsForItem(farmId: String, itemId: String): Flow<List<InventoryLotEntity>>

    @Query(
        """
        SELECT l.farm_id AS farmId, l.lot_id AS lotId, l.item_id AS itemId, l.lot_code AS lotCode,
               l.received_at_utc AS receivedAtUtc, l.expiry_date_utc AS expiryDateUtc,
               COALESCE(SUM(m.quantity_delta), 0.0) AS onHandQty
        FROM inventory_lots l
        LEFT JOIN inventory_stock_movements m
               ON m.farm_id = l.farm_id AND m.lot_id = l.lot_id
        WHERE l.farm_id = :farmId
        GROUP BY l.farm_id, l.lot_id, l.item_id, l.lot_code, l.received_at_utc, l.expiry_date_utc
        ORDER BY l.received_at_utc DESC
        """
    )
    fun observeLotBalances(farmId: String): Flow<List<LotBalanceProjection>>

    @Query("SELECT * FROM inventory_lots WHERE farm_id = :farmId AND lot_id = :lotId LIMIT 1")
    suspend fun getLot(farmId: String, lotId: String): InventoryLotEntity?

    @Query("SELECT * FROM inventory_stock_movements WHERE farm_id = :farmId ORDER BY occurred_at_utc DESC")
    fun observeMovements(farmId: String): Flow<List<InventoryStockMovementEntity>>

    @Query("SELECT * FROM inventory_stock_movements WHERE farm_id = :farmId AND movement_id = :movementId LIMIT 1")
    suspend fun getMovement(farmId: String, movementId: String): InventoryStockMovementEntity?

    @Query("SELECT COALESCE(SUM(quantity_delta), 0.0) FROM inventory_stock_movements WHERE farm_id = :farmId AND lot_id = :lotId")
    suspend fun getLotBalance(farmId: String, lotId: String): Double

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertItem(item: InventoryItemEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMovement(movement: InventoryStockMovementEntity)

    @Query("SELECT EXISTS(SELECT 1 FROM stock_reversal_requests WHERE farm_id = :farmId AND original_movement_id = :originalMovementId)")
    suspend fun existsReversalForMovement(farmId: String, originalMovementId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertStockReversalRequest(reversal: StockReversalRequestEntity)

    @Query("SELECT * FROM stock_reversal_requests WHERE farm_id = :farmId ORDER BY created_at_utc DESC")
    fun observeReversalRequests(farmId: String): Flow<List<StockReversalRequestEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertFeedFormulation(formulation: FeedFormulationEntity)

    @Query("SELECT * FROM feed_formulations WHERE farm_id = :farmId ORDER BY name ASC")
    fun observeFeedFormulations(farmId: String): Flow<List<FeedFormulationEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertFeedingRecord(record: FeedingRecordEntity)

    @Query("SELECT * FROM feeding_records WHERE farm_id = :farmId ORDER BY fed_at_utc DESC")
    fun observeFeedingRecords(farmId: String): Flow<List<FeedingRecordEntity>>
}


@Dao
interface V3StockDao {
    @Query("SELECT * FROM v3_inventory_items WHERE farm_id=:farmId ORDER BY name ASC")
    fun observeItems(farmId: String): Flow<List<V3InventoryItemEntity>>

    @Query("SELECT * FROM v3_inventory_lots WHERE farm_id=:farmId ORDER BY lot_code ASC")
    fun observeLots(farmId: String): Flow<List<V3InventoryLotEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertItem(entity: V3InventoryItemEntity)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertLot(entity: V3InventoryLotEntity)
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertMovement(entity: V3StockMovementEntity)

    @Query("SELECT * FROM v3_inventory_items WHERE farm_id=:farmId AND item_id=:itemId AND is_active=1 LIMIT 1")
    suspend fun getActiveItem(farmId: String, itemId: String): V3InventoryItemEntity?

    @Query("SELECT * FROM v3_inventory_lots WHERE farm_id=:farmId AND lot_id=:lotId LIMIT 1")
    suspend fun getLot(farmId: String, lotId: String): V3InventoryLotEntity?

    @Query("SELECT * FROM v3_stock_movements WHERE farm_id=:farmId AND idempotency_key=:key LIMIT 1")
    suspend fun getByIdempotencyKey(farmId: String, key: String): V3StockMovementEntity?

    @Query("SELECT COALESCE(SUM(quantity_delta_base_units),0) FROM v3_stock_movements WHERE farm_id=:farmId AND item_id=:itemId")
    suspend fun getItemBalance(farmId: String, itemId: String): Long

    @Query("SELECT COALESCE(SUM(quantity_delta_base_units),0) FROM v3_stock_movements WHERE farm_id=:farmId AND lot_id=:lotId")
    suspend fun getLotBalance(farmId: String, lotId: String): Long

    @Query("SELECT * FROM v3_stock_movements WHERE farm_id=:farmId ORDER BY occurred_at_utc DESC")
    fun observeMovements(farmId: String): Flow<List<V3StockMovementEntity>>

    @Query("SELECT * FROM v3_stock_movements WHERE farm_id=:farmId AND movement_id=:movementId LIMIT 1")
    suspend fun getMovement(farmId: String, movementId: String): V3StockMovementEntity?

    @Query("SELECT * FROM v3_stock_reversal_cases WHERE farm_id=:farmId AND idempotency_key=:key LIMIT 1")
    suspend fun getReversalByIdempotencyKey(farmId: String, key: String): V3StockReversalCaseEntity?

    @Query("SELECT COALESCE(SUM(reversed_quantity_base_units),0) FROM v3_stock_reversal_cases WHERE farm_id=:farmId AND original_movement_id=:movementId")
    suspend fun getReversedBaseUnits(farmId: String, movementId: String): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertReversalCase(entity: V3StockReversalCaseEntity)

    @Query("SELECT * FROM v3_stock_reversal_cases WHERE farm_id=:farmId ORDER BY created_at_utc DESC")
    fun observeReversalCases(farmId: String): Flow<List<V3StockReversalCaseEntity>>

    @Query("UPDATE v3_inventory_lots SET quality_state=:qualityState WHERE farm_id=:farmId AND lot_id=:lotId")
    suspend fun updateLotQuality(farmId: String, lotId: String, qualityState: String)
}
