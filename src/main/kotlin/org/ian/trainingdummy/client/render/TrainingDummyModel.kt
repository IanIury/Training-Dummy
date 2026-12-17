package org.ian.trainingdummy.client.render

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.model.HumanoidModel
import net.minecraft.client.model.geom.ModelLayerLocation
import net.minecraft.client.model.geom.ModelPart
import net.minecraft.client.model.geom.PartPose
import net.minecraft.client.model.geom.builders.CubeDeformation
import net.minecraft.client.model.geom.builders.CubeListBuilder
import net.minecraft.client.model.geom.builders.LayerDefinition
import net.minecraft.client.model.geom.builders.MeshDefinition
import net.minecraft.resources.ResourceLocation
import net.minecraft.util.Mth
import net.minecraft.world.entity.EquipmentSlot
import org.ian.trainingdummy.platform.TrainingDummyMod
import org.ian.trainingdummy.platform.entity.TrainingDummyEntity
import org.joml.Quaternionf
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Custom Training Dummy 3D model ported directly from the original 1.21.1 DummyModel geometry,
 * enhanced with continuous ageInTicks/partialTick interpolation for directional hit wobble,
 * spawn squash-and-wobble, Mace squash-and-bounce, and upgraded gear poses.
 */
class TrainingDummyModel(val root: ModelPart) : HumanoidModel<TrainingDummyEntity>(root.getChild("wobble_node")) {

    val wobbleNode: ModelPart = root.getChild("wobble_node")
    val bodyFeathers: ModelPart = this.body.getChild("body_feathers")
    val jacket: ModelPart = wobbleNode.getChild("jacket")
    val leftSleeve: ModelPart = wobbleNode.getChild("left_sleeve")
    val rightSleeve: ModelPart = wobbleNode.getChild("right_sleeve")
    val leftPants: ModelPart = wobbleNode.getChild("left_pants")
    val basePlate: ModelPart = root.getChild("base_plate")

    /**
     * Dynamic root animation state pivoted around the basePlate (Y = 24px),
     * kept separate from wobbleNode's static PartPose so all HumanoidModel child bones
     * (head, body, arms, legs) remain in standard HumanoidModel root space (Y = 0 at shoulders).
     */
    var animWobbleX: Float = 0f
        private set
    var animWobbleY: Float = 0f
        private set
    var animWobbleZ: Float = 0f
        private set
    var animWobbleXRot: Float = 0f
        private set
    var animWobbleYRot: Float = 0f
        private set
    var animWobbleZRot: Float = 0f
        private set
    var animWobbleXScale: Float = 1f
        private set
    var animWobbleYScale: Float = 1f
        private set
    var animWobbleZScale: Float = 1f
        private set

    /**
     * Applies the base-plate-pivoted root animation transform (hit wobble, Mace squash,
     * spawn bounce, secret launch), returning PoseStack to standard HumanoidModel root space (Y = 0).
     */
    fun applyRootTransform(poseStack: PoseStack) {
        poseStack.translate(
            animWobbleX / 16.0,
            (BASE_PIVOT_Y + animWobbleY) / 16.0,
            animWobbleZ / 16.0
        )
        poseStack.mulPose(Quaternionf().rotationZYX(animWobbleZRot, animWobbleYRot, animWobbleXRot))
        poseStack.scale(animWobbleXScale, animWobbleYScale, animWobbleZScale)
        poseStack.translate(0.0, -BASE_PIVOT_Y / 16.0, 0.0)
    }

    /**
     * Applies the full hierarchical transform down to the Dummy's torso (body) pivot,
     * inheriting dynamic wobble rotation and Mace squash scale.
     */
    fun applyTorsoTransform(poseStack: PoseStack) {
        applyRootTransform(poseStack)
        body.translateAndRotate(poseStack)
    }

    /**
     * Applies the full hierarchical transform down to the Dummy's head pivot,
     * inheriting root wobble/squash and secondary head bob.
     */
    fun applyHeadTransform(poseStack: PoseStack) {
        applyRootTransform(poseStack)
        head.translateAndRotate(poseStack)
    }

    override fun setupAnim(
        entity: TrainingDummyEntity,
        limbSwing: Float,
        limbSwingAmount: Float,
        ageInTicks: Float,
        netHeadYaw: Float,
        headPitch: Float
    ) {
        root.allParts.forEach { it.resetPose() }
        wobbleNode.visible = true
        basePlate.visible = true
        animWobbleX = 0f
        animWobbleY = 0f
        animWobbleZ = 0f
        animWobbleXRot = 0f
        animWobbleYRot = 0f
        animWobbleZRot = 0f
        animWobbleXScale = 1f
        animWobbleYScale = 1f
        animWobbleZScale = 1f

        val headIsEmpty = entity.getItemBySlot(EquipmentSlot.HEAD).isEmpty
        hat.allParts.forEach { it.visible = headIsEmpty }

        val anim = entity.visualAnim
        val secretMode = entity.getSecretAnimMode()

        if (secretMode == 0) {
            anim.lastSecretModeSeen = 0
            anim.secretStartAge = -1f
        } else if (secretMode == 2) {
            if (anim.lastSecretModeSeen != 2) {
                anim.lastSecretModeSeen = 2
                anim.secretStartAge = ageInTicks
            }
            wobbleNode.visible = false
            basePlate.visible = false
            return
        } else if (secretMode == 1) {
            if (anim.lastSecretModeSeen != 1) {
                anim.lastSecretModeSeen = 1
                anim.secretStartAge = ageInTicks
            }
            val elapsed = (ageInTicks - anim.secretStartAge).coerceAtLeast(0f)
            basePlate.visible = true
            if (elapsed >= 56.0f) {
                wobbleNode.visible = false
                return
            }

            val t = Mth.clamp(elapsed / 56.0f, 0f, 1f)
            val rawDx = entity.getSecretDirX()
            val rawDz = entity.getSecretDirZ()
            val dirLen = sqrt((rawDx * rawDx + rawDz * rawDz).toDouble()).toFloat().coerceAtLeast(0.001f)
            val wx = rawDx / dirLen
            val wz = rawDz / dirLen

            val bodyRad = entity.yBodyRot * Mth.DEG_TO_RAD
            val cosR = Mth.cos(bodyRad)
            val sinR = Mth.sin(bodyRad)
            val lx = wx * cosR + wz * sinR
            val lz = wx * sinR - wz * cosR

            val horizBlocks = t * 24.0f
            val upBlocks = t * 30.0f + Mth.sin(t * Mth.PI) * 8.0f

            animWobbleX = lx * horizBlocks * 16.0f
            animWobbleZ = lz * horizBlocks * 16.0f
            animWobbleY = -upBlocks * 16.0f

            val shrinkT = Mth.clamp((t - 0.45f) / 0.55f, 0f, 1f)
            val launchScale = Mth.lerp(shrinkT * shrinkT, 1.0f, 0.04f)
            animWobbleXRot = elapsed * 0.52f
            animWobbleYRot = elapsed * 0.85f
            animWobbleZRot = elapsed * 0.44f
            animWobbleXScale = launchScale
            animWobbleYScale = launchScale
            animWobbleZScale = launchScale

            leftArm.zRot = -0.95f
            rightArm.zRot = 0.95f
            leftArm.xRot = Mth.sin(elapsed * 1.1f) * 0.6f
            rightArm.xRot = -Mth.sin(elapsed * 1.1f) * 0.6f
            leftSleeve.copyFrom(leftArm)
            rightSleeve.copyFrom(rightArm)
            return
        }

        // Auto-trigger spawn animation if freshly spawned and observed in the first ticks
        if (!anim.initialSpawnChecked) {
            anim.initialSpawnChecked = true
            if (entity.tickCount <= 3 && !anim.spawnActive) {
                anim.spawnRequested = true
            }
        }

        // Consume pending triggers using continuous ageInTicks (= entity.tickCount + partialTick)
        if (anim.spawnRequested) {
            anim.spawnRequested = false
            anim.spawnActive = true
            anim.spawnStartAge = ageInTicks
        }

        if (anim.hitRequested) {
            anim.offsetXRot = anim.lastXRot
            anim.offsetZRot = anim.lastZRot
            anim.offsetYRot = anim.lastYRot
            anim.hitStartAge = ageInTicks
            anim.hitRequested = false
            anim.hitActive = true
        }

        if (anim.maceRequested) {
            anim.maceStartYScale = anim.lastYScale
            anim.maceStartAge = ageInTicks
            anim.maceRequested = false
            anim.maceActive = true
        }

        var finalXRot = 0f
        var finalZRot = 0f
        var finalYRot = 0f
        var finalYScale = 1f
        var finalXZScale = 1f

        // 1. Spawn animation (16 ticks / 800ms)
        if (anim.spawnActive) {
            val elapsed = (ageInTicks - anim.spawnStartAge).coerceAtLeast(0f)
            if (elapsed < 16.0f) {
                val progress = Mth.clamp(elapsed / 16.0f, 0f, 1f)
                val smooth = 1.0f - (1.0f - progress) * (1.0f - progress)
                finalYScale = Mth.lerp(smooth, 0.15f, 1.0f)
                finalXZScale = (1.0f / sqrt(finalYScale.coerceAtLeast(0.35f))).coerceIn(1.0f, 1.24f)
                finalZRot += Mth.sin(progress * Mth.PI * 2.0f) * 0.10f
            } else {
                anim.spawnActive = false
            }
        }

        // 2. Directional damped hit wobble (20 ticks / 1000ms) with smooth consecutive hit blending
        if (anim.hitActive) {
            val elapsed = (ageInTicks - anim.hitStartAge).coerceAtLeast(0f)
            if (elapsed < 20.0f) {
                val wave = (Mth.sin(elapsed * 0.65f) * exp((-elapsed * 0.19f).toDouble())).toFloat()
                val maxAngleRad = Math.toRadians(36.0).toFloat() * anim.hitStrength

                val targetXRot = anim.hitPitch * wave * maxAngleRad
                val targetZRot = anim.hitRoll * wave * maxAngleRad
                val targetYRot = if (anim.wasBlocked) {
                    (Mth.sin(elapsed * 0.9f) * exp((-elapsed * 0.28f).toDouble())).toFloat() * 0.22f
                } else {
                    0f
                }

                val blend = Mth.clamp(elapsed / 2.6f, 0f, 1f)
                val smoothBlend = blend * blend * (3.0f - 2.0f * blend)
                val residualDecay = exp((-elapsed * 0.5f).toDouble()).toFloat()

                finalXRot += Mth.lerp(smoothBlend, anim.offsetXRot * residualDecay, targetXRot)
                finalZRot += Mth.lerp(smoothBlend, anim.offsetZRot * residualDecay, targetZRot)
                finalYRot += Mth.lerp(smoothBlend, anim.offsetYRot * residualDecay, targetYRot)
            } else {
                anim.hitActive = false
                anim.offsetXRot = 0f
                anim.offsetZRot = 0f
                anim.offsetYRot = 0f
            }
        }

        // 3. Mace squash-and-bounce animation (48 ticks / 2.4s)
        if (anim.maceActive) {
            val elapsed = (ageInTicks - anim.maceStartAge).coerceAtLeast(0f)
            val squashedY = when {
                elapsed < 3.0f -> {
                    val p = Mth.clamp(elapsed / 3.0f, 0f, 1f)
                    val ease = 1.0f - (1.0f - p) * (1.0f - p)
                    Mth.lerp(ease, anim.maceStartYScale, anim.maceTargetYScale)
                }
                elapsed < 34.0f -> {
                    val holdProgress = (elapsed - 3.0f) / 31.0f
                    Mth.lerp(holdProgress * 0.12f, anim.maceTargetYScale, 1.0f)
                }
                elapsed < 48.0f -> {
                    val p = Mth.clamp((elapsed - 34.0f) / 14.0f, 0f, 1f)
                    val heldScale = Mth.lerp(0.12f, anim.maceTargetYScale, 1.0f)
                    // Elastic spring overshoot on recovery
                    val overshoot = 1.0f + Mth.sin(p * Mth.PI) * (1.0f - p) * 0.14f
                    Mth.lerp(p * p * (3.0f - 2.0f * p), heldScale, 1.0f) * overshoot
                }
                else -> {
                    anim.maceActive = false
                    1.0f
                }
            }
            finalYScale = minOf(finalYScale, squashedY).coerceIn(0.22f, 1.08f)
            finalXZScale = (1.0f / sqrt(finalYScale.coerceAtLeast(0.22f))).coerceIn(0.95f, 1.32f)
        }

        animWobbleXRot = finalXRot
        animWobbleZRot = finalZRot
        animWobbleYRot = finalYRot
        animWobbleYScale = finalYScale
        animWobbleXScale = finalXZScale
        animWobbleZScale = finalXZScale

        anim.lastXRot = finalXRot
        anim.lastZRot = finalZRot
        anim.lastYRot = finalYRot
        anim.lastYScale = finalYScale

        // Secondary head bob following impact
        head.xRot = finalXRot * 0.22f
        head.zRot = finalZRot * 0.22f
        hat.copyFrom(head)

        // Pose arms cleanly when Upgraded Dummy holds shield/sword and keep sleeves synced
        if (entity.isBlocking) {
            leftArm.xRot = -0.78f
            leftArm.yRot = 0.52f
            leftArm.zRot = 0.12f
        }
        leftSleeve.copyFrom(leftArm)

        if (!entity.mainHandItem.isEmpty) {
            rightArm.xRot = -0.24f
        }
        rightSleeve.copyFrom(rightArm)
    }

    override fun renderToBuffer(
        poseStack: PoseStack,
        vertexConsumer: VertexConsumer,
        packedLight: Int,
        packedOverlay: Int,
        color: Int
    ) {
        if (wobbleNode.visible) {
            poseStack.pushPose()
            applyRootTransform(poseStack)
            wobbleNode.render(poseStack, vertexConsumer, packedLight, packedOverlay, color)
            poseStack.popPose()
        }
        if (basePlate.visible) {
            basePlate.render(poseStack, vertexConsumer, packedLight, packedOverlay, color)
        }
    }

    companion object {
        const val BASE_PIVOT_Y: Float = 24.0f

        val LAYER_LOCATION = ModelLayerLocation(
            ResourceLocation.fromNamespaceAndPath(TrainingDummyMod.ID, "training_dummy"),
            "main"
        )

        fun createBodyLayer(): LayerDefinition {
            val meshdefinition = MeshDefinition()
            val partdefinition = meshdefinition.root

            val wobbleNode = partdefinition.addOrReplaceChild(
                "wobble_node",
                CubeListBuilder.create(),
                PartPose.ZERO
            )

            wobbleNode.addOrReplaceChild(
                "head",
                CubeListBuilder.create().texOffs(32, 47)
                    .addBox(-1.0f, 0.0f, -1.0f, 2.0f, 2.0f, 2.0f, CubeDeformation(0.0f))
                    .texOffs(32, 17).addBox(-4.0f, -8.0f, -4.0f, 8.0f, 8.0f, 8.0f, CubeDeformation(0.0f)),
                PartPose.offset(0.0f, -1.75f, 0.0f)
            )

            val hat = wobbleNode.addOrReplaceChild(
                "hat",
                CubeListBuilder.create().texOffs(0, 17)
                    .addBox(-4.0f, -8.0f, -4.0f, 8.0f, 8.0f, 8.0f, CubeDeformation(0.1f))
                    .texOffs(28, 15).addBox(0.0f, -12.0f, -3.0f, 0.0f, 4.0f, 6.0f, CubeDeformation(0.0f)),
                PartPose.offset(0.0f, -1.75f, 0.0f)
            )

            val taproot = hat.addOrReplaceChild(
                "taproot",
                CubeListBuilder.create().texOffs(28, 15)
                    .addBox(0.0f, -12.0f, -3.0f, 0.0f, 4.0f, 6.0f, CubeDeformation(0.0f)),
                PartPose.offset(0.0f, 0.0f, 0.0f)
            )

            taproot.addOrReplaceChild(
                "taproot_2_r1",
                CubeListBuilder.create().texOffs(28, 11)
                    .addBox(1.0f, -4.0f, -5.0f, 0.0f, 4.0f, 6.0f, CubeDeformation(0.0f)),
                PartPose.offsetAndRotation(2.0f, -8.0f, 1.0f, 0.0f, 1.5708f, 0.0f)
            )

            val body = wobbleNode.addOrReplaceChild(
                "body",
                CubeListBuilder.create().texOffs(0, 33)
                    .addBox(-4.0f, 0.0f, -2.0f, 8.0f, 12.0f, 4.0f, CubeDeformation(0.0f)),
                PartPose.offset(0.0f, -0.75f, 0.0f)
            )

            val bodyFeathers = body.addOrReplaceChild(
                "body_feathers",
                CubeListBuilder.create().texOffs(2, 49)
                    .addBox(-4.0f, -11.5f, -2.01f, 8.0f, 1.0f, 0.01f, CubeDeformation(0.02f))
                    .texOffs(4, 49).addBox(-4.0f, -11.5f, 2.01f, 8.0f, 1.0f, 0.01f, CubeDeformation(0.02f))
                    .texOffs(10, 49).addBox(-4.0f, 0.5f, -2.01f, 8.0f, 1.0f, 0.01f, CubeDeformation(0.02f))
                    .texOffs(10, 49).addBox(-4.0f, 0.5f, 2.01f, 8.0f, 1.0f, 0.01f, CubeDeformation(0.02f)),
                PartPose.offset(0.0f, 11.0f, 0.0f)
            )

            bodyFeathers.addOrReplaceChild(
                "body_feather_r1",
                CubeListBuilder.create().texOffs(4, 49)
                    .addBox(-4.0f, -11.5f, -2.0f, 8.0f, 1.0f, 0.01f, CubeDeformation(0.02f)),
                PartPose.offsetAndRotation(0.0f, -3.7f, 6.41f, 0.6981f, 0.0f, 0.0f)
            )

            bodyFeathers.addOrReplaceChild(
                "body_feather_r2",
                CubeListBuilder.create().texOffs(9, 49)
                    .addBox(-4.0f, -11.5f, -2.0f, 8.0f, 1.0f, 0.01f, CubeDeformation(0.02f)),
                PartPose.offsetAndRotation(0.0f, 7.9f, 10.81f, 0.6981f, 0.0f, 0.0f)
            )

            bodyFeathers.addOrReplaceChild(
                "body_feather_r3",
                CubeListBuilder.create().texOffs(4, 49)
                    .addBox(-4.0f, -11.5f, -2.0f, 8.0f, 1.0f, 0.01f, CubeDeformation(0.02f)),
                PartPose.offsetAndRotation(0.0f, -0.7f, -2.91f, -0.6283f, 0.0f, 0.0f)
            )

            bodyFeathers.addOrReplaceChild(
                "body_feather_r4",
                CubeListBuilder.create().texOffs(6, 49)
                    .addBox(-4.0f, -11.5f, -2.0f, 8.0f, 1.0f, 0.01f, CubeDeformation(0.02f)),
                PartPose.offsetAndRotation(0.0f, 11.0f, -7.01f, -0.6283f, 0.0f, 0.0f)
            )

            bodyFeathers.addOrReplaceChild(
                "body_feather_r5",
                CubeListBuilder.create().texOffs(18, 49)
                    .addBox(0.0f, -11.5f, -2.0f, 4.0f, 1.0f, 0.01f, CubeDeformation(0.02f))
                    .texOffs(10, 49).addBox(0.0f, -23.5f, -2.0f, 4.0f, 1.0f, 0.01f, CubeDeformation(0.02f)),
                PartPose.offsetAndRotation(-6.01f, 12.0f, -2.0f, 0.0f, -1.5708f, 0.0f)
            )

            bodyFeathers.addOrReplaceChild(
                "body_feather_r6",
                CubeListBuilder.create().texOffs(13, 49)
                    .addBox(0.0f, -11.5f, -2.0f, 4.0f, 1.0f, 0.01f, CubeDeformation(0.02f))
                    .texOffs(8, 49).addBox(0.0f, -23.5f, -2.0f, 4.0f, 1.0f, 0.01f, CubeDeformation(0.02f)),
                PartPose.offsetAndRotation(2.01f, 12.0f, -2.0f, 0.0f, -1.5708f, 0.0f)
            )

            bodyFeathers.addOrReplaceChild(
                "body_feather_r7",
                CubeListBuilder.create().texOffs(14, 49)
                    .addBox(0.0f, -11.5f, -2.0f, 4.0f, 1.0f, 0.01f, CubeDeformation(0.02f)),
                PartPose.offsetAndRotation(9.91f, 10.5f, -2.0f, 0.0f, -1.5708f, -0.7069f)
            )

            bodyFeathers.addOrReplaceChild(
                "body_feather_r8",
                CubeListBuilder.create().texOffs(10, 49)
                    .addBox(0.0f, -11.5f, -2.0f, 4.0f, 1.0f, 0.01f, CubeDeformation(0.02f)),
                PartPose.offsetAndRotation(1.61f, -1.2f, -2.0f, 0.0f, -1.5708f, -0.7069f)
            )

            bodyFeathers.addOrReplaceChild(
                "body_feather_r9",
                CubeListBuilder.create().texOffs(13, 49)
                    .addBox(0.0f, -11.5f, -2.0f, 4.0f, 1.0f, 0.01f, CubeDeformation(0.02f)),
                PartPose.offsetAndRotation(-12.91f, 7.8f, -2.0f, 0.0f, -1.5708f, 0.7069f)
            )

            bodyFeathers.addOrReplaceChild(
                "body_feather_r10",
                CubeListBuilder.create().texOffs(10, 49)
                    .addBox(0.0f, -11.5f, -2.0f, 4.0f, 1.0f, 0.01f, CubeDeformation(0.02f)),
                PartPose.offsetAndRotation(-4.41f, -3.9f, -2.0f, 0.0f, -1.5708f, 0.7069f)
            )

            wobbleNode.addOrReplaceChild(
                "jacket",
                CubeListBuilder.create().texOffs(0, 17)
                    .addBox(-4.0f, 0.0f, -2.0f, 8.0f, 12.0f, 4.0f, CubeDeformation(0.25f)),
                PartPose.offset(0.0f, -0.75f, 0.0f)
            )

            wobbleNode.addOrReplaceChild(
                "left_arm",
                CubeListBuilder.create().texOffs(32, 33)
                    .addBox(0.0f, -1.0f, -1.0f, 2.0f, 12.0f, 2.0f, CubeDeformation(0.0f))
                    .texOffs(40, 47).addBox(-1.0f, -1.0f, -1.0f, 1.0f, 2.0f, 2.0f, CubeDeformation(0.0f)),
                PartPose.offset(5.0f, 0.25f, 0.0f)
            )

            wobbleNode.addOrReplaceChild(
                "left_sleeve",
                CubeListBuilder.create().texOffs(55, 50)
                    .addBox(0.0f, -1.0f, -1.0f, 2.0f, 12.0f, 2.0f, CubeDeformation(0.25f))
                    .texOffs(40, 47).addBox(-1.0f, -1.0f, -1.0f, 1.0f, 2.0f, 2.0f, CubeDeformation(0.25f)),
                PartPose.offset(5.0f, 0.25f, 0.0f)
            )

            wobbleNode.addOrReplaceChild(
                "right_arm",
                CubeListBuilder.create().texOffs(40, 33)
                    .addBox(-2.0f, -1.0f, -1.0f, 2.0f, 12.0f, 2.0f, CubeDeformation(0.0f))
                    .texOffs(46, 47).addBox(0.0f, -1.0f, -1.0f, 1.0f, 2.0f, 2.0f, CubeDeformation(0.0f)),
                PartPose.offset(-5.0f, 0.25f, 0.0f)
            )

            wobbleNode.addOrReplaceChild(
                "right_sleeve",
                CubeListBuilder.create().texOffs(56, 50)
                    .addBox(-2.0f, -1.0f, -1.0f, 2.0f, 12.0f, 2.0f, CubeDeformation(0.25f))
                    .texOffs(46, 47).addBox(0.0f, -1.0f, -1.0f, 1.0f, 2.0f, 2.0f, CubeDeformation(0.25f)),
                PartPose.offset(-5.0f, 0.25f, 0.0f)
            )

            wobbleNode.addOrReplaceChild(
                "left_leg",
                CubeListBuilder.create().texOffs(24, 33)
                    .addBox(-0.9f, -1.0f, -1.0f, 2.0f, 13.0f, 2.0f, CubeDeformation(0.0f)),
                PartPose.offset(-0.1f, 11.25f, 0.0f)
            )

            wobbleNode.addOrReplaceChild(
                "right_leg",
                CubeListBuilder.create().texOffs(24, 33)
                    .addBox(-0.9f, -1.0f, -1.0f, 2.0f, 13.0f, 2.0f, CubeDeformation(0.0f)),
                PartPose.offset(-0.1f, 11.25f, 0.0f)
            )

            wobbleNode.addOrReplaceChild(
                "left_pants",
                CubeListBuilder.create().texOffs(24, 48)
                    .addBox(-0.9f, -12.0f, -1.0f, 2.0f, 13.0f, 2.0f, CubeDeformation(0.25f)),
                PartPose.offset(-0.1f, 22.25f, 0.0f)
            )

            partdefinition.addOrReplaceChild(
                "base_plate",
                CubeListBuilder.create().texOffs(0, 0)
                    .addBox(-8.0f, -1.0f, -8.0f, 16.0f, 1.0f, 16.0f, CubeDeformation(0.0f)),
                PartPose.offset(0.0f, 24.0f, 0.0f)
            )

            return LayerDefinition.create(meshdefinition, 64, 64)
        }
    }
}
