package org.ian.trainingdummy.core.model

/**
 * Dummy progression tiers. Architecture is extensible for a future Boss Dummy tier.
 */
enum class DummyTier(
    val id: String,
    val supportsEquipment: Boolean,
    val supportsShieldBlock: Boolean,
    val supportsRankings: Boolean,
    val supportsAdvancedBreakdown: Boolean,
    val supportsEntityMimicry: Boolean,
    val canToggleFloatingDamage: Boolean,
    val supportsSidePanel: Boolean
) {
    BASE(
        id = "base",
        supportsEquipment = true,
        supportsShieldBlock = false,
        supportsRankings = false,
        supportsAdvancedBreakdown = false,
        supportsEntityMimicry = false,
        canToggleFloatingDamage = false,
        supportsSidePanel = false
    ),
    UPGRADED(
        id = "upgraded",
        supportsEquipment = true,
        supportsShieldBlock = true,
        supportsRankings = true,
        supportsAdvancedBreakdown = true,
        supportsEntityMimicry = true,
        canToggleFloatingDamage = true,
        supportsSidePanel = true
    ),
    BOSS(
        id = "boss",
        supportsEquipment = true,
        supportsShieldBlock = true,
        supportsRankings = true,
        supportsAdvancedBreakdown = true,
        supportsEntityMimicry = true,
        canToggleFloatingDamage = true,
        supportsSidePanel = true
    );

    fun supportsMode(mode: CombatMode): Boolean =
        !mode.requiresUpgradedTier || supportsAdvancedBreakdown

    companion object {
        fun fromId(id: String): DummyTier =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: BASE
    }
}
