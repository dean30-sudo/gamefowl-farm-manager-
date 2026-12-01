package com.dean.gamefowlmanager.domain.policy

enum class FarmRole {
    FARM_OWNER,
    MANAGER,
    HANDLER,
    VET_TECH,
    OBSERVER
}

enum class BirdStatus {
    ACTIVE,
    BREEDING,
    QUARANTINE,
    SOLD,
    TRANSFERRED,
    DECEASED,
    MISSING
}

enum class CorrectionCaseState {
    OPEN,
    CONFLICT_ESCALATED,
    APPROVED,
    REJECTED
}

enum class PairingStatus {
    PLANNED,
    IN_PROGRESS,
    COMPLETED,
    CANCELLED
}

enum class HealthCaseStatus {
    OPEN,
    MONITORING,
    ISOLATED,
    CLOSED,
    VOIDED
}

enum class StockMovementType {
    GOODS_RECEIPT,
    CONSUMPTION,
    VACCINATION_USAGE,
    REVERSAL_INBOUND
}


sealed class PolicyViolation(message: String) : IllegalStateException(message) {
    class C07SelfApprovalBlocked : PolicyViolation("C-07: Requester cannot approve their own correction case.")
    class C07OwnerRequiredForDeceased : PolicyViolation("C-07: Terminal DECEASED transition requires active FARM_OWNER review.")
    class C07ImmutableResolvedCase : PolicyViolation("C-07: Resolved correction cases are immutable.")
    class C07UnauthorizedReviewer : PolicyViolation("C-07: Reviewer must be an active non-OBSERVER farm member.")
    class C07InvalidReviewDecision : PolicyViolation("C-07: Review decision must resolve to APPROVED or REJECTED.")
    class C07ReservedEventIdConflict : PolicyViolation("C-07: Event ID is reserved or already consumed.")
    class UnauthorizedActor(message: String) : PolicyViolation(message)
    class Po06DistinctParentsRequired : PolicyViolation("PO-06: Pairing requires two distinct birds (one Sire and one Dam).")
    class HealthClosedVoidedReopenBlocked : PolicyViolation("Health: CLOSED and VOIDED cases cannot be reopened automatically.")
    class C10ThreePersonSeparationRequired : PolicyViolation("C-10: Actor, Approver, and Physical Verifier must be three distinct people.")
    class C10UnauthorizedApprover : PolicyViolation("C-10: Approver must be an active FARM_OWNER or MANAGER.")
    class C10ReversalCapOrTypeViolation : PolicyViolation("C-10: Reversal must reference an eligible movement and stay within original quantity.")
    class C10DuplicateReversalBlocked : PolicyViolation("C-10: Original movement has already been reversed.")
}

object GfmBusinessRules {

    fun requireActiveMutatorRole(role: FarmRole?, isActive: Boolean, actionName: String) {
        if (!isActive || role == null || role == FarmRole.OBSERVER) {
            throw PolicyViolation.UnauthorizedActor(
                "RBAC violation: $actionName requires an active non-OBSERVER farm membership."
            )
        }
    }

    /**
     * C-07 Correction review validator.
     */
    fun validateCorrectionReview(
        currentState: CorrectionCaseState,
        proposedStatus: BirdStatus,
        requesterPersonId: String,
        reviewerPersonId: String,
        reviewerRole: FarmRole?,
        reviewerActive: Boolean,
        decision: CorrectionCaseState
    ) {
        if (currentState == CorrectionCaseState.APPROVED || currentState == CorrectionCaseState.REJECTED) {
            throw PolicyViolation.C07ImmutableResolvedCase()
        }
        if (decision != CorrectionCaseState.APPROVED && decision != CorrectionCaseState.REJECTED) {
            throw PolicyViolation.C07InvalidReviewDecision()
        }
        if (!reviewerActive || reviewerRole == null || reviewerRole == FarmRole.OBSERVER) {
            throw PolicyViolation.C07UnauthorizedReviewer()
        }
        if (decision == CorrectionCaseState.APPROVED && requesterPersonId == reviewerPersonId) {
            throw PolicyViolation.C07SelfApprovalBlocked()
        }
        if (decision == CorrectionCaseState.APPROVED && proposedStatus == BirdStatus.DECEASED) {
            if (reviewerRole != FarmRole.FARM_OWNER) {
                throw PolicyViolation.C07OwnerRequiredForDeceased()
            }
        }
    }

    /**
     * PO-06 Pairing validator. Overlapping pairings are allowed with explicit warning metadata.
     */
    fun validatePairing(sireBirdId: String, damBirdId: String, activeOverlappingPairings: Int): PairingValidationResult {
        if (sireBirdId.isBlank() || damBirdId.isBlank() || sireBirdId == damBirdId) {
            throw PolicyViolation.Po06DistinctParentsRequired()
        }
        return PairingValidationResult(
            valid = true,
            hasOverlapWarning = activeOverlappingPairings > 0,
            overlappingCount = activeOverlappingPairings
        )
    }

    data class PairingValidationResult(
        val valid: Boolean,
        val hasOverlapWarning: Boolean,
        val overlappingCount: Int
    )

    /**
     * Health case transition validator. Fail-closed on CLOSED/VOIDED reopening.
     */
    fun validateHealthCaseTransition(current: HealthCaseStatus, target: HealthCaseStatus) {
        if ((current == HealthCaseStatus.CLOSED || current == HealthCaseStatus.VOIDED) && target != current) {
            throw PolicyViolation.HealthClosedVoidedReopenBlocked()
        }
    }

    /**
     * C-10 Stock reversal validator:
     * - 3 distinct people (Actor, Approver, Verifier)
     * - Approver is active FARM_OWNER or MANAGER
     * - Eligible movement type (VACCINATION_USAGE) and finite reversedQty in (0, abs(originalDelta)]
     * - No duplicate reversal
     */
    fun validateStockReversal(
        actorPersonId: String,
        approverPersonId: String,
        verifierPersonId: String,
        approverRole: FarmRole?,
        approverActive: Boolean,
        originalType: StockMovementType,
        originalQuantityDelta: Double,
        reversedQuantity: Double,
        alreadyReversed: Boolean
    ) {
        if (alreadyReversed) {
            throw PolicyViolation.C10DuplicateReversalBlocked()
        }
        val distinctIds = setOf(actorPersonId, approverPersonId, verifierPersonId)
        if (distinctIds.size != 3) {
            throw PolicyViolation.C10ThreePersonSeparationRequired()
        }
        val authorizedRole = approverRole == FarmRole.FARM_OWNER || approverRole == FarmRole.MANAGER
        if (!approverActive || !authorizedRole) {
            throw PolicyViolation.C10UnauthorizedApprover()
        }
        if (!originalQuantityDelta.isFinite() ||
            !reversedQuantity.isFinite() ||
            originalType != StockMovementType.VACCINATION_USAGE ||
            originalQuantityDelta >= 0.0 ||
            reversedQuantity <= 0.0 ||
            reversedQuantity > kotlin.math.abs(originalQuantityDelta)
        ) {
            throw PolicyViolation.C10ReversalCapOrTypeViolation()
        }
    }


    /**
     * Hatch batch count consistency validation.
     */
    fun validateHatchCounts(eggsSet: Int, chicksHatched: Int, unhatchedCount: Int) {
        require(eggsSet >= 0 && chicksHatched >= 0 && unhatchedCount >= 0) {
            "Hatch counts must be non-negative."
        }
        require(chicksHatched + unhatchedCount <= eggsSet) {
            "Chicks hatched ($chicksHatched) + unhatched ($unhatchedCount) cannot exceed eggs set ($eggsSet)."
        }
    }

    fun calculateHatchRatePercent(chicksHatched: Int, eggsSet: Int): Double {
        if (eggsSet <= 0) return 0.0
        return (chicksHatched.toDouble() / eggsSet.toDouble()) * 100.0
    }

    fun calculateFertilityRatePercent(fertileCount: Int, infertileCount: Int, earlyDeadCount: Int): Double {
        val total = fertileCount + infertileCount + earlyDeadCount
        if (total <= 0) return 0.0
        return ((fertileCount + earlyDeadCount).toDouble() / total.toDouble()) * 100.0
    }
}

/**
 * Deterministic offline Wright's Coefficient of Inbreeding (COI) calculator
 * over stored local pedigree relationships (sire_bird_id, dam_bird_id).
 */
object CoiCalculator {
    fun calculateCoiPercent(
        sireBirdId: String,
        damBirdId: String,
        parentsByBird: Map<String, Pair<String?, String?>>,
        maxGenerations: Int = 5
    ): Double {
        require(maxGenerations >= 1) { "Generations evaluated must be at least 1." }
        if (sireBirdId == damBirdId) return 100.0
        val memoF = HashMap<Pair<String, Int>, Double>()

        fun ancestorsUpTo(birdId: String, budget: Int): Set<String> {
            val visited = HashSet<String>()
            val queue = ArrayDeque<Pair<String, Int>>()
            queue.add(birdId to 0)
            while (queue.isNotEmpty()) {
                val (cur, d) = queue.removeFirst()
                if (!visited.add(cur) || d >= budget) continue
                val p = parentsByBird[cur]
                p?.first?.let { queue.add(it to d + 1) }
                p?.second?.let { queue.add(it to d + 1) }
            }
            return visited
        }

        fun collectSimplePaths(
            current: String,
            target: String,
            depth: Int,
            maxDepth: Int,
            visited: MutableSet<String>,
            outPaths: MutableList<List<String>>
        ) {
            if (current == target) {
                outPaths.add(visited.toList())
                return
            }
            if (depth >= maxDepth) return
            val parents = parentsByBird[current] ?: return
            listOfNotNull(parents.first, parents.second).forEach { parent ->
                if (visited.add(parent)) {
                    collectSimplePaths(parent, target, depth + 1, maxDepth, visited, outPaths)
                    visited.remove(parent)
                }
            }
        }

        fun computeInbreedingFraction(birdId: String, budget: Int, visiting: MutableSet<String>): Double {
            if (budget <= 0 || !visiting.add(birdId)) return 0.0
            try {
                val cacheKey = birdId to budget
                memoF[cacheKey]?.let { return it }
                val p = parentsByBird[birdId] ?: return 0.0
                val s = p.first ?: return 0.0
                val d = p.second ?: return 0.0
                if (s == d) {
                    val res = (0.25 * (1.0 + computeInbreedingFraction(s, budget - 1, visiting))).coerceIn(0.0, 1.0)
                    memoF[cacheKey] = res
                    return res
                }

                val sAnc = ancestorsUpTo(s, budget)
                val dAnc = ancestorsUpTo(d, budget)
                val common = sAnc.intersect(dAnc)
                var sum = 0.0
                for (ancestor in common) {
                    val sPaths = mutableListOf<List<String>>()
                    val dPaths = mutableListOf<List<String>>()
                    collectSimplePaths(s, ancestor, 0, budget, mutableSetOf(s), sPaths)
                    collectSimplePaths(d, ancestor, 0, budget, mutableSetOf(d), dPaths)
                    val fAncestor = computeInbreedingFraction(ancestor, budget - 1, visiting)
                    for (sp in sPaths) {
                        val sInternal = sp.toSet() - ancestor
                        for (dp in dPaths) {
                            val dInternal = dp.toSet() - ancestor
                            if (sInternal.intersect(dInternal).isEmpty()) {
                                val n1 = sp.size - 1
                                val n2 = dp.size - 1
                                sum += Math.pow(0.5, (n1 + n2 + 1).toDouble()) * (1.0 + fAncestor)
                            }
                        }
                    }
                }
                val bounded = sum.coerceIn(0.0, 1.0)
                memoF[cacheKey] = bounded
                return bounded
            } finally {
                visiting.remove(birdId)
            }
        }

        val common = ancestorsUpTo(sireBirdId, maxGenerations)
            .intersect(ancestorsUpTo(damBirdId, maxGenerations))
        var total = 0.0
        for (ancestor in common) {
            val sPaths = mutableListOf<List<String>>()
            val dPaths = mutableListOf<List<String>>()
            collectSimplePaths(sireBirdId, ancestor, 0, maxGenerations, mutableSetOf(sireBirdId), sPaths)
            collectSimplePaths(damBirdId, ancestor, 0, maxGenerations, mutableSetOf(damBirdId), dPaths)
            val fAncestor = computeInbreedingFraction(ancestor, maxGenerations - 1, mutableSetOf())
            for (sp in sPaths) {
                val sInternal = sp.toSet() - ancestor
                for (dp in dPaths) {
                    val dInternal = dp.toSet() - ancestor
                    if (sInternal.intersect(dInternal).isEmpty()) {
                        val n1 = sp.size - 1
                        val n2 = dp.size - 1
                        total += Math.pow(0.5, (n1 + n2 + 1).toDouble()) * (1.0 + fAncestor)
                    }
                }
            }
        }
        return (total * 100.0).coerceIn(0.0, 100.0)
    }
}

object NonFinancialReportFormatter {
    fun buildMarkdownSummary(
        farmName: String,
        generatedAtUtc: String,
        birdCount: Int,
        activeBirds: Int,
        pairingCount: Int,
        activeChicksInCohorts: Int,
        openHealthCases: Int,
        lowStockItemCount: Int,
        hatchRatePercent: Double
    ): String = buildString {
        appendLine("# Gamefowl Farm Operational Report (Non-Financial)")
        appendLine("**Farm:** $farmName")
        appendLine("**Generated (UTC):** $generatedAtUtc")
        appendLine()
        appendLine("| Metric | Value |")
        appendLine("|---|---:|")
        appendLine("| Registered Birds | $birdCount |")
        appendLine("| Active Status Birds | $activeBirds |")
        appendLine("| Breeding Pairings (PO-06) | $pairingCount |")
        appendLine("| Unidentified Chicks in Cohorts | $activeChicksInCohorts |")
        appendLine("| Overall Hatch Rate | ${"%.1f".format(java.util.Locale.US, hatchRatePercent)}% |")
        appendLine("| Open Health Cases | $openHealthCases |")
        appendLine("| Low-Stock Alerts | $lowStockItemCount |")
    }
}

