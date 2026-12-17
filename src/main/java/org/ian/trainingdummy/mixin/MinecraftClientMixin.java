package org.ian.trainingdummy.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.ian.trainingdummy.platform.entity.TrainingDummyEntity;
import org.ian.trainingdummy.platform.item.DummyLinkerItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import javax.annotation.Nullable;
import java.util.UUID;

@Mixin(Minecraft.class)
public abstract class MinecraftClientMixin {

    @Shadow
    @Nullable
    public LocalPlayer player;

    @Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true)
    private void trainingdummy$glowLinkedDummyForLinkerHolder(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (!(entity instanceof TrainingDummyEntity dummy) || this.player == null || dummy.getSecretAnimMode() == 2) {
            return;
        }
        if (matchesLinkedDummy(this.player.getMainHandItem(), entity.getUUID())
            || matchesLinkedDummy(this.player.getOffhandItem(), entity.getUUID())) {
            cir.setReturnValue(true);
        }
    }

    private static boolean matchesLinkedDummy(ItemStack stack, UUID entityUuid) {
        if (stack.isEmpty() || !(stack.getItem() instanceof DummyLinkerItem)) {
            return false;
        }
        UUID linked = DummyLinkerItem.getLinkedDummyUuid(stack);
        return entityUuid.equals(linked);
    }
}
