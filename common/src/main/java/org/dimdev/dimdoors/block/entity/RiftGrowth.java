package org.dimdev.dimdoors.block.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.dimdev.dimdoors.DimensionalDoors;
import org.dimdev.dimdoors.api.util.Location;
import org.dimdev.dimdoors.block.ModBlocks;
import org.dimdev.dimdoors.rift.targets.UnstableTarget;
import org.dimdev.dimdoors.rift.targets.VirtualTarget;
import org.dimdev.dimdoors.world.level.registry.DimensionalRegistry;

import org.jetbrains.annotations.Nullable;

/** Server-side rift growth mechanics; never loads chunks to find blocks or rifts. */
public final class RiftGrowth {
    private RiftGrowth() {}

    static double maximumSize(float configured) {
        return Float.isFinite(configured) ? Math.max(1, configured) : 600;
    }

    /** The configured radius is the baseline for small rifts. */
    static int mergeRadius(float size, int baseRadius) {
        if (baseRadius <= 0) return 0;
        double growth = Math.floor(Math.max(0, size) / 60.0) * 2;
        return (int)Math.min(32, baseRadius + growth);
    }

    /** Each threshold's worth of size adds another base consumption budget. */
    static int consumptionBudget(float size, float threshold, int baseBudget) {
        if (baseBudget <= 0 || size < threshold) return 0;
        double multiplier = Math.max(1, Math.floor(size / (double)threshold));
        return (int)Math.min(32, baseBudget * multiplier);
    }

    /** One roll per active rift per second, increasing with size. */
    static double spawnChance(float size, double chanceAt60) {
        if (!Float.isFinite(size) || !Double.isFinite(chanceAt60)) return 0;
        return Math.min(0.25, Math.max(0, chanceAt60) * Math.max(0, size) / 60.0);
    }

    private static boolean active(DetachedRiftBlockEntity rift) {
        return !rift.isRemoved() && !rift.closing && !rift.stabilized;
    }

    private static boolean mergeable(ServerLevel world, DetachedRiftBlockEntity rift) {
        if (!active(rift)) return false;
        VirtualTarget target = rift.getDestination();
        if (target != VirtualTarget.NoneTarget.INSTANCE && !(target instanceof UnstableTarget)) return false;
        return DimensionalRegistry.getRiftRegistry().canMergeUnlinked(new Location(world, rift.getBlockPos()));
    }

    public static void tick(ServerLevel world, DetachedRiftBlockEntity rift) {
        if (!active(rift)) return;
        BlockPos center = rift.getBlockPos();
        // Spread spatial searches across ticks; each rift acts once per second.
        if (Math.floorMod(world.getGameTime() + center.asLong(), 20) != 0) return;
        var config = DimensionalDoors.getConfig().getGeneralConfig();
        if (config.enableRiftMerging && mergeable(world, rift)) {
            DetachedRiftBlockEntity other = findMergeCandidate(world, rift, mergeRadius(rift.size, config.riftMergeRadius));
            if (other != null) {
                // The larger rift survives at its current position; never invalidate linked destinations.
                boolean unstable = rift.getDestination() instanceof UnstableTarget || other.getDestination() instanceof UnstableTarget;
                float combined = (float)Math.min(maximumSize(config.riftMaximumSize), (double)rift.size + other.size);
                if (world.removeBlock(other.getBlockPos(), false)) {
                    other.unregister();
                    rift.size = combined;
                    if (unstable && rift.getDestination() == VirtualTarget.NoneTarget.INSTANCE)
                        rift.setDestination(new UnstableTarget());
                    rift.syncRift();
                }
            }
        }
        if (config.enableRiftSpreading && world.random.nextDouble() < spawnChance(rift.size, config.riftSpawnChanceAt60)) {
            spread(world, rift, config.enableRiftMerging ? mergeRadius(rift.size, config.riftMergeRadius) : 0,
                    Math.max(0, Math.min(16, config.riftMaxPerChunk)));
        }
        float threshold = Float.isFinite(config.riftDevouringSize) ? Math.max(1, config.riftDevouringSize) : 60;
        if (!config.enableRiftDevouring || !config.enableRiftDecay || rift.size < threshold) return;
        int radius = Math.max(2, Math.min(8, 2 + (int)((rift.size - threshold) / 60)));
        int budget = consumptionBudget(rift.size, threshold, config.riftBlocksPerSecond);
        double energy = Double.isFinite(config.riftBlockGrowth) ? Math.max(0, config.riftBlockGrowth) : 0;
        int consumed = 0;
        for (int attempt = 0; attempt < budget * 12 && consumed < budget; attempt++) {
            BlockPos pos = center.offset(world.random.nextInt(radius * 2 + 1) - radius,
                    world.random.nextInt(radius * 2 + 1) - radius,
                    world.random.nextInt(radius * 2 + 1) - radius);
            if (pos.equals(center) || pos.distSqr(center) > radius * radius
                    || !world.isInWorldBounds(pos) || !world.hasChunkAt(pos)
                    || !world.getWorldBorder().isWithinBounds(pos)) continue;
            BlockState state = world.getBlockState(pos);
            // Preserve block entities (including containers and rifts), dimensional doors,
            // liquids, and unbreakable blocks. Consumed blocks do not drop items.
            if (state.isAir() || state.hasBlockEntity() || state.getBlock() instanceof DoorBlock
                    || state.getBlock() instanceof TrapDoorBlock || !state.getFluidState().isEmpty()
                    || state.getDestroySpeed(world, pos) < 0) continue;
            if (world.destroyBlock(pos, false)) {
                rift.size = (float)Math.min(maximumSize(config.riftMaximumSize), rift.size + energy);
                consumed++;
            }
        }
        if (consumed > 0) rift.syncRift();
    }

    /** Spawn a small unstable tear in existing open space, just beyond the parent's merge range. */
    private static void spread(ServerLevel world, DetachedRiftBlockEntity parent, int mergeRadius, int maxPerChunk) {
        if (maxPerChunk == 0) return;
        BlockPos center = parent.getBlockPos();
        int minDistance = Math.max(3, mergeRadius + 1);
        int maxDistance = minDistance + 6;
        var registry = DimensionalRegistry.getRiftRegistry();
        for (int attempt = 0; attempt < 12; attempt++) {
            int dx = world.random.nextInt(maxDistance * 2 + 1) - maxDistance;
            int dz = world.random.nextInt(maxDistance * 2 + 1) - maxDistance;
            int horizontalDistance = dx * dx + dz * dz;
            if (horizontalDistance < minDistance * minDistance || horizontalDistance > maxDistance * maxDistance) continue;
            BlockPos pos = center.offset(dx, world.random.nextInt(5) - 2, dz);
            if (!world.isInWorldBounds(pos) || !world.hasChunkAt(pos) || !world.getWorldBorder().isWithinBounds(pos)
                    || !world.getBlockState(pos).isAir() || !world.getFluidState(pos).isEmpty()) continue;
            LevelChunk chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null) continue;
            long totalRifts = chunk.getBlockEntities().values().stream()
                    .filter(DetachedRiftBlockEntity.class::isInstance).count();
            if (totalRifts >= maxPerChunk) continue;
            Location location = new Location(world, pos);
            if (registry.isRiftAt(location) || !registry.canMergeUnlinked(location)) continue;
            if (!world.setBlockAndUpdate(pos, ModBlocks.DETACHED_RIFT.get().defaultBlockState())) continue;
            if (!(world.getBlockEntity(pos) instanceof DetachedRiftBlockEntity newborn)) {
                world.removeBlock(pos, false);
                continue;
            }
            newborn.setDestination(new UnstableTarget());
            newborn.size = (float)Math.min(8, maximumSize(DimensionalDoors.getConfig().getGeneralConfig().riftMaximumSize));
            newborn.register();
            newborn.syncRift();
            return;
        }
    }

    @Nullable
    private static DetachedRiftBlockEntity findMergeCandidate(ServerLevel world, DetachedRiftBlockEntity rift, int radius) {
        if (radius == 0) return null;
        BlockPos center = rift.getBlockPos();
        DetachedRiftBlockEntity nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        // Collect a candidate before changing chunk block entities.
        for (int cx = (center.getX() - radius) >> 4; cx <= (center.getX() + radius) >> 4; cx++) {
            for (int cz = (center.getZ() - radius) >> 4; cz <= (center.getZ() + radius) >> 4; cz++) {
                LevelChunk chunk = world.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (var blockEntity : chunk.getBlockEntities().values()) {
                    if (!(blockEntity instanceof DetachedRiftBlockEntity other) || other == rift || !active(other)) continue;
                    BlockPos pos = other.getBlockPos();
                    double distance = pos.distSqr(center);
                    if (distance > radius * radius || distance >= nearestDistance) continue;
                    if (other.size > rift.size || (other.size == rift.size && pos.asLong() < center.asLong())) continue;
                    if (!mergeable(world, other)) continue;
                    nearest = other;
                    nearestDistance = distance;
                }
            }
        }
        return nearest;
    }
}
