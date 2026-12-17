package org.ian.trainingdummy.client.render

import com.mojang.blaze3d.platform.GlStateManager
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.blaze3d.vertex.VertexFormat
import net.minecraft.Util
import net.minecraft.client.renderer.RenderStateShard
import net.minecraft.client.renderer.RenderType
import net.minecraft.resources.ResourceLocation
import java.util.function.Function

/**
 * Custom world-space translucent panel RenderTypes:
 * - Preserves destination framebuffer alpha (ZERO, ONE) so clouds/water/sky compositing never darkens.
 * - Uses POSITION_COLOR / POSITION_COLOR_TEX_LIGHTMAP without vanilla fog darkening.
 * - Disables depth writes (COLOR_WRITE) so translucent layers behind remain intact.
 */
object PanelRenderTypes : RenderStateShard("trainingdummy_world_panel", {}, {}) {

    val PANEL_TRANSLUCENT: TransparencyStateShard = TransparencyStateShard(
        "trainingdummy_panel_translucent",
        {
            RenderSystem.enableBlend()
            RenderSystem.blendFuncSeparate(
                GlStateManager.SourceFactor.SRC_ALPHA,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ZERO,
                GlStateManager.DestFactor.ONE
            )
        },
        {
            RenderSystem.disableBlend()
            RenderSystem.defaultBlendFunc()
        }
    )

    val WORLD_PANEL_QUAD: RenderType = RenderType.create(
        "trainingdummy_world_panel_quad",
        DefaultVertexFormat.POSITION_COLOR,
        VertexFormat.Mode.QUADS,
        512,
        false,
        false,
        RenderType.CompositeState.builder()
            .setShaderState(POSITION_COLOR_SHADER)
            .setTransparencyState(PANEL_TRANSLUCENT)
            .setDepthTestState(LEQUAL_DEPTH_TEST)
            .setWriteMaskState(COLOR_WRITE)
            .setCullState(NO_CULL)
            .createCompositeState(false)
    )

    val WORLD_FLOATING_QUAD: RenderType = RenderType.create(
        "trainingdummy_world_floating_quad",
        DefaultVertexFormat.POSITION_COLOR,
        VertexFormat.Mode.QUADS,
        256,
        false,
        false,
        RenderType.CompositeState.builder()
            .setShaderState(POSITION_COLOR_SHADER)
            .setTransparencyState(PANEL_TRANSLUCENT)
            .setDepthTestState(NO_DEPTH_TEST)
            .setWriteMaskState(COLOR_WRITE)
            .setCullState(NO_CULL)
            .createCompositeState(false)
    )

    private val FRAME_TYPE_CACHE: Function<ResourceLocation, RenderType> = Util.memoize { tex ->
        RenderType.create(
            "trainingdummy_world_panel_frame",
            DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP,
            VertexFormat.Mode.QUADS,
            256,
            false,
            false,
            RenderType.CompositeState.builder()
                .setShaderState(POSITION_COLOR_TEX_LIGHTMAP_SHADER)
                .setTextureState(TextureStateShard(tex, false, false))
                .setTransparencyState(PANEL_TRANSLUCENT)
                .setDepthTestState(LEQUAL_DEPTH_TEST)
                .setWriteMaskState(COLOR_WRITE)
                .setCullState(NO_CULL)
                .createCompositeState(false)
        )
    }

    fun worldPanelFrame(texture: ResourceLocation): RenderType = FRAME_TYPE_CACHE.apply(texture)
}
