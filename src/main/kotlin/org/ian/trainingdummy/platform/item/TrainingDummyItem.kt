package org.ian.trainingdummy.platform.item

import net.minecraft.ChatFormatting
import net.minecraft.core.Direction
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.util.Mth
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.gameevent.GameEvent
import org.ian.trainingdummy.core.model.DummyTier
import org.ian.trainingdummy.platform.entity.DummyEquipmentHandler
import org.ian.trainingdummy.platform.entity.TrainingDummyEntity
import org.ian.trainingdummy.platform.registry.ModDataComponents
import org.ian.trainingdummy.platform.registry.ModEntities

class TrainingDummyItem(
    properties: Properties,
    val initialTier: DummyTier = DummyTier.BASE
) : Item(properties) {

    override fun useOn(context: UseOnContext): InteractionResult {
        val direction = context.clickedFace
        if (direction == Direction.DOWN) {
            return InteractionResult.FAIL
        }

        val level = context.level
        val placePos = context.clickedPos.relative(direction)
        val stack = context.itemInHand

        if (level is ServerLevel) {
            val dummy = ModEntities.TRAINING_DUMMY.create(level) ?: return InteractionResult.FAIL
            val x = placePos.x + 0.5
            val y = placePos.y.toDouble()
            val z = placePos.z + 0.5
            val yaw = Mth.wrapDegrees(context.rotation + 180.0f)
            dummy.moveTo(x, y, z, yaw, 0.0f)
            dummy.yHeadRot = yaw
            dummy.yBodyRot = yaw

            if (!level.noCollision(dummy, dummy.boundingBox)) {
                return InteractionResult.FAIL
            }

            val data = stack.get(ModDataComponents.DUMMY_DATA)
            if (data != null) {
                val resolvedTier = if (data.tier == DummyTier.BASE && initialTier != DummyTier.BASE) initialTier else data.tier
                dummy.applyItemData(data.copy(tier = resolvedTier))
            } else if (initialTier != DummyTier.BASE) {
                dummy.upgradeTo(initialTier)
            }

            if (stack.has(DataComponents.CUSTOM_NAME)) {
                dummy.customName = stack.hoverName
            }

            level.addFreshEntity(dummy)
            level.broadcastEntityEvent(dummy, 42.toByte())
            level.playSound(null, dummy.x, dummy.y, dummy.z, SoundEvents.ARMOR_STAND_PLACE, SoundSource.BLOCKS, 0.75f, 0.8f)
            dummy.gameEvent(GameEvent.ENTITY_PLACE, context.player)

            if (context.player?.abilities?.instabuild != true) {
                stack.shrink(1)
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide)
    }

    override fun interactLivingEntity(
        stack: ItemStack,
        player: Player,
        interactionTarget: LivingEntity,
        usedHand: InteractionHand
    ): InteractionResult {
        if (interactionTarget !is TrainingDummyEntity || usedHand != InteractionHand.MAIN_HAND) {
            return super.interactLivingEntity(stack, player, interactionTarget, usedHand)
        }

        if (!player.level().isClientSide) {
            if (!interactionTarget.getTier().supportsEquipment) {
                player.displayClientMessage(
                    Component.translatable("message.trainingdummy.item.base_no_swap"),
                    true
                )
                return InteractionResult.CONSUME
            }

            interactionTarget.ensureCurioSlotsFrom(player)
            val rawItemData = stack.get(ModDataComponents.DUMMY_DATA) ?: DummyItemData(tier = initialTier)
            val itemCustomName = if (rawItemData.customName.isNotBlank()) {
                rawItemData.customName
            } else if (stack.has(DataComponents.CUSTOM_NAME)) {
                stack.hoverName.string
            } else {
                ""
            }

            val worldData = interactionTarget.exportItemData()
            var blockedBinding = false
            var swappedAnything = false

            // Swap 4 armor slots
            val newWorldArmor = MutableList(4) { ItemStack.EMPTY }
            val newItemArmor = MutableList(4) { ItemStack.EMPTY }
            for (i in 0 until 4) {
                val wStack = worldData.armor.getOrElse(i) { ItemStack.EMPTY }
                val iStack = rawItemData.armor.getOrElse(i) { ItemStack.EMPTY }
                if (!DummyEquipmentHandler.canRemoveFromDummy(interactionTarget, wStack)) {
                    newWorldArmor[i] = wStack.copy()
                    newItemArmor[i] = iStack.copy()
                    blockedBinding = true
                } else {
                    newWorldArmor[i] = iStack.copy()
                    newItemArmor[i] = wStack.copy()
                    if (!wStack.isEmpty || !iStack.isEmpty) swappedAnything = true
                }
            }

            // Swap 2 hand slots
            val newWorldHands = MutableList(2) { ItemStack.EMPTY }
            val newItemHands = MutableList(2) { ItemStack.EMPTY }
            for (i in 0 until 2) {
                val wStack = worldData.hands.getOrElse(i) { ItemStack.EMPTY }
                val iStack = rawItemData.hands.getOrElse(i) { ItemStack.EMPTY }
                if (!DummyEquipmentHandler.canRemoveFromDummy(interactionTarget, wStack)) {
                    newWorldHands[i] = wStack.copy()
                    newItemHands[i] = iStack.copy()
                    blockedBinding = true
                } else {
                    newWorldHands[i] = iStack.copy()
                    newItemHands[i] = wStack.copy()
                    if (!wStack.isEmpty || !iStack.isEmpty) swappedAnything = true
                }
            }

            // Swap Curios/Artifacts
            val worldCurioMap = worldData.curios.associateBy { it.slotType to it.slotIndex }.toMutableMap()
            val itemCurioMap = rawItemData.curios.associateBy { it.slotType to it.slotIndex }.toMutableMap()
            val allCurioKeys = (worldCurioMap.keys + itemCurioMap.keys).distinct()
            val newWorldCurios = mutableListOf<CurioStackRecord>()
            val newItemCurios = mutableListOf<CurioStackRecord>()

            for (key in allCurioKeys) {
                val wRec = worldCurioMap[key]
                val iRec = itemCurioMap[key]
                val wStack = wRec?.stack ?: ItemStack.EMPTY
                val iStack = iRec?.stack ?: ItemStack.EMPTY
                if (!DummyEquipmentHandler.canRemoveFromDummy(interactionTarget, wStack)) {
                    newWorldCurios.add(CurioStackRecord(key.first, key.second, wStack.copy()))
                    if (iRec != null) newItemCurios.add(CurioStackRecord(key.first, key.second, iStack.copy()))
                    blockedBinding = true
                } else {
                    if (wRec != null || !iStack.isEmpty) {
                        newWorldCurios.add(CurioStackRecord(key.first, key.second, iStack.copy()))
                    }
                    if (!wStack.isEmpty) {
                        newItemCurios.add(CurioStackRecord(key.first, key.second, wStack.copy()))
                    }
                    if (!wStack.isEmpty || !iStack.isEmpty) swappedAnything = true
                }
            }

            // Apply swapped armor/hands/curios to world Dummy
            for (i in 0 until 4) {
                val slot = EquipmentSlot.entries.firstOrNull { it.type == EquipmentSlot.Type.HUMANOID_ARMOR && it.index == i }
                if (slot != null) interactionTarget.setItemSlot(slot, newWorldArmor[i])
            }
            for (i in 0 until 2) {
                val slot = EquipmentSlot.entries.firstOrNull { it.type == EquipmentSlot.Type.HAND && it.index == i }
                if (slot != null) interactionTarget.setItemSlot(slot, newWorldHands[i])
            }
            interactionTarget.applyCurioRecords(newWorldCurios)

            if (itemCustomName.isNotBlank()) {
                interactionTarget.customName = Component.literal(itemCustomName)
            } else {
                interactionTarget.customName = null
            }

            interactionTarget.broadcastStateToTracking()
            interactionTarget.broadcastDetailsToTracking()

            val newItemData = rawItemData.copy(
                armor = newItemArmor,
                hands = newItemHands,
                curios = newItemCurios,
                customName = worldData.customName
            )

            val writeTarget: ItemStack = if (stack.count > 1) {
                val split = stack.copyWithCount(1)
                stack.shrink(1)
                split
            } else {
                stack
            }

            if (newItemData.hasAnyEquipmentOrConfig()) {
                writeTarget.set(ModDataComponents.DUMMY_DATA, newItemData)
            } else {
                writeTarget.remove(ModDataComponents.DUMMY_DATA)
            }

            if (worldData.customName.isNotBlank()) {
                writeTarget.set(DataComponents.CUSTOM_NAME, Component.literal(worldData.customName))
            } else {
                writeTarget.remove(DataComponents.CUSTOM_NAME)
            }

            if (writeTarget !== stack) {
                if (!player.inventory.add(writeTarget)) {
                    player.drop(writeTarget, false)
                }
            }

            if (swappedAnything) {
                interactionTarget.playSound(SoundEvents.ARMOR_EQUIP_GENERIC.value(), 0.85f, 1.0f)
            }
            val msgComp = when {
                blockedBinding -> Component.translatable("message.trainingdummy.item.partial_binding_swap")
                swappedAnything -> Component.translatable("message.trainingdummy.item.swapped_gear")
                else -> Component.translatable("message.trainingdummy.item.nothing_to_swap")
            }
            player.displayClientMessage(msgComp, true)
        }
        return InteractionResult.sidedSuccess(player.level().isClientSide)
    }

    override fun appendHoverText(
        stack: ItemStack,
        context: TooltipContext,
        tooltipComponents: MutableList<Component>,
        tooltipFlag: TooltipFlag
    ) {
        super.appendHoverText(stack, context, tooltipComponents, tooltipFlag)
        val data = stack.get(ModDataComponents.DUMMY_DATA)
        val tier = data?.tier ?: initialTier
        val tierColor = if (tier.supportsRankings) ChatFormatting.AQUA else ChatFormatting.GRAY
        tooltipComponents.add(Component.translatable("item.trainingdummy.training_dummy.tooltip_tier", tier.name).withStyle(tierColor))

        if (data != null) {
            if (!data.config.mimicryProfile.isDefaultDummy) {
                tooltipComponents.add(
                    Component.translatable("item.trainingdummy.training_dummy.tooltip_mimic", data.config.mimicryProfile.displayName)
                        .withStyle(ChatFormatting.LIGHT_PURPLE)
                )
            }
            val gearCount = data.armor.count { !it.isEmpty } + data.hands.count { !it.isEmpty }
            val curioCount = data.curios.count { !it.stack.isEmpty }
            if (gearCount > 0 || curioCount > 0) {
                if (curioCount > 0) {
                    tooltipComponents.add(
                        Component.translatable("item.trainingdummy.training_dummy.tooltip_equipped_curios", gearCount, curioCount)
                            .withStyle(ChatFormatting.GREEN)
                    )
                } else {
                    tooltipComponents.add(
                        Component.translatable("item.trainingdummy.training_dummy.tooltip_equipped", gearCount)
                            .withStyle(ChatFormatting.GREEN)
                    )
                }
            }
        }
        tooltipComponents.add(
            Component.translatable("item.trainingdummy.training_dummy.tooltip_swap").withStyle(ChatFormatting.DARK_GRAY)
        )
    }
}
