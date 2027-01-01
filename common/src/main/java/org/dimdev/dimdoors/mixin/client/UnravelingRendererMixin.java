package org.dimdev.dimdoors.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import org.dimdev.dimdoors.effect.ModMobEffects;
import org.dimdev.dimdoors.effect.UnravelingEffect;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public abstract class UnravelingRendererMixin {
    @Unique private LocalPlayer dimdoors$inversionPlayer;
    @Unique private float dimdoors$inversionProgress;
    @Unique private float dimdoors$lastInversionTick = Float.NaN;

    @Inject(method = "getProjectionMatrix", at = @At("RETURN"))
    private void dimdoors$distortUnraveling(double fov, CallbackInfoReturnable<Matrix4f> cir) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null) {
            dimdoors$resetInversion();
            return;
        }
        var effect = player.getEffect(ModMobEffects.UNRAVELING.get());
        if (effect == null) {
            // The teleport removes the effect: restore normal vision immediately.
            dimdoors$resetInversion();
            return;
        }

        // Respect Minecraft's accessibility setting for screen distortion.
        float scale = minecraft.options.screenEffectScale().get().floatValue();
        if (scale <= 0) return;
        int duration = effect.getDuration();
        float fade = duration < 0 ? 1.0F : Math.max(0.0F, Math.min(1.0F, duration / 20.0F));
        int level = Math.max(1, Math.min(255, effect.getAmplifier()) + 1);
        float relativeLevel = level / (float) UnravelingEffect.LEVELS;

        // Keep the natural five-level curve, then grow logarithmically for command
        // levels up to 256. Even the maximum command amplifier cannot make
        // the projection's stretch factors zero.
        float intensity = relativeLevel <= 1.0F
                ? relativeLevel
                : 1.0F + (float) Math.log(relativeLevel);
        float strength = intensity * scale * fade;
        float renderTick = player.tickCount + minecraft.getFrameTime();
        float time = renderTick * 0.12F;
        float inversionTarget = Math.min(1.0F, relativeLevel);
        float inversion = dimdoors$advanceInversion(player, renderTick, inversionTarget);

        // A changing, view-relative drift creates apparent motion even when the player
        // is stationary. Independent wave phases make the perceived direction unreliable.
        float horizontal = ((float) Math.sin(time * 0.53F)
                + 0.45F * (float) Math.sin(time * 1.19F + 1.2F)) * 0.11F * strength;
        float vertical = ((float) Math.sin(time * 0.71F + 0.9F)
                + 0.3F * (float) Math.sin(time * 1.63F)) * 0.06F * strength;
        float yaw = (float) Math.sin(time * 0.87F + 0.5F) * 0.115F * strength;
        float pitch = (float) Math.sin(time * 0.69F + 1.7F) * 0.045F * strength;
        // Natural levels settle at 36, 72, 108, 144 and 180 degrees. At V the
        // roll is exactly inverted; command levels above V add stronger sway
        // around the upside-down view rather than rotating back towards upright.
        float rollWobbleStrength = relativeLevel > 1.0F
                ? (intensity - 1.0F) * scale * fade
                : (float) Math.sin(Math.PI * inversion) * strength;
        float roll = (float) Math.PI * inversion * scale * fade
                + (float) Math.sin(time) * 0.075F * rollWobbleStrength;
        float stretch = (float) Math.sin(time * 1.7F) * 0.14F * strength;

        // Shift the optical center rather than the player's real camera position:
        // no movement-input changes, wall clipping, or additional server motion.
        Matrix4f projection = cir.getReturnValue();
        projection.m20(projection.m20() + horizontal);
        projection.m21(projection.m21() + vertical);
        projection.rotateY(yaw).rotateX(pitch).rotateZ(roll)
                .scale(1.0F + stretch, 1.0F - stretch, 1.0F);
    }

    @Unique
    private float dimdoors$advanceInversion(LocalPlayer player, float tick, float target) {
        if (this.dimdoors$inversionPlayer != player || Float.isNaN(this.dimdoors$lastInversionTick)
                || tick < this.dimdoors$lastInversionTick) {
            this.dimdoors$inversionPlayer = player;
            this.dimdoors$inversionProgress = 0.0F;
            this.dimdoors$lastInversionTick = tick;
        }
        // Multiple projection requests in one rendered frame share the same time,
        // so they cannot accidentally accelerate the transition.
        float delta = Math.max(0.0F, Math.min(2.0F, tick - this.dimdoors$lastInversionTick));
        this.dimdoors$lastInversionTick = tick;
        float step = delta / 20.0F;
        float current = this.dimdoors$inversionProgress;
        this.dimdoors$inversionProgress = current < target
                ? Math.min(target, current + step)
                : Math.max(target, current - step);
        return this.dimdoors$inversionProgress;
    }

    @Unique
    private void dimdoors$resetInversion() {
        this.dimdoors$inversionPlayer = null;
        this.dimdoors$inversionProgress = 0.0F;
        this.dimdoors$lastInversionTick = Float.NaN;
    }
}
