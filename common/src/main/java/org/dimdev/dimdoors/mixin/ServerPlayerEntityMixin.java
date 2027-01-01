package org.dimdev.dimdoors.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Rotations;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.ServerRecipeBook;
import net.minecraft.stats.Stat;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.dimdev.dimdoors.api.util.TeleportUtil;
import org.dimdev.dimdoors.DimensionalDoors;
import org.dimdev.dimdoors.entity.limbo.HardcoreLimboPlayer;
import org.dimdev.dimdoors.world.HardcoreLimboRifts;
import org.dimdev.dimdoors.block.UnravelledFabricBlock;
import org.dimdev.dimdoors.criteria.ModCriteria;
import org.dimdev.dimdoors.entity.limbo.LimboEntranceSource;
import org.dimdev.dimdoors.entity.stat.ModStats;
import org.dimdev.dimdoors.mixin.accessor.EntityAccessor;
import org.dimdev.dimdoors.world.ModDimensions;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ServerPlayer.class, priority = 900)
public abstract class ServerPlayerEntityMixin extends PlayerEntityMixin implements HardcoreLimboPlayer {
	@Shadow
	@Final
	private ServerRecipeBook recipeBook;

	@Shadow
	public abstract void readAdditionalSaveData(CompoundTag nbt);

	@Shadow public abstract void awardStat(Stat<?> arg, int i);

	private static final float RANDOM_ACTION_CHANCE = 0.1F;
	private static final float CHANCE_TO_MAKE_LIMBO_LIKE_OTHER_DIMENSIONS = 0.1F;
	private static final int CHUNK_SIZES = 25;
	private static final int POSITION_AWAY = 50;
	private static final float RANDOM_LIQUID_CHANCE = 0.7F;
	@Unique
	RandomSource dimdoors_random = RandomSource.create();

	@Unique private int dimdoors$limboCaptures;

	@Override
	public int dimdoors$recordLimboCapture() {
		return dimdoors$limboCaptures = Math.min(5, dimdoors$limboCaptures + 1);
	}

	@Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
	private void dimdoors$saveLimboCaptures(CompoundTag nbt, CallbackInfo ci) {
		nbt.putInt("dimdoors:limbo_captures", dimdoors$limboCaptures);
	}

	@Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
	private void dimdoors$loadLimboCaptures(CompoundTag nbt, CallbackInfo ci) {
		dimdoors$limboCaptures = Math.max(0, Math.min(5, nbt.getInt("dimdoors:limbo_captures")));
	}

	public ServerPlayerEntityMixin(EntityType<? extends LivingEntity> entityType, Level world) {
		super(entityType, world);
	}

	@Inject(method = "tick", at = @At("HEAD"))
	public void playerTickMixin(CallbackInfo ci) {
		ServerPlayer player = (ServerPlayer) (Object) this;
		if (ModDimensions.isLimboDimension(player.level()) && DimensionalDoors.getConfig().getLimboConfig().hardcoreLimbo) {
			HardcoreLimboRifts.tick(player);
			UnravelledFabricBlock.checkCollapse(player);
		} else {
			dimdoors$limboCaptures = 0;
		}

		if (dimdoors_random.nextFloat() <= RANDOM_ACTION_CHANCE) {
			if(ModDimensions.isLimboDimension(((Player)(Object)(this)).level())) {
				tryMakingLimboLikeOtherDimensions((Player)(Object)this);
			}
		}

	}
	private boolean isValidBlockToReplace(Level world, BlockPos pos) {
		return world.getBlockState(pos.above()).isAir() && world.getBlockState(pos).getBlock() instanceof UnravelledFabricBlock;
	}
	private void makeLimboLikeOverworld(Player player) {
		/*
		World world = player.getEntityWorld();
		BlockPos pos = player.getBlockPos().add(random.nextInt(random.nextInt(POSITION_AWAY)), 0, random.nextInt(POSITION_AWAY));
		if(random.nextFloat() <= RANDOM_LIQUID_CHANCE) {
			makeSpotOfLiquid(world, pos, Blocks.WATER.getDefaultState(), 3);
		}
		BlockPos.iterateOutwards(pos, CHUNK_SIZES, 15, CHUNK_SIZES).forEach( (blockPos -> {
			if(isValidBlockToReplace(world, blockPos)) {
				world.setBlockState(blockPos, Blocks.GRASS_BLOCK.getDefaultState());
			}

		}));

		 */

	}
	private void makeLimboLikeEnd(Player player) {
		/*
		World world = player.getEntityWorld();
		BlockPos pos = player.getBlockPos().add(random.nextInt(POSITION_AWAY), 0, random.nextInt(POSITION_AWAY));
		BlockPos.iterateOutwards(pos, CHUNK_SIZES, 15, CHUNK_SIZES).forEach( (blockPos -> {
			if(isValidBlockToReplace(world, blockPos)) {
				world.setBlockState(blockPos, Blocks.END_STONE.getDefaultState());
			}

		}));

		 */
	}

	private void makeSpotOfLiquid(Level world, BlockPos pos, BlockState state, int range) {

		BlockPos.withinManhattan(pos, dimdoors_random.nextInt(range), dimdoors_random.nextInt(range), dimdoors_random.nextInt(range)).forEach( (blockPos -> {
			if(isValidBlockToReplace(world, blockPos)) {
				world.setBlockAndUpdate(blockPos, state);
			}
		}));

	}

	private void makeLimboLikeNether(Player player) {
		/*
		World world = player.getEntityWorld();
		BlockPos pos = player.getBlockPos().add(random.nextInt(POSITION_AWAY), 0, random.nextInt(POSITION_AWAY));
		if(random.nextFloat() <= RANDOM_LIQUID_CHANCE) {
			makeSpotOfLiquid(world, pos, Blocks.LAVA.getDefaultState(), 10);
		}
		BlockPos.iterateOutwards(pos, CHUNK_SIZES, 15, CHUNK_SIZES).forEach( (blockPos -> {
			if(isValidBlockToReplace(world, blockPos)) {
				world.setBlockState(blockPos, Blocks.NETHERRACK.getDefaultState());
			}

		}));

		 */
	}
	private void tryMakingLimboLikeOtherDimensions(Player player) {
		if(dimdoors_random.nextFloat() > CHANCE_TO_MAKE_LIMBO_LIKE_OTHER_DIMENSIONS) {
			return;
		}
		switch (dimdoors_random.nextInt(3)) {
			case 0 -> makeLimboLikeOverworld(player);
			case 1 -> makeLimboLikeNether(player);
			case 2 -> makeLimboLikeEnd(player);
		}
	}

	@Inject(method = "die", at = @At("HEAD"), cancellable = true)
	public void checkDeathServer(DamageSource source, CallbackInfo ci) {
		this.doOnDeathStuff(source, ci);

		// The shared death handler leaves only the registered owner uncancelled
		// in the personal dimension. Rescue that owner at their own spawn point.
		if (!ci.isCancelled() && ModDimensions.PERSONAL.equals(this.level().dimension())) {
			((EntityAccessor) this).setRemovalReason(null);
			this.dead = false;
			this.setHealth(this.getMaxHealth());
			ci.cancel();
			this.awardStat(ModStats.DEATHS_IN_POCKETS);
			dimdoors$returnToRespawn((ServerPlayer) (Object) this);
			return;
		}

		if (ci.isCancelled()) {
			if (ModDimensions.isPocketDimension(this.level())) {
				this.awardStat(ModStats.DEATHS_IN_POCKETS);
			}
			this.awardStat(ModStats.TIMES_SENT_TO_LIMBO);
			TeleportUtil.teleportRandom(this, ModDimensions.LIMBO_DIMENSION, 512);
			//noinspection ConstantConditions
			LimboEntranceSource.ofDamageSource(source).broadcast((Player) (Object) this, this.getServer());
		}
	}

	@Unique
	private static void dimdoors$returnToRespawn(ServerPlayer player) {
		var server = player.getServer();
		ServerLevel world = server.getLevel(player.getRespawnDimension());
		BlockPos savedPos = player.getRespawnPosition();
		float yaw = player.getRespawnAngle();
		Vec3 spawn = null;

		if (world != null && savedPos != null) {
			// alive=true: the player never actually died, so do not consume anchor charges.
			spawn = Player.findRespawnPositionAndUseSpawnBlock(world, savedPos, yaw,
					player.isRespawnForced(), true).orElse(null);
		}

		if (spawn == null) {
			world = server.overworld();
			yaw = world.getSharedSpawnAngle();
			spawn = Vec3.atBottomCenterOf(world.getSharedSpawnPos());
			// Like normal respawning, move upward if blocks occupy the world spawn.
			while (spawn.y < world.getMaxBuildHeight()
					&& !world.noCollision(player, player.getBoundingBox().move(spawn.subtract(player.position())))) {
				spawn = spawn.add(0, 1, 0);
			}
		}

		player.clearFire();
		player.fallDistance = 0;
		TeleportUtil.teleport(player, world, spawn, new Rotations(0, yaw, 0), Vec3.ZERO);
		player.fallDistance = 0;
	}

	@Inject(method = "setRespawnPosition", at = @At("TAIL"))
	public void onSpawnPointSet(ResourceKey<Level> dimension, BlockPos pos, float angle, boolean spawnPointSet, boolean bl, CallbackInfo ci) {
		if (ModDimensions.isPocketDimension(dimension)) {
			ModCriteria.POCKET_SPAWN_POINT_SET.trigger((ServerPlayer) (Object) this);
		}
	}


}
