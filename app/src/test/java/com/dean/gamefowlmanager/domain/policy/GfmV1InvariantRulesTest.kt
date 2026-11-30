package com.dean.gamefowlmanager.domain.policy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GfmV1InvariantRulesTest {
    private val rules = GfmV1InvariantRules

    @Test fun hatchAssignmentAcceptsExactCapacityBoundary() {
        val result = rules.validateHatchAssignment(20, 20, rules.CycleStatus.ACTIVE)
        assertTrue(result.valid)
    }

    @Test fun hatchAssignmentRejectsCapacityPlusOne() {
        val result = rules.validateHatchAssignment(21, 20, rules.CycleStatus.ACTIVE)
        assertEquals("HATCH_CAPACITY_EXCEEDED", result.code)
    }

    @Test fun hatchAssignmentRejectsCompletedCycle() {
        val result = rules.validateHatchAssignment(1, 20, rules.CycleStatus.COMPLETED)
        assertEquals("HATCH_CYCLE_NOT_ASSIGNABLE", result.code)
    }

    @Test fun hatchOutcomesCannotExceedAssignment() {
        val result = rules.validateHatchOutcomes(
            10,
            rules.HatchOutcomes(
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
            10,
            rules.HatchOutcomes(mapOf(rules.HatchOutcomeCategory.HATCHED to -1)),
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
            65,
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

    @Test fun restrictedReversalRejectsDuplicateActorIds() {
        val result = rules.authorizeRestrictedReversal(
            rules.ReversalAuthorization(
                requesterId = "same",
                approverId = "same",
                verifierId = "third",
                requesterRole = rules.ActorRole.FARM_OWNER,
                approverRole = rules.ActorRole.MANAGER,
                verifierRole = rules.ActorRole.MANAGER,
                physicalVerificationEvidenceId = "evidence-1",
                distinctHumanSeparationVerified = true,
                enforcementAvailable = true,
            ),
        )
        assertEquals("C10_ACTORS_NOT_DISTINCT", result.code)
    }
}
