package org.ian.trainingdummy.core.ui

import org.ian.trainingdummy.core.config.DummyConfig
import org.ian.trainingdummy.core.config.RankingCategory
import org.ian.trainingdummy.core.config.RankingFilter
import org.ian.trainingdummy.core.config.SidePanelConfig
import org.ian.trainingdummy.core.model.AccumulatorSession
import org.ian.trainingdummy.core.model.ComparisonSnapshot
import org.ian.trainingdummy.core.model.DamageBreakdown
import org.ian.trainingdummy.core.model.DpsSession
import org.ian.trainingdummy.core.model.HitRecord

/**
 * Pure telemetry snapshot shared across main screen preview, side HUD, DisplayBlock, and Redstone evaluator.
 */
data class DummyTelemetrySnapshot(
    val config: DummyConfig = DummyConfig(),
    val lastHit: HitRecord? = null,
    val dpsSession: DpsSession = DpsSession.EMPTY,
    val accumulatorSession: AccumulatorSession = AccumulatorSession.EMPTY,
    val comparison: ComparisonSnapshot = ComparisonSnapshot.EMPTY,
    val recentComparisonHits: List<HitRecord> = emptyList(),
    val lastComparisonLeaderKey: String? = null,
    val comparisonLeaderChanged: Boolean = false
) {
    val lastBreakdown: DamageBreakdown? get() = lastHit?.breakdown
}

/**
 * View model for the interactive results preview inside the Dummy configuration screen.
 */
data class ResultsPreviewState(
    val telemetry: DummyTelemetrySnapshot,
    val simulatedCrit: Boolean = false,
    val simulatedBlocked: Boolean = false
)

data class DummyMainScreenState(
    val config: DummyConfig,
    val sidePanelConfig: SidePanelConfig,
    val themeProfile: UiThemeProfile,
    val preview: ResultsPreviewState,
    val activeSection: MainScreenSection = MainScreenSection.GENERAL_MODES
)

enum class MainScreenSection {
    GENERAL_MODES,
    ENTITY_COMBAT,
    RANKINGS,
    VISUAL_HUD
}

data class RankingScreenState(
    val filter: RankingFilter = RankingFilter(),
    val availableWeaponTags: List<String> = listOf("all", "swords", "axes", "hoes", "mace", "bows", "crossbows", "tridents"),
    val selectedCategory: RankingCategory = RankingCategory.SINGLE_HIT
)
