package org.ian.trainingdummy.platform.network.payloads

import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation
import org.ian.trainingdummy.core.config.DummyConfig
import org.ian.trainingdummy.core.config.RankingFilter
import org.ian.trainingdummy.core.engine.DpsRankingEntry
import org.ian.trainingdummy.core.engine.SingleHitRankingEntry
import org.ian.trainingdummy.core.engine.TankRankingEntry
import org.ian.trainingdummy.core.model.AccumulatorSession
import org.ian.trainingdummy.core.model.ComparisonSnapshot
import org.ian.trainingdummy.core.model.DpsSession
import org.ian.trainingdummy.core.model.HitHistoryEntry
import org.ian.trainingdummy.core.model.HitRecord
import org.ian.trainingdummy.platform.TrainingDummyMod
import org.ian.trainingdummy.platform.network.PayloadCodecs

/**
 * Server -> Client: notifies nearby players of a hit on a Training Dummy (floating numbers + HUD/telemetry update).
 */
data class HitFeedbackPayload(
    val dummyEntityId: Int,
    val config: DummyConfig,
    val hit: HitRecord,
    val dpsSession: DpsSession,
    val comparison: ComparisonSnapshot,
    val recentComparisonHits: List<HitRecord> = emptyList(),
    val hitPitch: Float = -1.0f,
    val hitRoll: Float = 0.0f,
    val hitStrength: Float = 1.0f,
    val isMaceHit: Boolean = false,
    val triggerHudOverlay: Boolean = true,
    val accumulatorSession: AccumulatorSession = AccumulatorSession.EMPTY
) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<HitFeedbackPayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<HitFeedbackPayload>(
            ResourceLocation.fromNamespaceAndPath(TrainingDummyMod.ID, "hit_feedback")
        )

        val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, HitFeedbackPayload> =
            StreamCodec.of(
                { buf, p ->
                    buf.writeVarInt(p.dummyEntityId)
                    PayloadCodecs.writeDummyConfig(buf, p.config)
                    PayloadCodecs.writeHitRecord(buf, p.hit)
                    PayloadCodecs.writeDpsSession(buf, p.dpsSession)
                    PayloadCodecs.writeComparison(buf, p.comparison)
                    buf.writeVarInt(p.recentComparisonHits.size.coerceAtMost(2))
                    p.recentComparisonHits.take(2).forEach { PayloadCodecs.writeHitRecord(buf, it) }
                    buf.writeFloat(p.hitPitch)
                    buf.writeFloat(p.hitRoll)
                    buf.writeFloat(p.hitStrength)
                    buf.writeBoolean(p.isMaceHit)
                    buf.writeBoolean(p.triggerHudOverlay)
                    PayloadCodecs.writeAccumulatorSession(buf, p.accumulatorSession)
                },
                { buf ->
                    val id = buf.readVarInt()
                    val cfg = PayloadCodecs.readDummyConfig(buf)
                    val hit = PayloadCodecs.readHitRecord(buf)
                    val dps = PayloadCodecs.readDpsSession(buf)
                    val comp = PayloadCodecs.readComparison(buf)
                    val cmpCount = buf.readVarInt().coerceIn(0, 2)
                    val cmpHits = ArrayList<HitRecord>(cmpCount)
                    repeat(cmpCount) { cmpHits.add(PayloadCodecs.readHitRecord(buf)) }
                    HitFeedbackPayload(
                        dummyEntityId = id,
                        config = cfg,
                        hit = hit,
                        dpsSession = dps,
                        comparison = comp,
                        recentComparisonHits = cmpHits,
                        hitPitch = buf.readFloat(),
                        hitRoll = buf.readFloat(),
                        hitStrength = buf.readFloat(),
                        isMaceHit = buf.readBoolean(),
                        triggerHudOverlay = buf.readBoolean(),
                        accumulatorSession = PayloadCodecs.readAccumulatorSession(buf)
                    )
                }
            )
    }
}

/**
 * Server -> Client: syncs full Dummy telemetry state (e.g., after DPS timeout reset or config change).
 */
data class SyncDummyStatePayload(
    val dummyEntityId: Int,
    val config: DummyConfig,
    val dpsSession: DpsSession,
    val comparison: ComparisonSnapshot,
    val lastHit: HitRecord?,
    val recentComparisonHits: List<HitRecord> = emptyList(),
    val accumulatorSession: AccumulatorSession = AccumulatorSession.EMPTY
) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<SyncDummyStatePayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<SyncDummyStatePayload>(
            ResourceLocation.fromNamespaceAndPath(TrainingDummyMod.ID, "sync_dummy_state")
        )

        val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, SyncDummyStatePayload> =
            StreamCodec.of(
                { buf, p ->
                    buf.writeVarInt(p.dummyEntityId)
                    PayloadCodecs.writeDummyConfig(buf, p.config)
                    PayloadCodecs.writeDpsSession(buf, p.dpsSession)
                    PayloadCodecs.writeComparison(buf, p.comparison)
                    buf.writeBoolean(p.lastHit != null)
                    p.lastHit?.let { PayloadCodecs.writeHitRecord(buf, it) }
                    buf.writeVarInt(p.recentComparisonHits.size.coerceAtMost(2))
                    p.recentComparisonHits.take(2).forEach { PayloadCodecs.writeHitRecord(buf, it) }
                    PayloadCodecs.writeAccumulatorSession(buf, p.accumulatorSession)
                },
                { buf ->
                    val id = buf.readVarInt()
                    val cfg = PayloadCodecs.readDummyConfig(buf)
                    val dps = PayloadCodecs.readDpsSession(buf)
                    val comp = PayloadCodecs.readComparison(buf)
                    val last = if (buf.readBoolean()) PayloadCodecs.readHitRecord(buf) else null
                    val cmpCount = buf.readVarInt().coerceIn(0, 2)
                    val cmpHits = ArrayList<HitRecord>(cmpCount)
                    repeat(cmpCount) { cmpHits.add(PayloadCodecs.readHitRecord(buf)) }
                    val acc = PayloadCodecs.readAccumulatorSession(buf)
                    SyncDummyStatePayload(
                        dummyEntityId = id,
                        config = cfg,
                        dpsSession = dps,
                        comparison = comp,
                        lastHit = last,
                        recentComparisonHits = cmpHits,
                        accumulatorSession = acc
                    )
                }
            )
    }
}

/**
 * Server -> Client: opens the Dummy configuration & preview screen with fresh server telemetry.
 */
data class OpenDummyScreenPayload(
    val dummyEntityId: Int,
    val config: DummyConfig,
    val dpsSession: DpsSession,
    val comparison: ComparisonSnapshot,
    val lastHit: HitRecord?,
    val recentComparisonHits: List<HitRecord> = emptyList(),
    val recentHits: List<HitHistoryEntry> = emptyList(),
    val accumulatorSession: AccumulatorSession = AccumulatorSession.EMPTY
) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<OpenDummyScreenPayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<OpenDummyScreenPayload>(
            ResourceLocation.fromNamespaceAndPath(TrainingDummyMod.ID, "open_dummy_screen")
        )

        val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, OpenDummyScreenPayload> =
            StreamCodec.of(
                { buf, p ->
                    buf.writeVarInt(p.dummyEntityId)
                    PayloadCodecs.writeDummyConfig(buf, p.config)
                    PayloadCodecs.writeDpsSession(buf, p.dpsSession)
                    PayloadCodecs.writeComparison(buf, p.comparison)
                    buf.writeBoolean(p.lastHit != null)
                    p.lastHit?.let { PayloadCodecs.writeHitRecord(buf, it) }
                    buf.writeVarInt(p.recentComparisonHits.size.coerceAtMost(2))
                    p.recentComparisonHits.take(2).forEach { PayloadCodecs.writeHitRecord(buf, it) }
                    buf.writeVarInt(p.recentHits.size.coerceAtMost(10))
                    p.recentHits.take(10).forEach { PayloadCodecs.writeHitHistoryEntry(buf, it) }
                    PayloadCodecs.writeAccumulatorSession(buf, p.accumulatorSession)
                },
                { buf ->
                    val id = buf.readVarInt()
                    val cfg = PayloadCodecs.readDummyConfig(buf)
                    val dps = PayloadCodecs.readDpsSession(buf)
                    val comp = PayloadCodecs.readComparison(buf)
                    val last = if (buf.readBoolean()) PayloadCodecs.readHitRecord(buf) else null
                    val cmpCount = buf.readVarInt().coerceIn(0, 2)
                    val cmpHits = ArrayList<HitRecord>(cmpCount)
                    repeat(cmpCount) { cmpHits.add(PayloadCodecs.readHitRecord(buf)) }
                    val histCount = buf.readVarInt().coerceIn(0, 10)
                    val histEntries = ArrayList<HitHistoryEntry>(histCount)
                    repeat(histCount) { histEntries.add(PayloadCodecs.readHitHistoryEntry(buf)) }
                    val acc = PayloadCodecs.readAccumulatorSession(buf)
                    OpenDummyScreenPayload(
                        dummyEntityId = id,
                        config = cfg,
                        dpsSession = dps,
                        comparison = comp,
                        lastHit = last,
                        recentComparisonHits = cmpHits,
                        recentHits = histEntries,
                        accumulatorSession = acc
                    )
                }
            )
    }
}

/**
 * Client -> Server: updates DummyConfig or performs quick actions (reset stats, clear gear).
 */
data class UpdateDummyConfigPayload(
    val dummyEntityId: Int,
    val config: DummyConfig,
    val resetStats: Boolean = false,
    val clearEquipment: Boolean = false
) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<UpdateDummyConfigPayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<UpdateDummyConfigPayload>(
            ResourceLocation.fromNamespaceAndPath(TrainingDummyMod.ID, "update_dummy_config")
        )

        val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, UpdateDummyConfigPayload> =
            StreamCodec.of(
                { buf, p ->
                    buf.writeVarInt(p.dummyEntityId)
                    PayloadCodecs.writeDummyConfig(buf, p.config)
                    buf.writeBoolean(p.resetStats)
                    buf.writeBoolean(p.clearEquipment)
                },
                { buf ->
                    UpdateDummyConfigPayload(
                        dummyEntityId = buf.readVarInt(),
                        config = PayloadCodecs.readDummyConfig(buf),
                        resetStats = buf.readBoolean(),
                        clearEquipment = buf.readBoolean()
                    )
                }
            )
    }
}

/**
 * Client -> Server: requests filtered leaderboard data from RankingSavedData.
 */
data class RequestRankingsPayload(
    val filter: RankingFilter,
    val clearAllRankings: Boolean = false
) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<RequestRankingsPayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<RequestRankingsPayload>(
            ResourceLocation.fromNamespaceAndPath(TrainingDummyMod.ID, "request_rankings")
        )

        val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, RequestRankingsPayload> =
            StreamCodec.of(
                { buf, p ->
                    PayloadCodecs.writeRankingFilter(buf, p.filter)
                    buf.writeBoolean(p.clearAllRankings)
                },
                { buf ->
                    RequestRankingsPayload(
                        filter = PayloadCodecs.readRankingFilter(buf),
                        clearAllRankings = buf.readBoolean()
                    )
                }
            )
    }
}

/**
 * Server -> Client: sends filtered rankings and available weapon tags to the Ranking screen.
 */
data class SyncRankingsPayload(
    val filter: RankingFilter,
    val availableWeaponTags: List<String>,
    val singleHitEntries: List<SingleHitRankingEntry>,
    val dpsEntries: List<DpsRankingEntry>,
    val tankEntries: List<TankRankingEntry>,
    val isLocked: Boolean = false,
    val minBaseDamageForRank: Double = 0.0,
    val allowNonPlayerEntities: Boolean = true
) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<SyncRankingsPayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<SyncRankingsPayload>(
            ResourceLocation.fromNamespaceAndPath(TrainingDummyMod.ID, "sync_rankings")
        )

        val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, SyncRankingsPayload> =
            StreamCodec.of(
                { buf, p ->
                    PayloadCodecs.writeRankingFilter(buf, p.filter)
                    buf.writeVarInt(p.availableWeaponTags.size)
                    p.availableWeaponTags.forEach { buf.writeUtf(it, 128) }

                    buf.writeVarInt(p.singleHitEntries.size)
                    p.singleHitEntries.forEach { PayloadCodecs.writeSingleHitEntry(buf, it) }

                    buf.writeVarInt(p.dpsEntries.size)
                    p.dpsEntries.forEach { PayloadCodecs.writeDpsEntry(buf, it) }

                    buf.writeVarInt(p.tankEntries.size)
                    p.tankEntries.forEach { PayloadCodecs.writeTankEntry(buf, it) }

                    buf.writeBoolean(p.isLocked)
                    buf.writeDouble(p.minBaseDamageForRank)
                    buf.writeBoolean(p.allowNonPlayerEntities)
                },
                { buf ->
                    val filter = PayloadCodecs.readRankingFilter(buf)

                    val tagCount = buf.readVarInt().coerceIn(0, 128)
                    val tags = ArrayList<String>(tagCount)
                    repeat(tagCount) { tags.add(buf.readUtf(128)) }

                    val singleCount = buf.readVarInt().coerceIn(0, 200)
                    val singles = ArrayList<SingleHitRankingEntry>(singleCount)
                    repeat(singleCount) { singles.add(PayloadCodecs.readSingleHitEntry(buf)) }

                    val dpsCount = buf.readVarInt().coerceIn(0, 200)
                    val dps = ArrayList<DpsRankingEntry>(dpsCount)
                    repeat(dpsCount) { dps.add(PayloadCodecs.readDpsEntry(buf)) }

                    val tankCount = buf.readVarInt().coerceIn(0, 200)
                    val tanks = ArrayList<TankRankingEntry>(tankCount)
                    repeat(tankCount) { tanks.add(PayloadCodecs.readTankEntry(buf)) }

                    val isLocked = buf.readBoolean()
                    val minBaseDamageForRank = buf.readDouble()
                    val allowNonPlayerEntities = buf.readBoolean()

                    SyncRankingsPayload(filter, tags, singles, dps, tanks, isLocked, minBaseDamageForRank, allowNonPlayerEntities)
                }
            )
    }
}

enum class DummyEquipActionType {
    EQUIP_FROM_PLAYER_INV,
    SHIFT_CLICK_FROM_PLAYER_INV,
    MOVE_PLAYER_TO_DUMMY_SLOT,
    UNEQUIP_DUMMY_SLOT,
    CURIO_SLOT_CLICK,
    TOGGLE_CURIO_VISIBILITY,
    QUICK_SWAP,
    COLLECT_AS_ITEM,
    CLEAR_HIT_HISTORY
}

/**
 * Client -> Server: equips/unequips gear/Curios (functional or cosmetic), toggles slot visibility,
 * runs Player<->Dummy Quick-Swap, or collects Dummy as Item.
 */
data class DummyEquipmentActionPayload(
    val dummyEntityId: Int,
    val actionType: DummyEquipActionType,
    val equipmentSlotOrdinal: Int = -1,
    val playerInvSlot: Int = -1,
    val curioSlotType: String = "",
    val curioSlotIndex: Int = 0,
    val includeCurios: Boolean = false,
    val isCosmetic: Boolean = false
) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<DummyEquipmentActionPayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<DummyEquipmentActionPayload>(
            ResourceLocation.fromNamespaceAndPath(TrainingDummyMod.ID, "dummy_equipment_action")
        )

        val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, DummyEquipmentActionPayload> =
            StreamCodec.of(
                { buf, p ->
                    buf.writeVarInt(p.dummyEntityId)
                    buf.writeVarInt(p.actionType.ordinal)
                    buf.writeVarInt(p.equipmentSlotOrdinal)
                    buf.writeVarInt(p.playerInvSlot)
                    buf.writeUtf(p.curioSlotType, 64)
                    buf.writeVarInt(p.curioSlotIndex)
                    buf.writeBoolean(p.includeCurios)
                    buf.writeBoolean(p.isCosmetic)
                },
                { buf ->
                    val actions = DummyEquipActionType.entries
                    DummyEquipmentActionPayload(
                        dummyEntityId = buf.readVarInt(),
                        actionType = actions[buf.readVarInt().coerceIn(0, actions.lastIndex)],
                        equipmentSlotOrdinal = buf.readVarInt(),
                        playerInvSlot = buf.readVarInt(),
                        curioSlotType = buf.readUtf(64),
                        curioSlotIndex = buf.readVarInt(),
                        includeCurios = buf.readBoolean(),
                        isCosmetic = buf.readBoolean()
                    )
                }
            )
    }
}

/**
 * Server -> Client: syncs Dummy Curios slots, active MobEffects, non-default attribute deltas, and optional action message.
 */
data class SyncDummyDetailsPayload(
    val dummyEntityId: Int,
    val curiosLoaded: Boolean,
    val curioSlots: List<org.ian.trainingdummy.platform.item.CurioStackRecord>,
    val activeEffects: List<org.ian.trainingdummy.core.model.DummyEffectInfo>,
    val attributeDeltas: List<org.ian.trainingdummy.core.model.DummyAttributeDelta>,
    val statusMessage: String? = null
) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<SyncDummyDetailsPayload> = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<SyncDummyDetailsPayload>(
            ResourceLocation.fromNamespaceAndPath(TrainingDummyMod.ID, "sync_dummy_details")
        )

        val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, SyncDummyDetailsPayload> =
            StreamCodec.of(
                { buf, p ->
                    buf.writeVarInt(p.dummyEntityId)
                    buf.writeBoolean(p.curiosLoaded)
                    buf.writeVarInt(p.curioSlots.size)
                    for (c in p.curioSlots) {
                        buf.writeUtf(c.slotType, 64)
                        buf.writeVarInt(c.slotIndex)
                        net.minecraft.world.item.ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, c.stack)
                        net.minecraft.world.item.ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, c.cosmeticStack)
                        buf.writeBoolean(c.renders)
                        buf.writeBoolean(c.hasCosmetic)
                    }
                    buf.writeVarInt(p.activeEffects.size)
                    for (e in p.activeEffects) {
                        buf.writeUtf(e.effectId, 128)
                        buf.writeUtf(e.displayName, 128)
                        buf.writeUtf(e.modName, 128)
                        buf.writeVarInt(e.amplifier)
                        buf.writeVarInt(e.durationTicks)
                        buf.writeBoolean(e.isBeneficial)
                    }
                    buf.writeVarInt(p.attributeDeltas.size)
                    for (a in p.attributeDeltas) {
                        buf.writeUtf(a.attributeId, 128)
                        buf.writeUtf(a.displayName, 128)
                        buf.writeUtf(a.modName, 128)
                        buf.writeDouble(a.defaultValue)
                        buf.writeDouble(a.currentValue)
                    }
                    buf.writeNullable(p.statusMessage) { b, m -> b.writeUtf(m, 256) }
                },
                { buf ->
                    val id = buf.readVarInt()
                    val curiosLoaded = buf.readBoolean()
                    val curioCount = buf.readVarInt().coerceIn(0, 256)
                    val curios = ArrayList<org.ian.trainingdummy.platform.item.CurioStackRecord>(curioCount)
                    repeat(curioCount) {
                        val st = buf.readUtf(64)
                        val idx = buf.readVarInt()
                        val stk = net.minecraft.world.item.ItemStack.OPTIONAL_STREAM_CODEC.decode(buf)
                        val cosStk = net.minecraft.world.item.ItemStack.OPTIONAL_STREAM_CODEC.decode(buf)
                        val renders = buf.readBoolean()
                        val hasCos = buf.readBoolean()
                        curios.add(org.ian.trainingdummy.platform.item.CurioStackRecord(st, idx, stk, cosStk, renders, hasCos))
                    }
                    val effCount = buf.readVarInt().coerceIn(0, 64)
                    val effects = ArrayList<org.ian.trainingdummy.core.model.DummyEffectInfo>(effCount)
                    repeat(effCount) {
                        effects.add(
                            org.ian.trainingdummy.core.model.DummyEffectInfo(
                                effectId = buf.readUtf(128),
                                displayName = buf.readUtf(128),
                                modName = buf.readUtf(128),
                                amplifier = buf.readVarInt(),
                                durationTicks = buf.readVarInt(),
                                isBeneficial = buf.readBoolean()
                            )
                        )
                    }
                    val attrCount = buf.readVarInt().coerceIn(0, 128)
                    val attrs = ArrayList<org.ian.trainingdummy.core.model.DummyAttributeDelta>(attrCount)
                    repeat(attrCount) {
                        attrs.add(
                            org.ian.trainingdummy.core.model.DummyAttributeDelta(
                                attributeId = buf.readUtf(128),
                                displayName = buf.readUtf(128),
                                modName = buf.readUtf(128),
                                defaultValue = buf.readDouble(),
                                currentValue = buf.readDouble()
                            )
                        )
                    }
                    val msg = buf.readNullable { it.readUtf(256) }
                    SyncDummyDetailsPayload(id, curiosLoaded, curios, effects, attrs, msg)
                }
            )
    }
}
