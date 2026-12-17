package org.ian.trainingdummy.core.model

/**
 * Semantic category of a step in the damage calculation pipeline.
 */
enum class DamageStepType(val isDefensive: Boolean) {
    RAW_BASE(false),
    ENCHANTMENT_OFFENSIVE(false),
    CRITICAL_MULTIPLIER(false),
    ATTRIBUTE_BONUS(false),
    RELIC_OR_ARTIFACT_BONUS(false),
    STATUS_EFFECT_BONUS(false),
    CUSTOM_DAMAGE_MODIFIER(false),
    ARMOR_MITIGATION(true),
    RESISTANCE_MITIGATION(true),
    ENCHANTMENT_DEFENSIVE(true),
    SHIELD_BLOCK(true),
    INVULNERABILITY_OR_IMMUNITY(true)
}

/**
 * Individual contribution or reduction recorded during a single hit.
 *
 * @property delta Signed damage change (+ for offensive gain, - for defensive mitigation).
 * @property multiplier Optional multiplier applied at this step (e.g., 1.5x critical hit).
 * @property sourceId Optional registry/mod identifier (enchantment ID, attribute ID, relic ID).
 * @property level Optional level (supports uncapped enchantment levels > vanilla max).
 */
data class DamageStep(
    val type: DamageStepType,
    val label: String,
    val delta: Double,
    val multiplier: Double? = null,
    val sourceId: String? = null,
    val level: Int? = null
) {
    val isOffensive: Boolean get() = !type.isDefensive
    val isDefensive: Boolean get() = type.isDefensive
    val absoluteAmount: Double get() = kotlin.math.abs(delta)
}

/**
 * Broad damage classification derived from Minecraft/modded DamageType tags.
 */
enum class DamageCategory(val id: String) {
    PHYSICAL("physical"),
    MAGICAL("magical"),
    ELEMENTAL("elemental"),
    PROJECTILE("projectile"),
    TRUE_DAMAGE("true_damage"),
    OTHER("other");

    companion object {
        fun fromId(id: String): DamageCategory =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: OTHER
    }
}

/**
 * Pure description of the damage source/type without Minecraft class references.
 */
data class DamageTypeDescriptor(
    val id: String,
    val displayName: String,
    val category: DamageCategory = DamageCategory.PHYSICAL,
    val bypassesArmor: Boolean = false,
    val bypassesShield: Boolean = false,
    val bypassesEnchantments: Boolean = false
)
