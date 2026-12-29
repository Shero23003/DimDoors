package org.dimdev.dimdoors.rift.targets;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Rotations;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.dimdev.dimdoors.api.rift.target.EntityTarget;
import org.dimdev.dimdoors.api.util.Location;
import org.dimdev.dimdoors.api.util.TeleportUtil;

/** Unstable tears have no fixed link and cannot reveal a player's private pocket. */
public class UnstableTarget extends VirtualTarget implements EntityTarget {
    public static final UnstableTarget INSTANCE = new UnstableTarget();

    @Override
    public VirtualTargetType<? extends VirtualTarget> getType() {
        return VirtualTargetType.UNSTABLE.get();
    }

    @Override
    public VirtualTarget copy() {
        return new UnstableTarget();
    }

    @Override
    public boolean receiveEntity(Entity entity, Vec3 relativePos, Rotations relativeAngle, Vec3 relativeVelocity, Location location) {
        if (!(entity.level() instanceof ServerLevel world)) return false;
        // Keep the upstream risk of Limbo, otherwise choose safe random terrain.
        if (world.random.nextBoolean())
            return LimboTarget.INSTANCE.receiveEntity(entity, relativePos, relativeAngle, relativeVelocity, location);
        BlockPos origin = entity.blockPosition();
        for (int attempt = 0; attempt < 32; attempt++) {
            int dx = world.random.nextInt(129) - 64;
            int dz = world.random.nextInt(129) - 64;
            if (dx * dx + dz * dz < 16 * 16) continue;
            BlockPos column = origin.offset(dx, 0, dz);
            if (!world.hasChunkAt(column) || !world.getWorldBorder().isWithinBounds(column)) continue;
            BlockPos dest = world.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
            if (!world.isInWorldBounds(dest) || !world.getFluidState(dest).isEmpty()
                    || !world.getFluidState(dest.below()).isEmpty()) continue;
            Vec3 target = Vec3.atBottomCenterOf(dest);
            if (!world.noCollision(entity, entity.getBoundingBox().move(target.subtract(entity.position())))) continue;
            TeleportUtil.teleport(entity, world, target, relativeAngle, Vec3.ZERO);
            return true;
        }
        return LimboTarget.INSTANCE.receiveEntity(entity, relativePos, relativeAngle, relativeVelocity, location);
    }
}
