package org.dimdev.dimdoors.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.world.item.ItemStack;
import org.dimdev.dimdoors.item.ArmorWeaving;

import java.util.ArrayDeque;

/** Scoped per-item client render context; nested vanilla and modded draws cannot leak glint colors. */
@Environment(EnvType.CLIENT)
public final class WeaveRenderContext {
    private static final ThreadLocal<ArrayDeque<Integer>> TIERS = new ThreadLocal<>();

    private WeaveRenderContext() {}

    public static void push(ItemStack stack) {
        ArrayDeque<Integer> tiers = TIERS.get();
        if (tiers == null) {
            tiers = new ArrayDeque<>();
            TIERS.set(tiers);
        }
        tiers.push(ArmorWeaving.enchantmentTier(stack));
    }

    public static int current() {
        ArrayDeque<Integer> tiers = TIERS.get();
        return tiers == null || tiers.isEmpty() ? 0 : tiers.peek();
    }

    public static void pop() {
        ArrayDeque<Integer> tiers = TIERS.get();
        if (tiers != null) {
            if (!tiers.isEmpty()) tiers.pop();
            if (tiers.isEmpty()) TIERS.remove();
        }
    }
}
