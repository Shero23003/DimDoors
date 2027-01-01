package org.dimdev.dimdoors.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Rotations;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.dimdev.dimdoors.DimensionalDoors;
import org.dimdev.dimdoors.api.util.TeleportUtil;
import org.dimdev.dimdoors.world.ModDimensions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BedBlock.class)
public abstract class BedBlockMixin {
    @Inject(method = "use", at = @At("HEAD"), cancellable = true)
    private void dimdoors$hardcoreLimboBed(BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
        if (!(level instanceof ServerLevel world) || !(player instanceof ServerPlayer serverPlayer)
                || !ModDimensions.isLimboDimension(world)
                || !DimensionalDoors.getConfig().getLimboConfig().hardcoreLimbo) return;

        // Replace the bed's entire vanilla interaction before it can explode or set a spawn.
        cir.setReturnValue(InteractionResult.CONSUME);
        Direction facing = state.getValue(BedBlock.FACING);
        BlockPos head = state.getValue(BedBlock.PART) == BedPart.HEAD ? pos : pos.relative(facing);
        BlockPos foot = head.relative(facing.getOpposite());
        BlockState headState = world.getBlockState(head);
        BlockState footState = world.getBlockState(foot);
        // Require a complete matching bed and pay out only after its removal succeeds.
        if (!headState.is(state.getBlock()) || !footState.is(state.getBlock())
                || headState.getValue(BedBlock.PART) != BedPart.HEAD
                || footState.getValue(BedBlock.PART) != BedPart.FOOT
                || headState.getValue(BedBlock.FACING) != facing
                || footState.getValue(BedBlock.FACING) != facing) return;
        ItemStack bed = new ItemStack(state.getBlock().asItem());
        if (!world.removeBlock(head, false)) return;
        // Removing the head normally removes its partner by a neighbor update.
        if (world.getBlockState(foot).is(state.getBlock())) world.removeBlock(foot, false);

        // Use the original Hardcore Limbo displacement range, independently of Monolith captures.
        double angle = world.random.nextDouble() * Math.PI * 2.0;
        double distance = 64.0 + world.random.nextDouble() * 128.0;
        Vec3 arrival = player.position().add(Math.cos(angle) * distance, 256, Math.sin(angle) * distance);
        TeleportUtil.teleport(serverPlayer, world, arrival,
                new Rotations(player.getXRot(), player.getYRot(), 0), Vec3.ZERO);
        serverPlayer.fallDistance = 0;
        // Vanilla inventory insertion returns the original bed color, dropping any overflow by the player.
        serverPlayer.getInventory().placeItemBackInInventory(bed);
    }
}
