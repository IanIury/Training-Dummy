package org.ian.trainingdummy.platform.combat

import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.server.level.ServerLevel
import net.minecraft.tags.DamageTypeTags
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.OwnableEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.entity.projectile.Projectile
import net.neoforged.bus.api.EventPriority
import net.neoforged.bus.api.SubscribeEvent
import net.neoforged.neoforge.common.damagesource.DamageContainer
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent
import org.ian.trainingdummy.core.engine.DamageBreakdownValidator
import org.ian.trainingdummy.core.model.DamageStep
import org.ian.trainingdummy.core.model.DamageStepType
import org.ian.trainingdummy.core.model.HitRecord
import org.ian.trainingdummy.platform.entity.DummyEquipmentHandler
import org.ian.trainingdummy.platform.entity.TrainingDummyEntity
import org.ian.trainingdummy.platform.network.ModNetworking
import org.ian.trainingdummy.platform.data.RankingSavedData
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Captures NeoForge damage pipeline events on TrainingDummyEntity without altering other mods' combat logic.
 */
object DamageCaptureHandler {

    private data class PendingAttackContext(
        val attackerUuid: UUID,
        val isCritical: Boolean = false,
        val criticalMultiplier: Double = 1.0,
        val timestampMs: Long = System.currentTimeMillis()
    )

    private data class PendingDummyHit(
        val hitId: Long,
        val timestampMs: Long,
        val incomingAmount: Double,
        val preMitigationBeforeMods: Double,
        val shieldBlockedAmount: Double = 0.0,
        val wasBlockedByShield: Boolean = false,
        val critContext: PendingAttackContext? = null,
        val projectileMetrics: org.ian.trainingdummy.core.model.ProjectileMetrics? = null
    )

    private val pendingCritByAttacker = ConcurrentHashMap<UUID, PendingAttackContext>()
    private val pendingHitByDummy = ConcurrentHashMap<Int, PendingDummyHit>()

    @SubscribeEvent
    fun onEntityJoinLevel(event: EntityJoinLevelEvent) {
        ProjectileTracker.onEntityJoinLevel(event.entity)
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    fun onCriticalHit(event: net.neoforged.neoforge.event.entity.player.CriticalHitEvent) {
        if (event.entity.level().isClientSide) return
        if (event.target !is TrainingDummyEntity) return
        pendingCritByAttacker[event.entity.uuid] = PendingAttackContext(
            attackerUuid = event.entity.uuid,
            isCritical = event.isCriticalHit,
            criticalMultiplier = if (event.isCriticalHit) event.damageMultiplier.toDouble() else 1.0
        )
    }

    private fun isCombatOrEntityAttack(source: DamageSource): Boolean {
        return source.entity != null ||
            source.directEntity != null ||
            source.`is`(DamageTypeTags.IS_EXPLOSION) ||
            source.`is`(DamageTypeTags.IS_PROJECTILE) ||
            source.directEntity is Projectile
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    fun onIncomingDamage(event: LivingIncomingDamageEvent) {
        val dummy = event.entity as? TrainingDummyEntity ?: return
        val serverLevel = dummy.level() as? ServerLevel ?: return
        if (event.isCanceled) return

        if (!isCombatOrEntityAttack(event.source)) {
            val sourceKey = event.source.typeHolder().unwrapKey()
                .map { it.location().toString() }
                .orElseGet { event.source.msgId }
            if (!dummy.environmentalCooldown.shouldAllow(sourceKey, serverLevel.gameTime)) {
                event.isCanceled = true
                return
            }
        }

        // Allow rapid DPS / multi-projectile combat hits and throttled 10-tick environmental hits without i-frame blocking
        dummy.invulnerableTime = 0
        event.setInvulnerabilityTicks(0)

        val attackerUuid = event.source.entity?.uuid
        val critCtx = attackerUuid?.let { pendingCritByAttacker.remove(it) }
            ?.takeIf { System.currentTimeMillis() - it.timestampMs < 250L }

        val projectileMetrics = ProjectileTracker.captureMetrics(event.source, dummy)
        val incoming = event.amount.toDouble()

        pendingHitByDummy[dummy.id] = PendingDummyHit(
            hitId = TrainingDummyEntity.nextHitId(),
            timestampMs = System.currentTimeMillis(),
            incomingAmount = incoming,
            preMitigationBeforeMods = incoming,
            critContext = critCtx,
            projectileMetrics = projectileMetrics
        )
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    fun onShieldBlock(event: LivingShieldBlockEvent) {
        val dummy = event.entity as? TrainingDummyEntity ?: return
        if (dummy.level().isClientSide || event.isCanceled || !event.blocked) return
        dummy.onShieldBlockHook(event.damageSource, event.blockedDamage.toDouble())
        pendingHitByDummy.computeIfPresent(dummy.id) { _, existing ->
            existing.copy(
                wasBlockedByShield = true,
                shieldBlockedAmount = event.blockedDamage.toDouble()
            )
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    fun onDamagePre(event: LivingDamageEvent.Pre) {
        val dummy = event.entity as? TrainingDummyEntity ?: return
        if (dummy.level().isClientSide) return
        // Capture incoming damage prior to other mods' Pre reductions if higher than incoming
        pendingHitByDummy.computeIfPresent(dummy.id) { _, existing ->
            val original = event.container.originalDamage.toDouble()
            existing.copy(preMitigationBeforeMods = maxOf(existing.preMitigationBeforeMods, original))
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    fun onDamagePost(event: LivingDamageEvent.Post) {
        val dummy = event.entity as? TrainingDummyEntity ?: return
        val serverLevel = dummy.level() as? ServerLevel ?: return

        val pending = pendingHitByDummy.remove(dummy.id) ?: PendingDummyHit(
            hitId = TrainingDummyEntity.nextHitId(),
            timestampMs = System.currentTimeMillis(),
            incomingAmount = event.originalDamage.toDouble(),
            preMitigationBeforeMods = event.originalDamage.toDouble(),
            projectileMetrics = ProjectileTracker.captureMetrics(event.source, dummy)
        )

        val source = event.source
        val attacker = source.entity as? LivingEntity
        val weaponStack = WeaponClassifier.resolveWeaponStack(source)
        val weaponDescriptor = WeaponClassifier.classify(weaponStack, source, serverLevel.registryAccess())
        val damageType = ModdedBonusInspector.describeDamageType(serverLevel, source)

        val preMitigation = maxOf(pending.preMitigationBeforeMods, event.originalDamage.toDouble())
        val finalDamage = event.newDamage.toDouble().coerceAtLeast(0.0)

        val steps = mutableListOf<DamageStep>()

        // 1. Offensive inspection (melee / ranged weapon base, enchants, crit, attributes/relics/effects)
        val isArrowCrit = (source.directEntity as? net.minecraft.world.entity.projectile.AbstractArrow)?.isCritArrow == true
        val isCrit = pending.critContext?.isCritical == true || isArrowCrit || pending.projectileMetrics?.isHeadshot == true
        val critMult = when {
            pending.critContext?.isCritical == true -> pending.critContext.criticalMultiplier
            isArrowCrit || pending.projectileMetrics?.isHeadshot == true -> 1.5
            else -> 1.0
        }

        val baseAttack = ModdedBonusInspector.computeBaseAttackDamage(attacker, weaponStack, preMitigation)
        val baseReference = if (pending.projectileMetrics != null) {
            if (isCrit && critMult > 1.0) preMitigation / critMult else preMitigation
        } else {
            minOf(baseAttack, preMitigation)
        }
        steps.add(DamageStep(DamageStepType.RAW_BASE, "Base Damage", baseReference))

        val enchSteps = ModdedBonusInspector.inspectOffensiveEnchantments(
            level = serverLevel,
            weapon = weaponStack,
            dummy = dummy,
            source = source,
            baseDamage = baseReference.toFloat()
        )
        steps.addAll(enchSteps)

        val attrAndEffectSteps = if (pending.projectileMetrics == null) {
            ModdedBonusInspector.inspectAttackerEffectsAndAttributes(attacker, weaponStack)
        } else {
            emptyList()
        }
        steps.addAll(attrAndEffectSteps)

        if (isCrit && critMult > 1.0) {
            val preCritEstimate = (preMitigation / critMult)
            val critDelta = (preMitigation - preCritEstimate).coerceAtLeast(0.0)
            steps.add(
                DamageStep(
                    type = DamageStepType.CRITICAL_MULTIPLIER,
                    label = "Critical Hit (${String.format("%.2f", critMult)}x)",
                    delta = critDelta,
                    multiplier = critMult
                )
            )
        }

        // Capture any remaining offensive difference from modded relics/spells/charged bows
        val explainedOffensive = steps.filter { it.isOffensive }.sumOf { it.delta }
        val unexplainedOffensive = preMitigation - explainedOffensive
        if (abs(unexplainedOffensive) > 0.05) {
            steps.add(
                DamageStep(
                    type = DamageStepType.CUSTOM_DAMAGE_MODIFIER,
                    label = if (unexplainedOffensive > 0) "Mod/Skill/Charge Bonus" else "Attack Cooldown/Scale",
                    delta = unexplainedOffensive
                )
            )
        }

        // 2. Defensive reductions from NeoForge DamageContainer
        val shieldBlocked = event.blockedDamage.toDouble().coerceAtLeast(pending.shieldBlockedAmount)
        if (shieldBlocked > 0.0001) {
            steps.add(
                DamageStep(
                    type = DamageStepType.SHIELD_BLOCK,
                    label = "Shield Block",
                    delta = -shieldBlocked
                )
            )
        }

        val armorRed = event.getReduction(DamageContainer.Reduction.ARMOR).toDouble()
        if (armorRed > 0.0001) {
            steps.add(
                DamageStep(
                    type = DamageStepType.ARMOR_MITIGATION,
                    label = "Armor (${dummy.armorValue})",
                    delta = -armorRed
                )
            )
        }

        val enchRed = event.getReduction(DamageContainer.Reduction.ENCHANTMENTS).toDouble()
        if (enchRed > 0.0001) {
            steps.addAll(ModdedBonusInspector.inspectDefensiveEnchantments(serverLevel, dummy, source, enchRed))
        }

        val mobEffectRed = event.getReduction(DamageContainer.Reduction.MOB_EFFECTS).toDouble()
        if (mobEffectRed > 0.0001) {
            steps.add(
                DamageStep(
                    type = DamageStepType.RESISTANCE_MITIGATION,
                    label = "Resistance / Effects",
                    delta = -mobEffectRed
                )
            )
        }

        val absorptionRed = event.getReduction(DamageContainer.Reduction.ABSORPTION).toDouble()
        if (absorptionRed > 0.0001) {
            steps.add(
                DamageStep(
                    type = DamageStepType.RESISTANCE_MITIGATION,
                    label = "Absorption",
                    delta = -absorptionRed
                )
            )
        }

        val invulnRed = event.getReduction(DamageContainer.Reduction.INVULNERABILITY).toDouble()
        if (invulnRed > 0.0001) {
            steps.add(
                DamageStep(
                    type = DamageStepType.INVULNERABILITY_OR_IMMUNITY,
                    label = "Invulnerability",
                    delta = -invulnRed
                )
            )
        }

        // Any extra defensive delta applied via LivingDamageEvent.Pre by other mods
        val explainedMitigation = steps.filter { it.isDefensive }.sumOf { it.absoluteAmount }
        val totalActualMitigation = (preMitigation - finalDamage).coerceAtLeast(0.0)
        val modDefensiveDelta = totalActualMitigation - explainedMitigation
        if (modDefensiveDelta > 0.05) {
            steps.add(
                DamageStep(
                    type = DamageStepType.RESISTANCE_MITIGATION,
                    label = "Modded Mitigation",
                    delta = -modDefensiveDelta
                )
            )
        }

        val breakdown = DamageBreakdownValidator.build(
            rawDamage = baseReference,
            steps = steps,
            damageType = damageType,
            explicitPreMitigationDamage = preMitigation,
            explicitFinalDamage = finalDamage,
            isCritical = isCrit,
            criticalMultiplier = critMult,
            wasBlockedByShield = pending.wasBlockedByShield || shieldBlocked > 0.0,
            shieldBlockedAmount = shieldBlocked
        )

        val attackerId = when (attacker) {
            is Player -> attacker.stringUUID
            null -> "environment"
            else -> attacker.stringUUID
        }
        val attackerName = attacker?.displayName?.string ?: "Environment"
        val attackerIsPlayer = attacker is Player
        val attackerEntityTypeId = when {
            attacker is Player -> "minecraft:player"
            attacker != null -> BuiltInRegistries.ENTITY_TYPE.getKey(attacker.type).toString()
            else -> "environment"
        }
        val ownerName = resolveOwnerName(attacker, serverLevel)

        val hitRecord = HitRecord(
            hitId = pending.hitId,
            timestampMs = pending.timestampMs,
            attackerId = attackerId,
            attackerName = attackerName,
            weapon = weaponDescriptor,
            breakdown = breakdown,
            dummyMaxHp = dummy.dummyConfig.tankMaxHp,
            projectileMetrics = pending.projectileMetrics,
            mimickedEntity = dummy.dummyConfig.mimicryProfile,
            armorProfileSignature = DummyEquipmentHandler.buildArmorProfileSignature(dummy),
            pureArmorSet = DummyEquipmentHandler.inspectPureArmorSetStats(serverLevel, dummy),
            dummyHasAnyEquipment = DummyEquipmentHandler.hasAnyEquipment(dummy),
            attackerEntityTypeId = attackerEntityTypeId,
            attackerIsPlayer = attackerIsPlayer,
            ownerName = ownerName
        )

        val telemetry = dummy.recordHit(hitRecord)

        if (preMitigation >= 100_000.0 || finalDamage >= 100_000.0) {
            dummy.markExtremeHit(source)
        }

        // Record into persistent world rankings if Dummy tier supports rankings
        if (dummy.getTier().supportsRankings) {
            val rankings = RankingSavedData.get(serverLevel)
            rankings.recordHitAndDps(hitRecord, telemetry.dpsSession)
        }

        val originEntity = source.directEntity ?: source.entity
        var hitPitch = -1.0f
        var hitRoll = 0.0f
        if (originEntity != null) {
            var dx = originEntity.x - dummy.x
            var dz = originEntity.z - dummy.z
            if (dx * dx + dz * dz < 0.0004 && source.entity != null) {
                dx = source.entity!!.x - dummy.x
                dz = source.entity!!.z - dummy.z
            }
            if (dx * dx + dz * dz >= 0.0001) {
                val attackAngle = net.minecraft.util.Mth.atan2(dz, dx).toFloat() * (180.0f / Math.PI.toFloat()) - 90.0f
                val relativeAngle = net.minecraft.util.Mth.wrapDegrees(attackAngle - dummy.yRot)
                val rad = Math.toRadians(relativeAngle.toDouble()).toFloat()
                hitPitch = -net.minecraft.util.Mth.cos(rad)
                hitRoll = net.minecraft.util.Mth.sin(rad)
            }
        }
        val isMace = weaponStack.item is net.minecraft.world.item.MaceItem
        val hitStrength = (0.72f + (finalDamage.toFloat() / 24.0f) * 0.55f + if (isCrit) 0.25f else 0f)
            .coerceIn(0.65f, 1.45f)

        ModNetworking.broadcastHitFeedback(
            dummy = dummy,
            hit = hitRecord,
            telemetry = telemetry,
            attackerUuid = (attacker as? net.minecraft.server.level.ServerPlayer)?.uuid,
            hitPitch = hitPitch,
            hitRoll = hitRoll,
            hitStrength = hitStrength,
            isMaceHit = isMace
        )
    }

    private fun resolveOwnerName(attacker: LivingEntity?, serverLevel: ServerLevel): String? {
        if (attacker !is OwnableEntity) return null
        val directOwner = runCatching { attacker.owner }.getOrNull()
        if (directOwner != null) {
            return directOwner.displayName?.string?.takeIf { it.isNotBlank() }
        }
        val ownerUuid = runCatching { attacker.ownerUUID }.getOrNull() ?: return null
        serverLevel.server.playerList.getPlayer(ownerUuid)?.displayName?.string?.takeIf { it.isNotBlank() }?.let { return it }
        serverLevel.server.profileCache?.get(ownerUuid)?.orElse(null)?.name?.takeIf { it.isNotBlank() }?.let { return it }
        return serverLevel.getEntity(ownerUuid)?.displayName?.string?.takeIf { it.isNotBlank() }
    }
}
