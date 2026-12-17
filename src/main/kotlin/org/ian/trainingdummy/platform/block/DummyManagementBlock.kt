package org.ian.trainingdummy.platform.block

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.ItemInteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.EntityBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.block.state.properties.IntegerProperty
import net.minecraft.world.phys.BlockHitResult
import net.neoforged.neoforge.network.PacketDistributor
import org.ian.trainingdummy.platform.item.DummyLinkerItem
import org.ian.trainingdummy.platform.network.payloads.OpenManagementBlockScreenPayload
import org.ian.trainingdummy.platform.registry.ModBlockEntities
import org.ian.trainingdummy.platform.registry.ModDataComponents

/**
 * Redstone automation block linkable to one or more Training Dummies.
 */
class DummyManagementBlock(properties: Properties) : Block(properties), EntityBlock {

    init {
        registerDefaultState(stateDefinition.any().setValue(POWER, 0))
    }

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        builder.add(POWER)
    }

    override fun newBlockEntity(pos: BlockPos, state: BlockState): BlockEntity =
        DummyManagementBlockEntity(pos, state)

    override fun <T : BlockEntity> getTicker(
        level: Level,
        state: BlockState,
        type: BlockEntityType<T>
    ): BlockEntityTicker<T>? {
        if (level.isClientSide) return null
        return if (type == ModBlockEntities.DUMMY_MANAGEMENT_BLOCK_ENTITY) {
            BlockEntityTicker { lvl, p, st, be ->
                DummyManagementBlockEntity.tickServer(lvl, p, st, be as DummyManagementBlockEntity)
            }
        } else null
    }

    override fun isSignalSource(state: BlockState): Boolean = true

    override fun getSignal(state: BlockState, level: BlockGetter, pos: BlockPos, direction: Direction): Int =
        state.getValue(POWER)

    override fun getDirectSignal(state: BlockState, level: BlockGetter, pos: BlockPos, direction: Direction): Int =
        state.getValue(POWER)

    override fun useItemOn(
        stack: ItemStack,
        state: BlockState,
        level: Level,
        pos: BlockPos,
        player: Player,
        hand: InteractionHand,
        hitResult: BlockHitResult
    ): ItemInteractionResult {
        if (stack.item is DummyLinkerItem) {
            if (!level.isClientSide) {
                val uuid = DummyLinkerItem.getLinkedDummyUuid(stack)
                val be = level.getBlockEntity(pos) as? DummyManagementBlockEntity
                if (uuid != null && be != null) {
                    val added = be.toggleOrAddDummy(uuid)
                    val key = if (added) {
                        level.playSound(null, pos, net.minecraft.sounds.SoundEvents.NOTE_BLOCK_CHIME.value(), net.minecraft.sounds.SoundSource.BLOCKS, 0.7f, 1.25f)
                        "block.trainingdummy.dummy_management_block.linked"
                    } else {
                        level.playSound(null, pos, net.minecraft.sounds.SoundEvents.LEVER_CLICK, net.minecraft.sounds.SoundSource.BLOCKS, 0.6f, 0.9f)
                        "block.trainingdummy.dummy_management_block.unlinked"
                    }
                    player.displayClientMessage(Component.translatable(key, be.linkedDummies.size), true)
                } else {
                    player.displayClientMessage(Component.translatable("item.trainingdummy.dummy_linker.no_dummy"), true)
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide)
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION
    }

    override fun useWithoutItem(
        state: BlockState,
        level: Level,
        pos: BlockPos,
        player: Player,
        hitResult: BlockHitResult
    ): InteractionResult {
        if (!level.isClientSide && player is ServerPlayer) {
            val be = level.getBlockEntity(pos) as? DummyManagementBlockEntity
            if (be != null) {
                PacketDistributor.sendToPlayer(
                    player,
                    OpenManagementBlockScreenPayload(
                        blockPos = pos,
                        linkedCount = be.linkedDummies.size,
                        currentPower = state.getValue(POWER),
                        ruleConfig = be.ruleConfig
                    )
                )
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide)
    }

    companion object {
        val POWER: IntegerProperty = BlockStateProperties.POWER
    }
}
