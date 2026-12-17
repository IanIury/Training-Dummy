package org.ian.trainingdummy.core

import org.ian.trainingdummy.core.engine.ComparisonEngine
import org.ian.trainingdummy.core.engine.DamageBreakdownValidator
import org.ian.trainingdummy.core.model.ComparisonSortMetric
import org.ian.trainingdummy.core.model.HitRecord
import org.ian.trainingdummy.core.model.ProjectileMetrics
import org.ian.trainingdummy.core.model.WeaponDescriptor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class ComparisonEngineTest {

    @Test
    fun `compares melee and ranged projectile weapons side by side`() {
        val engine = ComparisonEngine()
        val sword = WeaponDescriptor("minecraft:netherite_sword", "Netherite Sword", setOf("swords"), isRanged = false)
        val bow = WeaponDescriptor("minecraft:bow", "Power V Bow", setOf("bows"), isRanged = true)

        engine.recordHit(
            HitRecord(
                hitId = 1,
                timestampMs = 1000L,
                attackerId = "p1",
                attackerName = "Ian",
                weapon = sword,
                breakdown = DamageBreakdownValidator.build(12.0, emptyList(), explicitPreMitigationDamage = 12.0, explicitFinalDamage = 12.0)
            )
        )
        engine.recordHit(
            HitRecord(
                hitId = 2,
                timestampMs = 2000L,
                attackerId = "p1",
                attackerName = "Ian",
                weapon = sword,
                breakdown = DamageBreakdownValidator.build(12.0, emptyList(), explicitPreMitigationDamage = 12.0, explicitFinalDamage = 12.0)
            )
        )

        engine.recordHit(
            HitRecord(
                hitId = 3,
                timestampMs = 3000L,
                attackerId = "p1",
                attackerName = "Ian",
                weapon = bow,
                breakdown = DamageBreakdownValidator.build(25.0, emptyList(), explicitPreMitigationDamage = 25.0, explicitFinalDamage = 25.0),
                projectileMetrics = ProjectileMetrics("minecraft:arrow", "Arrow", distanceBlocks = 32.5, impactSpeedBlocksPerTick = 3.0)
            )
        )
        engine.recordHit(
            HitRecord(
                hitId = 4,
                timestampMs = 4000L,
                attackerId = "p1",
                attackerName = "Ian",
                weapon = bow,
                breakdown = DamageBreakdownValidator.build(15.0, emptyList(), explicitPreMitigationDamage = 15.0, explicitFinalDamage = 15.0),
                projectileMetrics = ProjectileMetrics("minecraft:arrow", "Arrow", distanceBlocks = 27.5, impactSpeedBlocksPerTick = 2.5)
            )
        )

        val snap = engine.snapshot(ComparisonSortMetric.AVERAGE_HIT)
        assertEquals(2, snap.entries.size)
        val bowEntry = snap.entries.first()
        assertEquals("minecraft:bow", bowEntry.weapon.itemId)
        assertEquals(20.0, bowEntry.averageDamagePerHit, 0.0001)
        assertEquals(40.0, bowEntry.dps, 0.0001)
        assertNotNull(bowEntry.averageProjectileDistance)
        assertEquals(30.0, bowEntry.averageProjectileDistance!!, 0.0001)
        assertEquals(55.0, bowEntry.averageProjectileSpeedBps!!, 0.0001)

        val swordEntry = snap.entries[1]
        assertEquals(100.0, swordEntry.consistencyScore, 0.0001)
        assertEquals(engine.weaponKeyFor(sword), snap.bestByConsistencyKey)
        assertEquals(engine.weaponKeyFor(bow), snap.bestByDpsKey)
        assertEquals(-40.0, snap.dpsDeltaPercentFromBest(engine.weaponKeyFor(sword)), 0.0001)
    }

    @Test
    fun `sliding comparison uses unarmed baseline on first hit then pairs consecutive hits`() {
        val sword = HitRecord(
            hitId = 1,
            timestampMs = 100L,
            attackerId = "p1",
            attackerName = "Ian",
            weapon = WeaponDescriptor("minecraft:iron_sword", "Iron Sword", setOf("swords")),
            breakdown = DamageBreakdownValidator.build(6.0, emptyList(), explicitPreMitigationDamage = 6.0, explicitFinalDamage = 6.0)
        )
        val firstPair = ComparisonEngine.updateSlidingComparisonPair(emptyList(), sword)
        val resolvedFirst = ComparisonEngine.resolveSlidingPairWithBaseline(firstPair)
        assertNotNull(resolvedFirst)
        assertEquals("Iron Sword", resolvedFirst.first.weapon.displayName)
        assertEquals(ComparisonEngine.DEFAULT_UNARMED_BASELINE_HIT.weapon.itemId, resolvedFirst.second.weapon.itemId)
        assertEquals(1.0, resolvedFirst.second.finalDamage, 0.0001)

        val bow = HitRecord(
            hitId = 2,
            timestampMs = 200L,
            attackerId = "p1",
            attackerName = "Ian",
            weapon = WeaponDescriptor("minecraft:bow", "Bow", setOf("bows")),
            breakdown = DamageBreakdownValidator.build(9.5, emptyList(), explicitPreMitigationDamage = 9.5, explicitFinalDamage = 9.5)
        )
        val secondPair = ComparisonEngine.updateSlidingComparisonPair(firstPair, bow)
        val resolvedSecond = ComparisonEngine.resolveSlidingPairWithBaseline(secondPair)
        assertNotNull(resolvedSecond)
        assertEquals("Bow", resolvedSecond.first.weapon.displayName)
        assertEquals("Iron Sword", resolvedSecond.second.weapon.displayName)
    }
}
