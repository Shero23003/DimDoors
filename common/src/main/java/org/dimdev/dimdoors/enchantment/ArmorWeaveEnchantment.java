package org.dimdev.dimdoors.enchantment;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import org.dimdev.dimdoors.item.ArmorWeaving;

/** Permanent single-level armor infusions obtained by sacrificing dimensional armor. */
public final class ArmorWeaveEnchantment extends Enchantment {
    public ArmorWeaveEnchantment() {
        super(Rarity.VERY_RARE, EnchantmentCategory.ARMOR, new EquipmentSlot[] {
                EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
        });
    }

    @Override
    public boolean canEnchant(ItemStack stack) {
        return ArmorWeaving.isWeavableArmor(stack);
    }

    @Override
    public int getMaxLevel() {
        return 1;
    }

    @Override
    public boolean isTreasureOnly() {
        return true;
    }

    @Override
    public boolean isDiscoverable() {
        return false;
    }

    @Override
    public boolean isTradeable() {
        return false;
    }

    /** Permanent weaves award no grindstone experience, even if repeatedly repaired. */
    @Override
    public int getMinCost(int level) {
        return 0;
    }

    // Permit the two distinct enchantments to pass ordinary anvil compatibility checks.
    // The anvil result is normalized to the stronger weave before it can be taken.
}
