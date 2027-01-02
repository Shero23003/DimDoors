package org.dimdev.dimdoors.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import org.dimdev.dimdoors.DimensionalDoors;
import org.dimdev.dimdoors.item.ArmorWeaving;
import org.dimdev.dimdoors.particle.client.RiftParticleOptions;

/** Local-only, short-lived white rift wisps emitted by each Reality Weave armor piece. */
@Environment(EnvType.CLIENT)
public final class RealityWeaveParticles {
    private static final EquipmentSlot[] SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };
    private static final RiftParticleOptions WISP = new RiftParticleOptions(1.0F, 32);

    private RealityWeaveParticles() {}

    public static void tick(LivingEntity entity) {
        if (!(entity.level() instanceof ClientLevel level) || !entity.isAlive() || entity.isInvisible()
                || entity.isSpectator() || Math.floorMod(entity.tickCount + entity.getId(), 5) != 0
                || !DimensionalDoors.getConfig().getGraphicsConfig().realityWeaveParticles) return;
        Entity camera = Minecraft.getInstance().getCameraEntity();
        if (camera == null || entity.distanceToSqr(camera) > 48.0 * 48.0) return;

        var random = level.getRandom();
        for (EquipmentSlot slot : SLOTS) {
            if (ArmorWeaving.enchantmentTier(entity.getItemBySlot(slot)) != 2) continue;
            double height = switch (slot) {
                case HEAD -> 0.88;
                case CHEST -> 0.67;
                case LEGS -> 0.38;
                case FEET -> 0.13;
                default -> 0.5;
            };
            double angle = random.nextDouble() * Math.PI * 2.0;
            double horizontal = Math.max(0.1, entity.getBbWidth() * 0.55);
            double dx = Math.cos(angle), dz = Math.sin(angle);
            double x = entity.getX() + dx * horizontal;
            double y = entity.getY() + entity.getBbHeight() * (height + (random.nextDouble() - 0.5) * 0.10);
            double z = entity.getZ() + dz * horizontal;
            // Slow outward drift and upward velocity give the existing rift sprite a smoke-like trail.
            level.addParticle(WISP, x, y, z, dx * 0.020, 0.045 + random.nextDouble() * 0.035, dz * 0.020);
        }
    }
}
