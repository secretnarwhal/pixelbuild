package dev.pixelbuild.test;

import dev.pixelbuild.Builder;
import dev.pixelbuild.Mapping;
import dev.pixelbuild.PixelGrid;
import dev.pixelbuild.Placement;
import dev.pixelbuild.client.Ghost;
import dev.pixelbuild.client.PixelBuildClient;
import dev.pixelbuild.client.PixelBuildScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class PixelBuildTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext ctx) {
		dumpTicking();
		ctx.runOnClient(mc -> mc.options.renderDistance().set(12));
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			world.getServer().runCommand("gamemode spectator @a");
			world.getServer().runCommand("time set noon");
			world.getServer().runCommand("tp @a 0.5 -10 60.5 180 0");
			ctx.waitTicks(20);
			rendered(ctx);

			// Load through the menu like a player would.
			ctx.getInput().pressKey(PixelBuildClient.MENU);
			ctx.waitForScreen(PixelBuildScreen.class);
			ctx.clickScreenButton("result.json");
			ctx.waitTick();
			check(ctx.computeOnClient(mc -> Ghost.active()), "ghost loaded from the menu");
			shot(ctx, "1-menu");
			ctx.setScreen(() -> null);
			BlockPos before = ctx.computeOnClient(mc -> Ghost.placement().anchor());
			ctx.getInput().holdKey(PixelBuildClient.MOVE);
			ctx.getInput().scroll(1);
			ctx.waitTick();
			ctx.getInput().releaseKey(PixelBuildClient.MOVE);
			BlockPos after = ctx.computeOnClient(mc -> Ghost.placement().anchor());
			check(after.equals(before.north()), "hold + scroll moves the ghost away: " + before + " -> " + after);
			ctx.runOnClient(mc -> Ghost.move(net.minecraft.core.Direction.DOWN, 60));
			ctx.getInput().pressKey(PixelBuildClient.PLACE);
			ctx.waitTicks(2);
			check(ctx.computeOnClient(mc -> Ghost.active()), "ghost survives a placement that doesn't fit");
			ctx.runOnClient(mc -> Ghost.move(net.minecraft.core.Direction.UP, 10));
			world.getServer().runCommand("tp @a 0.5 -11 90.5 180 0");
			ctx.waitTicks(10);
			ctx.waitTicks(3);
			shot(ctx, "2-ghost");

			PixelGrid grid = load();
			Placement wall = ctx.computeOnClient(mc -> Ghost.placement());
			BlockPos chest = wall.pos(grid, 40, 40, true);
			world.getServer().runOnServer(s -> {
				s.overworld().setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
				((ChestBlockEntity) s.overworld().getBlockEntity(chest)).setItem(0, new ItemStack(Items.DIAMOND, 7));
			});
			ctx.getInput().pressKey(PixelBuildClient.PLACE);
			ctx.waitTicks(40);
			rendered(ctx);
			check(!ctx.computeOnClient(mc -> Ghost.active()), "ghost goes away after placing");
			world.getServer().runOnServer(s -> verify(s.overworld(), grid, wall));
			shot(ctx, "3-placed");
			world.getServer().runCommand("tp @a -8.5 -18 " + (wall.anchor().getZ() + 16) + ".5 180 0");
			ctx.waitTicks(10);
			rendered(ctx);
			shot(ctx, "4-close");
			ctx.runOnClient(mc -> Ghost.undo());
			ctx.waitTicks(20);
			world.getServer().runOnServer(s -> {
				check(s.overworld().getBlockEntity(chest) instanceof ChestBlockEntity c && c.getItem(0).getCount() == 7, "undo restores chest contents");
				check(s.overworld().getBlockState(chest.above()).isAir(), "undo restores air");
				check(s.overworld().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
					net.minecraft.world.phys.AABB.of(wall.bounds(grid)).inflate(30)).isEmpty(), "nothing dropped");
				s.overworld().setBlockAndUpdate(chest, Blocks.AIR.defaultBlockState());
			});

			// Every orientation, block by block.
			BlockPos centre = new BlockPos(0, 20, 0);
			world.getServer().runCommand("tp @a 0 25 0");
			ctx.waitTicks(10);
			for (Placement.Mode mode : Placement.Mode.values()) {
				for (int turns = 0; turns < 4; turns++) {
					Placement p = new Placement(centre, mode, turns);
					world.getServer().runOnServer(s -> {
						ServerPlayer player = s.getPlayerList().getPlayers().getFirst();
						Builder.place(player, grid, p);
						verify(s.overworld(), grid, p);
					});
					ctx.waitTicks(5);
					world.getServer().runOnServer(s -> {
						verify(s.overworld(), grid, p);
						Builder.undo(s.getPlayerList().getPlayers().getFirst());
						check(s.overworld().getBlockState(p.pos(grid, 5, 5, true)).isAir(), "undone " + p);
					});
				}
			}

			for (Placement.Mode mode : new Placement.Mode[] {Placement.Mode.FLOOR, Placement.Mode.CEILING}) {
				boolean floor = mode == Placement.Mode.FLOOR;
				Placement p = new Placement(new BlockPos(0, floor ? -40 : 70, 0), mode, 0);
				world.getServer().runCommand(floor ? "tp @a 0.5 40 0.5 180 90" : "tp @a 0.5 -10 0.5 180 -90");
				ctx.runOnClient(mc -> Ghost.load("result.json"));
				ctx.runOnClient(mc -> {
					while (Ghost.placement().mode() != mode) Ghost.cycleMode();
					BlockPos d = p.anchor().subtract(Ghost.placement().anchor());
					Ghost.move(net.minecraft.core.Direction.EAST, d.getX());
					Ghost.move(net.minecraft.core.Direction.UP, d.getY());
					Ghost.move(net.minecraft.core.Direction.SOUTH, d.getZ());
				});
				ctx.waitTicks(5);
				shot(ctx, "5-" + mode.key + "-ghost");
				ctx.getInput().pressKey(PixelBuildClient.PLACE);
				ctx.waitTicks(20);
				rendered(ctx);
				world.getServer().runOnServer(s -> verify(s.overworld(), grid, p));
				shot(ctx, "6-" + mode.key + "-placed");
				ctx.runOnClient(mc -> Ghost.undo());
				ctx.waitTicks(20);
			}
			System.out.println("[test] all passed");
		}
	}

	private static void verify(ServerLevel level, PixelGrid grid, Placement p) {
		int wrong = 0;
		String first = null;
		for (int row = 0; row < grid.height(); row++) {
			for (int col = 0; col < grid.width(); col++) {
				Mapping.Entry e = Mapping.get().entry(p.mode(), grid.rows()[row][col]);
				check(e != null, "every texture is mapped: " + grid.rows()[row][col]);
				check(!e.front().isRandomlyTicking() && !e.back().isRandomlyTicking(), "nothing changes by itself: " + e);
				for (boolean front : new boolean[] {true, false}) {
					BlockState want = (front ? e.front() : e.back()).rotate(p.rotation());
					BlockState got = level.getBlockState(p.pos(grid, col, row, front));
					if (want != got && wrong++ == 0) first = "want " + want + ", got " + got;
				}
			}
		}
		check(wrong == 0, p + ": " + wrong + " wrong blocks, first: " + first);
		System.out.println("[test] verified " + p);
	}

	/** Lists every state that changes by itself over time, in the format tools/random_ticking.txt uses. */
	private static void dumpTicking() {
		var lines = new java.util.TreeSet<String>();
		for (var block : net.minecraft.core.registries.BuiltInRegistries.BLOCK) {
			for (BlockState state : block.getStateDefinition().getPossibleStates()) {
				// Leaves are always placed as persistent.
				boolean persistent = state.getValueOrElse(net.minecraft.world.level.block.state.properties.BlockStateProperties.PERSISTENT, true);
				if (state.isRandomlyTicking() && persistent) lines.add(net.minecraft.commands.arguments.blocks.BlockStateParser.serialize(state));
			}
		}
		try {
			java.nio.file.Files.write(java.nio.file.Path.of("random_ticking.txt"), lines);
		} catch (java.io.IOException e) {
			throw new AssertionError(e);
		}
	}

	private static void shot(ClientGameTestContext ctx, String name) {
		ctx.runOnClient(mc -> mc.gui.getChat().clearMessages(false));
		ctx.takeScreenshot(name);
	}

	/** The framework's own wait needs every chunk in view distance; only the ones around the build matter here. */
	private static void rendered(ClientGameTestContext ctx) {
		ctx.waitTicks(5);
		ctx.waitFor(mc -> mc.level.hasChunk(-4, 0) && mc.level.hasChunk(3, 0) && mc.level.hasChunk(0, -4) && mc.level.hasChunk(0, 3)
			&& mc.levelRenderer.hasRenderedAllSections(), 200);
	}

	private static PixelGrid load() {
		try {
			return PixelGrid.load("result.json");
		} catch (java.io.IOException e) {
			throw new AssertionError(e);
		}
	}

	private static void check(boolean ok, String what) {
		if (!ok) throw new AssertionError(what);
	}
}
