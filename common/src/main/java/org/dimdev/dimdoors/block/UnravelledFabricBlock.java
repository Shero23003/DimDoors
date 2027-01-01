package org.dimdev.dimdoors.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.dimdev.dimdoors.DimensionalDoors;
import org.dimdev.dimdoors.world.ModDimensions;
import org.dimdev.dimdoors.world.decay.Decay;
import org.dimdev.dimdoors.world.decay.DecaySource;

public class UnravelledFabricBlock extends Block {
	public static final String ID = "unravelled_fabric";

	public UnravelledFabricBlock(BlockBehaviour.Properties settings) {
		super(settings);
	}

	@Override
	public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (ModDimensions.isLimboDimension(level)) {
			Decay.applySpreadDecay(level, pos, random, DecaySource.LIMBO);
		}
	}

    /** Test the fabric supporting a player once per server tick. */
    public static void checkCollapse(ServerPlayer player) {
        ServerLevel world = player.serverLevel();
        if (!ModDimensions.isLimboDimension(world)
                || !DimensionalDoors.getConfig().getLimboConfig().hardcoreLimbo
                || player.isCreative() || player.isSpectator() || !player.onGround()) return;

        BlockPos pos = player.getOnPos();
        if (!world.hasChunkAt(pos)) return;
        BlockState state = world.getBlockState(pos);
        if (!(state.getBlock() instanceof UnravelledFabricBlock fabric)
                || world.getBlockTicks().hasScheduledTick(pos, fabric)) return;

        // More pressure increases the chance of destabilizing the surface.
        int chance = player.isShiftKeyDown() ? 180 : player.isSprinting() ? 20 : 60;
        if (world.random.nextInt(chance) != 0) return;

        // A scheduled block tick survives chunk unloads and prevents duplicate warnings.
        world.scheduleTick(pos, fabric, 30 + world.random.nextInt(21));
        world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state),
                pos.getX() + .5, pos.getY() + 1.02, pos.getZ() + .5,
                18, .32, .08, .32, .02);
        world.playSound(null, pos, SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, .7F, .8F);
    }

    @Override
    public void tick(BlockState state, ServerLevel world, BlockPos pos, RandomSource random) {
        if (ModDimensions.isLimboDimension(world)
                && DimensionalDoors.getConfig().getLimboConfig().hardcoreLimbo
                && world.getBlockState(pos).is(this)) {
            // Let the fabric crumble without creating an infinite source of blocks.
            world.destroyBlock(pos, false);
        }
    }
}
