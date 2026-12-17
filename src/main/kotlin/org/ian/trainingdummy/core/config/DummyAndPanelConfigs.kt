package org.ian.trainingdummy.core.config

import org.ian.trainingdummy.core.model.CombatMode
import org.ian.trainingdummy.core.model.DummyBehaviorMode
import org.ian.trainingdummy.core.model.DummyTier
import org.ian.trainingdummy.core.model.EntityMimicryProfile
import org.ian.trainingdummy.core.ui.UiThemeProfile

/**
 * Per-dummy configuration synchronized between server and client.
 */
data class DummyConfig(
    val tier: DummyTier = DummyTier.BASE,
    val activeMode: CombatMode = CombatMode.SIMPLE,
    val floatingDamageEnabled: Boolean = true,
    val tankMaxHp: Double = 20.0,
    val dpsWindowMs: Long = 5000L,
    val dpsInactivityResetMs: Long = 5000L,
    val mimicryProfile: EntityMimicryProfile = EntityMimicryProfile.NONE,
    val customName: String = "",
    val themeProfile: UiThemeProfile? = null,
    val allowWorldRightClickEquip: Boolean = true,
    val openMenuOnlyFromBase: Boolean = false,
    val behaviorMode: DummyBehaviorMode = DummyBehaviorMode.PASSIVE
) {
    fun effectiveMode(): CombatMode =
        if (tier.supportsMode(activeMode)) activeMode else CombatMode.SIMPLE

    fun effectiveFloatingDamageEnabled(): Boolean =
        if (tier.canToggleFloatingDamage) floatingDamageEnabled else true

    fun effectiveBehaviorMode(): DummyBehaviorMode = when (behaviorMode) {
        DummyBehaviorMode.PASSIVE -> DummyBehaviorMode.PASSIVE
        DummyBehaviorMode.SHIELD_GUARD -> if (tier.supportsShieldBlock) DummyBehaviorMode.SHIELD_GUARD else DummyBehaviorMode.PASSIVE
        DummyBehaviorMode.BOSS_ENCOUNTER -> DummyBehaviorMode.PASSIVE
    }

    fun coerced(): DummyConfig = copy(
        activeMode = effectiveMode(),
        floatingDamageEnabled = effectiveFloatingDamageEnabled(),
        behaviorMode = effectiveBehaviorMode(),
        tankMaxHp = tankMaxHp.coerceIn(1.0, 100_000.0),
        dpsWindowMs = dpsWindowMs.coerceIn(1000L, 60_000L),
        dpsInactivityResetMs = dpsInactivityResetMs.coerceIn(1000L, 120_000L)
    )
}

enum class SidePanelAnchor {
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
    CUSTOM
}

enum class SidePanelVisualStyle {
    MODERN_GLASS,
    COMPACT_MINIMAL,
    BORDERLESS
}

enum class SidePanelMetric {
    FINAL_DAMAGE,
    RAW_AND_BONUS,
    MITIGATION,
    DPS_SUMMARY,
    COMPARISON_LEADER,
    PROJECTILE_METRICS,
    BREAKDOWN_STEPS,
    MIMICRY_BADGE
}

/**
 * Fully customizable client-side results panel shown beside gameplay during testing.
 */
data class SidePanelConfig(
    val enabled: Boolean = true,
    val anchor: SidePanelAnchor = SidePanelAnchor.TOP_RIGHT,
    val offsetX: Float = 16f,
    val offsetY: Float = 16f,
    val scale: Float = 1.0f,
    val opacity: Float = 0.90f,
    val displayTimeoutSeconds: Float = 10.0f,
    val customAccentColor: Int? = null,
    val customBackgroundColor: Int? = null,
    val visualStyle: SidePanelVisualStyle = SidePanelVisualStyle.MODERN_GLASS,
    val visibleMetrics: Set<SidePanelMetric> = setOf(
        SidePanelMetric.FINAL_DAMAGE,
        SidePanelMetric.RAW_AND_BONUS,
        SidePanelMetric.MITIGATION,
        SidePanelMetric.DPS_SUMMARY,
        SidePanelMetric.PROJECTILE_METRICS,
        SidePanelMetric.BREAKDOWN_STEPS
    )
) {
    fun coerced(): SidePanelConfig = copy(
        scale = scale.coerceIn(0.6f, 2.0f),
        opacity = opacity.coerceIn(0.15f, 1.0f),
        displayTimeoutSeconds = displayTimeoutSeconds.coerceIn(2.0f, 30.0f)
    )
}

enum class RankingCategory {
    SINGLE_HIT,
    DPS,
    TANK_SURVIVAL
}

/**
 * Filter parameters for querying rankings.
 */
data class RankingFilter(
    val category: RankingCategory = RankingCategory.SINGLE_HIT,
    val weaponCategoryTag: String? = null,
    val playerId: String? = null,
    val playerNameQuery: String? = null,
    val limit: Int = 50,
    val includeMimicryTargets: Boolean = false
) {
    val isGlobal: Boolean
        get() = weaponCategoryTag.isNullOrBlank() && playerId.isNullOrBlank() && playerNameQuery.isNullOrBlank()
}
