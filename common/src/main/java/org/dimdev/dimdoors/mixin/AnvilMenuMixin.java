package org.dimdev.dimdoors.mixin;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import org.dimdev.dimdoors.item.ArmorWeaving;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AnvilMenu.class)
public abstract class AnvilMenuMixin extends ItemCombinerMenu {
    @Shadow @Final private DataSlot cost;
    @Shadow private int repairItemCountCost;
    @Shadow @Nullable private String itemName;

    protected AnvilMenuMixin(@Nullable MenuType<?> type, int containerId, Inventory inventory, ContainerLevelAccess access) {
        super(type, containerId, inventory, access);
    }

    @Inject(method = "createResult", at = @At("RETURN"))
    private void dimdoors$normalizeWeaveResult(CallbackInfo ci) {
        ItemStack result = this.resultSlots.getItem(0);
        if (ArmorWeaving.normalizeWeaves(result)) {
            this.resultSlots.setItem(0, result);
            this.broadcastChanges();
        }
    }

    @Inject(method = "createResult", at = @At("HEAD"), cancellable = true)
    private void dimdoors$weaveArmor(CallbackInfo ci) {
        ItemStack base = this.inputSlots.getItem(0);
        ItemStack donor = this.inputSlots.getItem(1);
        if (!ArmorWeaving.canWeave(base, donor)) return;

        ItemStack result = ArmorWeaving.weave(base, donor);
        int baseCost = ArmorWeaving.nativeTier(donor) == 2 ? 8 : 4;
        long costWithPriorWork = (long) baseCost + Math.max(0, base.getBaseRepairCost())
                + Math.max(0, donor.getBaseRepairCost());

        // Preserve the original name unless the player explicitly requests a rename.
        if (this.itemName != null) {
            if (this.itemName.isBlank() && result.hasCustomHoverName()) {
                result.resetHoverName();
                costWithPriorWork++;
            } else if (!this.itemName.isBlank() && !this.itemName.equals(result.getHoverName().getString())) {
                result.setHoverName(Component.literal(this.itemName));
                costWithPriorWork++;
            }
        }

        this.cost.set((int) Math.min(Integer.MAX_VALUE, costWithPriorWork));
        this.repairItemCountCost = 1;
        if (costWithPriorWork >= 40 && !this.player.getAbilities().instabuild) {
            result = ItemStack.EMPTY;
        } else {
            long prior = Math.max(0, Math.max(base.getBaseRepairCost(), donor.getBaseRepairCost()));
            result.setRepairCost((int) Math.min(Integer.MAX_VALUE, prior * 2L + 1L));
        }
        this.resultSlots.setItem(0, result);
        this.broadcastChanges();
        // Vanilla onTake still consumes the donor, charges XP and damages the anvil.
        ci.cancel();
    }
}
