package com.dean.gamefowlmanager.domain.policy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GfmPoliciesTest {

    @Test
    fun c10StockReversalAlwaysFailsClosedWithoutHumanVerification() {
        val failure = assertThrows(PolicyViolation.C10PhysicalVerificationUnavailable::class.java) {
            GfmBusinessRules.validateStockReversal(
                actorPersonId = "actor-1",
                approverPersonId = "approver-2",
                verifierPersonId = "verifier-3",
                approverRole = FarmRole.FARM_OWNER,
                approverActive = true,
                originalType = StockMovementType.VACCINATION_USAGE,
                originalQuantityDelta = -10.0,
                reversedQuantity = 10.0,
                alreadyReversed = false
            )
        }
        assertTrue(failure.message!!.contains("disabled"))
    }

    @Test
    fun hatchCountsRejectOutcomesAboveEggCapacity() {
        assertThrows(IllegalArgumentException::class.java) {
            GfmBusinessRules.validateHatchCounts(
                eggsSet = 10,
                chicksHatched = 7,
                unhatchedCount = 4
            )
        }
    }

    @Test
    fun pairingRejectsSameBirdAsBothParents() {
        assertThrows(PolicyViolation.Po06DistinctParentsRequired::class.java) {
            GfmBusinessRules.validatePairing(
                sireBirdId = "bird-1",
                damBirdId = "bird-1",
                activeOverlappingPairings = 0
            )
        }
    }

    @Test
    fun pairingReportsOverlappingPairingsWithoutRejecting() {
        val result = GfmBusinessRules.validatePairing(
            sireBirdId = "sire-1",
            damBirdId = "dam-1",
            activeOverlappingPairings = 2
        )
        assertTrue(result.valid)
        assertTrue(result.hasOverlapWarning)
        assertEquals(2, result.overlappingCount)
    }

    @Test
    fun resolvedHealthCaseCannotBeReopened() {
        assertThrows(PolicyViolation.HealthClosedVoidedReopenBlocked::class.java) {
            GfmBusinessRules.validateHealthCaseTransition(
                current = HealthCaseStatus.CLOSED,
                target = HealthCaseStatus.OPEN
            )
        }
    }

    @Test
    fun requesterCannotApproveOwnBirdCorrection() {
        assertThrows(PolicyViolation.C07SelfApprovalBlocked::class.java) {
            GfmBusinessRules.validateCorrectionReview(
                currentState = CorrectionCaseState.OPEN,
                proposedStatus = BirdStatus.ACTIVE,
                requesterPersonId = "same-person",
                reviewerPersonId = "same-person",
                reviewerRole = FarmRole.MANAGER,
                reviewerActive = true,
                decision = CorrectionCaseState.APPROVED
            )
        }
    }
}
