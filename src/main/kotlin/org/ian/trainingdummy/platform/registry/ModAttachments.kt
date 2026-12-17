package org.ian.trainingdummy.platform.registry

import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.neoforged.neoforge.attachment.AttachmentType
import net.neoforged.neoforge.registries.DeferredRegister
import net.neoforged.neoforge.registries.NeoForgeRegistries
import org.ian.trainingdummy.platform.TrainingDummyMod
import thedarkcolour.kotlinforforge.neoforge.forge.getValue

data class ProjectileLaunchData(
    val recorded: Boolean = false,
    val originX: Double = 0.0,
    val originY: Double = 0.0,
    val originZ: Double = 0.0,
    val launchTimeMs: Long = 0L
) {
    companion object {
        val EMPTY = ProjectileLaunchData()

        val CODEC: Codec<ProjectileLaunchData> = RecordCodecBuilder.create { instance ->
            instance.group(
                Codec.BOOL.fieldOf("recorded").forGetter(ProjectileLaunchData::recorded),
                Codec.DOUBLE.fieldOf("originX").forGetter(ProjectileLaunchData::originX),
                Codec.DOUBLE.fieldOf("originY").forGetter(ProjectileLaunchData::originY),
                Codec.DOUBLE.fieldOf("originZ").forGetter(ProjectileLaunchData::originZ),
                Codec.LONG.fieldOf("launchTimeMs").forGetter(ProjectileLaunchData::launchTimeMs)
            ).apply(instance, ::ProjectileLaunchData)
        }
    }
}

object ModAttachments {
    val REGISTRY: DeferredRegister<AttachmentType<*>> =
        DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, TrainingDummyMod.ID)

    val PROJECTILE_LAUNCH_DATA: AttachmentType<ProjectileLaunchData> by REGISTRY.register("projectile_launch_data") { ->
        AttachmentType.builder { -> ProjectileLaunchData.EMPTY }
            .serialize(ProjectileLaunchData.CODEC)
            .build()
    }
}
