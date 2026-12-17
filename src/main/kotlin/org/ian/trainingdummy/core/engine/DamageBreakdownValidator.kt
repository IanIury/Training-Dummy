package org.ian.trainingdummy.core.engine

import org.ian.trainingdummy.core.model.DamageBreakdown
import org.ian.trainingdummy.core.model.DamageStep
import org.ian.trainingdummy.core.model.DamageStepType
import org.ian.trainingdummy.core.model.DamageTypeDescriptor

/**
 * Pure builder and normalizer for DamageBreakdown records.
 */
object DamageBreakdownValidator {

    fun build(
        rawDamage: Double,
        steps: List<DamageStep>,
        damageType: DamageTypeDescriptor = DamageTypeDescriptor("minecraft:generic", "Generic"),
        explicitPreMitigationDamage: Double? = null,
        explicitFinalDamage: Double? = null,
        isCritical: Boolean = false,
        criticalMultiplier: Double = 1.0,
        wasBlockedByShield: Boolean = false,
        shieldBlockedAmount: Double = 0.0
    ): DamageBreakdown {
        val safeRaw = rawDamage.coerceAtLeast(0.0)
        val offensiveDelta = steps.filter { it.isOffensive && it.type != DamageStepType.RAW_BASE }.sumOf { it.delta }
        val defensiveReduction = steps.filter { it.isDefensive }.sumOf { it.absoluteAmount }

        val computedPreMitigation = (explicitPreMitigationDamage ?: (safeRaw + offensiveDelta)).coerceAtLeast(0.0)
        val computedFinal = (explicitFinalDamage ?: (computedPreMitigation - defensiveReduction)).coerceAtLeast(0.0)

        val normalizedShieldBlocked = if (wasBlockedByShield) {
            maxOf(
                shieldBlockedAmount.coerceAtLeast(0.0),
                steps.filter { it.type == DamageStepType.SHIELD_BLOCK }.sumOf { it.absoluteAmount }
            )
        } else {
            0.0
        }

        val normalizedSteps = if (steps.any { it.type == DamageStepType.RAW_BASE }) {
            steps
        } else {
            listOf(DamageStep(DamageStepType.RAW_BASE, "Base Damage", safeRaw)) + steps
        }

        return DamageBreakdown(
            rawDamage = safeRaw,
            preMitigationDamage = computedPreMitigation,
            finalDamage = computedFinal,
            isCritical = isCritical,
            criticalMultiplier = if (isCritical) criticalMultiplier.coerceAtLeast(1.0) else 1.0,
            wasBlockedByShield = wasBlockedByShield || normalizedShieldBlocked > 0.0,
            shieldBlockedAmount = normalizedShieldBlocked,
            damageType = damageType,
            steps = normalizedSteps
        )
    }
}
