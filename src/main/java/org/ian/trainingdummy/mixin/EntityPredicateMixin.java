package org.ian.trainingdummy.mixin;

import net.minecraft.advancements.critereon.EntityPredicate;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import org.ian.trainingdummy.platform.entity.EntityMimicryBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(EntityPredicate.class)
public abstract class EntityPredicateMixin {

    @Redirect(
        method = "matches(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/entity/Entity;)Z",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;getType()Lnet/minecraft/world/entity/EntityType;"
        )
    )
    private EntityType<?> trainingdummy$resolveMimickedType(Entity entity) {
        return EntityMimicryBridge.resolveEffectiveEntityType(entity);
    }
}
