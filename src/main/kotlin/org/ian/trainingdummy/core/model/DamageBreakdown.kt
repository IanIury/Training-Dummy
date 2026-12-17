package org.ian.trainingdummy.core.model

/**
 * Full breakdown of a single combat hit from raw damage through all offensive and defensive modifiers.
 */
data class DamageBreakdown(
    val rawDamage: Double,
    val preMitigationDamage: Double,
    val finalDamage: Double,
    val isCritical: Boolean = false,
    val criticalMultiplier: Double = 1.0,
    val wasBlockedByShield: Boolean = false,
    val shieldBlockedAmount: Double = 0.0,
    val damageType: DamageTypeDescriptor = DamageTypeDescriptor("minecraft:generic", "Generic"),
    val steps: List<DamageStep> = emptyList()
) {
    val mitigatedDamage: Double
        get() = (preMitigationDamage - finalDamage).coerceAtLeast(0.0)

    val mitigationRatio: Double
        get() = if (preMitigationDamage > 0.0) (mitigatedDamage / preMitigationDamage).coerceIn(0.0, 1.0) else 0.0

    val mitigationPercent: Double
        get() = mitigationRatio * 100.0

    val offensiveSteps: List<DamageStep>
        get() = steps.filter { it.isOffensive }

    val defensiveSteps: List<DamageStep>
        get() = steps.filter { it.isDefensive }

    val offensiveEnchantmentBonus: Double
        get() = steps.filter { it.type == DamageStepType.ENCHANTMENT_OFFENSIVE }.sumOf { it.delta }

    val attributeAndRelicBonus: Double
        get() = steps.filter {
            it.type == DamageStepType.ATTRIBUTE_BONUS ||
                it.type == DamageStepType.RELIC_OR_ARTIFACT_BONUS ||
                it.type == DamageStepType.STATUS_EFFECT_BONUS
        }.sumOf { it.delta }

    val totalAttributeAndRelicAndEffectBonus: Double
        get() = steps.filter {
            it.type == DamageStepType.ATTRIBUTE_BONUS ||
                it.type == DamageStepType.RELIC_OR_ARTIFACT_BONUS ||
                it.type == DamageStepType.STATUS_EFFECT_BONUS ||
                (it.type == DamageStepType.CUSTOM_DAMAGE_MODIFIER && it.delta > 0.0)
        }.sumOf { it.delta }

    val armorMitigation: Double
        get() = steps.filter { it.type == DamageStepType.ARMOR_MITIGATION }.sumOf { it.absoluteAmount }

    val defensiveEnchantmentMitigation: Double
        get() = steps.filter { it.type == DamageStepType.ENCHANTMENT_DEFENSIVE }.sumOf { it.absoluteAmount }

    val resistanceMitigation: Double
        get() = steps.filter { it.type == DamageStepType.RESISTANCE_MITIGATION }.sumOf { it.absoluteAmount }
}
