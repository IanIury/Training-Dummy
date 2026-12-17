package org.ian.trainingdummy.core

import org.ian.trainingdummy.core.engine.DamageBreakdownValidator
import org.ian.trainingdummy.core.engine.DpsCalculator
import org.ian.trainingdummy.core.model.HitRecord
import org.ian.trainingdummy.core.model.WeaponDescriptor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DpsCalculatorTest {

    private fun hitAt(id: Long, tsMs: Long, finalDamage: Double): HitRecord {
        return HitRecord(
            hitId = id,
            timestampMs = tsMs,
            attackerId = "player-1",
            attackerName = "Tester",
            weapon = WeaponDescriptor("minecraft:iron_sword", "Iron Sword", setOf("minecraft:swords")),
            breakdown = DamageBreakdownValidator.build(
                rawDamage = finalDamage,
                steps = emptyList(),
                explicitPreMitigationDamage = finalDamage,
                explicitFinalDamage = finalDamage
            )
        )
    }

    @Test
    fun `calculates average and peak DPS over combat duration`() {
        val calc = DpsCalculator(windowMs = 5000L, inactivityResetMs = 5000L)

        val s1 = calc.recordHit(hitAt(1, 1000L, 20.0))
        assertTrue(s1.isActive)
        assertEquals(20.0, s1.totalDamage, 0.0001)
        assertEquals(20.0, s1.averageDps, 0.0001)

        val s2 = calc.recordHit(hitAt(2, 2000L, 20.0))
        assertEquals(40.0, s2.totalDamage, 0.0001)
        assertEquals(40.0, s2.averageDps, 0.0001)

        val s3 = calc.recordHit(hitAt(3, 3000L, 20.0))
        assertEquals(60.0, s3.totalDamage, 0.0001)
        assertEquals(30.0, s3.averageDps, 0.0001)
        assertEquals(30.0, s3.currentWindowDps, 0.0001)
        assertEquals(40.0, s3.peakDps, 0.0001)
    }

    @Test
    fun `auto resets after configured inactivity window`() {
        val calc = DpsCalculator(windowMs = 4000L, inactivityResetMs = 3000L)

        calc.recordHit(hitAt(1, 1000L, 50.0))
        assertFalse(calc.tick(3500L))
        assertTrue(calc.currentSession.isActive)

        // Reaching inactivity threshold resets session
        assertTrue(calc.tick(4000L))
        assertFalse(calc.currentSession.isActive)
        assertEquals(0, calc.currentSession.hitCount)

        // New hit after long gap starts a clean session
        val fresh = calc.recordHit(hitAt(2, 10_000L, 12.0))
        assertEquals(1, fresh.hitCount)
        assertEquals(12.0, fresh.totalDamage, 0.0001)
    }
}
