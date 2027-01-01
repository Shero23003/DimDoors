package org.dimdev.dimdoors.effect;

import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.effect.MobEffect;
import org.dimdev.dimdoors.DimensionalDoors;

public final class ModMobEffects {
    private static final DeferredRegister<MobEffect> EFFECTS =
            DeferredRegister.create(DimensionalDoors.MOD_ID, Registries.MOB_EFFECT);

    public static final RegistrySupplier<MobEffect> UNRAVELING =
            EFFECTS.register("unraveling", UnravelingEffect::new);

    private ModMobEffects() {}

    public static void init() {
        EFFECTS.register();
    }
}
