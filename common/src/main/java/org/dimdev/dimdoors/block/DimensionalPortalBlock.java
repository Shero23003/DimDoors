package org.dimdev.dimdoors.block;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import org.dimdev.dimdoors.block.entity.DetachedRiftBlockEntity;
import org.dimdev.dimdoors.block.entity.EntranceRiftBlockEntity;
import org.dimdev.dimdoors.block.entity.ModBlockEntityTypes;
import org.jetbrains.annotations.Nullable;

// TODO: copy over all the necessary bits from DimensionalDoorBlock
public class DimensionalPortalBlock extends WaterLoggableBlockWithEntity implements RiftProvider<EntranceRiftBlockEntity> {
	public static DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

	public DimensionalPortalBlock(BlockBehaviour.Properties settings) {
		super(settings);
		this.registerDefaultState(this.getStateDefinition().any().setValue(FACING, Direction.NORTH).setValue(WATERLOGGED, false));
	}

	@Override
	public EntranceRiftBlockEntity getRift(Level world, BlockPos pos, BlockState state) {
		return (EntranceRiftBlockEntity) world.getBlockEntity(pos);
	}

	@Nullable
	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new EntranceRiftBlockEntity(pos, state);
	}

	@Override
	public RenderShape getRenderShape(BlockState state) {
		return RenderShape.ENTITYBLOCK_ANIMATED;
	}

	/** Open an existing detached rift without replacing its destination or registry entry. */
	public static boolean openRift(Level world, BlockPos pos, DetachedRiftBlockEntity rift, Direction facing) {
		if (world.isClientSide || rift.closing || rift.isRemoved()) return false;
		BlockState old = world.getBlockState(pos);
		if (!old.is(ModBlocks.DETACHED_RIFT.get())) return false;
		if (!facing.getAxis().isHorizontal()) facing = Direction.NORTH;
		rift.setUnregisterDisabled(true);
		try {
			if (!world.setBlockAndUpdate(pos, ModBlocks.DIMENSIONAL_PORTAL.get().defaultBlockState()
					.setValue(FACING, facing).setValue(WATERLOGGED, old.getValue(WATERLOGGED)))) return false;
			if (!(world.getBlockEntity(pos) instanceof EntranceRiftBlockEntity portal)) return false;
			portal.copyPortalStateFrom(rift);
			if (!portal.isRegistered()) portal.register();
			portal.updateType();
			portal.updateProperties();
			portal.setChanged();
			world.sendBlockUpdated(pos, portal.getBlockState(), portal.getBlockState(), Block.UPDATE_CLIENTS);
			return true;
		} finally {
			rift.setUnregisterDisabled(false);
		}
	}

	/** After traversal, restore the detached rift, including active return anchors. */
	@Nullable
	public static DetachedRiftBlockEntity closeToRift(Level world, BlockPos pos, EntranceRiftBlockEntity portal) {
		if (world.isClientSide || !world.getBlockState(pos).is(ModBlocks.DIMENSIONAL_PORTAL.get())) return null;
		BlockState old = world.getBlockState(pos);
		if (!world.setBlockAndUpdate(pos, ModBlocks.DETACHED_RIFT.get().defaultBlockState()
				.setValue(WATERLOGGED, old.getValue(WATERLOGGED)))) return null;
		if (!(world.getBlockEntity(pos) instanceof DetachedRiftBlockEntity rift)) return null;
		rift.copyPortalStateFrom(portal);
		if (!rift.isRegistered()) rift.register();
		rift.updateType();
		rift.updateProperties();
		rift.syncRift();
		return rift;
	}

	@Override
	public void entityInside(BlockState state, Level world, BlockPos pos, Entity entity) {
		if (world.isClientSide) {
			return;
		}

		if (!(world.getBlockEntity(pos) instanceof EntranceRiftBlockEntity portal)) return;
		portal.teleport(entity);
		// Match the original one-use portal: restore after an attempted crossing.
		if (world.getBlockEntity(pos) == portal) closeToRift(world, pos, portal);

	}

	public BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	public BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(FACING);
	}

//	@Override
//	public VoxelShape getInteractionShape(BlockState state, BlockGetter world, BlockPos pos) {
//		return Shapes.block();
//	}

	@Environment(EnvType.CLIENT)
	@Override
	public boolean isTall(BlockState cachedState) {
		return true;
	}

	@Override
	public void onPlace(BlockState state, Level world, BlockPos pos, BlockState oldState, boolean notify) {
		if (world.isClientSide || oldState.is(ModBlocks.DETACHED_RIFT.get())) return;
		((EntranceRiftBlockEntity) world.getBlockEntity(pos)).setPortalDestination((ServerLevel) world);
	}

	@Nullable
	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level world, BlockState state, BlockEntityType<T> type) {
		return Dummy.checkType(type, ModBlockEntityTypes.ENTRANCE_RIFT.get(), DimensionalPortalBlock::portalTick);
	}

	private static void portalTick(Level world, BlockPos pos, BlockState state, EntranceRiftBlockEntity e) {
		e.tick(world, pos, state);
		if (world.isClientSide() || e.getDestination() != null) {
			return;
		}
		e.setPortalDestination((ServerLevel) world);
	}

	public static final class Dummy extends BaseEntityBlock {
		protected Dummy(Properties settings) {
			super(settings);
		}

		@Nullable
		public static <E extends BlockEntity, A extends BlockEntity> BlockEntityTicker<A> checkType(BlockEntityType<A> givenType, BlockEntityType<E> expectedType, BlockEntityTicker<? super E> ticker) {
			return createTickerHelper(givenType, expectedType, ticker);
		}

		@Nullable
		@Override
		public BlockEntity newBlockEntity(BlockPos blockPos, BlockState blockState) {
			return null;
		}
	}
}
