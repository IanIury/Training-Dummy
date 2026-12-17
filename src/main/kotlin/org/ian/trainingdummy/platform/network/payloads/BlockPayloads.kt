package org.ian.trainingdummy.platform.network.payloads

import net.minecraft.core.BlockPos
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation
import org.ian.trainingdummy.core.config.DisplayBlockConfig
import org.ian.trainingdummy.core.config.DisplayContentMode
import org.ian.trainingdummy.core.config.RankingCategory
import org.ian.trainingdummy.core.config.RedstoneOutputType
import org.ian.trainingdummy.core.config.RedstoneRuleConfig
import org.ian.trainingdummy.core.config.RedstoneTriggerMode
import org.ian.trainingdummy.core.model.CombatMode
import org.ian.trainingdummy.platform.TrainingDummyMod

data class OpenDisplayBlockScreenPayload(
    val blockPos: BlockPos,
    val hasLinkedDummy: Boolean,
    val config: DisplayBlockConfig
) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<OpenDisplayBlockScreenPayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<OpenDisplayBlockScreenPayload>(
            ResourceLocation.fromNamespaceAndPath(TrainingDummyMod.ID, "open_display_block_screen")
        )

        val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, OpenDisplayBlockScreenPayload> =
            StreamCodec.of(
                { buf, p ->
                    buf.writeBlockPos(p.blockPos)
                    buf.writeBoolean(p.hasLinkedDummy)
                    writeDisplayConfig(buf, p.config)
                },
                { buf ->
                    OpenDisplayBlockScreenPayload(
                        blockPos = buf.readBlockPos(),
                        hasLinkedDummy = buf.readBoolean(),
                        config = readDisplayConfig(buf)
                    )
                }
            )
    }
}

data class UpdateDisplayBlockPayload(
    val blockPos: BlockPos,
    val config: DisplayBlockConfig
) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<UpdateDisplayBlockPayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<UpdateDisplayBlockPayload>(
            ResourceLocation.fromNamespaceAndPath(TrainingDummyMod.ID, "update_display_block")
        )

        val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, UpdateDisplayBlockPayload> =
            StreamCodec.of(
                { buf, p ->
                    buf.writeBlockPos(p.blockPos)
                    writeDisplayConfig(buf, p.config)
                },
                { buf ->
                    UpdateDisplayBlockPayload(
                        blockPos = buf.readBlockPos(),
                        config = readDisplayConfig(buf)
                    )
                }
            )
    }
}

data class OpenManagementBlockScreenPayload(
    val blockPos: BlockPos,
    val linkedCount: Int,
    val currentPower: Int,
    val ruleConfig: RedstoneRuleConfig
) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<OpenManagementBlockScreenPayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<OpenManagementBlockScreenPayload>(
            ResourceLocation.fromNamespaceAndPath(TrainingDummyMod.ID, "open_management_block_screen")
        )

        val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, OpenManagementBlockScreenPayload> =
            StreamCodec.of(
                { buf, p ->
                    buf.writeBlockPos(p.blockPos)
                    buf.writeVarInt(p.linkedCount)
                    buf.writeVarInt(p.currentPower)
                    writeRuleConfig(buf, p.ruleConfig)
                },
                { buf ->
                    OpenManagementBlockScreenPayload(
                        blockPos = buf.readBlockPos(),
                        linkedCount = buf.readVarInt(),
                        currentPower = buf.readVarInt(),
                        ruleConfig = readRuleConfig(buf)
                    )
                }
            )
    }
}

data class UpdateManagementBlockPayload(
    val blockPos: BlockPos,
    val ruleConfig: RedstoneRuleConfig,
    val clearLinks: Boolean = false
) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<UpdateManagementBlockPayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<UpdateManagementBlockPayload>(
            ResourceLocation.fromNamespaceAndPath(TrainingDummyMod.ID, "update_management_block")
        )

        val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, UpdateManagementBlockPayload> =
            StreamCodec.of(
                { buf, p ->
                    buf.writeBlockPos(p.blockPos)
                    writeRuleConfig(buf, p.ruleConfig)
                    buf.writeBoolean(p.clearLinks)
                },
                { buf ->
                    UpdateManagementBlockPayload(
                        blockPos = buf.readBlockPos(),
                        ruleConfig = readRuleConfig(buf),
                        clearLinks = buf.readBoolean()
                    )
                }
            )
    }
}

private fun writeDisplayConfig(buf: RegistryFriendlyByteBuf, c: DisplayBlockConfig) {
    buf.writeVarInt(c.contentMode.ordinal)
    buf.writeVarInt(c.fallbackCombatMode.ordinal)
    buf.writeVarInt(c.rankingCategory.ordinal)
    buf.writeNullable(c.rankingWeaponFilter) { b, v -> b.writeUtf(v, 128) }
    buf.writeVarInt(c.maxEntriesShown)
    buf.writeFloat(c.panelWidthBlocks)
    buf.writeFloat(c.panelHeightBlocks)
    buf.writeBoolean(c.showHeader)
    buf.writeFloat(c.backgroundOpacity)
    buf.writeFloat(c.panelOffsetYBlocks)
    buf.writeFloat(c.panelScale)
    buf.writeBoolean(c.useLinkedDummyTheme)
    buf.writeNullable(c.customTheme) { b, t -> org.ian.trainingdummy.platform.network.PayloadCodecs.writeThemeProfile(b, t) }
    buf.writeFloat(c.panelPitchDeg)
}

private fun readDisplayConfig(buf: RegistryFriendlyByteBuf): DisplayBlockConfig {
    val contentModes = DisplayContentMode.entries
    val combatModes = CombatMode.entries
    val rankingCats = RankingCategory.entries
    return DisplayBlockConfig(
        contentMode = contentModes[buf.readVarInt().coerceIn(0, contentModes.lastIndex)],
        fallbackCombatMode = combatModes[buf.readVarInt().coerceIn(0, combatModes.lastIndex)],
        rankingCategory = rankingCats[buf.readVarInt().coerceIn(0, rankingCats.lastIndex)],
        rankingWeaponFilter = buf.readNullable { it.readUtf(128) },
        maxEntriesShown = buf.readVarInt(),
        panelWidthBlocks = buf.readFloat(),
        panelHeightBlocks = buf.readFloat(),
        showHeader = buf.readBoolean(),
        backgroundOpacity = buf.readFloat(),
        panelOffsetYBlocks = buf.readFloat(),
        panelScale = buf.readFloat(),
        useLinkedDummyTheme = buf.readBoolean(),
        customTheme = buf.readNullable { org.ian.trainingdummy.platform.network.PayloadCodecs.readThemeProfile(it) },
        panelPitchDeg = buf.readFloat()
    ).coerced()
}

private fun writeRuleConfig(buf: RegistryFriendlyByteBuf, r: RedstoneRuleConfig) {
    buf.writeVarInt(r.triggerMode.ordinal)
    buf.writeVarInt(r.outputType.ordinal)
    buf.writeDouble(r.minValue)
    buf.writeDouble(r.maxValue)
    buf.writeDouble(r.thresholdValue)
    buf.writeVarInt(r.fixedSignalStrength)
    buf.writeVarInt(r.pulseDurationTicks)
    buf.writeVarInt(r.inactivityTimeoutTicks)
}

private fun readRuleConfig(buf: RegistryFriendlyByteBuf): RedstoneRuleConfig {
    val triggers = RedstoneTriggerMode.entries
    val outputs = RedstoneOutputType.entries
    return RedstoneRuleConfig(
        triggerMode = triggers[buf.readVarInt().coerceIn(0, triggers.lastIndex)],
        outputType = outputs[buf.readVarInt().coerceIn(0, outputs.lastIndex)],
        minValue = buf.readDouble(),
        maxValue = buf.readDouble(),
        thresholdValue = buf.readDouble(),
        fixedSignalStrength = buf.readVarInt(),
        pulseDurationTicks = buf.readVarInt(),
        inactivityTimeoutTicks = buf.readVarInt()
    ).coerced()
}
