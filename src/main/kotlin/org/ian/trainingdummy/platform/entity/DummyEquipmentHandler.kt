package org.ian.trainingdummy.platform.entity

import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.ai.attributes.AttributeSupplier
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.entity.ai.attributes.DefaultAttributes
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ArmorItem
import net.minecraft.world.item.DiggerItem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.MaceItem
import net.minecraft.world.item.ProjectileWeaponItem
import net.minecraft.world.item.SwordItem
import net.minecraft.world.item.TieredItem
import net.minecraft.world.item.TridentItem
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents
import net.minecraft.world.item.enchantment.EnchantmentHelper
import net.minecraft.world.item.enchantment.Enchantments
import net.neoforged.fml.ModList
import net.neoforged.neoforge.common.ItemAbilities
import org.ian.trainingdummy.core.model.CombatMode
import org.ian.trainingdummy.core.model.DummyAttributeDelta
import org.ian.trainingdummy.core.model.DummyEffectInfo
import org.ian.trainingdummy.platform.compat.CuriosCompat
import kotlin.math.abs

/**
 * Resolves valid equipment slots, Curse of Binding rules, player↔dummy swaps,
 * active effect inspection, non-default attribute deltas, and Tank armor signatures.
 */
object DummyEquipmentHandler {

    private val ARMOR_SLOTS = listOf(
        EquipmentSlot.HEAD,
        EquipmentSlot.CHEST,
        EquipmentSlot.LEGS,
        EquipmentSlot.FEET
    )

    private val DEFAULT_DUMMY_ATTRIBUTES: AttributeSupplier by lazy {
        TrainingDummyEntity.createAttributes().build()
    }

    fun targetSlotForItem(stack: ItemStack): EquipmentSlot? {
        if (stack.isEmpty) return null
        if (stack.canPerformAction(ItemAbilities.SHIELD_BLOCK)) {
            return EquipmentSlot.OFFHAND
        }
        val item = stack.item
        if (item is ArmorItem) {
            return item.equipmentSlot
        }
        if (item is SwordItem || stack.canPerformAction(ItemAbilities.SWORD_SWEEP)) {
            return EquipmentSlot.MAINHAND
        }
        return null
    }

    fun isShield(stack: ItemStack): Boolean =
        !stack.isEmpty && stack.canPerformAction(ItemAbilities.SHIELD_BLOCK)

    fun isWeaponOrTool(stack: ItemStack): Boolean {
        if (stack.isEmpty) return false
        val item = stack.item
        if (item is SwordItem || item is TieredItem || item is DiggerItem || item is ProjectileWeaponItem ||
            item is TridentItem || item is MaceItem || stack.canPerformAction(ItemAbilities.SWORD_SWEEP)
        ) {
            return true
        }
        var hasAttackBonus = false
        stack.forEachModifier(EquipmentSlot.MAINHAND) { attrHolder, modifier ->
            if (attrHolder == Attributes.ATTACK_DAMAGE && modifier.amount() > 0.0) {
                hasAttackBonus = true
            }
        }
        return hasAttackBonus
    }

    /**
     * Shift+Click quick transfer from Player inventory into the first EMPTY compatible Dummy slot:
     * 1. Matching Armor slot (HEAD/CHEST/LEGS/FEET)
     * 2. Shield into OFFHAND
     * 3. First empty functional compatible Curios slot (if Curios is loaded)
     * 4. Weapon / Tool into MAINHAND (if MAINHAND is empty)
     * Server-authoritative and anti-dupe.
     */
    fun shiftClickEquipFromPlayerInventory(
        player: Player,
        dummy: TrainingDummyEntity,
        playerInvSlot: Int
    ): Pair<Boolean, String?> {
        if (!player.isAlive || player.isRemoved || dummy.isRemoved) return false to null
        if (!dummy.getTier().supportsEquipment) return false to "message.trainingdummy.equip.base_unsupported"
        if (playerInvSlot !in 0 until player.inventory.containerSize) return false to null

        val sourceStack = player.inventory.getItem(playerInvSlot)
        if (sourceStack.isEmpty) return false to null

        // 1. Matching empty Armor slot (HEAD, CHEST, LEGS, FEET)
        val armorSlot = targetSlotForItem(sourceStack)?.takeIf { it.type == EquipmentSlot.Type.HUMANOID_ARMOR }
            ?: ARMOR_SLOTS.firstOrNull { sourceStack.canEquip(it, dummy) }
        if (armorSlot != null && dummy.getItemBySlot(armorSlot).isEmpty) {
            val toEquip = sourceStack.copyWithCount(1)
            if (!player.abilities.instabuild) {
                sourceStack.shrink(1)
            }
            dummy.setItemSlot(armorSlot, toEquip)
            player.inventory.setChanged()
            dummy.broadcastStateToTracking()
            dummy.broadcastDetailsToTracking()
            return true to null
        }

        // 2. Shield into empty OFFHAND slot
        if (isShield(sourceStack) && dummy.getItemBySlot(EquipmentSlot.OFFHAND).isEmpty) {
            val toEquip = sourceStack.copyWithCount(1)
            if (!player.abilities.instabuild) {
                sourceStack.shrink(1)
            }
            dummy.setItemSlot(EquipmentSlot.OFFHAND, toEquip)
            player.inventory.setChanged()
            dummy.broadcastStateToTracking()
            dummy.broadcastDetailsToTracking()
            return true to null
        }

        // 3. First empty functional compatible Curios slot
        if (CuriosCompat.isLoaded() && CuriosCompat.isCurioItem(sourceStack)) {
            dummy.ensureCurioSlotsFrom(player)
            val emptyCurioSlot = dummy.getCurioSlots().firstOrNull { entry ->
                entry.stack.isEmpty && CuriosCompat.canEquipInCurioSlot(player, entry.slotType, entry.slotIndex, sourceStack)
            }
            if (emptyCurioSlot != null) {
                val toEquip = sourceStack.copyWithCount(1)
                if (!player.abilities.instabuild) {
                    sourceStack.shrink(1)
                }
                dummy.setCurioStack(emptyCurioSlot.slotType, emptyCurioSlot.slotIndex, toEquip)
                player.inventory.setChanged()
                dummy.broadcastStateToTracking()
                dummy.broadcastDetailsToTracking()
                return true to null
            }
        }

        // 4. Weapon or Tool into empty MAINHAND slot
        if (dummy.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty && isWeaponOrTool(sourceStack)) {
            val toEquip = sourceStack.copyWithCount(1)
            if (!player.abilities.instabuild) {
                sourceStack.shrink(1)
            }
            dummy.setItemSlot(EquipmentSlot.MAINHAND, toEquip)
            player.inventory.setChanged()
            dummy.broadcastStateToTracking()
            dummy.broadcastDetailsToTracking()
            return true to null
        }

        return false to null
    }

    fun hasBindingCurse(stack: ItemStack): Boolean {
        if (stack.isEmpty) return false
        if (EnchantmentHelper.has(stack, EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE)) {
            return true
        }
        return EnchantmentHelper.getEnchantmentsForCrafting(stack).entrySet().any { entry ->
            entry.key.`is`(Enchantments.BINDING_CURSE)
        }
    }

    fun canRemoveFromDummy(dummy: TrainingDummyEntity, stack: ItemStack): Boolean {
        if (!hasBindingCurse(stack)) return true
        return dummy.dummyConfig.effectiveMode() == CombatMode.ADVANCED
    }

    fun canRemoveFromPlayer(stack: ItemStack): Boolean = !hasBindingCurse(stack)

    /**
     * Quick-swaps equipped armor (and optionally Curios/Artifacts) between Player and Dummy.
     * Respects Curse of Binding rules:
     * - Player items with Curse of Binding are NEVER removed/swapped.
     * - Dummy items with Curse of Binding are only removed/swapped when Dummy is in ADVANCED mode.
     * Returns a status feedback message if any slot was skipped or if swap succeeded.
     */
    fun quickSwapWithPlayer(
        player: Player,
        dummy: TrainingDummyEntity,
        includeCurios: Boolean
    ): Pair<Boolean, String?> {
        if (!player.isAlive || player.isRemoved || dummy.isRemoved) return false to null
        if (!dummy.getTier().supportsEquipment) {
            return false to "message.trainingdummy.equip.base_unsupported"
        }

        var swappedCount = 0
        var blockedByBindingPlayer = false
        var blockedByBindingDummy = false

        for (slot in ARMOR_SLOTS) {
            val playerStack = player.getItemBySlot(slot)
            val dummyStack = dummy.getItemBySlot(slot)
            if (playerStack.isEmpty && dummyStack.isEmpty) continue

            if (!canRemoveFromPlayer(playerStack)) {
                blockedByBindingPlayer = true
                continue
            }
            if (!canRemoveFromDummy(dummy, dummyStack)) {
                blockedByBindingDummy = true
                continue
            }

            val pCopy = playerStack.copy()
            val dCopy = dummyStack.copy()
            dummy.setItemSlot(slot, pCopy)
            player.setItemSlot(slot, dCopy)
            swappedCount++
        }

        if (includeCurios && CuriosCompat.isLoaded()) {
            val playerCurios = CuriosCompat.getEntityCurioSlots(player)
            for (pEntry in playerCurios) {
                val pStack = pEntry.stack
                val dStack = dummy.getCurioStack(pEntry.slotType, pEntry.slotIndex)
                if (pStack.isEmpty && dStack.isEmpty) continue

                if (!canRemoveFromPlayer(pStack)) {
                    blockedByBindingPlayer = true
                    continue
                }
                if (!canRemoveFromDummy(dummy, dStack)) {
                    blockedByBindingDummy = true
                    continue
                }

                val pCopy = pStack.copy()
                val dCopy = dStack.copy()
                val okPlayer = CuriosCompat.setEntityCurioSlot(player, pEntry.slotType, pEntry.slotIndex, dCopy)
                if (okPlayer) {
                    dummy.setCurioStack(pEntry.slotType, pEntry.slotIndex, pCopy)
                    swappedCount++
                }
            }
        }

        if (swappedCount > 0) {
            player.inventory.setChanged()
            dummy.broadcastStateToTracking()
            dummy.broadcastDetailsToTracking()
        }

        val msg = when {
            blockedByBindingPlayer && blockedByBindingDummy ->
                "message.trainingdummy.equip.binding_both"
            blockedByBindingPlayer ->
                "message.trainingdummy.equip.binding_player"
            blockedByBindingDummy ->
                "message.trainingdummy.equip.binding_dummy"
            else -> null
        }
        return (swappedCount > 0) to msg
    }

    /**
     * Equips or swaps an item from a player's inventory slot onto a Dummy EquipmentSlot (or auto-resolved slot).
     * MAINHAND and OFFHAND accept any non-empty item freely; armor slots validate slot compatibility.
     */
    fun equipFromPlayerInventorySlot(
        player: Player,
        dummy: TrainingDummyEntity,
        playerInvSlot: Int,
        explicitSlot: EquipmentSlot? = null
    ): Pair<Boolean, String?> {
        if (!player.isAlive || player.isRemoved || dummy.isRemoved) return false to null
        if (!dummy.getTier().supportsEquipment) return false to "message.trainingdummy.equip.base_unsupported"
        if (playerInvSlot !in 0 until player.inventory.containerSize) return false to null

        val sourceStack = player.inventory.getItem(playerInvSlot)
        if (sourceStack.isEmpty) return false to null

        // Auto-equip Curio/Artifact when clicked directly without an explicit EquipmentSlot
        if (explicitSlot == null && CuriosCompat.isLoaded() && CuriosCompat.isCurioItem(sourceStack)) {
            dummy.ensureCurioSlotsFrom(player)
            val targetCurio = CuriosCompat.findTargetCurioSlot(player, dummy.getCurioSlots(), sourceStack)
            if (targetCurio != null) {
                if (!canRemoveFromDummy(dummy, targetCurio.stack)) {
                    return false to "message.trainingdummy.equip.binding_curio"
                }
                val toEquip = sourceStack.copyWithCount(1)
                val previous = targetCurio.stack.copy()
                if (!player.abilities.instabuild && sourceStack.count == 1 && !previous.isEmpty) {
                    player.inventory.setItem(playerInvSlot, previous)
                } else {
                    if (!player.abilities.instabuild) {
                        sourceStack.shrink(1)
                    }
                    if (!previous.isEmpty && !player.abilities.instabuild && !player.inventory.add(previous)) {
                        player.drop(previous, false)
                    }
                }
                dummy.setCurioStack(targetCurio.slotType, targetCurio.slotIndex, toEquip)
                player.inventory.setChanged()
                dummy.broadcastStateToTracking()
                dummy.broadcastDetailsToTracking()
                return true to null
            }
        }

        val targetSlot = explicitSlot ?: targetSlotForItem(sourceStack) ?: EquipmentSlot.MAINHAND
        if (targetSlot.type == EquipmentSlot.Type.HUMANOID_ARMOR) {
            val canEquipInArmor = sourceStack.canEquip(targetSlot, dummy) || targetSlotForItem(sourceStack) == targetSlot
            if (!canEquipInArmor) {
                return false to "message.trainingdummy.equip.invalid_armor_slot"
            }
        }

        val existing = dummy.getItemBySlot(targetSlot).copy()
        if (!canRemoveFromDummy(dummy, existing)) {
            return false to "message.trainingdummy.equip.binding_dummy_remove"
        }

        val toEquip = sourceStack.copyWithCount(1)
        if (!player.abilities.instabuild && sourceStack.count == 1 && !existing.isEmpty) {
            // Atomic 1:1 swap in the same slot prevents item loss or duplication
            player.inventory.setItem(playerInvSlot, existing)
        } else {
            if (!player.abilities.instabuild) {
                sourceStack.shrink(1)
            }
            if (!existing.isEmpty && !player.abilities.instabuild) {
                if (!player.inventory.add(existing)) {
                    player.drop(existing, false)
                }
            }
        }
        dummy.setItemSlot(targetSlot, toEquip)
        player.inventory.setChanged()
        dummy.broadcastStateToTracking()
        dummy.broadcastDetailsToTracking()
        return true to null
    }

    fun unequipDummySlot(
        player: Player,
        dummy: TrainingDummyEntity,
        slot: EquipmentSlot
    ): Pair<Boolean, String?> {
        if (!player.isAlive || player.isRemoved || dummy.isRemoved) return false to null
        val existing = dummy.getItemBySlot(slot)
        if (existing.isEmpty) return false to null
        if (!canRemoveFromDummy(dummy, existing)) {
            return false to "message.trainingdummy.equip.binding_dummy_remove"
        }
        val copy = existing.copy()
        dummy.setItemSlot(slot, ItemStack.EMPTY)
        if (!player.inventory.add(copy)) {
            player.drop(copy, false)
        }
        player.inventory.setChanged()
        dummy.broadcastStateToTracking()
        dummy.broadcastDetailsToTracking()
        return true to null
    }

    fun unequipOrSwapDummyCurio(
        player: Player,
        dummy: TrainingDummyEntity,
        slotType: String,
        slotIndex: Int,
        playerInvSlot: Int? = null,
        isCosmetic: Boolean = false
    ): Pair<Boolean, String?> {
        if (!player.isAlive || player.isRemoved || dummy.isRemoved) return false to null
        if (!dummy.getTier().supportsEquipment || !CuriosCompat.isLoaded()) return false to null
        dummy.ensureCurioSlotsFrom(player)

        val slotEntry = dummy.getCurioSlotEntry(slotType, slotIndex)
        if (isCosmetic && slotEntry != null && !slotEntry.hasCosmetic) {
            return false to "message.trainingdummy.equip.cosmetic_unsupported|$slotType"
        }

        val existing = if (isCosmetic) {
            dummy.getCurioCosmeticStack(slotType, slotIndex)
        } else {
            dummy.getCurioStack(slotType, slotIndex)
        }
        if (!isCosmetic && !canRemoveFromDummy(dummy, existing)) {
            return false to "message.trainingdummy.equip.binding_dummy_remove"
        }

        if (playerInvSlot != null && playerInvSlot in 0 until player.inventory.containerSize) {
            val invStack = player.inventory.getItem(playerInvSlot)
            if (!invStack.isEmpty) {
                if (!CuriosCompat.canEquipInCurioSlot(player, slotType, slotIndex, invStack)) {
                    return false to "message.trainingdummy.equip.incompatible_curio|$slotType"
                }
                val toEquip = invStack.copyWithCount(1)
                val prev = existing.copy()
                if (!player.abilities.instabuild && invStack.count == 1 && !prev.isEmpty) {
                    player.inventory.setItem(playerInvSlot, prev)
                } else {
                    if (!player.abilities.instabuild) {
                        invStack.shrink(1)
                    }
                    if (!prev.isEmpty && !player.abilities.instabuild && !player.inventory.add(prev)) {
                        player.drop(prev, false)
                    }
                }
                if (isCosmetic) {
                    dummy.setCurioCosmeticStack(slotType, slotIndex, toEquip)
                } else {
                    dummy.setCurioStack(slotType, slotIndex, toEquip)
                }
                player.inventory.setChanged()
                dummy.broadcastStateToTracking()
                dummy.broadcastDetailsToTracking()
                return true to null
            }
        }

        if (existing.isEmpty) return false to null
        val prev = existing.copy()
        if (isCosmetic) {
            dummy.setCurioCosmeticStack(slotType, slotIndex, ItemStack.EMPTY)
        } else {
            dummy.setCurioStack(slotType, slotIndex, ItemStack.EMPTY)
        }
        if (!player.inventory.add(prev)) {
            player.drop(prev, false)
        }
        player.inventory.setChanged()
        dummy.broadcastStateToTracking()
        dummy.broadcastDetailsToTracking()
        return true to null
    }

    fun toggleDummyCurioVisibility(
        player: Player,
        dummy: TrainingDummyEntity,
        slotType: String,
        slotIndex: Int
    ): Pair<Boolean, String?> {
        if (!player.isAlive || player.isRemoved || dummy.isRemoved) return false to null
        if (!dummy.getTier().supportsEquipment || !CuriosCompat.isLoaded()) return false to null
        dummy.ensureCurioSlotsFrom(player)
        val changed = dummy.toggleCurioSlotVisibility(slotType, slotIndex)
        if (changed) {
            dummy.broadcastDetailsToTracking()
        }
        return changed to null
    }

    fun inspectActiveEffects(dummy: TrainingDummyEntity): List<DummyEffectInfo> {
        return dummy.activeEffects.mapNotNull { inst ->
            val holder = inst.effect
            val rl = BuiltInRegistries.MOB_EFFECT.getKey(holder.value()) ?: return@mapNotNull null
            val modName = resolveModDisplayName(rl.namespace)
            DummyEffectInfo(
                effectId = rl.toString(),
                displayName = holder.value().displayName.string,
                modName = modName,
                amplifier = inst.amplifier,
                durationTicks = if (inst.isInfiniteDuration) -1 else inst.duration,
                isBeneficial = holder.value().isBeneficial
            )
        }.sortedBy { it.displayName }
    }

    @Suppress("UNCHECKED_CAST")
    fun inspectNonDefaultAttributes(dummy: TrainingDummyEntity): List<DummyAttributeDelta> {
        val mimickedType = dummy.resolveMimickedEntityType()
        val baselineSupplier: AttributeSupplier = if (mimickedType != null && DefaultAttributes.hasSupplier(mimickedType)) {
            DefaultAttributes.getSupplier(mimickedType as EntityType<out LivingEntity>)
        } else {
            DEFAULT_DUMMY_ATTRIBUTES
        }

        val deltas = mutableListOf<DummyAttributeDelta>()
        for (holder in BuiltInRegistries.ATTRIBUTE.holders()) {
            val inst = dummy.getAttribute(holder) ?: continue
            val current = inst.value
            val baseline = if (baselineSupplier.hasAttribute(holder)) {
                baselineSupplier.getValue(holder)
            } else {
                holder.value().defaultValue
            }
            if (abs(current - baseline) > 0.0005) {
                val rl = BuiltInRegistries.ATTRIBUTE.getKey(holder.value()) ?: continue
                deltas.add(
                    DummyAttributeDelta(
                        attributeId = rl.toString(),
                        displayName = Component.translatable(holder.value().descriptionId).string,
                        modName = resolveModDisplayName(rl.namespace),
                        defaultValue = baseline,
                        currentValue = current
                    )
                )
            }
        }
        return deltas.sortedByDescending { abs(it.delta) }
    }

    fun resolveModDisplayName(namespace: String): String {
        if (namespace == "minecraft") return "Minecraft"
        return ModList.get().getModContainerById(namespace)
            .map { it.modInfo.displayName }
            .orElseGet {
                namespace.split('_', '-')
                    .filter { it.isNotBlank() }
                    .joinToString(" ") { it.replaceFirstChar(Char::uppercase) }
            }
    }

    fun inspectPureArmorSetStats(
        level: net.minecraft.server.level.ServerLevel,
        dummy: TrainingDummyEntity
    ): org.ian.trainingdummy.core.model.PureArmorSetStats {
        var armorAdd = 0.0
        var armorBaseMult = 1.0
        var armorTotalMult = 1.0
        var toughAdd = 0.0
        var toughBaseMult = 1.0
        var toughTotalMult = 1.0
        var epfTotal = 0.0

        val genericSource = level.damageSources().generic()
        val sigParts = mutableListOf<String>()
        val nameParts = mutableListOf<String>()

        for (slot in ARMOR_SLOTS) {
            val stack = dummy.getItemBySlot(slot)
            if (stack.isEmpty) continue

            val id = BuiltInRegistries.ITEM.getKey(stack.item).toString()
            val enchants = EnchantmentHelper.getEnchantmentsForCrafting(stack).entrySet()
                .sortedBy { it.key.registeredName }
            val enchSig = enchants.joinToString(",") { "${it.key.registeredName}:${it.intValue}" }
            sigParts.add(if (enchSig.isEmpty()) "${slot.getName()}=$id" else "${slot.getName()}=$id[$enchSig]")
            nameParts.add(stack.hoverName.string)

            stack.forEachModifier(slot) { attrHolder, modifier ->
                val amt = modifier.amount()
                if (attrHolder == net.minecraft.world.entity.ai.attributes.Attributes.ARMOR) {
                    when (modifier.operation()) {
                        net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE -> armorAdd += amt
                        net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_BASE -> armorBaseMult += amt
                        net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL -> armorTotalMult *= (1.0 + amt)
                    }
                } else if (attrHolder == net.minecraft.world.entity.ai.attributes.Attributes.ARMOR_TOUGHNESS) {
                    when (modifier.operation()) {
                        net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE -> toughAdd += amt
                        net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_BASE -> toughBaseMult += amt
                        net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL -> toughTotalMult *= (1.0 + amt)
                    }
                }
            }

            for (entry in enchants) {
                val mutable = org.apache.commons.lang3.mutable.MutableFloat(0f)
                entry.key.value().modifyDamageProtection(level, entry.intValue, stack, dummy, genericSource, mutable)
                epfTotal += mutable.toFloat().coerceAtLeast(0f)
            }
        }

        if (sigParts.isEmpty()) {
            return org.ian.trainingdummy.core.model.PureArmorSetStats()
        }

        val finalArmor = (armorAdd * armorBaseMult * armorTotalMult).coerceAtLeast(0.0)
        val finalToughness = (toughAdd * toughBaseMult * toughTotalMult).coerceAtLeast(0.0)
        val finalEpf = epfTotal.coerceIn(0.0, 20.0)

        val summaryLabel = if (nameParts.size == 4) {
            val firstWord = nameParts.first().substringBefore(' ')
            if (nameParts.all { it.startsWith("$firstWord ") }) {
                "Full $firstWord (4/4)"
            } else {
                nameParts.joinToString(" + ") { it.substringBefore(' ') } + " (4/4)"
            }
        } else {
            nameParts.joinToString(" + ")
        }

        return org.ian.trainingdummy.core.model.PureArmorSetStats(
            signature = sigParts.joinToString("|"),
            summaryLabel = summaryLabel,
            armorPoints = finalArmor,
            armorToughness = finalToughness,
            protectionEpf = finalEpf
        )
    }

    fun buildArmorProfileSignature(dummy: TrainingDummyEntity): String {
        val parts = (ARMOR_SLOTS + EquipmentSlot.OFFHAND).mapNotNull { slot ->
            val stack = dummy.getItemBySlot(slot)
            if (stack.isEmpty) {
                null
            } else {
                val id = BuiltInRegistries.ITEM.getKey(stack.item).toString()
                val enchants = EnchantmentHelper.getEnchantmentsForCrafting(stack).entrySet()
                    .sortedBy { it.key.registeredName }
                    .joinToString(",") { "${it.key.registeredName}:${it.intValue}" }
                if (enchants.isEmpty()) "${slot.getName()}=$id" else "${slot.getName()}=$id[$enchants]"
            }
        }.toMutableList()

        val curioParts = dummy.getCurioSlots().filter { !it.stack.isEmpty }.map { entry ->
            val id = BuiltInRegistries.ITEM.getKey(entry.stack.item).toString()
            "curio:${entry.slotType}[${entry.slotIndex}]=$id"
        }
        parts.addAll(curioParts)
        return if (parts.isEmpty()) "unarmored" else parts.joinToString("|")
    }

    fun hasAnyEquipment(dummy: TrainingDummyEntity): Boolean {
        if (EquipmentSlot.entries.any { !dummy.getItemBySlot(it).isEmpty }) return true
        return dummy.getCurioSlots().any { !it.stack.isEmpty }
    }
}
