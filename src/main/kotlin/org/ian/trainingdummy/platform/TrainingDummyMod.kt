package org.ian.trainingdummy.platform

import net.neoforged.fml.common.Mod
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent
import net.neoforged.neoforge.common.NeoForge
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent
import org.apache.logging.log4j.LogManager
import org.apache.logging.log4j.Logger
import org.ian.trainingdummy.client.ClientSetup
import org.ian.trainingdummy.platform.combat.DamageCaptureHandler
import org.ian.trainingdummy.platform.command.TrainingDummyCommands
import org.ian.trainingdummy.platform.compat.CuriosCompat
import org.ian.trainingdummy.platform.entity.TrainingDummyEntity
import org.ian.trainingdummy.platform.network.ModNetworking
import org.ian.trainingdummy.platform.registry.ModAttachments
import org.ian.trainingdummy.platform.registry.ModBlockEntities
import org.ian.trainingdummy.platform.registry.ModBlocks
import org.ian.trainingdummy.platform.registry.ModCreativeTabs
import org.ian.trainingdummy.platform.registry.ModDataComponents
import org.ian.trainingdummy.platform.registry.ModEntities
import org.ian.trainingdummy.platform.registry.ModItems
import thedarkcolour.kotlinforforge.neoforge.forge.MOD_BUS
import thedarkcolour.kotlinforforge.neoforge.forge.runForDist

@Mod(TrainingDummyMod.ID)
object TrainingDummyMod {
    const val ID = "trainingdummy"
    val LOGGER: Logger = LogManager.getLogger(ID)

    init {
        ModAttachments.REGISTRY.register(MOD_BUS)
        ModDataComponents.REGISTRY.register(MOD_BUS)
        ModBlocks.REGISTRY.register(MOD_BUS)
        ModBlockEntities.REGISTRY.register(MOD_BUS)
        ModEntities.REGISTRY.register(MOD_BUS)
        ModItems.REGISTRY.register(MOD_BUS)
        ModCreativeTabs.REGISTRY.register(MOD_BUS)

        MOD_BUS.addListener(::onCommonSetup)
        MOD_BUS.addListener(::onEntityAttributes)
        MOD_BUS.addListener(::onRegisterCapabilities)
        MOD_BUS.addListener(ModNetworking::registerPayloads)

        NeoForge.EVENT_BUS.register(DamageCaptureHandler)
        NeoForge.EVENT_BUS.addListener(TrainingDummyCommands::onRegisterCommands)

        runForDist(
            clientTarget = {
                ClientSetup.register(MOD_BUS)
            },
            serverTarget = {}
        )
    }

    private fun onCommonSetup(event: FMLCommonSetupEvent) {
        LOGGER.info("Training Dummy platform initialized.")
    }

    private fun onEntityAttributes(event: EntityAttributeCreationEvent) {
        event.put(ModEntities.TRAINING_DUMMY, TrainingDummyEntity.createAttributes().build())
    }

    private fun onRegisterCapabilities(event: RegisterCapabilitiesEvent) {
        CuriosCompat.registerDummyCapability(event)
    }
}
