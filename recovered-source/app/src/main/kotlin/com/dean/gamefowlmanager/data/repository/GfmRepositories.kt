package com.dean.gamefowlmanager.data.repository

import androidx.room.withTransaction
import com.dean.gamefowlmanager.data.local.*
import com.dean.gamefowlmanager.domain.policy.*
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.util.UUID
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.math.BigDecimal
import java.math.RoundingMode
import javax.inject.Inject
import javax.inject.Singleton

private val ISO_DATE_PREFIX = Regex("^\\d{4}-\\d{2}-\\d{2}.*")

@Singleton
class CoreRepository @Inject constructor(
    private val db: GfmDatabase,
    private val coreDao: CoreDao,
    private val sessionManager: FarmSessionManager
) {
    fun observeFarms(): Flow<List<FarmEntity>> = coreDao.observeFarms()
    fun observeStaffMembers(farmId: String): Flow<List<FarmStaffProjection>> = coreDao.observeStaffMembers(farmId)
    fun observeActivityLogs(farmId: String): Flow<List<ActivityLogEntity>> = coreDao.observeActivityLogs(farmId)
    fun observeAuditLogs(farmId: String): Flow<List<AuditLogEntity>> = coreDao.observeAuditLogs(farmId)
    fun observeReminders(farmId: String): Flow<List<ReminderEntity>> = coreDao.observeReminders(farmId)

    suspend fun getMembership(farmId: String, personId: String): FarmPersonLinkEntity? =
        coreDao.getMembership(farmId, personId)

    internal suspend fun requireActiveOperator(
        farmId: String,
        personId: String,
        actionName: String
    ): FarmPersonLinkEntity {
        require(personId.isNotBlank()) { "RBAC violation: $actionName requires an active operator ID." }
        val membership = coreDao.getMembership(farmId, personId)
        val role = membership?.let { runCatching { FarmRole.valueOf(it.role) }.getOrNull() }
        GfmBusinessRules.requireActiveMutatorRole(role, membership?.isActive == 1, actionName)
        return membership!!
    }

    internal suspend fun runIdempotent(
        farmId: String,
        idempotencyKey: String?,
        operationType: String,
        block: suspend () -> String
    ): String {
        val cleanKey = idempotencyKey?.trim()?.takeIf { it.isNotEmpty() } ?: return block()
        return db.withTransaction {
            val existing = coreDao.getIdempotencyRecord(farmId, cleanKey)
            if (existing != null) {
                require(existing.operationType == operationType) {
                    "Idempotency key '$cleanKey' was already consumed by '${existing.operationType}'."
                }
                return@withTransaction existing.targetEntityId
            }
            val createdId = block()
            coreDao.insertIdempotencyRecord(
                IdempotencyRecordEntity(
                    farmId = farmId,
                    idempotencyKey = cleanKey,
                    operationType = operationType,
                    targetEntityId = createdId,
                    createdAtUtc = Instant.now().toString()
                )
            )
            createdId
        }
    }

    suspend fun createFarmWithOwner(
        farmName: String,
        location: String,
        ownerFullName: String
    ): Pair<String, String> {
        val cleanFarm = farmName.trim()
        val cleanOwner = ownerFullName.trim()
        require(cleanFarm.isNotEmpty()) { "Farm name is required." }
        require(cleanOwner.isNotEmpty()) { "Owner full name is required." }

        val farmId = "farm-${UUID.randomUUID()}"
        val ownerId = "person-${UUID.randomUUID()}"
        val now = Instant.now().toString()

        db.withTransaction {
            coreDao.insertFarm(
                FarmEntity(
                    farmId = farmId,
                    name = cleanFarm,
                    location = location.trim(),
                    createdAtUtc = now
                )
            )
            coreDao.insertPerson(
                PersonEntity(
                    personId = ownerId,
                    fullName = cleanOwner,
                    contactNote = "Primary Farm Owner",
                    isActive = 1,
                    createdAtUtc = now
                )
            )
            coreDao.insertFarmPersonLink(
                FarmPersonLinkEntity(
                    farmId = farmId,
                    personId = ownerId,
                    role = FarmRole.FARM_OWNER.name,
                    isActive = 1,
                    assignedAtUtc = now
                )
            )
            coreDao.insertActivityLog(
                ActivityLogEntity(
                    activityId = "act-${UUID.randomUUID()}",
                    farmId = farmId,
                    actorPersonId = ownerId,
                    moduleName = "CORE",
                    summary = "Initialized offline farm workspace '$cleanFarm' with owner $cleanOwner",
                    occurredAtUtc = now
                )
            )
            coreDao.insertAuditLog(
                AuditLogEntity(
                    auditId = "aud-${UUID.randomUUID()}",
                    farmId = farmId,
                    actorPersonId = ownerId,
                    entityType = "FARM",
                    entityId = farmId,
                    action = "CREATE_FARM_WITH_OWNER",
                    detailJson = "{\"farmName\":\"$cleanFarm\"}",
                    createdAtUtc = now
                )
            )
        }
        sessionManager.setSession(farmId, ownerId)
        return farmId to ownerId
    }

    suspend fun addStaffMember(
        farmId: String,
        fullName: String,
        role: FarmRole,
        actorPersonId: String
    ): String {
        val cleanName = fullName.trim()
        require(cleanName.isNotEmpty()) { "Staff member name is required." }
        val actorMembership = coreDao.getMembership(farmId, actorPersonId)
        require(
            actorMembership != null &&
                actorMembership.isActive == 1 &&
                (actorMembership.role == FarmRole.FARM_OWNER.name || actorMembership.role == FarmRole.MANAGER.name)
        ) {
            "Only an active FARM_OWNER or MANAGER can add staff members."
        }

        val personId = "person-${UUID.randomUUID()}"
        val now = Instant.now().toString()
        db.withTransaction {
            coreDao.insertPerson(
                PersonEntity(
                    personId = personId,
                    fullName = cleanName,
                    isActive = 1,
                    createdAtUtc = now
                )
            )
            coreDao.insertFarmPersonLink(
                FarmPersonLinkEntity(
                    farmId = farmId,
                    personId = personId,
                    role = role.name,
                    isActive = 1,
                    assignedAtUtc = now
                )
            )
            coreDao.insertAuditLog(
                AuditLogEntity(
                    auditId = "aud-${UUID.randomUUID()}",
                    farmId = farmId,
                    actorPersonId = actorPersonId,
                    entityType = "FARM_PERSON_LINK",
                    entityId = personId,
                    action = "ADD_STAFF_${role.name}",
                    detailJson = "{\"fullName\":\"$cleanName\"}",
                    createdAtUtc = now
                )
            )
        }
        return personId
    }

    suspend fun setStaffActive(
        farmId: String,
        targetPersonId: String,
        active: Boolean,
        actorPersonId: String
    ) {
        val actorMembership = coreDao.getMembership(farmId, actorPersonId)
        require(actorMembership != null && actorMembership.isActive == 1 && actorMembership.role == FarmRole.FARM_OWNER.name) {
            "Only an active FARM_OWNER can activate or deactivate staff members."
        }
        val targetMembership = coreDao.getMembership(farmId, targetPersonId)
            ?: throw IllegalArgumentException("Staff member '$targetPersonId' not found on farm $farmId.")

        db.withTransaction {
            if (!active && targetMembership.role == FarmRole.FARM_OWNER.name && targetMembership.isActive == 1) {
                val remainingOwners = coreDao.countActiveOwners(farmId)
                require(remainingOwners > 1) {
                    "Cannot deactivate the last active FARM_OWNER on a farm."
                }
            }
            coreDao.updateFarmPersonActive(farmId, targetPersonId, if (active) 1 else 0)
            coreDao.insertAuditLog(
                AuditLogEntity(
                    auditId = "aud-${UUID.randomUUID()}",
                    farmId = farmId,
                    actorPersonId = actorPersonId,
                    entityType = "FARM_PERSON_LINK",
                    entityId = targetPersonId,
                    action = if (active) "ACTIVATE_STAFF" else "DEACTIVATE_STAFF",
                    detailJson = "{}",
                    createdAtUtc = Instant.now().toString()
                )
            )
        }
    }

    suspend fun markReminderStatus(
        farmId: String,
        reminderId: String,
        status: String,
        actorPersonId: String
    ) {
        requireActiveOperator(farmId, actorPersonId, "markReminderStatus")
        require(status in setOf("PENDING", "COMPLETED", "DISMISSED")) {
            "Invalid reminder status '$status'."
        }
        db.withTransaction {
            coreDao.updateReminderStatus(farmId, reminderId, status)
            coreDao.insertAuditLog(
                AuditLogEntity(
                    auditId = "aud-${UUID.randomUUID()}",
                    farmId = farmId,
                    actorPersonId = actorPersonId,
                    entityType = "REMINDER",
                    entityId = reminderId,
                    action = "MARK_$status",
                    detailJson = "{}",
                    createdAtUtc = Instant.now().toString()
                )
            )
        }
    }
}

@Singleton
class BirdRepository @Inject constructor(
    private val db: GfmDatabase,
    private val birdDao: BirdDao,
    private val coreDao: CoreDao,
    private val coreRepository: CoreRepository
) {
    fun observeBirds(farmId: String) = birdDao.observeBirds(farmId)
    fun observeBirdEffectiveStatuses(farmId: String) = birdDao.observeBirdEffectiveStatuses(farmId)
    fun observeStatusEvents(farmId: String, birdId: String) = birdDao.observeStatusEvents(farmId, birdId)
    fun observeCorrectionCases(farmId: String) = birdDao.observeCorrectionCases(farmId)
    fun observeBreeds(farmId: String) = birdDao.observeBreeds(farmId)
    fun observeBloodlines(farmId: String) = birdDao.observeBloodlines(farmId)
    fun observeBloodlineAssignments(farmId: String, birdId: String) = birdDao.observeBloodlineAssignments(farmId, birdId)
    fun observeAttachments(farmId: String, birdId: String) = coreDao.observeAttachments(farmId, "BIRD", birdId)

    suspend fun registerBird(
        farmId: String,
        wingBand: String,
        callName: String,
        sex: String,
        recordedByPersonId: String,
        legBand: String = "",
        hatchDateUtc: String? = null,
        breedId: String? = null,
        sireBirdId: String? = null,
        damBirdId: String? = null,
        plumageColor: String = "",
        combType: String = "",
        notes: String = "",
        idempotencyKey: String? = null
    ): String {
        coreRepository.requireActiveOperator(farmId, recordedByPersonId, "registerBird")
        val cleanBand = wingBand.trim()
        val cleanName = callName.trim()
        require(cleanBand.isNotEmpty()) { "Wing band is required." }
        require(cleanName.isNotEmpty()) { "Call name is required." }
        if (sireBirdId != null && damBirdId != null) {
            require(sireBirdId != damBirdId) { "Sire and Dam cannot be the same bird." }
        }

        return coreRepository.runIdempotent(farmId, idempotencyKey, "REGISTER_BIRD") {
            val now = Instant.now().toString()
            val birdId = "bird-${UUID.randomUUID()}"
            val eventId = "bse-${UUID.randomUUID()}"
            db.withTransaction {
                birdDao.insertBird(
                    BirdEntity(
                        birdId = birdId,
                        farmId = farmId,
                        wingBand = cleanBand,
                        legBand = legBand.trim(),
                        callName = cleanName,
                        sex = sex,
                        hatchDateUtc = hatchDateUtc?.takeIf { it.isNotBlank() },
                        breedId = breedId?.takeIf { it.isNotBlank() },
                        sireBirdId = sireBirdId?.takeIf { it.isNotBlank() },
                        damBirdId = damBirdId?.takeIf { it.isNotBlank() },
                        plumageColor = plumageColor.trim(),
                        combType = combType.trim(),
                        notes = notes.trim(),
                        createdAtUtc = now
                    )
                )
                birdDao.insertStatusEvent(
                    BirdStatusEventEntity(
                        eventId = eventId,
                        farmId = farmId,
                        birdId = birdId,
                        status = BirdStatus.ACTIVE.name,
                        effectiveAtUtc = now,
                        recordedByPersonId = recordedByPersonId,
                        reason = "Initial bird registration"
                    )
                )
                coreDao.insertActivityLog(
                    ActivityLogEntity(
                        activityId = "act-${UUID.randomUUID()}",
                        farmId = farmId,
                        actorPersonId = recordedByPersonId,
                        moduleName = "BIRDS",
                        summary = "Registered bird $cleanBand ($cleanName)",
                        occurredAtUtc = now
                    )
                )
                coreDao.insertAuditLog(
                    AuditLogEntity(
                        auditId = "aud-${UUID.randomUUID()}",
                        farmId = farmId,
                        actorPersonId = recordedByPersonId,
                        entityType = "BIRD",
                        entityId = birdId,
                        action = "REGISTER",
                        detailJson = "{\"wingBand\":\"$cleanBand\"}",
                        createdAtUtc = now
                    )
                )
            }
            birdId
        }
    }

    suspend fun updateBirdProfile(
        farmId: String,
        birdId: String,
        actorPersonId: String,
        legBand: String,
        hatchDateUtc: String?,
        breedId: String?,
        plumageColor: String,
        combType: String,
        notes: String
    ) {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "updateBirdProfile")
        db.withTransaction {
            birdDao.updateBirdProfile(
                farmId = farmId,
                birdId = birdId,
                legBand = legBand.trim(),
                hatchDateUtc = hatchDateUtc?.takeIf { it.isNotBlank() },
                breedId = breedId?.takeIf { it.isNotBlank() },
                plumageColor = plumageColor.trim(),
                combType = combType.trim(),
                notes = notes.trim()
            )
            coreDao.insertAuditLog(
                AuditLogEntity(
                    auditId = "aud-${UUID.randomUUID()}",
                    farmId = farmId,
                    actorPersonId = actorPersonId,
                    entityType = "BIRD",
                    entityId = birdId,
                    action = "UPDATE_PROFILE_NOTES",
                    detailJson = "{}",
                    createdAtUtc = Instant.now().toString()
                )
            )
        }
    }

    suspend fun createBreed(
        farmId: String,
        name: String,
        actorPersonId: String,
        originNote: String = ""
    ): String {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "createBreed")
        val clean = name.trim()
        require(clean.isNotEmpty()) { "Breed name is required." }
        val id = "brd-${UUID.randomUUID()}"
        birdDao.insertBreed(BreedEntity(breedId = id, farmId = farmId, name = clean, originNote = originNote.trim()))
        return id
    }

    suspend fun createBloodline(
        farmId: String,
        breedId: String?,
        name: String,
        actorPersonId: String,
        lineageNote: String = ""
    ): String {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "createBloodline")
        val clean = name.trim()
        require(clean.isNotEmpty()) { "Bloodline name is required." }
        val id = "bl-${UUID.randomUUID()}"
        birdDao.insertBloodline(
            BloodlineEntity(
                bloodlineId = id,
                farmId = farmId,
                breedId = breedId?.takeIf { it.isNotBlank() },
                name = clean,
                lineageNote = lineageNote.trim()
            )
        )
        return id
    }

    suspend fun assignBloodline(
        farmId: String,
        birdId: String,
        bloodlineId: String,
        percentage: Double,
        actorPersonId: String
    ) {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "assignBloodline")
        require(percentage.isFinite() && percentage > 0.0 && percentage <= 100.0) {
            "Bloodline percentage must be between 0 and 100."
        }
        birdDao.insertBloodlineAssignment(
            BirdBloodlineAssignmentEntity(
                assignmentId = "bba-${UUID.randomUUID()}",
                farmId = farmId,
                birdId = birdId,
                bloodlineId = bloodlineId,
                percentage = percentage
            )
        )
    }

    suspend fun addBirdPhotoAttachment(
        farmId: String,
        birdId: String,
        localUri: String,
        sha256Hex: String,
        mimeType: String,
        actorPersonId: String
    ) {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "addBirdPhotoAttachment")
        require(localUri.isNotBlank()) { "Photo URI is required." }
        require(sha256Hex.isNotBlank()) { "Photo SHA-256 digest is required." }
        coreDao.insertAttachment(
            AttachmentEntity(
                attachmentId = "att-${UUID.randomUUID()}",
                farmId = farmId,
                entityType = "BIRD",
                entityId = birdId,
                localUri = localUri,
                sha256Hex = sha256Hex,
                mimeType = mimeType.ifBlank { "image/*" },
                createdAtUtc = Instant.now().toString()
            )
        )
    }

    /**
     * C-07: Opens a correction case reserving a fresh successor event ID.
     * Automatically escalates to CONFLICT_ESCALATED if another unresolved case is active for the bird.
     */
    suspend fun openCorrectionCase(
        farmId: String,
        birdId: String,
        sourceEventId: String,
        proposedStatus: BirdStatus,
        reason: String,
        requestedByPersonId: String
    ): String {
        coreRepository.requireActiveOperator(farmId, requestedByPersonId, "openCorrectionCase")
        require(reason.isNotBlank()) { "C-07: Correction reason is required." }
        birdDao.getStatusEvent(farmId, birdId, sourceEventId)
            ?: throw IllegalArgumentException("C-07: Source status event $sourceEventId not found for bird $birdId")

        val reservedSuccessorEventId = "bse-corr-${UUID.randomUUID()}"
        if (birdDao.isEventIdUsed(reservedSuccessorEventId) || birdDao.isSuccessorEventIdReserved(reservedSuccessorEventId)) {
            throw PolicyViolation.C07ReservedEventIdConflict()
        }

        val caseId = "case-${UUID.randomUUID()}"
        val now = Instant.now().toString()
        db.withTransaction {
            val activeCases = birdDao.countActiveCorrectionCases(farmId, birdId)
            val initialState = if (activeCases > 0) {
                CorrectionCaseState.CONFLICT_ESCALATED
            } else {
                CorrectionCaseState.OPEN
            }
            birdDao.insertCorrectionCase(
                BirdCorrectionCaseEntity(
                    caseId = caseId,
                    farmId = farmId,
                    birdId = birdId,
                    sourceEventId = sourceEventId,
                    proposedStatus = proposedStatus.name,
                    reason = reason.trim(),
                    requestedByPersonId = requestedByPersonId,
                    requestedAtUtc = now,
                    caseState = initialState.name,
                    reservedSuccessorEventId = reservedSuccessorEventId
                )
            )
            coreDao.insertActivityLog(
                ActivityLogEntity(
                    activityId = "act-${UUID.randomUUID()}",
                    farmId = farmId,
                    actorPersonId = requestedByPersonId,
                    moduleName = "BIRDS",
                    summary = "Opened C-07 correction case (${proposedStatus.name}, ${initialState.name})",
                    occurredAtUtc = now
                )
            )
            coreDao.insertAuditLog(
                AuditLogEntity(
                    auditId = "aud-${UUID.randomUUID()}",
                    farmId = farmId,
                    actorPersonId = requestedByPersonId,
                    entityType = "BIRD_CORRECTION_CASE",
                    entityId = caseId,
                    action = "OPEN_${initialState.name}",
                    detailJson = "{\"birdId\":\"$birdId\",\"reservedSuccessorEventId\":\"$reservedSuccessorEventId\"}",
                    createdAtUtc = now
                )
            )
        }
        return caseId
    }

    suspend fun reviewCorrectionCase(
        caseId: String,
        reviewerPersonId: String,
        decision: CorrectionCaseState,
        reviewNote: String
    ) {
        val existing = birdDao.getCorrectionCase(caseId)
            ?: throw IllegalArgumentException("Correction case not found: $caseId")
        val membership = coreDao.getMembership(existing.farmId, reviewerPersonId)
        val role = membership?.let { runCatching { FarmRole.valueOf(it.role) }.getOrNull() }
        val active = membership?.isActive == 1

        GfmBusinessRules.validateCorrectionReview(
            currentState = CorrectionCaseState.valueOf(existing.caseState),
            proposedStatus = BirdStatus.valueOf(existing.proposedStatus),
            requesterPersonId = existing.requestedByPersonId,
            reviewerPersonId = reviewerPersonId,
            reviewerRole = role,
            reviewerActive = active,
            decision = decision
        )

        val now = Instant.now().toString()
        db.withTransaction {
            birdDao.updateCorrectionCase(
                existing.copy(
                    caseState = decision.name,
                    reviewedByPersonId = reviewerPersonId,
                    reviewedAtUtc = now,
                    reviewNote = reviewNote
                )
            )
            if (decision == CorrectionCaseState.APPROVED) {
                birdDao.insertStatusEvent(
                    BirdStatusEventEntity(
                        eventId = existing.reservedSuccessorEventId,
                        farmId = existing.farmId,
                        birdId = existing.birdId,
                        status = existing.proposedStatus,
                        effectiveAtUtc = now,
                        recordedByPersonId = reviewerPersonId,
                        reason = "Approved correction case ${existing.caseId}: $reviewNote",
                        isCorrectionSuccessor = 1,
                        supersedesEventId = existing.sourceEventId
                    )
                )
            }
            coreDao.insertActivityLog(
                ActivityLogEntity(
                    activityId = "act-${UUID.randomUUID()}",
                    farmId = existing.farmId,
                    actorPersonId = reviewerPersonId,
                    moduleName = "BIRDS",
                    summary = "Correction case ${existing.caseId} marked ${decision.name}",
                    occurredAtUtc = now
                )
            )
            coreDao.insertAuditLog(
                AuditLogEntity(
                    auditId = "aud-${UUID.randomUUID()}",
                    farmId = existing.farmId,
                    actorPersonId = reviewerPersonId,
                    entityType = "BIRD_CORRECTION_CASE",
                    entityId = existing.caseId,
                    action = "REVIEW_${decision.name}",
                    detailJson = "{\"birdId\":\"${existing.birdId}\"}",
                    createdAtUtc = now
                )
            )
        }
    }
}

@Singleton
class BreedingRepository @Inject constructor(
    private val db: GfmDatabase,
    private val breedingDao: BreedingDao,
    private val birdDao: BirdDao,
    private val coreDao: CoreDao,
    private val coreRepository: CoreRepository
) {
    fun observePairings(farmId: String) = breedingDao.observePairings(farmId)
    fun observeAllEvents(farmId: String) = breedingDao.observeAllEvents(farmId)
    fun observeEvents(farmId: String, pairingId: String) = breedingDao.observeEventsForPairing(farmId, pairingId)
    fun observeParentageAssertions(farmId: String) = breedingDao.observeParentageAssertions(farmId)
    fun observeCoiSnapshots(farmId: String) = breedingDao.observeCoiSnapshots(farmId)

    suspend fun countActiveOverlaps(farmId: String, sireBirdId: String, damBirdId: String): Int =
        breedingDao.countActiveOverlaps(farmId, sireBirdId, damBirdId)

    suspend fun createPairing(
        farmId: String,
        sireBirdId: String,
        damBirdId: String,
        penLabel: String,
        acknowledgeOverlap: Boolean,
        actorPersonId: String,
        notes: String = ""
    ): GfmBusinessRules.PairingValidationResult {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "createPairing")
        val overlaps = breedingDao.countActiveOverlaps(farmId, sireBirdId, damBirdId)
        val result = GfmBusinessRules.validatePairing(sireBirdId, damBirdId, overlaps)
        require(overlaps == 0 || acknowledgeOverlap) {
            "PO-06: Overlapping active pairings detected ($overlaps); acknowledgement required."
        }
        val pairingId = "pair-${UUID.randomUUID()}"
        val now = Instant.now().toString()
        db.withTransaction {
            breedingDao.insertPairing(
                PairingEntity(
                    pairingId = pairingId,
                    farmId = farmId,
                    sireBirdId = sireBirdId,
                    damBirdId = damBirdId,
                    penLabel = penLabel.trim(),
                    status = PairingStatus.PLANNED.name,
                    startDateUtc = now,
                    overlapWarningAcknowledged = if (acknowledgeOverlap) 1 else 0,
                    notes = notes.trim()
                )
            )
            coreDao.insertActivityLog(
                ActivityLogEntity(
                    activityId = "act-${UUID.randomUUID()}",
                    farmId = farmId,
                    actorPersonId = actorPersonId,
                    moduleName = "BREEDING",
                    summary = "Created pairing in pen '${penLabel.trim().ifBlank { "Unassigned" }}'",
                    occurredAtUtc = now
                )
            )
        }
        return result
    }

    suspend fun transitionPairingStatus(
        farmId: String,
        pairingId: String,
        targetStatus: PairingStatus,
        actorPersonId: String
    ) {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "transitionPairingStatus")
        val existing = breedingDao.getPairing(farmId, pairingId)
            ?: throw IllegalArgumentException("Pairing $pairingId not found")
        val currentStatus = runCatching { PairingStatus.valueOf(existing.status) }.getOrNull()
        require(currentStatus != PairingStatus.COMPLETED && currentStatus != PairingStatus.CANCELLED) {
            "PO-06: Terminal pairing (${existing.status}) cannot transition to ${targetStatus.name}."
        }
        val now = Instant.now().toString()
        val endDate = if (targetStatus == PairingStatus.COMPLETED || targetStatus == PairingStatus.CANCELLED) {
            now
        } else {
            existing.endDateUtc
        }
        db.withTransaction {
            breedingDao.updatePairingStatus(farmId, pairingId, targetStatus.name, endDate)
            coreDao.insertAuditLog(
                AuditLogEntity(
                    auditId = "aud-${UUID.randomUUID()}",
                    farmId = farmId,
                    actorPersonId = actorPersonId,
                    entityType = "PAIRING",
                    entityId = pairingId,
                    action = "STATUS_${targetStatus.name}",
                    detailJson = "{}",
                    createdAtUtc = now
                )
            )
        }
    }

    /**
     * PO-06: Observed breeding events are logged without auto-changing pairing status or parentage.
     */
    suspend fun recordObservedBreedingEvent(
        farmId: String,
        pairingId: String,
        observerPersonId: String,
        note: String
    ) {
        coreRepository.requireActiveOperator(farmId, observerPersonId, "recordObservedBreedingEvent")
        val now = Instant.now().toString()
        db.withTransaction {
            breedingDao.insertObservedBreedingEvent(
                ObservedBreedingEventEntity(
                    breedingEventId = "obe-${UUID.randomUUID()}",
                    farmId = farmId,
                    pairingId = pairingId,
                    observedAtUtc = now,
                    observerPersonId = observerPersonId,
                    observationNote = note.trim()
                )
            )
            coreDao.insertActivityLog(
                ActivityLogEntity(
                    activityId = "act-${UUID.randomUUID()}",
                    farmId = farmId,
                    actorPersonId = observerPersonId,
                    moduleName = "BREEDING",
                    summary = "Logged non-inferential breeding observation on $pairingId",
                    occurredAtUtc = now
                )
            )
        }
    }

    suspend fun recordParentageAssertion(
        farmId: String,
        birdId: String,
        sireBirdId: String?,
        damBirdId: String?,
        evidenceType: String,
        verifiedByPersonId: String
    ) {
        coreRepository.requireActiveOperator(farmId, verifiedByPersonId, "recordParentageAssertion")
        if (sireBirdId != null && damBirdId != null) {
            require(sireBirdId != damBirdId) { "PO-06: Sire and Dam cannot be identical." }
        }
        require(sireBirdId != birdId && damBirdId != birdId) { "A bird cannot be its own parent." }
        val now = Instant.now().toString()
        breedingDao.upsertParentageAssertion(
            ParentageAssertionEntity(
                assertionId = "pa-${UUID.randomUUID()}",
                farmId = farmId,
                birdId = birdId,
                sireBirdId = sireBirdId,
                damBirdId = damBirdId,
                evidenceType = evidenceType,
                verifiedByPersonId = verifiedByPersonId,
                verifiedAtUtc = now
            )
        )
    }

    suspend fun calculateAndSaveCoiSnapshot(
        farmId: String,
        sireBirdId: String,
        damBirdId: String,
        birds: List<BirdEntity>,
        actorPersonId: String,
        generations: Int = 5,
        parentageAssertions: List<ParentageAssertionEntity>? = null
    ): Double {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "calculateAndSaveCoiSnapshot")
        require(sireBirdId != damBirdId) { "PO-06: Sire and Dam must be distinct birds." }
        val assertionsMap = HashMap<String, Pair<String?, String?>>()
        birds.forEach { b ->
            assertionsMap[b.birdId] = b.sireBirdId to b.damBirdId
        }
        val verifiedParentage = parentageAssertions ?: breedingDao.getParentageAssertions(farmId)
        verifiedParentage.forEach { pa ->
            val current = assertionsMap[pa.birdId]
            assertionsMap[pa.birdId] = (pa.sireBirdId ?: current?.first) to (pa.damBirdId ?: current?.second)
        }
        val coiPercent = CoiCalculator.calculateCoiPercent(sireBirdId, damBirdId, assertionsMap, generations)
        breedingDao.insertCoiSnapshot(
            CoiSnapshotEntity(
                coiId = "coi-${UUID.randomUUID()}",
                farmId = farmId,
                sireBirdId = sireBirdId,
                damBirdId = damBirdId,
                coiPercentage = coiPercent,
                generationsEvaluated = generations,
                calculatedAtUtc = Instant.now().toString()
            )
        )
        return coiPercent
    }
}

@Singleton
class HatchRepository @Inject constructor(
    private val db: GfmDatabase,
    private val hatchDao: HatchDao,
    private val birdDao: BirdDao,
    private val coreDao: CoreDao,
    private val coreRepository: CoreRepository
) {
    suspend fun assignEggLot(
        farmId: String, cycleId: String, sourceLotId: String, quantitySet: Int, actorPersonId: String
    ): String {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "assignEggLot")
        require(quantitySet > 0) { "Assignment quantity must be positive." }
        val id = "ias-${UUID.randomUUID()}"
        db.withTransaction {
            val lot = hatchDao.getEggLot(farmId, sourceLotId) ?: throw IllegalArgumentException("Egg lot not found in active farm.")
            require(hatchDao.getCycle(farmId, cycleId) != null) { "Incubation cycle not found in active farm." }
            require(hatchDao.assignedQuantityForLot(farmId, sourceLotId) + quantitySet <= lot.eggCount) { "Aggregate assignments cannot exceed the source lot count." }
            hatchDao.insertAssignment(IncubationAssignmentEntity(id, farmId, cycleId, sourceLotId, quantitySet, Instant.now().toString()))
        }
        return id
    }
    suspend fun recordAggregateOutcome(
        farmId: String, assignmentId: String, hatched: Int, failed: Int, infertile: Int, unknown: Int, note: String, actorPersonId: String
    ): String {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "recordAggregateOutcome")
        require(listOf(hatched, failed, infertile, unknown).all { it >= 0 }) { "Outcome counts must be non-negative." }
        require(hatched + failed + infertile + unknown > 0) { "At least one outcome count is required." }
        val id = "ho-${UUID.randomUUID()}"
        db.withTransaction {
            val assignment = hatchDao.getAssignment(farmId, assignmentId) ?: throw IllegalArgumentException("Assignment not found in active farm.")
            require(hatchDao.cumulativeOutcomeQuantity(farmId, assignmentId) + hatched + failed + infertile + unknown <= assignment.quantitySet) { "Cumulative outcomes cannot exceed quantity_set." }
            hatchDao.insertOutcome(HatchOutcomeEntity(id, farmId, assignmentId, hatched, failed, infertile, unknown, Instant.now().toString(), note.trim()))
        }
        return id
    }
    fun observeCohorts(farmId: String) = hatchDao.observeCohorts(farmId)
    fun observeCohortCounts(farmId: String) = hatchDao.observeCohortCounts(farmId)
    fun observeEggLots(farmId: String) = hatchDao.observeEggLots(farmId)
    fun observeIncubationCycles(farmId: String) = hatchDao.observeIncubationCycles(farmId)
    fun observeAssignments(farmId: String) = hatchDao.observeAssignments(farmId)
    fun observeOutcomes(farmId: String) = hatchDao.observeOutcomes(farmId)
    fun observeCandlingSessions(farmId: String) = hatchDao.observeAllCandlingSessions(farmId)
    fun observeHatchBatches(farmId: String) = hatchDao.observeHatchBatches(farmId)

    suspend fun createEggCollectionLot(
        farmId: String,
        pairingId: String?,
        eggCount: Int,
        storageLocation: String,
        notes: String,
        actorPersonId: String
    ): String {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "createEggCollectionLot")
        require(eggCount >= 0) { "Egg count cannot be negative." }
        val lotId = "egglot-${UUID.randomUUID()}"
        hatchDao.insertEggCollectionLot(
            EggCollectionLotEntity(
                lotId = lotId,
                farmId = farmId,
                pairingId = pairingId?.takeIf { it.isNotBlank() },
                collectedDateUtc = Instant.now().toString(),
                eggCount = eggCount,
                storageLocation = storageLocation.trim(),
                notes = notes.trim()
            )
        )
        return lotId
    }

    suspend fun startIncubationCycle(
        farmId: String,
        incubatorName: String,
        expectedHatchUtc: String,
        actorPersonId: String
    ): String {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "startIncubationCycle")
        require(incubatorName.isNotBlank()) { "Incubator name is required." }
        val cleanExpected = expectedHatchUtc.trim()
        if (cleanExpected.isNotEmpty()) {
            require(ISO_DATE_PREFIX.matches(cleanExpected)) {
                "Expected hatch date must follow YYYY-MM-DD format."
            }
        }
        val cycleId = "cyc-${UUID.randomUUID()}"
        hatchDao.insertIncubationCycle(
            IncubationCycleEntity(
                cycleId = cycleId,
                farmId = farmId,
                incubatorName = incubatorName.trim(),
                startedAtUtc = Instant.now().toString(),
                expectedHatchUtc = cleanExpected.ifBlank { Instant.now().toString() },
                status = "ACTIVE"
            )
        )
        return cycleId
    }

    suspend fun transitionIncubationCycle(
        farmId: String,
        cycleId: String,
        status: String,
        actorPersonId: String
    ) {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "transitionIncubationCycle")
        require(status in setOf("ACTIVE", "LOCKDOWN", "COMPLETED", "ABORTED")) {
            "Invalid incubation cycle status '$status'."
        }
        val existing = hatchDao.getCycle(farmId, cycleId)
            ?: throw IllegalArgumentException("Incubation cycle $cycleId not found")
        require(existing.status !in setOf("COMPLETED", "ABORTED") || status == existing.status) {
            "Hatch policy guard: Terminal cycle (${existing.status}) cannot change status."
        }
        hatchDao.updateIncubationCycleStatus(farmId, cycleId, status)
    }

    suspend fun recordCandlingSession(
        farmId: String,
        cycleId: String,
        fertileCount: Int,
        infertileCount: Int,
        earlyDeadCount: Int,
        notes: String,
        actorPersonId: String
    ) {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "recordCandlingSession")
        require(fertileCount >= 0 && infertileCount >= 0 && earlyDeadCount >= 0) {
            "Candling counts must be non-negative."
        }
        val cycle = hatchDao.getCycle(farmId, cycleId)
            ?: throw IllegalArgumentException("Incubation cycle $cycleId not found")
        require(cycle.status != "ABORTED") {
            "Hatch policy guard: Cannot log candling sessions on an ABORTED cycle."
        }
        hatchDao.insertCandlingSession(
            CandlingSessionEntity(
                sessionId = "cnd-${UUID.randomUUID()}",
                farmId = farmId,
                cycleId = cycleId,
                candledAtUtc = Instant.now().toString(),
                fertileCount = fertileCount,
                infertileCount = infertileCount,
                earlyDeadCount = earlyDeadCount,
                notes = notes.trim()
            )
        )
    }

    /**
     * Atomically records a HatchBatch, creates a ChickCohort, and appends the
     * INITIAL_HATCH ChickCohortCountEventEntity inside a single transaction.
     */
    suspend fun recordHatchBatchWithCohort(
        farmId: String,
        cycleId: String,
        eggsSet: Int,
        chicksHatched: Int,
        unhatchedCount: Int,
        cohortLabel: String,
        actorPersonId: String,
        idempotencyKey: String? = null
    ): String {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "recordHatchBatchWithCohort")
        GfmBusinessRules.validateHatchCounts(eggsSet, chicksHatched, unhatchedCount)
        val cleanLabel = cohortLabel.trim()
        require(cleanLabel.isNotEmpty()) { "Cohort label is required." }
        val cycle = hatchDao.getCycle(farmId, cycleId)
            ?: throw IllegalArgumentException("Incubation cycle $cycleId not found")
        require(cycle.status != "ABORTED") {
            "Hatch policy guard: Cannot record a hatch batch on an ABORTED cycle."
        }

        return coreRepository.runIdempotent(farmId, idempotencyKey, "RECORD_HATCH_BATCH") {
            val now = Instant.now().toString()
            val batchId = "hb-${UUID.randomUUID()}"
            val cohortId = "coh-${UUID.randomUUID()}"
            db.withTransaction {
                hatchDao.insertHatchBatch(
                    HatchBatchEntity(
                        batchId = batchId,
                        farmId = farmId,
                        cycleId = cycleId,
                        hatchedAtUtc = now,
                        eggsSet = eggsSet,
                        chicksHatched = chicksHatched,
                        unhatchedCount = unhatchedCount
                    )
                )
                hatchDao.insertCohort(
                    ChickCohortEntity(
                        cohortId = cohortId,
                        farmId = farmId,
                        batchId = batchId,
                        cohortLabel = cleanLabel,
                        createdAtUtc = now
                    )
                )
                hatchDao.insertCohortCountEvent(
                    ChickCohortCountEventEntity(
                        eventId = "cce-${UUID.randomUUID()}",
                        farmId = farmId,
                        cohortId = cohortId,
                        eventType = "INITIAL_HATCH",
                        deltaCount = chicksHatched,
                        occurredAtUtc = now,
                        note = "Initial hatch batch ($eggsSet eggs set)"
                    )
                )
                coreDao.insertActivityLog(
                    ActivityLogEntity(
                        activityId = "act-${UUID.randomUUID()}",
                        farmId = farmId,
                        actorPersonId = actorPersonId,
                        moduleName = "HATCH",
                        summary = "Recorded hatch '$cleanLabel': $chicksHatched/$eggsSet chicks",
                        occurredAtUtc = now
                    )
                )
            }
            cohortId
        }
    }

    suspend fun recordCohortCountDelta(
        farmId: String,
        cohortId: String,
        eventType: String,
        deltaCount: Int,
        note: String,
        actorPersonId: String
    ) {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "recordCohortCountDelta")
        val now = Instant.now().toString()
        db.withTransaction {
            val current = hatchDao.getCohortCount(farmId, cohortId)
            require(current + deltaCount >= 0) {
                "Cohort count cannot drop below zero (current: $current, delta: $deltaCount)."
            }
            hatchDao.insertCohortCountEvent(
                ChickCohortCountEventEntity(
                    eventId = "cce-${UUID.randomUUID()}",
                    farmId = farmId,
                    cohortId = cohortId,
                    eventType = eventType,
                    deltaCount = deltaCount,
                    occurredAtUtc = now,
                    note = note.trim()
                )
            )
            coreDao.insertAuditLog(
                AuditLogEntity(
                    auditId = "aud-${UUID.randomUUID()}",
                    farmId = farmId,
                    actorPersonId = actorPersonId,
                    entityType = "CHICK_COHORT",
                    entityId = cohortId,
                    action = eventType,
                    detailJson = "{\"deltaCount\":$deltaCount}",
                    createdAtUtc = now
                )
            )
        }
    }

    /**
     * Atomically promotes one chick from a cohort into an identified Bird record,
     * creates its initial ACTIVE status event, records cohort membership,
     * and appends a -1 INDIVIDUAL_IDENTIFICATION count ledger event.
     */
    suspend fun identifyChickAsBird(
        farmId: String,
        cohortId: String,
        wingBand: String,
        callName: String,
        sex: String,
        recordedByPersonId: String,
        notes: String = ""
    ): String {
        coreRepository.requireActiveOperator(farmId, recordedByPersonId, "identifyChickAsBird")
        val cleanBand = wingBand.trim()
        val cleanName = callName.trim()
        require(cleanBand.isNotEmpty() && cleanName.isNotEmpty()) {
            "Wing band and call name are required when identifying a chick."
        }
        val now = Instant.now().toString()
        val birdId = "bird-${UUID.randomUUID()}"
        val statusEventId = "bse-${UUID.randomUUID()}"
        val membershipId = "bcm-${UUID.randomUUID()}"
        val countEventId = "cce-${UUID.randomUUID()}"

        db.withTransaction {
            val cohort = hatchDao.getCohort(farmId, cohortId)
                ?: throw IllegalArgumentException("Cohort $cohortId not found in farm $farmId")
            val remaining = hatchDao.getCohortCount(farmId, cohortId)
            require(remaining >= 1) { "Cohort ${cohort.cohortLabel} has no remaining unidentified chicks." }

            birdDao.insertBird(
                BirdEntity(
                    birdId = birdId,
                    farmId = farmId,
                    wingBand = cleanBand,
                    callName = cleanName,
                    sex = sex,
                    notes = notes.trim(),
                    createdAtUtc = now
                )
            )
            birdDao.insertStatusEvent(
                BirdStatusEventEntity(
                    eventId = statusEventId,
                    farmId = farmId,
                    birdId = birdId,
                    status = BirdStatus.ACTIVE.name,
                    effectiveAtUtc = now,
                    recordedByPersonId = recordedByPersonId,
                    reason = "Identified from cohort ${cohort.cohortLabel}"
                )
            )
            hatchDao.insertBirdCohortMembership(
                BirdCohortMembershipEntity(
                    membershipId = membershipId,
                    farmId = farmId,
                    birdId = birdId,
                    cohortId = cohortId,
                    identifiedAtUtc = now
                )
            )
            hatchDao.insertCohortCountEvent(
                ChickCohortCountEventEntity(
                    eventId = countEventId,
                    farmId = farmId,
                    cohortId = cohortId,
                    eventType = "INDIVIDUAL_IDENTIFICATION",
                    deltaCount = -1,
                    occurredAtUtc = now,
                    note = "Identified $cleanBand ($cleanName)"
                )
            )
            coreDao.insertAuditLog(
                AuditLogEntity(
                    auditId = "aud-${UUID.randomUUID()}",
                    farmId = farmId,
                    actorPersonId = recordedByPersonId,
                    entityType = "CHICK_COHORT",
                    entityId = cohortId,
                    action = "IDENTIFY_CHICK",
                    detailJson = "{\"birdId\":\"$birdId\",\"wingBand\":\"$cleanBand\"}",
                    createdAtUtc = now
                )
            )
        }
        return birdId
    }
}

@Singleton
class HealthRepository @Inject constructor(
    private val db: GfmDatabase,
    private val healthDao: HealthDao,
    private val coreDao: CoreDao,
    private val coreRepository: CoreRepository
) {
    fun observeHealthSubjects(farmId: String) = healthDao.observeHealthSubjects(farmId)
    fun observeHealthCases(farmId: String) = healthDao.observeHealthCases(farmId)
    fun observeObservations(farmId: String, caseId: String) = healthDao.observeObservations(farmId, caseId)
    fun observeTreatments(farmId: String, caseId: String) = healthDao.observeTreatments(farmId, caseId)
    fun observeVaccinationPrograms(farmId: String) = healthDao.observeVaccinationPrograms(farmId)
    fun observeVaccinationRecords(farmId: String) = healthDao.observeVaccinationRecords(farmId)

    private suspend fun getOrCreateSubject(
        farmId: String,
        subjectType: String,
        birdId: String?,
        cohortId: String?
    ): String {
        val existing = if (subjectType == "BIRD") {
            require(!birdId.isNullOrBlank()) { "Bird ID is required for BIRD health subject." }
            healthDao.getHealthSubjectByBird(farmId, birdId)
        } else {
            require(!cohortId.isNullOrBlank()) { "Cohort ID is required for CHICK_COHORT health subject." }
            healthDao.getHealthSubjectByCohort(farmId, cohortId)
        }
        if (existing != null) return existing.subjectId

        val subjectId = "sub-${UUID.randomUUID()}"
        healthDao.insertHealthSubject(
            HealthSubjectEntity(
                subjectId = subjectId,
                farmId = farmId,
                subjectType = subjectType,
                birdId = if (subjectType == "BIRD") birdId else null,
                cohortId = if (subjectType == "CHICK_COHORT") cohortId else null,
                createdAtUtc = Instant.now().toString()
            )
        )
        return subjectId
    }

    suspend fun openHealthCase(
        farmId: String,
        subjectType: String,
        birdId: String?,
        cohortId: String?,
        title: String,
        severity: String,
        notes: String,
        actorPersonId: String
    ): String {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "openHealthCase")
        val cleanTitle = title.trim()
        require(cleanTitle.isNotEmpty()) { "Case title is required." }
        val now = Instant.now().toString()
        val caseId = "hc-${UUID.randomUUID()}"

        db.withTransaction {
            val subjectId = getOrCreateSubject(farmId, subjectType, birdId, cohortId)
            healthDao.insertHealthCase(
                HealthCaseEntity(
                    caseId = caseId,
                    farmId = farmId,
                    subjectId = subjectId,
                    title = cleanTitle,
                    severity = severity,
                    status = HealthCaseStatus.OPEN.name,
                    openedAtUtc = now,
                    notes = notes.trim()
                )
            )
            coreDao.insertActivityLog(
                ActivityLogEntity(
                    activityId = "act-${UUID.randomUUID()}",
                    farmId = farmId,
                    actorPersonId = actorPersonId,
                    moduleName = "HEALTH",
                    summary = "Opened $severity health case: $cleanTitle",
                    occurredAtUtc = now
                )
            )
        }
        return caseId
    }

    suspend fun transitionCaseStatus(caseId: String, target: HealthCaseStatus, actorPersonId: String) {
        require(actorPersonId.isNotBlank()) { "Actor person ID is required for health case transitions." }
        val current = healthDao.getCase(caseId)
            ?: throw IllegalArgumentException("Health case not found: $caseId")
        coreRepository.requireActiveOperator(current.farmId, actorPersonId, "transitionCaseStatus")
        val currentStatus = HealthCaseStatus.valueOf(current.status)
        GfmBusinessRules.validateHealthCaseTransition(currentStatus, target)
        val now = Instant.now().toString()
        db.withTransaction {
            healthDao.updateHealthCase(
                current.copy(
                    status = target.name,
                    closedAtUtc = if (target == HealthCaseStatus.CLOSED) now else current.closedAtUtc
                )
            )
            coreDao.insertAuditLog(
                AuditLogEntity(
                    auditId = "aud-${UUID.randomUUID()}",
                    farmId = current.farmId,
                    actorPersonId = actorPersonId,
                    entityType = "HEALTH_CASE",
                    entityId = caseId,
                    action = "TRANSITION_${target.name}",
                    detailJson = "{}",
                    createdAtUtc = now
                )
            )
        }
    }

    suspend fun recordObservation(
        farmId: String,
        caseId: String,
        symptoms: String,
        temperatureC: Double?,
        observerPersonId: String,
        notes: String
    ) {
        coreRepository.requireActiveOperator(farmId, observerPersonId, "recordObservation")
        require(symptoms.isNotBlank()) { "Symptoms summary is required." }
        healthDao.insertHealthObservation(
            HealthObservationEntity(
                observationId = "obs-${UUID.randomUUID()}",
                farmId = farmId,
                caseId = caseId,
                observedAtUtc = Instant.now().toString(),
                symptoms = symptoms.trim(),
                temperatureC = temperatureC,
                observerPersonId = observerPersonId,
                notes = notes.trim()
            )
        )
    }

    suspend fun recordTreatment(
        farmId: String,
        caseId: String,
        medicationName: String,
        dosage: String,
        administeredByPersonId: String
    ) {
        coreRepository.requireActiveOperator(farmId, administeredByPersonId, "recordTreatment")
        require(medicationName.isNotBlank() && dosage.isNotBlank()) { "Medication name and dosage are required." }
        healthDao.insertTreatmentAdministration(
            TreatmentAdministrationEntity(
                treatmentId = "trt-${UUID.randomUUID()}",
                farmId = farmId,
                caseId = caseId,
                medicationName = medicationName.trim(),
                dosage = dosage.trim(),
                administeredAtUtc = Instant.now().toString(),
                administeredByPersonId = administeredByPersonId
            )
        )
    }

    suspend fun createVaccinationProgram(
        farmId: String,
        name: String,
        targetDisease: String,
        recommendedAgeDays: Int,
        actorPersonId: String
    ): String {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "createVaccinationProgram")
        require(name.isNotBlank() && targetDisease.isNotBlank()) { "Program name and target disease are required." }
        require(recommendedAgeDays >= 0) { "Recommended age days must be non-negative." }
        val id = "vp-${UUID.randomUUID()}"
        healthDao.insertVaccinationProgram(
            VaccinationProgramEntity(
                programId = id,
                farmId = farmId,
                name = name.trim(),
                targetDisease = targetDisease.trim(),
                recommendedAgeDays = recommendedAgeDays
            )
        )
        return id
    }

    suspend fun recordVaccination(
        farmId: String,
        programId: String,
        subjectType: String,
        birdId: String?,
        cohortId: String?,
        administeredByPersonId: String,
        lotNumber: String,
        nextDueAtUtc: String?
    ): String {
        coreRepository.requireActiveOperator(farmId, administeredByPersonId, "recordVaccination")
        val cleanNextDue = nextDueAtUtc?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanNextDue != null) {
            require(ISO_DATE_PREFIX.matches(cleanNextDue)) {
                "Next booster date must follow YYYY-MM-DD format."
            }
        }
        val now = Instant.now().toString()
        val vaccId = "vac-${UUID.randomUUID()}"
        db.withTransaction {
            val subjectId = getOrCreateSubject(farmId, subjectType, birdId, cohortId)
            healthDao.insertVaccinationRecord(
                VaccinationRecordEntity(
                    vaccinationId = vaccId,
                    farmId = farmId,
                    programId = programId,
                    subjectId = subjectId,
                    administeredAtUtc = now,
                    administeredByPersonId = administeredByPersonId,
                    lotNumber = lotNumber.trim(),
                    nextDueAtUtc = nextDueAtUtc?.takeIf { it.isNotBlank() }
                )
            )
            if (!nextDueAtUtc.isNullOrBlank()) {
                coreDao.insertReminder(
                    ReminderEntity(
                        reminderId = "rem-${UUID.randomUUID()}",
                        farmId = farmId,
                        moduleName = "HEALTH",
                        targetEntityId = vaccId,
                        title = "Vaccination Booster Due",
                        dueAtUtc = nextDueAtUtc.trim(),
                        status = "PENDING"
                    )
                )
            }
            coreDao.insertActivityLog(
                ActivityLogEntity(
                    activityId = "act-${UUID.randomUUID()}",
                    farmId = farmId,
                    actorPersonId = administeredByPersonId,
                    moduleName = "HEALTH",
                    summary = "Administered vaccination (Lot ${lotNumber.trim().ifBlank { "N/A" }})",
                    occurredAtUtc = now
                )
            )
        }
        return vaccId
    }
}

@Singleton
class InventoryRepository @Inject constructor(
    private val db: GfmDatabase,
    private val inventoryDao: InventoryDao,
    private val coreDao: CoreDao,
    private val coreRepository: CoreRepository
) {
    fun observeCategories(farmId: String) = inventoryDao.observeCategories(farmId)
    fun observeItems(farmId: String) = inventoryDao.observeItems(farmId)
    fun observeItemBalances(farmId: String) = inventoryDao.observeItemBalances(farmId)
    fun observeLotBalances(farmId: String) = inventoryDao.observeLotBalances(farmId)
    fun observeMovements(farmId: String) = inventoryDao.observeMovements(farmId)
    fun observeReversalRequests(farmId: String) = inventoryDao.observeReversalRequests(farmId)
    fun observeFeedFormulations(farmId: String) = inventoryDao.observeFeedFormulations(farmId)
    fun observeFeedingRecords(farmId: String) = inventoryDao.observeFeedingRecords(farmId)

    suspend fun createCategory(
        farmId: String,
        name: String,
        actorPersonId: String
    ): String {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "createCategory")
        val clean = name.trim()
        require(clean.isNotEmpty()) { "Category name is required." }
        val id = "cat-${UUID.randomUUID()}"
        inventoryDao.insertCategory(InventoryCategoryEntity(categoryId = id, farmId = farmId, name = clean))
        return id
    }

    suspend fun createItem(
        farmId: String,
        categoryId: String,
        sku: String,
        name: String,
        unit: String,
        reorderThreshold: Double,
        actorPersonId: String
    ): String {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "createItem")
        require(sku.isNotBlank() && name.isNotBlank() && unit.isNotBlank()) { "SKU, name, and unit are required." }
        require(reorderThreshold.isFinite() && reorderThreshold >= 0.0) { "Reorder threshold cannot be negative." }
        val itemId = "item-${UUID.randomUUID()}"
        inventoryDao.insertItem(
            InventoryItemEntity(
                itemId = itemId,
                farmId = farmId,
                categoryId = categoryId,
                sku = sku.trim().uppercase(),
                name = name.trim(),
                unit = unit.trim(),
                reorderThreshold = reorderThreshold
            )
        )
        return itemId
    }

    suspend fun receiveLotAndStock(
        farmId: String,
        itemId: String,
        lotCode: String,
        expiryDateUtc: String?,
        quantity: Double,
        actorPersonId: String,
        referenceId: String = "",
        note: String = ""
    ): String {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "receiveLotAndStock")
        require(lotCode.isNotBlank()) { "Lot code is required." }
        require(quantity.isFinite() && quantity > 0.0) { "Receipt quantity must be greater than zero." }
        val now = Instant.now().toString()
        val lotId = "lot-${UUID.randomUUID()}"
        val movementId = "mov-${UUID.randomUUID()}"

        db.withTransaction {
            inventoryDao.insertLot(
                InventoryLotEntity(
                    lotId = lotId,
                    farmId = farmId,
                    itemId = itemId,
                    lotCode = lotCode.trim(),
                    receivedAtUtc = now,
                    expiryDateUtc = expiryDateUtc?.takeIf { it.isNotBlank() }
                )
            )
            inventoryDao.insertMovement(
                InventoryStockMovementEntity(
                    movementId = movementId,
                    farmId = farmId,
                    itemId = itemId,
                    lotId = lotId,
                    movementType = StockMovementType.GOODS_RECEIPT.name,
                    quantityDelta = quantity,
                    occurredAtUtc = now,
                    actorPersonId = actorPersonId,
                    referenceId = referenceId.trim(),
                    note = note.trim().ifBlank { "Goods receipt $lotCode" }
                )
            )
            coreDao.insertActivityLog(
                ActivityLogEntity(
                    activityId = "act-${UUID.randomUUID()}",
                    farmId = farmId,
                    actorPersonId = actorPersonId,
                    moduleName = "INVENTORY",
                    summary = "Received +$quantity into lot ${lotCode.trim()}",
                    occurredAtUtc = now
                )
            )
        }
        return lotId
    }

    suspend fun recordStockMovement(
        farmId: String,
        lotId: String,
        movementType: StockMovementType,
        absoluteQuantity: Double,
        actorPersonId: String,
        referenceId: String = "",
        note: String = "",
        idempotencyKey: String? = null
    ): String {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "recordStockMovement")
        require(absoluteQuantity.isFinite() && absoluteQuantity > 0.0) { "Movement quantity must be positive." }
        require(movementType != StockMovementType.REVERSAL_INBOUND) {
            "C-10: Reversal inbound movements must execute through reverseVaccinationUsage."
        }
        val lot = inventoryDao.getLot(farmId, lotId)
            ?: throw IllegalArgumentException("Inventory lot $lotId not found")
        val delta = when (movementType) {
            StockMovementType.GOODS_RECEIPT -> absoluteQuantity
            StockMovementType.CONSUMPTION,
            StockMovementType.VACCINATION_USAGE -> -absoluteQuantity
            StockMovementType.REVERSAL_INBOUND -> absoluteQuantity
        }

        return coreRepository.runIdempotent(farmId, idempotencyKey, "STOCK_MOVEMENT") {
            val now = Instant.now().toString()
            val movementId = "mov-${UUID.randomUUID()}"
            db.withTransaction {
                val currentBal = inventoryDao.getLotBalance(farmId, lotId)
                require(currentBal + delta >= -0.000001) {
                    "Insufficient lot balance ($currentBal) for movement delta ($delta)."
                }
                inventoryDao.insertMovement(
                    InventoryStockMovementEntity(
                        movementId = movementId,
                        farmId = farmId,
                        itemId = lot.itemId,
                        lotId = lotId,
                        movementType = movementType.name,
                        quantityDelta = delta,
                        occurredAtUtc = now,
                        actorPersonId = actorPersonId,
                        referenceId = referenceId.trim(),
                        note = note.trim()
                    )
                )
            }
            movementId
        }
    }

    suspend fun reverseVaccinationUsage(
        farmId: String,
        originalMovementId: String,
        reversedQuantity: Double,
        actorPersonId: String,
        approverPersonId: String,
        verifierPersonId: String,
        reason: String
    ) {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "reverseVaccinationUsage")
        val original = inventoryDao.getMovement(farmId, originalMovementId)
            ?: throw IllegalArgumentException("Original movement not found")
        val verifierMembership = coreDao.getMembership(farmId, verifierPersonId)
        val approverMembership = coreDao.getMembership(farmId, approverPersonId)

        require(verifierMembership != null && verifierMembership.isActive == 1) {
            "C-10: Verifier must be an active member of farm $farmId"
        }

        val approverRole = approverMembership?.let { runCatching { FarmRole.valueOf(it.role) }.getOrNull() }
        val alreadyReversed = inventoryDao.existsReversalForMovement(farmId, originalMovementId)

        GfmBusinessRules.validateStockReversal(
            actorPersonId = actorPersonId,
            approverPersonId = approverPersonId,
            verifierPersonId = verifierPersonId,
            approverRole = approverRole,
            approverActive = approverMembership?.isActive == 1,
            originalType = StockMovementType.valueOf(original.movementType),
            originalQuantityDelta = original.quantityDelta,
            reversedQuantity = reversedQuantity,
            alreadyReversed = alreadyReversed
        )

        val now = Instant.now().toString()
        val inboundMovementId = "mov-${UUID.randomUUID()}"
        val reversalId = "rev-${UUID.randomUUID()}"

        db.withTransaction {
            if (inventoryDao.existsReversalForMovement(farmId, originalMovementId)) {
                throw PolicyViolation.C10DuplicateReversalBlocked()
            }
            inventoryDao.insertMovement(
                InventoryStockMovementEntity(
                    movementId = inboundMovementId,
                    farmId = farmId,
                    itemId = original.itemId,
                    lotId = original.lotId,
                    movementType = StockMovementType.REVERSAL_INBOUND.name,
                    quantityDelta = reversedQuantity,
                    occurredAtUtc = now,
                    actorPersonId = actorPersonId,
                    referenceId = originalMovementId,
                    note = "C-10 Approved Reversal: $reason"
                )
            )
            inventoryDao.insertStockReversalRequest(
                StockReversalRequestEntity(
                    reversalId = reversalId,
                    farmId = farmId,
                    originalMovementId = originalMovementId,
                    reversedQuantity = reversedQuantity,
                    actorPersonId = actorPersonId,
                    approverPersonId = approverPersonId,
                    verifierPersonId = verifierPersonId,
                    inboundMovementId = inboundMovementId,
                    reason = reason.trim(),
                    createdAtUtc = now
                )
            )
            coreDao.insertAuditLog(
                AuditLogEntity(
                    auditId = "aud-${UUID.randomUUID()}",
                    farmId = farmId,
                    actorPersonId = actorPersonId,
                    entityType = "STOCK_REVERSAL_REQUEST",
                    entityId = reversalId,
                    action = "REVERSAL_INBOUND",
                    detailJson = "{\"originalMovementId\":\"$originalMovementId\",\"reversedQuantity\":$reversedQuantity}",
                    createdAtUtc = now
                )
            )
        }
    }

    suspend fun createFeedFormulation(
        farmId: String,
        name: String,
        targetStage: String,
        ingredientsSummary: String,
        actorPersonId: String
    ): String {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "createFeedFormulation")
        require(name.isNotBlank() && targetStage.isNotBlank()) { "Formulation name and target stage are required." }
        val id = "ff-${UUID.randomUUID()}"
        inventoryDao.insertFeedFormulation(
            FeedFormulationEntity(
                formulationId = id,
                farmId = farmId,
                name = name.trim(),
                targetStage = targetStage.trim(),
                ingredientsSummary = ingredientsSummary.trim()
            )
        )
        return id
    }

    suspend fun recordFeeding(
        farmId: String,
        formulationId: String,
        lotId: String,
        quantityFed: Double,
        fedByPersonId: String
    ) {
        coreRepository.requireActiveOperator(farmId, fedByPersonId, "recordFeeding")
        require(quantityFed.isFinite() && quantityFed > 0.0) { "Feeding quantity must be positive." }
        require(inventoryDao.getLot(farmId, lotId) != null) { "Feed lot $lotId not found" }
        val now = Instant.now().toString()
        inventoryDao.insertFeedingRecord(
            FeedingRecordEntity(
                feedingId = "fr-${UUID.randomUUID()}",
                farmId = farmId,
                formulationId = formulationId,
                lotId = lotId,
                quantityFed = quantityFed,
                fedAtUtc = now,
                fedByPersonId = fedByPersonId
            )
        )
        // Feeding is an observation only. Stock changes require the explicit issue action
        // recordStockMovement(); the append-only movement ledger remains the sole stock source.
    }

}



/** Exact decimal-to-integer conversion. Rejects fractions smaller than the declared base-unit scale. */
object V3StockUnits {
    fun toBaseUnits(quantity: BigDecimal, unitScale: Long): Long {
        require(unitScale > 0L) { "unitScale must be positive" }
        require(quantity.signum() >= 0) { "quantity cannot be negative" }
        return quantity.multiply(BigDecimal.valueOf(unitScale))
            .setScale(0, RoundingMode.UNNECESSARY)
            .longValueExact()
    }

    fun fromBaseUnits(quantityBaseUnits: Long, unitScale: Long): BigDecimal {
        require(unitScale > 0L) { "unitScale must be positive" }
        return BigDecimal.valueOf(quantityBaseUnits).divide(BigDecimal.valueOf(unitScale))
    }
}

// GFM v3 canonical repositories. These APIs write only to the additive v3 tables;
// legacy v2 Double-based inventory tables remain readable for migration/reconciliation.
data class V3C10ReversalCommand(
    val farmId: String,
    val originalMovementId: String,
    val requesterActorId: String,
    val approverActorId: String,
    val verifierActorId: String,
    val requestedQuantityBaseUnits: Long,
    val countedQuantityBaseUnits: Long,
    val conditionCode: String,
    val verifiedAtUtc: String,
    val verificationMethod: String,
    val evidenceReference: String,
    val reason: String,
    val idempotencyKey: String,
    val requesterReauthProof: String,
    val approverReauthProof: String,
    val verifierReauthProof: String
)

fun interface V3ActorReauthenticationVerifier {
    suspend fun verify(actorId: String, opaqueProof: String): Boolean
}

@Singleton
class GfmV3Repository @Inject constructor(
    private val db: GfmDatabase,
    private val dao: GfmV3Dao
) {
    suspend fun createActor(entity: V3LocalActorEntity) = db.withTransaction {
        require(entity.actorId.isNotBlank() && entity.displayName.isNotBlank())
        require(entity.isActive in 0..1)
        dao.insertActor(entity)
    }

    suspend fun grantRole(entity: V3ActorRoleGrantEntity) = db.withTransaction {
        require(dao.getActiveActor(entity.farmId, entity.actorId) != null)
        require(dao.getActiveActor(entity.farmId, entity.grantedByActorId) != null)
        require(entity.roleCode in setOf("FARM_OWNER","MANAGER","OPERATOR","PHYSICAL_VERIFIER","OBSERVER"))
        require(entity.authorizationScope in setOf("ANY","OWNER"))
        dao.insertRoleGrant(entity)
    }

    suspend fun appendBirdStatusEvent(entity: V3BirdStatusEventEntity) = db.withTransaction {
        require(dao.getActiveActor(entity.farmId, entity.recordedByActorId) != null)
        require(entity.statusCode in setOf("ACTIVE","SOLD","LOST","DECEASED","RETIRED","QUARANTINED"))
        require(entity.reason.isNotBlank())
        if (entity.statusCode == "DECEASED") {
            require(dao.hasRole(entity.farmId, entity.recordedByActorId, "FARM_OWNER")) {
                "DECEASED status requires Farm Owner authority"
            }
        }
        dao.insertStatusEvent(entity)
    }

    suspend fun openBirdCorrectionCase(entity: V3BirdCorrectionCaseEntity) = db.withTransaction {
        require(dao.getActiveActor(entity.farmId, entity.requestedByActorId) != null)
        require(entity.reason.isNotBlank() && entity.evidenceReference.isNotBlank())
        require(entity.sourceEventId != entity.reservedSuccessorEventId)
        require(dao.getStatusEvent(entity.farmId, entity.sourceEventId)?.birdId == entity.birdId)
        dao.insertCorrectionCase(entity)
    }

    suspend fun reviewBirdCorrection(
        farmId: String, caseId: String, reviewerActorId: String, decisionCode: String,
        reviewedAtUtc: String, reason: String, evidenceReference: String
    ) = db.withTransaction {
        val correction = requireNotNull(dao.getCorrectionCase(farmId, caseId)) { "C-07 case not found" }
        require(dao.getActiveActor(farmId, reviewerActorId) != null) { "C-07 reviewer inactive" }
        require(reviewerActorId != correction.requestedByActorId) { "C-07 author cannot self-review" }
        require(decisionCode in setOf("APPROVE","REJECT"))
        require(reason.isNotBlank() && evidenceReference.isNotBlank())
        val roleAllowed = dao.hasRole(farmId, reviewerActorId, "FARM_OWNER") ||
            dao.hasRole(farmId, reviewerActorId, "MANAGER")
        require(roleAllowed) { "C-07 reviewer role is not authorized" }
        if (decisionCode == "APPROVE" && correction.proposedStatus == "DECEASED") {
            require(dao.hasRole(farmId, reviewerActorId, "FARM_OWNER")) { "DECEASED correction requires Farm Owner review" }
        }
        val version = dao.currentCaseVersion(farmId, caseId)
        dao.insertCorrectionReview(V3BirdCorrectionReviewEntity(
            UUID.randomUUID().toString(), farmId, caseId, version, decisionCode,
            reviewerActorId, reviewedAtUtc, reason, evidenceReference
        ))
    }

    suspend fun resolveBirdCorrection(
        farmId: String, caseId: String, ownerActorId: String, occurredAtUtc: String,
        reason: String, evidenceReference: String
    ) = db.withTransaction {
        val correction = requireNotNull(dao.getCorrectionCase(farmId, caseId)) { "C-07 case not found" }
        require(dao.getActiveActor(farmId, ownerActorId) != null)
        require(ownerActorId != correction.requestedByActorId)
        require(dao.hasRole(farmId, ownerActorId, "FARM_OWNER")) { "C-07 terminal resolution requires Farm Owner" }
        val version = dao.currentCaseVersion(farmId, caseId)
        val review = dao.latestReview(farmId, caseId, version)
        require(review?.decisionCode == "APPROVE") { "C-07 requires a fresh approval for current case version" }
        require(review.reviewedByActorId != ownerActorId) { "C-07 reviewer and terminal owner must be distinct" }
        require(reason.isNotBlank() && evidenceReference.isNotBlank())
        dao.insertStatusEvent(V3BirdStatusEventEntity(
            correction.reservedSuccessorEventId, farmId, correction.birdId, correction.proposedStatus,
            occurredAtUtc, occurredAtUtc, ownerActorId, "C-07 approved successor: $reason"
        ))
        dao.insertCorrectionResolution(V3BirdCorrectionResolutionEntity(
            UUID.randomUUID().toString(), farmId, caseId, version, version, "RESOLVE",
            ownerActorId, occurredAtUtc, reason, evidenceReference
        ))
    }

    suspend fun reopenBirdCorrection(
        farmId: String, caseId: String, ownerActorId: String, occurredAtUtc: String,
        reason: String, evidenceReference: String
    ) = db.withTransaction {
        require(dao.getActiveActor(farmId, ownerActorId) != null)
        require(dao.hasRole(farmId, ownerActorId, "FARM_OWNER"))
        require(reason.isNotBlank() && evidenceReference.isNotBlank())
        val version = dao.currentCaseVersion(farmId, caseId)
        dao.insertCorrectionResolution(V3BirdCorrectionResolutionEntity(
            UUID.randomUUID().toString(), farmId, caseId, version, version + 1, "REOPEN",
            ownerActorId, occurredAtUtc, reason, evidenceReference
        ))
    }

    suspend fun createInventoryItem(entity: V3InventoryItemEntity) = db.withTransaction {
        require(entity.name.isNotBlank() && entity.baseUnitCode.isNotBlank())
        require(entity.unitScale > 0L && entity.isActive in 0..1)
        dao.insertInventoryItem(entity)
    }

    suspend fun createInventoryLot(entity: V3InventoryLotEntity) = db.withTransaction {
        require(entity.lotCode.isNotBlank())
        require(entity.qualityState in setOf("USABLE","DAMAGED","QUARANTINED","EXPIRED"))
        dao.insertInventoryLot(entity)
    }

    suspend fun appendStockMovement(entity: V3StockMovementEntity) = db.withTransaction {
        require(dao.getActiveActor(entity.farmId, entity.recordedByActorId) != null)
        require(entity.quantityDeltaBaseUnits != 0L)
        require(entity.idempotencyKey.isNotBlank())
        val positiveTypes = setOf("GOODS_RECEIPT","REVERSAL_INBOUND","ADJUSTMENT_IN")
        val negativeTypes = setOf("VACCINATION_USAGE","STOCK_ISSUE","ADJUSTMENT_OUT")
        require((entity.movementType in positiveTypes && entity.quantityDeltaBaseUnits > 0L) ||
            (entity.movementType in negativeTypes && entity.quantityDeltaBaseUnits < 0L)) {
            "Movement sign does not match movement type"
        }
        val currentBalance = if (entity.lotId != null) {
            dao.lotBalanceBaseUnits(entity.farmId, entity.lotId)
        } else {
            dao.itemBalanceBaseUnits(entity.farmId, entity.itemId)
        }
        require(entity.quantityDeltaBaseUnits >= 0L || currentBalance + entity.quantityDeltaBaseUnits >= 0L) {
            "Stock movement would create a negative usable balance"
        }
        dao.insertStockMovement(entity)
    }

    suspend fun postC10Reversal(
        command: V3C10ReversalCommand,
        reauthenticationVerifier: V3ActorReauthenticationVerifier
    ): V3StockReversalEntity = db.withTransaction {
        require(command.requesterActorId != command.approverActorId &&
            command.requesterActorId != command.verifierActorId &&
            command.approverActorId != command.verifierActorId) {
            "C-10 requires three distinct local actor identities; this does not prove three distinct humans"
        }
        require(command.requestedQuantityBaseUnits > 0L && command.requestedQuantityBaseUnits != Long.MIN_VALUE)
        require(command.countedQuantityBaseUnits >= command.requestedQuantityBaseUnits)
        require(command.conditionCode == "USABLE")
        require(command.verificationMethod.isNotBlank() && command.evidenceReference.isNotBlank() && command.reason.isNotBlank())
        require(command.idempotencyKey.isNotBlank())
        val payloadHash = sha256(listOf(command.farmId,command.originalMovementId,command.requesterActorId,
            command.approverActorId,command.verifierActorId,command.requestedQuantityBaseUnits.toString(),
            command.countedQuantityBaseUnits.toString(),command.conditionCode,command.verifiedAtUtc,
            command.verificationMethod,command.evidenceReference,command.reason).joinToString("|"))
        listOf(command.requesterActorId,command.approverActorId,command.verifierActorId).forEach { actorId ->
            require(dao.getActiveActor(command.farmId, actorId) != null) { "C-10 actor is inactive or outside this farm" }
        }
        require(reauthenticationVerifier.verify(command.requesterActorId, command.requesterReauthProof)) { "Requester re-authentication failed" }
        require(reauthenticationVerifier.verify(command.approverActorId, command.approverReauthProof)) { "Approver re-authentication failed" }
        require(reauthenticationVerifier.verify(command.verifierActorId, command.verifierReauthProof)) { "Verifier re-authentication failed" }
        dao.getReversalByIdempotencyKey(command.farmId, command.idempotencyKey)?.let { existing ->
            require(existing.payloadHash == payloadHash) { "C-10 idempotency key replayed with a different payload" }
            return@withTransaction existing
        }
        val ownerAuthority = dao.hasRole(command.farmId, command.approverActorId, "FARM_OWNER") ||
            dao.hasRole(command.farmId, command.approverActorId, "MANAGER", "OWNER")
        require(ownerAuthority) { "Approver must be Farm Owner or Manager with active Owner authorization" }
        require(dao.hasRole(command.farmId, command.verifierActorId, "PHYSICAL_VERIFIER")) { "Physical verifier role required" }
        val original = requireNotNull(dao.getStockMovement(command.farmId, command.originalMovementId))
        require(original.movementType == "VACCINATION_USAGE" && original.quantityDeltaBaseUnits < 0L)
        val lotId = requireNotNull(original.lotId) { "C-10 reversal requires original lot identity" }
        val lot = requireNotNull(dao.getInventoryLot(command.farmId, lotId))
        require(lot.qualityState == "USABLE")
        require(lot.expiryDate == null || lot.expiryDate >= command.verifiedAtUtc.take(10))
        val alreadyReversed = dao.reversedQuantity(command.farmId, original.movementId)
        val cumulativeReversal = Math.addExact(alreadyReversed, command.requestedQuantityBaseUnits)
        require(cumulativeReversal <= Math.negateExact(original.quantityDeltaBaseUnits)) {
            "C-10 cumulative reversal exceeds original usage"
        }
        val reversalId = UUID.randomUUID().toString()
        val inboundId = UUID.randomUUID().toString()
        dao.insertStockMovement(V3StockMovementEntity(
            inboundId, command.farmId, original.itemId, lotId, "REVERSAL_INBOUND",
            command.requestedQuantityBaseUnits, command.verifiedAtUtc, command.verifierActorId,
            "STOCK_REVERSAL", reversalId, "c10:$reversalId"
        ))
        val reversal = V3StockReversalEntity(
            reversalId, command.farmId, original.movementId, inboundId, command.requesterActorId,
            command.approverActorId, command.verifierActorId, command.requestedQuantityBaseUnits,
            command.countedQuantityBaseUnits, command.conditionCode, command.verifiedAtUtc,
            command.verificationMethod, command.evidenceReference, command.reason,
            command.verifiedAtUtc, command.idempotencyKey, payloadHash
        )
        dao.insertStockReversal(reversal)
        reversal
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
