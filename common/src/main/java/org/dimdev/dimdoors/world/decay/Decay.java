package org.dimdev.dimdoors.world.decay;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.dimdev.dimdoors.DimensionalDoors;
import org.dimdev.dimdoors.api.util.ResourceUtil;
import org.dimdev.dimdoors.block.ModBlocks;
import org.dimdev.dimdoors.item.ModArmorMaterials;
import org.dimdev.dimdoors.world.ModDimensions;
import org.dimdev.dimdoors.network.ExtendedServerPlayNetworkHandler;
import org.dimdev.dimdoors.network.packet.s2c.RenderBreakBlockS2CPacket;
import org.dimdev.dimdoors.sound.ModSoundEvents;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

/**
 * Provides methods for applying decay. Decay refers to the effect that most blocks placed next to certain blocks like unraveled fabric
 * change into simpler forms ultimately becoming in most cases unraveled Fabric as time passes.
 */
public final class Decay {
	private static final Logger LOGGER = LogManager.getLogger();
	private static final Map<ResourceKey<Level>, Set<DecayTask>> DECAY_QUEUE = new HashMap<>();
	private static final EquipmentSlot[] ARMOR_SLOTS = {
			EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
	};

	private static boolean isHardcoreLimbo(ServerLevel world) {
		return ModDimensions.isLimboDimension(world)
				&& DimensionalDoors.getConfig().getLimboConfig().hardcoreLimbo;
	}

	/** Sample every nonempty section of a ticking chunk, even without adjacent fabric. */
	public static void tickHardcoreChunk(ServerLevel world, LevelChunk chunk) {
		if (!isHardcoreLimbo(world)) return;
		var config = DimensionalDoors.getConfig().getDecayConfig();
		double chance = config.hardcoreLimboDecaySpreadChance;
		int samples = Math.max(0, Math.min(16, config.hardcoreLimboDecaySamplesPerSection));
		if (!(chance > 0) || samples == 0) return;
		BlockState origin = ModBlocks.UNRAVELLED_FABRIC.get().defaultBlockState();
		RandomSource random = world.getRandom();
		LevelChunkSection[] sections = chunk.getSections();
		for (int i = 0; i < sections.length; i++) {
			LevelChunkSection section = sections[i];
			if (section.hasOnlyAir()) continue;
			for (int sample = 0; sample < samples; sample++) {
				if (random.nextDouble() >= chance) continue;
				int x = random.nextInt(16), y = random.nextInt(16), z = random.nextInt(16);
				BlockState state = section.getBlockState(x, y, z);
				if (state.isAir() || state.is(origin.getBlock())) continue;
				BlockPos pos = new BlockPos(chunk.getPos().getMinBlockX() + x,
						world.getMinBuildHeight() + 16 * i + y, chunk.getPos().getMinBlockZ() + z);
				if (world.getWorldBorder().isWithinBounds(pos)) decayBlock(world, pos, origin, DecaySource.LIMBO);
			}
		}
	}

	/** Extra nearby samples make small isolated structures decay noticeably faster. */
	private static void tickHardcoreNearby(ServerLevel world) {
		if (!isHardcoreLimbo(world)) return;
		var config = DimensionalDoors.getConfig().getDecayConfig();
		double chance = config.hardcoreLimboDecaySpreadChance;
		int samples = Math.max(0, Math.min(256, config.hardcoreLimboDecaySamplesNearPlayer));
		if (!(chance > 0) || samples == 0) return;
		BlockState origin = ModBlocks.UNRAVELLED_FABRIC.get().defaultBlockState();
		RandomSource random = world.getRandom();
		for (ServerPlayer player : world.players()) {
			if (player.isSpectator() || Math.floorMod(player.tickCount + player.getId(), 5) != 0) continue;
			BlockPos center = player.blockPosition();
			for (int i = 0; i < samples; i++) {
				if (random.nextDouble() >= chance) continue;
				int horizontal = i % 2 == 0 ? 5 : 16;
				int vertical = i % 2 == 0 ? 5 : 8;
				BlockPos pos = center.offset(random.nextInt(horizontal * 2 + 1) - horizontal,
						random.nextInt(vertical * 2 + 1) - vertical,
						random.nextInt(horizontal * 2 + 1) - horizontal);
				if (!world.isInWorldBounds(pos) || !world.hasChunkAt(pos)
						|| !world.getWorldBorder().isWithinBounds(pos)) continue;
				BlockState state = world.getBlockState(pos);
				if (!state.isAir() && !state.is(origin.getBlock())) decayBlock(world, pos, origin, DecaySource.LIMBO);
			}
		}
	}

	/**
	 * Checks the blocks orthogonally around a given location (presumably the location of an Unraveled Fabric block)
	 * and applies Limbo decay to them. This gives the impression that decay spreads outward from Unraveled Fabric.
	 */
	public static void applySpreadDecay(ServerLevel world, BlockPos pos, RandomSource random, DecaySource source) {
		//Check if we randomly apply decay spread or not. This can be used to moderate the frequency of
		//full spread decay checks, which can also shift its performance impact on the game.
		var config = DimensionalDoors.getConfig().getDecayConfig();
		double chance = source == DecaySource.LIMBO && isHardcoreLimbo(world)
				? config.hardcoreLimboDecaySpreadChance : config.decaySpreadChance;
		if (random.nextDouble() < chance) {
			BlockState origin = world.getBlockState(pos);

			//Apply decay to the blocks above, below, and on all four sides.
			// TODO: make max amount configurable
			int decayAmount = random.nextInt(5) + 1;
			List<Direction> directions = new ArrayList<>(Arrays.asList(Direction.values()));
			for (int i = 0; i < decayAmount; i++) {
				 decayBlock(world, pos.relative(directions.remove(random.nextInt(5 - i))), origin, source);
			}
		}
	}

	/**
	 * Checks if a block can be decayed and, if so, changes it to the next block ID along the decay sequence.
	 */
	public static void decayBlock(ServerLevel world, BlockPos pos, BlockState origin, DecaySource source) {
		boolean hardcore = source == DecaySource.LIMBO && isHardcoreLimbo(world);
		if (hardcore && (!world.isInWorldBounds(pos) || !world.hasChunkAt(pos))) return;
		BlockState targetState = world.getBlockState(pos);
		FluidState fluidState = world.getFluidState(pos);

		Collection<DecayPattern> patterns = DecayLoader.getInstance().getPatterns(targetState.getBlockHolder().unwrapKey().get());

		if(patterns.isEmpty()) patterns = DecayLoader.getInstance().getPatterns(fluidState.getType().builtInRegistryHolder().key());

		if(patterns.isEmpty()) {
			return;
		}

		for(DecayPattern pattern : patterns) {
			if (!world.isNaturalSpawningAllowed(pos) || !pattern.test(world, pos, origin, targetState, fluidState, source)) {
				continue;
			}
			// Avoid duplicate warnings and queued transformations when multiple samples hit a block.
			if (hardcore && DECAY_QUEUE.getOrDefault(world.dimension(), Collections.emptySet()).stream()
					.anyMatch(task -> task.source == source && task.pos.equals(pos))) return;
			world.getPlayers(EntitySelector.withinDistance(pos.getX(), pos.getY(), pos.getZ(), 100)).forEach(player -> {
				ExtendedServerPlayNetworkHandler.get(player.connection).getDimDoorsPacketHandler().sendPacket(new RenderBreakBlockS2CPacket(pos, 5));
			});
			world.playSound(null, pos.getX(), pos.getY(), pos.getZ(), ModSoundEvents.TEARING.get(), SoundSource.BLOCKS, 0.5f, 1f);
			var config = DimensionalDoors.getConfig().getDecayConfig();
			int delay = hardcore ? Math.max(0, config.hardcoreLimboDecayDelay) : config.decayDelay;
			queueDecay(world, pos, origin, pattern, source, delay);
			break;
		}
	}

	public static void queueDecay(ServerLevel world, BlockPos pos, BlockState origin, DecayPattern pattern, DecaySource source, int delay) {
		DecayTask task = new DecayTask(pos, origin, pattern, source, delay);
		if (delay <= 0) {
			task.process(world);
		} else {
			DECAY_QUEUE.computeIfAbsent(world.dimension(), k -> new HashSet<>()).add(task);
		}
	}

	public static void tick(ServerLevel world) {
		ResourceKey<Level> key = world.dimension();
		if (DECAY_QUEUE.containsKey(key)) {
			Set<DecayTask> tasks = DECAY_QUEUE.get(key);
			Set<DecayTask> tasksToRun = tasks.stream().filter(DecayTask::reduceDelayIsDone).collect(Collectors.toSet());
			tasks.removeAll(tasksToRun);
			tasksToRun.forEach(task -> task.process(world));
		}
		tickHardcoreNearby(world);
		tickHardcoreArmor(world);
	}

	/** Ambient Limbo corrosion wears equipped armor without dealing damage to the wearer. */
	private static void tickHardcoreArmor(ServerLevel world) {
		if (!isHardcoreLimbo(world)) return;
		var config = DimensionalDoors.getConfig().getDecayConfig();
		int interval = config.hardcoreLimboArmorDecayInterval;
		int damage = config.hardcoreLimboArmorDecayDamage;
		if (interval <= 0 || damage <= 0) return;

		for (ServerPlayer player : world.players()) {
			if (!player.isAlive() || player.isCreative() || player.isSpectator()
					|| Math.floorMod((long) player.tickCount + player.getId(), (long) interval) != 0) continue;
			for (EquipmentSlot slot : ARMOR_SLOTS) {
				ItemStack stack = player.getItemBySlot(slot);
				if (!stack.isDamageableItem() || !(stack.getItem() instanceof ArmorItem armor)
						|| armor.getMaterial() == ModArmorMaterials.WORLD_THREAD
						|| armor.getMaterial() == ModArmorMaterials.GARMENT_OF_REALITY) continue;

				// Use vanilla durability, including Unbreaking and the equipment break animation.
				stack.hurtAndBreak(Math.min(damage, stack.getMaxDamage()), player,
						wearer -> wearer.broadcastBreakEvent(slot));
			}
		}
	}

    public static class DecayLoader implements ResourceManagerReloadListener {
		private static final Logger LOGGER = LogManager.getLogger();
		private static final DecayLoader INSTANCE = new DecayLoader();
		private final Map<ResourceKey<Block>, List<DecayPattern>> blockPatterns = new HashMap<>();
		private final Map<ResourceKey<Fluid>, List<DecayPattern>> fluidPatterns = new HashMap<>();

		private DecayLoader() {
		}

		public static DecayLoader getInstance() {
			return INSTANCE;
		}

		@Override
		public void onResourceManagerReload(ResourceManager manager) {
			blockPatterns.clear();
			CompletableFuture<List<DecayPattern>> futurePatternList = ResourceUtil.loadResourcePathToCollection(manager, "decay_patterns", ".json", new ArrayList<>(), ResourceUtil.JSON_READER.andThenReader(this::loadPattern));
			for (DecayPattern pattern : futurePatternList.join()) {
				for (ResourceKey<Block> block : pattern.constructApplicableBlocks()) {
					blockPatterns.computeIfAbsent(block, (b) -> new ArrayList<>());
					blockPatterns.get(block).add(pattern);
				}

				for (ResourceKey<Fluid> fluid : pattern.constructApplicableFluids()) {
					fluidPatterns.computeIfAbsent(fluid, (b) -> new ArrayList<>());
					fluidPatterns.get(fluid).add(pattern);
				}
			}
		}

		private DecayPattern loadPattern(JsonElement json, ResourceLocation ignored) {
			return JsonOps.INSTANCE.withDecoder(DecayPattern.CODEC).apply(json).getOrThrow(false, Decay.LOGGER::error).getFirst();
		}

		public Collection<DecayPattern> getPatterns(Object object) {
			if(object instanceof ResourceKey<?> key) {
				if (key.isFor(Registries.BLOCK) && blockPatterns.containsKey(key)) return blockPatterns.get(key);
				else if (key.isFor(Registries.FLUID) && fluidPatterns.containsKey(key)) return fluidPatterns.get(key);
			}

			return Collections.emptyList();
		}

		public Collection<DecayPattern> getPatterns(ResourceKey<Fluid> fluid) {
			return fluidPatterns.getOrDefault(fluid, Collections.emptyList());
		}

        public Map<ResourceKey<Block>, List<DecayPattern>> getBlockPatterns() {
			return blockPatterns;
        }
    }

	private static class DecayTask {
		private final BlockPos pos;
		private final BlockState origin;
		private final DecayPattern processor;
		private final DecaySource source;
		private int delay;


		public DecayTask(BlockPos pos, BlockState origin, DecayPattern processor, DecaySource source, int delay) {
			this.pos = pos;
			this.origin = origin;
			this.processor = processor;
			this.source = source;
			this.delay = delay;
		}

		public boolean reduceDelayIsDone() {
			return --delay <= 0;
		}

		public void process(ServerLevel world) {
			boolean hardcore = source == DecaySource.LIMBO && isHardcoreLimbo(world);
			if (hardcore && (!world.isInWorldBounds(pos) || !world.hasChunkAt(pos))) return;
			BlockState targetBlock = world.getBlockState(pos);
			FluidState targetFluid = world.getFluidState(pos);

			world.getPlayers(EntitySelector.withinDistance(pos.getX(), pos.getY(), pos.getZ(), 100)).forEach(player -> {
				ExtendedServerPlayNetworkHandler.get(player.connection).getDimDoorsPacketHandler().sendPacket(new RenderBreakBlockS2CPacket(pos, -1));
			});

			// A player may have replaced the target during the warning; never apply a stale pattern.
			if (hardcore && (!world.isNaturalSpawningAllowed(pos)
					|| !processor.test(world, pos, origin, targetBlock, targetFluid, source))) return;

			world.playSound(null, pos.getX(), pos.getY(), pos.getZ(), targetBlock.getSoundType().getBreakSound(), SoundSource.BLOCKS, 0.5f, 1f);

			if (source.decayIntoWorldThread()) {
				if (DimensionalDoors.getConfig().getDecayConfig().decaysIntoAir)
					world.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
				else processor.process(world, pos, origin, targetBlock, targetFluid, source);
			} else {
				processor.process(world, pos, origin, targetBlock, targetFluid, source);
			}
		}
	}
}
