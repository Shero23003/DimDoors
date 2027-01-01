package org.dimdev.dimdoors.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import org.dimdev.dimdoors.item.ThreadRipperItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Route sneaking Thread Ripper use before vanilla selects a block or entity interaction. */
@Mixin(Minecraft.class)
public abstract class ThreadRipperUseMixin {
    @Shadow private int rightClickDelay;

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void dimdoors$prioritizeThreadRipperEscape(CallbackInfo ci) {
        Minecraft minecraft = (Minecraft) (Object) this;
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.gameMode == null || !player.isShiftKeyDown()
                || player.isSpectator() || player.isHandsBusy() || minecraft.gameMode.isDestroying()) return;

        InteractionHand hand;
        if (player.getMainHandItem().getItem() instanceof ThreadRipperItem) {
            hand = InteractionHand.MAIN_HAND;
        } else if (player.getOffhandItem().getItem() instanceof ThreadRipperItem) {
            hand = InteractionHand.OFF_HAND;
        } else {
            return;
        }

        // Use the standard item-use packet rather than a target-specific packet.
        // The server still checks cooldown, creates the rift and performs the teleport.
        this.rightClickDelay = 4;
        InteractionResult result = minecraft.gameMode.useItem(player, hand);
        if (result.shouldSwing()) player.swing(hand);
        ci.cancel();
    }
}
