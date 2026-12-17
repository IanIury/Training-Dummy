package org.ian.trainingdummy.platform.entity

import net.minecraft.core.NonNullList
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.Tag
import net.minecraft.network.chat.Component
import net.minecraft.network.syncher.EntityDataAccessor
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.tags.DamageTypeTags
import net.minecraft.tags.EntityTypeTags
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.HumanoidArm
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.ai.attributes.AttributeSupplier
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import net.neoforged.neoforge.network.PacketDistributor
import org.ian.trainingdummy.core.config.DummyConfig
import org.ian.trainingdummy.core.engine.ComparisonEngine
import org.ian.trainingdummy.core.engine.DamageAccumulator
import org.ian.trainingdummy.core.engine.DpsCalculator
import org.ian.trainingdummy.core.engine.EnvironmentalDamageCooldown
import org.ian.trainingdummy.core.engine.HitHistoryRingBuffer
import org.ian.trainingdummy.core.model.CombatMode
import org.ian.trainingdummy.core.model.ComparisonSnapshot
import org.ian.trainingdummy.core.model.DpsSession
import org.ian.trainingdummy.core.model.DummyBehaviorMode
import org.ian.trainingdummy.core.model.DummyBossHookState
import org.ian.trainingdummy.core.model.DummyTier
import org.ian.trainingdummy.core.model.EntityMimicryProfile
import org.ian.trainingdummy.core.model.HitRecord
import org.ian.trainingdummy.core.ui.DummyTelemetrySnapshot
import org.ian.trainingdummy.platform.compat.CuriosCompat
import org.ian.trainingdummy.platform.item.CurioStackRecord
import org.ian.trainingdummy.platform.item.DummyItemData
import org.ian.trainingdummy.platform.item.DummyLinkerItem
import org.ian.trainingdummy.platform.item.DummyUpgradeItem
import org.ian.trainingdummy.platform.item.TrainingDummyItem
import org.ian.trainingdummy.platform.network.payloads.OpenDummyScreenPayload
import org.ian.trainingdummy.platform.network.payloads.SyncDummyDetailsPayload
import org.ian.trainingdummy.platform.network.payloads.SyncDummyStatePayload
import org.ian.trainingdummy.platform.registry.ModDataComponents
import org.ian.trainingdummy.platform.registry.ModItems
import java.util.concurrent.atomic.AtomicLong

class TrainingDummyEntity(
    entityType: EntityType<out LivingEntity>,
    level: Level
) : LivingEntity(entityType, level) {

    // Lateinit-backed lazy accessors prevent NullPointerException if NeoForge/Curios/other mods
    // inspect equipment or Curios during Entity.<init> (EntityEvent.EntityConstructing) before
    // subclass field initializers execute.
    private lateinit var _handItems: NonNullList<ItemStack>
    private val handItems: NonNullList<ItemStack>
        get() {
            if (!::_handItems.isInitialized) {
                _handItems = NonNullList.withSize(2, ItemStack.EMPTY)
            }
            return _handItems
        }

    private lateinit var _armorItems: NonNullList<ItemStack>
    private val armorItems: NonNullList<ItemStack>
        get() {
            if (!::_armorItems.isInitialized) {
                _armorItems = NonNullList.withSize(4, ItemStack.EMPTY)
            }
            return _armorItems
        }

    private lateinit var _curioItems: MutableList<CuriosCompat.CurioSlotEntry>
    private val curioItems: MutableList<CuriosCompat.CurioSlotEntry>
        get() {
            if (!::_curioItems.isInitialized) {
                _curioItems = mutableListOf()
            }
            return _curioItems
        }

    var dummyConfig: DummyConfig = DummyConfig()
        private set

    var bossHookState: DummyBossHookState = DummyBossHookState()
        private set

    @Transient
    var previewBehaviorOverride: DummyBehaviorMode? = null

    val dpsCalculator = DpsCalculator()
    val damageAccumulator = DamageAccumulator()
    val comparisonEngine = ComparisonEngine()
    val hitHistory = HitHistoryRingBuffer(HitHistoryRingBuffer.DEFAULT_CAPACITY)
    val environmentalCooldown = EnvironmentalDamageCooldown()

    var lastHit: HitRecord? = null
        private set
    private var recentComparisonHits: List<HitRecord> = emptyList()
    var lastHitTick: Long = -1L
        private set
    var lastComparisonLeaderKey: String? = null
        private set
    var comparisonLeaderChanged: Boolean = false
        private set

    private var healCooldownTicks: Int = 0
    private var lastSyncedEffectHash: Int = 0
    private var lastSyncedAttrHash: Int = 0
    private var curiosPendingLevelInit: Boolean = false

    private var inHurtPipeline: Boolean = false
    private var hurtHadKnockback: Boolean = false
    private var hurtKbDirX: Float = 0f
    private var hurtKbDirZ: Float = 0f
    private var pendingExtremeHit: Boolean = false

    /**
     * Pure client-side visual animation state driven by ageInTicks (tickCount + partialTick)
     * to guarantee smooth interpolation across consecutive hits and Mace squashes.
     */
    val visualAnim = VisualAnimState()

    class VisualAnimState {
        var spawnRequested: Boolean = false
        var spawnActive: Boolean = false
        var spawnStartAge: Float = 0f
        var initialSpawnChecked: Boolean = false

        var hitRequested: Boolean = false
        var hitActive: Boolean = false
        var hitStartAge: Float = 0f
        var hitPitch: Float = -1f
        var hitRoll: Float = 0f
        var hitStrength: Float = 1f
        var wasBlocked: Boolean = false

        var offsetXRot: Float = 0f
        var offsetZRot: Float = 0f
        var offsetYRot: Float = 0f
        var lastXRot: Float = 0f
        var lastZRot: Float = 0f
        var lastYRot: Float = 0f

        var maceRequested: Boolean = false
        var maceActive: Boolean = false
        var maceStartAge: Float = 0f
        var maceTargetYScale: Float = 1f
        var maceStartYScale: Float = 1f
        var lastYScale: Float = 1f

        var secretStartAge: Float = -1f
        var lastSecretModeSeen: Int = 0

        fun requestSpawn() {
            spawnRequested = true
        }

        fun requestHit(
            pitch: Float,
            roll: Float,
            strength: Float,
            isMace: Boolean,
            finalDamage: Float,
            blocked: Boolean
        ) {
            hitPitch = pitch
            hitRoll = roll
            hitStrength = strength
            wasBlocked = blocked
            hitRequested = true

            if (isMace) {
                val targetScale = (1.0f - (finalDamage / 100.0f)).coerceIn(0.22f, 0.85f)
                maceTargetYScale = minOf(targetScale, lastYScale)
                maceRequested = true
            } else if (maceActive && lastYScale < 0.99f) {
                // Non-mace hit gently helps a squashed dummy release back if still squashed
                maceTargetYScale = (lastYScale + 0.15f).coerceAtMost(1.0f)
                maceRequested = true
            }
        }
    }

    init {
        isNoGravity = false
    }

    override fun handleEntityEvent(id: Byte) {
        if (id.toInt() == 42) {
            if (level().isClientSide) {
                visualAnim.requestSpawn()
            }
        } else {
            super.handleEntityEvent(id)
        }
    }

    override fun defineSynchedData(builder: SynchedEntityData.Builder) {
        super.defineSynchedData(builder)
        builder.define(DATA_TIER, DummyTier.BASE.id)
        builder.define(DATA_ACTIVE_MODE, CombatMode.SIMPLE.id)
        builder.define(DATA_FLOATING_DAMAGE, true)
        builder.define(DATA_MIMICRY_ID, EntityMimicryProfile.DEFAULT_ID)
        builder.define(DATA_TANK_MAX_HP, 20.0f)
        builder.define(DATA_SECRET_MODE, 0)
        builder.define(DATA_SECRET_TICKS, 0)
        builder.define(DATA_SECRET_DIR_X, 0f)
        builder.define(DATA_SECRET_DIR_Z, 1f)
        builder.define(DATA_BEHAVIOR_MODE, DummyBehaviorMode.PASSIVE.id)
    }

    fun getTier(): DummyTier = DummyTier.fromId(entityData.get(DATA_TIER))

    fun getBehaviorMode(): DummyBehaviorMode = DummyBehaviorMode.fromId(entityData.get(DATA_BEHAVIOR_MODE))

    fun getMimickedEntityId(): String = entityData.get(DATA_MIMICRY_ID)

    fun getSecretAnimMode(): Int = entityData.get(DATA_SECRET_MODE)

    fun getSecretAnimTicks(): Int = entityData.get(DATA_SECRET_TICKS)

    fun getSecretDirX(): Float = entityData.get(DATA_SECRET_DIR_X)

    fun getSecretDirZ(): Float = entityData.get(DATA_SECRET_DIR_Z)

    fun resolveMimickedEntityType(): EntityType<*>? {
        if (!getTier().supportsEntityMimicry) return null
        return EntityMimicryBridge.resolveEntityType(getMimickedEntityId())
    }

    fun upgradeTo(newTier: DummyTier): Boolean {
        val current = getTier()
        if (current == newTier || current == DummyTier.BOSS) return false
        applyConfig(dummyConfig.copy(tier = newTier))
        playSound(SoundEvents.ANVIL_USE, 0.7f, 1.25f)
        return true
    }

    fun applyConfig(newConfig: DummyConfig) {
        val coerced = newConfig.coerced()
        val mimicProfile = if (coerced.tier.supportsEntityMimicry) {
            EntityMimicryBridge.buildProfile(coerced.mimicryProfile.entityTypeId)
        } else {
            EntityMimicryProfile.NONE
        }
        dummyConfig = coerced.copy(mimicryProfile = mimicProfile)

        entityData.set(DATA_TIER, dummyConfig.tier.id)
        entityData.set(DATA_ACTIVE_MODE, dummyConfig.effectiveMode().id)
        entityData.set(DATA_FLOATING_DAMAGE, dummyConfig.effectiveFloatingDamageEnabled())
        entityData.set(DATA_MIMICRY_ID, dummyConfig.mimicryProfile.entityTypeId)
        entityData.set(DATA_TANK_MAX_HP, dummyConfig.tankMaxHp.toFloat())
        entityData.set(DATA_BEHAVIOR_MODE, dummyConfig.effectiveBehaviorMode().id)

        dpsCalculator.updateSettings(dummyConfig.dpsWindowMs, dummyConfig.dpsInactivityResetMs)

        getAttribute(Attributes.MAX_HEALTH)?.baseValue = dummyConfig.tankMaxHp
        super.setHealth(dummyConfig.tankMaxHp.toFloat())

        if (!level().isClientSide) {
            broadcastStateToTracking()
        }
    }

    fun resetCombatStats() {
        dpsCalculator.reset()
        damageAccumulator.reset()
        comparisonEngine.clear()
        hitHistory.clear()
        environmentalCooldown.clear()
        recentComparisonHits = emptyList()
        lastHit = null
        lastHitTick = -1L
        lastComparisonLeaderKey = null
        comparisonLeaderChanged = false
        super.setHealth(maxHealth)
        if (!level().isClientSide) {
            broadcastStateToTracking()
        }
    }

    fun clearHitHistoryCache() {
        hitHistory.clear()
        damageAccumulator.reset()
        if (!level().isClientSide) {
            broadcastStateToTracking()
        }
    }

    override fun onRemovedFromLevel() {
        super.onRemovedFromLevel()
        hitHistory.clear()
        damageAccumulator.reset()
        environmentalCooldown.clear()
        recentComparisonHits = emptyList()
    }

    fun recordHit(hit: HitRecord): DummyTelemetrySnapshot {
        lastHit = hit
        lastHitTick = level().gameTime
        hitHistory.record(hit)
        recentComparisonHits = HitHistoryRingBuffer.updateDistinctComparisonPair(recentComparisonHits, hit)
        val session = dpsCalculator.recordHit(hit)
        val accSession = damageAccumulator.recordHit(hit)
        val prevLeader = comparisonEngine.snapshot().bestByDpsKey
        val compSnap = comparisonEngine.recordHit(hit)
        val newLeader = compSnap.bestByDpsKey
        comparisonLeaderChanged = prevLeader != null && newLeader != null && prevLeader != newLeader
        lastComparisonLeaderKey = newLeader
        healCooldownTicks = 10
        return DummyTelemetrySnapshot(
            config = dummyConfig,
            lastHit = hit,
            dpsSession = session,
            accumulatorSession = accSession,
            comparison = compSnap,
            recentComparisonHits = recentComparisonHits,
            lastComparisonLeaderKey = lastComparisonLeaderKey,
            comparisonLeaderChanged = comparisonLeaderChanged
        )
    }

    fun buildTelemetrySnapshot(): DummyTelemetrySnapshot = DummyTelemetrySnapshot(
        config = dummyConfig,
        lastHit = lastHit,
        dpsSession = dpsCalculator.currentSession,
        accumulatorSession = damageAccumulator.currentSession,
        comparison = comparisonEngine.snapshot(),
        recentComparisonHits = recentComparisonHits,
        lastComparisonLeaderKey = lastComparisonLeaderKey,
        comparisonLeaderChanged = comparisonLeaderChanged
    )

    fun broadcastStateToTracking() {
        if (level().isClientSide) return
        val snapshot = buildTelemetrySnapshot()
        PacketDistributor.sendToPlayersTrackingEntity(
            this,
            SyncDummyStatePayload(
                dummyEntityId = id,
                config = snapshot.config,
                dpsSession = snapshot.dpsSession,
                comparison = snapshot.comparison,
                lastHit = snapshot.lastHit,
                recentComparisonHits = snapshot.recentComparisonHits,
                accumulatorSession = snapshot.accumulatorSession
            )
        )
    }

    fun buildDetailsPayload(statusMessage: String? = null): SyncDummyDetailsPayload {
        val records = curioItems.map {
            CurioStackRecord(
                slotType = it.slotType,
                slotIndex = it.slotIndex,
                stack = it.stack.copy(),
                cosmeticStack = it.cosmeticStack.copy(),
                renders = it.renders,
                hasCosmetic = it.hasCosmetic
            )
        }
        val effects = DummyEquipmentHandler.inspectActiveEffects(this)
        val attrs = DummyEquipmentHandler.inspectNonDefaultAttributes(this)
        return SyncDummyDetailsPayload(
            dummyEntityId = id,
            curiosLoaded = CuriosCompat.isLoaded(),
            curioSlots = records,
            activeEffects = effects,
            attributeDeltas = attrs,
            statusMessage = statusMessage
        )
    }

    override fun startSeenByPlayer(serverPlayer: ServerPlayer) {
        super.startSeenByPlayer(serverPlayer)
        sendDetailsTo(serverPlayer)
        val snapshot = buildTelemetrySnapshot()
        PacketDistributor.sendToPlayer(
            serverPlayer,
            SyncDummyStatePayload(
                dummyEntityId = id,
                config = snapshot.config,
                dpsSession = snapshot.dpsSession,
                comparison = snapshot.comparison,
                lastHit = snapshot.lastHit,
                recentComparisonHits = snapshot.recentComparisonHits,
                accumulatorSession = snapshot.accumulatorSession
            )
        )
    }

    fun broadcastDetailsToTracking() {
        if (level().isClientSide) return
        PacketDistributor.sendToPlayersTrackingEntity(this, buildDetailsPayload())
    }

    fun sendDetailsTo(player: ServerPlayer, statusMessage: String? = null) {
        if (level().isClientSide) return
        PacketDistributor.sendToPlayer(player, buildDetailsPayload(statusMessage))
    }

    fun ensureCurioSlotsFrom(player: Player) {
        if (!CuriosCompat.isLoaded()) return
        val playerSlots = CuriosCompat.getEntityCurioSlots(player)
        if (playerSlots.isEmpty()) return
        val existingByKey = curioItems.associateBy { it.slotType to it.slotIndex }
        val merged = mutableListOf<CuriosCompat.CurioSlotEntry>()
        for (p in playerSlots) {
            val prev = existingByKey[p.slotType to p.slotIndex]
            merged.add(
                CuriosCompat.CurioSlotEntry(
                    slotType = p.slotType,
                    slotIndex = p.slotIndex,
                    stack = prev?.stack?.copy() ?: ItemStack.EMPTY,
                    cosmeticStack = prev?.cosmeticStack?.copy() ?: ItemStack.EMPTY,
                    renders = prev?.renders ?: true,
                    hasCosmetic = p.hasCosmetic
                )
            )
        }
        // Keep any extra slots that were stored from another player
        for (ex in curioItems) {
            if ((!ex.stack.isEmpty || !ex.cosmeticStack.isEmpty) &&
                merged.none { it.slotType == ex.slotType && it.slotIndex == ex.slotIndex }
            ) {
                merged.add(ex)
            }
        }
        curioItems.clear()
        curioItems.addAll(merged)
    }

    fun getCurioSlots(): List<CuriosCompat.CurioSlotEntry> = curioItems.toList()

    fun getCurioSlotEntry(slotType: String, slotIndex: Int): CuriosCompat.CurioSlotEntry? =
        curioItems.firstOrNull { it.slotType == slotType && it.slotIndex == slotIndex }

    fun getCurioStack(slotType: String, slotIndex: Int): ItemStack =
        curioItems.firstOrNull { it.slotType == slotType && it.slotIndex == slotIndex }?.stack ?: ItemStack.EMPTY

    fun getCurioCosmeticStack(slotType: String, slotIndex: Int): ItemStack =
        curioItems.firstOrNull { it.slotType == slotType && it.slotIndex == slotIndex }?.cosmeticStack ?: ItemStack.EMPTY

    fun setCurioStack(slotType: String, slotIndex: Int, stack: ItemStack) {
        val idx = curioItems.indexOfFirst { it.slotType == slotType && it.slotIndex == slotIndex }
        val prevEntry = if (idx >= 0) curioItems[idx] else null
        val prevStack = prevEntry?.stack?.copy() ?: ItemStack.EMPTY
        val newStack = stack.copy()
        val updated = if (prevEntry != null) {
            prevEntry.copy(stack = newStack)
        } else {
            CuriosCompat.CurioSlotEntry(
                slotType = slotType,
                slotIndex = slotIndex,
                stack = newStack,
                cosmeticStack = ItemStack.EMPTY,
                renders = true,
                hasCosmetic = CuriosCompat.querySlotHasCosmetic(slotType)
            )
        }
        if (idx >= 0) {
            curioItems[idx] = updated
        } else {
            curioItems.add(updated)
        }
        if (!level().isClientSide) {
            CuriosCompat.applyCurioAttributesToDummy(this, curioItems)
            CuriosCompat.fireCurioEquipChange(this, slotType, slotIndex, prevStack, newStack, updated.renders)
        }
    }

    /**
     * Equips or clears a cosmetic-only Curio stack. Never modifies attributes or triggers curioTick/onEquip/onUnequip.
     */
    fun setCurioCosmeticStack(slotType: String, slotIndex: Int, cosmeticStack: ItemStack) {
        val idx = curioItems.indexOfFirst { it.slotType == slotType && it.slotIndex == slotIndex }
        val newCosmetic = cosmeticStack.copy()
        if (idx >= 0) {
            curioItems[idx] = curioItems[idx].copy(cosmeticStack = newCosmetic)
        } else {
            curioItems.add(
                CuriosCompat.CurioSlotEntry(
                    slotType = slotType,
                    slotIndex = slotIndex,
                    stack = ItemStack.EMPTY,
                    cosmeticStack = newCosmetic,
                    renders = true,
                    hasCosmetic = CuriosCompat.querySlotHasCosmetic(slotType)
                )
            )
        }
    }

    /**
     * Toggles visual rendering of a specific Curio slot without altering attributes or passive effects.
     */
    fun toggleCurioSlotVisibility(slotType: String, slotIndex: Int): Boolean {
        val idx = curioItems.indexOfFirst { it.slotType == slotType && it.slotIndex == slotIndex }
        if (idx < 0) return false
        val current = curioItems[idx]
        curioItems[idx] = current.copy(renders = !current.renders)
        return true
    }

    fun applyCurioRecords(records: List<CurioStackRecord>) {
        val previous = if (!level().isClientSide) curioItems.toList() else emptyList()
        curioItems.clear()
        records.forEach {
            curioItems.add(
                CuriosCompat.CurioSlotEntry(
                    slotType = it.slotType,
                    slotIndex = it.slotIndex,
                    stack = it.stack.copy(),
                    cosmeticStack = it.cosmeticStack.copy(),
                    renders = it.renders,
                    hasCosmetic = it.hasCosmetic
                )
            )
        }
        if (!level().isClientSide) {
            for (prev in previous) {
                if (!prev.stack.isEmpty) {
                    CuriosCompat.fireCurioEquipChange(this, prev.slotType, prev.slotIndex, prev.stack, ItemStack.EMPTY, prev.renders)
                }
            }
            CuriosCompat.applyCurioAttributesToDummy(this, curioItems)
            for (entry in curioItems) {
                if (!entry.stack.isEmpty) {
                    CuriosCompat.fireCurioEquipChange(this, entry.slotType, entry.slotIndex, ItemStack.EMPTY, entry.stack, entry.renders)
                }
            }
        }
    }

    override fun onAddedToLevel() {
        super.onAddedToLevel()
        if (!level().isClientSide && curiosPendingLevelInit) {
            curiosPendingLevelInit = false
            CuriosCompat.applyCurioAttributesToDummy(this, curioItems)
            for (entry in curioItems) {
                if (!entry.stack.isEmpty) {
                    CuriosCompat.fireCurioEquipChange(this, entry.slotType, entry.slotIndex, ItemStack.EMPTY, entry.stack, entry.renders)
                }
            }
        }
    }

    override fun tick() {
        super.tick()
        // Lock body/head yaw identically to fixed entity yRot so the basePlate never drifts during hurt/animations
        yBodyRot = yRot
        yBodyRotO = yRot
        yHeadRot = yRot
        yHeadRotO = yRot
        setXRot(0.0f)
        xRotO = 0.0f
        if (!level().isClientSide) {
            val secretTicks = getSecretAnimTicks()
            if (secretTicks > 0) {
                val next = secretTicks - 1
                entityData.set(DATA_SECRET_TICKS, next)
                if (next == 0) {
                    entityData.set(DATA_SECRET_MODE, 0)
                    (level() as? ServerLevel)?.sendParticles(
                        ParticleTypes.POOF,
                        x, y + 0.9, z,
                        14, 0.28, 0.45, 0.28, 0.04
                    )
                    playSound(SoundEvents.ARMOR_STAND_PLACE, 0.9f, 1.15f)
                    level().broadcastEntityEvent(this, 42.toByte())
                }
            }

            val nowMs = System.currentTimeMillis()
            val reset = dpsCalculator.tick(nowMs)
            if (reset) {
                broadcastStateToTracking()
            }
            if (healCooldownTicks > 0) {
                healCooldownTicks--
                if (healCooldownTicks == 0 && health < maxHealth) {
                    super.setHealth(maxHealth)
                }
            } else if (health < maxHealth) {
                super.setHealth(maxHealth)
            }

            if (curioItems.isNotEmpty()) {
                CuriosCompat.tickDummyCurios(this, curioItems)
            }

            tickBehaviorHooks(level().gameTime)

            if (tickCount % 10 == 0) {
                val effHash = activeEffects.map {
                    "${BuiltInRegistries.MOB_EFFECT.getKey(it.effect.value())}:${it.amplifier}:${it.duration / 20}"
                }.hashCode()
                val attrHash = DummyEquipmentHandler.inspectNonDefaultAttributes(this).hashCode()
                if (effHash != lastSyncedEffectHash || attrHash != lastSyncedAttrHash) {
                    lastSyncedEffectHash = effHash
                    lastSyncedAttrHash = attrHash
                    broadcastDetailsToTracking()
                }
            }
        }
    }

    override fun isPickable(): Boolean = getSecretAnimMode() == 0 && super.isPickable()

    override fun interactAt(player: Player, vec: Vec3, hand: InteractionHand): InteractionResult {
        if (getSecretAnimMode() != 0) return InteractionResult.PASS
        val held = player.getItemInHand(hand)

        // Linker tool: bind directly here so BOTH mainhand and offhand work in Survival & Creative
        if (held.item is DummyLinkerItem) {
            return DummyLinkerItem.bindStackToDummy(held, player, this, hand)
        }
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS
        if (player.offhandItem.item is DummyLinkerItem) {
            return InteractionResult.PASS
        }

        // TrainingDummyItem quick-swap is handled by TrainingDummyItem
        if (held.item is TrainingDummyItem) {
            return InteractionResult.PASS
        }

        // Upgrade item converts BASE -> UPGRADED
        if (held.item is DummyUpgradeItem) {
            if (!level().isClientSide && getTier() == DummyTier.BASE) {
                if (upgradeTo(DummyTier.UPGRADED) && !player.abilities.instabuild) {
                    held.shrink(1)
                }
            }
            return InteractionResult.sidedSuccess(level().isClientSide)
        }

        // Sneak + empty hand collects the entire Dummy as an ItemStack preserving all gear, Curios, upgrades & config
        if (player.isShiftKeyDown && held.isEmpty) {
            if (!level().isClientSide) {
                collectAsItem(player)
            }
            return InteractionResult.sidedSuccess(level().isClientSide)
        }

        // Equip/swap armor, shield, sword, or Curio on Upgraded Dummy (if world right-click equip is enabled)
        if (dummyConfig.allowWorldRightClickEquip && getTier().supportsEquipment && !held.isEmpty) {
            if (CuriosCompat.isLoaded() && CuriosCompat.isCurioItem(held)) {
                if (!level().isClientSide) {
                    ensureCurioSlotsFrom(player)
                    val target = CuriosCompat.findTargetCurioSlot(player, curioItems, held)
                    if (target != null) {
                        if (!DummyEquipmentHandler.canRemoveFromDummy(this, target.stack)) {
                            (player as? ServerPlayer)?.displayClientMessage(
                                Component.translatable("message.trainingdummy.equip.binding_curio"),
                                true
                            )
                            return InteractionResult.CONSUME
                        }
                        val existing = target.stack.copy()
                        setCurioStack(target.slotType, target.slotIndex, held.copyWithCount(1))
                        if (!player.abilities.instabuild) {
                            held.shrink(1)
                            if (!existing.isEmpty && !player.inventory.add(existing)) {
                                spawnAtLocation(existing)
                            }
                        }
                        playSound(SoundEvents.ARMOR_EQUIP_GENERIC.value(), 0.8f, 1.0f)
                        broadcastStateToTracking()
                        broadcastDetailsToTracking()
                        return InteractionResult.CONSUME
                    }
                } else {
                    return InteractionResult.SUCCESS
                }
            }

            val targetSlot = DummyEquipmentHandler.targetSlotForItem(held)
            if (targetSlot != null) {
                if (!level().isClientSide) {
                    val existing = getItemBySlot(targetSlot).copy()
                    if (!DummyEquipmentHandler.canRemoveFromDummy(this, existing)) {
                        (player as? ServerPlayer)?.displayClientMessage(
                            Component.translatable("message.trainingdummy.equip.binding_armor_swap"),
                            true
                        )
                        return InteractionResult.CONSUME
                    }
                    val toEquip = held.copyWithCount(1)
                    setItemSlot(targetSlot, toEquip)
                    if (!player.abilities.instabuild) {
                        held.shrink(1)
                        if (!existing.isEmpty && !player.inventory.add(existing)) {
                            spawnAtLocation(existing)
                        }
                    }
                    playSound(SoundEvents.ARMOR_EQUIP_GENERIC.value(), 0.8f, 1.0f)
                    broadcastStateToTracking()
                    broadcastDetailsToTracking()
                }
                return InteractionResult.sidedSuccess(level().isClientSide)
            }
        }

        if (dummyConfig.openMenuOnlyFromBase && vec.y > 0.32) {
            return InteractionResult.PASS
        }

        if (!level().isClientSide && player is ServerPlayer) {
            ensureCurioSlotsFrom(player)
            openMenuFor(player)
        }
        return InteractionResult.sidedSuccess(level().isClientSide)
    }

    fun openMenuFor(player: ServerPlayer) {
        ensureCurioSlotsFrom(player)
        val snap = buildTelemetrySnapshot()
        PacketDistributor.sendToPlayer(
            player,
            OpenDummyScreenPayload(
                dummyEntityId = id,
                config = snap.config,
                dpsSession = snap.dpsSession,
                comparison = snap.comparison,
                lastHit = snap.lastHit,
                recentComparisonHits = snap.recentComparisonHits,
                recentHits = hitHistory.snapshot(),
                accumulatorSession = snap.accumulatorSession
            )
        )
        sendDetailsTo(player)
    }

    fun collectAsItem(player: Player?) {
        if (isRemoved) return
        val itemStack = convertToItemStack()
        discard()
        playSound(SoundEvents.ARMOR_STAND_BREAK, 0.8f, 1.1f)
        if (player != null) {
            if (!player.inventory.add(itemStack)) {
                player.drop(itemStack, false)
            }
        } else {
            spawnAtLocation(itemStack)
        }
    }

    fun exportItemData(): DummyItemData {
        val armor = armorItems.map { it.copy() }
        val hands = handItems.map { it.copy() }
        val curios = curioItems.map {
            CurioStackRecord(
                slotType = it.slotType,
                slotIndex = it.slotIndex,
                stack = it.stack.copy(),
                cosmeticStack = it.cosmeticStack.copy(),
                renders = it.renders,
                hasCosmetic = it.hasCosmetic
            )
        }
        val cName = if (hasCustomName()) customName?.string ?: dummyConfig.customName else dummyConfig.customName
        return DummyItemData(
            tier = getTier(),
            config = dummyConfig,
            armor = armor,
            hands = hands,
            curios = curios,
            customName = cName
        )
    }

    fun applyItemData(data: DummyItemData) {
        for (i in 0 until minOf(armorItems.size, data.armor.size)) {
            val slot = EquipmentSlot.entries.firstOrNull { it.type == EquipmentSlot.Type.HUMANOID_ARMOR && it.index == i }
            if (slot != null) setItemSlot(slot, data.armor[i].copy())
        }
        for (i in 0 until minOf(handItems.size, data.hands.size)) {
            val slot = EquipmentSlot.entries.firstOrNull { it.type == EquipmentSlot.Type.HAND && it.index == i }
            if (slot != null) setItemSlot(slot, data.hands[i].copy())
        }
        applyCurioRecords(data.curios)
        applyConfig(data.config.copy(tier = data.tier))
        if (data.customName.isNotBlank()) {
            customName = Component.literal(data.customName)
        }
        if (!level().isClientSide) {
            broadcastStateToTracking()
            broadcastDetailsToTracking()
        }
    }

    fun convertToItemStack(): ItemStack {
        val baseItem = if (getTier() == DummyTier.UPGRADED || getTier() == DummyTier.BOSS) {
            ModItems.UPGRADED_TRAINING_DUMMY
        } else {
            ModItems.TRAINING_DUMMY
        }
        val stack = ItemStack(baseItem)
        val data = exportItemData()
        if (data.hasAnyEquipmentOrConfig()) {
            stack.set(ModDataComponents.DUMMY_DATA, data)
        }
        if (data.customName.isNotBlank()) {
            stack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal(data.customName))
        }
        return stack
    }

    override fun getPickedResult(target: HitResult): ItemStack = convertToItemStack()

    fun clearAllEquipmentToPlayer(player: Player?): String? {
        val slots = listOf(
            EquipmentSlot.HEAD,
            EquipmentSlot.CHEST,
            EquipmentSlot.LEGS,
            EquipmentSlot.FEET,
            EquipmentSlot.OFFHAND,
            EquipmentSlot.MAINHAND
        )
        var blockedBinding = false
        for (slot in slots) {
            val item = getItemBySlot(slot)
            if (!item.isEmpty) {
                if (!DummyEquipmentHandler.canRemoveFromDummy(this, item)) {
                    blockedBinding = true
                    continue
                }
                setItemSlot(slot, ItemStack.EMPTY)
                if (player != null) {
                    if (!player.inventory.add(item)) {
                        spawnAtLocation(item)
                    }
                } else {
                    spawnAtLocation(item)
                }
            }
        }
        for (i in curioItems.indices) {
            var entry = curioItems[i]
            if (!entry.stack.isEmpty) {
                if (!DummyEquipmentHandler.canRemoveFromDummy(this, entry.stack)) {
                    blockedBinding = true
                } else {
                    val removed = entry.stack.copy()
                    entry = entry.copy(stack = ItemStack.EMPTY)
                    curioItems[i] = entry
                    if (!level().isClientSide) {
                        CuriosCompat.fireCurioEquipChange(this, entry.slotType, entry.slotIndex, removed, ItemStack.EMPTY, entry.renders)
                    }
                    if (player != null) {
                        if (!player.inventory.add(removed)) {
                            spawnAtLocation(removed)
                        }
                    } else {
                        spawnAtLocation(removed)
                    }
                }
            }
            if (!entry.cosmeticStack.isEmpty) {
                val removedCosmetic = entry.cosmeticStack.copy()
                entry = entry.copy(cosmeticStack = ItemStack.EMPTY)
                curioItems[i] = entry
                if (player != null) {
                    if (!player.inventory.add(removedCosmetic)) {
                        spawnAtLocation(removedCosmetic)
                    }
                } else {
                    spawnAtLocation(removedCosmetic)
                }
            }
        }
        CuriosCompat.applyCurioAttributesToDummy(this, curioItems)
        broadcastStateToTracking()
        broadcastDetailsToTracking()
        return if (blockedBinding) "message.trainingdummy.equip.binding_clear" else null
    }

    override fun onEffectAdded(effectInstance: MobEffectInstance, entity: Entity?) {
        super.onEffectAdded(effectInstance, entity)
        if (!level().isClientSide) broadcastDetailsToTracking()
    }

    override fun onEffectUpdated(effectInstance: MobEffectInstance, forced: Boolean, entity: Entity?) {
        super.onEffectUpdated(effectInstance, forced, entity)
        if (!level().isClientSide) broadcastDetailsToTracking()
    }

    override fun onEffectRemoved(effectInstance: MobEffectInstance) {
        super.onEffectRemoved(effectInstance)
        if (!level().isClientSide) broadcastDetailsToTracking()
    }

    override fun isBlocking(): Boolean {
        val activeBehavior = previewBehaviorOverride ?: getBehaviorMode()
        return activeBehavior == DummyBehaviorMode.SHIELD_GUARD &&
            getTier().supportsShieldBlock &&
            DummyEquipmentHandler.isShield(getItemBySlot(EquipmentSlot.OFFHAND))
    }

    override fun isUsingItem(): Boolean = isBlocking()

    override fun getUsedItemHand(): InteractionHand =
        if (isBlocking()) InteractionHand.OFF_HAND else super.getUsedItemHand()

    override fun getUseItem(): ItemStack {
        val offhand = getItemBySlot(EquipmentSlot.OFFHAND)
        return if (isBlocking()) offhand else super.getUseItem()
    }

    override fun hurtCurrentlyUsedShield(damageAmount: Float) {
        // Test shields do not lose durability on the Training Dummy
    }

    fun canEnterBossMode(): Boolean =
        getTier() == DummyTier.BOSS && DummyBehaviorMode.BOSS_ENCOUNTER.isImplemented

    fun onShieldBlockHook(source: DamageSource, blockedDamage: Double) {
        bossHookState = bossHookState.copy(shieldBlocksInWindow = bossHookState.shieldBlocksInWindow + 1)
    }

    fun tickBehaviorHooks(gameTime: Long) {
        if (bossHookState.shieldBlocksInWindow > 0 && gameTime % 100L == 0L) {
            bossHookState = bossHookState.copy(shieldBlocksInWindow = 0)
        }
    }

    override fun isInvertedHealAndHarm(): Boolean {
        val mimicked = resolveMimickedEntityType()
        return mimicked?.`is`(EntityTypeTags.INVERTED_HEALING_AND_HARM) ?: super.isInvertedHealAndHarm()
    }

    override fun setHealth(health: Float) {
        // Keep dummy alive regardless of damage magnitude; DamageCaptureHandler captures exact pre/post numbers
        super.setHealth(health.coerceAtLeast(1.0f))
    }

    override fun isDeadOrDying(): Boolean = false

    override fun die(damageSource: DamageSource) {
        // Never die
    }

    override fun isPushable(): Boolean = false

    override fun doPush(entity: Entity) {
        // Stationary dummy
    }

    override fun push(x: Double, y: Double, z: Double) {
        // Stationary dummy
    }

    override fun hurt(source: DamageSource, amount: Float): Boolean {
        inHurtPipeline = true
        hurtHadKnockback = false
        hurtKbDirX = 0f
        hurtKbDirZ = 0f
        pendingExtremeHit = false
        return try {
            super.hurt(source, amount)
        } finally {
            val trigger = pendingExtremeHit
            val hadKb = hurtHadKnockback
            val dirX = hurtKbDirX
            val dirZ = hurtKbDirZ
            inHurtPipeline = false
            pendingExtremeHit = false
            if (trigger && !level().isClientSide) {
                triggerSecretAnimation(if (hadKb) 1 else 2, dirX, dirZ)
            }
        }
    }

    override fun knockback(strength: Double, x: Double, z: Double) {
        if (inHurtPipeline && strength > 0.001) {
            val len = kotlin.math.sqrt(x * x + z * z)
            if (len > 1.0e-4) {
                hurtHadKnockback = true
                hurtKbDirX = (-x / len).toFloat()
                hurtKbDirZ = (-z / len).toFloat()
            }
        }
        // Keep dummy anchored on its spot while still allowing hurt animation
    }

    fun markExtremeHit(source: DamageSource) {
        if (level().isClientSide || getSecretAnimMode() != 0) return
        if (inHurtPipeline) {
            pendingExtremeHit = true
            if (!source.`is`(DamageTypeTags.NO_KNOCKBACK)) {
                val attacker = source.directEntity ?: source.entity
                if (attacker != null) {
                    val dx = x - attacker.x
                    val dz = z - attacker.z
                    val len = kotlin.math.sqrt(dx * dx + dz * dz)
                    if (len > 1.0e-4) {
                        hurtKbDirX = (dx / len).toFloat()
                        hurtKbDirZ = (dz / len).toFloat()
                    }
                }
            }
        } else {
            triggerSecretAnimation(2, 0f, 0f)
        }
    }

    private fun triggerSecretAnimation(mode: Int, dirX: Float, dirZ: Float) {
        if (level().isClientSide || getSecretAnimMode() != 0) return
        val len = kotlin.math.sqrt((dirX * dirX + dirZ * dirZ).toDouble())
        val nx = if (len > 1.0e-4) (dirX / len).toFloat() else 0f
        val nz = if (len > 1.0e-4) (dirZ / len).toFloat() else 1f
        entityData.set(DATA_SECRET_DIR_X, nx)
        entityData.set(DATA_SECRET_DIR_Z, nz)
        entityData.set(DATA_SECRET_MODE, mode)
        entityData.set(DATA_SECRET_TICKS, 100)

        val serverLevel = level() as? ServerLevel
        if (mode == 1) {
            serverLevel?.sendParticles(ParticleTypes.EXPLOSION, x, y + 1.1, z, 2, 0.25, 0.25, 0.25, 0.0)
            serverLevel?.sendParticles(ParticleTypes.CLOUD, x, y + 0.9, z, 22, 0.35, 0.45, 0.35, 0.12)
            playSound(SoundEvents.GENERIC_EXPLODE.value(), 0.85f, 1.35f)
        } else {
            serverLevel?.sendParticles(ParticleTypes.LARGE_SMOKE, x, y + 1.0, z, 26, 0.32, 0.55, 0.32, 0.05)
            serverLevel?.sendParticles(ParticleTypes.POOF, x, y + 0.9, z, 18, 0.25, 0.5, 0.25, 0.06)
            playSound(SoundEvents.SAND_BREAK, 1.0f, 0.85f)
        }
    }

    override fun decreaseAirSupply(currentAir: Int): Int = currentAir

    override fun getHurtSound(damageSource: DamageSource): SoundEvent = SoundEvents.ARMOR_STAND_HIT

    override fun getDeathSound(): SoundEvent = SoundEvents.ARMOR_STAND_BREAK

    override fun getArmorSlots(): Iterable<ItemStack> = armorItems

    override fun getItemBySlot(slot: EquipmentSlot): ItemStack = when (slot.type) {
        EquipmentSlot.Type.HAND -> handItems[slot.index]
        EquipmentSlot.Type.HUMANOID_ARMOR -> armorItems[slot.index]
        else -> ItemStack.EMPTY
    }

    override fun setItemSlot(slot: EquipmentSlot, stack: ItemStack) {
        verifyEquippedItem(stack)
        when (slot.type) {
            EquipmentSlot.Type.HAND -> onEquipItem(slot, handItems.set(slot.index, stack), stack)
            EquipmentSlot.Type.HUMANOID_ARMOR -> onEquipItem(slot, armorItems.set(slot.index, stack), stack)
            else -> {}
        }
    }

    override fun getMainArm(): HumanoidArm = HumanoidArm.RIGHT

    override fun getTypeName(): Component {
        val mimic = dummyConfig.mimicryProfile
        return if (getTier().supportsEntityMimicry && !mimic.isDefaultDummy) {
            Component.translatable("entity.trainingdummy.training_dummy.mimic", mimic.displayName)
        } else {
            super.getTypeName()
        }
    }

    override fun addAdditionalSaveData(compound: CompoundTag) {
        super.addAdditionalSaveData(compound)
        compound.putString("DummyTier", dummyConfig.tier.id)
        compound.putString("ActiveMode", dummyConfig.activeMode.id)
        compound.putBoolean("FloatingDamage", dummyConfig.floatingDamageEnabled)
        compound.putDouble("TankMaxHp", dummyConfig.tankMaxHp)
        compound.putLong("DpsWindowMs", dummyConfig.dpsWindowMs)
        compound.putLong("DpsIdleResetMs", dummyConfig.dpsInactivityResetMs)
        compound.putString("MimicryEntityId", dummyConfig.mimicryProfile.entityTypeId)
        compound.putString("CustomDummyName", dummyConfig.customName)
        compound.putBoolean("AllowWorldRightClickEquip", dummyConfig.allowWorldRightClickEquip)
        compound.putBoolean("OpenMenuOnlyFromBase", dummyConfig.openMenuOnlyFromBase)
        compound.putString("BehaviorMode", dummyConfig.behaviorMode.id)
        dummyConfig.themeProfile?.let { theme ->
            compound.put("CustomTheme", org.ian.trainingdummy.platform.network.PayloadCodecs.writeThemeTag(theme))
        }

        val armorList = ListTag()
        for (stack in armorItems) {
            val tag = CompoundTag()
            if (!stack.isEmpty) {
                armorList.add(stack.save(registryAccess(), tag))
            } else {
                armorList.add(tag)
            }
        }
        compound.put("DummyArmor", armorList)

        val handList = ListTag()
        for (stack in handItems) {
            val tag = CompoundTag()
            if (!stack.isEmpty) {
                handList.add(stack.save(registryAccess(), tag))
            } else {
                handList.add(tag)
            }
        }
        compound.put("DummyHands", handList)

        val curioList = ListTag()
        for (entry in curioItems) {
            val tag = CompoundTag()
            tag.putString("SlotType", entry.slotType)
            tag.putInt("SlotIndex", entry.slotIndex)
            if (!entry.stack.isEmpty) {
                tag.put("Item", entry.stack.save(registryAccess(), CompoundTag()))
            }
            if (!entry.cosmeticStack.isEmpty) {
                tag.put("CosmeticItem", entry.cosmeticStack.save(registryAccess(), CompoundTag()))
            }
            tag.putBoolean("Renders", entry.renders)
            tag.putBoolean("HasCosmetic", entry.hasCosmetic)
            curioList.add(tag)
        }
        compound.put("DummyCurios", curioList)
    }

    override fun readAdditionalSaveData(compound: CompoundTag) {
        super.readAdditionalSaveData(compound)
        val tier = DummyTier.fromId(compound.getString("DummyTier"))
        val mode = CombatMode.fromId(compound.getString("ActiveMode"))
        val floating = if (compound.contains("FloatingDamage")) compound.getBoolean("FloatingDamage") else true
        val maxHp = if (compound.contains("TankMaxHp")) compound.getDouble("TankMaxHp") else 20.0
        val winMs = if (compound.contains("DpsWindowMs")) compound.getLong("DpsWindowMs") else 5000L
        val idleMs = if (compound.contains("DpsIdleResetMs")) compound.getLong("DpsIdleResetMs") else 5000L
        val mimicId = compound.getString("MimicryEntityId").ifBlank { EntityMimicryProfile.DEFAULT_ID }
        val customName = compound.getString("CustomDummyName")
        val allowRightClick = if (compound.contains("AllowWorldRightClickEquip")) compound.getBoolean("AllowWorldRightClickEquip") else true
        val onlyBase = if (compound.contains("OpenMenuOnlyFromBase")) compound.getBoolean("OpenMenuOnlyFromBase") else false
        val behaviorMode = if (compound.contains("BehaviorMode")) {
            DummyBehaviorMode.fromId(compound.getString("BehaviorMode"))
        } else {
            DummyBehaviorMode.PASSIVE
        }
        val customTheme = if (compound.contains("CustomTheme", Tag.TAG_COMPOUND.toInt())) {
            org.ian.trainingdummy.platform.network.PayloadCodecs.readThemeTag(compound.getCompound("CustomTheme"))
        } else {
            null
        }

        if (compound.contains("DummyArmor", Tag.TAG_LIST.toInt())) {
            val list = compound.getList("DummyArmor", Tag.TAG_COMPOUND.toInt())
            for (i in 0 until minOf(armorItems.size, list.size)) {
                val itemTag = list.getCompound(i)
                armorItems[i] = if (itemTag.isEmpty) ItemStack.EMPTY else ItemStack.parseOptional(registryAccess(), itemTag)
            }
        }
        if (compound.contains("DummyHands", Tag.TAG_LIST.toInt())) {
            val list = compound.getList("DummyHands", Tag.TAG_COMPOUND.toInt())
            for (i in 0 until minOf(handItems.size, list.size)) {
                val itemTag = list.getCompound(i)
                handItems[i] = if (itemTag.isEmpty) ItemStack.EMPTY else ItemStack.parseOptional(registryAccess(), itemTag)
            }
        }
        if (compound.contains("DummyCurios", Tag.TAG_LIST.toInt())) {
            val list = compound.getList("DummyCurios", Tag.TAG_COMPOUND.toInt())
            curioItems.clear()
            for (i in 0 until list.size) {
                val entryTag = list.getCompound(i)
                val slotType = entryTag.getString("SlotType")
                val slotIndex = entryTag.getInt("SlotIndex")
                val stack = if (entryTag.contains("Item", Tag.TAG_COMPOUND.toInt())) {
                    ItemStack.parseOptional(registryAccess(), entryTag.getCompound("Item"))
                } else {
                    ItemStack.EMPTY
                }
                val cosmeticStack = if (entryTag.contains("CosmeticItem", Tag.TAG_COMPOUND.toInt())) {
                    ItemStack.parseOptional(registryAccess(), entryTag.getCompound("CosmeticItem"))
                } else {
                    ItemStack.EMPTY
                }
                val renders = if (entryTag.contains("Renders")) entryTag.getBoolean("Renders") else true
                val hasCosmetic = if (entryTag.contains("HasCosmetic")) {
                    entryTag.getBoolean("HasCosmetic")
                } else {
                    CuriosCompat.querySlotHasCosmetic(slotType)
                }
                if (slotType.isNotBlank()) {
                    curioItems.add(CuriosCompat.CurioSlotEntry(slotType, slotIndex, stack, cosmeticStack, renders, hasCosmetic))
                }
            }
        }

        // Re-apply equipment & Curios attribute modifiers and functional onEquip hooks cleanly
        EquipmentSlot.entries.forEach { slot ->
            val stack = getItemBySlot(slot)
            if (!stack.isEmpty) {
                setItemSlot(slot, stack)
            }
        }
        CuriosCompat.applyCurioAttributesToDummy(this, curioItems)
        if (!level().isClientSide) {
            if (isAddedToLevel) {
                curiosPendingLevelInit = false
                for (entry in curioItems) {
                    if (!entry.stack.isEmpty) {
                        CuriosCompat.fireCurioEquipChange(this, entry.slotType, entry.slotIndex, ItemStack.EMPTY, entry.stack, entry.renders)
                    }
                }
            } else {
                curiosPendingLevelInit = curioItems.any { !it.stack.isEmpty }
            }
        }

        applyConfig(
            DummyConfig(
                tier = tier,
                activeMode = mode,
                floatingDamageEnabled = floating,
                tankMaxHp = maxHp,
                dpsWindowMs = winMs,
                dpsInactivityResetMs = idleMs,
                mimicryProfile = EntityMimicryBridge.buildProfile(mimicId),
                customName = customName,
                themeProfile = customTheme,
                allowWorldRightClickEquip = allowRightClick,
                openMenuOnlyFromBase = onlyBase,
                behaviorMode = behaviorMode
            )
        )
    }

    companion object {
        private val HIT_COUNTER = AtomicLong(1L)
        fun nextHitId(): Long = HIT_COUNTER.getAndIncrement()

        private val DATA_TIER: EntityDataAccessor<String> =
            SynchedEntityData.defineId(TrainingDummyEntity::class.java, EntityDataSerializers.STRING)
        private val DATA_ACTIVE_MODE: EntityDataAccessor<String> =
            SynchedEntityData.defineId(TrainingDummyEntity::class.java, EntityDataSerializers.STRING)
        private val DATA_FLOATING_DAMAGE: EntityDataAccessor<Boolean> =
            SynchedEntityData.defineId(TrainingDummyEntity::class.java, EntityDataSerializers.BOOLEAN)
        private val DATA_MIMICRY_ID: EntityDataAccessor<String> =
            SynchedEntityData.defineId(TrainingDummyEntity::class.java, EntityDataSerializers.STRING)
        private val DATA_TANK_MAX_HP: EntityDataAccessor<Float> =
            SynchedEntityData.defineId(TrainingDummyEntity::class.java, EntityDataSerializers.FLOAT)
        private val DATA_SECRET_MODE: EntityDataAccessor<Int> =
            SynchedEntityData.defineId(TrainingDummyEntity::class.java, EntityDataSerializers.INT)
        private val DATA_SECRET_TICKS: EntityDataAccessor<Int> =
            SynchedEntityData.defineId(TrainingDummyEntity::class.java, EntityDataSerializers.INT)
        private val DATA_SECRET_DIR_X: EntityDataAccessor<Float> =
            SynchedEntityData.defineId(TrainingDummyEntity::class.java, EntityDataSerializers.FLOAT)
        private val DATA_SECRET_DIR_Z: EntityDataAccessor<Float> =
            SynchedEntityData.defineId(TrainingDummyEntity::class.java, EntityDataSerializers.FLOAT)
        private val DATA_BEHAVIOR_MODE: EntityDataAccessor<String> =
            SynchedEntityData.defineId(TrainingDummyEntity::class.java, EntityDataSerializers.STRING)

        fun createAttributes(): AttributeSupplier.Builder = createLivingAttributes()
            .add(Attributes.MAX_HEALTH, 20.0)
            .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
            .add(Attributes.MOVEMENT_SPEED, 0.0)
            .add(Attributes.ATTACK_DAMAGE, 1.0)
            .add(Attributes.ATTACK_SPEED, 4.0)
            .add(Attributes.LUCK, 0.0)
    }
}
