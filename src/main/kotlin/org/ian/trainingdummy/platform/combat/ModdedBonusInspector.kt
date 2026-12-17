package org.ian.trainingdummy.platform.combat

import net.minecraft.core.registries.Registries
import net.minecraft.server.level.ServerLevel
import net.minecraft.tags.DamageTypeTags
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.enchantment.EnchantmentHelper
import org.apache.commons.lang3.mutable.MutableFloat
import org.ian.trainingdummy.core.model.DamageCategory
import org.ian.trainingdummy.core.model.DamageStep
import org.ian.trainingdummy.core.model.DamageStepType
import org.ian.trainingdummy.core.model.DamageTypeDescriptor
import org.ian.trainingdummy.platform.entity.TrainingDummyEntity
import kotlin.math.abs

/**
 * Safely inspects vanilla and modded DamageTypes, uncapped enchantments, attributes, and status effects.
 */
object ModdedBonusInspector {

    fun describeDamageType(level: ServerLevel, source: DamageSource): DamageTypeDescriptor {
        val holder = source.typeHolder()
        val id = holder.unwrapKey()
            .map { it.location().toString() }
            .orElseGet { source.msgId }

        val lower = id.lowercase()
        val bypassesArmor = source.`is`(DamageTypeTags.BYPASSES_ARMOR)
        val bypassesShield = source.`is`(DamageTypeTags.BYPASSES_SHIELD)
        val bypassesEnchants = source.`is`(DamageTypeTags.BYPASSES_ENCHANTMENTS)

        val category = when {
            bypassesArmor && bypassesEnchants && ("void" in lower || "out_of_world" in lower || "true" in lower) ->
                DamageCategory.TRUE_DAMAGE
            source.`is`(DamageTypeTags.IS_PROJECTILE) ->
                DamageCategory.PROJECTILE
            source.`is`(DamageTypeTags.IS_FIRE) ||
                source.`is`(DamageTypeTags.IS_FREEZING) ||
                source.`is`(DamageTypeTags.IS_LIGHTNING) ||
                "fire" in lower || "frost" in lower || "ice" in lower || "lightning" in lower || "holy" in lower ->
                DamageCategory.ELEMENTAL
            source.`is`(DamageTypeTags.WITCH_RESISTANT_TO) ||
                "magic" in lower || "spell" in lower || "arcane" in lower ->
                DamageCategory.MAGICAL
            else ->
                DamageCategory.PHYSICAL
        }

        val prettyName = id.substringAfter(':')
            .split('_', '.', '/')
            .filter { it.isNotBlank() }
            .joinToString(" ") { part -> part.replaceFirstChar { it.uppercaseChar() } }
            .ifBlank { source.msgId }

        return DamageTypeDescriptor(
            id = id,
            displayName = prettyName,
            category = category,
            bypassesArmor = bypassesArmor,
            bypassesShield = bypassesShield,
            bypassesEnchantments = bypassesEnchants
        )
    }

    fun inspectOffensiveEnchantments(
        level: ServerLevel,
        weapon: ItemStack,
        dummy: TrainingDummyEntity,
        source: DamageSource,
        baseDamage: Float
    ): List<DamageStep> {
        if (weapon.isEmpty) return emptyList()
        val steps = mutableListOf<DamageStep>()
        val enchantments = EnchantmentHelper.getEnchantmentsForCrafting(weapon)
        for (entry in enchantments.entrySet()) {
            val holder = entry.key
            val enchLevel = entry.intValue
            val mutable = MutableFloat(baseDamage)
            holder.value().modifyDamage(level, enchLevel, weapon, dummy, source, mutable)
            val delta = (mutable.toFloat() - baseDamage).toDouble()
            if (abs(delta) > 0.0001) {
                val enchId = holder.unwrapKey().map { it.location().toString() }.orElse("unknown")
                val label = "${holder.value().description().string} $enchLevel"
                steps.add(
                    DamageStep(
                        type = DamageStepType.ENCHANTMENT_OFFENSIVE,
                        label = label,
                        delta = delta,
                        sourceId = enchId,
                        level = enchLevel
                    )
                )
            }
        }
        return steps
    }

    fun inspectDefensiveEnchantments(
        level: ServerLevel,
        dummy: TrainingDummyEntity,
        source: DamageSource,
        totalEnchantReduction: Double
    ): List<DamageStep> {
        if (totalEnchantReduction <= 0.0001) return emptyList()
        val weights = mutableListOf<Triple<String, String, Float>>()
        var totalWeight = 0.0f

        for (slot in net.minecraft.world.entity.EquipmentSlot.entries) {
            if (slot.type != net.minecraft.world.entity.EquipmentSlot.Type.HUMANOID_ARMOR) continue
            val armor = dummy.getItemBySlot(slot)
            if (armor.isEmpty) continue
            val enchantments = EnchantmentHelper.getEnchantmentsForCrafting(armor)
            for (entry in enchantments.entrySet()) {
                val holder = entry.key
                val enchLevel = entry.intValue
                val mutable = MutableFloat(0f)
                holder.value().modifyDamageProtection(level, enchLevel, armor, dummy, source, mutable)
                val protPoints: Float = mutable.toFloat()
                if (protPoints > 0.0001f) {
                    val enchId = holder.unwrapKey().map { it.location().toString() }.orElse("unknown")
                    val label = "${holder.value().description().string} $enchLevel"
                    weights.add(Triple(enchId, label, protPoints))
                    totalWeight += protPoints
                }
            }
        }

        if (weights.isEmpty() || totalWeight <= 0f) {
            return listOf(
                DamageStep(
                    type = DamageStepType.ENCHANTMENT_DEFENSIVE,
                    label = "Defensive Enchantments",
                    delta = -totalEnchantReduction
                )
            )
        }

        return weights.map { (enchId, label, w) ->
            val share = totalEnchantReduction * (w / totalWeight)
            DamageStep(
                type = DamageStepType.ENCHANTMENT_DEFENSIVE,
                label = label,
                delta = -share,
                sourceId = enchId
            )
        }
    }

    fun inspectAttackerEffectsAndAttributes(attacker: LivingEntity?, weapon: ItemStack = ItemStack.EMPTY): List<DamageStep> {
        if (attacker == null) return emptyList()
        val steps = mutableListOf<DamageStep>()

        var effectAttrDelta = 0.0
        val strength = attacker.getEffect(MobEffects.DAMAGE_BOOST)
        if (strength != null) {
            val bonus = (strength.amplifier + 1) * 3.0
            effectAttrDelta += bonus
            steps.add(
                DamageStep(
                    type = DamageStepType.STATUS_EFFECT_BONUS,
                    label = "Strength ${strength.amplifier + 1}",
                    delta = bonus,
                    sourceId = "minecraft:strength",
                    level = strength.amplifier + 1
                )
            )
        }

        val weakness = attacker.getEffect(MobEffects.WEAKNESS)
        if (weakness != null) {
            val penalty = -((weakness.amplifier + 1) * 4.0)
            effectAttrDelta += penalty
            steps.add(
                DamageStep(
                    type = DamageStepType.STATUS_EFFECT_BONUS,
                    label = "Weakness ${weakness.amplifier + 1}",
                    delta = penalty,
                    sourceId = "minecraft:weakness",
                    level = weakness.amplifier + 1
                )
            )
        }

        // Record non-weapon, non-potion attribute bonuses (e.g., Curios, artifacts, modded gear attributes)
        val attackAttr = attacker.getAttribute(Attributes.ATTACK_DAMAGE)
        if (attackAttr != null) {
            val baseWithWeapon = computeBaseAttackDamage(attacker, weapon, attackAttr.baseValue)
            val total = attackAttr.value
            val extra = total - baseWithWeapon - effectAttrDelta
            if (abs(extra) > 0.01) {
                steps.add(
                    DamageStep(
                        type = DamageStepType.ATTRIBUTE_BONUS,
                        label = "Attack Attributes/Relics",
                        delta = extra,
                        sourceId = "minecraft:generic.attack_damage"
                    )
                )
            }
        }

        return steps
    }

    fun computeBaseAttackDamage(attacker: LivingEntity?, weapon: ItemStack, fallbackIncoming: Double): Double {
        if (attacker == null) return fallbackIncoming
        val attr = attacker.getAttribute(Attributes.ATTACK_DAMAGE)
        val base = attr?.baseValue ?: 1.0
        var weaponAdd = 0.0
        var weaponBaseMult = 1.0
        if (!weapon.isEmpty) {
            weapon.forEachModifier(net.minecraft.world.entity.EquipmentSlot.MAINHAND) { holder, mod ->
                if (holder == Attributes.ATTACK_DAMAGE) {
                    when (mod.operation()) {
                        net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE -> weaponAdd += mod.amount()
                        net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_BASE -> weaponBaseMult += mod.amount()
                        net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL -> {}
                    }
                }
            }
        }
        return ((base + weaponAdd) * weaponBaseMult).coerceAtLeast(0.0)
    }
}
