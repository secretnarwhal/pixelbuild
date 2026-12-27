package dev.pixelbuild;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Server side: places builds in one go, and remembers what was there for undo. */
public final class Builder {
	/** No neighbour, shape or on-place reactions: plants keep floating, powder doesn't fall, chests don't spill. */
	private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_SKIP_ALL_SIDEEFFECTS;
	private static final int MAX_UNDO = 10;

	private record Old(BlockPos pos, BlockState state, CompoundTag blockEntity) {}
	private record Snapshot(ServerLevel level, List<Old> blocks) {}

	private static final Map<UUID, Deque<Snapshot>> UNDO = new HashMap<>();

	private Builder() {}

	public static Component place(ServerPlayer player, PixelGrid grid, Placement placement) {
		ServerLevel level = player.level();
		BoundingBox box = placement.bounds(grid);
		if (box.minY() < level.getMinY() || box.maxY() > level.getMaxY()) {
			return Component.literal("Doesn't fit: needs y " + box.minY() + " to " + box.maxY() + ", world is "
				+ level.getMinY() + " to " + level.getMaxY());
		}
		Mapping mapping = Mapping.get();
		List<Old> old = new ArrayList<>(grid.width() * grid.height() * 2);
		int unknown = 0;
		// The whole backing goes first so nothing in front is ever unsupported.
		for (boolean front : new boolean[] {false, true}) {
			for (int row = 0; row < grid.height(); row++) {
				for (int col = 0; col < grid.width(); col++) {
					Mapping.Entry entry = mapping.entry(placement.mode(), grid.rows()[row][col]);
					if (entry == null) {
						if (front) unknown++;
						continue;
					}
					BlockPos pos = placement.pos(grid, col, row, front);
					BlockEntity be = level.getBlockEntity(pos);
					old.add(new Old(pos, level.getBlockState(pos), be == null ? null : be.saveWithFullMetadata(level.registryAccess())));
					level.setBlock(pos, (front ? entry.front() : entry.back()).rotate(placement.rotation()), FLAGS);
				}
			}
		}
		Deque<Snapshot> stack = UNDO.computeIfAbsent(player.getUUID(), id -> new ArrayDeque<>());
		stack.push(new Snapshot(level, old));
		if (stack.size() > MAX_UNDO) stack.removeLast();
		return Component.literal("Placed " + old.size() + " blocks" + (unknown > 0 ? ", skipped " + unknown + " unknown pixels" : ""));
	}

	public static Component undo(ServerPlayer player) {
		Deque<Snapshot> stack = UNDO.get(player.getUUID());
		if (stack == null || stack.isEmpty()) return Component.literal("Nothing to undo");
		Snapshot snapshot = stack.pop();
		// Front layer first, so nothing loses its support on the way out.
		for (Old old : snapshot.blocks.reversed()) {
			snapshot.level.setBlock(old.pos, old.state, FLAGS);
			if (old.blockEntity != null) {
				BlockEntity be = BlockEntity.loadStatic(old.pos, old.state, old.blockEntity, snapshot.level.registryAccess());
				if (be != null) snapshot.level.setBlockEntity(be);
			}
		}
		return Component.literal("Undid " + snapshot.blocks.size() + " blocks");
	}

	public static void clearUndo() {
		UNDO.clear();
	}
}
