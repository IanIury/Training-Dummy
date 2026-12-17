package org.ian.trainingdummy.core.config

import org.ian.trainingdummy.core.model.CombatMode
import org.ian.trainingdummy.core.ui.UiThemeProfile

enum class DisplayContentMode {
    FOLLOW_DUMMY_MODE,
    DAMAGE_BREAKDOWN,
    DPS_SUMMARY,
    ACCUMULATOR_SUMMARY,
    COMPARISON_TOP,
    TANK_SURVIVAL,
    RANKING_LEADERBOARD
}

/**
 * Configuration for the in-world DisplayBlock.
 */
data class DisplayBlockConfig(
    val contentMode: DisplayContentMode = DisplayContentMode.FOLLOW_DUMMY_MODE,
    val fallbackCombatMode: CombatMode = CombatMode.ADVANCED,
    val rankingCategory: RankingCategory = RankingCategory.SINGLE_HIT,
    val rankingWeaponFilter: String? = null,
    val maxEntriesShown: Int = 5,
    val panelWidthBlocks: Float = 2.0f,
    val panelHeightBlocks: Float = 1.25f,
    val showHeader: Boolean = true,
    val backgroundOpacity: Float = 0.85f,
    val panelOffsetYBlocks: Float = 0.28f,
    val panelScale: Float = 1.0f,
    val useLinkedDummyTheme: Boolean = true,
    val customTheme: UiThemeProfile? = null,
    val panelPitchDeg: Float = 0.0f
) {
    fun coerced(): DisplayBlockConfig = copy(
        maxEntriesShown = maxEntriesShown.coerceIn(1, 10),
        panelWidthBlocks = panelWidthBlocks.coerceIn(0.75f, 4.0f),
        panelHeightBlocks = panelHeightBlocks.coerceIn(0.5f, 3.0f),
        backgroundOpacity = backgroundOpacity.coerceIn(0.0f, 1.0f),
        panelOffsetYBlocks = panelOffsetYBlocks.coerceIn(-0.25f, 2.5f),
        panelScale = panelScale.coerceIn(0.5f, 2.0f),
        panelPitchDeg = panelPitchDeg.coerceIn(MIN_PITCH_DEG, MAX_PITCH_DEG)
    )

    companion object {
        const val MIN_PITCH_DEG = -60.0f
        const val MAX_PITCH_DEG = 60.0f
    }
}

enum class RedstoneTriggerMode {
    DAMAGE_SCALED,
    DAMAGE_THRESHOLD,
    DPS_SCALED,
    DPS_THRESHOLD,
    TANK_SURVIVAL_PASS,
    TANK_LETHAL_FAIL,
    COMPARISON_LEADER_CHANGED,
    SHIELD_BLOCKED
}

enum class RedstoneOutputType {
    CONTINUOUS,
    PULSE
}

/**
 * Automation rule configuration for DummyManagementBlock.
 */
data class RedstoneRuleConfig(
    val triggerMode: RedstoneTriggerMode = RedstoneTriggerMode.DAMAGE_THRESHOLD,
    val outputType: RedstoneOutputType = RedstoneOutputType.PULSE,
    val minValue: Double = 0.0,
    val maxValue: Double = 50.0,
    val thresholdValue: Double = 20.0,
    val fixedSignalStrength: Int = 15,
    val pulseDurationTicks: Int = 10,
    val inactivityTimeoutTicks: Int = 100
) {
    fun coerced(): RedstoneRuleConfig = copy(
        maxValue = maxOf(minValue + 0.001, maxValue),
        fixedSignalStrength = fixedSignalStrength.coerceIn(1, 15),
        pulseDurationTicks = pulseDurationTicks.coerceIn(2, 200),
        inactivityTimeoutTicks = inactivityTimeoutTicks.coerceIn(10, 6000)
    )
}
