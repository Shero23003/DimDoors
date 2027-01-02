package org.dimdev.dimdoors.block.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.dimdev.dimdoors.DimensionalDoors;
import org.dimdev.dimdoors.api.util.Location;
import org.dimdev.dimdoors.block.ModBlocks;
import org.dimdev.dimdoors.particle.client.RiftParticleOptions;
import org.dimdev.dimdoors.rift.targets.UnstableTarget;
import org.dimdev.dimdoors.rift.targets.VirtualTarget;
import org.dimdev.dimdoors.world.level.registry.DimensionalRegistry;

import org.jetbrains.annotations.Nullable;

/** Server-side rift growth mechanics; never loads chunks to find blocks or rifts. */
public final class RiftGrowth {
    public static final float DEFAULT_RIFT_MAXIMUM_SIZE = 1200.0F;
    public static final float DEFAULT_RIFT_DEVOURING_SIZE = 120.0F;
    private static final double DEVOUR_SCALING_BASE_SIZE = 60.0;
    private RiftGrowth() {}
    private static final int MERGE_FLASH_TICKS = 4;

    static double maximumSize(float configured) {
        return Float.isFinite(configured) ? Math.max(1, configured) : DEFAULT_RIFT_MAXIMUM_SIZE;
    }

    /** Add one block of reach per 20 size units, bounded by the configured and hard caps. */
    static int mergeRadius(float size, int baseRadius, int maximumRadius) {
        if (!Float.isFinite(size) || baseRadius <= 0 || maximumRadius <= 0) return 0;
        double growth = Math.floor(Math.max(0.0, size) / 20.0);
        return (int)Math.min(Math.min(96, maximumRadius), baseRadius + growth);
    }

    /** Expand the devouring radius as the rift grows, with an absolute server safety limit. */
    static int devouringRadius(float size, float threshold, int maximum) {
        if (!Float.isFinite(size) || !Float.isFinite(threshold) || threshold <= 0
                || size < threshold || maximum <= 0) return 0;
        return (int)Math.min(Math.min(32, maximum), 2.0 + Math.floor(Math.max(0.0, size - DEVOUR_SCALING_BASE_SIZE) / 50.0));
    }

    /** Accelerating consumption: large tears gain more budget per size tier. */
    static int consumptionBudget(float size, float threshold, int baseBudget, int maximum) {
        if (!Float.isFinite(size) || !Float.isFinite(threshold) || threshold <= 0
                || baseBudget <= 0 || maximum <= 0 || size < threshold) return 0;
        // The threshold gates devouring; it must not weaken the scaling of large rifts.
        double tier = Math.max(1, Math.floor(size / DEVOUR_SCALING_BASE_SIZE));
        double multiplier = tier * (1.0 + (tier - 1.0) / 8.0);
        return (int)Math.min(Math.min(256, maximum), baseBudget * multiplier);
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
            DetachedRiftBlockEntity other = findMergeCandidate(world, rift, mergeRadius(rift.size, config.riftMergeRadius, config.riftMaximumMergeRadius));
            if (other != null && beginMerge(world, rift, other)) return;
        }
        float threshold = Float.isFinite(config.riftDevouringSize) ? Math.max(1, config.riftDevouringSize) : DEFAULT_RIFT_DEVOURING_SIZE;
        if (!config.enableRiftDevouring || !config.enableRiftDecay || rift.size < threshold) return;
        int radius = devouringRadius(rift.size, threshold, config.riftMaximumDevouringRadius);
        int budget = consumptionBudget(rift.size, threshold, config.riftBlocksPerSecond, config.riftMaximumBlocksPerSecond);
        if (radius == 0 || budget == 0) return;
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

    /** Find the nearest open block to the geometric midpoint, with a two-block fallback. */
    @Nullable
    private static BlockPos midpointLocation(ServerLevel world, BlockPos first, BlockPos second) {
        Vec3 midpoint = Vec3.atCenterOf(first).add(Vec3.atCenterOf(second)).scale(0.5);
        BlockPos center = BlockPos.containing(midpoint);
        // Adjacent blocks can round to an existing rift position.
        if (center.equals(first) || center.equals(second) || canPlaceMergedRift(world, center)) return center;
        BlockPos nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (int dx = -2; dx <= 2; dx++) for (int dy = -2; dy <= 2; dy++) for (int dz = -2; dz <= 2; dz++) {
            if (dx * dx + dy * dy + dz * dz > 4) continue;
            BlockPos pos = center.offset(dx, dy, dz);
            if (!canPlaceMergedRift(world, pos)) continue;
            double distance = Vec3.atCenterOf(pos).distanceToSqr(midpoint);
            if (distance < nearestDistance) {
                nearest = pos;
                nearestDistance = distance;
            }
        }
        return nearest;
    }

    private static boolean canPlaceMergedRift(ServerLevel world, BlockPos pos) {
        if (!world.isInWorldBounds(pos) || !world.hasChunkAt(pos) || !world.getWorldBorder().isWithinBounds(pos)
                || !world.getBlockState(pos).isAir() || !world.getFluidState(pos).isEmpty()) return false;
        var registry = DimensionalRegistry.getRiftRegistry();
        Location location = new Location(world, pos);
        return !registry.isRiftAt(location) && registry.canMergeUnlinked(location);
    }

    private static boolean removeRift(ServerLevel world, DetachedRiftBlockEntity rift) {
        if (world.getBlockEntity(rift.getBlockPos()) != rift) return false;
        if (!world.removeBlock(rift.getBlockPos(), false)) return false;
        rift.unregister();
        return true;
    }

    private static void initializeMergedRift(DetachedRiftBlockEntity result, DetachedRiftBlockEntity primary,
                                            boolean unstable, float size) {
        // Copy the larger source's rift properties without sharing its mutable target.
        result.setData(RiftData.fromNbt(RiftData.toNbt(primary.getData())));
        result.setDestination(unstable ? new UnstableTarget() : VirtualTarget.NoneTarget.INSTANCE);
        result.curveID = primary.curveID;
        result.riftYaw = primary.riftYaw;
        result.size = size;
        if (!result.isRegistered()) result.register();
        result.updateType();
        result.updateProperties();
        result.syncRift();
    }

    private static boolean beginMerge(ServerLevel world, DetachedRiftBlockEntity first, DetachedRiftBlockEntity second) {
        if (first.hasPendingMerge() || second.hasPendingMerge()) return false;
        BlockPos midpoint = midpointLocation(world, first.getBlockPos(), second.getBlockPos());
        if (midpoint == null) return false;
        long finish = world.getGameTime() + MERGE_FLASH_TICKS;
        first.beginPendingMerge(second.getBlockPos(), midpoint, finish, true);
        second.beginPendingMerge(first.getBlockPos(), midpoint, finish, false);
        cracklingArcParticles(world, first.getBlockPos(), second.getBlockPos());
        return true;
    }

    /** Keep both tears stationary during the brief arc flash, then merge instantly. */
    public static void tickPendingMerge(ServerLevel world, DetachedRiftBlockEntity rift) {
        if (!rift.hasPendingMerge()) return;
        BlockPos partnerPos = rift.getMergePartner();
        DetachedRiftBlockEntity partner = world.hasChunkAt(partnerPos)
                && world.getBlockEntity(partnerPos) instanceof DetachedRiftBlockEntity other ? other : null;
        boolean reciprocal = partner != null && partner.hasPendingMerge()
                && rift.getBlockPos().equals(partner.getMergePartner())
                && rift.getMergeMidpoint().equals(partner.getMergeMidpoint())
                && rift.getMergeFinishTick() == partner.getMergeFinishTick()
                && rift.isMergeLeader() != partner.isMergeLeader();
        var config = DimensionalDoors.getConfig().getGeneralConfig();
        if (!reciprocal || !config.enableRiftMerging || !mergeable(world, rift) || !mergeable(world, partner)) {
            rift.clearPendingMerge();
            if (reciprocal) partner.clearPendingMerge();
            return;
        }
        if (!rift.isMergeLeader() || world.getGameTime() < rift.getMergeFinishTick()) return;
        BlockPos midpoint = rift.getMergeMidpoint();
        rift.clearPendingMerge();
        partner.clearPendingMerge();
        // If the reserved midpoint became obstructed during the flash, cancel safely.
        mergeAtMidpoint(world, rift, partner, midpoint, config.riftMaximumSize);
    }

    private static boolean mergeAtMidpoint(ServerLevel world, DetachedRiftBlockEntity first,
                                           DetachedRiftBlockEntity second, BlockPos midpoint, float cap) {
        if (!mergeable(world, first) || !mergeable(world, second)) return false;
        BlockPos a = first.getBlockPos(), b = second.getBlockPos();
        boolean firstUnstable = first.getDestination() instanceof UnstableTarget;
        boolean secondUnstable = second.getDestination() instanceof UnstableTarget;
        float combined = (float)Math.min(maximumSize(cap), (double)first.size + second.size);

        if (midpoint.equals(a) || midpoint.equals(b)) {
            DetachedRiftBlockEntity survivor = midpoint.equals(a) ? first : second;
            DetachedRiftBlockEntity removed = survivor == first ? second : first;
            if (!removeRift(world, removed)) return false;
            initializeMergedRift(survivor, first, firstUnstable || secondUnstable, combined);
        } else {
            // Place the destination before removing either source. An obstructed or
            // unavailable destination therefore cannot delete the two original tears.
            if (!canPlaceMergedRift(world, midpoint)
                    || !world.setBlockAndUpdate(midpoint, ModBlocks.DETACHED_RIFT.get().defaultBlockState())) return false;
            if (!(world.getBlockEntity(midpoint) instanceof DetachedRiftBlockEntity result)) {
                world.removeBlock(midpoint, false);
                return false;
            }
            boolean removedFirst = removeRift(world, first);
            boolean removedSecond = removeRift(world, second);
            if (!removedFirst && !removedSecond) {
                world.removeBlock(midpoint, false);
                return false;
            }
            // If an unexpected block update prevents one removal, transfer only
            // the size of the source that was actually removed, never duplicate it.
            DetachedRiftBlockEntity primary = removedFirst ? first : second;
            float transferred = (float)Math.min(maximumSize(cap),
                    (removedFirst ? first.size : 0.0) + (removedSecond ? second.size : 0.0));
            initializeMergedRift(result, primary, (removedFirst && firstUnstable) || (removedSecond && secondUnstable), transferred);
            if (!removedFirst || !removedSecond) return true;
        }

        mergeBurst(world, midpoint);
        return true;
    }

    private static void cracklingArcParticles(ServerLevel world, BlockPos a, BlockPos b) {
        // Detached rift cracks are rendered one block above their block centers.
        Vec3 start = Vec3.atCenterOf(a).add(0, 1, 0), end = Vec3.atCenterOf(b).add(0, 1, 0);
        Vec3 delta = end.subtract(start);
        int steps = Math.max(6, Math.min(32, (int)Math.ceil(delta.length() * 3)));
        for (int i = 0; i <= steps; i++) {
            double t = (double)i / steps;
            double jitter = (i == 0 || i == steps) ? 0 : 0.4;
            Vec3 spark = start.add(delta.scale(t)).add(
                    (world.random.nextDouble() - 0.5) * jitter,
                    (world.random.nextDouble() - 0.5) * jitter,
                    (world.random.nextDouble() - 0.5) * jitter);
            world.sendParticles(ParticleTypes.ELECTRIC_SPARK, spark.x, spark.y, spark.z, 1, .08, .08, .08, .03);
            world.sendParticles(new RiftParticleOptions(1f, 6), spark.x, spark.y, spark.z, 1, .05, .05, .05, .02);
        }
    }

    private static void mergeBurst(ServerLevel world, BlockPos midpoint) {
        Vec3 center = Vec3.atCenterOf(midpoint).add(0, 1, 0);
        world.sendParticles(new RiftParticleOptions(1f, 24), center.x, center.y, center.z, 20, .25, .4, .25, .04);
        world.playSound(null, midpoint, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.BLOCKS, .25f, 1.6f);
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
                    if (!(blockEntity instanceof DetachedRiftBlockEntity other) || other == rift || !active(other) || other.hasPendingMerge()) continue;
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
