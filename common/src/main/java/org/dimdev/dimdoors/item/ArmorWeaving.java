package org.dimdev.dimdoors.item;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ElytraItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import org.dimdev.dimdoors.enchantment.ModEnchants;
import org.dimdev.dimdoors.tag.ModItemTags;

import java.util.LinkedHashMap;

/** Shared armor protection checks for anvil infusion, the gaze and environmental decay. */
public final class ArmorWeaving {
    private ArmorWeaving() {}

    public static boolean isWeavableArmor(ItemStack stack) {
        // Use the equipment slot rather than requiring the base item to subclass ArmorItem.
        // This also supports mod equipment that declares a normal armor slot.
        return !stack.isEmpty() && stack.isDamageableItem()
                && !(stack.getItem() instanceof ElytraItem)
                && LivingEntity.getEquipmentSlotForItem(stack).getType() == EquipmentSlot.Type.ARMOR;
    }

    /** Only actual DimDoors armor can be a weaving reagent. */
    public static int nativeTier(ItemStack stack) {
        if (stack.getItem() instanceof ArmorItem armor) {
            if (armor.getMaterial() == ModArmorMaterials.GARMENT_OF_REALITY) return 2;
            if (armor.getMaterial() == ModArmorMaterials.WORLD_THREAD) return 1;
        }
        return 0;
    }

    public static int tier(ItemStack stack) {
        int nativeTier = nativeTier(stack);
        if (nativeTier != 0) return nativeTier;
        if (!isWeavableArmor(stack)) return 0;
        return enchantmentTier(stack);
    }

    /** Read only the actual weave enchantment, not intrinsic dimensional armor. */
    public static int enchantmentTier(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        if (EnchantmentHelper.getItemEnchantmentLevel(ModEnchants.REALITY_WEAVE.get(), stack) > 0) return 2;
        if (EnchantmentHelper.getItemEnchantmentLevel(ModEnchants.WORLD_THREAD_WEAVE.get(), stack) > 0) return 1;
        return 0;
    }

    /** Set one weave, keeping all other enchantments; Reality always replaces World Thread. */
    public static void setEnchantmentTier(ItemStack stack, int tier) {
        if (stack.isEmpty() || tier <= 0) return;
        var enchantments = new LinkedHashMap<>(EnchantmentHelper.getEnchantments(stack));
        enchantments.remove(ModEnchants.WORLD_THREAD_WEAVE.get());
        enchantments.remove(ModEnchants.REALITY_WEAVE.get());
        enchantments.put(tier >= 2 ? ModEnchants.REALITY_WEAVE.get()
                : ModEnchants.WORLD_THREAD_WEAVE.get(), 1);
        EnchantmentHelper.setEnchantments(enchantments, stack);
    }

    /** Normalize an anvil result if the vanilla combination included both weave enchantments. */
    public static boolean normalizeWeaves(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (EnchantmentHelper.getItemEnchantmentLevel(ModEnchants.REALITY_WEAVE.get(), stack) > 0
                && EnchantmentHelper.getItemEnchantmentLevel(ModEnchants.WORLD_THREAD_WEAVE.get(), stack) > 0) {
            setEnchantmentTier(stack, 2);
            return true;
        }
        return false;
    }

    public static boolean defiesGaze(ItemStack stack) {
        // Preserve support for additional items registered in the existing datapack tag.
        return stack.is(ModItemTags.LIMBO_GAZE_DEFYING) || tier(stack) > 0;
    }

    public static boolean canWeave(ItemStack base, ItemStack donor) {
        int donorTier = nativeTier(donor);
        return donorTier > 0 && base.getCount() == 1 && isWeavableArmor(base) && nativeTier(base) == 0
                && donorTier > tier(base)
                && LivingEntity.getEquipmentSlotForItem(base) == LivingEntity.getEquipmentSlotForItem(donor);
    }

    /** Copy the original item and change only the weave enchantment. */
    public static ItemStack weave(ItemStack base, ItemStack donor) {
        if (!canWeave(base, donor)) return ItemStack.EMPTY;

        ItemStack result = base.copy();
        result.setCount(1);
        setEnchantmentTier(result, nativeTier(donor));
        return result;
    }
}
