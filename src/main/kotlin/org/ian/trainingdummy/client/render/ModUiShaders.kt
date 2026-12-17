package org.ian.trainingdummy.client.render

import com.mojang.blaze3d.vertex.DefaultVertexFormat
import net.minecraft.client.renderer.ShaderInstance
import net.minecraft.resources.ResourceLocation
import net.neoforged.neoforge.client.event.RegisterShadersEvent
import org.ian.trainingdummy.platform.TrainingDummyMod

/**
 * Holds custom GPU core shaders for anti-aliased SDF UI geometry.
 */
object ModUiShaders {
    @Volatile
    var sdfRectShader: ShaderInstance? = null
        private set

    fun onRegisterShaders(event: RegisterShadersEvent) {
        val id = ResourceLocation.fromNamespaceAndPath(TrainingDummyMod.ID, "ui_sdf_rect")
        event.registerShader(
            ShaderInstance(event.resourceProvider, id, DefaultVertexFormat.POSITION_TEX_COLOR)
        ) { loaded ->
            sdfRectShader = loaded
        }
    }
}
