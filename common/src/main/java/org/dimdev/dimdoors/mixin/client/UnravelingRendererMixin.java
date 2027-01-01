package org.dimdev.dimdoors.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.dimdev.dimdoors.effect.ModMobEffects;
import org.dimdev.dimdoors.effect.UnravelingEffect;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public abstract class UnravelingRendererMixin {
    @Inject(method = "getProjectionMatrix", at = @At("RETURN"))
    private void dimdoors$distortUnraveling(double fov, CallbackInfoReturnable<Matrix4f> cir) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) return;
        var effect = minecraft.player.getEffect(ModMobEffects.UNRAVELING.get());
        if (effect == null) return;

        // Respect Minecraft's accessibility setting for screen distortion.
        float scale = minecraft.options.screenEffectScale().get().floatValue();
        if (scale <= 0) return;
        int duration = effect.getDuration();
        float fade = duration < 0 ? 1.0F : Math.max(0.0F, Math.min(1.0F, duration / 20.0F));
        int level = Math.max(1, Math.min(255, effect.getAmplifier()) + 1);
        float relativeLevel = level / (float) UnravelingEffect.LEVELS;

        // Keep the natural five-level curve, then grow logarithmically for command
        // levels up to 256. Even the maximum command amplifier cannot invert the
        // projection or make its stretch factors zero.
        float intensity = relativeLevel <= 1.0F
                ? relativeLevel
                : 1.0F + (float) Math.log(relativeLevel);
        float strength = intensity * scale * fade;
        float time = (minecraft.player.tickCount + minecraft.getFrameTime()) * 0.12F;

        // A changing, view-relative drift creates apparent motion even when the player
        // is stationary. Independent wave phases make the perceived direction unreliable.
        float horizontal = ((float) Math.sin(time * 0.53F)
                + 0.45F * (float) Math.sin(time * 1.19F + 1.2F)) * 0.11F * strength;
        float vertical = ((float) Math.sin(time * 0.71F + 0.9F)
                + 0.3F * (float) Math.sin(time * 1.63F)) * 0.06F * strength;
        float yaw = (float) Math.sin(time * 0.87F + 0.5F) * 0.115F * strength;
        float pitch = (float) Math.sin(time * 0.69F + 1.7F) * 0.045F * strength;
        float roll = (float) Math.sin(time) * 0.075F * strength;
        float stretch = (float) Math.sin(time * 1.7F) * 0.14F * strength;

        // Shift the optical center rather than the player's real camera position:
        // no movement-input changes, wall clipping, or additional server motion.
        Matrix4f projection = cir.getReturnValue();
        projection.m20(projection.m20() + horizontal);
        projection.m21(projection.m21() + vertical);
        projection.rotateY(yaw).rotateX(pitch).rotateZ(roll)
                .scale(1.0F + stretch, 1.0F - stretch, 1.0F);
    }
}
