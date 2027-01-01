package org.dimdev.dimdoors.effect;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

public final class UnravelingEffect extends MobEffect {
    public static final int LEVELS = 5;
    private static final int GAZE_DURATION = 40;
    private static final int REFRESH_AT = 20;

    public UnravelingEffect() {
        super(MobEffectCategory.HARMFUL, 0xB8A7D0);
        // Vanilla scales attribute modifiers by amplifier + 1: 10% through 50%.
        this.addAttributeModifier(Attributes.MOVEMENT_SPEED,
                "2db0cc5f-4f02-4a26-ae98-278207a7f2c1", -0.10,
                AttributeModifier.Operation.MULTIPLY_TOTAL);
    }

    public static int amplifierForAggro(int aggro, int maxAggro) {
        return Math.max(0, Math.min(LEVELS - 1, aggro * LEVELS / Math.max(1, maxAggro)));
    }

    public static void applyGaze(ServerPlayer player, int aggro, int maxAggro) {
        if (aggro <= 0 || aggro >= maxAggro) return;
        MobEffect effect = ModMobEffects.UNRAVELING.get();
        int amplifier = amplifierForAggro(aggro, maxAggro);
        MobEffectInstance active = player.getEffect(effect);

        // Refresh only when needed, and don't replace an existing stronger gaze.
        if (active == null || active.getAmplifier() < amplifier
                || (active.getAmplifier() == amplifier && active.getDuration() <= REFRESH_AT)) {
            player.addEffect(new MobEffectInstance(effect, GAZE_DURATION, amplifier, false, true, true));
        }
    }
}
