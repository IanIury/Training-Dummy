package org.ian.trainingdummy.platform.block

import net.minecraft.core.BlockPos
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.Tag
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.ClientGamePacketListener
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState
import org.ian.trainingdummy.core.config.RedstoneOutputType
import org.ian.trainingdummy.core.config.RedstoneRuleConfig
import org.ian.trainingdummy.core.config.RedstoneTriggerMode
import org.ian.trainingdummy.core.engine.RedstoneEvaluationState
import org.ian.trainingdummy.core.engine.RedstoneSignalEvaluator
import org.ian.trainingdummy.platform.entity.TrainingDummyEntity
import org.ian.trainingdummy.platform.registry.ModBlockEntities
import java.util.UUID

/**
 * BlockEntity for DummyManagementBlock.
 * Evaluates RedstoneSignalEvaluator across one or more linked Training Dummies and updates POWER (0..15).
 */
class DummyManagementBlockEntity(pos: BlockPos, state: BlockState) :
    BlockEntity(ModBlockEntities.DUMMY_MANAGEMENT_BLOCK_ENTITY, pos, state) {

    val linkedDummies: MutableList<UUID> = mutableListOf()
    var ruleConfig: RedstoneRuleConfig = RedstoneRuleConfig()
        private set

    private val evalStates = mutableMapOf<UUID, RedstoneEvaluationState>()

    fun toggleOrAddDummy(uuid: UUID): Boolean {
        val added: Boolean
        if (linkedDummies.contains(uuid)) {
            linkedDummies.remove(uuid)
            evalStates.remove(uuid)
            added = false
        } else {
            linkedDummies.add(uuid)
            added = true
        }
        setChanged()
        syncToClients()
        return added
    }

    fun clearLinks() {
        linkedDummies.clear()
        evalStates.clear()
        setChanged()
        syncToClients()
    }

    fun updateRuleConfig(newRule: RedstoneRuleConfig) {
        ruleConfig = newRule.coerced()
        evalStates.clear()
        setChanged()
        syncToClients()
    }

    private fun syncToClients() {
        val srv = level as? ServerLevel ?: return
        srv.sendBlockUpdated(worldPosition, blockState, blockState, 3)
    }

    override fun saveAdditional(tag: CompoundTag, registries: HolderLookup.Provider) {
        super.saveAdditional(tag, registries)
        val list = ListTag()
        for (uuid in linkedDummies) {
            list.add(CompoundTag().apply { putUUID("Id", uuid) })
        }
        tag.put("LinkedDummies", list)

        tag.putString("TriggerMode", ruleConfig.triggerMode.name)
        tag.putString("OutputType", ruleConfig.outputType.name)
        tag.putDouble("MinVal", ruleConfig.minValue)
        tag.putDouble("MaxVal", ruleConfig.maxValue)
        tag.putDouble("Threshold", ruleConfig.thresholdValue)
        tag.putInt("FixedPower", ruleConfig.fixedSignalStrength)
        tag.putInt("PulseTicks", ruleConfig.pulseDurationTicks)
        tag.putInt("IdleTimeout", ruleConfig.inactivityTimeoutTicks)
    }

    override fun loadAdditional(tag: CompoundTag, registries: HolderLookup.Provider) {
        super.loadAdditional(tag, registries)
        linkedDummies.clear()
        if (tag.contains("LinkedDummies", Tag.TAG_LIST.toInt())) {
            val list = tag.getList("LinkedDummies", Tag.TAG_COMPOUND.toInt())
            for (i in 0 until list.size) {
                val c = list.getCompound(i)
                if (c.hasUUID("Id")) {
                    linkedDummies.add(c.getUUID("Id"))
                }
            }
        }
        val mode = runCatching { RedstoneTriggerMode.valueOf(tag.getString("TriggerMode")) }
            .getOrDefault(RedstoneTriggerMode.DAMAGE_THRESHOLD)
        val outType = runCatching { RedstoneOutputType.valueOf(tag.getString("OutputType")) }
            .getOrDefault(RedstoneOutputType.PULSE)
        ruleConfig = RedstoneRuleConfig(
            triggerMode = mode,
            outputType = outType,
            minValue = if (tag.contains("MinVal")) tag.getDouble("MinVal") else 0.0,
            maxValue = if (tag.contains("MaxVal")) tag.getDouble("MaxVal") else 50.0,
            thresholdValue = if (tag.contains("Threshold")) tag.getDouble("Threshold") else 20.0,
            fixedSignalStrength = if (tag.contains("FixedPower")) tag.getInt("FixedPower") else 15,
            pulseDurationTicks = if (tag.contains("PulseTicks")) tag.getInt("PulseTicks") else 10,
            inactivityTimeoutTicks = if (tag.contains("IdleTimeout")) tag.getInt("IdleTimeout") else 100
        ).coerced()
    }

    override fun getUpdateTag(registries: HolderLookup.Provider): CompoundTag = saveWithoutMetadata(registries)

    override fun getUpdatePacket(): Packet<ClientGamePacketListener>? = ClientboundBlockEntityDataPacket.create(this)

    companion object {
        fun tickServer(level: Level, pos: BlockPos, state: BlockState, entity: DummyManagementBlockEntity) {
            val srv = level as? ServerLevel ?: return
            val currentTick = srv.gameTime
            var maxSignal = 0

            for (uuid in entity.linkedDummies) {
                val dummy = srv.getEntity(uuid) as? TrainingDummyEntity ?: continue
                val telemetry = dummy.buildTelemetrySnapshot()
                val prev = entity.evalStates[uuid] ?: RedstoneEvaluationState()
                val next = RedstoneSignalEvaluator.evaluate(
                    rule = entity.ruleConfig,
                    telemetry = telemetry,
                    previousState = prev,
                    currentTick = currentTick,
                    lastHitTick = dummy.lastHitTick
                )
                entity.evalStates[uuid] = next
                if (next.currentSignalStrength > maxSignal) {
                    maxSignal = next.currentSignalStrength
                }
            }

            val currentPower = state.getValue(DummyManagementBlock.POWER)
            if (maxSignal != currentPower) {
                srv.setBlock(pos, state.setValue(DummyManagementBlock.POWER, maxSignal), 3)
                srv.updateNeighborsAt(pos, state.block)
            }
        }
    }
}
