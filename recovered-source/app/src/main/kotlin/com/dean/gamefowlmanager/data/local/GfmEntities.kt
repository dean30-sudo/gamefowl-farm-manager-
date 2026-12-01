package com.dean.gamefowlmanager.data.local

import androidx.room.*

// ============================================================================
// 1. CORE FOUNDATION (Scoping, People, Idempotency, Attachments, Audit, Reminders, Custom Fields)
// ============================================================================

@Entity(tableName = "farms")
data class FarmEntity(
    @PrimaryKey @ColumnInfo(name = "farm_id") val farmId: String,
    val name: String,
    val location: String = "",
    @ColumnInfo(name = "created_at_utc") val createdAtUtc: String
)

@Entity(tableName = "persons")
data class PersonEntity(
    @PrimaryKey @ColumnInfo(name = "person_id") val personId: String,
    @ColumnInfo(name = "full_name") val fullName: String,
    @ColumnInfo(name = "contact_note") val contactNote: String = "",
    @ColumnInfo(name = "is_active") val isActive: Int = 1,
    @ColumnInfo(name = "created_at_utc") val createdAtUtc: String
)

@Entity(
    tableName = "farm_person_links",
    primaryKeys = ["farm_id", "person_id"],
    foreignKeys = [
        ForeignKey(entity = FarmEntity::class, parentColumns = ["farm_id"], childColumns = ["farm_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = PersonEntity::class, parentColumns = ["person_id"], childColumns = ["person_id"], onDelete = ForeignKey.RESTRICT)
    ],
    indices = [
        Index(value = ["farm_id", "person_id"], unique = true),
        Index(value = ["person_id"])
    ]
)
data class FarmPersonLinkEntity(
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "person_id") val personId: String,
    val role: String,
    @ColumnInfo(name = "is_active") val isActive: Int = 1,
    @ColumnInfo(name = "assigned_at_utc") val assignedAtUtc: String
)

@Entity(
    tableName = "idempotency_records",
    primaryKeys = ["farm_id", "idempotency_key"],
    foreignKeys = [
        ForeignKey(entity = FarmEntity::class, parentColumns = ["farm_id"], childColumns = ["farm_id"], onDelete = ForeignKey.RESTRICT)
    ],
    indices = [Index(value = ["farm_id"])]
)
data class IdempotencyRecordEntity(
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "idempotency_key") val idempotencyKey: String,
    @ColumnInfo(name = "operation_type") val operationType: String,
    @ColumnInfo(name = "target_entity_id") val targetEntityId: String,
    @ColumnInfo(name = "created_at_utc") val createdAtUtc: String
)

@Entity(
    tableName = "attachments",
    foreignKeys = [
        ForeignKey(entity = FarmEntity::class, parentColumns = ["farm_id"], childColumns = ["farm_id"], onDelete = ForeignKey.RESTRICT)
    ],
    indices = [Index(value = ["farm_id"])]
)
data class AttachmentEntity(
    @PrimaryKey @ColumnInfo(name = "attachment_id") val attachmentId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "entity_type") val entityType: String,
    @ColumnInfo(name = "entity_id") val entityId: String,
    @ColumnInfo(name = "local_uri") val localUri: String,
    @ColumnInfo(name = "sha256_hex") val sha256Hex: String,
    @ColumnInfo(name = "mime_type") val mimeType: String,
    @ColumnInfo(name = "created_at_utc") val createdAtUtc: String
)

@Entity(
    tableName = "activity_logs",
    foreignKeys = [
        ForeignKey(entity = FarmEntity::class, parentColumns = ["farm_id"], childColumns = ["farm_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = FarmPersonLinkEntity::class, parentColumns = ["farm_id", "person_id"], childColumns = ["farm_id", "actor_person_id"], onDelete = ForeignKey.RESTRICT)
    ],
    indices = [
        Index(value = ["farm_id"]),
        Index(value = ["farm_id", "actor_person_id"])
    ]
)
data class ActivityLogEntity(
    @PrimaryKey @ColumnInfo(name = "activity_id") val activityId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "actor_person_id") val actorPersonId: String? = null,
    @ColumnInfo(name = "module_name") val moduleName: String,
    val summary: String,
    @ColumnInfo(name = "occurred_at_utc") val occurredAtUtc: String
)

@Entity(
    tableName = "audit_logs",
    foreignKeys = [
        ForeignKey(entity = FarmEntity::class, parentColumns = ["farm_id"], childColumns = ["farm_id"], onDelete = ForeignKey.RESTRICT)
    ],
    indices = [Index(value = ["farm_id"])]
)
data class AuditLogEntity(
    @PrimaryKey @ColumnInfo(name = "audit_id") val auditId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "actor_person_id") val actorPersonId: String?,
    @ColumnInfo(name = "entity_type") val entityType: String,
    @ColumnInfo(name = "entity_id") val entityId: String,
    val action: String,
    @ColumnInfo(name = "detail_json") val detailJson: String,
    @ColumnInfo(name = "created_at_utc") val createdAtUtc: String
)

@Entity(
    tableName = "reminders",
    foreignKeys = [
        ForeignKey(entity = FarmEntity::class, parentColumns = ["farm_id"], childColumns = ["farm_id"], onDelete = ForeignKey.RESTRICT)
    ],
    indices = [
        Index(value = ["farm_id"]),
        Index(value = ["farm_id", "reminder_id"], unique = true)
    ]
)
data class ReminderEntity(
    @PrimaryKey @ColumnInfo(name = "reminder_id") val reminderId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "module_name") val moduleName: String,
    @ColumnInfo(name = "target_entity_id") val targetEntityId: String,
    val title: String,
    @ColumnInfo(name = "due_at_utc") val dueAtUtc: String,
    val status: String
)

@Entity(
    tableName = "reminder_deliveries",
    foreignKeys = [
        ForeignKey(entity = FarmEntity::class, parentColumns = ["farm_id"], childColumns = ["farm_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = ReminderEntity::class, parentColumns = ["farm_id", "reminder_id"], childColumns = ["farm_id", "reminder_id"], onDelete = ForeignKey.RESTRICT)
    ],
    indices = [
        Index(value = ["farm_id"]),
        Index(value = ["farm_id", "reminder_id"])
    ]
)
data class ReminderDeliveryEntity(
    @PrimaryKey @ColumnInfo(name = "delivery_id") val deliveryId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "reminder_id") val reminderId: String,
    @ColumnInfo(name = "delivered_at_utc") val deliveredAtUtc: String,
    val channel: String
)

@Entity(
    tableName = "custom_field_definitions",
    foreignKeys = [
        ForeignKey(entity = FarmEntity::class, parentColumns = ["farm_id"], childColumns = ["farm_id"], onDelete = ForeignKey.RESTRICT)
    ],
    indices = [
        Index(value = ["farm_id"]),
        Index(value = ["farm_id", "entity_type", "field_key"], unique = true),
        Index(value = ["farm_id", "field_def_id"], unique = true)
    ]
)
data class CustomFieldDefinitionEntity(
    @PrimaryKey @ColumnInfo(name = "field_def_id") val fieldDefId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "entity_type") val entityType: String,
    @ColumnInfo(name = "field_key") val fieldKey: String,
    @ColumnInfo(name = "field_label") val fieldLabel: String,
    @ColumnInfo(name = "field_type") val fieldType: String
)

@Entity(
    tableName = "custom_field_values",
    foreignKeys = [
        ForeignKey(entity = FarmEntity::class, parentColumns = ["farm_id"], childColumns = ["farm_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = CustomFieldDefinitionEntity::class, parentColumns = ["farm_id", "field_def_id"], childColumns = ["farm_id", "field_def_id"], onDelete = ForeignKey.RESTRICT)
    ],
    indices = [
        Index(value = ["farm_id"]),
        Index(value = ["farm_id", "field_def_id", "entity_id"], unique = true)
    ]
)
data class CustomFieldValueEntity(
    @PrimaryKey @ColumnInfo(name = "field_value_id") val fieldValueId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "field_def_id") val fieldDefId: String,
    @ColumnInfo(name = "entity_id") val entityId: String,
    @ColumnInfo(name = "value_text") val valueText: String,
    @ColumnInfo(name = "updated_at_utc") val updatedAtUtc: String
)

// ============================================================================
// 2. BREEDS, BLOODLINES & BIRD MANAGEMENT (C-07)
// ============================================================================

@Entity(
    tableName = "breeds",
    foreignKeys = [
        ForeignKey(entity = FarmEntity::class, parentColumns = ["farm_id"], childColumns = ["farm_id"], onDelete = ForeignKey.RESTRICT)
    ],
    indices = [
        Index(value = ["farm_id", "name"], unique = true),
        Index(value = ["farm_id", "breed_id"], unique = true)
    ]
)
data class BreedEntity(
    @PrimaryKey @ColumnInfo(name = "breed_id") val breedId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    val name: String,
    @ColumnInfo(name = "origin_note") val originNote: String = ""
)

@Entity(
    tableName = "bloodlines",
    foreignKeys = [
        ForeignKey(entity = FarmEntity::class, parentColumns = ["farm_id"], childColumns = ["farm_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = BreedEntity::class, parentColumns = ["farm_id", "breed_id"], childColumns = ["farm_id", "breed_id"], onDelete = ForeignKey.RESTRICT)
    ],
    indices = [
        Index(value = ["farm_id", "name"], unique = true),
        Index(value = ["farm_id", "bloodline_id"], unique = true),
        Index(value = ["farm_id", "breed_id"])
    ]
)
data class BloodlineEntity(
    @PrimaryKey @ColumnInfo(name = "bloodline_id") val bloodlineId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "breed_id") val breedId: String? = null,
    val name: String,
    @ColumnInfo(name = "lineage_note") val lineageNote: String = ""
)

@Entity(
    tableName = "birds",
    indices = [
        Index(value = ["farm_id", "bird_id"], unique = true),
        Index(value = ["farm_id", "wing_band"], unique = true),
        Index(value = ["farm_id", "breed_id"]),
        Index(value = ["farm_id", "sire_bird_id"]),
        Index(value = ["farm_id", "dam_bird_id"])
    ],
    foreignKeys = [
        ForeignKey(entity = FarmEntity::class, parentColumns = ["farm_id"], childColumns = ["farm_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = BreedEntity::class, parentColumns = ["farm_id", "breed_id"], childColumns = ["farm_id", "breed_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = BirdEntity::class, parentColumns = ["farm_id", "bird_id"], childColumns = ["farm_id", "sire_bird_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = BirdEntity::class, parentColumns = ["farm_id", "bird_id"], childColumns = ["farm_id", "dam_bird_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class BirdEntity(
    @PrimaryKey @ColumnInfo(name = "bird_id") val birdId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "wing_band") val wingBand: String,
    @ColumnInfo(name = "leg_band") val legBand: String = "",
    @ColumnInfo(name = "call_name") val callName: String,
    val sex: String,
    @ColumnInfo(name = "hatch_date_utc") val hatchDateUtc: String? = null,
    @ColumnInfo(name = "breed_id") val breedId: String? = null,
    @ColumnInfo(name = "sire_bird_id") val sireBirdId: String? = null,
    @ColumnInfo(name = "dam_bird_id") val damBirdId: String? = null,
    @ColumnInfo(name = "plumage_color") val plumageColor: String = "",
    @ColumnInfo(name = "comb_type") val combType: String = "",
    val notes: String = "",
    @ColumnInfo(name = "created_at_utc") val createdAtUtc: String
)

@Entity(
    tableName = "bird_bloodline_assignments",
    foreignKeys = [
        ForeignKey(entity = BirdEntity::class, parentColumns = ["farm_id", "bird_id"], childColumns = ["farm_id", "bird_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = BloodlineEntity::class, parentColumns = ["farm_id", "bloodline_id"], childColumns = ["farm_id", "bloodline_id"], onDelete = ForeignKey.RESTRICT)
    ],
    indices = [
        Index(value = ["farm_id", "bird_id"]),
        Index(value = ["farm_id", "bloodline_id"])
    ]
)
data class BirdBloodlineAssignmentEntity(
    @PrimaryKey @ColumnInfo(name = "assignment_id") val assignmentId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "bird_id") val birdId: String,
    @ColumnInfo(name = "bloodline_id") val bloodlineId: String,
    val percentage: Double
)

@Entity(
    tableName = "bird_status_events",
    indices = [
        Index(value = ["farm_id", "bird_id", "event_id"], unique = true),
        Index(value = ["farm_id", "recorded_by_person_id"]),
        Index(value = ["farm_id", "bird_id", "supersedes_event_id"])
    ],
    foreignKeys = [
        ForeignKey(entity = BirdEntity::class, parentColumns = ["farm_id", "bird_id"], childColumns = ["farm_id", "bird_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = FarmPersonLinkEntity::class, parentColumns = ["farm_id", "person_id"], childColumns = ["farm_id", "recorded_by_person_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = BirdStatusEventEntity::class, parentColumns = ["farm_id", "bird_id", "event_id"], childColumns = ["farm_id", "bird_id", "supersedes_event_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class BirdStatusEventEntity(
    @PrimaryKey @ColumnInfo(name = "event_id") val eventId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "bird_id") val birdId: String,
    val status: String,
    @ColumnInfo(name = "effective_at_utc") val effectiveAtUtc: String,
    @ColumnInfo(name = "recorded_by_person_id") val recordedByPersonId: String,
    val reason: String,
    @ColumnInfo(name = "is_correction_successor") val isCorrectionSuccessor: Int = 0,
    @ColumnInfo(name = "supersedes_event_id") val supersedesEventId: String? = null
)

@Entity(
    tableName = "bird_correction_cases",
    indices = [
        Index(value = ["reserved_successor_event_id"], unique = true),
        Index(value = ["farm_id", "bird_id"]),
        Index(value = ["farm_id", "bird_id", "source_event_id"]),
        Index(value = ["farm_id", "requested_by_person_id"]),
        Index(value = ["farm_id", "reviewed_by_person_id"])
    ],
    foreignKeys = [
        ForeignKey(entity = BirdEntity::class, parentColumns = ["farm_id", "bird_id"], childColumns = ["farm_id", "bird_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = BirdStatusEventEntity::class, parentColumns = ["farm_id", "bird_id", "event_id"], childColumns = ["farm_id", "bird_id", "source_event_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = FarmPersonLinkEntity::class, parentColumns = ["farm_id", "person_id"], childColumns = ["farm_id", "requested_by_person_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = FarmPersonLinkEntity::class, parentColumns = ["farm_id", "person_id"], childColumns = ["farm_id", "reviewed_by_person_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class BirdCorrectionCaseEntity(
    @PrimaryKey @ColumnInfo(name = "case_id") val caseId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "bird_id") val birdId: String,
    @ColumnInfo(name = "source_event_id") val sourceEventId: String,
    @ColumnInfo(name = "proposed_status") val proposedStatus: String,
    val reason: String,
    @ColumnInfo(name = "requested_by_person_id") val requestedByPersonId: String,
    @ColumnInfo(name = "requested_at_utc") val requestedAtUtc: String,
    @ColumnInfo(name = "case_state") val caseState: String,
    @ColumnInfo(name = "reviewed_by_person_id") val reviewedByPersonId: String? = null,
    @ColumnInfo(name = "reviewed_at_utc") val reviewedAtUtc: String? = null,
    @ColumnInfo(name = "review_note") val reviewNote: String? = null,
    @ColumnInfo(name = "reserved_successor_event_id") val reservedSuccessorEventId: String
)

// ============================================================================
// 3. BREEDING & PAIRING (PO-06)
// ============================================================================

@Entity(
    tableName = "pairings",
    indices = [
        Index(value = ["farm_id", "pairing_id"], unique = true),
        Index(value = ["farm_id", "sire_bird_id"]),
        Index(value = ["farm_id", "dam_bird_id"])
    ],
    foreignKeys = [
        ForeignKey(entity = FarmEntity::class, parentColumns = ["farm_id"], childColumns = ["farm_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = BirdEntity::class, parentColumns = ["farm_id", "bird_id"], childColumns = ["farm_id", "sire_bird_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = BirdEntity::class, parentColumns = ["farm_id", "bird_id"], childColumns = ["farm_id", "dam_bird_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class PairingEntity(
    @PrimaryKey @ColumnInfo(name = "pairing_id") val pairingId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "sire_bird_id") val sireBirdId: String,
    @ColumnInfo(name = "dam_bird_id") val damBirdId: String,
    @ColumnInfo(name = "pen_label") val penLabel: String = "",
    val status: String,
    @ColumnInfo(name = "start_date_utc") val startDateUtc: String,
    @ColumnInfo(name = "end_date_utc") val endDateUtc: String? = null,
    @ColumnInfo(name = "overlap_warning_acknowledged") val overlapWarningAcknowledged: Int = 0,
    val notes: String = ""
)

@Entity(
    tableName = "observed_breeding_events",
    indices = [
        Index(value = ["farm_id", "pairing_id"]),
        Index(value = ["farm_id", "observer_person_id"])
    ],
    foreignKeys = [
        ForeignKey(entity = PairingEntity::class, parentColumns = ["farm_id", "pairing_id"], childColumns = ["farm_id", "pairing_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = FarmPersonLinkEntity::class, parentColumns = ["farm_id", "person_id"], childColumns = ["farm_id", "observer_person_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class ObservedBreedingEventEntity(
    @PrimaryKey @ColumnInfo(name = "breeding_event_id") val breedingEventId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "pairing_id") val pairingId: String,
    @ColumnInfo(name = "observed_at_utc") val observedAtUtc: String,
    @ColumnInfo(name = "observer_person_id") val observerPersonId: String,
    @ColumnInfo(name = "observation_note") val observationNote: String
)

@Entity(
    tableName = "parentage_assertions",
    indices = [
        Index(value = ["farm_id", "bird_id"], unique = true),
        Index(value = ["farm_id", "sire_bird_id"]),
        Index(value = ["farm_id", "dam_bird_id"]),
        Index(value = ["farm_id", "verified_by_person_id"])
    ],
    foreignKeys = [
        ForeignKey(entity = BirdEntity::class, parentColumns = ["farm_id", "bird_id"], childColumns = ["farm_id", "bird_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = BirdEntity::class, parentColumns = ["farm_id", "bird_id"], childColumns = ["farm_id", "sire_bird_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = BirdEntity::class, parentColumns = ["farm_id", "bird_id"], childColumns = ["farm_id", "dam_bird_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = FarmPersonLinkEntity::class, parentColumns = ["farm_id", "person_id"], childColumns = ["farm_id", "verified_by_person_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class ParentageAssertionEntity(
    @PrimaryKey @ColumnInfo(name = "assertion_id") val assertionId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "bird_id") val birdId: String,
    @ColumnInfo(name = "sire_bird_id") val sireBirdId: String? = null,
    @ColumnInfo(name = "dam_bird_id") val damBirdId: String? = null,
    @ColumnInfo(name = "evidence_type") val evidenceType: String,
    @ColumnInfo(name = "verified_by_person_id") val verifiedByPersonId: String,
    @ColumnInfo(name = "verified_at_utc") val verifiedAtUtc: String
)

@Entity(
    tableName = "coi_snapshots",
    indices = [
        Index(value = ["farm_id", "sire_bird_id"]),
        Index(value = ["farm_id", "dam_bird_id"])
    ],
    foreignKeys = [
        ForeignKey(entity = BirdEntity::class, parentColumns = ["farm_id", "bird_id"], childColumns = ["farm_id", "sire_bird_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = BirdEntity::class, parentColumns = ["farm_id", "bird_id"], childColumns = ["farm_id", "dam_bird_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class CoiSnapshotEntity(
    @PrimaryKey @ColumnInfo(name = "coi_id") val coiId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "sire_bird_id") val sireBirdId: String,
    @ColumnInfo(name = "dam_bird_id") val damBirdId: String,
    @ColumnInfo(name = "coi_percentage") val coiPercentage: Double,
    @ColumnInfo(name = "generations_evaluated") val generationsEvaluated: Int,
    @ColumnInfo(name = "calculated_at_utc") val calculatedAtUtc: String
)

// ============================================================================
// 4. EGG & HATCH MANAGEMENT
// ============================================================================

@Entity(
    tableName = "egg_collection_lots",
    indices = [
        Index(value = ["farm_id", "lot_id"], unique = true),
        Index(value = ["farm_id", "pairing_id"])
    ],
    foreignKeys = [
        ForeignKey(entity = FarmEntity::class, parentColumns = ["farm_id"], childColumns = ["farm_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = PairingEntity::class, parentColumns = ["farm_id", "pairing_id"], childColumns = ["farm_id", "pairing_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class EggCollectionLotEntity(
    @PrimaryKey @ColumnInfo(name = "lot_id") val lotId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "pairing_id") val pairingId: String? = null,
    @ColumnInfo(name = "collected_date_utc") val collectedDateUtc: String,
    @ColumnInfo(name = "egg_count") val eggCount: Int,
    @ColumnInfo(name = "storage_location") val storageLocation: String = "",
    val notes: String = ""
)

@Entity(
    tableName = "incubation_assignments",
    indices = [Index(value = ["farm_id", "assignment_id"], unique = true), Index(value = ["farm_id", "source_lot_id"]), Index(value = ["farm_id", "cycle_id"])],
    foreignKeys = [
        ForeignKey(entity = FarmEntity::class, parentColumns = ["farm_id"], childColumns = ["farm_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = EggCollectionLotEntity::class, parentColumns = ["farm_id", "lot_id"], childColumns = ["farm_id", "source_lot_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = IncubationCycleEntity::class, parentColumns = ["farm_id", "cycle_id"], childColumns = ["farm_id", "cycle_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class IncubationAssignmentEntity(
    @PrimaryKey @ColumnInfo(name = "assignment_id") val assignmentId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "cycle_id") val cycleId: String,
    @ColumnInfo(name = "source_lot_id") val sourceLotId: String,
    @ColumnInfo(name = "quantity_set") val quantitySet: Int,
    @ColumnInfo(name = "assigned_at_utc") val assignedAtUtc: String
)

@Entity(
    tableName = "hatch_outcomes",
    indices = [Index(value = ["farm_id", "assignment_id"]), Index(value = ["farm_id", "outcome_id"], unique = true)],
    foreignKeys = [ForeignKey(entity = IncubationAssignmentEntity::class, parentColumns = ["farm_id", "assignment_id"], childColumns = ["farm_id", "assignment_id"], onDelete = ForeignKey.RESTRICT)]
)
data class HatchOutcomeEntity(
    @PrimaryKey @ColumnInfo(name = "outcome_id") val outcomeId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "assignment_id") val assignmentId: String,
    @ColumnInfo(name = "hatched_count") val hatchedCount: Int,
    @ColumnInfo(name = "failed_count") val failedCount: Int,
    @ColumnInfo(name = "infertile_count") val infertileCount: Int,
    @ColumnInfo(name = "unknown_count") val unknownCount: Int,
    @ColumnInfo(name = "recorded_at_utc") val recordedAtUtc: String,
    val note: String = ""
)

@Entity(
    tableName = "incubation_cycles",
    indices = [Index(value = ["farm_id", "cycle_id"], unique = true)],
    foreignKeys = [
        ForeignKey(entity = FarmEntity::class, parentColumns = ["farm_id"], childColumns = ["farm_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class IncubationCycleEntity(
    @PrimaryKey @ColumnInfo(name = "cycle_id") val cycleId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "incubator_name") val incubatorName: String,
    @ColumnInfo(name = "started_at_utc") val startedAtUtc: String,
    @ColumnInfo(name = "expected_hatch_utc") val expectedHatchUtc: String,
    val status: String
)

@Entity(
    tableName = "candling_sessions",
    indices = [Index(value = ["farm_id", "cycle_id"])],
    foreignKeys = [
        ForeignKey(entity = IncubationCycleEntity::class, parentColumns = ["farm_id", "cycle_id"], childColumns = ["farm_id", "cycle_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class CandlingSessionEntity(
    @PrimaryKey @ColumnInfo(name = "session_id") val sessionId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "cycle_id") val cycleId: String,
    @ColumnInfo(name = "candled_at_utc") val candledAtUtc: String,
    @ColumnInfo(name = "fertile_count") val fertileCount: Int,
    @ColumnInfo(name = "infertile_count") val infertileCount: Int,
    @ColumnInfo(name = "early_dead_count") val earlyDeadCount: Int,
    val notes: String = ""
)

@Entity(
    tableName = "hatch_batches",
    indices = [
        Index(value = ["farm_id", "batch_id"], unique = true),
        Index(value = ["farm_id", "cycle_id"])
    ],
    foreignKeys = [
        ForeignKey(entity = IncubationCycleEntity::class, parentColumns = ["farm_id", "cycle_id"], childColumns = ["farm_id", "cycle_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class HatchBatchEntity(
    @PrimaryKey @ColumnInfo(name = "batch_id") val batchId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "cycle_id") val cycleId: String,
    @ColumnInfo(name = "hatched_at_utc") val hatchedAtUtc: String,
    @ColumnInfo(name = "eggs_set") val eggsSet: Int,
    @ColumnInfo(name = "chicks_hatched") val chicksHatched: Int,
    @ColumnInfo(name = "unhatched_count") val unhatchedCount: Int
)

@Entity(
    tableName = "chick_cohorts",
    indices = [
        Index(value = ["farm_id", "cohort_id"], unique = true),
        Index(value = ["farm_id", "batch_id"])
    ],
    foreignKeys = [
        ForeignKey(entity = HatchBatchEntity::class, parentColumns = ["farm_id", "batch_id"], childColumns = ["farm_id", "batch_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class ChickCohortEntity(
    @PrimaryKey @ColumnInfo(name = "cohort_id") val cohortId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "batch_id") val batchId: String,
    @ColumnInfo(name = "cohort_label") val cohortLabel: String,
    @ColumnInfo(name = "created_at_utc") val createdAtUtc: String
)

@Entity(
    tableName = "chick_cohort_count_events",
    indices = [Index(value = ["farm_id", "cohort_id"])],
    foreignKeys = [
        ForeignKey(entity = ChickCohortEntity::class, parentColumns = ["farm_id", "cohort_id"], childColumns = ["farm_id", "cohort_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class ChickCohortCountEventEntity(
    @PrimaryKey @ColumnInfo(name = "event_id") val eventId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "cohort_id") val cohortId: String,
    @ColumnInfo(name = "event_type") val eventType: String,
    @ColumnInfo(name = "delta_count") val deltaCount: Int,
    @ColumnInfo(name = "occurred_at_utc") val occurredAtUtc: String,
    val note: String
)

@Entity(
    tableName = "bird_cohort_memberships",
    indices = [
        Index(value = ["farm_id", "bird_id"], unique = true),
        Index(value = ["farm_id", "cohort_id"])
    ],
    foreignKeys = [
        ForeignKey(entity = BirdEntity::class, parentColumns = ["farm_id", "bird_id"], childColumns = ["farm_id", "bird_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = ChickCohortEntity::class, parentColumns = ["farm_id", "cohort_id"], childColumns = ["farm_id", "cohort_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class BirdCohortMembershipEntity(
    @PrimaryKey @ColumnInfo(name = "membership_id") val membershipId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "bird_id") val birdId: String,
    @ColumnInfo(name = "cohort_id") val cohortId: String,
    @ColumnInfo(name = "identified_at_utc") val identifiedAtUtc: String
)

// ============================================================================
// 5. HEALTH & VACCINATION
// ============================================================================

@Entity(
    tableName = "health_subjects",
    indices = [
        Index(value = ["farm_id", "subject_id"], unique = true),
        Index(value = ["farm_id", "bird_id"]),
        Index(value = ["farm_id", "cohort_id"])
    ],
    foreignKeys = [
        ForeignKey(entity = FarmEntity::class, parentColumns = ["farm_id"], childColumns = ["farm_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = BirdEntity::class, parentColumns = ["farm_id", "bird_id"], childColumns = ["farm_id", "bird_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = ChickCohortEntity::class, parentColumns = ["farm_id", "cohort_id"], childColumns = ["farm_id", "cohort_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class HealthSubjectEntity(
    @PrimaryKey @ColumnInfo(name = "subject_id") val subjectId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "subject_type") val subjectType: String,
    @ColumnInfo(name = "bird_id") val birdId: String? = null,
    @ColumnInfo(name = "cohort_id") val cohortId: String? = null,
    @ColumnInfo(name = "created_at_utc") val createdAtUtc: String
)

@Entity(
    tableName = "health_cases",
    indices = [
        Index(value = ["farm_id", "case_id"], unique = true),
        Index(value = ["farm_id", "subject_id"])
    ],
    foreignKeys = [
        ForeignKey(entity = HealthSubjectEntity::class, parentColumns = ["farm_id", "subject_id"], childColumns = ["farm_id", "subject_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class HealthCaseEntity(
    @PrimaryKey @ColumnInfo(name = "case_id") val caseId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "subject_id") val subjectId: String,
    val title: String,
    val severity: String,
    val status: String,
    @ColumnInfo(name = "opened_at_utc") val openedAtUtc: String,
    @ColumnInfo(name = "closed_at_utc") val closedAtUtc: String? = null,
    val notes: String = ""
)

@Entity(
    tableName = "health_observations",
    indices = [
        Index(value = ["farm_id", "case_id"]),
        Index(value = ["farm_id", "observer_person_id"])
    ],
    foreignKeys = [
        ForeignKey(entity = HealthCaseEntity::class, parentColumns = ["farm_id", "case_id"], childColumns = ["farm_id", "case_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = FarmPersonLinkEntity::class, parentColumns = ["farm_id", "person_id"], childColumns = ["farm_id", "observer_person_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class HealthObservationEntity(
    @PrimaryKey @ColumnInfo(name = "observation_id") val observationId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "case_id") val caseId: String,
    @ColumnInfo(name = "observed_at_utc") val observedAtUtc: String,
    val symptoms: String,
    @ColumnInfo(name = "temperature_c") val temperatureC: Double? = null,
    @ColumnInfo(name = "observer_person_id") val observerPersonId: String,
    val notes: String = ""
)

@Entity(
    tableName = "treatment_administrations",
    indices = [
        Index(value = ["farm_id", "case_id"]),
        Index(value = ["farm_id", "administered_by_person_id"])
    ],
    foreignKeys = [
        ForeignKey(entity = HealthCaseEntity::class, parentColumns = ["farm_id", "case_id"], childColumns = ["farm_id", "case_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = FarmPersonLinkEntity::class, parentColumns = ["farm_id", "person_id"], childColumns = ["farm_id", "administered_by_person_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class TreatmentAdministrationEntity(
    @PrimaryKey @ColumnInfo(name = "treatment_id") val treatmentId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "case_id") val caseId: String,
    @ColumnInfo(name = "medication_name") val medicationName: String,
    val dosage: String,
    @ColumnInfo(name = "administered_at_utc") val administeredAtUtc: String,
    @ColumnInfo(name = "administered_by_person_id") val administeredByPersonId: String
)

@Entity(
    tableName = "vaccination_programs",
    indices = [Index(value = ["farm_id", "program_id"], unique = true)],
    foreignKeys = [
        ForeignKey(entity = FarmEntity::class, parentColumns = ["farm_id"], childColumns = ["farm_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class VaccinationProgramEntity(
    @PrimaryKey @ColumnInfo(name = "program_id") val programId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    val name: String,
    @ColumnInfo(name = "target_disease") val targetDisease: String,
    @ColumnInfo(name = "recommended_age_days") val recommendedAgeDays: Int
)

@Entity(
    tableName = "vaccination_records",
    indices = [
        Index(value = ["farm_id", "program_id"]),
        Index(value = ["farm_id", "subject_id"]),
        Index(value = ["farm_id", "administered_by_person_id"])
    ],
    foreignKeys = [
        ForeignKey(entity = VaccinationProgramEntity::class, parentColumns = ["farm_id", "program_id"], childColumns = ["farm_id", "program_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = HealthSubjectEntity::class, parentColumns = ["farm_id", "subject_id"], childColumns = ["farm_id", "subject_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = FarmPersonLinkEntity::class, parentColumns = ["farm_id", "person_id"], childColumns = ["farm_id", "administered_by_person_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class VaccinationRecordEntity(
    @PrimaryKey @ColumnInfo(name = "vaccination_id") val vaccinationId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "program_id") val programId: String,
    @ColumnInfo(name = "subject_id") val subjectId: String,
    @ColumnInfo(name = "administered_at_utc") val administeredAtUtc: String,
    @ColumnInfo(name = "administered_by_person_id") val administeredByPersonId: String,
    @ColumnInfo(name = "lot_number") val lotNumber: String = "",
    @ColumnInfo(name = "next_due_at_utc") val nextDueAtUtc: String? = null
)

// ============================================================================
// 6. INVENTORY & STOCK (C-10 Canonical Ledger & 3-Person Reversal Separation)
// ============================================================================

@Entity(
    tableName = "inventory_categories",
    indices = [
        Index(value = ["farm_id", "name"], unique = true),
        Index(value = ["farm_id", "category_id"], unique = true)
    ],
    foreignKeys = [
        ForeignKey(entity = FarmEntity::class, parentColumns = ["farm_id"], childColumns = ["farm_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class InventoryCategoryEntity(
    @PrimaryKey @ColumnInfo(name = "category_id") val categoryId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    val name: String
)

@Entity(
    tableName = "inventory_items",
    indices = [
        Index(value = ["farm_id", "item_id"], unique = true),
        Index(value = ["farm_id", "sku"], unique = true),
        Index(value = ["farm_id", "category_id"])
    ],
    foreignKeys = [
        ForeignKey(entity = InventoryCategoryEntity::class, parentColumns = ["farm_id", "category_id"], childColumns = ["farm_id", "category_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class InventoryItemEntity(
    @PrimaryKey @ColumnInfo(name = "item_id") val itemId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "category_id") val categoryId: String,
    val sku: String,
    val name: String,
    val unit: String,
    @ColumnInfo(name = "reorder_threshold") val reorderThreshold: Double = 0.0
)

@Entity(
    tableName = "inventory_lots",
    indices = [
        Index(value = ["farm_id", "item_id", "lot_code"], unique = true),
        Index(value = ["farm_id", "lot_id"], unique = true),
        Index(value = ["farm_id", "item_id"])
    ],
    foreignKeys = [
        ForeignKey(entity = InventoryItemEntity::class, parentColumns = ["farm_id", "item_id"], childColumns = ["farm_id", "item_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class InventoryLotEntity(
    @PrimaryKey @ColumnInfo(name = "lot_id") val lotId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "item_id") val itemId: String,
    @ColumnInfo(name = "lot_code") val lotCode: String,
    @ColumnInfo(name = "received_at_utc") val receivedAtUtc: String,
    @ColumnInfo(name = "expiry_date_utc") val expiryDateUtc: String? = null
)

@Entity(
    tableName = "inventory_stock_movements",
    indices = [
        Index(value = ["farm_id", "movement_id"], unique = true),
        Index(value = ["farm_id", "item_id"]),
        Index(value = ["farm_id", "lot_id"]),
        Index(value = ["farm_id", "actor_person_id"])
    ],
    foreignKeys = [
        ForeignKey(entity = InventoryItemEntity::class, parentColumns = ["farm_id", "item_id"], childColumns = ["farm_id", "item_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = InventoryLotEntity::class, parentColumns = ["farm_id", "lot_id"], childColumns = ["farm_id", "lot_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = FarmPersonLinkEntity::class, parentColumns = ["farm_id", "person_id"], childColumns = ["farm_id", "actor_person_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class InventoryStockMovementEntity(
    @PrimaryKey @ColumnInfo(name = "movement_id") val movementId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "item_id") val itemId: String,
    @ColumnInfo(name = "lot_id") val lotId: String,
    @ColumnInfo(name = "movement_type") val movementType: String,
    @ColumnInfo(name = "quantity_delta") val quantityDelta: Double,
    @ColumnInfo(name = "occurred_at_utc") val occurredAtUtc: String,
    @ColumnInfo(name = "actor_person_id") val actorPersonId: String,
    @ColumnInfo(name = "reference_id") val referenceId: String = "",
    val note: String = ""
)

@Entity(
    tableName = "stock_reversal_requests",
    indices = [
        Index(value = ["farm_id", "original_movement_id"], unique = true),
        Index(value = ["farm_id", "inbound_movement_id"], unique = true),
        Index(value = ["farm_id", "actor_person_id"]),
        Index(value = ["farm_id", "approver_person_id"]),
        Index(value = ["farm_id", "verifier_person_id"])
    ],
    foreignKeys = [
        ForeignKey(entity = InventoryStockMovementEntity::class, parentColumns = ["farm_id", "movement_id"], childColumns = ["farm_id", "original_movement_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = InventoryStockMovementEntity::class, parentColumns = ["farm_id", "movement_id"], childColumns = ["farm_id", "inbound_movement_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = FarmPersonLinkEntity::class, parentColumns = ["farm_id", "person_id"], childColumns = ["farm_id", "actor_person_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = FarmPersonLinkEntity::class, parentColumns = ["farm_id", "person_id"], childColumns = ["farm_id", "approver_person_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = FarmPersonLinkEntity::class, parentColumns = ["farm_id", "person_id"], childColumns = ["farm_id", "verifier_person_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class StockReversalRequestEntity(
    @PrimaryKey @ColumnInfo(name = "reversal_id") val reversalId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "original_movement_id") val originalMovementId: String,
    @ColumnInfo(name = "reversed_quantity") val reversedQuantity: Double,
    @ColumnInfo(name = "actor_person_id") val actorPersonId: String,
    @ColumnInfo(name = "approver_person_id") val approverPersonId: String,
    @ColumnInfo(name = "verifier_person_id") val verifierPersonId: String,
    @ColumnInfo(name = "inbound_movement_id") val inboundMovementId: String,
    val reason: String,
    @ColumnInfo(name = "created_at_utc") val createdAtUtc: String
)

@Entity(
    tableName = "feed_formulations",
    indices = [
        Index(value = ["farm_id", "name"], unique = true),
        Index(value = ["farm_id", "formulation_id"], unique = true)
    ],
    foreignKeys = [
        ForeignKey(entity = FarmEntity::class, parentColumns = ["farm_id"], childColumns = ["farm_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class FeedFormulationEntity(
    @PrimaryKey @ColumnInfo(name = "formulation_id") val formulationId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    val name: String,
    @ColumnInfo(name = "target_stage") val targetStage: String,
    @ColumnInfo(name = "ingredients_summary") val ingredientsSummary: String
)

@Entity(
    tableName = "feeding_records",
    indices = [
        Index(value = ["farm_id", "formulation_id"]),
        Index(value = ["farm_id", "lot_id"]),
        Index(value = ["farm_id", "fed_by_person_id"])
    ],
    foreignKeys = [
        ForeignKey(entity = FeedFormulationEntity::class, parentColumns = ["farm_id", "formulation_id"], childColumns = ["farm_id", "formulation_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = InventoryLotEntity::class, parentColumns = ["farm_id", "lot_id"], childColumns = ["farm_id", "lot_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = FarmPersonLinkEntity::class, parentColumns = ["farm_id", "person_id"], childColumns = ["farm_id", "fed_by_person_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class FeedingRecordEntity(
    @PrimaryKey @ColumnInfo(name = "feeding_id") val feedingId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "formulation_id") val formulationId: String,
    @ColumnInfo(name = "lot_id") val lotId: String,
    @ColumnInfo(name = "quantity_fed") val quantityFed: Double,
    @ColumnInfo(name = "fed_at_utc") val fedAtUtc: String,
    @ColumnInfo(name = "fed_by_person_id") val fedByPersonId: String
)



// ============================================================================
// GFM V3 CANONICAL SUCCESSOR LAYER
// These additive tables preserve the v2 records during the v2 -> v3 transition.
// Legacy v2 entities remain for compatibility and must not be treated as the
// canonical write model for new stock, C-07, or C-10 operations.
// ============================================================================

@Entity(
    tableName = "v3_local_actors",
    indices = [Index(value = ["farm_id", "actor_id"], unique = true)],
    foreignKeys = [ForeignKey(entity = FarmEntity::class, parentColumns = ["farm_id"], childColumns = ["farm_id"], onDelete = ForeignKey.RESTRICT)]
)
data class V3LocalActorEntity(
    @PrimaryKey @ColumnInfo(name = "actor_id") val actorId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "is_active") val isActive: Int,
    @ColumnInfo(name = "created_at_utc") val createdAtUtc: String,
    @ColumnInfo(name = "disabled_at_utc") val disabledAtUtc: String?
)

@Entity(
    tableName = "v3_actor_role_grants",
    indices = [Index(value = ["farm_id", "actor_id"]), Index(value = ["farm_id", "role_code", "revoked_at_utc"])],
    foreignKeys = [ForeignKey(entity = V3LocalActorEntity::class, parentColumns = ["farm_id", "actor_id"], childColumns = ["farm_id", "actor_id"], onDelete = ForeignKey.RESTRICT)]
)
data class V3ActorRoleGrantEntity(
    @PrimaryKey @ColumnInfo(name = "grant_id") val grantId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "actor_id") val actorId: String,
    @ColumnInfo(name = "role_code") val roleCode: String,
    @ColumnInfo(name = "authorization_scope") val authorizationScope: String,
    @ColumnInfo(name = "granted_by_actor_id") val grantedByActorId: String,
    @ColumnInfo(name = "granted_at_utc") val grantedAtUtc: String,
    @ColumnInfo(name = "revoked_at_utc") val revokedAtUtc: String?
)

@Entity(
    tableName = "v3_bird_status_events",
    indices = [Index(value = ["farm_id", "event_id"], unique = true), Index(value = ["farm_id", "bird_id", "effective_at_utc"])],
    foreignKeys = [
        ForeignKey(entity = BirdEntity::class, parentColumns = ["farm_id", "bird_id"], childColumns = ["farm_id", "bird_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = V3LocalActorEntity::class, parentColumns = ["farm_id", "actor_id"], childColumns = ["farm_id", "recorded_by_actor_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class V3BirdStatusEventEntity(
    @PrimaryKey @ColumnInfo(name = "event_id") val eventId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "bird_id") val birdId: String,
    @ColumnInfo(name = "status_code") val statusCode: String,
    @ColumnInfo(name = "effective_at_utc") val effectiveAtUtc: String,
    @ColumnInfo(name = "recorded_at_utc") val recordedAtUtc: String,
    @ColumnInfo(name = "recorded_by_actor_id") val recordedByActorId: String,
    val reason: String
)

@Entity(
    tableName = "v3_bird_correction_cases",
    indices = [Index(value = ["farm_id", "case_id"], unique = true), Index(value = ["farm_id", "bird_id"])],
    foreignKeys = [
        ForeignKey(entity = BirdEntity::class, parentColumns = ["farm_id", "bird_id"], childColumns = ["farm_id", "bird_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = V3LocalActorEntity::class, parentColumns = ["farm_id", "actor_id"], childColumns = ["farm_id", "requested_by_actor_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class V3BirdCorrectionCaseEntity(
    @PrimaryKey @ColumnInfo(name = "case_id") val caseId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "bird_id") val birdId: String,
    @ColumnInfo(name = "source_event_id") val sourceEventId: String,
    @ColumnInfo(name = "reserved_successor_event_id") val reservedSuccessorEventId: String,
    @ColumnInfo(name = "proposed_status") val proposedStatus: String,
    @ColumnInfo(name = "requested_by_actor_id") val requestedByActorId: String,
    @ColumnInfo(name = "opened_at_utc") val openedAtUtc: String,
    val reason: String,
    @ColumnInfo(name = "evidence_reference") val evidenceReference: String
)

@Entity(
    tableName = "v3_bird_correction_reviews",
    indices = [Index(value = ["farm_id", "case_id", "case_version"]), Index(value = ["farm_id", "reviewed_by_actor_id"])],
    foreignKeys = [
        ForeignKey(entity = V3BirdCorrectionCaseEntity::class, parentColumns = ["farm_id", "case_id"], childColumns = ["farm_id", "case_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = V3LocalActorEntity::class, parentColumns = ["farm_id", "actor_id"], childColumns = ["farm_id", "reviewed_by_actor_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class V3BirdCorrectionReviewEntity(
    @PrimaryKey @ColumnInfo(name = "review_id") val reviewId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "case_id") val caseId: String,
    @ColumnInfo(name = "case_version") val caseVersion: Int,
    @ColumnInfo(name = "decision_code") val decisionCode: String,
    @ColumnInfo(name = "reviewed_by_actor_id") val reviewedByActorId: String,
    @ColumnInfo(name = "reviewed_at_utc") val reviewedAtUtc: String,
    val reason: String,
    @ColumnInfo(name = "evidence_reference") val evidenceReference: String
)

@Entity(
    tableName = "v3_bird_correction_resolutions",
    indices = [Index(value = ["farm_id", "case_id", "case_version"]), Index(value = ["farm_id", "resolved_by_actor_id"])],
    foreignKeys = [
        ForeignKey(entity = V3BirdCorrectionCaseEntity::class, parentColumns = ["farm_id", "case_id"], childColumns = ["farm_id", "case_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = V3LocalActorEntity::class, parentColumns = ["farm_id", "actor_id"], childColumns = ["farm_id", "resolved_by_actor_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class V3BirdCorrectionResolutionEntity(
    @PrimaryKey @ColumnInfo(name = "resolution_id") val resolutionId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "case_id") val caseId: String,
    @ColumnInfo(name = "case_version") val caseVersion: Int,
    @ColumnInfo(name = "next_case_version") val nextCaseVersion: Int,
    @ColumnInfo(name = "action_code") val actionCode: String,
    @ColumnInfo(name = "resolved_by_actor_id") val resolvedByActorId: String,
    @ColumnInfo(name = "occurred_at_utc") val occurredAtUtc: String,
    val reason: String,
    @ColumnInfo(name = "evidence_reference") val evidenceReference: String
)

@Entity(
    tableName = "v3_inventory_items",
    indices = [Index(value = ["farm_id", "item_id"], unique = true), Index(value = ["farm_id", "name"], unique = true)],
    foreignKeys = [ForeignKey(entity = FarmEntity::class, parentColumns = ["farm_id"], childColumns = ["farm_id"], onDelete = ForeignKey.RESTRICT)]
)
data class V3InventoryItemEntity(
    @PrimaryKey @ColumnInfo(name = "item_id") val itemId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    val name: String,
    @ColumnInfo(name = "category_code") val categoryCode: String,
    @ColumnInfo(name = "base_unit_code") val baseUnitCode: String,
    @ColumnInfo(name = "unit_scale") val unitScale: Long,
    @ColumnInfo(name = "is_active") val isActive: Int
)

@Entity(
    tableName = "v3_inventory_lots",
    indices = [Index(value = ["farm_id", "lot_id"], unique = true), Index(value = ["farm_id", "item_id"])],
    foreignKeys = [ForeignKey(entity = V3InventoryItemEntity::class, parentColumns = ["farm_id", "item_id"], childColumns = ["farm_id", "item_id"], onDelete = ForeignKey.RESTRICT)]
)
data class V3InventoryLotEntity(
    @PrimaryKey @ColumnInfo(name = "lot_id") val lotId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "item_id") val itemId: String,
    @ColumnInfo(name = "lot_code") val lotCode: String,
    @ColumnInfo(name = "expiry_date") val expiryDate: String?,
    @ColumnInfo(name = "quality_state") val qualityState: String
)

@Entity(
    tableName = "v3_stock_movements",
    indices = [
        Index(value = ["farm_id", "movement_id"], unique = true),
        Index(value = ["farm_id", "item_id", "occurred_at_utc"]),
        Index(value = ["farm_id", "lot_id"])
    ],
    foreignKeys = [
        ForeignKey(entity = V3InventoryItemEntity::class, parentColumns = ["farm_id", "item_id"], childColumns = ["farm_id", "item_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = V3InventoryLotEntity::class, parentColumns = ["farm_id", "lot_id"], childColumns = ["farm_id", "lot_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = V3LocalActorEntity::class, parentColumns = ["farm_id", "actor_id"], childColumns = ["farm_id", "recorded_by_actor_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class V3StockMovementEntity(
    @PrimaryKey @ColumnInfo(name = "movement_id") val movementId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "item_id") val itemId: String,
    @ColumnInfo(name = "lot_id") val lotId: String?,
    @ColumnInfo(name = "movement_type") val movementType: String,
    @ColumnInfo(name = "quantity_delta_base_units") val quantityDeltaBaseUnits: Long,
    @ColumnInfo(name = "occurred_at_utc") val occurredAtUtc: String,
    @ColumnInfo(name = "recorded_by_actor_id") val recordedByActorId: String,
    @ColumnInfo(name = "source_type") val sourceType: String,
    @ColumnInfo(name = "source_id") val sourceId: String,
    @ColumnInfo(name = "idempotency_key") val idempotencyKey: String
)

@Entity(
    tableName = "v3_stock_reversals",
    indices = [
        Index(value = ["farm_id", "reversal_id"], unique = true),
        Index(value = ["farm_id", "original_movement_id"]),
        Index(value = ["farm_id", "idempotency_key"], unique = true)
    ],
    foreignKeys = [
        ForeignKey(entity = V3StockMovementEntity::class, parentColumns = ["farm_id", "movement_id"], childColumns = ["farm_id", "original_movement_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = V3StockMovementEntity::class, parentColumns = ["farm_id", "movement_id"], childColumns = ["farm_id", "inbound_movement_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = V3LocalActorEntity::class, parentColumns = ["farm_id", "actor_id"], childColumns = ["farm_id", "requester_actor_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = V3LocalActorEntity::class, parentColumns = ["farm_id", "actor_id"], childColumns = ["farm_id", "approver_actor_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = V3LocalActorEntity::class, parentColumns = ["farm_id", "actor_id"], childColumns = ["farm_id", "verifier_actor_id"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class V3StockReversalEntity(
    @PrimaryKey @ColumnInfo(name = "reversal_id") val reversalId: String,
    @ColumnInfo(name = "farm_id") val farmId: String,
    @ColumnInfo(name = "original_movement_id") val originalMovementId: String,
    @ColumnInfo(name = "inbound_movement_id") val inboundMovementId: String,
    @ColumnInfo(name = "requester_actor_id") val requesterActorId: String,
    @ColumnInfo(name = "approver_actor_id") val approverActorId: String,
    @ColumnInfo(name = "verifier_actor_id") val verifierActorId: String,
    @ColumnInfo(name = "requested_quantity_base_units") val requestedQuantityBaseUnits: Long,
    @ColumnInfo(name = "counted_quantity_base_units") val countedQuantityBaseUnits: Long,
    @ColumnInfo(name = "condition_code") val conditionCode: String,
    @ColumnInfo(name = "verified_at_utc") val verifiedAtUtc: String,
    @ColumnInfo(name = "verification_method") val verificationMethod: String,
    @ColumnInfo(name = "evidence_reference") val evidenceReference: String,
    val reason: String,
    @ColumnInfo(name = "created_at_utc") val createdAtUtc: String,
    @ColumnInfo(name = "idempotency_key") val idempotencyKey: String,
    @ColumnInfo(name = "payload_hash") val payloadHash: String
)
