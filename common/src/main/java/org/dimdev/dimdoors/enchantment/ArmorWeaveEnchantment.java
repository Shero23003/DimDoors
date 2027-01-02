package org.dimdev.dimdoors.enchantment;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentCategory;
import org.dimdev.dimdoors.item.ArmorWeaving;

/** Single-level, mutually exclusive armor infusions obtained by sacrificing dimensional armor. */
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

    @Override
    protected boolean checkCompatibility(Enchantment other) {
        return !(other instanceof ArmorWeaveEnchantment) && super.checkCompatibility(other);
    }
}
