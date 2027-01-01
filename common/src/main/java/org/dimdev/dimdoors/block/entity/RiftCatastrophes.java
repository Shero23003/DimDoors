package org.dimdev.dimdoors.block.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.dimdev.dimdoors.DimensionalDoors;
import org.dimdev.dimdoors.block.ModBlocks;
import org.dimdev.dimdoors.rift.targets.UnstableTarget;
import org.dimdev.dimdoors.rift.targets.VirtualTarget;
import org.dimdev.dimdoors.world.ModDimensions;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Server-side simulation. Never loads chunks to search for targets. */
public final class RiftCatastrophes {
    private RiftCatastrophes() {}
    private static final TagKey<Block> PROTECTED = TagKey.create(Registries.BLOCK, DimensionalDoors.id("rift_protected"));

    private static boolean active(DetachedRiftBlockEntity rift) {
        return !rift.isRemoved() && !rift.closing && !rift.stabilized;
    }

    private static boolean mergeable(DetachedRiftBlockEntity rift) {
        return active(rift) && !rift.escapeAnchor
                && (rift.getDestination() instanceof UnstableTarget
                || rift.getDestination() == VirtualTarget.NoneTarget.INSTANCE);
    }

    private static List<DetachedRiftBlockEntity> rifts(LevelChunk chunk) {
        List<DetachedRiftBlockEntity> result = new ArrayList<>();
        if (chunk != null) for (var entity : chunk.getBlockEntities().values())
            if (entity instanceof DetachedRiftBlockEntity rift && active(rift)) result.add(rift);
        return result;
    }

    public static void tick(ServerLevel world, DetachedRiftBlockEntity rift) {
        var config = DimensionalDoors.getConfig().getGeneralConfig();
        if (!config.riftsAffectPocketDimensions && ModDimensions.isPocketDimension(world)) return;
        BlockPos pos = rift.getBlockPos();
        // Spread work across ticks rather than touching every rift at the same instant.
        if (Math.floorMod(world.getGameTime() + pos.asLong(), 20) != 0) return;
        ChunkPos chunk = new ChunkPos(pos);
        List<DetachedRiftBlockEntity> local = rifts(world.getChunkSource().getChunkNow(chunk.x, chunk.z));
        local.sort(Comparator.comparingLong(a -> a.getBlockPos().asLong()));
        // One spawn attempt per chunk per second; instability grows quadratically with count.
        if (!local.isEmpty() && local.get(0) == rift && local.size() < Math.max(1, config.riftMaxPerChunk)) {
            double instability = local.stream().mapToDouble(a -> 1 + a.size / Math.max(1, config.riftCriticalSize)).sum();
            double chance = RiftRules.spawnChance(instability, config.riftSpawnChancePerPair);
            if (world.random.nextDouble() < chance) {
                for (int attempt = 0; attempt < 8; attempt++) {
                    BlockPos target = new BlockPos(chunk.getMinBlockX() + world.random.nextInt(16),
                            pos.getY() + world.random.nextInt(9) - 4, chunk.getMinBlockZ() + world.random.nextInt(16));
                    if (create(world, target) != null) break;
                }
            }
        }
        if (mergeable(rift)) {
            int range = Math.max(0, Math.min(16, config.riftMergeRange));
            for (int x = chunk.x - 1; x <= chunk.x + 1; x++) for (int z = chunk.z - 1; z <= chunk.z + 1; z++) {
                for (DetachedRiftBlockEntity other : rifts(world.getChunkSource().getChunkNow(x,z))) {
                    if (other == rift || !mergeable(other) || other.getBlockPos().distSqr(pos) > range * range) continue;
                    if (other.size > rift.size || (other.size == rift.size && other.getBlockPos().asLong() < pos.asLong())) continue;
                    if (rift.size < config.riftDevouringSize && other.size < config.riftDevouringSize) continue;
                    float combined = RiftRules.absorb(rift.size, other.size, config.riftMaximumSize);
                    other.unregister();
                    if (world.removeBlock(other.getBlockPos(), false)) {
                        rift.size = combined;
                        rift.setDestination(new UnstableTarget());
                        rift.syncRift();
                    }
                    return; // At most one merge per update.
                }
            }
        }
        if (rift.size < config.riftDevouringSize) return;
        int radius = Math.max(1, Math.min(12, (int)(rift.size / Math.max(1, config.riftDevouringSize)) + 1));
        int budget = Math.max(0, Math.min(32, config.riftBlocksPerSecond));
        int count = Math.min(budget, Math.max(1, radius / 2));
        for (int i = 0; i < count * 6 && count > 0; i++) {
            BlockPos target = pos.offset(world.random.nextInt(radius * 2 + 1) - radius,
                    world.random.nextInt(radius * 2 + 1) - radius, world.random.nextInt(radius * 2 + 1) - radius);
            if (target.distSqr(pos) > radius * radius || !world.isInWorldBounds(target) || !world.hasChunkAt(target)) continue;
            BlockState state = world.getBlockState(target);
            // Preserve containers, machines, rift cores, bedrock and other unbreakable blocks.
            if (state.isAir() || state.hasBlockEntity() || state.is(PROTECTED)
                    || state.getBlock() instanceof DoorBlock || state.getBlock() instanceof TrapDoorBlock || !state.getFluidState().isEmpty()
                    || state.getDestroySpeed(world, target) < 0) continue;
            if (world.destroyBlock(target, false)) {
                rift.size = RiftRules.absorb(rift.size, config.riftBlockEnergy, config.riftMaximumSize);
                count--;
            }
        }
        if (config.riftPullEntities && rift.size >= config.riftCriticalSize) {
            Vec3 center = Vec3.atCenterOf(pos);
            for (Entity entity : world.getEntities((Entity)null, new AABB(pos).inflate(radius), e -> !e.isSpectator())) {
                if (entity instanceof Player player && player.getAbilities().instabuild) continue;
                Vec3 delta = center.subtract(entity.position());
                if (delta.lengthSqr() > radius * radius || delta.lengthSqr() < 0.25) continue;
                entity.push(delta.normalize().x * .2, delta.normalize().y * .2, delta.normalize().z * .2);
                entity.hurtMarked = true;
            }
        }
    }

    public static DetachedRiftBlockEntity create(ServerLevel world, BlockPos pos) {
        return create(world, pos, false);
    }

    /** Only a deliberate Thread Ripper escape can replace snow or grass. */
    public static DetachedRiftBlockEntity createForEscape(ServerLevel world, BlockPos pos) {
        return create(world, pos, true);
    }

    private static DetachedRiftBlockEntity create(ServerLevel world, BlockPos pos, boolean escape) {
        if (!world.isInWorldBounds(pos) || !world.hasChunkAt(pos) || !world.getWorldBorder().isWithinBounds(pos)) return null;
        BlockState state = world.getBlockState(pos);
        if (!state.isAir() && !(escape && (state.is(Blocks.SNOW) || state.is(Blocks.GRASS)
                || state.is(Blocks.TALL_GRASS)))) return null;
        if (!state.getFluidState().isEmpty()) return null;
        if (!world.setBlockAndUpdate(pos, ModBlocks.DETACHED_RIFT.get().defaultBlockState())) return null;
        if (!(world.getBlockEntity(pos) instanceof DetachedRiftBlockEntity rift)) return null;
        rift.setDestination(new UnstableTarget());
        rift.register();
        rift.size = 8;
        rift.syncRift();
        return rift;
    }
}
