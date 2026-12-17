package org.ian.trainingdummy.client

import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer
import net.minecraft.resources.ResourceLocation
import net.neoforged.bus.api.IEventBus
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent
import net.neoforged.neoforge.client.event.ClientTickEvent
import net.neoforged.neoforge.client.event.EntityRenderersEvent
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent
import net.neoforged.neoforge.client.gui.VanillaGuiLayers
import net.neoforged.neoforge.common.NeoForge
import org.ian.trainingdummy.client.render.DisplayBlockRenderer
import org.ian.trainingdummy.client.render.DummyItemRenderer
import org.ian.trainingdummy.client.render.FloatingDamageRenderer
import org.ian.trainingdummy.client.render.ModUiShaders
import org.ian.trainingdummy.client.render.TrainingDummyModel
import org.ian.trainingdummy.client.render.TrainingDummyRenderer
import org.ian.trainingdummy.client.render.WorldResultsPanelRenderer
import org.ian.trainingdummy.client.state.ClientCombatCache
import org.ian.trainingdummy.client.ui.hud.SideResultsHudOverlay
import org.ian.trainingdummy.client.ui.screens.DisplayBlockScreen
import org.ian.trainingdummy.client.ui.screens.DummyMainScreen
import org.ian.trainingdummy.client.ui.screens.ManagementBlockScreen
import org.ian.trainingdummy.platform.TrainingDummyMod
import org.ian.trainingdummy.platform.network.ModNetworking
import org.ian.trainingdummy.platform.registry.ModBlockEntities
import org.ian.trainingdummy.platform.registry.ModEntities
import org.ian.trainingdummy.platform.registry.ModItems

/**
 * Registers all client-only renderers, HUD layers, model layers, and screen open callbacks.
 */
object ClientSetup {

    fun register(modBus: IEventBus) {
        modBus.addListener(::onClientSetup)
        modBus.addListener(::onRegisterRenderers)
        modBus.addListener(::onRegisterLayerDefinitions)
        modBus.addListener(::onRegisterGuiLayers)
        modBus.addListener(::onRegisterClientExtensions)
        modBus.addListener(ModUiShaders::onRegisterShaders)
    }

    private fun onClientSetup(event: FMLClientSetupEvent) {
        event.enqueueWork {
            ClientCombatCache.initPrefs()
        }
        ModNetworking.clientSink = ClientCombatCache

        ClientCombatCache.onOpenDummyScreenCallback = { payload ->
            Minecraft.getInstance().setScreen(DummyMainScreen(payload))
        }
        ClientCombatCache.onOpenDisplayBlockScreenCallback = { payload ->
            Minecraft.getInstance().setScreen(DisplayBlockScreen(payload))
        }
        ClientCombatCache.onOpenManagementBlockScreenCallback = { payload ->
            Minecraft.getInstance().setScreen(ManagementBlockScreen(payload))
        }

        NeoForge.EVENT_BUS.register(FloatingDamageRenderer)
        NeoForge.EVENT_BUS.register(WorldResultsPanelRenderer)
        NeoForge.EVENT_BUS.addListener<ClientTickEvent.Post> {
            ClientCombatCache.tickHudDistanceCheck()
        }
    }

    private fun onRegisterRenderers(event: EntityRenderersEvent.RegisterRenderers) {
        event.registerEntityRenderer(ModEntities.TRAINING_DUMMY, ::TrainingDummyRenderer)
        event.registerBlockEntityRenderer(ModBlockEntities.DISPLAY_BLOCK_ENTITY, ::DisplayBlockRenderer)
    }

    private fun onRegisterLayerDefinitions(event: EntityRenderersEvent.RegisterLayerDefinitions) {
        event.registerLayerDefinition(TrainingDummyModel.LAYER_LOCATION, TrainingDummyModel::createBodyLayer)
    }

    private fun onRegisterGuiLayers(event: RegisterGuiLayersEvent) {
        event.registerAbove(
            VanillaGuiLayers.HOTBAR,
            ResourceLocation.fromNamespaceAndPath(TrainingDummyMod.ID, "side_results_hud"),
            SideResultsHudOverlay
        )
    }

    private fun onRegisterClientExtensions(event: RegisterClientExtensionsEvent) {
        val dummyItemExt = object : IClientItemExtensions {
            private val renderer by lazy { DummyItemRenderer() }
            override fun getCustomRenderer(): BlockEntityWithoutLevelRenderer = renderer
        }
        event.registerItem(dummyItemExt, ModItems.TRAINING_DUMMY, ModItems.UPGRADED_TRAINING_DUMMY)
    }
}
