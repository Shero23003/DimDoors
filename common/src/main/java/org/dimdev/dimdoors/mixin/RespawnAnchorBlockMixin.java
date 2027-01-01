package org.dimdev.dimdoors.mixin;

import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import org.dimdev.dimdoors.DimensionalDoors;
import org.dimdev.dimdoors.world.ModDimensions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(RespawnAnchorBlock.class)
public abstract class RespawnAnchorBlockMixin {
    // The vanilla use method checks this only when activating a charged anchor,
    // after handling glowstone charging. Returning false invokes its real explosion.
    @Redirect(method = "use", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/RespawnAnchorBlock;canSetSpawn(Lnet/minecraft/world/level/Level;)Z"))
    private boolean dimdoors$hardcoreLimboAnchorExplodes(Level world) {
        if (ModDimensions.isLimboDimension(world)
                && DimensionalDoors.getConfig().getLimboConfig().hardcoreLimbo) {
            return false;
        }
        return RespawnAnchorBlock.canSetSpawn(world);
    }
}
