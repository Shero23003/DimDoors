package org.dimdev.dimdoors.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import org.dimdev.dimdoors.client.WeaveRenderContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidArmorLayer.class)
public abstract class HumanoidArmorWeaveMixin {
    @Inject(method = "renderArmorPiece", at = @At("HEAD"))
    private void dimdoors$beginArmorWeave(PoseStack pose, MultiBufferSource buffers, LivingEntity entity,
                                        EquipmentSlot slot, int light, HumanoidModel<?> model, CallbackInfo ci) {
        WeaveRenderContext.push(entity.getItemBySlot(slot));
    }

    @Inject(method = "renderArmorPiece", at = @At("RETURN"))
    private void dimdoors$endArmorWeave(PoseStack pose, MultiBufferSource buffers, LivingEntity entity,
                                      EquipmentSlot slot, int light, HumanoidModel<?> model, CallbackInfo ci) {
        WeaveRenderContext.pop();
    }
}
