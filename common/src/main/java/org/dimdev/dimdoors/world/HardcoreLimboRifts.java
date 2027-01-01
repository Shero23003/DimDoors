package org.dimdev.dimdoors.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Rotations;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import org.dimdev.dimdoors.DimensionalDoors;
import org.dimdev.dimdoors.api.util.Location;
import org.dimdev.dimdoors.api.util.TeleportUtil;
import org.dimdev.dimdoors.block.ModBlocks;
import org.dimdev.dimdoors.block.entity.DetachedRiftBlockEntity;
import org.dimdev.dimdoors.block.entity.RiftGrowth;
import org.dimdev.dimdoors.rift.targets.VirtualTarget;
import org.dimdev.dimdoors.rift.targets.UnstableTarget;
import org.dimdev.dimdoors.world.level.registry.DimensionalRegistry;

/** Sparse server-side tears in Hardcore Limbo; never force-load chunks to find sites. */
public final class HardcoreLimboRifts {
    private static final int ATTEMPT_INTERVAL = 200;
    private static final int LOCAL_RADIUS = 48;
    private static final int LOCAL_CAP = 4;
    private static final int BLADE_RANGE = 128;

    private HardcoreLimboRifts() {}

    public static void tick(ServerPlayer player) {
        if (!(player.level() instanceof ServerLevel world)
                || !ModDimensions.isLimboDimension(world)
                || !DimensionalDoors.getConfig().getLimboConfig().hardcoreLimbo
                || player.isCreative() || player.isSpectator() || !player.onGround()
                || Math.floorMod(player.tickCount + player.getId(), ATTEMPT_INTERVAL) != 0
                || world.random.nextInt(3) != 0) return;

        BlockPos center = player.blockPosition();
        if (countNearbyRifts(world, center) >= LOCAL_CAP) return;

        // Try a few random surface positions 16–36 blocks away, leaving existing
        // blocks and exits intact. One successful placement at most per interval.
        for (int attempt = 0; attempt < 5; attempt++) {
            double angle = world.random.nextDouble() * Math.PI * 2.0;
            double distance = 16.0 + world.random.nextDouble() * 20.0;
            int x = center.getX() + (int) Math.round(Math.cos(angle) * distance);
            int z = center.getZ() + (int) Math.round(Math.sin(angle) * distance);
            BlockPos column = new BlockPos(x, center.getY(), z);
            if (!world.hasChunkAt(column) || !world.getWorldBorder().isWithinBounds(column)) continue;

            int y = world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            BlockPos pos = new BlockPos(x, y, z);
            if (!world.isInWorldBounds(pos) || y <= world.getMinBuildHeight()
                    || Math.abs(y - center.getY()) > 24 || !world.getBlockState(pos).isAir()
                    || !world.getFluidState(pos).isEmpty() || !world.getFluidState(pos.below()).isEmpty()
                    || !world.getBlockState(pos.below()).isFaceSturdy(world, pos.below(), Direction.UP)) continue;
            Location location = new Location(world, pos);
            var registry = DimensionalRegistry.getRiftRegistry();
            if (registry.isRiftAt(location) || !registry.canMergeUnlinked(location)) continue;

            if (!world.setBlockAndUpdate(pos, ModBlocks.DETACHED_RIFT.get().defaultBlockState())) continue;
            if (!(world.getBlockEntity(pos) instanceof DetachedRiftBlockEntity rift)) {
                world.removeBlock(pos, false);
                continue;
            }

            // These are unlinked physical hazards, not random destinations that
            // could bypass Hardcore Limbo's intended escape routes.
            float configured = DimensionalDoors.getConfig().getGeneralConfig().riftMaximumSize;
            float cap = Float.isFinite(configured) ? Math.max(1.0F, configured) : RiftGrowth.DEFAULT_RIFT_MAXIMUM_SIZE;
            rift.size = Math.min(cap, 45.0F + world.random.nextFloat() * 25.0F);
            if (!rift.isRegistered()) rift.register();
            rift.syncRift();
            return;
        }
    }

    /** Only unlinked and unstable tears are redirected by the blade in Hardcore Limbo. */
    public static boolean usesBladeDisplacement(Level world, DetachedRiftBlockEntity rift) {
        return ModDimensions.isLimboDimension(world)
                && DimensionalDoors.getConfig().getLimboConfig().hardcoreLimbo
                && (rift.getDestination() == VirtualTarget.NoneTarget.INSTANCE
                    || rift.getDestination() instanceof UnstableTarget);
    }

    /** Activate without replacing either rift, preserving their growth and merge state. */
    public static boolean displaceWithBlade(ServerPlayer player, DetachedRiftBlockEntity source) {
        ServerLevel world = player.serverLevel();
        if (!usesBladeDisplacement(world, source)) return false;
        BlockPos center = source.getBlockPos();
        BlockPos destination = null;
        int candidates = 0;
        // Reservoir sampling makes each eligible rift equally likely without storing a list.
        for (int cx = (center.getX() - BLADE_RANGE) >> 4; cx <= (center.getX() + BLADE_RANGE) >> 4; cx++) {
            for (int cz = (center.getZ() - BLADE_RANGE) >> 4; cz <= (center.getZ() + BLADE_RANGE) >> 4; cz++) {
                var chunk = world.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (var entity : chunk.getBlockEntities().values()) {
                    if (!(entity instanceof DetachedRiftBlockEntity rift) || rift == source
                            || rift.isRemoved() || rift.closing || rift.hasPendingMerge()) continue;
                    BlockPos pos = rift.getBlockPos();
                    if (pos.equals(center) || pos.distSqr(center) > BLADE_RANGE * BLADE_RANGE
                            || !world.getWorldBorder().isWithinBounds(pos)
                            || !world.isInWorldBounds(pos.above())
                            || !world.getFluidState(pos).isEmpty() || !world.getFluidState(pos.above()).isEmpty()) continue;
                    Vec3 arrival = Vec3.atBottomCenterOf(pos);
                    if (!world.noCollision(player, player.getBoundingBox().move(arrival.subtract(player.position())))) continue;
                    if (world.random.nextInt(++candidates) == 0) destination = pos;
                }
            }
        }
        if (destination == null) return false;
        TeleportUtil.teleport(player, world, destination,
                new Rotations(player.getXRot(), player.getYRot(), 0), Vec3.ZERO);
        player.fallDistance = 0;
        return true;
    }

    private static int countNearbyRifts(ServerLevel world, BlockPos center) {
        int count = 0;
        for (int cx = (center.getX() - LOCAL_RADIUS) >> 4; cx <= (center.getX() + LOCAL_RADIUS) >> 4; cx++) {
            for (int cz = (center.getZ() - LOCAL_RADIUS) >> 4; cz <= (center.getZ() + LOCAL_RADIUS) >> 4; cz++) {
                var chunk = world.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (var blockEntity : chunk.getBlockEntities().values()) {
                    if (blockEntity instanceof DetachedRiftBlockEntity && !blockEntity.isRemoved()
                            && blockEntity.getBlockPos().distSqr(center) <= LOCAL_RADIUS * LOCAL_RADIUS
                            && ++count >= LOCAL_CAP) return count;
                }
            }
        }
        return count;
    }
}
