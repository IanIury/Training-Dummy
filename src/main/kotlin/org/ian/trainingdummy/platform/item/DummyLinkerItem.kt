package org.ian.trainingdummy.platform.item

import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.component.CustomData
import org.ian.trainingdummy.platform.entity.TrainingDummyEntity
import org.ian.trainingdummy.platform.registry.ModDataComponents
import java.util.UUID

/**
 * Tool to bind Training Dummies to DisplayBlock and DummyManagementBlock.
 */
class DummyLinkerItem(properties: Properties) : Item(properties) {

    override fun interactLivingEntity(
        stack: ItemStack,
        player: Player,
        interactionTarget: LivingEntity,
        usedHand: InteractionHand
    ): InteractionResult {
        if (interactionTarget is TrainingDummyEntity) {
            return bindStackToDummy(stack, player, interactionTarget, usedHand)
        }
        return InteractionResult.PASS
    }

    override fun isFoil(stack: ItemStack): Boolean = getLinkedDummyUuid(stack) != null

    override fun appendHoverText(
        stack: ItemStack,
        context: TooltipContext,
        tooltipComponents: MutableList<Component>,
        tooltipFlag: TooltipFlag
    ) {
        val uuid = getLinkedDummyUuid(stack)
        if (uuid != null) {
            tooltipComponents.add(
                Component.translatable("item.trainingdummy.dummy_linker.tooltip_bound", uuid.toString().take(8))
                    .withStyle(ChatFormatting.AQUA)
            )
            val customTag = stack.get(DataComponents.CUSTOM_DATA)?.copyTag()
            if (customTag != null) {
                val name = customTag.getString("LinkedDummyName")
                if (name.isNotBlank()) {
                    tooltipComponents.add(Component.translatable("item.trainingdummy.dummy_linker.tooltip_target", name).withStyle(ChatFormatting.GRAY))
                }
                if (customTag.contains("LinkedDummyX")) {
                    val bx = kotlin.math.floor(customTag.getDouble("LinkedDummyX")).toInt()
                    val by = kotlin.math.floor(customTag.getDouble("LinkedDummyY")).toInt()
                    val bz = kotlin.math.floor(customTag.getDouble("LinkedDummyZ")).toInt()
                    tooltipComponents.add(Component.translatable("item.trainingdummy.dummy_linker.tooltip_pos", bx, by, bz).withStyle(ChatFormatting.DARK_GRAY))
                }
            }
        } else {
            tooltipComponents.add(Component.translatable("item.trainingdummy.dummy_linker.tooltip_unbound"))
        }
    }

    companion object {
        @JvmStatic
        fun getLinkedDummyUuid(stack: ItemStack): UUID? {
            if (stack.isEmpty || stack.item !is DummyLinkerItem) return null
            stack.get(ModDataComponents.LINKED_DUMMY_UUID)?.let { return it }
            val customTag = stack.get(DataComponents.CUSTOM_DATA)?.copyTag() ?: return null
            return if (customTag.hasUUID("LinkedDummyUuid")) customTag.getUUID("LinkedDummyUuid") else null
        }

        fun bindStackToDummy(
            stack: ItemStack,
            player: Player,
            dummy: TrainingDummyEntity,
            usedHand: InteractionHand
        ): InteractionResult {
            if (!player.level().isClientSide) {
                val updated = stack.copy()
                updated.set(ModDataComponents.LINKED_DUMMY_UUID, dummy.uuid)
                CustomData.update(DataComponents.CUSTOM_DATA, updated) { tag ->
                    tag.putUUID("LinkedDummyUuid", dummy.uuid)
                    tag.putInt("LinkedDummyEntityId", dummy.id)
                    tag.putDouble("LinkedDummyX", dummy.x)
                    tag.putDouble("LinkedDummyY", dummy.y)
                    tag.putDouble("LinkedDummyZ", dummy.z)
                    tag.putString("LinkedDummyName", dummy.displayName?.string ?: "Training Dummy")
                }
                player.setItemInHand(usedHand, updated)
                player.inventory.setChanged()
                player.inventoryMenu.broadcastChanges()
                if (player.containerMenu !== player.inventoryMenu) {
                    player.containerMenu.broadcastChanges()
                }
                player.level().playSound(
                    null,
                    player.blockPosition(),
                    SoundEvents.EXPERIENCE_ORB_PICKUP,
                    SoundSource.PLAYERS,
                    0.45f,
                    1.18f
                )
                player.displayClientMessage(
                    Component.translatable("item.trainingdummy.dummy_linker.bound", dummy.displayName),
                    true
                )
            }
            return InteractionResult.sidedSuccess(player.level().isClientSide)
        }
    }
}
