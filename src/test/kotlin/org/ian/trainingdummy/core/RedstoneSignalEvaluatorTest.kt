package org.ian.trainingdummy.core

import org.ian.trainingdummy.core.config.DummyConfig
import org.ian.trainingdummy.core.config.RedstoneOutputType
import org.ian.trainingdummy.core.config.RedstoneRuleConfig
import org.ian.trainingdummy.core.config.RedstoneTriggerMode
import org.ian.trainingdummy.core.engine.DamageBreakdownValidator
import org.ian.trainingdummy.core.engine.RedstoneEvaluationState
import org.ian.trainingdummy.core.engine.RedstoneSignalEvaluator
import org.ian.trainingdummy.core.model.DpsSession
import org.ian.trainingdummy.core.model.DummyBehaviorMode
import org.ian.trainingdummy.core.model.DummyTier
import org.ian.trainingdummy.core.model.HitRecord
import org.ian.trainingdummy.core.model.WeaponDescriptor
import org.ian.trainingdummy.core.ui.DummyTelemetrySnapshot
import kotlin.test.Test
import kotlin.test.assertEquals

class RedstoneSignalEvaluatorTest {

    private fun telemetryWithHit(
        id: Long,
        preMit: Double,
        finalDmg: Double,
        maxHp: Double = 20.0,
        dps: Double = 0.0,
        wasBlockedByShield: Boolean = false,
        shieldBlockedAmount: Double = 0.0
    ): DummyTelemetrySnapshot {
        val hit = HitRecord(
            hitId = id,
            timestampMs = 1000L + id,
            attackerId = "p1",
            attackerName = "Ian",
            weapon = WeaponDescriptor("minecraft:iron_sword", "Iron Sword"),
            breakdown = DamageBreakdownValidator.build(
                preMit,
                emptyList(),
                explicitPreMitigationDamage = preMit,
                explicitFinalDamage = finalDmg,
                wasBlockedByShield = wasBlockedByShield,
                shieldBlockedAmount = shieldBlockedAmount
            ),
            dummyMaxHp = maxHp
        )
        return DummyTelemetrySnapshot(
            lastHit = hit,
            dpsSession = DpsSession(isActive = dps > 0.0, currentWindowDps = dps, hitCount = 1)
        )
    }

    @Test
    fun `emits timed pulse when damage threshold is met`() {
        val rule = RedstoneRuleConfig(
            triggerMode = RedstoneTriggerMode.DAMAGE_THRESHOLD,
            outputType = RedstoneOutputType.PULSE,
            thresholdValue = 25.0,
            fixedSignalStrength = 15,
            pulseDurationTicks = 10
        )

        val below = telemetryWithHit(1, 20.0, 20.0)
        var state = RedstoneSignalEvaluator.evaluate(rule, below, RedstoneEvaluationState(), currentTick = 100L, lastHitTick = 100L)
        assertEquals(0, state.currentSignalStrength)

        val above = telemetryWithHit(2, 30.0, 30.0)
        state = RedstoneSignalEvaluator.evaluate(rule, above, state, currentTick = 105L, lastHitTick = 105L)
        assertEquals(15, state.currentSignalStrength)

        // Still active at tick 114
        state = RedstoneSignalEvaluator.evaluate(rule, above, state, currentTick = 114L, lastHitTick = 105L)
        assertEquals(15, state.currentSignalStrength)

        // Expires at tick 115
        state = RedstoneSignalEvaluator.evaluate(rule, above, state, currentTick = 115L, lastHitTick = 105L)
        assertEquals(0, state.currentSignalStrength)
    }

    @Test
    fun `scales damage linearly to redstone 0 to 15 and checks tank survival`() {
        val scaledRule = RedstoneRuleConfig(
            triggerMode = RedstoneTriggerMode.DAMAGE_SCALED,
            outputType = RedstoneOutputType.CONTINUOUS,
            minValue = 0.0,
            maxValue = 100.0,
            inactivityTimeoutTicks = 100
        )

        val midState = RedstoneSignalEvaluator.evaluate(
            scaledRule,
            telemetryWithHit(1, 50.0, 50.0),
            RedstoneEvaluationState(),
            currentTick = 10L,
            lastHitTick = 10L
        )
        assertEquals(8, midState.currentSignalStrength)

        val tankRule = RedstoneRuleConfig(
            triggerMode = RedstoneTriggerMode.TANK_SURVIVAL_PASS,
            outputType = RedstoneOutputType.CONTINUOUS,
            thresholdValue = 80.0,
            fixedSignalStrength = 12
        )

        // Survived: 100 raw, 19 final -> 81 mitigated >= 80 -> emits 12
        val passState = RedstoneSignalEvaluator.evaluate(
            tankRule,
            telemetryWithHit(2, 100.0, 19.0, maxHp = 20.0),
            RedstoneEvaluationState(),
            currentTick = 20L,
            lastHitTick = 20L
        )
        assertEquals(12, passState.currentSignalStrength)

        // Died: 1000 raw, 20 final -> >= 20 HP -> emits 0
        val failState = RedstoneSignalEvaluator.evaluate(
            tankRule,
            telemetryWithHit(3, 1000.0, 20.0, maxHp = 20.0),
            RedstoneEvaluationState(),
            currentTick = 30L,
            lastHitTick = 30L
        )
        assertEquals(0, failState.currentSignalStrength)
    }

    @Test
    fun `emits configured signal on active shield block and resets after expiry`() {
        val pulseShieldRule = RedstoneRuleConfig(
            triggerMode = RedstoneTriggerMode.SHIELD_BLOCKED,
            outputType = RedstoneOutputType.PULSE,
            fixedSignalStrength = 11,
            pulseDurationTicks = 8
        )

        val unblocked = telemetryWithHit(10, 14.0, 14.0, wasBlockedByShield = false)
        var state = RedstoneSignalEvaluator.evaluate(pulseShieldRule, unblocked, RedstoneEvaluationState(), currentTick = 50L, lastHitTick = 50L)
        assertEquals(0, state.currentSignalStrength)

        val blocked = telemetryWithHit(11, 14.0, 0.0, wasBlockedByShield = true, shieldBlockedAmount = 14.0)
        state = RedstoneSignalEvaluator.evaluate(pulseShieldRule, blocked, state, currentTick = 55L, lastHitTick = 55L)
        assertEquals(11, state.currentSignalStrength)

        // Expires after 8 ticks (55 + 8 = 63)
        state = RedstoneSignalEvaluator.evaluate(pulseShieldRule, blocked, state, currentTick = 63L, lastHitTick = 55L)
        assertEquals(0, state.currentSignalStrength)

        // Continuous inactivity expiry
        val continuousRule = pulseShieldRule.copy(
            outputType = RedstoneOutputType.CONTINUOUS,
            fixedSignalStrength = 14,
            inactivityTimeoutTicks = 20
        )
        val activeCont = RedstoneSignalEvaluator.evaluate(continuousRule, blocked, RedstoneEvaluationState(), currentTick = 100L, lastHitTick = 100L)
        assertEquals(14, activeCont.currentSignalStrength)

        val timedOutCont = RedstoneSignalEvaluator.evaluate(continuousRule, blocked, activeCont, currentTick = 120L, lastHitTick = 100L)
        assertEquals(0, timedOutCont.currentSignalStrength)
    }

    @Test
    fun `coerces DummyConfig behaviorMode by tier and disables future BOSS_ENCOUNTER hook`() {
        val baseShield = DummyConfig(tier = DummyTier.BASE, behaviorMode = DummyBehaviorMode.SHIELD_GUARD).coerced()
        assertEquals(DummyBehaviorMode.PASSIVE, baseShield.effectiveBehaviorMode())
        assertEquals(DummyBehaviorMode.PASSIVE, baseShield.behaviorMode)

        val upgradedShield = DummyConfig(tier = DummyTier.UPGRADED, behaviorMode = DummyBehaviorMode.SHIELD_GUARD).coerced()
        assertEquals(DummyBehaviorMode.SHIELD_GUARD, upgradedShield.effectiveBehaviorMode())
        assertEquals(DummyBehaviorMode.SHIELD_GUARD, upgradedShield.behaviorMode)

        val bossHook = DummyConfig(tier = DummyTier.UPGRADED, behaviorMode = DummyBehaviorMode.BOSS_ENCOUNTER).coerced()
        assertEquals(DummyBehaviorMode.PASSIVE, bossHook.effectiveBehaviorMode())
        assertEquals(DummyBehaviorMode.PASSIVE, bossHook.behaviorMode)
    }
}
