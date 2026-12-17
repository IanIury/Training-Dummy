package org.ian.trainingdummy.core

import org.ian.trainingdummy.core.config.DisplayBlockConfig
import org.ian.trainingdummy.core.engine.ComparisonEngine
import org.ian.trainingdummy.core.engine.DamageAccumulator
import org.ian.trainingdummy.core.engine.DamageBreakdownValidator
import org.ian.trainingdummy.core.engine.HitHistoryRingBuffer
import org.ian.trainingdummy.core.engine.RankingEngine
import org.ian.trainingdummy.core.model.CombatMode
import org.ian.trainingdummy.core.model.DummyTier
import org.ian.trainingdummy.core.model.HitRecord
import org.ian.trainingdummy.core.model.WeaponDescriptor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AccumulatorAndStackTest {

    private fun makeHit(
        id: Long,
        tsMs: Long,
        finalDamage: Double,
        rawDamage: Double = finalDamage,
        weapon: WeaponDescriptor = WeaponDescriptor(
            itemId = "tacz:modern_kinetic_gun",
            displayName = "AKM",
            categories = setOf("guns"),
            isRanged = true,
            serializedStackSnbt = "{id:\"tacz:modern_kinetic_gun\",count:1,components:{\"minecraft:custom_data\":{GunId:\"tacz:ak47\"}}}"
        )
    ): HitRecord = HitRecord(
        hitId = id,
        timestampMs = tsMs,
        attackerId = "p1",
        attackerName = "Tester",
        weapon = weapon,
        breakdown = DamageBreakdownValidator.build(
            rawDamage = rawDamage,
            steps = emptyList(),
            explicitPreMitigationDamage = rawDamage,
            explicitFinalDamage = finalDamage
        )
    )

    @Test
    fun `damage accumulator sums continuously without inactivity reset and resets cleanly`() {
        val acc = DamageAccumulator()
        assertFalse(acc.currentSession.hasData)

        acc.recordHit(makeHit(1, 1_000L, 12.5, 15.0))
        // Even 30 seconds later, Accumulator does NOT auto-reset
        acc.recordHit(makeHit(2, 31_000L, 27.5, 30.0))
        val snap = acc.recordHit(makeHit(3, 41_000L, 20.0, 20.0))

        assertTrue(snap.hasData)
        assertEquals(60.0, snap.totalDamage, 0.0001)
        assertEquals(65.0, snap.totalRawDamage, 0.0001)
        assertEquals(5.0, snap.totalMitigatedDamage, 0.0001)
        assertEquals(3, snap.hitCount)
        assertEquals(27.5, snap.highestHit, 0.0001)
        assertEquals(20.0, snap.averageHit, 0.0001)
        assertEquals(40.0, snap.durationSeconds, 0.0001)
        assertEquals(1.5, snap.averageDps, 0.0001)

        val cleared = acc.reset()
        assertFalse(cleared.hasData)
        assertEquals(0, cleared.hitCount)
        assertEquals(0.0, cleared.totalDamage, 0.0001)
    }

    @Test
    fun `serialized ItemStack payload is preserved through history, comparison, and rankings`() {
        val akmSnbt = "{id:\"tacz:modern_kinetic_gun\",count:1,components:{\"minecraft:custom_data\":{GunId:\"tacz:ak47\"}}}"
        val akm = WeaponDescriptor("tacz:modern_kinetic_gun", "AKM", setOf("guns"), isRanged = true, serializedStackSnbt = akmSnbt)
        val hit = makeHit(1, 1000L, 18.0, 18.0, weapon = akm)

        val history = HitHistoryRingBuffer()
        val histSnap = history.record(hit)
        assertEquals(akmSnbt, histSnap.first().weapon.serializedStackSnbt)

        val comp = ComparisonEngine()
        val compSnap = comp.recordHit(hit)
        assertEquals(akmSnbt, compSnap.entries.first().weapon.serializedStackSnbt)

        val rank = RankingEngine()
        rank.recordHit(hit)
        val singleHits = rank.querySingleHit()
        assertEquals(1, singleHits.size)
        assertEquals(akmSnbt, singleHits.first().weapon.serializedStackSnbt)
    }

    @Test
    fun `accumulator combat mode and display block pitch coercion work as expected`() {
        assertEquals(CombatMode.ACCUMULATOR, CombatMode.fromId("accumulator"))
        assertFalse(DummyTier.BASE.supportsMode(CombatMode.ACCUMULATOR))
        assertTrue(DummyTier.UPGRADED.supportsMode(CombatMode.ACCUMULATOR))

        assertEquals(0.0f, DisplayBlockConfig().panelPitchDeg)
        assertEquals(DisplayBlockConfig.MAX_PITCH_DEG, DisplayBlockConfig(panelPitchDeg = 120f).coerced().panelPitchDeg)
        assertEquals(DisplayBlockConfig.MIN_PITCH_DEG, DisplayBlockConfig(panelPitchDeg = -120f).coerced().panelPitchDeg)
        assertEquals(25.0f, DisplayBlockConfig(panelPitchDeg = 25f).coerced().panelPitchDeg)
    }

    @Test
    fun `ranking entries preserve non-player entity type and pet owner metadata`() {
        val wolfHit = HitRecord(
            hitId = 77L,
            timestampMs = 5_000L,
            attackerId = "wolf-uuid-1",
            attackerName = "Rex",
            weapon = WeaponDescriptor.UNARMED,
            breakdown = DamageBreakdownValidator.build(
                rawDamage = 14.0,
                steps = emptyList(),
                explicitPreMitigationDamage = 14.0,
                explicitFinalDamage = 14.0
            ),
            attackerEntityTypeId = "minecraft:wolf",
            attackerIsPlayer = false,
            ownerName = "IanPlayer"
        )
        val engine = RankingEngine()
        engine.recordHit(wolfHit)
        engine.recordDps(
            wolfHit,
            org.ian.trainingdummy.core.model.DpsSession(
                isActive = true,
                peakDps = 28.0,
                averageDps = 21.0,
                hitCount = 3
            )
        )

        val single = engine.querySingleHit().single()
        assertFalse(single.attackerIsPlayer)
        assertEquals("minecraft:wolf", single.attackerEntityTypeId)
        assertEquals("IanPlayer", single.ownerName)

        val dps = engine.queryDps().single()
        assertFalse(dps.attackerIsPlayer)
        assertEquals("minecraft:wolf", dps.attackerEntityTypeId)
        assertEquals("IanPlayer", dps.ownerName)
    }
}
