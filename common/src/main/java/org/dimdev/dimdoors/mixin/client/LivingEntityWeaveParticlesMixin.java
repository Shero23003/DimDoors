package org.dimdev.dimdoors.mixin.client;

import net.minecraft.world.entity.LivingEntity;
import org.dimdev.dimdoors.client.RealityWeaveParticles;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class LivingEntityWeaveParticlesMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void dimdoors$realityWeaveParticles(CallbackInfo ci) {
        RealityWeaveParticles.tick((LivingEntity) (Object) this);
    }
}
