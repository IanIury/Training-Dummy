package org.ian.trainingdummy.platform.registry

import net.minecraft.core.registries.Registries
import net.minecraft.network.chat.Component
import net.minecraft.world.item.CreativeModeTab
import net.minecraft.world.item.ItemStack
import net.neoforged.neoforge.registries.DeferredRegister
import org.ian.trainingdummy.platform.TrainingDummyMod
import thedarkcolour.kotlinforforge.neoforge.forge.getValue

object ModCreativeTabs {
    val REGISTRY: DeferredRegister<CreativeModeTab> =
        DeferredRegister.create(Registries.CREATIVE_MODE_TAB, TrainingDummyMod.ID)

    val MAIN_TAB: CreativeModeTab by REGISTRY.register("main") { ->
        CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.trainingdummy"))
            .icon { ItemStack(ModItems.TRAINING_DUMMY) }
            .displayItems { _, output ->
                output.accept(ModItems.TRAINING_DUMMY)
                output.accept(ModItems.UPGRADED_TRAINING_DUMMY)
                output.accept(ModItems.DUMMY_UPGRADE)
                output.accept(ModItems.DUMMY_LINKER)
                output.accept(ModItems.DISPLAY_BLOCK)
                output.accept(ModItems.DUMMY_MANAGEMENT_BLOCK)
            }
            .build()
    }
}
