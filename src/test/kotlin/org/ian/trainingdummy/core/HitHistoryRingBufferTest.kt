package org.ian.trainingdummy.core

import org.ian.trainingdummy.core.config.SidePanelConfig
import org.ian.trainingdummy.core.engine.DamageBreakdownValidator
import org.ian.trainingdummy.core.engine.HitHistoryRingBuffer
import org.ian.trainingdummy.core.model.DamageCategory
import org.ian.trainingdummy.core.model.DamageStep
import org.ian.trainingdummy.core.model.DamageStepType
import org.ian.trainingdummy.core.model.DamageTypeDescriptor
import org.ian.trainingdummy.core.model.DummyTier
import org.ian.trainingdummy.core.model.HitRecord
import org.ian.trainingdummy.core.model.WeaponDescriptor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HitHistoryRingBufferTest {

    private fun fakeHit(
        id: Long,
        weaponId: String,
        weaponName: String,
        finalDamage: Double,
        rawDamage: Double = finalDamage,
        damageTypeId: String = "minecraft:player_attack",
        isCritical: Boolean = false,
        ts: Long = id * 100L
    ): HitRecord = HitRecord(
        hitId = id,
        timestampMs = ts,
        attackerId = "p1",
        attackerName = "Player1",
        weapon = WeaponDescriptor(weaponId, weaponName, setOf("swords")),
        breakdown = DamageBreakdownValidator.build(
            rawDamage = rawDamage,
            steps = listOf(DamageStep(DamageStepType.RAW_BASE, "Base", rawDamage)),
            explicitPreMitigationDamage = rawDamage,
            explicitFinalDamage = finalDamage,
            damageType = DamageTypeDescriptor(damageTypeId, damageTypeId, DamageCategory.PHYSICAL),
            isCritical = isCritical,
            criticalMultiplier = if (isCritical) 1.5 else 1.0
        )
    )

    @Test
    fun `groups identical hits moves existing card to top and increments count`() {
        val ring = HitHistoryRingBuffer(capacity = 8)

        ring.record(fakeHit(1, "tacz:modern_kinetic_gun", "AWP", 24.0, damageTypeId = "tacz:bullet"))
        ring.record(fakeHit(2, "tacz:modern_kinetic_gun", "AWP", 4.5, damageTypeId = "minecraft:on_fire"))
        // Identical ballistic hit arrives again -> should move AWP 24.0 back to index 0 with count x2
        val snap = ring.record(fakeHit(3, "tacz:modern_kinetic_gun", "AWP", 24.0, damageTypeId = "tacz:bullet"))

        assertEquals(2, snap.size)
        assertEquals(24.0, snap[0].finalDamage, 0.001)
        assertEquals(2, snap[0].count)
        assertEquals(4.5, snap[1].finalDamage, 0.001)
        assertEquals(1, snap[1].count)
    }

    @Test
    fun `ring buffer enforces fixed capacity evicting oldest entry`() {
        val ring = HitHistoryRingBuffer(capacity = 5)
        for (i in 1..8) {
            ring.record(fakeHit(i.toLong(), "minecraft:iron_sword", "Iron Sword", i.toDouble()))
        }
        val snap = ring.snapshot()
        assertEquals(5, snap.size)
        assertEquals(8.0, snap[0].finalDamage, 0.001)
        assertEquals(4.0, snap[4].finalDamage, 0.001)
    }

    @Test
    fun `comparison pair tracks strict sliding window of last two hits`() {
        var pair = emptyList<HitRecord>()
        pair = HitHistoryRingBuffer.updateDistinctComparisonPair(
            pair,
            fakeHit(1, "minecraft:iron_sword", "Iron Sword", 12.0, rawDamage = 6.0)
        )
        assertEquals(1, pair.size)
        assertEquals("Iron Sword", pair[0].weapon.displayName)

        pair = HitHistoryRingBuffer.updateDistinctComparisonPair(
            pair,
            fakeHit(2, "minecraft:netherite_sword", "Netherite Sword", 10.0, rawDamage = 8.0)
        )
        assertEquals(2, pair.size)
        assertEquals("Netherite Sword", pair[0].weapon.displayName)
        assertEquals("Iron Sword", pair[1].weapon.displayName)

        // Hit 3 shifts to strict sliding pair [Hit 3, Hit 2]
        pair = HitHistoryRingBuffer.updateDistinctComparisonPair(
            pair,
            fakeHit(3, "minecraft:diamond_axe", "Diamond Axe", 14.0, rawDamage = 9.0)
        )
        assertEquals(2, pair.size)
        assertEquals("Diamond Axe", pair[0].weapon.displayName)
        assertEquals("Netherite Sword", pair[1].weapon.displayName)

        // Hit 4 with same weapon still compares Hit 4 vs Hit 3
        pair = HitHistoryRingBuffer.updateDistinctComparisonPair(
            pair,
            fakeHit(4, "minecraft:diamond_axe", "Diamond Axe", 11.0, rawDamage = 9.0)
        )
        assertEquals(2, pair.size)
        assertEquals(11.0, pair[0].finalDamage, 0.001)
        assertEquals(14.0, pair[1].finalDamage, 0.001)
    }

    @Test
    fun `base tier unlocks equipment and side panel defaults to 10 second timeout`() {
        assertTrue(DummyTier.BASE.supportsEquipment)
        assertEquals(10.0f, SidePanelConfig().displayTimeoutSeconds)
        assertEquals(2.0f, SidePanelConfig(displayTimeoutSeconds = 0.2f).coerced().displayTimeoutSeconds)
    }
}
