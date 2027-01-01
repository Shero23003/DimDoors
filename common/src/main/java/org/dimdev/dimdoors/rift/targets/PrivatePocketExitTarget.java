package org.dimdev.dimdoors.rift.targets;

import net.minecraft.core.Rotations;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.dimdev.dimdoors.api.rift.target.EntityTarget;
import org.dimdev.dimdoors.api.util.EntityUtils;
import org.dimdev.dimdoors.api.util.Location;
import org.dimdev.dimdoors.api.util.RGBA;
import org.dimdev.dimdoors.block.entity.RiftBlockEntity;
import org.dimdev.dimdoors.world.ModDimensions;
import org.dimdev.dimdoors.world.level.registry.DimensionalRegistry;
import org.dimdev.dimdoors.world.pocket.PocketDirectory;
import org.dimdev.dimdoors.world.pocket.type.Pocket;

import java.util.UUID;

public class PrivatePocketExitTarget extends VirtualTarget implements EntityTarget {
	public static final PrivatePocketExitTarget INSTANCE = new PrivatePocketExitTarget();
	public static final RGBA COLOR = new RGBA(0, 1, 0, 1);

	private PrivatePocketExitTarget() {
	}

	@Override
	public boolean receiveEntity(Entity entity, Vec3 relativePos, Rotations relativeAngle, Vec3 relativeVelocity, Location location) {
        Boolean guestReturn = ThreadRipperDomain.tryReturn(entity, this.location);
        if (guestReturn != null) return guestReturn;
		Location destLoc;
		// TODO: make this recursive
		UUID uuid = EntityUtils.getOwner(entity).getUUID();
		if (uuid != null) {
			destLoc = DimensionalRegistry.getRiftRegistry().getPrivatePocketExit(uuid);
			Pocket pocket = DimensionalRegistry.getPrivateRegistry().getPrivatePocket(uuid);
			if (ModDimensions.isPrivatePocketDimension(this.location.getWorld()) && pocket != null && DimensionalRegistry.getPocketDirectory(pocket.getWorld()).getPocketAt(this.location.pos).equals(pocket)) {
				DimensionalRegistry.getRiftRegistry().setLastPrivatePocketEntrance(uuid, this.location); // Remember which exit was used for next time the pocket is entered
			}
			if (destLoc == null || !(destLoc.getBlockEntity() instanceof RiftBlockEntity)) {
				if (destLoc == null) {
					EntityUtils.chat(entity, Component.translatable("rifts.destinations.private_pocket_exit.did_not_use_rift"));
				} else {
					EntityUtils.chat(entity, Component.translatable("rifts.destinations.private_pocket_exit.rift_has_closed"));
				}

				LimboTarget.INSTANCE.receiveEntity(entity, relativePos, relativeAngle, relativeVelocity, location);

				return false;
			} else {
				if (destLoc.getBlockEntity() instanceof RiftBlockEntity anchor && anchor.escapeAnchor) {
                    // If an untraversed portal is open at the return anchor, restore the
                    // detached tear before returning the owner to avoid immediate re-entry.
                    if (anchor instanceof org.dimdev.dimdoors.block.entity.EntranceRiftBlockEntity portal
                            && portal.getBlockState().is(org.dimdev.dimdoors.block.ModBlocks.DIMENSIONAL_PORTAL.get())) {
                        var restored = org.dimdev.dimdoors.block.DimensionalPortalBlock.closeToRift(destLoc.getWorld(), destLoc.pos, portal);
                        if (restored != null) anchor = restored;
                    }
                    anchor.escapeAnchor = false;
                    anchor.setChanged();
                    if (anchor instanceof org.dimdev.dimdoors.block.entity.DetachedRiftBlockEntity detached) detached.syncRift();
                }
                ((EntityTarget) destLoc.getBlockEntity()).receiveEntity(entity, relativePos, relativeAngle, relativeVelocity, location);
				return true;
			}
		} else {
			return false; // Non-player/owned entity tried to escape/leave private pocket
		}
	}

	@Override
	public void register() {
		super.register();
		PocketDirectory privatePocketRegistry = DimensionalRegistry.getPocketDirectory(this.location.world);
		Pocket pocket = privatePocketRegistry.getPocketAt(this.location.pos);
		DimensionalRegistry.getRiftRegistry().addPocketEntrance(pocket, this.location);
	}

	@Override
	public VirtualTargetType<? extends VirtualTarget> getType() {
		return VirtualTargetType.PRIVATE_POCKET_EXIT.get();
	}

	@Override
	public VirtualTarget copy() {
		return this;
	}
}
