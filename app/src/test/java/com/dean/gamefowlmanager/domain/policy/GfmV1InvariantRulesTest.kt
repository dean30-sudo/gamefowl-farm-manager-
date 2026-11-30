package com.dean.gamefowlmanager.domain.policy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GfmV1InvariantRulesTest {
    private val rules = GfmV1InvariantRules

    @Test fun hatchAssignmentAcceptsExactCapacityBoundary() {
        val result = rules.validateHatchAssignment(
            quantity = 20,
            availableCapacity = 20,
            cycleStatus = rules.CycleStatus.ACTIVE,
        )
        assertTrue(result.valid)
    }

    @Test fun hatchAssignmentRejectsCapacityPlusOne() {
        val result = rules.validateHatchAssignment(
            quantity = 21,
            availableCapacity = 20,
            cycleStatus = rules.CycleStatus.ACTIVE,
        )
        assertEquals("HATCH_CAPACITY_EXCEEDED", result.code)
    }

    @Test fun hatchAssignmentRejectsCompletedCycle() {
        val result = rules.validateHatchAssignment(
            quantity = 1,
            availableCapacity = 20,
            cycleStatus = rules.CycleStatus.COMPLETED,
        )
        assertEquals("HATCH_CYCLE_NOT_ASSIGNABLE", result.code)
    }

    @Test fun hatchOutcomesCannotExceedAssignment() {
        val result = rules.validateHatchOutcomes(
            assignedQuantity = 10,
            outcomes = rules.HatchOutcomes(
                mapOf(
                    rules.HatchOutcomeCategory.HATCHED to 8,
                    rules.HatchOutcomeCategory.INFERTILE to 3,
                ),
            ),
        )
        assertEquals("HATCH_OUTCOMES_EXCEED_ASSIGNMENT", result.code)
    }

    @Test fun hatchOutcomesRejectNegativeCounts() {
        val result = rules.validateHatchOutcomes(
            assignedQuantity = 10,
            outcomes = rules.HatchOutcomes(mapOf(rules.HatchOutcomeCategory.HATCHED to -1)),
        )
        assertEquals("HATCH_OUTCOME_NEGATIVE", result.code)
    }

    @Test fun stockBalanceIsDerivedFromMovementLedger() {
        val balance = rules.deriveStockBalance(
            listOf(
                rules.StockMovement("1", "feed", rules.MovementDirection.IN, 100),
                rules.StockMovement("2", "feed", rules.MovementDirection.OUT, 35),
            ),
        )
        assertEquals(65L, balance)
    }

    @Test fun stockIssueCannotExceedCurrentBalance() {
        val result = rules.validateNewStockMovement(
            rules.StockMovement("3", "feed", rules.MovementDirection.OUT, 66),
            currentBalance = 65,
        )
        assertEquals("STOCK_INSUFFICIENT_BALANCE", result.code)
    }

    @Test fun reversalCannotExceedUnreversedQuantity() {
        val original = rules.StockMovement("1", "feed", rules.MovementDirection.OUT, 10)
        val result = rules.validateReversalQuantity(original, 7, 4)
        assertEquals("STOCK_REVERSAL_EXCEEDS_REMAINING", result.code)
    }

    @Test fun restrictedReversalFailsClosedOffline() {
        val result = rules.authorizeRestrictedReversal(
            rules.ReversalAuthorization(
                requesterId = "owner-1",
                approverId = "manager-2",
                verifierId = "manager-3",
                requesterRole = rules.ActorRole.FARM_OWNER,
                approverRole = rules.ActorRole.MANAGER,
                verifierRole = rules.ActorRole.MANAGER,
                physicalVerificationEvidenceId = "evidence-1",
                distinctHumanSeparationVerified = false,
                enforcementAvailable = false,
            ),
        )
        assertFalse(result.valid)
        assertEquals("C10_RESTRICTED_REVERSAL_DISABLED", result.code)
    }
}
