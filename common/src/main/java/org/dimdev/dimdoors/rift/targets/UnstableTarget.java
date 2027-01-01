package org.dimdev.dimdoors.rift.targets;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Rotations;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.dimdev.dimdoors.DimensionalDoors;
import org.dimdev.dimdoors.api.rift.target.EntityTarget;
import org.dimdev.dimdoors.api.util.EntityUtils;
import org.dimdev.dimdoors.api.util.Location;
import org.dimdev.dimdoors.api.util.TeleportUtil;
import org.dimdev.dimdoors.world.ModDimensions;
import org.jetbrains.annotations.Nullable;

/** Unstable tears roll a fresh dimension and landing on every crossing. */
public class UnstableTarget extends VirtualTarget implements EntityTarget {
    public static final UnstableTarget INSTANCE = new UnstableTarget();
    private static final int MAX_CHUNK_ATTEMPTS = 8;
    private static final int COLUMNS_PER_CHUNK = 16;
    private static final int WORLD_LIMIT = 29_999_980;

    @Override
    public VirtualTargetType<? extends VirtualTarget> getType() {
        return VirtualTargetType.UNSTABLE.get();
    }

    @Override
    public VirtualTarget copy() {
        return new UnstableTarget();
    }

    static ResourceKey<Level> dimensionForRoll(int roll) {
        if (roll < 40) return Level.OVERWORLD;
        if (roll < 70) return Level.NETHER;
        if (roll < 85) return Level.END;
        return ModDimensions.LIMBO;
    }

    @Override
    public boolean receiveEntity(Entity entity, Vec3 relativePos, Rotations relativeAngle, Vec3 relativeVelocity, Location location) {
        if (!(entity.level() instanceof ServerLevel source)) return false;
        // Roll once. Failed landing searches must never alter the dimension odds.
        ResourceKey<Level> dimension = dimensionForRoll(source.random.nextInt(100));
        ServerLevel destination = source.getServer().getLevel(dimension);
        if (destination != null) {
            int configured = DimensionalDoors.getConfig().getGeneralConfig().unstableRiftSearchRadius;
            int radius = Math.max(16, Math.min(100_000, configured));
            double scale = source.dimensionType().coordinateScale() / destination.dimensionType().coordinateScale();
            Vec3 landing = findLanding(destination, entity, entity.getX() * scale, entity.getZ() * scale, radius, source.random);
            if (landing != null) {
                Entity moved = TeleportUtil.teleport(entity, destination, landing, relativeAngle, Vec3.ZERO);
                if (moved != null) {
                    moved.fallDistance = 0;
                    return true;
                }
            }
        }
        EntityUtils.chat(entity, Component.translatable("rifts.destinations.unstable.no_safe_destination"), true);
        return false;
    }

    @Nullable
    private static Vec3 findLanding(ServerLevel world, Entity entity, double centerX, double centerZ,
                                    int radius, RandomSource random) {
        WorldBorder border = world.getWorldBorder();
        int lowX = (int)Math.max(-WORLD_LIMIT, Math.ceil(Math.max(border.getMinX() + 2, centerX - radius)));
        int highX = (int)Math.min(WORLD_LIMIT, Math.floor(Math.min(border.getMaxX() - 2, centerX + radius)));
        int lowZ = (int)Math.max(-WORLD_LIMIT, Math.ceil(Math.max(border.getMinZ() + 2, centerZ - radius)));
        int highZ = (int)Math.min(WORLD_LIMIT, Math.floor(Math.min(border.getMaxZ() - 2, centerZ + radius)));
        if (lowX > highX || lowZ > highZ) return null;
        long radiusSqr = (long)radius * radius;

        for (int attempt = 0; attempt < MAX_CHUNK_ATTEMPTS; attempt++) {
            int minX = lowX, maxX = highX, minZ = lowZ, maxZ = highZ;
            // The End has a large void ring surrounding its central island. If it
            // lies inside the search radius, sample that island on two attempts.
            if (world.dimension().equals(Level.END) && (attempt == 2 || attempt == 5)
                    && lowX <= 64 && highX >= -64 && lowZ <= 64 && highZ >= -64) {
                minX = Math.max(lowX, -64); maxX = Math.min(highX, 64);
                minZ = Math.max(lowZ, -64); maxZ = Math.min(highZ, 64);
            }
            int x = minX + random.nextInt(maxX - minX + 1);
            int z = minZ + random.nextInt(maxZ - minZ + 1);
            int chunkX = x >> 4, chunkZ = z >> 4;
            // Load/generate at most eight candidate chunks rather than generating
            // a large region. Sample multiple columns per candidate chunk.
            world.getChunk(chunkX, chunkZ);
            int fromX = Math.max(minX, chunkX << 4), toX = Math.min(maxX, (chunkX << 4) + 15);
            int fromZ = Math.max(minZ, chunkZ << 4), toZ = Math.min(maxZ, (chunkZ << 4) + 15);
            for (int column = 0; column < COLUMNS_PER_CHUNK; column++) {
                int bx = column == 0 ? x : fromX + random.nextInt(toX - fromX + 1);
                int bz = column == 0 ? z : fromZ + random.nextInt(toZ - fromZ + 1);
                double dx = bx + 0.5 - centerX, dz = bz + 0.5 - centerZ;
                double distanceSqr = dx * dx + dz * dz;
                if (distanceSqr > radiusSqr || distanceSqr < 16 * 16) continue;
                BlockPos position = new BlockPos(bx, 0, bz);
                Vec3 landing = world.dimension().equals(Level.NETHER)
                        ? netherLanding(world, entity, position, random)
                        : safeLanding(world, entity, world.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, position));
                if (landing != null) return landing;
            }
        }
        return null;
    }

    @Nullable
    private static Vec3 netherLanding(ServerLevel world, Entity entity, BlockPos column, RandomSource random) {
        // Do not use the ceiling heightmap: it would send arrivals to the Nether roof.
        int minY = world.getMinBuildHeight() + 1;
        int maxY = Math.min(world.getMaxBuildHeight() - 2,
                world.getMinBuildHeight() + world.dimensionType().logicalHeight() - 2);
        if (minY > maxY) return null;
        int height = maxY - minY + 1;
        int start = random.nextInt(height);
        for (int offset = 0; offset < height; offset++) {
            BlockPos pos = column.atY(minY + (start + offset) % height);
            if (world.getBlockState(pos.below()).is(Blocks.BEDROCK)) continue;
            Vec3 landing = safeLanding(world, entity, pos);
            if (landing != null) return landing;
        }
        return null;
    }

    @Nullable
    private static Vec3 safeLanding(ServerLevel world, Entity entity, BlockPos pos) {
        if (!world.isInWorldBounds(pos) || !world.isInWorldBounds(pos.above())
                || !world.isInWorldBounds(pos.below()) || !world.getWorldBorder().isWithinBounds(pos)
                || !world.getBlockState(pos).isAir() || !world.getBlockState(pos.above()).isAir()) return null;
        BlockPos below = pos.below();
        BlockState floor = world.getBlockState(below);
        if (!floor.isFaceSturdy(world, below, Direction.UP) || !floor.getFluidState().isEmpty()
                || floor.is(Blocks.MAGMA_BLOCK) || floor.is(Blocks.CACTUS) || floor.is(Blocks.CAMPFIRE)
                || floor.is(Blocks.SOUL_CAMPFIRE) || floor.is(Blocks.POWDER_SNOW)) return null;
        Vec3 landing = Vec3.atBottomCenterOf(pos);
        var box = entity.getBoundingBox().move(landing.subtract(entity.position()));
        if (!world.noCollision(entity, box) || world.containsAnyLiquid(box)) return null;
        return landing;
    }
}
