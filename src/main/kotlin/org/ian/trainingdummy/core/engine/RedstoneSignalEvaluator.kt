package org.ian.trainingdummy.core.engine

import org.ian.trainingdummy.core.config.RedstoneOutputType
import org.ian.trainingdummy.core.config.RedstoneRuleConfig
import org.ian.trainingdummy.core.config.RedstoneTriggerMode
import org.ian.trainingdummy.core.ui.DummyTelemetrySnapshot
import kotlin.math.roundToInt

data class RedstoneEvaluationState(
    val currentSignalStrength: Int = 0,
    val pulseExpiresAtTick: Long = -1L,
    val lastEvaluatedHitId: Long = -1L,
    val lastKnownLeaderKey: String? = null
)

/**
 * Pure evaluator for DummyManagementBlock Redstone emission (0..15 or timed pulse).
 */
object RedstoneSignalEvaluator {

    fun evaluate(
        rule: RedstoneRuleConfig,
        telemetry: DummyTelemetrySnapshot,
        previousState: RedstoneEvaluationState,
        currentTick: Long,
        lastHitTick: Long
    ): RedstoneEvaluationState {
        val safeRule = rule.coerced()
        val lastHit = telemetry.lastHit

        if (safeRule.outputType == RedstoneOutputType.PULSE) {
            val isNewHit = lastHit != null && lastHit.hitId != previousState.lastEvaluatedHitId
            val currentLeader = telemetry.comparison.bestByDpsKey
            val leaderChanged = currentLeader != null &&
                previousState.lastKnownLeaderKey != null &&
                currentLeader != previousState.lastKnownLeaderKey

            val triggeredNow = when (safeRule.triggerMode) {
                RedstoneTriggerMode.COMPARISON_LEADER_CHANGED -> leaderChanged
                else -> isNewHit && computeTargetSignal(safeRule, telemetry, leaderChanged) > 0
            }

            if (triggeredNow) {
                val strength = computeTargetSignal(safeRule, telemetry, leaderChanged).coerceIn(1, 15)
                return RedstoneEvaluationState(
                    currentSignalStrength = strength,
                    pulseExpiresAtTick = currentTick + safeRule.pulseDurationTicks,
                    lastEvaluatedHitId = lastHit?.hitId ?: previousState.lastEvaluatedHitId,
                    lastKnownLeaderKey = currentLeader ?: previousState.lastKnownLeaderKey
                )
            }

            val stillPulsing = previousState.pulseExpiresAtTick >= 0L && currentTick < previousState.pulseExpiresAtTick
            return previousState.copy(
                currentSignalStrength = if (stillPulsing) previousState.currentSignalStrength else 0,
                pulseExpiresAtTick = if (stillPulsing) previousState.pulseExpiresAtTick else -1L,
                lastEvaluatedHitId = lastHit?.hitId ?: previousState.lastEvaluatedHitId,
                lastKnownLeaderKey = currentLeader ?: previousState.lastKnownLeaderKey
            )
        }

        // Continuous output mode
        val timedOut = lastHit == null ||
            (lastHitTick >= 0L && (currentTick - lastHitTick) >= safeRule.inactivityTimeoutTicks)

        val currentLeader = telemetry.comparison.bestByDpsKey
        val leaderChanged = currentLeader != null &&
            previousState.lastKnownLeaderKey != null &&
            currentLeader != previousState.lastKnownLeaderKey

        val signal = if (timedOut && safeRule.triggerMode != RedstoneTriggerMode.DPS_SCALED) {
            0
        } else {
            computeTargetSignal(safeRule, telemetry, leaderChanged)
        }

        return RedstoneEvaluationState(
            currentSignalStrength = signal.coerceIn(0, 15),
            pulseExpiresAtTick = -1L,
            lastEvaluatedHitId = lastHit?.hitId ?: previousState.lastEvaluatedHitId,
            lastKnownLeaderKey = currentLeader ?: previousState.lastKnownLeaderKey
        )
    }

    private fun computeTargetSignal(
        rule: RedstoneRuleConfig,
        telemetry: DummyTelemetrySnapshot,
        leaderChanged: Boolean
    ): Int {
        val lastHit = telemetry.lastHit
        val dps = telemetry.dpsSession

        return when (rule.triggerMode) {
            RedstoneTriggerMode.DAMAGE_SCALED -> {
                val dmg = lastHit?.finalDamage ?: return 0
                scaleToRedstone(dmg, rule.minValue, rule.maxValue)
            }
            RedstoneTriggerMode.DAMAGE_THRESHOLD -> {
                val dmg = lastHit?.finalDamage ?: return 0
                if (dmg >= rule.thresholdValue) rule.fixedSignalStrength else 0
            }
            RedstoneTriggerMode.DPS_SCALED -> {
                if (!dps.isActive) 0 else scaleToRedstone(dps.currentWindowDps, rule.minValue, rule.maxValue)
            }
            RedstoneTriggerMode.DPS_THRESHOLD -> {
                if (dps.isActive && dps.currentWindowDps >= rule.thresholdValue) rule.fixedSignalStrength else 0
            }
            RedstoneTriggerMode.TANK_SURVIVAL_PASS -> {
                if (lastHit != null && lastHit.survivedTankCheck && lastHit.mitigatedDamage >= rule.thresholdValue) {
                    rule.fixedSignalStrength
                } else {
                    0
                }
            }
            RedstoneTriggerMode.TANK_LETHAL_FAIL -> {
                if (lastHit != null && !lastHit.survivedTankCheck) rule.fixedSignalStrength else 0
            }
            RedstoneTriggerMode.COMPARISON_LEADER_CHANGED -> {
                if (leaderChanged) rule.fixedSignalStrength else 0
            }
            RedstoneTriggerMode.SHIELD_BLOCKED -> {
                if (lastHit?.breakdown?.wasBlockedByShield == true) rule.fixedSignalStrength else 0
            }
        }
    }

    fun scaleToRedstone(value: Double, minValue: Double, maxValue: Double): Int {
        if (value <= minValue) return 0
        if (value >= maxValue) return 15
        val ratio = ((value - minValue) / (maxValue - minValue)).coerceIn(0.0, 1.0)
        return (1 + (ratio * 14.0).roundToInt()).coerceIn(1, 15)
    }
}
