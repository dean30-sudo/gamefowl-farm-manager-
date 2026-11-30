package com.dean.gamefowlmanager.domain.policy

/**
 * Pure domain invariants for GFM V1. This file has no Android, Room or UI dependencies.
 * Persistence/repository transactions must call these rules and enforce the same invariants
 * again at the database boundary where concurrency or direct SQL can bypass the UI.
 */
object GfmV1InvariantRules {

    enum class CycleStatus { DRAFT, ACTIVE, LOCKDOWN, COMPLETED, CANCELLED }
    enum class HatchOutcomeCategory { HATCHED, INFERTILE, CLEAR, DAMAGED, OTHER }
    enum class MovementDirection { IN, OUT }
    enum class ActorRole { FARM_OWNER, MANAGER, STAFF }

    data class ValidationResult(
        val valid: Boolean,
        val code: String? = null,
        val message: String? = null,
    )

    data class HatchOutcomes(
        val counts: Map<HatchOutcomeCategory, Long>,
    ) {
        fun total(): Long = counts.values.fold(0L) { total, count ->
            if (Long.MAX_VALUE - total < count) Long.MAX_VALUE else total + count
        }
    }

    data class StockMovement(
        val id: String,
        val itemId: String,
        val direction: MovementDirection,
        val quantity: Long,
        val reversalOfMovementId: String? = null,
    )

    data class ReversalAuthorization(
        val requesterId: String?,
        val approverId: String?,
        val verifierId: String?,
        val requesterRole: ActorRole?,
        val approverRole: ActorRole?,
        val verifierRole: ActorRole?,
        val physicalVerificationEvidenceId: String?,
        val distinctHumanSeparationVerified: Boolean,
        val enforcementAvailable: Boolean,
    )

    fun validateHatchAssignment(
        quantity: Long,
        availableCapacity: Long,
        cycleStatus: CycleStatus,
    ): ValidationResult {
        if (quantity <= 0L) return invalid("HATCH_QUANTITY_NOT_POSITIVE")
        if (availableCapacity < 0L) return invalid("HATCH_CAPACITY_INVALID")
        if (cycleStatus != CycleStatus.ACTIVE && cycleStatus != CycleStatus.LOCKDOWN) {
            return invalid("HATCH_CYCLE_NOT_ASSIGNABLE")
        }
        if (quantity > availableCapacity) return invalid("HATCH_CAPACITY_EXCEEDED")
        return valid()
    }

    fun validateHatchOutcomes(
        assignedQuantity: Long,
        outcomes: HatchOutcomes,
    ): ValidationResult {
        if (assignedQuantity <= 0L) return invalid("HATCH_ASSIGNMENT_INVALID")
        if (outcomes.counts.values.any { it < 0L }) {
            return invalid("HATCH_OUTCOME_NEGATIVE")
        }
        if (outcomes.total() > assignedQuantity) {
            return invalid("HATCH_OUTCOMES_EXCEED_ASSIGNMENT")
        }
        return valid()
    }

    fun deriveStockBalance(movements: Iterable<StockMovement>): Long {
        var balance = 0L
        for (movement in movements) {
            require(movement.quantity > 0L) { "Stock movement quantity must be positive" }
            val delta = if (movement.direction == MovementDirection.IN) {
                movement.quantity
            } else {
                -movement.quantity
            }
            balance = Math.addExact(balance, delta)
        }
        return balance
    }

    fun validateNewStockMovement(
        movement: StockMovement,
        currentBalance: Long,
    ): ValidationResult {
        if (movement.id.isBlank() || movement.itemId.isBlank()) {
            return invalid("STOCK_MOVEMENT_ID_REQUIRED")
        }
        if (movement.quantity <= 0L) return invalid("STOCK_QUANTITY_NOT_POSITIVE")
        if (movement.reversalOfMovementId != null) {
            return invalid("STOCK_REVERSAL_REQUIRES_AUTHORIZED_WORKFLOW")
        }
        if (movement.direction == MovementDirection.OUT && movement.quantity > currentBalance) {
            return invalid("STOCK_INSUFFICIENT_BALANCE")
        }
        return valid()
    }

    fun validateReversalQuantity(
        original: StockMovement,
        alreadyReversedQuantity: Long,
        requestedReversalQuantity: Long,
    ): ValidationResult {
        if (original.reversalOfMovementId != null) return invalid("STOCK_CANNOT_REVERSE_REVERSAL")
        if (original.quantity <= 0L || alreadyReversedQuantity < 0L) {
            return invalid("STOCK_REVERSAL_HISTORY_INVALID")
        }
        if (requestedReversalQuantity <= 0L) return invalid("STOCK_REVERSAL_QUANTITY_NOT_POSITIVE")
        if (alreadyReversedQuantity > original.quantity) {
            return invalid("STOCK_REVERSAL_HISTORY_EXCEEDS_ORIGINAL")
        }
        val remaining = original.quantity - alreadyReversedQuantity
        if (requestedReversalQuantity > remaining) {
            return invalid("STOCK_REVERSAL_EXCEEDS_REMAINING")
        }
        return valid()
    }

    /**
     * Restricted C-10 reversal is fail-closed. Distinct strings/roles are not proof of
     * distinct humans; a physical evidence ID is not proof unless the enforcement layer
     * validates it. Offline single-actor mode must leave this capability disabled.
     */
    fun authorizeRestrictedReversal(auth: ReversalAuthorization): ValidationResult {
        if (!auth.enforcementAvailable || !auth.distinctHumanSeparationVerified) {
            return invalid("C10_RESTRICTED_REVERSAL_DISABLED")
        }
        val ids = listOf(auth.requesterId, auth.approverId, auth.verifierId)
        if (ids.any { it.isNullOrBlank() } || ids.toSet().size != 3) {
            return invalid("C10_ACTORS_NOT_DISTINCT")
        }
        val eligibleRoles = setOf(ActorRole.FARM_OWNER, ActorRole.MANAGER)
        if (auth.requesterRole !in eligibleRoles ||
            auth.approverRole !in eligibleRoles ||
            auth.verifierRole !in eligibleRoles
        ) {
            return invalid("C10_ACTOR_ROLE_INELIGIBLE")
        }
        if (auth.physicalVerificationEvidenceId.isNullOrBlank()) {
            return invalid("C10_PHYSICAL_EVIDENCE_REQUIRED")
        }
        return valid()
    }

    private fun valid() = ValidationResult(valid = true)
    private fun invalid(code: String) = ValidationResult(valid = false, code = code)
}
