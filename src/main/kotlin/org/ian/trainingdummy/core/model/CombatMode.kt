package org.ian.trainingdummy.core.model

/**
 * Operating modes supported by the Training Dummy.
 */
enum class CombatMode(
    val id: String,
    val translationKey: String,
    val requiresUpgradedTier: Boolean
) {
    SIMPLE(
        id = "simple",
        translationKey = "trainingdummy.mode.simple",
        requiresUpgradedTier = false
    ),
    ADVANCED(
        id = "advanced",
        translationKey = "trainingdummy.mode.advanced",
        requiresUpgradedTier = true
    ),
    COMPARISON(
        id = "comparison",
        translationKey = "trainingdummy.mode.comparison",
        requiresUpgradedTier = true
    ),
    DPS(
        id = "dps",
        translationKey = "trainingdummy.mode.dps",
        requiresUpgradedTier = true
    ),
    TANK(
        id = "tank",
        translationKey = "trainingdummy.mode.tank",
        requiresUpgradedTier = true
    ),
    PROJECTILE(
        id = "projectile",
        translationKey = "trainingdummy.mode.projectile",
        requiresUpgradedTier = true
    ),
    ACCUMULATOR(
        id = "accumulator",
        translationKey = "trainingdummy.mode.accumulator",
        requiresUpgradedTier = true
    );

    companion object {
        fun fromId(id: String): CombatMode =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: SIMPLE
    }
}
