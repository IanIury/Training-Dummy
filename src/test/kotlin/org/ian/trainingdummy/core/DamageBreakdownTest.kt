package org.ian.trainingdummy.core

import org.ian.trainingdummy.core.engine.DamageBreakdownValidator
import org.ian.trainingdummy.core.model.DamageCategory
import org.ian.trainingdummy.core.model.DamageStep
import org.ian.trainingdummy.core.model.DamageStepType
import org.ian.trainingdummy.core.model.DamageTypeDescriptor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DamageBreakdownTest {

    @Test
    fun `builds breakdown with uncapped enchantments relics crit and mitigations`() {
        val steps = listOf(
            DamageStep(
                type = DamageStepType.ENCHANTMENT_OFFENSIVE,
                label = "Sharpness XXV",
                delta = 13.0,
                sourceId = "minecraft:sharpness",
                level = 25
            ),
            DamageStep(
                type = DamageStepType.RELIC_OR_ARTIFACT_BONUS,
                label = "Berserker Ring",
                delta = 5.0,
                sourceId = "artifacts:berserker_ring"
            ),
            DamageStep(
                type = DamageStepType.CRITICAL_MULTIPLIER,
                label = "Critical Hit",
                delta = 13.0,
                multiplier = 1.5
            ),
            DamageStep(
                type = DamageStepType.ARMOR_MITIGATION,
                label = "Armor + Toughness",
                delta = -12.0
            ),
            DamageStep(
                type = DamageStepType.ENCHANTMENT_DEFENSIVE,
                label = "Protection X",
                delta = -8.0,
                sourceId = "minecraft:protection",
                level = 10
            ),
            DamageStep(
                type = DamageStepType.SHIELD_BLOCK,
                label = "Shield Block",
                delta = -4.0
            )
        )

        val breakdown = DamageBreakdownValidator.build(
            rawDamage = 8.0,
            steps = steps,
            damageType = DamageTypeDescriptor("irons_spellbooks:fire_magic", "Fire Magic", DamageCategory.MAGICAL),
            isCritical = true,
            criticalMultiplier = 1.5,
            wasBlockedByShield = true,
            shieldBlockedAmount = 4.0
        )

        assertEquals(8.0, breakdown.rawDamage, 0.0001)
        assertEquals(39.0, breakdown.preMitigationDamage, 0.0001)
        assertEquals(15.0, breakdown.finalDamage, 0.0001)
        assertEquals(24.0, breakdown.mitigatedDamage, 0.0001)
        assertEquals(13.0, breakdown.offensiveEnchantmentBonus, 0.0001)
        assertEquals(12.0, breakdown.armorMitigation, 0.0001)
        assertEquals(8.0, breakdown.defensiveEnchantmentMitigation, 0.0001)
        assertTrue(breakdown.wasBlockedByShield)
        assertEquals(4.0, breakdown.shieldBlockedAmount, 0.0001)
        assertTrue(breakdown.steps.any { it.type == DamageStepType.RAW_BASE })
    }

    @Test
    fun `respects explicit preMitigation and final damage from platform hooks`() {
        val breakdown = DamageBreakdownValidator.build(
            rawDamage = 10.0,
            steps = listOf(
                DamageStep(DamageStepType.CUSTOM_DAMAGE_MODIFIER, "Modded Multiplier", delta = 90.0),
                DamageStep(DamageStepType.ARMOR_MITIGATION, "Heavy Armor", delta = -81.0)
            ),
            explicitPreMitigationDamage = 100.0,
            explicitFinalDamage = 19.0
        )

        assertEquals(100.0, breakdown.preMitigationDamage, 0.0001)
        assertEquals(19.0, breakdown.finalDamage, 0.0001)
        assertEquals(81.0, breakdown.mitigatedDamage, 0.0001)
        assertEquals(81.0, breakdown.mitigationPercent, 0.0001)
    }
}
