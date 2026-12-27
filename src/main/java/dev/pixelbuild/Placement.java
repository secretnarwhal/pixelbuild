package dev.pixelbuild;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Where and how a grid goes into the world.
 *
 * @param anchor bottom centre of a wall, or centre of a floor/ceiling
 * @param turns  clockwise quarter turns; 0 means a wall facing south, or a floor/ceiling read while facing north
 */
public record Placement(BlockPos anchor, Mode mode, int turns) {
	public enum Mode {
		WALL("wall"), FLOOR("floor"), CEILING("ceiling");

		public final String key;

		Mode(String key) { this.key = key; }

		public Mode next() { return values()[(ordinal() + 1) % values().length]; }
	}

	public Placement {
		turns &= 3;
	}

	/** Turns that make the build readable for someone looking in the given horizontal direction. */
	public static int turnsFor(Direction looking) {
		return looking.get2DDataValue() + 2 & 3;
	}

	public Rotation rotation() {
		return Rotation.values()[turns];
	}

	/** World position of a pixel; {@code front} picks the visible layer over the backing. */
	public BlockPos pos(PixelGrid grid, int col, int row, boolean front) {
		int x = col - grid.width() / 2;
		int h = grid.height();
		BlockPos local = switch (mode) {
			case WALL -> new BlockPos(x, h - 1 - row, front ? 1 : 0);
			case FLOOR -> new BlockPos(x, front ? 1 : 0, row - h / 2);
			case CEILING -> new BlockPos(x, front ? 0 : 1, h - 1 - row - h / 2);
		};
		return anchor.offset(local.rotate(rotation()));
	}

	public BoundingBox bounds(PixelGrid grid) {
		return BoundingBox.fromCorners(pos(grid, 0, 0, true), pos(grid, grid.width() - 1, grid.height() - 1, false));
	}
}
