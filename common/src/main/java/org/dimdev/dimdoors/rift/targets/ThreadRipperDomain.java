package org.dimdev.dimdoors.rift.targets;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Rotations;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.dimdev.dimdoors.api.util.EntityUtils;
import org.dimdev.dimdoors.api.util.Location;
import org.dimdev.dimdoors.api.util.TeleportUtil;
import org.dimdev.dimdoors.pockets.PocketGenerator;
import org.dimdev.dimdoors.rift.registry.RiftRegistry;
import org.dimdev.dimdoors.world.ModDimensions;
import org.dimdev.dimdoors.world.level.registry.DimensionalRegistry;
import org.dimdev.dimdoors.world.pocket.VirtualLocation;
import org.dimdev.dimdoors.world.pocket.type.Pocket;
import org.dimdev.dimdoors.world.pocket.type.PrivatePocket;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** Thread Ripper guest visits use the wielder's domain, never the target's. */
public final class ThreadRipperDomain {
    private static final Logger LOGGER = LogManager.getLogger();
    private ThreadRipperDomain() {}

    @Nullable
    public static Entity send(Player caster, LivingEntity target, ServerLevel source) {
        if (target == caster || !target.isAlive() || target.isSpectator()
                || target.isPassenger() || target.isVehicle() || target.level() != source) return null;
        try {
            var registry = DimensionalRegistry.getRiftRegistry();
            var privateRegistry = DimensionalRegistry.getPrivateRegistry();
            UUID owner = caster.getUUID();
            UUID guest = target.getUUID();
            PrivatePocket pocket = privateRegistry.getPrivatePocket(owner);
            if (pocket == null) {
                VirtualLocation virtual = VirtualLocation.fromLocation(new Location(source, caster.blockPosition()));
                Pocket generated = PocketGenerator.generatePrivatePocketV2(
                        new VirtualLocation(virtual.getWorld(), virtual.getX(), virtual.getZ(), -1));
                if (!(generated instanceof PrivatePocket privatePocket)) return null;
                pocket = privatePocket;
                privateRegistry.setPrivatePocketID(owner, pocket);
            }
            // Do not overwrite an active guest's return or send a target already inside this domain.
            if (source.dimension().equals(pocket.getWorld()) && pocket.isInBounds(target.blockPosition())) return null;
            var previous = registry.getThreadRipperGuestReturn(guest);
            if (previous != null && ModDimensions.isPrivatePocketDimension(source)) {
                Pocket current = DimensionalRegistry.getPocketDirectory(source.dimension()).getPocketAt(target.blockPosition());
                if (current != null && current.getId() == previous.pocketId()) return null;
            }
            Location entrance = registry.getPrivatePocketEntrance(owner);
            if (entrance == null || !entrance.world.equals(pocket.getWorld()) || !pocket.isInBounds(entrance.pos))
                entrance = registry.getPocketEntrance(pocket);
            if (entrance == null || !entrance.world.equals(pocket.getWorld()) || !pocket.isInBounds(entrance.pos)) return null;
            ServerLevel destination = entrance.getWorld();
            if (destination == null) return null;
            Vec3 landing = safeLanding(destination, entrance.pos, target, pocket);
            if (landing == null) return null;
            Location origin = new Location(source, target.blockPosition());
            registry.setThreadRipperGuestReturn(guest, new RiftRegistry.ThreadRipperGuestReturn(pocket.getId(), origin));
            Entity moved;
            try {
                moved = move(target, destination, landing);
            } catch (RuntimeException ex) {
                // Retain the return record if the move may already have completed.
                LOGGER.error("Thread Ripper guest teleport failed", ex);
                return null;
            }
            if (moved == null || moved.level() != destination) {
                registry.setThreadRipperGuestReturn(guest, previous);
                return null;
            }
            return moved;
        } catch (RuntimeException ex) {
            LOGGER.error("Unable to send entity to Thread Ripper domain", ex);
            return null;
        }
    }

    /** Null means use the original private-pocket exit logic. */
    @Nullable
    public static Boolean tryReturn(Entity entity, Location exit) {
        if (exit == null || !ModDimensions.isPrivatePocketDimension(exit.getWorld())) return null;
        var registry = DimensionalRegistry.getRiftRegistry();
        UUID guest = entity.getUUID();
        var visit = registry.getThreadRipperGuestReturn(guest);
        if (visit == null) return null;
        Pocket pocket = DimensionalRegistry.getPocketDirectory(exit.world).getPocketAt(exit.pos);
        if (pocket == null || pocket.getId() != visit.pocketId()) return null;
        try {
            Location origin = visit.origin();
            ServerLevel destination = origin.getWorld();
            if (destination != null) {
                Pocket sourcePocket = ModDimensions.isPocketDimension(destination)
                        ? DimensionalRegistry.getPocketDirectory(origin.world).getPocketAt(origin.pos) : null;
                Vec3 landing = safeLanding(destination, origin.pos, entity, sourcePocket);
                if (landing != null && !entity.isPassenger() && !entity.isVehicle()) {
                    Entity moved = move(entity, destination, landing);
                    if (moved != null && moved.level() == destination) {
                        registry.setThreadRipperGuestReturn(guest, null);
                        return true;
                    }
                }
            }
        } catch (RuntimeException ex) {
            LOGGER.error("Unable to return Thread Ripper guest", ex);
        }
        EntityUtils.chat(entity, Component.translatable("item.dimdoors.thread_ripper.return_failed"), true);
        return false;
    }

    @Nullable
    private static Vec3 safeLanding(ServerLevel world, BlockPos origin, Entity entity, @Nullable Pocket pocket) {
        for (int radius = 0; radius <= 4; radius++) {
            for (int dy : new int[]{0, 1, -1, 2, -2}) {
                for (int dx = -radius; dx <= radius; dx++) for (int dz = -radius; dz <= radius; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                    BlockPos pos = origin.offset(dx, dy, dz);
                    if (!world.isInWorldBounds(pos) || !world.getWorldBorder().isWithinBounds(pos)
                            || (pocket != null && !pocket.isInBounds(pos))) continue;
                    if (!world.getBlockState(pos).isAir() || !world.getFluidState(pos).isEmpty()
                            || !world.getBlockState(pos.below()).isFaceSturdy(world, pos.below(), Direction.UP)
                            || !world.getFluidState(pos.below()).isEmpty()) continue;
                    Vec3 landing = Vec3.atBottomCenterOf(pos);
                    if (world.noCollision(entity, entity.getBoundingBox().move(landing.subtract(entity.position()))))
                        return landing;
                }
            }
        }
        return null;
    }

    @Nullable
    private static Entity move(Entity entity, ServerLevel world, Vec3 pos) {
        Entity moved = TeleportUtil.teleport(entity, world, pos,
                new Rotations(entity.getXRot(), entity.getYRot(), 0), Vec3.ZERO);
        if (moved != null) moved.fallDistance = 0;
        return moved;
    }
}
