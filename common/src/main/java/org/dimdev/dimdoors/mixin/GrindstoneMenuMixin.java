package org.dimdev.dimdoors.mixin;

import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import org.dimdev.dimdoors.item.ArmorWeaving;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GrindstoneMenu.class)
public abstract class GrindstoneMenuMixin {
    @Inject(method = "removeNonCurses", at = @At("RETURN"))
    private void dimdoors$keepPermanentWeaves(ItemStack input, int damage, int count,
                                              CallbackInfoReturnable<ItemStack> cir) {
        ItemStack result = cir.getReturnValue();
        if (result.isEmpty()) return;

        // The vanilla grindstone can merge two identical armor items; preserve the
        // strongest actual weave on either input even if vanilla stripped it.
        GrindstoneMenu menu = (GrindstoneMenu) (Object) this;
        int tier = ArmorWeaving.enchantmentTier(result);
        for (int slot = 0; slot < 2; slot++) {
            ItemStack source = menu.getSlot(slot).getItem();
            if (source.is(result.getItem())) {
                tier = Math.max(tier, ArmorWeaving.enchantmentTier(source));
            }
        }
        if (tier == 0) return;

        ArmorWeaving.setEnchantmentTier(result, tier);
        // As with permanent curses, retain the normal minimum prior-work penalty.
        // Other enchantments removed by the grindstone still award XP as usual.
        long repairCost = 0;
        for (int i = 0; i < EnchantmentHelper.getEnchantments(result).size(); i++) {
            repairCost = Math.min(Integer.MAX_VALUE, 2L * repairCost + 1L);
        }
        result.setRepairCost(Math.max(result.getBaseRepairCost(), (int) repairCost));
    }
}
