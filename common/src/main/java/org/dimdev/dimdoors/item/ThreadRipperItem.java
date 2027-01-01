package org.dimdev.dimdoors.item;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.dimdev.dimdoors.DimensionalDoors;
import org.dimdev.dimdoors.block.DimensionalPortalBlock;
import org.dimdev.dimdoors.block.entity.DetachedRiftBlockEntity;
import org.dimdev.dimdoors.block.entity.RiftCatastrophes;
import org.dimdev.dimdoors.client.ToolTipHelper;
import org.dimdev.dimdoors.particle.client.RiftParticleOptions;
import org.dimdev.dimdoors.rift.targets.PrivatePocketTarget;
import org.dimdev.dimdoors.rift.targets.ThreadRipperDomain;
import org.dimdev.dimdoors.rift.targets.UnstableTarget;
import org.dimdev.dimdoors.world.ModDimensions;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.Map;
import java.util.WeakHashMap;

public class ThreadRipperItem extends SwordItem {
    public static final String ID = "thread_ripper";
    // Guest casts have their own server-side cooldown so the caster can follow
    // through a self-escape immediately, without enabling repeated guest spam.
    private static final Map<Player, Long> GUEST_CAST_TICKS = new WeakHashMap<>();

    public ThreadRipperItem(Item.Properties settings) {
        super(Tiers.DIAMOND, 4, -2.4F, settings);
    }

    @Environment(EnvType.CLIENT)
    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> list, TooltipFlag flag) {
        ToolTipHelper.processTranslation(list, this.getDescriptionId() + ".info");
    }

    @Override
    public boolean isFoil(ItemStack stack) { return true; }

    @Override
    public boolean isValidRepairItem(ItemStack stack, ItemStack repair) {
        return Objects.equals(ModItems.STABLE_FABRIC.get(), repair.getItem());
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level world, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.getCooldowns().isOnCooldown(this)) return InteractionResultHolder.fail(stack);
        if (world.isClientSide) return InteractionResultHolder.success(stack);
        if (!(world instanceof ServerLevel server)) return InteractionResultHolder.fail(stack);

        // Both targets are raycast server-side. Solid blocks stop combat teleportation.
        BlockHitResult blockHit = RaycastHelper.findDetachRift(player, RaycastHelper.DETACH);
        HitResult entityHit = RaycastHelper.raycast(player, 16, 1f, e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator());
        boolean riftHit = RaycastHelper.hitsDetachedRift(blockHit, world);
        boolean livingHit = entityHit instanceof EntityHitResult
                && (blockHit.getType() == HitResult.Type.MISS
                || entityHit.getLocation().distanceToSqr(player.getEyePosition()) < blockHit.getLocation().distanceToSqr(player.getEyePosition()));
        Vec3 before = player.position();
        boolean success = false;
        int wear = 1;

        if (livingHit) {
            LivingEntity target = (LivingEntity)((EntityHitResult)entityHit).getEntity();
            return new InteractionResultHolder<>(interactLivingEntity(stack, player, target, hand), stack);
        } else if (riftHit && world.getBlockEntity(blockHit.getBlockPos()) instanceof DetachedRiftBlockEntity rift) {
            // Open a walk-through portal, like the original Rift Blade; never seal it.
            if (rift.closing || player.isShiftKeyDown()) return InteractionResultHolder.fail(stack);
            var facing = blockHit.getDirection().getOpposite();
            if (!facing.getAxis().isHorizontal()) facing = player.getDirection().getOpposite();
            success = DimensionalPortalBlock.openRift(server, blockHit.getBlockPos(), rift, facing);
        } else if (player.isShiftKeyDown()) {
            if (ModDimensions.isPrivatePocketDimension(world)) {
                player.displayClientMessage(Component.translatable("item.dimdoors.thread_ripper.in_pocket"), true);
                return InteractionResultHolder.fail(stack);
            }
            // Use the mod's existing private pocket generator and return registry.
            DetachedRiftBlockEntity rift = createEscapeAnchor(server, player);
            if (rift == null) {
                player.displayClientMessage(Component.translatable("item.dimdoors.thread_ripper.no_space"), true);
                return InteractionResultHolder.fail(stack);
            }
            rift.escapeAnchor = true;
            rift.setDestination(PrivatePocketTarget.INSTANCE);
            success = rift.teleport(player);
            // A transfer that changed the player's dimension has already succeeded.
            if (!success && player.level() != server && ModDimensions.isPrivatePocketDimension(player.level())) success = true;
            if (success) {
                // The tear itself never grants anyone access to this player's pocket.
                rift.setDestination(new UnstableTarget());
                rift.size = 15;
                rift.syncRift();
                wear = 5;
            } else {
                rift.unregister();
                server.removeBlock(rift.getBlockPos(), false);
            }
        }

        if (!success) {
            player.displayClientMessage(Component.translatable("item.dimdoors.thread_ripper.rift_miss"), true);
            return InteractionResultHolder.fail(stack);
        }
        finishUse(server, player, player, before, stack, hand, wear, true);
        return InteractionResultHolder.success(stack);
    }

    @Nullable
    private static DetachedRiftBlockEntity createEscapeAnchor(ServerLevel world, Player player) {
        BlockPos origin = player.blockPosition();
        DetachedRiftBlockEntity rift = RiftCatastrophes.create(world, origin);
        if (rift != null) return rift;

        // Preserve snow, flowers, grass and other replaceable/non-colliding blocks.
        // A block-based rift needs its own air block, so look straight up first.
        for (int dy = 1; dy <= 3; dy++) {
            BlockPos pos = origin.above(dy);
            if (!world.isInWorldBounds(pos) || !world.hasChunkAt(pos)
                    || !world.getWorldBorder().isWithinBounds(pos)) break;
            BlockState below = world.getBlockState(pos.below());
            if (!below.getFluidState().isEmpty()) break;
            // The first step may be above a slab or snow the player is standing on.
            // Further steps may pass only through replaceable or non-colliding space.
            if (dy > 1 && !below.canBeReplaced() && !below.is(Blocks.SNOW)
                    && !below.getCollisionShape(world, pos.below()).isEmpty()) break;
            BlockState state = world.getBlockState(pos);
            if (!state.getFluidState().isEmpty()) break;
            if (!state.isAir()) {
                if (state.canBeReplaced() || state.is(Blocks.SNOW)
                        || state.getCollisionShape(world, pos).isEmpty()) continue;
                break;
            }
            Vec3 landing = Vec3.atBottomCenterOf(pos);
            if (!world.noCollision(player, player.getBoundingBox().move(landing.subtract(player.position())))) continue;
            rift = RiftCatastrophes.create(world, pos);
            if (rift != null) return rift;
        }

        // Only use a nearby column if the original column has no safe open space.
        for (int radius = 1; radius <= 3; radius++) {
            for (int dy : new int[]{0, 1, -1, 2}) {
                for (int dx = -radius; dx <= radius; dx++) for (int dz = -radius; dz <= radius; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                    BlockPos pos = origin.offset(dx, dy, dz);
                    if (pos.equals(origin) || !world.isInWorldBounds(pos) || !world.hasChunkAt(pos)
                            || !world.getWorldBorder().isWithinBounds(pos) || !world.getBlockState(pos).isAir()
                            || !world.getFluidState(pos).isEmpty() || !world.getFluidState(pos.below()).isEmpty()) continue;
                    Vec3 landing = Vec3.atBottomCenterOf(pos);
                    if (!world.noCollision(player, player.getBoundingBox().move(landing.subtract(player.position())))) continue;
                    if (!world.getBlockState(pos.below()).isFaceSturdy(world, pos.below(), net.minecraft.core.Direction.UP)) continue;
                    rift = RiftCatastrophes.create(world, pos);
                    if (rift != null) return rift;
                }
            }
        }
        return null;
    }

    // Minecraft dispatches a direct mob interaction separately from Item.use (air use).
    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (player.getCooldowns().isOnCooldown(this) || !target.isAlive() || target.isSpectator() || target == player)
            return InteractionResult.FAIL;
        if (player.level().isClientSide) return InteractionResult.SUCCESS;
        if (!(player.level() instanceof ServerLevel server) || target.level() != server
                || player.distanceToSqr(target) > 16 * 16 || !player.hasLineOfSight(target))
            return InteractionResult.FAIL;

        Entity moved = player;
        Vec3 before = player.position();
        int wear = 1;
        boolean guestCast = player.isShiftKeyDown();
        if (guestCast) {
            long tick = server.getServer().getTickCount();
            Long lastCast = GUEST_CAST_TICKS.get(player);
            int cooldown = Math.max(0, DimensionalDoors.getConfig().getGeneralConfig().threadRipperCooldown);
            if (lastCast != null && tick - lastCast < cooldown) return InteractionResult.FAIL;
            before = target.position();
            moved = ThreadRipperDomain.send(player, target, server);
            if (moved == null) {
                player.displayClientMessage(Component.translatable("item.dimdoors.thread_ripper.domain_failed"), true);
                return InteractionResult.FAIL;
            }
            GUEST_CAST_TICKS.put(player, tick);
            wear = 5;
        } else if (!teleportBehind(server, player, target)) {
            return InteractionResult.FAIL;
        }
        finishUse(server, player, moved, before, stack, hand, wear, !guestCast);
        return InteractionResult.CONSUME;
    }

    private void finishUse(ServerLevel server, Player player, Entity moved, Vec3 before,
                           ItemStack stack, InteractionHand hand, int wear, boolean applyCooldown) {
        server.sendParticles(new RiftParticleOptions(1f, 24), before.x, before.y + 1, before.z, 24, .35, .6, .35, .08);
        if (moved.level() instanceof ServerLevel arrival)
            arrival.sendParticles(new RiftParticleOptions(1f, 24), moved.getX(), moved.getY() + 1, moved.getZ(), 24, .35, .6, .35, .08);
        moved.level().playSound(null, moved.blockPosition(), SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.PLAYERS, 1f, 1f);
        if (applyCooldown) player.getCooldowns().addCooldown(this, Math.max(0, DimensionalDoors.getConfig().getGeneralConfig().threadRipperCooldown));
        stack.hurtAndBreak(wear, player, a -> a.broadcastBreakEvent(hand));
    }

    private static boolean teleportBehind(ServerLevel world, Player player, LivingEntity target) {
        // Always use the target's backward direction, never the player's approach direction.
        Vec3 direction = Vec3.directionFromRotation(0, target.getYRot()).scale(-1);
        double separation = Math.max(1.5, target.getBbWidth() / 2 + player.getBbWidth() / 2 + .5);
        Vec3 base = target.position().add(direction.scale(separation));
        for (int dy : new int[]{0, 1, -1, 2, -2}) {
            Vec3 dest = base.add(0,dy,0);
            BlockPos pos = BlockPos.containing(dest);
            if (!world.isInWorldBounds(pos) || !world.hasChunkAt(pos) || !world.getWorldBorder().isWithinBounds(pos)
                    || !world.getBlockState(pos.below()).isFaceSturdy(world, pos.below(), net.minecraft.core.Direction.UP)
                    || !world.getFluidState(pos).isEmpty()) continue;
            if (!world.noCollision(player, player.getBoundingBox().move(dest.subtract(player.position())))) continue;
            player.teleportTo(dest.x, dest.y, dest.z);
            Vec3 face = target.position().subtract(dest);
            player.setYRot((float)Math.toDegrees(Math.atan2(-face.x, face.z)));
            player.fallDistance = 0;
            return true;
        }
        player.displayClientMessage(Component.translatable("item.dimdoors.thread_ripper.no_space"), true);
        return false;
    }
}
