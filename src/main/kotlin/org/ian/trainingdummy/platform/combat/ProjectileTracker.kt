package org.ian.trainingdummy.platform.combat

import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.tags.DamageTypeTags
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.projectile.Projectile
import net.minecraft.world.phys.Vec3
import org.ian.trainingdummy.core.model.ProjectileMetrics
import org.ian.trainingdummy.platform.registry.ModAttachments
import org.ian.trainingdummy.platform.registry.ProjectileLaunchData
import kotlin.math.sqrt

/**
 * Tracks projectile launch origin & time and computes exact distance, impact velocity, and headshot status on hit.
 */
object ProjectileTracker {

    fun onEntityJoinLevel(entity: Entity) {
        if (entity.level().isClientSide || entity !is Projectile) return
        val existing = entity.getData(ModAttachments.PROJECTILE_LAUNCH_DATA)
        if (!existing.recorded) {
            val ownerPos = entity.owner?.position() ?: entity.position()
            val pos = entity.position()
            // Prefer exact projectile spawn coordinate (or shooter eye/origin when spawned at zero delta)
            val origin = if (pos.distanceToSqr(ownerPos) < 4.0) pos else ownerPos
            entity.setData(
                ModAttachments.PROJECTILE_LAUNCH_DATA,
                ProjectileLaunchData(
                    recorded = true,
                    originX = origin.x,
                    originY = origin.y,
                    originZ = origin.z,
                    launchTimeMs = System.currentTimeMillis()
                )
            )
        }
    }

    fun captureMetrics(source: DamageSource, target: Entity): ProjectileMetrics? {
        val direct = source.directEntity as? Projectile
        if (direct != null) {
            val launch = direct.getData(ModAttachments.PROJECTILE_LAUNCH_DATA)
            val origin: Vec3 = if (launch.recorded) {
                Vec3(launch.originX, launch.originY, launch.originZ)
            } else {
                source.entity?.position() ?: direct.position()
            }

            val impactPos = target.position().add(0.0, target.bbHeight * 0.5, 0.0)
            val dx = impactPos.x - origin.x
            val dy = impactPos.y - origin.y
            val dz = impactPos.z - origin.z
            val distanceBlocks = sqrt(dx * dx + dy * dy + dz * dz)

            val velocityVec = direct.deltaMovement
            val speedPerTick = velocityVec.length()
            val flightDurationMs = if (launch.recorded) {
                (System.currentTimeMillis() - launch.launchTimeMs).coerceAtLeast(0L)
            } else {
                0L
            }

            val headThresholdY = target.y + target.bbHeight * 0.72
            val isHeadshot = direct.y >= headThresholdY

            val typeId = BuiltInRegistries.ENTITY_TYPE.getKey(direct.type).toString()
            val displayName = direct.type.description.string

            return ProjectileMetrics(
                projectileTypeId = typeId,
                projectileDisplayName = displayName,
                distanceBlocks = distanceBlocks,
                impactSpeedBlocksPerTick = speedPerTick,
                flightDurationMs = flightDurationMs,
                isHeadshot = isHeadshot
            )
        }

        // Hitscan / modded firearm fallback when DamageSource is flagged IS_PROJECTILE without a Projectile entity
        if (source.`is`(DamageTypeTags.IS_PROJECTILE)) {
            val attacker = source.entity ?: source.directEntity
            val origin = attacker?.eyePosition ?: source.sourcePosition
            val impactPos = target.position().add(0.0, target.bbHeight * 0.5, 0.0)
            val distanceBlocks = origin?.distanceTo(impactPos) ?: 0.0
            val hitY = source.sourcePosition?.y ?: impactPos.y
            val isHeadshot = hitY >= target.y + target.bbHeight * 0.72
            val label = source.directEntity?.type?.description?.string ?: "Projectile"
            return ProjectileMetrics(
                projectileTypeId = source.msgId,
                projectileDisplayName = label,
                distanceBlocks = distanceBlocks,
                impactSpeedBlocksPerTick = 0.0,
                flightDurationMs = 0L,
                isHeadshot = isHeadshot
            )
        }

        return null
    }
}
