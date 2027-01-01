package org.dimdev.dimdoors.block.entity;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Rotations;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.dimdev.dimdoors.DimensionalDoors;
import org.dimdev.dimdoors.api.util.Location;
import org.dimdev.dimdoors.api.util.TeleportUtil;
import org.dimdev.dimdoors.block.DetachedRiftBlock;
import org.dimdev.dimdoors.client.RiftCurves;
import org.dimdev.dimdoors.world.decay.Decay;
import org.dimdev.dimdoors.world.ModDimensions;
import org.dimdev.dimdoors.rift.targets.VirtualTarget;
import org.dimdev.dimdoors.rift.targets.UnstableTarget;
import org.dimdev.dimdoors.world.decay.DecaySource;

import java.util.List;

public class DetachedRiftBlockEntity extends RiftBlockEntity<DetachedRiftBlock> {

	private static final int UPDATE_PERIOD = 200; //10 seconds

	private static final RandomSource random = RandomSource.create();

	public int spawnedEndermanId = 0;
	public float riftYaw;
	public int curveID = 0;

    private BlockPos mergePartner;
    private BlockPos mergeMidpoint;
    private long mergeFinishTick;
    private boolean mergeLeader;

    public boolean hasPendingMerge() { return mergePartner != null && mergeMidpoint != null; }
    public BlockPos getMergePartner() { return mergePartner; }
    public BlockPos getMergeMidpoint() { return mergeMidpoint; }
    public long getMergeFinishTick() { return mergeFinishTick; }
    public boolean isMergeLeader() { return mergeLeader; }

    public void beginPendingMerge(BlockPos partner, BlockPos midpoint, long finishTick, boolean leader) {
        mergePartner = partner;
        mergeMidpoint = midpoint;
        mergeFinishTick = finishTick;
        mergeLeader = leader;
        syncRift();
    }

    public void clearPendingMerge() {
        mergePartner = null;
        mergeMidpoint = null;
        mergeFinishTick = 0;
        mergeLeader = false;
        syncRift();
    }

	private boolean unregisterDisabled = false;

	@Environment(EnvType.CLIENT)
	public double renderAngle;

	public DetachedRiftBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlockEntityTypes.DETACHED_RIFT.get(), pos, state);
		this.curveID = (int) (Math.random()* RiftCurves.CURVES.size());
		this.riftYaw = random.nextInt(360);
	}

	@Override
	protected Class<DetachedRiftBlock> blockClass() {
		return DetachedRiftBlock.class;
	}

	/**
	 * Checks the blocks around the location of the floating rift and applies the decay
	 */
	public void applySpreadDecay(ServerLevel world, BlockPos pos) {
		float chance = size/100f;
		if ((random.nextFloat()) <= chance) {
			BlockPos selected = BlockPos.randomInCube(world.getRandom(), 1, pos, (int) (chance)).iterator().next();
			Decay.decayBlock(world, selected, world.getBlockState(selected), DecaySource.RIFT);
		}
	}

	public void setClosing(boolean closing) {
		this.closing = closing;
		syncRift();
	}

	public void setStabilized(boolean stabilized) {
		this.stabilized = stabilized;
		syncRift();
	}

	public int getCurveID() {
		return this.curveID;
	}

	@Override
	public CompoundTag serialize(CompoundTag nbt) {
		super.serialize(nbt);
		nbt.putInt("spawnedEnderManId", this.spawnedEndermanId);
		nbt.putInt("curveID", this.curveID);
        if (hasPendingMerge()) {
            nbt.putLong("mergePartner", mergePartner.asLong());
            nbt.putLong("mergeMidpoint", mergeMidpoint.asLong());
            nbt.putLong("mergeFinishTick", mergeFinishTick);
            nbt.putBoolean("mergeLeader", mergeLeader);
        }
		return nbt;
	}

	@Override
	public void deserialize(CompoundTag nbt) {
		super.deserialize(nbt);
		this.spawnedEndermanId = nbt.getInt("spawnedEnderManId");
		this.curveID = nbt.getInt("curveID");
        mergePartner = nbt.contains("mergePartner") ? BlockPos.of(nbt.getLong("mergePartner")) : null;
        mergeMidpoint = nbt.contains("mergeMidpoint") ? BlockPos.of(nbt.getLong("mergeMidpoint")) : null;
        mergeFinishTick = nbt.getLong("mergeFinishTick");
        mergeLeader = nbt.getBoolean("mergeLeader");
	}

	@Override
	public boolean isDetached() {
		return true;
	}

	@Override
	public void unregister() {
		if (!this.unregisterDisabled) {
			super.unregister();
		}
	}

	@Override
	public boolean receiveEntity(Entity entity, Vec3 relativePos, Rotations relativeAngle, Vec3 velocity, Location location) {
		if (this.level instanceof ServerLevel)
			TeleportUtil.teleport(entity, this.level, this.worldPosition, relativeAngle, velocity);
		return true;
	}

	public void setUnregisterDisabled(boolean unregisterDisabled) {
		this.unregisterDisabled = unregisterDisabled;
	}

	@Override
	public boolean isLocked() {
		return false;
	}

	@Override
	public void setLocked(boolean locked) {
		// NO-OP
	}
	@Override
	public CompoundTag getUpdateTag() {
		CompoundTag tag = this.saveWithoutMetadata();
		tag.putFloat("size", this.size);
		tag.putInt("curveID", this.curveID);
		return tag;

	}

	@Override
	protected void onClose(Level level, BlockPos pos) {
		level.removeBlock(pos, false);
	}

	@Override
	protected void onUpdate(Level level, BlockPos pos) {
		if(level.isClientSide) return;

		if(level.getEntity(spawnedEndermanId) instanceof EnderMan) {
			return;
		}

		if (random.nextFloat() < DimensionalDoors.getConfig().getGeneralConfig().endermanSpawnChance) {
			if (updateNearestRift()) {
				List<EnderMan> list = level.getEntitiesOfClass(EnderMan.class, new AABB(pos.getX() - 9, pos.getY() - 3, pos.getZ() - 9, pos.getX() + 9, pos.getY() + 3, pos.getZ() + 9));

				if (list.isEmpty()) {
					EnderMan enderman = EntityType.ENDERMAN.spawn(
							(ServerLevel) level,
							pos,
							MobSpawnType.STRUCTURE);
					enderman.absMoveTo(pos.getX() + 0.5, pos.getY() - 1, pos.getZ() + 0.5, 5, 6);

					if (random.nextDouble() < DimensionalDoors.getConfig().getGeneralConfig().endermanAggressiveChance) {
						Player player = level.getNearestPlayer(enderman, 50);
						if (player != null) {
							enderman.setTarget(player);
						}
					}
				}
			}
		}
	}

    /** Keep the rendered size and state in sync as a rift grows or shrinks. */
    public void syncRift() {
        this.setChanged();
        if (level instanceof ServerLevel server)
            server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }

    @Override
    public void tick(Level level, BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel server && hasPendingMerge()) {
            RiftGrowth.tickPendingMerge(server, this);
            return;
        }
        super.tick(level, pos, state);
        if (level instanceof ServerLevel server && !isRemoved() && server.getGameTime() % 20 == 0)
            syncRift();
    }

    @Override
    public void onGrowth(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel server) || isRemoved()) return;
        var config = DimensionalDoors.getConfig().getGeneralConfig();
        // One gradual, diminishing growth step per tick. Existing config values remain multipliers.
        double rate = Double.isFinite(config.riftGrowthSpeed) ? Math.max(0, config.riftGrowthSpeed) : 0;
        // Unlinked / unstable rifts grow three times as fast in Hardcore Limbo.
        // Preserve the server's global growth cap and the normal behavior elsewhere.
        if (ModDimensions.isLimboDimension(server) && DimensionalDoors.getConfig().getLimboConfig().hardcoreLimbo
                && (getDestination() == VirtualTarget.NoneTarget.INSTANCE || getDestination() instanceof UnstableTarget)) {
            rate *= 3.0;
        }
        double cap = RiftGrowth.maximumSize(config.riftMaximumSize);
        if (!Float.isFinite(size) || size < 0) size = 0;
        size = (float)Math.min(cap, size + rate * 0.5 / (size + 1));

        // Keep the vanilla decay mechanic, independently of the new block consumption.
        if (config.enableRiftDecay) applySpreadDecay(server, pos);
        if (config.riftsAffectPocketDimensions || !ModDimensions.isPocketDimension(server))
            RiftGrowth.tick(server, this);
    }
}
