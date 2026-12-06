package com.dean.gamefowlmanager.data.repository

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext

import androidx.room.withTransaction
import com.dean.gamefowlmanager.data.local.*
import com.dean.gamefowlmanager.domain.policy.*
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.math.MathContext
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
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

    internal fun requireCurrentSessionActor(farmId: String, personId: String) {
        val activeSession = sessionManager.session.value
        require(activeSession.farmId == farmId && activeSession.personId == personId) {
            "C-10 initiator must match the current active farm/operator session."
        }
    }

    internal suspend fun requireActiveMembership(
        farmId: String,
        personId: String,
        actionName: String
    ): FarmPersonLinkEntity {
        require(personId.isNotBlank()) { "RBAC violation: $actionName requires a membership ID." }
        val membership = coreDao.getMembership(farmId, personId)
            ?: throw IllegalArgumentException("RBAC violation: $actionName requires farm membership.")
        require(membership.isActive == 1) {
            "RBAC violation: $actionName requires an active farm member."
        }
        return membership
    }

    internal suspend fun requireActiveOperator(
        farmId: String,
        personId: String,
        actionName: String
    ): FarmPersonLinkEntity {
        require(personId.isNotBlank()) { "RBAC violation: $actionName requires an active operator ID." }
        val activeSession = sessionManager.session.value
        require(activeSession.farmId == farmId && activeSession.personId == personId) {
            "RBAC violation: $actionName must be performed by the explicitly selected active farm operator."
        }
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
            // C-07 successor event is created atomically by the Room v3 database trigger.
            // Keep the repository as the single case-review transaction coordinator.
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
            val cycle = hatchDao.getCycle(farmId, cycleId)
                ?: throw IllegalArgumentException("Incubation cycle not found in active farm.")
            require(cycle.status == "ACTIVE") {
                "Egg lots can only be assigned to an ACTIVE incubation cycle."
            }
            require(hatchDao.assignedQuantityForLot(farmId, sourceLotId) + quantitySet.toLong() <= lot.eggCount.toLong()) { "Aggregate assignments cannot exceed the source lot count." }
            hatchDao.insertAssignment(IncubationAssignmentEntity(id, farmId, cycleId, sourceLotId, quantitySet, Instant.now().toString()))
        }
        return id
    }
    suspend fun recordAggregateOutcome(
        farmId: String, assignmentId: String, hatched: Int, failed: Int, infertile: Int, unknown: Int, note: String, actorPersonId: String
    ): String {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "recordAggregateOutcome")
        require(listOf(hatched, failed, infertile, unknown).all { it >= 0 }) { "Outcome counts must be non-negative." }
        require(listOf(hatched, failed, infertile, unknown).any { it > 0 }) { "At least one outcome count is required." }
        val id = "ho-${UUID.randomUUID()}"
        db.withTransaction {
            val assignment = hatchDao.getAssignment(farmId, assignmentId)
                ?: throw IllegalArgumentException("Assignment not found in active farm.")
            val cycle = hatchDao.getCycle(farmId, assignment.cycleId)
                ?: throw IllegalArgumentException("Incubation cycle not found in active farm.")
            require(cycle.status != "ABORTED") {
                "Hatch policy guard: Cannot record an outcome against an ABORTED incubation cycle."
            }
            require(note.trim().length <= 500) { "Hatch outcome note is too long." }
            val total = listOf(hatched, failed, infertile, unknown).sumOf { it.toLong() }
            val alreadyRecorded = hatchDao.cumulativeOutcomeQuantity(farmId, assignmentId)
            require(alreadyRecorded + total <= assignment.quantitySet.toLong()) {
                "Cumulative outcomes cannot exceed quantity_set."
            }
            val now = Instant.now().toString()
            hatchDao.insertOutcome(
                HatchOutcomeEntity(id, farmId, assignmentId, hatched, failed, infertile, unknown, now, note.trim())
            )
            coreDao.insertAuditLog(
                AuditLogEntity(
                    auditId = "aud-${UUID.randomUUID()}",
                    farmId = farmId,
                    actorPersonId = actorPersonId,
                    entityType = "INCUBATION_ASSIGNMENT",
                    entityId = assignmentId,
                    action = "RECORD_AGGREGATE_HATCH_OUTCOME",
                    detailJson = "{\\"hatched\\":$hatched,\\"failed\\":$failed,\\"infertile\\":$infertile,\\"unknown\\":$unknown}",
                    createdAtUtc = now
                )
            )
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
    /** Legacy writer disabled in schema v5; historical rows remain preserved and read-only. */
    @Deprecated("Use aggregate incubation assignment and outcome workflow")
    suspend fun recordHatchBatchWithCohort(
        farmId: String, cycleId: String, eggsSet: Int, chicksHatched: Int,
        unhatchedCount: Int, cohortLabel: String, actorPersonId: String,
        idempotencyKey: String? = null
    ): String {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "recordHatchBatchWithCohort")
        throw IllegalStateException("Legacy hatch_batch creation is disabled. Record outcomes against an incubation assignment.")
    }

    @Deprecated("Use assignment-scoped chick mortality")
    suspend fun recordCohortCountDelta(
        farmId: String, cohortId: String, eventType: String, deltaCount: Int,
        note: String, actorPersonId: String
    ) {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "recordCohortCountDelta")
        throw IllegalStateException("Legacy chick cohort writes are disabled. Use the canonical incubation assignment.")
    }

    suspend fun identifyChickAsBird(
        farmId: String,
        assignmentId: String,
        wingBand: String,
        callName: String,
        sex: String,
        recordedByPersonId: String,
        idempotencyKey: String,
        notes: String = ""
    ): String {
        coreRepository.requireActiveOperator(farmId, recordedByPersonId, "identifyChickAsBird")
        val cleanBand = wingBand.trim()
        val cleanName = callName.trim()
        val cleanNotes = notes.trim()
        require(cleanBand.isNotEmpty() && cleanName.isNotEmpty()) {
            "Wing band and call name are required when identifying a chick."
        }
        require(sex in setOf("MALE", "FEMALE", "UNKNOWN")) { "Sex must be MALE, FEMALE or UNKNOWN." }
        require(idempotencyKey.isNotBlank() && idempotencyKey.length <= 128) { "A valid identification idempotency key is required." }
        require(cleanBand.length <= 64 && cleanName.length <= 100 && cleanNotes.length <= 1000) {
            "Bird identification details exceed the supported length."
        }
        val canonicalPayload = listOf("INDIVIDUAL_IDENTIFICATION", farmId, assignmentId, cleanBand, cleanName, sex, cleanNotes, recordedByPersonId)
            .joinToString("") { value -> "${value.length}:$value" }
        val payloadHash = MessageDigest.getInstance("SHA-256").digest(
            canonicalPayload.toByteArray(StandardCharsets.UTF_8)
        ).joinToString("") { "%02x".format(it) }

        return db.withTransaction {
            hatchDao.getBirdHatchSourceLinkByIdempotencyKey(farmId, idempotencyKey.trim())?.let { prior ->
                require(prior.payloadHash == payloadHash) {
                    "Identification idempotency key was already used with different Bird details."
                }
                return@withTransaction prior.birdId
            }
            val assignment = hatchDao.getAssignment(farmId, assignmentId)
                ?: throw IllegalArgumentException("Incubation assignment not found in active farm.")
            val cycle = hatchDao.getCycle(farmId, assignment.cycleId)
                ?: throw IllegalArgumentException("Incubation cycle not found in active farm.")
            require(cycle.status != "ABORTED") { "Cannot identify chicks from an ABORTED incubation cycle." }
            require(hatchDao.getAssignmentAvailableChicks(farmId, assignmentId) > 0L) {
                "No unidentified hatched chicks remain for this assignment."
            }

            val now = Instant.now().toString()
            val birdId = "bird-${UUID.randomUUID()}"
            birdDao.insertBird(
                BirdEntity(
                    birdId = birdId,
                    farmId = farmId,
                    wingBand = cleanBand,
                    callName = cleanName,
                    sex = sex,
                    notes = cleanNotes,
                    createdAtUtc = now
                )
            )
            birdDao.insertStatusEvent(
                BirdStatusEventEntity(
                    eventId = "bse-${UUID.randomUUID()}",
                    farmId = farmId,
                    birdId = birdId,
                    status = BirdStatus.ACTIVE.name,
                    effectiveAtUtc = now,
                    recordedByPersonId = recordedByPersonId,
                    reason = "Individually identified from incubation assignment $assignmentId"
                )
            )
            hatchDao.insertBirdHatchSourceLink(
                BirdHatchSourceLinkEntity(
                    linkId = "bhsl-${UUID.randomUUID()}",
                    farmId = farmId,
                    birdId = birdId,
                    assignmentId = assignmentId,
                    idempotencyKey = idempotencyKey.trim(),
                    payloadHash = payloadHash,
                    recordedByPersonId = recordedByPersonId,
                    linkedAtUtc = now
                )
            )
            hatchDao.insertHatchChickEvent(
                HatchChickEventEntity(
                    eventId = "hce-${UUID.randomUUID()}",
                    farmId = farmId,
                    assignmentId = assignmentId,
                    eventType = "INDIVIDUAL_IDENTIFICATION",
                    deltaCount = -1,
                    birdId = birdId,
                    idempotencyKey = idempotencyKey.trim(),
                    payloadHash = payloadHash,
                    occurredAtUtc = now,
                    recordedByPersonId = recordedByPersonId,
                    note = "Identified $cleanBand ($cleanName)"
                )
            )
            coreDao.insertAuditLog(
                AuditLogEntity(
                    auditId = "aud-${UUID.randomUUID()}",
                    farmId = farmId,
                    actorPersonId = recordedByPersonId,
                    entityType = "INCUBATION_ASSIGNMENT",
                    entityId = assignmentId,
                    action = "IDENTIFY_HATCHED_CHICK_AS_BIRD",
                    detailJson = JSONObject().put("birdId", birdId).put("wingBand", cleanBand).toString(),
                    createdAtUtc = now
                )
            )
            birdId
        }
    }

    suspend fun recordChickMortality(
        farmId: String,
        assignmentId: String,
        count: Int,
        note: String,
        actorPersonId: String,
        idempotencyKey: String
    ) {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "recordChickMortality")
        require(count > 0) { "Mortality count must be positive." }
        val cleanNote = note.trim()
        require(cleanNote.length in 3..500) { "Mortality observation must be 3 to 500 characters." }
        require(idempotencyKey.isNotBlank() && idempotencyKey.length <= 128) { "A valid mortality idempotency key is required." }
        val canonicalPayload = listOf("MORTALITY", farmId, assignmentId, count.toString(), cleanNote, actorPersonId)
            .joinToString("") { value -> "${value.length}:$value" }
        val payloadHash = MessageDigest.getInstance("SHA-256").digest(
            canonicalPayload.toByteArray(StandardCharsets.UTF_8)
        ).joinToString("") { "%02x".format(it) }
        db.withTransaction {
            hatchDao.getHatchChickEventByIdempotencyKey(farmId, idempotencyKey.trim())?.let { prior ->
                require(prior.payloadHash == payloadHash) {
                    "Mortality idempotency key was already used with a different payload."
                }
                return@withTransaction
            }
            val assignment = hatchDao.getAssignment(farmId, assignmentId)
                ?: throw IllegalArgumentException("Incubation assignment not found in active farm.")
            val cycle = hatchDao.getCycle(farmId, assignment.cycleId)
                ?: throw IllegalArgumentException("Incubation cycle not found in active farm.")
            require(cycle.status != "ABORTED") { "Cannot record chick mortality against an ABORTED cycle." }
            require(count.toLong() <= hatchDao.getAssignmentAvailableChicks(farmId, assignmentId)) {
                "Mortality count exceeds unidentified hatched chicks remaining."
            }
            val now = Instant.now().toString()
            hatchDao.insertHatchChickEvent(
                HatchChickEventEntity(
                    eventId = "hce-${UUID.randomUUID()}",
                    farmId = farmId,
                    assignmentId = assignmentId,
                    eventType = "MORTALITY",
                    deltaCount = -count,
                    birdId = null,
                    idempotencyKey = idempotencyKey.trim(),
                    payloadHash = payloadHash,
                    occurredAtUtc = now,
                    recordedByPersonId = actorPersonId,
                    note = cleanNote
                )
            )
            coreDao.insertAuditLog(
                AuditLogEntity(
                    auditId = "aud-${UUID.randomUUID()}",
                    farmId = farmId,
                    actorPersonId = actorPersonId,
                    entityType = "INCUBATION_ASSIGNMENT",
                    entityId = assignmentId,
                    action = "RECORD_CHICK_MORTALITY",
                    detailJson = "{\\"count\\":$count}",
                    createdAtUtc = now
                )
            )
        }
    }

    fun observeHatchChickEvents(farmId: String) = hatchDao.observeHatchChickEvents(farmId)
    fun observeBirdHatchSourceLinks(farmId: String) = hatchDao.observeBirdHatchSourceLinks(farmId)
    suspend fun getAssignmentAvailableChicks(farmId: String, assignmentId: String) =
        hatchDao.getAssignmentAvailableChicks(farmId, assignmentId)


}

@Singleton
class HealthRepository @Inject constructor(
    private val db: GfmDatabase,
    private val healthDao: HealthDao,
    private val coreDao: CoreDao,
    private val coreRepository: CoreRepository,
    private val hatchDao: HatchDao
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
        cohortId: String?,
        assignmentId: String?
    ): String {
        val existing = when (subjectType) {
            "BIRD" -> {
                require(!birdId.isNullOrBlank()) { "Bird ID is required for BIRD health subject." }
                healthDao.getHealthSubjectByBird(farmId, birdId)
            }
            "CHICK_COHORT" -> {
                require(!cohortId.isNullOrBlank()) { "Cohort ID is required for legacy CHICK_COHORT health subject." }
                healthDao.getHealthSubjectByCohort(farmId, cohortId)
            }
            "HATCH_ASSIGNMENT" -> {
                require(!assignmentId.isNullOrBlank()) { "Incubation assignment ID is required for HATCH_ASSIGNMENT health subject." }
                requireNotNull(hatchDao.getAssignment(farmId, assignmentId)) { "Incubation assignment not found in active farm." }
                require(hatchDao.getAssignmentAvailableChicks(farmId, assignmentId) > 0L) {
                    "No unidentified hatched chicks remain for this health subject."
                }
                healthDao.getHealthSubjectByAssignment(farmId, assignmentId)
            }
            else -> throw IllegalArgumentException("Unsupported health subject type: $subjectType")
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
                assignmentId = if (subjectType == "HATCH_ASSIGNMENT") assignmentId else null,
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
        assignmentId: String?,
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
            val subjectId = getOrCreateSubject(farmId, subjectType, birdId, cohortId, assignmentId)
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
        assignmentId: String?,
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
            val subjectId = getOrCreateSubject(farmId, subjectType, birdId, cohortId, assignmentId)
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

    @Suppress("UNUSED_PARAMETER")
    suspend fun reverseVaccinationUsage(
        farmId: String,
        originalMovementId: String,
        reversedQuantity: Double,
        actorPersonId: String,
        approverPersonId: String,
        verifierPersonId: String,
        reason: String
    ) {
        throw PolicyViolation.C10PhysicalVerificationUnavailable()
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


/** Exact decimal conversion: fractional quantities not representable at unitScale are rejected. */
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
        return BigDecimal.valueOf(quantityBaseUnits).divide(BigDecimal.valueOf(unitScale), MathContext.DECIMAL128)
    }
}


data class V3StockReversalCommand(
    val farmId: String,
    val originalMovementId: String,
    val reversedQuantity: BigDecimal,
    val physicalCount: BigDecimal,
    val physicalCondition: String,
    val inspectionMethod: String,
    val inspectedAtUtc: String,
    val evidenceReference: String,
    val evidenceSha256: String,
    val evidenceMimeType: String,
    val actorPersonId: String,
    val approverPersonId: String,
    val verifierPersonId: String,
    val reason: String,
    val idempotencyKey: String
)

data class V3StockMovementCommand(
    val farmId: String,
    val itemId: String,
    val lotId: String?,
    val movementType: String,
    val quantity: BigDecimal,
    val occurredAtUtc: String,
    val recordedByPersonId: String,
    val sourceType: String,
    val sourceId: String,
    val idempotencyKey: String
)

/**
 * New stock writes use this integer ledger only. Legacy Double-based stock
 * tables are retained for historical reads and are not silently converted.
 */
@Singleton
class V3StockRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: GfmDatabase,
    private val dao: V3StockDao,
    private val coreDao: CoreDao,
    private val coreRepository: CoreRepository
) {
    fun observeItems(farmId: String): Flow<List<V3InventoryItemEntity>> = dao.observeItems(farmId)

    fun observeLots(farmId: String): Flow<List<V3InventoryLotEntity>> = dao.observeLots(farmId)

    suspend fun createItem(
        farmId: String, actorPersonId: String, name: String,
        categoryCode: String, baseUnitCode: String, unitScale: Long
    ): String = db.withTransaction {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "createV3InventoryItem")
        require(name.isNotBlank() && categoryCode.isNotBlank() && baseUnitCode.isNotBlank() && unitScale > 0L)
        val id = UUID.randomUUID().toString()
        dao.insertItem(V3InventoryItemEntity(id, farmId, name.trim(), categoryCode, baseUnitCode, unitScale, 1))
        id
    }

    suspend fun createLot(
        farmId: String, actorPersonId: String, itemId: String,
        lotCode: String, expiryDate: String?, qualityState: String = "USABLE"
    ): String = db.withTransaction {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "createV3InventoryLot")
        require(dao.getActiveItem(farmId, itemId) != null) { "Inventory item not found" }
        require(lotCode.isNotBlank())
        expiryDate?.let { LocalDate.parse(it) }
        require(qualityState in setOf("USABLE","DAMAGED","QUARANTINED","EXPIRED"))
        val id = UUID.randomUUID().toString()
        dao.insertLot(V3InventoryLotEntity(id, farmId, itemId, lotCode.trim(), expiryDate, qualityState))
        id
    }

    suspend fun recordMovement(command: V3StockMovementCommand): V3StockMovementEntity = db.withTransaction {
        coreRepository.requireActiveOperator(command.farmId, command.recordedByPersonId, "recordV3StockMovement")
        require(command.idempotencyKey.isNotBlank() && command.sourceType.isNotBlank() && command.sourceId.isNotBlank())
        Instant.parse(command.occurredAtUtc)
        val item = requireNotNull(dao.getActiveItem(command.farmId, command.itemId)) { "Active inventory item not found" }
        require(command.quantity.signum() > 0) { "Stock quantity must be positive" }
        val baseUnits = V3StockUnits.toBaseUnits(command.quantity, item.unitScale)
        require(baseUnits > 0L) { "Stock quantity rounds to zero base units" }
        val inbound = setOf("GOODS_RECEIPT","ADJUSTMENT_IN")
        val outbound = setOf("STOCK_ISSUE","VACCINATION_USAGE","ADJUSTMENT_OUT")
        require(command.movementType in inbound + outbound) {
            "Unsupported stock movement; C-10 REVERSAL_INBOUND remains disabled in v3"
        }
        val delta = if (command.movementType in inbound) baseUnits else -baseUnits
        val payloadHash = digest(listOf(command.farmId,command.itemId,command.lotId.orEmpty(),
            command.movementType,baseUnits.toString(),command.occurredAtUtc,
            command.recordedByPersonId,command.sourceType,command.sourceId).joinToString("|"))
        dao.getByIdempotencyKey(command.farmId, command.idempotencyKey)?.let { existing ->
            require(existing.payloadHash == payloadHash) {
                "Idempotency key was already used with a different stock movement payload"
            }
            return@withTransaction existing
        }
        if (command.lotId != null) {
            val lot = requireNotNull(dao.getLot(command.farmId, command.lotId)) { "Inventory lot not found" }
            require(lot.itemId == command.itemId) { "Lot belongs to a different item" }
            if (delta < 0L) {
                require(lot.qualityState == "USABLE") { "Damaged, quarantined or expired lots cannot be issued" }
                require(lot.expiryDate == null || lot.expiryDate >= command.occurredAtUtc.take(10)) {
                    "Expired lot cannot be issued"
                }
                require(Math.addExact(dao.getLotBalance(command.farmId, command.lotId), delta) >= 0L) {
                    "Insufficient lot balance"
                }
            }
        } else if (delta < 0L) {
            require(Math.addExact(dao.getItemBalance(command.farmId, command.itemId), delta) >= 0L) {
                "Insufficient item balance"
            }
        }
        val movement = V3StockMovementEntity(
            UUID.randomUUID().toString(), command.farmId, command.itemId, command.lotId,
            command.movementType, delta, command.occurredAtUtc, command.recordedByPersonId,
            command.sourceType, command.sourceId, command.idempotencyKey, payloadHash
        )
        dao.insertMovement(movement)
        movement
    }


    fun observeReversalCases(farmId: String): Flow<List<V3StockReversalCaseEntity>> =
        dao.observeReversalCases(farmId)

    /**
     * Reconcile an eligible outbound movement against an independently recorded physical count.
     * Three separate active membership accounts and an owner/manager approval are required.
     * This is account-level separation; the offline app cannot biometrically prove three humans.
     */
    /**
     * Explicit feed issue action. Feeding observations never call this method;
     * the operator must separately confirm the actual quantity issued.
     */
    suspend fun issueFeedConsumption(
        farmId: String,
        itemId: String,
        lotId: String,
        quantity: BigDecimal,
        actorPersonId: String,
        feedingReference: String,
        idempotencyKey: String
    ): V3StockMovementEntity = db.withTransaction {
        coreRepository.requireActiveOperator(farmId, actorPersonId, "issueFeedConsumption")
        val reference = feedingReference.trim()
        val key = idempotencyKey.trim()
        require(reference.isNotBlank()) { "Feeding reference is required." }
        require(key.isNotBlank()) { "Idempotency key is required." }
        val item = requireNotNull(dao.getActiveItem(farmId, itemId)) { "Active feed item not found." }
        require(item.categoryCode.equals("FEED", ignoreCase = true)) {
            "Only inventory items categorized as FEED can be issued through feeding."
        }
        val lot = requireNotNull(dao.getLot(farmId, lotId)) { "Feed lot not found." }
        require(lot.itemId == itemId) { "Selected feed lot belongs to another item." }
        val baseUnits = V3StockUnits.toBaseUnits(quantity, item.unitScale)
        require(baseUnits > 0L) { "Feed issue quantity must be positive at the item's configured precision." }

        // The timestamp is generated only for a new movement. A retry with the same
        // business payload returns the original movement instead of hashing a new time.
        dao.getByIdempotencyKey(farmId, key)?.let { prior ->
            require(
                prior.itemId == itemId &&
                    prior.lotId == lotId &&
                    prior.movementType == "STOCK_ISSUE" &&
                    prior.quantityDeltaBaseUnits == -baseUnits &&
                    prior.recordedByPersonId == actorPersonId &&
                    prior.sourceType == "FEEDING" &&
                    prior.sourceId == reference
            ) {
                "Feed issue idempotency key was already used for a different payload."
            }
            return@withTransaction prior
        }

        val movement = recordMovement(
            V3StockMovementCommand(
                farmId = farmId,
                itemId = itemId,
                lotId = lotId,
                movementType = "STOCK_ISSUE",
                quantity = quantity,
                occurredAtUtc = Instant.now().toString(),
                recordedByPersonId = actorPersonId,
                sourceType = "FEEDING",
                sourceId = reference,
                idempotencyKey = key
            )
        )
        coreDao.insertAuditLog(
            AuditLogEntity(
                auditId = "aud-${UUID.randomUUID()}",
                farmId = farmId,
                actorPersonId = actorPersonId,
                entityType = "V3_STOCK_MOVEMENT",
                entityId = movement.movementId,
                action = "FEED_CONSUMPTION_ISSUED",
                detailJson = """{"itemId":"$itemId","lotId":"$lotId","quantityBaseUnits":${movement.quantityDeltaBaseUnits}}""",
                createdAtUtc = movement.occurredAtUtc
            )
        )
        movement
    }

    suspend fun reverseMovement(command: V3StockReversalCommand): V3StockReversalCaseEntity = db.withTransaction {
        throw IllegalStateException("V3 stock reversal is disabled pending explicit product-owner approval of independent actor verification and re-authentication.")
        @Suppress("UNREACHABLE_CODE")
        val idempotencyKey = command.idempotencyKey.trim()
        val reason = command.reason.trim()
        val evidenceUri = command.evidenceReference.trim()
        val evidenceMimeType = command.evidenceMimeType.trim()
        val providedEvidenceHash = command.evidenceSha256.trim()
        val inspectionMethod = command.inspectionMethod.trim()
        val physicalCondition = command.physicalCondition.trim()

        coreRepository.requireCurrentSessionActor(command.farmId, command.actorPersonId)
        require(command.actorPersonId != command.approverPersonId &&
            command.actorPersonId != command.verifierPersonId &&
            command.approverPersonId != command.verifierPersonId) {
            throw PolicyViolation.C10ThreePersonSeparationRequired()
        }
        val actor = coreRepository.requireActiveOperator(command.farmId, command.actorPersonId, "C10 reversal initiator")
        val verifier = coreRepository.requireActiveMembership(command.farmId, command.verifierPersonId, "C10 physical verifier")
        val approver = coreRepository.getMembership(command.farmId, command.approverPersonId)
            ?: throw PolicyViolation.C10UnauthorizedApprover()
        val approverRole = runCatching { FarmRole.valueOf(approver.role) }.getOrNull()
        if (approver.isActive != 1 || approverRole !in setOf(FarmRole.FARM_OWNER, FarmRole.MANAGER)) {
            throw PolicyViolation.C10UnauthorizedApprover()
        }
        require(actor.isActive == 1 && verifier.isActive == 1)
        require(idempotencyKey.isNotBlank()) { "C-10 idempotency key is required" }
        require(reason.length >= 8) { "C-10 reversal reason must contain at least 8 characters" }
        require(evidenceUri.startsWith("content://")) { "C-10 evidence must be attached from a persisted document URI" }
        require(evidenceMimeType.isNotBlank()) { "C-10 evidence MIME type is required" }
        require(providedEvidenceHash.matches(Regex("^[0-9a-fA-F]{64}$"))) {
            "C-10 evidence SHA-256 must be 64 hexadecimal characters"
        }
        val actualEvidenceHash = hashPersistedEvidence(evidenceUri)
        require(actualEvidenceHash.equals(providedEvidenceHash, ignoreCase = true)) {
            "C-10 evidence file hash does not match the selected attachment bytes"
        }
        val actualMimeType = context.contentResolver.getType(Uri.parse(evidenceUri))
        require(actualMimeType == null || actualMimeType == evidenceMimeType) {
            "C-10 evidence MIME type does not match the selected attachment"
        }
        require(inspectionMethod in setOf("PHYSICAL_COUNT", "WEIGH_SCALE", "SEALED_PACKAGE_COUNT", "OTHER")) {
            "C-10 inspection method is invalid"
        }
        require(physicalCondition in setOf("USABLE", "DAMAGED", "QUARANTINED", "EXPIRED")) {
            "C-10 physical condition is invalid"
        }
        val inspectedAt = Instant.parse(command.inspectedAtUtc.trim())
        require(!inspectedAt.isAfter(Instant.now().plusSeconds(300))) { "C-10 inspection time cannot be in the future" }

        val original = requireNotNull(dao.getMovement(command.farmId, command.originalMovementId.trim())) {
            "C-10 original stock movement was not found"
        }
        require(original.quantityDeltaBaseUnits < 0L &&
            original.movementType in setOf("STOCK_ISSUE", "VACCINATION_USAGE", "ADJUSTMENT_OUT")) {
            throw PolicyViolation.C10ReversalCapOrTypeViolation()
        }
        val lotId = requireNotNull(original.lotId) {
            "C-10 physical reconciliation requires an original movement tied to a specific stock lot"
        }
        val lot = requireNotNull(dao.getLot(command.farmId, lotId)) { "C-10 stock lot was not found" }
        require(lot.itemId == original.itemId) { "C-10 original movement and lot item do not match" }
        val expectedLotCondition = if (lot.expiryDate != null && lot.expiryDate < inspectedAt.toString().take(10)) {
            "EXPIRED"
        } else {
            lot.qualityState
        }
        require(physicalCondition == expectedLotCondition) {
            "C-10 returned stock condition must match the original lot quality ($expectedLotCondition); do not mix conditions in one lot"
        }
        val item = requireNotNull(dao.getActiveItem(command.farmId, original.itemId)) {
            "C-10 inventory item is not active"
        }

        val reversedBase = V3StockUnits.toBaseUnits(command.reversedQuantity, item.unitScale)
        val physicalBase = V3StockUnits.toBaseUnits(command.physicalCount, item.unitScale)
        require(reversedBase > 0L) { "C-10 reversal quantity must be positive" }
        require(physicalBase >= 0L) { "C-10 physical count cannot be negative" }

        dao.getReversalByIdempotencyKey(command.farmId, idempotencyKey)?.let { existing ->
            require(existing.originalMovementId == original.movementId &&
                existing.reversedQuantityBaseUnits == reversedBase &&
                existing.physicalCountBaseUnits == physicalBase &&
                existing.physicalCondition == physicalCondition &&
                existing.inspectionMethod == inspectionMethod &&
                existing.inspectedAtUtc == inspectedAt.toString() &&
                existing.evidenceReference == evidenceUri &&
                existing.evidenceSha256.equals(providedEvidenceHash, ignoreCase = true) &&
                existing.evidenceMimeType == evidenceMimeType &&
                existing.reason == reason &&
                existing.actorPersonId == command.actorPersonId &&
                existing.approverPersonId == command.approverPersonId &&
                existing.verifierPersonId == command.verifierPersonId) {
                "C-10 idempotency key was already used for a different reversal payload"
            }
            return@withTransaction existing
        }

        val alreadyReversed = dao.getReversedBaseUnits(command.farmId, original.movementId)
        val remaining = Math.subtractExact(Math.negateExact(original.quantityDeltaBaseUnits), alreadyReversed)
        require(reversedBase <= remaining && remaining > 0L) {
            throw PolicyViolation.C10ReversalCapOrTypeViolation()
        }
        val currentPhysicalLedgerBalance = dao.getLotBalance(command.farmId, lotId)
        require(physicalBase == Math.addExact(currentPhysicalLedgerBalance, reversedBase)) {
            "C-10 physical count must equal current lot ledger balance plus the proposed reversal quantity"
        }

        val now = Instant.now().toString()
        val reversalId = "c10-${UUID.randomUUID()}"
        val inboundMovementId = "c10m-${UUID.randomUUID()}"
        val evidenceHash = providedEvidenceHash.lowercase()
        val movementPayload = listOf(
            command.farmId, original.itemId, lotId, "C10_REVERSAL_INBOUND",
            reversedBase.toString(), now, command.actorPersonId, "C10_REVERSAL", reversalId
        ).joinToString("|")
        val movementPayloadHash = digest(movementPayload)
        val case = V3StockReversalCaseEntity(
            reversalId = reversalId,
            farmId = command.farmId,
            originalMovementId = original.movementId,
            inboundMovementId = inboundMovementId,
            movementPayloadHash = movementPayloadHash,
            itemId = original.itemId,
            lotId = lotId,
            reversedQuantityBaseUnits = reversedBase,
            physicalCountBaseUnits = physicalBase,
            physicalCondition = physicalCondition,
            inspectionMethod = inspectionMethod,
            inspectedAtUtc = inspectedAt.toString(),
            evidenceReference = evidenceUri,
            evidenceSha256 = evidenceHash,
            evidenceMimeType = evidenceMimeType,
            actorPersonId = command.actorPersonId,
            approverPersonId = command.approverPersonId,
            verifierPersonId = command.verifierPersonId,
            reason = reason,
            idempotencyKey = idempotencyKey,
            createdAtUtc = now
        )
        coreDao.insertAttachment(
            AttachmentEntity(
                attachmentId = "att-${UUID.randomUUID()}",
                farmId = command.farmId,
                entityType = "STOCK_REVERSAL",
                entityId = reversalId,
                localUri = evidenceUri,
                sha256Hex = evidenceHash,
                mimeType = evidenceMimeType,
                createdAtUtc = now
            )
        )
        dao.insertReversalCase(case)
        dao.updateLotQuality(command.farmId, lotId, physicalCondition)
        // The database AFTER INSERT trigger creates the paired inbound movement atomically.
        requireNotNull(dao.getMovement(command.farmId, inboundMovementId)) { "C-10 paired inbound movement was not created" }
        coreDao.insertAuditLog(
            AuditLogEntity(
                auditId = "aud-${UUID.randomUUID()}",
                farmId = command.farmId,
                actorPersonId = command.actorPersonId,
                entityType = "V3_STOCK_REVERSAL",
                entityId = reversalId,
                action = "C10_PHYSICAL_REVERSAL_COMMITTED",
                detailJson = "original=${original.movementId}; inbound=$inboundMovementId; baseUnits=$reversedBase; physicalCount=$physicalBase; approver=${command.approverPersonId}; verifier=${command.verifierPersonId}; evidenceSha256=$evidenceHash",
                createdAtUtc = now
            )
        )
        case
    }

    fun observeMovements(farmId: String): Flow<List<V3StockMovementEntity>> = dao.observeMovements(farmId)

    suspend fun getItemBalanceBaseUnits(farmId: String, itemId: String): Long =
        dao.getItemBalance(farmId, itemId)

    private fun hashPersistedEvidence(uriString: String): String {
        val uri = Uri.parse(uriString)
        require(uri.scheme == "content") { "C-10 evidence URI must use persisted content access" }
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalArgumentException("C-10 evidence attachment cannot be reopened")
        val digest = MessageDigest.getInstance("SHA-256")
        input.use { stream ->
            val buffer = ByteArray(8192)
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun digest(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
