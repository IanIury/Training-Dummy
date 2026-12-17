package org.ian.trainingdummy.platform.block

import com.mojang.serialization.MapCodec
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.ItemInteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.EntityBlock
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape
import net.neoforged.neoforge.network.PacketDistributor
import org.ian.trainingdummy.platform.item.DummyLinkerItem
import org.ian.trainingdummy.platform.network.payloads.OpenDisplayBlockScreenPayload
import org.ian.trainingdummy.platform.registry.ModBlockEntities
import org.ian.trainingdummy.platform.registry.ModDataComponents

class DisplayBlock(properties: Properties) : HorizontalDirectionalBlock(properties), EntityBlock {

    init {
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH))
    }

    override fun codec(): MapCodec<out HorizontalDirectionalBlock> = CODEC

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        builder.add(FACING)
    }

    override fun getStateForPlacement(context: BlockPlaceContext): BlockState =
        defaultBlockState().setValue(FACING, context.horizontalDirection.opposite)

    override fun getShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext): VoxelShape {
        return when (state.getValue(FACING)) {
            Direction.EAST, Direction.WEST -> SHAPE_EW
            else -> SHAPE_NS
        }
    }

    override fun newBlockEntity(pos: BlockPos, state: BlockState): BlockEntity =
        DisplayBlockEntity(pos, state)

    override fun <T : BlockEntity> getTicker(
        level: Level,
        state: BlockState,
        type: BlockEntityType<T>
    ): BlockEntityTicker<T>? {
        if (level.isClientSide) return null
        return if (type == ModBlockEntities.DISPLAY_BLOCK_ENTITY) {
            BlockEntityTicker { lvl, p, st, be ->
                DisplayBlockEntity.tickServer(lvl, p, st, be as DisplayBlockEntity)
            }
        } else null
    }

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
                val be = level.getBlockEntity(pos) as? DisplayBlockEntity
                if (uuid != null && be != null) {
                    be.bindDummy(uuid)
                    level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.7f, 1.15f)
                    player.displayClientMessage(Component.translatable("block.trainingdummy.display_block.linked"), true)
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
            val be = level.getBlockEntity(pos) as? DisplayBlockEntity
            if (be != null) {
                PacketDistributor.sendToPlayer(
                    player,
                    OpenDisplayBlockScreenPayload(
                        blockPos = pos,
                        hasLinkedDummy = be.linkedDummyUuid != null,
                        config = be.displayConfig
                    )
                )
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide)
    }

    companion object {
        val CODEC: MapCodec<DisplayBlock> = simpleCodec(::DisplayBlock)

        private val SHAPE_NS: VoxelShape = Shapes.or(
            box(3.0, 0.0, 5.0, 13.0, 1.3, 11.0),
            box(7.0, 1.0, 7.0, 9.0, 3.3, 9.0),
            box(0.5, 3.3, 7.5, 15.5, 3.8, 8.5)
        )

        private val SHAPE_EW: VoxelShape = Shapes.or(
            box(5.0, 0.0, 3.0, 11.0, 1.3, 13.0),
            box(7.0, 1.0, 7.0, 9.0, 3.3, 9.0),
            box(7.5, 3.3, 0.5, 8.5, 3.8, 15.5)
        )
    }
}
