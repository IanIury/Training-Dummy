package org.ian.trainingdummy.platform.network

import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import net.neoforged.neoforge.network.PacketDistributor
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent
import net.neoforged.neoforge.network.handling.IPayloadContext
import org.ian.trainingdummy.core.engine.HudTargetingEvaluator
import org.ian.trainingdummy.core.model.HitRecord
import java.util.UUID
import org.ian.trainingdummy.core.ui.DummyTelemetrySnapshot
import org.ian.trainingdummy.platform.block.DisplayBlockEntity
import org.ian.trainingdummy.platform.block.DummyManagementBlockEntity
import org.ian.trainingdummy.platform.data.RankingSavedData
import org.ian.trainingdummy.platform.entity.DummyEquipmentHandler
import org.ian.trainingdummy.platform.entity.TrainingDummyEntity
import org.ian.trainingdummy.platform.network.payloads.DummyEquipActionType
import org.ian.trainingdummy.platform.network.payloads.DummyEquipmentActionPayload
import org.ian.trainingdummy.platform.network.payloads.HitFeedbackPayload
import org.ian.trainingdummy.platform.network.payloads.OpenDisplayBlockScreenPayload
import org.ian.trainingdummy.platform.network.payloads.OpenDummyScreenPayload
import org.ian.trainingdummy.platform.network.payloads.OpenManagementBlockScreenPayload
import org.ian.trainingdummy.platform.network.payloads.RequestRankingsPayload
import org.ian.trainingdummy.platform.network.payloads.SyncDummyDetailsPayload
import org.ian.trainingdummy.platform.network.payloads.SyncDummyStatePayload
import org.ian.trainingdummy.platform.network.payloads.SyncRankingsPayload
import org.ian.trainingdummy.platform.network.payloads.UpdateDisplayBlockPayload
import org.ian.trainingdummy.platform.network.payloads.UpdateDummyConfigPayload
import org.ian.trainingdummy.platform.network.payloads.UpdateManagementBlockPayload

object ModNetworking {
    private const val PROTOCOL_VERSION = "1"

    @Volatile
    var clientSink: ClientPacketSink = NoOpClientPacketSink

    fun registerPayloads(event: RegisterPayloadHandlersEvent) {
        val registrar = event.registrar(PROTOCOL_VERSION)

        registrar.playToClient(
            HitFeedbackPayload.TYPE,
            HitFeedbackPayload.STREAM_CODEC,
            ::handleHitFeedbackClient
        )
        registrar.playToClient(
            SyncDummyStatePayload.TYPE,
            SyncDummyStatePayload.STREAM_CODEC,
            ::handleSyncDummyStateClient
        )
        registrar.playToClient(
            SyncDummyDetailsPayload.TYPE,
            SyncDummyDetailsPayload.STREAM_CODEC,
            ::handleSyncDummyDetailsClient
        )
        registrar.playToClient(
            OpenDummyScreenPayload.TYPE,
            OpenDummyScreenPayload.STREAM_CODEC,
            ::handleOpenDummyScreenClient
        )
        registrar.playToClient(
            SyncRankingsPayload.TYPE,
            SyncRankingsPayload.STREAM_CODEC,
            ::handleSyncRankingsClient
        )
        registrar.playToClient(
            OpenDisplayBlockScreenPayload.TYPE,
            OpenDisplayBlockScreenPayload.STREAM_CODEC,
            ::handleOpenDisplayBlockClient
        )
        registrar.playToClient(
            OpenManagementBlockScreenPayload.TYPE,
            OpenManagementBlockScreenPayload.STREAM_CODEC,
            ::handleOpenManagementBlockClient
        )

        registrar.playToServer(
            UpdateDummyConfigPayload.TYPE,
            UpdateDummyConfigPayload.STREAM_CODEC,
            ::handleUpdateDummyConfigServer
        )
        registrar.playToServer(
            DummyEquipmentActionPayload.TYPE,
            DummyEquipmentActionPayload.STREAM_CODEC,
            ::handleDummyEquipmentActionServer
        )
        registrar.playToServer(
            RequestRankingsPayload.TYPE,
            RequestRankingsPayload.STREAM_CODEC,
            ::handleRequestRankingsServer
        )
        registrar.playToServer(
            UpdateDisplayBlockPayload.TYPE,
            UpdateDisplayBlockPayload.STREAM_CODEC,
            ::handleUpdateDisplayBlockServer
        )
        registrar.playToServer(
            UpdateManagementBlockPayload.TYPE,
            UpdateManagementBlockPayload.STREAM_CODEC,
            ::handleUpdateManagementBlockServer
        )
    }

    fun broadcastHitFeedback(
        dummy: TrainingDummyEntity,
        hit: HitRecord,
        telemetry: DummyTelemetrySnapshot,
        attackerUuid: UUID? = null,
        hitPitch: Float = -1.0f,
        hitRoll: Float = 0.0f,
        hitStrength: Float = 1.0f,
        isMaceHit: Boolean = false
    ) {
        val srvLevel = dummy.level() as? ServerLevel ?: return
        val targetCenter = Vec3(dummy.x, dummy.y + dummy.bbHeight * 0.55, dummy.z)
        val inflatedBox = dummy.boundingBox.inflate(0.25)
        val basePayload = HitFeedbackPayload(
            dummyEntityId = dummy.id,
            config = telemetry.config,
            hit = hit,
            dpsSession = telemetry.dpsSession,
            comparison = telemetry.comparison,
            recentComparisonHits = telemetry.recentComparisonHits,
            hitPitch = hitPitch,
            hitRoll = hitRoll,
            hitStrength = hitStrength,
            isMaceHit = isMaceHit,
            triggerHudOverlay = false,
            accumulatorSession = telemetry.accumulatorSession
        )

        // Event-driven targeting ONLY on hit impact (zero server tick loop):
        // Attacker always sees HUD; nearby players (<= 16 blocks) see it only if directly looking at this Dummy.
        for (player in srvLevel.players()) {
            val distSq = player.distanceToSqr(dummy)
            if (distSq > 4096.0) continue

            val triggerHud = if (attackerUuid != null && player.uuid == attackerUuid) {
                true
            } else if (distSq <= HudTargetingEvaluator.MAX_OBSERVER_DISTANCE_BLOCKS * HudTargetingEvaluator.MAX_OBSERVER_DISTANCE_BLOCKS) {
                val eyePos = player.eyePosition
                val look = player.lookAngle
                val directRayHit = inflatedBox.clip(
                    eyePos,
                    eyePos.add(look.scale(HudTargetingEvaluator.MAX_OBSERVER_DISTANCE_BLOCKS + 0.5))
                ).isPresent
                val wallOccluded = srvLevel.clip(
                    ClipContext(eyePos, targetCenter, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)
                ).type != HitResult.Type.MISS
                HudTargetingEvaluator.isObserverLookingAtDummy(
                    eyeX = eyePos.x,
                    eyeY = eyePos.y,
                    eyeZ = eyePos.z,
                    lookX = look.x,
                    lookY = look.y,
                    lookZ = look.z,
                    targetX = targetCenter.x,
                    targetY = targetCenter.y,
                    targetZ = targetCenter.z,
                    wallOccluded = wallOccluded,
                    directRayHit = directRayHit
                )
            } else {
                false
            }
            PacketDistributor.sendToPlayer(player, basePayload.copy(triggerHudOverlay = triggerHud))
        }
    }

    private fun handleHitFeedbackClient(payload: HitFeedbackPayload, context: IPayloadContext) {
        context.enqueueWork { clientSink.onHitFeedback(payload) }
    }

    private fun handleSyncDummyStateClient(payload: SyncDummyStatePayload, context: IPayloadContext) {
        context.enqueueWork { clientSink.onSyncDummyState(payload) }
    }

    private fun handleSyncDummyDetailsClient(payload: SyncDummyDetailsPayload, context: IPayloadContext) {
        context.enqueueWork { clientSink.onSyncDummyDetails(payload) }
    }

    private fun handleOpenDummyScreenClient(payload: OpenDummyScreenPayload, context: IPayloadContext) {
        context.enqueueWork { clientSink.onOpenDummyScreen(payload) }
    }

    private fun handleSyncRankingsClient(payload: SyncRankingsPayload, context: IPayloadContext) {
        context.enqueueWork { clientSink.onSyncRankings(payload) }
    }

    private fun handleOpenDisplayBlockClient(payload: OpenDisplayBlockScreenPayload, context: IPayloadContext) {
        context.enqueueWork { clientSink.onOpenDisplayBlockScreen(payload) }
    }

    private fun handleOpenManagementBlockClient(payload: OpenManagementBlockScreenPayload, context: IPayloadContext) {
        context.enqueueWork { clientSink.onOpenManagementBlockScreen(payload) }
    }

    private fun handleUpdateDummyConfigServer(payload: UpdateDummyConfigPayload, context: IPayloadContext) {
        context.enqueueWork {
            val player = context.player() as? ServerPlayer ?: return@enqueueWork
            val entity = player.serverLevel().getEntity(payload.dummyEntityId) as? TrainingDummyEntity ?: return@enqueueWork
            if (entity.distanceToSqr(player) > 64.0 * 64.0) return@enqueueWork

            val serverTier = entity.getTier()
            entity.applyConfig(payload.config.copy(tier = serverTier))

            var msg: String? = null
            if (payload.clearEquipment && serverTier.supportsEquipment) {
                msg = entity.clearAllEquipmentToPlayer(player)
            }
            if (payload.resetStats) {
                entity.resetCombatStats()
            }
            entity.sendDetailsTo(player, msg)
        }
    }

    private fun handleDummyEquipmentActionServer(payload: DummyEquipmentActionPayload, context: IPayloadContext) {
        context.enqueueWork {
            val player = context.player() as? ServerPlayer ?: return@enqueueWork
            val entity = player.serverLevel().getEntity(payload.dummyEntityId) as? TrainingDummyEntity ?: return@enqueueWork
            if (!player.isAlive || player.isRemoved || !entity.isAlive || entity.isRemoved) return@enqueueWork
            if (entity.distanceToSqr(player) > 100.0) return@enqueueWork

            var feedback: String? = null
            when (payload.actionType) {
                DummyEquipActionType.EQUIP_FROM_PLAYER_INV -> {
                    val slot = EquipmentSlot.entries.getOrNull(payload.equipmentSlotOrdinal)
                    val (_, msg) = DummyEquipmentHandler.equipFromPlayerInventorySlot(player, entity, payload.playerInvSlot, slot)
                    feedback = msg
                }
                DummyEquipActionType.SHIFT_CLICK_FROM_PLAYER_INV -> {
                    val (_, msg) = DummyEquipmentHandler.shiftClickEquipFromPlayerInventory(player, entity, payload.playerInvSlot)
                    feedback = msg
                }
                DummyEquipActionType.MOVE_PLAYER_TO_DUMMY_SLOT -> {
                    if (payload.curioSlotType.isNotBlank()) {
                        val (_, msg) = DummyEquipmentHandler.unequipOrSwapDummyCurio(
                            player,
                            entity,
                            payload.curioSlotType,
                            payload.curioSlotIndex,
                            payload.playerInvSlot,
                            isCosmetic = payload.isCosmetic
                        )
                        feedback = msg
                    } else {
                        val slot = EquipmentSlot.entries.getOrNull(payload.equipmentSlotOrdinal)
                        if (slot != null) {
                            val (_, msg) = DummyEquipmentHandler.equipFromPlayerInventorySlot(
                                player, entity, payload.playerInvSlot, slot
                            )
                            feedback = msg
                        }
                    }
                }
                DummyEquipActionType.UNEQUIP_DUMMY_SLOT -> {
                    val slot = EquipmentSlot.entries.getOrNull(payload.equipmentSlotOrdinal)
                    if (slot != null) {
                        val (_, msg) = DummyEquipmentHandler.unequipDummySlot(player, entity, slot)
                        feedback = msg
                    }
                }
                DummyEquipActionType.CURIO_SLOT_CLICK -> {
                    val invIdx = payload.playerInvSlot.takeIf { it >= 0 }
                    val (_, msg) = DummyEquipmentHandler.unequipOrSwapDummyCurio(
                        player,
                        entity,
                        payload.curioSlotType,
                        payload.curioSlotIndex,
                        invIdx,
                        isCosmetic = payload.isCosmetic
                    )
                    feedback = msg
                }
                DummyEquipActionType.TOGGLE_CURIO_VISIBILITY -> {
                    val (_, msg) = DummyEquipmentHandler.toggleDummyCurioVisibility(
                        player,
                        entity,
                        payload.curioSlotType,
                        payload.curioSlotIndex
                    )
                    feedback = msg
                }
                DummyEquipActionType.QUICK_SWAP -> {
                    val (_, msg) = DummyEquipmentHandler.quickSwapWithPlayer(player, entity, payload.includeCurios)
                    feedback = msg
                }
                DummyEquipActionType.COLLECT_AS_ITEM -> {
                    entity.collectAsItem(player)
                    player.inventory.setChanged()
                    player.inventoryMenu.broadcastChanges()
                    return@enqueueWork
                }
                DummyEquipActionType.CLEAR_HIT_HISTORY -> {
                    entity.clearHitHistoryCache()
                    feedback = "message.trainingdummy.history.cleared"
                }
            }
            player.inventory.setChanged()
            player.inventoryMenu.broadcastChanges()
            entity.sendDetailsTo(player, feedback)
        }
    }

    private fun handleRequestRankingsServer(payload: RequestRankingsPayload, context: IPayloadContext) {
        context.enqueueWork {
            val player = context.player() as? ServerPlayer ?: return@enqueueWork
            val level = player.level() as? ServerLevel ?: return@enqueueWork
            val savedData = RankingSavedData.get(level)

            if (payload.clearAllRankings && player.hasPermissions(2)) {
                savedData.clearAll()
            }

            val engine = savedData.engine
            val filter = payload.filter
            PacketDistributor.sendToPlayer(
                player,
                SyncRankingsPayload(
                    filter = filter,
                    availableWeaponTags = engine.availableWeaponTags(),
                    singleHitEntries = engine.querySingleHit(filter),
                    dpsEntries = engine.queryDps(filter),
                    tankEntries = engine.queryTank(filter),
                    isLocked = savedData.isLocked,
                    minBaseDamageForRank = savedData.minBaseDamageForRank,
                    allowNonPlayerEntities = savedData.allowNonPlayerEntities
                )
            )
        }
    }

    fun broadcastRankingsRefresh(level: ServerLevel) {
        val savedData = RankingSavedData.get(level)
        val engine = savedData.engine
        val filter = org.ian.trainingdummy.core.config.RankingFilter()
        PacketDistributor.sendToAllPlayers(
            SyncRankingsPayload(
                filter = filter,
                availableWeaponTags = engine.availableWeaponTags(),
                singleHitEntries = engine.querySingleHit(filter),
                dpsEntries = engine.queryDps(filter),
                tankEntries = engine.queryTank(filter),
                isLocked = savedData.isLocked,
                minBaseDamageForRank = savedData.minBaseDamageForRank,
                allowNonPlayerEntities = savedData.allowNonPlayerEntities
            )
        )
    }

    private fun handleUpdateDisplayBlockServer(payload: UpdateDisplayBlockPayload, context: IPayloadContext) {
        context.enqueueWork {
            val player = context.player() as? ServerPlayer ?: return@enqueueWork
            val level = player.serverLevel()
            if (payload.blockPos.distSqr(player.blockPosition()) > 64.0 * 64.0) return@enqueueWork
            val be = level.getBlockEntity(payload.blockPos) as? DisplayBlockEntity ?: return@enqueueWork
            be.updateConfig(payload.config)
        }
    }

    private fun handleUpdateManagementBlockServer(payload: UpdateManagementBlockPayload, context: IPayloadContext) {
        context.enqueueWork {
            val player = context.player() as? ServerPlayer ?: return@enqueueWork
            val level = player.serverLevel()
            if (payload.blockPos.distSqr(player.blockPosition()) > 64.0 * 64.0) return@enqueueWork
            val be = level.getBlockEntity(payload.blockPos) as? DummyManagementBlockEntity ?: return@enqueueWork
            be.updateRuleConfig(payload.ruleConfig)
            if (payload.clearLinks) {
                be.clearLinks()
            }
        }
    }
}
